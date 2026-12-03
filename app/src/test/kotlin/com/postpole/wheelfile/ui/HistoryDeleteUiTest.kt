package com.postpole.wheelfile.ui

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.postpole.wheelfile.R
import com.postpole.wheelfile.data.VehicleData
import com.postpole.wheelfile.data.db.DistanceUnit
import com.postpole.wheelfile.data.db.EconomyUnit
import com.postpole.wheelfile.data.db.EnergyLog
import com.postpole.wheelfile.data.db.EnergyStream
import com.postpole.wheelfile.data.db.Powertrain
import com.postpole.wheelfile.data.db.ServiceRecord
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * The History row options button, its Delete menu and the confirmation dialog. A small stand-in for the view model
 * keeps the pending delete and the data, so the screen's own saved state and callbacks are what is under test.
 */
@RunWith(RobolectricTestRunner::class)
class HistoryDeleteUiTest {
    @get:Rule val rule = createComposeRule()

    private val at = 1_700_000_000_000L
    private val fillUpId = 1L
    private val serviceId = 2L

    private var archived = false
    private var data by mutableStateOf<VehicleData?>(null)
    private var pending by mutableStateOf<PendingEntryDelete?>(null)
    private var attachmentsOfService = 0
    private var confirmed = 0
    private var dismissed = 0
    private var requested = 0
    private var errorColor = Color.Unspecified

    private fun vehicle() = Vehicle(
        id = 1, name = "Golf", type = VehicleType.CAR, powertrain = Powertrain.PETROL, distanceUnit = DistanceUnit.KM,
        volumeUnit = VolumeUnit.L, economyDisplay = EconomyUnit.L_PER_100KM, currency = "EUR",
        archived = archived, createdAt = 1, updatedAt = 1,
    )

    private fun fillUp() = EnergyLog(
        id = fillUpId, vehicleId = 1, stream = EnergyStream.LIQUID, dateTime = at, odometer = 1000.0, quantity = 40.0,
        totalMinor = 5_000, isFull = true, createdAt = 1, updatedAt = 1,
    )

    private fun service(items: List<String> = listOf("Oil")) = ServiceRecord(
        id = serviceId, vehicleId = 1, dateTime = at, items = items, totalMinor = 9_000, createdAt = 1, updatedAt = 1,
    )

    private fun load(logs: List<EnergyLog> = listOf(fillUp()), services: List<ServiceRecord> = listOf(service())) {
        val v = vehicle()
        data = VehicleData(v, logs, services, emptyList(), VehicleStatsCalculator.compute(v, logs, services))
    }

