package com.postpole.wheelfile.ui.report

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.horizontalScroll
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
import com.postpole.wheelfile.data.db.EnergyStream
import com.postpole.wheelfile.data.db.Vehicle
import com.postpole.wheelfile.domain.report.TopEntry
import com.postpole.wheelfile.domain.report.TopEntryKind
import com.postpole.wheelfile.domain.report.YearEconomy
import com.postpole.wheelfile.domain.report.YearSummary
import com.postpole.wheelfile.ui.common.formatMoney
import com.postpole.wheelfile.ui.common.formatNumber
import com.postpole.wheelfile.ui.common.label
import com.postpole.wheelfile.ui.entry.label
import com.postpole.wheelfile.ui.pro.ProGate
import com.postpole.wheelfile.ui.theme.LocalWheelfileType
import com.postpole.wheelfile.ui.theme.PillShape
import com.postpole.wheelfile.ui.theme.Sizes
import com.postpole.wheelfile.ui.theme.Spacing

const val YEAR_SUMMARY_TAG = "YearSummaryCard"
const val YEAR_SUMMARY_LOCKED_TAG = "YearSummaryLocked"
const val YEAR_SUMMARY_SHARE_TAG = "YearSummaryShare"

/** One label and value of the card. The same rows feed the share text, so the two never disagree. */
data class YearSummaryLine(val label: String, val value: String)

/** The rows of [s] for [vehicle], in the order the card and the share text show them. */
fun yearSummaryLines(context: Context, vehicle: Vehicle, s: YearSummary): List<YearSummaryLine> = buildList {
    val unit = context.getString(vehicle.distanceUnit.label())
    add(YearSummaryLine(context.getString(R.string.year_summary_total), formatMoney(s.totalMinor, s.currency)))
    add(YearSummaryLine(context.getString(R.string.reports_legend_energy), formatMoney(s.energyMinor, s.currency)))
    add(YearSummaryLine(context.getString(R.string.reports_legend_service), formatMoney(s.serviceMinor, s.currency)))
    add(YearSummaryLine(context.getString(R.string.reports_legend_expenses), formatMoney(s.expenseMinor, s.currency)))
    s.costPerDistanceMinor?.let {
        add(
            YearSummaryLine(
                context.getString(R.string.year_summary_cost_per_distance),
                context.getString(R.string.reports_compare_cost_per, formatMoney(Math.round(it), s.currency), unit),
            ),
        )
    }
    s.distance?.let { add(YearSummaryLine(context.getString(R.string.year_summary_distance), "${formatNumber(it, 0)} $unit")) }
    s.economy.forEach { e -> add(YearSummaryLine(economyLabel(context, e, s.economy.size > 1), "${formatNumber(e.average, 1)} ${context.getString(e.unit.label())}")) }
    if (s.fuelFillUps > 0) add(YearSummaryLine(context.getString(R.string.year_summary_fillups), s.fuelFillUps.toString()))
    if (s.charges > 0) add(YearSummaryLine(context.getString(R.string.year_summary_charges), s.charges.toString()))
    add(YearSummaryLine(context.getString(R.string.year_summary_services), s.services.toString()))
    s.topEntry?.let { add(YearSummaryLine(context.getString(R.string.year_summary_top), topEntryText(context, it, s.currency))) }
}

private fun economyLabel(context: Context, e: YearEconomy, several: Boolean): String {
    val base = context.getString(R.string.year_summary_economy)
    if (!several) return base
    val stream = context.getString(
        when (e.stream) {
            EnergyStream.LIQUID -> R.string.stream_liquid
            EnergyStream.ELECTRIC -> R.string.stream_electric
            EnergyStream.GAS_KG -> R.string.stream_gas
        },
    )
    return "$base · $stream"
}

/** The category label and the amount. Never a note, workshop, station or custom category name. */
private fun topEntryText(context: Context, top: TopEntry, currency: String): String {
    val category = context.getString(
        when (top.kind) {
            TopEntryKind.FUEL -> R.string.history_fillup
            TopEntryKind.CHARGE -> R.string.history_charge
            TopEntryKind.SERVICE -> R.string.history_service
            TopEntryKind.EXPENSE -> top.expenseCategory?.label() ?: R.string.year_summary_top_expense
        },
    )
    return "$category · ${formatMoney(top.amountMinor, currency)}"
}

