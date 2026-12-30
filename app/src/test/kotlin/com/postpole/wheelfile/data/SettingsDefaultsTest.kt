package com.postpole.wheelfile.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.postpole.wheelfile.data.db.DistanceUnit
import com.postpole.wheelfile.data.db.VolumeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsDefaultsTest {
    @get:Rule val temp = TemporaryFolder()

    private fun TestScope.newStore() =
        PreferenceDataStoreFactory.create(scope = CoroutineScope(StandardTestDispatcher(testScheduler))) {
            File(temp.newFolder(), "settings.preferences_pb")
        }

    @Test
    fun backupTimestamps_defaultToNullAndRoundTrip() = runTest {
        val settings = SettingsRepository(newStore())
        assertNull(settings.lastBackupAt.first())
        assertNull(settings.backupNudgeDismissedAt.first())
        settings.setLastBackupAt(111L)
        settings.setBackupNudgeDismissedAt(222L)
        assertEquals(111L, settings.lastBackupAt.first())
        assertEquals(222L, settings.backupNudgeDismissedAt.first())
    }

    @Test
    fun unsetDefaultsAreNullAnd14() = runTest {
        val settings = SettingsRepository(newStore())
        assertNull(settings.defaultDistanceUnit.first())
        assertNull(settings.defaultVolumeUnit.first())
        assertEquals(14, settings.defaultReminderLeadDays.first())
    }

    @Test
    fun setAndClearDistanceUnit_roundTrips() = runTest {
        val settings = SettingsRepository(newStore())
        settings.setDefaultDistanceUnit(DistanceUnit.MI)
        assertEquals(DistanceUnit.MI, settings.defaultDistanceUnit.first())
        settings.setDefaultDistanceUnit(null)
        assertNull(settings.defaultDistanceUnit.first())
    }

    @Test
    fun setAndClearVolumeUnit_roundTrips() = runTest {
        val settings = SettingsRepository(newStore())
        settings.setDefaultVolumeUnit(VolumeUnit.UK_GAL)
        assertEquals(VolumeUnit.UK_GAL, settings.defaultVolumeUnit.first())
        settings.setDefaultVolumeUnit(null)
        assertNull(settings.defaultVolumeUnit.first())
    }

    @Test
    fun volumeUnitKgIsRejected() = runTest {
        val settings = SettingsRepository(newStore())
        settings.setDefaultVolumeUnit(VolumeUnit.US_GAL)
        settings.setDefaultVolumeUnit(VolumeUnit.KG)
        assertEquals(VolumeUnit.US_GAL, settings.defaultVolumeUnit.first())
    }

    @Test
    fun unknownStoredUnitNamesFallBackToAutomatic() = runTest {
        val store = newStore()
        store.edit {
            it[stringPreferencesKey("default_distance_unit")] = "FURLONG"
            it[stringPreferencesKey("default_volume_unit")] = "KG"
        }
        val settings = SettingsRepository(store)
        assertNull(settings.defaultDistanceUnit.first())
        assertNull(settings.defaultVolumeUnit.first())
    }

    @Test
    fun leadDaysOutsideChoicesIsRejected_andCorruptValueFallsBackTo14() = runTest {
        val store = newStore()
        val settings = SettingsRepository(store)
        settings.setDefaultReminderLeadDays(7)
        settings.setDefaultReminderLeadDays(5)
        assertEquals(7, settings.defaultReminderLeadDays.first())

        store.edit { it[intPreferencesKey("default_reminder_lead_days")] = 5 }
        assertEquals(14, settings.defaultReminderLeadDays.first())
    }

    @Test
    fun reminderTime_defaultsToNineAndRoundTripsAllowedValues() = runTest {
        val settings = SettingsRepository(newStore())
        assertEquals(9 * 60, settings.reminderTimeMinutes.first())
        assertEquals(true, settings.setReminderTimeMinutes(18 * 60 + 30))
        assertEquals(18 * 60 + 30, settings.reminderTimeMinutes.first())
        settings.setReminderTimeMinutes(6 * 60)
        assertEquals(6 * 60, settings.reminderTimeMinutes.first())
        settings.setReminderTimeMinutes(22 * 60)
        assertEquals(22 * 60, settings.reminderTimeMinutes.first())
    }

    @Test
    fun reminderTime_outOfRangeOrOffStepIsRejected_andCorruptStoredValueFallsBackToNine() = runTest {
        val store = newStore()
        val settings = SettingsRepository(store)
        settings.setReminderTimeMinutes(18 * 60)
        listOf(5 * 60 + 30, 22 * 60 + 30, 23 * 60, -30, 18 * 60 + 10).forEach {
            assertEquals(false, settings.setReminderTimeMinutes(it))
            assertEquals(18 * 60, settings.reminderTimeMinutes.first())
        }
        listOf(3 * 60, 1439, -1, Int.MAX_VALUE, 9 * 60 + 7).forEach { bad ->
            store.edit { it[intPreferencesKey("reminder_time_minutes")] = bad }
            assertEquals("stored=$bad", 9 * 60, settings.reminderTimeMinutes.first())
        }
        // A value of the wrong type is also treated as corrupt rather than crashing the flow.
        store.edit {
            it.remove(intPreferencesKey("reminder_time_minutes"))
            it[stringPreferencesKey("reminder_time_minutes")] = "x"
        }
        assertEquals(9 * 60, settings.reminderTimeMinutes.first())
    }

    @Test
    fun leadDaysBoundariesZeroAnd30AreAccepted() = runTest {
        val settings = SettingsRepository(newStore())
        settings.setDefaultReminderLeadDays(0)
        assertEquals(0, settings.defaultReminderLeadDays.first())
        settings.setDefaultReminderLeadDays(30)
        assertEquals(30, settings.defaultReminderLeadDays.first())
    }
}
