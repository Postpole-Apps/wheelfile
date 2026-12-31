package com.postpole.wheelfile.ui.pro

import android.app.Activity
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.postpole.wheelfile.ads.InMemoryProPromptStateStore
import com.postpole.wheelfile.ads.ProPromptPolicy
import com.postpole.wheelfile.analytics.Analytics
import com.postpole.wheelfile.billing.BillingGateway
import com.postpole.wheelfile.billing.BillingRepository
import com.postpole.wheelfile.billing.OwnedPurchase
import com.postpole.wheelfile.billing.ProductResult
import com.postpole.wheelfile.billing.PurchaseUpdate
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
import org.robolectric.RobolectricTestRunner
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ProViewModelNumbersTest {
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
        override val updates: Flow<PurchaseUpdate> = MutableSharedFlow()
        override val disconnects: Flow<Unit> = MutableSharedFlow()
        override suspend fun connect() = true
        override suspend fun queryProduct(productId: String): ProductResult = ProductResult.Loaded("Play price")
        override suspend fun queryPurchases(): List<OwnedPurchase>? = emptyList()
        override fun launchPurchase(activity: Activity, productId: String) = true
        override suspend fun acknowledge(token: String) = true
    }

    @Test fun countsLoadOnce_andAreNotPassedToAnalytics() = runTest {
        val recorder = Recorder()
        val scope = CoroutineScope(StandardTestDispatcher(testScheduler))
        val store = PreferenceDataStoreFactory.create(scope = scope) { File(tmp.newFolder(), "t.preferences_pb") }
        val billing = BillingRepository(
            Gateway(), store, scope, maxConnectAttempts = 1, initialBackoffMs = 1, log = {}, analytics = recorder,
        )
        var loads = 0
        val source = PaywallNumbersSource { loads++; PaywallNumbers.build(87, 3, 5) }
        val vm = ProViewModel(billing, recorder, ProPromptPolicy({ 0L }, InMemoryProPromptStateStore()), source)
        assertEquals(PaywallNumbers(), vm.numbers.value)

        vm.loadNumbers()
        vm.loadNumbers()
        advanceUntilIdle()
        vm.loadNumbers()
        advanceUntilIdle()

        assertEquals(1, loads)
        assertEquals(PaywallNumbers(87, 3, 5), vm.numbers.value)

        vm.onViewed(PaywallTrigger.SETTINGS)
        advanceUntilIdle()
        assertEquals(true, recorder.events.isNotEmpty())
        recorder.events.forEach { (name, params) ->
            assertEquals("$name carries a count: $params", emptyList<Any>(), params.values.filter { it is Number })
        }
    }

    @Test fun loadFailure_leavesLinesHidden() = runTest {
        val recorder = Recorder()
        val scope = CoroutineScope(StandardTestDispatcher(testScheduler))
        val store = PreferenceDataStoreFactory.create(scope = scope) { File(tmp.newFolder(), "t.preferences_pb") }
        val billing = BillingRepository(
            Gateway(), store, scope, maxConnectAttempts = 1, initialBackoffMs = 1, log = {}, analytics = recorder,
        )
        val vm = ProViewModel(
            billing, recorder, ProPromptPolicy({ 0L }, InMemoryProPromptStateStore()),
            { error("db unavailable") },
        )
        vm.loadNumbers()
        advanceUntilIdle()
        assertEquals(PaywallNumbers(), vm.numbers.value)
    }
}
