package com.postpole.wheelfile.ui

import android.content.Context
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import com.postpole.wheelfile.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
class RestoreMessagesStringsTest {
    private fun context(language: String): Context {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val config = Configuration(base.resources.configuration).apply { setLocale(Locale(language)) }
        return base.createConfigurationContext(config)
    }

    @Test
    fun restoreMessages_existInEnDeFrEs() {
        val keys = listOf(R.string.data_restore_newer, R.string.data_restore_too_large, R.string.data_restore_no_space)
        val en = context("en")
        assertEquals(
            "This backup was made with a newer version of Wheelfile. Update the app and try again.",
            en.getString(R.string.data_restore_newer),
        )
        for (lang in listOf("de", "fr", "es")) {
            val c = context(lang)
            for (key in keys) {
                val text = c.getString(key)
                assertTrue("$lang $key empty", text.isNotBlank())
                assertNotEquals("$lang $key falls back to English", en.getString(key), text)
            }
        }
    }
}
