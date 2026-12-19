/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r62

import dev.asfakul.yumeiro.data.model.VideoItem
import dev.asfakul.yumeiro.library.LibraryCategories
import dev.asfakul.yumeiro.library.LocalLibrary
import dev.asfakul.yumeiro.library.LocalTitleShelf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** r62 item 28 (library): videos hidden in a title, and My titles under the Library's category tabs. */
@RunWith(RobolectricTestRunner::class)
class R62LibraryTest {
    private fun v(id: String, folder: String, watched: Long = 0L) =
        VideoItem(id = id, title = "Ep $id.mp4", durationMs = 1000, uri = "content://v/$id", folderPath = folder, folderName = folder.substringAfterLast('/'),
            lastWatchedTimestamp = watched)

    private val videos = listOf(v("1", "/sd/A", watched = 5_000), v("2", "/sd/A"), v("3", "/sd/A"), v("9", "/sd/B"), v("7", "/sd/C", watched = 9_000))
    private val a = LocalLibrary.Title("t_a", "Show A", folder = "/sd/A", hidden = setOf("content://v/2"))
    private val b = LocalLibrary.Title("t_b", "Show B", folder = "/sd/B")
    private val c = LocalLibrary.Title("t_c", "Show C", folder = "/sd/C", favorite = true)

    @Test fun hiddenEpisodesLeaveTheListAndKeepTheirNumbers() {
        assertEquals(listOf("Episode 1", "Episode 3"), LocalLibrary.episodes(a, videos).map { it.label })
        assertEquals(listOf("Episode 2"), LocalLibrary.hiddenEpisodes(a, videos).map { it.label })
        assertEquals(3, LocalLibrary.episodes(a, videos, withHidden = true).size)
        assertTrue(LocalLibrary.hiddenEpisodes(b, videos).isEmpty())
    }

    @Test fun hiddenIsSavedAndRead() {
        val back = LocalLibrary.decode(LocalLibrary.encode(listOf(a, b))).associateBy { it.id }
        assertEquals(setOf("content://v/2"), back.getValue("t_a").hidden)
        assertTrue(back.getValue("t_b").hidden.isEmpty())
        // an old file (no "hidden") reads as nothing hidden
        assertTrue(LocalLibrary.decode("""[{"id":"x","name":"Old"}]""").single().hidden.isEmpty())
    }

    @Test fun aHiddenVideoStaysOutOfAllVideos() {
        val titled = LocalTitleShelf.inTitles(listOf(a), videos)
        assertTrue("content://v/2" in titled)
        val hidden = LocalTitleShelf.hiddenIn(listOf(a, b))
        // setting "hide videos in My titles" off: the titles' videos are back, the hidden one is not
        assertEquals(listOf("1", "3", "9", "7"), LocalTitleShelf.visible(videos, titled, hide = false, hidden = hidden).map { it.id })
        assertEquals(listOf("9", "7"), LocalTitleShelf.visible(videos, titled, hide = true, hidden = hidden).map { it.id })
    }

    @Test fun ownTitlesSitUnderTheSameTabs() {
        val d0 = LibraryCategories.Data()
        val all = listOf(c, b, a)
        assertEquals(listOf("Show A", "Show B", "Show C"), LocalTitleShelf.inCategory(d0, all, videos, null).map { it.name })
        assertEquals(listOf("Show C"), LocalTitleShelf.inCategory(d0, all, videos, "fav").map { it.name })
        // Watching: started, newest watch first
        assertEquals(listOf("Show C", "Show A"), LocalTitleShelf.inCategory(d0, all, videos, "watching").map { it.name })
        // A status set here replaces the started → Watching rule; own categories add up
        val (d1, mine) = d0.create("Rewatch") { it.name ?: it.id }
        val d2 = d1.assign(LocalTitleShelf.categoryKey(a), setOf("completed", mine!!.id))
        assertEquals(listOf("Show C"), LocalTitleShelf.inCategory(d2, all, videos, "watching").map { it.name })
        assertEquals(listOf("Show A"), LocalTitleShelf.inCategory(d2, all, videos, "completed").map { it.name })
        assertEquals(listOf("Show A"), LocalTitleShelf.inCategory(d2, all, videos, mine.id).map { it.name })
        val counts = LocalTitleShelf.counts(d2, all, videos)
        assertEquals(1, counts["fav"]); assertEquals(1, counts["watching"]); assertEquals(1, counts["completed"]); assertEquals(1, counts[mine.id])
    }

    @Test fun aPickSetsTheHeartAndKeepsTheRest() {
        assertEquals(true to setOf("completed", "c1"), LocalTitleShelf.pick(listOf("fav", "completed", "c1")))
        assertEquals(false to emptySet<String>(), LocalTitleShelf.pick(emptyList()))
        // keyed by folder, so an auto folder title keeps its categories once it is edited (gets a stored id)
        assertEquals(LocalTitleShelf.categoryKey(LocalLibrary.Title("auto:/sd/A", "A", folder = "/sd/A", auto = true)), LocalTitleShelf.categoryKey(a))
    }
}
