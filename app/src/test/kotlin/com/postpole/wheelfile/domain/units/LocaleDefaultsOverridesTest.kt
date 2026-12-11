package com.postpole.wheelfile.domain.units

import com.postpole.wheelfile.data.db.DistanceUnit
import com.postpole.wheelfile.data.db.EconomyUnit
import com.postpole.wheelfile.data.db.Powertrain
import com.postpole.wheelfile.data.db.VolumeUnit
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class LocaleDefaultsOverridesTest {
    private val base = LocaleDefaults.forLocale(Locale.GERMANY)

    @Test
    fun noOverridesEqualsBase() {
        assertEquals(base, LocaleDefaults.withOverrides(base, null, null, null, Powertrain.PETROL, "DE"))
    }

    @Test
    fun distanceAndVolumeOverridesApply() {
        val r = LocaleDefaults.withOverrides(base, DistanceUnit.MI, VolumeUnit.US_GAL, null, Powertrain.PETROL, "DE")
        assertEquals(DistanceUnit.MI, r.distance)
        assertEquals(VolumeUnit.US_GAL, r.volume)
        assertEquals(EconomyUnit.MPG_US, r.economy)
        assertEquals("EUR", r.currency)
    }

    @Test
    fun currencyOverrideApplies() {
        val r = LocaleDefaults.withOverrides(base, null, null, "CHF", Powertrain.PETROL, "DE")
        assertEquals("CHF", r.currency)
        assertEquals(base.distance, r.distance)
        assertEquals(base.volume, r.volume)
    }

    @Test
    fun cngKeepsKgDespiteVolumeOverride() {
        val cngBase = LocaleDefaults.forLocale(Locale.GERMANY, Powertrain.CNG)
        val r = LocaleDefaults.withOverrides(cngBase, null, VolumeUnit.UK_GAL, null, Powertrain.CNG, "DE")
        assertEquals(VolumeUnit.KG, r.volume)
        val h2 = LocaleDefaults.withOverrides(cngBase, null, VolumeUnit.L, null, Powertrain.HYDROGEN, "DE")
        assertEquals(VolumeUnit.KG, h2.volume)
    }
}
