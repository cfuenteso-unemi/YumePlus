/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.player

import androidx.compose.ui.unit.Density

/**
 * r73 item 51 (StreamLah #36): "Size of the controls" for the video player, 100 %, 115 % or 130 %. The player's control
 * overlay is drawn with a density [scale] times the screen's, so the buttons, their labels and the gaps between them all
 * grow together (a tablet can use 130 % while a phone stays at 100 %; the setting is stored on the device only).
 * Pure → unit tested.
 */
object ControlScale {
    val CHOICES = listOf(100, 115, 130)
    const val DEFAULT = 100

    /** A saved value, or the default when it isn't one of [CHOICES]. */
    fun sanitize(percent: Int): Int = if (percent in CHOICES) percent else DEFAULT

    /** [base] grown by [percent]; the font scale grows with it so labels keep their place next to the icons. */
    fun density(base: Density, percent: Int): Density {
        val f = sanitize(percent) / 100f
        return if (f == 1f) base else Density(base.density * f, base.fontScale)
    }
}
