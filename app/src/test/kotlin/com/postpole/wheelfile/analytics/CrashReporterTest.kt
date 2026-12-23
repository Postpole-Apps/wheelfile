package com.postpole.wheelfile.analytics

import com.postpole.wheelfile.reminders.guardedReminderRun
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException

class CrashReporterTest {
    private val plate = "ZX-99-PLATE"
    private val note = "secret note about my car"

    @Test fun noOpReporterIsSafe() {
        NoOpCrashReporter.log("x")
        NoOpCrashReporter.setKey("k", "v")
        NoOpCrashReporter.recordNonFatal(CrashArea.PDF, IOException("boom"))
    }

    @Test fun sanitisedFailureDropsTheCausesMessage() {
        val failure = sanitizedFailure(CrashArea.IMPORT, IOException("cannot read /sdcard/$plate.csv with $note"))

        assertEquals("handled failure in import: IOException", failure.message)
        assertFalse(failure.stackTraceToString().contains(plate))
        assertFalse(failure.stackTraceToString().contains(note))
    }

    @Test fun aFlowFailureReportsOnlyItsReasonEnum() {
        assertEquals("handled failure in restore: too_large", sanitizedFailure(CrashArea.RESTORE, FlowFailure("too_large")).message)
    }

    @Test fun nothingRecordedContainsAPlateOrANote() {
        val fake = FakeCrashReporter()
        fake.log("restore:start")
        fake.recordNonFatal(CrashArea.ATTACHMENT, IOException("failed to copy $plate $note"))
        fake.recordNonFatal(CrashArea.RESTORE, FlowFailure("invalid"))
        fake.setSessionKeys(ownsPro = false, ownsRemoveAds = true, vehicleCount = 2, entryCount = 42, languageTag = "de-DE")

        val all = fake.everythingRecorded()
        assertTrue(all.isNotEmpty())
        all.forEach {
            assertFalse(it, it.contains(plate))
            assertFalse(it, it.contains(note))
        }
    }

    @Test fun sessionKeysAreEnumsAndBuckets() {
        val fake = FakeCrashReporter()
        fake.setSessionKeys(ownsPro = false, ownsRemoveAds = true, vehicleCount = 2, entryCount = 42, languageTag = "de-DE")

        assertEquals(
            mapOf("entitlement" to "remove_ads", "vehicle_count" to "2", "entry_bucket" to "20-99", "app_language" to "de"),
            fake.keys,
        )
    }

    @Test fun entitlementValues() {
        assertEquals("free", CrashKeys.entitlement(false, false))
        assertEquals("remove_ads", CrashKeys.entitlement(false, true))
        assertEquals("pro", CrashKeys.entitlement(true, true))
    }

    @Test fun entryBuckets() {
        assertEquals("0", CrashKeys.entryBucket(0))
        assertEquals("1-19", CrashKeys.entryBucket(1))
        assertEquals("1-19", CrashKeys.entryBucket(19))
        assertEquals("20-99", CrashKeys.entryBucket(20))
        assertEquals("20-99", CrashKeys.entryBucket(99))
        assertEquals("100+", CrashKeys.entryBucket(100))
    }

    @Test fun unknownLanguagesBecomeOther() {
        assertEquals("fr", CrashKeys.language("fr"))
        assertEquals("es", CrashKeys.language("es-MX"))
        assertEquals("other", CrashKeys.language("pt-BR"))
        assertEquals("other", CrashKeys.language(null))
    }

    @Test fun reminderWorkerLogsOneBreadcrumbAndOneNonFatalOnFailure() = runBlocking {
        val fake = FakeCrashReporter()

        val ok = guardedReminderRun(fake) { throw IllegalStateException("db closed for $plate") }

        assertFalse(ok)
        assertEquals(listOf("reminder_worker:start"), fake.breadcrumbs)
        assertEquals(listOf(CrashArea.REMINDER_WORKER), fake.areas)
    }

    @Test fun reminderWorkerRecordsNothingOnSuccessOrCancellation() = runBlocking {
        val fake = FakeCrashReporter()

        assertTrue(guardedReminderRun(fake) { })
        try {
            guardedReminderRun(fake) { throw CancellationException("stopped") }
            fail("cancellation must propagate")
        } catch (_: CancellationException) {
        }

        assertTrue(fake.nonFatals.isEmpty())
    }
}
