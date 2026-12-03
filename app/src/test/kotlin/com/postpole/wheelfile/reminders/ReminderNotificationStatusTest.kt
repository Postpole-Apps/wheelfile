package com.postpole.wheelfile.reminders

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
class ReminderNotificationStatusTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val manager = context.getSystemService(NotificationManager::class.java)

    @Test fun isBlocked_appDisabled_true() =
        assertTrue(ReminderNotificationStatus.isBlocked(false, NotificationManager.IMPORTANCE_DEFAULT))

    @Test fun isBlocked_channelNone_true() =
        assertTrue(ReminderNotificationStatus.isBlocked(true, NotificationManager.IMPORTANCE_NONE))

    @Test fun isBlocked_channelDefaultOrHigher_false() {
        assertFalse(ReminderNotificationStatus.isBlocked(true, NotificationManager.IMPORTANCE_DEFAULT))
        assertFalse(ReminderNotificationStatus.isBlocked(true, NotificationManager.IMPORTANCE_HIGH))
    }

    @Test fun isBlocked_noChannelYet_appEnabled_false() = assertFalse(ReminderNotificationStatus.isBlocked(true, null))

    @Test fun isBlocked_noChannelYet_appDisabled_true() = assertTrue(ReminderNotificationStatus.isBlocked(false, null))

    @Test fun read_followsNotificationsEnabled() {
        shadowOf(manager).setNotificationsEnabled(false)
        assertTrue(ReminderNotificationStatus.read(context))
        shadowOf(manager).setNotificationsEnabled(true)
        assertFalse(ReminderNotificationStatus.read(context))
    }

    @Test fun read_channelImportanceNone_true() {
        manager.createNotificationChannel(NotificationChannel("reminders", "Reminders", NotificationManager.IMPORTANCE_NONE))
        assertTrue(ReminderNotificationStatus.read(context))
    }

    @Test fun read_channelDefault_false() {
        manager.createNotificationChannel(NotificationChannel("reminders", "Reminders", NotificationManager.IMPORTANCE_DEFAULT))
        assertFalse(ReminderNotificationStatus.read(context))
    }
}
