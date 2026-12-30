package com.postpole.wheelfile.share

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.postpole.wheelfile.R
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class ShareTextTest {
    private val context: Application get() = ApplicationProvider.getApplicationContext()

    @Test
    fun textIsPitchPlusOnePlayUrlWithPackageAndEncodedReferrer() {
        val text = ShareText.build("Pitch.")
        assertEquals("Pitch.\n" + StoreLinks.PLAY_URL, text)
        assertEquals(1, Regex("https://").findAll(text).count())
        assertTrue(text.contains("id=com.postpole.wheelfile"))
        assertTrue(text.contains("referrer=utm_source%3Dapp_share%26utm_medium%3Dshare"))
        assertEquals(StoreLinks.REFERRER, java.net.URLDecoder.decode(StoreLinks.PLAY_URL.substringAfter("referrer="), "UTF-8"))
    }

    @Test
    fun pitchIsNotEmptyInEveryShippedLanguage() {
        for (tag in listOf("en", "de", "fr", "es", "pt-BR", "it", "ja")) {
            val config = context.resources.configuration.let { android.content.res.Configuration(it) }
            config.setLocale(Locale.forLanguageTag(tag))
            val pitch = context.createConfigurationContext(config).getString(R.string.share_pitch)
            assertTrue("pitch empty for $tag", pitch.isNotBlank())
            assertFalse("pitch has a URL for $tag", pitch.contains("http"))
        }
    }

    @Test
    fun intentIsSendPlainTextWithOnlyTheText() {
        val intent = ShareText.intent("Pitch.")
        assertEquals(Intent.ACTION_SEND, intent.action)
        assertEquals("text/plain", intent.type)
        assertEquals(setOf(Intent.EXTRA_TEXT), intent.extras!!.keySet())
        assertEquals(ShareText.build("Pitch."), intent.getStringExtra(Intent.EXTRA_TEXT))
    }

    @Test
    fun launchOpensTheChooserWithTheSendIntent() {
        assertTrue(ShareText.launch(context, "Pitch."))
        val started = shadowOf(context).nextStartedActivity
        assertNotNull(started)
        assertEquals(Intent.ACTION_CHOOSER, started.action)
        @Suppress("DEPRECATION")
        val inner = started.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals(Intent.ACTION_SEND, inner.action)
    }

    @Test
    fun missingHandlerReturnsFalseInsteadOfCrashing() {
        val throwing = object : android.content.ContextWrapper(context) {
            override fun startActivity(intent: Intent?) = throw ActivityNotFoundException()
        }
        assertFalse(ShareText.launch(throwing as Context, "Pitch."))
    }
}
