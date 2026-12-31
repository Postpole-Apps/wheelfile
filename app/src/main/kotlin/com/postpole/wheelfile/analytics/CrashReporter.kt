package com.postpole.wheelfile.analytics

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.crashlytics.FirebaseCrashlytics
import java.util.Locale

/** Areas of the risky flows. The value is the only thing that identifies a flow in Crashlytics. */
object CrashArea {
    const val RESTORE = "restore"
    const val IMPORT = "import"
    const val PDF = "pdf"
    const val ATTACHMENT = "attachment"
    const val REMINDER_WORKER = "reminder_worker"
    const val DATASTORE = "datastore"
}

/** The reason recorded when an [OutOfMemoryError] is caught at the edge of a user action. */
const val REASON_OUT_OF_MEMORY = "out_of_memory"

/** Non-identifying Crashlytics custom keys, set once per session. Values are enums or counts only. */
object CrashKeys {
    const val ENTITLEMENT = "entitlement"
    const val VEHICLE_COUNT = "vehicle_count"
    const val ENTRY_BUCKET = "entry_bucket"
    const val APP_LANGUAGE = "app_language"

    fun entitlement(ownsPro: Boolean, ownsRemoveAds: Boolean): String = when {
        ownsPro -> "pro"
        ownsRemoveAds -> "remove_ads"
        else -> "free"
    }

    /** `0`, `1-19`, `20-99` or `100+`. */
    fun entryBucket(entries: Int): String = when {
        entries <= 0 -> "0"
        entries < 20 -> "1-19"
        entries < 100 -> "20-99"
        else -> "100+"
    }

    /** The shipped languages, else `other`: never a free-form locale string. */
    fun language(tag: String?): String {
        val lang = tag?.substringBefore('-')?.lowercase(Locale.ROOT)
        return if (lang == "en" || lang == "de" || lang == "fr" || lang == "es") lang else "other"
    }
}

/**
 * Crash reporting seam for the risky flows (restore, import, PDF, attachment copy, reminder worker).
 * Never pass file names, URIs, vehicle names, plates, VINs, notes, amounts or exception messages that embed them.
 */
interface CrashReporter {
    /** A breadcrumb. Fixed wording by area, e.g. `restore:start`. */
    fun log(breadcrumb: String)

    /** One non-fatal for a handled failure in [area]. Implementations must not forward the throwable's message. */
    fun recordNonFatal(area: String, throwable: Throwable)

    /** [value] must be an enum value or a count rendered as text. */
    fun setKey(name: String, value: String)
}

/** What actually reaches Crashlytics: a message built from the area and the cause's class name, never the cause's text. */
class HandledFailure(area: String, reason: String, cause: Throwable) :
    Exception("handled failure in $area: $reason") {
    init {
        stackTrace = cause.stackTrace
    }
}

/** A handled failure that has no exception behind it, only a reason enum (for example `too_large`). */
class FlowFailure(val reason: String) : Exception(reason)

/** Builds the sanitised throwable. The cause's message is dropped; its class name and stack trace are kept. */
fun sanitizedFailure(area: String, throwable: Throwable): HandledFailure {
    val reason = (throwable as? FlowFailure)?.reason ?: throwable.javaClass.simpleName.ifBlank { "unknown" }
    return HandledFailure(area, reason, throwable)
}

/** Sets the four non-identifying session keys. Only enum values and bucketed counts go in. */
fun CrashReporter.setSessionKeys(
    ownsPro: Boolean,
    ownsRemoveAds: Boolean,
    vehicleCount: Int,
    entryCount: Int,
    languageTag: String?,
) {
    setKey(CrashKeys.ENTITLEMENT, CrashKeys.entitlement(ownsPro, ownsRemoveAds))
    setKey(CrashKeys.VEHICLE_COUNT, vehicleCount.toString())
    setKey(CrashKeys.ENTRY_BUCKET, CrashKeys.entryBucket(entryCount))
    setKey(CrashKeys.APP_LANGUAGE, CrashKeys.language(languageTag))
}

object NoOpCrashReporter : CrashReporter {
    override fun log(breadcrumb: String) = Unit
    override fun recordNonFatal(area: String, throwable: Throwable) = Unit
    override fun setKey(name: String, value: String) = Unit
}

class FirebaseCrashReporter(private val crashlytics: FirebaseCrashlytics) : CrashReporter {
    override fun log(breadcrumb: String) = crashlytics.log(breadcrumb)

    override fun recordNonFatal(area: String, throwable: Throwable) =
        crashlytics.recordException(sanitizedFailure(area, throwable))

    override fun setKey(name: String, value: String) = crashlytics.setCustomKey(name, value)
}

/** Firebase when this build has a google-services.json, otherwise [NoOpCrashReporter] (same rule as [createAnalytics]). */
fun createCrashReporter(context: Context): CrashReporter {
    val configured = runCatching { FirebaseApp.getApps(context).isNotEmpty() }.getOrDefault(false)
    if (!configured) return NoOpCrashReporter
    return FirebaseCrashReporter(FirebaseCrashlytics.getInstance())
}
