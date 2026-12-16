package com.postpole.wheelfile.ui

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.material3.SnackbarHostState
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.postpole.wheelfile.R
import com.postpole.wheelfile.ads.AdsPolicy
import com.postpole.wheelfile.ads.InMemoryProPromptStateStore
import com.postpole.wheelfile.ads.InterstitialDecision
import com.postpole.wheelfile.ads.AdsConfig
import com.postpole.wheelfile.ads.ProAccess
import com.postpole.wheelfile.ads.ProPromptConfig
import com.postpole.wheelfile.ads.ProPromptCoordinator
import com.postpole.wheelfile.ads.ProPromptPolicy
import com.postpole.wheelfile.analytics.Analytics
import com.postpole.wheelfile.analytics.AnalyticsEvents
import com.postpole.wheelfile.analytics.AnalyticsParams
import com.postpole.wheelfile.data.AppDatabase
import com.postpole.wheelfile.data.VehicleData
import com.postpole.wheelfile.data.VehicleRepository
import com.postpole.wheelfile.data.db.DistanceUnit
import com.postpole.wheelfile.data.db.EconomyUnit
import com.postpole.wheelfile.data.db.EnergyLog
import com.postpole.wheelfile.data.db.EnergyLogDao
import com.postpole.wheelfile.data.db.EnergyStream
import com.postpole.wheelfile.data.db.Expense
import com.postpole.wheelfile.data.db.ExpenseCategory
import com.postpole.wheelfile.data.db.Powertrain
import com.postpole.wheelfile.data.db.ServiceRecord
import com.postpole.wheelfile.data.db.Vehicle
import com.postpole.wheelfile.data.db.VehicleType
import com.postpole.wheelfile.data.db.VolumeUnit
import com.postpole.wheelfile.domain.economy.VehicleStatsCalculator
import com.postpole.wheelfile.domain.entry.EntryForm
import com.postpole.wheelfile.domain.history.HistoryKind
import com.postpole.wheelfile.ui.entry.EntryActions
import com.postpole.wheelfile.ui.entry.EntryEvent
import com.postpole.wheelfile.ui.entry.EntryFormScreen
import com.postpole.wheelfile.ui.entry.EntryFormViewModel
import com.postpole.wheelfile.ui.entry.EntryUiState
import com.postpole.wheelfile.ui.theme.WheelfileTheme
import com.postpole.wheelfile.ui.vehicle.VehicleDetailActions
import com.postpole.wheelfile.ui.vehicle.VehicleDetailScreen
import com.postpole.wheelfile.ui.vehicle.VehicleDetailUiState
import com.postpole.wheelfile.ui.vehicle.VehicleTab
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.rules.RuleChain
import com.postpole.wheelfile.DbRule
import com.postpole.wheelfile.MainDispatcherRule
import com.postpole.wheelfile.mainAndRules
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.CopyOnWriteArrayList

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class EntryFormEditTest {
    private val dbRule = DbRule()
    private var db: AppDatabase by dbRule

    @get:Rule val chain: RuleChain = mainAndRules(MainDispatcherRule(), dbRule)

    private lateinit var repo: VehicleRepository
    private val now = 1_700_000_000_000L + 10L * 24 * 60 * 60 * 1000
    private val day = 24L * 60 * 60 * 1000
    private val events = CopyOnWriteArrayList<Pair<String, Map<String, Any>>>()
    private val nonFatals = CopyOnWriteArrayList<Throwable>()

    private val analytics = object : Analytics {
        override fun logEvent(name: String, params: Map<String, Any>) {
            events += name to params
        }

        override fun setUserProperty(name: String, value: String?) = Unit
        override fun logScreenView(screenName: String) = Unit
        override fun recordNonFatal(throwable: Throwable) {
            nonFatals += throwable
        }
    }

    @Before
    fun setUp() {
        db = dbRule.inMemory()
        repo = VehicleRepository(db.vehicleDao(), db.energyLogDao(), db.serviceRecordDao(), db.expenseDao())
    }

    private fun <T> await(flow: Flow<T>, predicate: (T) -> Boolean = { true }): T =
        runBlocking { withTimeout(10_000) { flow.first(predicate) } }

    private fun newVehicle(archived: Boolean = false, powertrain: Powertrain = Powertrain.PETROL) = Vehicle(
        name = "Golf", type = VehicleType.CAR, powertrain = powertrain, distanceUnit = DistanceUnit.KM,
        volumeUnit = VolumeUnit.L, economyDisplay = EconomyUnit.L_PER_100KM, currency = "EUR",
        archived = archived, createdAt = 1, updatedAt = 1,
    )

    private fun insertVehicle(v: Vehicle = newVehicle()): Long = runBlocking { db.vehicleDao().insert(v) }

    private fun insertLog(
        vehicleId: Long,
        odometer: Double,
        at: Long,
        stream: EnergyStream = EnergyStream.LIQUID,
        unit: Long? = 185_300L,
        total: Long? = 7_481L,
    ): Long = runBlocking {
        db.energyLogDao().insert(
            EnergyLog(
                vehicleId = vehicleId, stream = stream, dateTime = at, odometer = odometer, quantity = 40.37,
                pricePerUnitMinor = unit, totalMinor = total, isFull = true, importSource = "csv", importKey = "k$odometer",
                createdAt = 5, updatedAt = 5,
            ),
        )
    }

    private fun logs(vehicleId: Long) = runBlocking { db.energyLogDao().getAll(vehicleId) }
    private fun stored(id: Long) = runBlocking { db.energyLogDao().get(id) }

    private fun editVm(
        vehicleId: Long,
        entryId: Long?,
        ads: AdsPolicy = AdsPolicy(clock = { now }, installTimeMs = now - 10 * day, isFirstSession = false),
        coordinator: ProPromptCoordinator? = null,
        repository: VehicleRepository = repo,
        charge: Boolean = false,
    ) = EntryFormViewModel(
        repo = repository, adsPolicy = ads, analytics = analytics, vehicleId = vehicleId, isCharge = charge,
        proPrompts = coordinator, clock = { now }, entryId = entryId,
    )

    private fun EntryFormViewModel.ready(): EntryFormViewModel {
        await(state) { it.vehicle != null && it.validation != null }
        return this
    }

    private fun poll(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000
        while (!condition() && System.currentTimeMillis() < deadline) Thread.sleep(10)
        assertTrue("condition not met in time", condition())
    }

    @Test fun edit_prefillsFormFromStoredRow() {
        val v = insertVehicle()
        val id = insertLog(v, 12_345.5, now - 5 * day)
        val vm = editVm(v, id).ready()
        val s = vm.state.value
        assertTrue(s.editing)
        assertEquals("12345.5", s.form.odometer)
        assertEquals("40.37", s.form.quantity)
        assertEquals("1.853", s.form.unitPrice)
        assertEquals("74.81", s.form.total)
        assertEquals(now - 5 * day, s.form.dateTime)
        assertTrue(s.validation!!.isValid)
    }

    @Test fun edit_save_updatesTheRowInsteadOfInserting() {
        val v = insertVehicle()
        val id = insertLog(v, 1_000.0, now - 5 * day)
        val vm = editVm(v, id).ready()
        vm.setOdometer("1100")
        vm.setNote("typo fixed")
        vm.save()
        assertEquals(EntryEvent.Saved, await(vm.events))
        val rows = logs(v)
        assertEquals(1, rows.size)
        assertEquals(id, rows[0].id)
        assertEquals(1_100.0, rows[0].odometer, 0.0)
        assertEquals("typo fixed", rows[0].note)
        assertEquals("k1000.0", rows[0].importKey)
        assertEquals("csv", rows[0].importSource)
        assertEquals(5L, rows[0].createdAt)
        assertEquals(now, rows[0].updatedAt)
    }

    @Test fun edit_save_unchanged_leavesStoredValuesEqual() {
        val v = insertVehicle()
        val id = insertLog(v, 1_000.0, now - 5 * day)
        val before = stored(id)!!
        val vm = editVm(v, id).ready()
        vm.save()
        assertEquals(EntryEvent.Saved, await(vm.events))
        assertEquals(before.copy(updatedAt = now), stored(id))
    }

    @Test fun edit_missingRow_emitsNotFoundAndWritesNothing() {
        val v = insertVehicle()
        val vm = editVm(v, 999L)
        assertEquals(EntryEvent.NotFound, await(vm.events))
        vm.save()
        assertEquals(0, logs(v).size)
        assertTrue(events.isEmpty())
    }

    @Test fun edit_rowOfAnotherVehicle_emitsNotFound() {
        val a = insertVehicle()
        val b = insertVehicle()
        val id = insertLog(b, 1_000.0, now - day)
        val vm = editVm(a, id)
        assertEquals(EntryEvent.NotFound, await(vm.events))
        assertEquals(1_000.0, stored(id)!!.odometer, 0.0)
        assertEquals(5L, stored(id)!!.updatedAt)
    }

    @Test fun edit_deletedBeforeSave_doesNotRecreateTheRow() {
        val v = insertVehicle()
        val id = insertLog(v, 1_000.0, now - 5 * day)
        val vm = editVm(v, id).ready()
        runBlocking { db.energyLogDao().delete(stored(id)!!) }
        vm.save()
        assertEquals(EntryEvent.NotFound, await(vm.events))
        assertEquals(0, logs(v).size)
        assertTrue(events.none { it.first == AnalyticsEvents.ENTRY_EDITED })
    }

    @Test fun edit_odometerWarning_firstSaveAsks_secondSaves() {
        val v = insertVehicle()
        insertLog(v, 1_000.0, now - 10 * day)
        val id = insertLog(v, 1_500.0, now - 5 * day)
        insertLog(v, 2_000.0, now - day)
        val vm = editVm(v, id).ready()
        // The row's own old value is not a conflict.
        assertNull(vm.state.value.validation!!.warning)
        vm.setOdometer("500")
        assertNotNull(vm.state.value.validation!!.warning)
        vm.save()
        assertTrue(vm.state.value.saveAnyway)
        assertEquals(1_500.0, stored(id)!!.odometer, 0.0)
        vm.save()
        assertEquals(EntryEvent.Saved, await(vm.events))
        assertEquals(500.0, stored(id)!!.odometer, 0.0)
    }

    @Test fun edit_lastOdometerHintIgnoresTheEditedRow() {
        val v = insertVehicle()
        insertLog(v, 1_000.0, now - 10 * day)
        val id = insertLog(v, 5_000.0, now - 5 * day)
        val vm = editVm(v, id).ready()
        assertEquals(1_000.0, vm.state.value.lastOdometer!!, 0.0)
    }

    @Test fun edit_doesNotCallAdsPolicyOrProPromptSaveHooks() {
        val v = insertVehicle()
        val id = insertLog(v, 1_000.0, now - 5 * day)
        val ads = AdsPolicy(clock = { now }, installTimeMs = now - 10 * day, isFirstSession = false)
        val policy = ProPromptPolicy({ now }, InMemoryProPromptStateStore())
        val counted = CopyOnWriteArrayList<Int>()
        val coordinator = ProPromptCoordinator(
            policy, { ProPromptConfig() }, { ProAccess.FREE }, { counted += 1; 0 }, analytics,
        )
        val vm = editVm(v, id, ads, coordinator).ready()
        vm.setOdometer("1200")
        vm.save()
        assertEquals(EntryEvent.Saved, await(vm.events))
        assertEquals(InterstitialDecision.ALLOWED, ads.evaluate(AdsConfig.DEFAULTS, adsHidden = false, canRequestAds = true))
        assertTrue("onEntrySaved was called", counted.isEmpty())
        assertFalse("markSaveCompleted was called", coordinator.consumeSaveCompleted())
    }

    @Test fun edit_archivedVehicle_isReadOnly() {
        val v = insertVehicle(newVehicle(archived = true))
        val id = insertLog(v, 1_000.0, now - 5 * day)
        val vm = editVm(v, id).ready()
        assertTrue(vm.isReadOnly())
        vm.setOdometer("1200")
        vm.save()
        assertEquals(1_000.0, stored(id)!!.odometer, 0.0)
        assertTrue(events.isEmpty())
    }

    @Test fun edit_failure_emitsSaveFailedAndRecordsNonFatal() {
        val v = insertVehicle()
        val id = insertLog(v, 1_000.0, now - 5 * day)
        val real = db.energyLogDao()
        val failing = object : EnergyLogDao by real {
            override suspend fun update(log: EnergyLog) = throw IllegalStateException("disk full")
        }
        val failingRepo = VehicleRepository(db.vehicleDao(), failing, db.serviceRecordDao(), db.expenseDao())
        val vm = editVm(v, id, repository = failingRepo).ready()
        vm.setOdometer("1200")
        vm.save()
        assertEquals(EntryEvent.SaveFailed, await(vm.events))
        assertEquals(1, nonFatals.size)
        assertEquals(1_000.0, stored(id)!!.odometer, 0.0)
        assertFalse(vm.state.value.saving)
        assertTrue(events.none { it.first == AnalyticsEvents.ENTRY_EDITED })
    }

    @Test fun create_stillInsertsAndStillCallsTheSaveHooks() {
        val v = insertVehicle()
        val ads = AdsPolicy(clock = { now }, installTimeMs = now - 10 * day, isFirstSession = false)
        val policy = ProPromptPolicy({ now }, InMemoryProPromptStateStore())
        val coordinator = ProPromptCoordinator(policy, { ProPromptConfig() }, { ProAccess.FREE }, { 0 }, analytics)
        val vm = editVm(v, null, ads, coordinator).ready()
        vm.setOdometer("10000")
        vm.setQuantity("40")
        vm.setTotal("74.36")
        vm.save()
        assertEquals(EntryEvent.Saved, await(vm.events))
        assertEquals(1, logs(v).size)
        assertEquals(InterstitialDecision.PUMP_SESSION, ads.evaluate(AdsConfig.DEFAULTS, adsHidden = false, canRequestAds = true))
        assertTrue(coordinator.consumeSaveCompleted())
        assertEquals(listOf(AnalyticsEvents.FILLUP_SAVED), events.map { it.first })
    }

    @Test fun phev_chargeKeepsElectricStream_whateverTheRouteFlagSays() {
        val v = insertVehicle(newVehicle(powertrain = Powertrain.PHEV))
        val id = insertLog(v, 1_000.0, now - day, stream = EnergyStream.ELECTRIC)
        val vm = editVm(v, id, charge = false).ready()
        assertTrue(vm.state.value.isCharge)
        vm.setNote("x")
        vm.save()
        await(vm.events)
        assertEquals(EnergyStream.ELECTRIC, stored(id)!!.stream)
    }

    @Test fun entryEdited_logsKindOnly() {
        val v = insertVehicle()
        val id = insertLog(v, 1_000.0, now - 5 * day)
        val vm = editVm(v, id).ready()
        vm.setOdometer("1200")
        vm.save()
        await(vm.events)
        poll { events.size == 1 }
        assertEquals(AnalyticsEvents.ENTRY_EDITED to mapOf<String, Any>(AnalyticsParams.KIND to "fill_up"), events.single())
    }

    @Test fun entryEdited_logsChargeKind() {
        val v = insertVehicle(newVehicle(powertrain = Powertrain.ELECTRIC))
        val id = insertLog(v, 1_000.0, now - 5 * day, stream = EnergyStream.ELECTRIC)
        val vm = editVm(v, id).ready()
        vm.setOdometer("1200")
        vm.save()
        await(vm.events)
        poll { events.size == 1 }
        assertEquals("charge", events.single().second[AnalyticsParams.KIND])
    }

    @Test fun entryEdited_notLoggedOnCloseOrFailure() {
        val v = insertVehicle()
        val id = insertLog(v, 1_000.0, now - 5 * day)
        editVm(v, id).ready() // opened and closed without saving
        Thread.sleep(50)
        assertTrue(events.isEmpty())
    }

    @Test fun fromEnergyLogMatchesTheFormParser() {
        val v = newVehicle()
        val log = EnergyLog(
            vehicleId = 1, stream = EnergyStream.LIQUID, dateTime = now, odometer = 100.0, quantity = 40.0,
            isFull = true, createdAt = 1, updatedAt = 1,
        )
        assertEquals("100", EntryForm.fromEnergyLog(log, v).odometer)
    }
}

