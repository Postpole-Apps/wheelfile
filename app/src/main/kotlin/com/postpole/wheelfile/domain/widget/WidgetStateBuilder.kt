package com.postpole.wheelfile.domain.widget

import com.postpole.wheelfile.data.db.DistanceUnit
import com.postpole.wheelfile.data.db.Powertrain
import com.postpole.wheelfile.data.db.Reminder
import com.postpole.wheelfile.domain.reminder.OdometerReading
import com.postpole.wheelfile.domain.reminder.ReminderEngine
import com.postpole.wheelfile.domain.reminder.ReminderState
import com.postpole.wheelfile.domain.reminder.ReminderStatus
import com.postpole.wheelfile.domain.shortcut.ShortcutKind
import com.postpole.wheelfile.domain.shortcut.ShortcutTargetResolver
import com.postpole.wheelfile.domain.shortcut.ShortcutVehicle
import java.time.ZoneId
import kotlin.math.abs

/** The few vehicle fields the widget needs. Kept free of Room types so the rules are plain JVM code. */
data class WidgetVehicle(
    val id: Long,
    val name: String,
    val powertrain: Powertrain,
    val archived: Boolean,
    val distanceUnit: DistanceUnit,
) {
    fun toShortcutVehicle() = ShortcutVehicle(id, name, powertrain, archived)
}

/** How soon the shown reminder is due. The widget turns it into text in the current language. */
sealed interface WidgetDue {
    data object Overdue : WidgetDue
    data object Today : WidgetDue
    data class InDays(val days: Int) : WidgetDue
    data class DistanceLeft(val distance: Double, val unit: DistanceUnit) : WidgetDue
    data object DueSoon : WidgetDue
}

data class WidgetReminder(val title: String, val vehicleName: String, val due: WidgetDue)

/**
 * The quick-add button. [vehicleId] is the preferred vehicle (null when several vehicles exist and none was used
 * recently: the tap then lands in the Garage, decided by `ShortcutTargetResolver` at tap time like a launcher shortcut).
 */
data class WidgetAddButton(val kind: ShortcutKind, val vehicleId: Long?)

sealed interface WidgetState {
    /** No usable vehicle (nothing set up yet, or after Delete all data): "Open Wheelfile to get started". */
    data object GetStarted : WidgetState

    /** [next] is null when nothing is open: "All caught up". */
    data class Ready(val next: WidgetReminder?, val add: WidgetAddButton) : WidgetState
}

/** Pure rules for what the home-screen widget shows. Archived vehicles are never shown or targeted. */
object WidgetStateBuilder {
    /** Same cut-off as the status pill on the Reminders screen: a date further out than this yields to a known distance. */
    private const val SHORT_DATE_DAYS = 60L
    private const val DAY_MS = 86_400_000L

    fun build(
        vehicles: List<WidgetVehicle>,
        reminders: List<Reminder>,
        readings: List<OdometerReading>,
        lastUsedVehicleId: Long?,
        now: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): WidgetState {
        val active = vehicles.filter { !it.archived }
        if (active.isEmpty()) return WidgetState.GetStarted

        val preferred = ShortcutTargetResolver.preferredVehicle(active.map { it.toShortcutVehicle() }, lastUsedVehicleId)
        val add = WidgetAddButton(preferred?.defaultKind ?: ShortcutKind.FILL_UP, preferred?.id)

        val byVehicle = active.associateBy { it.id }
        val readingsByVehicle = readings.groupBy { it.vehicleId }
        val candidates = reminders.asSequence()
            .filter { !it.done }
            .mapNotNull { reminder ->
                val vehicle = byVehicle[reminder.vehicleId] ?: return@mapNotNull null
                val usage = ReminderEngine.usage(readingsByVehicle[vehicle.id].orEmpty(), now)
                Candidate(reminder, vehicle, ReminderEngine.evaluate(reminder, usage, now, zone), now)
            }
            .toList()
        val top = candidates.minWithOrNull(
            compareByDescending<Candidate> { it.state.status }.thenBy { it.effectiveDays }.thenBy { it.reminder.id },
        )
        return WidgetState.Ready(top?.toWidgetReminder(), add)
    }

    private class Candidate(val reminder: Reminder, val vehicle: WidgetVehicle, val state: ReminderState, now: Long) {
        /** Days until the earlier of the date trigger and the projected odometer date, for ranking within one status. */
        val effectiveDays: Long = listOfNotNull(
            state.daysLeft,
            state.estimatedDueDate?.let { (it - now) / DAY_MS },
        ).minOrNull() ?: if (state.distanceLeft != null && state.distanceLeft <= 0.0) -1L else Long.MAX_VALUE

        fun toWidgetReminder() = WidgetReminder(reminder.title, vehicle.name, due())

        private fun due(): WidgetDue {
            val days = state.daysLeft
            val distance = state.distanceLeft
            return when {
                state.status == ReminderStatus.OVERDUE -> WidgetDue.Overdue
                days != null && days <= 0 -> WidgetDue.Today
                days != null && (distance == null || days <= SHORT_DATE_DAYS) -> WidgetDue.InDays(days.toInt())
                distance != null -> WidgetDue.DistanceLeft(abs(distance), vehicle.distanceUnit)
                else -> WidgetDue.DueSoon
            }
        }
    }
}
