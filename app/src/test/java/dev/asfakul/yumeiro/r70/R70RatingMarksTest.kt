package dev.asfakul.yumeiro.r70

import dev.asfakul.yumeiro.online.meta.TrackerRatings
import dev.asfakul.yumeiro.ui.components.BrandMarks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 22-Dec item 12: every score source the title page names has a real mark; an extension's own score has none here. */
class R70RatingMarksTest {
    private val sources = listOf("IMDb", "TMDB", "MyAnimeList", "AniList", "Trakt", "Simkl", TrackerRatings.REFRACT_OWN)

    @Test fun everyTrackerSourceHasAMarkOrLogo() {
        sources.forEach { s ->
            val key = BrandMarks.ratingKey(s)
            assertNotNull("no mark key for $s", key)
            assertTrue("no drawable for $s", BrandMarks.of(key!!) != null || BrandMarks.logo(key) != null)
        }
    }

    @Test fun anExtensionsOwnScoreUsesTheExtensionLogo() {
        assertNull(BrandMarks.ratingKey("HiAnime"))
        assertNull(BrandMarks.ratingKey("MX Player"))
    }

    @Test fun theNamedSourcesAreTheOnesTheParsersEmit() {
        // Guard: a new source name in TrackerRatings / TitleFacts must get a mark too.
        val meta = File("src/main/java/dev/asfakul/yumeiro/online/meta")
        val named = Regex("""Rating\("([A-Za-z]+)"""").findAll(meta.walk().filter { it.extension == "kt" }.joinToString("\n") { it.readText() })
            .map { it.groupValues[1] }.toSet() + Regex("""-> "([A-Za-z]+)";""").findAll(File(meta, "TitleFacts.kt").readText()).map { it.groupValues[1] }
        assertTrue("found the parsers' names: $named", named.containsAll(listOf("TMDB", "AniList", "MyAnimeList", "Trakt", "IMDb")))
        named.forEach { assertNotNull("no mark for $it", BrandMarks.ratingKey(it)) }
    }

    @Test fun imdbIsItsYellow() = assertEquals(0xFFF5C518.toInt(), BrandMarks.ratingTint("imdb").value.shr(32).toInt())
}
