package com.postpole.wheelfile.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.postpole.wheelfile.ui.settings.BACKUP_FIRST_TAG
import com.postpole.wheelfile.ui.settings.BACKUP_SKIP_TAG
import com.postpole.wheelfile.ui.settings.DELETE_ALL_CONFIRM_TAG
import com.postpole.wheelfile.ui.settings.DestructiveBackupDialog
import com.postpole.wheelfile.ui.settings.DestructiveFlow
import com.postpole.wheelfile.ui.settings.DestructivePrompt
import com.postpole.wheelfile.ui.settings.DestructiveStage
import com.postpole.wheelfile.ui.theme.WheelfileTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DestructiveBackupDialogTest {
    @get:Rule val rule = createComposeRule()

    private val calls = mutableListOf<String>()

    private fun show(flow: DestructiveFlow, stage: DestructiveStage) = rule.setContent {
        WheelfileTheme {
            DestructiveBackupDialog(
                prompt = DestructivePrompt(flow, stage),
                onBackup = { calls += "backup" },
                onSkip = { calls += "skip" },
                onConfirmAfterBackup = { calls += "confirm" },
                onDismiss = { calls += "dismiss" },
            )
        }
    }

    @Test fun wipeOffer_showsBothChoices() {
        show(DestructiveFlow.WIPE, DestructiveStage.OFFER)
        rule.onNodeWithText("Back up first? A .wheelfile keeps your logs.").assertIsDisplayed()
        rule.onNodeWithTag(BACKUP_FIRST_TAG).assertIsDisplayed().performClick()
        rule.onNodeWithTag(BACKUP_SKIP_TAG).assertIsDisplayed().performClick()
        assertEquals(listOf("backup", "skip"), calls)
    }

    @Test fun wipeSaved_replacesTheLine_andNeedsExplicitDelete() {
        show(DestructiveFlow.WIPE, DestructiveStage.SAVED)
        rule.onNodeWithText("Backup saved.").assertIsDisplayed()
        rule.onNodeWithText("Back up first? A .wheelfile keeps your logs.").assertDoesNotExist()
        rule.onNodeWithTag(DELETE_ALL_CONFIRM_TAG).performClick()
        assertEquals(listOf("confirm"), calls)
    }

    @Test fun wipeWhileExporting_showsNothing() {
        show(DestructiveFlow.WIPE, DestructiveStage.BACKING_UP)
        rule.onNodeWithTag(BACKUP_SKIP_TAG).assertDoesNotExist()
        rule.onNodeWithTag(DELETE_ALL_CONFIRM_TAG).assertDoesNotExist()
    }

    @Test fun restoreOffer_showsBackupNowAndRestoreAnyway() {
        show(DestructiveFlow.RESTORE, DestructiveStage.OFFER)
        rule.onNodeWithText("Your current logs aren't in a backup. Back up now before restoring?").assertIsDisplayed()
        rule.onNodeWithText("Back up now").assertIsDisplayed()
        rule.onNodeWithText("Restore anyway").assertIsDisplayed()
    }
}
