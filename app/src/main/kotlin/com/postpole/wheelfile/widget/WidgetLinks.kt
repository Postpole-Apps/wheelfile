package com.postpole.wheelfile.widget

import android.content.Context
import android.content.Intent
import com.postpole.wheelfile.MainActivity
import com.postpole.wheelfile.domain.shortcut.ShortcutKind
import com.postpole.wheelfile.shortcut.ShortcutPublisher

/** The intents a widget tap sends to [MainActivity]. The add button reuses the launcher-shortcut deep link of #87. */
object WidgetLinks {
    const val ACTION_OPEN_REMINDERS = "com.postpole.wheelfile.action.OPEN_REMINDERS"

    /** Marks a shortcut-style intent as coming from the widget, so it is counted as `widget_tap` rather than `shortcut_opened`. */
    const val EXTRA_FROM_WIDGET = "com.postpole.wheelfile.extra.FROM_WIDGET"

    fun remindersIntent(context: Context): Intent =
        Intent(ACTION_OPEN_REMINDERS).setClass(context, MainActivity::class.java).putExtra(EXTRA_FROM_WIDGET, true)

    /** The fill-up or charge form deep link. [vehicleId] is re-checked by `ShortcutTargetResolver` when the tap is handled. */
    fun addIntent(context: Context, kind: ShortcutKind, vehicleId: Long?): Intent =
        Intent(kind.action).setClass(context, MainActivity::class.java).apply {
            if (vehicleId != null) putExtra(ShortcutPublisher.EXTRA_VEHICLE_ID, vehicleId)
            putExtra(EXTRA_FROM_WIDGET, true)
        }

    /** The normal launcher start, for the "get started" state. */
    fun startIntent(context: Context): Intent =
        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClass(context, MainActivity::class.java)

    fun isFromWidget(intent: Intent?): Boolean = intent?.getBooleanExtra(EXTRA_FROM_WIDGET, false) == true

    fun isOpenReminders(intent: Intent?): Boolean = intent?.action == ACTION_OPEN_REMINDERS
}
