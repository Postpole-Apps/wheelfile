package com.postpole.wheelfile.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.postpole.wheelfile.data.backup.BackupSummary
import com.postpole.wheelfile.ui.settings.RESTORE_PREVIEW_CANCEL_TAG
import com.postpole.wheelfile.ui.settings.RESTORE_PREVIEW_CONFIRM_TAG
import com.postpole.wheelfile.ui.settings.RESTORE_PREVIEW_LOADING_TAG
import com.postpole.wheelfile.ui.settings.RESTORE_PREVIEW_OLDER_TAG
import com.postpole.wheelfile.ui.settings.RestorePreviewDialog
import com.postpole.wheelfile.ui.settings.RestorePreviewState
import com.postpole.wheelfile.ui.theme.WheelfileTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RestorePreviewDialogTest {
    @get:Rule val rule = createComposeRule()

    private fun summary(vehicles: Int, fillUps: Int) = BackupSummary(
        createdAt = 1_700_000_000_000L, vehicles = vehicles, fillUps = fillUps, charges = 0, services = 1, expenses = 0,
        reminders = 2, documents = 3, newestEntryAt = 1_690_000_000_000L,
    )

    private fun show(state: RestorePreviewState, onRestore: () -> Unit = {}, onCancel: () -> Unit = {}) {
        rule.setContent { WheelfileTheme { RestorePreviewDialog(state, onRestore, onCancel) } }
    }

    @Test
    fun loading_showsProgress_andOnlyCancel() {
        show(RestorePreviewState.Loading)
        rule.onNodeWithTag(RESTORE_PREVIEW_LOADING_TAG).assertIsDisplayed()
        rule.onNodeWithTag(RESTORE_PREVIEW_CANCEL_TAG).assertIsDisplayed()
        rule.onNodeWithTag(RESTORE_PREVIEW_CONFIRM_TAG).assertDoesNotExist()
    }

    @Test
    fun ready_showsCountsFromBothSides_andOlderWarning() {
        show(RestorePreviewState.Ready("u", summary(2, 7), summary(3, 9), older = true))
        rule.onNodeWithText("Fill-ups: 7").assertExists()
        rule.onNodeWithText("Fill-ups: 9").assertExists()
        rule.onNodeWithTag(RESTORE_PREVIEW_OLDER_TAG).assertExists()
        rule.onNodeWithText("This backup is older than your current logs.").assertExists()
    }

    @Test
    fun ready_notOlder_hidesWarning_andButtonsCallBack() {
        var restored = 0
        var cancelled = 0
        show(RestorePreviewState.Ready("u", summary(3, 9), summary(2, 7), older = false), { restored++ }, { cancelled++ })
        rule.onNodeWithTag(RESTORE_PREVIEW_OLDER_TAG).assertDoesNotExist()
        rule.onNodeWithTag(RESTORE_PREVIEW_CANCEL_TAG).performClick()
        assertEquals(1, cancelled)
        rule.onNodeWithTag(RESTORE_PREVIEW_CONFIRM_TAG).performClick()
        assertEquals(1, restored)
    }
}
