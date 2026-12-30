package com.postpole.wheelfile.ui.settings

import android.app.Activity
import android.content.Context
import com.postpole.wheelfile.analytics.Analytics
import com.postpole.wheelfile.analytics.AnalyticsEvents
import com.postpole.wheelfile.analytics.AnalyticsParams
import com.postpole.wheelfile.domain.reminder.ReminderTime
import com.postpole.wheelfile.reminders.ReminderScheduler
import dagger.hilt.android.qualifiers.ApplicationContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.postpole.wheelfile.ads.ConsentEvent
import com.postpole.wheelfile.ads.ConsentManager
import com.postpole.wheelfile.billing.BillingRepository
import com.postpole.wheelfile.billing.RestoreResult
import com.postpole.wheelfile.data.SettingsRepository
import com.postpole.wheelfile.data.ThemeMode
import com.postpole.wheelfile.data.db.DistanceUnit
import com.postpole.wheelfile.data.db.VolumeUnit
import com.postpole.wheelfile.domain.entry.RecordForm
import com.postpole.wheelfile.domain.reminder.QuietHours
import com.postpole.wheelfile.domain.reminder.SnoozePolicy
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** One-shot results shown as a snackbar. */
sealed interface SettingsEvent {
    data object Restored : SettingsEvent
    data object NothingToRestore : SettingsEvent
    data object RestoreFailed : SettingsEvent
    data object PrivacyOptionsUnavailable : SettingsEvent
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val billing: BillingRepository,
    private val settings: SettingsRepository,
    private val consent: ConsentManager,
    private val analytics: Analytics,
    @ApplicationContext private val appContext: Context,
) : ViewModel() {
    val isPro: StateFlow<Boolean> = billing.isPro
    val adsHidden: StateFlow<Boolean> = billing.adsHidden

    /** Show the "Privacy options" row only when UMP says it is required (EEA/UK, US states). */
    val privacyOptionsRequired: StateFlow<Boolean> = consent.privacyOptionsRequired

    val themeMode: StateFlow<ThemeMode> = settings.themeMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ThemeMode.SYSTEM)
    val defaultCurrency: StateFlow<String?> = settings.defaultCurrency
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val defaultDistanceUnit: StateFlow<DistanceUnit?> = settings.defaultDistanceUnit
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val defaultVolumeUnit: StateFlow<VolumeUnit?> = settings.defaultVolumeUnit
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val defaultReminderLeadDays: StateFlow<Int> = settings.defaultReminderLeadDays
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RecordForm.DEFAULT_LEAD_DAYS)

    val reminderSnoozeDays: StateFlow<Int> = settings.reminderSnoozeDays
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SnoozePolicy.DEFAULT_DAYS)

    fun setReminderSnoozeDays(days: Int) {
        viewModelScope.launch { settings.setReminderSnoozeDays(days) }
    }

    val reminderTimeMinutes: StateFlow<Int> = settings.reminderTimeMinutes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReminderTime.DEFAULT_MINUTES)

    /**
     * Saves the notification time and re-enqueues the one daily job so its next run is the next occurrence of it.
     * Only the bucket goes to analytics, never the exact time.
     */
    fun setReminderTime(minutes: Int) {
        val snapped = ReminderTime.snap(minutes)
        viewModelScope.launch {
            if (snapped == reminderTimeMinutes.value) return@launch
            if (!settings.setReminderTimeMinutes(snapped)) return@launch
            ReminderScheduler(appContext).scheduleDaily(snapped, replace = true)
            analytics.logEvent(
                AnalyticsEvents.REMINDER_TIME_CHANGED,
                mapOf(AnalyticsParams.BUCKET to ReminderTime.bucket(snapped)),
            )
        }
    }

    fun setDefaultDistanceUnit(unit: DistanceUnit?) {
        viewModelScope.launch { settings.setDefaultDistanceUnit(unit) }
    }

    fun setDefaultVolumeUnit(unit: VolumeUnit?) {
        viewModelScope.launch { settings.setDefaultVolumeUnit(unit) }
    }

    fun setDefaultReminderLeadDays(days: Int) {
        viewModelScope.launch { settings.setDefaultReminderLeadDays(days) }
    }

    val quietHours: StateFlow<QuietHours> = settings.quietHours
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), QuietHours())

    fun setQuietHours(quiet: QuietHours) {
        viewModelScope.launch { settings.setQuietHours(quiet) }
    }

    private val _restoring =MutableStateFlow(false)

    /** True while "Restore purchases" is running (the screen shows progress). */
    val restoring: StateFlow<Boolean> = _restoring.asStateFlow()

    private val _events = Channel<SettingsEvent>(Channel.BUFFERED)
    val events: Flow<SettingsEvent> = _events.receiveAsFlow()

    init {
        consent.refresh()
        viewModelScope.launch {
            consent.events.collect {
                when (it) {
                    ConsentEvent.PRIVACY_OPTIONS_UNAVAILABLE -> _events.trySend(SettingsEvent.PrivacyOptionsUnavailable)
                }
            }
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settings.setThemeMode(mode) }
    }

    fun setDefaultCurrency(code: String) {
        viewModelScope.launch { settings.setDefaultCurrency(code) }
    }

    /** Opens the UMP privacy options form on [activity]; no-op feedback-wise if there is no Activity to host it. */
    fun openPrivacyOptions(activity: Activity?) {
        if (activity == null) {
            _events.trySend(SettingsEvent.PrivacyOptionsUnavailable)
            return
        }
        consent.showPrivacyOptions(activity)
    }

    fun onShareTapped() {
        analytics.logEvent(AnalyticsEvents.APP_SHARE_TAPPED)
    }

    fun restore() {
        if (_restoring.value) return
        _restoring.value = true
        viewModelScope.launch {
            try {
                _events.trySend(
                    when (billing.restore()) {
                        RestoreResult.RESTORED -> SettingsEvent.Restored
                        RestoreResult.NOTHING_FOUND -> SettingsEvent.NothingToRestore
                        RestoreResult.FAILED -> SettingsEvent.RestoreFailed
                    },
                )
            } finally {
                _restoring.value = false
            }
        }
    }
}
