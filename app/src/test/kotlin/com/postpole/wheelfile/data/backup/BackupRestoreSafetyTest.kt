package com.postpole.wheelfile.data.backup

import android.content.Context
import android.database.sqlite.SQLiteFullException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.postpole.wheelfile.analytics.CrashArea
import com.postpole.wheelfile.analytics.FakeCrashReporter
import com.postpole.wheelfile.data.AppDatabase
import com.postpole.wheelfile.data.db.Attachment
import com.postpole.wheelfile.data.db.DistanceUnit
import com.postpole.wheelfile.data.db.EconomyUnit
import com.postpole.wheelfile.data.db.OwnerType
import com.postpole.wheelfile.data.db.Powertrain
import com.postpole.wheelfile.data.db.Vehicle
import com.postpole.wheelfile.data.db.VehicleType
import com.postpole.wheelfile.data.db.VolumeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.CopyOnWriteArrayList
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
class BackupRestoreSafetyTest {
    private lateinit var db: AppDatabase
    private lateinit var root: File
    private lateinit var attachments: File
    private val crash = FakeCrashReporter()
    private val nonFatals get() = crash.nonFatals

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        root = File.createTempFile("restore-safety", "").apply {
            delete()
            mkdirs()
        }
        attachments = File(root, "attachments").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        db.close()
        root.deleteRecursively()
    }

    private fun manager(
        limits: RestoreLimits = RestoreLimits(),
        usableSpace: (File) -> Long = { Long.MAX_VALUE },
        rename: (File, File) -> Boolean = { a, b -> a.renameTo(b) },
        insideTransaction: () -> Unit = {},
    ) = BackupManager(
        db, attachments, { true }, { 5_000L }, "1.0.0", crash, limits, usableSpace, rename, insideTransaction,
    )

    private fun vehicle(name: String) = Vehicle(
        name = name, type = VehicleType.CAR, powertrain = Powertrain.PHEV, distanceUnit = DistanceUnit.MI,
        volumeUnit = VolumeUnit.US_GAL, economyDisplay = EconomyUnit.MPG_US, currency = "USD", createdAt = 10, updatedAt = 20,
    )

    private fun seed(): Unit = runBlocking {
        val id = db.vehicleDao().insert(vehicle("Car 1"))
        File(attachments, "receipt-1.jpg").writeBytes(ByteArray(300) { (it * 7).toByte() })
        File(attachments, "policy.pdf").writeBytes("%PDF-1.4 synthetic".toByteArray())
        db.attachmentDao().insert(Attachment(ownerType = OwnerType.DOCUMENT, ownerId = id, fileName = "policy.pdf", mimeType = "application/pdf", sizeBytes = 18, createdAt = 4))
    }

    private fun files(dir: File = attachments) = dir.listFiles()!!.associate { it.name to it.readBytes() }

    private fun assertFilesEqual(expected: Map<String, ByteArray>, actual: Map<String, ByteArray>) {
        assertEquals(expected.keys, actual.keys)
        expected.forEach { (k, v) -> assertArrayEquals(k, v, actual[k]) }
    }

    private fun zipOf(vararg entries: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            entries.forEach { (name, bytes) ->
                z.putNextEntry(ZipEntry(name))
                z.write(bytes)
                z.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun manifest(schema: Int? = 1, format: String = "wheelfile-backup") =
        (if (schema == null) """{"format":"$format"}""" else """{"format":"$format","schemaVersion":$schema}""").toByteArray()

    private fun validZip(vararg extra: Pair<String, ByteArray>) =
        zipOf("manifest.json" to manifest(), "data.json" to "{}".toByteArray(), *extra)

    private fun restore(m: BackupManager, bytes: ByteArray) = runBlocking { m.restore(ByteArrayInputStream(bytes)) }

    private fun siblingNames() = root.listFiles()!!.map { it.name }

    // ---- newer / invalid ----------------------------------------------------------------------------------------

    @Test
    fun newerSchema_returnsNewer_andChangesNothing() = runBlocking {
        seed()
        val m = manager()
        val hash = m.databaseHash()
        val before = files()
        val bytes = zipOf(
            "manifest.json" to manifest(schema = 2),
            "data.json" to "{}".toByteArray(),
            "attachments/new-photo.jpg" to ByteArray(10),
        )
        assertEquals(RestoreOutcome.Newer, m.restore(ByteArrayInputStream(bytes)))
        assertEquals(hash, m.databaseHash())
        assertFilesEqual(before, files())
        assertFalse(File(attachments, "new-photo.jpg").exists())
        assertEquals(listOf("attachments"), siblingNames()) // no staging folder was ever created
    }

    @Test
    fun newerSchema_withMissingDataJson_stillReturnsNewer() {
        assertEquals(RestoreOutcome.Newer, restore(manager(), zipOf("manifest.json" to manifest(schema = 2))))
    }

    @Test
    fun wrongFormat_stillInvalid() {
        assertEquals(RestoreOutcome.Invalid, restore(manager(), zipOf("manifest.json" to manifest(format = "other"), "data.json" to "{}".toByteArray())))
    }

    @Test
    fun missingSchemaVersion_stillInvalid() {
        assertEquals(RestoreOutcome.Invalid, restore(manager(), zipOf("manifest.json" to manifest(schema = null), "data.json" to "{}".toByteArray())))
    }

    @Test
    fun notAZip_stillInvalid() {
        assertEquals(RestoreOutcome.Invalid, restore(manager(), "not a zip".toByteArray()))
    }

    @Test
    fun brokenJson_stillInvalid() {
        assertEquals(RestoreOutcome.Invalid, restore(manager(), zipOf("manifest.json" to "{nope".toByteArray(), "data.json" to "{}".toByteArray())))
        assertEquals(RestoreOutcome.Invalid, restore(manager(), zipOf("manifest.json" to manifest(), "data.json" to "{nope".toByteArray())))
    }

    @Test
    fun wrongEnumInData_returnsInvalid_doesNotThrow() = runBlocking {
        seed()
        val m = manager()
        val hash = m.databaseHash()
        val before = files()
        val vehicleJson = """{"id":1,"name":"x","type":"SPACESHIP","powertrain":"PHEV","distanceUnit":"MI","volumeUnit":"US_GAL",""" +
            """"economyDisplay":"MPG_US","currency":"USD","archived":false,"createdAt":1,"updatedAt":1}"""
        val bytes = zipOf("manifest.json" to manifest(), "data.json" to """{"vehicles":[$vehicleJson]}""".toByteArray())
        assertEquals(RestoreOutcome.Invalid, m.restore(ByteArrayInputStream(bytes)))
        assertEquals(hash, m.databaseHash())
        assertFilesEqual(before, files())
    }

    // ---- limits -------------------------------------------------------------------------------------------------

    @Test
    fun oversizedManifest_returnsTooLarge() {
        val limits = RestoreLimits(maxManifestBytes = 1024)
        val pad = " ".repeat(2000)
        val big = zipOf("manifest.json" to ("""{"format":"wheelfile-backup","schemaVersion":1}""" + pad).toByteArray(), "data.json" to "{}".toByteArray())
        assertEquals(RestoreOutcome.TooLarge, restore(manager(limits), big))
        // Boundary: exactly the limit passes, one over fails.
        val base = """{"format":"wheelfile-backup","schemaVersion":1}"""
        val exact = (base + " ".repeat(1024 - base.length)).toByteArray()
        assertEquals(1024, exact.size)
        assertEquals(RestoreOutcome.Restored(0, 0), restore(manager(limits), zipOf("manifest.json" to exact, "data.json" to "{}".toByteArray())))
        assertEquals(RestoreOutcome.TooLarge, restore(manager(limits), zipOf("manifest.json" to exact + " ".toByteArray(), "data.json" to "{}".toByteArray())))
    }

    @Test
    fun oversizedData_returnsTooLarge() = runBlocking {
        seed()
        val limits = RestoreLimits(maxDataBytes = 1024)
        val m = manager(limits)
        val hash = m.databaseHash()
        val before = files()
        val bigData = ("{}" + " ".repeat(2000)).toByteArray()
        assertEquals(RestoreOutcome.TooLarge, m.restore(ByteArrayInputStream(zipOf("manifest.json" to manifest(), "data.json" to bigData))))
        assertEquals(hash, m.databaseHash())
        assertFilesEqual(before, files())
        // Boundary: exactly the limit passes.
        val exact = ("{}" + " ".repeat(1022)).toByteArray()
        assertEquals(RestoreOutcome.Restored(0, 0), m.restore(ByteArrayInputStream(zipOf("manifest.json" to manifest(), "data.json" to exact))))
    }

    @Test
    fun tooManyEntries_returnsTooLarge() {
        val limits = RestoreLimits(maxEntries = 4)
        val four = validZip("attachments/a.bin" to ByteArray(1), "attachments/b.bin" to ByteArray(1))
        assertEquals(RestoreOutcome.Restored(0, 0), restore(manager(limits), four))
        val five = validZip("attachments/a.bin" to ByteArray(1), "attachments/b.bin" to ByteArray(1), "attachments/c.bin" to ByteArray(1))
        assertEquals(RestoreOutcome.TooLarge, restore(manager(limits), five))
    }

    @Test
    fun boundedRead_neverAllocatesBeyondLimitPlusOne() {
        val limit = 1024
        var requested = 0L
        val huge = object : InputStream() {
            override fun read(): Int = 0
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                requested += len
                java.util.Arrays.fill(b, off, off + len, 0)
                return len
            }
        }
        assertNull(huge.readBounded(limit))
        assertTrue("requested $requested", requested <= limit + 1L)
        assertTrue(requested < 200L * 1024 * 1024)
        // Equal to the limit passes.
        assertEquals(limit, ByteArrayInputStream(ByteArray(limit)).readBounded(limit)!!.size)
        assertNull(ByteArrayInputStream(ByteArray(limit + 1)).readBounded(limit))
    }

    // ---- space --------------------------------------------------------------------------------------------------

    @Test
    fun lowFreeSpace_returnsNoSpace_changesNothing() = runBlocking {
        seed()
        val m = manager(usableSpace = { 1L })
        val hash = m.databaseHash()
        val before = files()
        assertEquals(RestoreOutcome.NoSpace, m.restore(ByteArrayInputStream(validZip("attachments/x.bin" to ByteArray(5)))))
        assertEquals(hash, m.databaseHash())
        assertFilesEqual(before, files())
        assertEquals(listOf("attachments"), siblingNames())
    }

    @Test
    fun ioErrorWithNoSpaceMessage_returnsNoSpace() = runBlocking {
        seed()
        val m = manager()
        val hash = m.databaseHash()
        val before = files()
        val zip = validZip("attachments/x.bin" to Random(7).nextBytes(5000)) // incompressible: ~5 KB of zip
        // The stream fails part-way through the attachment.
        val failing = object : InputStream() {
            private val inner = ByteArrayInputStream(zip)
            private var served = 0
            override fun read(): Int = throw IOException("No space left on device")
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (served > 3000) throw IOException("write failed: ENOSPC (No space left on device)")
                val n = inner.read(b, off, minOf(len, 64))
                if (n > 0) served += n
                return n
            }
        }
        assertEquals(RestoreOutcome.NoSpace, m.restore(failing))
        assertEquals(hash, m.databaseHash())
        assertFilesEqual(before, files())
        assertEquals(listOf("attachments"), siblingNames()) // staging removed
    }

    @Test
    fun sqliteFull_returnsNoSpace_rollsBack() = runBlocking {
        seed()
        val m = manager(insideTransaction = { throw SQLiteFullException("database or disk is full") })
        val hash = m.databaseHash()
        val before = files()
        assertEquals(RestoreOutcome.NoSpace, m.restore(ByteArrayInputStream(validZip("attachments/x.bin" to ByteArray(5)))))
        assertEquals(hash, m.databaseHash())
        assertFilesEqual(before, files())
        assertEquals(listOf("attachments"), siblingNames())
    }

    // ---- swap ---------------------------------------------------------------------------------------------------

    @Test
    fun swap_usesRenames_oldFolderRemoved_stagingGone() {
        seed()
        val outcome = restore(manager(), validZip("attachments/new.bin" to byteArrayOf(1, 2, 3)))
        assertEquals(RestoreOutcome.Restored(0, 0), outcome)
        assertEquals(listOf("attachments"), siblingNames())
        assertEquals(listOf("new.bin"), attachments.listFiles()!!.map { it.name })
        assertTrue(nonFatals.isEmpty())
    }

    @Test
    fun restoreWithoutAttachments_replacesFolderWithEmptyOne() {
        seed()
        assertEquals(RestoreOutcome.Restored(0, 0), restore(manager(), validZip()))
        assertTrue(attachments.isDirectory)
        assertEquals(0, attachments.listFiles()!!.size)
        assertEquals(listOf("attachments"), siblingNames())
    }

    @Test
    fun swapFailure_keepsOldAttachments_returnsRestored_recordsNonFatal() {
        seed()
        val before = files()
        val m = manager(rename = { from, to -> if (from.name.startsWith("attachments.restore-")) false else from.renameTo(to) })
        assertEquals(RestoreOutcome.Restored(0, 0), restore(m, validZip("attachments/new.bin" to byteArrayOf(1))))
        assertFilesEqual(before, files())
        assertEquals(1, nonFatals.size)
        assertEquals(listOf("attachments"), siblingNames())
    }

    // ---- crash reporting ----------------------------------------------------------------------------------------

    @Test
    fun crash_successfulRestoreLogsABreadcrumbAndNoNonFatal() {
        assertEquals(RestoreOutcome.Restored(0, 0), restore(manager(), validZip()))
        assertEquals(listOf("restore:start"), crash.breadcrumbs)
        assertTrue(nonFatals.isEmpty())
    }

    @Test
    fun crash_eachFailureOutcomeRecordsExactlyOneRestoreNonFatal() {
        val cases = listOf(
            RestoreOutcome.Invalid to "not a backup".toByteArray(),
            RestoreOutcome.Newer to zipOf("manifest.json" to manifest(schema = 2)),
        )
        for ((expected, bytes) in cases) {
            crash.nonFatals.clear()
            assertEquals(expected, restore(manager(), bytes))
            assertEquals(expected.toString(), listOf(CrashArea.RESTORE), crash.areas)
        }

        crash.nonFatals.clear()
        val tooLarge = manager(limits = RestoreLimits(maxEntries = 1))
        assertEquals(RestoreOutcome.TooLarge, restore(tooLarge, validZip()))
        assertEquals(listOf(CrashArea.RESTORE), crash.areas)

        crash.nonFatals.clear()
        assertEquals(RestoreOutcome.NoSpace, restore(manager(usableSpace = { 0L }), validZip()))
        assertEquals(listOf(CrashArea.RESTORE), crash.areas)
    }

    @Test
    fun crash_anUnexpectedExceptionRecordsOneNonFatalWithoutItsMessage() {
        val m = manager(insideTransaction = { throw IllegalStateException("could not write ZX-99-PLATE") })
        assertEquals(RestoreOutcome.Invalid, restore(m, validZip()))
        assertEquals(listOf(CrashArea.RESTORE), crash.areas)
        crash.everythingRecorded().forEach { assertFalse(it, it.contains("ZX-99-PLATE")) }
    }

    @Test
    fun interruptedSwap_recoversOldFolderOnNextRestore() {
        // The app was killed between the two renames: no `attachments`, only the old folder.
        val before = mapOf("keep.bin" to byteArrayOf(9, 8, 7))
        attachments.deleteRecursively()
        File(root, "attachments.old-1").apply { mkdirs() }.let { File(it, "keep.bin").writeBytes(before["keep.bin"]!!) }
        // A restore that fails early (newer file) must still recover the folder first.
        assertEquals(RestoreOutcome.Newer, restore(manager(), zipOf("manifest.json" to manifest(schema = 2))))
        assertFilesEqual(before, files())
        assertEquals(listOf("attachments"), siblingNames())
    }

    @Test
    fun staleStagingFolders_areDeleted() {
        File(root, "attachments.restore-7").apply { mkdirs() }.let { File(it, "junk").writeBytes(byteArrayOf(1)) }
        File(root, "attachments.old-3").apply { mkdirs() }.let { File(it, "junk").writeBytes(byteArrayOf(1)) }
        assertEquals(RestoreOutcome.Restored(0, 0), restore(manager(), validZip()))
        assertEquals(listOf("attachments"), siblingNames())
    }

    // ---- cancellation and garbage -------------------------------------------------------------------------------

    @Test
    fun cancellation_removesStaging_andRethrows() = runBlocking {
        seed()
        val m = manager()
        val hash = m.databaseHash()
        val before = files()
        val zip = validZip("attachments/x.bin" to Random(7).nextBytes(5000))
        val cancelling = object : InputStream() {
            private val inner = ByteArrayInputStream(zip)
            private var served = 0
            override fun read(): Int = throw CancellationException("left the screen")
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (served > 3000) throw CancellationException("left the screen")
                val n = inner.read(b, off, minOf(len, 64))
                if (n > 0) served += n
                return n
            }
        }
        try {
            m.restore(cancelling)
            fail("expected CancellationException")
        } catch (_: CancellationException) {
            // expected
        }
        assertEquals(hash, m.databaseHash())
        assertFilesEqual(before, files())
        assertEquals(listOf("attachments"), siblingNames())
    }

    @Test
    fun restore_neverThrows_forRandomGarbageBytes() {
        val random = Random(1234)
        val m = manager()
        repeat(50) { i ->
            val bytes = random.nextBytes(random.nextInt(0, 400))
            val outcome = restore(m, bytes)
            assertTrue("input $i gave $outcome", outcome == RestoreOutcome.Invalid)
        }
    }
}
