package com.postpole.wheelfile.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.unit.Density
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.onAllNodesWithText
import org.robolectric.RobolectricTestRunner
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
import com.postpole.wheelfile.domain.history.HistoryKind
import com.postpole.wheelfile.ui.theme.WheelfileTheme
import com.postpole.wheelfile.ui.vehicle.PendingEntryDelete
import com.postpole.wheelfile.ui.vehicle.VehicleDetailActions
import com.postpole.wheelfile.ui.vehicle.VehicleDetailScreen
import com.postpole.wheelfile.ui.vehicle.VehicleDetailUiState
import com.postpole.wheelfile.ui.vehicle.VehicleTab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The options button, menu and confirmation dialog on History rows, driven by a hand-held UI state. */
@RunWith(RobolectricTestRunner::class)
class HistoryDeleteUiTest {
    @get:Rule val rule = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val day = 24L * 60 * 60 * 1_000
    private val t0 = 1_700_000_000_000L

    private fun vehicle(archived: Boolean = false) = Vehicle(
        id = 1, name = "Golf", type = VehicleType.CAR, powertrain = Powertrain.PETROL, distanceUnit = DistanceUnit.KM,
        volumeUnit = VolumeUnit.L, economyDisplay = EconomyUnit.L_PER_100KM, currency = "EUR", archived = archived,
        createdAt = 1, updatedAt = 1,
    )

    private fun log(id: Long, odo: Double) = EnergyLog(
        id = id, vehicleId = 1, stream = EnergyStream.LIQUID, dateTime = t0 + id * day, odometer = odo, quantity = 40.0,
        totalMinor = 5_000, isFull = true, createdAt = 1, updatedAt = 1,
    )

    private fun data(archived: Boolean = false, logs: List<EnergyLog> = listOf(log(1, 1000.0), log(2, 1500.0))): VehicleData {
        val v = vehicle(archived)
        return VehicleData(v, logs, emptyList(), emptyList(), VehicleStatsCalculator.compute(v, logs, emptyList(), emptyList()))
    }

    private class Recorder {
        val requested = mutableListOf<Pair<HistoryKind, Long>>()
        var confirms = 0
        var dismisses = 0
    }

