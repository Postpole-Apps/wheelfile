package com.postpole.wheelfile.ui

import android.app.Activity
import android.content.Context
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.text.input.ImeAction
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.postpole.wheelfile.ads.AdsPolicy
import com.postpole.wheelfile.analytics.Analytics
import com.postpole.wheelfile.analytics.AnalyticsEvents
import com.postpole.wheelfile.analytics.NoOpAnalytics
import com.postpole.wheelfile.billing.BillingGateway
import com.postpole.wheelfile.billing.BillingRepository
import com.postpole.wheelfile.billing.OwnedPurchase
import com.postpole.wheelfile.billing.ProductResult
import com.postpole.wheelfile.billing.PurchaseUpdate
import com.postpole.wheelfile.data.AppDatabase
import com.postpole.wheelfile.data.DocumentRepository
import com.postpole.wheelfile.data.ReminderRepository
import com.postpole.wheelfile.data.RoomTransactor
import com.postpole.wheelfile.data.SettingsRepository
import com.postpole.wheelfile.data.Transactor
import com.postpole.wheelfile.data.VehicleRepository
import com.postpole.wheelfile.data.attachments.AttachmentStore
import com.postpole.wheelfile.data.attachments.SourceOpener
import com.postpole.wheelfile.data.db.DistanceUnit
import com.postpole.wheelfile.data.db.EconomyUnit
import com.postpole.wheelfile.data.db.Powertrain
import com.postpole.wheelfile.data.db.ReminderKind
import com.postpole.wheelfile.data.db.Vehicle
import com.postpole.wheelfile.data.db.VehicleType
import com.postpole.wheelfile.data.db.VolumeUnit
import com.postpole.wheelfile.domain.entry.RecordKind
import com.postpole.wheelfile.ui.document.DocumentFormScreen
import com.postpole.wheelfile.ui.document.DocumentFormViewModel
import com.postpole.wheelfile.ui.entry.RecordFormScreen
import com.postpole.wheelfile.ui.entry.RecordFormViewModel
import com.postpole.wheelfile.ui.reminder.ReminderFormRoute
import com.postpole.wheelfile.ui.reminder.ReminderFormViewModel
import com.postpole.wheelfile.ui.theme.WheelfileTheme
import com.postpole.wheelfile.ui.vehicle.AddVehicleScreen
import com.postpole.wheelfile.ui.vehicle.AddVehicleStep
import com.postpole.wheelfile.ui.vehicle.AddVehicleViewModel
import com.postpole.wheelfile.ui.vehicle.toActions
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import com.postpole.wheelfile.CloseAfter
import com.postpole.wheelfile.DB_RULE_ORDER
import com.postpole.wheelfile.INNER_RULE_ORDER
import com.postpole.wheelfile.MAIN_RULE_ORDER
import com.postpole.wheelfile.MainDispatcherRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayInputStream
import java.io.File
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Last-field wiring of the service, expense, reminder, document and add-vehicle forms: Done on the last single-line
 * field (and Ctrl+Enter) runs the same action as the form's button. Real view models on an in-memory database.
 */
