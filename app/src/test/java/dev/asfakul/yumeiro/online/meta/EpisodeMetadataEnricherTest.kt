package dev.asfakul.yumeiro.online.meta

import dev.asfakul.yumeiro.online.OnlineEpisode
import org.junit.Assert.*
import org.junit.Test

class EpisodeMetadataEnricherTest {
    private val external = EpisodeMetadataEnricher.Fields("El comienzo", "Una aventura", "still", 200L)
    private val full = OnlineEpisode("stream", "TONIKAWA", 1, 1, "original", "Sinopsis", 24, 100L)
    private fun merge(e: OnlineEpisode) = EpisodeMetadataEnricher.merge(e, external, setOf("cover"))

    @Test fun completeSourceWins() {
        assertEquals(full, merge(full))
    }

    @Test fun genericRowsUseEveryMissingField() {
        for (title in listOf("Episodio 1", "Episode 1", "Cap 1", "Ep. 1")) {
            val source = full.copy(name = title, posterUrl = "cover", description = " ", date = null)
            assertEquals(full.copy(name = "El comienzo", posterUrl = "still", description = "Una aventura", date = 200L), merge(source))
        }
    }

    @Test fun partialSourceKeepsPrefixImageAndDate() {
        for (prefix in listOf("T1x1 - ", "S01E01 - ")) {
            val source = full.copy(name = prefix + "Episodio 1", description = null)
            assertEquals(full.copy(name = prefix + "El comienzo", description = "Una aventura"), merge(source))
        }
    }

    @Test fun ambiguityAndSpecialsAreSkipped() {
        assertNull(EpisodeMetadataEnricher.number(full.copy(name = "OVA 1")))
        assertNull(EpisodeMetadataEnricher.number(full.copy(season = 0)))
        assertNull(EpisodeMetadataEnricher.number(full.copy(name = "T2x1 - Episodio 1")))
        assertEquals(null to 25, EpisodeMetadataEnricher.number(full.copy(season = null, episode = 25)))
        assertEquals(2 to 1, EpisodeMetadataEnricher.number(full.copy(season = 2, name = "S02E01 - Episode 1")))
    }
}
