package com.postpole.wheelfile.domain.units

import com.postpole.wheelfile.data.db.DistanceUnit
import com.postpole.wheelfile.data.db.EconomyUnit
import com.postpole.wheelfile.data.db.VolumeUnit
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class LocaleDefaultsItalyTest {
    @Test
    fun italyDefaultsToKilometersLitersAndEuros() {
        val c = LocaleDefaults.forLocale(Locale.Builder().setLanguage("it").setRegion("IT").build())
        assertEquals(DistanceUnit.KM, c.distance)
        assertEquals(VolumeUnit.L, c.volume)
        assertEquals(EconomyUnit.L_PER_100KM, c.economy)
        assertEquals("EUR", c.currency)
    }
}
