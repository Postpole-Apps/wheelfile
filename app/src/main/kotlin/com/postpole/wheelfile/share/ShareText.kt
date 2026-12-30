package com.postpole.wheelfile.share

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent

/** Store constants. The Play link is public, not a secret. */
object StoreLinks {
    const val PACKAGE_ID = "com.postpole.wheelfile"

    /** Raw referrer value; it is percent-encoded once inside [PLAY_URL]. */
    const val REFERRER = "utm_source=app_share&utm_medium=share"

    const val PLAY_URL =
        "https://play.google.com/store/apps/details?id=com.postpole.wheelfile&referrer=utm_source%3Dapp_share%26utm_medium%3Dshare"
}

/** Builds the Tell a friend message: the localised pitch and one Play link. Never any user data. */
object ShareText {
    fun build(pitch: String): String = pitch + "\n" + StoreLinks.PLAY_URL

    fun intent(pitch: String): Intent =
        Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, build(pitch))

    /** Opens the share sheet. Returns false (no crash) when nothing can handle it. */
    fun launch(context: Context, pitch: String): Boolean = try {
        context.startActivity(Intent.createChooser(intent(pitch), null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}
