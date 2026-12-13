/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later.
 */
package dev.asfakul.yumeiro.reader

import dev.asfakul.yumeiro.sources.manga.MangaChapterPageCache
import dev.asfakul.yumeiro.sources.manga.MangaPageRef
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Test

class MangaChapterPageCacheTest {
    @Test
    fun coalescesConcurrentRequestsForTheSameChapter() = runBlocking {
        val cache = MangaChapterPageCache()
        val pages = listOf(MangaPageRef(0, "page", "image"))
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<List<MangaPageRef>>()
        var loads = 0

        val first = async {
            cache.get("mihon:1", "chapter") {
                loads++
                started.complete(Unit)
                finish.await()
            }
        }
        started.await()
        val second = async {
            cache.get("mihon:1", "chapter") {
                loads++
                emptyList()
            }
        }
        yield()
        finish.complete(pages)

        assertEquals(pages, first.await())
        assertEquals(pages, second.await())
        assertEquals(1, loads)
    }

    @Test
    fun evictsLeastRecentlyUsedPageLists() = runBlocking {
        val cache = MangaChapterPageCache(maxEntries = 2)
        var loads = 0
        suspend fun load(chapter: String) = cache.get("mihon:1", chapter) {
            loads++
            listOf(MangaPageRef(0, chapter, null))
        }

        load("one")
        load("two")
        load("one")
        load("three")
        load("two")

        assertEquals(4, loads)
    }
}
