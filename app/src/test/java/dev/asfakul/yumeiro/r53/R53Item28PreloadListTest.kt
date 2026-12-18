/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r53

import dev.asfakul.yumeiro.sources.manga.MangaChapterPreload
import dev.asfakul.yumeiro.sources.manga.MangaDetails
import dev.asfakul.yumeiro.sources.manga.MangaImage
import dev.asfakul.yumeiro.sources.manga.MangaListPage
import dev.asfakul.yumeiro.sources.manga.MangaPageRef
import dev.asfakul.yumeiro.sources.manga.MangaProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * r53 item 28: the reader takes a preloaded page list from memory only while it is fresh; a chapter opened without
 * preloading always asks the source (a source's page links can expire), and a kept list is the fallback when the
 * source fails.
 */
@RunWith(RobolectricTestRunner::class)
class R53Item28PreloadListTest {
    private var fail = false
    private var asked = 0

    private val provider = object : MangaProvider {
        override val id = "yu_r53_lists_" + System.nanoTime()
        override val name = "lists"
        override val lang = "en"
        override val ecosystem = "test"
        override val nsfw = false
        override val supportsLatest = false
        override val baseUrl: String? = null
        override suspend fun popular(page: Int) = MangaListPage(emptyList(), false)
        override suspend fun latest(page: Int) = MangaListPage(emptyList(), false)
        override suspend fun search(query: String, page: Int) = MangaListPage(emptyList(), false)
        override suspend fun details(url: String) = MangaDetails(id, url, "t", null)
        override suspend fun chapters(url: String) = emptyList<dev.asfakul.yumeiro.sources.manga.MangaChapter>()
        override suspend fun pages(chapterUrl: String): List<MangaPageRef> {
            asked++
            if (fail) error("offline")
            return listOf(MangaPageRef(0, "$chapterUrl/p0", "$chapterUrl/new$asked"))
        }
        override suspend fun image(page: MangaPageRef) = MangaImage(ByteArray(0), null)
    }
    private val kept = listOf(MangaPageRef(0, "/c/1/p0", "/c/1/kept"))

    @Test fun aChapterThatWasNotPreloadedAlwaysAsksTheSource() = runBlocking {
        MangaChapterPreload.pages(provider, "/c/9")
        MangaChapterPreload.pages(provider, "/c/9")
        assertEquals(2, asked)
        assertFalse(MangaChapterPreload.hasList(provider.id, "/c/9"))
    }

    @Test fun aFreshPreloadedListOpensWithoutTheSource() = runBlocking {
        MangaChapterPreload.keep(provider.id, "/c/1", kept, now = 1_000L)
        assertEquals(kept, MangaChapterPreload.pages(provider, "/c/1", now = 1_000L + MangaChapterPreload.FRESH_MS - 1))
        assertEquals(0, asked)
    }

    @Test fun anOldListIsAskedAgainAndIsTheFallbackWhenTheSourceFails() = runBlocking {
        MangaChapterPreload.keep(provider.id, "/c/1", kept, now = 1_000L)
        val later = 1_000L + MangaChapterPreload.FRESH_MS
        assertEquals("/c/1/new1", MangaChapterPreload.pages(provider, "/c/1", now = later).single().imageUrl)
        fail = true
        assertEquals(kept, MangaChapterPreload.pages(provider, "/c/1", now = later))
        assertEquals(2, asked)
    }
}
