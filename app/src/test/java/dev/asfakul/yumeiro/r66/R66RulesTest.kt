/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r66

import dev.asfakul.yumeiro.player.mpv.MpvOptions
import dev.asfakul.yumeiro.sources.websites.SiteLinks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** r66: the mpv hardware-stall rule (TV run 51310669650) and the ad frames of item 2 (website as an extension). */
class R66RulesTest {
    @Test fun aStuckHardwareDecoderIsNoticedButAStartedOrWaitingVideoIsNot() {
        assertTrue(MpvOptions.hardwareStalled(MpvOptions.Playing(true, true, false, true, false, 0.0, false)))
        assertFalse("started", MpvOptions.hardwareStalled(MpvOptions.Playing(true, true, false, true, true, 0.0, false)))
        assertFalse("clock moved", MpvOptions.hardwareStalled(MpvOptions.Playing(true, true, false, true, false, 2.0, false)))
        assertFalse("paused", MpvOptions.hardwareStalled(MpvOptions.Playing(true, false, false, true, false, 0.0, false)))
        assertFalse("buffering", MpvOptions.hardwareStalled(MpvOptions.Playing(true, true, true, true, false, 0.0, false)))
        assertFalse("no surface", MpvOptions.hardwareStalled(MpvOptions.Playing(true, true, false, false, false, 0.0, false)))
        assertFalse("already software", MpvOptions.hardwareStalled(MpvOptions.Playing(true, true, false, true, false, 0.0, true)))
        assertFalse("not loaded", MpvOptions.hardwareStalled(MpvOptions.Playing(false, true, false, true, false, 0.0, false)))
        assertTrue("paused: looked at again", MpvOptions.watchAgain(MpvOptions.Playing(true, false, false, true, false, 0.0, false)))
        assertFalse("started: not watched", MpvOptions.watchAgain(MpvOptions.Playing(true, true, false, true, true, 0.0, false)))
        assertEquals("mediacodec-copy", MpvOptions.global(false, "/ca")["hwdec"])
    }

    @Test fun adFramesAndVideoAdLinksAreNotPlayers() {
        val html = """
            <iframe src="https://ads.exoclick.com/frame.php?z=1"></iframe>
            <iframe src="https://cdn.other.example/ads/vast/frame.html" title="Sponsored"></iframe>
            <iframe src="https://player.other.example/embed/abc" title="Player"></iframe>
            <a href="https://syndication.realsrv.com/splash.php?idzone=2">Watch now</a>
            <a href="https://host.other.example/watch/abc">Watch now</a>"""
        val links = SiteLinks.of(html, "https://site.example/movie/abc/").map { it.url }
        assertEquals(listOf("https://player.other.example/embed/abc", "https://host.other.example/watch/abc"), links)
    }
}