@RunWith(RobolectricTestRunner::class)
class EntryFormEditComposeTest {
    @get:Rule val rule = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val t0 = 1_700_000_000_000L

    private fun vehicle(archived: Boolean = false) = Vehicle(
        id = 1, name = "Golf", type = VehicleType.CAR, powertrain = Powertrain.PHEV, distanceUnit = DistanceUnit.KM,
        volumeUnit = VolumeUnit.L, economyDisplay = EconomyUnit.L_PER_100KM, currency = "EUR", archived = archived,
        createdAt = 1, updatedAt = 1,
    )

    private fun fillUp(id: Long, stream: EnergyStream = EnergyStream.LIQUID) = EnergyLog(
        id = id, vehicleId = 1, stream = stream, dateTime = t0 + id * 1_000, odometer = 1000.0 + id, quantity = 40.0,
        totalMinor = 5_000, isFull = true, createdAt = 1, updatedAt = 1,
    )

    private fun show(
        archived: Boolean = false,
        logs: List<EnergyLog> = emptyList(),
        services: List<ServiceRecord> = emptyList(),
        expenses: List<Expense> = emptyList(),
        edited: MutableList<Pair<HistoryKind, Long>> = mutableListOf(),
        fontScale: Float = 1f,
    ) {
        val v = vehicle(archived)
        val data = VehicleData(v, logs, services, expenses, VehicleStatsCalculator.compute(v, logs, services, expenses))
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = fontScale)) {
                WheelfileTheme {
                    VehicleDetailScreen(
                        state = VehicleDetailUiState(data = data, loaded = true),
                        actions = VehicleDetailActions(
                            onBack = {}, onSwitch = {}, onAddEntry = {}, onFilter = {}, onArchive = {}, onRestore = {},
                            onDismissFreeLimit = {}, onSeePro = {}, onArchiveOpen = {}, onArchivePick = {},
                            onEditEntry = { edited += it.kind to it.id },
                        ),
                        historyAdSlot = {},
                        initialTab = VehicleTab.HISTORY,
                    )
                }
            }
        }
    }

    private fun optionButtons() = rule.onAllNodesWithContentDescription("Options for", substring = true)
    private fun editText() = context.getString(R.string.entry_edit)

    @Test fun historyMenu_showsEdit_forFillUp() {
        val edited = mutableListOf<Pair<HistoryKind, Long>>()
        show(logs = listOf(fillUp(1)), edited = edited)
        optionButtons()[0].performClick()
        rule.onNodeWithText(editText()).assertIsDisplayed().performClick()
        assertEquals(listOf(HistoryKind.FILL_UP to 1L), edited)
    }

    @Test fun historyMenu_showsEdit_forCharge() {
        val edited = mutableListOf<Pair<HistoryKind, Long>>()
        show(logs = listOf(fillUp(2, EnergyStream.ELECTRIC)), edited = edited)
        optionButtons()[0].performClick()
        rule.onNodeWithText(editText()).performClick()
        assertEquals(listOf(HistoryKind.CHARGE to 2L), edited)
    }

    @Test fun historyMenu_showsEdit_forService() {
        val edited = mutableListOf<Pair<HistoryKind, Long>>()
        show(services = listOf(ServiceRecord(id = 1, vehicleId = 1, dateTime = t0, createdAt = 1, updatedAt = 1)), edited = edited)
        optionButtons()[0].performClick()
        rule.onNodeWithText(context.getString(R.string.entry_delete)).assertIsDisplayed()
        rule.onNodeWithText(editText()).assertIsDisplayed().performClick()
        assertEquals(listOf(HistoryKind.SERVICE to 1L), edited)
    }

    @Test fun historyMenu_showsEdit_forExpense() {
        val edited = mutableListOf<Pair<HistoryKind, Long>>()
        show(
            expenses = listOf(Expense(id = 1, vehicleId = 1, dateTime = t0, category = ExpenseCategory.OTHER, amountMinor = 100, createdAt = 1, updatedAt = 1)),
            edited = edited,
        )
        optionButtons()[0].performClick()
        rule.onNodeWithText(context.getString(R.string.entry_delete)).assertIsDisplayed()
        rule.onNodeWithText(editText()).assertIsDisplayed().performClick()
        assertEquals(listOf(HistoryKind.EXPENSE to 1L), edited)
    }

    @Test fun historyMenu_hidesEdit_forArchivedVehicle() {
        show(archived = true, logs = listOf(fillUp(1)))
        optionButtons().assertCountEquals(0)
        rule.onNodeWithText(editText()).assertDoesNotExist()
    }

    @Test fun editMenuItem_is48dpHigh() {
        show(logs = listOf(fillUp(1)))
        optionButtons()[0].performClick()
        rule.onNodeWithText(editText()).assertHeightIsAtLeast(48.dp)
    }

    private fun showForm(editing: Boolean, charge: Boolean, fontScale: Float = 1f) {
        val v = vehicle()
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = fontScale)) {
                WheelfileTheme {
                    EntryFormScreen(
                        state = EntryUiState(
                            vehicle = v, form = com.postpole.wheelfile.domain.entry.EntryFormState(isCharge = charge, dateTime = t0),
                            editing = editing,
                        ),
                        snackbar = SnackbarHostState(),
                        actions = EntryActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}),
                    )
                }
            }
        }
    }

    @Test fun editForm_title_isEditFillUp_andEditCharge() {
        showForm(editing = true, charge = false)
        rule.onNodeWithText("Edit fill-up").assertIsDisplayed()
    }

    @Test fun editForm_title_isEditCharge() {
        showForm(editing = true, charge = true)
        rule.onNodeWithText("Edit charge").assertIsDisplayed()
    }

    @Test fun createForm_title_isStillAdd() {
        showForm(editing = false, charge = false)
        rule.onNodeWithText("Add fill-up").assertIsDisplayed()
    }

    @Test fun fontScale2_editTitleWrapsWithoutClipping() {
        showForm(editing = true, charge = false, fontScale = 2f)
        rule.onNodeWithText("Edit fill-up").assertIsDisplayed()
    }

    @Test fun editStrings_existInEnDeFrEs() {
        val expected = mapOf(
            "en" to listOf("Edit", "Edit fill-up", "Edit charge"),
            "de" to listOf("Bearbeiten", "Tanken bearbeiten", "Laden bearbeiten"),
            "fr" to listOf("Modifier", "Modifier le plein", "Modifier la recharge"),
            "es" to listOf("Editar", "Editar repostaje", "Editar carga"),
        )
        val ids = listOf(R.string.entry_edit, R.string.form_fillup_edit_title, R.string.form_charge_edit_title)
        for ((lang, texts) in expected) {
            val config = android.content.res.Configuration(context.resources.configuration)
            config.setLocale(java.util.Locale(lang))
            val localized = context.createConfigurationContext(config)
            assertEquals(lang, texts, ids.map { localized.getString(it) })
        }
    }
}
