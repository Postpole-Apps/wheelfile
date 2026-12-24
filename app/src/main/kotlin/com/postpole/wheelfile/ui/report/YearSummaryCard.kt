package com.postpole.wheelfile.ui.report

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.postpole.wheelfile.R
import com.postpole.wheelfile.data.db.Vehicle
import com.postpole.wheelfile.domain.history.HistoryKind
import com.postpole.wheelfile.domain.report.TopEntry
import com.postpole.wheelfile.domain.report.YearSummary
import com.postpole.wheelfile.ui.common.formatMoney
import com.postpole.wheelfile.ui.common.formatNumber
import com.postpole.wheelfile.ui.common.label
import com.postpole.wheelfile.ui.theme.PillShape
import com.postpole.wheelfile.ui.theme.Sizes
import com.postpole.wheelfile.ui.theme.Spacing

const val YEAR_SUMMARY_TAG = "YearSummaryCard"
const val YEAR_SUMMARY_LOCKED_TAG = "YearSummaryLocked"
const val YEAR_SUMMARY_SHARE_TAG = "YearSummaryShare"

/**
 * The Year summary card on Reports: a year selector and one vehicle's totals for that calendar year. Years older
 * than last year are locked on the free plan: a lock, the Pro prompt and a sample of the card.
 */
