package com.postpole.wheelfile.ui.reminder

import android.content.ActivityNotFoundException
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.postpole.wheelfile.R
import com.postpole.wheelfile.data.ReminderItem
import com.postpole.wheelfile.data.db.ReminderKind
import com.postpole.wheelfile.domain.reminder.ReminderStatus
import com.postpole.wheelfile.reminders.AndroidReminderNotifier
import com.postpole.wheelfile.reminders.NotificationSettingsIntent
import com.postpole.wheelfile.reminders.ReminderNotificationStatus
import com.postpole.wheelfile.ui.common.formatDate
import com.postpole.wheelfile.ui.common.formatNumber
import com.postpole.wheelfile.ui.common.label
import com.postpole.wheelfile.ui.theme.HeroShape
import com.postpole.wheelfile.ui.theme.LocalWheelfileColors
import com.postpole.wheelfile.ui.theme.Sizes
import com.postpole.wheelfile.ui.theme.Spacing
import kotlin.math.abs

/** s09-reminders. Opened from the Vehicle detail bell (one vehicle) or Settings › Reminders (all). 0 ads. */
@Composable
fun RemindersRoute(
    onBack: () -> Unit,
    onAdd: (vehicleId: Long) -> Unit,
    onLogService: (vehicleId: Long, title: String) -> Unit,
    viewModel: RemindersViewModel = hiltViewModel(),
    starter: StarterRemindersViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // The vehicle a starter offer would be for: the filtered one, or the only active one.
    val starterTarget = state.vehicle?.takeIf { !it.archived }?.id ?: state.vehicles.singleOrNull()?.id
    val canOfferStarter by remember(starterTarget) {
        starterTarget?.let(starter::canOffer) ?: flowOf(false)
    }.collectAsStateWithLifecycle(false)
    StarterRemindersHost(starter)
    val context = LocalContext.current
    // Derived from the system on every resume, so coming back from the system screen updates it without a restart.
    var blocked by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        blocked = ReminderNotificationStatus.read(context)
        onPauseOrDispose { }
    }
    val bannerVisible = blocked && state.items.any { !it.reminder.done }
    LaunchedEffect(bannerVisible) { if (bannerVisible) viewModel.onBlockedHintShown() }
    RemindersScreen(
        state, onBack, onAdd, viewModel::markDone, viewModel::delete,
        notificationsBlocked = blocked,
        onOpenNotificationSettings = {
            viewModel.onSettingsOpened()
            openNotificationSettings(context)
        },
        showStarterOffer = canOfferStarter && state.items.isEmpty(),
        onStarterOffer = { starterTarget?.let(starter::show) },
        events = viewModel.events,
        onLogService = { vehicleId, title ->
            viewModel.onLogServiceOpened()
            onLogService(vehicleId, title)
        },
    )
}

