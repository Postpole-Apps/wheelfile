package com.postpole.wheelfile.ui.pro

import com.postpole.wheelfile.ads.ProPromptTrigger
import com.postpole.wheelfile.ads.ProPromptCoordinator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class PaywallTriggerTest {
    @Test
    fun customCategoriesTriggerIsNotAnAutoTrigger() {
        val trigger = PaywallTrigger.CUSTOM_CATEGORIES
        assertEquals("custom_categories", trigger.analyticsValue)
        assertFalse(trigger.analyticsValue.startsWith("auto_"))
        assertEquals(trigger, PaywallTrigger.fromRoute("custom_categories"))
        assertFalse(trigger.isHardGate)
        // No automatic prompt maps to it.
        assertFalse(ProPromptTrigger.entries.any { ProPromptCoordinator.paywallTrigger(it) == trigger })
    }

    @Test
    fun autoTriggersAreUnchanged() {
        assertEquals(
            listOf("auto_entries_milestone", "auto_second_vehicle_added", "auto_service_logged", "auto_reports_3_months"),
            PaywallTrigger.entries.filter { it.analyticsValue.startsWith("auto_") }.map { it.analyticsValue },
        )
        // The new trigger sits after GARAGE and before the AUTO_* block.
        val values = PaywallTrigger.entries.map { it.analyticsValue }
        assertEquals(values.indexOf("garage") + 1, values.indexOf("custom_categories"))
        assertEquals(values.indexOf("custom_categories") + 1, values.indexOf("auto_entries_milestone"))
    }
}