@Composable
internal fun YearSummaryCard(
    vehicle: Vehicle,
    state: ReportsUiState,
    onYear: (Int) -> Unit,
    onYearView: (locked: Boolean) -> Unit,
    onSeePro: () -> Unit,
) {
    val selected = state.selectedYear ?: return
    LaunchedEffect(selected, state.yearLocked) { onYearView(state.yearLocked) }
    val context = LocalContext.current
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().testTag(YEAR_SUMMARY_TAG),
    ) {
        Column(Modifier.padding(Sizes.cardPadding), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
            Text(stringResource(R.string.year_summary_title), style = MaterialTheme.typography.titleMedium)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                state.years.forEach { option ->
                    val text = option.year.toString()
                    val description = if (option.locked) stringResource(R.string.reports_range_locked, text) else text
                    FilterChip(
                        selected = option.year == selected,
                        onClick = { onYear(option.year) },
                        label = { Text(text) },
                        trailingIcon = if (option.locked) {
                            { Icon(Icons.Default.Lock, contentDescription = null, Modifier.height(18.dp)) }
                        } else {
                            null
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.semantics { contentDescription = description },
                    )
                }
            }
            if (state.yearLocked) {
                LockedYear(vehicle, selected, onSeePro)
            } else {
                val summary = state.yearSummary
                if (summary != null) {
                    if (summary.isEmpty) {
                        Text(
                            stringResource(R.string.year_summary_empty, selected),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        SummaryRows(summary)
                        OutlinedButton(
                            onClick = { shareYearSummary(context, vehicle, summary) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = Sizes.touchTargetMin).testTag(YEAR_SUMMARY_SHARE_TAG),
                        ) { Text(stringResource(R.string.year_summary_share)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun LockedYear(vehicle: Vehicle, year: Int, onSeePro: () -> Unit) {
    Column(Modifier.testTag(YEAR_SUMMARY_LOCKED_TAG), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Lock, contentDescription = null)
            Text(stringResource(R.string.year_summary_locked_title, year), style = MaterialTheme.typography.titleSmall)
        }
        Text(stringResource(R.string.year_summary_locked_body), style = MaterialTheme.typography.bodyMedium)
        Button(onClick = onSeePro, modifier = Modifier.heightIn(min = Sizes.touchTargetMin), shape = PillShape) {
            Text(stringResource(R.string.reports_locked_cta))
        }
        Text(
            stringResource(R.string.year_summary_sample),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(Modifier.alpha(0.5f)) { SummaryRows(sampleSummary(vehicle, year)) }
    }
}

@Composable
private fun SummaryRows(s: YearSummary) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        for ((label, value) in rows(s)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Text(value, style = MaterialTheme.typography.titleSmall)
            }
        }
    }
}

/** The card's label/value pairs, in display order. [shareYearSummary] builds the same lines from a Context. */
@Composable
private fun rows(s: YearSummary): List<Pair<String, String>> {
    val none = stringResource(R.string.year_summary_none)
    return listOf(
        stringResource(R.string.year_summary_total) to formatMoney(s.totalMinor, s.currency),
        stringResource(R.string.reports_legend_energy) to formatMoney(s.energyMinor, s.currency),
        stringResource(R.string.reports_legend_service) to formatMoney(s.serviceMinor, s.currency),
        stringResource(R.string.reports_legend_expenses) to formatMoney(s.expensesMinor, s.currency),
        stringResource(R.string.year_summary_cost_per, stringResource(s.distanceUnit.label())) to
            (s.costPerDistanceMinor?.let { formatMoney(Math.round(it), s.currency) } ?: none),
        stringResource(R.string.year_summary_distance) to
            (s.distance?.let { "${formatNumber(it, 0)} ${stringResource(s.distanceUnit.label())}" } ?: none),
        stringResource(R.string.year_summary_economy) to
            (if (s.averageEconomy != null && s.economyUnit != null) "${formatNumber(s.averageEconomy, 1)} ${stringResource(s.economyUnit.label())}" else none),
        stringResource(R.string.year_summary_fillups) to s.fillUps.toString(),
        stringResource(R.string.year_summary_services) to s.services.toString(),
        stringResource(R.string.year_summary_top) to
            (s.topEntry?.let { "${stringResource(kindLabel(it))} · ${formatMoney(it.amountMinor, s.currency)}" } ?: none),
    )
}

private fun kindLabel(t: TopEntry): Int = when (t.kind) {
    HistoryKind.FILL_UP -> R.string.history_fillup
    HistoryKind.CHARGE -> R.string.history_charge
    HistoryKind.SERVICE -> R.string.history_service
    HistoryKind.EXPENSE -> R.string.history_expense
}

/** Fixed example numbers for the locked view. They are not the user's data. */
private fun sampleSummary(vehicle: Vehicle, year: Int) = YearSummary(
    year = year,
    currency = vehicle.currency,
    energyMinor = 120_000, serviceMinor = 45_000, expensesMinor = 30_000,
    costPerDistanceMinor = 16.0,
    distance = 12_000.0,
    distanceUnit = vehicle.distanceUnit,
    averageEconomy = 6.5,
    economyUnit = com.postpole.wheelfile.domain.economy.VehicleStatsCalculator.displayUnit(
        vehicle, com.postpole.wheelfile.data.db.EnergyStream.LIQUID,
    ),
    fillUps = 24, services = 2, expenseCount = 5,
    topEntry = TopEntry(HistoryKind.SERVICE, 32_000),
)

/** Plain text through the share sheet. No attachment, no note text. */
private fun shareYearSummary(context: Context, vehicle: Vehicle, s: YearSummary) {
    val res = context.resources
    val none = res.getString(R.string.year_summary_none)
    val unit = res.getString(s.distanceUnit.label())
    val lines = buildList {
        add("${vehicle.name} · ${s.year}")
        add("${res.getString(R.string.year_summary_total)}: ${formatMoney(s.totalMinor, s.currency)}")
        add("${res.getString(R.string.reports_legend_energy)}: ${formatMoney(s.energyMinor, s.currency)}")
        add("${res.getString(R.string.reports_legend_service)}: ${formatMoney(s.serviceMinor, s.currency)}")
        add("${res.getString(R.string.reports_legend_expenses)}: ${formatMoney(s.expensesMinor, s.currency)}")
        add(
            "${res.getString(R.string.year_summary_cost_per, unit)}: " +
                (s.costPerDistanceMinor?.let { formatMoney(Math.round(it), s.currency) } ?: none),
        )
        add("${res.getString(R.string.year_summary_distance)}: ${s.distance?.let { "${formatNumber(it, 0)} $unit" } ?: none}")
        add(
            "${res.getString(R.string.year_summary_economy)}: " +
                (if (s.averageEconomy != null && s.economyUnit != null) "${formatNumber(s.averageEconomy, 1)} ${res.getString(s.economyUnit.label())}" else none),
        )
        add("${res.getString(R.string.year_summary_fillups)}: ${s.fillUps}")
        add("${res.getString(R.string.year_summary_services)}: ${s.services}")
        add(
            "${res.getString(R.string.year_summary_top)}: " +
                (s.topEntry?.let { "${res.getString(kindLabel(it))} · ${formatMoney(it.amountMinor, s.currency)}" } ?: none),
        )
    }
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, res.getString(R.string.year_summary_share_title, s.year))
        putExtra(Intent.EXTRA_TEXT, lines.joinToString("\n"))
    }
    context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
