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
import com.postpole.wheelfile.data.VehicleRepository
import com.postpole.wheelfile.domain.BackupBeforeDestructivePolicy
import kotlinx.coroutines.flow.first
import com.postpole.wheelfile.data.SettingsRepository
import com.postpole.wheelfile.data.backup.BackupManager
import com.postpole.wheelfile.data.backup.BackupSummary
import com.postpole.wheelfile.data.backup.PreviewOutcome
import com.postpole.wheelfile.data.backup.isOlderThanDevice
import kotlinx.coroutines.Job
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

enum class DestructiveFlow(val param: String) { WIPE("wipe"), RESTORE("restore") }

/** OFFER: "Back up first?" · BACKING_UP: the file picker/export is running (no dialog) · SAVED: the backup finished. */
enum class DestructiveStage { OFFER, BACKING_UP, SAVED }

/** The backup offer in front of Delete all data or Restore. [restoreUri] is set for [DestructiveFlow.RESTORE]. */
data class DestructivePrompt(val flow: DestructiveFlow, val stage: DestructiveStage, val restoreUri: String? = null)

/** The restore preview dialog: [Loading] while the file is read, then [Ready] with both sets of counts. */
sealed interface RestorePreviewState {
    data object Loading : RestorePreviewState
    data class Ready(val uri: String, val backup: BackupSummary, val device: BackupSummary, val older: Boolean) : RestorePreviewState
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
    private val entries: VehicleRepository,
): ViewModel() {
    private val backupPolicy = BackupBeforeDestructivePolicy()

    private val _prompt = MutableStateFlow<DestructivePrompt?>(null)
    val prompt: StateFlow<DestructivePrompt?> = _prompt.asStateFlow()

    private val _preview = MutableStateFlow<RestorePreviewState?>(null)
    val preview: StateFlow<RestorePreviewState?> = _preview.asStateFlow()
    private var previewJob: Job? = null

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _events = Channel<DataTransferEvent>(Channel.BUFFERED)
    val events: Flow<DataTransferEvent> = _events.receiveAsFlow()

    fun csvFileName() = "wheelfile-export-${LocalDate.now()}.zip"
    fun backupFileName() = "wheelfile-backup-${LocalDate.now()}.${BackupManager.EXTENSION}"

    fun exportCsv(uri: Uri?) = run(uri, QuietAction.EXPORT, DataTransferEvent.ExportDone, DataTransferEvent.ExportFailed) { out ->
        csv.export(out)
    }

    fun backup(uri: Uri?) {
        if (uri == null || _busy.value) {
            // Cancelled picker (or busy): back to the offer, nothing is deleted or replaced.
            settleBackingUp(saved = false)
            return
        }
        run(uri, QuietAction.BACKUP, DataTransferEvent.BackupDone, DataTransferEvent.BackupFailed, onFinished = ::settleBackingUp) { out ->
            backups.backup(out)
        }
    }

    private fun settleBackingUp(saved: Boolean) {
        val p = _prompt.value ?: return
        if (p.stage == DestructiveStage.BACKING_UP) {
            _prompt.value = p.copy(stage = if (saved) DestructiveStage.SAVED else DestructiveStage.OFFER)
        }
    }

    /** Settings › Delete all data: opens the confirm dialog with the backup offer. */
    fun requestWipe() {
        if (_busy.value) return
        _prompt.value = DestructivePrompt(DestructiveFlow.WIPE, DestructiveStage.OFFER)
    }

    /**
     * Step after the file picker: reads the backup without writing anything and shows what is inside next to what is on
     * the device. Unreadable, newer and too-large files go straight to the existing error events and never reach the
     * confirmation. Nothing is copied, so there is no temporary file to clean up.
     */
    fun previewRestore(uri: Uri?) {
        if (uri == null || _busy.value || _preview.value != null) return
        _preview.value = RestorePreviewState.Loading
        previewJob = viewModelScope.launch {
            val outcome = try {
                withContext(Dispatchers.IO) {
                    val stream = context.contentResolver.openInputStream(uri)
                    if (stream == null) PreviewOutcome.Invalid else stream.use { backups.preview(it) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                crash.recordNonFatal(CrashArea.RESTORE, e)
                PreviewOutcome.Invalid
            }
            when (outcome) {
                is PreviewOutcome.Ready -> {
                    val device = try {
                        backups.currentSummary()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                    if (device == null) {
                        previewFailed(DataTransferEvent.RestoreFailed)
                    } else {
                        _preview.value = RestorePreviewState.Ready(
                            uri.toString(), outcome.summary, device, isOlderThanDevice(outcome.summary, device),
                        )
                    }
                }
                PreviewOutcome.Invalid -> previewFailed(DataTransferEvent.RestoreFailed)
                PreviewOutcome.Newer -> previewFailed(DataTransferEvent.RestoreNewer)
                PreviewOutcome.TooLarge -> previewFailed(DataTransferEvent.RestoreTooLarge)
            }
        }
    }

    private fun previewFailed(event: DataTransferEvent) {
        _preview.value = null
        logPreview("invalid", older = false)
        _events.trySend(event)
    }

    /** Restore in the preview dialog: the existing backup offer and confirmation flow takes over. */
    fun confirmPreview() {
        val ready = _preview.value as? RestorePreviewState.Ready ?: return
        _preview.value = null
        logPreview("confirmed", ready.older)
        requestRestore(Uri.parse(ready.uri))
    }

    /** Cancel (or back) in the preview dialog, also while it is still reading. Leaves everything untouched. */
    fun cancelPreview() {
        val state = _preview.value ?: return
        previewJob?.cancel()
        _preview.value = null
        logPreview("cancelled", (state as? RestorePreviewState.Ready)?.older ?: false)
    }

    private fun logPreview(outcome: String, older: Boolean) {
        analytics.logEvent(
            AnalyticsEvents.RESTORE_PREVIEW,
            mapOf(AnalyticsParams.OUTCOME to outcome, AnalyticsParams.OLDER to older),
        )
    }

    /**
     * Restore, after the file was picked and confirmed. Offers a backup first when the policy says the current logs
     * aren't in one; with no entries on the device it restores straight away.
     */
    fun requestRestore(uri: Uri?) {
        if (uri == null || _busy.value) return
        viewModelScope.launch {
            val offer = try {
                backupPolicy.shouldOfferBackup(
                    entryCount = entries.totalEntryCount(),
                    newestEntryUpdatedAt = entries.newestEntryUpdatedAt(),
                    lastBackupAt = settings.lastBackupAt.first(),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                true // can't tell: the safe side is to offer
            }
            if (offer) {
                _prompt.value = DestructivePrompt(DestructiveFlow.RESTORE, DestructiveStage.OFFER, uri.toString())
            } else {
                restore(uri)
            }
        }
    }

    /** "Back up first" / "Back up now": the screen then launches the backup file picker. */
    fun chooseBackup() {
        val p = _prompt.value ?: return
        if (p.stage != DestructiveStage.OFFER) return
        logChoice(p.flow, "backup")
        _prompt.value = p.copy(stage = DestructiveStage.BACKING_UP)
    }

    /** "Delete without backup" / "Restore anyway". */
    fun chooseSkip() {
        val p = _prompt.value ?: return
        if (p.stage != DestructiveStage.OFFER) return
        logChoice(p.flow, "skip")
        proceed(p)
    }

    /** The second, explicit confirmation shown after a backup was saved. */
    fun confirmAfterBackup() {
        val p = _prompt.value ?: return
        if (p.stage != DestructiveStage.SAVED) return
        proceed(p)
    }

    fun dismissPrompt() {
        if (_prompt.value?.stage != DestructiveStage.BACKING_UP) _prompt.value = null
    }

    private fun proceed(p: DestructivePrompt) {
        _prompt.value = null
        when (p.flow) {
            DestructiveFlow.WIPE -> deleteAll()
            DestructiveFlow.RESTORE -> restore(p.restoreUri?.let(Uri::parse))
        }
    }

    private fun logChoice(flow: DestructiveFlow, choice: String) {
        analytics.logEvent(
            AnalyticsEvents.DESTRUCTIVE_BACKUP_PROMPT,
            mapOf(AnalyticsParams.FLOW to flow.param, AnalyticsParams.CHOICE to choice),
        )
    }

    private fun run(
        uri: Uri?,
        quiet: QuietAction,
        done: DataTransferEvent,
        failed: DataTransferEvent,
        onFinished: (Boolean) -> Unit = {},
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
            onFinished(ok)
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
