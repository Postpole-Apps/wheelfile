package com.postpole.wheelfile.importer

import com.postpole.wheelfile.importer.generic.GenericCsvParser
import com.postpole.wheelfile.importer.generic.GenericCsvTable
import com.postpole.wheelfile.importer.generic.GenericDateFormat
import com.postpole.wheelfile.importer.generic.GenericField
import com.postpole.wheelfile.importer.generic.GenericMapping
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

/** The generic CSV reader: header sniffing, separators, date formats, quoted fields, BOM and bad rows. Fixtures are synthetic. */
class GenericCsvParserTest {
    private val utc = ZoneOffset.UTC

    private fun resource(path: String): ImportFile =
        ImportFile(path, javaClass.getResourceAsStream("/import/$path")!!.readBytes())

    private fun table(path: String): GenericCsvTable = GenericCsvParser.read(resource(path))!!

    private fun text(content: String, name: String = "log.csv") = ImportFile(name, content.toByteArray())

    private fun millis(y: Int, m: Int, d: Int, h: Int = 0, min: Int = 0, s: Int = 0) =
        LocalDateTime.of(y, m, d, h, min, s).toInstant(ZoneOffset.UTC).toEpochMilli()

    @Test
    fun suggestsColumnsDelimiterDateFormatAndDecimalsFromTheHeaderAndCells() {
        val t = table("generic/comma_dmy.csv")
        val m = GenericCsvParser.suggest(t)
        assertEquals(6, t.columnCount)
        assertEquals(0, m.columns[GenericField.DATE])
        assertEquals(1, m.columns[GenericField.ODOMETER])
        assertEquals(2, m.columns[GenericField.QUANTITY])
        assertEquals(3, m.columns[GenericField.TOTAL])
        assertNull(m.columns[GenericField.UNIT_PRICE])
        assertEquals(4, m.columns[GenericField.FULL])
        assertEquals(5, m.columns[GenericField.NOTES])
        assertEquals(GenericDateFormat.DMY_SLASH, m.dateFormat)
        assertEquals(DecimalStyle.COMMA, m.decimal)
        assertEquals(setOf("yes"), m.fullValues)
        assertTrue(m.isComplete)
    }

    @Test
    fun commaDecimalsAndDayFirstDatesImportWithExactCountsAndLineNumbers() {
        val t = table("generic/comma_dmy.csv")
        val (vehicle, errors) = GenericCsvParser.parse(t, GenericCsvParser.suggest(t), utc)
        val fills = vehicle!!.fills
        assertEquals("comma_dmy", vehicle.name)
        assertEquals(3, fills.size)
        assertEquals(millis(2024, 1, 5), fills[0].dateTime)
        assertEquals(12000.0, fills[0].odometer, 0.0)
        assertEquals(40.5, fills[0].quantity, 0.0)
        assertEquals(72.9, fills[0].total!!, 0.0)
        assertEquals("Shell, main st", fills[0].note) // a quoted cell keeps its comma
        assertTrue(fills[0].isFull)
        assertNull(fills[1].note)
        assertFalse(fills[2].isFull)
        assertEquals("a \"top-up\"", fills[2].note) // doubled quotes
        assertEquals(listOf(5 to "Unreadable date", 6 to "Unreadable odometer"), errors.map { it.line to it.reason })
        assertTrue(errors.all { it.file == "comma_dmy.csv" })
    }

    @Test
    fun byteOrderMarkIsoDatesWithTimesAndUnitPrices() {
        val t = table("generic/bom_iso.csv")
        assertEquals("date", t.header[0])
        val m = GenericCsvParser.suggest(t)
        assertEquals(GenericDateFormat.YMD_DASH, m.dateFormat)
        assertEquals(DecimalStyle.DOT, m.decimal)
        assertEquals(3, m.columns[GenericField.UNIT_PRICE])
        assertEquals(4, m.columns[GenericField.TOTAL])
        assertEquals(2, m.columns[GenericField.QUANTITY])
        assertEquals(setOf("1"), m.fullValues)

        val (vehicle, errors) = GenericCsvParser.parse(t, m, utc)
        assertTrue(errors.isEmpty())
        val fills = vehicle!!.fills
        assertEquals(millis(2024, 3, 1, 8, 30), fills[0].dateTime)
        assertEquals(millis(2024, 3, 15, 17, 5, 30), fills[1].dateTime)
        assertEquals(1.5, fills[0].pricePerUnit!!, 0.0)
        assertEquals(15.75, fills[0].total!!, 0.0)
        assertTrue(fills[0].isFull)
        assertFalse(fills[1].isFull)
    }

