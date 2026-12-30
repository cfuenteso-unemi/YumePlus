package dev.asfakul.yumeiro.online

import dev.asfakul.yumeiro.online.meta.TitleFacts
import dev.asfakul.yumeiro.ui.screens.online.extensionDiagnostic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TitleRefreshTest {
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
