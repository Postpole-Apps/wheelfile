package com.postpole.wheelfile.domain.history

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
import com.postpole.wheelfile.domain.economy.VehicleStatsCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class HistoryFilterTest {
    private val day = 24L * 60 * 60 * 1_000
    private val t0 = 1_700_000_000_000L

    private val vehicle = Vehicle(
        id = 1, name = "Golf", type = VehicleType.CAR, powertrain = Powertrain.PETROL, distanceUnit = DistanceUnit.KM,
        volumeUnit = VolumeUnit.L, economyDisplay = EconomyUnit.L_PER_100KM, currency = "EUR", createdAt = 1, updatedAt = 1,
    )

    private val logs = listOf(
        EnergyLog(
            id = 1, vehicleId = 1, stream = EnergyStream.LIQUID, dateTime = t0, odometer = 1000.0, quantity = 40.0,
            totalMinor = 5_000, isFull = true, note = "Winter fill before the trip", createdAt = 1, updatedAt = 1,
        ),
        EnergyLog(
            id = 2, vehicleId = 1, stream = EnergyStream.ELECTRIC, dateTime = t0 + day, odometer = 1200.0, quantity = 30.0,
            totalMinor = 900, isFull = true, createdAt = 1, updatedAt = 1,
        ),
    )
    private val services = listOf(
        ServiceRecord(
            id = 1, vehicleId = 1, dateTime = t0 + 2 * day, odometer = 1300.0, items = listOf("Tyre change", "Oil"),
            totalMinor = 20_000, workshop = "Müller Garage", note = "Brakes squeak", createdAt = 1, updatedAt = 1,
        ),
    )
    private val expenses = listOf(
        Expense(
            id = 1, vehicleId = 1, dateTime = t0 + 3 * day, category = ExpenseCategory.PARKING, amountMinor = 500,
            note = "Airport", createdAt = 1, updatedAt = 1,
        ),
        Expense(
            id = 2, vehicleId = 1, dateTime = t0 + 4 * day, category = ExpenseCategory.OTHER, customCategoryId = 7,
            amountMinor = 1_500, createdAt = 1, updatedAt = 1,
        ),
    )

    private val data = VehicleData(
        vehicle, logs, services, expenses, VehicleStatsCalculator.compute(vehicle, logs, services, expenses),
        customCategoryNames = mapOf(7L to "Caravan Café"),
    )

    private val labels: (ExpenseCategory) -> String = { if (it == ExpenseCategory.PARKING) "Parking" else "Other" }

    private fun rows(filter: HistoryFilter = HistoryFilter.ALL, query: String = "") =
        HistoryBuilder.build(data, filter, ZoneOffset.UTC, rowFilter = HistorySearch.predicate(query, labels))
            .flatMap { it.rows }

    private fun ids(filter: HistoryFilter = HistoryFilter.ALL, query: String = "") =
        rows(filter, query).map { it.kind to it.id }

    @Test fun chips_narrowByKind() {
        assertEquals(5, rows(HistoryFilter.ALL).size)
        assertEquals(listOf(HistoryKind.FILL_UP to 1L), ids(HistoryFilter.FUEL))
        assertEquals(listOf(HistoryKind.CHARGE to 2L), ids(HistoryFilter.CHARGING))
        assertEquals(listOf(HistoryKind.SERVICE to 1L), ids(HistoryFilter.SERVICE))
        assertEquals(2, rows(HistoryFilter.EXPENSES).size)
    }

    @Test fun search_noteOfEachKind() {
        assertEquals(listOf(HistoryKind.FILL_UP to 1L), ids(query = "winter"))
        assertEquals(listOf(HistoryKind.SERVICE to 1L), ids(query = "squeak"))
        assertEquals(listOf(HistoryKind.EXPENSE to 1L), ids(query = "airport"))
    }

    @Test fun search_serviceItem() = assertEquals(listOf(HistoryKind.SERVICE to 1L), ids(query = "tyre"))

    @Test fun search_workshop() = assertEquals(listOf(HistoryKind.SERVICE to 1L), ids(query = "garage"))

    @Test fun search_categoryLabel() = assertEquals(listOf(HistoryKind.EXPENSE to 1L), ids(query = "parking"))

    @Test fun search_customCategoryName() = assertEquals(listOf(HistoryKind.EXPENSE to 2L), ids(query = "caravan"))

    @Test fun search_ignoresCaseAccentsAndPadding() {
        val expected = listOf(HistoryKind.SERVICE to 1L)
        assertEquals(expected, ids(query = "MULLER"))
        assertEquals(expected, ids(query = "  müller  "))
        assertEquals(listOf(HistoryKind.EXPENSE to 2L), ids(query = "CAFE"))
        assertEquals(listOf(HistoryKind.EXPENSE to 2L), ids(query = "café"))
    }

    @Test fun search_emptyOrBlankQuery_changesNothing() {
        assertEquals(ids(), ids(query = ""))
        assertEquals(ids(), ids(query = "   "))
        assertTrue(HistorySearch.predicate("  ", labels) == null)
    }

    @Test fun search_noMatch_isEmpty() {
        assertTrue(rows(query = "zzz").isEmpty())
        assertTrue(HistoryBuilder.build(data, HistoryFilter.ALL, ZoneOffset.UTC, rowFilter = HistorySearch.predicate("zzz", labels)).isEmpty())
    }

    @Test fun chipAndSearch_combine() {
        assertTrue(ids(HistoryFilter.FUEL, "tyre").isEmpty())
        assertEquals(listOf(HistoryKind.SERVICE to 1L), ids(HistoryFilter.SERVICE, "tyre"))
    }

    @Test fun order_isTheUnfilteredOrderMinusHiddenRows() {
        val all = ids()
        val filtered = ids(query = "a").toSet()
        assertEquals(all.filter { it in filtered }, ids(query = "a"))
    }
}
