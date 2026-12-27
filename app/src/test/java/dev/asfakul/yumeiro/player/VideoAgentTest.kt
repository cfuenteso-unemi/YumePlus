/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.player

import dev.asfakul.yumeiro.diagnostics.DiagLog
import dev.asfakul.yumeiro.online.AccessLadder
import dev.asfakul.yumeiro.online.OnlineLink
import dev.asfakul.yumeiro.online.OnlinePlayback
import dev.asfakul.yumeiro.player.VideoAgent.Mode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 22-Dec item 20: the video user agent setting and the refusal steps in the diagnostics log. */
class VideoAgentTest {
    private val fallback = "Fallback/1"

    @Test fun automaticKeepsTheExtensionsAgent() {
        assertEquals("Ext/2", VideoAgent.agentFor(Mode.AUTO, "", "Ext/2", fallback))
        assertEquals(fallback, VideoAgent.agentFor(Mode.AUTO, "", null, fallback))
        assertEquals(fallback, VideoAgent.agentFor(Mode.AUTO, "", " ", fallback))
    }

    @Test fun aChoiceReplacesItForEveryVideo() {
        assertEquals(AccessLadder.VLC_UA, VideoAgent.agentFor(Mode.VLC, "", "Ext/2", fallback))
        assertEquals(AccessLadder.PLAYER_UA, VideoAgent.agentFor(Mode.PLAYER, "", null, fallback))
        assertEquals(AccessLadder.BROWSER_UA, VideoAgent.agentFor(Mode.BROWSER, "", "Ext/2", fallback))
        assertEquals("Mine/3 x", VideoAgent.agentFor(Mode.CUSTOM, " Mine/3\r\nx ", "Ext/2", fallback))
        assertEquals("an empty custom agent changes nothing", "Ext/2", VideoAgent.agentFor(Mode.CUSTOM, "  ", "Ext/2", fallback))
        assertEquals(VideoAgent.MAX, VideoAgent.clean("a".repeat(900)).length)
    }

    @Test fun onlinePlaybackUsesIt() {
        val link = OnlineLink(name = "n", source = "s", url = "https://cdn.example/v.m3u8", referer = "https://site.example/",
            quality = 720, isHls = true, isDash = false, headers = mapOf("User-Agent" to "Ext/2"))
        assertEquals("Ext/2", OnlinePlayback.request("t", link, emptyList()).userAgent)
    }

    @Test fun eachRefusalStepIsLoggedWithTheHostOnly() {
        val url = "https://cdn-diag.example/hls/секрет/master.m3u8?token=abc123"
        AccessLadder.reset(url)
        val r = OnlinePlayback.request("t", OnlineLink(name = "n", source = "s", url = url, referer = "https://site.example/",
            quality = 720, isHls = true, isDash = false, headers = mapOf("Cookie" to "sess=zzz")), emptyList())
        var steps = 0
        while (AccessLadder.next(r) != null) steps++
        val lines = DiagLog.events().filter { it.cat == DiagLog.Cat.NETWORK && it.msg.startsWith("cdn-diag.example") }.map { it.msg }
        assertTrue("steps tried: $steps, log: $lines", steps > 0 && lines.size == steps + 1)
        assertTrue(lines.first(), lines.first().contains("trying"))
        assertTrue(lines.last(), lines.last().contains("next source"))
        assertFalse("no path, query or cookie in the log: $lines", lines.any { "token" in it || "abc123" in it || "zzz" in it || "master" in it })
    }
}
