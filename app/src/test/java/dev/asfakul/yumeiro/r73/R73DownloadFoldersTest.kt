/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r73

import dev.asfakul.yumeiro.online.download.DownloadFolders
import dev.asfakul.yumeiro.online.download.DownloadFolders.Category
import dev.asfakul.yumeiro.online.download.OnlineDownloads.Item
import dev.asfakul.yumeiro.online.download.OnlineDownloads.Kind
import dev.asfakul.yumeiro.online.download.OnlineDownloads.Status
import dev.asfakul.yumeiro.online.download.PhoneCopy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** r73 item 52 (StreamLah #39): downloads sorted as <root>/<Anime | Shows | Movies | Manga | Novels>/<Title>/. */
class R73DownloadFoldersTest {
    private fun item(kind: Kind = Kind.EPISODE, ep: String? = "E5", cat: String? = null, title: String = "One Piece", toMusic: Boolean = false, version: String? = null) = Item(
        id = "x", title = title, api = "Ext", titleUrl = "u", episodeLabel = ep, posterUrl = null, posterHeaders = emptyMap(), url = "", isHls = false, headers = emptyMap(),
        kind = kind, status = Status.DONE, folder = "$title-(Ext)", fileName = "S01E05 Romance Dawn.mp4", keep = true, category = cat, toMusic = toMusic, version = version,
    )

    @Test fun a_categoryFromTheTitleType() {
        assertEquals(Category.ANIME, DownloadFolders.categoryOf("Anime", true))
        assertEquals("anime films sit with the anime", Category.ANIME, DownloadFolders.categoryOf("Anime movie", false))
        assertEquals(Category.ANIME, DownloadFolders.categoryOf("OVA", false))
        assertEquals(Category.SHOWS, DownloadFolders.categoryOf("TV series", true))
        assertEquals(Category.MOVIES, DownloadFolders.categoryOf("Movie", false))
        assertEquals("an unknown type with episodes is a show", Category.SHOWS, DownloadFolders.categoryOf(null, true))
        assertEquals("a loose link is a film", Category.MOVIES, DownloadFolders.categoryOf(null, false))
        assertEquals(Category.ANIME, DownloadFolders.categoryOf(item(cat = "Anime")))
        assertEquals(Category.MOVIES, DownloadFolders.categoryOf(item(kind = Kind.LINK, ep = null)))
    }

    @Test fun b_foldersAndNamesAreSafe() {
        assertEquals("Anime/One Piece", DownloadFolders.relative(Category.ANIME, "One Piece"))
        val odd = DownloadFolders.relative(Category.SHOWS, "Who? What: \"Why\"/How*")
        assertTrue(odd, odd.startsWith("Shows/"))
        listOf('?', ':', '"', '*', '\\').forEach { assertFalse("$odd has $it", odd.substringAfter('/').contains(it)) }
        assertFalse(odd.substringAfter("Shows/").contains('/'))
        assertEquals("S01E05.mp4", DownloadFolders.videoName("S01E05.mp4", null))
        assertEquals("Sub and Dub never collide", "S01E05 (English Dub).mp4", DownloadFolders.videoName("S01E05.mp4", "English Dub"))
        assertEquals("S01E05.mp4", DownloadFolders.videoName("S01E05.mp4", "Original"))
        assertEquals("0012 - Into the Woods.cbz", DownloadFolders.chapterName(12f, 0, "Into the Woods", "cbz"))
        assertEquals("0012.5 - Extra.cbz", DownloadFolders.chapterName(12.5f, 0, "Extra", "cbz"))
        assertEquals("no number = its place in the list", "0004.html", DownloadFolders.chapterName(-1f, 3, " ", "html"))
    }

    @Test fun c_phoneCopyUsesTheLayout() {
        assertEquals("/Anime/One Piece", PhoneCopy.subFolder(item(cat = "Anime")))
        assertEquals("/Shows/One Piece", PhoneCopy.subFolder(item(cat = "TV series")))
        assertEquals("/Movies/Dune", PhoneCopy.subFolder(item(kind = Kind.LINK, ep = null, cat = "Movie", title = "Dune")))
        assertEquals("YouTube keeps its place", "", PhoneCopy.subFolder(item(kind = Kind.YT_VIDEO, ep = null)))
        assertEquals("songs stay in Music/Yumeiro", "", PhoneCopy.subFolder(item(kind = Kind.LINK, ep = null, toMusic = true)))
    }
}
