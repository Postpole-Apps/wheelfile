package com.postpole.wheelfile.ui.settings

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.postpole.wheelfile.ads.AdsPolicy
import com.postpole.wheelfile.ads.ProPromptPolicy
import com.postpole.wheelfile.ads.QuietAction
import com.postpole.wheelfile.analytics.Analytics
import com.postpole.wheelfile.analytics.AnalyticsEvents
import com.postpole.wheelfile.analytics.AnalyticsParams
import com.postpole.wheelfile.analytics.CrashArea
import com.postpole.wheelfile.analytics.CrashReporter
import com.postpole.wheelfile.analytics.FlowFailure
import com.postpole.wheelfile.data.DataWiper
import com.postpole.wheelfile.data.SettingsRepository
import com.postpole.wheelfile.data.backup.BackupManager
import com.postpole.wheelfile.data.backup.CsvExporter
import com.postpole.wheelfile.data.backup.RestoreOutcome
import com.postpole.wheelfile.data.backup.failureReason
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.LocalDate
import javax.inject.Inject

sealed interface DataTransferEvent {
    data object ExportDone : DataTransferEvent
    data object ExportFailed : DataTransferEvent
    data object BackupDone : DataTransferEvent
    data object BackupFailed : DataTransferEvent
    data class Restored(val archivedForCap: Int) : DataTransferEvent
    data object RestoreFailed : DataTransferEvent
    data object RestoreNewer : DataTransferEvent
    data object RestoreTooLarge : DataTransferEvent
    data object RestoreNoSpace : DataTransferEvent

    /** Everything was wiped: the screen sends the user back to onboarding. */
    data object DataDeleted : DataTransferEvent
    data object DeleteFailed : DataTransferEvent
}

/** CSV export, `.wheelfile` backup and restore through the Storage Access Framework. All free, on every tier. */
@HiltViewModel
class DataTransferViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val csv: CsvExporter,
    private val backups: BackupManager,
    private val adsPolicy: AdsPolicy,
    private val wiper: DataWiper.Factory,
    private val proPrompts: ProPromptPolicy,
    private val analytics: Analytics,
    private val settings: SettingsRepository,
    private val crash: CrashReporter,
): ViewModel() {
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _events = Channel<DataTransferEvent>(Channel.BUFFERED)
    val events: Flow<DataTransferEvent> = _events.receiveAsFlow()

    fun csvFileName() = "wheelfile-export-${LocalDate.now()}.zip"
    fun backupFileName() = "wheelfile-backup-${LocalDate.now()}.${BackupManager.EXTENSION}"

    fun exportCsv(uri: Uri?) = run(uri, QuietAction.EXPORT, DataTransferEvent.ExportDone, DataTransferEvent.ExportFailed) { out ->
        csv.export(out)
    }

    fun backup(uri: Uri?) = run(uri, QuietAction.BACKUP, DataTransferEvent.BackupDone, DataTransferEvent.BackupFailed) { out ->
        backups.backup(out)
    }

    private fun run(
        uri: Uri?,
        quiet: QuietAction,
        done: DataTransferEvent,
        failed: DataTransferEvent,
        block: suspend (java.io.OutputStream) -> Unit,
    ) {
        if (uri == null || _busy.value) return
        adsPolicy.onQuietAction(quiet) // no interstitial for the rest of the session after an export or backup
        _busy.value = true
        viewModelScope.launch {
            val ok = try {
                withContext(Dispatchers.IO) {
                    val out = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("no stream")
                    out.use { block(it) }
                }
                true
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
            if (ok && quiet == QuietAction.BACKUP) {
                // Only a completed backup export counts (not CSV, not restore). Drives the Garage backup card.
                settings.setLastBackupAt(System.currentTimeMillis())
                analytics.logEvent(AnalyticsEvents.BACKUP_EXPORTED)
            }
            _events.trySend(if (ok) done else failed)
            _busy.value = false
        }
    }

    /** Settings › Delete all data, after the confirm dialog. */
    fun deleteAll() {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            val ok = try {
                withContext(Dispatchers.IO) { wiper.create().wipe() }
                // The wipe cleared the stored prompt state; the in-memory copy must not write it back.
                proPrompts.resetAfterWipe()
                true
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
            _events.trySend(if (ok) DataTransferEvent.DataDeleted else DataTransferEvent.DeleteFailed)
            _busy.value = false
        }
    }

    fun restore(uri: Uri?) {
        if (uri == null || _busy.value) return
        adsPolicy.onQuietAction(QuietAction.RESTORE)
        _busy.value = true
        viewModelScope.launch {
            val outcome = try {
                withContext(Dispatchers.IO) {
                    val stream = context.contentResolver.openInputStream(uri)
                    if (stream == null) {
                        // The manager never ran, so this is the only report for this failure.
                        crash.log("restore:start")
                        crash.recordNonFatal(CrashArea.RESTORE, FlowFailure("source_unreadable"))
                        RestoreOutcome.Invalid
                    } else {
                        stream.use { backups.restore(it) }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Opening the file failed before the manager ran (it never throws).
                crash.log("restore:start")
                crash.recordNonFatal(CrashArea.RESTORE, e)
                RestoreOutcome.Invalid
            }
            outcome.failureReason()?.let { reason ->
                // Only the reason: never a file name, size or path.
                analytics.logEvent(AnalyticsEvents.BACKUP_RESTORE_FAILED, mapOf(AnalyticsParams.REASON to reason))
            }
            _events.trySend(
                when (outcome) {
                    is RestoreOutcome.Restored -> DataTransferEvent.Restored(outcome.archivedForCap)
                    RestoreOutcome.Invalid -> DataTransferEvent.RestoreFailed
                    RestoreOutcome.Newer -> DataTransferEvent.RestoreNewer
                    RestoreOutcome.TooLarge -> DataTransferEvent.RestoreTooLarge
                    RestoreOutcome.NoSpace -> DataTransferEvent.RestoreNoSpace
                },
            )
            _busy.value = false
        }
    }
}