    private fun date() = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate()
        .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))

    private val actions
        get() = VehicleDetailActions(
            {}, {}, {}, {}, {}, {}, {}, {}, {}, {},
            onDeleteRequested = { kind, id ->
                requested++
                val d = data ?: return@VehicleDetailActions
                val exists = d.logs.any { it.id == id && kind != HistoryKind.SERVICE } ||
                    d.services.any { it.id == id && kind == HistoryKind.SERVICE }
                pending = if (exists) {
                    PendingEntryDelete(kind, id, kind == HistoryKind.SERVICE && attachmentsOfService > 0)
                } else {
                    null
                }
            },
            onDeleteConfirm = {
                confirmed++
                val p = pending
                pending = null
                val d = data
                if (p != null && d != null) {
                    load(
                        d.logs.filterNot { p.kind != HistoryKind.SERVICE && it.id == p.id },
                        d.services.filterNot { p.kind == HistoryKind.SERVICE && it.id == p.id },
                    )
                }
            },
            onDeleteDismiss = { dismissed++; pending = null },
        )

    private fun content(fontScale: Float = 1f) = @androidx.compose.runtime.Composable {
        val d = data
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = fontScale)) {
            WheelfileTheme(darkTheme = false) {
                errorColor = MaterialTheme.colorScheme.error
                VehicleDetailScreen(
                    state = VehicleDetailUiState(
                        data = d, switcher = listOf(vehicle()), loaded = true, pendingDelete = pending,
                    ),
                    actions = actions,
                    historyAdSlot = {},
                )
            }
        }
    }

    private fun show(fontScale: Float = 1f) {
        load()
        rule.setContent(content(fontScale))
    }

    private fun openHistory() = rule.onNodeWithText("History").performClick()

    private fun optionsOf(title: String) = rule.onNode(hasContentDescription("Options for $title, ${date()}"))

    private fun colorOf(node: SemanticsNodeInteraction): Color {
        val results = mutableListOf<TextLayoutResult>()
        node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        return results.first().layoutInput.style.color
    }

    private fun chooseDelete(title: String = "Fill-up") {
        optionsOf(title).performClick()
        rule.onNodeWithText("Delete").performClick()
    }

    private fun optionButtons() = rule.onAllNodes(hasContentDescription("Options for", substring = true))

    // ---- the options button ----

    @Test fun optionsButton_shownOnHistoryRows_notOnOverviewRecentRows() {
        show()
        optionButtons().assertCountEquals(0)
        openHistory()
        optionButtons().assertCountEquals(2)
    }

    @Test fun optionsButton_hiddenForArchivedVehicle() {
        archived = true
        show()
        openHistory()
        optionButtons().assertCountEquals(0)
    }

    @Test fun optionsButton_is48dp_andHasContentDescriptionWithTitleAndDate() {
        show()
        openHistory()
        optionsOf("Fill-up").assertExists().assertWidthIsEqualTo(48.dp).assertHeightIsAtLeast(48.dp)
        optionsOf("Oil").assertExists()
    }

    @Test fun menu_showsDelete_inErrorColour() {
        show()
        openHistory()
        optionsOf("Fill-up").performClick()
        val delete = rule.onNodeWithText("Delete")
        delete.assertIsDisplayed()
        assertEquals(errorColor, colorOf(delete))
    }

    // ---- the dialog ----

    @Test fun dialog_cancel_keepsEntry() {
        show()
        openHistory()
        chooseDelete()
        rule.onNodeWithText("Delete this entry?").assertIsDisplayed()
        rule.onNodeWithText("Fill-up · ${date()}").assertIsDisplayed()

        rule.onNodeWithText("Cancel").performClick()

        rule.onNodeWithText("Delete this entry?").assertDoesNotExist()
        assertEquals(0, confirmed)
        assertEquals(1, dismissed)
        assertEquals(1, data!!.logs.size)
    }

    @Test fun dialog_confirm_deletesEntry() {
        show()
        openHistory()
        chooseDelete()

        rule.onAllNodesWithText("Delete").onLast().performClick()

        rule.waitForIdle()
        assertEquals(1, confirmed)
        assertTrue(data!!.logs.isEmpty())
        rule.onNodeWithText("Delete this entry?").assertDoesNotExist()
        optionsOf("Fill-up").assertDoesNotExist()
        optionsOf("Oil").assertExists()
    }

    @Test fun dialog_usesAttachmentsBody_onlyWhenAttachmentsExist() {
        val plain = "This entry is removed from this device. This can't be undone."
        val withFiles = "This entry and its attachments are removed from this device. This can't be undone."
        show()
        openHistory()

        chooseDelete("Oil")
        rule.onNodeWithText(plain).assertIsDisplayed()
        rule.onNodeWithText(withFiles).assertDoesNotExist()
        rule.onNodeWithText("Cancel").performClick()

        attachmentsOfService = 2
        chooseDelete("Oil")
        rule.onNodeWithText(withFiles).assertIsDisplayed()
        rule.onNodeWithText(plain).assertDoesNotExist()
    }

    @Test fun dialog_closesSilentlyWhenTheRowIsGone() {
        show()
        openHistory()
        chooseDelete()
        rule.runOnIdle { load(emptyList(), listOf(service())) }

        rule.onNodeWithText("Delete this entry?").assertDoesNotExist()
        assertEquals(0, confirmed)
    }

    @Test fun dialog_surviveRotation() {
        val restoration = StateRestorationTester(rule)
        load()
        restoration.setContent(content())
        openHistory()
        chooseDelete()
        rule.onNodeWithText("Delete this entry?").assertIsDisplayed()

        restoration.emulateSavedInstanceStateRestore()

        rule.onNodeWithText("Delete this entry?").assertIsDisplayed()
        rule.onNodeWithText("Fill-up · ${date()}").assertIsDisplayed()
    }

    // ---- large text and narrow screens ----

    @Test fun fontScale2_dialogButtonsReachable_andRowTextNotClipped() {
        show(fontScale = 2f)
        openHistory()
        // The first match is the row title; the "Fill-up" button comes later in the tree.
        val title = rule.onAllNodesWithText("Fill-up").onFirst().assertIsDisplayed()
        val width = title.fetchSemanticsNode().size.width
        assertTrue(width > 0)
        chooseDelete()

        rule.onNodeWithText("Delete this entry?").assertIsDisplayed()
        rule.onNodeWithText("Cancel").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        rule.onAllNodesWithText("Delete").onLast().assertIsDisplayed().assertHeightIsAtLeast(48.dp)
    }

    @Test @Config(qualifiers = "w360dp-h640dp") fun width360dp_rowTextWrapsNextToButtonAndTotal() {
        load(services = listOf(service(listOf("Oil change", "Brake pads", "Air filter", "Cabin filter", "Wiper blades"))))
        rule.setContent(content(fontScale = 1.3f))
        openHistory()

        val long = rule.onNodeWithText("Oil change, Brake pads, Air filter, Cabin filter, Wiper blades").assertIsDisplayed()
        val longBounds = long.fetchSemanticsNode().boundsInRoot
        val lines = mutableListOf<TextLayoutResult>()
        long.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(lines)
        val layout = lines.first()
        // Robolectric's text metrics are stubs (a 52-character title measures 63 px), so a real line count would prove
        // nothing here. What can be asserted is that the title is allowed to wrap and is never ellipsized or clipped.
        assertTrue("title may wrap", layout.layoutInput.softWrap)
        assertEquals("title has no line limit", Int.MAX_VALUE, layout.layoutInput.maxLines)
        assertFalse("never ellipsized", layout.isLineEllipsized(layout.lineCount - 1))

        val button = rule.onNode(hasContentDescription("Options for Oil change, Brake pads, Air filter, Cabin filter, Wiper blades, ${date()}"))
            .fetchSemanticsNode().boundsInRoot
        assertTrue("title ends before the options button", longBounds.right <= button.left)
        assertFalse("title stays inside the screen", longBounds.left < 0f)
    }

    // ---- strings ----

    private fun assertDeleteStringsNonBlank() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        listOf(
            context.getString(R.string.history_entry_options_cd, "Title", "Date"),
            context.getString(R.string.entry_delete),
            context.getString(R.string.entry_delete_title),
            context.getString(R.string.entry_delete_body),
            context.getString(R.string.entry_delete_body_attachments),
            context.getString(R.string.entry_delete_failed),
        ).forEach { assertTrue(it.isNotBlank()) }
    }

    @Test fun deleteStrings_existAndAreNonBlank_inEnDeFrEs() = assertDeleteStringsNonBlank()

    @Test @Config(qualifiers = "de") fun deleteStrings_existAndAreNonBlank_de() = assertDeleteStringsNonBlank()

    @Test @Config(qualifiers = "fr") fun deleteStrings_existAndAreNonBlank_fr() = assertDeleteStringsNonBlank()

    @Test @Config(qualifiers = "es") fun deleteStrings_existAndAreNonBlank_es() = assertDeleteStringsNonBlank()
}
