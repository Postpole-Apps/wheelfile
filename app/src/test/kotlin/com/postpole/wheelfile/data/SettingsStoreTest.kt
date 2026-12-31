package com.postpole.wheelfile.data

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.postpole.wheelfile.analytics.Analytics
import com.postpole.wheelfile.analytics.AnalyticsEvents
import com.postpole.wheelfile.analytics.CrashArea
import com.postpole.wheelfile.analytics.FakeCrashReporter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** A damaged settings file must not stop the app from starting. */
class SettingsStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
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
    private val key = stringPreferencesKey("some_setting")

    @After fun tearDown() = scope.cancel()

    private fun file() = File(tmp.root, "settings.preferences_pb")

    private fun guarded(f: File = file()): DataStore<Preferences> =
        createSettingsDataStore(SettingsResetReporter(crash, analytics), scope) { f }

    /** A file the way the app writes it (made by a separate store, so no file has two live stores). */
    private fun validBytes(): ByteArray = runBlocking {
        val f = File(tmp.root, "source.preferences_pb")
        val source = PreferenceDataStoreFactory.create(scope = scope) { f }
        source.edit { it[key] = "a value long enough to be cut in the middle" }
        f.readBytes()
    }

    private fun truncatedFile(): File = file().apply { writeBytes(validBytes().let { it.copyOf(it.size - 10) }) }

    @Test fun today_aGarbageFileThrowsOnEveryRead() = runBlocking {
        val f = file().apply { writeBytes(ByteArray(64) { (it * 37 + 11).toByte() }) }
        val plain = PreferenceDataStoreFactory.create(scope = scope) { f } // no corruption handler: the old behaviour
        repeat(2) {
            try {
                plain.data.first()
                fail("expected a CorruptionException")
            } catch (e: CorruptionException) {
                // the app would fail here, on every launch
            }
        }
    }

    @Test fun garbageBytes_readAsDefaults() = runBlocking {
        val store = guarded(file().apply { writeBytes(ByteArray(64) { (it * 37 + 11).toByte() }) })
        assertTrue(store.data.first().asMap().isEmpty())
        store.edit { it[key] = "after reset" }
        assertEquals("after reset", store.data.first()[key])
    }

    @Test fun truncatedProtobuf_readsAsDefaults() = runBlocking {
        val store = guarded(truncatedFile())
        assertTrue(store.data.first().asMap().isEmpty())
        assertEquals(listOf(CrashArea.DATASTORE), crash.areas)
    }

    @Test fun validFile_isReadAsBeforeAndNeverReplaced() = runBlocking {
        val bytes = validBytes()
        val f = file().apply { writeBytes(bytes) }
        val store = guarded(f)
        assertEquals("a value long enough to be cut in the middle", store.data.first()[key])
        assertTrue(bytes.contentEquals(f.readBytes()))
        assertTrue(crash.nonFatals.isEmpty())
        assertTrue(events.isEmpty())
    }

    @Test fun theResetIsReportedOncePerProcess_notOnEveryRead() = runBlocking {
        val store = guarded(file().apply { writeBytes(ByteArray(64) { (it * 37 + 11).toByte() }) })
        repeat(3) { store.data.first() }
        assertEquals(listOf(CrashArea.DATASTORE), crash.areas)
        assertEquals(1, events.count { it.first == AnalyticsEvents.SETTINGS_STORE_RESET })
        assertTrue(events.single().second.isEmpty())
    }

    @Test fun reporterRecordsOnlyAReasonEnum() {
        val reporter = SettingsResetReporter(crash, analytics)
        repeat(5) { reporter.onReset() }
        assertEquals(1, crash.nonFatals.size)
        val everything = crash.everythingRecorded().joinToString("\n")
        assertTrue(everything.contains("corrupt_file"))
        assertFalse(everything.contains(tmp.root.path))
        assertFalse(everything.contains("preferences_pb"))
    }
}
