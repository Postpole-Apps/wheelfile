package com.postpole.wheelfile.domain.reminder

import com.postpole.wheelfile.data.db.DistanceUnit
import com.postpole.wheelfile.data.db.Powertrain
import com.postpole.wheelfile.data.db.Reminder
import com.postpole.wheelfile.data.db.ReminderKind
import com.postpole.wheelfile.data.db.Vehicle
import com.postpole.wheelfile.domain.entry.RecordForm
import java.time.Instant
import java.time.ZoneId

/** The suggested maintenance items offered for a new vehicle. Titles are localised by the UI, never stored here. */
enum class StarterItem { OIL_CHANGE, TYRE_ROTATION, BRAKE_CHECK, AIR_FILTER, BATTERY_CHECK, CABIN_FILTER }

/** One row of the "Add suggested reminders" checklist. */
data class StarterSuggestion(val item: StarterItem, val checkedByDefault: Boolean)

/** Pure builder for the starter reminders (no I/O, injectable clock and zone). */
object StarterReminders {
    const val OIL_KM = 10_000.0
    const val OIL_MI = 6_000.0

    private fun months(item: StarterItem): Int = when (item) {
        StarterItem.OIL_CHANGE, StarterItem.BRAKE_CHECK, StarterItem.BATTERY_CHECK, StarterItem.CABIN_FILTER -> 12
        StarterItem.TYRE_ROTATION -> 6
        StarterItem.AIR_FILTER -> 24
    }

    /** The checklist for [vehicle]: electric vehicles skip oil change and air filter and get a cabin filter instead. */
    fun suggestions(vehicle: Vehicle): List<StarterSuggestion> {
        val items = if (vehicle.powertrain == Powertrain.ELECTRIC) {
            listOf(StarterItem.TYRE_ROTATION, StarterItem.BRAKE_CHECK, StarterItem.BATTERY_CHECK, StarterItem.CABIN_FILTER)
        } else {
            listOf(StarterItem.OIL_CHANGE, StarterItem.TYRE_ROTATION, StarterItem.BRAKE_CHECK, StarterItem.AIR_FILTER, StarterItem.BATTERY_CHECK)
        }
        return items.map { StarterSuggestion(it, checkedByDefault = it == StarterItem.OIL_CHANGE || it == StarterItem.BRAKE_CHECK) }
    }

    /** The oil-change distance interval in the vehicle's own unit. */
    fun oilDistance(unit: DistanceUnit): Double = if (unit == DistanceUnit.MI) OIL_MI else OIL_KM

    /**
     * Reminders for the [selected] items, in checklist order. [currentOdometer] is the vehicle's latest odometer
     * reading, or null when it has none: then every item is date-only. Items not offered for the vehicle are ignored.
     */
    fun build(
        vehicle: Vehicle,
        selected: Set<StarterItem>,
        currentOdometer: Double?,
        now: Long,
        title: (StarterItem) -> String,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<Reminder> {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val leadDistance = RecordForm.defaultLeadDistance(vehicle.distanceUnit)
        return suggestions(vehicle).map { it.item }.filter { it in selected }.map { item ->
            val m = months(item)
            val due = ReminderEngine.dayStart(today.plusMonths(m.toLong()), zone)
            val distance = if (item == StarterItem.OIL_CHANGE && currentOdometer != null) oilDistance(vehicle.distanceUnit) else null
            Reminder(
                vehicleId = vehicle.id,
                title = title(item),
                kind = if (distance != null) ReminderKind.FIRST_OF else ReminderKind.DATE,
                dueDate = due,
                dueOdometer = distance?.let { (currentOdometer ?: 0.0) + it },
                repeatMonths = m,
                repeatDistance = distance,
                leadDays = RecordForm.DEFAULT_LEAD_DAYS,
                leadDistance = leadDistance,
            )
        }
    }
}
