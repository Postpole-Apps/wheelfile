package com.postpole.wheelfile.ui.pro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PaywallNumbersTest {
    @Test fun zeroEntries_showsNothing() {
        val n = PaywallNumbers.build(entries = 0, vehicles = 0, services = 0)
        assertFalse(n.showSummary)
        assertFalse(n.showServices)
    }

    @Test fun oneEntry_showsSummaryOnly() {
        val n = PaywallNumbers.build(entries = 1, vehicles = 1, services = 0)
        assertTrue(n.showSummary)
        assertFalse(n.showServices)
        assertEquals(1, n.entries)
    }

    @Test fun manyEntries_showsBothLinesWithTheRightNumbers() {
        val n = PaywallNumbers.build(entries = 87, vehicles = 3, services = 5)
        assertTrue(n.showSummary && n.showServices)
        assertEquals(PaywallNumbers(87, 3, 5), n)
    }

    @Test fun servicesLine_needsAtLeastOneService() {
        assertFalse(PaywallNumbers.build(10, 1, 0).showServices)
        assertTrue(PaywallNumbers.build(10, 1, 1).showServices)
    }

    @Test fun negativeInputs_areTreatedAsZero() {
        assertEquals(PaywallNumbers(0, 0, 0), PaywallNumbers.build(-1, -2, -3))
    }

    @Test fun vehicleCount_isPassedThroughSoArchivedVehiclesCount() {
        // The loader passes every vehicle row (archived included); the builder must not subtract any.
        assertEquals(3, PaywallNumbers.build(entries = 4, vehicles = 3, services = 0).vehicles)
    }
}