    @Test
    fun theUserCanOverrideEveryChoice() {
        val t = table("generic/comma_dmy.csv")
        val m = GenericCsvParser.suggest(t)
            .withColumn(GenericField.TOTAL, null)
            .withColumn(GenericField.NOTES, 0) // any column can be picked for any field
            .copy(fullValues = setOf("no"))
        val fills = GenericCsvParser.parse(t, m, utc).first!!.fills
        assertEquals(3, fills.size)
        assertTrue(fills.all { it.total == null })
        assertEquals("05/01/2024", fills[0].note)
        assertEquals(listOf(false, false, true), fills.map { it.isFull })
    }

    @Test
    fun withoutAFullTankColumnEveryFillCountsAsFull() {
        val t = table("generic/comma_dmy.csv")
        val m = GenericCsvParser.suggest(t).withColumn(GenericField.FULL, null)
        assertTrue(GenericCsvParser.parse(t, m, utc).first!!.fills.all { it.isFull })
    }

    @Test
    fun anIncompleteMappingYieldsNoVehicle() {
        val t = table("generic/comma_dmy.csv")
        val m = GenericCsvParser.suggest(t).withColumn(GenericField.ODOMETER, null)
        assertFalse(m.isComplete)
        assertNull(GenericCsvParser.parse(t, m, utc).first)
    }

    @Test
    fun eachDateFormatReadsItsOwnLayoutAndNothingElse() {
        assertEquals(LocalDate.of(2024, 1, 5), GenericDateFormat.YMD_DASH.parseDate("2024-01-05"))
        assertEquals(LocalDate.of(2024, 1, 5), GenericDateFormat.DMY_SLASH.parseDate("05/01/2024"))
        assertEquals(LocalDate.of(2024, 1, 5), GenericDateFormat.DMY_SLASH.parseDate("5/1/2024"))
        assertEquals(LocalDate.of(2024, 1, 5), GenericDateFormat.MDY_SLASH.parseDate("01/05/2024"))
        assertEquals(LocalDate.of(2024, 1, 5), GenericDateFormat.DMY_DOT.parseDate("05.01.2024"))
        assertNull(GenericDateFormat.DMY_SLASH.parseDate("2024-01-05"))
        assertNull(GenericDateFormat.DMY_SLASH.parseDate("31/02/2024")) // no such day
        assertNull(GenericDateFormat.MDY_SLASH.parseDate("25/01/2024")) // month 25
        assertNull(GenericDateFormat.DMY_DOT.parseDate("05.01.24")) // two-digit years are not a listed layout
    }

    @Test
    fun theDateFormatPickerDecidesHowSlashDatesAreRead() {
        val read = GenericCsvParser.read(text("date,odo,qty\n03/04/2024,100,5\n"))!!
        val base = GenericCsvParser.suggest(read)
        val dmy = GenericCsvParser.parse(read, base.copy(dateFormat = GenericDateFormat.DMY_SLASH), utc).first!!.fills.single()
        val mdy = GenericCsvParser.parse(read, base.copy(dateFormat = GenericDateFormat.MDY_SLASH), utc).first!!.fills.single()
        assertEquals(millis(2024, 4, 3), dmy.dateTime)
        assertEquals(millis(2024, 3, 4), mdy.dateTime)
    }

