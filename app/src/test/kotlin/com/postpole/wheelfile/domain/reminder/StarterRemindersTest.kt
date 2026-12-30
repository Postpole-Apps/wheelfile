package com.postpole.wheelfile.domain.reminder

import com.postpole.wheelfile.data.db.DistanceUnit
import com.postpole.wheelfile.data.db.EconomyUnit
import com.postpole.wheelfile.data.db.Powertrain
import com.postpole.wheelfile.data.db.ReminderKind
import com.postpole.wheelfile.data.db.Vehicle
import com.postpole.wheelfile.data.db.VehicleType
import com.postpole.wheelfile.data.db.VolumeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class StarterRemindersTest {
    private val zone = ZoneOffset.UTC
    private val today = LocalDate.of(2026, 1, 31)
    private val now = today.atTime(10, 0).toInstant(zone).toEpochMilli()

    private fun vehicle(powertrain: Powertrain = Powertrain.PETROL, unit: DistanceUnit = DistanceUnit.KM) = Vehicle(
        id = 7, name = "V", type = VehicleType.CAR, powertrain = powertrain, distanceUnit = unit,
        volumeUnit = VolumeUnit.L, economyDisplay = EconomyUnit.L_PER_100KM, currency = "EUR", createdAt = 1, updatedAt = 1,
    )

    private fun day(date: LocalDate) = date.atStartOfDay(zone).toInstant().toEpochMilli()
    private fun title(i: StarterItem) = "t-${i.name}"
    private fun build(v: Vehicle, items: Set<StarterItem>, odo: Double?) = StarterReminders.build(v, items, odo, now, ::title, zone)

    @Test fun petrolChecklist_hasFiveItems_andOnlyOilAndBrakesChecked() {
        val s = StarterReminders.suggestions(vehicle())
        assertEquals(
            listOf(StarterItem.OIL_CHANGE, StarterItem.TYRE_ROTATION, StarterItem.BRAKE_CHECK, StarterItem.AIR_FILTER, StarterItem.BATTERY_CHECK),
            s.map { it.item },
        )
        assertEquals(setOf(StarterItem.OIL_CHANGE, StarterItem.BRAKE_CHECK), s.filter { it.checkedByDefault }.map { it.item }.toSet())
    }

    @Test fun electricChecklist_skipsOilAndAirFilter_andAddsCabinFilter() {
        val s = StarterReminders.suggestions(vehicle(Powertrain.ELECTRIC)).map { it.item }
        assertEquals(listOf(StarterItem.TYRE_ROTATION, StarterItem.BRAKE_CHECK, StarterItem.BATTERY_CHECK, StarterItem.CABIN_FILTER), s)
    }

    @Test fun hybridKeepsTheOilChange() {
        assert(StarterItem.OIL_CHANGE in StarterReminders.suggestions(vehicle(Powertrain.HYBRID)).map { it.item })
    }

    @Test fun oilChange_withOdometerInKm_isFirstOf12MonthsOr10000Km() {
        val r = build(vehicle(), setOf(StarterItem.OIL_CHANGE), odo = 45_000.0).single()
        assertEquals(ReminderKind.FIRST_OF, r.kind)
        assertEquals(day(LocalDate.of(2027, 1, 31)), r.dueDate)
        assertEquals(55_000.0, r.dueOdometer!!, 0.0)
        assertEquals(12, r.repeatMonths)
        assertEquals(10_000.0, r.repeatDistance!!, 0.0)
        assertEquals(500.0, r.leadDistance!!, 0.0)
        assertEquals("t-OIL_CHANGE", r.title)
        assertEquals(7L, r.vehicleId)
    }

    @Test fun oilChange_inMiles_uses6000Miles() {
        val r = build(vehicle(unit = DistanceUnit.MI), setOf(StarterItem.OIL_CHANGE), odo = 20_000.0).single()
        assertEquals(26_000.0, r.dueOdometer!!, 0.0)
        assertEquals(6_000.0, r.repeatDistance!!, 0.0)
        assertEquals(300.0, r.leadDistance!!, 0.0)
    }

    @Test fun oilChange_withoutOdometer_isDateOnly() {
        val r = build(vehicle(), setOf(StarterItem.OIL_CHANGE), odo = null).single()
        assertEquals(ReminderKind.DATE, r.kind)
        assertNull(r.dueOdometer)
        assertNull(r.repeatDistance)
        assertEquals(day(LocalDate.of(2027, 1, 31)), r.dueDate)
    }

    @Test fun otherItems_areDateOnly_evenWithAnOdometer() {
        val all = StarterItem.entries.toSet()
        val rs = build(vehicle(), all, odo = 1_000.0).filter { it.title != "t-OIL_CHANGE" }
        assertEquals(listOf(ReminderKind.DATE), rs.map { it.kind }.distinct())
        assert(rs.all { it.dueOdometer == null && it.repeatDistance == null })
    }

    @Test fun intervals_are6_12_24Months() {
        val rs = build(vehicle(), StarterItem.entries.toSet(), odo = null).associateBy { it.title }
        assertEquals(day(LocalDate.of(2026, 7, 31)), rs.getValue("t-TYRE_ROTATION").dueDate)
        assertEquals(day(LocalDate.of(2027, 1, 31)), rs.getValue("t-BRAKE_CHECK").dueDate)
        assertEquals(day(LocalDate.of(2027, 1, 31)), rs.getValue("t-BATTERY_CHECK").dueDate)
        assertEquals(day(LocalDate.of(2028, 1, 31)), rs.getValue("t-AIR_FILTER").dueDate)
    }

    @Test fun electric_ignoresSelectedItemsThatAreNotOffered() {
        val rs = build(vehicle(Powertrain.ELECTRIC), StarterItem.entries.toSet(), odo = 5.0)
        assertEquals(4, rs.size)
        assert(rs.none { it.title == "t-OIL_CHANGE" || it.title == "t-AIR_FILTER" })
    }

    @Test fun onlySelectedItemsAreBuilt_inChecklistOrder() {
        val rs = build(vehicle(), setOf(StarterItem.BATTERY_CHECK, StarterItem.TYRE_ROTATION, StarterItem.BRAKE_CHECK), odo = null)
        assertEquals(listOf("t-TYRE_ROTATION", "t-BRAKE_CHECK", "t-BATTERY_CHECK"), rs.map { it.title })
        assertEquals(0, build(vehicle(), emptySet(), odo = null).size)
    }
}
