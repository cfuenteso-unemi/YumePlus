/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r74

import dev.asfakul.yumeiro.ui.screens.online.YumixFeed
import dev.asfakul.yumeiro.ui.screens.online.YumixFeed.PendingExt
import dev.asfakul.yumeiro.ui.screens.online.YumixFeed.PendingKind
import dev.asfakul.yumeiro.ui.screens.online.filterExtensionNames
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 22-Dec item 78: every installed extension has a row in "Show videos from", and search finds it by its own name. */
class R74ShowVideosRowsTest {
    private fun ext(key: String, name: String, loaded: Boolean = false, failed: Boolean = false, waiting: Boolean = false, types: List<String> = listOf("Movie")) =
        PendingExt(key, name, loaded, failed, waiting, types)

    @Test fun loadedWithNoProviderStillHasARow() {
        // CNCVerse: "CNC Verse" loads Netflix, Prime Video… (in the feed); M3U Playlist Player loads and registers none.
        val list = listOf(ext("cnc", "CNC Verse", loaded = true), ext("m3u", "M3UPlaylistPlayerProvider", loaded = true))
        val rows = YumixFeed.pendingRows(true, list, feedKeys = setOf("cnc"), inFeed = setOf("Netflix", "Prime Video"), hideAdult = true)
        assertEquals(mapOf("M3UPlaylistPlayerProvider" to PendingKind.NO_VIDEOS), rows)
    }

    @Test fun renamedProvidersCountByKeyNotName() {
        // PIN-2 renamed MovieLinkBD to "MovieLinkBD · CNC Repo"; its extension is in the feed and gets no extra row.
        val rows = YumixFeed.pendingRows(true, listOf(ext("mlbd", "MovieLinkBDProvider", loaded = true)), setOf("mlbd"), setOf("MovieLinkBD · CNC Repo"), true)
        assertTrue(rows.isEmpty())
    }

    @Test fun scriptExtensionThatFailedToBuildIsListed() {
        val rows = YumixFeed.pendingRows(true, listOf(ext("vega:zenda/vega", "VegaMovies", failed = true)), emptySet(), emptySet(), true)
        assertEquals(mapOf("VegaMovies" to PendingKind.FAILED), rows)
    }

    @Test fun heldBackIsLoadingNotFailed() {
        val rows = YumixFeed.pendingRows(true, listOf(ext("sk", "SKTechProvider", waiting = true), ext("x", "Never", loaded = false)), emptySet(), emptySet(), true)
        assertEquals(mapOf("SKTechProvider" to PendingKind.LOADING, "Never" to PendingKind.FAILED), rows)
        val early = YumixFeed.pendingRows(false, listOf(ext("x", "Never")), emptySet(), emptySet(), true)
        assertEquals(mapOf("Never" to PendingKind.LOADING), early)
    }

    @Test fun adultStaysHiddenWhileHidden() {
        val spicy = ext("s", "Spicy", types = listOf("NSFW"))
        assertTrue(YumixFeed.pendingRows(true, listOf(spicy), emptySet(), emptySet(), hideAdult = true).isEmpty())
        assertEquals(setOf("Spicy"), YumixFeed.pendingRows(true, listOf(spicy), emptySet(), emptySet(), hideAdult = false).keys)
    }

    @Test fun searchFindsAProviderByItsExtensionAndRepoName() {
        val names = listOf("Netflix", "Prime Video", "Hotstar", "Bollyflix")
        val aliases = mapOf("Netflix" to listOf("CNC Verse", "CNC Repo (All Language)"), "Prime Video" to listOf("CNC Verse"), "Hotstar" to listOf("CNC Verse"))
        assertEquals(listOf("Netflix", "Prime Video", "Hotstar"), filterExtensionNames(names, "cnc verse") { aliases[it].orEmpty() })
        assertEquals(listOf("Netflix"), filterExtensionNames(names, "all language") { aliases[it].orEmpty() })
        // Without aliases the search is unchanged (and a name hit still comes first).
        assertEquals(emptyList<String>(), filterExtensionNames(names, "cnc verse"))
        assertEquals(listOf("Bollyflix"), filterExtensionNames(names, "bolly") { aliases[it].orEmpty() })
    }
}
