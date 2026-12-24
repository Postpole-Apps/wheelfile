package com.postpole.wheelfile.widget

import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver

/** Entry point the launcher talks to (declared in the manifest with `res/xml/wheelfile_widget_info.xml`). */
class WheelfileWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = WheelfileWidget()
}
