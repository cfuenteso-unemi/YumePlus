/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r77

import dev.asfakul.yumeiro.intel.SimilarArtists
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 22-Dec item 61: Last.fm artist.getSimilar answers are read, filtered by feedback and seeds, and never throw. */
class R61SimilarArtistsTest {
    private val answer = """{"similarartists":{"artist":[{"name":"Aimer","match":"1"},{"name":"LiSA"},{"name":" "},{"name":"Eve"},{"name":"aimer"},{"name":"Yorushika"}],"@attr":{"artist":"YOASOBI"}}}"""

    @Test fun parseReadsNamesInOrder() {
        assertEquals(listOf("Aimer", "LiSA", "Eve", "aimer", "Yorushika"), SimilarArtists.parse(answer))
        assertTrue(SimilarArtists.parse("""{"error":6,"message":"The artist you supplied could not be found"}""").isEmpty())
        assertTrue(SimilarArtists.parse("<html>").isEmpty())
        assertTrue(SimilarArtists.parse(null).isEmpty())
    }

    @Test fun pickSkipsSeedSeedsRefusedAndRepeats() {
        val similar = listOf("YOASOBI", "Aimer", "LiSA", "Eve", "aimer", "Yorushika")
        assertEquals(listOf("Eve", "Yorushika"), SimilarArtists.pick("yoasobi", similar, listOf("Aimer"), 2) { it != "LiSA" })
        assertEquals(listOf("Aimer", "LiSA", "Eve"), SimilarArtists.pick("YOASOBI", similar, emptyList(), 3))
    }

    @Test fun noKeyNoCall() {
        assertTrue(SimilarArtists.fetch(OkHttpClient(), "YOASOBI", "").isEmpty())
    }
}