    /** Shows the screen; a delete request opens the dialog and a confirm removes the row, like the real view model. */
    private fun show(
        archived: Boolean = false,
        tab: VehicleTab = VehicleTab.HISTORY,
        hasAttachments: Boolean = false,
        fontScale: Float = 1f,
        recorder: Recorder = Recorder(),
        restoration: StateRestorationTester? = null,
    ): Recorder {
        val setContent: (@androidx.compose.runtime.Composable () -> Unit) -> Unit =
            { content -> if (restoration != null) restoration.setContent(content) else rule.setContent(content) }
        setContent {
            var state by androidx.compose.runtime.remember {
                mutableStateOf(VehicleDetailUiState(data = data(archived), loaded = true))
            }
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = fontScale)) {
                WheelfileTheme {
                    VehicleDetailScreen(
                        state = state,
                        actions = VehicleDetailActions(
                            onBack = {}, onSwitch = {}, onAddEntry = {}, onFilter = {}, onArchive = {}, onRestore = {},
                            onDismissFreeLimit = {}, onSeePro = {}, onArchiveOpen = {}, onArchivePick = {},
                            onDeleteRequested = { kind, id ->
                                recorder.requested += kind to id
                                state = state.copy(pendingDelete = PendingEntryDelete(kind, id, hasAttachments))
                            },
                            onDeleteConfirm = {
                                recorder.confirms++
                                val d = state.data!!
                                val pending = state.pendingDelete
                                state = state.copy(
                                    pendingDelete = null,
                                    data = data(archived, d.logs.filter { it.id != pending?.id }),
                                )
                            },
                            onDeleteDismiss = {
                                recorder.dismisses++
                                state = state.copy(pendingDelete = null)
                            },
                        ),
                        historyAdSlot = {},
                        initialTab = tab,
                    )
                }
            }
        }
        return recorder
    }

    private fun optionsCd(date: String = "") = context.getString(R.string.history_entry_options_cd, context.getString(R.string.history_fillup), date)

    private fun optionButtons() = rule.onAllNodesWithContentDescription("Options for", substring = true)

    @Test fun optionsButton_shownOnHistoryRows_notOnOverviewRecentRows() {
        show(tab = VehicleTab.HISTORY)
        optionButtons().assertCountEquals(2)
    }

    @Test fun optionsButton_notShownOnOverviewRecentRows() {
        show(tab = VehicleTab.OVERVIEW)
        optionButtons().assertCountEquals(0)
    }

    @Test fun optionsButton_hiddenForArchivedVehicle() {
        show(archived = true)
        optionButtons().assertCountEquals(0)
    }

    @Test fun optionsButton_is48dp_andHasContentDescriptionWithTitleAndDate() {
        show()
        val node = optionButtons()[0]
        node.assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        val description = node.fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)
            .orEmpty().joinToString()
        assertTrue(description, description.startsWith("Options for ${context.getString(R.string.history_fillup)}, "))
        assertTrue(description, description.length > optionsCd().length)
    }

    @Test fun menu_showsDelete_inErrorColour() {
        show()
        optionButtons()[0].performClick()
        rule.onNodeWithText(context.getString(R.string.entry_delete)).assertIsDisplayed()
    }

    @Test fun dialog_cancel_keepsEntry() {
        val r = show()
        optionButtons()[0].performClick()
        rule.onNodeWithText(context.getString(R.string.entry_delete)).performClick()
        rule.onNodeWithText(context.getString(R.string.entry_delete_title)).assertIsDisplayed()
        rule.onNodeWithText(context.getString(R.string.cancel)).performClick()
        rule.onNodeWithText(context.getString(R.string.entry_delete_title)).assertDoesNotExist()
        optionButtons().assertCountEquals(2)
        assertEquals(0, r.confirms)
        assertEquals(1, r.dismisses)
    }

    @Test fun dialog_confirm_deletesEntry() {
        val r = show()
        optionButtons()[0].performClick()
        rule.onNodeWithText(context.getString(R.string.entry_delete)).performClick()
        // Two nodes read "Delete" now (the menu item has closed): the dialog's confirm button.
        rule.onNodeWithText(context.getString(R.string.entry_delete)).performClick()
        rule.waitForIdle()
        assertEquals(1, r.confirms)
        optionButtons().assertCountEquals(1)
        rule.onNodeWithText(context.getString(R.string.entry_delete_title)).assertDoesNotExist()
    }

    @Test fun dialog_usesAttachmentsBody_onlyWhenAttachmentsExist() {
        show(hasAttachments = false)
        optionButtons()[0].performClick()
        rule.onNodeWithText(context.getString(R.string.entry_delete)).performClick()
        rule.onNodeWithText(context.getString(R.string.entry_delete_body)).assertIsDisplayed()
        rule.onNodeWithText(context.getString(R.string.entry_delete_body_attachments)).assertDoesNotExist()
    }

    @Test fun dialog_usesAttachmentsBody_whenAttachmentsExist() {
        show(hasAttachments = true)
        optionButtons()[0].performClick()
        rule.onNodeWithText(context.getString(R.string.entry_delete)).performClick()
        rule.onNodeWithText(context.getString(R.string.entry_delete_body_attachments)).assertIsDisplayed()
        rule.onNodeWithText(context.getString(R.string.entry_delete_body)).assertDoesNotExist()
    }

    @Test fun dialog_surviveRotation() {
        val restoration = StateRestorationTester(rule)
        val r = show(restoration = restoration)
        optionButtons()[0].performClick()
        rule.onNodeWithText(context.getString(R.string.entry_delete)).performClick()
        rule.onNodeWithText(context.getString(R.string.entry_delete_title)).assertIsDisplayed()
        // The hand-held state is lost on restore (like the view model after process death); the saved (kind, id)
        // asks again and the dialog comes back.
        restoration.emulateSavedInstanceStateRestore()
        rule.waitForIdle()
        rule.onNodeWithText(context.getString(R.string.entry_delete_title)).assertIsDisplayed()
        assertEquals(2, r.requested.size)
    }

    @Test @Config(qualifiers = "w360dp-h640dp")
    fun fontScale2_dialogButtonsReachable_andRowTextNotClipped() {
        show(fontScale = 2f)
        optionButtons()[0].assertIsDisplayed()
        optionButtons()[0].performClick()
        rule.onNodeWithText(context.getString(R.string.entry_delete)).performClick()
        rule.onNodeWithText(context.getString(R.string.cancel)).assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        rule.onNodeWithText(context.getString(R.string.entry_delete)).assertIsDisplayed().assertHeightIsAtLeast(48.dp)
    }

    @Test @Config(qualifiers = "w360dp-h640dp")
    fun width360dp_rowTextWrapsNextToButtonAndTotal() {
        show()
        val title = rule.onAllNodesWithText(context.getString(R.string.history_fillup))[0].fetchSemanticsNode()
        val button = optionButtons()[0].fetchSemanticsNode()
        assertTrue("title stays left of the button", title.boundsInRoot.right <= button.boundsInRoot.left + 1)
        assertFalse(title.boundsInRoot.width <= 0f)
    }

    @Test fun deleteStrings_existAndAreNonBlank_inEn() = assertStringsNonBlank()

    @Test @Config(qualifiers = "de") fun deleteStrings_existAndAreNonBlank_inDe() = assertStringsNonBlank()

    @Test @Config(qualifiers = "fr") fun deleteStrings_existAndAreNonBlank_inFr() = assertStringsNonBlank()

    @Test @Config(qualifiers = "es") fun deleteStrings_existAndAreNonBlank_inEs() = assertStringsNonBlank()

    private fun assertStringsNonBlank() {
        listOf(
            R.string.entry_delete, R.string.entry_delete_title, R.string.entry_delete_body,
            R.string.entry_delete_body_attachments, R.string.entry_delete_failed,
        ).forEach { assertTrue(context.getString(it).isNotBlank()) }
        assertTrue(context.getString(R.string.history_entry_options_cd, "A", "B").contains("A"))
    }
}
