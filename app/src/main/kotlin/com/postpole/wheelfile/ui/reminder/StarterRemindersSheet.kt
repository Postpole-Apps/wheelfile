package com.postpole.wheelfile.ui.reminder

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.postpole.wheelfile.R
import com.postpole.wheelfile.domain.reminder.StarterItem
import com.postpole.wheelfile.domain.reminder.StarterReminders
import com.postpole.wheelfile.ui.common.formatNumber
import com.postpole.wheelfile.ui.common.label
import com.postpole.wheelfile.ui.theme.Sizes
import com.postpole.wheelfile.ui.theme.Spacing

const val STARTER_SHEET_TAG = "starter_reminders_sheet"
const val STARTER_ADD_TAG = "starter_reminders_add"
const val STARTER_NOT_NOW_TAG = "starter_reminders_not_now"
fun starterRowTag(item: StarterItem) = "starter_row_${item.name}"

/** Localised title of a starter item. Also what gets saved as the reminder title. */
fun starterTitle(context: Context, item: StarterItem): String = context.getString(starterTitleRes(item))

private fun starterTitleRes(item: StarterItem): Int = when (item) {
    StarterItem.OIL_CHANGE -> R.string.starter_oil_change
    StarterItem.TYRE_ROTATION -> R.string.starter_tyre_rotation
    StarterItem.BRAKE_CHECK -> R.string.starter_brake_check
    StarterItem.AIR_FILTER -> R.string.starter_air_filter
    StarterItem.BATTERY_CHECK -> R.string.starter_battery_check
    StarterItem.CABIN_FILTER -> R.string.starter_cabin_filter
}

private fun months(item: StarterItem): Int = when (item) {
    StarterItem.TYRE_ROTATION -> 6
    StarterItem.AIR_FILTER -> 24
    else -> 12
}

/** Shows the sheet while the view model has an open offer. */
@Composable
fun StarterRemindersHost(viewModel: StarterRemindersViewModel) {
    val offer by viewModel.offer.collectAsStateWithLifecycle()
    val context = LocalContext.current
    offer?.let {
        StarterRemindersSheet(
            offer = it,
            onAdd = { selected -> viewModel.add(selected) { item -> starterTitle(context, item) } },
            onDismiss = viewModel::dismiss,
        )
    }
}

/** The "Add suggested reminders" checklist. Stateless apart from the checkbox state. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StarterRemindersSheet(offer: StarterOffer, onAdd: (Set<StarterItem>) -> Unit, onDismiss: () -> Unit) {
    var checked by rememberSaveable(offer.vehicle.id, saver = StarterChecked.saver) {
        mutableStateOf(offer.suggestions.filter { it.checkedByDefault }.map { it.item }.toSet())
    }
    val unit = stringResource(offer.vehicle.distanceUnit.label())
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        modifier = Modifier.testTag(STARTER_SHEET_TAG),
    ) {
        Column(
            Modifier.heightIn(max = 640.dp).verticalScroll(rememberScrollState()).padding(horizontal = Sizes.screenMargin),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
        ) {
            Text(stringResource(R.string.starter_title), style = MaterialTheme.typography.headlineSmall)
            Text(
                stringResource(R.string.starter_note),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            offer.suggestions.forEach { s ->
                val isChecked = s.item in checked
                Row(
                    Modifier.fillMaxWidth().heightIn(min = Sizes.touchTargetMin).testTag(starterRowTag(s.item)).toggleable(
                        value = isChecked,
                        role = Role.Checkbox,
                        onValueChange = { on -> checked = if (on) checked + s.item else checked - s.item },
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                ) {
                    Checkbox(checked = isChecked, onCheckedChange = null)
                    Column(Modifier.weight(1f).padding(vertical = Spacing.xs)) {
                        Text(stringResource(starterTitleRes(s.item)), style = MaterialTheme.typography.bodyLarge)
                        val interval = if (s.item == StarterItem.OIL_CHANGE && offer.hasOdometer) {
                            val distance = StarterReminders.oilDistance(offer.vehicle.distanceUnit)
                            stringResource(R.string.starter_interval_months_or_distance, months(s.item), formatNumber(distance, 0), unit)
                        } else {
                            stringResource(R.string.starter_interval_months, months(s.item))
                        }
                        Text(interval, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Button(
                onClick = { onAdd(checked) },
                enabled = checked.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().heightIn(min = Sizes.touchTargetMin).testTag(STARTER_ADD_TAG),
            ) { Text(stringResource(R.string.starter_add)) }
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().heightIn(min = Sizes.touchTargetMin).testTag(STARTER_NOT_NOW_TAG),
            ) { Text(stringResource(R.string.starter_not_now)) }
        }
    }
}

private object StarterChecked {
    val saver = androidx.compose.runtime.saveable.Saver<androidx.compose.runtime.MutableState<Set<StarterItem>>, List<String>>(
        save = { state -> state.value.map { it.name } },
        restore = { names -> mutableStateOf(names.map { StarterItem.valueOf(it) }.toSet()) },
    )
}
