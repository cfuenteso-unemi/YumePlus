package dev.asfakul.yumeiro.online

import dev.asfakul.yumeiro.online.meta.TitleFacts
import dev.asfakul.yumeiro.ui.screens.online.extensionDiagnostic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TitleRefreshTest {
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
