package com.postpole.wheelfile.ui

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertIsDisplayed
import androidx.test.core.app.ApplicationProvider
import com.postpole.wheelfile.ui.settings.LanguageSettingRow
import com.postpole.wheelfile.ui.theme.WheelfileTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class SettingsLanguageRowTest {
    @get:Rule
    val rule = createComposeRule()

    private fun show(onUnavailable: () -> Unit = {}, fontScale: Float? = null, content: @Composable (@Composable () -> Unit) -> Unit = { it() }) {
        rule.setContent {
            WheelfileTheme {
                val base = LocalDensity.current
                CompositionLocalProvider(
                    LocalDensity provides if (fontScale != null) Density(base.density, fontScale) else base,
                ) { content { LanguageSettingRow(onUnavailable) } }
            }
        }
    }

    @Test
    @Config(sdk = [33])
    fun languageRowShownOnApi33() {
        show()
        rule.onNodeWithText("Language").assertIsDisplayed().assertHasClickAction()
    }

    @Test
    @Config(sdk = [32])
    fun languageRowHiddenOnApi32() {
        show()
        rule.onNodeWithText("Language").assertDoesNotExist()
    }

    @Test
    @Config(sdk = [33])
    fun tapOpensAppLocaleSettings() {
        show()
        rule.onNodeWithText("Language").performClick()
        val app = ApplicationProvider.getApplicationContext<Application>()
        val intent = shadowOf(app).nextStartedActivity
        assertNotNull(intent)
        assertEquals(Settings.ACTION_APP_LOCALE_SETTINGS, intent.action)
        assertEquals("package:${app.packageName}", intent.dataString)
    }

    @Test
    @Config(sdk = [33])
    fun fallsBackToAppDetailsWhenNoHandler() {
        val started = mutableListOf<Intent>()
        val base = ApplicationProvider.getApplicationContext<Context>()
        val noLocaleHandler = object : ContextWrapper(base) {
            override fun startActivity(intent: Intent) {
                if (intent.action == Settings.ACTION_APP_LOCALE_SETTINGS) throw ActivityNotFoundException()
                started += intent
            }
        }
        var unavailable = 0
        show(onUnavailable = { unavailable++ }) { row -> CompositionLocalProvider(LocalContext provides noLocaleHandler) { row() } }
        rule.onNodeWithText("Language").performClick()
        assertEquals(listOf(Settings.ACTION_APPLICATION_DETAILS_SETTINGS), started.map { it.action })
        assertEquals("package:${base.packageName}", started.single().dataString)
        assertEquals(0, unavailable)
    }

    @Test
    @Config(sdk = [33])
    fun showsSnackbarCallbackWhenNothingHandlesEither() {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val none = object : ContextWrapper(base) {
            override fun startActivity(intent: Intent) = throw ActivityNotFoundException()
        }
        var unavailable = 0
        show(onUnavailable = { unavailable++ }) { row -> CompositionLocalProvider(LocalContext provides none) { row() } }
        rule.onNodeWithText("Language").performClick()
        assertEquals(1, unavailable)
    }

    @Test
    @Config(sdk = [33])
    fun showsSystemDefaultWhenNoAppLocale() {
        show()
        rule.onNodeWithText("System default").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [33])
    fun rowIsAtLeast48dp_at200PercentFont() {
        show(fontScale = 2f)
        rule.onNodeWithText("Language").assertHeightIsAtLeast(48.dp)
    }

    @Test
    @Config(sdk = [33])
    fun rowHasMergedContentDescription() {
        show()
        rule.onNodeWithText("Language").assertContentDescriptionContains(
            "Change app language in system settings, System default",
            substring = true,
        )
    }
}
