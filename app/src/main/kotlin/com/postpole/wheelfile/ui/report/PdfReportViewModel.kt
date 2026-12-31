package com.postpole.wheelfile.ui.report

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.postpole.wheelfile.ads.AdsPolicy
import com.postpole.wheelfile.ads.QuietAction
import com.postpole.wheelfile.analytics.Analytics
import com.postpole.wheelfile.analytics.AnalyticsEvents
import com.postpole.wheelfile.analytics.AnalyticsParams
import com.postpole.wheelfile.analytics.CrashArea
import com.postpole.wheelfile.analytics.CrashReporter
import com.postpole.wheelfile.analytics.FlowFailure
import com.postpole.wheelfile.analytics.NoOpAnalytics
import com.postpole.wheelfile.analytics.NoOpCrashReporter
import com.postpole.wheelfile.analytics.REASON_OUT_OF_MEMORY
import com.postpole.wheelfile.billing.BillingRepository
import com.postpole.wheelfile.data.backup.VehiclePdfExporter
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
import java.io.File
import javax.inject.Inject

sealed interface PdfEvent {
    /** The report is ready: hand [uri] to the share sheet. */
    data class Ready(val uri: Uri) : PdfEvent
    data object Failed : PdfEvent

    /** The device ran out of memory building the report. Nothing was kept. */
    data object TooLarge : PdfEvent

    /** The report is Pro only: the UI opens the paywall. Nothing was built. */
    data object ProRequired : PdfEvent
}

/** Builds the Pro vehicle history PDF in the cache folder and offers it to the share sheet. */
@HiltViewModel
class PdfReportViewModel internal constructor(
    private val context: Context,
    private val exporter: VehiclePdfExporter,
    private val adsPolicy: AdsPolicy,
    private val isPro: () -> Boolean,
    private val crash: CrashReporter = NoOpCrashReporter,
    private val analytics: Analytics = NoOpAnalytics,
) : ViewModel() {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        exporter: VehiclePdfExporter,
        adsPolicy: AdsPolicy,
        billing: BillingRepository,
        crash: CrashReporter,
        analytics: Analytics,
    ) : this(context, exporter, adsPolicy, { billing.isPro.value }, crash, analytics)

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _events = Channel<PdfEvent>(Channel.BUFFERED)
    val events: Flow<PdfEvent> = _events.receiveAsFlow()

    fun share(vehicleId: Long) {
        // The UI hides the button from free users, but the guard lives here too: a stale screen or a cached Pro flag
        // that Play has since cleared must never build the report.
        if (!isPro()) {
            _events.trySend(PdfEvent.ProRequired)
            return
        }
        if (_busy.value) return
        adsPolicy.onQuietAction(QuietAction.PDF_SHARE)
        _busy.value = true
        crash.log("pdf:start")
        viewModelScope.launch {
            var recorded = false
            var tooLarge = false
            val uri = try {
                withContext(Dispatchers.IO) {
                    val dir = File(context.cacheDir, "reports").apply { mkdirs() }
                    dir.listFiles()?.forEach { it.delete() } // only the latest report is kept
                    val file = File(dir, "vehicle-history-$vehicleId.pdf")
                    val pages = file.outputStream().use { exporter.export(vehicleId, it) }
                    if (pages == null) null else FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                crash.recordNonFatal(CrashArea.PDF, e)
                recorded = true
                null
            } catch (e: OutOfMemoryError) {
                // Not an Exception. Drop the half-written report so nothing partial can be shared.
                File(context.cacheDir, "reports").listFiles()?.forEach { it.delete() }
                crash.log("pdf:out_of_memory")
                crash.recordNonFatal(CrashArea.PDF, FlowFailure(REASON_OUT_OF_MEMORY))
                analytics.logEvent(AnalyticsEvents.LOW_MEMORY_RECOVERED, mapOf(AnalyticsParams.WHERE to CrashArea.PDF))
                recorded = true
                tooLarge = true
                null
            }
            if (uri == null && !recorded) crash.recordNonFatal(CrashArea.PDF, FlowFailure("no_report"))
            _events.trySend(
                when {
                    uri != null -> PdfEvent.Ready(uri)
                    tooLarge -> PdfEvent.TooLarge
                    else -> PdfEvent.Failed
                },
            )
            _busy.value = false
        }
    }
}
