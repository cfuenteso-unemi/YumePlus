/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r53

import dev.asfakul.yumeiro.backup.ForeignImport
import dev.asfakul.yumeiro.backup.TachiExport
import dev.asfakul.yumeiro.online.OnlineBookmarks
import dev.asfakul.yumeiro.sources.manga.MangaLibrary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** r53 item 3 (.tachibk export): what Yumeiro writes reads back as the same library in the Mihon/Aniyomi format. */
class R53Item3TachiTest {
    @Test fun onlyMihonProvidersHaveASource() {
        assertEquals(123456789012L, TachiExport.mihonSource("mihon:123456789012"))
        assertEquals(-42L, TachiExport.mihonSource("mihon:-42"))
        assertNull(TachiExport.mihonSource("mangadex"))
        assertNull(TachiExport.mihonSource("mihon:abc"))
    }

    @Test fun exportReadsBackLossless() {
        val manga = listOf(
            MangaLibrary.Entry("mihon:777", "/manga/one", "One", cover = "https://c/1.jpg", saved = true,
                lastChapterUrl = "/ch/3", lastChapterName = "Chapter 3", lastPage = 12,
                readChapters = listOf("/ch/1", "/ch/2"), updatedAt = 1_700_000_000_000),
            MangaLibrary.Entry("mihon:-9", "/manga/two", "Two", saved = false, readChapters = listOf("/c/a")),
            MangaLibrary.Entry("mangadex", "/x", "Not Mihon", saved = true),
        )
        val bookmark = OnlineBookmarks.Bookmark("AnimeSrc", "/anime/a", "Anime A", "https://p/a.jpg", emptyMap(), "Anime", OnlineBookmarks.Status.PLAN, 1_600_000_000_000)
        val anime = listOf(TachiExport.Anime(555L, "AnimeSrc", bookmark))
        val p = ForeignImport.tachi(TachiExport.build(manga, mapOf(777L to "Source 777", -9L to "Neg"), anime))

        assertEquals(ForeignImport.Format.TACHI, p.format)
        assertEquals(mapOf(777L to "Source 777", -9L to "Neg"), p.mangaSources)
        assertEquals(2, p.manga.size)
        val one = p.manga.first { it.url == "/manga/one" }
        assertEquals(777L, one.source); assertEquals("One", one.title); assertEquals("https://c/1.jpg", one.cover)
        assertTrue(one.saved)
        assertEquals(listOf("/ch/1", "/ch/2"), one.read)
        assertEquals("/ch/3", one.lastUrl); assertEquals("Chapter 3", one.lastName); assertEquals(12, one.lastPage)
        val two = p.manga.first { it.url == "/manga/two" }
        assertEquals(-9L, two.source); assertEquals(false, two.saved); assertEquals(listOf("/c/a"), two.read)

        assertEquals(1, p.video.size)
        val a = p.video.single()
        assertEquals("AnimeSrc", a.api); assertEquals("/anime/a", a.url); assertEquals("Anime A", a.title)
        assertEquals("https://p/a.jpg", a.poster); assertEquals(555L, a.sourceId)
    }
}
