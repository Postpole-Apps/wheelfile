package com.postpole.wheelfile.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.postpole.wheelfile.MainActivity
import com.postpole.wheelfile.domain.shortcut.ShortcutKind
import com.postpole.wheelfile.shortcut.ShortcutPublisher
import com.postpole.wheelfile.shortcut.ShortcutRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.xmlpull.v1.XmlPullParser

/** The deep links a widget tap delivers, and the manifest wiring of the receiver and its `appwidget-provider`. */
@RunWith(RobolectricTestRunner::class)
class WidgetIntentTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun addButtonReusesTheShortcutDeepLink() {
        val intent = WidgetLinks.addIntent(context, ShortcutKind.CHARGE, 7L)
        assertEquals(ShortcutKind.CHARGE.action, intent.action)
        assertEquals(MainActivity::class.java.name, intent.component?.className)
        assertEquals(7L, intent.getLongExtra(ShortcutPublisher.EXTRA_VEHICLE_ID, -1L))
        assertEquals(ShortcutRequest(ShortcutKind.CHARGE, 7L, fromWidget = true), ShortcutRequest.from(intent))
    }

    @Test
    fun addButtonWithoutAVehicleCarriesNoVehicleId() {
        val request = ShortcutRequest.from(WidgetLinks.addIntent(context, ShortcutKind.FILL_UP, null))
        assertEquals(ShortcutRequest(ShortcutKind.FILL_UP, null, fromWidget = true), request)
    }

    @Test
    fun launcherShortcutIsNotCountedAsAWidgetTap() {
        assertFalse(ShortcutRequest.from(Intent(ShortcutKind.FILL_UP.action))!!.fromWidget)
    }

    @Test
    fun reminderTextOpensReminders() {
        val intent = WidgetLinks.remindersIntent(context)
        assertTrue(WidgetLinks.isOpenReminders(intent))
        assertTrue(WidgetLinks.isFromWidget(intent))
        assertNull(ShortcutRequest.from(intent))
        assertFalse(WidgetLinks.isOpenReminders(Intent(Intent.ACTION_MAIN)))
        assertFalse(WidgetLinks.isOpenReminders(null))
    }

    @Test
    fun getStartedOpensTheNormalLauncherStart() {
        val intent = WidgetLinks.startIntent(context)
        assertEquals(Intent.ACTION_MAIN, intent.action)
        assertTrue(Intent.CATEGORY_LAUNCHER in intent.categories.orEmpty())
        assertEquals(MainActivity::class.java.name, intent.component?.className)
        assertNull(ShortcutRequest.from(intent))
        assertFalse(WidgetLinks.isOpenReminders(intent))
    }

    @Test
    fun receiverIsDeclaredForAppWidgetUpdate() {
        val receivers = context.packageManager.queryBroadcastReceivers(
            Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE).setPackage(context.packageName),
            PackageManager.GET_META_DATA,
        )
        val ours = receivers.firstOrNull { it.activityInfo.name == WheelfileWidgetReceiver::class.java.name }
        assertNotNull("WheelfileWidgetReceiver must handle APPWIDGET_UPDATE", ours)
        assertTrue(ours!!.activityInfo.exported)
        val resId = ours.activityInfo.metaData.getInt(AppWidgetManager.META_DATA_APPWIDGET_PROVIDER)
        assertNotEquals("the receiver must reference an appwidget-provider resource", 0, resId)
        assertEquals("wheelfile_widget_info", context.resources.getResourceEntryName(resId))
    }

    @Test
    fun providerResourceIsResizableWithNoPeriodicUpdate() {
        val xml = context.resources.getXml(context.resources.getIdentifier("wheelfile_widget_info", "xml", context.packageName))
        val ns = "http://schemas.android.com/apk/res/android"
        var seen = false
        while (xml.next() != XmlPullParser.END_DOCUMENT) {
            if (xml.eventType != XmlPullParser.START_TAG || xml.name != "appwidget-provider") continue
            seen = true
            assertEquals("0", xml.getAttributeValue(ns, "updatePeriodMillis"))
            assertNotNull(xml.getAttributeValue(ns, "previewImage"))
            assertNotNull(xml.getAttributeValue(ns, "description"))
            // horizontal (1) | vertical (2)
            assertEquals(3, xml.getAttributeIntValue(ns, "resizeMode", 0))
        }
        assertTrue("res/xml/wheelfile_widget_info.xml must hold an appwidget-provider", seen)
    }
}
