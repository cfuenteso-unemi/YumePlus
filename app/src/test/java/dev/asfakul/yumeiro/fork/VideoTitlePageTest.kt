/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * forkbycarl: anime / novel title pages built from the manga page's pieces.
 */
package dev.asfakul.yumeiro.fork

import dev.asfakul.yumeiro.online.OnlineBookmarks
import dev.asfakul.yumeiro.online.OnlineNextAiring
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VideoTitlePageTest {
    private val now = 1_800_000_000_000L
    private fun airing(inMs: Long) = OnlineNextAiring(5, 1, (now + inMs) / 1000)

    @Test
    fun nextEpisodeShortMatchesTheMangaWording() {
        assertEquals("Sin datos", nextEpisodeShort(null, now))
        assertEquals("Hoy", nextEpisodeShort(airing(0), now))
        assertEquals("1 día", nextEpisodeShort(airing(20 * 3_600_000L), now))
        assertEquals("3 días", nextEpisodeShort(airing(2 * 86_400_000L + 3_600_000L), now))
        assertEquals("Sin datos", nextEpisodeShort(airing(-7 * 3_600_000L), now))
    }

    @Test
    fun everyListStatusHasASpanishLabel() {
        assertEquals("Viendo", listStatusLabel(OnlineBookmarks.Status.WATCHING))
        assertEquals("Ver después", listStatusLabel(OnlineBookmarks.Status.PLAN))
        OnlineBookmarks.Status.entries.forEach { assert(listStatusLabel(it).isNotBlank()) }
    }

    @Test
    fun novelWebUrlJoinsRelativePathsAndKeepsAbsoluteOnes() {
        assertEquals("https://site.com/novel/abc", novelWebUrl("https://site.com/", "/novel/abc"))
        assertEquals("https://site.com/novel/abc", novelWebUrl("https://site.com", "novel/abc"))
        assertEquals("https://other.org/x", novelWebUrl("https://site.com", "https://other.org/x"))
        assertNull(novelWebUrl(null, "novel/abc"))
        assertNull(novelWebUrl("site.com", "novel/abc"))
    }

    @Test
    fun aniyomiRelativeAnimeUrlsOpenOnTheSourceWebsite() {
        assertEquals("https://anime.example/watch/1", videoWebUrl("/watch/1", "https://anime.example/"))
        assertEquals("https://anime.example/watch/1", videoWebUrl("watch/1", "https://anime.example/"))
        assertEquals("https://other.example/title", videoWebUrl("https://other.example/title", "https://anime.example/"))
        assertNull(videoWebUrl("relative/title", null))
    }
}
