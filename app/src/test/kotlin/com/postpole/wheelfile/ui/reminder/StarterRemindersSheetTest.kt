package com.postpole.wheelfile.ui.reminder

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.postpole.wheelfile.R
import com.postpole.wheelfile.data.db.DistanceUnit
import com.postpole.wheelfile.data.db.EconomyUnit
import com.postpole.wheelfile.data.db.Powertrain
import com.postpole.wheelfile.data.db.Vehicle
import com.postpole.wheelfile.data.db.VehicleType
import com.postpole.wheelfile.data.db.VolumeUnit
import com.postpole.wheelfile.domain.reminder.StarterItem
import com.postpole.wheelfile.domain.reminder.StarterReminders
import com.postpole.wheelfile.ui.theme.WheelfileTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class StarterRemindersSheetTest {
    @get:Rule val rule = createComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun vehicle(powertrain: Powertrain = Powertrain.PETROL) = Vehicle(
        id = 1, name = "Golf", type = VehicleType.CAR, powertrain = powertrain, distanceUnit = DistanceUnit.KM,
        volumeUnit = VolumeUnit.L, economyDisplay = EconomyUnit.L_PER_100KM, currency = "EUR", createdAt = 1, updatedAt = 1,
    )

    private fun show(
        v: Vehicle = vehicle(),
        hasOdometer: Boolean = false,
        fontScale: Float = 1f,
        onAdd: (Set<StarterItem>) -> Unit = {},
        onDismiss: () -> Unit = {},
    ) = rule.setContent {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
            WheelfileTheme(darkTheme = false) {
                StarterRemindersSheet(StarterOffer(v, StarterReminders.suggestions(v), hasOdometer), onAdd, onDismiss)
            }
        }
    }

    @Test fun showsTitleNoteAndDefaults_onlyOilAndBrakeChecked() {
        show()
        rule.onNodeWithText(context.getString(R.string.starter_title)).assertExists()
        rule.onNodeWithText(context.getString(R.string.starter_note)).assertExists()
        rule.onNodeWithTag(starterRowTag(StarterItem.OIL_CHANGE)).assertIsOn()
        rule.onNodeWithTag(starterRowTag(StarterItem.BRAKE_CHECK)).assertIsOn()
        rule.onNodeWithTag(starterRowTag(StarterItem.TYRE_ROTATION)).assertIsOff()
        rule.onNodeWithTag(starterRowTag(StarterItem.AIR_FILTER)).assertIsOff()
        rule.onNodeWithTag(starterRowTag(StarterItem.BATTERY_CHECK)).assertIsOff()
    }

    @Test fun electric_showsCabinFilter_notOilOrAirFilter() {
        show(vehicle(Powertrain.ELECTRIC))
        rule.onNodeWithTag(starterRowTag(StarterItem.CABIN_FILTER)).assertExists()
        rule.onNodeWithTag(starterRowTag(StarterItem.OIL_CHANGE)).assertDoesNotExist()
        rule.onNodeWithTag(starterRowTag(StarterItem.AIR_FILTER)).assertDoesNotExist()
    }

    @Test fun addPassesTheCheckedItems() {
        var added: Set<StarterItem>? = null
        show(onAdd = { added = it })
        rule.onNodeWithTag(starterRowTag(StarterItem.TYRE_ROTATION)).performScrollTo().performClick()
        rule.onNodeWithTag(starterRowTag(StarterItem.BRAKE_CHECK)).performScrollTo().performClick()
        rule.onNodeWithTag(STARTER_ADD_TAG).performScrollTo().performClick()
        assertEquals(setOf(StarterItem.OIL_CHANGE, StarterItem.TYRE_ROTATION), added)
    }

    @Test fun addIsDisabledWhenNothingIsChecked() {
        show()
        rule.onNodeWithTag(STARTER_ADD_TAG).assertIsEnabled()
        rule.onNodeWithTag(starterRowTag(StarterItem.OIL_CHANGE)).performScrollTo().performClick()
        rule.onNodeWithTag(starterRowTag(StarterItem.BRAKE_CHECK)).performScrollTo().performClick()
        rule.onNodeWithTag(STARTER_ADD_TAG).assertIsNotEnabled()
    }

    @Test fun notNowDismisses() {
        var dismissed = 0
        show(onDismiss = { dismissed++ })
        rule.onNodeWithTag(STARTER_NOT_NOW_TAG).performScrollTo().performClick()
        assertEquals(1, dismissed)
    }

    @Test fun oilChangeShowsTheDistanceIntervalOnlyWithAnOdometer() {
        show(hasOdometer = true)
        rule.onNodeWithText("Every 12 months or 10,000 km, whichever comes first").assertExists()
    }

    @Test fun worksAt200PercentFontScale() {
        show(fontScale = 2f)
        rule.onNodeWithTag(STARTER_SHEET_TAG).assertExists()
        rule.onNodeWithTag(starterRowTag(StarterItem.OIL_CHANGE)).assertExists()
    }
}
