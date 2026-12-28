/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r73

import androidx.compose.ui.unit.Density
import dev.asfakul.yumeiro.player.ControlScale
import dev.asfakul.yumeiro.player.PlayerMute
import dev.asfakul.yumeiro.player.VideoPrefs
import dev.asfakul.yumeiro.player.VideoPrefs.Control
import dev.asfakul.yumeiro.ui.screens.video.PlayerActionRowPlan
import dev.asfakul.yumeiro.ui.screens.video.PlayerActionRowPlan.Item
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** r73 item 51 (StreamLah #36): Mute button (hidden until added, stays on across videos) and the controls' size. */
class R73MuteTest {
    @After fun reset() = PlayerMute.resetForTest()

    @Test fun muteStartsHiddenAndAnUpgradeGetsItHiddenOnce() {
        assertEquals("fresh install", setOf(Control.MUTE), VideoPrefs.hiddenFrom(null, muteSeen = false))
        assertEquals("saved before Mute existed", setOf(Control.INFO, Control.MUTE), VideoPrefs.hiddenFrom("INFO", muteSeen = false))
        assertEquals("the person showed it", setOf(Control.INFO), VideoPrefs.hiddenFrom("INFO", muteSeen = true))
        assertEquals("the person hid it again", setOf(Control.MUTE), VideoPrefs.hiddenFrom("MUTE", muteSeen = true))
        assertEquals("a saved order gets Mute at the end", Control.MUTE, VideoPrefs.orderFrom("QUALITY,AUDIO").last())
    }

    @Test fun muteSitsInTheRowOnlyWhenShown() {
        val all = Control.entries.toList()
        val hidden = PlayerActionRowPlan.items(all, VideoPrefs.DEFAULT_HIDDEN, true, true, false, false, false)
        assertFalse(Item.MUTE in hidden)
        val shown = PlayerActionRowPlan.items(all, emptySet(), true, true, false, false, false)
        assertTrue(Item.MUTE in shown)
        assertEquals(PlayerActionRowPlan.Place.ROW, PlayerActionRowPlan.place(Item.MUTE))
        assertEquals("video_mute_btn", PlayerActionRowPlan.tag(Item.MUTE))
    }

    @Test fun mutedHoldsTheVolumeAtZeroAndTheFadeComesBack() {
        assertEquals(1f, PlayerMute.volumeFor(1f, muted = false), 0f)
        assertEquals(0.4f, PlayerMute.volumeFor(0.4f, muted = false), 0f)
        assertEquals(0f, PlayerMute.volumeFor(1f, muted = true), 0f)
        assertEquals(0f, PlayerMute.volumeFor(0.4f, muted = true), 0f)
        PlayerMute.toggle(null)
        assertTrue("on, with no player yet", PlayerMute.on.value)
        assertEquals(0f, PlayerMute.volumeFor(1f), 0f)
        PlayerMute.toggle(null)
        assertFalse(PlayerMute.on.value)
    }

    @Test fun controlSizeScalesTheDensity() {
        assertEquals(listOf(100, 115, 130), ControlScale.CHOICES)
        assertEquals(100, ControlScale.sanitize(90)); assertEquals(130, ControlScale.sanitize(130))
        val base = Density(2f, 1.2f)
        assertTrue("100 % is the screen's own", ControlScale.density(base, 100) === base)
        val big = ControlScale.density(base, 130)
        assertEquals(2.6f, big.density, 0.001f)
        assertEquals("text keeps the person's font size", 1.2f, big.fontScale, 0.001f)
        assertEquals(2.3f, ControlScale.density(base, 115).density, 0.001f)
    }
}
