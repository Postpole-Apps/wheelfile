package com.postpole.wheelfile.ui.pro

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.postpole.wheelfile.data.AppDatabase
import com.postpole.wheelfile.data.VehicleRepository
import com.postpole.wheelfile.data.db.DistanceUnit
import com.postpole.wheelfile.data.db.EconomyUnit
import com.postpole.wheelfile.data.db.Powertrain
import com.postpole.wheelfile.data.db.Vehicle
import com.postpole.wheelfile.data.db.VehicleType
import com.postpole.wheelfile.data.db.VolumeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RepositoryPaywallNumbersTest {
    private lateinit var db: AppDatabase

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
    }

    @After fun tearDown() = db.close()

    private fun vehicle(id: Long, archived: Boolean) = Vehicle(
        id = id, name = "Car $id", type = VehicleType.CAR, powertrain = Powertrain.PETROL, distanceUnit = DistanceUnit.KM,
        volumeUnit = VolumeUnit.L, economyDisplay = EconomyUnit.L_PER_100KM, currency = "EUR", year = 2021,
        archived = archived, createdAt = 1, updatedAt = 1,
    )

    @Test fun archivedVehicles_areCounted() = runBlocking {
        db.vehicleDao().insert(vehicle(1, archived = false))
        db.vehicleDao().insert(vehicle(2, archived = true))
        db.vehicleDao().insert(vehicle(3, archived = true))
        val repo = VehicleRepository(db.vehicleDao(), db.energyLogDao(), db.serviceRecordDao(), db.expenseDao())
        val numbers = RepositoryPaywallNumbers(repo, Dispatchers.Unconfined).load()
        assertEquals(3, numbers.vehicles)
        assertEquals(0, numbers.entries)
        assertEquals(0, numbers.services)
    }
}
