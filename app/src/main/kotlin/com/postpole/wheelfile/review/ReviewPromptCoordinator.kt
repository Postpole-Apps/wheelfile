package com.postpole.wheelfile.review

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import com.postpole.wheelfile.ads.ProPromptPolicy
import com.postpole.wheelfile.ads.ProPromptState
import com.postpole.wheelfile.analytics.Analytics
import com.postpole.wheelfile.analytics.AnalyticsEvents
import com.postpole.wheelfile.analytics.AnalyticsParams
import kotlinx.coroutines.CancellationException
import javax.inject.Inject
import javax.inject.Singleton

/** What asks for a Play In-App Review. The [id] is the analytics enum value. */
enum class ReviewTrigger(val id: String) {
    FIRST_SERVICE("first_service"),
}

enum class ReviewDecision {
    REQUEST,
    NOT_PENDING,
    FIRST_SESSION,

    /** A fill-up or charge was saved this session (the pump-session rule). */
    PUMP_SESSION,
    PAYWALL_SESSION,
    PRO_PROMPT_SESSION,
    INTERSTITIAL_SESSION,

    /** An earlier request was less than 90 days ago. */
    TOO_SOON,
}

/**
 * When to request the Play In-App Review flow: once the first service entry was saved, at a rest point on Vehicle
 * detail. There is no pre-question and no gating on the user's opinion (Play policy); the only inputs are the session
 * rules in [decide]. Failures never reach the user: the screen calls [launchInAppReview] and carries on whatever
 * the result.
 *
 * Time comes from [clock] (epoch millis). The last request time is [ReviewPolicy.LAST_PROMPT], which survives
 * Delete all data. The first-service state is app state: never exported to CSV or `.wheelfile`.
 */
@Singleton
class ReviewPromptCoordinator internal constructor(
    private val dataStore: DataStore<Preferences>,
    private val session: () -> ProPromptState,
    private val analytics: Analytics,
    private val clock: () -> Long,
) {
    @Inject
    constructor(dataStore: DataStore<Preferences>, proPrompts: ProPromptPolicy, analytics: Analytics) :
        this(dataStore, { proPrompts.current }, analytics, System::currentTimeMillis)

    /** Call after a new service was saved (not an edit). The first one ever makes the review request pending. */
    suspend fun onServiceSaved() {
        guarded {
            dataStore.edit {
                if (it[FIRST_SERVICE_SEEN] != true) {
                    it[FIRST_SERVICE_SEEN] = true
                    it[PENDING] = true
                }
            }
        }
    }

    /**
     * Call at a Vehicle detail rest point, after the Pro prompt was evaluated there. Returns true when the screen
     * should now call [launchInAppReview]. The request is recorded (90-day cap, event) before it returns, so a failed
     * or hidden flow still uses it up; when not eligible it stays pending for a later eligible session.
     */
    suspend fun onRestPoint(): Boolean {
        val request = guarded {
            var requested = false
            dataStore.edit { prefs ->
                val now = clock()
                val decision = decide(prefs[PENDING] == true, prefs[ReviewPolicy.LAST_PROMPT], now, session())
                if (decision == ReviewDecision.REQUEST) {
                    requested = true
                    prefs[PENDING] = false
                    prefs[ReviewPolicy.LAST_PROMPT] = now
                }
            }
            requested
        } ?: false
        if (request) {
            analytics.logEvent(
                AnalyticsEvents.REVIEW_PROMPT_REQUESTED,
                mapOf(AnalyticsParams.TRIGGER to ReviewTrigger.FIRST_SERVICE.id),
            )
        }
        return request
    }

    private suspend fun <T> guarded(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        analytics.recordNonFatal(e)
        null
    }

    companion object {
        const val MIN_INTERVAL_DAYS = 90L
        const val MIN_INTERVAL_MS = MIN_INTERVAL_DAYS * 24 * 60 * 60 * 1_000

        private val FIRST_SERVICE_SEEN = booleanPreferencesKey("review_first_service_seen")
        private val PENDING = booleanPreferencesKey("review_first_service_pending")

        /** The whole rule set, pure. [lastRequestedAt] is null when no request was ever made. */
        fun decide(pending: Boolean, lastRequestedAt: Long?, now: Long, session: ProPromptState): ReviewDecision = when {
            !pending -> ReviewDecision.NOT_PENDING
            session.sessionCount <= 1 -> ReviewDecision.FIRST_SESSION
            session.pumpSession -> ReviewDecision.PUMP_SESSION
            session.paywallThisSession -> ReviewDecision.PAYWALL_SESSION
            session.proPromptThisSession -> ReviewDecision.PRO_PROMPT_SESSION
            session.interstitialThisSession -> ReviewDecision.INTERSTITIAL_SESSION
            lastRequestedAt != null && now - lastRequestedAt < MIN_INTERVAL_MS -> ReviewDecision.TOO_SOON
            else -> ReviewDecision.REQUEST
        }
    }
}
