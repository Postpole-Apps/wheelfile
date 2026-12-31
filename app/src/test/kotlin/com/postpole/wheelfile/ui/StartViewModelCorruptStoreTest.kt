package com.postpole.wheelfile.ui

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.postpole.wheelfile.DbRule
import com.postpole.wheelfile.MainDispatcherRule
import com.postpole.wheelfile.analytics.FakeCrashReporter
import com.postpole.wheelfile.analytics.NoOpAnalytics
import com.postpole.wheelfile.data.AppDatabase
import com.postpole.wheelfile.data.SettingsRepository
import com.postpole.wheelfile.data.SettingsResetReporter
import com.postpole.wheelfile.data.createSettingsDataStore
import com.postpole.wheelfile.data.db.DistanceUnit
import com.postpole.wheelfile.data.db.EconomyUnit
import com.postpole.wheelfile.data.db.Powertrain
import com.postpole.wheelfile.data.db.Vehicle
import com.postpole.wheelfile.data.db.VehicleType
import com.postpole.wheelfile.data.db.VolumeUnit
import com.postpole.wheelfile.mainAndRules
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** A damaged settings file: the app still reaches the Garage when vehicles exist, and Welcome on a true first run. */
@RunWith(RobolectricTestRunner::class)
class StartViewModelCorruptStoreTest {
    private val temp = TemporaryFolder()
    private val dbRule = DbRule()
    private var db: AppDatabase by dbRule

    @get:Rule val chain: RuleChain = mainAndRules(MainDispatcherRule(), temp, dbRule)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val crash = FakeCrashReporter()

    @After fun tearDown() = scope.cancel()

    private fun corruptStore(): DataStore<Preferences> {
        val file = File(temp.root, "settings.preferences_pb").apply { writeBytes(ByteArray(64) { (it * 37 + 11).toByte() }) }
        return createSettingsDataStore(SettingsResetReporter(crash, NoOpAnalytics), scope) { file }
    }

    private suspend fun addVehicle() {
        db = dbRule.inMemory()
        db.vehicleDao().insert(
            Vehicle(
                name = "Golf", type = VehicleType.CAR, powertrain = Powertrain.PETROL, distanceUnit = DistanceUnit.KM,
                volumeUnit = VolumeUnit.L, economyDisplay = EconomyUnit.L_PER_100KM, currency = "EUR", createdAt = 1, updatedAt = 1,
            ),
        )
    }

    @Test fun corruptStoreWithAnExistingVehicle_goesToGarage() = runBlocking {
        addVehicle()
        val vm = StartViewModel(SettingsRepository(corruptStore()), db.vehicleDao())
        assertEquals(Routes.GARAGE, vm.startRoute.first { it != null })
        assertEquals(1, db.vehicleDao().getAll().size)
        assertEquals(listOf("datastore"), crash.areas)
    }

    @Test fun corruptStoreWithNoVehicle_isATrueFirstRun() = runBlocking {
        db = dbRule.inMemory()
        val vm = StartViewModel(SettingsRepository(corruptStore()), db.vehicleDao())
        assertEquals(Routes.WELCOME, vm.startRoute.first { it != null })
    }
}
