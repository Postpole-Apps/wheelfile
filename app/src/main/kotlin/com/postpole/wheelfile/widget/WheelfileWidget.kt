package com.postpole.wheelfile.widget

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.color.ColorProvider
import androidx.glance.LocalContext
import com.postpole.wheelfile.R
import com.postpole.wheelfile.ui.common.label
import com.postpole.wheelfile.domain.shortcut.ShortcutKind
import com.postpole.wheelfile.domain.widget.WidgetAddButton
import com.postpole.wheelfile.domain.widget.WidgetDue
import com.postpole.wheelfile.domain.widget.WidgetReminder
import com.postpole.wheelfile.domain.widget.WidgetState
import com.postpole.wheelfile.ui.common.formatNumber

/**
 * The home-screen widget: the most urgent open reminder and a one-tap fill-up / charge button. The state is read from the
 * database each time Glance asks for content ([WidgetStateLoader]); [WidgetRefresher] and the daily reminder worker ask
 * for that, so there is no periodic work of its own (`updatePeriodMillis` is 0) and no exact alarm.
 */
class WheelfileWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val state = WidgetStateLoader.load(context)
        provideContent { WidgetContent(state) }
    }
}

// Light / dark follow the system through ColorProvider(day, night).
private val Surface = ColorProvider(day = Color(0xFFFFFBFF), night = Color(0xFF211A16))
private val OnSurface = ColorProvider(day = Color(0xFF211A16), night = Color(0xFFEDE0DA))
private val OnSurfaceVariant = ColorProvider(day = Color(0xFF52443C), night = Color(0xFFD7C2B8))
private val Primary = ColorProvider(day = Color(0xFF99460C), night = Color(0xFFFFB68F))
private val OnPrimary = ColorProvider(day = Color(0xFFFFFFFF), night = Color(0xFF532200))

@androidx.compose.runtime.Composable
private fun WidgetContent(state: WidgetState) {
    val context = LocalContext.current
    val base = GlanceModifier.fillMaxSize().background(Surface).cornerRadius(20.dp).padding(horizontal = 12.dp, vertical = 8.dp)
    when (state) {
        WidgetState.GetStarted -> Box(
            modifier = base.clickable(actionStartActivity(WidgetLinks.startIntent(context))),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                context.getString(R.string.widget_get_started),
                style = TextStyle(color = OnSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium),
                maxLines = 2,
            )
        }
        is WidgetState.Ready -> Row(modifier = base, verticalAlignment = Alignment.CenterVertically) {
            Column(
                modifier = GlanceModifier.defaultWeight().fillMaxHeight()
                    .clickable(actionStartActivity(WidgetLinks.remindersIntent(context))),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val next = state.next
                if (next == null) {
                    Text(
                        context.getString(R.string.widget_all_caught_up),
                        style = TextStyle(color = OnSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium),
                        maxLines = 2,
                    )
                } else {
                    Text(
                        reminderRowText(context, next),
                        style = TextStyle(color = OnSurface, fontSize = 13.sp, fontWeight = FontWeight.Medium),
                        maxLines = 2,
                    )
                }
            }
            Spacer(GlanceModifier.width(8.dp))
            AddButton(context, state.add)
        }
    }
}

@androidx.compose.runtime.Composable
private fun AddButton(context: Context, add: WidgetAddButton) {
    val label = if (add.kind == ShortcutKind.CHARGE) R.string.widget_add_charge else R.string.widget_add_fillup
    Box(
        modifier = GlanceModifier.background(Primary).cornerRadius(16.dp).padding(horizontal = 12.dp, vertical = 8.dp)
            .clickable(actionStartActivity(WidgetLinks.addIntent(context, add.kind, add.vehicleId))),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            context.getString(label),
            style = TextStyle(color = OnPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold),
            maxLines = 1,
        )
    }
}

/** "Oil change · Golf · In 12 days" using the same due wording as the Reminders screen. */
internal fun reminderRowText(context: Context, reminder: WidgetReminder): String {
    val res = context.resources
    val due = when (val d = reminder.due) {
        WidgetDue.Overdue -> context.getString(R.string.reminder_overdue)
        WidgetDue.Today -> context.getString(R.string.reminder_due_today)
        is WidgetDue.InDays -> res.getQuantityString(R.plurals.reminder_in_days, d.days, d.days)
        is WidgetDue.DistanceLeft ->
            context.getString(R.string.reminder_about_left_short, formatNumber(d.distance, 0), context.getString(d.unit.label()))
        WidgetDue.DueSoon -> context.getString(R.string.reminder_due_soon)
    }
    return context.getString(R.string.widget_reminder_row, reminder.title, reminder.vehicleName, due)
}
