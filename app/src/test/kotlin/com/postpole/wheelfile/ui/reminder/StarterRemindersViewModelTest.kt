package com.postpole.wheelfile.ui.reminder

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.postpole.wheelfile.DbRule
import com.postpole.wheelfile.MainDispatcherRule
import com.postpole.wheelfile.analytics.Analytics
import com.postpole.wheelfile.analytics.AnalyticsEvents
import com.postpole.wheelfile.data.AppDatabase
import com.postpole.wheelfile.data.ReminderRepository
import com.postpole.wheelfile.data.SettingsRepository
import com.postpole.wheelfile.data.db.DistanceUnit
import com.postpole.wheelfile.data.db.EconomyUnit
import com.postpole.wheelfile.data.db.Powertrain
import com.postpole.wheelfile.data.db.Vehicle
import com.postpole.wheelfile.data.db.VehicleType
import com.postpole.wheelfile.data.db.VolumeUnit
import com.postpole.wheelfile.domain.reminder.StarterItem
import com.postpole.wheelfile.mainAndRules
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class StarterRemindersViewModelTest {
    private val temp = TemporaryFolder()
    private val dbRule = DbRule()
    private var db: AppDatabase by dbRule

    @get:Rule val chain: RuleChain = mainAndRules(MainDispatcherRule(), temp, dbRule)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var settings: SettingsRepository
    private val events = CopyOnWriteArrayList<Pair<String, Map<String, Any>>>()
    private val analytics = object : Analytics {
        override fun logEvent(name: String, params: Map<String, Any>) {
            events += name to params
        }
        override fun setUserProperty(name: String, value: String?) = Unit
        override fun logScreenView(screenName: String) = Unit
        override fun recordNonFatal(throwable: Throwable) = throw throwable
    }
    private val now = 1_800_000_000_000L

    @Before
    fun setUp() {
        db = dbRule.inMemory()
        dataStore = PreferenceDataStoreFactory.create(scope = scope) { File(temp.root, "s.preferences_pb") }
        settings = SettingsRepository(dataStore)
    }

    @After
    fun tearDown() = scope.cancel()

    private fun vm() = StarterRemindersViewModel(
        ReminderRepository(db.reminderDao(), db.vehicleDao()), db.vehicleDao(), settings, analytics, { now },
    )

    private suspend fun addVehicle(archived: Boolean = false, powertrain: Powertrain = Powertrain.PETROL) = db.vehicleDao().insert(
        Vehicle(
            name = "V", type = VehicleType.CAR, powertrain = powertrain, distanceUnit = DistanceUnit.KM, volumeUnit = VolumeUnit.L,
            economyDisplay = EconomyUnit.L_PER_100KM, currency = "EUR", archived = archived, createdAt = 1, updatedAt = 1,
        ),
    )

    private fun reminders() = runBlocking { db.reminderDao().getAll() }
    private val title: (StarterItem) -> String = { it.name }
    private val three = setOf(StarterItem.OIL_CHANGE, StarterItem.TYRE_ROTATION, StarterItem.BRAKE_CHECK)

    @Test fun addingThree_createsExactlyThree_andLogsOnce_evenOnADoubleTap() = runBlocking {
        val id = addVehicle()
        val vm = vm()
        vm.showNow(id)
        assertNotNull(vm.offer.value)
        vm.add(three, title)
        vm.add(three, title) // double tap
        waitFor { reminders().size >= 3 }
        assertEquals(listOf("OIL_CHANGE", "TYRE_ROTATION", "BRAKE_CHECK"), reminders().map { it.title })
        assertNull(vm.offer.value)
        val logged = events.filter { it.first == AnalyticsEvents.STARTER_REMINDERS }
        assertEquals(1, logged.size)
        assertEquals(mapOf<String, Any>("count" to 3, "action" to "added"), logged.single().second)
        assertTrue(settings.starterRemindersOffered(id).first())
    }

    @Test fun offerIsShownOncePerVehicle() = runBlocking {
        val id = addVehicle()
        val other = addVehicle()
        val first = vm()
        first.showNow(id)
        first.add(setOf(StarterItem.BRAKE_CHECK), title)
        waitFor { reminders().isNotEmpty() }
        val second = vm()
        second.showNow(id)
        assertNull(second.offer.value)
        assertFalse(second.canOffer(id).first())
        second.showNow(other)
        assertNotNull(second.offer.value)
    }

    @Test fun dismiss_savesNothing_logsDismissedZero_andIsNotOfferedAgain() = runBlocking {
        val id = addVehicle()
        val vm = vm()
        vm.showNow(id)
        vm.dismiss()
        vm.dismiss()
        waitFor { events.isNotEmpty() }
        assertTrue(reminders().isEmpty())
        assertEquals(listOf(mapOf<String, Any>("count" to 0, "action" to "dismissed")), events.map { it.second })
        vm.showNow(id)
        assertNull(vm.offer.value)
    }

    @Test fun archivedOrMissingVehicles_neverGetTheOffer() = runBlocking {
        val archived = addVehicle(archived = true)
        val vm = vm()
        vm.showNow(archived)
        vm.showNow(999L)
        assertNull(vm.offer.value)
        assertFalse(vm.canOffer(archived).first())
        assertFalse(vm.canOffer(999L).first())
    }

    @Test fun electricOffer_hasNoOilChange() = runBlocking {
        val id = addVehicle(powertrain = Powertrain.ELECTRIC)
        val vm = vm()
        vm.showNow(id)
        assertFalse(vm.offer.value!!.suggestions.any { it.item == StarterItem.OIL_CHANGE })
        assertFalse(vm.offer.value!!.hasOdometer)
    }

    /** `show` reads the DataStore on another dispatcher, so wait for it to finish. */
    private suspend fun StarterRemindersViewModel.showNow(id: Long) = show(id).join()

    private fun waitFor(condition: () -> Boolean) = runBlocking {
        kotlinx.coroutines.withTimeout(10_000) { while (!condition()) kotlinx.coroutines.delay(10) }
    }
}
