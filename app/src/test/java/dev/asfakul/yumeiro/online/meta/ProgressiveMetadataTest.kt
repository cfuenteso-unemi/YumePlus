package dev.asfakul.yumeiro.online.meta

import dev.asfakul.yumeiro.library.LibraryCategories
import dev.asfakul.yumeiro.online.OnlineEpisode
import dev.asfakul.yumeiro.sources.manga.MangaChapter
import dev.asfakul.yumeiro.sources.manga.MangaChapterNav
import dev.asfakul.yumeiro.ui.screens.library.categoryKey
import dev.asfakul.yumeiro.ui.screens.library.restoreCategory
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.*
import org.junit.Test

class ProgressiveMetadataTest {
    @Test fun partialUpdatesPreserveProvidersAndIdentity() {
        val old = TitleFacts.Facts(released = "2024", certification = "PG", runtimeMin = 24,
            logoUrl = "logo", aliases = listOf("A"), rating = 7.2)
        val providers = listOf("TMDB", "AniList", "MyAnimeList", "Kitsu")
        for (order in listOf(providers, providers.reversed())) {
            var state = old
            order.forEachIndexed { i, provider ->
                state = TitleFacts.mergeResponse(state, TitleFacts.Facts(released = "", runtimeMin = 0,
                    certification = "unknown", logoUrl = " ", aliases = listOf("B"),
                    ratings = listOf(TitleFacts.Rating(provider, 8.0))))
                assertEquals(i + 1, state.ratings.size)
                assertEquals(state, TitleFacts.mergeResponse(state, TitleFacts.Facts()))
            }
            assertEquals(providers, state.ratings.map { it.source })
            assertEquals(setOf("A", "B"), state.aliases.toSet())
            assertEquals("2024", state.released)
            assertEquals("PG", state.certification)
            assertEquals(24, state.runtimeMin)
            assertEquals("logo", state.logoUrl)
            assertEquals(old.rating, state.rating)
        }
    }

    @Test fun timeoutAfterManualBypassKeepsSuccessfulSnapshot() = runBlocking {
        val key = "extension|url"
        val previous = TitleFacts.Facts(rating = 8.1, tmdbId = 15)
        TitleFacts.rememberMiss(key)
        TitleFacts.beginManualRefresh(key)
        assertFalse(TitleFacts.recentMiss(key))
        val response = withTimeoutOrNull<TitleFacts.Facts>(20) { awaitCancellation() }
        assertSame(previous, TitleFacts.mergeResponse(previous, response))
        assertFalse(TitleFacts.recentMiss(key))
    }

    @Test fun visibleLogTracksLatestProviderState() {
        val rows = listOf(MetadataEvent("TMDB", "…", 0), MetadataEvent("TMDB", "OK", 37, "hit válido"))
        assertEquals("TMDB ✓", metadataSummary(rows, true))
        assertEquals("", metadataSummary(rows, false))
        assertTrue(rows.last().toString().contains("37 ms hit válido"))
        assertEquals("Metadatos parciales · 1/2 fuentes",
            metadataSummary(rows + MetadataEvent("Kitsu", "TIMEOUT", 1000), false))
    }

    @Test fun episodeMirrorRoundTripAndCorruptFallback() {
        val row = EpisodeMetadataEnricher.Row(2, 5,
            EpisodeMetadataEnricher.Fields("Episodio 5", "Sinopsis", "still", 50L), "TMDB", 90L)
        val cached = EpisodeMetadataEnricher.decode(EpisodeMetadataEnricher.encode(listOf(row))).single()
        assertEquals(row, cached)
        val original = OnlineEpisode("stream", "El regreso", 2, 5, null, null, 24, null)
        val merged = EpisodeMetadataEnricher.merge(original, cached.fields, emptySet())
        assertEquals("El regreso", merged.name)
        assertEquals("Sinopsis", merged.description)
        assertEquals("still", merged.posterUrl)
        assertTrue(EpisodeMetadataEnricher.decode("[").isEmpty())
    }

    @Test fun intervalsExpireAtBoundaryAndManualAlwaysBypasses() {
        for (days in listOf(3, 7, 14, 30)) {
            val limit = days * 86400000L
            assertTrue(MetadataPolicy.fresh(limit - 1, days, false))
            assertFalse(MetadataPolicy.fresh(limit, days, false))
            assertFalse(MetadataPolicy.fresh(1, days, true))
        }
        assertTrue(MetadataPolicy.fresh(null, 0, false))
        assertFalse(MetadataPolicy.fresh(null, 0, true))
    }

    @Test fun selectionIsScopedAndInvalidNamesFallBack() {
        val data = LibraryCategories.Data(categories = listOf(LibraryCategories.Category("id", "A")))
        val saved = mapOf(categoryKey("p", "manga") to "id")
        assertNull(saved[categoryKey("p", "video")])
        assertNull(saved[categoryKey("q", "manga")])
        assertEquals("id", restoreCategory(data, saved[categoryKey("p", "manga")], "A"))
        assertNull(restoreCategory(data, "id", "old"))
        assertNull(restoreCategory(data, "deleted", "A"))
    }

    @Test fun neighboursRespectBothEndsInDescendingCatalogues() {
        val chapters = (3 downTo 1).map { MangaChapter("u$it", "Capítulo $it", it.toFloat()) }
        assertEquals(null to chapters[1], MangaChapterNav.neighbours(chapters, "u1"))
        assertEquals(chapters[2] to chapters[0], MangaChapterNav.neighbours(chapters, "u2"))
        assertEquals(chapters[1] to null, MangaChapterNav.neighbours(chapters, "u3"))
    }
}
