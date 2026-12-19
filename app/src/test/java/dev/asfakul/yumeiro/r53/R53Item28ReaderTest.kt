/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r53

import dev.asfakul.yumeiro.sources.manga.MangaChapter
import dev.asfakul.yumeiro.sources.manga.MangaChapterNav
import dev.asfakul.yumeiro.sources.manga.MangaPageLoad
import dev.asfakul.yumeiro.sources.manga.MangaPagePlan
import dev.asfakul.yumeiro.sources.manga.MangaReaderPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** r53 item 28 (reader): load the whole chapter, original quality, preload next chapters — the pure parts. */
class R53Item28ReaderTest {
    private val newestFirst = (10 downTo 1).map { MangaChapter("/c/$it", "Chapter $it", it.toFloat()) }

    @Test fun theChaptersAfterThisOneInReadingOrder() {
        assertEquals((4..8).map { "/c/$it" }, MangaChapterNav.after(newestFirst, "/c/3", 5).map { it.url })
        assertEquals(listOf("/c/9", "/c/10"), MangaChapterNav.after(newestFirst, "/c/8", 10).map { it.url })
        assertTrue(MangaChapterNav.after(newestFirst, "/c/10", 5).isEmpty())
        assertTrue(MangaChapterNav.after(newestFirst, "/missing", 5).isEmpty())
        assertTrue(MangaChapterNav.after(newestFirst, "/c/3", 0).isEmpty())
        // Unchanged: the neighbours still come from the same order.
        assertEquals("/c/2" to "/c/4", MangaChapterNav.neighbours(newestFirst, "/c/3").let { it.first?.url to it.second?.url })
    }

    @Test fun preloadIsOffOrFiveToTen() {
        assertEquals(listOf(0, 5, 6, 7, 8, 9, 10), MangaReaderPrefs.PRELOAD_CHOICES)
        assertEquals(7, MangaReaderPrefs.preloadCount(7))
        assertEquals(0, MangaReaderPrefs.preloadCount(3))
        assertEquals(0, MangaReaderPrefs.preloadCount(40))
    }

    @Test fun loadAllDownloadsEveryPageAhead() {
        assertEquals(listOf(1, 2, 3, 4), MangaPageLoad.ahead(0, 30))
        assertEquals((1..29).toList(), MangaPageLoad.ahead(0, 30, 30))
    }

    @Test fun originalQualityKeepsTheFullWidthButNotPastTheBudget() {
        val normal = MangaPagePlan.plan(3200, 4800, MangaPagePlan.PAGE_BUDGET)
        val original = MangaPagePlan.plan(3200, 4800, MangaPagePlan.PAGE_BUDGET, Int.MAX_VALUE)
        assertEquals(2, normal.sample); assertEquals(1600, normal.outWidth)
        assertEquals(1, original.sample); assertEquals(3200, original.outWidth)
        // A huge page is still sampled to stay under the draw limit.
        val huge = MangaPagePlan.plan(8000, 30000, MangaPagePlan.PAGE_BUDGET, Int.MAX_VALUE)
        assertTrue(huge.bytes <= MangaPagePlan.PAGE_BUDGET)
    }
}
