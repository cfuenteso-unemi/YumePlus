/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 */
package dev.asfakul.yumeiro.fork

import org.junit.Assert.assertEquals
import org.junit.Test

class ExploreSavedFeedsTest {
    @Test
    fun mergeDeduplicatesBySourceAndNormalizedQuery() {
        val first = ExploreSavedQuery("VIDEO", "anime", "Anime", "One Piece")
        val duplicate = ExploreSavedQuery("VIDEO", "anime", "Anime Source", " one piece ")
        val otherSource = ExploreSavedQuery("VIDEO", "other", "Other", "One Piece")

        assertEquals(listOf(otherSource, first), ExploreSavedFeeds.merge(emptyList(), listOf(first, duplicate, otherSource)))
    }

    @Test
    fun matchingFiltersMediaAndSelectedSource() {
        val anime = ExploreSavedQuery("VIDEO", "anime", "Anime", "One Piece")
        val streaming = ExploreSavedQuery("STREAMING", "stream", "Streaming", "One Piece")
        val manga = ExploreSavedQuery("MANGA", "manga", "Manga", "One Piece")
        val saved = listOf(anime, streaming, manga)

        assertEquals(listOf(anime, streaming, manga), ExploreSavedFeeds.matching(saved, "ALL", null, null))
        assertEquals(listOf(manga), ExploreSavedFeeds.matching(saved, "MANGA", null, null))
        assertEquals(listOf(streaming), ExploreSavedFeeds.matching(saved, "STREAMING", null, null))
        assertEquals(listOf(anime), ExploreSavedFeeds.matching(saved, "ALL", "VIDEO", "anime"))
    }

    @Test
    fun followedSourcesMergeByMediaAndIdAndFilterByCategory() {
        val anime = ExploreFeedSource("VIDEO", "anime", "Anime")
        val duplicate = ExploreFeedSource("VIDEO", "anime", "Anime renamed")
        val streaming = ExploreFeedSource("STREAMING", "anime", "Streaming")
        val manga = ExploreFeedSource("MANGA", "manga", "Manga")

        assertEquals(
            listOf(manga, streaming, anime),
            ExploreSavedFeeds.mergeSources(emptyList(), listOf(anime, duplicate, streaming, manga)),
        )
        assertEquals(
            listOf(streaming),
            ExploreSavedFeeds.matchingSources(listOf(anime, streaming, manga), "STREAMING", null, null),
        )
        assertEquals(
            listOf(anime),
            ExploreSavedFeeds.matchingSources(listOf(anime, streaming, manga), "ALL", "VIDEO", "anime"),
        )
    }
}
