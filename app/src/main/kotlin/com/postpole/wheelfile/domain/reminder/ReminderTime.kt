package com.postpole.wheelfile.domain.reminder

/**
 * The local time of day the daily reminder check runs, stored as minutes after midnight. Allowed: 06:00 to 22:00 in
 * 30-minute steps, so notifications never land at night. Anything else (out of range, off-step, corrupt) is 09:00.
 */
object ReminderTime {
    const val DEFAULT_MINUTES = 9 * 60
    const val MIN_MINUTES = 6 * 60
    const val MAX_MINUTES = 22 * 60
    const val STEP_MINUTES = 30

    fun isValid(minutes: Int): Boolean =
        minutes in MIN_MINUTES..MAX_MINUTES && (minutes - MIN_MINUTES) % STEP_MINUTES == 0

    /** A stored value that is valid, otherwise the 09:00 default. */
    fun sanitize(minutes: Int?): Int = minutes?.takeIf(::isValid) ?: DEFAULT_MINUTES

    /** Rounds a picker result to the nearest allowed step and clamps it into the allowed range. */
    fun snap(minutes: Int): Int {
        val stepped = Math.round(minutes.toDouble() / STEP_MINUTES).toInt() * STEP_MINUTES
        return stepped.coerceIn(MIN_MINUTES, MAX_MINUTES)
    }

    /** Analytics bucket (`morning` 06:00 to 11:59, `midday` 12:00 to 16:59, `evening` 17:00 to 22:00). Never the exact time. */
    fun bucket(minutes: Int): String = when {
        minutes < 12 * 60 -> "morning"
        minutes < 17 * 60 -> "midday"
        else -> "evening"
    }
}
