package com.postpole.wheelfile.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import com.postpole.wheelfile.domain.reminder.ReminderTime
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.postpole.wheelfile.R
import com.postpole.wheelfile.data.SELECTABLE_VOLUME_UNITS
import com.postpole.wheelfile.data.db.DistanceUnit
import com.postpole.wheelfile.data.db.VolumeUnit
import com.postpole.wheelfile.domain.reminder.ReminderForm
import com.postpole.wheelfile.domain.reminder.SnoozePolicy
import com.postpole.wheelfile.ui.theme.Sizes

private fun DistanceUnit.label(): Int = if (this == DistanceUnit.MI) R.string.unit_mi else R.string.unit_km

private fun VolumeUnit.label(): Int = when (this) {
    VolumeUnit.US_GAL -> R.string.unit_us_gal
    VolumeUnit.UK_GAL -> R.string.unit_uk_gal
    else -> R.string.unit_l
}

/**
 * Default distance unit for new vehicles. [value] null is Automatic; [resolved] is the unit Automatic gives
 * (from the region), shown as "Automatic (km)".
 */
@Composable
fun DistanceUnitSettingRow(
    value: DistanceUnit?,
    resolved: DistanceUnit,
    onChange: (DistanceUnit?) -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    val automatic = stringResource(R.string.settings_units_automatic, stringResource(resolved.label()))
    SettingRow(
        headline = stringResource(R.string.settings_distance_unit),
        supporting = value?.let { stringResource(it.label()) } ?: automatic,
        onClick = { open = true },
    )
    if (open) {
        val options: List<Pair<DistanceUnit?, String>> = listOf(
            null to stringResource(R.string.settings_units_automatic_option),
            DistanceUnit.KM to stringResource(R.string.unit_km),
            DistanceUnit.MI to stringResource(R.string.unit_mi),
        )
        ChoiceListDialog(
            title = stringResource(R.string.settings_distance_unit),
            note = stringResource(R.string.settings_units_new_vehicles_note),
            options = options,
            selected = value,
            onSelect = {
                onChange(it)
                open = false
            },
            onDismiss = { open = false },
        )
    }
}

/** Default fuel volume unit for new vehicles; KG is never offered because the powertrain decides it. */
@Composable
fun VolumeUnitSettingRow(
    value: VolumeUnit?,
    resolved: VolumeUnit,
    onChange: (VolumeUnit?) -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    val automatic = stringResource(R.string.settings_units_automatic, stringResource(resolved.label()))
    SettingRow(
        headline = stringResource(R.string.settings_volume_unit),
        supporting = value?.let { stringResource(it.label()) } ?: automatic,
        onClick = { open = true },
    )
    if (open) {
        val options: List<Pair<VolumeUnit?, String>> =
            listOf<Pair<VolumeUnit?, String>>(null to stringResource(R.string.settings_units_automatic_option)) +
                SELECTABLE_VOLUME_UNITS.map { it to stringResource(it.label()) }
        ChoiceListDialog(
            title = stringResource(R.string.settings_volume_unit),
            note = stringResource(R.string.settings_units_new_vehicles_note),
            options = options,
            selected = value,
            onSelect = {
                onChange(it)
                open = false
            },
            onDismiss = { open = false },
        )
    }
}

@Composable
private fun leadDaysLabel(days: Int): String =
    if (days == 0) stringResource(R.string.reminder_lead_on_day) else pluralStringResource(R.plurals.reminder_lead_days, days, days)

/** Default alert lead time for new reminders (and the reminder created after a service). */
@Composable
fun ReminderLeadSettingRow(days: Int, onChange: (Int) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    SettingRow(
        headline = stringResource(R.string.settings_default_lead),
        supporting = leadDaysLabel(days),
        onClick = { open = true },
    )
    if (open) {
        val options: List<Pair<Int, String>> = ReminderForm.LEAD_DAY_CHOICES.map { it to leadDaysLabel(it) }
        ChoiceListDialog(
            title = stringResource(R.string.settings_default_lead),
            note = stringResource(R.string.settings_default_lead_note),
            options = options,
            selected = days,
            onSelect = {
                onChange(it)
                open = false
            },
            onDismiss = { open = false },
        )
    }
}

@Composable
private fun snoozeLabel(days: Int): String = stringResource(
    when (days) {
        3 -> R.string.reminder_snooze_3_days
        7 -> R.string.reminder_snooze_1_week
        else -> R.string.reminder_snooze_1_day
    },
)

/** How long the Snooze button on a reminder notification hides it: 1 day (default), 3 days or 1 week. */
@Composable
fun ReminderSnoozeSettingRow(days: Int, onChange: (Int) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    SettingRow(
        headline = stringResource(R.string.settings_snooze_length),
        supporting = snoozeLabel(days),
        onClick = { open = true },
    )
    if (open) {
        ChoiceListDialog(
            title = stringResource(R.string.settings_snooze_length),
            note = stringResource(R.string.settings_snooze_length_note),
            options = SnoozePolicy.CHOICES.map { it to snoozeLabel(it) },
            selected = days,
            onSelect = {
                onChange(it)
                open = false
            },
            onDismiss = { open = false },
        )
    }
}

const val REMINDER_TIME_ROW_TAG = "settings-reminder-time"
const val REMINDER_TIME_PICKER_TAG = "settings-reminder-time-picker"

/** A time of day in the device's time format (for example 09:00 or 9:00 AM). */
internal fun timeLabel(minutes: Int): String =
    java.time.LocalTime.of(minutes / 60, minutes % 60)
        .format(java.time.format.DateTimeFormatter.ofLocalizedTime(java.time.format.FormatStyle.SHORT))

/**
 * Notification time: the local time the daily reminder check runs. A Material time picker. The saved value is snapped
 * to the allowed 06:00 to 22:00 range in 30-minute steps, so an off-step or out-of-range pick can never be stored.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReminderTimeSettingRow(minutes: Int, onChange: (Int) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    SettingRow(
        headline = stringResource(R.string.settings_notification_time),
        supporting = timeLabel(minutes),
        onClick = { open = true },
        modifier = Modifier.testTag(REMINDER_TIME_ROW_TAG),
    )
    if (open) {
        val state = rememberTimePickerState(
            initialHour = minutes / 60,
            initialMinute = minutes % 60,
            is24Hour = android.text.format.DateFormat.is24HourFormat(LocalContext.current),
        )
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(stringResource(R.string.settings_notification_time), style = MaterialTheme.typography.headlineSmall) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        stringResource(R.string.settings_notification_time_note),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 16.dp),
                    )
                    TimePicker(state = state, modifier = Modifier.testTag(REMINDER_TIME_PICKER_TAG))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onChange(ReminderTime.snap(state.hour * 60 + state.minute))
                        open = false
                    },
                ) { Text(stringResource(R.string.save)) }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun SettingRow(headline: String, supporting: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    ListItem(
        headlineContent = { Text(headline, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface) },
        supportingContent = {
            Text(supporting, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        },
        modifier = modifier.heightIn(min = Sizes.listRowMin).clickable(onClick = onClick),
    )
}

/** Single-choice dialog: selecting an option saves and closes, Cancel closes without saving. The list scrolls. */
@Composable
private fun <T> ChoiceListDialog(
    title: String,
    note: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    note,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                Column(Modifier.selectableGroup()) {
                    options.forEach { (value, label) ->
                        val isSelected = value == selected
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = Sizes.touchTargetMin)
                                .selectable(selected = isSelected, role = Role.RadioButton, onClick = { onSelect(value) })
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = isSelected, onClick = null)
                            Text(
                                label,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(start = 12.dp),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}
