package com.postpole.wheelfile.domain.entry

import com.postpole.wheelfile.data.db.ChargerType
import com.postpole.wheelfile.data.db.DistanceUnit
import com.postpole.wheelfile.data.db.EconomyUnit
import com.postpole.wheelfile.data.db.EnergyLog
import com.postpole.wheelfile.data.db.EnergyStream
import com.postpole.wheelfile.data.db.Powertrain
import com.postpole.wheelfile.data.db.Vehicle
import com.postpole.wheelfile.data.db.VehicleType
import com.postpole.wheelfile.data.db.VolumeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EntryFormEditTest {
    private val day = 24L * 60 * 60 * 1000
    private val t0 = 1_700_000_000_000L

    private fun vehicle(powertrain: Powertrain = Powertrain.PETROL) = Vehicle(
        id = 1, name = "Golf", type = VehicleType.CAR, powertrain = powertrain, distanceUnit = DistanceUnit.KM,
        volumeUnit = VolumeUnit.L, economyDisplay = EconomyUnit.L_PER_100KM, currency = "EUR", createdAt = 0, updatedAt = 0,
    )

    /** 40.37 L at 1.853 per L is 74.80561, stored as 7481 minor: the stored total does not round-trip. */
    private fun stored(
        stream: EnergyStream = EnergyStream.LIQUID,
        unit: Long? = 185_300L,
        total: Long? = 7_481L,
    ) = EnergyLog(
        id = 7, vehicleId = 1, stream = stream, dateTime = t0, odometer = 12_345.5, quantity = 40.37,
        pricePerUnitMinor = unit, totalMinor = total, isFull = true, importSource = "csv", importKey = "k-1",
        createdAt = 111, updatedAt = 222,
    )

    @Test fun fromEnergyLog_roundTripsOdometerQuantityPriceAndTotal() {
        val form = EntryForm.fromEnergyLog(stored(), vehicle())
        assertEquals("12345.5", form.odometer)
        assertEquals("40.37", form.quantity)
        assertEquals("1.853", form.unitPrice)
        assertEquals("74.81", form.total)
        assertEquals(listOf(PriceField.UNIT_PRICE, PriceField.QUANTITY, PriceField.TOTAL), form.editOrder)
        assertEquals(false, form.warningConfirmed)
    }

    @Test fun fromEnergyLog_chargeUsesElectricStream_andSocFields() {
        val log = stored(stream = EnergyStream.ELECTRIC).copy(chargerType = ChargerType.DC_FAST, socStart = 20, socEnd = 80)
        val form = EntryForm.fromEnergyLog(log, vehicle(Powertrain.PHEV))
        assertTrue(form.isCharge)
        assertEquals(ChargerType.DC_FAST, form.charger)
        assertEquals("20", form.socStart)
        assertEquals("80", form.socEnd)
    }

    @Test fun fromEnergyLog_nullOptionalFieldsBecomeEmptyStrings() {
        val form = EntryForm.fromEnergyLog(stored(unit = null, total = null), vehicle())
        assertEquals("", form.unitPrice)
        assertEquals("", form.total)
        assertEquals("", form.fuelGrade)
        assertEquals("", form.station)
        assertEquals("", form.note)
        assertNull(form.charger)
        assertEquals("", form.socStart)
        assertEquals("", form.socEnd)
    }

    @Test fun toUpdatedEnergyLog_noPriceEdit_keepsStoredMoneyVerbatim() {
        val original = stored()
        val initial = EntryForm.fromEnergyLog(original, vehicle())
        val updated = EntryForm.toUpdatedEnergyLog(initial, initial, original, vehicle(), now = 999)
        assertEquals(original.quantity, updated.quantity, 0.0)
        assertEquals(original.pricePerUnitMinor, updated.pricePerUnitMinor)
        assertEquals(original.totalMinor, updated.totalMinor)
        assertEquals(original.copy(updatedAt = 999), updated)
    }

    @Test fun toUpdatedEnergyLog_odometerOnlyEdit_keepsMoney() {
        val original = stored()
        val initial = EntryForm.fromEnergyLog(original, vehicle())
        val updated = EntryForm.toUpdatedEnergyLog(initial.copy(odometer = "12400"), initial, original, vehicle(), now = 999)
        assertEquals(12_400.0, updated.odometer, 0.0)
        assertEquals(original.totalMinor, updated.totalMinor)
        assertEquals(original.pricePerUnitMinor, updated.pricePerUnitMinor)
    }

    @Test fun toUpdatedEnergyLog_totalEdited_keepsQuantity_rederivesUnitPrice() {
        val original = stored()
        val initial = EntryForm.fromEnergyLog(original, vehicle())
        val edited = EntryForm.withPriceEdit(initial, PriceField.TOTAL, "80")
        val updated = EntryForm.toUpdatedEnergyLog(edited, initial, original, vehicle(), now = 999)
        assertEquals(40.37, updated.quantity, 0.0)
        assertEquals(8_000L, updated.totalMinor)
        // 80 / 40.37 = 1.98167 rounds to 1.982
        assertEquals(198_200L, updated.pricePerUnitMinor)
    }

    @Test fun toUpdatedEnergyLog_clearingUnitPriceAndTotal_storesNull() {
        val original = stored()
        val initial = EntryForm.fromEnergyLog(original, vehicle())
        val cleared = EntryForm.withPriceEdit(EntryForm.withPriceEdit(initial, PriceField.UNIT_PRICE, ""), PriceField.TOTAL, "")
        val updated = EntryForm.toUpdatedEnergyLog(cleared, initial, original, vehicle(), now = 999)
        assertNull(updated.pricePerUnitMinor)
        assertNull(updated.totalMinor)
    }

    @Test fun toUpdatedEnergyLog_keepsIdCreatedAtImportSourceImportKeyAndStream() {
        val original = stored(stream = EnergyStream.ELECTRIC)
        val initial = EntryForm.fromEnergyLog(original, vehicle(Powertrain.PHEV))
        // A route flag or a different form state must not change the stream.
        val updated = EntryForm.toUpdatedEnergyLog(initial.copy(isCharge = false, note = "x"), initial, original, vehicle(Powertrain.PHEV), now = 999)
        assertEquals(7L, updated.id)
        assertEquals(111L, updated.createdAt)
        assertEquals("csv", updated.importSource)
        assertEquals("k-1", updated.importKey)
        assertEquals(EnergyStream.ELECTRIC, updated.stream)
        assertEquals("x", updated.note)
    }

    @Test fun toUpdatedEnergyLog_bumpsUpdatedAt() {
        val original = stored()
        val initial = EntryForm.fromEnergyLog(original, vehicle())
        assertEquals(5_000L, EntryForm.toUpdatedEnergyLog(initial, initial, original, vehicle(), now = 5_000).updatedAt)
    }

    @Test fun validate_editingId_ignoresTheEditedRowForOdometerWarning() {
        val v = vehicle()
        val own = stored().copy(id = 5, dateTime = t0 + 10 * day, odometer = 20_000.0)
        val later = stored().copy(id = 6, dateTime = t0 + 20 * day, odometer = 22_000.0)
        val form = EntryForm.fromEnergyLog(own, v).copy(odometer = "21000")
        // Without editingId the row's own old reading (20000, same date) is the conflict neighbour; with it there is none.
        assertNull(EntryForm.validate(form, v, listOf(own, later), editingId = 5).warning)
        val low = EntryForm.validate(form.copy(odometer = "23000"), v, listOf(own, later), editingId = 5)
        assertNotNull(low.warning)
        assertEquals(22_000.0, low.warning!!.reference, 0.0)
    }
}
