package com.postpole.wheelfile.widget

import android.content.Context
import androidx.glance.appwidget.updateAll
import com.postpole.wheelfile.analytics.Analytics
import com.postpole.wheelfile.data.db.EnergyLogDao
import com.postpole.wheelfile.data.db.ReminderDao
import com.postpole.wheelfile.data.db.Vehicle
import com.postpole.wheelfile.data.db.VehicleDao
import com.postpole.wheelfile.domain.widget.WidgetState
import com.postpole.wheelfile.domain.widget.WidgetStateBuilder
import com.postpole.wheelfile.domain.widget.WidgetVehicle
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetEntryPoint {
    fun vehicleDao(): VehicleDao
    fun reminderDao(): ReminderDao
    fun energyLogDao(): EnergyLogDao
}

private fun Vehicle.toWidgetVehicle() = WidgetVehicle(id, name, powertrain, archived, distanceUnit)

/** Reads the existing DAOs and builds the widget's small state snapshot. */
object WidgetStateLoader {
    suspend fun load(context: Context, now: Long = System.currentTimeMillis()): WidgetState {
        val deps = EntryPointAccessors.fromApplication(context.applicationContext, WidgetEntryPoint::class.java)
        return WidgetStateBuilder.build(
            vehicles = deps.vehicleDao().getAll().map { it.toWidgetVehicle() },
            reminders = deps.reminderDao().getPending(),
            readings = deps.reminderDao().getReadings(),
            lastUsedVehicleId = deps.energyLogDao().observeLastUsedActiveVehicleId().first(),
            now = now,
        )
    }
}

/** Asks Glance to redraw every placed widget. Never throws: the widget is a convenience and must not affect its caller. */
suspend fun refreshWidgets(context: Context, onError: (Throwable) -> Unit = {}) {
    try {
        WheelfileWidget().updateAll(context.applicationContext)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        onError(e)
    }
}

/**
 * Redraws the widget right after data changes: a save of any entry or reminder, an archive, and Delete all data (every
 * one of them changes a row these queries observe). The daily reminder worker also calls [refreshWidgets], so days
 * passing are picked up without any work of the widget's own.
 */
@Singleton
class WidgetRefresher @Inject constructor(
    @ApplicationContext private val context: Context,
    private val vehicles: VehicleDao,
    private val reminders: ReminderDao,
    private val energyLogs: EnergyLogDao,
    private val analytics: Analytics,
) {
    /** Collects forever; call from an application-scoped coroutine. */
    @OptIn(FlowPreview::class)
    suspend fun keepInSync() {
        try {
            combine(
                vehicles.observeAll(),
                reminders.observeAll(),
                reminders.observeReadings(),
                energyLogs.observeLastUsedActiveVehicleId(),
            ) { _, _, _, _ -> }
                .debounce(DEBOUNCE_MS)
                .collect { refreshWidgets(context, analytics::recordNonFatal) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            analytics.recordNonFatal(e)
        }
    }

    private companion object {
        const val DEBOUNCE_MS = 500L
    }
}
