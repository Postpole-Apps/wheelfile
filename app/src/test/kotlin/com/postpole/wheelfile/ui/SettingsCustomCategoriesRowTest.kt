package com.postpole.wheelfile.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.postpole.wheelfile.ui.pro.PaywallTrigger
import com.postpole.wheelfile.ui.settings.CustomCategoriesRow
import com.postpole.wheelfile.ui.theme.WheelfileTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SettingsCustomCategoriesRowTest {
    @get:Rule val rule = createComposeRule()

    private val navigated = mutableListOf<String>()

    private fun show(pro: Boolean, fontScale: Float = 1f) {
        rule.setContent {
            WheelfileTheme {
                val base = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale)) {
                    CustomCategoriesRow(
                        isPro = pro,
                        onOpenManager = { navigated += Routes.CUSTOM_CATEGORIES },
                        onOpenPro = { navigated += Routes.pro(PaywallTrigger.CUSTOM_CATEGORIES) },
                    )
                }
            }
        }
    }

    @Test
    fun proRowOpensTheManager() {
        show(pro = true)
        rule.onNodeWithText("Custom categories").performClick()
        assertEquals(listOf("custom_categories"), navigated)
    }

    @Test
    fun freeRowShowsALockAndOpensTheProScreenWithTheCustomCategoriesTrigger() {
        show(pro = false)
        val locked = rule.onNodeWithContentDescription("Custom categories, part of Pro. Opens the Pro screen.")
        locked.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        locked.performClick()
        assertEquals(listOf("pro?trigger=custom_categories"), navigated)
    }

    @Test
    fun rowIsAtLeast56dpAt200PercentFont() {
        show(pro = true, fontScale = 2f)
        rule.onNodeWithText("Custom categories").assertExists()
        rule.onNodeWithText("Add your own expense categories").assertExists()
        // The clickable row, not just its text, keeps the minimum height.
        rule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)).assertHeightIsAtLeast(56.dp)
    }
}
