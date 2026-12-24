package com.postpole.wheelfile.importer.generic

import com.postpole.wheelfile.importer.Csv
import com.postpole.wheelfile.importer.CsvRow
import com.postpole.wheelfile.importer.CsvSection
import com.postpole.wheelfile.importer.DecimalStyle
import com.postpole.wheelfile.importer.ImportFile
import com.postpole.wheelfile.importer.NumberParser
import com.postpole.wheelfile.importer.RowError
import com.postpole.wheelfile.importer.SourceFill
import com.postpole.wheelfile.importer.SourceVehicle
import com.postpole.wheelfile.importer.cell
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.ResolverStyle

/** What a column of a generic CSV can be mapped to. Imported rows are fill-ups only. */
enum class GenericField(val required: Boolean) {
    DATE(true),
    ODOMETER(true),
    QUANTITY(true),
    TOTAL(false),
    UNIT_PRICE(false),
    FULL(false),
    NOTES(false),
}

/** The date layouts the user can pick. Day and month may be written with one or two digits; the year needs four. */
enum class GenericDateFormat(val display: String, pattern: String) {
    YMD_DASH("yyyy-MM-dd", "uuuu-M-d"),
    DMY_SLASH("dd/MM/yyyy", "d/M/uuuu"),
    MDY_SLASH("MM/dd/yyyy", "M/d/uuuu"),
    DMY_DOT("dd.MM.yyyy", "d.M.uuuu"),
    ;

    private val formatter: DateTimeFormatter = DateTimeFormatter.ofPattern(pattern).withResolverStyle(ResolverStyle.STRICT)

    fun parseDate(text: String): LocalDate? = try {
        LocalDate.parse(text, formatter)
    } catch (_: DateTimeParseException) {
        null
    }
}

/** The user's choices on the mapping step. Column numbers are 0-based positions in the header. */
data class GenericMapping(
    val columns: Map<GenericField, Int> = emptyMap(),
    val dateFormat: GenericDateFormat = GenericDateFormat.YMD_DASH,
    val decimal: DecimalStyle = DecimalStyle.DOT,
    /** Values of the full-tank column that mean yes, trimmed and lowercased (see [GenericCsvParser.normaliseFlag]). */
    val fullValues: Set<String> = emptySet(),
) {
    /** Date, odometer and quantity are needed for a fill-up. */
    val isComplete: Boolean get() = GenericField.entries.filter { it.required }.all { it in columns }

    fun withColumn(field: GenericField, column: Int?): GenericMapping =
        copy(columns = if (column == null) columns - field else columns + (field to column))
}

/** A CSV that matched no known format: its header and data rows, ready for the mapping step. */
class GenericCsvTable(
    val file: ImportFile,
    val header: List<String>,
    val rows: List<CsvRow>,
) {
    val columnCount: Int get() = header.size

    /** Non-blank cells of [column], for sniffing. At most [limit] rows are looked at. */
    fun samples(column: Int, limit: Int = SAMPLE_ROWS): List<String> =
        rows.asSequence().take(limit).mapNotNull { r -> r.cells.getOrNull(column)?.trim()?.takeIf { it.isNotEmpty() } }.toList()

    /** Distinct non-blank values of [column] in file order, at most [limit] of them. */
    fun distinct(column: Int, limit: Int = MAX_DISTINCT): List<String> {
        val seen = LinkedHashSet<String>()
        for (r in rows) {
            val v = r.cells.getOrNull(column)?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            seen += v
            if (seen.size >= limit) break
        }
        return seen.toList()
    }

    /** Display name of a column: its header, or "Column n" (1-based) when the header is blank. */
    fun headerOrNull(column: Int): String? = header.getOrNull(column)?.trim()?.takeIf { it.isNotEmpty() }

    companion object {
        const val SAMPLE_ROWS = 500
        const val MAX_DISTINCT = 30
    }
}

/**
 * Pure Kotlin reader for a CSV with a user-defined column mapping. [read] finds the header, [suggest] guesses a mapping from
 * the header names and the cell contents, [parse] turns the rows into one vehicle of fill-ups plus a list of bad rows.
 */
