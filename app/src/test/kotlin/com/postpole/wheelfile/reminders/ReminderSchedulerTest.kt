package com.postpole.wheelfile.reminders

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import com.postpole.wheelfile.ads.DataStoreReminderFiredStore
import com.postpole.wheelfile.ads.ReminderFiredStore
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import com.postpole.wheelfile.data.AppDatabase
import com.postpole.wheelfile.data.db.DistanceUnit
import com.postpole.wheelfile.data.db.EconomyUnit
import com.postpole.wheelfile.data.db.EnergyLog
import com.postpole.wheelfile.data.db.EnergyStream
import com.postpole.wheelfile.data.db.Powertrain
import com.postpole.wheelfile.data.db.Reminder
import com.postpole.wheelfile.data.db.ReminderKind
import com.postpole.wheelfile.data.db.Vehicle
import com.postpole.wheelfile.data.db.VehicleType
import com.postpole.wheelfile.data.db.VolumeUnit
import com.postpole.wheelfile.domain.reminder.QuietHours
import com.postpole.wheelfile.domain.reminder.ReminderState
import com.postpole.wheelfile.domain.reminder.ReminderTime
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.time.ZoneId

/** The daily reminder job on WorkManager's test helpers, and the check it runs on an injectable test clock. */
@RunWith(RobolectricTestRunner::class)
class ReminderSchedulerTest {
    private val zone = ZoneId.of("UTC")
    private val day = 86_400_000L
    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private var now = at(LocalDate.of(2026, 6, 15), 10)
    private val posted = mutableListOf<Long>()
    private var canPost = true
    private var quiet = QuietHours(enabled = false)

    private fun at(d: LocalDate, hour: Int) = d.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() = db.close()

    private fun checker() = ReminderChecker(
        reminders = db.reminderDao(),
        vehicles = db.vehicleDao(),
        notifier = ReminderNotifier { reminder: Reminder, _: Vehicle, _: ReminderState ->
            if (canPost) posted += reminder.id
            canPost
        },
        quietHours = { quiet },
        clock = { now },
        zone = { zone },
        firedStore = fired,
    )

    private val fired = object : ReminderFiredStore {
        var at: Long? = null
        override suspend fun lastFiredAt() = at
        override suspend fun recordFired(at: Long) {
            this.at = at
        }
    }

    @Test
    fun successfulNotifyRecordsTheReminderFiredTimestamp() = runBlocking {
        val v = vehicle()
        remind(v, ReminderKind.DATE, dueDate = at(LocalDate.of(2026, 6, 16), 0))
        assertNull(fired.lastFiredAt())
        assertEquals(1, checker().run().posted)
        assertEquals(now, fired.lastFiredAt())
    }

    @Test
    fun runThatPostsNothingDoesNotWriteOrRefreshTheTimestamp() = runBlocking {
        val v = vehicle()
        remind(v, ReminderKind.DATE, dueDate = at(LocalDate.of(2026, 7, 30), 0))
        assertEquals(0, checker().run().posted)
        assertNull(fired.lastFiredAt())

        val firedAt = now
        fired.at = firedAt
        now += day // later run, still nothing due
        assertEquals(0, checker().run().posted)
        assertEquals(firedAt, fired.lastFiredAt())
    }

    @Test
    fun failedPostDoesNotWriteTheTimestamp() = runBlocking {
        val v = vehicle()
        remind(v, ReminderKind.DATE, dueDate = at(LocalDate.of(2026, 6, 16), 0))
        canPost = false
        assertEquals(0, checker().run().posted)
        assertNull(fired.lastFiredAt())
    }

    @Test
    fun quietHoursDeferralDoesNotWriteTheTimestamp() = runBlocking {
        val v = vehicle()
        remind(v, ReminderKind.DATE, dueDate = at(LocalDate.of(2026, 6, 16), 0))
        quiet = QuietHours(enabled = true, startHour = 21, endHour = 8)
        now = at(LocalDate.of(2026, 6, 15), 23)
        assertEquals(0, checker().run().posted)
        assertNull(fired.lastFiredAt())
    }

