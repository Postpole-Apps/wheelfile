package com.postpole.wheelfile.ads

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** The persisted `entries_milestone` count (issue #58). The wipe case is in `DataWiperTest`. */
class EntriesMilestoneStoreTest {
    @get:Rule val temp = TemporaryFolder()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dataStore by lazy {
        PreferenceDataStoreFactory.create(scope = scope) { File(temp.root, "prompt.preferences_pb") }
    }
    private val store by lazy { DataStoreProPromptStateStore(dataStore) }

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test fun entriesMilestoneCount_roundTripsThroughDataStore() = runBlocking {
        store.save(ProPromptState(entriesMilestoneCount = 1284))
        assertEquals(1284, store.load().entriesMilestoneCount)
        assertEquals(1284, dataStore.data.first()[intPreferencesKey("pro_prompt_entries_milestone_count")])
    }

    @Test fun missingKey_loadsAsZero() = runBlocking {
        assertEquals(0, store.load().entriesMilestoneCount)
        dataStore.edit { it[intPreferencesKey("pro_prompt_session_count")] = 4 }
        assertEquals(0, store.load().entriesMilestoneCount)
        assertTrue(store.load().pending.isEmpty())
    }
}
