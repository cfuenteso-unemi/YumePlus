/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.components

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView

/**
 * r53 item 16: the manga and novel readers' rotation. "Follow the phone" keeps the phone's own rotation (auto-rotate
 * on or off); Portrait / Landscape hold the reader that way while it is open, whatever the phone is set to. Leaving
 * the reader gives the screen its own rotation back. TVs never rotate (the choice is not shown there).
 */
enum class ReaderRotation(val key: String) {
    FOLLOW("follow"), PORTRAIT("portrait"), LANDSCAPE("landscape");

    companion object {
        fun of(key: String?): ReaderRotation = entries.firstOrNull { it.key == key } ?: FOLLOW

        /** Pure → unit tested: the activity orientation to ask for, or null to keep the screen's own. */
        fun request(rotation: ReaderRotation, tv: Boolean): Int? = when {
            tv -> null
            rotation == PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            rotation == LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else -> null
        }
    }
}

/** Holds [rotation] while the calling reader is on screen, then puts back what the screen had. */
@Composable
fun HoldReaderRotation(rotation: ReaderRotation) {
    val view = LocalView.current
    DisposableEffect(rotation) {
        val activity = generateSequence(view.context) { (it as? android.content.ContextWrapper)?.baseContext }.filterIsInstance<Activity>().firstOrNull()
        val original = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        val wanted = ReaderRotation.request(rotation, dev.asfakul.yumeiro.Edition.isTv)
        // Only a change: the same request again is still a binder call (BUG-7).
        if (activity != null && wanted != null && activity.requestedOrientation != wanted) activity.requestedOrientation = wanted
        onDispose { if (activity != null && activity.requestedOrientation != original) activity.requestedOrientation = original }
    }
}

/** The rotation choice as chips, drawn with the reader's own [chip]. Not shown on a TV. */
@Composable
fun ReaderRotationChips(selected: ReaderRotation, tagPrefix: String, chip: @Composable (String, Boolean, String, () -> Unit) -> Unit, onPick: (ReaderRotation) -> Unit) {
    if (dev.asfakul.yumeiro.Edition.isTv) return
    androidx.compose.material3.Text(
        dev.asfakul.yumeiro.l10n.tr(dev.asfakul.yumeiro.R.string.rd_rotation, "Rotation"),
        color = dev.asfakul.yumeiro.ui.theme.TextSecondary, fontSize = androidx.compose.ui.unit.TextUnit(12f, androidx.compose.ui.unit.TextUnitType.Sp),
    )
    androidx.compose.foundation.layout.FlowRow {
        for (r in ReaderRotation.entries) {
            val label = when (r) {
                ReaderRotation.FOLLOW -> dev.asfakul.yumeiro.l10n.tr(dev.asfakul.yumeiro.R.string.rd_rot_follow, "Follow the phone")
                ReaderRotation.PORTRAIT -> dev.asfakul.yumeiro.l10n.tr(dev.asfakul.yumeiro.R.string.rd_rot_portrait, "Portrait")
                ReaderRotation.LANDSCAPE -> dev.asfakul.yumeiro.l10n.tr(dev.asfakul.yumeiro.R.string.rd_rot_landscape, "Landscape")
            }
            chip(label, selected == r, "${tagPrefix}_rot_${r.key}") { onPick(r) }
        }
    }
}
