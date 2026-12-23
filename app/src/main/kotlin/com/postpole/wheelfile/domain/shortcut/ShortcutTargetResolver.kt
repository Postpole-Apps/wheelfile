package com.postpole.wheelfile.domain.shortcut

import com.postpole.wheelfile.data.db.Powertrain

/** Which quick-add form a launcher shortcut opens. [analyticsValue] is the `kind` param of `shortcut_opened`. */
enum class ShortcutKind(val action: String, val analyticsValue: String) {
    FILL_UP("com.postpole.wheelfile.action.ADD_FILLUP", "fillup"),
    CHARGE("com.postpole.wheelfile.action.ADD_CHARGE", "charge"),
    ;

    companion object {
        fun fromAction(action: String?): ShortcutKind? = entries.firstOrNull { it.action == action }
    }
}

/** The few vehicle fields shortcut decisions need. Kept free of Room types so the rules are plain JVM code. */
data class ShortcutVehicle(
    val id: Long,
    val name: String,
    val powertrain: Powertrain,
    val archived: Boolean,
) {
    val canFillUp: Boolean get() = powertrain != Powertrain.ELECTRIC
    val canCharge: Boolean get() = powertrain == Powertrain.ELECTRIC || powertrain == Powertrain.PHEV

    /** The kind of the primary form for this vehicle: Charge for an EV, Fill-up for everything else. */
    val defaultKind: ShortcutKind get() = if (powertrain == Powertrain.ELECTRIC) ShortcutKind.CHARGE else ShortcutKind.FILL_UP

    fun supports(kind: ShortcutKind): Boolean = if (kind == ShortcutKind.CHARGE) canCharge else canFillUp
}

sealed interface ShortcutTarget {
    /** No unambiguous, usable vehicle: the Garage (its normal back-stack root) is shown. */
    data object Garage : ShortcutTarget

    /** The fill-up or charge form of [vehicleId]. */
    data class Form(val vehicleId: Long, val kind: ShortcutKind) : ShortcutTarget
}

/** The dynamic launcher shortcut: "Fill-up: <name>" or "Charge: <name>" for [vehicleId]. */
data class DynamicShortcutSpec(val vehicleId: Long, val name: String, val kind: ShortcutKind)

/** Pure rules for launcher shortcuts. Archived vehicles are never a target. */
object ShortcutTargetResolver {
    /**
     * The vehicle a shortcut without an explicit vehicle points at: the most recently used one if it is active,
     * otherwise the only active vehicle, otherwise none (several vehicles and no recent one: the user picks in the Garage).
     */
    fun preferredVehicle(vehicles: List<ShortcutVehicle>, lastUsedId: Long?): ShortcutVehicle? {
        val active = vehicles.filter { !it.archived }
        return active.firstOrNull { it.id == lastUsedId } ?: active.singleOrNull()
    }

    /**
     * Where [kind] leads. [requestedId] is the vehicle baked into the dynamic shortcut; it is only honoured while that
     * vehicle still exists, is active and supports the form. A vehicle that cannot take the form (a petrol car for
     * Charge, an EV for Fill-up) leads to the Garage rather than a form that does not apply to it.
     */
    fun resolve(
        kind: ShortcutKind,
        vehicles: List<ShortcutVehicle>,
        lastUsedId: Long?,
        requestedId: Long? = null,
    ): ShortcutTarget {
        val requested = vehicles.firstOrNull { it.id == requestedId && !it.archived }
        val vehicle = requested ?: preferredVehicle(vehicles, lastUsedId)
        return if (vehicle != null && vehicle.supports(kind)) ShortcutTarget.Form(vehicle.id, kind) else ShortcutTarget.Garage
    }

    /** The dynamic shortcut to publish, or null when there is no vehicle to point at (it is then removed). */
    fun dynamicShortcut(vehicles: List<ShortcutVehicle>, lastUsedId: Long?): DynamicShortcutSpec? =
        preferredVehicle(vehicles, lastUsedId)?.let { DynamicShortcutSpec(it.id, it.name, it.defaultKind) }
}
