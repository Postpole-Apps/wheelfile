package com.postpole.wheelfile.ui

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.postpole.wheelfile.DbRule
import com.postpole.wheelfile.MainDispatcherRule
import com.postpole.wheelfile.ads.AdsConfig
import com.postpole.wheelfile.ads.AdsPolicy
import com.postpole.wheelfile.ads.InMemoryProPromptStateStore
import com.postpole.wheelfile.ads.InterstitialDecision
import com.postpole.wheelfile.ads.ProAccess
import com.postpole.wheelfile.ads.ProPromptConfig
import com.postpole.wheelfile.ads.ProPromptCoordinator
import com.postpole.wheelfile.ads.ProPromptPolicy
import com.postpole.wheelfile.analytics.Analytics
import com.postpole.wheelfile.analytics.AnalyticsEvents
import com.postpole.wheelfile.data.AppDatabase
import com.postpole.wheelfile.data.ReminderRepository
import com.postpole.wheelfile.data.RoomTransactor
import com.postpole.wheelfile.data.SettingsRepository
import com.postpole.wheelfile.data.attachments.AttachmentStore
import com.postpole.wheelfile.data.attachments.SourceOpener
import com.postpole.wheelfile.data.db.DistanceUnit
import com.postpole.wheelfile.data.db.EconomyUnit
import com.postpole.wheelfile.data.db.Expense
import com.postpole.wheelfile.data.db.ExpenseCategory
import com.postpole.wheelfile.data.db.OwnerType
import com.postpole.wheelfile.data.db.Powertrain
import com.postpole.wheelfile.data.db.ServiceRecord
import com.postpole.wheelfile.data.db.Vehicle
import com.postpole.wheelfile.data.db.VehicleType
import com.postpole.wheelfile.data.db.VolumeUnit
import com.postpole.wheelfile.domain.entry.RecordKind
import com.postpole.wheelfile.mainAndRules
import com.postpole.wheelfile.ui.entry.RecordEvent
import com.postpole.wheelfile.ui.entry.RecordFormScreen
import com.postpole.wheelfile.ui.entry.RecordFormViewModel
import com.postpole.wheelfile.ui.theme.WheelfileTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayInputStream
import java.io.File
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList

/** Editing a service or an expense from History: the real view model on an in-memory database. */
@RunWith(RobolectricTestRunner::class)
class RecordFormEditViewModelTest {
    private val main = MainDispatcherRule()
    private val temp = TemporaryFolder()
    private val dbRule = DbRule()
    private var db: AppDatabase by dbRule
    private val compose = createComposeRule()

    @get:Rule val chain: RuleChain = mainAndRules(main, temp, dbRule, compose)

    private val now = 1_700_000_000_000L
    private val day = 24L * 60 * 60 * 1000
    private val events = CopyOnWriteArrayList<String>()
    private val analytics = object : Analytics {
        override fun logEvent(name: String, params: Map<String, Any>) {
            events += name
        }

        override fun setUserProperty(name: String, value: String?) = Unit
        override fun logScreenView(screenName: String) = Unit
        override fun recordNonFatal(throwable: Throwable) = Unit
    }

    private lateinit var settings: SettingsRepository
    private lateinit var store: AttachmentStore
    private var vehicleId = 0L

    private val ads = AdsPolicy(clock = { now }, installTimeMs = now - 10 * day, isFirstSession = false)
    private val counted = CopyOnWriteArrayList<Int>()
    private val coordinator = ProPromptCoordinator(
        ProPromptPolicy({ now }, InMemoryProPromptStateStore()),
        { ProPromptConfig() },
        { ProAccess.FREE },
        {
            counted += 1
            0
        },
        analytics,
    )

