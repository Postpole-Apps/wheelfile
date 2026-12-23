package com.postpole.wheelfile.domain

import java.util.concurrent.TimeUnit

/**
 * When the Garage shows the "Back up your logs" card. Pure: the clock is injected so tests need no UI.
 * All of these must hold: enough saved entries, no backup ever or an old one, not dismissed recently,
 * and not the first session.
 */
class BackupNudgePolicy(private val clock: () -> Long = System::currentTimeMillis) {

    fun now(): Long = clock()

    fun shouldShow(entryCount: Int, lastBackupAt: Long?, dismissedAt: Long?, session: Int): Boolean {
        val now = clock()
        if (session <= 1) return false
        if (entryCount < MIN_ENTRIES) return false
        if (lastBackupAt != null && now - lastBackupAt <= BACKUP_STALE_MS) return false
        if (dismissedAt != null && now - dismissedAt < DISMISS_QUIET_MS) return false
        return true
    }

    companion object {
        const val MIN_ENTRIES = 20
        val BACKUP_STALE_MS: Long = TimeUnit.DAYS.toMillis(60)
        val DISMISS_QUIET_MS: Long = TimeUnit.DAYS.toMillis(30)
    }
}
