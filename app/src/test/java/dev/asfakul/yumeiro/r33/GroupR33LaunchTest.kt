/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r33

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import dev.asfakul.yumeiro.ui.screens.online.DetailLaunch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** r33 item 31: Stream Details opens out of the tapped Yumix card. */
class GroupR33LaunchTest {
    private val main = File("src/main/java/dev/asfakul/yumeiro")

    @Test fun a_theTouchBecomesTheOrigin() {
        val o = DetailLaunch.originOf(Offset(270f, 1800f), IntSize(1080, 2400))
        assertEquals(0.25f, o.pivotFractionX, 0.001f); assertEquals(0.75f, o.pivotFractionY, 0.001f)
        DetailLaunch.noteDown(Offset(540f, 600f), IntSize(1080, 2400), 10_000)
        DetailLaunch.arm(10_400)
        assertEquals(0.5f, DetailLaunch.origin!!.pivotFractionX, 0.001f)
        DetailLaunch.arm(10_500) // the touch is used once
        assertNull(DetailLaunch.origin)
        DetailLaunch.noteDown(Offset(10f, 10f), IntSize(100, 100), 0)
        DetailLaunch.arm(DetailLaunch.FRESH_MS + 1) // stale touch: normal push
        assertNull(DetailLaunch.origin)
    }

    @Test fun b_heroLandsInThreeBeats() {
        assertEquals(1f, DetailLaunch.introProgress(5_000, opened = 0L))
        assertEquals(0f, DetailLaunch.introProgress(1_000, opened = 1_000L))
        assertEquals(1f, DetailLaunch.introProgress(1_000 + DetailLaunch.INTRO_MS, opened = 1_000L))
        assertTrue(DetailLaunch.beat(0.3f, 0) > DetailLaunch.beat(0.3f, 1) && DetailLaunch.beat(0.3f, 1) > DetailLaunch.beat(0.3f, 2))
        for (i in 0..2) assertEquals(1f, DetailLaunch.beat(1f, i))
    }

    @Test fun c_wiredFromYumixOnly() {
        val app = File(main, "ui/screens/MTPlayerApp.kt").readText()
        assertTrue(app.contains("DetailLaunch.open(reducedMotionOn, from)") && app.contains("DetailLaunch.close(reducedMotionOn, to)"))
        assertTrue(app.contains("from == Screen.Home.route && to == Screen.OnlineTitle.route"))
        assertTrue(File(main, "ui/screens/online/OnlineHomeScreen.kt").readText().contains(".recordLaunchPoint()"))
        assertTrue(app.contains("launchFrom(initialState.destination.route, targetState.destination.route)"))
    }
}
