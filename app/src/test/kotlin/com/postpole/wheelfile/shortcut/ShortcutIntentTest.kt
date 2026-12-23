package com.postpole.wheelfile.shortcut

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.postpole.wheelfile.MainActivity
import com.postpole.wheelfile.domain.shortcut.ShortcutKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.xmlpull.v1.XmlPullParser

/** The deep link a shortcut tap delivers, and the manifest wiring of the static shortcuts. */
@RunWith(RobolectricTestRunner::class)
class ShortcutIntentTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun staticShortcutIntentsParse() {
        assertEquals(ShortcutRequest(ShortcutKind.FILL_UP), ShortcutRequest.from(Intent(ShortcutKind.FILL_UP.action)))
        assertEquals(ShortcutRequest(ShortcutKind.CHARGE), ShortcutRequest.from(Intent(ShortcutKind.CHARGE.action)))
    }

    @Test
    fun dynamicShortcutIntentCarriesTheVehicle() {
        val intent = Intent(ShortcutKind.CHARGE.action).putExtra(ShortcutPublisher.EXTRA_VEHICLE_ID, 7L)
        assertEquals(ShortcutRequest(ShortcutKind.CHARGE, 7L), ShortcutRequest.from(intent))
    }

    @Test
    fun invalidVehicleExtraIsIgnored() {
        val intent = Intent(ShortcutKind.FILL_UP.action).putExtra(ShortcutPublisher.EXTRA_VEHICLE_ID, -5L)
        assertNull(ShortcutRequest.from(intent)?.vehicleId)
    }

    @Test
    fun otherIntentsAreNotShortcuts() {
        assertNull(ShortcutRequest.from(null))
        assertNull(ShortcutRequest.from(Intent(Intent.ACTION_MAIN)))
        assertNull(ShortcutRequest.from(Intent()))
    }

    @Test
    fun manifestReferencesTheShortcutResource() {
        val info = context.packageManager.getActivityInfo(
            ComponentName(context, MainActivity::class.java),
            PackageManager.GET_META_DATA,
        )
        val resId = info.metaData.getInt("android.app.shortcuts")
        assertNotEquals("MainActivity must reference @xml/shortcuts", 0, resId)
        assertEquals(context.resources.getResourceEntryName(resId), "shortcuts")
    }

    @Test
    fun shortcutResourceDeclaresBothActionsOnMainActivity() {
        val xml = context.resources.getXml(
            context.resources.getIdentifier("shortcuts", "xml", context.packageName),
        )
        val ids = mutableListOf<String>()
        val actions = mutableListOf<String>()
        val ns = "http://schemas.android.com/apk/res/android"
        while (xml.next() != XmlPullParser.END_DOCUMENT) {
            if (xml.eventType != XmlPullParser.START_TAG) continue
            when (xml.name) {
                "shortcut" -> ids += xml.getAttributeValue(ns, "shortcutId")
                "intent" -> {
                    actions += xml.getAttributeValue(ns, "action")
                    assertEquals(MainActivity::class.java.name, xml.getAttributeValue(ns, "targetClass"))
                    assertEquals(context.packageName, xml.getAttributeValue(ns, "targetPackage"))
                }
            }
        }
        assertEquals(listOf("add_fillup", "add_charge"), ids)
        assertTrue(actions.containsAll(ShortcutKind.entries.map { it.action }))
    }
}