    @Before
    fun setUp() {
        Locale.setDefault(Locale.US)
        db = dbRule.inMemory()
        settings = SettingsRepository(
            PreferenceDataStoreFactory.create(scope = CoroutineScope(main.dispatcher)) { File(temp.newFolder(), "s.preferences_pb") },
        )
        store = AttachmentStore(
            dir = File(temp.newFolder(), "attachments"), dao = db.attachmentDao(),
            opener = SourceOpener { ByteArrayInputStream("bytes".toByteArray()) },
            mimeOf = { "image/jpeg" }, isPro = { false }, clock = { now },
        )
        vehicleId = runBlocking {
            db.vehicleDao().insert(
                Vehicle(
                    name = "Golf", type = VehicleType.CAR, powertrain = Powertrain.PETROL, distanceUnit = DistanceUnit.KM,
                    volumeUnit = VolumeUnit.L, economyDisplay = EconomyUnit.L_PER_100KM, currency = "EUR",
                    createdAt = 1, updatedAt = 1,
                ),
            )
        }
    }

    private fun vm(kind: RecordKind, recordId: Long?, vehicle: Long = vehicleId) = RecordFormViewModel(
        vehicles = db.vehicleDao(), services = db.serviceRecordDao(), expenses = db.expenseDao(),
        reminders = ReminderRepository(db.reminderDao(), db.vehicleDao()), attachmentStore = store,
        attachmentDao = db.attachmentDao(), transactor = RoomTransactor(db), settings = settings, adsPolicy = ads,
        analytics = analytics, isPro = MutableStateFlow(false), vehicleId = vehicle, kind = kind,
        proPrompts = coordinator, clock = { now }, recordId = recordId,
    )

    private fun <T> await(flow: Flow<T>, predicate: (T) -> Boolean = { true }): T =
        runBlocking { withTimeout(10_000) { flow.first(predicate) } }

    private fun RecordFormViewModel.ready(): RecordFormViewModel {
        await(state) { it.vehicle != null }
        return this
    }

    private fun insertService() = runBlocking {
        db.serviceRecordDao().insert(
            ServiceRecord(
                vehicleId = vehicleId, dateTime = now - 5 * day, odometer = 12_000.0, items = listOf("Oil and filter"),
                totalMinor = 12_345, workshop = "Garage", importSource = "csv", importKey = "svc-1", createdAt = 5, updatedAt = 5,
            ),
        )
    }

    private fun insertExpense() = runBlocking {
        db.expenseDao().insert(
            Expense(
                vehicleId = vehicleId, dateTime = now - 3 * day, category = ExpenseCategory.OTHER, amountMinor = 4_250,
                createdAt = 5, updatedAt = 5,
            ),
        )
    }

    private fun services() = runBlocking { db.serviceRecordDao().getForVehicle(vehicleId) }
    private fun expenses() = runBlocking { db.expenseDao().getForVehicle(vehicleId) }
    private val saved = RecordEvent.Saved(promptNotifications = false)

    @Test fun editService_savesInPlace_sameIdSameCount() {
        val id = insertService()
        val vm = vm(RecordKind.SERVICE, id).ready()
        assertTrue(vm.state.value.editing)
        vm.setWorkshop("Better garage")
        vm.save()
        assertEquals(saved, await(vm.events))
        val rows = services()
        assertEquals(1, rows.size)
        assertEquals(id, rows[0].id)
        assertEquals("Better garage", rows[0].workshop)
        assertEquals(12_345L, rows[0].totalMinor)
        assertEquals("svc-1", rows[0].importKey)
        assertEquals(5L, rows[0].createdAt)
        assertEquals(now, rows[0].updatedAt)
    }

    @Test fun editExpense_savesInPlace_sameIdSameCount() {
        val id = insertExpense()
        val vm = vm(RecordKind.EXPENSE, id).ready()
        vm.setCost("50.00")
        vm.save()
        assertEquals(saved, await(vm.events))
        val rows = expenses()
        assertEquals(1, rows.size)
        assertEquals(id, rows[0].id)
        assertEquals(5_000L, rows[0].amountMinor)
    }

    @Test fun editService_missingId_emitsNotFoundAndWritesNothing() {
        val vm = vm(RecordKind.SERVICE, 999L)
        assertEquals(RecordEvent.NotFound, await(vm.events))
        vm.save()
        assertEquals(0, services().size)
        assertTrue(events.isEmpty())
    }

    @Test fun editExpense_missingId_emitsNotFound() {
        val vm = vm(RecordKind.EXPENSE, 999L)
        assertEquals(RecordEvent.NotFound, await(vm.events))
        assertEquals(0, expenses().size)
    }

