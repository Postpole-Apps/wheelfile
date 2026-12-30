package com.postpole.wheelfile.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.postpole.wheelfile.R
import com.postpole.wheelfile.data.backup.BackupSummary
import java.text.DateFormat
import java.util.Date

const val RESTORE_PREVIEW_LOADING_TAG = "restore-preview-loading"
const val RESTORE_PREVIEW_OLDER_TAG = "restore-preview-older"
const val RESTORE_PREVIEW_CONFIRM_TAG = "restore-preview-confirm"
const val RESTORE_PREVIEW_CANCEL_TAG = "restore-preview-cancel"

/**
 * Shown after a backup file was picked and before the existing restore confirmation: what the file holds next to what
 * is on the device. Restore continues the normal flow; Cancel changes nothing.
 */
@Composable
fun RestorePreviewDialog(
    state: RestorePreviewState,
    onRestore: () -> Unit,
    onCancel: () -> Unit,
) {
    val ready = state as? RestorePreviewState.Ready
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.data_restore_confirm_title)) },
        text = {
            if (ready == null) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.testTag(RESTORE_PREVIEW_LOADING_TAG)) {
                    CircularProgressIndicator()
                    Text(stringResource(R.string.restore_preview_reading))
                }
            } else {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SummaryBlock(stringResource(R.string.restore_preview_backup), ready.backup, showCreated = true)
                    SummaryBlock(stringResource(R.string.restore_preview_device), ready.device, showCreated = false)
                    if (ready.older) {
                        Text(
                            stringResource(R.string.restore_preview_older),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.testTag(RESTORE_PREVIEW_OLDER_TAG),
                        )
                    }
                    Text(stringResource(R.string.data_restore_confirm_body), style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            if (ready != null) {
                TextButton(onClick = onRestore, modifier = Modifier.testTag(RESTORE_PREVIEW_CONFIRM_TAG)) {
                    Text(stringResource(R.string.data_restore_confirm))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel, modifier = Modifier.testTag(RESTORE_PREVIEW_CANCEL_TAG)) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}

@Composable
private fun SummaryBlock(title: String, s: BackupSummary, showCreated: Boolean) {
    val none = stringResource(R.string.restore_preview_none)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(bottom = 2.dp))
        if (showCreated) {
            Text(stringResource(R.string.restore_preview_created, s.createdAt?.let(::formatDate) ?: none))
        }
        Text(stringResource(R.string.restore_preview_vehicles, s.vehicles))
        Text(stringResource(R.string.restore_preview_fillups, s.fillUps))
        Text(stringResource(R.string.restore_preview_charges, s.charges))
        Text(stringResource(R.string.restore_preview_services, s.services))
        Text(stringResource(R.string.restore_preview_expenses, s.expenses))
        Text(stringResource(R.string.restore_preview_reminders, s.reminders))
        Text(stringResource(R.string.restore_preview_documents, s.documents))
        Text(stringResource(R.string.restore_preview_newest, s.newestEntryAt?.let(::formatDate) ?: none))
    }
}

private fun formatDate(millis: Long): String = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(millis))
