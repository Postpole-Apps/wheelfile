package com.postpole.wheelfile.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.postpole.wheelfile.data.db.DistanceUnit
import com.postpole.wheelfile.data.db.EconomyUnit
import com.postpole.wheelfile.data.db.Powertrain
import com.postpole.wheelfile.data.db.Vehicle
import com.postpole.wheelfile.data.db.VehicleType
import com.postpole.wheelfile.data.db.VolumeUnit
import com.postpole.wheelfile.domain.report.YearOption
import com.postpole.wheelfile.ui.report.ReportsTab
import com.postpole.wheelfile.ui.report.ReportsUiState
import com.postpole.wheelfile.ui.report.YEAR_SUMMARY_LOCKED_TAG
import com.postpole.wheelfile.ui.theme.WheelfileTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class YearSummaryUiTest {
    @get:Rule val rule = createComposeRule()

    private val vehicle = Vehicle(
        name = "A", type = VehicleType.CAR, powertrain = Powertrain.PETROL, distanceUnit = DistanceUnit.KM,
        volumeUnit = VolumeUnit.L, economyDisplay = EconomyUnit.L_PER_100KM, currency = "EUR", createdAt = 1, updatedAt = 1,
    )

    @Test fun olderYearShowsTheLockAndOpensThePaywallForFreeUsers() {
        var opened = 0
        var viewedLocked: Boolean? = null
        rule.setContent {
            WheelfileTheme(darkTheme = false) {
                ReportsTab(
                    vehicle = vehicle,
                    state = ReportsUiState(
                        years = listOf(YearOption(2026, false), YearOption(2025, false), YearOption(2024, true)),
                        selectedYear = 2024,
                        yearLocked = true,
                    ),
                    onRange = {}, onCustom = { _, _ -> }, onSeePro = {},
                    onYearView = { viewedLocked = it },
                    onSeeProYear = { opened++ },
                )
            }
        }
        rule.onNodeWithTag(YEAR_SUMMARY_LOCKED_TAG).assertExists()
        rule.onNodeWithText("Sample").assertExists()
        rule.waitForIdle()
        assertEquals(true, viewedLocked)
        rule.onNodeWithText("See Pro").performClick()
        assertEquals(1, opened)
    }

    @Test fun currentYearIsNotLockedAndShowsEmptyText() {
        rule.setContent {
            WheelfileTheme(darkTheme = false) {
                ReportsTab(
                    vehicle = vehicle,
                    state = ReportsUiState(
                        years = listOf(YearOption(2026, false)),
                        selectedYear = 2026,
                        yearSummary = com.postpole.wheelfile.domain.report.YearSummaryBuilder.build(
                            vehicle, emptyList(), emptyList(), emptyList(), 2026,
                        ),
                    ),
                    onRange = {}, onCustom = { _, _ -> }, onSeePro = {},
                )
            }
        }
        rule.onNodeWithTag(YEAR_SUMMARY_LOCKED_TAG).assertDoesNotExist()
        rule.onNodeWithText("No entries in 2026").assertExists()
    }
}
