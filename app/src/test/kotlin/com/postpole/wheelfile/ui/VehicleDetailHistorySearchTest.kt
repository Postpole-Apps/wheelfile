package com.postpole.wheelfile.ui

import androidx.lifecycle.viewModelScope
import com.postpole.wheelfile.DbRule
import com.postpole.wheelfile.MainDispatcherRule
import com.postpole.wheelfile.analytics.Analytics
import com.postpole.wheelfile.analytics.AnalyticsEvents
import com.postpole.wheelfile.analytics.AnalyticsParams
import com.postpole.wheelfile.data.AppDatabase
import com.postpole.wheelfile.data.VehicleRepository
import com.postpole.wheelfile.data.db.DistanceUnit
import com.postpole.wheelfile.data.db.EconomyUnit
import com.postpole.wheelfile.data.db.Powertrain
import com.postpole.wheelfile.data.db.ServiceRecord
import com.postpole.wheelfile.data.db.Vehicle
import com.postpole.wheelfile.data.db.VehicleType
import com.postpole.wheelfile.data.db.VolumeUnit
import com.postpole.wheelfile.domain.history.HistoryFilter
import com.postpole.wheelfile.mainAndRules
import com.postpole.wheelfile.ui.vehicle.VehicleDetailUiState
import com.postpole.wheelfile.ui.vehicle.VehicleDetailViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicReference

/** The History chip and search text live in the view model: they survive rotation and tab switches, and log no text. */
@RunWith(RobolectricTestRunner::class)
class VehicleDetailHistorySearchTest {
    private val dbRule = DbRule()
    private var db: AppDatabase by dbRule

    @get:Rule val chain: RuleChain = mainAndRules(MainDispatcherRule(), dbRule)

    private val now = 1_700_000_000_000L
    private val events = CopyOnWriteArrayList<Pair<String, Map<String, Any>>>()
    private val analytics = object : Analytics {
        override fun logEvent(name: String, params: Map<String, Any>) {
            events += name to params
        }
        override fun setUserProperty(name: String, value: String?) = Unit
        override fun logScreenView(screenName: String) = Unit
        override fun recordNonFatal(throwable: Throwable) = Unit
    }
    private val scope = CoroutineScope(Dispatchers.Default)
    private lateinit var vm: VehicleDetailViewModel
    private val latest = AtomicReference(VehicleDetailUiState())
    private var collector: Job? = null

    @Before
    fun setUp() {
        db = dbRule.inMemory()
        val repo = VehicleRepository(db.vehicleDao(), db.energyLogDao(), db.serviceRecordDao(), db.expenseDao())
        val id = runBlocking {
            db.vehicleDao().insert(
                Vehicle(
                    name = "Golf", type = VehicleType.CAR, powertrain = Powertrain.PETROL, distanceUnit = DistanceUnit.KM,
                    volumeUnit = VolumeUnit.L, economyDisplay = EconomyUnit.L_PER_100KM, currency = "EUR",
                    createdAt = 1, updatedAt = 1,
                ),
            )
        }
        runBlocking {
            db.serviceRecordDao().insert(
                ServiceRecord(vehicleId = id, dateTime = now, items = listOf("Tyre change"), createdAt = 1, updatedAt = 1),
            )
        }
        vm = VehicleDetailViewModel(repo, id, { false }, { now }, analytics = analytics)
        collect()
        poll { latest.get().data != null }
    }

    @After
    fun tearDown() {
        scope.cancel()
        vm.viewModelScope.cancel()
    }

    private fun collect() {
        collector = scope.launch { vm.state.collect { latest.set(it) } }
    }

    private fun poll(condition: () -> Boolean) = runBlocking {
        withTimeout(10_000) { while (!condition()) delay(20) }
    }

    @Test fun defaults_areAllAndEmptySearch() {
        assertEquals(HistoryFilter.ALL, latest.get().historyFilter)
        assertEquals("", latest.get().historyQuery)
    }

    @Test fun filterAndSearch_areKeptAcrossResubscribe() {
        vm.setFilter(HistoryFilter.SERVICE)
        vm.setSearch("Tyre")
        poll { latest.get().historyQuery == "Tyre" && latest.get().historyFilter == HistoryFilter.SERVICE }
        // A rotation or tab switch drops the UI collector and starts a new one on the same view model.
        collector?.cancel()
        collect()
        poll { latest.get().data != null }
        assertEquals(HistoryFilter.SERVICE, latest.get().historyFilter)
        assertEquals("Tyre", latest.get().historyQuery)
    }

    @Test fun clearHistoryFilters_resetsChipAndSearch() {
        vm.setFilter(HistoryFilter.EXPENSES)
        vm.setSearch("x")
        poll { latest.get().historyQuery == "x" }
        vm.clearHistoryFilters()
        poll { latest.get().historyQuery.isEmpty() && latest.get().historyFilter == HistoryFilter.ALL }
    }

    @Test fun analytics_logsKindOnly_neverTheSearchText() {
        vm.setFilter(HistoryFilter.ALL)
        vm.setFilter(HistoryFilter.FUEL)
        vm.setFilter(HistoryFilter.CHARGING)
        vm.setFilter(HistoryFilter.SERVICE)
        vm.setFilter(HistoryFilter.EXPENSES)
        vm.setSearch("secret")
        vm.setSearch("secret tyre")
        vm.setSearch("")
        vm.setSearch("again")
        val logged = events.filter { it.first == AnalyticsEvents.HISTORY_FILTER }
        assertEquals(
            listOf("fuel", "fuel", "service", "expense", "search", "search"),
            logged.map { it.second[AnalyticsParams.KIND] },
        )
        assertTrue(logged.all { it.second.keys == setOf(AnalyticsParams.KIND) })
    }
}
