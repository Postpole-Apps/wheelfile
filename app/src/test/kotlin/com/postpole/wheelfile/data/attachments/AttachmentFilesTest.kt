package com.postpole.wheelfile.data.attachments

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.postpole.wheelfile.analytics.Analytics
import com.postpole.wheelfile.analytics.AnalyticsEvents
import com.postpole.wheelfile.analytics.AnalyticsParams
import com.postpole.wheelfile.analytics.CrashArea
import com.postpole.wheelfile.analytics.FakeCrashReporter
import com.postpole.wheelfile.data.AppDatabase
import com.postpole.wheelfile.data.db.OwnerType
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class AttachmentFilesTest {
    @get:Rule val temp = TemporaryFolder()
    private lateinit var db: AppDatabase
    private lateinit var dir: File
    private val crash = FakeCrashReporter()
    private val events = mutableListOf<Pair<String, Map<String, Any>>>()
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
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        dir = temp.newFolder("attachments")
    }

    @After
    fun tearDown() = db.close()

    private fun store() = AttachmentStore(
        dir, db.attachmentDao(), { null }, { "image/jpeg" }, { false }, { 1L }, crash,
        AttachmentIssueReporter(crash, analytics),
    )

    @Test
    fun checkClassifiesMissingEmptyAndDirectoryFiles() {
        assertEquals(AttachmentProblem.MISSING, AttachmentFiles.check(File(dir, "gone.jpg")))
        assertEquals(AttachmentProblem.EMPTY, AttachmentFiles.check(File(dir, "empty.jpg").apply { createNewFile() }))
        assertEquals(AttachmentProblem.UNREADABLE, AttachmentFiles.check(dir))
        assertNull(AttachmentFiles.check(File(dir, "ok.jpg").apply { writeText("x") }))
    }

    @Test
    fun thumbnailOfAMissingOrEmptyFileFailsWithoutThrowing() {
        val results = listOf(File(dir, "gone.jpg"), File(dir, "empty.jpg").apply { createNewFile() }).map { AttachmentFiles.decodeThumbnail(it) }

        assertEquals(listOf(AttachmentProblem.MISSING, AttachmentProblem.EMPTY), results.map { (it as ThumbnailResult.Failed).problem })
    }

    private fun problemFor(decode: (String, android.graphics.BitmapFactory.Options) -> android.graphics.Bitmap?): AttachmentProblem {
        val file = File(dir, "photo.jpg").apply { writeText("bytes") }
        return (AttachmentFiles.decodeThumbnail(file, decode = decode) as ThumbnailResult.Failed).problem
    }

    @Test
    fun aDecoderThatReturnsNullThrowsOrRunsOutOfMemoryGivesAPlaceholderProblem() {
        fun sized(o: android.graphics.BitmapFactory.Options) {
            o.outWidth = 100
            o.outHeight = 100
        }
        // Unreadable bounds (a corrupt file): the decoder leaves the size at 0 or less.
        assertEquals(AttachmentProblem.NOT_DECODABLE, problemFor { _, _ -> null })
        assertEquals(AttachmentProblem.NOT_DECODABLE, problemFor { _, o -> if (o.inJustDecodeBounds) sized(o); null })
        assertEquals(AttachmentProblem.NOT_DECODABLE, problemFor { _, o -> if (o.inJustDecodeBounds) sized(o); throw IllegalStateException("boom") })
        assertEquals(AttachmentProblem.OUT_OF_MEMORY, problemFor { _, o -> if (o.inJustDecodeBounds) sized(o); null.also { throw OutOfMemoryError() } })
    }

    @Test
    fun aMissingFileIsReportedOncePerSessionPerAttachmentWithoutIdentifiers() {
        val issues = store().issues
        issues.report(7L, AttachmentProblem.MISSING, AttachmentWhere.DOCUMENT)
        issues.report(7L, AttachmentProblem.MISSING, AttachmentWhere.DOCUMENT)
        issues.report(8L, AttachmentProblem.EMPTY, AttachmentWhere.ENTRY)

        assertEquals(listOf(CrashArea.ATTACHMENT, CrashArea.ATTACHMENT), crash.areas)
        assertEquals(listOf("attachment:missing", "attachment:missing"), crash.breadcrumbs)
        assertEquals(
            listOf(
                AnalyticsEvents.ATTACHMENT_MISSING to mapOf(AnalyticsParams.WHERE to "document"),
                AnalyticsEvents.ATTACHMENT_MISSING to mapOf(AnalyticsParams.WHERE to "entry"),
            ),
            events,
        )
        assertTrue(crash.everythingRecorded().any { it.contains("file_missing") })
    }

    @Test
    fun removingAnAttachmentWhoseFileIsGoneDeletesTheRowAndFreesASlot() = runBlocking {
        val store = store()
        db.attachmentDao().insert(
            com.postpole.wheelfile.data.db.Attachment(
                ownerType = OwnerType.DOCUMENT, ownerId = 1, fileName = "gone.jpg", mimeType = "image/jpeg", sizeBytes = 5, createdAt = 1,
            ),
        )
        val leftover = File(dir, "other.jpg").apply { writeText("x") }
        val row = db.attachmentDao().getAll().single()
        assertEquals(1, db.attachmentDao().count())

        store.delete(row)

        assertEquals(0, db.attachmentDao().count())
        assertFalse(store.fileFor(row.fileName).exists())
        assertTrue("other files are untouched", leftover.exists())
    }
}
