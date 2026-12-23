package com.postpole.wheelfile.ui

import androidx.lifecycle.ViewModel
import com.postpole.wheelfile.data.db.EnergyLogDao
import com.postpole.wheelfile.data.db.VehicleDao
import com.postpole.wheelfile.domain.shortcut.ShortcutTarget
import com.postpole.wheelfile.domain.shortcut.ShortcutTargetResolver
import com.postpole.wheelfile.shortcut.ShortcutRequest
import com.postpole.wheelfile.shortcut.toShortcutVehicle
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/** Turns a launcher-shortcut request into a destination using the current vehicles (archived ones are never targeted). */
@HiltViewModel
class ShortcutViewModel @Inject constructor(
    private val vehicles: VehicleDao,
    private val energyLogs: EnergyLogDao,
) : ViewModel() {
    suspend fun resolve(request: ShortcutRequest): ShortcutTarget = ShortcutTargetResolver.resolve(
        kind = request.kind,
        vehicles = vehicles.getAll().map { it.toShortcutVehicle() },
        lastUsedId = energyLogs.observeLastUsedActiveVehicleId().first(),
        requestedId = request.vehicleId,
    )
}
