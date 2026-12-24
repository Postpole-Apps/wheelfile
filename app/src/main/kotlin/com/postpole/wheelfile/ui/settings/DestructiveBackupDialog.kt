package com.postpole.wheelfile.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.postpole.wheelfile.R

const val BACKUP_FIRST_TAG = "destructive-backup-first"
const val BACKUP_SKIP_TAG = "destructive-backup-skip"
const val BACKUP_SAVED_TAG = "destructive-backup-saved"

/**
 * The dialog in front of Delete all data and Restore: offers a backup first. Nothing destructive happens from here
 * except through [onSkip] ("Delete without backup" / "Restore anyway") or [onConfirmAfterBackup], the second explicit
 * confirmation shown once a backup was saved. While the export runs ([DestructiveStage.BACKING_UP]) nothing is shown.
 */
@Composable
fun DestructiveBackupDialog(
    prompt: DestructivePrompt,
    onBackup: () -> Unit,
    onSkip: () -> Unit,
    onConfirmAfterBackup: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (prompt.stage == DestructiveStage.BACKING_UP) return
    val wipe = prompt.flow == DestructiveFlow.WIPE
    val saved = prompt.stage == DestructiveStage.SAVED
    val title = stringResource(if (wipe) R.string.data_delete_confirm_title else R.string.data_restore_confirm_title)
    val destructiveColor = if (wipe) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            // Scrolls so it stays usable at 200% font scale.
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (wipe) Text(stringResource(R.string.data_delete_confirm_body))
                when {
                    saved -> Text(stringResource(R.string.data_destructive_backup_saved), Modifier.testTag(BACKUP_SAVED_TAG))
                    wipe -> Text(stringResource(R.string.data_destructive_backup_line))
                    else -> Text(stringResource(R.string.data_restore_unsaved_body))
                }
            }
        },
        confirmButton = {
            if (saved) {
                TextButton(onClick = onConfirmAfterBackup, modifier = if (wipe) Modifier.testTag(DELETE_ALL_CONFIRM_TAG) else Modifier) {
                    Text(
                        stringResource(if (wipe) R.string.data_delete_confirm else R.string.data_restore_confirm),
                        color = destructiveColor,
                    )
                }
            } else {
                TextButton(onClick = onSkip, modifier = Modifier.testTag(BACKUP_SKIP_TAG)) {
                    Text(
                        stringResource(if (wipe) R.string.data_delete_without_backup else R.string.data_restore_anyway),
                        color = destructiveColor,
                    )
                }
            }
        },
        dismissButton = {
            if (saved) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            } else {
                TextButton(onClick = onBackup, modifier = Modifier.testTag(BACKUP_FIRST_TAG)) {
                    Text(stringResource(if (wipe) R.string.data_delete_backup_first else R.string.data_restore_backup_now))
                }
            }
        },
    )
}
