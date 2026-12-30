package com.postpole.wheelfile.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import com.postpole.wheelfile.data.db.DistanceUnit
import com.postpole.wheelfile.data.db.VolumeUnit
import com.postpole.wheelfile.domain.entry.RecordForm
import com.postpole.wheelfile.domain.reminder.QuietHours
import com.postpole.wheelfile.domain.reminder.ReminderForm
import com.postpole.wheelfile.domain.reminder.ReminderTime
import com.postpole.wheelfile.domain.reminder.SnoozePolicy
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.Currency
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Prefix of the per-vehicle "starter reminders offered" flags. Not in [DataWiper.KEPT_KEYS], so Delete all data clears them. */
const val STARTER_OFFERED_PREFIX = "starter_reminders_offered_"

fun starterOfferedKey(vehicleId: Long) = booleanPreferencesKey("$STARTER_OFFERED_PREFIX$vehicleId")

/** Volume units a user can set as the default for new vehicles; KG is decided by the powertrain and never stored. */
val SELECTABLE_VOLUME_UNITS: List<VolumeUnit> = listOf(VolumeUnit.L, VolumeUnit.US_GAL, VolumeUnit.UK_GAL)

/** ISO 4217 code of the currency for [locale], or USD if the locale has no country/currency. */
fun defaultCurrencyFor(locale: Locale): String =
    try {
        Currency.getInstance(locale).currencyCode
    } catch (_: IllegalArgumentException) {
        "USD"
    } catch (_: NullPointerException) {
        "USD"
    }

