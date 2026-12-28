/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r74

import dev.asfakul.yumeiro.online.ExtensionLanguages
import dev.asfakul.yumeiro.ui.screens.online.ExtensionShelf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

/** 22-Dec item 80: extensions grouped by manifest language, a count each, a toggle each, all on by default. */
class R74LanguagesTest {
    private val lang = mapOf(
        "Netflix" to "ta", "HDhub4u" to "hi", "Bollyflix" to "hi", "MultiMovies" to "hi-IN",
        "Anikai" to "en", "Dramacool" to "mul", "NoLang" to null, "Bongo" to "bn",
    )
    private val names = lang.keys.toList()

    @Test fun countsMostFirstOtherLast() = assertEquals(
        listOf("HI" to 3, "BN" to 1, "EN" to 1, "MULTI" to 1, "TA" to 1, "?" to 1),
        ExtensionLanguages.counts(names) { lang[it] },
    )

    @Test fun allLanguagesByDefault() = assertEquals(names, ExtensionLanguages.keep(names, { lang[it] }, emptySet()))

    @Test fun offHidesOnlyThatLanguageAndKeepsOrder() = assertEquals(
        listOf("Netflix", "Anikai", "Dramacool", "NoLang", "Bongo"),
        ExtensionLanguages.keep(names, { lang[it] }, setOf("HI")),
    )

    @Test fun everyLanguageOffIsAllLanguages() {
        val all = listOf("HI", "EN")
        assertEquals(setOf("HI"), ExtensionLanguages.toggle(emptySet(), "HI", all))
        assertEquals(emptySet<String>(), ExtensionLanguages.toggle(setOf("HI"), "EN", all))
        assertEquals(emptySet<String>(), ExtensionLanguages.toggle(setOf("HI"), "HI", all))
    }

    @Test fun savedListRoundTrips() = assertEquals(setOf("HI", "TA"), ExtensionLanguages.decode(ExtensionLanguages.encode(setOf("TA", "HI"))))

    @Test fun names() {
        assertEquals("Hindi", ExtensionLanguages.displayName("HI", Locale.ENGLISH))
        assertEquals("Bangla", ExtensionLanguages.displayName("BN", Locale.ENGLISH).let { if (it == "Bengali") "Bangla" else it })
        assertNull(ExtensionLanguages.displayName(ExtensionLanguages.OTHER))
    }

    @Test fun mihonPackageLanguage() {
        assertEquals("en", ExtensionShelf.tachiLang("eu.kanade.tachiyomi.extension.en.mangadex"))
        assertEquals("all", ExtensionShelf.tachiLang("eu.kanade.tachiyomi.animeextension.all.consumet"))
        assertEquals("MULTI", ExtensionLanguages.codeOf(ExtensionShelf.tachiLang("eu.kanade.tachiyomi.extension.all.comickfun")))
        assertNull(ExtensionShelf.tachiLang("com.example.reader"))
    }
}
