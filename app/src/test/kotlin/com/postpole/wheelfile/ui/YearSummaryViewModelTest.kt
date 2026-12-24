package com.postpole.wheelfile.ui

import androidx.lifecycle.viewModelScope
import com.postpole.wheelfile.DbRule
import com.postpole.wheelfile.MainDispatcherRule
import com.postpole.wheelfile.analytics.Analytics
import com.postpole.wheelfile.analytics.AnalyticsEvents
import com.postpole.wheelfile.analytics.AnalyticsParams
import com.postpole.wheelfile.data.AppDatabase
import com.postpole.wheelfile.data.VehicleData
import com.postpole.wheelfile.data.VehicleRepository
import com.postpole.wheelfile.data.db.DistanceUnit
import com.postpole.wheelfile.data.db.EconomyUnit
import com.postpole.wheelfile.data.db.EnergyLog
import com.postpole.wheelfile.data.db.EnergyStream
import com.postpole.wheelfile.data.db.Powertrain
import com.postpole.wheelfile.data.db.Vehicle
import com.postpole.wheelfile.data.db.VehicleType
import com.postpole.wheelfile.data.db.VolumeUnit
import com.postpole.wheelfile.domain.economy.VehicleStatsCalculator
import com.postpole.wheelfile.mainAndRules
import com.postpole.wheelfile.ui.pro.PaywallTrigger
import com.postpole.wheelfile.ui.report.ReportsUiState
import com.postpole.wheelfile.ui.vehicle.VehicleDetailViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.CopyOnWriteArrayList

/** The Year summary card's year list for free and Pro, the locked year, and the `year_summary_view` event. */
@RunWith(RobolectricTestRunner::class)
class YearSummaryViewModelTest {
    private val dbRule = DbRule()
    private var db: AppDatabase by dbRule

    @get:Rule val chain: RuleChain = mainAndRules(MainDispatcherRule(), dbRule)

    private val zone = ZoneId.of("UTC")
    private val now = ms(LocalDateTime.of(2026, 6, 15, 10, 0))
    private val events = CopyOnWriteArrayList<Pair<String, Map<String, Any>>>()
    private var vm: VehicleDetailViewModel? = null

    @After fun tearDown() {
        vm?.viewModelScope?.coroutineContext?.get(kotlinx.coroutines.Job)?.cancel()
    }

    private fun ms(t: LocalDateTime) = t.atZone(zone).toInstant().toEpochMilli()

    private val vehicle = Vehicle(
        id = 1, name = "Car", type = VehicleType.CAR, powertrain = Powertrain.PETROL, distanceUnit = DistanceUnit.KM,
        volumeUnit = VolumeUnit.L, economyDisplay = EconomyUnit.L_PER_100KM, currency = "EUR", createdAt = 1, updatedAt = 1,
    )

    private fun log(id: Long, at: LocalDateTime, total: Long) = EnergyLog(
        id = id, vehicleId = 1, stream = EnergyStream.LIQUID, dateTime = ms(at), odometer = 1000.0 + id * 500, quantity = 30.0,
        totalMinor = total, isFull = true, createdAt = 1, updatedAt = 1,
    )

    private val logs = listOf(
        log(1, LocalDateTime.of(2023, 5, 1, 8, 0), 1000),
        log(2, LocalDateTime.of(2024, 5, 1, 8, 0), 2000),
        log(3, LocalDateTime.of(2025, 5, 1, 8, 0), 3000),
        log(4, LocalDateTime.of(2026, 5, 1, 8, 0), 4000),
    )

    private fun data() = VehicleData(vehicle, logs, emptyList(), emptyList(), VehicleStatsCalculator.compute(vehicle, logs))

    private fun reports(isPro: Boolean, year: Int?): ReportsUiState =
        VehicleDetailViewModel.withYearSummary(ReportsUiState(isPro = isPro), data(), year, now, zone)

    @Test fun freeListHasCurrentAndPreviousYearOpenAndOlderYearsLocked() {
        val r = reports(isPro = false, year = null)
        assertEquals(listOf(2026, 2025, 2024, 2023), r.years.map { it.year })
        assertEquals(listOf(false, false, true, true), r.years.map { it.locked })
        assertEquals(2026, r.selectedYear)
        assertEquals(4000L, r.yearSummary!!.totalMinor)
    }

    @Test fun freeUserCanOpenThePreviousYear() {
        val r = reports(isPro = false, year = 2025)
        assertEquals(2025, r.selectedYear)
        assertEquals(3000L, r.yearSummary!!.totalMinor)
    }

    @Test fun lockedYearOnTheFreePlanCarriesNoData() {
        val r = reports(isPro = false, year = 2023)
        assertEquals(2023, r.selectedYear)
        assertNull(r.yearSummary)
    }

    @Test fun proListHasNoLockAndOpensEveryYear() {
        val r = reports(isPro = true, year = 2023)
        assertTrue(r.years.none { it.locked })
        assertEquals(1000L, r.yearSummary!!.totalMinor)
    }

    @Test fun yearsBeforeTheFirstEntryAreNotOffered() {
        assertFalse(reports(isPro = true, year = null).years.any { it.year < 2023 })
        // An unknown year falls back to the current one.
        assertEquals(2026, reports(isPro = true, year = 1999).selectedYear)
    }

    @Test fun yearViewEventCarriesOnlyTheLockedFlag() {
        db = dbRule.inMemory()
        val analytics = object : Analytics {
            override fun logEvent(name: String, params: Map<String, Any>) {
                events += name to params
            }
            override fun setUserProperty(name: String, value: String?) = Unit
            override fun logScreenView(screenName: String) = Unit
            override fun recordNonFatal(throwable: Throwable) = throw throwable
        }
        val repo = VehicleRepository(db.vehicleDao(), db.energyLogDao(), db.serviceRecordDao(), db.expenseDao())
        val model = VehicleDetailViewModel(repo, 1, { false }, { now }, analytics = analytics)
        vm = model
        model.onYearSummaryViewed(locked = true)
        model.onYearSummaryViewed(locked = false)
        assertEquals(
            listOf(
                AnalyticsEvents.YEAR_SUMMARY_VIEW to mapOf<String, Any>(AnalyticsParams.LOCKED to true),
                AnalyticsEvents.YEAR_SUMMARY_VIEW to mapOf<String, Any>(AnalyticsParams.LOCKED to false),
            ),
            events.toList(),
        )
        assertEquals("year_summary_view", AnalyticsEvents.YEAR_SUMMARY_VIEW)
        assertEquals("year_summary_locked", PaywallTrigger.YEAR_SUMMARY_LOCKED.analyticsValue)
        assertFalse(PaywallTrigger.YEAR_SUMMARY_LOCKED.isHardGate)
        assertNotNull(PaywallTrigger.fromRoute("year_summary_locked"))
    }
}
