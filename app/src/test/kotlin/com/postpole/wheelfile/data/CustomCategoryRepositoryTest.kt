package com.postpole.wheelfile.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.postpole.wheelfile.data.db.CustomCategory
import com.postpole.wheelfile.data.db.CustomCategoryDao
import com.postpole.wheelfile.data.db.DistanceUnit
import com.postpole.wheelfile.data.db.EconomyUnit
import com.postpole.wheelfile.data.db.Expense
import com.postpole.wheelfile.data.db.ExpenseCategory
import com.postpole.wheelfile.data.db.Powertrain
import com.postpole.wheelfile.data.db.Vehicle
import com.postpole.wheelfile.data.db.VehicleType
import com.postpole.wheelfile.data.db.VolumeUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CustomCategoryRepositoryTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: CustomCategoryRepository

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        repo = CustomCategoryRepository(db.customCategoryDao(), db.expenseDao(), RoomTransactor(db))
    }

    @After
    fun tearDown() = db.close()

    private suspend fun vehicleId() = db.vehicleDao().insert(
        Vehicle(
            name = "Golf", type = VehicleType.CAR, powertrain = Powertrain.PETROL, distanceUnit = DistanceUnit.KM,
            volumeUnit = VolumeUnit.L, economyDisplay = EconomyUnit.L_PER_100KM, currency = "EUR", createdAt = 1, updatedAt = 1,
        ),
    )

    private fun expense(vehicle: Long, amount: Long, customId: Long?) = Expense(
        vehicleId = vehicle, dateTime = 1, category = ExpenseCategory.OTHER, customCategoryId = customId,
        amountMinor = amount, createdAt = 1, updatedAt = 1,
    )

    @Test
    fun addThenObserveAllReturnsSortedByName() = runBlocking {
        repo.add("tolls plan")
        repo.add("Car wash")
        repo.add("Accessories 2")
        assertEquals(listOf("Accessories 2", "Car wash", "tolls plan"), repo.observeAll().first().map { it.name })
    }

    @Test
    fun addSucceedsAtFiftyAndFiftyFirstIsANoOp() = runBlocking {
        repeat(49) { assertNotNull(repo.add("Category $it")) }
        val fiftieth = repo.add("Category 49")
        assertNotNull("the 50th insert returns its id", fiftieth)
        assertEquals(50, db.customCategoryDao().getAll().size)

        val before = db.customCategoryDao().getAll()
        assertNull("the 51st insert returns no id", repo.add("Category 50"))
        assertEquals("existing rows are unchanged", before, db.customCategoryDao().getAll())
    }

    @Test
    fun addNormalisesTheName() = runBlocking {
        val id = repo.add("  Car   wash  ")!!
        assertEquals("Car wash", db.customCategoryDao().getAll().single { it.id == id }.name)
    }

    @Test
    fun renameKeepsTheIdAndUpdatesTheName() = runBlocking {
        val id = repo.add("Car wash")!!
        repo.rename(id, "Detailing")
        val row = db.customCategoryDao().getAll().single()
        assertEquals(id, row.id)
        assertEquals("Detailing", row.name)
    }

    @Test
    fun deleteClearsTheReferenceOnExpensesAndKeepsThem() = runBlocking {
        val v = vehicleId()
        val id = repo.add("Car wash")!!
        val a = db.expenseDao().insert(expense(v, 1000, id))
        val b = db.expenseDao().insert(expense(v, 2500, id))
        val c = db.expenseDao().insert(expense(v, 700, null))

        repo.delete(id)

        assertTrue(db.customCategoryDao().getAll().isEmpty())
        val all = db.expenseDao().getForVehicle(v).associateBy { it.id }
        assertEquals(3, all.size)
        listOf(a to 1000L, b to 2500L).forEach { (eid, amount) ->
            assertNull(all.getValue(eid).customCategoryId)
            assertEquals(ExpenseCategory.OTHER, all.getValue(eid).category)
            assertEquals(amount, all.getValue(eid).amountMinor)
        }
        assertEquals(expense(v, 700, null).copy(id = c), all.getValue(c))
    }

    @Test
    fun deleteIsAtomicWhenTheDeleteFails() = runBlocking {
        val v = vehicleId()
        val id = repo.add("Car wash")!!
        val e = db.expenseDao().insert(expense(v, 1000, id))
        val real = db.customCategoryDao()
        val failing = object : CustomCategoryDao by real {
            override suspend fun delete(category: CustomCategory) = error("boom")
        }
        val broken = CustomCategoryRepository(failing, db.expenseDao(), RoomTransactor(db))

        assertTrue(runCatching { broken.delete(id) }.isFailure)

        assertEquals("the reference clear was rolled back", id, db.expenseDao().getForVehicle(v).single { it.id == e }.customCategoryId)
        assertEquals(1, real.getAll().size)
    }
}
