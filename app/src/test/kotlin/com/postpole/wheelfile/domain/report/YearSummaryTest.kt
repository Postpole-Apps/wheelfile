package com.postpole.wheelfile.domain.report

import com.postpole.wheelfile.data.db.DistanceUnit
import com.postpole.wheelfile.data.db.EconomyUnit
import com.postpole.wheelfile.data.db.EnergyLog
import com.postpole.wheelfile.data.db.EnergyStream
import com.postpole.wheelfile.data.db.Expense
import com.postpole.wheelfile.data.db.ExpenseCategory
import com.postpole.wheelfile.data.db.Powertrain
import com.postpole.wheelfile.data.db.ServiceRecord
import com.postpole.wheelfile.data.db.Vehicle
import com.postpole.wheelfile.data.db.VehicleType
import com.postpole.wheelfile.data.db.VolumeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId

class YearSummaryTest {
    private val utc = ZoneId.of("UTC")
    private val now = ms(LocalDateTime.of(2026, 6, 15, 10, 0), utc)

    private fun ms(t: LocalDateTime, zone: ZoneId = utc) = t.atZone(zone).toInstant().toEpochMilli()

    private fun vehicle(powertrain: Powertrain = Powertrain.PETROL, economy: EconomyUnit = EconomyUnit.L_PER_100KM) = Vehicle(
        id = 1, name = "Car", type = VehicleType.CAR, powertrain = powertrain, distanceUnit = DistanceUnit.KM,
        volumeUnit = VolumeUnit.L, economyDisplay = economy, currency = "EUR", createdAt = 1, updatedAt = 1,
    )

    private fun log(
        id: Long, at: LocalDateTime, odometer: Double, quantity: Double, total: Long?,
        stream: EnergyStream = EnergyStream.LIQUID, zone: ZoneId = utc,
    ) = EnergyLog(
        id = id, vehicleId = 1, stream = stream, dateTime = ms(at, zone), odometer = odometer, quantity = quantity,
        totalMinor = total, isFull = true, createdAt = 1, updatedAt = 1,
    )

    private fun service(id: Long, at: LocalDateTime, total: Long?, odometer: Double? = null) = ServiceRecord(
        id = id, vehicleId = 1, dateTime = ms(at), odometer = odometer, items = listOf("Oil"), totalMinor = total, createdAt = 1, updatedAt = 1,
    )

    private fun expense(id: Long, at: LocalDateTime, minor: Long, category: ExpenseCategory = ExpenseCategory.PARKING, custom: Long? = null) = Expense(
        id = id, vehicleId = 1, dateTime = ms(at), category = category, customCategoryId = custom, amountMinor = minor,
        note = "private note", createdAt = 1, updatedAt = 1,
    )

    private fun build(v: Vehicle, logs: List<EnergyLog>, services: List<ServiceRecord>, expenses: List<Expense>, year: Int = 2026) =
        YearSummaryBuilder.build(v, logs, services, expenses, year, utc)

    // ---- boundaries ----

    @Test fun firstInstantOfJanuaryAndLastInstantOfDecemberAreInside() {
        val first = LocalDateTime.of(2026, 1, 1, 0, 0)
        val last = LocalDateTime.of(2026, 12, 31, 23, 59, 59, 999_000_000)
        val s = build(
            vehicle(),
            logs = listOf(log(1, first, 1000.0, 40.0, 5000)),
            services = emptyList(),
            expenses = listOf(expense(1, last, 700)),
        )
        assertEquals(5000L, s.energyMinor)
        assertEquals(700L, s.expenseMinor)
        assertEquals(5700L, s.totalMinor)
    }

    @Test fun entriesJustOutsideTheYearAreNotCounted() {
        val before = LocalDateTime.of(2025, 12, 31, 23, 59, 59, 999_000_000)
        val after = LocalDateTime.of(2027, 1, 1, 0, 0)
        val s = build(vehicle(), listOf(log(1, before, 1000.0, 40.0, 5000)), emptyList(), listOf(expense(1, after, 700)))
        assertTrue(s.isEmpty)
        assertEquals(0L, s.totalMinor)
    }

