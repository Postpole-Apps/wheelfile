package com.postpole.wheelfile

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.postpole.wheelfile.ads.ConsentManager
import com.postpole.wheelfile.ads.buildConsentRequestParameters
import com.postpole.wheelfile.analytics.Analytics
import com.postpole.wheelfile.analytics.AnalyticsEvents
import com.postpole.wheelfile.analytics.AnalyticsParams
import com.postpole.wheelfile.shortcut.ShortcutRequest
import com.postpole.wheelfile.data.ThemeMode
import com.postpole.wheelfile.ui.AppNavHost
import com.postpole.wheelfile.ui.MainViewModel
import com.postpole.wheelfile.ui.theme.WheelfileTheme
import com.postpole.wheelfile.update.InAppUpdate
import com.postpole.wheelfile.widget.WidgetLinks
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    @Inject lateinit var analytics: Analytics
    @Inject lateinit var consent: ConsentManager

    private lateinit var update: InAppUpdate

    /** A launcher shortcut waiting for the nav host to open its form. Only the kind is ever logged. */
    private var pendingShortcut by mutableStateOf<ShortcutRequest?>(null)

    /** A widget tap on the reminder text waiting for the nav host to open the Reminders screen. */
    private var pendingReminders by mutableStateOf(false)

    private fun receiveShortcut(intent: Intent?) {
        val request = ShortcutRequest.from(intent) ?: return
        if (request.fromWidget) {
            analytics.logEvent(AnalyticsEvents.WIDGET_TAP, mapOf(AnalyticsParams.TARGET to "add"))
        } else {
            analytics.logEvent(
                AnalyticsEvents.SHORTCUT_OPENED,
                mapOf(AnalyticsParams.KIND to request.kind.analyticsValue),
            )
        }
        pendingShortcut = request
    }

    private fun receiveWidgetReminders(intent: Intent?) {
        if (!WidgetLinks.isOpenReminders(intent)) return
        analytics.logEvent(AnalyticsEvents.WIDGET_TAP, mapOf(AnalyticsParams.TARGET to "reminders"))
        pendingReminders = true
    }

    private fun receiveLinks(intent: Intent?) {
        receiveShortcut(intent)
        receiveWidgetReminders(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        receiveLinks(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // A recreated activity (rotation) still holds the original intent; only a fresh launch acts on it.
        if (savedInstanceState == null) receiveLinks(intent)
        // Consent first: ads (and MobileAds.initialize) wait for it; the app never does.
        // gatherConsent is a no-op after the first successful run in this process.
        consent.gatherConsent(
            this,
            buildConsentRequestParameters(this, BuildConfig.UMP_DEBUG_GEOGRAPHY, BuildConfig.UMP_TEST_DEVICE_HASHED_ID),
        )
        update = InAppUpdate(this, onError = analytics::recordNonFatal)
        if (savedInstanceState == null) update.check()
        setContent {
            val theme by viewModel.theme.collectAsStateWithLifecycle()
            val updateReady by update.readyToInstall.collectAsStateWithLifecycle()
            var dismissed by rememberSaveable { mutableStateOf(false) }
            val dark = when (theme.mode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            WheelfileTheme(darkTheme = dark) {
                AppNavHost(
                    onScreen = viewModel::onScreen,
                    shortcut = pendingShortcut,
                    onShortcutHandled = { pendingShortcut = null },
                    openReminders = pendingReminders,
                    onRemindersHandled = { pendingReminders = false },
                )
                if (updateReady && !dismissed) {
                    AlertDialog(
                        onDismissRequest = { dismissed = true },
                        title = { Text(stringResource(R.string.update_ready_title)) },
                        text = { Text(stringResource(R.string.update_ready_message)) },
                        confirmButton = {
                            TextButton(onClick = update::completeUpdate) { Text(stringResource(R.string.update_restart)) }
                        },
                        dismissButton = {
                            TextButton(onClick = { dismissed = true }) { Text(stringResource(R.string.update_later)) }
                        },
                    )
                }
            }
        }
    }

    override fun onDestroy() {
        update.release()
        super.onDestroy()
    }
}
