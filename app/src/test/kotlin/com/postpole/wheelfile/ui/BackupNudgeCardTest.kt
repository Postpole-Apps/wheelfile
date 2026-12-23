package com.postpole.wheelfile.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.postpole.wheelfile.ui.garage.BACKUP_NUDGE_ACTION_TAG
import com.postpole.wheelfile.ui.garage.BACKUP_NUDGE_CARD_TAG
import com.postpole.wheelfile.ui.garage.BACKUP_NUDGE_DISMISS_TAG
import com.postpole.wheelfile.ui.garage.GarageActions
import com.postpole.wheelfile.ui.garage.GarageScreen
import com.postpole.wheelfile.ui.garage.GarageUiState
import com.postpole.wheelfile.ui.theme.WheelfileTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BackupNudgeCardTest {
    @get:Rule val rule = createComposeRule()

    private var backUps = 0
    private var dismissals = 0

    private fun garage(nudge: Boolean) = rule.setContent {
        WheelfileTheme {
            GarageScreen(
                state = GarageUiState.Content(emptyList(), emptyList(), null),
                actions = GarageActions({}, {}, {}, {}, { _, _ -> }, {}),
                adSlot = {},
                backupNudge = nudge,
                onBackupNudgeBackUp = { backUps++ },
                onBackupNudgeDismiss = { dismissals++ },
            )
        }
    }

    @Test fun cardIsHiddenUnlessDue() {
        garage(nudge = false)
        rule.onNodeWithTag(BACKUP_NUDGE_CARD_TAG).assertDoesNotExist()
    }

    @Test fun cardShowsAndButtonsReportTaps() {
        garage(nudge = true)
        rule.onNodeWithTag(BACKUP_NUDGE_CARD_TAG).assertIsDisplayed()
        rule.onNodeWithTag(BACKUP_NUDGE_ACTION_TAG).performClick()
        rule.onNodeWithTag(BACKUP_NUDGE_DISMISS_TAG).performClick()
        assertEquals(1, backUps)
        assertEquals(1, dismissals)
    }
}
