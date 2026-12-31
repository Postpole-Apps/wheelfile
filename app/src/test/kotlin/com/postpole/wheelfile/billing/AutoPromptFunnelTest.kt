package com.postpole.wheelfile.billing

import android.app.Activity
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.postpole.wheelfile.ads.InMemoryProPromptStateStore
import com.postpole.wheelfile.ads.ProPromptCoordinator
import com.postpole.wheelfile.ads.ProPromptPolicy
import com.postpole.wheelfile.ads.ProPromptSurface
import com.postpole.wheelfile.ads.ProPromptTrigger
import com.postpole.wheelfile.analytics.Analytics
import com.postpole.wheelfile.analytics.logProPromptCtaTap
import com.postpole.wheelfile.ui.pro.PaywallNumbers
import com.postpole.wheelfile.ui.pro.PaywallTrigger
import com.postpole.wheelfile.ui.pro.ProViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * #23: a CTA from each automatic trigger logs `pro_prompt_cta_tap`, then `pro_screen_view`, `purchase_started` and
 * `purchase` with the matching `auto_<trigger>` value, so auto-prompt revenue is separable in GA4.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class AutoPromptFunnelTest {
    @get:Rule val tmp = TemporaryFolder()

    private class Recorder : Analytics {
        val events = mutableListOf<Pair<String, Map<String, Any>>>()
        override fun logEvent(name: String, params: Map<String, Any>) {
            events += name to params
        }
        override fun setUserProperty(name: String, value: String?) = Unit
        override fun logScreenView(screenName: String) = Unit
        override fun recordNonFatal(throwable: Throwable) = Unit
    }

    private class Gateway : BillingGateway {
        val updatesFlow = MutableSharedFlow<PurchaseUpdate>(extraBufferCapacity = 16)
        override val updates: Flow<PurchaseUpdate> = updatesFlow
        override val disconnects: Flow<Unit> = MutableSharedFlow()
        override suspend fun connect() = true
        override suspend fun queryProduct(productId: String): ProductResult = ProductResult.Loaded("$4.99")
        override suspend fun queryPurchases(): List<OwnedPurchase>? = emptyList()
        override fun launchPurchase(activity: Activity, productId: String) = true
        override suspend fun acknowledge(token: String) = true
    }

    @Test fun everyAutoTriggerCarriesItsAutoEnumThroughTheFunnel() = runTest {
        ProPromptTrigger.entries.forEach { prompt ->
            val recorder = Recorder()
            val gateway = Gateway()
            val scope = CoroutineScope(StandardTestDispatcher(testScheduler))
            val store = PreferenceDataStoreFactory.create(scope = scope) { File(tmp.newFolder(), "t.preferences_pb") }
            val billing = BillingRepository(
                gateway, store, scope, maxConnectAttempts = 1, initialBackoffMs = 1, log = {}, analytics = recorder,
            )
            val viewModel = ProViewModel(billing, recorder, ProPromptPolicy({ 0L }, InMemoryProPromptStateStore()), { PaywallNumbers() })
            billing.start()
            advanceUntilIdle()

            val paywall = ProPromptCoordinator.paywallTrigger(prompt)
            assertEquals("auto_${prompt.id}", paywall.analyticsValue)
            recorder.logProPromptCtaTap(prompt, ProPromptSurface.CARD)
            viewModel.onViewed(paywall)
            val activity = Robolectric.buildActivity(Activity::class.java).get()
            viewModel.buyPro(activity)
            gateway.updatesFlow.emit(PurchaseUpdate.Purchases(listOf(OwnedPurchase("tok", PurchaseStatus.PURCHASED, true))))
            advanceUntilIdle()

            val funnel = recorder.events.filter { it.first != "remove_ads_paywall_view" }
            assertEquals(
                listOf("pro_prompt_cta_tap", "pro_screen_view", "purchase_started", "purchase"),
                funnel.map { it.first },
            )
            funnel.drop(1).forEach { (name, params) ->
                assertEquals(name, "auto_${prompt.id}", params["trigger"])
            }
            assertEquals(prompt.id, funnel.first().second["trigger"])
        }
    }

    @Test fun hardGateAndSettingsTriggersAreUnchanged() {
        assertEquals(
            listOf("vehicle_limit", "pdf_report", "all_time_charts", "attachment_limit", "settings", "garage"),
            PaywallTrigger.entries.take(6).map { it.analyticsValue },
        )
        assertEquals(false, PaywallTrigger.AUTO_SERVICE_LOGGED.isHardGate)
    }
}
