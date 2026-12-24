package com.postpole.wheelfile.ui.vehicle

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import com.postpole.wheelfile.data.db.ExpenseCategory
import com.postpole.wheelfile.domain.history.HistorySearch
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.postpole.wheelfile.ads.ProPromptDismissMethod
import com.postpole.wheelfile.ui.pro.ProPromptSheet
import com.postpole.wheelfile.R
import com.postpole.wheelfile.ads.AdScreen
import com.postpole.wheelfile.ads.AdSlot
import com.postpole.wheelfile.data.VehicleData
import com.postpole.wheelfile.data.db.EnergyStream
import com.postpole.wheelfile.data.db.Vehicle
import com.postpole.wheelfile.domain.economy.StreamEconomy
import com.postpole.wheelfile.domain.history.HistoryBuilder
import com.postpole.wheelfile.domain.history.HistoryFilter
import com.postpole.wheelfile.domain.history.HistoryKind
import com.postpole.wheelfile.domain.history.HistoryRow
import com.postpole.wheelfile.domain.document.DocumentPreset
import com.postpole.wheelfile.domain.report.ReportRange
import com.postpole.wheelfile.domain.units.UnitConversion
import com.postpole.wheelfile.review.launchInAppReview
import com.postpole.wheelfile.ui.common.findActivity
import com.postpole.wheelfile.ui.document.DocumentsTab
import com.postpole.wheelfile.ui.pro.PaywallTrigger
import com.postpole.wheelfile.ui.report.PdfEvent
import com.postpole.wheelfile.ui.report.PdfReportViewModel
import com.postpole.wheelfile.ui.report.ReportsProCard
import com.postpole.wheelfile.ui.report.ReportsTab
import com.postpole.wheelfile.ui.common.EconomyDelta
import com.postpole.wheelfile.ui.common.formatMoney
import com.postpole.wheelfile.ui.common.formatNumber
import com.postpole.wheelfile.ui.common.label
import com.postpole.wheelfile.ui.entry.defaultFormIsCharge
import com.postpole.wheelfile.ui.entry.label
import com.postpole.wheelfile.ui.entry.supportsCharge
import com.postpole.wheelfile.ui.entry.supportsFillUp
import com.postpole.wheelfile.ui.theme.HeroShape
import com.postpole.wheelfile.ui.theme.LocalWheelfileColors
import com.postpole.wheelfile.ui.theme.LocalWheelfileType
import com.postpole.wheelfile.ui.theme.Sizes
import com.postpole.wheelfile.ui.theme.Spacing
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

enum class VehicleTab(val label: Int) {
    OVERVIEW(R.string.tab_overview),
    HISTORY(R.string.tab_history),
    DOCUMENTS(R.string.tab_documents),
    REPORTS(R.string.tab_reports),
}

class VehicleDetailActions(
    val onBack: () -> Unit,
    val onSwitch: (Long) -> Unit,
    val onAddEntry: (charge: Boolean) -> Unit,
    val onFilter: (HistoryFilter) -> Unit,
    val onArchive: () -> Unit,
    val onRestore: () -> Unit,
    val onDismissFreeLimit: () -> Unit,
    val onSeePro: () -> Unit,
    val onArchiveOpen: () -> Unit,
    val onArchivePick: (Long) -> Unit,
    /** Opens the service (false) or expense (true) form. */
    val onAddRecord: (expense: Boolean) -> Unit = {},
    /** The bell in the top app bar: this vehicle's Reminders. */
    val onOpenReminders: () -> Unit = {},
    /** A tab was shown: History and Reports mark the vehicle as reviewed for the V7 interstitial rule. */
    val onTabViewed: (VehicleTab) -> Unit = {},
    val onOpenDocument: (Long) -> Unit = {},
    val onAddDocument: () -> Unit = {},
    val onApplyPresets: (List<DocumentPreset>) -> Unit = {},
    val onRange: (ReportRange) -> Unit = {},
    val onCustomRange: (Long?, Long?) -> Unit = { _, _ -> },
    /** "Share history report (PDF)": Pro builds and shares it, free opens the Pro screen. */
    val onSharePdf: () -> Unit = {},
    /** The locked all-time chart range on Reports. Defaults to [onSeePro]. */
    val onSeeProCharts: () -> Unit = onSeePro,
    /** Overview settled and visible: the rest point where the `entries_milestone` sheet may show. */
    val onOverviewRestPoint: () -> Unit = {},
    /** Reports opened with data: the policy may show the `reports_3_months` card. */
    val onReportsOpened: () -> Unit = {},
    val onReportsCardCta: () -> Unit = {},
    val onReportsCardDismiss: () -> Unit = {},
    val onProSheetCta: () -> Unit = {},
    val onProSheetDismiss: (ProPromptDismissMethod) -> Unit = {},
    /** Delete was chosen on a History row: opens the confirmation. */
    val onDeleteRequested: (HistoryKind, Long) -> Unit = { _, _ -> },
    /** Edit was chosen on a History row (fill-up, charge, service or expense). */
    val onEditEntry: (HistoryRow) -> Unit = {},
    val onDeleteConfirm: () -> Unit = {},
    val onDeleteDismiss: () -> Unit = {},
    /** History search text changed. */
    val onSearch: (String) -> Unit = {},
    /** "Clear filters" on the empty History result. */
    val onClearFilters: () -> Unit = {},
    /** A year chip on the Reports Year summary card. */
    val onYear: (Int) -> Unit = {},
    /** The lock on an older year: opens the paywall with `year_summary_locked`. Defaults to [onSeePro]. */
    val onSeeProYear: () -> Unit = onSeePro,
    val onYearViewed: (locked: Boolean) -> Unit = {},
    /** Share the Year summary text through the system share sheet. */
    val onShareYear: (String) -> Unit = {},
)

