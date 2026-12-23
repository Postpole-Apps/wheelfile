package com.postpole.wheelfile.shortcut

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.postpole.wheelfile.MainActivity
import com.postpole.wheelfile.R
import com.postpole.wheelfile.analytics.Analytics
import com.postpole.wheelfile.data.db.EnergyLogDao
import com.postpole.wheelfile.data.db.Vehicle
import com.postpole.wheelfile.data.db.VehicleDao
import com.postpole.wheelfile.domain.shortcut.DynamicShortcutSpec
import com.postpole.wheelfile.domain.shortcut.ShortcutKind
import com.postpole.wheelfile.domain.shortcut.ShortcutTargetResolver
import com.postpole.wheelfile.domain.shortcut.ShortcutVehicle
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import javax.inject.Inject
import javax.inject.Singleton

fun Vehicle.toShortcutVehicle() = ShortcutVehicle(id, name, powertrain, archived)

/**
 * Keeps the one dynamic launcher shortcut in step with the data: it points at the most recently used active vehicle
 * (or the only one) and disappears when that vehicle is deleted or archived, and after Delete all data, because it is
 * derived from the vehicle rows rather than stored. The static shortcuts live in `res/xml/shortcuts.xml`.
 */
@Singleton
class ShortcutPublisher @Inject constructor(
    @ApplicationContext private val context: Context,
    private val vehicles: VehicleDao,
    private val energyLogs: EnergyLogDao,
    private val analytics: Analytics,
) {
    /** Collects forever; call from an application-scoped coroutine. */
    suspend fun keepInSync() {
        try {
            combine(vehicles.observeAll(), energyLogs.observeLastUsedActiveVehicleId()) { all, lastUsed ->
                ShortcutTargetResolver.dynamicShortcut(all.map { it.toShortcutVehicle() }, lastUsed)
            }.distinctUntilChanged().collect { publish(it) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            analytics.recordNonFatal(e) // shortcuts are a convenience; they must never affect the app
        }
    }

    private fun publish(spec: DynamicShortcutSpec?) {
        try {
            if (spec == null) {
                ShortcutManagerCompat.removeDynamicShortcuts(context, listOf(DYNAMIC_ID))
            } else {
                ShortcutManagerCompat.setDynamicShortcuts(context, listOf(build(spec)))
            }
        } catch (e: Exception) {
            analytics.recordNonFatal(e)
        }
    }

    private fun build(spec: DynamicShortcutSpec): ShortcutInfoCompat {
        val label = context.getString(
            if (spec.kind == ShortcutKind.CHARGE) R.string.shortcut_charge_vehicle else R.string.shortcut_fillup_vehicle,
            spec.name,
        )
        val intent = Intent(spec.kind.action).setClass(context, MainActivity::class.java)
            .putExtra(EXTRA_VEHICLE_ID, spec.vehicleId)
        return ShortcutInfoCompat.Builder(context, DYNAMIC_ID)
            .setShortLabel(label)
            .setLongLabel(label)
            .setIcon(IconCompat.createWithResource(context, R.drawable.ic_stat_wheelfile))
            .setIntent(intent)
            .build()
    }

    companion object {
        const val DYNAMIC_ID = "dynamic_last_vehicle"
        const val EXTRA_VEHICLE_ID = "com.postpole.wheelfile.extra.VEHICLE_ID"
    }
}
