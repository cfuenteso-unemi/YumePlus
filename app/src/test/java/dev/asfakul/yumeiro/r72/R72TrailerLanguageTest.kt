/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r72

import dev.asfakul.yumeiro.online.meta.TitleFacts.Trailer
import dev.asfakul.yumeiro.online.meta.TrailerLanguage
import dev.asfakul.yumeiro.ui.screens.online.HeroTrailers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** r72 item 43 C / D (StreamLah #45): the background trailer in the preferred audio language, never a wrong one. */
class R72TrailerLanguageTest {
    private fun yt(name: String, id: String) = Trailer(name, "https://www.youtube.com/watch?v=$id")
    private val original = yt("Official Trailer", "aaaaaaaaaaa")
    private val hindi = yt("Official Hindi Trailer | Netflix India", "bbbbbbbbbbb")
    private val tamil = yt("Tantara - Tamil Trailer", "ccccccccccc")
    private val teaser = yt("Teaser (हिंदी)", "ddddddddddd")

    @Test fun targetsAreTheLanguagesBeforeTheTitlesOwn() {
        assertEquals(listOf("hi", "ta"), TrailerLanguage.dubTargets(listOf("hi", "ta", "ko", "en"), "ko"))
        assertEquals(emptyList<String>(), TrailerLanguage.dubTargets(listOf("ko", "hi"), "ko"))
        assertEquals(listOf("hi", "en"), TrailerLanguage.dubTargets(listOf("hi", "en"), null))
        assertEquals(emptyList<String>(), TrailerLanguage.dubTargets(emptyList(), "ko"))
    }

    @Test fun orderedPreferenceFirstMatchWins() {
        val list = listOf(original, tamil, hindi)
        assertEquals(hindi to "hi", TrailerLanguage.pickDub(list, listOf("hi", "ta")))
        assertEquals(tamil to "ta", TrailerLanguage.pickDub(list, listOf("ta", "hi")))
        assertEquals(teaser to "hi", TrailerLanguage.pickDub(listOf(original, teaser), listOf("hi")))
        assertNull(TrailerLanguage.pickDub(listOf(original), listOf("hi")))
    }

    @Test fun originalSkipsDubbedTrailers() {
        assertEquals(original, TrailerLanguage.pickOriginal(listOf(hindi, original), listOf("hi")))
        assertEquals(hindi, TrailerLanguage.pickOriginal(listOf(hindi), listOf("hi")))
    }

    @Test fun shortCodesInWordsAreNotLanguages() {
        assertNull(TrailerLanguage.mentioned("Ben 10 Official Trailer", listOf("bn")))
        assertNull(TrailerLanguage.mentioned("Mal: Official Trailer", listOf("ml")))
        assertEquals("es", TrailerLanguage.mentioned("Tráiler Oficial Español Latino", listOf("es")))
    }

    @Test fun searchResultsMustNameTitleAndLanguage() {
        assertTrue(TrailerLanguage.accept("Tantara | Official Hindi Trailer | Netflix", "Tantara", "hi"))
        assertFalse(TrailerLanguage.accept("Tantara | Official Trailer | Netflix", "Tantara", "hi"))
        assertFalse(TrailerLanguage.accept("Tantara | Official Tamil Trailer", "Tantara", "hi"))
        assertFalse(TrailerLanguage.accept("Other Show Hindi Trailer", "Tantara", "hi"))
        assertFalse(TrailerLanguage.accept("Tantara Hindi Trailer REACTION", "Tantara", "hi"))
    }

    @Test fun queriesAskForTheTrailerThenAClip() {
        val q = TrailerLanguage.queries("Tantara", 2026, "hi")
        assertEquals("Tantara 2026 official trailer Hindi", q.first())
        assertTrue(q.last().contains("dubbed clip"))
    }

    @Test fun dubSwitch() {
        assertTrue(HeroTrailers.wantsDub(null, listOf("hi")))
        assertFalse(HeroTrailers.wantsDub(false, listOf("hi")))
        assertFalse(HeroTrailers.wantsDub(true, emptyList()))
    }
}
