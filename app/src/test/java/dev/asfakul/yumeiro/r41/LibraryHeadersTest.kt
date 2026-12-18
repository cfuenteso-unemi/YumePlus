/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r41

import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.data.model.StorageStats
import dev.asfakul.yumeiro.profiles.Profiles
import dev.asfakul.yumeiro.security.Privacy
import dev.asfakul.yumeiro.sources.manga.MangaItem
import dev.asfakul.yumeiro.sources.manga.MangaLibrary
import dev.asfakul.yumeiro.ui.screens.library.LibraryScreen
import dev.asfakul.yumeiro.ui.screens.library.ReadingPage
import dev.asfakul.yumeiro.ui.screens.library.ShelfLayout
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * r41 item 55: the Library (Video) and Reading (Manga / Novels) lists start right under their category tabs. No
 * "棚 · N saved / All / See all" shelf header and no "Saved · N titles" header, in the grid and in the shelf layout.
 */
@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class LibraryHeadersTest {
    @get:Rule val rule = createComposeRule()
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun text(t: String) = rule.onAllNodesWithText(t, substring = false, ignoreCase = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun sub(t: String) = rule.onAllNodesWithText(t, substring = true, ignoreCase = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun click(tag: String) { rule.onAllNodesWithTag(tag, true).onFirst().performClick(); rule.waitForIdle() }
    private fun top(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().minOf { it.boundsInRoot.top }
    private fun bottom(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().maxOf { it.boundsInRoot.bottom }
    private val dp get() = ctx.resources.displayMetrics.density

    @Before fun seed() {
        Privacy.setIncognito(ctx, false); Profiles.resetForTests(ctx)
        ctx.getSharedPreferences("shelf_layout", Context.MODE_PRIVATE).edit().clear().commit(); ShelfLayout.resetForTests()
        MangaLibrary.unloadForTests(); java.io.File(ctx.filesDir, "manga/library.json").delete(); MangaLibrary.load(ctx)
        for (i in 1..6) MangaLibrary.toggleSaved(ctx, MangaItem("yu_m", "yum://$i", "Manga $i", null))
        dev.asfakul.yumeiro.online.OnlineBookmarks.unloadForTests(); java.io.File(ctx.filesDir, "online_bookmarks.json").delete()
        for (i in 1..4) dev.asfakul.yumeiro.online.OnlineBookmarks.save(ctx, dev.asfakul.yumeiro.online.OnlineItem("Show $i", "yu://s$i", "Api", null))
        dev.asfakul.yumeiro.library.LibraryCategories.Store.resetForTests()
    }

    private fun noHeaders(where: String) {
        assertFalse("$where: no See all", text("See all") || has("lib_shelf_cat_all"))
        assertFalse("$where: no Saved header", text("Saved"))
        assertFalse("$where: no 'N saved' / 'N titles' overline", sub("4 saved") || sub("6 titles"))
    }

    @Test fun libraryVideoStartsUnderTheTabs() {
        rule.setContent {
            MTPlayerTheme {
                LibraryScreen(
                    stats = StorageStats(), playlists = emptyList(), allTracks = emptyList(), recentlyPlayed = emptyList(), mostPlayed = emptyList(),
                    currentPlayingTrack = null, onCreatePlaylist = {}, onRenamePlaylist = { _, _ -> }, onDeletePlaylist = {}, onRemoveTrackFromPlaylist = { _, _ -> },
                    onReorderPlaylist = { _, _, _ -> }, onTrackClick = { _, _ -> }, onToggleFavorite = {}, onNavigateToMusic = {}, onNavigateToSettings = {},
                    onTrackOptionsClick = {},
                )
            }
        }
        rule.waitForIdle()
        assertTrue(has("lib_cat_video") && has("lib_shelf_title"))
        noHeaders("Library grid")
        val gap = (top("lib_shelf_title") - bottom("lib_cat_video")) / dp
        assertTrue("Library grid: posters right under the tabs (gap ${gap}dp)", gap < 28f)
        click("shelf_layout_open"); click("shelf_scroll_horizontal")
        assertTrue(has("lib_shelf_cat_plank"))
        noHeaders("Library shelf")
    }

    @Test fun readingStartsUnderTheTabs() {
        rule.setContent { MTPlayerTheme { ReadingPage(onOpenManga = {}, onOpenMangaSources = {}, onResumeManga = null, onOpenNovel = {}, onOpenNovelSources = {}, onResumeNovel = null) } }
        rule.waitForIdle()
        assertTrue(has("lib_cat_reading") && has("reading_manga_cover"))
        noHeaders("Reading grid")
        // r53 item 22: the owner's library search sits between the tabs and the covers (from two titles). Nothing
        // else may: the field is right under the tabs and the covers right under the field.
        if (has("reading_library_search")) {
            val toField = (top("reading_library_search") - bottom("lib_cat_reading")) / dp
            // The field is the list's first row: 8 dp list padding + the category row + 14 dp row spacing (29 dp
            // measured, the same place the covers start without a search). A header in between would add 40+ dp.
            assertTrue("Reading grid: search right under the tabs (gap ${toField}dp)", toField < 32f)
            val toCovers = (top("reading_manga_cover") - bottom("reading_library_search")) / dp
            assertTrue("Reading grid: covers right under the search (gap ${toCovers}dp)", toCovers < 28f)
        } else {
            val gap = (top("reading_manga_cover") - bottom("lib_cat_reading")) / dp
            assertTrue("Reading grid: covers right under the tabs (gap ${gap}dp)", gap < 28f)
        }
    }
}
