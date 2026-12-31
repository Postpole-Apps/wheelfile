package com.postpole.wheelfile.ui.importer

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.postpole.wheelfile.analytics.Analytics
import com.postpole.wheelfile.analytics.AnalyticsEvents
import com.postpole.wheelfile.analytics.AnalyticsParams
import com.postpole.wheelfile.analytics.CrashArea
import com.postpole.wheelfile.analytics.CrashReporter
import com.postpole.wheelfile.analytics.FlowFailure
import com.postpole.wheelfile.analytics.REASON_OUT_OF_MEMORY
import com.postpole.wheelfile.data.SettingsRepository
import com.postpole.wheelfile.data.db.Vehicle
import com.postpole.wheelfile.data.db.VehicleDao
import com.postpole.wheelfile.domain.units.LocaleDefaults
import com.postpole.wheelfile.importer.FormatDetector
import com.postpole.wheelfile.importer.ImportFile
import com.postpole.wheelfile.importer.DecimalStyle
import com.postpole.wheelfile.importer.ImportFormat
import com.postpole.wheelfile.importer.ImportOptions
import com.postpole.wheelfile.importer.ImportResult
import com.postpole.wheelfile.importer.ImportService
import com.postpole.wheelfile.importer.ParsedImport
import com.postpole.wheelfile.importer.VehicleTarget
import com.postpole.wheelfile.importer.generic.GenericCsvParser
import com.postpole.wheelfile.importer.generic.GenericCsvTable
import com.postpole.wheelfile.importer.generic.GenericDateFormat
import com.postpole.wheelfile.importer.generic.GenericField
import com.postpole.wheelfile.importer.generic.GenericMapping
import com.postpole.wheelfile.importer.readUpTo
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.ZoneId
import java.util.Locale
import javax.inject.Inject

sealed interface ImportUiState {
    data object Idle : ImportUiState
    data object Reading : ImportUiState

    /** The file is none of the supported formats, or could not be read. */
    data object Unsupported : ImportUiState

    /**
     * A CSV no known format claimed: the user matches its columns. [fullChoices] are the distinct values of the full-tank
     * column; [noRows] is set when the last "Preview" tap read no rows with this mapping.
     */
    data class Mapping(
        val table: GenericCsvTable,
        val mapping: GenericMapping,
        val fullChoices: List<String> = emptyList(),
        val noRows: Boolean = false,
    ) : ImportUiState

    data class Preview(
        val parsed: ParsedImport,
        val options: ImportOptions,
        val existing: List<Vehicle>,
        /** The mapping step this preview came from, so the user can go back and change it. Null for known formats. */
        val mappingStep: Mapping? = null,
    ) : ImportUiState

    data object Importing : ImportUiState
    data class Done(val result: ImportResult) : ImportUiState
    data object Failed : ImportUiState
}

/** Reads the picked file into memory, at most `limit` bytes. Null when the source can't be opened. Tests replace it. */
internal fun interface ImportReader {
    fun read(uri: Uri, limit: Int): ByteArray?
}