    @Test fun editService_ofAnotherVehicle_emitsNotFound() {
        val id = insertService()
        val other = runBlocking {
            db.vehicleDao().insert(db.vehicleDao().get(vehicleId)!!.copy(id = 0, name = "Polo"))
        }
        val vm = vm(RecordKind.SERVICE, id, vehicle = other)
        assertEquals(RecordEvent.NotFound, await(vm.events))
        assertEquals("Garage", services().single().workshop)
    }

    @Test fun editService_createsNoReminder_noAds_noProPrompt() {
        val id = insertService()
        val vm = vm(RecordKind.SERVICE, id).ready()
        assertFalse(vm.state.value.form.createReminder)
        vm.setNote("edited")
        vm.save()
        assertEquals(saved, await(vm.events))
        assertEquals(0, runBlocking { db.reminderDao().getAll() }.size)
        assertEquals(InterstitialDecision.ALLOWED, ads.evaluate(AdsConfig.DEFAULTS, adsHidden = false, canRequestAds = true))
        assertTrue("onEntrySaved was called", counted.isEmpty())
        assertFalse(coordinator.consumeSaveCompleted())
        assertTrue(events.none { it == AnalyticsEvents.SERVICE_SAVED || it == AnalyticsEvents.REMINDER_CREATED })
        assertTrue(events.contains(AnalyticsEvents.ENTRY_EDITED))
    }

    @Test fun editService_attachmentsSurvive_andNewOnesJoinTheSameOwner() {
        val id = insertService()
        runBlocking { store.add("src", OwnerType.SERVICE, id) }
        val vm = vm(RecordKind.SERVICE, id).ready()
        vm.setNote("edited")
        vm.save()
        assertEquals(saved, await(vm.events))
        assertEquals(1, runBlocking { db.attachmentDao().getForOwner(OwnerType.SERVICE, id) }.size)

        val vm2 = vm(RecordKind.SERVICE, id).ready()
        vm2.addAttachment("src")
        await(vm2.state) { it.attachments.size == 1 }
        vm2.save()
        await(vm2.events)
        assertEquals(2, runBlocking { db.attachmentDao().getForOwner(OwnerType.SERVICE, id) }.size)
        assertEquals(1, services().size)
    }

    @Test fun createMode_stillInserts() {
        val vm = vm(RecordKind.EXPENSE, null).ready()
        vm.setCategory(ExpenseCategory.OTHER)
        vm.setCost("10.00")
        vm.save()
        assertEquals(RecordEvent.Saved(promptNotifications = false), await(vm.events))
        assertEquals(1, expenses().size)
        assertTrue(events.contains(AnalyticsEvents.EXPENSE_SAVED))
    }

    private fun showForm(vm: RecordFormViewModel) = compose.setContent {
        val state by vm.state.collectAsState()
        WheelfileTheme { RecordFormScreen(state, SnackbarHostState(), vm, {}) }
    }

    @Test fun editServiceForm_opensPrefilled_withEditTitle() {
        val id = insertService()
        val vm = vm(RecordKind.SERVICE, id)
        await(vm.state) { it.editing && it.form.workshop == "Garage" }
        showForm(vm)
        compose.onNodeWithText("Edit service").assertIsDisplayed()
        compose.onNode(hasText("Garage", substring = true) and hasSetTextAction()).performScrollTo().assertIsDisplayed()
    }

    @Test fun editExpenseForm_opensPrefilled_withEditTitle() {
        val id = insertExpense()
        val vm = vm(RecordKind.EXPENSE, id)
        await(vm.state) { it.editing && it.form.cost.isNotEmpty() }
        showForm(vm)
        compose.onNodeWithText("Edit expense").assertIsDisplayed()
        compose.onNode(hasText("42.5", substring = true) and hasSetTextAction()).performScrollTo().assertIsDisplayed()
    }

    @Test fun addForm_keepsAddTitle() {
        val vm = vm(RecordKind.SERVICE, null).ready()
        showForm(vm)
        compose.onNodeWithText("Add service").assertIsDisplayed()
    }
}
