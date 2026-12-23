package com.postpole.wheelfile.domain.history

import com.postpole.wheelfile.data.VehicleData
import com.postpole.wheelfile.data.db.DistanceUnit
import com.postpole.wheelfile.data.db.EconomyUnit
import com.postpole.wheelfile.data.db.Expense
import com.postpole.wheelfile.data.db.ExpenseCategory
import com.postpole.wheelfile.data.db.Powertrain
import com.postpole.wheelfile.data.db.Vehicle
import com.postpole.wheelfile.data.db.VehicleType
import com.postpole.wheelfile.data.db.VolumeUnit
import com.postpole.wheelfile.domain.economy.VehicleStatsCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZoneOffset

class HistoryBuilderTest {
    private val vehicle = Vehicle(
        id = 1, name = "Golf", type = VehicleType.CAR, powertrain = Powertrain.PETROL, distanceUnit = DistanceUnit.KM,
        volumeUnit = VolumeUnit.L, economyDisplay = EconomyUnit.L_PER_100KM, currency = "EUR", createdAt = 1, updatedAt = 1,
    )

    private fun expense(id: Long, customId: Long?) = Expense(
        id = id, vehicleId = 1, dateTime = 1_700_000_000_000 + id, category = ExpenseCategory.OTHER, customCategoryId = customId,
        amountMinor = 500, createdAt = 1, updatedAt = 1,
    )

    private fun rows(expenses: List<Expense>, names: Map<Long, String>): List<HistoryRow> {
        val data = VehicleData(vehicle, emptyList(), emptyList(), expenses, VehicleStatsCalculator.compute(vehicle, emptyList(), emptyList(), expenses), names)
        return HistoryBuilder.build(data, HistoryFilter.ALL, ZoneOffset.UTC).flatMap { it.rows }
    }

    @Test
    fun expenseRowUsesTheCustomName() {
        val row = rows(listOf(expense(1, 9L)), mapOf(9L to "Car wash")).single()
        assertEquals("Car wash", row.customCategoryName)
        assertEquals(ExpenseCategory.OTHER, row.expenseCategory)
    }

    @Test
    fun editingADateReordersTheRowInHistory() {
        val day = 24L * 60 * 60 * 1000
        val base = 1_700_000_000_000L
        val a = Expense(id = 1, vehicleId = 1, dateTime = base, category = ExpenseCategory.OTHER, amountMinor = 100, createdAt = 1, updatedAt = 1)
        val b = a.copy(id = 2, dateTime = base - day)
        fun order(list: List<Expense>): List<Long> {
            val data = VehicleData(vehicle, emptyList(), emptyList(), list, VehicleStatsCalculator.compute(vehicle, emptyList(), emptyList(), list))
            return HistoryBuilder.build(data, HistoryFilter.ALL, ZoneOffset.UTC).flatMap { it.rows }.map { it.id }
        }
        assertEquals(listOf(1L, 2L), order(listOf(a, b)))
        // Row 2 is edited to a later date: same id, new position, no duplicate.
        assertEquals(listOf(2L, 1L), order(listOf(a, b.copy(dateTime = base + day))))
    }

    @Test
    fun missingCustomRowFallsBackToOther() {
        // A dangling id (a restored backup whose category row is gone) never crashes and reads as the built-in Other.
        val list = rows(listOf(expense(1, 404L), expense(2, null)), mapOf(9L to "Car wash"))
        list.forEach {
            assertNull(it.customCategoryName)
            assertEquals(ExpenseCategory.OTHER, it.expenseCategory)
        }
    }
}
