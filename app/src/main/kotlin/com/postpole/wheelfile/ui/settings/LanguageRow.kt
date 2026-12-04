package com.postpole.wheelfile.ui.settings

import android.app.LocaleManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.annotation.RequiresApi
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.materialIcon
import androidx.compose.material.icons.materialPath
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.postpole.wheelfile.R

/**
 * Settings › Appearance › Language (spec §2.10). Android 13+ only: opens the system's per-app language screen.
 * Nothing is stored by the app; the framework owns the choice and recreates the activity on a change.
 */
@Composable
fun LanguageSettingRow(onUnavailable: () -> Unit) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        LanguageRowApi33(onUnavailable)
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun LanguageRowApi33(onUnavailable: () -> Unit) {
    val context = LocalContext.current
    val systemDefault = stringResource(R.string.settings_language_system)
    var language by remember { mutableStateOf(currentAppLanguage(context, systemDefault)) }
    // Re-read after returning from system settings.
    LifecycleResumeEffect(Unit) {
        language = currentAppLanguage(context, systemDefault)
        onPauseOrDispose { }
    }
    val action = stringResource(R.string.settings_language_open_cd)
    ListItem(
        headlineContent = { Text(stringResource(R.string.settings_language)) },
        supportingContent = { Text(language) },
        trailingContent = {
            Icon(OpenInNewIcon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        },
        modifier = Modifier
            .clickable(role = Role.Button) { if (!context.openAppLanguageSettings()) onUnavailable() }
            .semantics { contentDescription = "$action, $language" },
    )
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun currentAppLanguage(context: Context, systemDefault: String): String {
    val locales = context.getSystemService(LocaleManager::class.java)?.applicationLocales
    val first = locales?.takeUnless { it.isEmpty }?.get(0) ?: return systemDefault
    // The language's own name ("Deutsch"), not a translated one.
    return first.getDisplayName(first).replaceFirstChar { it.titlecase(first) }
}

/** App language screen, then app details, else false. Never throws. */
internal fun Context.openAppLanguageSettings(): Boolean {
    val uri = Uri.fromParts("package", packageName, null)
    return listOf(Settings.ACTION_APP_LOCALE_SETTINGS, Settings.ACTION_APPLICATION_DETAILS_SETTINGS).any { action ->
        try {
            startActivity(Intent(action, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }
}

// material-icons-extended is not a dependency, so the "open in new" glyph (auto-mirrored) is drawn here.
private val OpenInNewIcon: ImageVector = materialIcon(name = "AutoMirrored.Filled.OpenInNew", autoMirror = true) {
    materialPath {
        moveTo(19.0f, 19.0f)
        horizontalLineTo(5.0f)
        verticalLineTo(5.0f)
        horizontalLineToRelative(7.0f)
        verticalLineTo(3.0f)
        horizontalLineTo(5.0f)
        curveToRelative(-1.11f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
        verticalLineToRelative(14.0f)
        curveToRelative(0.0f, 1.1f, 0.89f, 2.0f, 2.0f, 2.0f)
        horizontalLineToRelative(14.0f)
        curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
        verticalLineToRelative(-7.0f)
        horizontalLineToRelative(-2.0f)
        verticalLineToRelative(7.0f)
        close()
        moveTo(14.0f, 3.0f)
        verticalLineToRelative(2.0f)
        horizontalLineToRelative(3.59f)
        lineToRelative(-9.83f, 9.83f)
        lineToRelative(1.41f, 1.41f)
        lineTo(19.0f, 6.41f)
        verticalLineTo(10.0f)
        horizontalLineToRelative(2.0f)
        verticalLineTo(3.0f)
        close()
    }
}
