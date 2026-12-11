package com.postpole.wheelfile.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.postpole.wheelfile.R
import com.postpole.wheelfile.ui.theme.Sizes

/**
 * Settings > Your data > Custom categories. Pro opens the manager; free shows a lock and opens the Pro screen. Both are
 * deliberate taps: nothing here ever prompts on its own.
 */
@Composable
fun CustomCategoriesRow(isPro: Boolean, onOpenManager: () -> Unit, onOpenPro: () -> Unit) {
    val lockedDescription = stringResource(R.string.custom_categories_locked_cd)
    ListItem(
        headlineContent = { Text(stringResource(R.string.custom_categories_title), color = MaterialTheme.colorScheme.onSurface) },
        supportingContent = {
            Text(stringResource(R.string.custom_categories_summary), color = MaterialTheme.colorScheme.onSurfaceVariant)
        },
        trailingContent = {
            Icon(
                if (isPro) Icons.AutoMirrored.Filled.KeyboardArrowRight else Icons.Default.Lock,
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        modifier = Modifier
            .heightIn(min = Sizes.listRowMin)
            .clickable(role = Role.Button, onClick = if (isPro) onOpenManager else onOpenPro)
            .then(if (isPro) Modifier else Modifier.semantics { contentDescription = lockedDescription }),
    )
}
