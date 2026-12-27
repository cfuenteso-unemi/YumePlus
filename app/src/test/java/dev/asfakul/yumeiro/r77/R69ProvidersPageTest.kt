/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r77

import dev.asfakul.yumeiro.ui.screens.sources.ProvidersPage
import dev.asfakul.yumeiro.ui.screens.sources.ProvidersPage.Entry
import dev.asfakul.yumeiro.ui.screens.sources.ProvidersPage.Row
import dev.asfakul.yumeiro.ui.screens.sources.ProvidersPage.Sort
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 22-Dec item 69: the Providers page search, sort and header counts; every provider row stays on the page. */
class R69ProvidersPageTest {
    private val rows = listOf(
        Row(Entry.CLOUDSTREAM, "CloudStream", "Movies, series, anime and live TV", "Extensions and repositories", null, true),
        Row(Entry.ANIYOMI, "Aniyomi", "Anime extensions", "Not set up", null, false),
        Row(Entry.SORA, "Sora", "Sora modules", "2 sources · 1 repository", "1 not loaded", true),
        Row(Entry.STREMIO, "Stremio", "Catalogs and streams", "3 add-ons", null, true),
        Row(Entry.VEGA, "Vega", "Vega provider repositories", "Not set up", null, false),
    )

    @Test fun typeOrderKeepsTheGivenOrder() = assertEquals(rows, ProvidersPage.arrange(rows, Sort.TYPE, ""))

    @Test fun nameSortsAtoZ() =
        assertEquals(listOf("Aniyomi", "CloudStream", "Sora", "Stremio", "Vega"), ProvidersPage.arrange(rows, Sort.NAME, "").map { it.title })

    @Test fun setUpFirstPutsProblemsThenSetUpThenTheRest() =
        assertEquals(listOf("Sora", "CloudStream", "Stremio", "Aniyomi", "Vega"), ProvidersPage.arrange(rows, Sort.SET_UP, "").map { it.title })

    @Test fun searchMatchesNameLineOrStatusIgnoringCase() {
        assertEquals(listOf("Stremio"), ProvidersPage.arrange(rows, Sort.TYPE, "strem").map { it.title })
        assertEquals(listOf("Aniyomi", "CloudStream"), ProvidersPage.arrange(rows, Sort.NAME, "ANIME").map { it.title })
        assertEquals(listOf("Aniyomi", "Vega"), ProvidersPage.arrange(rows, Sort.TYPE, "not set up").map { it.title })
        assertTrue(ProvidersPage.arrange(rows, Sort.TYPE, "zzz").isEmpty())
        assertEquals(rows, ProvidersPage.arrange(rows, Sort.TYPE, "   "))
    }

    @Test fun headerCounts() = assertEquals(Triple(3, 1, 5), ProvidersPage.counts(rows))

    @Test fun everyEntryStillShownWhenTheHostOpensEverything() {
        assertEquals(Entry.entries.toList(), ProvidersPage.shown(hasCloudStream = true, hasNovels = true))
        assertTrue(Entry.CLOUDSTREAM !in ProvidersPage.shown(hasCloudStream = false, hasNovels = true))
        assertTrue(ProvidersPage.shown(true, false).none { it.section == ProvidersPage.Section.NOVEL })
    }
}
