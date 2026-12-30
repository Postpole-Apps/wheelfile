package com.postpole.wheelfile.reminders

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.postpole.wheelfile.domain.reminder.ReminderTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/** Schedules the daily reminder check with WorkManager. No exact alarms; WorkManager survives reboots. */
class ReminderScheduler(private val workManager: WorkManager) {

    constructor(context: Context) : this(WorkManager.getInstance(context))

    /**
     * Keeps one daily job whose first run lands at [timeMinutes] local time (06:00 to 22:00, so notifications don't
     * arrive at night). With [replace] false an existing job is kept (app start); with true it is re-enqueued with the
     * new delay (the user changed the time, or Delete all data reset it). Still one unique periodic job, no exact alarms.
     */
    fun scheduleDaily(
        timeMinutes: Int = ReminderTime.DEFAULT_MINUTES,
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
        replace: Boolean = false,
    ) {
        val request = PeriodicWorkRequestBuilder<ReminderWorker>(1, TimeUnit.DAYS)
            .setInitialDelay(initialDelayMillis(now, zone, timeMinutes), TimeUnit.MILLISECONDS)
            .build()
        // CANCEL_AND_REENQUEUE gives a deterministic next run at the new time; UPDATE could keep the old schedule.
        val policy = if (replace) ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE else ExistingPeriodicWorkPolicy.KEEP
        workManager.enqueueUniquePeriodicWork(DAILY_WORK, policy, request)
    }

    /** One extra run after quiet hours end. */
    fun scheduleDeferred(delayMillis: Long) {
        val request = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInitialDelay(delayMillis.coerceAtLeast(0), TimeUnit.MILLISECONDS)
            .build()
        workManager.enqueueUniqueWork(DEFERRED_WORK, ExistingWorkPolicy.REPLACE, request)
    }

    /** Cancels the daily, deferred and immediate runs (Delete all data). */
    fun cancelAll() {
        workManager.cancelUniqueWork(DAILY_WORK)
        workManager.cancelUniqueWork(DEFERRED_WORK)
        workManager.cancelUniqueWork(NOW_WORK)
    }

    /** A run as soon as possible, for example right after a reminder is saved. */
    fun runNow() {
        workManager.enqueueUniqueWork(NOW_WORK, ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<ReminderWorker>().build())
    }

    companion object {
        const val DAILY_WORK = "reminders_daily"
        const val DEFERRED_WORK = "reminders_deferred"
        const val NOW_WORK = "reminders_now"

        /**
         * Milliseconds until the next occurrence of [timeMinutes] local time: today if still ahead, otherwise tomorrow.
         * Computed on the local calendar, so time-zone and daylight-saving changes still land on the chosen local time.
         * An invalid [timeMinutes] is treated as 09:00.
         */
        fun initialDelayMillis(now: Long, zone: ZoneId, timeMinutes: Int = ReminderTime.DEFAULT_MINUTES): Long {
            val minutes = ReminderTime.sanitize(timeMinutes)
            val local = java.time.Instant.ofEpochMilli(now).atZone(zone)
            var first = local.toLocalDate().atTime(minutes / 60, minutes % 60).atZone(zone)
            if (!first.isAfter(local)) first = first.plusDays(1)
            return first.toInstant().toEpochMilli() - now
        }
    }
}
