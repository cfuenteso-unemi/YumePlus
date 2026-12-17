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
        val manga = ExploreSavedQuery("MANGA", "manga", "Manga", "One Piece")
        val saved = listOf(anime, manga)

        assertEquals(listOf(anime, manga), ExploreSavedFeeds.matching(saved, "ALL", null, null))
        assertEquals(listOf(manga), ExploreSavedFeeds.matching(saved, "MANGA", null, null))
        assertEquals(listOf(anime), ExploreSavedFeeds.matching(saved, "ALL", "VIDEO", "anime"))
    }
}
