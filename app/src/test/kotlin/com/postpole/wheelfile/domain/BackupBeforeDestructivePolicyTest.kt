package com.postpole.wheelfile.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupBeforeDestructivePolicyTest {
    private var now = 1_000L
    private val policy = BackupBeforeDestructivePolicy { now }

    @Test fun neverBackedUp_offers() {
        assertTrue(policy.shouldOfferBackup(entryCount = 3, newestEntryUpdatedAt = 500, lastBackupAt = null))
    }

    @Test fun backedUpBeforeNewestEdit_offers() {
        assertTrue(policy.shouldOfferBackup(entryCount = 3, newestEntryUpdatedAt = 500, lastBackupAt = 400))
    }

    @Test fun backedUpAfterNewestEdit_skips() {
        assertFalse(policy.shouldOfferBackup(entryCount = 3, newestEntryUpdatedAt = 500, lastBackupAt = 600))
        assertFalse(policy.shouldOfferBackup(entryCount = 3, newestEntryUpdatedAt = 500, lastBackupAt = 500))
    }

    @Test fun emptyDevice_skips() {
        assertFalse(policy.shouldOfferBackup(entryCount = 0, newestEntryUpdatedAt = null, lastBackupAt = null))
        assertFalse(policy.shouldOfferBackup(entryCount = 0, newestEntryUpdatedAt = null, lastBackupAt = 10))
    }

    @Test fun backupStampedInTheFuture_isNotTrusted() {
        now = 1_000L
        assertTrue(policy.shouldOfferBackup(entryCount = 3, newestEntryUpdatedAt = 500, lastBackupAt = 5_000))
    }
}