    @Test fun yearBoundariesUseTheDeviceTimeZone() {
        val tokyo = ZoneId.of("Asia/Tokyo")
        // 1 Jan 00:30 in Tokyo is still 31 Dec in UTC.
        val l = log(1, LocalDateTime.of(2026, 1, 1, 0, 30), 1000.0, 40.0, 5000, zone = tokyo)
        assertEquals(5000L, YearSummaryBuilder.build(vehicle(), listOf(l), emptyList(), emptyList(), 2026, tokyo).totalMinor)
        assertEquals(0L, YearSummaryBuilder.build(vehicle(), listOf(l), emptyList(), emptyList(), 2026, utc).totalMinor)
        assertEquals(5000L, YearSummaryBuilder.build(vehicle(), listOf(l), emptyList(), emptyList(), 2025, utc).totalMinor)
    }

    // ---- totals match the Reports cost series ----

    @Test fun totalsEqualTheSumOfTheReportsCostSeriesForTheYear() {
        val logs = listOf(
            log(1, LocalDateTime.of(2026, 1, 1, 8, 0), 1000.0, 40.0, 6000),
            log(2, LocalDateTime.of(2026, 5, 10, 8, 0), 1500.0, 30.0, 4500),
            log(3, LocalDateTime.of(2025, 12, 31, 8, 0), 900.0, 30.0, 4000),
        )
        val services = listOf(service(1, LocalDateTime.of(2026, 3, 3, 9, 0), 12_000))
        val expenses = listOf(expense(1, LocalDateTime.of(2026, 12, 31, 23, 0), 2500))
        val v = vehicle()
        val s = build(v, logs, services, expenses)
        val series = ReportBuilder.monthlyCosts(
            listOf(CostSource(v.currency, logs, services, expenses)), YearSummaryBuilder.window(2026, utc), utc,
        ).single()
        assertEquals(series.totalMinor, s.totalMinor)
        assertEquals(series.months.sumOf { it.energyMinor }, s.energyMinor)
        assertEquals(series.months.sumOf { it.serviceMinor }, s.serviceMinor)
        assertEquals(series.months.sumOf { it.expenseMinor }, s.expenseMinor)
        assertEquals(12, series.months.size)
        assertEquals(YearMonth.of(2026, 12), series.months.last().month)
    }

    // ---- shapes of data ----

    @Test fun petrolYearHasDistanceCostPerDistanceEconomyAndCounts() {
        val logs = listOf(
            log(1, LocalDateTime.of(2026, 2, 1, 8, 0), 1000.0, 40.0, 6000),
            log(2, LocalDateTime.of(2026, 3, 1, 8, 0), 1500.0, 30.0, 4500),
        )
        val s = build(vehicle(), logs, listOf(service(1, LocalDateTime.of(2026, 4, 1, 8, 0), 10_000, odometer = 1600.0)), emptyList())
        assertEquals(600.0, s.distance!!, 1e-9)
        assertEquals((6000 + 4500 + 10_000) / 600.0, s.costPerDistanceMinor!!, 1e-9)
        assertEquals(2, s.fuelFillUps)
        assertEquals(0, s.charges)
        assertEquals(1, s.services)
        val economy = s.economy.single()
        assertEquals(EnergyStream.LIQUID, economy.stream)
        assertEquals(6.0, economy.average, 1e-9)
    }

    @Test fun electricYearCountsChargesAndUsesKwhEconomy() {
        val ev = vehicle(Powertrain.ELECTRIC, EconomyUnit.KWH_PER_100KM)
        val logs = listOf(
            log(1, LocalDateTime.of(2026, 2, 1, 8, 0), 1000.0, 50.0, 1500, EnergyStream.ELECTRIC),
            log(2, LocalDateTime.of(2026, 3, 1, 8, 0), 1400.0, 60.0, 1800, EnergyStream.ELECTRIC),
        )
        val s = build(ev, logs, emptyList(), emptyList())
        assertEquals(0, s.fuelFillUps)
        assertEquals(2, s.charges)
        assertEquals(EconomyUnit.KWH_PER_100KM, s.economy.single().unit)
        assertEquals(15.0, s.economy.single().average, 1e-9)
        assertEquals(TopEntryKind.CHARGE, s.topEntry!!.kind)
    }

