package com.postpole.wheelfile.domain.units

import com.postpole.wheelfile.data.db.DistanceUnit
import com.postpole.wheelfile.data.db.EconomyUnit
import com.postpole.wheelfile.data.db.VolumeUnit
import com.postpole.wheelfile.domain.entry.EntryForm
import com.postpole.wheelfile.domain.entry.PriceField
import com.postpole.wheelfile.domain.entry.PriceMath
import java.math.BigDecimal
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class LocaleDefaultsJapanTest {
    @Test
    fun japanDefaultsToKilometersLitersAndYen() {
        val c = LocaleDefaults.forLocale(Locale.Builder().setLanguage("ja").setRegion("JP").build())
        assertEquals(DistanceUnit.KM, c.distance)
        assertEquals(VolumeUnit.L, c.volume)
        assertEquals(EconomyUnit.L_PER_100KM, c.economy)
        assertEquals("JPY", c.currency)
    }

    @Test
    fun yenHasNoMinorUnitButThePricePerLitreKeepsDecimals() {
        assertEquals(0, EntryForm.fractionDigits("JPY"))
        // Whole yen total is accepted as typed.
        assertEquals(5000L, PriceMath.toMinor(BigDecimal("5000"), EntryForm.fractionDigits("JPY")))
        // 30.5 L at 175.5 yen/L: the total rounds to whole yen, the unit price keeps its decimal.
        val derived = PriceMath.resolve(
            mapOf(PriceField.QUANTITY to BigDecimal("30.5"), PriceField.UNIT_PRICE to BigDecimal("175.5"), PriceField.TOTAL to null),
            listOf(PriceField.QUANTITY, PriceField.UNIT_PRICE),
            EntryForm.fractionDigits("JPY"),
        )
        assertEquals(BigDecimal("5353"), derived.total)
        assertEquals(BigDecimal("175.5"), derived.unitPrice)
        // Deriving the unit price from a whole-yen total gives a decimal price per litre.
        val unit = PriceMath.resolve(
            mapOf(PriceField.QUANTITY to BigDecimal("30.5"), PriceField.UNIT_PRICE to null, PriceField.TOTAL to BigDecimal("5353")),
            listOf(PriceField.QUANTITY, PriceField.TOTAL),
            0,
        )
        assertEquals(BigDecimal("175.508"), unit.unitPrice)
        // Stored in thousandths of a yen and read back unchanged.
        assertEquals(175_508L, PriceMath.unitPriceToStored(BigDecimal("175.508"), 0))
        assertEquals(0, BigDecimal("175.508").compareTo(PriceMath.unitPriceFromStored(175_508L, 0)))
    }
}