/** The plain text for the share sheet: no attachments, no note text. */
fun yearSummaryShareText(context: Context, vehicle: Vehicle, s: YearSummary): String {
    val heading = context.getString(R.string.year_summary_share_heading, vehicle.name, s.year.toString())
    if (s.isEmpty) return heading + "\n" + context.getString(R.string.year_summary_empty, s.year.toString())
    return (listOf(heading) + yearSummaryLines(context, vehicle, s).map { "${it.label}: ${it.value}" }).joinToString("\n")
}

/**
 * The Reports "Year summary" card: a year selector, then the numbers for the chosen calendar year. Older years show a
 * lock on the free plan, with a sample of the card behind the Pro prompt, and nothing is read for them.
 */
@Composable
fun YearSummaryCard(
    vehicle: Vehicle,
    state: ReportsUiState,
    onYear: (Int) -> Unit,
    onSeePro: () -> Unit,
    onViewed: (locked: Boolean) -> Unit,
    onShare: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val selected = state.years.firstOrNull { it.year == state.selectedYear } ?: return
    LaunchedEffect(selected.year, selected.locked) { onViewed(selected.locked) }
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.fillMaxWidth().testTag(YEAR_SUMMARY_TAG),
    ) {
        Column(Modifier.padding(Sizes.cardPadding), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
            Text(stringResource(R.string.year_summary_title), style = MaterialTheme.typography.titleMedium)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                state.years.forEach { option ->
                    val text = option.year.toString()
                    val description = if (option.locked) stringResource(R.string.year_summary_year_locked, text) else text
                    FilterChip(
                        selected = option.year == selected.year,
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
            ProGate(
                isPro = !selected.locked,
                onUpgrade = onSeePro,
                locked = { LockedYear(vehicle, selected.year, onSeePro) },
            ) {
                val summary = state.yearSummary
                if (summary == null || summary.isEmpty) {
                    Text(
                        stringResource(R.string.year_summary_empty, selected.year.toString()),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Lines(yearSummaryLines(context, vehicle, summary))
                }
                if (summary != null) {
                    OutlinedButton(
                        onClick = { onShare(yearSummaryShareText(context, vehicle, summary)) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = Sizes.touchTargetMin).testTag(YEAR_SUMMARY_SHARE_TAG),
                    ) { Text(stringResource(R.string.year_summary_share)) }
                }
            }
        }
    }
}

@Composable
private fun Lines(lines: List<YearSummaryLine>) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        lines.forEach { line ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(line.label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                Text(line.value, style = LocalWheelfileType.current.numberMedium)
            }
        }
    }
}

/** The lock for an older year on the free plan: the Pro prompt, and a made-up sample of the card (never the user's data). */
@Composable
private fun LockedYear(vehicle: Vehicle, year: Int, onSeePro: () -> Unit) {
    val context = LocalContext.current
    Column(Modifier.testTag(YEAR_SUMMARY_LOCKED_TAG), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Lock, contentDescription = null)
            Text(stringResource(R.string.year_summary_locked_title, year.toString()), style = MaterialTheme.typography.titleSmall)
        }
        Text(stringResource(R.string.year_summary_locked_body), style = MaterialTheme.typography.bodyMedium)
        Text(stringResource(R.string.year_summary_sample), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.alpha(0.5f)) { Lines(yearSummaryLines(context, vehicle, sample(vehicle, year))) }
        Button(onClick = onSeePro, modifier = Modifier.heightIn(min = Sizes.touchTargetMin), shape = PillShape) {
            Text(stringResource(R.string.reports_locked_cta))
        }
        Spacer(Modifier.height(Spacing.xs))
    }
}

/** Fixed example figures in the vehicle's currency and units. */
private fun sample(vehicle: Vehicle, year: Int) = YearSummary(
    year = year,
    currency = vehicle.currency,
    energyMinor = 120_000,
    serviceMinor = 45_000,
    expenseMinor = 30_000,
    costPerDistanceMinor = 15.0,
    distance = 13_000.0,
    economy = listOf(
        YearEconomy(
            EnergyStream.LIQUID,
            com.postpole.wheelfile.domain.economy.VehicleStatsCalculator.displayUnit(vehicle, EnergyStream.LIQUID),
            6.5,
        ),
    ),
    fuelFillUps = 24,
    charges = 0,
    services = 2,
    expenseCount = 6,
    topEntry = TopEntry(TopEntryKind.SERVICE, null, 38_000),
)