object GenericCsvParser {
    /** Needs a header and at least the three required columns. Null for an empty file or one with too few columns. */
    fun read(file: ImportFile): GenericCsvTable? {
        val text = file.text()
        if (text.isBlank()) return null
        val all = Csv.parse(text).filter { !it.isBlank }
        val header = all.firstOrNull()?.cells ?: return null
        if (header.size < GenericField.entries.count { it.required }) return null
        return GenericCsvTable(file, header, all.drop(1))
    }

    fun suggest(table: GenericCsvTable): GenericMapping {
        val taken = HashSet<Int>()
        val columns = LinkedHashMap<GenericField, Int>()
        // Order matters: the unit price and total claim their columns before the quantity looks for "fuel".
        for (field in SUGGESTION_ORDER) {
            val hints = HINTS.getValue(field)
            val normalised = table.header.map(CsvSection::normaliseHeader)
            val index = normalised.indices.firstOrNull { it !in taken && normalised[it] in hints.exact }
                ?: normalised.indices.firstOrNull { it !in taken && normalised[it].isNotEmpty() && hints.contains.any { c -> c in normalised[it] } }
            if (index != null) {
                columns[field] = index
                taken += index
            }
        }
        val dateFormat = columns[GenericField.DATE]?.let { suggestDateFormat(table.samples(it)) } ?: GenericDateFormat.YMD_DASH
        val numberSamples = sequence {
            for (f in NUMERIC_FIELDS) columns[f]?.let { yieldAll(table.samples(it)) }
        }
        val decimal = DecimalStyle.sniff(numberSamples)
        val fullValues = columns[GenericField.FULL]?.let { suggestFullValues(table, it) }.orEmpty()
        return GenericMapping(columns, dateFormat, decimal, fullValues)
    }

    /** The first layout that reads every sample; failing that, the one that reads the most. Day-first wins over month-first. */
    fun suggestDateFormat(samples: List<String>): GenericDateFormat {
        if (samples.isEmpty()) return GenericDateFormat.YMD_DASH
        val best = GenericDateFormat.entries.maxByOrNull { f -> samples.count { splitDateTime(it)?.let { (d, _) -> f.parseDate(d) } != null } }
        return best ?: GenericDateFormat.YMD_DASH
    }

    /** Distinct values of a full-tank column that read as yes. */
    fun suggestFullValues(table: GenericCsvTable, column: Int): Set<String> =
        table.distinct(column).map(::normaliseFlag).filter { it in YES_WORDS }.toSet()

    fun normaliseFlag(value: String): String = value.trim().lowercase()

    /** Null (no vehicle) when the mapping is incomplete; otherwise one vehicle, possibly with no fills, and the unreadable rows. */
    fun parse(table: GenericCsvTable, mapping: GenericMapping, zone: ZoneId): Pair<SourceVehicle?, List<RowError>> {
        val errors = ArrayList<RowError>()
        if (!mapping.isComplete) return null to errors
        val file = table.file.baseName
        val cDate = mapping.columns.getValue(GenericField.DATE)
        val cOdo = mapping.columns.getValue(GenericField.ODOMETER)
        val cQty = mapping.columns.getValue(GenericField.QUANTITY)
        val cTotal = mapping.columns[GenericField.TOTAL]
        val cUnit = mapping.columns[GenericField.UNIT_PRICE]
        val cFull = mapping.columns[GenericField.FULL]
        val cNotes = mapping.columns[GenericField.NOTES]
        val fills = ArrayList<SourceFill>()
        for (row in table.rows) {
            if (row.isBlank) continue
            val date = parseDateTime(row.cell(cDate), mapping.dateFormat, zone)
            val odo = NumberParser.parse(row.cell(cOdo), mapping.decimal)
            val qty = NumberParser.parse(row.cell(cQty), mapping.decimal)
            val totalText = row.cell(cTotal)
            val unitText = row.cell(cUnit)
            val total = NumberParser.parse(totalText, mapping.decimal)
            val unit = NumberParser.parse(unitText, mapping.decimal)
            val reason = when {
                date == null -> "Unreadable date"
                odo == null || odo < 0.0 -> "Unreadable odometer"
                qty == null || qty <= 0.0 -> "Unreadable quantity"
                totalText != null && total == null -> "Unreadable total cost"
                unitText != null && unit == null -> "Unreadable price per unit"
                else -> null
            }
            if (reason != null) {
                errors += RowError(file, row.line, reason)
                continue
            }
            fills += SourceFill(
                line = row.line, dateTime = date!!, odometer = odo!!, quantity = qty!!,
                pricePerUnit = unit?.takeIf { it > 0.0 }, total = total?.takeIf { it > 0.0 },
                // Without a full-tank column every fill counts as full; with one, only the values the user chose do.
                isFull = cFull == null || normaliseFlag(row.cell(cFull).orEmpty()) in mapping.fullValues,
                missedPrevious = false, note = row.cell(cNotes),
            )
        }
        val name = table.file.baseName.substringBeforeLast('.').ifBlank { "Vehicle" }
        return SourceVehicle(key = table.file.name, name = name, fills = fills) to errors
    }

