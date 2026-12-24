package com.postpole.wheelfile.reminders

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.postpole.wheelfile.analytics.Analytics
import com.postpole.wheelfile.analytics.AnalyticsEvents
import com.postpole.wheelfile.analytics.AnalyticsParams
import com.postpole.wheelfile.data.AppDatabase
import com.postpole.wheelfile.data.ReminderRepository
import com.postpole.wheelfile.data.db.DistanceUnit
import com.postpole.wheelfile.data.db.EconomyUnit
import com.postpole.wheelfile.data.db.DocumentType
import com.postpole.wheelfile.data.db.Powertrain
import com.postpole.wheelfile.data.db.Reminder
import com.postpole.wheelfile.data.db.ReminderKind
import com.postpole.wheelfile.data.db.Vehicle
import com.postpole.wheelfile.data.db.VehicleDocument
import com.postpole.wheelfile.data.db.VehicleType
import com.postpole.wheelfile.data.db.VolumeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** Snooze and Mark done from the notification: the receiver, the handler behind it and the manifest entry. */
@RunWith(RobolectricTestRunner::class)
class ReminderActionReceiverTest {
    private val day = 86_400_000L
    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var snoozes: ReminderSnoozeStore
    private var now = 1_800_000_000_000L
    private var snoozeDays = 1
    private val cancelled = mutableListOf<Long>()
    private val events = mutableListOf<Pair<String, Map<String, Any>>>()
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
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        snoozes = ReminderSnoozeStore(
            PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO)) {
                File(context.cacheDir, "receiver-${System.nanoTime()}.preferences_pb")
            },
        )
        ReminderActionReceiver.dispatcher = Dispatchers.Unconfined
        ReminderActionReceiver.handlerFactory = {
            ReminderActionHandler(
                reminders = db.reminderDao(),
                repository = ReminderRepository(db.reminderDao(), db.vehicleDao(), snoozes),
                snoozes = snoozes,
                snoozeDays = { snoozeDays },
                analytics = analytics,
                clock = { now },
                cancelNotification = { cancelled += it },
            )
        }
    }

    @After
    fun tearDown() {
        ReminderActionReceiver.dispatcher = Dispatchers.IO
        ReminderActionReceiver.handlerFactory = null
        db.close()
    }

    private suspend fun vehicle() = db.vehicleDao().insert(
        Vehicle(
            name = "Golf", type = VehicleType.CAR, powertrain = Powertrain.PETROL, distanceUnit = DistanceUnit.KM,
            volumeUnit = VolumeUnit.L, economyDisplay = EconomyUnit.L_PER_100KM, currency = "EUR", createdAt = 1, updatedAt = 1,
        ),
    )

    private suspend fun reminder(repeatMonths: Int? = null, documentId: Long? = null): Long =
        db.reminderDao().insert(
            Reminder(
                vehicleId = vehicle(), title = "Oil change", kind = ReminderKind.DATE, dueDate = now, repeatMonths = repeatMonths,
                linkedDocumentId = documentId,
            ),
        )

    private fun send(action: ReminderAction, id: Long?) {
        val intent = Intent(context, ReminderActionReceiver::class.java).setAction(action.intentAction)
        if (id != null) intent.putExtra(ReminderActionReceiver.EXTRA_REMINDER_ID, id)
        receive(intent)
    }

    /** Delivers [intent] and waits for the receiver's background work to finish. */
    private fun receive(intent: Intent) {
        ReminderActionReceiver.lastJob = null
        ReminderActionReceiver().onReceive(context, intent)
        runBlocking { ReminderActionReceiver.lastJob?.join() }
    }

    @Test
    fun snoozeCancelsTheNotificationStoresTheEndAndLogsIt() = runBlocking {
        val id = reminder()
        snoozeDays = 3
        send(ReminderAction.SNOOZE, id)
        assertEquals(listOf(id), cancelled)
        assertEquals(mapOf(id to now + 3 * day), snoozes.all())
        assertFalse(db.reminderDao().get(id)!!.done)
        assertEquals(listOf(AnalyticsEvents.REMINDER_ACTION to mapOf<String, Any>(AnalyticsParams.ACTION to "snooze")), events)
    }

    @Test
    fun markDoneOnARepeatingReminderCreatesTheNextOccurrenceOnceEvenWhenTappedTwice() = runBlocking {
        val id = reminder(repeatMonths = 12)
        send(ReminderAction.DONE, id)
        send(ReminderAction.DONE, id)
        val all = db.reminderDao().getAll()
        assertEquals(2, all.size)
        assertTrue(all.first { it.id == id }.done)
        assertFalse(all.first { it.id != id }.done)
        assertEquals(listOf(id, id), cancelled)
        assertEquals("done is logged once", 1, events.count { it.second[AnalyticsParams.ACTION] == "done" })
    }

    @Test
    fun markDoneOnASingleReminderMarksItDoneAndClearsItsSnooze() = runBlocking {
        val id = reminder()
        snoozes.snooze(id, now + day)
        send(ReminderAction.DONE, id)
        assertEquals(1, db.reminderDao().getAll().size)
        assertTrue(db.reminderDao().get(id)!!.done)
        assertTrue(snoozes.all().isEmpty())
    }

    @Test
    fun documentExpiryNotificationsOfferSnoozeOnly() = runBlocking {
        val vehicleId = vehicle()
        val doc = db.vehicleDocumentDao().insert(VehicleDocument(vehicleId = vehicleId, type = DocumentType.INSURANCE, title = "Policy"))
        val id = db.reminderDao().insert(
            Reminder(vehicleId = vehicleId, title = "Policy", kind = ReminderKind.DATE, dueDate = now, linkedDocumentId = doc),
        )
        send(ReminderAction.DONE, id)
        assertFalse(db.reminderDao().get(id)!!.done)
        send(ReminderAction.SNOOZE, id)
        assertEquals(setOf(id), snoozes.all().keys)
    }

    @Test
    fun aMissingOrUnknownExtraIsIgnoredWithoutACrash() = runBlocking {
        send(ReminderAction.SNOOZE, null)
        send(ReminderAction.DONE, 0L)
        receive(Intent(context, ReminderActionReceiver::class.java))
        receive(Intent("some.other.ACTION").putExtra(ReminderActionReceiver.EXTRA_REMINDER_ID, 5L))
        assertTrue(cancelled.isEmpty())
        assertTrue(events.isEmpty())
        assertTrue(snoozes.all().isEmpty())
    }

    @Test
    fun aReminderDeletedSinceTheNotificationJustClearsIt() = runBlocking {
        send(ReminderAction.SNOOZE, 4242L)
        assertEquals(listOf(4242L), cancelled)
        assertNull(snoozes.all()[4242L])
        assertTrue(events.isEmpty())
    }

    @Test
    fun theReceiverIsNotExported() {
        @Suppress("DEPRECATION")
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_RECEIVERS)
        val receiver: ActivityInfo = info.receivers.orEmpty().first { it.name == ReminderActionReceiver::class.java.name }
        assertFalse(receiver.exported)
    }
}
