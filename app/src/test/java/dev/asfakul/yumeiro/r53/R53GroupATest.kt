/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r53

import dev.asfakul.yumeiro.online.OnlineEpisode
import dev.asfakul.yumeiro.online.OnlineHistory
import dev.asfakul.yumeiro.online.download.OnlineDownloads
import dev.asfakul.yumeiro.player.AutoNextGate
import dev.asfakul.yumeiro.player.SeekBarSync
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** r53 Group A pure rules (items 5, 12, 11, 6). The device half is R53GroupADeviceTest. */
class R53GroupATest {
    @Test fun autoNextCountsOnlyOncePerOpen() {
        assertTrue(AutoNextGate.mayCount(ended = true, hasNext = true, cancelled = false, autoNextOn = true, advanced = false))
        // items 5 + 12: after Play now / the countdown moved on, a new next-episode placeholder must not count again.
        assertFalse(AutoNextGate.mayCount(ended = true, hasNext = true, cancelled = false, autoNextOn = true, advanced = true))
        assertFalse(AutoNextGate.mayCount(ended = true, hasNext = true, cancelled = true, autoNextOn = true, advanced = false))
        assertFalse(AutoNextGate.mayCount(ended = false, hasNext = true, cancelled = false, autoNextOn = true, advanced = false))
        assertTrue(AutoNextGate.tryAdvance(advanced = false))
        assertFalse("a second route (Play now after the countdown) can't move again", AutoNextGate.tryAdvance(advanced = true))
    }

    @Test fun controlsNeverHideUnderADragAndALostDragIsReleased() {
        assertTrue(SeekBarSync.mayAutoHide(controlsVisible = true, playing = true, dialogOpen = false, locked = false, userSeeking = false))
        assertFalse("item 11: no auto-hide while dragging", SeekBarSync.mayAutoHide(true, true, false, false, userSeeking = true))
        assertTrue("bar gone mid-drag → drag over", SeekBarSync.dragLost(userSeeking = true, controlsVisible = false, locked = false))
        assertTrue(SeekBarSync.dragLost(userSeeking = true, controlsVisible = true, locked = true))
        assertFalse(SeekBarSync.dragLost(userSeeking = true, controlsVisible = true, locked = false))
        assertFalse(SeekBarSync.dragLost(userSeeking = false, controlsVisible = false, locked = false))
    }

    private fun ep(n: Int?, s: Int? = 1, data: String = "https://x.example/ep/$n?token=1") = OnlineEpisode(data, "E$n", s, n, null, null, null)

    @Test fun stableKeyIgnoresChangingEpisodeData() {
        val a = OnlineHistory.stableKey("Api", "https://a.example/title/9", ep(3, data = "https://a.example/ep3?token=111"))
        val b = OnlineHistory.stableKey("Api", "https://b.example/title/9", ep(3, data = "https://a.example/ep3?token=222"))
        assertEquals("item 6: same title + season + episode → same key, whatever the token or host", a, b)
        assertNotEquals(a, OnlineHistory.stableKey("Api", "https://a.example/title/9", ep(4)))
        assertNotEquals(a, OnlineHistory.stableKey("Api", "https://a.example/title/9", ep(3, s = 2)))
        assertNotEquals(a, OnlineHistory.stableKey("Other", "https://a.example/title/9", ep(3)))
        assertNull("no number → nothing stable", OnlineHistory.stableKey("Api", "https://a.example/title/9", ep(null)))
        assertEquals("a movie keys on the title", "#m|Api|/title/9", OnlineHistory.stableKey("Api", "https://a.example/title/9", null))
        assertNull(OnlineHistory.stableKey("Api", "", ep(1)))
    }

    private fun saved(data: String, label: String?, version: String? = "Sub", titleUrl: String = "https://a.example/t/1") = OnlineDownloads.Item(
        id = "i$data", title = "T", api = "A", titleUrl = titleUrl, episodeLabel = label, posterUrl = null, posterHeaders = emptyMap(),
        url = "", isHls = false, headers = emptyMap(), fileName = "f.mp4", status = OnlineDownloads.Status.DONE,
        kind = OnlineDownloads.Kind.EPISODE, data = data, version = version,
    )

    @Test fun downloadedEpisodeFoundAfterItsDataChanged() {
        val list = listOf(saved("ep3?token=1", "E3 · Name"), saved("ep4?token=1", "E4 · Next", version = "Dub"))
        val downloads = OnlineDownloads
        assertEquals("exact data still wins", "ep3?token=1", downloads.savedEpisodeOf(list, "A", "https://a.example/t/1", "ep3?token=1")?.data)
        assertEquals("item 28a: new token, same title / version / label", "ep3?token=1",
            downloads.savedEpisodeOf(list, "A", "https://b.example/t/1", "ep3?token=9", OnlineDownloads.EpisodeAlt("Sub", "E3 · Name"))?.data)
        assertNull("other version", downloads.savedEpisodeOf(list, "A", "https://a.example/t/1", "ep3?token=9", OnlineDownloads.EpisodeAlt("Dub", "E3 · Name")))
        assertNull("other episode", downloads.savedEpisodeOf(list, "A", "https://a.example/t/1", "ep5?token=9", OnlineDownloads.EpisodeAlt("Sub", "E5 · Name")))
        assertNull("other title", downloads.savedEpisodeOf(list, "A", "https://a.example/t/2", "ep3?token=9", OnlineDownloads.EpisodeAlt("Sub", "E3 · Name")))
        assertNull("no label, no fallback", downloads.savedEpisodeOf(list, "A", "https://a.example/t/1", "ep3?token=9", OnlineDownloads.EpisodeAlt("Sub", null)))
    }
}
