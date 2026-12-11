package com.postpole.wheelfile.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.postpole.wheelfile.analytics.Analytics
import com.postpole.wheelfile.analytics.AnalyticsEvents
import com.postpole.wheelfile.analytics.AnalyticsParams
import com.postpole.wheelfile.billing.BillingRepository
import com.postpole.wheelfile.data.CustomCategoryRepository
import com.postpole.wheelfile.data.db.CustomCategory
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface CustomCategoryEvent {
    /** Creating, renaming or deleting needs Pro: the UI opens the Pro screen (custom_categories) and leaves this one. */
    data object ProRequired : CustomCategoryEvent
}

/**
 * Settings > Custom categories (Pro). The screen hides what a free user cannot use, but this class is the source of
 * truth: every write re-checks [isPro], so a stale screen after a refund cannot write.
 */
@HiltViewModel
class CustomCategoriesViewModel internal constructor(
    private val repository: CustomCategoryRepository,
    private val analytics: Analytics,
    private val isPro: () -> Boolean,
) : ViewModel() {

    @Inject
    constructor(
        repository: CustomCategoryRepository,
        analytics: Analytics,
        billing: BillingRepository,
    ) : this(repository, analytics, { billing.isPro.value })

    val categories: StateFlow<List<CustomCategory>> =
        repository.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _events = Channel<CustomCategoryEvent>(Channel.BUFFERED)
    val events: Flow<CustomCategoryEvent> = _events.receiveAsFlow()

    init {
        // A free user who reaches this route (a stale back stack after a refund) is sent to the Pro screen.
        if (!isPro()) _events.trySend(CustomCategoryEvent.ProRequired)
    }

    private fun proOrNotify(): Boolean {
        if (isPro()) return true
        _events.trySend(CustomCategoryEvent.ProRequired)
        return false
    }

    fun add(name: String) {
        if (!proOrNotify()) return
        viewModelScope.launch {
            repository.add(name) ?: return@launch // the silent ceiling: a no-op, no message
            // Only a count is logged, never the name.
            analytics.logEvent(AnalyticsEvents.CUSTOM_CATEGORY_CREATED, mapOf(AnalyticsParams.ITEM_COUNT to repository.count()))
        }
    }

    fun rename(id: Long, name: String) {
        if (!proOrNotify()) return
        viewModelScope.launch { repository.rename(id, name) }
    }

    fun delete(id: Long) {
        if (!proOrNotify()) return
        viewModelScope.launch { repository.delete(id) }
    }
}
