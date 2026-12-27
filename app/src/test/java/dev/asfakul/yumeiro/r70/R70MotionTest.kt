/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r70

import dev.asfakul.yumeiro.player.mpv.MpvVideoTrack
import dev.asfakul.yumeiro.ui.components.TabItemsMotion
import dev.asfakul.yumeiro.ui.components.TabSwitch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 22-Dec item 7 (title-page tab motion) and the r70 mpv fix (the video decoder opens once, with its surface). */
class R70MotionTest {
    @Test fun rowsOfANewTabPlayOnlyRightAfterTheSwitch() {
        assertTrue(TabItemsMotion.play(switchedAt = 1_000, now = 1_000, reduced = false, lowRam = false))
        assertTrue(TabItemsMotion.play(1_000, 1_000 + TabItemsMotion.WINDOW_MS, false, false))
        assertFalse("rows met later by scrolling just appear", TabItemsMotion.play(1_000, 1_001 + TabItemsMotion.WINDOW_MS, false, false))
        assertFalse("the first page load is not a tab switch", TabItemsMotion.play(Long.MIN_VALUE, 5, false, false))
        assertFalse("reduced motion", TabItemsMotion.play(1_000, 1_010, true, false))
        assertFalse("low-RAM phone", TabItemsMotion.play(1_000, 1_010, false, true))
    }

    @Test fun theDirectionFollowsTheTappedTab() {
        assertEquals(1, TabItemsMotion.direction(0, 2))
        assertEquals(-1, TabItemsMotion.direction(3, 1))
        val s = TabSwitch()
        s.update(0, 100)
        assertEquals("first selection is not a switch", Long.MIN_VALUE, s.at)
        s.update(0, 200)
        assertEquals(Long.MIN_VALUE, s.at)
        s.update(2, 300)
        assertEquals(300L, s.at); assertEquals(1, s.dir)
        s.update(1, 400)
        assertEquals(400L, s.at); assertEquals(-1, s.dir)
        s.update(1, 900)
        assertEquals("the same tab again changes nothing", 400L, s.at)
    }

    @Test fun mpvOpensTheVideoOnlyOnceItsSurfaceExists() {
        assertEquals("auto", MpvVideoTrack.onLoad(hasSurface = true))
        assertEquals("no surface yet: video off until attach turns it on", "no", MpvVideoTrack.onLoad(hasSurface = false))
        // api36 run 51353528229: load (no surface) then attach on the same queue must turn the video back on.
        assertEquals("auto", MpvVideoTrack.onAttach(videoOff = true))
        assertEquals("a track the viewer chose is left alone", null, MpvVideoTrack.onAttach(videoOff = false))
    }
}
