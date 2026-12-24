package com.postpole.wheelfile.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.postpole.wheelfile.data.db.DistanceUnit
import com.postpole.wheelfile.data.db.EconomyUnit
import com.postpole.wheelfile.data.db.Powertrain
import com.postpole.wheelfile.data.db.Vehicle
import com.postpole.wheelfile.data.db.VehicleType
import com.postpole.wheelfile.data.db.VolumeUnit
import com.postpole.wheelfile.domain.report.YearOption
import com.postpole.wheelfile.domain.report.YearSummary
import com.postpole.wheelfile.ui.report.REPORTS_LOCKED_TAG
import com.postpole.wheelfile.ui.report.ReportsTab
import com.postpole.wheelfile.ui.report.ReportsUiState
import com.postpole.wheelfile.ui.report.YEAR_SUMMARY_LOCKED_TAG
import com.postpole.wheelfile.ui.report.YEAR_SUMMARY_SHARE_TAG
import com.postpole.wheelfile.ui.report.YEAR_SUMMARY_TAG
import com.postpole.wheelfile.ui.theme.WheelfileTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The Year summary card: an older year shows the lock and a sample on the free plan; the current year does not. */
@RunWith(RobolectricTestRunner::class)
class YearSummaryLockUiTest {
    @get:Rule val rule = createComposeRule()

    private val vehicle = Vehicle(
        id = 1, name = "Car", type = VehicleType.CAR, powertrain = Powertrain.PETROL, distanceUnit = DistanceUnit.KM,
        volumeUnit = VolumeUnit.L, economyDisplay = EconomyUnit.L_PER_100KM, currency = "EUR", createdAt = 1, updatedAt = 1,
    )
    private val years = listOf(YearOption(2026, false), YearOption(2025, false), YearOption(2024, true))

    private fun summary(year: Int) = YearSummary(
        year = year, currency = "EUR", energyMinor = 5000, serviceMinor = 0, expenseMinor = 0, costPerDistanceMinor = null,
        distance = null, economy = emptyList(), fuelFillUps = 1, charges = 0, services = 0, expenseCount = 0, topEntry = null,
    )

    private fun show(
        selected: Int,
        summary: YearSummary?,
        onSeeProYear: () -> Unit = {},
        onYearViewed: (Boolean) -> Unit = {},
        onYear: (Int) -> Unit = {},
    ) {
        rule.setContent {
            WheelfileTheme(darkTheme = false) {
                ReportsTab(
                    vehicle = vehicle,
                    state = ReportsUiState(years = years, selectedYear = selected, yearSummary = summary),
                    onRange = {}, onCustom = { _, _ -> }, onSeePro = {},
                    onYear = onYear, onSeeProYear = onSeeProYear, onYearViewed = onYearViewed,
                )
            }
        }
    }

    @Test fun olderYearShowsTheLockAndTheProPromptAndNoShare() {
        var upgrades = 0
        val viewed = mutableListOf<Boolean>()
        show(2024, null, onSeeProYear = { upgrades++ }, onYearViewed = { viewed += it })
        rule.onNodeWithTag(YEAR_SUMMARY_LOCKED_TAG).performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("2024 is a Pro year").assertExists()
        rule.onNodeWithText("Sample, not your data").assertExists()
        rule.onNodeWithTag(YEAR_SUMMARY_SHARE_TAG).assertDoesNotExist()
        // The range lock card is a different thing and stays away.
        rule.onNodeWithTag(REPORTS_LOCKED_TAG).assertDoesNotExist()
        rule.onNodeWithText("See Pro").performScrollTo().performClick()
        assertEquals(1, upgrades)
        assertEquals(listOf(true), viewed)
    }

    @Test fun lockedYearChipIsDescribedAsPro() {
        show(2026, summary(2026))
        rule.onNodeWithContentDescription("2024, Pro").assertExists()
    }

    @Test fun currentYearShowsTheNumbersAndShareWithoutTheLock() {
        val viewed = mutableListOf<Boolean>()
        show(2026, summary(2026), onYearViewed = { viewed += it })
        rule.onNodeWithTag(YEAR_SUMMARY_TAG).performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag(YEAR_SUMMARY_LOCKED_TAG).assertDoesNotExist()
        rule.onNodeWithTag(YEAR_SUMMARY_SHARE_TAG).assertExists()
        assertEquals(listOf(false), viewed)
    }

    @Test fun emptyYearSaysNoEntries() {
        show(2025, summary(2025).copy(fuelFillUps = 0, energyMinor = 0))
        rule.onNodeWithText("No entries in 2025").assertExists()
    }

    @Test fun tappingALockedYearChipSelectsIt() {
        val picked = mutableListOf<Int>()
        show(2026, summary(2026), onYear = { picked += it })
        rule.onNodeWithContentDescription("2024, Pro").performScrollTo().performClick()
        assertTrue(picked == listOf(2024))
    }
}
