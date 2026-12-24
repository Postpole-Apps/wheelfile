package com.postpole.wheelfile.domain.report

import com.postpole.wheelfile.data.db.DistanceUnit
import com.postpole.wheelfile.data.db.EconomyUnit
import com.postpole.wheelfile.data.db.EnergyLog
import com.postpole.wheelfile.data.db.EnergyStream
import com.postpole.wheelfile.data.db.Expense
import com.postpole.wheelfile.data.db.ServiceRecord
import com.postpole.wheelfile.data.db.Vehicle
import com.postpole.wheelfile.domain.economy.VehicleStatsCalculator
import com.postpole.wheelfile.domain.history.HistoryKind
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** The most expensive single entry of a year. Only its kind is kept: never a note, place or name. */
data class TopEntry(val kind: HistoryKind, val amountMinor: Long)

/** One vehicle's calendar year, from the same maths as the Reports charts. Amounts are in the vehicle's currency. */
data class YearSummary(
    val year: Int,
    val currency: String,
    val energyMinor: Long,
    val serviceMinor: Long,
    val expensesMinor: Long,
    /** Per vehicle distance unit, in minor units; null without distance. */
    val costPerDistanceMinor: Double?,
    /** In the vehicle's distance unit; null when the year has no distance (fewer than two odometer readings). */
    val distance: Double?,
    val distanceUnit: DistanceUnit,
    val averageEconomy: Double?,
    val economyUnit: EconomyUnit?,
    /** Fill-ups and charges. */
    val fillUps: Int,
    val services: Int,
    val expenseCount: Int,
    val topEntry: TopEntry?,
) {
    val totalMinor: Long get() = energyMinor + serviceMinor + expensesMinor
    val isEmpty: Boolean get() = fillUps + services + expenseCount == 0
}

/** A year offered by the selector; [locked] years need Pro. */
data class YearOption(val year: Int, val locked: Boolean)

object YearSummaryBuilder {

    /** Both bounds are inclusive days in [zone]: 1 Jan 00:00 up to and including 31 Dec. */
    fun window(year: Int, zone: ZoneId = ZoneId.systemDefault()): ReportWindow =
        ReportWindow.custom(LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31), zone)

    /** Free users see the current calendar year and the one before it. */
    fun isFreeYear(year: Int, currentYear: Int): Boolean = year >= currentYear - 1

    fun currentYear(now: Long, zone: ZoneId = ZoneId.systemDefault()): Int =
        Instant.ofEpochMilli(now).atZone(zone).year

    /**
     * The years to offer, newest first: from the year of the first entry to the current year (the current year is
     * always offered). Years before the first entry are not offered. A year older than last year is locked on free.
     */
    fun years(
        logs: List<EnergyLog>,
        services: List<ServiceRecord>,
        expenses: List<Expense>,
        isPro: Boolean,
        now: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<YearOption> {
        val current = currentYear(now, zone)
        val first = listOfNotNull(
            logs.minOfOrNull { it.dateTime },
            services.minOfOrNull { it.dateTime },
            expenses.minOfOrNull { it.dateTime },
        ).minOrNull()?.let { currentYear(it, zone) }?.coerceAtMost(current) ?: current
        return (current downTo first).map { YearOption(it, locked = !isPro && !isFreeYear(it, current)) }
    }

    fun build(
        vehicle: Vehicle,
        logs: List<EnergyLog>,
        services: List<ServiceRecord>,
        expenses: List<Expense>,
        year: Int,
        zone: ZoneId = ZoneId.systemDefault(),
    ): YearSummary {
        val w = window(year, zone)
        val yLogs = logs.filter { w.contains(it.dateTime) }
        val yServices = services.filter { w.contains(it.dateTime) }
        val yExpenses = expenses.filter { w.contains(it.dateTime) }
        val stats = VehicleStatsCalculator.compute(vehicle, yLogs, yServices, yExpenses)
        val stream = stats.streams.firstOrNull { it.average != null }

        val odometers = yLogs.map { it.odometer } +
            yServices.mapNotNull { it.odometer } +
            yExpenses.mapNotNull { it.odometer }
        val distance = if (odometers.size < 2) null else (odometers.max() - odometers.min()).takeIf { it > 0.0 }

        val candidates = yLogs.map {
            TopEntry(if (it.stream == EnergyStream.ELECTRIC) HistoryKind.CHARGE else HistoryKind.FILL_UP, it.totalMinor ?: 0L)
        } + yServices.map { TopEntry(HistoryKind.SERVICE, it.totalMinor ?: 0L) } +
            yExpenses.map { TopEntry(HistoryKind.EXPENSE, it.amountMinor) }
        val top = candidates.maxByOrNull { it.amountMinor }?.takeIf { it.amountMinor > 0 }

        return YearSummary(
            year = year,
            currency = vehicle.currency,
            energyMinor = stats.costs.energyMinor,
            serviceMinor = stats.costs.serviceMinor,
            expensesMinor = stats.costs.expensesMinor,
            costPerDistanceMinor = stats.costs.costPerDistanceMinor,
            distance = distance,
            distanceUnit = vehicle.distanceUnit,
            averageEconomy = stream?.average,
            economyUnit = stream?.unit,
            fillUps = yLogs.size,
            services = yServices.size,
            expenseCount = yExpenses.size,
            topEntry = top,
        )
    }
}
