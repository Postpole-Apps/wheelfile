package com.postpole.wheelfile.ui

import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.postpole.wheelfile.DbRule
import com.postpole.wheelfile.MainDispatcherRule
import com.postpole.wheelfile.ads.AdsPolicy
import com.postpole.wheelfile.analytics.Analytics
import com.postpole.wheelfile.analytics.AnalyticsEvents
import com.postpole.wheelfile.analytics.AnalyticsParams
import com.postpole.wheelfile.analytics.CrashArea
import com.postpole.wheelfile.analytics.FakeCrashReporter
import com.postpole.wheelfile.analytics.FlowFailure
import com.postpole.wheelfile.analytics.sanitizedFailure
import com.postpole.wheelfile.data.AppDatabase
import com.postpole.wheelfile.data.SettingsRepository
import com.postpole.wheelfile.data.attachments.AttachmentStore
import com.postpole.wheelfile.data.attachments.SourceOpener
import com.postpole.wheelfile.data.attachments.StageResult
import com.postpole.wheelfile.data.backup.VehiclePdfExporter
import com.postpole.wheelfile.importer.ImportService
import com.postpole.wheelfile.mainAndRules
import com.postpole.wheelfile.ui.importer.ImportReader
import com.postpole.wheelfile.ui.importer.ImportUiState
import com.postpole.wheelfile.ui.importer.ImportViewModel
import com.postpole.wheelfile.ui.report.PdfEvent
import com.postpole.wheelfile.ui.report.PdfReportViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.OutputStream
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList

/** An OutOfMemoryError at the edge of an import, an attachment copy or a PDF build ends in a message, with nothing kept (issue #136). */
@RunWith(RobolectricTestRunner::class)
class LowMemoryRecoveryTest {
    private val dbRule = DbRule()
    private var db: AppDatabase by dbRule

    @get:Rule val chain: RuleChain = mainAndRules(MainDispatcherRule(), dbRule)

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val crash = FakeCrashReporter()
    private val events = CopyOnWriteArrayList<Pair<String, Map<String, Any>>>()
    private lateinit var scope: CoroutineScope
    private lateinit var root: File

    private val analytics = object : Analytics {
        override fun logEvent(name: String, params: Map<String, Any>) {
            events += name to params
        }
        override fun setUserProperty(name: String, value: String?) = Unit
        override fun logScreenView(screenName: String) = Unit
        override fun recordNonFatal(throwable: Throwable) = Unit
    }

    @Before
    fun setUp() {
        db = dbRule.inMemory()
        scope = CoroutineScope(Dispatchers.Default)
        root = File.createTempFile("low-memory", "").apply {
            delete()
            mkdirs()
        }
    }

    @After
    fun tearDown() {
        scope.cancel()
        root.deleteRecursively()
    }

    private fun assertOneOutOfMemory(area: String, where: String) {
        assertEquals(listOf(area), crash.areas)
        val failure = crash.nonFatals.single().second
        assertEquals("out_of_memory", (failure as FlowFailure).reason)
        assertTrue(sanitizedFailure(area, failure).message!!.endsWith("out_of_memory"))
        assertEquals(listOf(AnalyticsEvents.LOW_MEMORY_RECOVERED to mapOf<String, Any>(AnalyticsParams.WHERE to where)), events.toList())
    }

    @Test fun anImportThatRunsOutOfMemoryReadingEndsInTheCouldntReadMessageAndWritesNothing() = runBlocking {
        val dataStore = PreferenceDataStoreFactory.create(scope = scope) { File(root, "prefs.preferences_pb") }
        val service = ImportService(db, { false }, { 1_000L }, { Locale.GERMANY })
        val vm = ImportViewModel(
            service, db.vehicleDao(), SettingsRepository(dataStore), crash, analytics,
            ImportReader { _, _ -> throw OutOfMemoryError("test") },
        )

        vm.onPicked(Uri.parse("content://example/history.csv"))

        assertEquals(ImportUiState.Unsupported, withTimeout(20_000) { vm.state.first { it is ImportUiState.Unsupported } })
        assertEquals(emptyList<Any>(), db.vehicleDao().getAll())
        assertEquals(listOf("import:read", "import:out_of_memory"), crash.breadcrumbs)
        assertOneOutOfMemory(CrashArea.IMPORT, "import")
    }

    @Test fun anAttachmentThatRunsOutOfMemoryLeavesNoFileAndNoRow() = runBlocking {
        val dir = File(root, "attachments")
        val store = AttachmentStore(
            dir = dir,
            dao = db.attachmentDao(),
            opener = SourceOpener {
                object : java.io.InputStream() {
                    override fun read(): Int = throw OutOfMemoryError("test")
                    override fun read(b: ByteArray, off: Int, len: Int): Int = throw OutOfMemoryError("test")
                }
            },
            mimeOf = { "image/jpeg" },
            isPro = { true },
            clock = { 1_000L },
            crash = crash,
            analytics = analytics,
        )

        val result = store.add("content://example/photo", com.postpole.wheelfile.data.db.OwnerType.DOCUMENT, 1L)

        assertEquals(StageResult.TooLarge, result)
        assertEquals("no partial file is left behind", 0, dir.list()?.size ?: 0)
        assertEquals(0, db.attachmentDao().count())
        assertOneOutOfMemory(CrashArea.ATTACHMENT, "attachment")
    }

    @Test fun aReportThatRunsOutOfMemoryEndsInTooLargeAndLeavesNoFile() = runBlocking {
        val exporter = object : VehiclePdfExporter(context, db) {
            override suspend fun export(vehicleId: Long, out: OutputStream): Int? {
                out.write(1) // some bytes are already on disk when memory runs out
                throw OutOfMemoryError("test")
            }
        }
        val vm = PdfReportViewModel(context, exporter, AdsPolicy({ 0L }, 0, false), { true }, crash, analytics)

        vm.share(vehicleId = 1)

        assertEquals(PdfEvent.TooLarge, vm.events.first())
        assertEquals(0, File(context.cacheDir, "reports").list()?.size ?: 0)
        assertEquals(listOf("pdf:start", "pdf:out_of_memory"), crash.breadcrumbs)
        assertOneOutOfMemory(CrashArea.PDF, "pdf")
    }
}
