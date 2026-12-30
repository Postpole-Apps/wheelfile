package com.postpole.wheelfile.ui.reminder

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.postpole.wheelfile.analytics.Analytics
import com.postpole.wheelfile.analytics.AnalyticsEvents
import com.postpole.wheelfile.analytics.AnalyticsParams
import com.postpole.wheelfile.data.ReminderRepository
import com.postpole.wheelfile.data.SettingsRepository
import com.postpole.wheelfile.data.db.Vehicle
import com.postpole.wheelfile.data.db.VehicleDao
import com.postpole.wheelfile.domain.reminder.StarterItem
import com.postpole.wheelfile.domain.reminder.StarterReminders
import com.postpole.wheelfile.domain.reminder.StarterSuggestion
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What the "Add suggested reminders" sheet shows. [hasOdometer] decides whether the oil change gets a distance interval. */
data class StarterOffer(val vehicle: Vehicle, val suggestions: List<StarterSuggestion>, val hasOdometer: Boolean)

/**
 * The starter reminders offer (after onboarding and from the empty Reminders screen). Each checked item is saved as an
 * ordinary reminder through [ReminderRepository.save]. The per-vehicle DataStore flag is claimed atomically before any
 * insert, so the offer acts once per vehicle even on a double tap.
 */
@HiltViewModel
class StarterRemindersViewModel internal constructor(
    private val repo: ReminderRepository,
    private val vehicles: VehicleDao,
    private val settings: SettingsRepository,
    private val analytics: Analytics,
    private val clock: () -> Long,
) : ViewModel() {

    @Inject
    constructor(repo: ReminderRepository, vehicles: VehicleDao, settings: SettingsRepository, analytics: Analytics) :
        this(repo, vehicles, settings, analytics, System::currentTimeMillis)

    private val _offer = MutableStateFlow<StarterOffer?>(null)
    val offer: StateFlow<StarterOffer?> = _offer

    /** True while [vehicleId] is an active vehicle that has not answered the offer yet. */
    fun canOffer(vehicleId: Long): Flow<Boolean> =
        combine(vehicles.observe(vehicleId), settings.starterRemindersOffered(vehicleId)) { v, offered ->
            v != null && !v.archived && !offered
        }

    /** Opens the sheet for [vehicleId] unless it is archived, gone, or was already offered. */
    fun show(vehicleId: Long): Job =
        viewModelScope.launch {
            val vehicle = vehicles.get(vehicleId)?.takeIf { !it.archived } ?: return@launch
            if (settings.starterRemindersOffered(vehicleId).first()) return@launch
            val usage = repo.usage(vehicleId, clock())
            _offer.value = StarterOffer(vehicle, StarterReminders.suggestions(vehicle), usage.currentOdometer != null)
        }

    /** Saves the [selected] items. [title] resolves the localised title of an item. Ignored when no offer is open. */
    fun add(selected: Set<StarterItem>, title: (StarterItem) -> String) {
        val offer = _offer.getAndUpdate { null } ?: return // a second tap finds no offer
        if (selected.isEmpty()) return finish(offer)
        viewModelScope.launch {
            if (!settings.claimStarterRemindersOffer(offer.vehicle.id)) return@launch
            val now = clock()
            val odometer = repo.usage(offer.vehicle.id, now).currentOdometer
            val reminders = StarterReminders.build(offer.vehicle, selected, odometer, now, title)
            reminders.forEach { repo.save(it) }
            log(reminders.size, ACTION_ADDED)
        }
    }

    /** "Not now", or the sheet was swiped away. */
    fun dismiss() {
        val offer = _offer.getAndUpdate { null } ?: return
        finish(offer)
    }

    private fun finish(offer: StarterOffer) {
        viewModelScope.launch {
            if (settings.claimStarterRemindersOffer(offer.vehicle.id)) log(0, ACTION_DISMISSED)
        }
    }

    private fun log(count: Int, action: String) {
        analytics.logEvent(AnalyticsEvents.STARTER_REMINDERS, mapOf(AnalyticsParams.COUNT to count, AnalyticsParams.ACTION to action))
    }

    private companion object {
        const val ACTION_ADDED = "added"
        const val ACTION_DISMISSED = "dismissed"
    }
}
