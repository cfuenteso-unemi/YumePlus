/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Item 70: freeze reports are limited per frozen place, so one freeze never hides a different one. */
class FreezeGateTest {
    @Test fun samePlaceOncePerMinuteOtherPlacesStillReported() {
        val g = CrashLog.FreezeGate()
        assertTrue(g.allow("render", 0))
        assertFalse("same place within a minute", g.allow("render", 30_000))
        assertTrue("a different place right after", g.allow("test.freeze", 31_000))
        assertTrue("same place after a minute", g.allow("render", 61_000))
    }

    @Test fun atMostThreeInTenMinutes() {
        val g = CrashLog.FreezeGate()
        assertTrue(g.allow("a", 0)); assertTrue(g.allow("b", 1)); assertTrue(g.allow("c", 2))
        assertFalse(g.allow("d", 3))
        assertTrue("the window moved on", g.allow("d", 10 * 60_000L))
    }

    @Test fun keyIsTheFirstAppFrame() {
        val g = CrashLog.FreezeGate()
        val st = arrayOf(
            StackTraceElement("android.os.SystemClock", "sleep", null, 1),
            StackTraceElement("dev.asfakul.yumeiro.ui.Home", "draw", null, 2),
        )
        assertEquals("dev.asfakul.yumeiro.ui.Home.draw", g.keyOf(st))
        assertEquals("android.os.SystemClock.sleep", g.keyOf(arrayOf(st[0])))
        assertEquals("?", g.keyOf(emptyArray()))
    }
}
