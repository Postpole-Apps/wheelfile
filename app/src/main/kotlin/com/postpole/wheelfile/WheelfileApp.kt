package com.postpole.wheelfile

import android.app.Application
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.Configuration
import com.postpole.wheelfile.ads.AdsConfigSource
import com.postpole.wheelfile.ads.AdsPolicy
import com.postpole.wheelfile.ads.ProPromptPolicy
import com.postpole.wheelfile.analytics.Analytics
import com.postpole.wheelfile.analytics.AnalyticsEvents
import com.postpole.wheelfile.analytics.CrashKeys
import com.postpole.wheelfile.analytics.CrashReporter
import com.postpole.wheelfile.analytics.setSessionKeys
import com.postpole.wheelfile.data.db.EnergyLogDao
import com.postpole.wheelfile.data.db.ExpenseDao
import com.postpole.wheelfile.data.db.ServiceRecordDao
import com.postpole.wheelfile.data.db.VehicleDao
import com.postpole.wheelfile.billing.BillingRepository
import com.postpole.wheelfile.data.SettingsRepository
import com.postpole.wheelfile.domain.reminder.ReminderTime
import com.postpole.wheelfile.reminders.AndroidReminderNotifier
import com.postpole.wheelfile.reminders.ReminderScheduler
import com.postpole.wheelfile.shortcut.ShortcutPublisher
import com.postpole.wheelfile.widget.WidgetRefresher
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class WheelfileApp : Application(), Configuration.Provider {
    /** Default WorkManager setup, declared so it also initialises on demand where the startup initializer doesn't run. */
    override val workManagerConfiguration: Configuration = Configuration.Builder().build()

    @Inject lateinit var billing: BillingRepository
    @Inject lateinit var analytics: Analytics
    @Inject lateinit var dataStore: DataStore<Preferences>
    @Inject lateinit var adsConfig: AdsConfigSource
    @Inject lateinit var notifier: AndroidReminderNotifier
    @Inject lateinit var crash: CrashReporter
    @Inject lateinit var vehicleDao: VehicleDao
    @Inject lateinit var energyLogDao: EnergyLogDao
    @Inject lateinit var serviceDao: ServiceRecordDao
    @Inject lateinit var expenseDao: ExpenseDao
    @Inject lateinit var shortcuts: ShortcutPublisher
    @Inject lateinit var widgets: WidgetRefresher
    @Inject lateinit var settingsRepository: SettingsRepository

    // Created at launch so "first session" is decided once per process.
    @Inject lateinit var adsPolicy: AdsPolicy
    @Inject lateinit var proPrompts: ProPromptPolicy

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        startProPromptSession()
        billing.start()
        adsConfig.start()
        logLaunch()
        setCrashSessionKeys()
        notifier.ensureChannel()
        appScope.launch { shortcuts.keepInSync() }
        appScope.launch { widgets.keepInSync() }
        scheduleDailyReminders()
        ProcessLifecycleOwner.get().lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onStart(owner: LifecycleOwner) {
                    billing.onForeground()
                    appScope.launch { proPrompts.onForegrounded() }
                }

                override fun onStop(owner: LifecycleOwner) = proPrompts.onBackgrounded()
            },
        )
    }

    /** Keeps the one daily job, at the user's notification time. An existing job is left alone. */
    private fun scheduleDailyReminders() {
        appScope.launch {
            val minutes = try {
                settingsRepository.reminderTimeMinutes.first()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                ReminderTime.DEFAULT_MINUTES
            }
            ReminderScheduler(this@WheelfileApp).scheduleDaily(minutes)
        }
    }

    /** Cold start begins a Pro-prompt session (spec §5.4a); a return after ≥ 30 min in the background begins another. */
    private fun startProPromptSession() {
        val installTime = runCatching { packageManager.getPackageInfo(packageName, 0).firstInstallTime }
            .getOrDefault(System.currentTimeMillis())
        appScope.launch { proPrompts.startSession(installTime) }
    }

    /** Once per session: entitlement, vehicle count, entry bucket and language. Never anything the user typed. */
    private fun setCrashSessionKeys() {
        // The cached entitlement loads asynchronously, so the key follows it (it only changes on a purchase).
        appScope.launch {
            billing.entitlements.collect {
                crash.setKey(CrashKeys.ENTITLEMENT, CrashKeys.entitlement(it.ownsPro, it.ownsRemoveAds))
            }
        }
        appScope.launch {
            try {
                val owned = billing.entitlements.value
                crash.setSessionKeys(
                    ownsPro = owned.ownsPro,
                    ownsRemoveAds = owned.ownsRemoveAds,
                    vehicleCount = vehicleDao.activeCount(),
                    entryCount = energyLogDao.countAll() + serviceDao.countAll() + expenseDao.countAll(),
                    languageTag = resources.configuration.locales[0].language,
                )
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                // Keys are best effort; a failed read must never affect launch.
            }
        }
    }

    private fun logLaunch() {
        analytics.logEvent(AnalyticsEvents.APP_OPEN)
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            var first = false
            dataStore.edit {
                if (it[LAUNCHED_BEFORE] != true) {
                    first = true
                    it[LAUNCHED_BEFORE] = true
                }
            }
            if (first) analytics.logEvent(AnalyticsEvents.FIRST_LAUNCH)
        }
    }

    internal companion object {
        val LAUNCHED_BEFORE = booleanPreferencesKey("launched_before")
    }
}
