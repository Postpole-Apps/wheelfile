package com.postpole.wheelfile.reminders

import android.app.NotificationManager
import android.content.Context

/** Whether reminder notifications can reach the user. Read-only: never requests a permission. */
object ReminderNotificationStatus {
    /** channelImportance is null while the "reminders" channel has not been created yet (before the first post). */
    fun isBlocked(appNotificationsEnabled: Boolean, channelImportance: Int?): Boolean =
        !appNotificationsEnabled || channelImportance == NotificationManager.IMPORTANCE_NONE

    fun read(context: Context): Boolean = isBlocked(
        appNotificationsEnabled = AndroidReminderNotifier.canNotify(context),
        channelImportance = context.getSystemService(NotificationManager::class.java)
            .getNotificationChannel(AndroidReminderNotifier.CHANNEL_ID)?.importance,
    )
}
