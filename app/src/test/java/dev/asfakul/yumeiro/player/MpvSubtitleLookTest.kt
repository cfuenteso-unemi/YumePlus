/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.player

import dev.asfakul.yumeiro.player.mpv.MpvOptions
import org.junit.Assert.assertEquals
import org.junit.Test

/** 22-Dec item 18 (owner 2026-12-23): the whole subtitle style reaches libmpv for every subtitle type. */
class MpvSubtitleLookTest {
    @Test fun theDefaultLooksLikeMpvsOwn() {
        val l = MpvOptions.subtitleLook(SubtitleStyle())
        assertEquals("1.00", l["sub-scale"])
        assertEquals("#FFFFFFFF", l["sub-color"])
        assertEquals("3", l["sub-border-size"])
        assertEquals("outline-and-shadow", l["sub-border-style"])
        assertEquals("22", l["sub-margin-y"])
        assertEquals("scale", l["sub-ass-override"])
    }

    @Test fun everyChoiceIsSent() {
        val s = SubtitleStyle(followSystem = false, size = 1.5f, color = SubtitleStyle.TextColor.YELLOW, edge = SubtitleStyle.Edge.BOX,
            bold = true, lift = 0.1f, keepFileStyling = false)
        val l = MpvOptions.subtitleLook(s)
        assertEquals("1.50", l["sub-scale"])
        assertEquals("#FFFFE14D", l["sub-color"])
        assertEquals("yes", l["sub-bold"])
        assertEquals("background-box", l["sub-border-style"])
        assertEquals("#B3000000", l["sub-back-color"])
        assertEquals((22 + 72).toString(), l["sub-margin-y"])
        // ASS / SSA take the whole style too when the file's own styling is not kept.
        assertEquals("force", l["sub-ass-override"])
        assertEquals("2", MpvOptions.subtitleLook(s.copy(edge = SubtitleStyle.Edge.SHADOW))["sub-shadow-offset"])
        assertEquals("0", MpvOptions.subtitleLook(s.copy(edge = SubtitleStyle.Edge.NONE))["sub-border-size"])
    }

    @Test fun badValuesAreClamped() {
        val l = MpvOptions.subtitleLook(SubtitleStyle(size = Float.NaN, lift = 9f))
        assertEquals("1.00", l["sub-scale"])
        assertEquals((22 + (0.30f * 720).toInt()).toString(), l["sub-margin-y"])
    }
}