@Composable
fun VehicleDetailRoute(
    onBack: () -> Unit,
    onSwitch: (Long) -> Unit,
    onAddEntry: (vehicleId: Long, charge: Boolean) -> Unit,
    onEditEntry: (vehicleId: Long, entryId: Long, charge: Boolean) -> Unit,
    onAddRecord: (vehicleId: Long, expense: Boolean) -> Unit,
    onEditRecord: (vehicleId: Long, recordId: Long, expense: Boolean) -> Unit,
    onOpenReminders: (vehicleId: Long) -> Unit,
    onOpenPro: (PaywallTrigger) -> Unit,
    onOpenDocument: (documentId: Long) -> Unit,
    onAddDocument: (vehicleId: Long) -> Unit,
    viewModel: VehicleDetailViewModel = hiltViewModel(),
    pdfViewModel: PdfReportViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val id = state.vehicle?.id
    val context = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.runtime.LaunchedEffect(pdfViewModel) {
        pdfViewModel.events.collect { event ->
            when (event) {
                is PdfEvent.Ready -> {
                    val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                        type = "application/pdf"
                        putExtra(android.content.Intent.EXTRA_STREAM, event.uri)
                        addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    val chooser = android.content.Intent.createChooser(send, context.getString(R.string.pdf_share_title))
                    try {
                        context.startActivity(chooser)
                    } catch (_: android.content.ActivityNotFoundException) {
                        android.widget.Toast.makeText(context, R.string.pdf_failed, android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
                PdfEvent.ProRequired -> onOpenPro(PaywallTrigger.PDF_REPORT)
                PdfEvent.Failed ->
                    android.widget.Toast.makeText(context, R.string.pdf_failed, android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }
    // Play In-App Review: no custom UI, no pre-question. Play decides whether the sheet shows; any failure is ignored.
    androidx.compose.runtime.LaunchedEffect(viewModel) {
        viewModel.reviewRequests.collect { context.findActivity()?.let { launchInAppReview(it) } }
    }
    androidx.compose.runtime.LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                VehicleDetailEvent.DeleteFailed ->
                    android.widget.Toast.makeText(context, R.string.entry_delete_failed, android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }
    // Back to the Garage, by the bar or the system gesture, records whether History or Reports was viewed.
    // After the Garage navigation starts, the ads policy may show `wf_interstitial_after_review` (spec §5.2).
    val activity = context.findActivity()
    val leave = { onBack(); viewModel.onLeaving(activity) }
    BackHandler(onBack = leave)
    VehicleDetailScreen(
        state = state,
        actions = VehicleDetailActions(
            onBack = leave,
            onSwitch = onSwitch,
            onAddEntry = { charge -> id?.let { onAddEntry(it, charge) } },
            onFilter = viewModel::setFilter,
            onArchive = { viewModel.archive() },
            onRestore = { viewModel.restore() },
            onDismissFreeLimit = viewModel::dismissFreeLimit,
            onSeePro = { viewModel.dismissFreeLimit(); onOpenPro(PaywallTrigger.VEHICLE_LIMIT) },
            onSeeProCharts = { onOpenPro(PaywallTrigger.ALL_TIME_CHARTS) },
            onArchiveOpen = viewModel::openArchivePicker,
            onArchivePick = viewModel::archiveAndRestore,
            onAddRecord = { expense -> id?.let { onAddRecord(it, expense) } },
            onOpenReminders = { id?.let(onOpenReminders) },
            onTabViewed = viewModel::onTabViewed,
            onOpenDocument = onOpenDocument,
            onAddDocument = { id?.let(onAddDocument) },
            onApplyPresets = viewModel::applyPresets,
            onRange = viewModel::setRange,
            onCustomRange = viewModel::setCustomRange,
            onYear = viewModel::setYear,
            onSeeProYear = { onOpenPro(PaywallTrigger.YEAR_SUMMARY_LOCKED) },
            onYearViewed = viewModel::onYearSummaryViewed,
            onShareYear = { text ->
                val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(android.content.Intent.EXTRA_TEXT, text)
                }
                try {
                    context.startActivity(android.content.Intent.createChooser(send, context.getString(R.string.year_summary_share_title)))
                } catch (_: android.content.ActivityNotFoundException) {
                    android.widget.Toast.makeText(context, R.string.pdf_failed, android.widget.Toast.LENGTH_SHORT).show()
                }
            },
            onSharePdf = {
                if (state.reports.isPro) id?.let(pdfViewModel::share) else onOpenPro(PaywallTrigger.PDF_REPORT)
            },
            onOverviewRestPoint = viewModel::onOverviewResumed,
            onReportsOpened = viewModel::onReportsOpened,
            onReportsCardCta = { viewModel.onReportsCardCta()?.let(onOpenPro) },
            onReportsCardDismiss = viewModel::dismissReportsCard,
            onProSheetCta = { viewModel.onProSheetCta()?.let(onOpenPro) },
            onProSheetDismiss = viewModel::dismissProSheet,
            onEditEntry = { row ->
                id?.let {
                    when (row.kind) {
                        HistoryKind.FILL_UP, HistoryKind.CHARGE -> onEditEntry(it, row.id, row.kind == HistoryKind.CHARGE)
                        HistoryKind.SERVICE -> onEditRecord(it, row.id, false)
                        HistoryKind.EXPENSE -> onEditRecord(it, row.id, true)
                    }
                }
            },
            onDeleteRequested = viewModel::onDeleteRequested,
            onDeleteConfirm = viewModel::confirmDelete,
            onDeleteDismiss = viewModel::dismissDelete,
            onSearch = viewModel::setSearch,
            onClearFilters = viewModel::clearHistoryFilters,
        ),
        historyAdSlot = { AdSlot(AdScreen.HISTORY) },
        documentsAdSlot = { AdSlot(AdScreen.DOCUMENTS) },
        reportsAdSlot = { AdSlot(AdScreen.REPORTS) },
    )
}

/**
 * s04-vehicle-overview, s05-history, s11-documents and s13-reports inside one Vehicle detail. Overview is ad-free; the
 * History, Documents and Reports tabs each carry a banner. The bell in the top bar opens this vehicle's Reminders (badge = due soon or overdue).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VehicleDetailScreen(
    state: VehicleDetailUiState,
    actions: VehicleDetailActions,
    historyAdSlot: @Composable () -> Unit,
    initialTab: VehicleTab = VehicleTab.OVERVIEW,
    /** Banner of the Documents list. The Document detail screen has none. */
    documentsAdSlot: @Composable () -> Unit = {},
    reportsAdSlot: @Composable () -> Unit = {},
) {
    var tabIndex by rememberSaveable { mutableStateOf(initialTab.ordinal) }
    // The entry whose delete dialog is open, as (kind, id). Saved, so a rotation or process death restores the dialog.
    var requested by rememberSaveable(stateSaver = RequestedDeleteSaver) { mutableStateOf<Pair<HistoryKind, Long>?>(null) }
    val tab = VehicleTab.entries[tabIndex]
    val vehicle = state.vehicle
    LaunchedEffect(tab) { actions.onTabViewed(tab) }
    // Rest point: Overview is on screen with its data (also after Back from a form). The sheet only shows here.
    val overviewReady = tab == VehicleTab.OVERVIEW && state.data != null
    LifecycleResumeEffect(overviewReady) {
        if (overviewReady) actions.onOverviewRestPoint()
        onPauseOrDispose {}
    }
    // Reports is on screen with its data: the rest point where the reports_3_months card may show.
    // Only after the user taps the Reports tab. tabIndex is saved, so a Reports tab restored after process death must
    // not evaluate at launch; this flag is not saved, so it is false again after a restore.
    var reportsTapped by remember { mutableStateOf(false) }
    val reportsReady = reportsTapped && tab == VehicleTab.REPORTS && state.data != null
    LaunchedEffect(reportsReady) { if (reportsReady) actions.onReportsOpened() }
    // Height of the floating button(s): lists reserve it plus the margins so the last item scrolls clear of the button.
    val density = LocalDensity.current
    var fabHeight by remember { mutableStateOf(0.dp) }
    val fabShown = vehicle != null && !vehicle.archived && tab != VehicleTab.REPORTS
    val fabInset = if (fabShown) maxOf(fabHeight, Sizes.fab) + Sizes.fabGap * 2 else 0.dp
    val fabMeasure = Modifier.onSizeChanged { fabHeight = with(density) { it.height.toDp() } }
    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = { VehicleSwitcher(state, actions.onSwitch) },
                    navigationIcon = {
                        IconButton(onClick = actions.onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                        }
                    },
                    actions = {
                        if (vehicle != null) {
                            RemindersBell(state.dueReminders, actions.onOpenReminders)
                            OverflowMenu(vehicle, actions)
                        }
                    },
                )
                VehicleTabs(tabIndex) {
                    tabIndex = it
                    if (VehicleTab.entries[it] == VehicleTab.REPORTS) reportsTapped = true
                }
            }
        },
        bottomBar = {
            if (vehicle != null) {
                when (tab) {
                    VehicleTab.HISTORY -> historyAdSlot()
                    VehicleTab.DOCUMENTS -> documentsAdSlot()
                    VehicleTab.REPORTS -> reportsAdSlot()
                    VehicleTab.OVERVIEW -> Unit
                }
            }
        },
        floatingActionButton = {
            if (vehicle != null && !vehicle.archived && tab == VehicleTab.DOCUMENTS) {
                ExtendedFloatingActionButton(
                    onClick = actions.onAddDocument,
                    modifier = fabMeasure,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ) { Text(stringResource(R.string.documents_add)) }
            } else if (vehicle != null && !vehicle.archived && (tab == VehicleTab.OVERVIEW || tab == VehicleTab.HISTORY)) {
                Column(fabMeasure, horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    if (vehicle.supportsCharge() && vehicle.supportsFillUp()) {
                        ExtendedFloatingActionButton(
                            onClick = { actions.onAddEntry(true) },
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                        ) { Text(stringResource(R.string.fab_charge)) }
                    }
                    val charge = vehicle.defaultFormIsCharge()
                    ExtendedFloatingActionButton(
                        onClick = { actions.onAddEntry(charge) },
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ) { Text(stringResource(if (charge) R.string.fab_charge else R.string.fab_fillup)) }
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            if (state.data == null) return@Box
            when (tab) {
                VehicleTab.OVERVIEW -> OverviewTab(state.data, state.readOnly, fabInset)
                VehicleTab.HISTORY -> HistoryTab(
                    state.data,
                    state.historyFilter,
                    actions.onFilter,
                    state.historyQuery,
                    actions.onSearch,
                    actions.onClearFilters,
                    fabInset,
                    onDelete = if (state.readOnly) null else { row -> requested = row.kind to row.id },
                    onEdit = if (state.readOnly) null else actions.onEditEntry,
                )
                VehicleTab.DOCUMENTS -> DocumentsTab(
                    state = state.documents,
                    now = state.now,
                    onOpen = actions.onOpenDocument,
                    onAdd = actions.onAddDocument,
                    onApplyPresets = actions.onApplyPresets,
                )
                VehicleTab.REPORTS -> ReportsTab(
                    vehicle = state.data.vehicle,
                    state = state.reports,
                    onRange = actions.onRange,
                    onCustom = actions.onCustomRange,
                    onSeePro = actions.onSeeProCharts,
                    onSharePdf = actions.onSharePdf,
                    onYear = actions.onYear,
                    onSeeProYear = actions.onSeeProYear,
                    onYearViewed = actions.onYearViewed,
                    onShareYear = actions.onShareYear,
                    proCard = state.reportsCard?.let {
                        ReportsProCard(state.proPrice, actions.onReportsCardCta, actions.onReportsCardDismiss)
                    },
                )
            }
        }
    }
    val sheetCount = state.proSheetCount
    val sheetTrigger = state.proSheetTrigger
    if (sheetCount != null && sheetTrigger != null && tab == VehicleTab.OVERVIEW) {
        ProPromptSheet(
            trigger = sheetTrigger,
            count = sheetCount,
            price = state.proPrice,
            onCta = actions.onProSheetCta,
            onDismiss = actions.onProSheetDismiss,
        )
    }
    DeleteEntryHost(state, requested, { requested = null }, actions)
    if (state.showFreeLimit) {
        FreeLimitDialog(onCancel = actions.onDismissFreeLimit, onSeePro = actions.onSeePro, onArchive = actions.onArchiveOpen)
    }
    if (state.showArchivePicker) {
        ArchivePickerDialog(state.switcher, actions.onArchivePick, actions.onDismissFreeLimit)
    }
}

/**
 * Fixed tabs sharing the full width when all four labels fit; otherwise a scrolling row (the selected tab is scrolled into
 * view by the row and the neighbouring tab peeks in). Labels are single-line and never clipped or wrapped mid-word.
 */
@Composable
internal fun VehicleTabs(selected: Int, onSelect: (Int) -> Unit) {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.titleSmall
    val density = LocalDensity.current
    val labels = VehicleTab.entries.map { stringResource(it.label) }
    val tabPadding = Spacing.s
    val tabs: @Composable () -> Unit = {
        labels.forEachIndexed { i, label ->
            Tab(
                selected = i == selected,
                onClick = { onSelect(i) },
                modifier = Modifier.heightIn(min = Sizes.tabRow),
            ) {
                Text(
                    label,
                    Modifier.padding(horizontal = tabPadding),
                    style = style,
                    maxLines = 1,
                    softWrap = false,
                    color = if (i == selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val needed = labels.sumOf {
            measurer.measure(it, style, softWrap = false, maxLines = 1, density = density).size.width
        } + with(density) { (tabPadding * 2 * labels.size).roundToPx() }
        if (needed <= constraints.maxWidth) {
            TabRow(selectedTabIndex = selected, tabs = tabs)
        } else {
            ScrollableTabRow(selectedTabIndex = selected, edgePadding = Spacing.s, tabs = tabs)
        }
    }
}

@Composable
private fun VehicleSwitcher(state: VehicleDetailUiState, onSwitch: (Long) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val name = state.vehicle?.name.orEmpty()
    val canSwitch = state.switcher.size > 1
    Box {
        Surface(
            onClick = { if (canSwitch) open = true },
            shape = RoundedCornerShape(percent = 50),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.heightIn(min = Sizes.touchTargetMin),
        ) {
            Row(Modifier.padding(start = 16.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                if (canSwitch) Icon(Icons.Default.ArrowDropDown, contentDescription = stringResource(R.string.switch_vehicle))
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            state.switcher.forEach { v ->
                DropdownMenuItem(text = { Text(v.name) }, onClick = { open = false; onSwitch(v.id) })
            }
        }
    }
}

/** The Reminders bell (48 dp target, 24 dp icon). The badge shows the due-soon count and is absent when nothing is due. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RemindersBell(due: Int, onClick: () -> Unit) {
    val description = if (due > 0) {
        pluralStringResource(R.plurals.reminders_bell_due, due, due)
    } else {
        stringResource(R.string.reminders_title)
    }
    IconButton(onClick = onClick) {
        BadgedBox(badge = { if (due > 0) Badge { Text(due.toString()) } }) {
            Icon(Icons.Default.Notifications, contentDescription = description)
        }
    }
}

@Composable
private fun OverflowMenu(vehicle: Vehicle, actions: VehicleDetailActions) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.more_options))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (!vehicle.archived) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.menu_add_service)) },
                    onClick = { open = false; actions.onAddRecord(false) },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.menu_add_expense)) },
                    onClick = { open = false; actions.onAddRecord(true) },
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(if (vehicle.archived) R.string.menu_restore else R.string.menu_archive)) },
                onClick = {
                    open = false
                    if (vehicle.archived) actions.onRestore() else actions.onArchive()
                },
            )
        }
    }
}

// ---- Overview ----

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OverviewTab(data: VehicleData, readOnly: Boolean, bottomInset: Dp) {
    var showHow by remember { mutableStateOf(false) }
    val v = data.vehicle
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Sizes.screenMargin, vertical = Spacing.m),
        verticalArrangement = Arrangement.spacedBy(Spacing.m),
    ) {
        if (readOnly) Text(stringResource(R.string.archived_notice), style = MaterialTheme.typography.bodyMedium)
        EconomyCard(data, onHow = { showHow = true })
        CostCard(data)
        Text(stringResource(R.string.overview_recent), style = MaterialTheme.typography.titleMedium)
        val recent = HistoryBuilder.build(data, HistoryFilter.ALL).flatMap { it.rows }.take(5)
        if (recent.isEmpty()) {
            Text(
                stringResource(R.string.overview_recent_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        recent.forEach { EntryRow(it, v) }
        Spacer(Modifier.height(bottomInset))
    }
    if (showHow) {
        ModalBottomSheet(onDismissRequest = { showHow = false }) { HowCalculated(data) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EconomyCard(data: VehicleData, onHow: () -> Unit) {
    val numbers = LocalWheelfileType.current
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(Sizes.cardPadding), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
            // FlowRow: the title keeps its whole-word width; the button drops to the next line when both do not fit.
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.overview_economy),
                    Modifier.padding(end = Spacing.s),
                    style = MaterialTheme.typography.titleMedium,
                    softWrap = false,
                )
                TextButton(onClick = onHow, Modifier.heightIn(min = Sizes.touchTargetMin)) {
                    Text(stringResource(R.string.overview_how_calculated))
                }
            }
            val streams = data.stats.streams.filter { it.average != null }
            if (streams.isEmpty()) {
                val ev = data.vehicle.powertrain == com.postpole.wheelfile.data.db.Powertrain.ELECTRIC
                Text(
                    stringResource(if (ev) R.string.overview_economy_empty_ev else R.string.overview_economy_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            // A PHEV has two streams, each with its own economy.
            streams.forEach { s ->
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    if (data.stats.streams.size > 1) {
                        Text(stringResource(streamLabel(s.stream)), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                        Text("${formatNumber(s.average!!, 1)} ${stringResource(s.unit.label())}", style = numbers.numberLarge)
                        s.deltaPercent?.let { EconomyDelta(it, s.unit) }
                    }
                    Text(
                        stringResource(R.string.overview_economy_average) +
                            (s.latest?.let { " · ${stringResource(R.string.overview_economy_latest)} ${formatNumber(it, 1)}" } ?: ""),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private fun streamLabel(s: EnergyStream) = when (s) {
    EnergyStream.LIQUID -> R.string.stream_liquid
    EnergyStream.ELECTRIC -> R.string.stream_electric
    EnergyStream.GAS_KG -> R.string.stream_gas
}

@Composable
private fun CostCard(data: VehicleData) {
    val v = data.vehicle
    val c = data.stats.costs
    val numbers = LocalWheelfileType.current
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(Sizes.cardPadding), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
            Text(stringResource(R.string.overview_costs), style = MaterialTheme.typography.titleMedium)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Spacing.xl)) {
                Stat(stringResource(R.string.overview_cost_total), formatMoney(c.totalMinor, v.currency), numbers.numberMedium)
                Stat(stringResource(R.string.overview_cost_energy), formatMoney(c.energyMinor, v.currency), numbers.numberMedium)
                Stat(
                    stringResource(R.string.overview_cost_per_distance, stringResource(v.distanceUnit.label())),
                    c.costPerDistanceMinor?.let { formatMoney(Math.round(it), v.currency) } ?: "–",
                    numbers.numberMedium,
                )
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String, style: androidx.compose.ui.text.TextStyle) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = style)
    }
}

/** The "How calculated?" sheet: explains the full-to-full window with the vehicle's own numbers. */
@Composable
private fun HowCalculated(data: VehicleData) {
    val v = data.vehicle
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(Spacing.m),
    ) {
        Text(stringResource(R.string.how_title), style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(R.string.how_body), style = MaterialTheme.typography.bodyMedium)
        Text(stringResource(R.string.how_missed), style = MaterialTheme.typography.bodyMedium)
        Text(stringResource(R.string.how_average), style = MaterialTheme.typography.bodyMedium)
        data.stats.streams.filter { it.validSegments > 0 }.forEach { s: StreamEconomy ->
            val distance = UnitConversion.fromKm(s.totalDistanceKm, v.distanceUnit)
            val quantity = if (s.stream == EnergyStream.LIQUID) UnitConversion.fromLitres(s.totalQuantity, v.volumeUnit) else s.totalQuantity
            val quantityUnit = when (s.stream) {
                EnergyStream.ELECTRIC -> stringResource(R.string.unit_kwh)
                EnergyStream.GAS_KG -> stringResource(R.string.unit_kg)
                EnergyStream.LIQUID -> stringResource(v.volumeUnit.label())
            }
            Text(
                stringResource(
                    R.string.how_your_numbers,
                    "${formatNumber(quantity, 1)} $quantityUnit",
                    "${formatNumber(distance, 0)} ${stringResource(v.distanceUnit.label())}",
                    s.validSegments,
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
            if (s.invalidSegments > 0) {
                Text(stringResource(R.string.how_invalid, s.invalidSegments), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

// ---- History ----

@Composable
private fun HistoryTab(
    data: VehicleData,
    filter: HistoryFilter,
    onFilter: (HistoryFilter) -> Unit,
    query: String,
    onSearch: (String) -> Unit,
    onClearFilters: () -> Unit,
    bottomInset: Dp,
    onDelete: ((HistoryRow) -> Unit)? = null,
    onEdit: ((HistoryRow) -> Unit)? = null,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val categoryLabel: (ExpenseCategory) -> String = { context.getString(it.label()) }
    // O(n) over the rows already loaded; no new query.
    val months = remember(data, filter, query) {
        HistoryBuilder.build(data, filter, rowFilter = HistorySearch.predicate(query, categoryLabel))
    }
    val hasEntries = data.logs.isNotEmpty() || data.services.isNotEmpty() || data.expenses.isNotEmpty()
    val v = data.vehicle
    var searchOpen by rememberSaveable { mutableStateOf(query.isNotBlank()) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).horizontalScroll(rememberScrollState())
                    .padding(start = Sizes.screenMargin, top = Spacing.s, bottom = Spacing.s),
                horizontalArrangement = Arrangement.spacedBy(Spacing.s),
            ) {
                HistoryFilter.entries.forEach { f ->
                    FilterChip(
                        selected = f == filter,
                        onClick = { onFilter(f) },
                        label = { Text(stringResource(filterLabel(f))) },
                        shape = RoundedCornerShape(10.dp),
                    )
                }
            }
            IconButton(onClick = { searchOpen = true }) {
                Icon(Icons.Filled.Search, contentDescription = stringResource(R.string.history_search))
            }
        }
        if (searchOpen) {
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { if (query.isEmpty()) focus.requestFocus() }
            OutlinedTextField(
                value = query,
                onValueChange = onSearch,
                modifier = Modifier.fillMaxWidth().padding(horizontal = Sizes.screenMargin).focusRequester(focus),
                singleLine = true,
                placeholder = { Text(stringResource(R.string.history_search)) },
                trailingIcon = {
                    IconButton(onClick = { onSearch(""); searchOpen = false }) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.history_search_close))
                    }
                },
            )
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = Sizes.screenMargin),
            verticalArrangement = Arrangement.spacedBy(Spacing.m),
        ) {
            if (months.isEmpty()) {
                if (hasEntries) {
                    // Entries exist but the chip and search hide all of them.
                    Column(
                        Modifier.fillMaxWidth().padding(vertical = Spacing.xl),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(Spacing.s),
                    ) {
                        Text(
                            stringResource(R.string.history_no_match),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TextButton(onClick = { onClearFilters(); searchOpen = false }) {
                            Text(stringResource(R.string.history_clear_filters))
                        }
                    }
                } else {
                    Text(
                        stringResource(R.string.history_empty),
                        Modifier.padding(vertical = Spacing.xl),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            val monthFmt = remember { DateTimeFormatter.ofPattern("LLLL yyyy") }
            months.forEach { group ->
                Surface(shape = HeroShape, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(Sizes.cardPadding), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(group.month.format(monthFmt), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                            Text(formatMoney(group.totalMinor, v.currency), style = LocalWheelfileType.current.numberMedium)
                        }
                        group.rows.forEach { r -> EntryRow(r, v, onDelete = onDelete?.let { d -> { d(r) } }, onEdit = onEdit?.let { e -> { e(r) } }) }
                    }
                }
            }
            Spacer(Modifier.height(bottomInset))
        }
    }
}

private fun filterLabel(f: HistoryFilter) = when (f) {
    HistoryFilter.ALL -> R.string.filter_all
    HistoryFilter.FUEL -> R.string.filter_fuel
    HistoryFilter.CHARGING -> R.string.filter_charging
    HistoryFilter.SERVICE -> R.string.filter_service
    HistoryFilter.EXPENSES -> R.string.filter_expenses
}

private val RequestedDeleteSaver = Saver<Pair<HistoryKind, Long>?, Any>(
    save = { p -> p?.let { listOf(it.first.name, it.second) } ?: emptyList<Any>() },
    restore = { saved ->
        val list = saved as List<*>
        if (list.size == 2) HistoryKind.valueOf(list[0] as String) to (list[1] as Number).toLong() else null
    },
)

@Composable
private fun entryDate(row: HistoryRow): String =
    Instant.ofEpochMilli(row.dateTime).atZone(ZoneId.systemDefault()).toLocalDate()
        .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))

@Composable
private fun entryTitle(row: HistoryRow): String = when (row.kind) {
    HistoryKind.FILL_UP -> stringResource(R.string.history_fillup)
    HistoryKind.CHARGE -> stringResource(R.string.history_charge)
    HistoryKind.SERVICE -> row.serviceItems.joinToString().ifEmpty { stringResource(R.string.history_service) }
    HistoryKind.EXPENSE -> row.customCategoryName
        ?: row.expenseCategory?.let { stringResource(it.label()) }
        ?: stringResource(R.string.history_expense)
}

/**
 * Opens the delete confirmation for the saved (kind, id) [requested]. The view model holds the resolved
 * [VehicleDetailUiState.pendingDelete]; after process death it is asked again, and a row that is gone just closes it.
 */
@Composable
private fun DeleteEntryHost(
    state: VehicleDetailUiState,
    requested: Pair<HistoryKind, Long>?,
    onClear: () -> Unit,
    actions: VehicleDetailActions,
) {
    val req = requested ?: return
    val data = state.data ?: return
    val row = remember(data, req) {
        HistoryBuilder.build(data, HistoryFilter.ALL).flatMap { it.rows }.firstOrNull { it.kind == req.first && it.id == req.second }
    }
    val pending = state.pendingDelete
    val resolved = pending != null && pending.kind == req.first && pending.id == req.second
    LaunchedEffect(req, row == null, resolved) {
        when {
            row == null -> { onClear(); actions.onDeleteDismiss() }
            !resolved -> actions.onDeleteRequested(req.first, req.second)
        }
    }
    if (row == null || pending == null || !resolved) return
    val dismiss = { onClear(); actions.onDeleteDismiss() }
    AlertDialog(
        onDismissRequest = dismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            Text(stringResource(R.string.entry_delete_title), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.s), modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "${entryTitle(row)} · ${entryDate(row)}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    stringResource(if (pending.hasAttachments) R.string.entry_delete_body_attachments else R.string.entry_delete_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onClear(); actions.onDeleteConfirm() },
                modifier = Modifier.heightIn(min = Sizes.touchTargetMin),
            ) { Text(stringResource(R.string.entry_delete), color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = {
            TextButton(onClick = dismiss, modifier = Modifier.heightIn(min = Sizes.touchTargetMin)) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}

@Composable
internal fun EntryRow(row: HistoryRow, vehicle: Vehicle, onDelete: (() -> Unit)? = null, onEdit: (() -> Unit)? = null) {
    val colors = LocalWheelfileColors.current
    val numbers = LocalWheelfileType.current
    val date = entryDate(row)
    val title = entryTitle(row)
    val meta = buildList {
        add(date)
        row.odometer?.let { add("${formatNumber(it, 0)} ${stringResource(vehicle.distanceUnit.label())}") }
        row.quantity?.let {
            val unit = if (row.kind == HistoryKind.CHARGE) stringResource(R.string.unit_kwh) else stringResource(vehicle.volumeUnit.label())
            add("${formatNumber(it, 2)} $unit")
        }
        if ((row.kind == HistoryKind.FILL_UP || row.kind == HistoryKind.CHARGE) && !row.isFull) add(stringResource(R.string.history_partial))
    }.joinToString(" · ")
    Column(Modifier.fillMaxWidth().heightIn(min = Sizes.listRowMin).padding(vertical = Spacing.xs)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            row.totalMinor?.let { Text(formatMoney(it, vehicle.currency), style = numbers.numberMedium) }
            if (onDelete != null) {
                var open by remember { mutableStateOf(false) }
                val description = stringResource(R.string.history_entry_options_cd, title, date)
                Box {
                    IconButton(onClick = { open = true }, modifier = Modifier.size(Sizes.touchTargetMin)) {
                        Icon(
                            Icons.Default.MoreVert,
                            contentDescription = description,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                        if (onEdit != null) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.entry_edit), color = MaterialTheme.colorScheme.onSurface) },
                                onClick = { open = false; onEdit() },
                                modifier = Modifier.heightIn(min = Sizes.touchTargetMin),
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.entry_delete), color = MaterialTheme.colorScheme.error) },
                            onClick = { open = false; onDelete() },
                            modifier = Modifier.heightIn(min = Sizes.touchTargetMin),
                        )
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalAlignment = Alignment.CenterVertically) {
            row.economy?.let {
                val unit = com.postpole.wheelfile.domain.economy.VehicleStatsCalculator.displayUnit(
                    vehicle, row.stream ?: EnergyStream.LIQUID,
                )
                Text("${formatNumber(it, 1)} ${stringResource(unit.label())}", style = MaterialTheme.typography.labelMedium)
                row.deltaPercent?.let { d -> EconomyDelta(d, unit) }
            }
            if (row.checkOdometer) {
                Text(stringResource(R.string.history_check_odometer), style = MaterialTheme.typography.labelMedium, color = colors.warning)
            }
            if (row.missedPrevious) {
                Text(stringResource(R.string.history_missed), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
