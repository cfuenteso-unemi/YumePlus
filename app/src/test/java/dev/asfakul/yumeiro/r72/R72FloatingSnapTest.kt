/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r72

import dev.asfakul.yumeiro.player.FloatingSnap
import dev.asfakul.yumeiro.player.FloatingSnap.Corner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** r72 item 45: the floating player snaps to a corner and closes when thrown off a side. */
class R72FloatingSnapTest {
    private val dx = 700f
    private val dy = 1600f
    private val w = 560f

    @Test fun releaseSnapsToTheNearestCorner() {
        assertEquals(Corner.BOTTOM_END, FloatingSnap.settle(-100f, -200f, 0f, 0f, dx, dy, w).corner)
        assertEquals(Corner.BOTTOM_START, FloatingSnap.settle(-600f, -100f, 0f, 0f, dx, dy, w).corner)
        assertEquals(Corner.TOP_END, FloatingSnap.settle(-200f, -1500f, 0f, 0f, dx, dy, w).corner)
        val tl = FloatingSnap.settle(-650f, -1200f, 0f, 0f, dx, dy, w)
        assertEquals(Corner.TOP_START, tl.corner)
        assertEquals(-dx, tl.x)
        assertEquals(-dy, tl.y)
        assertFalse(tl.dismiss)
    }

    @Test fun aThrowCarriesItToTheFarCorner() {
        // Let go near the bottom end but thrown up and to the left: it lands top start.
        assertEquals(Corner.TOP_START, FloatingSnap.settle(-200f, -300f, -2400f, -5000f, dx, dy, w).corner)
        // A slow upward nudge stays at the bottom.
        assertEquals(Corner.BOTTOM_END, FloatingSnap.settle(-50f, -100f, 0f, -300f, dx, dy, w).corner)
    }

    @Test fun throwingOrPullingOffASideCloses() {
        assertTrue(FloatingSnap.settle(0f, -100f, 4000f, 200f, dx, dy, w).dismiss)
        assertTrue(FloatingSnap.settle(-dx, -100f, -4000f, 0f, dx, dy, w).dismiss)
        assertTrue(FloatingSnap.settle(w * 0.5f, -100f, 0f, 0f, dx, dy, w).dismiss)
        assertTrue(FloatingSnap.settle(-dx - w * 0.5f, -100f, 0f, 0f, dx, dy, w).dismiss)
        // A fast throw toward the screen's middle, or a mostly vertical one, never closes.
        assertFalse(FloatingSnap.settle(0f, -100f, -4000f, 0f, dx, dy, w).dismiss)
        assertFalse(FloatingSnap.settle(0f, -100f, 3000f, 6000f, dx, dy, w).dismiss)
        // A small pull past the side springs back.
        assertFalse(FloatingSnap.settle(w * 0.2f, -100f, 0f, 0f, dx, dy, w).dismiss)
        assertEquals(w * FloatingSnap.OVERSHOOT_SHARE, FloatingSnap.clampX(9999f, dx, w))
        assertEquals(0f, FloatingSnap.clampY(50f, dy))
    }
}
