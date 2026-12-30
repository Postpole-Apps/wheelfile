package com.postpole.wheelfile.data.backup

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.postpole.wheelfile.data.AppDatabase
import com.postpole.wheelfile.data.db.DistanceUnit
import com.postpole.wheelfile.data.db.EconomyUnit
import com.postpole.wheelfile.data.db.EnergyLog
import com.postpole.wheelfile.data.db.EnergyStream
import com.postpole.wheelfile.data.db.Expense
import com.postpole.wheelfile.data.db.ExpenseCategory
import com.postpole.wheelfile.data.db.Powertrain
import com.postpole.wheelfile.data.db.ServiceRecord
import com.postpole.wheelfile.data.db.Vehicle
import com.postpole.wheelfile.data.db.VehicleType
import com.postpole.wheelfile.data.db.VolumeUnit
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
class BackupPreviewTest {
    private lateinit var db: AppDatabase
    private lateinit var root: File
    private lateinit var attachments: File

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        root = File.createTempFile("backup-preview", "").apply {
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

    private fun manager(limits: RestoreLimits = RestoreLimits()) =
        BackupManager(db, attachments, { true }, { 5_000L }, "1.0.0", limits = limits, usableSpace = { Long.MAX_VALUE })

    private fun seed(fillUps: Int = 2, charges: Int = 1, newest: Long = 3_000L) = runBlocking {
        val id = db.vehicleDao().insert(
            Vehicle(
                name = "Car", type = VehicleType.CAR, powertrain = Powertrain.PHEV, distanceUnit = DistanceUnit.KM,
                volumeUnit = VolumeUnit.L, economyDisplay = EconomyUnit.L_PER_100KM, currency = "EUR", createdAt = 1, updatedAt = 1,
            ),
        )
        fun log(stream: EnergyStream, t: Long) = EnergyLog(
            vehicleId = id, stream = stream, dateTime = t, odometer = t.toDouble(), quantity = 10.0, isFull = true,
            missedPrevious = false, createdAt = t, updatedAt = t,
        )
        repeat(fillUps) { db.energyLogDao().insert(log(EnergyStream.LIQUID, 1_000L + it)) }
        repeat(charges) { db.energyLogDao().insert(log(EnergyStream.ELECTRIC, 2_000L + it)) }
        db.serviceRecordDao().insert(ServiceRecord(vehicleId = id, dateTime = newest, items = listOf("Oil"), createdAt = 1, updatedAt = 1))
        db.expenseDao().insert(
            Expense(vehicleId = id, dateTime = 500L, category = ExpenseCategory.OTHER, amountMinor = 100, createdAt = 1, updatedAt = 1),
        )
    }

    private fun backupBytes(extra: Map<String, ByteArray> = emptyMap()): ByteArray {
        val out = ByteArrayOutputStream()
        runBlocking { manager().backup(out) }
        if (extra.isEmpty()) return out.toByteArray()
        // Re-pack with extra entries after the originals.
        val packed = ByteArrayOutputStream()
        ZipOutputStream(packed).use { z ->
            java.util.zip.ZipInputStream(ByteArrayInputStream(out.toByteArray())).use { zin ->
                while (true) {
                    val e = zin.nextEntry ?: break
                    z.putNextEntry(ZipEntry(e.name))
                    zin.copyTo(z)
                    z.closeEntry()
                }
            }
            extra.forEach { (n, b) ->
                z.putNextEntry(ZipEntry(n))
                z.write(b)
                z.closeEntry()
            }
        }
        return packed.toByteArray()
    }

    private fun zipOf(vararg entries: Pair<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            entries.forEach { (n, t) ->
                z.putNextEntry(ZipEntry(n))
                z.write(t.toByteArray())
                z.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun preview(bytes: ByteArray, m: BackupManager = manager()) = runBlocking { m.preview(ByteArrayInputStream(bytes)) }

    @Test
    fun normal_countsMatchWhatRestoreProduces() {
        seed()
        val bytes = backupBytes()
        val summary = (preview(bytes) as PreviewOutcome.Ready).summary
        assertEquals(1, summary.vehicles)
        assertEquals(2, summary.fillUps)
        assertEquals(1, summary.charges)
        assertEquals(1, summary.services)
        assertEquals(1, summary.expenses)
        assertEquals(5_000L, summary.createdAt)
        assertEquals(3_000L, summary.newestEntryAt)

        runBlocking {
            assertTrue(manager().restore(ByteArrayInputStream(bytes)) is RestoreOutcome.Restored)
            assertEquals(summary.copy(createdAt = null), manager().currentSummary())
        }
    }

    @Test
    fun empty_hasZeroCountsAndNoNewestEntry() {
        val summary = (preview(backupBytes()) as PreviewOutcome.Ready).summary
        assertEquals(0, summary.vehicles)
        assertEquals(0, summary.entries)
        assertEquals(null, summary.newestEntryAt)
    }

    @Test
    fun olderThanDevice_whenFewerEntriesOrOlderNewest() {
        seed(fillUps = 1, charges = 0, newest = 1_500L)
        val old = (preview(backupBytes()) as PreviewOutcome.Ready).summary
        seed(fillUps = 3, charges = 2, newest = 9_000L)
        val device = runBlocking { manager().currentSummary() }
        assertTrue(isOlderThanDevice(old, device))
        assertFalse(isOlderThanDevice(device, old))
        assertFalse(isOlderThanDevice(device, device))
    }

    @Test
    fun previewWritesNothing() {
        seed()
        val bytes = backupBytes(mapOf("attachments/a.jpg" to ByteArray(2000)))
        val before = runBlocking { manager().dumpData() }
        preview(bytes)
        assertEquals(before, runBlocking { manager().dumpData() })
        assertEquals(emptyList<String>(), attachments.list()!!.toList())
        assertEquals(setOf("attachments"), root.list()!!.toSet())
    }

    @Test
    fun corruptZip_isInvalid() {
        assertEquals(PreviewOutcome.Invalid, preview(ByteArray(200) { it.toByte() }))
        assertEquals(PreviewOutcome.Invalid, preview(zipOf("data.json" to "{}")))
    }

    @Test
    fun newerFormatVersion_isNewer() {
        val bytes = zipOf("manifest.json" to """{"format":"wheelfile-backup","schemaVersion":99}""", "data.json" to "{}")
        assertEquals(PreviewOutcome.Newer, preview(bytes))
    }

    @Test
    fun oversize_isTooLarge() {
        seed()
        val bytes = backupBytes()
        assertEquals(PreviewOutcome.TooLarge, preview(bytes, manager(RestoreLimits(maxDataBytes = 10))))
        assertEquals(PreviewOutcome.TooLarge, preview(bytes, manager(RestoreLimits(maxEntries = 1))))
        assertEquals(PreviewOutcome.TooLarge, preview(bytes, manager(RestoreLimits(maxManifestBytes = 5))))
    }
}
