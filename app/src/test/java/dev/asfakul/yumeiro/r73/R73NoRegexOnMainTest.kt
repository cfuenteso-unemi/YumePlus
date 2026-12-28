/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r73

import dev.asfakul.yumeiro.online.meta.RawTitles
import dev.asfakul.yumeiro.online.meta.TrailerLanguage
import org.junit.Assert.assertEquals
import org.junit.Test
import java.text.Normalizer
import java.util.Locale
import kotlin.random.Random

/**
 * Weekly run 51632555911 (StabilityStress, both phones): RawTitles.tidy and TrailerLanguage compiled a regex on the main
 * thread. Both now use plain loops; these tests hold them to the old regex result, character for character.
 */
class R73NoRegexOnMainTest {
    private val oldTidy = { raw: String? -> raw?.replace(Regex("\\s+"), " ")?.trim()?.takeIf { it.isNotEmpty() } }
    private val oldMarks = { s: String -> s.replace(Regex("(?<=[a-z])\\p{Mn}+"), "") }
    private val samples = listOf(
        null, "", " ", "\t\n", "One  Piece", "  Dan\nDa\tDan (2025)  ", "a\u000Bb\u000Cc\rd", "nbsp\u00A0kept", "em\u2003space",
        "Español", "Pokémon Ō", "हिन्दी ट्रेलर", "বাংলা", "Ñandú", "e\u0301\u0302x", "\u0301lead", "A\u0301 upper", "中文 Trailer", "😀\u0301 emoji",
    )

    @Test fun tidyMatchesTheOldRegex() {
        samples.forEach { assertEquals("tidy('$it')", oldTidy(it), RawTitles.tidy(it)) }
        randoms().forEach { assertEquals(oldTidy(it), RawTitles.tidy(it)) }
    }

    @Test fun latinMarksMatchTheOldRegex() {
        samples.filterNotNull().forEach { s ->
            val n = Normalizer.normalize(s.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            assertEquals("marks('$s')", oldMarks(n), TrailerLanguage.dropLatinMarks(n))
        }
        randoms().forEach { assertEquals(oldMarks(it), TrailerLanguage.dropLatinMarks(it)) }
        assertEquals("espanol", TrailerLanguage.fold("Español"))
        assertEquals("indic vowel signs stay", Normalizer.normalize("हिन्दी", Normalizer.Form.NFD), TrailerLanguage.fold("हिन्दी"))
    }

    private fun randoms(): List<String> {
        val pool = "aZz \t\n\r\u000B\u000C\u00A0\u2003\u0301\u0302\u093F\u094DéÑ中😀-".let { s -> s.codePoints().toArray() }
        val r = Random(73)
        return List(3000) { buildString { repeat(r.nextInt(0, 12)) { appendCodePoint(pool[r.nextInt(pool.size)]) } } }
    }
}
