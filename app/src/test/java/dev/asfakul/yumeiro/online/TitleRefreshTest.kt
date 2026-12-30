package dev.asfakul.yumeiro.online

import dev.asfakul.yumeiro.cache.EpisodeSources
import dev.asfakul.yumeiro.online.meta.AgeRating
import dev.asfakul.yumeiro.online.meta.TitleFacts
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import dev.asfakul.yumeiro.ui.screens.online.extensionDiagnostic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TitleRefreshTest {
    private val link = OnlineLink("Server", "Extension", "https://example.org/index.m3u8",
        null, 720, true, false, mapOf("Cookie" to "test"))

    @Test fun sourceIdentityExpiryAndRefreshWindow() {
        fun key(episode: String, audio: String) = EpisodeSources.key("profile", "api", "title", episode, audio)
        assertEquals(key("e1", "sub"), key("e1", "sub"))
        assertFalse(key("e1", "dub") == key("e1", "sub"))
        assertFalse(key("e1", "sub") == key("e2", "sub"))
        val entry = EpisodeSources.Entry(link, emptyList(), 1000L, 2000L)
        assertFalse(entry.valid(999L))
        assertTrue(entry.valid(1800L))
        assertFalse(entry.stale(1799L))
        assertTrue(entry.stale(1800L))
        assertFalse(entry.valid(2000L))
        assertFalse(entry.copy(expires = 1001L + EpisodeSources.TTL).valid(1500L))
    }

    @Test fun cachedFailureGetsOnlyOneAutomaticRefreshAndManualRetryCanReuseUrl() {
        assertTrue(OnlineSession.shouldRefresh(cached = true, refreshed = false, exhausted = false))
        assertFalse(OnlineSession.shouldRefresh(cached = false, refreshed = false, exhausted = false))
        assertTrue(OnlineSession.shouldRefresh(cached = false, refreshed = false, exhausted = true))
        assertFalse(OnlineSession.shouldRefresh(cached = false, refreshed = true, exhausted = true))
        assertFalse(OnlineSession.acceptSource(link, link))
        assertFalse(OnlineSession.acceptSource(null, link.copy(url = " ")))
        assertTrue(OnlineSession.acceptSource(link, link.copy(headers = mapOf("Cookie" to "renewed"))))
        assertTrue(OnlineSession.acceptSource(link, link.copy(url = link.url + "?token=new")))
        assertTrue(OnlineSession.acceptSource(null, link))
    }

    @Test fun partialFactsRetainLogoDateVotesAndAdvisory() {
        val old = TitleFacts.Facts(released = "2021", runtimeMin = 24, certification = "TV-14",
            descriptors = listOf("Violencia"), logoUrl = "https://example.org/logo",
            votes = 42L, ratings = listOf(TitleFacts.Rating("TMDB", 7.0, votes = 90L)))
        val merged = TitleFacts.Facts(released = "", runtimeMin = 0, certification = "NR", logoUrl = "",
            descriptors = listOf(" "), rating = 8.0, ratings = listOf(TitleFacts.Rating("TMDB", 8.0))).or(old)
        assertEquals(old.logoUrl, merged.logoUrl)
        assertEquals(old.released, merged.released)
        assertEquals(old.runtimeMin, merged.runtimeMin)
        assertEquals(old.votes, merged.votes)
        assertEquals(90L, merged.ratings.single().votes)
        assertEquals("14+", AgeRating.normalized(merged.certification))
        assertEquals(old.descriptors, merged.descriptors)
    }

    @Test fun regionalRatingsAndWarningsFromSeriesAndMovies() {
        fun rating(body: String) = AgeRating.normalized(TitleFacts.tmdbCertificate(Json.parseToJsonElement(body).jsonObject))
        assertEquals("14+", rating("""{"content_ratings":{"results":[
            {"iso_3166_1":"MX","rating":"16+"},{"iso_3166_1":"US","rating":"TV-14"}]}}"""))
        assertEquals("12+", rating("""{"release_dates":{"results":[
            {"iso_3166_1":"ES","release_dates":[{"certification":""},{"certification":"12"}]}]}}"""))
        assertEquals("16+", AgeRating.normalized("Mayores de 16 años"))
        assertEquals(null, AgeRating.normalized("Estreno 2024"))
        val facts = TitleFacts.parseCinemeta("""{"meta":{"content_warnings":"Violencia; lenguaje, Violencia"}}""")
        assertEquals(listOf("Violencia", "lenguaje"), facts?.descriptors)
    }

    @Test fun normalizesCodesAndAgeRangesWithoutTreatingYearsAsAge() {
        val pairs = mapOf(
            "0" to "ALL", "6" to "ALL", "TV-Y" to "ALL",
            "7" to "PG", "11+" to "PG", "TV-Y7" to "PG",
            "FSK 12" to "12+", "13" to "12+", "13+" to "12+", "PG-13" to "12+",
            "Teens 13 or older" to "12+", "15" to "14+", "TV-14" to "14+",
            "16" to "16+", "17+" to "16+", "R - 17+" to "16+",
            "18" to "18+", "21+" to "18+", "NC-17" to "18+", "R18" to "18+",
        )
        pairs.forEach { (input, expected) ->
            assertEquals(input, expected, dev.asfakul.yumeiro.online.meta.AgeRating.normalized(input))
        }
        assertEquals(null, dev.asfakul.yumeiro.online.meta.AgeRating.normalized("2024"))
        assertEquals(null, dev.asfakul.yumeiro.online.meta.AgeRating.normalized("Temporada 2"))
    }

    @Test fun cleansExtensionTitlesAndNormalizesCertificates() {
        val tonikawa = TitleFacts.cleanTitle("TONIKAWA: Over the Moon for You [Sub] HD")
        assertEquals("TONIKAWA: Over the Moon for You", tonikawa)
        assertEquals("Tantei wa Mou, Shindeiru", TitleFacts.cleanTitle("Tantei wa Mou, ShindeiruTemporada 2"))
        assertEquals("12+", dev.asfakul.yumeiro.online.meta.AgeRating.normalized("PG-13"))
        assertEquals("14+", dev.asfakul.yumeiro.online.meta.AgeRating.normalized("TV-14"))
    }

    @Test fun resolvesDecoratedAnimeTitlesWithoutChoosingAnAmbiguousYear() {
        val name = TitleFacts.cleanTitle("Dan Da Dan (Latino) [Sub] Temporada 1 HD")
        assertEquals("Dan Da Dan", name)
        val hits = listOf(TitleFacts.Hit("tt1234567", "Dandadan", 2024))
        assertEquals("tt1234567", TitleFacts.pickImdb(hits, name, 2024))
        assertEquals(null, TitleFacts.pickImdb(hits + hits.first().copy(id = "tt9876543"), name, 2024))
    }

    @Test fun readsLogoVotesAndAgeFromCatalogData() {
        val facts = requireNotNull(TitleFacts.parseCinemeta(
            """{"meta":{"logo":"https://example.org/logo.png","imdbVotes":"12,345","certification":"U/A 13+"}}"""
        ))
        assertEquals("https://example.org/logo.png", facts.logoUrl)
        assertEquals(12345L, facts.votes)
        assertEquals("U/A 13+", dev.asfakul.yumeiro.online.meta.AgeRating.from(facts.certification)?.label)
    }

    @Test fun preservesZeroAndCombinesVotesWithoutDuplicateSources() {
        val facts = TitleFacts.Facts(
            rating = 8.0, votes = 36L,
            ratings = listOf(TitleFacts.Rating("TMDB", 0.0, votes = 4L)),
        )
        val chips = TitleFacts.ratingChips(0.0, "TMDB", facts)
        assertEquals(listOf("TMDB", "IMDb"), chips.map { it.source })
        assertEquals(listOf(4L, 36L), chips.map { it.votes })
        assertTrue(TitleFacts.ratingChips(null, "Source", TitleFacts.Facts()).isEmpty())
    }

    @Test fun keepsNetworkCausesAndRedactsCredentials() {
        val error = IllegalStateException(
            "HTTP 403 Cloudflare https://example.org/?token=secret Cookie: private",
            java.net.UnknownHostException("example.org"),
        )
        val text = extensionDiagnostic(error)
        assertTrue(text.contains("403 Cloudflare"))
        assertTrue(text.contains("DNS"))
        assertFalse(text.contains("secret"))
        assertFalse(text.contains("private"))
        assertTrue(extensionDiagnostic(javax.net.ssl.SSLException("failed")).startsWith("TLS"))
        assertTrue(extensionDiagnostic(java.net.SocketTimeoutException()).startsWith("Tiempo"))
    }
}