@HiltViewModel
class ImportViewModel internal constructor(
    private val service: ImportService,
    private val vehicles: VehicleDao,
    private val settings: SettingsRepository,
    private val crash: CrashReporter,
    private val analytics: Analytics,
    private val reader: ImportReader,
) : ViewModel() {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        service: ImportService,
        vehicles: VehicleDao,
        settings: SettingsRepository,
        crash: CrashReporter,
        analytics: Analytics,
    ) : this(
        service, vehicles, settings, crash, analytics,
        ImportReader { uri, limit -> context.contentResolver.openInputStream(uri)?.use { it.readUpTo(limit) } },
    )

    private val _state = MutableStateFlow<ImportUiState>(ImportUiState.Idle)
    val state: StateFlow<ImportUiState> = _state.asStateFlow()

    fun onPicked(uri: Uri?) {
        if (uri == null) return
        _state.value = ImportUiState.Reading
        crash.log("import:read")
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) {
                try {
                    val bytes = reader.read(uri, MAX_BYTES + 1)
                    if (bytes == null || bytes.size > MAX_BYTES) null else ImportFile(uri.lastPathSegment ?: "import", bytes)
                } catch (e: IOException) {
                    crash.recordNonFatal(CrashArea.IMPORT, e)
                    null
                } catch (e: SecurityException) {
                    crash.recordNonFatal(CrashArea.IMPORT, e)
                    null
                } catch (_: OutOfMemoryError) {
                    lowMemory()
                    null
                }
            }
            if (file == null) _state.value = ImportUiState.Unsupported else open(file)
        }
    }

    /** Known formats go to the preview, any other CSV with a header and rows to the column mapping, the rest to "unsupported". */
    internal suspend fun open(file: ImportFile, zone: ZoneId = ZoneId.systemDefault()) {
        val (parsed, table) = try {
            withContext(Dispatchers.Default) {
                val known = FormatDetector.parse(file, zone)
                if (known != null) known to null else null to FormatDetector.genericTable(file)
            }
        } catch (_: OutOfMemoryError) {
            lowMemory()
            _state.value = ImportUiState.Unsupported
            return
        }
        when {
            parsed != null && parsed.vehicles.isNotEmpty() -> showPreview(parsed, null)
            parsed == null && table != null && table.rows.isNotEmpty() -> {
                val mapping = withContext(Dispatchers.Default) { GenericCsvParser.suggest(table) }
                _state.value = ImportUiState.Mapping(table, mapping, fullChoicesFor(table, mapping))
            }
            else -> _state.value = ImportUiState.Unsupported
        }
    }

    private suspend fun showPreview(parsed: ParsedImport, from: ImportUiState.Mapping?) {
        val currency = settings.defaultCurrency.first().ifBlank { LocaleDefaults.forLocale(Locale.getDefault()).currency }
        _state.value = ImportUiState.Preview(parsed, ImportOptions(currency), vehicles.getAll(), from)
    }

    private fun fullChoicesFor(table: GenericCsvTable, mapping: GenericMapping): List<String> =
        mapping.columns[GenericField.FULL]?.let { table.distinct(it) }.orEmpty()

    fun setColumn(field: GenericField, column: Int?) = updateMapping { m ->
        val next = m.mapping.withColumn(field, column)
        if (field != GenericField.FULL) {
            m.copy(mapping = next, noRows = false)
        } else {
            // A new full-tank column brings its own values; the yes-set is guessed again for it.
            val yes = column?.let { GenericCsvParser.suggestFullValues(m.table, it) }.orEmpty()
            m.copy(mapping = next.copy(fullValues = yes), fullChoices = fullChoicesFor(m.table, next), noRows = false)
        }
    }

    fun setDateFormat(format: GenericDateFormat) =
        updateMapping { it.copy(mapping = it.mapping.copy(dateFormat = format), noRows = false) }

    fun setDecimal(style: DecimalStyle) = updateMapping { it.copy(mapping = it.mapping.copy(decimal = style), noRows = false) }

    fun setFullValue(value: String, isYes: Boolean) = updateMapping { m ->
        val key = GenericCsvParser.normaliseFlag(value)
        val set = if (isYes) m.mapping.fullValues + key else m.mapping.fullValues - key
        m.copy(mapping = m.mapping.copy(fullValues = set), noRows = false)
    }

    private fun updateMapping(block: (ImportUiState.Mapping) -> ImportUiState.Mapping) {
        (_state.value as? ImportUiState.Mapping)?.let { _state.value = block(it) }
    }

    /** Reads the rows with the chosen mapping. Stays on the mapping step, flagged, when not one row could be read. */
    fun previewMapping(zone: ZoneId = ZoneId.systemDefault()) {
        val step = _state.value as? ImportUiState.Mapping ?: return
        if (!step.mapping.isComplete) return
        viewModelScope.launch {
            val (vehicle, errors) = withContext(Dispatchers.Default) { GenericCsvParser.parse(step.table, step.mapping, zone) }
            if (vehicle == null || vehicle.fills.isEmpty()) {
                _state.value = step.copy(noRows = true)
            } else {
                showPreview(ParsedImport(ImportFormat.GENERIC, listOf(vehicle), errors), step)
            }
        }
    }

    /** From the preview of a generic CSV back to its column mapping. */
    fun editMapping() {
        (_state.value as? ImportUiState.Preview)?.mappingStep?.let { _state.value = it }
    }

    fun setCurrency(code: String) = update { it.copy(options = it.options.copy(currency = code)) }

    fun setTarget(sourceKey: String, target: VehicleTarget) =
        update { it.copy(options = it.options.copy(targets = it.options.targets + (sourceKey to target))) }

    fun setSkipped(sourceKey: String, skipped: Boolean) = update {
        val set = if (skipped) it.options.skipped + sourceKey else it.options.skipped - sourceKey
        it.copy(options = it.options.copy(skipped = set))
    }

    private fun update(block: (ImportUiState.Preview) -> ImportUiState.Preview) {
        (_state.value as? ImportUiState.Preview)?.let { _state.value = block(it) }
    }

    fun confirm() {
        val preview = _state.value as? ImportUiState.Preview ?: return
        _state.value = ImportUiState.Importing
        viewModelScope.launch {
            _state.value = try {
                val result = service.import(preview.parsed, preview.options)
                settings.setOnboardingDone()
                analytics.logEvent(AnalyticsEvents.IMPORT_COMPLETED, mapOf(AnalyticsParams.FORMAT to result.format.name.lowercase()))
                ImportUiState.Done(result)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                ImportUiState.Failed
            } catch (_: OutOfMemoryError) {
                // The service writes inside one transaction, so nothing was saved.
                lowMemory()
                ImportUiState.Failed
            }
        }
    }

    /** One breadcrumb, one non-fatal and one GA4 event for an [OutOfMemoryError] met at the edge of an import step. */
    private fun lowMemory() {
        crash.log("import:out_of_memory")
        crash.recordNonFatal(CrashArea.IMPORT, FlowFailure(REASON_OUT_OF_MEMORY))
        analytics.logEvent(AnalyticsEvents.LOW_MEMORY_RECOVERED, mapOf(AnalyticsParams.WHERE to CrashArea.IMPORT))
    }

    fun reset() {
        _state.value = ImportUiState.Idle
    }

    private companion object {
        const val MAX_BYTES = 100 * 1024 * 1024
    }
}