private fun openNotificationSettings(context: Context) {
    val intents = NotificationSettingsIntent.build(context, AndroidReminderNotifier.canNotify(context))
    val opened = intents.any { intent ->
        try {
            context.startActivity(intent)
            true
        } catch (e: ActivityNotFoundException) {
            false
        } catch (e: SecurityException) {
            false
        }
    }
    if (!opened) Toast.makeText(context, R.string.reminders_blocked_open_failed, Toast.LENGTH_LONG).show()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemindersScreen(
    state: RemindersUiState,
    onBack: () -> Unit,
    onAdd: (Long) -> Unit,
    onDone: (ReminderItem) -> Unit,
    onDelete: (ReminderItem) -> Unit,
    notificationsBlocked: Boolean = false,
    onOpenNotificationSettings: () -> Unit = {},
    showStarterOffer: Boolean = false,
    onStarterOffer: () -> Unit = {},
    events: Flow<RemindersEvent> = emptyFlow(),
    onLogService: (vehicleId: Long, title: String) -> Unit = { _, _ -> },
) {
    var pickVehicle by remember { mutableStateOf(false) }
    val snackbarHost = remember { SnackbarHostState() }
    val markedDone = stringResource(R.string.reminder_marked_done)
    val logService = stringResource(R.string.reminder_log_service)
    val latestOnLogService by rememberUpdatedState(onLogService)
    LaunchedEffect(events) {
        events.collect { event ->
            when (event) {
                is RemindersEvent.OfferLogService -> launch {
                    snackbarHost.currentSnackbarData?.dismiss()
                    val result = snackbarHost.showSnackbar(markedDone, actionLabel = logService, duration = SnackbarDuration.Short)
                    if (result == SnackbarResult.ActionPerformed) latestOnLogService(event.vehicleId, event.title)
                }
            }
        }
    }
    // Which vehicle a new reminder is for: the filtered one, the only active one, or a choice from the menu.
    val target = state.vehicle?.takeIf { !it.archived } ?: state.vehicles.singleOrNull()
    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHost) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.reminders_title), style = MaterialTheme.typography.titleLarge)
                        state.vehicle?.let {
                            Text(it.name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
            )
        },
        floatingActionButton = {
            if (state.loaded && state.vehicles.isNotEmpty() && (state.vehicle == null || target != null)) {
                Box {
                    ExtendedFloatingActionButton(
                        onClick = { if (target != null) onAdd(target.id) else pickVehicle = true },
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ) { Text(stringResource(R.string.reminders_add)) }
                    DropdownMenu(expanded = pickVehicle, onDismissRequest = { pickVehicle = false }) {
                        state.vehicles.forEach { v ->
                            DropdownMenuItem(text = { Text(v.name) }, onClick = { pickVehicle = false; onAdd(v.id) })
                        }
                    }
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            if (!state.loaded) return@Box
            if (state.items.isEmpty()) {
                Column(
                    Modifier.align(Alignment.Center).padding(Spacing.xl),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(Spacing.m),
                ) {
                    Text(
                        stringResource(R.string.reminders_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (showStarterOffer) {
                        FilledTonalButton(
                            onClick = onStarterOffer,
                            modifier = Modifier.heightIn(min = Sizes.touchTargetMin).testTag(REMINDERS_STARTER_BUTTON_TAG),
                        ) { Text(stringResource(R.string.starter_title)) }
                    }
                }
                return@Box
            }
            val dueSoon = state.items.filter { it.state != null && it.state.status != ReminderStatus.UPCOMING }
            val upcoming = state.items.filter { it.state?.status == ReminderStatus.UPCOMING }
            val done = state.items.filter { it.reminder.done }
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = Sizes.screenMargin, end = Sizes.screenMargin, top = Spacing.m, bottom = Sizes.fab + Sizes.fabGap * 3,
                ),
                verticalArrangement = Arrangement.spacedBy(Spacing.m),
            ) {
                if (notificationsBlocked && state.items.any { !it.reminder.done }) {
                    item(key = BANNER_KEY) { NotificationsBlockedBanner(onOpenNotificationSettings) }
                }
                section(R.string.reminders_due_soon, dueSoon, state.vehicle == null, onDone, onDelete)
                section(R.string.reminders_upcoming, upcoming, state.vehicle == null, onDone, onDelete)
                section(R.string.reminders_done, done, state.vehicle == null, onDone, onDelete)
            }
        }
    }
}

const val REMINDERS_BLOCKED_BANNER_TAG = "reminders_blocked_banner"
const val REMINDERS_STARTER_BUTTON_TAG = "reminders_starter_button"
private const val BANNER_KEY = "blockedBanner"

/** Shown while notifications are off. Not dismissible, never an ad or a Pro prompt. */
@Composable
private fun NotificationsBlockedBanner(onOpenSettings: () -> Unit) {
    val colors = LocalWheelfileColors.current
    Surface(
        shape = HeroShape,
        color = colors.warningContainer,
        modifier = Modifier.fillMaxWidth().testTag(REMINDERS_BLOCKED_BANNER_TAG),
    ) {
        Row(Modifier.padding(Sizes.cardPadding), horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
            Icon(Icons.Default.Notifications, contentDescription = null, modifier = Modifier.size(24.dp), tint = colors.onWarningContainer)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    Text(stringResource(R.string.reminders_blocked_title), style = MaterialTheme.typography.titleSmall, color = colors.onWarningContainer)
                    Text(stringResource(R.string.reminders_blocked_body), style = MaterialTheme.typography.bodyMedium, color = colors.onWarningContainer)
                }
                TextButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.heightIn(min = 48.dp),
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.onWarningContainer),
                ) { Text(stringResource(R.string.reminders_blocked_action)) }
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.section(
    title: Int,
    items: List<ReminderItem>,
    showVehicle: Boolean,
    onDone: (ReminderItem) -> Unit,
    onDelete: (ReminderItem) -> Unit,
) {
    if (items.isEmpty()) return
    item(key = "h$title") { Text(stringResource(title), style = MaterialTheme.typography.titleMedium) }
    items(items, key = { it.reminder.id }) { ReminderRow(it, showVehicle, onDone, onDelete) }
}

