package com.postpole.wheelfile.ui.pro

import android.app.Activity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.postpole.wheelfile.ads.ProPromptPolicy
import com.postpole.wheelfile.analytics.Analytics
import com.postpole.wheelfile.analytics.AnalyticsEvents
import com.postpole.wheelfile.analytics.AnalyticsParams
import com.postpole.wheelfile.billing.BillingMessage
import com.postpole.wheelfile.billing.BillingRepository
import com.postpole.wheelfile.billing.ProductIds
import com.postpole.wheelfile.billing.RestoreResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ProViewModel @Inject constructor(
    private val billing: BillingRepository,
    private val analytics: Analytics,
    private val proPrompts: ProPromptPolicy,
    private val numbersSource: PaywallNumbersSource,
) : ViewModel() {
    private val _numbers = MutableStateFlow(PaywallNumbers())

    /** The user's own counts, read once when the screen opens. Zeros until loaded. */
    val numbers: StateFlow<PaywallNumbers> = _numbers.asStateFlow()
    private var numbersRequested = false

    val isPro: StateFlow<Boolean> = billing.isPro
    val adsHidden: StateFlow<Boolean> = billing.adsHidden

    /** Play's formatted prices (`ProductDetails`); null until loaded. Never a literal from code. */
    val price: StateFlow<String?> = billing.price
    val removeAdsPrice: StateFlow<String?> = billing.removeAdsPrice
    val pending: StateFlow<Boolean> = billing.pending
    val productUnavailable: StateFlow<Boolean> = billing.productUnavailable
    val messages: Flow<BillingMessage> = billing.messages

    private val _restoreResults = Channel<RestoreResult>(Channel.BUFFERED)
    val restoreResults: Flow<RestoreResult> = _restoreResults.receiveAsFlow()

    private var viewLogged = false
    private var trigger: PaywallTrigger? = null

    /** Logs the paywall view once per screen instance. Params are the trigger enum only. */
    fun onViewed(trigger: PaywallTrigger) {
        this.trigger = trigger
        if (viewLogged) return
        viewLogged = true
        // A paywall opened by a hard gate starts the 48 h quiet period for automatic Pro prompts.
        // Any paywall makes this session ineligible for the in-app review request.
        viewModelScope.launch { proPrompts.onPaywallShown() }
        if (trigger.isHardGate) viewModelScope.launch { proPrompts.onHardGateShown() }
        val params = mapOf<String, Any>(AnalyticsParams.TRIGGER to trigger.analyticsValue)
        analytics.logEvent(AnalyticsEvents.PRO_SCREEN_VIEW, params)
        analytics.logEvent(AnalyticsEvents.REMOVE_ADS_PAYWALL_VIEW, params)
    }

    /** Reads the counts once per screen instance, off the main thread. Failures leave the lines hidden. */
    fun loadNumbers() {
        if (numbersRequested) return
        numbersRequested = true
        viewModelScope.launch {
            _numbers.value = runCatching { numbersSource.load() }
                .onFailure { if (it is CancellationException) throw it }
                .getOrDefault(PaywallNumbers())
        }
    }

    fun buyPro(activity: Activity) {
        billing.launchPurchase(activity, ProductIds.PRO, trigger?.analyticsValue)
    }

    fun buyRemoveAds(activity: Activity) {
        billing.launchPurchase(activity, ProductIds.REMOVE_ADS, trigger?.analyticsValue)
    }

    fun restore() {
        viewModelScope.launch { _restoreResults.trySend(billing.restore()) }
    }
}
