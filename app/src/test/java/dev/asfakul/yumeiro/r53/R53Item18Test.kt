/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r53

import dev.asfakul.yumeiro.online.OnlineEpisode
import dev.asfakul.yumeiro.sources.manga.MangaChapter
import dev.asfakul.yumeiro.tracking.TrackPull
import dev.asfakul.yumeiro.tracking.TrackerLists
import org.junit.Assert.assertEquals
import org.junit.Test

/** r53 item 18 (tracker → Yumeiro): tracker progress marks episodes / chapters up to it, only ever adding. */
class R53Item18Test {
    private fun ep(n: Int?, season: Int? = 1, data: String = "e$n") = OnlineEpisode(data, null, season, n, null, null, null)

    @Test fun episodesUpToTrackerProgressAreMarked() {
        val eps = (1..12).map { ep(it) }
        assertEquals((1..5).map { "e$it" }, TrackPull.episodesToMark(eps, 5) { false })
        // Already watched here: not marked again; nothing above progress.
        assertEquals(listOf("e1", "e3", "e4", "e5"), TrackPull.episodesToMark(eps, 5) { it.episode == 2 })
        assertEquals(emptyList<String>(), TrackPull.episodesToMark(eps, 0) { false })
    }

    @Test fun episodesWithoutNumbersCountByPositionAndSeveralSeasonsAreLeftAlone() {
        val noNumbers = listOf(ep(null, null, "a"), ep(null, null, "b"), ep(null, null, "c"))
        assertEquals(listOf("a", "b"), TrackPull.episodesToMark(noNumbers, 2) { false })
        val twoSeasons = listOf(ep(1, 1, "s1e1"), ep(1, 2, "s2e1"))
        assertEquals(emptyList<String>(), TrackPull.episodesToMark(twoSeasons, 1) { false })
    }

    @Test fun chaptersUpToTrackerProgressAreMarked() {
        val ch = listOf(MangaChapter("/c/12", "Chapter 12"), MangaChapter("/c/11", "Ch. 11"), MangaChapter("/c/10", "x", number = 10f),
            MangaChapter("/c/extra", "Special"), MangaChapter("/c/1", "Chapter 1"))
        assertEquals(listOf("/c/11", "/c/10"), TrackPull.chaptersToMark(ch, 11, setOf("/c/1")))
        assertEquals(listOf("p2"), TrackPull.numberedToMark(listOf(Triple("p1", "Chapter 1", 1.0), Triple("p2", "Chapter 2", 2.0), Triple("p3", "Chapter 3", null)), 2, setOf("p1")))
    }

    @Test fun highestProgressWins() {
        fun e(p: Int) = TrackerLists.Entry(TrackerLists.Service.ANILIST, "1", "T", null, TrackerLists.Status.CURRENT, p, null, TrackerLists.Kind.ANIME)
        assertEquals(9, TrackPull.highest(listOf(e(3), null, e(9))))
        assertEquals(0, TrackPull.highest(listOf(null)))
        assertEquals(0, TrackPull.highest(emptyList()))
    }
}
