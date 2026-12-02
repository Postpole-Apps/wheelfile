package com.postpole.wheelfile.review

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.postpole.wheelfile.ads.InMemoryProPromptStateStore
import com.postpole.wheelfile.ads.ProPromptPolicy
import com.postpole.wheelfile.ads.ProPromptSurface
import com.postpole.wheelfile.ads.ProPromptTrigger
import com.postpole.wheelfile.ads.SaveKind
import com.postpole.wheelfile.analytics.Analytics
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** The review request rules, run against the real [ProPromptPolicy] session state. */
class ReviewPromptCoordinatorTest {
    @get:Rule val tmp = TemporaryFolder()

    private val day = 24L * 60 * 60 * 1_000
    private val install = 1_700_000_000_000L
    private var now = install + 10 * day
    private val events = mutableListOf<Pair<String, Map<String, Any>>>()
    private val analytics = object : Analytics {
        override fun logEvent(name: String, params: Map<String, Any>) {
            events += name to params
        }
        override fun setUserProperty(name: String, value: String?) = Unit
        override fun logScreenView(screenName: String) = Unit
        override fun recordNonFatal(throwable: Throwable) = throw throwable
    }
    private val policy = ProPromptPolicy({ now }, InMemoryProPromptStateStore())
    private val reviews = ReviewPromptCoordinator(
        PreferenceDataStoreFactory.create { File(tmp.root, "r.preferences_pb") },
        { policy.current },
        analytics,
        { now },
    )

    /** Starts session [n] (cold start, then n-1 returns after 30+ minutes away). */
    private fun session(n: Int) = runBlocking {
        policy.startSession(install)
        repeat(n - 1) {
            policy.onBackgrounded()
            now += ProPromptPolicy.SESSION_GAP_MS
            policy.onForegrounded()
        }
    }

    private fun nextSession() = runBlocking {
        policy.onBackgrounded()
        now += ProPromptPolicy.SESSION_GAP_MS
        policy.onForegrounded()
    }

    private fun savedFirstService() = runBlocking { reviews.onServiceSaved() }
    private fun restPoint() = runBlocking { reviews.onRestPoint() }

    @Test fun requests_afterFirstServiceInALaterSession() {
        session(2)
        savedFirstService()
        assertTrue(restPoint())
        assertEquals(
            listOf("review_prompt_requested" to mapOf<String, Any>("trigger" to "first_service")),
            events,
        )
    }

    @Test fun neverWithoutAServiceSaved() {
        session(2)
        assertFalse(restPoint())
        assertTrue(events.isEmpty())
    }

    @Test fun asksOnlyOnce_forTheFirstService() {
        session(2)
        savedFirstService()
        assertTrue(restPoint())
        assertFalse(restPoint())
        nextSession()
        now += 200 * day
        savedFirstService() // a second service is not the first one
        assertFalse(restPoint())
        assertEquals(1, events.size)
    }

    @Test fun firstSession_isBlocked_thenWaitsForTheNextSession() {
        session(1)
        savedFirstService()
        assertFalse(restPoint())
        nextSession()
        assertTrue(restPoint())
    }

    @Test fun pumpSession_blocksUntilALaterSession() {
        session(2)
        savedFirstService()
        policy.onSaved(SaveKind.FILL_UP)
        assertFalse(restPoint())
        nextSession()
        assertTrue(restPoint())
    }

    @Test fun chargeSave_isAlsoAPumpSession() {
        session(2)
        savedFirstService()
        policy.onSaved(SaveKind.EV_CHARGE)
        assertFalse(restPoint())
    }

    @Test fun serviceOrExpenseSave_isNotAPumpSession() {
        session(2)
        savedFirstService()
        policy.onSaved(SaveKind.SERVICE)
        policy.onSaved(SaveKind.EXPENSE)
        assertTrue(restPoint())
    }

    @Test fun paywallInSession_blocksUntilALaterSession() {
        session(2)
        savedFirstService()
        runBlocking { policy.onPaywallShown() }
        assertFalse(restPoint())
        nextSession()
        assertTrue(restPoint())
    }

    @Test fun proPromptInSession_blocksUntilALaterSession() {
        session(2)
        savedFirstService()
        runBlocking {
            policy.qualify(ProPromptTrigger.SERVICE_LOGGED, ProPromptSurface.SHEET)
            policy.onShown(ProPromptTrigger.SERVICE_LOGGED, ProPromptSurface.SHEET)
        }
        assertFalse(restPoint())
        nextSession()
        assertTrue(restPoint())
    }

    @Test fun interstitialInSession_blocksUntilALaterSession() {
        session(2)
        savedFirstService()
        policy.onInterstitialShown()
        assertFalse(restPoint())
        nextSession()
        assertTrue(restPoint())
    }

    @Test fun capOfOnceEvery90Days() {
        val state = policy.current
        val pending = ReviewPromptCoordinator.decide(true, now, now, state.copy(sessionCount = 5))
        assertEquals(ReviewDecision.TOO_SOON, pending)
        val last = now
        val d89 = ReviewPromptCoordinator.decide(true, last, last + 90 * day - 1, state.copy(sessionCount = 5))
        assertEquals(ReviewDecision.TOO_SOON, d89)
        val d90 = ReviewPromptCoordinator.decide(true, last, last + 90 * day, state.copy(sessionCount = 5))
        assertEquals(ReviewDecision.REQUEST, d90)
    }

    @Test fun recentRequest_blocksAndKeepsTheRequestPending() {
        session(2)
        val store = PreferenceDataStoreFactory.create { File(tmp.root, "capped.preferences_pb") }
        runBlocking {
            store.updateData { prefs ->
                prefs.toMutablePreferences().apply { this[ReviewPolicy.LAST_PROMPT] = now - 30 * day }
            }
        }
        val capped = ReviewPromptCoordinator(store, { policy.current }, analytics, { now })
        runBlocking { capped.onServiceSaved() }
        assertFalse(runBlocking { capped.onRestPoint() })
        now += 60 * day // 90 days since the last request
        assertTrue(runBlocking { capped.onRestPoint() })
    }

    @Test fun firstSessionState_isBlockedEvenBeforeAnySessionStarted() {
        // sessionCount 0: the app never started a session yet, so nothing may be asked.
        assertEquals(
            ReviewDecision.FIRST_SESSION,
            ReviewPromptCoordinator.decide(true, null, now, policy.current),
        )
    }
}
