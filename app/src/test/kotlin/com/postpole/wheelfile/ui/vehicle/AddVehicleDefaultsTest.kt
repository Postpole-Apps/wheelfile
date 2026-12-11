package com.postpole.wheelfile.ui.vehicle

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.postpole.wheelfile.analytics.NoOpAnalytics
import com.postpole.wheelfile.data.AppDatabase
import com.postpole.wheelfile.data.VehicleRepository
import com.postpole.wheelfile.data.db.DistanceUnit
import com.postpole.wheelfile.data.db.Powertrain
import com.postpole.wheelfile.data.db.VolumeUnit
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import com.postpole.wheelfile.CloseAfter
import com.postpole.wheelfile.DB_RULE_ORDER
import com.postpole.wheelfile.MAIN_RULE_ORDER
import com.postpole.wheelfile.MainDispatcherRule
import org.junit.Rule
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Locale

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class AddVehicleDefaultsTest {
    @get:Rule(order = MAIN_RULE_ORDER) val mainRule = MainDispatcherRule()
    @get:Rule(order = DB_RULE_ORDER) val dbRule = CloseAfter { if (::db.isInitialized) db.close() }

    private lateinit var db: AppDatabase
    private lateinit var repo: VehicleRepository
    private val now = 1_700_000_000_000L

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = VehicleRepository(db.vehicleDao(), db.energyLogDao(), db.serviceRecordDao(), db.expenseDao())
    }

    private fun vm(
        overrides: Flow<UnitOverrides>,
        locale: Locale = Locale.US,
        handle: SavedStateHandle = SavedStateHandle(),
    ) = AddVehicleViewModel(
        repo = repo, isPro = { false }, markOnboardingDone = {}, analytics = NoOpAnalytics, locale = locale,
        unitOverrides = overrides, savedState = handle, clock = { now },
    )

    @Test
    fun newVehicleUsesSettingsCurrency() {
        val vm = vm(flowOf(UnitOverrides(currency = "EUR")), Locale.US)
        assertEquals("EUR", vm.state.value.units.currency)
    }

    @Test
    fun newVehicleUsesDistanceDefault_mi() {
        val vm = vm(flowOf(UnitOverrides(distance = DistanceUnit.MI)), Locale.GERMANY)
        assertEquals(DistanceUnit.MI, vm.state.value.units.distance)
        assertEquals(VolumeUnit.L, vm.state.value.units.volume)
    }

    @Test
    fun userChipChangeIsNotOverwrittenByLateSettings() {
        val late = MutableSharedFlow<UnitOverrides>()
        val vm = vm(late, Locale.GERMANY)
        vm.setDistance(DistanceUnit.MI)
        runBlocking { late.emit(UnitOverrides(distance = DistanceUnit.KM, volume = VolumeUnit.US_GAL, currency = "CHF")) }
        assertEquals(DistanceUnit.MI, vm.state.value.units.distance)
        assertEquals(VolumeUnit.L, vm.state.value.units.volume)
        assertEquals("EUR", vm.state.value.units.currency)
    }

    @Test
    fun lateSettingsApplyWhenUntouched() {
        val late = MutableSharedFlow<UnitOverrides>()
        val vm = vm(late, Locale.GERMANY)
        assertEquals(DistanceUnit.KM, vm.state.value.units.distance)
        runBlocking { late.emit(UnitOverrides(distance = DistanceUnit.MI)) }
        assertEquals(DistanceUnit.MI, vm.state.value.units.distance)
    }

    @Test
    fun powertrainSwitchReappliesOverridesNotLocale() {
        val vm = vm(flowOf(UnitOverrides(distance = DistanceUnit.MI, volume = VolumeUnit.UK_GAL)), Locale.GERMANY)
        vm.setPowertrain(Powertrain.CNG)
        assertEquals(VolumeUnit.KG, vm.state.value.units.volume)
        vm.setPowertrain(Powertrain.PETROL)
        assertEquals(VolumeUnit.UK_GAL, vm.state.value.units.volume)
        assertEquals(DistanceUnit.MI, vm.state.value.units.distance)
    }

    @Test
    fun userChipSurvivesPowertrainSwitch() {
        val vm = vm(flowOf(UnitOverrides(volume = VolumeUnit.UK_GAL)), Locale.GERMANY)
        vm.setVolume(VolumeUnit.US_GAL)
        vm.setPowertrain(Powertrain.DIESEL)
        assertEquals(VolumeUnit.US_GAL, vm.state.value.units.volume)
    }

    @Test
    fun touchedUnitsSurviveProcessDeath() {
        val handle = SavedStateHandle()
        val first = vm(flowOf(UnitOverrides()), Locale.GERMANY, handle)
        first.setDistance(DistanceUnit.MI)
        first.setCurrency("GBP")

        val restored = vm(flowOf(UnitOverrides(distance = DistanceUnit.KM, currency = "USD")), Locale.GERMANY, handle)
        assertEquals(DistanceUnit.MI, restored.state.value.units.distance)
        assertEquals("GBP", restored.state.value.units.currency)
    }

    @Test
    fun savedVehicleStoresDefaults() {
        val vm = vm(flowOf(UnitOverrides(DistanceUnit.MI, VolumeUnit.US_GAL, "EUR")), Locale.US)
        vm.setName("Daily")
        vm.save()
        val saved = runBlocking { withTimeout(10_000) { vm.events.first() } }
        val id = (saved as AddVehicleEvent.Saved).vehicleId
        val v = runBlocking { db.vehicleDao().get(id)!! }
        assertEquals(DistanceUnit.MI, v.distanceUnit)
        assertEquals(VolumeUnit.US_GAL, v.volumeUnit)
        assertEquals("EUR", v.currency)
    }
}
