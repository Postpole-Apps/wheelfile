package com.postpole.wheelfile.domain.report

import com.postpole.wheelfile.data.VehicleData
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
import com.postpole.wheelfile.domain.history.HistoryKind
import com.postpole.wheelfile.ui.vehicle.VehicleDetailViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class YearSummaryTest {
    private val zone = ZoneId.of("UTC")
    private val now = ms(LocalDateTime.of(2026, 6, 15, 10, 0))

    private fun ms(t: LocalDateTime) = t.atZone(zone).toInstant().toEpochMilli()

    private fun vehicle(powertrain: Powertrain = Powertrain.PETROL, economy: EconomyUnit = EconomyUnit.L_PER_100KM) = Vehicle(
        id = 1, name = "Car", type = VehicleType.CAR, powertrain = powertrain, distanceUnit = DistanceUnit.KM,
        volumeUnit = VolumeUnit.L, economyDisplay = economy, currency = "EUR", createdAt = 1, updatedAt = 1,
    )

    private fun log(id: Long, at: LocalDateTime, odometer: Double, quantity: Double, totalMinor: Long, stream: EnergyStream = EnergyStream.LIQUID) =
        EnergyLog(
            id = id, vehicleId = 1, stream = stream, dateTime = ms(at), odometer = odometer, quantity = quantity,
            totalMinor = totalMinor, isFull = true, createdAt = 1, updatedAt = 1,
        )

    private fun service(id: Long, at: LocalDateTime, minor: Long, odometer: Double? = null) = ServiceRecord(
        id = id, vehicleId = 1, dateTime = ms(at), odometer = odometer, items = listOf("Oil"), totalMinor = minor, createdAt = 1, updatedAt = 1,
    )

    private fun expense(id: Long, at: LocalDateTime, minor: Long) = Expense(
        id = id, vehicleId = 1, dateTime = ms(at), category = ExpenseCategory.PARKING, amountMinor = minor, createdAt = 1, updatedAt = 1,
    )

    private fun build(
        logs: List<EnergyLog> = emptyList(),
        services: List<ServiceRecord> = emptyList(),
        expenses: List<Expense> = emptyList(),
        year: Int = 2026,
        v: Vehicle = vehicle(),
    ) = YearSummaryBuilder.build(v, logs, services, expenses, year, zone)

    @Test fun boundariesAreInclusiveOn1JanAnd31Dec() {
        val logs = listOf(
            log(1, LocalDateTime.of(2025, 12, 31, 23, 59, 59), 900.0, 40.0, 9_000),
            log(2, LocalDateTime.of(2026, 1, 1, 0, 0), 1000.0, 40.0, 1_000),
            log(3, LocalDateTime.of(2026, 12, 31, 23, 59, 59), 1500.0, 40.0, 2_000),
            log(4, LocalDateTime.of(2027, 1, 1, 0, 0), 1600.0, 40.0, 9_000),
        )
        val s = build(logs)
        assertEquals(2, s.fillUps)
        assertEquals(3_000L, s.energyMinor)
        assertEquals(500.0, s.distance!!, 0.0)
    }

    @Test fun totalsEqualTheSumOfTheReportsCostSeriesForTheYear() {
        val logs = listOf(log(1, LocalDateTime.of(2026, 2, 3, 9, 0), 1000.0, 40.0, 6_000), log(2, LocalDateTime.of(2026, 9, 3, 9, 0), 1600.0, 40.0, 7_000))
        val services = listOf(service(1, LocalDateTime.of(2026, 5, 1, 9, 0), 15_000))
        val expenses = listOf(expense(1, LocalDateTime.of(2026, 12, 31, 12, 0), 2_500), expense(2, LocalDateTime.of(2025, 12, 31, 12, 0), 999))
        val s = build(logs, services, expenses)
        val series = ReportBuilder.monthlyCosts(
            listOf(CostSource("EUR", logs, services, expenses)), YearSummaryBuilder.window(2026, zone), zone,
        ).single()
        assertEquals(series.totalMinor, s.totalMinor)
        assertEquals(series.months.sumOf { it.energyMinor }, s.energyMinor)
        assertEquals(series.months.sumOf { it.serviceMinor }, s.serviceMinor)
        assertEquals(series.months.sumOf { it.expenseMinor }, s.expensesMinor)
    }

    @Test fun combustionYearHasEconomyCostPerDistanceAndTopEntry() {
        val logs = listOf(log(1, LocalDateTime.of(2026, 1, 10, 9, 0), 1000.0, 40.0, 6_000), log(2, LocalDateTime.of(2026, 3, 10, 9, 0), 1600.0, 36.0, 5_400))
        val services = listOf(service(1, LocalDateTime.of(2026, 5, 1, 9, 0), 15_000))
        val s = build(logs, services)
        assertEquals(6.0, s.averageEconomy!!, 0.0)
        assertEquals(EconomyUnit.L_PER_100KM, s.economyUnit)
        assertEquals((6_000 + 5_400 + 15_000) / 600.0, s.costPerDistanceMinor!!, 1e-9)
        assertEquals(TopEntry(HistoryKind.SERVICE, 15_000), s.topEntry)
        assertEquals(2, s.fillUps)
        assertEquals(1, s.services)
    }

    @Test fun electricVehicleUsesTheElectricUnitAndChargeLabel() {
        val v = vehicle(Powertrain.ELECTRIC, EconomyUnit.KWH_PER_100KM)
        val logs = listOf(
            log(1, LocalDateTime.of(2026, 1, 10, 9, 0), 1000.0, 50.0, 1_500, EnergyStream.ELECTRIC),
            log(2, LocalDateTime.of(2026, 2, 10, 9, 0), 1250.0, 40.0, 1_200, EnergyStream.ELECTRIC),
        )
        val s = build(logs, v = v)
        assertEquals(EconomyUnit.KWH_PER_100KM, s.economyUnit)
        assertEquals(16.0, s.averageEconomy!!, 0.0)
        assertEquals(TopEntry(HistoryKind.CHARGE, 1_500), s.topEntry)
    }

    @Test fun phevCombinesBothStreamsInTheCostTotals() {
        val v = vehicle(Powertrain.PHEV)
        val logs = listOf(
            log(1, LocalDateTime.of(2026, 1, 10, 9, 0), 1000.0, 40.0, 6_000),
            log(2, LocalDateTime.of(2026, 1, 11, 9, 0), 1000.0, 20.0, 700, EnergyStream.ELECTRIC),
            log(3, LocalDateTime.of(2026, 2, 10, 9, 0), 1400.0, 20.0, 3_000),
            log(4, LocalDateTime.of(2026, 2, 11, 9, 0), 1400.0, 20.0, 800, EnergyStream.ELECTRIC),
        )
        val s = build(logs, v = v)
        assertEquals(10_500L, s.energyMinor)
        assertEquals(4, s.fillUps)
        assertEquals(10_500 / 400.0, s.costPerDistanceMinor!!, 1e-9)
    }

    @Test fun noDistanceMeansNoCostPerDistanceOrEconomy() {
        val s = build(listOf(log(1, LocalDateTime.of(2026, 4, 1, 9, 0), 1000.0, 40.0, 6_000)))
        assertNull(s.distance)
        assertNull(s.costPerDistanceMinor)
        assertNull(s.averageEconomy)
        assertEquals(6_000L, s.totalMinor)
    }

    @Test fun oneEntryYearStillTotals() {
        val s = build(expenses = listOf(expense(1, LocalDateTime.of(2026, 7, 4, 9, 0), 4_200)))
        assertEquals(4_200L, s.totalMinor)
        assertEquals(TopEntry(HistoryKind.EXPENSE, 4_200), s.topEntry)
        assertFalse(s.isEmpty)
    }

    @Test fun emptyYearIsEmpty() {
        val s = build(expenses = listOf(expense(1, LocalDateTime.of(2025, 7, 4, 9, 0), 4_200)))
        assertTrue(s.isEmpty)
        assertEquals(0L, s.totalMinor)
        assertNull(s.topEntry)
    }

    @Test fun yearsStartAtTheFirstEntryAndNeverBeforeIt() {
        val first = listOf(expense(1, LocalDateTime.of(2023, 3, 1, 9, 0), 100))
        val pro = YearSummaryBuilder.years(emptyList(), emptyList(), first, true, now, zone)
        assertEquals(listOf(2026, 2025, 2024, 2023), pro.map { it.year })
        assertTrue(pro.none { it.locked })
    }

    @Test fun freeUsersKeepTheCurrentAndPreviousYearAndLockTheRest() {
        val first = listOf(expense(1, LocalDateTime.of(2023, 3, 1, 9, 0), 100))
        val free = YearSummaryBuilder.years(emptyList(), emptyList(), first, false, now, zone)
        assertEquals(listOf(false, false, true, true), free.map { it.locked })
    }

    @Test fun noEntriesOffersJustTheCurrentYear() {
        assertEquals(listOf(YearOption(2026, false)), YearSummaryBuilder.years(emptyList(), emptyList(), emptyList(), false, now, zone))
    }

    @Test fun yearBoundaryUsesTheDeviceZoneNotUtc() {
        val berlin = ZoneId.of("Europe/Berlin")
        // 2025-12-31 23:30 UTC is already 2026-01-01 00:30 in Berlin.
        val at = LocalDateTime.of(2025, 12, 31, 23, 30).atZone(ZoneId.of("UTC")).toInstant().toEpochMilli()
        val e = Expense(id = 1, vehicleId = 1, dateTime = at, category = ExpenseCategory.OTHER, amountMinor = 700, createdAt = 1, updatedAt = 1)
        assertEquals(700L, YearSummaryBuilder.build(vehicle(), emptyList(), emptyList(), listOf(e), 2026, berlin).totalMinor)
        assertEquals(0L, YearSummaryBuilder.build(vehicle(), emptyList(), emptyList(), listOf(e), 2025, berlin).totalMinor)
    }

    // ---- view-model state: the free/Pro year list ----

    private val data = VehicleData(
        vehicle(), emptyList(),
        listOf(service(1, LocalDateTime.of(2024, 5, 1, 9, 0), 1_000), service(2, LocalDateTime.of(2026, 1, 5, 9, 0), 2_000)),
        emptyList(),
        com.postpole.wheelfile.domain.economy.VehicleStatsCalculator.compute(vehicle(), emptyList()),
    )

    @Test fun freeStateLocksOldYearsAndHasNoSummaryForThem() {
        val free = ReportsStateFor(isPro = false, chosen = 2024)
        assertEquals(listOf(2026, 2025, 2024), free.years.map { it.year })
        assertTrue(free.yearLocked)
        assertNull(free.yearSummary)
        assertEquals(2024, free.selectedYear)
    }

    @Test fun freeStateShowsCurrentAndPreviousYear() {
        assertNotNull(ReportsStateFor(false, 2026).yearSummary)
        val previous = ReportsStateFor(false, 2025)
        assertFalse(previous.yearLocked)
        assertNotNull(previous.yearSummary)
    }

    @Test fun proStateUnlocksEveryYearWithData() {
        val pro = ReportsStateFor(isPro = true, chosen = 2024)
        assertFalse(pro.yearLocked)
        assertEquals(1_000L, pro.yearSummary!!.totalMinor)
    }

    @Test fun anUnknownYearFallsBackToTheCurrentYear() {
        assertEquals(2026, ReportsStateFor(true, 1999).selectedYear)
        assertEquals(2026, ReportsStateFor(true, null).selectedYear)
    }

    private fun ReportsStateFor(isPro: Boolean, chosen: Int?) = VehicleDetailViewModel.withYearSummary(
        com.postpole.wheelfile.ui.report.ReportsUiState(isPro = isPro), data, chosen, now, zone,
    )
}
