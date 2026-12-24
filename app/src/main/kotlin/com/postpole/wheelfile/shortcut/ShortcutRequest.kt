package com.postpole.wheelfile.shortcut

import android.content.Intent
import com.postpole.wheelfile.domain.shortcut.ShortcutKind
import com.postpole.wheelfile.widget.WidgetLinks

/** A launcher shortcut tap: which form, and the vehicle baked into the dynamic shortcut (null for the static ones). */
data class ShortcutRequest(val kind: ShortcutKind, val vehicleId: Long? = null, val fromWidget: Boolean = false) {
    companion object {
        /** Null for any intent that is not one of the shortcut actions (a normal launch, or another app's intent). */
        fun from(intent: Intent?): ShortcutRequest? {
            val kind = ShortcutKind.fromAction(intent?.action) ?: return null
            val id = intent?.getLongExtra(ShortcutPublisher.EXTRA_VEHICLE_ID, -1L)?.takeIf { it > 0 }
            return ShortcutRequest(kind, id, WidgetLinks.isFromWidget(intent))
        }
    }
}
