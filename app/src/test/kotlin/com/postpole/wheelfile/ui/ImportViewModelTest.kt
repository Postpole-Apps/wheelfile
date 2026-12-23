package com.postpole.wheelfile.ui

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.postpole.wheelfile.DbRule
import com.postpole.wheelfile.MainDispatcherRule
import com.postpole.wheelfile.analytics.Analytics
import com.postpole.wheelfile.analytics.AnalyticsEvents
import com.postpole.wheelfile.analytics.AnalyticsParams
import com.postpole.wheelfile.analytics.NoOpCrashReporter
import com.postpole.wheelfile.data.AppDatabase
import com.postpole.wheelfile.data.SettingsRepository
import com.postpole.wheelfile.importer.DecimalStyle
import com.postpole.wheelfile.importer.ImportFile
import com.postpole.wheelfile.importer.ImportFormat
import com.postpole.wheelfile.importer.ImportService
import com.postpole.wheelfile.importer.generic.GenericDateFormat
import com.postpole.wheelfile.importer.generic.GenericField
import com.postpole.wheelfile.mainAndRules
import com.postpole.wheelfile.ui.importer.ImportUiState
import com.postpole.wheelfile.ui.importer.ImportViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.time.ZoneOffset
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList

/** The generic CSV flow in the import view model: Mapping state, the choices the user changes, and the way back from the preview. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ImportViewModelTest {
    private val dbRule = DbRule()
    private var db: AppDatabase by dbRule

    @get:Rule val chain: RuleChain = mainAndRules(MainDispatcherRule(), dbRule)

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val events = CopyOnWriteArrayList<Pair<String, Map<String, Any>>>()
    private lateinit var scope: CoroutineScope
    private lateinit var root: File

    private val analytics = object : Analytics {
        override fun logEvent(name: String, params: Map<String, Any>) {
            events += name to params
        }
        override fun setUserProperty(name: String, value: String?) = Unit
        override fun logScreenView(screenName: String) = Unit
        override fun recordNonFatal(throwable: Throwable) = Unit
    }

    @Before
    fun setUp() {
        db = dbRule.inMemory()
        scope = CoroutineScope(Dispatchers.Default)
        root = File.createTempFile("import-vm", "").apply {
            delete()
            mkdirs()
        }
    }

    @After
    fun tearDown() {
        scope.cancel()
        root.deleteRecursively()
    }

    private fun viewModel(): ImportViewModel {
        val dataStore = PreferenceDataStoreFactory.create(scope = scope) { File(root, "prefs.preferences_pb") }
        val service = ImportService(db, { false }, { 1_000L }, { Locale.GERMANY })
        return ImportViewModel(context, service, db.vehicleDao(), SettingsRepository(dataStore), NoOpCrashReporter, analytics)
    }

    private fun resource(path: String) = ImportFile(path, javaClass.getResourceAsStream("/import/$path")!!.readBytes())

    private suspend fun ImportViewModel.await(done: (ImportUiState) -> Boolean): ImportUiState =
        withTimeout(20_000) { state.first(done) }

    private suspend fun ImportViewModel.openGeneric(): ImportUiState.Mapping {
        open(resource("generic/comma_dmy.csv"), ZoneOffset.UTC)
        return state.value as ImportUiState.Mapping
    }

    @Test
    fun anUnknownCsvOpensTheMappingWithASuggestion() = runBlocking {
        val vm = viewModel()
        val s = vm.openGeneric()
        assertEquals(0, s.mapping.columns[GenericField.DATE])
        assertEquals(GenericDateFormat.DMY_SLASH, s.mapping.dateFormat)
        assertEquals(DecimalStyle.COMMA, s.mapping.decimal)
        assertEquals(listOf("Yes", "No"), s.fullChoices)
        assertEquals(setOf("yes"), s.mapping.fullValues)
        assertFalse(s.noRows)
    }

    @Test
    fun aKnownFormatSkipsTheMappingStep() = runBlocking {
        val vm = viewModel()
        vm.open(resource("fuelio/vehicle_km.csv"), ZoneOffset.UTC)
        val s = vm.state.value as ImportUiState.Preview
        assertEquals(ImportFormat.FUELIO, s.parsed.format)
        assertNull(s.mappingStep)
    }

    @Test
    fun emptyHeaderOnlyAndTooNarrowFilesAreUnsupported() = runBlocking {
        val vm = viewModel()
        for (file in listOf(
            ImportFile("e.csv", ByteArray(0)),
            resource("generic/header_only.csv"),
            ImportFile("n.csv", "a,b\n1,2\n".toByteArray()),
        )) {
            vm.open(file, ZoneOffset.UTC)
            assertEquals(ImportUiState.Unsupported, vm.state.value)
            vm.reset()
        }
    }

    @Test
    fun everyChoiceCanBeChangedAndAMissingRequiredColumnBlocksThePreview() = runBlocking {
        val vm = viewModel()
        vm.openGeneric()

        vm.setColumn(GenericField.NOTES, null)
        vm.setDateFormat(GenericDateFormat.MDY_SLASH)
        vm.setDecimal(DecimalStyle.DOT)
        var s = vm.state.value as ImportUiState.Mapping
        assertNull(s.mapping.columns[GenericField.NOTES])
        assertEquals(GenericDateFormat.MDY_SLASH, s.mapping.dateFormat)
        assertEquals(DecimalStyle.DOT, s.mapping.decimal)

        vm.setColumn(GenericField.QUANTITY, null)
        s = vm.state.value as ImportUiState.Mapping
        assertFalse(s.mapping.isComplete)
        vm.previewMapping(ZoneOffset.UTC) // ignored: nothing to read
        assertTrue(vm.state.value is ImportUiState.Mapping)
    }

    @Test
    fun choosingAFullTankColumnOffersItsValuesAndTheYesValuesCanBeToggled() = runBlocking {
        val vm = viewModel()
        vm.openGeneric()
        vm.setColumn(GenericField.FULL, null)
        var s = vm.state.value as ImportUiState.Mapping
        assertTrue(s.fullChoices.isEmpty())
        assertTrue(s.mapping.fullValues.isEmpty())

        vm.setColumn(GenericField.FULL, 4)
        s = vm.state.value as ImportUiState.Mapping
        assertEquals(listOf("Yes", "No"), s.fullChoices)
        assertEquals(setOf("yes"), s.mapping.fullValues)

        vm.setFullValue("No", true)
        assertEquals(setOf("yes", "no"), (vm.state.value as ImportUiState.Mapping).mapping.fullValues)
        vm.setFullValue("Yes", false)
        assertEquals(setOf("no"), (vm.state.value as ImportUiState.Mapping).mapping.fullValues)
    }

    @Test
    fun aMappingThatReadsNoRowsStaysOnTheMappingStepAndClearsTheFlagWhenChanged() = runBlocking {
        val vm = viewModel()
        vm.openGeneric()
        vm.setDateFormat(GenericDateFormat.YMD_DASH) // the file has day/month/year dates
        vm.previewMapping(ZoneOffset.UTC)
        val s = vm.await { it is ImportUiState.Mapping && it.noRows } as ImportUiState.Mapping
        assertTrue(s.noRows)

        vm.setDateFormat(GenericDateFormat.DMY_SLASH)
        assertFalse((vm.state.value as ImportUiState.Mapping).noRows)
    }

    @Test
    fun aGoodMappingPreviewsAndCanGoBackToTheColumns() = runBlocking {
        val vm = viewModel()
        vm.openGeneric()
        vm.previewMapping(ZoneOffset.UTC)
        val preview = vm.await { it is ImportUiState.Preview } as ImportUiState.Preview
        assertEquals(ImportFormat.GENERIC, preview.parsed.format)
        assertEquals(3, preview.parsed.fillCount)
        assertEquals(2, preview.parsed.errors.size)
        assertNotNull(preview.mappingStep)

        vm.editMapping()
        val back = vm.state.value as ImportUiState.Mapping
        assertEquals(preview.mappingStep, back)
    }

    @Test
    fun confirmingImportsTheRowsAndLogsTheGenericFormatOnly() = runBlocking {
        val vm = viewModel()
        vm.openGeneric()
        vm.previewMapping(ZoneOffset.UTC)
        vm.await { it is ImportUiState.Preview }

        vm.confirm()
        val done = vm.await { it is ImportUiState.Done } as ImportUiState.Done
        assertEquals(3, done.result.fills)
        assertEquals(1, db.vehicleDao().getAll().size)
        assertEquals(
            listOf(AnalyticsEvents.IMPORT_COMPLETED to mapOf<String, Any>(AnalyticsParams.FORMAT to "generic")),
            events.toList(),
        )
    }
}