    @Test
    fun dataStoreStoreRoundTripsTheTimestamp() = runBlocking {
        val store = DataStoreReminderFiredStore(
            PreferenceDataStoreFactory.create(scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO)) {
                java.io.File(context.cacheDir, "fired-${System.nanoTime()}.preferences_pb")
            },
        )
        assertNull(store.lastFiredAt())
        store.recordFired(1234L)
        assertEquals(1234L, store.lastFiredAt())
    }

    private suspend fun vehicle(archived: Boolean = false) = db.vehicleDao().insert(
        Vehicle(
            name = "Car", type = VehicleType.CAR, powertrain = Powertrain.PETROL, distanceUnit = DistanceUnit.KM,
            volumeUnit = VolumeUnit.L, economyDisplay = EconomyUnit.L_PER_100KM, currency = "EUR", archived = archived,
            createdAt = 1, updatedAt = 1,
        ),
    )

    private suspend fun reading(vehicleId: Long, daysAgo: Long, odometer: Double) = db.energyLogDao().insert(
        EnergyLog(
            vehicleId = vehicleId, stream = EnergyStream.LIQUID, dateTime = now - daysAgo * day, odometer = odometer,
            quantity = 40.0, isFull = true, createdAt = 1, updatedAt = 1,
        ),
    )

    private suspend fun remind(vehicleId: Long, kind: ReminderKind, dueDate: Long? = null, dueOdometer: Double? = null) =
        db.reminderDao().insert(
            Reminder(vehicleId = vehicleId, title = "Service", kind = kind, dueDate = dueDate, dueOdometer = dueOdometer, leadDays = 7, leadDistance = 500.0),
        )

    // ---- WorkManager scheduling ----

    @Test
    fun dailyWorkIsEnqueuedOnceAsAUniquePeriodicJob() {
        val scheduler = ReminderScheduler(context)
        scheduler.scheduleDaily(now = now, zone = zone)
        scheduler.scheduleDaily(now = now, zone = zone)
        val infos = WorkManager.getInstance(context).getWorkInfosForUniqueWork(ReminderScheduler.DAILY_WORK).get()
        assertEquals(1, infos.size)
        assertEquals(WorkInfo.State.ENQUEUED, infos[0].state)
    }

    @Test
    fun changingTheTimeLeavesOneActivePeriodicJobWithTheNewDelay() {
        val scheduler = ReminderScheduler(context)
        val wm = WorkManager.getInstance(context)
        scheduler.scheduleDaily(now = now, zone = zone) // 09:00; it is 10:00, so the next run is tomorrow
        scheduler.scheduleDaily(18 * 60 + 30, now, zone, replace = true)
        val infos = wm.getWorkInfosForUniqueWork(ReminderScheduler.DAILY_WORK).get()
        val active = infos.filter { it.state == WorkInfo.State.ENQUEUED }
        assertEquals(1, active.size)
        assertTrue(infos.filter { it !== active[0] }.all { it.state == WorkInfo.State.CANCELLED })
        // WorkManager's own clock is real time, so compare the requested delay: 10:00 now, 18:30 chosen.
        assertEquals(8 * 60 * 60 * 1000L + 30 * 60 * 1000L, active[0].initialDelayMillis)
    }

    @Test
    fun keepingPolicyDoesNotMoveAnExistingJob() {
        val scheduler = ReminderScheduler(context)
        scheduler.scheduleDaily(18 * 60 + 30, now, zone, replace = true)
        scheduler.scheduleDaily(ReminderTime.DEFAULT_MINUTES, now, zone) // app start with another stored value: KEEP
        val active = WorkManager.getInstance(context).getWorkInfosForUniqueWork(ReminderScheduler.DAILY_WORK).get()
            .filter { it.state == WorkInfo.State.ENQUEUED }
        assertEquals(1, active.size)
        assertEquals(8 * 60 * 60 * 1000L + 30 * 60 * 1000L, active[0].initialDelayMillis)
    }

    @Test
    fun deferredRunIsAOneTimeJobAndReplacesTheEarlierOne() {
        val scheduler = ReminderScheduler(context)
        scheduler.scheduleDeferred(60_000)
        scheduler.scheduleDeferred(120_000)
        val infos = WorkManager.getInstance(context).getWorkInfosForUniqueWork(ReminderScheduler.DEFERRED_WORK).get()
        assertEquals(WorkInfo.State.ENQUEUED, infos.last().state)
        assertTrue(infos.dropLast(1).all { it.state == WorkInfo.State.CANCELLED })
    }

    @Test
    fun firstDailyRunLandsAtNineLocalTime() {
        assertEquals(23 * 60 * 60 * 1000L, ReminderScheduler.initialDelayMillis(at(LocalDate.of(2026, 6, 15), 10), zone))
        assertEquals(60 * 60 * 1000L, ReminderScheduler.initialDelayMillis(at(LocalDate.of(2026, 6, 15), 8), zone))
        assertEquals(24 * 60 * 60 * 1000L, ReminderScheduler.initialDelayMillis(at(LocalDate.of(2026, 6, 15), 9), zone))
    }

    private val hour = 60 * 60 * 1000L

    @Test
    fun customTimeLandsTodayWhenStillAhead() {
        // 10:00 now, 18:30 chosen: 8.5 hours.
        assertEquals(8 * hour + hour / 2, ReminderScheduler.initialDelayMillis(now, zone, 18 * 60 + 30))
        assertEquals(hour / 2, ReminderScheduler.initialDelayMillis(now, zone, 10 * 60 + 30))
    }

    @Test
    fun customTimeThatPassedTodayLandsTomorrow() {
        // 10:00 now, 06:00 chosen: tomorrow, 20 hours. Exactly now is also tomorrow.
        assertEquals(20 * hour, ReminderScheduler.initialDelayMillis(now, zone, 6 * 60))
        assertEquals(24 * hour, ReminderScheduler.initialDelayMillis(now, zone, 10 * 60))
    }

    @Test
    fun valuesOutsideTheAllowedRangeOrStepFallBackToNine() {
        val nine = ReminderScheduler.initialDelayMillis(now, zone)
        listOf(-1, 0, 5 * 60 + 30, 22 * 60 + 30, 23 * 60, 9 * 60 + 10, Int.MAX_VALUE, Int.MIN_VALUE).forEach {
            assertEquals("minutes=$it", nine, ReminderScheduler.initialDelayMillis(now, zone, it))
        }
    }

    @Test
    fun daylightSavingDayStillLandsOnTheChosenLocalTime() {
        val berlin = ZoneId.of("Europe/Berlin")
        // Clocks go forward on 2026-03-29, so 10:00 on the 28th to 09:00 on the 29th is 22 hours, not 23.
        val before = LocalDate.of(2026, 3, 28).atTime(10, 0).atZone(berlin).toInstant().toEpochMilli()
        assertEquals(22 * hour, ReminderScheduler.initialDelayMillis(before, berlin, 9 * 60))
        // Clocks go back on 2026-10-25: 10:00 on the 24th to 09:00 on the 25th is 24 hours.
        val fall = LocalDate.of(2026, 10, 24).atTime(10, 0).atZone(berlin).toInstant().toEpochMilli()
        assertEquals(24 * hour, ReminderScheduler.initialDelayMillis(fall, berlin, 9 * 60))
    }

    @Test
    fun timeZoneChangeKeepsTheNextOccurrenceOfTheChosenLocalTime() {
        val tokyo = ZoneId.of("Asia/Tokyo")
        val nowTokyo = LocalDate.of(2026, 6, 15).atTime(20, 0).atZone(tokyo).toInstant().toEpochMilli()
        assertEquals(22 * hour + hour / 2, ReminderScheduler.initialDelayMillis(nowTokyo, tokyo, 18 * 60 + 30))
    }

    // ---- the check, on a test clock ----

    @Test
    fun dateReminderFiresWhenItsLeadTimeStarts() = runBlocking {
        val v = vehicle()
        val id = remind(v, ReminderKind.DATE, dueDate = at(LocalDate.of(2026, 6, 22), 0))
        assertEquals(1, checker().run().posted)
        assertEquals(listOf(id), posted)
    }

    @Test
    fun dateReminderStaysQuietUntilItsLeadTimeStarts() = runBlocking {
        val v = vehicle()
        remind(v, ReminderKind.DATE, dueDate = at(LocalDate.of(2026, 6, 23), 0))
        assertEquals(0, checker().run().posted)
        // Advance the test clock one day: now it is due soon.
        now += day
        assertEquals(1, checker().run().posted)
    }

    @Test
    fun odometerReminderFiresOnTheReading() = runBlocking {
        val v = vehicle()
        reading(v, 20, 9_000.0)
        remind(v, ReminderKind.ODOMETER, dueOdometer = 10_000.0)
        assertEquals(0, checker().run().posted)
        reading(v, 0, 9_600.0) // within the 500 km lead
        assertEquals(1, checker().run().posted)
    }

    @Test
    fun whicheverFirstFiresOnEitherTrigger() = runBlocking {
        val v = vehicle()
        reading(v, 0, 1_000.0)
        val far = at(LocalDate.of(2027, 1, 1), 0)
        val byDate = remind(v, ReminderKind.FIRST_OF, dueDate = at(LocalDate.of(2026, 6, 16), 0), dueOdometer = 50_000.0)
        val byOdometer = remind(v, ReminderKind.FIRST_OF, dueDate = far, dueOdometer = 1_200.0)
        val neither = remind(v, ReminderKind.FIRST_OF, dueDate = far, dueOdometer = 50_000.0)
        assertEquals(2, checker().run().posted)
        assertEquals(setOf(byDate, byOdometer), posted.toSet())
        assertTrue(neither !in posted)
    }

    @Test
    fun aReminderIsNotRepeatedTheSameDay() = runBlocking {
        val v = vehicle()
        val id = remind(v, ReminderKind.DATE, dueDate = at(LocalDate.of(2026, 6, 16), 0))
        assertEquals(1, checker().run().posted)
        assertEquals(now, db.reminderDao().get(id)!!.lastNotifiedAt)
        assertEquals(0, checker().run().posted)
        now += day
        assertEquals(0, checker().run().posted)
    }

    @Test
    fun overdueReminderIsRepeatedWeekly() = runBlocking {
        val v = vehicle()
        remind(v, ReminderKind.DATE, dueDate = at(LocalDate.of(2026, 6, 1), 0))
        assertEquals(1, checker().run().posted)
        now += 6 * day
        assertEquals(0, checker().run().posted)
        now += day
        assertEquals(1, checker().run().posted)
    }

    @Test
    fun quietHoursDeferTheRunUntilTheyEnd() = runBlocking {
        val v = vehicle()
        remind(v, ReminderKind.DATE, dueDate = at(LocalDate.of(2026, 6, 16), 0))
        quiet = QuietHours(enabled = true, startHour = 21, endHour = 8)
        now = at(LocalDate.of(2026, 6, 15), 23)

        val deferred = checker().run()
        assertEquals(0, deferred.posted)
        assertEquals(at(LocalDate.of(2026, 6, 16), 8), deferred.deferUntil)
        assertTrue(posted.isEmpty())

        now = deferred.deferUntil!!
        val later = checker().run()
        assertEquals(1, later.posted)
        assertNull(later.deferUntil)
    }

    @Test
    fun deniedNotificationsKeepTheReminderPendingForLater() = runBlocking {
        val v = vehicle()
        val id = remind(v, ReminderKind.DATE, dueDate = at(LocalDate.of(2026, 6, 16), 0))
        canPost = false
        assertEquals(0, checker().run().posted)
        assertNull(db.reminderDao().get(id)!!.lastNotifiedAt)
        canPost = true
        assertEquals(1, checker().run().posted)
    }

    @Test
    fun archivedVehiclesAndDoneRemindersAreSkipped() = runBlocking {
        val archived = vehicle(archived = true)
        remind(archived, ReminderKind.DATE, dueDate = at(LocalDate.of(2026, 6, 16), 0))
        val active = vehicle()
        val doneId = remind(active, ReminderKind.DATE, dueDate = at(LocalDate.of(2026, 6, 16), 0))
        db.reminderDao().update(db.reminderDao().get(doneId)!!.copy(done = true))
        assertEquals(0, checker().run().posted)
        assertNotNull(db.reminderDao().get(doneId))
    }

    // ---- Snooze ----

    private val snoozeStore by lazy {
        ReminderSnoozeStore(
            PreferenceDataStoreFactory.create(scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO)) {
                java.io.File(context.cacheDir, "snooze-${System.nanoTime()}.preferences_pb")
            },
        )
    }

    private fun snoozingChecker() = ReminderChecker(
        reminders = db.reminderDao(),
        vehicles = db.vehicleDao(),
        notifier = ReminderNotifier { reminder: Reminder, _: Vehicle, _: ReminderState ->
            posted += reminder.id
            true
        },
        quietHours = { quiet },
        clock = { now },
        zone = { zone },
        snoozes = snoozeStore,
    )

    @Test
    fun aSnoozedReminderIsNotPostedUntilTheSnoozeEndsAndThenPostsOnce() = runBlocking {
        val v = vehicle()
        val id = remind(v, ReminderKind.DATE, dueDate = at(LocalDate.of(2026, 6, 16), 0))
        assertEquals(1, snoozingChecker().run().posted) // first notification
        posted.clear()

        snoozeStore.snooze(id, now + day)
        now += day / 2
        assertEquals(0, snoozingChecker().run().posted)
        now += day / 2 - 1 // one millisecond before the end
        assertEquals(0, snoozingChecker().run().posted)
        assertTrue(posted.isEmpty())

        now += 1 // exactly at the end: the next run posts, although the reminder was already notified
        assertEquals(1, snoozingChecker().run().posted)
        assertEquals(listOf(id), posted)
        assertTrue("the snooze key is used up", snoozeStore.all().isEmpty())
    }

    @Test
    fun snoozingOneReminderDoesNotHoldBackAnother() = runBlocking {
        val v = vehicle()
        val a = remind(v, ReminderKind.DATE, dueDate = at(LocalDate.of(2026, 6, 16), 0))
        val b = remind(v, ReminderKind.DATE, dueDate = at(LocalDate.of(2026, 6, 16), 0))
        snoozeStore.snooze(a, now + 3 * day)
        assertEquals(1, snoozingChecker().run().posted)
        assertEquals(listOf(b), posted)
    }

    @Test
    fun aFailedPostKeepsTheEndedSnoozeSoTheNextRunTriesAgain() = runBlocking {
        val v = vehicle()
        val id = remind(v, ReminderKind.DATE, dueDate = at(LocalDate.of(2026, 6, 16), 0))
        snoozeStore.snooze(id, now - 1)
        val blocked = ReminderChecker(
            reminders = db.reminderDao(), vehicles = db.vehicleDao(), notifier = ReminderNotifier { _, _, _ -> false },
            quietHours = { quiet }, clock = { now }, zone = { zone }, snoozes = snoozeStore,
        )
        assertEquals(0, blocked.run().posted)
        assertEquals(setOf(id), snoozeStore.all().keys)
        assertEquals(1, snoozingChecker().run().posted)
    }

    @Test
    fun snoozesOfDeletedRemindersArePruned() = runBlocking {
        val v = vehicle()
        val id = remind(v, ReminderKind.DATE, dueDate = at(LocalDate.of(2026, 7, 30), 0))
        snoozeStore.snooze(id, now + day)
        snoozeStore.snooze(9_999L, now + day)
        snoozingChecker().run()
        assertEquals(setOf(id), snoozeStore.all().keys)
    }
}
