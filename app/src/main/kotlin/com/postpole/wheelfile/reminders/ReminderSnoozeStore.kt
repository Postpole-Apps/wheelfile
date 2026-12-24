package com.postpole.wheelfile.reminders

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Snooze end (epoch millis) per reminder id, kept in DataStore under `reminder_snooze_until_<id>`, never in Room.
 * Delete all data clears these keys with the rest of the DataStore. Never exported in CSV or `.wheelfile`.
 */
@Singleton
class ReminderSnoozeStore @Inject constructor(private val dataStore: DataStore<Preferences>) {

    suspend fun all(): Map<Long, Long> = dataStore.data.first().toSnoozes()

    fun observeAll(): Flow<Map<Long, Long>> = dataStore.data.map { it.toSnoozes() }

    suspend fun snooze(reminderId: Long, until: Long) {
        dataStore.edit { it[key(reminderId)] = until }
    }

    suspend fun clear(reminderId: Long) {
        dataStore.edit { it.remove(key(reminderId)) }
    }

    /** Drops snoozes of reminders that no longer exist (deleted directly or through a vehicle or document). */
    suspend fun retainOnly(existingIds: Set<Long>) {
        val stale = all().keys - existingIds
        if (stale.isEmpty()) return
        dataStore.edit { prefs -> stale.forEach { prefs.remove(key(it)) } }
    }

    private fun Preferences.toSnoozes(): Map<Long, Long> = buildMap {
        for ((k, v) in asMap()) {
            if (!k.name.startsWith(PREFIX) || v !is Long) continue
            k.name.removePrefix(PREFIX).toLongOrNull()?.let { put(it, v) }
        }
    }

    companion object {
        const val PREFIX = "reminder_snooze_until_"
        fun key(reminderId: Long): Preferences.Key<Long> = longPreferencesKey(PREFIX + reminderId)
    }
}
