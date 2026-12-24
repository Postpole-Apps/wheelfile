package com.postpole.wheelfile.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.annotation.VisibleForTesting
import androidx.core.app.NotificationManagerCompat
import com.postpole.wheelfile.analytics.Analytics
import com.postpole.wheelfile.analytics.AnalyticsEvents
import com.postpole.wheelfile.analytics.AnalyticsParams
import com.postpole.wheelfile.analytics.CrashReporter
import com.postpole.wheelfile.data.ReminderRepository
import com.postpole.wheelfile.data.SettingsRepository
import com.postpole.wheelfile.data.db.ReminderDao
import com.postpole.wheelfile.domain.reminder.SnoozePolicy
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@EntryPoint
@InstallIn(SingletonComponent::class)
interface ReminderActionEntryPoint {
    fun reminderDao(): ReminderDao
    fun reminderRepository(): ReminderRepository
    fun snoozes(): ReminderSnoozeStore
    fun settings(): SettingsRepository
    fun analytics(): Analytics
    fun crashReporter(): CrashReporter
}

/** The two notification actions. Done is not offered for document-expiry reminders. */
enum class ReminderAction(val intentAction: String, val analyticsId: String) {
    SNOOZE("com.postpole.wheelfile.action.REMINDER_SNOOZE", "snooze"),
    DONE("com.postpole.wheelfile.action.REMINDER_DONE", "done"),
    ;

    companion object {
        fun fromIntentAction(action: String?): ReminderAction? = entries.firstOrNull { it.intentAction == action }
    }
}

/**
 * Applies Snooze / Mark done for one reminder. Mark done is the in-app path ([ReminderRepository.markDone], including
 * the repeat occurrence) and is idempotent, so a double tap changes nothing the second time.
 */
class ReminderActionHandler(
    private val reminders: ReminderDao,
    private val repository: ReminderRepository,
    private val snoozes: ReminderSnoozeStore,
    private val snoozeDays: suspend () -> Int,
    private val analytics: Analytics,
    private val clock: () -> Long,
    private val cancelNotification: (reminderId: Long) -> Unit,
) {
    suspend fun handle(action: ReminderAction, reminderId: Long) {
        val reminder = reminders.get(reminderId)
        if (reminder == null) { // deleted since the notification was posted
            snoozes.clear(reminderId)
            cancelNotification(reminderId)
            return
        }
        when (action) {
            ReminderAction.SNOOZE -> {
                if (!reminder.done) snoozes.snooze(reminderId, SnoozePolicy(clock).snoozeEnd(snoozeDays()))
                cancelNotification(reminderId)
                if (!reminder.done) logAction(action)
            }
            ReminderAction.DONE -> {
                if (reminder.linkedDocumentId != null) return // document expiry: snooze only
                cancelNotification(reminderId)
                if (reminder.done) return // second tap
                repository.markDone(reminderId, clock())
                logAction(action)
            }
        }
    }

    private fun logAction(action: ReminderAction) =
        analytics.logEvent(AnalyticsEvents.REMINDER_ACTION, mapOf(AnalyticsParams.ACTION to action.analyticsId))
}

/** Not exported. Runs the work off the main thread; a missing or unknown extra (an old notification) is ignored. */
class ReminderActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = ReminderAction.fromIntentAction(intent.action) ?: return
        val id = intent.getLongExtra(EXTRA_REMINDER_ID, -1L)
        if (id <= 0L) return
        val app = context.applicationContext
        val pending = goAsync()
        lastJob = scope.launch(dispatcher) {
            try {
                val factory = handlerFactory
                if (factory != null) {
                    factory(app).handle(action, id)
                } else {
                    val deps = EntryPointAccessors.fromApplication(app, ReminderActionEntryPoint::class.java)
                    guardedReminderRun(deps.crashReporter()) { defaultHandler(app, deps).handle(action, id) }
                }
            } finally {
                pending?.finish()
            }
        }
    }

    private fun defaultHandler(app: Context, deps: ReminderActionEntryPoint) = ReminderActionHandler(
        reminders = deps.reminderDao(),
        repository = deps.reminderRepository(),
        snoozes = deps.snoozes(),
        snoozeDays = { deps.settings().reminderSnoozeDays.first() },
        analytics = deps.analytics(),
        clock = System::currentTimeMillis,
        cancelNotification = { NotificationManagerCompat.from(app).cancel(it.toInt()) },
    )

    companion object {
        const val EXTRA_REMINDER_ID = "reminder_id"

        private val scope = CoroutineScope(SupervisorJob())

        @VisibleForTesting
        internal var dispatcher: CoroutineDispatcher = Dispatchers.IO

        /** The most recently started work, so tests can wait for it. */
        @VisibleForTesting
        @Volatile
        internal var lastJob: Job? = null

        @VisibleForTesting
        internal var handlerFactory: ((Context) -> ReminderActionHandler)? = null
    }
}