    @Test
    fun tabAndSemicolonSeparatorsAreSniffed() {
        val tab = GenericCsvParser.read(text("Date\tKm\tLitres\n2024-01-01\t100\t5.5\n"))!!
        assertEquals(listOf("Date", "Km", "Litres"), tab.header)
        val semi = GenericCsvParser.read(text("Date;Km;Litres\n2024-01-01;100;5,5\n"))!!
        assertEquals(DecimalStyle.COMMA, GenericCsvParser.suggest(semi).decimal)
    }

    @Test
    fun emptyBlankAndTooNarrowFilesAreNotATable() {
        assertNull(GenericCsvParser.read(ImportFile("e.csv", ByteArray(0))))
        assertNull(GenericCsvParser.read(text("\n\n  \n")))
        assertNull(GenericCsvParser.read(text("only,two\n1,2\n")))
    }

    @Test
    fun aHeaderOnlyFileIsATableWithNoRowsAndParsesToNothing() {
        val t = table("generic/header_only.csv")
        assertTrue(t.rows.isEmpty())
        val (vehicle, errors) = GenericCsvParser.parse(t, GenericCsvParser.suggest(t), utc)
        assertTrue(vehicle!!.fills.isEmpty())
        assertTrue(errors.isEmpty())
    }

    @Test
    fun blankRowsAreSkippedAndRowsMissingCellsAreListed() {
        val t = GenericCsvParser.read(text("date,odo,qty\n2024-01-01,100,5\n\n,,\n2024-01-02,200\n"))!!
        val (vehicle, errors) = GenericCsvParser.parse(t, GenericCsvParser.suggest(t), utc)
        assertEquals(1, vehicle!!.fills.size)
        assertEquals(listOf(5 to "Unreadable quantity"), errors.map { it.line to it.reason })
    }

    @Test
    fun zeroOrNegativeQuantityAndNegativeOdometerAreBadRows() {
        val t = GenericCsvParser.read(text("date,odo,qty\n2024-01-01,100,0\n2024-01-02,-5,3\n2024-01-03,100,-1\n"))!!
        val (vehicle, errors) = GenericCsvParser.parse(t, GenericCsvParser.suggest(t), utc)
        assertTrue(vehicle!!.fills.isEmpty())
        assertEquals(3, errors.size)
    }

    @Test
    fun anUnreadableCostIsABadRowButABlankOneIsFine() {
        val t = GenericCsvParser.read(text("date,odo,qty,total\n2024-01-01,100,5,\n2024-01-02,200,5,n/a\n2024-01-03,300,5,9.5\n"))!!
        val (vehicle, errors) = GenericCsvParser.parse(t, GenericCsvParser.suggest(t), utc)
        assertEquals(listOf(null, 9.5), vehicle!!.fills.map { it.total })
        assertEquals(listOf(3 to "Unreadable total cost"), errors.map { it.line to it.reason })
    }

    @Test
    fun unknownCsvIsNotClaimedByAKnownFormatButYieldsATable() {
        val file = resource("generic/comma_dmy.csv")
        assertNull(FormatDetector.parse(file, utc))
        assertNotNull(FormatDetector.genericTable(file))
    }

    @Test
    fun fiftyThousandRowsParseWithoutTrouble() {
        val body = buildString {
            append("Date,Odometer,Litres,Total,Full\n")
            for (i in 0 until 50_000) append("2024-01-%02d,%d,%d.5,%d.25,%s\n".format(1 + i % 28, 1000 + i * 10, 20 + i % 20, 30 + i % 40, if (i % 3 == 0) "no" else "yes"))
        }
        val t = GenericCsvParser.read(text(body))!!
        val (vehicle, errors) = GenericCsvParser.parse(t, GenericCsvParser.suggest(t), utc)
        assertEquals(50_000, vehicle!!.fills.size)
        assertTrue(errors.isEmpty())
    }

    @Test
    fun theDefaultMappingIsIncompleteUntilDateOdometerAndQuantityAreChosen() {
        var m = GenericMapping()
        assertFalse(m.isComplete)
        m = m.withColumn(GenericField.DATE, 0).withColumn(GenericField.ODOMETER, 1)
        assertFalse(m.isComplete)
        assertTrue(m.withColumn(GenericField.QUANTITY, 2).isComplete)
    }
}
