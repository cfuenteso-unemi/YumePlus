/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r37

import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.data.model.StorageStats
import dev.asfakul.yumeiro.library.LibraryCategories
import dev.asfakul.yumeiro.online.OnlineBookmarks
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.profiles.Profiles
import dev.asfakul.yumeiro.security.Privacy
import dev.asfakul.yumeiro.sources.manga.MangaItem
import dev.asfakul.yumeiro.sources.manga.MangaLibrary
import dev.asfakul.yumeiro.ui.navigation.NavPrefs
import dev.asfakul.yumeiro.ui.screens.library.LibraryScreen
import dev.asfakul.yumeiro.ui.screens.library.LibraryTools
import dev.asfakul.yumeiro.ui.screens.library.ReadingPage
import dev.asfakul.yumeiro.ui.screens.library.ShelfLayout
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * r37 Group A on screen: item 4 (Your activity is a Library tool, not a page card), item 5 (no manga / novels on
 * the Library's Video tab), item 6 (no My List bar link) and item 7 (categories on Library and Reading).
 */
@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class LibraryGroupUiTest {
    @get:Rule val rule = createComposeRule()
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun hasText(t: String) = rule.onAllNodesWithText(t, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun click(tag: String) { rule.onAllNodesWithTag(tag, true).onFirst().performClick(); rule.waitForIdle() }
    private fun longPress(tag: String) { rule.onAllNodesWithTag(tag, true).onFirst().performTouchInput { longClick() }; rule.waitForIdle() }
    private val show = OnlineItem("Cat Show", "yu://cat-show", "Api", null)
    private var statsOpened = false

    @Before fun seed() {
        Privacy.setIncognito(ctx, false); Profiles.resetForTests(ctx)
        ctx.getSharedPreferences("shelf_layout", Context.MODE_PRIVATE).edit().clear().commit(); ShelfLayout.resetForTests()
        LibraryCategories.Domain.entries.forEach { java.io.File(ctx.filesDir, it.file).delete() }
        java.io.File(ctx.filesDir, "library_categories_reading.json").delete()
        LibraryCategories.Store.resetForTests()
        OnlineBookmarks.unloadForTests(); java.io.File(ctx.filesDir, "online_bookmarks.json").delete()
        OnlineBookmarks.save(ctx, show, OnlineBookmarks.Status.PLAN)
        MangaLibrary.unloadForTests(); java.io.File(ctx.filesDir, "manga/library.json").delete(); MangaLibrary.load(ctx)
        MangaLibrary.toggleSaved(ctx, MangaItem("yu_m", "yum://cat", "Cat Manga", null))
    }

    private fun library() = rule.setContent {
        MTPlayerTheme {
            LibraryScreen(
                stats = StorageStats(), playlists = emptyList(), allTracks = emptyList(), recentlyPlayed = emptyList(), mostPlayed = emptyList(),
                currentPlayingTrack = null, onCreatePlaylist = {}, onRenamePlaylist = { _, _ -> }, onDeletePlaylist = {}, onRemoveTrackFromPlaylist = { _, _ -> },
                onReorderPlaylist = { _, _, _ -> }, onTrackClick = { _, _ -> }, onToggleFavorite = {}, onNavigateToMusic = {}, onNavigateToSettings = {},
                onTrackOptionsClick = {}, onOpenStats = { statsOpened = true },
            )
        }
    }

    @Test fun item4_yourActivityIsALibraryTool() {
        library(); rule.waitForIdle()
        assertFalse("no activity card on the page", has("lib_stats_entry"))
        LibraryTools.ask(); rule.waitForIdle()
        assertTrue(has("library_tools_sheet") && has("lib_sc_activity"))
        click("lib_sc_activity"); rule.waitForIdle()
        assertTrue(statsOpened)
    }

    @Test fun item5_mangaIsNotOnTheVideoLibrary() {
        library(); rule.waitForIdle()
        assertTrue(hasText("Cat Show"))
        assertFalse("manga stays on Reading", hasText("Cat Manga") || has("lib_shelf_reading"))
    }

    @Test fun item6_myListIsNotANavigationLink() {
        assertNull(NavPrefs.Shortcut.of("mylist"))
        assertFalse(NavPrefs.Shortcut.offered().any { it.id == "mylist" })
        ctx.getSharedPreferences("yu_nav", Context.MODE_PRIVATE).edit().putString("shortcuts", "mylist,telegram")
            .putString("order", "videos,shortcut:mylist,shortcut:telegram").commit()
        NavPrefs.unloadForTests(); NavPrefs.init(ctx)
        assertEquals("a saved My List link is dropped, the rest kept", listOf("telegram"), NavPrefs.config.value.shortcuts.map { it.id })
        assertFalse(NavPrefs.config.value.routes.any { it.endsWith("mylist") })
        NavPrefs.unloadForTests(); ctx.getSharedPreferences("yu_nav", Context.MODE_PRIVATE).edit().clear().commit()
    }

    // The category tabs scroll sideways; a wide window shows all six defaults without scrolling.
    @Config(qualifiers = "w1000dp-h900dp")
    @Test fun item7_libraryCategoriesTabsPickAndEdit() {
        library(); rule.waitForIdle()
        if (!has("lib_cat_video")) dev.asfakul.yumeiro.testutil.TreeDump.print(rule, "item7 library")
        assertTrue(has("lib_cat_video") && has("lib_cat_video_all") && has("lib_cat_video_planning") && has("lib_cat_video_fav"))
        // Long-press: move the title from Planning to Watch to Completed and Favorites.
        longPress("lib_shelf_title")
        assertTrue(has("lib_cat_pick_sheet"))
        click("lib_cat_pick_completed"); click("lib_cat_pick_fav"); click("lib_cat_pick_save")
        val b = OnlineBookmarks.get(show.api, show.url)!!
        assertEquals(OnlineBookmarks.Status.COMPLETED, b.status); assertTrue(b.favorite)
        click("lib_cat_video_completed"); assertTrue(hasText("Cat Show"))
        click("lib_cat_video_dropped"); assertTrue(has("lib_cat_empty")); assertFalse(hasText("Cat Show"))
        // Edit: a new category, a duplicate refused, then rename and delete.
        click("lib_cat_video_edit"); assertTrue(has("lib_cat_edit_sheet"))
        click("lib_cat_new"); rule.onAllNodesWithTag("lib_cat_name_input", true).onFirst().performTextInput("Rewatch"); click("lib_cat_name_ok")
        assertTrue(has("lib_cat_row_c1"))
        click("lib_cat_new"); rule.onAllNodesWithTag("lib_cat_name_input", true).onFirst().performTextInput("rewatch"); rule.waitForIdle()
        assertTrue("duplicate name", has("lib_cat_name_problem"))
        rule.onAllNodesWithText("Cancel", useUnmergedTree = true).onFirst().performClick(); rule.waitForIdle()
        click("lib_cat_up_c1")
        val d = LibraryCategories.Store.state(LibraryCategories.Domain.VIDEO).value
        assertEquals("c1", d.categories[d.categories.size - 2].id)
        click("lib_cat_delete_c1"); click("lib_cat_delete_ok")
        assertFalse(LibraryCategories.Store.state(LibraryCategories.Domain.VIDEO).value.categories.any { it.id == "c1" })
        assertFalse("defaults have no delete", has("lib_cat_delete_fav"))
    }

    // The category tabs scroll sideways; a wide window shows all six defaults without scrolling.
    @Config(qualifiers = "w1000dp-h900dp")
    @Test fun item7_readingHasItsOwnCategories() {
        rule.setContent { MTPlayerTheme { ReadingPage(onOpenManga = {}, onOpenMangaSources = {}, onResumeManga = null, onOpenNovel = {}, onOpenNovelSources = {}, onResumeNovel = null) } }
        rule.waitForIdle()
        if (!has("lib_cat_manga")) dev.asfakul.yumeiro.testutil.TreeDump.print(rule, "item7 reading")
        assertTrue(has("lib_cat_manga") && has("lib_cat_manga_planning"))
        assertTrue("Reading labels", hasText("Plan to Read · 0"))
        longPress("reading_manga_cover"); click("lib_cat_pick_watching"); click("lib_cat_pick_save")
        assertEquals(setOf("watching"), LibraryCategories.Store.state(LibraryCategories.Domain.MANGA).value.of("m:yu_m|yum://cat"))
        click("lib_cat_manga_watching"); assertTrue(hasText("Cat Manga"))
        click("lib_cat_manga_dropped"); assertTrue(has("lib_cat_empty"))
        assertTrue("Library's set is untouched", LibraryCategories.Store.state(LibraryCategories.Domain.VIDEO).value.members.isEmpty())
    }
}
