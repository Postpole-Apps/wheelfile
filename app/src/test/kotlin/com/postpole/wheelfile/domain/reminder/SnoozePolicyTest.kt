package com.postpole.wheelfile.domain.reminder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SnoozePolicyTest {
    private val day = 86_400_000L
    private var now = 1_000_000L
    private val policy = SnoozePolicy { now }

    @Test fun snoozeEndIsTheChosenNumberOfDaysFromNow() {
        assertEquals(now + day, policy.snoozeEnd(1))
        assertEquals(now + 3 * day, policy.snoozeEnd(3))
        assertEquals(now + 7 * day, policy.snoozeEnd(7))
    }

    @Test fun anInvalidLengthFallsBackToOneDay() {
        assertEquals(now + day, policy.snoozeEnd(2))
        assertEquals(now + day, policy.snoozeEnd(0))
        assertEquals(now + day, policy.snoozeEnd(-5))
    }

    @Test fun noSnoozeIsNotSnoozed() = assertFalse(policy.isSnoozed(null))

    @Test fun snoozedUntilTheEndExclusive() {
        val end = policy.snoozeEnd(1)
        now = end - 1
        assertTrue(policy.isSnoozed(end))
        now = end
        assertFalse("at the snooze end the reminder may post again", policy.isSnoozed(end))
        now = end + 1
        assertFalse(policy.isSnoozed(end))
    }

    @Test fun activeKeepsOnlyRunningSnoozesOfSeveralReminders() {
        val all = mapOf(1L to now + day, 2L to now - 1, 3L to now, 4L to now + 7 * day)
        assertEquals(mapOf(1L to now + day, 4L to now + 7 * day), policy.active(all))
        now += day
        assertEquals(mapOf(4L to now + 6 * day), policy.active(all))
    }

    @Test fun choicesAreOneDayThreeDaysOneWeek() {
        assertEquals(listOf(1, 3, 7), SnoozePolicy.CHOICES)
        assertEquals(1, SnoozePolicy.DEFAULT_DAYS)
    }
}
