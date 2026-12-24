package com.postpole.wheelfile.domain.widget

import com.postpole.wheelfile.data.db.DistanceUnit
import com.postpole.wheelfile.data.db.Powertrain
import com.postpole.wheelfile.data.db.Reminder
import com.postpole.wheelfile.data.db.ReminderKind
import com.postpole.wheelfile.domain.reminder.OdometerReading
import com.postpole.wheelfile.domain.shortcut.ShortcutKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class WidgetStateBuilderTest {
    private val zone = ZoneId.of("UTC")
    private val today = LocalDate.of(2026, 6, 15)
    private val now = today.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()

    private fun v(id: Long, name: String = "Car $id", p: Powertrain = Powertrain.PETROL, archived: Boolean = false) =
        WidgetVehicle(id, name, p, archived, DistanceUnit.KM)

    private fun inDays(days: Long) = today.plusDays(days).atStartOfDay(zone).toInstant().toEpochMilli()

    private fun dateReminder(id: Long, vehicleId: Long, days: Long, title: String = "Task $id", done: Boolean = false) =
        Reminder(id = id, vehicleId = vehicleId, title = title, kind = ReminderKind.DATE, dueDate = inDays(days), done = done)

    private fun odoReminder(id: Long, vehicleId: Long, at: Double, title: String = "Task $id") =
        Reminder(id = id, vehicleId = vehicleId, title = title, kind = ReminderKind.ODOMETER, dueOdometer = at)

    private fun build(
        vehicles: List<WidgetVehicle>,
        reminders: List<Reminder> = emptyList(),
        readings: List<OdometerReading> = emptyList(),
        lastUsed: Long? = null,
    ) = WidgetStateBuilder.build(vehicles, reminders, readings, lastUsed, now, zone)

    private fun ready(state: WidgetState) = state as WidgetState.Ready

    @Test
    fun noVehiclesIsGetStarted() {
        assertEquals(WidgetState.GetStarted, build(emptyList()))
        assertEquals(WidgetState.GetStarted, build(emptyList(), listOf(dateReminder(1, 1, 3))))
    }

    @Test
    fun onlyArchivedVehiclesIsGetStarted() {
        assertEquals(WidgetState.GetStarted, build(listOf(v(1, archived = true)), listOf(dateReminder(1, 1, 3))))
    }

    @Test
    fun noRemindersIsAllCaughtUp() {
        val state = ready(build(listOf(v(1))))
        assertNull(state.next)
        assertEquals(WidgetAddButton(ShortcutKind.FILL_UP, 1L), state.add)
    }

    @Test
    fun doneRemindersAreIgnored() {
        assertNull(ready(build(listOf(v(1)), listOf(dateReminder(1, 1, 3, done = true)))).next)
    }

    @Test
    fun showsTitleVehicleAndDaysLeft() {
        val next = ready(build(listOf(v(1, "Golf")), listOf(dateReminder(1, 1, 12, "Oil change")))).next
        assertEquals(WidgetReminder("Oil change", "Golf", WidgetDue.InDays(12)), next)
    }

    @Test
    fun dueTodayAndOverdue() {
        assertEquals(WidgetDue.Today, ready(build(listOf(v(1)), listOf(dateReminder(1, 1, 0)))).next?.due)
        assertEquals(WidgetDue.Overdue, ready(build(listOf(v(1)), listOf(dateReminder(1, 1, -4)))).next?.due)
    }

    @Test
    fun overdueBeatsUpcomingAndMostOverdueComesFirst() {
        val reminders = listOf(
            dateReminder(1, 1, 2, "Soon"),
            dateReminder(2, 1, -3, "Late"),
            dateReminder(3, 1, -10, "Very late"),
        )
        assertEquals("Very late", ready(build(listOf(v(1)), reminders)).next?.title)
    }

    @Test
    fun soonestDateWinsAmongUpcoming() {
        val reminders = listOf(dateReminder(1, 1, 40, "Later"), dateReminder(2, 1, 20, "Sooner"))
        assertEquals("Sooner", ready(build(listOf(v(1)), reminders)).next?.title)
    }

    @Test
    fun odometerReminderShowsDistanceLeftInTheVehicleUnit() {
        val readings = listOf(OdometerReading(1, now, 49_800.0))
        val vehicles = listOf(v(1, "Golf").copy(distanceUnit = DistanceUnit.MI))
        val next = ready(build(vehicles, listOf(odoReminder(1, 1, 50_300.0, "Tyres")), readings)).next
        assertEquals(WidgetDue.DistanceLeft(500.0, DistanceUnit.MI), next?.due)
    }

    @Test
    fun passedOdometerReminderIsOverdue() {
        val readings = listOf(OdometerReading(1, now, 51_000.0))
        assertEquals(WidgetDue.Overdue, ready(build(listOf(v(1)), listOf(odoReminder(1, 1, 50_000.0)), readings)).next?.due)
    }

    @Test
    fun overdueOdometerAndFutureDateRankOverdueFirst() {
        val readings = listOf(OdometerReading(1, now, 51_000.0))
        val reminders = listOf(dateReminder(1, 1, 5, "Date"), odoReminder(2, 1, 50_000.0, "Odometer"))
        assertEquals("Odometer", ready(build(listOf(v(1)), reminders, readings)).next?.title)
    }

    @Test
    fun remindersOfArchivedVehiclesAreNeverShown() {
        val vehicles = listOf(v(1, archived = true), v(2, "Polo"))
        val reminders = listOf(dateReminder(1, 1, -20, "Archived car"), dateReminder(2, 2, 30, "Polo task"))
        val next = ready(build(vehicles, reminders)).next
        assertEquals("Polo task", next?.title)
        assertEquals("Polo", next?.vehicleName)
    }

    @Test
    fun remindersOfUnknownVehiclesAreSkipped() {
        assertNull(ready(build(listOf(v(1)), listOf(dateReminder(1, 99, -5)))).next)
    }

    @Test
    fun electricVehicleGetsTheChargeButtonAndLiquidGetsFillUp() {
        assertEquals(WidgetAddButton(ShortcutKind.CHARGE, 1L), ready(build(listOf(v(1, p = Powertrain.ELECTRIC)))).add)
        assertEquals(WidgetAddButton(ShortcutKind.FILL_UP, 1L), ready(build(listOf(v(1, p = Powertrain.DIESEL)))).add)
        assertEquals(WidgetAddButton(ShortcutKind.FILL_UP, 1L), ready(build(listOf(v(1, p = Powertrain.PHEV)))).add)
    }

    @Test
    fun addButtonTargetsTheMostRecentlyUsedActiveVehicle() {
        val vehicles = listOf(v(1), v(2, p = Powertrain.ELECTRIC))
        assertEquals(WidgetAddButton(ShortcutKind.CHARGE, 2L), ready(build(vehicles, lastUsed = 2)).add)
    }

    @Test
    fun addButtonNeverTargetsAnArchivedVehicle() {
        val vehicles = listOf(v(1, archived = true, p = Powertrain.ELECTRIC), v(2))
        assertEquals(WidgetAddButton(ShortcutKind.FILL_UP, 2L), ready(build(vehicles, lastUsed = 1)).add)
    }

    @Test
    fun severalVehiclesWithoutARecentOneLeaveTheVehicleToTheGarage() {
        val add = ready(build(listOf(v(1), v(2)))).add
        assertEquals(ShortcutKind.FILL_UP, add.kind)
        assertTrue(add.vehicleId == null)
    }
}
