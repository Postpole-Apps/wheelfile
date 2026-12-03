package com.postpole.wheelfile.ui

import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import androidx.test.core.app.ApplicationProvider
import com.postpole.wheelfile.R
import com.postpole.wheelfile.data.ReminderItem
import com.postpole.wheelfile.data.db.DistanceUnit
import com.postpole.wheelfile.data.db.EconomyUnit
import com.postpole.wheelfile.data.db.Powertrain
import com.postpole.wheelfile.data.db.Reminder
import com.postpole.wheelfile.data.db.ReminderKind
import com.postpole.wheelfile.data.db.Vehicle
import com.postpole.wheelfile.data.db.VehicleType
import com.postpole.wheelfile.data.db.VolumeUnit
import com.postpole.wheelfile.domain.reminder.ReminderState
import com.postpole.wheelfile.domain.reminder.ReminderStatus
import com.postpole.wheelfile.ui.reminder.REMINDERS_BLOCKED_BANNER_TAG
import com.postpole.wheelfile.ui.reminder.RemindersScreen
import com.postpole.wheelfile.ui.reminder.RemindersUiState
import com.postpole.wheelfile.ui.theme.WheelfileTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
class RemindersBlockedBannerTest {
    @get:Rule val rule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val title get() = context.getString(R.string.reminders_blocked_title)
    private val body get() = context.getString(R.string.reminders_blocked_body)
    private val action get() = context.getString(R.string.reminders_blocked_action)

    private val vehicle = Vehicle(
        id = 1, name = "Golf", type = VehicleType.CAR, powertrain = Powertrain.PETROL, distanceUnit = DistanceUnit.KM,
        volumeUnit = VolumeUnit.L, economyDisplay = EconomyUnit.L_PER_100KM, currency = "EUR", year = 2021, createdAt = 1, updatedAt = 1,
    )

    private fun item(id: Long, name: String, done: Boolean) = ReminderItem(
        Reminder(id = id, vehicleId = 1, title = name, kind = ReminderKind.DATE, dueDate = 1_800_000_000_000, done = done),
        vehicle,
        if (done) null else ReminderState(ReminderStatus.UPCOMING, 90, null, null),
    )

    private fun state(vararg items: ReminderItem) = RemindersUiState(loaded = true, items = items.toList(), vehicles = listOf(vehicle))

    private fun show(state: RemindersUiState, blocked: Boolean = true, onOpen: () -> Unit = {}, fontScale: Float? = null, widthDp: Int? = null) {
        rule.setContent {
            WheelfileTheme(darkTheme = false) {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides if (fontScale != null) Density(density.density, fontScale) else density) {
                    val modifier = if (widthDp != null) Modifier.width(widthDp.dp) else Modifier
                    Box(modifier) {
                        RemindersScreen(state, {}, {}, {}, {}, notificationsBlocked = blocked, onOpenNotificationSettings = onOpen)
                    }
                }
            }
        }
    }

    private fun banner() = rule.onNodeWithTag(REMINDERS_BLOCKED_BANNER_TAG)

    @Test fun banner_shown_whenBlockedAndOpenReminderExists() {
        show(state(item(1, "MOT", done = false)))
        banner().assertIsDisplayed()
        rule.onNodeWithText(action).assertIsDisplayed()
    }

    @Test fun banner_hidden_whenNotBlocked() {
        show(state(item(1, "MOT", done = false)), blocked = false)
        banner().assertDoesNotExist()
    }

    @Test fun banner_hidden_whenListEmpty() {
        show(state())
        banner().assertDoesNotExist()
    }

    @Test fun banner_hidden_whenOnlyDoneReminders() {
        show(state(item(1, "MOT", done = true)))
        banner().assertDoesNotExist()
    }

    @Test fun button_click_invokesOpenNotificationSettings() {
        var taps = 0
        show(state(item(1, "MOT", done = false)), onOpen = { taps++ })
        rule.onNodeWithText(action).performClick()
        assertEquals(1, taps)
    }

    @Test fun button_isAtLeast48dp_andTextTitleAreSeparateNodes() {
        show(state(item(1, "MOT", done = false)))
        val button = rule.onNodeWithText(action)
        button.assertHeightIsAtLeast(48.dp).assertHasClickAction()
        val text = rule.onNodeWithText(title)
        text.assertHasNoClickAction()
        assertNotEquals(button.fetchSemanticsNode().id, text.fetchSemanticsNode().id)
        // Title and body are one merged node.
        rule.onNodeWithText(body).assertIsDisplayed()
        assertEquals(text.fetchSemanticsNode().id, rule.onNodeWithText(body).fetchSemanticsNode().id)
    }

    private fun overflowed(node: SemanticsNodeInteraction): Boolean {
        val results = mutableListOf<TextLayoutResult>()
        node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        assertTrue("no text layout result", results.isNotEmpty())
        // Height overflow means lines were cut; the node must also sit fully inside the banner.
        val inside = node.fetchSemanticsNode().boundsInRoot
        val box = banner().fetchSemanticsNode().boundsInRoot
        val contained = inside.left >= box.left && inside.right <= box.right && inside.bottom <= box.bottom
        return results.any { it.didOverflowHeight } || !contained
    }

    @Test fun fontScale2_bodyFullyVisible_noClipping() {
        show(state(item(1, "MOT", done = false)), fontScale = 2f)
        banner().assertIsDisplayed()
        assertFalse(overflowed(rule.onNodeWithText(body, useUnmergedTree = true)))
        assertFalse(overflowed(rule.onNodeWithText(title, useUnmergedTree = true)))
    }

    @Test fun width360dp_bannerFitsWithoutHorizontalScroll() {
        show(state(item(1, "MOT", done = false)), widthDp = 360, fontScale = 2f)
        assertTrue(banner().getUnclippedBoundsInRoot().width <= 360.dp)
        assertFalse(overflowed(rule.onNodeWithText(body, useUnmergedTree = true)))
    }

    @Test fun bannerStrings_existInEnDeFrEs() {
        val keys = listOf(
            R.string.reminders_blocked_title, R.string.reminders_blocked_body,
            R.string.reminders_blocked_action, R.string.reminders_blocked_open_failed,
        )
        fun localized(tag: String): Context {
            val config = Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag(tag)) }
            return context.createConfigurationContext(config)
        }
        val en = localized("en")
        keys.forEach { assertTrue(en.getString(it).isNotBlank()) }
        listOf("de", "fr", "es").forEach { tag ->
            val ctx = localized(tag)
            keys.forEach {
                assertTrue("$tag missing ${ctx.resources.getResourceEntryName(it)}", ctx.getString(it).isNotBlank())
                assertNotEquals("$tag not translated: ${ctx.resources.getResourceEntryName(it)}", en.getString(it), ctx.getString(it))
            }
        }
    }

    @Test fun otherReminderRows_unchanged_whenBannerShown() {
        show(state(item(1, "MOT", done = false), item(2, "Oil", done = false)))
        banner().assertIsDisplayed()
        rule.onNodeWithText("MOT").assertExists()
        rule.onNodeWithText("Upcoming").assertExists()
        val bannerTop = banner().fetchSemanticsNode().boundsInRoot.top
        val rowTop = rule.onNodeWithText("MOT").fetchSemanticsNode().boundsInRoot.top
        assertTrue("banner comes first", bannerTop < rowTop)
    }
}
