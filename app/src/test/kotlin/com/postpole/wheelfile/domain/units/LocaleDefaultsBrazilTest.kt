package com.postpole.wheelfile.domain.units

import com.postpole.wheelfile.data.db.DistanceUnit
import com.postpole.wheelfile.data.db.EconomyUnit
import com.postpole.wheelfile.data.db.Powertrain
import com.postpole.wheelfile.data.db.VolumeUnit
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class LocaleDefaultsBrazilTest {
    private val brazil = Locale.Builder().setLanguage("pt").setRegion("BR").build()

    @Test
    fun brazilDefaultsToKilometersLitersAndReais() {
        val c = LocaleDefaults.forLocale(brazil)
        assertEquals(DistanceUnit.KM, c.distance)
        assertEquals(VolumeUnit.L, c.volume)
        assertEquals(EconomyUnit.L_PER_100KM, c.economy)
        assertEquals("BRL", c.currency)
    }

    @Test
    fun brazilianElectricVehiclesUseKwhPer100Km() {
        assertEquals(EconomyUnit.KWH_PER_100KM, LocaleDefaults.forLocale(brazil, Powertrain.ELECTRIC).economy)
    }
}