@Composable
private fun ReminderRow(item: ReminderItem, showVehicle: Boolean, onDone: (ReminderItem) -> Unit, onDelete: (ReminderItem) -> Unit) {
    val colors = LocalWheelfileColors.current
    val r = item.reminder
    val state = item.state
    val unit = stringResource(item.vehicle.distanceUnit.label())
    val container = when (state?.status) {
        ReminderStatus.OVERDUE -> MaterialTheme.colorScheme.errorContainer
        ReminderStatus.DUE_SOON -> colors.warningContainer
        else -> MaterialTheme.colorScheme.surfaceContainer
    }
    val content = when (state?.status) {
        ReminderStatus.OVERDUE -> MaterialTheme.colorScheme.onErrorContainer
        ReminderStatus.DUE_SOON -> colors.onWarningContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    Surface(shape = RoundedCornerShape(20.dp), color = container, contentColor = content, modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = Spacing.m), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(r.title, style = MaterialTheme.typography.titleSmall)
                    if (showVehicle) Text(item.vehicle.name, style = MaterialTheme.typography.bodySmall)
                }
                state?.let { StatusPill(it.status, it.daysLeft, it.distanceLeft, unit) }
            }
            if (r.kind != ReminderKind.ODOMETER && r.dueDate != null) {
                Text(stringResource(R.string.reminder_due_on, formatDate(r.dueDate)), style = MaterialTheme.typography.bodySmall)
            }
            if (r.kind != ReminderKind.DATE && r.dueOdometer != null) {
                Text(
                    stringResource(R.string.reminder_at_odometer, formatNumber(r.dueOdometer, 0), unit),
                    style = MaterialTheme.typography.bodySmall,
                )
                state?.distanceLeft?.takeIf { it > 0 }?.let {
                    Text(
                        stringResource(R.string.reminder_distance_left, formatNumber(it, 0), unit) +
                            (state.estimatedDueDate?.let { d -> " · " + stringResource(R.string.reminder_estimated_around, formatDate(d)) } ?: ""),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            item.snoozedUntil?.let {
                Text(stringResource(R.string.reminder_snoozed_until, formatDate(it)), style = MaterialTheme.typography.bodySmall)
            }
            if (r.kind == ReminderKind.FIRST_OF) {
                Text(stringResource(R.string.reminder_whichever_first), style = MaterialTheme.typography.bodySmall)
            }
            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (!r.done) {
                    TextButton(onClick = { onDone(item) }, Modifier.heightIn(min = Sizes.touchTargetMin)) {
                        Text(stringResource(R.string.reminder_mark_done))
                    }
                }
                IconButton(onClick = { onDelete(item) }) {
                    Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.reminder_delete))
                }
            }
        }
    }
}

private const val SHORT_DATE_DAYS = 60L

@Composable
private fun StatusPill(status: ReminderStatus, daysLeft: Long?, distanceLeft: Double?, unit: String) {
    val text = when {
        status == ReminderStatus.OVERDUE -> stringResource(R.string.reminder_overdue)
        daysLeft != null && daysLeft <= 0 -> stringResource(R.string.reminder_due_today)
        // Whichever-first: a close distance beats a far date.
        daysLeft != null && (distanceLeft == null || daysLeft <= SHORT_DATE_DAYS) ->
            pluralStringResource(R.plurals.reminder_in_days, daysLeft.toInt(), daysLeft.toInt())
        distanceLeft != null -> stringResource(R.string.reminder_about_left_short, formatNumber(abs(distanceLeft), 0), unit)
        else -> stringResource(R.string.reminder_due_soon)
    }
    Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.onSurface) {
        Text(text, Modifier.padding(horizontal = Spacing.s, vertical = Spacing.xxs), style = MaterialTheme.typography.labelMedium)
    }
}
