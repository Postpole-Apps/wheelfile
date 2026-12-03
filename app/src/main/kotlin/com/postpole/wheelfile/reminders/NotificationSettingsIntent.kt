package com.postpole.wheelfile.reminders

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.provider.Settings

/** The system screens that can fix blocked reminder notifications, in the order to try them. */
object NotificationSettingsIntent {
    fun build(context: Context, appNotificationsEnabled: Boolean): List<Intent> {
        val pkg = context.packageName
        val intents = mutableListOf<Intent>()
        if (!appNotificationsEnabled) {
            intents += Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, pkg)
        } else {
            intents += Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, pkg)
                .putExtra(Settings.EXTRA_CHANNEL_ID, AndroidReminderNotifier.CHANNEL_ID)
        }
        intents += Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null))
        if (!context.isActivity()) intents.forEach { it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        return intents
    }

    private fun Context.isActivity(): Boolean {
        var c: Context? = this
        while (c is ContextWrapper) {
            if (c is Activity) return true
            c = c.baseContext
        }
        return false
    }
}
