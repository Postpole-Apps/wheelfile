package com.postpole.wheelfile.ui.reminder

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.postpole.wheelfile.ads.AdsPolicy
import com.postpole.wheelfile.analytics.NoOpAnalytics
import com.postpole.wheelfile.data.AppDatabase
import com.postpole.wheelfile.data.ReminderRepository
import com.postpole.wheelfile.data.RoomTransactor
import com.postpole.wheelfile.data.SettingsRepository
import com.postpole.wheelfile.data.attachments.AttachmentStore
import com.postpole.wheelfile.data.attachments.SourceOpener
import com.postpole.wheelfile.data.db.DistanceUnit
import com.postpole.wheelfile.data.db.EconomyUnit
import com.postpole.wheelfile.data.db.Powertrain
import com.postpole.wheelfile.data.db.Vehicle
import com.postpole.wheelfile.data.db.VehicleType
import com.postpole.wheelfile.data.db.VolumeUnit
import com.postpole.wheelfile.domain.entry.RecordKind
import com.postpole.wheelfile.ui.entry.RecordEvent
import com.postpole.wheelfile.ui.entry.RecordFormViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.FileInputStream

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ReminderLeadDefaultTest {
    private val dispatcher = UnconfinedTestDispatcher()

    @get:Rule(order = MAIN_RULE_ORDER) val mainRule = MainDispatcherRule(dispatcher)
    @get:Rule(order = DB_RULE_ORDER) val dbRule = CloseAfter { if (::db.isInitialized) db.close() }
    @get:Rule(order = INNER_RULE_ORDER) val temp = TemporaryFolder()
    private lateinit var db: AppDatabase
    private lateinit var settings: SettingsRepository
    private var vehicleId = 0L
    private val now = 1_700_000_000_000L

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        settings = SettingsRepository(
            PreferenceDataStoreFactory.create(scope = CoroutineScope(dispatcher)) { File(temp.newFolder(), "s.preferences_pb") },
        )
        vehicleId = runBlocking {
            db.vehicleDao().insert(
                Vehicle(
                    name = "Car", type = VehicleType.CAR, powertrain = Powertrain.PETROL, distanceUnit = DistanceUnit.KM,
                    volumeUnit = VolumeUnit.L, economyDisplay = EconomyUnit.L_PER_100KM, currency = "EUR",
                    createdAt = 1, updatedAt = 1,
                ),
            )
        }
    }

    private fun reminderVm() = ReminderFormViewModel(
        ReminderRepository(db.reminderDao(), db.vehicleDao()), db.vehicleDao(), settings, NoOpAnalytics, vehicleId, { now },
    )

    private fun recordVm(): RecordFormViewModel {
        val store = AttachmentStore(
            dir = File(temp.newFolder(), "attachments"),
            dao = db.attachmentDao(),
            opener = SourceOpener { path -> File(path).takeIf { it.exists() }?.let { FileInputStream(it) } },
            mimeOf = { "image/jpeg" },
            isPro = { false },
            clock = { now },
        )
        return RecordFormViewModel(
            vehicles = db.vehicleDao(), services = db.serviceRecordDao(), expenses = db.expenseDao(),
            reminders = ReminderRepository(db.reminderDao(), db.vehicleDao()), attachmentStore = store,
            attachmentDao = db.attachmentDao(), transactor = RoomTransactor(db), settings = settings,
            adsPolicy = AdsPolicy(clock = { now }, installTimeMs = now, isFirstSession = false),
            analytics = NoOpAnalytics, isPro = MutableStateFlow(false), vehicleId = vehicleId, kind = RecordKind.SERVICE,
            clock = { now },
        )
    }

    @Test
    fun newReminderUsesSettingLeadDays_7() {
        runBlocking { settings.setDefaultReminderLeadDays(7) }
        val vm = reminderVm()
        assertEquals(7, runBlocking { withTimeout(10_000) { vm.state.first { it.form.leadDays == 7 } } }.form.leadDays)
    }

    @Test
    fun newReminderWithNothingSetUses14() {
        assertEquals(14, reminderVm().state.value.form.leadDays)
    }

    @Test
    fun newReminderCanUseOnTheDay_0() {
        runBlocking { settings.setDefaultReminderLeadDays(0) }
        val vm = reminderVm()
        assertEquals(0, runBlocking { withTimeout(10_000) { vm.state.first { it.form.leadDays == 0 } } }.form.leadDays)
    }

    @Test
    fun editingReminderKeepsStoredLeadDays() {
        // The reminder form only creates reminders; a lead time the user picked is never replaced by the default,
        // and a saved reminder keeps the value it was saved with when the setting changes later.
        runBlocking { settings.setDefaultReminderLeadDays(7) }
        val vm = reminderVm()
        runBlocking { withTimeout(10_000) { vm.state.first { it.vehicle != null } } }
        vm.setLeadDays(1)
        vm.setTitle("Insurance")
        vm.setDueDate(now + 86_400_000L * 60)
        vm.save()
        runBlocking { withTimeout(10_000) { vm.events.first() } }
        runBlocking { settings.setDefaultReminderLeadDays(30) }
        assertEquals(listOf(1), runBlocking { db.reminderDao().getAll() }.map { it.leadDays })
    }

    @Test
    fun postServiceReminderUsesSettingLeadDays_30() {
        runBlocking { settings.setDefaultReminderLeadDays(30) }
        val vm = recordVm()
        runBlocking { withTimeout(10_000) { vm.state.first { it.vehicle != null } } }
        vm.toggleItem("Oil change")
        vm.setOdometer("50000") // the default distance interval needs a starting odometer
        vm.setCreateReminder(true)
        vm.save()
        val event = runBlocking { withTimeout(10_000) { vm.events.first() } }
        assertEquals(RecordEvent.Saved::class, event::class)
        assertEquals(listOf(30), runBlocking { db.reminderDao().getAll() }.map { it.leadDays })
    }

    @Test
    fun postServiceReminderOnTheDay_0() {
        runBlocking { settings.setDefaultReminderLeadDays(0) }
        val vm = recordVm()
        runBlocking { withTimeout(10_000) { vm.state.first { it.vehicle != null } } }
        vm.toggleItem("Oil change")
        vm.setOdometer("50000")
        vm.setCreateReminder(true)
        vm.save()
        runBlocking { withTimeout(10_000) { vm.events.first() } }
        assertEquals(listOf(0), runBlocking { db.reminderDao().getAll() }.map { it.leadDays })
    }
}
