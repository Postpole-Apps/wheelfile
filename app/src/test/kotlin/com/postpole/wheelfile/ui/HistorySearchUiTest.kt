package com.postpole.wheelfile.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.test.core.app.ApplicationProvider
import com.postpole.wheelfile.R
import com.postpole.wheelfile.data.VehicleData
import com.postpole.wheelfile.data.db.DistanceUnit
import com.postpole.wheelfile.data.db.EconomyUnit
import com.postpole.wheelfile.data.db.EnergyLog
import com.postpole.wheelfile.data.db.EnergyStream
import com.postpole.wheelfile.data.db.Powertrain
import com.postpole.wheelfile.data.db.Vehicle
import com.postpole.wheelfile.data.db.VehicleType
import com.postpole.wheelfile.data.db.VolumeUnit
import com.postpole.wheelfile.domain.economy.VehicleStatsCalculator
import com.postpole.wheelfile.domain.history.HistoryFilter
import com.postpole.wheelfile.ui.theme.WheelfileTheme
import com.postpole.wheelfile.ui.vehicle.VehicleDetailActions
import com.postpole.wheelfile.ui.vehicle.VehicleDetailScreen
import com.postpole.wheelfile.ui.vehicle.VehicleDetailUiState
import com.postpole.wheelfile.ui.vehicle.VehicleTab
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The "No matching entries" state and Clear filters, driven by a hand-held UI state. */
@RunWith(RobolectricTestRunner::class)
class HistorySearchUiTest {
    @get:Rule val rule = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private val vehicle = Vehicle(
        id = 1, name = "Golf", type = VehicleType.CAR, powertrain = Powertrain.PETROL, distanceUnit = DistanceUnit.KM,
        volumeUnit = VolumeUnit.L, economyDisplay = EconomyUnit.L_PER_100KM, currency = "EUR", createdAt = 1, updatedAt = 1,
    )

    private fun log(id: Long) = EnergyLog(
        id = id, vehicleId = 1, stream = EnergyStream.LIQUID, dateTime = 1_700_000_000_000L + id * 86_400_000L,
        odometer = 1000.0 + id * 500, quantity = 40.0, totalMinor = 5_000, isFull = true, note = "Winter", createdAt = 1, updatedAt = 1,
    )

    private fun data(logs: List<EnergyLog>) =
        VehicleData(vehicle, logs, emptyList(), emptyList(), VehicleStatsCalculator.compute(vehicle, logs, emptyList(), emptyList()))

    /** A tiny stand-in for the view model: chip and query are applied to the state like the real one does. */
    private fun show(logs: List<EnergyLog> = listOf(log(1), log(2)), query: String = "", filter: HistoryFilter = HistoryFilter.ALL) {
        rule.setContent {
            var state by androidx.compose.runtime.remember {
                mutableStateOf(VehicleDetailUiState(data = data(logs), loaded = true, historyQuery = query, historyFilter = filter))
            }
            WheelfileTheme {
                VehicleDetailScreen(
                    state = state,
                    actions = VehicleDetailActions(
                        onBack = {}, onSwitch = {}, onAddEntry = {}, onFilter = { state = state.copy(historyFilter = it) },
                        onArchive = {}, onRestore = {}, onDismissFreeLimit = {}, onSeePro = {}, onArchiveOpen = {}, onArchivePick = {},
                        onSearch = { state = state.copy(historyQuery = it) },
                        onClearFilters = { state = state.copy(historyQuery = "", historyFilter = HistoryFilter.ALL) },
                    ),
                    historyAdSlot = {},
                    initialTab = VehicleTab.HISTORY,
                )
            }
        }
    }

    private fun rows() = rule.onAllNodesWithContentDescription("Options for", substring = true)

    @Test fun noMatch_showsEmptyResultAndClearFiltersRestoresList() {
        show(query = "zzz")
        rule.onNodeWithText(context.getString(R.string.history_no_match)).assertIsDisplayed()
        rows().assertCountEquals(0)
        rule.onNodeWithText(context.getString(R.string.history_clear_filters)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(context.getString(R.string.history_no_match)).assertDoesNotExist()
        rows().assertCountEquals(2)
    }

    @Test fun typingInSearch_narrowsTheList() {
        show()
        rule.onNodeWithContentDescription(context.getString(R.string.history_search)).performClick()
        rule.onNode(hasSetTextAction()).performTextInput("winter")
        rule.waitForIdle()
        rows().assertCountEquals(2)
        rule.onNode(hasSetTextAction()).performTextInput("zzz")
        rule.waitForIdle()
        rule.onNodeWithText(context.getString(R.string.history_no_match)).assertIsDisplayed()
    }

    @Test fun vehicleWithNoEntries_keepsTheExistingEmptyState() {
        show(logs = emptyList())
        rule.onNodeWithText(context.getString(R.string.history_empty)).assertIsDisplayed()
        rule.onNodeWithText(context.getString(R.string.history_no_match)).assertDoesNotExist()
    }
}