    @Test fun phevYearKeepsBothStreamsAndCombinesCostPerDistance() {
        val phev = vehicle(Powertrain.PHEV)
        val logs = listOf(
            log(1, LocalDateTime.of(2026, 2, 1, 8, 0), 1000.0, 40.0, 6000),
            log(2, LocalDateTime.of(2026, 3, 1, 8, 0), 1500.0, 30.0, 4500),
            log(3, LocalDateTime.of(2026, 2, 2, 8, 0), 1010.0, 10.0, 300, EnergyStream.ELECTRIC),
            log(4, LocalDateTime.of(2026, 3, 2, 8, 0), 1510.0, 50.0, 1500, EnergyStream.ELECTRIC),
        )
        val s = build(phev, logs, emptyList(), emptyList())
        assertEquals(listOf(EnergyStream.LIQUID, EnergyStream.ELECTRIC), s.economy.map { it.stream })
        assertEquals(2, s.fuelFillUps)
        assertEquals(2, s.charges)
        assertEquals(12_300L, s.totalMinor)
        assertEquals(12_300 / 510.0, s.costPerDistanceMinor!!, 1e-9)
    }

    @Test fun noDistanceMeansNoCostPerDistanceAndNoEconomy() {
        val s = build(vehicle(), emptyList(), listOf(service(1, LocalDateTime.of(2026, 4, 1, 8, 0), 10_000)), listOf(expense(1, LocalDateTime.of(2026, 5, 1, 8, 0), 500)))
        assertNull(s.distance)
        assertNull(s.costPerDistanceMinor)
        assertTrue(s.economy.isEmpty())
        assertEquals(10_500L, s.totalMinor)
        assertFalse(s.isEmpty)
    }

    @Test fun oneEntryIsTheMostExpensiveAndHasNoDistance() {
        val s = build(vehicle(), listOf(log(1, LocalDateTime.of(2026, 7, 4, 8, 0), 1000.0, 40.0, 6000)), emptyList(), emptyList())
        assertNull(s.distance)
        assertNull(s.costPerDistanceMinor)
        assertEquals(1, s.fuelFillUps)
        assertEquals(TopEntry(TopEntryKind.FUEL, null, 6000), s.topEntry)
    }

    @Test fun mostExpensiveEntryKeepsTheCategoryOnlyAndHidesCustomNames() {
        val logs = listOf(log(1, LocalDateTime.of(2026, 7, 4, 8, 0), 1000.0, 40.0, 6000))
        val builtIn = build(vehicle(), logs, emptyList(), listOf(expense(1, LocalDateTime.of(2026, 8, 1, 8, 0), 90_000, ExpenseCategory.INSURANCE)))
        assertEquals(TopEntry(TopEntryKind.EXPENSE, ExpenseCategory.INSURANCE, 90_000), builtIn.topEntry)
        val custom = build(vehicle(), logs, emptyList(), listOf(expense(1, LocalDateTime.of(2026, 8, 1, 8, 0), 90_000, ExpenseCategory.OTHER, custom = 7)))
        assertEquals(TopEntry(TopEntryKind.EXPENSE, null, 90_000), custom.topEntry)
    }

    @Test fun emptyYearIsEmptyWithNoTopEntry() {
        val s = build(vehicle(), emptyList(), emptyList(), emptyList(), year = 2024)
        assertTrue(s.isEmpty)
        assertNull(s.topEntry)
        assertEquals(0L, s.totalMinor)
    }

    // ---- the years on offer ----

    @Test fun yearsStartAtTheFirstEntryAndNeverBefore() {
        val logs = listOf(log(1, LocalDateTime.of(2023, 5, 1, 8, 0), 1000.0, 40.0, 6000))
        val years = YearSummaryBuilder.years(logs, emptyList(), emptyList(), isPro = true, now = now, zone = utc)
        assertEquals(listOf(2026, 2025, 2024, 2023), years.map { it.year })
        assertTrue(years.none { it.locked })
    }

    @Test fun freePlanOffersCurrentAndPreviousYearAndLocksOlderOnes() {
        val logs = listOf(log(1, LocalDateTime.of(2023, 5, 1, 8, 0), 1000.0, 40.0, 6000))
        val years = YearSummaryBuilder.years(logs, emptyList(), emptyList(), isPro = false, now = now, zone = utc)
        assertEquals(mapOf(2026 to false, 2025 to false, 2024 to true, 2023 to true), years.associate { it.year to it.locked })
    }

    @Test fun emptyVehicleOffersOnlyTheCurrentYear() {
        val years = YearSummaryBuilder.years(emptyList(), emptyList(), emptyList(), isPro = false, now = now, zone = utc)
        assertEquals(listOf(YearOption(2026, false)), years)
    }

    @Test fun freeYearIsTheYearBeforeTheCurrentOne() {
        assertEquals(2025, YearSummaryBuilder.freeFromYear(now, utc))
        assertNotNull(YearSummaryBuilder.window(2026, utc).startMillis)
    }
}
