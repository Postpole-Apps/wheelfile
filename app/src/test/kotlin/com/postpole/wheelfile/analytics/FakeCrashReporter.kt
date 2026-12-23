package com.postpole.wheelfile.analytics

import java.util.concurrent.CopyOnWriteArrayList

/** Records everything a flow reports, and what Crashlytics would receive after sanitising. */
class FakeCrashReporter : CrashReporter {
    val breadcrumbs = CopyOnWriteArrayList<String>()
    val nonFatals = CopyOnWriteArrayList<Pair<String, Throwable>>()
    val keys = LinkedHashMap<String, String>()

    override fun log(breadcrumb: String) {
        breadcrumbs += breadcrumb
    }

    override fun recordNonFatal(area: String, throwable: Throwable) {
        nonFatals += area to throwable
    }

    override fun setKey(name: String, value: String) {
        keys[name] = value
    }

    val areas: List<String> get() = nonFatals.map { it.first }

    /** Every string that would leave the device: breadcrumbs, key values, and sanitised non-fatal messages and traces. */
    fun everythingRecorded(): List<String> = breadcrumbs + keys.keys + keys.values + nonFatals.flatMap { (area, t) ->
        val sanitized = sanitizedFailure(area, t)
        listOf(area, sanitized.message.orEmpty(), sanitized.stackTraceToString())
    }
}