@Singleton
class SettingsRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    val themeMode: Flow<ThemeMode> = dataStore.data.map { prefs ->
        prefs[THEME_MODE]?.let { name -> ThemeMode.entries.firstOrNull { it.name == name } } ?: ThemeMode.SYSTEM
    }

    /** User's choice, or the device-locale currency until they pick one. */
    val defaultCurrency: Flow<String> = dataStore.data.map {
        it[DEFAULT_CURRENCY] ?: defaultCurrencyFor(Locale.getDefault())
    }

    /** Default distance unit for new vehicles; null means Automatic (from region). Unknown stored names map to null. */
    val defaultDistanceUnit: Flow<DistanceUnit?> = dataStore.data.map { prefs ->
        prefs[DEFAULT_DISTANCE]?.let { name -> DistanceUnit.entries.firstOrNull { it.name == name } }
    }

    /** Default fuel volume unit for new vehicles; null means Automatic. Only [SELECTABLE_VOLUME_UNITS] are accepted. */
    val defaultVolumeUnit: Flow<VolumeUnit?> = dataStore.data.map { prefs ->
        prefs[DEFAULT_VOLUME]?.let { name -> SELECTABLE_VOLUME_UNITS.firstOrNull { it.name == name } }
    }

    /** Default alert lead time (days) for new reminders; an invalid stored value falls back to 14. */
    val defaultReminderLeadDays: Flow<Int> = dataStore.data.map { prefs ->
        prefs[DEFAULT_LEAD_DAYS]?.takeIf { it in ReminderForm.LEAD_DAY_CHOICES } ?: RecordForm.DEFAULT_LEAD_DAYS
    }

    /** How long the Snooze notification action hides a reminder (1, 3 or 7 days). An invalid stored value falls back to 1. */
    val reminderSnoozeDays: Flow<Int> = dataStore.data.map { prefs ->
        prefs[SNOOZE_DAYS]?.takeIf { it in SnoozePolicy.CHOICES } ?: SnoozePolicy.DEFAULT_DAYS
    }

    /** Values outside [SnoozePolicy.CHOICES] are ignored. */
    suspend fun setReminderSnoozeDays(days: Int) {
        if (days !in SnoozePolicy.CHOICES) return
        dataStore.edit { it[SNOOZE_DAYS] = days }
    }

    /** Local time the daily reminder check runs, in minutes after midnight. Invalid or corrupt values fall back to 09:00. */
    val reminderTimeMinutes: Flow<Int> = dataStore.data.map {
        // A value of the wrong type (corrupt store) throws on read; treat it like any other invalid value.
        ReminderTime.sanitize(runCatching { it[REMINDER_TIME_MINUTES] }.getOrNull())
    }

    /** Values outside 06:00 to 22:00 in 30-minute steps are ignored. Returns true when the value was stored. */
    suspend fun setReminderTimeMinutes(minutes: Int): Boolean {
        if (!ReminderTime.isValid(minutes)) return false
        dataStore.edit { it[REMINDER_TIME_MINUTES] = minutes }
        return true
    }

    suspend fun setDefaultDistanceUnit(unit: DistanceUnit?) {
        dataStore.edit { if (unit == null) it.remove(DEFAULT_DISTANCE) else it[DEFAULT_DISTANCE] = unit.name }
    }

    /** Null removes the setting. KG is decided by the powertrain, so it is never stored (the call is ignored). */
    suspend fun setDefaultVolumeUnit(unit: VolumeUnit?) {
        if (unit != null && unit !in SELECTABLE_VOLUME_UNITS) return
        dataStore.edit { if (unit == null) it.remove(DEFAULT_VOLUME) else it[DEFAULT_VOLUME] = unit.name }
    }

    /** Values outside [ReminderForm.LEAD_DAY_CHOICES] are ignored. */
    suspend fun setDefaultReminderLeadDays(days: Int) {
        if (days !in ReminderForm.LEAD_DAY_CHOICES) return
        dataStore.edit { it[DEFAULT_LEAD_DAYS] = days }
    }

    /** True once the first-run welcome and first vehicle flow has been completed. */
    val onboardingDone: Flow<Boolean> = dataStore.data.map { it[ONBOARDING_DONE] ?: false }

    suspend fun setOnboardingDone() {
        dataStore.edit { it[ONBOARDING_DONE] = true }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[THEME_MODE] = mode.name }
    }

    suspend fun setDefaultCurrency(code: String) {
        dataStore.edit { it[DEFAULT_CURRENCY] = code }
    }

    /** Quiet hours for reminder notifications (default 21:00 to 08:00 local). */
    val quietHours: Flow<QuietHours> = dataStore.data.map {
        val d = QuietHours()
        QuietHours(
            enabled = it[QUIET_ENABLED] ?: d.enabled,
            startHour = it[QUIET_START] ?: d.startHour,
            endHour = it[QUIET_END] ?: d.endHour,
        )
    }

    suspend fun setQuietHours(quiet: QuietHours) {
        dataStore.edit {
            it[QUIET_ENABLED] = quiet.enabled
            it[QUIET_START] = quiet.startHour.coerceIn(0, 23)
            it[QUIET_END] = quiet.endHour.coerceIn(0, 23)
        }
    }

    /** True once the in-context notification rationale has been shown (asked once, when the first reminder is saved). */
    val notificationPrompted: Flow<Boolean> = dataStore.data.map { it[NOTIFICATION_PROMPTED] ?: false }

    suspend fun setNotificationPrompted() {
        dataStore.edit { it[NOTIFICATION_PROMPTED] = true }
    }

    /** Epoch millis of the last completed `.wheelfile` backup export; null if none was ever made. */
    val lastBackupAt: Flow<Long?> = dataStore.data.map { it[LAST_BACKUP_AT] }

    suspend fun setLastBackupAt(millis: Long) {
        dataStore.edit { it[LAST_BACKUP_AT] = millis }
    }

    /** Epoch millis when the Garage backup card was last dismissed; null if never. */
    val backupNudgeDismissedAt: Flow<Long?> = dataStore.data.map { it[BACKUP_NUDGE_DISMISSED_AT] }

    suspend fun setBackupNudgeDismissedAt(millis: Long) {
        dataStore.edit { it[BACKUP_NUDGE_DISMISSED_AT] = millis }
    }

    /** True once the starter reminders offer was answered (added or dismissed) for [vehicleId]. */
    fun starterRemindersOffered(vehicleId: Long): Flow<Boolean> =
        dataStore.data.map { it[starterOfferedKey(vehicleId)] ?: false }

    suspend fun setStarterRemindersOffered(vehicleId: Long) {
        dataStore.edit { it[starterOfferedKey(vehicleId)] = true }
    }

    /** Atomically marks the offer answered. Returns false when it already was, so a double tap acts once. */
    suspend fun claimStarterRemindersOffer(vehicleId: Long): Boolean {
        var claimed = false
        dataStore.edit {
            val key = starterOfferedKey(vehicleId)
            if (it[key] != true) {
                it[key] = true
                claimed = true
            }
        }
        return claimed
    }

    private companion object {
        val LAST_BACKUP_AT = longPreferencesKey("last_backup_at")
        val BACKUP_NUDGE_DISMISSED_AT = longPreferencesKey("backup_nudge_dismissed_at")
        val DEFAULT_DISTANCE = stringPreferencesKey("default_distance_unit")
        val DEFAULT_VOLUME = stringPreferencesKey("default_volume_unit")
        val DEFAULT_LEAD_DAYS = intPreferencesKey("default_reminder_lead_days")
        val SNOOZE_DAYS = intPreferencesKey("reminder_snooze_days")
        val REMINDER_TIME_MINUTES = intPreferencesKey("reminder_time_minutes")
        val QUIET_ENABLED = booleanPreferencesKey("quiet_enabled")
        val QUIET_START = intPreferencesKey("quiet_start_hour")
        val QUIET_END = intPreferencesKey("quiet_end_hour")
        val NOTIFICATION_PROMPTED = booleanPreferencesKey("notification_prompted")
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DEFAULT_CURRENCY = stringPreferencesKey("default_currency")
    }
}