    private fun parseDateTime(text: String?, format: GenericDateFormat, zone: ZoneId): Long? {
        val (datePart, timePart) = splitDateTime(text ?: return null) ?: return null
        val date = format.parseDate(datePart) ?: return null
        val time = if (timePart == null) LocalTime.MIDNIGHT else try {
            LocalTime.parse(timePart.let { if (it.count { c -> c == ':' } == 1) "$it:00" else it }.padStart(8, '0'))
        } catch (_: DateTimeParseException) {
            return null
        }
        return date.atTime(time).atZone(zone).toInstant().toEpochMilli()
    }

    internal fun splitDateTime(text: String): Pair<String, String?>? {
        val m = DATE_TIME.find(text.trim()) ?: return null
        return m.groupValues[1] to m.groupValues[2].ifEmpty { null }
    }

    private val DATE_TIME = Regex("^(\\S+?)(?:[ T](\\d{1,2}:\\d{2}(?::\\d{2})?))?$")

    private val SUGGESTION_ORDER = listOf(
        GenericField.DATE, GenericField.ODOMETER, GenericField.UNIT_PRICE, GenericField.TOTAL,
        GenericField.QUANTITY, GenericField.FULL, GenericField.NOTES,
    )

    private val NUMERIC_FIELDS = listOf(GenericField.ODOMETER, GenericField.QUANTITY, GenericField.TOTAL, GenericField.UNIT_PRICE)

    private val YES_WORDS = setOf("1", "yes", "y", "true", "t", "x", "full", "ja", "oui", "si", "sí", "sim", "voll", "plein", "lleno")

    private class Hints(val exact: Set<String>, val contains: List<String>)

    private val HINTS: Map<GenericField, Hints> = mapOf(
        GenericField.DATE to Hints(
            setOf("date", "data", "datum", "fecha", "fillupdate", "filldate", "day", "datetime"),
            listOf("date", "datum", "fecha"),
        ),
        GenericField.ODOMETER to Hints(
            setOf("odometer", "odo", "mileage", "km", "miles", "odometro", "odomtre", "kilometerstand", "kmstand", "kilometrage"),
            listOf("odo", "mileage", "kilometerstand", "kmstand"),
        ),
        GenericField.UNIT_PRICE to Hints(
            setOf("priceperunit", "unitprice", "priceperlitre", "priceperliter", "pricepergallon", "ppu", "literprice", "preisproliter"),
            listOf("perunit", "perlitre", "perliter", "pergallon", "unitprice", "proliter"),
        ),
        GenericField.TOTAL to Hints(
            setOf("totalcost", "total", "cost", "price", "totalprice", "amount", "totalamount", "fuelcost", "fillcost", "kosten", "gesamt", "coste", "importe", "montant", "prix"),
            listOf("totalcost", "totalprice", "fuelcost", "cost", "total", "kosten"),
        ),
        GenericField.QUANTITY to Hints(
            setOf("quantity", "qty", "fuel", "fuelamount", "volume", "liters", "litres", "litre", "liter", "gallons", "gallon", "fuelquantity", "fuelvolume", "menge", "litros"),
            listOf("quantity", "litre", "liter", "gallon", "volume", "qty", "menge"),
        ),
        GenericField.FULL to Hints(
            setOf("full", "fulltank", "tankfull", "isfull", "filledup", "complete", "voll", "plein", "lleno"),
            listOf("full", "voll"),
        ),
        GenericField.NOTES to Hints(
            setOf("notes", "note", "comment", "comments", "remarks", "memo", "notizen", "notas", "commentaire"),
            listOf("note", "comment", "remark"),
        ),
    )
}
