/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r65

import dev.asfakul.yumeiro.online.OnlineDetail
import dev.asfakul.yumeiro.online.OnlineEpisode
import dev.asfakul.yumeiro.online.OnlineKind
import dev.asfakul.yumeiro.online.OnlineSession
import dev.asfakul.yumeiro.player.PauseInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 22-Dec item 9: when the "You're watching" card may show, and what it says. */
class PauseInfoTest {
    private fun waits(
        playing: Boolean = false, firstFrame: Boolean = true, ended: Boolean = false, buffering: Boolean = false,
        dialog: Boolean = false, locked: Boolean = false, seeking: Boolean = false, small: Boolean = false, error: Boolean = false,
    ) = PauseInfo.mayWait(playing, firstFrame, ended, buffering, dialog, locked, seeking, small, error)

    @Test fun onlyAPausedPlayingVideoInTheFullPlayerGetsTheCard() {
        assertTrue(waits())
        assertFalse("playing", waits(playing = true))
        assertFalse("before the first frame", waits(firstFrame = false))
        assertFalse("ended (the next-episode countdown shows)", waits(ended = true))
        assertFalse("buffering", waits(buffering = true))
        assertFalse("a dialog is open", waits(dialog = true))
        assertFalse("screen locked", waits(locked = true))
        assertFalse("dragging the seek bar", waits(seeking = true))
        assertFalse("mini player / picture in picture / docked", waits(small = true))
        assertFalse("error card", waits(error = true))
    }

    private fun detail(plot: String?) = OnlineDetail(
        api = "x", url = "u", name = "Frieren", kind = OnlineKind.ANIME, type = "TV", posterUrl = null, backgroundUrl = null,
        posterHeaders = emptyMap(), plot = plot, year = 2023, tags = emptyList(), durationMin = null, score = null, contentRating = null,
        playData = null, episodes = emptyMap(), seasonNames = emptyMap(), recommendations = emptyList(),
    )

    private fun ep(n: Int, name: String?, description: String?) = OnlineEpisode(
        data = "e$n", name = name, season = 1, episode = n, posterUrl = null, description = description, runtimeMin = 24,
    )

    @Test fun anEpisodeShowsItsNumberNameAndOwnSynopsis() {
        val st = OnlineSession.State(api = "x", detail = detail("Series plot"), version = "", episodes = listOf(ep(1, "Start", null), ep(4, "The <b>Mage's</b> Dream", "Fern &amp; Stark train.")), index = 1)
        val c = PauseInfo.card("file name.mp4", st)
        assertEquals("Frieren", c.title)
        assertEquals("S1 E4 · The Mage's Dream", c.episode)
        assertEquals("Fern & Stark train.", c.synopsis)
    }

    @Test fun withoutAnEpisodeSynopsisTheTitlePlotIsUsedAndPlaceholderNamesAreDropped() {
        val st = OnlineSession.State(api = "x", detail = detail("<p>An elf mage outlives her party.</p>"), version = "", episodes = listOf(ep(2, "Episode 2", null)), index = 0)
        val c = PauseInfo.card("x", st)
        assertEquals("S1 E2", c.episode)
        assertEquals("An elf mage outlives her party.", c.synopsis)
    }

    @Test fun aLocalVideoShowsItsTitleOnly() {
        val c = PauseInfo.card("Holiday 2026", null)
        assertEquals("Holiday 2026", c.title)
        assertNull(c.episode); assertNull(c.synopsis)
    }
}
