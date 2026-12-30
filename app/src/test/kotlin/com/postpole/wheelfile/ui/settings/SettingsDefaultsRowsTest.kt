package com.postpole.wheelfile.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.postpole.wheelfile.data.db.DistanceUnit
import com.postpole.wheelfile.data.db.VolumeUnit
import com.postpole.wheelfile.ui.theme.WheelfileTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class SettingsDefaultsRowsTest {
    @get:Rule
    val rule = createComposeRule()

    private var distance by mutableStateOf<DistanceUnit?>(null)
    private var volume by mutableStateOf<VolumeUnit?>(null)
    private var lead by mutableStateOf(14)
    private val distanceWrites = mutableListOf<DistanceUnit?>()
    private var reminderTime by mutableStateOf(9 * 60)
    private val timeWrites = mutableListOf<Int>()

    private fun show(fontScale: Float? = null) {
        rule.setContent {
            WheelfileTheme {
                val base = LocalDensity.current
                CompositionLocalProvider(
                    LocalDensity provides if (fontScale != null) Density(base.density, fontScale) else base,
                ) { Rows() }
            }
        }
    }

    @Composable
    private fun Rows() {
        Column {
            DistanceUnitSettingRow(distance, DistanceUnit.KM) {
                distanceWrites += it
                distance = it
            }
            VolumeUnitSettingRow(volume, VolumeUnit.L) { volume = it }
            ReminderLeadSettingRow(lead) { lead = it }
            ReminderTimeSettingRow(reminderTime) {
                timeWrites += it
                reminderTime = it
            }
        }
    }

    @Test
    fun notificationTimeRowShowsTheTimeAndOpensTheMaterialPicker() {
        reminderTime = 18 * 60 + 30
        show()
        rule.onNodeWithText("Notification time").assertIsDisplayed()
        rule.onNodeWithText(timeLabel(18 * 60 + 30)).assertIsDisplayed()
        rule.onNodeWithTag(REMINDER_TIME_PICKER_TAG).assertDoesNotExist()
        rule.onNodeWithTag(REMINDER_TIME_ROW_TAG).performClick()
        rule.onNodeWithTag(REMINDER_TIME_PICKER_TAG).assertIsDisplayed()
    }

    @Test
    fun notificationTimeSaveStoresTheSnappedValueAndCancelStoresNothing() {
        reminderTime = 9 * 60
        show()
        rule.onNodeWithTag(REMINDER_TIME_ROW_TAG).performClick()
        rule.onNodeWithText("Cancel").performClick()
        assertEquals(emptyList<Int>(), timeWrites)

        rule.onNodeWithTag(REMINDER_TIME_ROW_TAG).performClick()
        rule.onNodeWithText("Save").performClick()
        assertEquals(listOf(9 * 60), timeWrites)
    }

    @Test
    fun distanceRowShowsAutomaticResolved() {
        show()
        rule.onNodeWithText("Distance unit").assertIsDisplayed()
        rule.onNodeWithText("Automatic (km)").assertIsDisplayed()
    }

    @Test
    fun pickMiles_updatesSupportingText() {
        show()
        rule.onNodeWithText("Distance unit").performClick()
        rule.onNodeWithText("mi").performClick()
        assertEquals(DistanceUnit.MI, distance)
        rule.onNodeWithText("mi").assertIsDisplayed()
        rule.onNodeWithText("Automatic (from your region)").assertDoesNotExist()
    }

    @Test
    fun pickAutomatic_clearsSetting() {
        distance = DistanceUnit.MI
        show()
        rule.onNodeWithText("Distance unit").performClick()
        rule.onNodeWithText("Automatic (from your region)").performClick()
        assertNull(distance)
        rule.onNodeWithText("Automatic (km)").assertIsDisplayed()
    }

    @Test
    fun cancelClosesWithoutSaving() {
        show()
        rule.onNodeWithText("Distance unit").performClick()
        rule.onNodeWithText("Cancel").performClick()
        assertEquals(emptyList<DistanceUnit?>(), distanceWrites)
        rule.onNodeWithText("Automatic (km)").assertIsDisplayed()
    }

    @Test
    fun volumeDialogOffersAutomaticAndThreeUnitsButNoKg() {
        show()
        rule.onNodeWithText("Fuel volume unit").performClick()
        rule.onNodeWithText("Automatic (from your region)").assertIsDisplayed()
        rule.onNodeWithText("L").assertIsDisplayed()
        rule.onNodeWithText("US gal").assertIsDisplayed()
        rule.onNodeWithText("UK gal").assertIsDisplayed()
        rule.onNodeWithText("kg").assertDoesNotExist()
    }

    @Test
    fun leadTimeDialogHasFiveOptions_andSelectsCurrent() {
        lead = 7
        show()
        rule.onNodeWithText("Default reminder time").performClick()
        listOf("On the day", "1 day before", "7 days before", "14 days before", "30 days before").forEach {
            assertTrue(it, rule.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty())
        }
        rule.onAllNodes(hasText("7 days before") and SemanticsMatcher.expectValue(SemanticsProperties.Selected, true))
            .assertCountEquals(1)
        rule.onNodeWithText("30 days before").performClick()
        assertEquals(30, lead)
    }

    @Test
    fun options_haveRadioRole_andMin48dpHeight() {
        show()
        rule.onNodeWithText("Default reminder time").performClick()
        val option = rule.onNode(hasText("7 days before") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
        option.assertHeightIsAtLeast(48.dp)
    }

    @Test
    @Config(qualifiers = "de")
    fun deLocale_rowsUseGermanStrings() {
        show()
        rule.onNodeWithText("Entfernungseinheit").assertIsDisplayed()
    }

    @Test
    fun at200PercentFont_dialogOptionsScrollable() {
        show(fontScale = 2f)
        rule.onNodeWithText("Default reminder time").performClick()
        rule.onNodeWithText("30 days before").performScrollTo().assertIsDisplayed()
    }
}
