package dev.asfakul.yumeiro.online.meta

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class MetadataPipelineTest {
    @Test fun adultCastIsNotAnAdultCertificate() {
        for (tag in listOf("Elenco Adulto", "Adult Cast", "Reparto adulto", "Protagonista adulto", "Seinen", "Josei", "Maduro")) {
            assertNotEquals(tag, "18+", MangaFacts.local(listOf(tag), "", "").age)
        }
        for (tag in listOf("Hentai", "Erotica", "Rx", "NSFW", "Smut", "18+", "+18", "🔞 manhwa", "Solo adultos")) {
            assertEquals(tag, "18+", MangaFacts.local(listOf("Adult Cast", tag), "", "").age)
        }
    }

    @Test fun officialCertificateWins() {
        mapOf("G" to "ALL", "PG" to "PG", "PG-13" to "12+", "TV-PG" to "PG", "TV-14" to "14+",
            "TV-MA" to "18+", "R - 17+" to "16+", "R+" to "16+", "Rx" to "18+").forEach { (raw, label) ->
            assertEquals(raw, label, DetailFacts.certificate(raw, "PG"))
        }
        assertEquals("PG", DetailFacts.certificate(null, "TV-PG"))
    }

    @Test fun aliasRequiresCompatibleEvidence() {
        val aliases = listOf("Uncle from Another World", "Isekai Ojisan")
        fun match(year: Int, format: String, count: Int) =
            TrackerRatings.matchesAnime(listOf("ISEKAI OJISAN!"), aliases, 2022, year, format, count, 13)
        assertTrue(match(2022, "TV", 13))
        assertFalse(match(2021, "TV", 13))
        assertFalse(match(2022, "MOVIE", 13))
        assertFalse(match(2022, "TV", 15))
    }

    @Test fun missingFieldsUseOrderedFallbackWithoutReplacingScores() = runBlocking {
        val calls = mutableListOf<String>()
        val id = TrackerRatings.firstVideo(
            { calls += "AniList"; null }, { calls += "Kitsu"; "" },
            { calls += "TMDB"; "abcdefghijk" }, { calls += "Jikan"; "12345678901" })
        assertEquals(listOf("AniList", "Kitsu", "TMDB"), calls)
        val primary = TitleFacts.Facts(rating = 8.2, ratings = listOf(TitleFacts.Rating("Kitsu", 8.1)))
        val merged = primary.or(TitleFacts.Facts(rating = 5.0, certification = "PG",
            ratings = listOf(TitleFacts.Rating("Kitsu", 4.0)), trailers = listOf(TitleFacts.Trailer("Trailer", requireNotNull(id)))))
        assertEquals(primary.rating, merged.rating)
        assertEquals(primary.ratings, merged.ratings)
        assertEquals("PG", merged.certification)
        assertEquals("abcdefghijk", merged.trailers.single().url)
        assertEquals("12345678901", TrackerRatings.firstVideo({ null }, { null }, { null }, { "12345678901" }))
    }

    @Test fun refreshEvictsOnlyTheRequestedTitle() {
        val removals = mutableListOf<String>()
        TitleFacts.rememberMiss("api|one")
        assertTrue(TitleFacts.recentMiss("api|one"))
        TitleFacts.invalidateTitle("api", "one") { ns, key ->
            assertEquals("api|one", key)
            removals += ns
        }
        assertFalse(TitleFacts.recentMiss("api|one"))
        assertEquals(setOf("title_snapshot", "age", "advisory"), removals.toSet())
    }
}
