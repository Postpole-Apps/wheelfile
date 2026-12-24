package com.postpole.wheelfile.domain

/**
 * Whether Restore should first offer a backup. Pure: the clock is injected so tests need no UI.
 * Offer it when the device has entries and the last backup is missing or older than the newest saved entry.
 * A backup stamped in the future (the device clock moved back) can't be trusted, so it counts as missing.
 */
class BackupBeforeDestructivePolicy(private val clock: () -> Long = System::currentTimeMillis) {

    fun shouldOfferBackup(entryCount: Int, newestEntryUpdatedAt: Long?, lastBackupAt: Long?): Boolean {
        if (entryCount <= 0) return false
        if (lastBackupAt == null || lastBackupAt > clock()) return true
        return newestEntryUpdatedAt != null && lastBackupAt < newestEntryUpdatedAt
    }
}
