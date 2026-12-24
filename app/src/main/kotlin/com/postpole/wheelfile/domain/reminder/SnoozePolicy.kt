package com.postpole.wheelfile.domain.reminder

/**
 * Snooze rules for reminder notifications. Pure: time comes from [clock], so tests drive a test clock.
 * A snoozed reminder is skipped by the daily worker until the snooze end; the first run at or after it posts again.
 */
class SnoozePolicy(private val clock: () -> Long) {

    /** Epoch millis when a snooze started now ends. Days outside [CHOICES] fall back to [DEFAULT_DAYS]. */
    fun snoozeEnd(days: Int): Long = clock() + normalize(days) * DAY_MILLIS

    /** True while [until] is still in the future. No snooze (null) or an ended one is not snoozed. */
    fun isSnoozed(until: Long?): Boolean = until != null && clock() < until

    /** The entries of [all] that are still in the future. */
    fun active(all: Map<Long, Long>): Map<Long, Long> = all.filterValues { isSnoozed(it) }

    companion object {
        const val DEFAULT_DAYS = 1

        /** Settings › Reminders choices: 1 day, 3 days, 1 week. */
        val CHOICES = listOf(1, 3, 7)
        private const val DAY_MILLIS = 86_400_000L

        fun normalize(days: Int): Int = if (days in CHOICES) days else DEFAULT_DAYS
    }
}
