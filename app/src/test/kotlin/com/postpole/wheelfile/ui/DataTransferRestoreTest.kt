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
        val wiper = DataWiper.Factory(
            context, RoomTransactor(db), db.vehicleDao(), db.reminderDao(), db.attachmentDao(), db.customCategoryDao(), store, dataStore,
        )
        val vm = DataTransferViewModel(
            context, CsvExporter(db), backups, AdsPolicy({ 0L }, 0L, true), wiper,
            ProPromptPolicy({ 0L }, InMemoryProPromptStateStore()), analytics,
            com.postpole.wheelfile.data.SettingsRepository(dataStore), NoOpCrashReporter,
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
}
