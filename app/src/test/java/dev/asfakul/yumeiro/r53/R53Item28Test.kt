/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r53

import dev.asfakul.yumeiro.data.model.VideoItem
import dev.asfakul.yumeiro.library.LocalLibrary
import dev.asfakul.yumeiro.library.LocalTitleShelf
import dev.asfakul.yumeiro.library.LocalTitleShelf.Shelf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** r53 item 28 (offline): My titles shelves and the videos in titles kept out of All videos. */
@RunWith(RobolectricTestRunner::class)
class R53Item28Test {
    private fun v(id: String, folder: String, pos: Long = 0L, watched: Long = 0L) =
        VideoItem(id = id, title = "$id.mp4", durationMs = 1000, uri = "content://v/$id", folderPath = folder, folderName = folder.substringAfterLast('/'),
            playbackPositionMs = pos, lastWatchedTimestamp = watched)

    private val videos = listOf(
        v("a1", "/sd/Show A", pos = 500, watched = 2_000), v("a2", "/sd/Show A"),
        v("b1", "/sd/Show B", watched = 9_000), v("c1", "/sd/Camera"), v("c2", "/sd/Camera"),
        v("l1", "/sd/Downloads"),
    )
    private val titles = listOf(
        LocalLibrary.Title("t_a", "Show A", folder = "/sd/Show A", favorite = true),
        LocalLibrary.Title("t_b", "Show B", folder = "/sd/Show B"),
        LocalLibrary.Title("t_l", "Linked one", files = listOf(LocalLibrary.Linked("l1", "content://v/l1", "l1"))),
        LocalLibrary.Title("t_z", "Zero", folder = "/sd/None"),
    )

    @Test fun videosInAnyTitleAreHiddenFromAllVideosOnlyWhileOn() {
        val titled = LocalTitleShelf.inTitles(titles, videos)
        assertEquals(setOf("content://v/a1", "content://v/a2", "content://v/b1", "content://v/l1"), titled)
        assertEquals(listOf("c1", "c2"), LocalTitleShelf.visible(videos, titled, hide = true).map { it.id })
        assertEquals(videos, LocalTitleShelf.visible(videos, titled, hide = false))
        assertEquals(videos, LocalTitleShelf.visible(videos, emptySet(), hide = true))
    }

    @Test fun shelves() {
        assertEquals(listOf("Linked one", "Show A", "Show B", "Zero"), LocalTitleShelf.of(Shelf.ALL, titles, videos).map { it.name })
        assertEquals(listOf("Show A"), LocalTitleShelf.of(Shelf.FAVOURITE, titles, videos).map { it.name })
        // Started titles only, the latest watch first.
        assertEquals(listOf("Show B", "Show A"), LocalTitleShelf.of(Shelf.WATCHING, titles, videos).map { it.name })
    }

    @Test fun favouriteIsKept() {
        val back = LocalLibrary.decode(LocalLibrary.encode(titles))
        assertTrue(back.first { it.id == "t_a" }.favorite)
        assertTrue(back.filter { it.id != "t_a" }.none { it.favorite })
    }
}
