/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.player

import kotlin.math.abs

/**
 * r72 item 45: where the in-app floating player settles after a drag. Offsets are the window's shift from its home
 * corner (bottom end): x in [-maxDx, 0], y in [-maxDy, 0]. A release snaps to the nearest corner of where the throw
 * would carry it; a throw (or drag) off the left or right side closes the player. The corner is kept for the next
 * video in this run of the app. Pure, unit-tested (R72FloatingSnapTest).
 */
object FloatingSnap {
    enum class Corner(val left: Boolean, val top: Boolean) { BOTTOM_END(false, false), BOTTOM_START(true, false), TOP_END(false, true), TOP_START(true, true) }

    data class Settle(val x: Float, val y: Float, val corner: Corner?, val dismiss: Boolean)

    /** Seconds of travel a throw adds before the nearest corner is picked. */
    const val PROJECT_S = 0.18f

    /** A sideways throw faster than this (px/s) at an edge closes the window. */
    const val FLING_CLOSE_PX_S = 2600f

    /** The share of the window that may be pulled past a side; past [CLOSE_SHARE] of it, letting go closes it. */
    const val OVERSHOOT_SHARE = 0.6f
    const val CLOSE_SHARE = 0.4f

    @Volatile var last: Corner = Corner.BOTTOM_END

    fun offsetOf(c: Corner, maxDx: Float, maxDy: Float) = (if (c.left) -maxDx else 0f) to (if (c.top) -maxDy else 0f)

    /** Horizontal drag range: the screen plus a pull past either side, so a pull can show it will close. */
    fun clampX(x: Float, maxDx: Float, width: Float): Float = x.coerceIn(-maxDx - width * OVERSHOOT_SHARE, width * OVERSHOOT_SHARE)

    fun clampY(y: Float, maxDy: Float): Float = y.coerceIn(-maxDy, 0f)

    fun settle(x: Float, y: Float, vx: Float, vy: Float, maxDx: Float, maxDy: Float, width: Float): Settle {
        val pastRight = x > width * CLOSE_SHARE
        val pastLeft = x < -maxDx - width * CLOSE_SHARE
        val sideways = abs(vx) > abs(vy) * 1.5f
        val flingRight = sideways && vx > FLING_CLOSE_PX_S && x >= -maxDx * 0.1f
        val flingLeft = sideways && vx < -FLING_CLOSE_PX_S && x <= -maxDx * 0.9f
        if (pastRight || flingRight) return Settle(width * 1.2f + 48f, y, null, true)
        if (pastLeft || flingLeft) return Settle(-maxDx - width * 1.2f - 48f, y, null, true)
        val px = x + vx * PROJECT_S
        val py = y + vy * PROJECT_S
        val corner = Corner.entries.first { it.left == (px < -maxDx / 2f) && it.top == (py < -maxDy / 2f) }
        val (cx, cy) = offsetOf(corner, maxDx, maxDy)
        return Settle(cx, cy, corner, false)
    }
}
