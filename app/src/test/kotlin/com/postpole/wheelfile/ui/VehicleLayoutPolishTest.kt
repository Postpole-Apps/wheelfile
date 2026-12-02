package com.postpole.wheelfile.ui

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.postpole.wheelfile.R
import com.postpole.wheelfile.data.VehicleData
import com.postpole.wheelfile.data.db.DistanceUnit
import com.postpole.wheelfile.data.db.EconomyUnit
import com.postpole.wheelfile.data.db.Powertrain
import com.postpole.wheelfile.data.db.Vehicle
import com.postpole.wheelfile.data.db.VehicleType
import com.postpole.wheelfile.data.db.VolumeUnit
import com.postpole.wheelfile.domain.economy.VehicleStatsCalculator
import com.postpole.wheelfile.ui.theme.WheelfileTheme
import com.postpole.wheelfile.ui.vehicle.VehicleDetailActions
import com.postpole.wheelfile.ui.vehicle.VehicleDetailScreen
import com.postpole.wheelfile.ui.vehicle.VehicleDetailUiState
import com.postpole.wheelfile.ui.vehicle.VehicleTab
import com.postpole.wheelfile.ui.vehicle.VehicleTabs
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Vehicle detail polish (#50): tabs, the Economy label and the list padding under the Fill-up button,
 * at 360dp and 411dp wide with font scales 1.0, 1.3 and 2.0.
 */
@RunWith(RobolectricTestRunner::class)
class VehicleLayoutPolishTest {
    @get:Rule val rule = createComposeRule()

    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    private fun vehicleData(): VehicleData {
        val v = Vehicle(
            id = 1, name = "Golf", type = VehicleType.CAR, powertrain = Powertrain.PETROL, distanceUnit = DistanceUnit.KM,
            volumeUnit = VolumeUnit.L, economyDisplay = EconomyUnit.L_PER_100KM, currency = "EUR", createdAt = 1, updatedAt = 1,
        )
        return VehicleData(v, emptyList(), emptyList(), emptyList(), VehicleStatsCalculator.compute(v, emptyList()))
    }

    // ---- Tabs ----

    /** Every label is laid out at full width; the selected one is in view; [allVisible] also needs all four in view. */
    private fun assertTabs(fontScale: Float, allVisible: Boolean) {
        lateinit var measurer: TextMeasurer
        lateinit var style: TextStyle
        lateinit var density: Density
        var selected by mutableIntStateOf(0)
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = fontScale)) {
                WheelfileTheme {
                    measurer = rememberTextMeasurer()
                    style = MaterialTheme.typography.titleSmall
                    density = LocalDensity.current
                    VehicleTabs(selected = selected, onSelect = { selected = it })
                }
            }
        }
        VehicleTab.entries.forEachIndexed { sel, _ ->
            rule.runOnIdle { selected = sel }
            rule.waitForIdle()
            val rootWidth = rule.onRoot().fetchSemanticsNode().size.width
            VehicleTab.entries.forEachIndexed { i, tab ->
                val label = context.getString(tab.label)
                val needed = measurer.measure(label, style, softWrap = false, maxLines = 1, density = density).size.width
                val node = rule.onNodeWithText(label, useUnmergedTree = true).fetchSemanticsNode()
                assertTrue("$label clipped or wrapped: needs $needed px, got ${node.size.width} px", node.size.width >= needed)
                val bounds = node.boundsInRoot
                val inView = bounds.left >= 0f && bounds.right <= rootWidth
                if (allVisible || i == sel) assertTrue("$label (selected=$sel) not fully in view: $bounds in $rootWidth px", inView)
            }
        }
    }

    @Test @Config(qualifiers = "w360dp-h640dp") fun w360Font10AllTabsFit() = assertTabs(1.0f, allVisible = true)

    @Test @Config(qualifiers = "w360dp-h640dp") fun w360Font13SelectedInView() = assertTabs(1.3f, allVisible = false)

    @Test @Config(qualifiers = "w360dp-h640dp") fun w360Font20SelectedInView() = assertTabs(2.0f, allVisible = false)

    @Test @Config(qualifiers = "w411dp-h800dp") fun w411Font10AllTabsFit() = assertTabs(1.0f, allVisible = true)

    @Test @Config(qualifiers = "w411dp-h800dp") fun w411Font13AllTabsFit() = assertTabs(1.3f, allVisible = true)

    @Test @Config(qualifiers = "w411dp-h800dp") fun w411Font20SelectedInView() = assertTabs(2.0f, allVisible = false)

    // ---- Economy label and Fill-up button ----

    private fun overview(fontScale: Float, probe: @Composable (TextMeasurer, Density) -> Unit = { _, _ -> }) {
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = fontScale)) {
                WheelfileTheme(darkTheme = false) {
                    probe(rememberTextMeasurer(), LocalDensity.current)
                    VehicleDetailScreen(
                        state = VehicleDetailUiState(data = vehicleData(), switcher = emptyList(), loaded = true),
                        actions = VehicleDetailActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}),
                        historyAdSlot = {},
                    )
                }
            }
        }
    }

    private fun assertLastItemClearOfFab(fontScale: Float) {
        overview(fontScale)
        repeat(4) { rule.onRoot().performTouchInput { swipeUp() } }
        rule.waitForIdle()
        val fab = rule.onNodeWithText(context.getString(R.string.fab_fillup)).fetchSemanticsNode().boundsInRoot
        val last = rule.onNodeWithText(context.getString(R.string.overview_recent_empty)).fetchSemanticsNode().boundsInRoot
        assertTrue("Last item $last is covered by the Fill-up button $fab", last.bottom <= fab.top || last.top >= fab.bottom)
    }

    @Test @Config(qualifiers = "w360dp-h640dp") fun economyLabelStaysWholeAtFont20() {
        var needed = 0
        overview(2.0f) { measurer, density ->
            needed = measurer.measure(
                context.getString(R.string.overview_economy), MaterialTheme.typography.titleMedium,
                softWrap = false, maxLines = 1, density = density,
            ).size.width
        }
        val node = rule.onNodeWithText(context.getString(R.string.overview_economy), useUnmergedTree = true).fetchSemanticsNode()
        assertTrue("Economy label broken mid-word: needs $needed px, got ${node.size.width} px", node.size.width >= needed)
    }

    @Test @Config(qualifiers = "w360dp-h640dp") fun lastItemClearOfFillUpAtFont20() = assertLastItemClearOfFab(2.0f)

    @Test @Config(qualifiers = "w360dp-h640dp") fun lastItemClearOfFillUpAtFont10() = assertLastItemClearOfFab(1.0f)

    @Test @Config(qualifiers = "w411dp-h800dp") fun lastItemClearOfFillUpAt411() = assertLastItemClearOfFab(1.0f)
}
