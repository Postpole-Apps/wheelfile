package com.postpole.wheelfile.data

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.postpole.wheelfile.analytics.Analytics
import com.postpole.wheelfile.analytics.AnalyticsEvents
import com.postpole.wheelfile.analytics.CrashArea
import com.postpole.wheelfile.analytics.CrashReporter
import com.postpole.wheelfile.analytics.FlowFailure
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Reports a settings-file reset: one `settings_store_reset` event and one non-fatal (area `datastore`, reason
 * `corrupt_file`) per instance, which is per process because the store is a singleton. The exception, which can carry
 * a file path, is never forwarded.
 */
class SettingsResetReporter(
    private val crashReporter: CrashReporter,
    private val analytics: Analytics,
) {
    private val reported = AtomicBoolean(false)

    fun onReset() {
        if (!reported.compareAndSet(false, true)) return
        crashReporter.recordNonFatal(CrashArea.DATASTORE, FlowFailure(REASON_CORRUPT_FILE))
        analytics.logEvent(AnalyticsEvents.SETTINGS_STORE_RESET)
    }

    companion object {
        const val REASON_CORRUPT_FILE = "corrupt_file"
    }
}

/**
 * The one preferences store. A file that cannot be read is replaced by empty preferences so the app starts with
 * defaults instead of failing on every launch. A readable file is never touched by the handler.
 */
fun createSettingsDataStore(
    reporter: SettingsResetReporter,
    scope: CoroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
    file: () -> File,
): DataStore<Preferences> = PreferenceDataStoreFactory.create(
    corruptionHandler = ReplaceFileCorruptionHandler { _: CorruptionException ->
        reporter.onReset()
        emptyPreferences()
    },
    scope = scope,
    produceFile = file,
)
