package com.postpole.wheelfile.ui

import android.content.Context
import android.net.Uri
import android.os.Looper
import androidx.lifecycle.viewModelScope
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.postpole.wheelfile.ads.AdsPolicy
import com.postpole.wheelfile.ads.InMemoryProPromptStateStore
import com.postpole.wheelfile.ads.ProPromptPolicy
import com.postpole.wheelfile.analytics.Analytics
import com.postpole.wheelfile.analytics.NoOpCrashReporter
import com.postpole.wheelfile.analytics.AnalyticsEvents
import com.postpole.wheelfile.analytics.AnalyticsParams
import com.postpole.wheelfile.data.AppDatabase
import com.postpole.wheelfile.data.DataWiper
import com.postpole.wheelfile.data.RoomTransactor
import com.postpole.wheelfile.data.VehicleRepository
import com.postpole.wheelfile.data.db.DistanceUnit
import com.postpole.wheelfile.data.db.EconomyUnit
import com.postpole.wheelfile.data.db.Powertrain
import com.postpole.wheelfile.data.db.ServiceRecord
import com.postpole.wheelfile.data.db.Vehicle
import com.postpole.wheelfile.data.db.VehicleType
import com.postpole.wheelfile.data.db.VolumeUnit
import com.postpole.wheelfile.ui.settings.DestructiveFlow
import com.postpole.wheelfile.ui.settings.DestructiveStage
import com.postpole.wheelfile.ui.settings.RestorePreviewState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import com.postpole.wheelfile.data.attachments.AttachmentStore
import com.postpole.wheelfile.data.backup.BackupManager
import com.postpole.wheelfile.data.backup.CsvExporter
import com.postpole.wheelfile.data.backup.RestoreLimits
import com.postpole.wheelfile.ui.settings.DataTransferEvent
import com.postpole.wheelfile.ui.settings.DataTransferViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import com.postpole.wheelfile.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private class RecordingAnalytics : Analytics {
    val events = CopyOnWriteArrayList<Pair<String, Map<String, Any>>>()
    override fun logEvent(name: String, params: Map<String, Any>) {
        events += name to params
    }
    override fun setUserProperty(name: String, value: String?) = Unit
    override fun logScreenView(screenName: String) = Unit
    override fun recordNonFatal(throwable: Throwable) = Unit
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class DataTransferRestoreTest {
    // A queued (standard) Main dispatcher, pinned for this test only. Without it viewModelScope resolves Dispatchers.Main
    // to whatever looper an earlier Robolectric test left cached, so the first restore could finish (and clear `busy`)
    // before the second call, which then wasn't ignored. Here nothing runs until awaitUntil advances the scheduler.
    @get:Rule val main = MainDispatcherRule(StandardTestDispatcher())

    private lateinit var db: AppDatabase
    private lateinit var root: File
    private lateinit var scope: CoroutineScope
    private lateinit var settings: com.postpole.wheelfile.data.SettingsRepository
    private val analytics = RecordingAnalytics()
    private val received = CopyOnWriteArrayList<DataTransferEvent>()
    private val vms = mutableListOf<DataTransferViewModel>()
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        root = File.createTempFile("vm-restore", "").apply {
            delete()
            mkdirs()
        }
        scope = CoroutineScope(Dispatchers.Default)
    }

    @After
    fun tearDown() {
        try {
            // Cancel everything that can still touch the DB or the temp dir (the collector, the DataStore scope and each
            // view model's viewModelScope) before closing the DB.
            if (::scope.isInitialized) scope.cancel()
            vms.forEach { it.viewModelScope.cancel() }
            vms.clear()
            shadowOf(Looper.getMainLooper()).idle()
        } finally {
            try {
                if (::db.isInitialized) db.close()
            } finally {
                if (::root.isInitialized) root.deleteRecursively()
            }
        }
    }

    private fun viewModel(limits: RestoreLimits = RestoreLimits(), usableSpace: (File) -> Long = { Long.MAX_VALUE }): DataTransferViewModel {
        val attachments = File(root, "attachments").apply { mkdirs() }
        val backups = BackupManager(db, attachments, { true }, { 1L }, "1.0.0", NoOpCrashReporter, limits, usableSpace)
        val store = AttachmentStore(attachments, db.attachmentDao(), { null }, { null }, { true }, { 1L })
        val dataStore = PreferenceDataStoreFactory.create(scope = scope) { File(root, "prefs.preferences_pb") }
        settings = com.postpole.wheelfile.data.SettingsRepository(dataStore)
        val wiper = DataWiper.Factory(
            context, RoomTransactor(db), db.vehicleDao(), db.reminderDao(), db.attachmentDao(), db.customCategoryDao(), store, dataStore,
        )
        val vm = DataTransferViewModel(
            context, CsvExporter(db), backups, AdsPolicy({ 0L }, 0L, true), wiper,
            ProPromptPolicy({ 0L }, InMemoryProPromptStateStore()), analytics,
            settings, NoOpCrashReporter,
            VehicleRepository(db.vehicleDao(), db.energyLogDao(), db.serviceRecordDao(), db.expenseDao()),
        )
        scope.launch { vm.events.collect { received += it } }
        vms += vm
        return vm
    }

    private fun uriOf(vararg entries: Pair<String, ByteArray>): Uri {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            entries.forEach { (name, bytes) ->
                z.putNextEntry(ZipEntry(name))
                z.write(bytes)
                z.closeEntry()
            }
        }
        return Uri.fromFile(File(root, "backup-${System.nanoTime()}.wheelfile").apply { writeBytes(out.toByteArray()) })
    }

    private fun manifest(schema: Int) = """{"format":"wheelfile-backup","schemaVersion":$schema}""".toByteArray()

    /** Bounded poll: lets the main looper run (the view model resumes there) until [done] or 30 s have passed. */
    private fun awaitUntil(done: () -> Boolean) {
        val deadline = System.nanoTime() + 30_000_000_000L
        while (!done() && System.nanoTime() < deadline) {
            main.dispatcher.scheduler.runCurrent()
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        main.dispatcher.scheduler.runCurrent()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun restoreAndWait(vm: DataTransferViewModel, uri: Uri) {
        vm.restore(uri)
        awaitUntil { received.isNotEmpty() && !vm.busy.value }
    }

    private fun failedReasons() = analytics.events.filter { it.first == AnalyticsEvents.BACKUP_RESTORE_FAILED }

    @Test
    fun newer_emitsRestoreNewer_andLogsReasonNewer() {
        val vm = viewModel()
        restoreAndWait(vm, uriOf("manifest.json" to manifest(2), "data.json" to "{}".toByteArray()))
        assertEquals(listOf<DataTransferEvent>(DataTransferEvent.RestoreNewer), received.toList())
        assertEquals(mapOf<String, Any>(AnalyticsParams.REASON to "newer"), failedReasons().single().second)
    }

    @Test
    fun tooLarge_emitsRestoreTooLarge_andLogsReasonTooLarge() {
        val vm = viewModel(limits = RestoreLimits(maxDataBytes = 16))
        restoreAndWait(vm, uriOf("manifest.json" to manifest(1), "data.json" to ("{}" + " ".repeat(100)).toByteArray()))
        assertEquals(listOf<DataTransferEvent>(DataTransferEvent.RestoreTooLarge), received.toList())
        assertEquals("too_large", failedReasons().single().second[AnalyticsParams.REASON])
    }

    @Test
    fun noSpace_emitsRestoreNoSpace_andLogsReasonNoSpace() {
        val vm = viewModel(usableSpace = { 1L })
        restoreAndWait(vm, uriOf("manifest.json" to manifest(1), "data.json" to "{}".toByteArray()))
        assertEquals(listOf<DataTransferEvent>(DataTransferEvent.RestoreNoSpace), received.toList())
        assertEquals("no_space", failedReasons().single().second[AnalyticsParams.REASON])
    }

    @Test
    fun invalid_emitsRestoreFailed_andLogsReasonInvalid() {
        val vm = viewModel()
        restoreAndWait(vm, uriOf("hello.txt" to "x".toByteArray()))
        assertEquals(listOf<DataTransferEvent>(DataTransferEvent.RestoreFailed), received.toList())
        assertEquals("invalid", failedReasons().single().second[AnalyticsParams.REASON])
    }

    @Test
    fun restored_logsNoFailureEvent() {
        val vm = viewModel()
        restoreAndWait(vm, uriOf("manifest.json" to manifest(1), "data.json" to "{}".toByteArray()))
        assertEquals(listOf<DataTransferEvent>(DataTransferEvent.Restored(0)), received.toList())
        assertTrue(failedReasons().isEmpty())
    }

    @Test
    fun failureEvent_hasOnlyReasonParam() {
        val vm = viewModel()
        restoreAndWait(vm, uriOf("manifest.json" to manifest(2)))
        assertEquals(setOf(AnalyticsParams.REASON), failedReasons().single().second.keys)
    }

    // ---- Backup offer before Delete all data and before Restore ----

    private fun seedEntry(): Unit = runBlocking {
        val v = db.vehicleDao().insert(
            Vehicle(
                name = "Golf", type = VehicleType.CAR, powertrain = Powertrain.PETROL, distanceUnit = DistanceUnit.KM,
                volumeUnit = VolumeUnit.L, economyDisplay = EconomyUnit.L_PER_100KM, currency = "EUR", createdAt = 1, updatedAt = 1,
            ),
        )
        db.serviceRecordDao().insert(ServiceRecord(vehicleId = v, dateTime = 50, createdAt = 100, updatedAt = 100))
    }

    private fun vehicleCount() = runBlocking { db.vehicleDao().getAll().size }
    private fun goodTarget() = Uri.fromFile(File(root, "out-${System.nanoTime()}.wheelfile"))
    private fun badTarget() = Uri.fromFile(File(root, "no-such-dir/out.wheelfile"))
    private fun choices() = analytics.events.filter { it.first == AnalyticsEvents.DESTRUCTIVE_BACKUP_PROMPT }.map { it.second }
    private fun settle(vm: DataTransferViewModel) = awaitUntil { !vm.busy.value && vm.prompt.value?.stage != DestructiveStage.BACKING_UP }

    @Test
    fun wipe_cancelledPicker_returnsToOffer_andDeletesNothing() {
        seedEntry()
        val vm = viewModel()
        vm.requestWipe()
        vm.chooseBackup()
        assertEquals(DestructiveStage.BACKING_UP, vm.prompt.value?.stage)
        vm.backup(null)
        assertEquals(DestructiveStage.OFFER, vm.prompt.value?.stage)
        assertEquals(DestructiveFlow.WIPE, vm.prompt.value?.flow)
        assertEquals(1, vehicleCount())
        assertTrue(received.none { it == DataTransferEvent.DataDeleted })
        assertEquals(listOf<Map<String, Any>>(mapOf(AnalyticsParams.FLOW to "wipe", AnalyticsParams.CHOICE to "backup")), choices())
    }

    @Test
    fun wipe_failedExport_returnsToOffer_andDeletesNothing() {
        seedEntry()
        val vm = viewModel()
        vm.requestWipe()
        vm.chooseBackup()
        vm.backup(badTarget())
        awaitUntil { received.isNotEmpty() && !vm.busy.value }
        assertEquals(listOf<DataTransferEvent>(DataTransferEvent.BackupFailed), received.toList())
        assertEquals(DestructiveStage.OFFER, vm.prompt.value?.stage)
        vm.confirmAfterBackup() // not in the SAVED stage: ignored
        assertEquals(1, vehicleCount())
        assertEquals(null, runBlocking { settings.lastBackupAt.first() })
    }

    @Test
    fun wipe_savedBackup_needsSecondConfirmation_thenDeletes() {
        seedEntry()
        val vm = viewModel()
        vm.requestWipe()
        vm.chooseBackup()
        vm.backup(goodTarget())
        settle(vm)
        assertEquals(DestructiveStage.SAVED, vm.prompt.value?.stage)
        assertEquals(1, vehicleCount()) // the backup alone deletes nothing
        assertTrue(runBlocking { settings.lastBackupAt.first() } != null)
        vm.confirmAfterBackup()
        awaitUntil { received.contains(DataTransferEvent.DataDeleted) }
        assertTrue(received.contains(DataTransferEvent.DataDeleted))
        assertEquals(0, vehicleCount())
        assertEquals(null, vm.prompt.value)
    }

    @Test
    fun wipe_skip_deletesAndLogsSkip() {
        seedEntry()
        val vm = viewModel()
        vm.requestWipe()
        vm.chooseSkip()
        awaitUntil { received.contains(DataTransferEvent.DataDeleted) }
        assertEquals(0, vehicleCount())
        assertEquals(listOf<Map<String, Any>>(mapOf(AnalyticsParams.FLOW to "wipe", AnalyticsParams.CHOICE to "skip")), choices())
    }

    @Test
    fun restore_withNoEntries_skipsTheOffer() {
        val vm = viewModel()
        vm.requestRestore(uriOf("manifest.json" to manifest(2)))
        awaitUntil { received.isNotEmpty() && !vm.busy.value }
        assertEquals(listOf<DataTransferEvent>(DataTransferEvent.RestoreNewer), received.toList())
        assertEquals(null, vm.prompt.value)
        assertTrue(choices().isEmpty())
    }

    @Test
    fun restore_withUnbackedEntries_offersBackup_andSkipRestores() {
        seedEntry()
        val vm = viewModel()
        vm.requestRestore(uriOf("manifest.json" to manifest(2)))
        awaitUntil { vm.prompt.value != null }
        assertEquals(DestructiveFlow.RESTORE, vm.prompt.value?.flow)
        assertEquals(DestructiveStage.OFFER, vm.prompt.value?.stage)
        assertTrue(received.isEmpty()) // nothing restored yet
        vm.chooseSkip()
        awaitUntil { received.isNotEmpty() && !vm.busy.value }
        assertEquals(listOf<DataTransferEvent>(DataTransferEvent.RestoreNewer), received.toList())
        assertEquals(listOf<Map<String, Any>>(mapOf(AnalyticsParams.FLOW to "restore", AnalyticsParams.CHOICE to "skip")), choices())
    }

    @Test
    fun restore_backupCancelled_returnsToOffer_andRestoresNothing() {
        seedEntry()
        val vm = viewModel()
        vm.requestRestore(uriOf("manifest.json" to manifest(2)))
        awaitUntil { vm.prompt.value != null }
        vm.chooseBackup()
        vm.backup(null)
        assertEquals(DestructiveStage.OFFER, vm.prompt.value?.stage)
        assertTrue(received.isEmpty())
    }

    @Test
    fun restore_backedUpAfterNewestEdit_skipsTheOffer() {
        seedEntry()
        val vm = viewModel()
        runBlocking { settings.setLastBackupAt(System.currentTimeMillis()) }
        vm.requestRestore(uriOf("manifest.json" to manifest(2)))
        awaitUntil { received.isNotEmpty() && !vm.busy.value }
        assertEquals(null, vm.prompt.value)
        assertEquals(listOf<DataTransferEvent>(DataTransferEvent.RestoreNewer), received.toList())
    }

    @Test
    fun busyGuard_ignoresSecondRestore() {
        val vm = viewModel()
        val uri = uriOf("manifest.json" to manifest(2))
        vm.restore(uri)
        vm.restore(uri) // still busy: ignored
        awaitUntil { received.isNotEmpty() && !vm.busy.value }
        Thread.sleep(200)
        main.dispatcher.scheduler.runCurrent()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, received.size)
        assertEquals(1, failedReasons().size)
    }

    // ---- Restore preview ----

    private fun previewAndWait(vm: DataTransferViewModel, uri: Uri) {
        vm.previewRestore(uri)
        awaitUntil { vm.preview.value !is RestorePreviewState.Loading }
    }

    private fun previewEvents() = analytics.events.filter { it.first == AnalyticsEvents.RESTORE_PREVIEW }.map { it.second }

    @Test
    fun preview_cancel_changesNothing_andLogsCancelled() {
        seedEntry()
        val vm = viewModel()
        val attachmentsBefore = File(root, "attachments").list()!!.toList()
        previewAndWait(vm, uriOf("manifest.json" to manifest(1), "data.json" to "{}".toByteArray()))
        val state = vm.preview.value as RestorePreviewState.Ready
        assertEquals(0, state.backup.vehicles)
        assertEquals(1, state.device.vehicles)
        assertTrue(state.older)
        vm.cancelPreview()
        assertEquals(null, vm.preview.value)
        assertEquals(1, vehicleCount())
        assertEquals(attachmentsBefore, File(root, "attachments").list()!!.toList())
        assertTrue(received.isEmpty())
        assertEquals(
            listOf<Map<String, Any>>(mapOf(AnalyticsParams.OUTCOME to "cancelled", AnalyticsParams.OLDER to true)),
            previewEvents(),
        )
    }

    @Test
    fun preview_confirm_continuesToRestore_andLogsConfirmed() {
        val vm = viewModel()
        previewAndWait(vm, uriOf("manifest.json" to manifest(1), "data.json" to "{}".toByteArray()))
        vm.confirmPreview()
        awaitUntil { received.isNotEmpty() && !vm.busy.value }
        assertEquals(listOf<DataTransferEvent>(DataTransferEvent.Restored(0)), received.toList())
        assertEquals(mapOf<String, Any>(AnalyticsParams.OUTCOME to "confirmed", AnalyticsParams.OLDER to false), previewEvents().single())
    }

    @Test
    fun preview_newer_showsExistingError_andNeverConfirms() {
        val vm = viewModel()
        vm.previewRestore(uriOf("manifest.json" to manifest(2)))
        awaitUntil { received.isNotEmpty() }
        assertEquals(listOf<DataTransferEvent>(DataTransferEvent.RestoreNewer), received.toList())
        assertEquals(null, vm.preview.value)
        assertEquals(mapOf<String, Any>(AnalyticsParams.OUTCOME to "invalid", AnalyticsParams.OLDER to false), previewEvents().single())
    }
}
