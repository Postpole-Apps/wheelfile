package com.postpole.wheelfile.reminders

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.postpole.wheelfile.ads.DataStoreReminderFiredStore
import com.postpole.wheelfile.analytics.CrashArea
import com.postpole.wheelfile.analytics.CrashReporter
import com.postpole.wheelfile.data.SettingsRepository
import com.postpole.wheelfile.data.db.ReminderDao
import com.postpole.wheelfile.data.db.VehicleDao
import com.postpole.wheelfile.data.db.VehicleDocumentDao
import com.postpole.wheelfile.widget.refreshWidgets
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

@EntryPoint
@InstallIn(SingletonComponent::class)
interface ReminderWorkerEntryPoint {
    fun reminderDao(): ReminderDao
    fun vehicleDao(): VehicleDao
    fun documentDao(): VehicleDocumentDao
    fun settings(): SettingsRepository
    fun notifier(): AndroidReminderNotifier
    fun dataStore(): DataStore<Preferences>
    fun snoozes(): ReminderSnoozeStore
    fun crashReporter(): CrashReporter
}

/**
 * Daily check for due reminders (date, odometer, whichever first). Inexact by design: no exact alarms.
 * When quiet hours block a run it queues one more run for when they end.
 */
class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val deps = EntryPointAccessors.fromApplication(applicationContext, ReminderWorkerEntryPoint::class.java)
        val crash = deps.crashReporter()
        val ok = guardedReminderRun(crash) {
            val checker = ReminderChecker(
                reminders = deps.reminderDao(),
                vehicles = deps.vehicleDao(),
                notifier = deps.notifier(),
                quietHours = { deps.settings().quietHours.first() },
                clock = System::currentTimeMillis,
                firedStore = DataStoreReminderFiredStore(deps.dataStore()),
                snoozes = deps.snoozes(),
                documentAlerts = { deps.documentDao().getAll().associate { it.id to it.alertDays } },
            )
            val result = checker.run()
            result.deferUntil?.let { ReminderScheduler(applicationContext).scheduleDeferred(it - System.currentTimeMillis()) }
        }
        // Days have passed since the last redraw: refresh the home-screen widget. Never affects the result.
        refreshWidgets(applicationContext)
        return if (ok) Result.success() else Result.failure()
    }
}

/**
 * Runs one reminder check with a breadcrumb first and exactly one non-fatal (area `reminder_worker`) if it throws.
 * Returns false after a failure. Cancellation is not a failure and is rethrown.
 */
internal suspend fun guardedReminderRun(crash: CrashReporter, block: suspend () -> Unit): Boolean {
    crash.log("reminder_worker:start")
    return try {
        block()
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        crash.recordNonFatal(CrashArea.REMINDER_WORKER, e)
        false
    }
}
