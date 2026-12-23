package com.postpole.wheelfile.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

class BackupNudgePolicyTest {
    private val now = 1_800_000_000_000L
    private val policy = BackupNudgePolicy { now }
    private fun daysAgo(d: Long) = now - TimeUnit.DAYS.toMillis(d)

    private fun show(entries: Int = 20, last: Long? = null, dismissed: Long? = null, session: Int = 2) =
        policy.shouldShow(entries, last, dismissed, session)

    @Test fun showsWhenAllConditionsHold() = assertTrue(show())

    @Test fun needsAtLeast20Entries() {
        assertFalse(show(entries = 19))
        assertTrue(show(entries = 20))
    }

    @Test fun neverInTheFirstSession() {
        assertFalse(show(session = 1))
        assertFalse(show(session = 0))
        assertTrue(show(session = 2))
    }

    @Test fun recentBackupHidesItAndOldOneShowsIt() {
        assertFalse(show(last = daysAgo(10)))
        assertFalse(show(last = daysAgo(60)))
        assertTrue(show(last = daysAgo(61)))
    }

    @Test fun dismissalHidesItFor30Days() {
        assertFalse(show(dismissed = daysAgo(1)))
        assertFalse(show(dismissed = daysAgo(29)))
        assertTrue(show(dismissed = daysAgo(30)))
        assertTrue(show(dismissed = daysAgo(90)))
    }

    @Test fun dismissalAppliesEvenWhenBackupIsStale() {
        assertFalse(show(last = daysAgo(200), dismissed = daysAgo(5)))
    }
}
