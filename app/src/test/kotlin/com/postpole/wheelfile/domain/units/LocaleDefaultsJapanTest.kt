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
    fun yenHasNoMinorUnit() {
        assertEquals(0, EntryForm.fractionDigits("JPY"))
    }

    @Test
    fun wholeYenTotalsAndDecimalPricePerLitreBothWork() {
        fun d(s: String) = BigDecimal(s)
        // 172.5 yen per litre is a decimal unit price; the total is rounded to whole yen.
        val total = PriceMath.resolve(
            mapOf(PriceField.QUANTITY to d("35.5"), PriceField.UNIT_PRICE to d("172.5"), PriceField.TOTAL to null),
            emptyList(),
            EntryForm.fractionDigits("JPY"),
        )
        assertEquals(PriceField.TOTAL, total.derived)
        assertEquals(d("6124"), total.total)
        // A whole-yen total and a litre count give the price per litre with decimals.
        val unit = PriceMath.resolve(
            mapOf(PriceField.QUANTITY to d("40"), PriceField.UNIT_PRICE to null, PriceField.TOTAL to d("6900")),
            emptyList(),
            0,
        )
        assertEquals(d("172.500"), unit.unitPrice)
        // The typed text "172.5" parses, and it survives storage (thousandths of a yen).
        assertEquals(d("172.5"), EntryForm.parseDecimal("172.5"))
        val stored = PriceMath.unitPriceToStored(d("172.5"), 0)
        assertEquals(0, d("172.5").compareTo(PriceMath.unitPriceFromStored(stored, 0)))
        assertEquals(6900L, PriceMath.toMinor(d("6900"), 0))
    }
}
