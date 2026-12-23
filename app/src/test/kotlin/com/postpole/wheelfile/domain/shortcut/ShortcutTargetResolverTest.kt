package com.postpole.wheelfile.domain.shortcut

import com.postpole.wheelfile.data.db.Powertrain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShortcutTargetResolverTest {
    private fun v(id: Long, p: Powertrain = Powertrain.PETROL, archived: Boolean = false) =
        ShortcutVehicle(id, "Car $id", p, archived)

    private fun resolve(
        kind: ShortcutKind,
        vehicles: List<ShortcutVehicle>,
        lastUsed: Long? = null,
        requested: Long? = null,
    ) = ShortcutTargetResolver.resolve(kind, vehicles, lastUsed, requested)

    @Test
    fun noVehiclesOpensGarageAndPublishesNothing() {
        assertEquals(ShortcutTarget.Garage, resolve(ShortcutKind.FILL_UP, emptyList()))
        assertEquals(ShortcutTarget.Garage, resolve(ShortcutKind.CHARGE, emptyList(), lastUsed = 1))
        assertNull(ShortcutTargetResolver.dynamicShortcut(emptyList(), null))
    }

    @Test
    fun oneVehicleIsTheTargetEvenWithoutRecentUse() {
        val all = listOf(v(1))
        assertEquals(ShortcutTarget.Form(1, ShortcutKind.FILL_UP), resolve(ShortcutKind.FILL_UP, all))
        assertEquals(DynamicShortcutSpec(1, "Car 1", ShortcutKind.FILL_UP), ShortcutTargetResolver.dynamicShortcut(all, null))
    }

    @Test
    fun severalVehiclesWithoutRecentOneOpenGarage() {
        val all = listOf(v(1), v(2))
        assertEquals(ShortcutTarget.Garage, resolve(ShortcutKind.FILL_UP, all))
        assertNull(ShortcutTargetResolver.dynamicShortcut(all, null))
    }

    @Test
    fun mostRecentlyUsedWinsAmongSeveral() {
        val all = listOf(v(1), v(2))
        assertEquals(ShortcutTarget.Form(2, ShortcutKind.FILL_UP), resolve(ShortcutKind.FILL_UP, all, lastUsed = 2))
        assertEquals(2L, ShortcutTargetResolver.dynamicShortcut(all, 2)?.vehicleId)
    }

    @Test
    fun electricGetsChargeLabelAndLiquidGetsFillUp() {
        val ev = v(1, Powertrain.ELECTRIC)
        assertEquals(ShortcutKind.CHARGE, ShortcutTargetResolver.dynamicShortcut(listOf(ev), null)?.kind)
        assertEquals(ShortcutKind.FILL_UP, ShortcutTargetResolver.dynamicShortcut(listOf(v(2)), null)?.kind)
        // A PHEV's primary form is the fill-up, as on the vehicle screen.
        assertEquals(ShortcutKind.FILL_UP, ShortcutTargetResolver.dynamicShortcut(listOf(v(3, Powertrain.PHEV)), null)?.kind)
    }

    @Test
    fun formThatDoesNotApplyToTheVehicleOpensGarage() {
        assertEquals(ShortcutTarget.Garage, resolve(ShortcutKind.CHARGE, listOf(v(1))))
        assertEquals(ShortcutTarget.Garage, resolve(ShortcutKind.FILL_UP, listOf(v(1, Powertrain.ELECTRIC))))
        assertEquals(
            ShortcutTarget.Form(1, ShortcutKind.CHARGE),
            resolve(ShortcutKind.CHARGE, listOf(v(1, Powertrain.PHEV))),
        )
    }

    @Test
    fun archivedVehiclesAreNeverTargeted() {
        val archivedOnly = listOf(v(1, archived = true))
        assertEquals(ShortcutTarget.Garage, resolve(ShortcutKind.FILL_UP, archivedOnly, lastUsed = 1, requested = 1))
        assertNull(ShortcutTargetResolver.dynamicShortcut(archivedOnly, 1))

        // The recent vehicle was archived: the single remaining active one is used, not the archived one.
        val mixed = listOf(v(1, archived = true), v(2))
        assertEquals(ShortcutTarget.Form(2, ShortcutKind.FILL_UP), resolve(ShortcutKind.FILL_UP, mixed, lastUsed = 1))
        assertEquals(2L, ShortcutTargetResolver.dynamicShortcut(mixed, 1)?.vehicleId)
    }

    @Test
    fun staleRequestedVehicleFallsBackToThePreferredOne() {
        val all = listOf(v(1), v(2, archived = true))
        // The dynamic shortcut still points at 2, which has since been archived (or deleted: id 99).
        assertEquals(ShortcutTarget.Form(1, ShortcutKind.FILL_UP), resolve(ShortcutKind.FILL_UP, all, requested = 2))
        assertEquals(ShortcutTarget.Form(1, ShortcutKind.FILL_UP), resolve(ShortcutKind.FILL_UP, all, requested = 99))
    }

    @Test
    fun requestedActiveVehicleBeatsTheRecentOne() {
        val all = listOf(v(1), v(2))
        assertEquals(ShortcutTarget.Form(1, ShortcutKind.FILL_UP), resolve(ShortcutKind.FILL_UP, all, lastUsed = 2, requested = 1))
    }

    @Test
    fun actionsRoundTrip() {
        ShortcutKind.entries.forEach { assertEquals(it, ShortcutKind.fromAction(it.action)) }
        assertNull(ShortcutKind.fromAction("android.intent.action.MAIN"))
        assertNull(ShortcutKind.fromAction(null))
    }
}