@OptIn(ExperimentalCoroutinesApi::class, ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
class OtherFormsKeyboardTest {
    @get:Rule(order = MAIN_RULE_ORDER) val mainRule = MainDispatcherRule()
    @get:Rule(order = DB_RULE_ORDER) val dbRule = CloseAfter { if (::db.isInitialized) db.close() }
    @get:Rule(order = INNER_RULE_ORDER) val rule = createComposeRule()
    @get:Rule(order = INNER_RULE_ORDER) val temp = TemporaryFolder()

    private lateinit var db: AppDatabase
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var settings: SettingsRepository
    private lateinit var store: AttachmentStore
    private val now = 1_700_000_000_000L
    private val events = CopyOnWriteArrayList<String>()
    private val analytics = object : Analytics {
        override fun logEvent(name: String, params: Map<String, Any>) {
            events += name
        }

        override fun setUserProperty(name: String, value: String?) = Unit
        override fun logScreenView(screenName: String) = Unit
        override fun recordNonFatal(throwable: Throwable) = Unit
    }

    private val vehicle = Vehicle(
        id = 1, name = "Golf", type = VehicleType.CAR, powertrain = Powertrain.PETROL, distanceUnit = DistanceUnit.KM,
        volumeUnit = VolumeUnit.L, economyDisplay = EconomyUnit.L_PER_100KM, currency = "EUR", createdAt = 1, updatedAt = 1,
    )

    @Before
    fun setUp() {
        Locale.setDefault(Locale.US)
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        store = AttachmentStore(
            dir = File(temp.newFolder("files"), "attachments"), dao = db.attachmentDao(),
            opener = SourceOpener { ByteArrayInputStream(ByteArray(1)) }, mimeOf = { "application/pdf" }, isPro = { false }, clock = { 1L },
        )
        dataStore = PreferenceDataStoreFactory.create(scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)) {
            File(temp.root, "settings.preferences_pb")
        }
        settings = SettingsRepository(dataStore)
        runBlocking { db.vehicleDao().insert(vehicle) }
    }

    private fun hasIme(action: ImeAction) = SemanticsMatcher.expectValue(SemanticsProperties.ImeAction, action)

    private fun field(label: String) = rule.onNode(hasText(label, substring = true) and hasSetTextAction())

    private fun type(node: SemanticsNodeInteraction, text: String) {
        node.performScrollTo().performTextInput(text)
    }

    private fun waitFor(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 10_000
        while (!condition() && System.currentTimeMillis() < deadline) {
            rule.waitForIdle()
            Thread.sleep(10)
        }
        assertTrue("condition not met in time", condition())
    }

    private fun count(event: String) = events.count { it == event }

    private fun ctrlEnter(node: SemanticsNodeInteraction) {
        node.performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(Key.Enter) } }
    }

    // ---- Service and expense ----

    private fun recordVm(kind: RecordKind, transactor: Transactor = RoomTransactor(db)) = RecordFormViewModel(
        vehicles = db.vehicleDao(), services = db.serviceRecordDao(), expenses = db.expenseDao(),
        reminders = ReminderRepository(db.reminderDao(), db.vehicleDao()), attachmentStore = store,
        attachmentDao = db.attachmentDao(), transactor = transactor, settings = settings,
        adsPolicy = AdsPolicy(clock = { now }, installTimeMs = now, isFirstSession = false), analytics = analytics,
        isPro = MutableStateFlow(false), vehicleId = 1, kind = kind, clock = { now },
    )

    private fun showRecord(kind: RecordKind, transactor: Transactor = RoomTransactor(db)): RecordFormViewModel {
        val vm = recordVm(kind, transactor)
        runBlocking { withTimeout(10_000) { vm.state.first { it.vehicle != null } } }
        rule.setContent {
            val state by vm.state.collectAsState()
            WheelfileTheme { RecordFormScreen(state, SnackbarHostState(), vm, {}) }
        }
        return vm
    }

    @Test fun recordForm_service_doneOnWorkshopSaves_once() {
        showRecord(RecordKind.SERVICE)
        rule.onNodeWithText("Oil and filter").performScrollTo().performClick()
        field("Odometer (").assert(hasIme(ImeAction.Next))
        field("Workshop").assert(hasIme(ImeAction.Done))
        type(field("Workshop"), "Garage")
        field("Workshop").performImeAction()
        waitFor { count(AnalyticsEvents.SERVICE_SAVED) == 1 }
        assertEquals(1, runBlocking { db.serviceRecordDao().countAll() })
        assertEquals(1, count(AnalyticsEvents.SERVICE_SAVED))
        assertEquals(0, count(AnalyticsEvents.REMINDER_CREATED))
    }

    @Test fun recordForm_service_withReminder_workshopIsNext_reminderDistanceIsDoneAndSaves() {
        showRecord(RecordKind.SERVICE)
        rule.onNodeWithText("Oil and filter").performScrollTo().performClick()
        rule.onNodeWithText("Create next reminder from this").performScrollTo().performClick()
        field("Workshop").assert(hasIme(ImeAction.Next))
        field("Repeat after").assert(hasIme(ImeAction.Next))
        field("Or after (").assert(hasIme(ImeAction.Done))
        // A distance interval needs a starting odometer reading.
        type(field("Odometer ("), "10000")
        // The field has a default value; typing focuses it and keeps it valid.
        type(field("Or after ("), "5")
        field("Or after (").performImeAction()
        waitFor { count(AnalyticsEvents.SERVICE_SAVED) == 1 }
        assertEquals(1, runBlocking { db.serviceRecordDao().countAll() })
        assertEquals(1, count(AnalyticsEvents.REMINDER_CREATED))
        assertEquals(1, runBlocking { db.reminderDao().getAll().size })
    }

    @Test fun recordForm_expense_doneOnOdometerSaves_once() {
        showRecord(RecordKind.EXPENSE)
        rule.onNodeWithText("Parking").performScrollTo().performClick()
        type(field("Amount ("), "12.50")
        field("Odometer (").assert(hasIme(ImeAction.Done))
        type(field("Odometer ("), "10000")
        field("Odometer (").performImeAction()
        waitFor { count(AnalyticsEvents.EXPENSE_SAVED) == 1 }
        assertEquals(1, runBlocking { db.expenseDao().countAll() })
        assertEquals(1, count(AnalyticsEvents.EXPENSE_SAVED))
    }

    @Test fun recordForm_ctrlEnterSaves_once() {
        showRecord(RecordKind.EXPENSE)
        rule.onNodeWithText("Parking").performScrollTo().performClick()
        type(field("Amount ("), "12.50")
        ctrlEnter(field("Amount ("))
        waitFor { count(AnalyticsEvents.EXPENSE_SAVED) == 1 }
        assertEquals(1, runBlocking { db.expenseDao().countAll() })
    }

    /** A save that is really in flight (the transaction is held open), so a second press has something to collide with. */
    @Test fun recordForm_ctrlEnterTwiceWhileSaving_savesOnce() {
        val gate = CompletableDeferred<Unit>()
        val inner = RoomTransactor(db)
        val gated = object : Transactor {
            override suspend fun <T> run(block: suspend () -> T): T {
                gate.await()
                return inner.run(block)
            }
        }
        val vm = showRecord(RecordKind.EXPENSE, gated)
        rule.onNodeWithText("Parking").performScrollTo().performClick()
        type(field("Amount ("), "12.50")
        ctrlEnter(field("Amount ("))
        rule.waitForIdle()
        assertTrue(vm.state.value.saving)
        ctrlEnter(field("Amount ("))
        ctrlEnter(field("Amount ("))
        assertEquals(0, runBlocking { db.expenseDao().countAll() })
        gate.complete(Unit)
        waitFor { count(AnalyticsEvents.EXPENSE_SAVED) == 1 }
        rule.waitForIdle()
        assertEquals(1, runBlocking { db.expenseDao().countAll() })
        assertEquals(1, count(AnalyticsEvents.EXPENSE_SAVED))
    }

    // ---- Reminder ----

    private fun showReminder(kind: ReminderKind): ReminderFormViewModel {
        val vm = ReminderFormViewModel(
            repo = ReminderRepository(db.reminderDao(), db.vehicleDao()), vehicles = db.vehicleDao(), settings = settings,
            analytics = analytics, vehicleId = 1, clock = { now },
        )
        runBlocking { withTimeout(10_000) { vm.state.first { it.vehicle != null } } }
        vm.setKind(kind)
        rule.setContent { WheelfileTheme { ReminderFormRoute(onClose = {}, viewModel = vm) } }
        return vm
    }

    @Test fun reminderForm_odometerKind_doneOnRepeatDistanceSaves_once() {
        showReminder(ReminderKind.ODOMETER)
        type(field("What is it for?"), "Tyres")
        type(field("Due at odometer ("), "50000")
        field("Due at odometer (").assert(hasIme(ImeAction.Next))
        field("Repeat every (km)").assert(hasIme(ImeAction.Done))
        type(field("Repeat every (km)"), "10000")
        field("Repeat every (km)").performImeAction()
        waitFor { count(AnalyticsEvents.REMINDER_CREATED) == 1 }
        assertEquals(1, runBlocking { db.reminderDao().getAll().size })
    }

    @Test fun reminderForm_dateKind_doneOnRepeatMonthsSaves_once() {
        val vm = showReminder(ReminderKind.DATE)
        vm.setDueDate(now)
        type(field("What is it for?"), "Inspection")
        field("Repeat every (months)").assert(hasIme(ImeAction.Done))
        type(field("Repeat every (months)"), "12")
        field("Repeat every (months)").performImeAction()
        waitFor { count(AnalyticsEvents.REMINDER_CREATED) == 1 }
        assertEquals(1, runBlocking { db.reminderDao().getAll().size })
    }

    @Test fun reminderForm_whicheverFirst_monthsIsNext_distanceIsDone() {
        showReminder(ReminderKind.FIRST_OF)
        field("Repeat every (months)").assert(hasIme(ImeAction.Next))
        field("Repeat every (km)").assert(hasIme(ImeAction.Done))
    }

    @Test fun reminderForm_ctrlEnterSaves_once() {
        val vm = showReminder(ReminderKind.DATE)
        vm.setDueDate(now)
        type(field("What is it for?"), "Inspection")
        ctrlEnter(field("What is it for?"))
        waitFor { count(AnalyticsEvents.REMINDER_CREATED) == 1 }
        assertEquals(1, runBlocking { db.reminderDao().getAll().size })
    }

    // ---- Document ----

    private class IdleGateway : BillingGateway {
        override val updates: Flow<PurchaseUpdate> = MutableSharedFlow()
        override val disconnects: Flow<Unit> = MutableSharedFlow()
        override suspend fun connect() = true
        override suspend fun queryProduct(productId: String): ProductResult = ProductResult.Loaded("$4.99")
        override suspend fun queryPurchases(): List<OwnedPurchase>? = emptyList()
        override fun launchPurchase(activity: Activity, productId: String) = true
        override suspend fun acknowledge(token: String) = true
    }

    private fun showDocument(): DocumentFormViewModel {
        val billing = BillingRepository(
            IdleGateway(), dataStore, CoroutineScope(SupervisorJob() + Dispatchers.Unconfined), log = {}, analytics = NoOpAnalytics,
        )
        val vm = DocumentFormViewModel(
            savedState = SavedStateHandle(mapOf("vehicleId" to 1L)),
            vehicles = db.vehicleDao(),
            documents = DocumentRepository(
                db.vehicleDocumentDao(), db.reminderDao(), db.attachmentDao(), store, RoomTransactor(db),
                com.postpole.wheelfile.data.deleter(db, store),
            ),
            attachmentStore = store, attachmentDao = db.attachmentDao(), settings = settings, analytics = analytics, billing = billing,
        )
        runBlocking { withTimeout(10_000) { vm.state.first { it.loaded } } }
        rule.setContent {
            val state by vm.state.collectAsState()
            WheelfileTheme { DocumentFormScreen(state, SnackbarHostState(), vm, {}) }
        }
        return vm
    }

    @Test fun documentForm_doneOnNumberSaves_once() {
        showDocument()
        type(field("Title"), "Car insurance")
        field("Number (").assert(hasIme(ImeAction.Done))
        type(field("Number ("), "P-123")
        field("Number (").performImeAction()
        waitFor { count(AnalyticsEvents.DOCUMENT_SAVED) == 1 }
        assertEquals(1, runBlocking { db.vehicleDocumentDao().getAll().size })
    }

    @Test fun documentForm_ctrlEnterSaves_once() {
        showDocument()
        type(field("Title"), "Car insurance")
        ctrlEnter(field("Title"))
        waitFor { count(AnalyticsEvents.DOCUMENT_SAVED) == 1 }
        assertEquals(1, runBlocking { db.vehicleDocumentDao().getAll().size })
    }

    // ---- Add vehicle: Done and Ctrl+Enter do what the pinned button does for the step ----

    private fun showAddVehicle(): AddVehicleViewModel {
        val vm = AddVehicleViewModel(
            repo = VehicleRepository(db.vehicleDao(), db.energyLogDao(), db.serviceRecordDao(), db.expenseDao()),
            isPro = { false }, markOnboardingDone = {}, analytics = analytics, locale = Locale.GERMANY, clock = { now },
        )
        rule.setContent {
            val state by vm.state.collectAsState()
            WheelfileTheme { AddVehicleScreen(state, vm.toActions(onClose = {})) }
        }
        return vm
    }

    @Test fun addVehicle_doneOnLastFieldContinuesToNextStep_doesNotSave() {
        val vm = showAddVehicle()
        type(field("Name"), "Clio")
        field("VIN").assert(hasIme(ImeAction.Done))
        type(field("VIN"), "ABC")
        field("VIN").performImeAction()
        waitFor { vm.state.value.step == AddVehicleStep.UNITS }
        // Only the seeded vehicle exists: Done on step 1 is Continue, not Save.
        assertEquals(1, runBlocking { db.vehicleDao().getAll().size })
    }

    @Test fun addVehicle_ctrlEnterDoesWhatContinueDoes() {
        val vm = showAddVehicle()
        type(field("Name"), "Clio")
        ctrlEnter(field("Name"))
        waitFor { vm.state.value.step == AddVehicleStep.UNITS }
        assertEquals(1, runBlocking { db.vehicleDao().getAll().size })
    }
}
