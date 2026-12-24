package com.postpole.wheelfile.reminders

import com.postpole.wheelfile.ads.ReminderFiredStore
import com.postpole.wheelfile.data.db.Reminder
import com.postpole.wheelfile.data.db.ReminderDao
import com.postpole.wheelfile.data.db.Vehicle
import com.postpole.wheelfile.data.db.VehicleDao
import com.postpole.wheelfile.domain.document.DocumentAlerts
import com.postpole.wheelfile.domain.reminder.QuietHours
import com.postpole.wheelfile.domain.reminder.ReminderEngine
import com.postpole.wheelfile.domain.reminder.ReminderState
import com.postpole.wheelfile.domain.reminder.SnoozePolicy
import java.time.ZoneId

/** Posts the system notification for a due reminder. Returns false when nothing was shown (for example permission denied). */
fun interface ReminderNotifier {
    fun post(reminder: Reminder, vehicle: Vehicle, state: ReminderState): Boolean
}

data class CheckResult(
    val posted: Int,
    /** Set when quiet hours blocked the run: when to try again. */
    val deferUntil: Long? = null,
)

/**
 * The daily check: finds due reminders and notifies once (then weekly while overdue). Everything time-related comes
 * from [clock] so tests can drive a test clock. Quiet hours defer the run instead of dropping notifications.
 */
class ReminderChecker(
    private val reminders: ReminderDao,
    private val vehicles: VehicleDao,
    private val notifier: ReminderNotifier,
    private val quietHours: suspend () -> QuietHours,
    private val clock: () -> Long,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
    /** Alert days (30 / 14 / 7 / 1 by default) of each document that has an expiry reminder, by document id. */
    private val documentAlerts: suspend () -> Map<Long, List<Int>> = { emptyMap() },
    /** Records the app-level reminder-fired timestamp when a run posts at least one notification. */
    private val firedStore: ReminderFiredStore? = null,
    /** Snooze ends by reminder id. A snoozed reminder is skipped until its end, then posts once even if it was already notified. */
    private val snoozes: ReminderSnoozeStore? = null,
) {
    private val snoozePolicy = SnoozePolicy(clock)

    suspend fun run(): CheckResult {
        val now = clock()
        val quiet = quietHours()
        if (quiet.contains(now, zone())) return CheckResult(posted = 0, deferUntil = quiet.endAfter(now, zone()))

        val readings = reminders.getReadings().groupBy { it.vehicleId }
        val byVehicle = vehicles.getAll().associateBy { it.id }
        val alerts = documentAlerts()
        val snoozed = snoozes?.let { store ->
            store.retainOnly(reminders.getAll().map { it.id }.toSet())
            store.all()
        }.orEmpty()
        var posted = 0
        for (reminder in reminders.getPending()) {
            val vehicle = byVehicle[reminder.vehicleId]?.takeIf { !it.archived } ?: continue
            val snoozeEnd = snoozed[reminder.id]
            if (snoozePolicy.isSnoozed(snoozeEnd)) continue
            val usage = ReminderEngine.usage(readings[vehicle.id].orEmpty(), now)
            val state = ReminderEngine.evaluate(reminder, usage, now, zone())
            val documentDays = reminder.linkedDocumentId?.let { alerts[it] }
            val due = if (snoozeEnd != null) {
                true // the snooze has ended: notify again now, whatever the once / weekly rule would say
            } else if (documentDays != null) {
                // An expiring document notifies once per alert (30 / 14 / 7 / 1 days), then weekly once expired.
                DocumentAlerts.shouldNotify(documentDays, reminder.dueDate, reminder.lastNotifiedAt, now, zone())
            } else {
                ReminderEngine.shouldNotify(reminder, state, now)
            }
            if (!due) continue
            if (notifier.post(reminder, vehicle, state)) {
                reminders.update(reminder.copy(lastNotifiedAt = now))
                if (snoozeEnd != null) snoozes?.clear(reminder.id)
                posted++
            }
        }
        if (posted > 0) firedStore?.recordFired(now)
        return CheckResult(posted)
    }
}
