package com.postpole.wheelfile.reminders

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NotificationSettingsIntentTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test fun appDisabled_firstIntentIsAppNotificationSettings_withPackage() {
        val first = NotificationSettingsIntent.build(context, appNotificationsEnabled = false).first()
        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, first.action)
        assertEquals(context.packageName, first.getStringExtra(Settings.EXTRA_APP_PACKAGE))
        assertNull(first.getStringExtra(Settings.EXTRA_CHANNEL_ID))
    }

    @Test fun appEnabled_firstIntentIsChannelSettings_withPackageAndChannelId() {
        val first = NotificationSettingsIntent.build(context, appNotificationsEnabled = true).first()
        assertEquals(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS, first.action)
        assertEquals(context.packageName, first.getStringExtra(Settings.EXTRA_APP_PACKAGE))
        assertEquals("reminders", first.getStringExtra(Settings.EXTRA_CHANNEL_ID))
    }

    @Test fun lastIntentIsAppDetails_withPackageUri() {
        listOf(true, false).forEach { enabled ->
            val last = NotificationSettingsIntent.build(context, enabled).last()
            assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, last.action)
            assertEquals("package:${context.packageName}", last.data.toString())
        }
    }

    @Test fun applicationContext_addsNewTaskFlag() {
        NotificationSettingsIntent.build(context, true).forEach {
            assertEquals(Intent.FLAG_ACTIVITY_NEW_TASK, it.flags and Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
