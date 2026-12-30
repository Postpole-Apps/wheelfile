package com.postpole.wheelfile.data.attachments

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.postpole.wheelfile.analytics.Analytics
import com.postpole.wheelfile.analytics.AnalyticsEvents
import com.postpole.wheelfile.analytics.AnalyticsParams
import com.postpole.wheelfile.analytics.CrashArea
import com.postpole.wheelfile.analytics.CrashReporter
import com.postpole.wheelfile.analytics.FlowFailure
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** Why an attachment file can't be shown. The enum name is the only thing that reaches Crashlytics. */
enum class AttachmentProblem(val id: String) {
    MISSING("missing"),
    UNREADABLE("unreadable"),
    EMPTY("empty"),
    NOT_DECODABLE("not_decodable"),
    OUT_OF_MEMORY("out_of_memory"),
}

/** Where the problem was met: the `where` param of `attachment_missing`. */
enum class AttachmentWhere(val id: String) { ENTRY("entry"), DOCUMENT("document"), PDF("pdf") }

sealed interface ThumbnailResult {
    class Loaded(val bitmap: Bitmap) : ThumbnailResult
    data class Failed(val problem: AttachmentProblem) : ThumbnailResult
}

/** Checks and decodes private attachment files without ever throwing. */
object AttachmentFiles {
    /** Null when [file] is a non-empty, readable regular file. */
    fun check(file: File): AttachmentProblem? = try {
        when {
            !file.exists() -> AttachmentProblem.MISSING
            !file.isFile || !file.canRead() -> AttachmentProblem.UNREADABLE
            file.length() == 0L -> AttachmentProblem.EMPTY
            else -> null
        }
    } catch (_: SecurityException) {
        AttachmentProblem.UNREADABLE
    }

    /** A small preview, decoded with a sample size so a large photo never fills memory. */
    fun decodeThumbnail(
        file: File,
        targetPx: Int = 480,
        /** The platform decoder; tests replace it to simulate a null result or an OutOfMemoryError. */
        decode: (String, BitmapFactory.Options) -> Bitmap? = { path, options -> BitmapFactory.decodeFile(path, options) },
    ): ThumbnailResult {
        check(file)?.let { return ThumbnailResult.Failed(it) }
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            decode(file.path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return ThumbnailResult.Failed(AttachmentProblem.NOT_DECODABLE)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= targetPx && bounds.outHeight / (sample * 2) >= targetPx) sample *= 2
            val bitmap = decode(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
            if (bitmap == null) ThumbnailResult.Failed(AttachmentProblem.NOT_DECODABLE) else ThumbnailResult.Loaded(bitmap)
        } catch (_: OutOfMemoryError) {
            ThumbnailResult.Failed(AttachmentProblem.OUT_OF_MEMORY)
        } catch (_: Exception) {
            ThumbnailResult.Failed(AttachmentProblem.NOT_DECODABLE)
        }
    }
}

/**
 * Records a missing or unreadable attachment file once per session per attachment: one breadcrumb, one non-fatal and one
 * GA4 `attachment_missing`. Only the row id (or a staged file's random name as a de-dupe key) and the reason enum are used;
 * nothing that identifies a file leaves the device.
 */
@Singleton
class AttachmentIssueReporter @Inject constructor(
    private val crash: CrashReporter,
    private val analytics: Analytics,
) {
    private val seen = ConcurrentHashMap.newKeySet<String>()

    /** [key] identifies the attachment for de-duplication only: `id:<row id>` or `staged:<random file name>`. */
    fun report(key: String, problem: AttachmentProblem, where: AttachmentWhere) {
        if (!seen.add(key)) return
        crash.log("attachment:missing")
        crash.recordNonFatal(CrashArea.ATTACHMENT, FlowFailure("file_${problem.id}"))
        analytics.logEvent(AnalyticsEvents.ATTACHMENT_MISSING, mapOf(AnalyticsParams.WHERE to where.id))
    }

    fun report(attachmentId: Long, problem: AttachmentProblem, where: AttachmentWhere) =
        report("id:$attachmentId", problem, where)
}
