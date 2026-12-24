package com.postpole.wheelfile.domain.report

import com.postpole.wheelfile.data.db.EconomyUnit
import com.postpole.wheelfile.data.db.EnergyLog
import com.postpole.wheelfile.data.db.EnergyStream
import com.postpole.wheelfile.data.db.Expense
import com.postpole.wheelfile.data.db.ExpenseCategory
import com.postpole.wheelfile.data.db.ServiceRecord
import com.postpole.wheelfile.data.db.Vehicle
import com.postpole.wheelfile.domain.economy.EconomyEngine
import com.postpole.wheelfile.domain.economy.VehicleStatsCalculator
import com.postpole.wheelfile.domain.units.UnitConversion
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** What the single most expensive entry of a year was. Only the category is kept, never note text. */
enum class TopEntryKind { FUEL, CHARGE, SERVICE, EXPENSE }

data class TopEntry(
    val kind: TopEntryKind,
    /** Set for [TopEntryKind.EXPENSE] with a built-in category; null for a custom category (shown as "Expense"). */
    val expenseCategory: ExpenseCategory?,
    val amountMinor: Long,
)

data class YearEconomy(val stream: EnergyStream, val unit: EconomyUnit, val average: Double)

/** One vehicle's calendar year. Amounts are minor units in [currency] and are never converted. */
data class YearSummary(
    val year: Int,
    val currency: String,
    val energyMinor: Long,
    val serviceMinor: Long,
    val expenseMinor: Long,
    /** Per the vehicle's distance unit, in minor units; null without distance. */
    val costPerDistanceMinor: Double?,
    /** In the vehicle's distance unit; null without distance. */
    val distance: Double?,
    val economy: List<YearEconomy>,
    val fuelFillUps: Int,
    val charges: Int,
    val services: Int,
    /** Not shown as a count, but an expense makes a year non-empty. */
    val expenseCount: Int,
    val topEntry: TopEntry?,
) {
    val totalMinor: Long get() = energyMinor + serviceMinor + expenseMinor
    val entryCount: Int get() = fuelFillUps + charges + services + expenseCount
    val isEmpty: Boolean get() = entryCount == 0
}

/** A year the selector offers. [locked] years are Pro only. */
data class YearOption(val year: Int, val locked: Boolean)

object YearSummaryBuilder {

    /** The calendar year's window in [zone]: 1 Jan 00:00 inclusive to the next 1 Jan 00:00 exclusive. */
    fun window(year: Int, zone: ZoneId = ZoneId.systemDefault()): ReportWindow = ReportWindow(
        LocalDate.of(year, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli(),
        LocalDate.of(year + 1, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli(),
    )

    fun yearOf(millis: Long, zone: ZoneId = ZoneId.systemDefault()): Int = Instant.ofEpochMilli(millis).atZone(zone).year

    /** The oldest year the free plan can open: the current calendar year and the one before it. */
    fun freeFromYear(now: Long, zone: ZoneId = ZoneId.systemDefault()): Int = yearOf(now, zone) - 1

    /**
     * Newest first. From the year of the first entry to the current year (or the last entry's year when later); an
     * empty vehicle offers the current year. Years before the first entry are never offered. On the free plan the
     * years older than [freeFromYear] are listed with `locked = true`.
     */
    fun years(
        logs: List<EnergyLog>,
        services: List<ServiceRecord>,
        expenses: List<Expense>,
        isPro: Boolean,
        now: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<YearOption> {
        val times = logs.map { it.dateTime } + services.map { it.dateTime } + expenses.map { it.dateTime }
        val current = yearOf(now, zone)
        val first = times.minOrNull()?.let { yearOf(it, zone) } ?: current
        val last = maxOf(current, times.maxOrNull()?.let { yearOf(it, zone) } ?: current)
        val freeFrom = freeFromYear(now, zone)
        return (last downTo minOf(first, last)).map { YearOption(it, locked = !isPro && it < freeFrom) }
    }

    fun build(
        vehicle: Vehicle,
        logs: List<EnergyLog>,
        services: List<ServiceRecord>,
        expenses: List<Expense>,
        year: Int,
        zone: ZoneId = ZoneId.systemDefault(),
    ): YearSummary {
        val window = window(year, zone)
        val l = logs.filter { window.contains(it.dateTime) }
        val s = services.filter { window.contains(it.dateTime) }
        val e = expenses.filter { window.contains(it.dateTime) }
        val stats = VehicleStatsCalculator.compute(vehicle, l, s, e)

        val odometersKm = l.map { UnitConversion.toKm(it.odometer, vehicle.distanceUnit) } +
            s.mapNotNull { r -> r.odometer?.let { UnitConversion.toKm(it, vehicle.distanceUnit) } } +
            e.mapNotNull { r -> r.odometer?.let { UnitConversion.toKm(it, vehicle.distanceUnit) } }
        val distanceKm = EconomyEngine.periodDistanceKm(odometersKm)

        val candidates = buildList {
            l.forEach { add(TopEntry(if (it.stream == EnergyStream.ELECTRIC) TopEntryKind.CHARGE else TopEntryKind.FUEL, null, it.totalMinor ?: 0L)) }
            s.forEach { add(TopEntry(TopEntryKind.SERVICE, null, it.totalMinor ?: 0L)) }
            e.forEach { add(TopEntry(TopEntryKind.EXPENSE, if (it.customCategoryId == null) it.category else null, it.amountMinor)) }
        }
        val top = candidates.maxByOrNull { it.amountMinor }?.takeIf { it.amountMinor > 0 }

        return YearSummary(
            year = year,
            currency = vehicle.currency,
            energyMinor = stats.costs.energyMinor,
            serviceMinor = stats.costs.serviceMinor,
            expenseMinor = stats.costs.expensesMinor,
            costPerDistanceMinor = stats.costs.costPerDistanceMinor,
            distance = if (distanceKm > 0.0) UnitConversion.fromKm(distanceKm, vehicle.distanceUnit) else null,
            economy = stats.streams.mapNotNull { st -> st.average?.let { YearEconomy(st.stream, st.unit, it) } },
            fuelFillUps = l.count { it.stream != EnergyStream.ELECTRIC },
            charges = l.count { it.stream == EnergyStream.ELECTRIC },
            services = s.size,
            expenseCount = e.size,
            topEntry = top,
        )
    }
}
