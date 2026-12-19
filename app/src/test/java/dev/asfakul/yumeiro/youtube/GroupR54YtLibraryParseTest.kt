/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.youtube

import dev.asfakul.yumeiro.youtube.music.YmItem
import dev.asfakul.yumeiro.youtube.music.YmParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * r54 item 19 (fail-before): YouTube Music's Library → Playlists answer (FEmusic_liked_playlists) wraps its grid in an
 * itemSectionRenderer. The recorded shape (structure of a real answer, public playlists, no personal data) must give
 * the playlists and the next-page token; before the fix the section was read as search rows and the page was empty.
 * Uses only API that existed before the fix so the same test runs on the old code.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GroupR54YtLibraryParseTest {
    private fun fixture(name: String) = requireNotNull(javaClass.classLoader?.getResource("ytlib/$name")).readText()

    @Test fun libraryGridGivesTheAccountsPlaylists() {
        val page = YmParser.parse(fixture("ym_library.json"))
        val lists = page.shelves.flatMap { it.items }.filterIsInstance<YmItem.Collection>()
        assertEquals(listOf("VLLM"), lists.filter { it.title == "Liked music" }.map { it.browse.browseId })
        assertEquals(4, lists.size) // Liked music + 3 playlists; the "New playlist" tile is not a playlist
        assertTrue(lists.none { it.title == "New playlist" })
        assertEquals("GRID_NEXT_TOKEN", page.continuation)
    }

    @Test fun libraryGridContinuationGivesTheNextPlaylists() {
        val page = YmParser.parse(fixture("ym_library_more.json"))
        val lists = page.shelves.flatMap { it.items }.filterIsInstance<YmItem.Collection>()
        assertEquals(listOf("Christmas Coffeehouse", "Acoustic Guitar Christmas"), lists.map { it.title })
    }

    @Test fun likedMusicGivesTheSongs() {
        val page = YmParser.parse(fixture("ym_liked_music.json"))
        val songs = page.shelves.flatMap { it.items }.filterIsInstance<YmItem.Song>()
        assertEquals(6, songs.size)
        assertTrue(songs.all { it.videoId.length == 11 })
        assertEquals("LM_NEXT_PAGE", page.continuation)
    }
}
