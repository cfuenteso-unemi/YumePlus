/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 */
package dev.asfakul.yumeiro.fork

import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.sources.manga.MangaItem
import dev.asfakul.yumeiro.sources.novel.NovelItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExploreLatestFeedCacheTest {
    @Test
    fun roundTripsEachMediaAndKeepsSourceKind() {
        val anime = ExploreFeedSource("VIDEO", "a", "Anime")
        val videoItems = listOf(OnlineItem("Episode", "content://episode", "Anime", null, type = "Anime"))
        assertEquals(ExploreLatestItems.Video(videoItems), ExploreLatestFeedCache.decode(anime, ExploreLatestFeedCache.encode(anime, ExploreLatestItems.Video(videoItems))))

        val streaming = ExploreFeedSource("STREAMING", "s", "Streaming")
        val streamItems = listOf(OnlineItem("Movie", "https://example.test/movie", "Streaming", "https://example.test/poster"))
        assertEquals(ExploreLatestItems.Video(streamItems), ExploreLatestFeedCache.decode(streaming, ExploreLatestFeedCache.encode(streaming, ExploreLatestItems.Video(streamItems))))

        val manga = ExploreFeedSource("MANGA", "m", "Manga")
        val mangaItems = listOf(MangaItem("m", "chapter", "Title", "cover"))
        assertEquals(ExploreLatestItems.Manga(mangaItems), ExploreLatestFeedCache.decode(manga, ExploreLatestFeedCache.encode(manga, ExploreLatestItems.Manga(mangaItems))))

        val novel = ExploreFeedSource("NOVELS", "n", "Novel")
        val novelItems = listOf(NovelItem("n", "Title", "path", "cover"))
        assertEquals(ExploreLatestItems.Novel(novelItems), ExploreLatestFeedCache.decode(novel, ExploreLatestFeedCache.encode(novel, ExploreLatestItems.Novel(novelItems))))
        assertNull(ExploreLatestFeedCache.decode(ExploreFeedSource("MANGA", "s", "wrong type"), ExploreLatestFeedCache.encode(streaming, ExploreLatestItems.Video(streamItems))))
    }
}
