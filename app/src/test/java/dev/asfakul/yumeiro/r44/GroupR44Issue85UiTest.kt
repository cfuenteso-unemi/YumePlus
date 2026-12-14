/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r44

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.data.model.StorageStats
import dev.asfakul.yumeiro.library.LibraryCategories
import dev.asfakul.yumeiro.online.OnlineBookmarks
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.profiles.Profiles
import dev.asfakul.yumeiro.security.Privacy
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.manga.MangaDetails
import dev.asfakul.yumeiro.sources.manga.MangaImage
import dev.asfakul.yumeiro.sources.manga.MangaItem
import dev.asfakul.yumeiro.sources.manga.MangaLibrary
import dev.asfakul.yumeiro.sources.manga.MangaListPage
import dev.asfakul.yumeiro.sources.manga.MangaPageRef
import dev.asfakul.yumeiro.sources.manga.MangaProvider
import dev.asfakul.yumeiro.ui.screens.library.LibraryScreen
import dev.asfakul.yumeiro.ui.screens.library.ShelfLayout
import dev.asfakul.yumeiro.ui.screens.manga.MangaHomeScreen
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** r44 issue #85 on screen: All / default categories removable and restorable; long-press a manga to save it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w1000dp-h900dp")
class GroupR44Issue85UiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun click(tag: String) { rule.onAllNodesWithTag(tag, true).onFirst().performClick(); rule.waitForIdle() }
    private fun longPress(tag: String) { rule.onAllNodesWithTag(tag, true).onFirst().performTouchInput { longClick() }; rule.waitForIdle() }

    private val fake = object : MangaProvider {
        override val id = "yu_test_r44_85"
        override val name = "AAA r44 test source"
        override val lang = "en"
        override val ecosystem = "test"
        override val nsfw = false
        override val supportsLatest = false
        override val baseUrl: String? = null
        override suspend fun popular(page: Int) = MangaListPage(listOf(MangaItem(id, "yu85://t/1", "Yu85 Title", null)), false)
        override suspend fun latest(page: Int) = MangaListPage(emptyList(), false)
        override suspend fun search(query: String, page: Int) = MangaListPage(emptyList(), false)
        override suspend fun details(url: String) = MangaDetails(id, url, "Yu85", null)
        override suspend fun chapters(url: String) = emptyList<dev.asfakul.yumeiro.sources.manga.MangaChapter>()
        override suspend fun pages(chapterUrl: String) = emptyList<MangaPageRef>()
        override suspend fun image(page: MangaPageRef) = MangaImage(ByteArray(0), null)
    }

    @Before fun seed() {
        Privacy.setIncognito(ctx, false); Profiles.resetForTests(ctx)
        ctx.getSharedPreferences("shelf_layout", Context.MODE_PRIVATE).edit().clear().commit(); ShelfLayout.resetForTests()
        LibraryCategories.Domain.entries.forEach { java.io.File(ctx.filesDir, it.file).delete() }
        java.io.File(ctx.filesDir, "library_categories_reading.json").delete()
        LibraryCategories.Store.resetForTests()
        OnlineBookmarks.unloadForTests(); java.io.File(ctx.filesDir, "online_bookmarks.json").delete()
        OnlineBookmarks.save(ctx, OnlineItem("Cat Show", "yu://cat-show", "Api", null), OnlineBookmarks.Status.PLAN)
        MangaLibrary.unloadForTests(); java.io.File(ctx.filesDir, "manga/library.json").delete(); MangaLibrary.load(ctx)
    }

    @After fun tearDown() { SourceHub.remove("yu_test_r44_85_bridge") }

    @Test fun allAndDefaultCategoriesCanBeRemovedAndBroughtBack() {
        rule.setContent {
            MTPlayerTheme {
                LibraryScreen(
                    stats = StorageStats(), playlists = emptyList(), allTracks = emptyList(), recentlyPlayed = emptyList(), mostPlayed = emptyList(),
                    currentPlayingTrack = null, onCreatePlaylist = {}, onRenamePlaylist = { _, _ -> }, onDeletePlaylist = {}, onRemoveTrackFromPlaylist = { _, _ -> },
                    onReorderPlaylist = { _, _, _ -> }, onTrackClick = { _, _ -> }, onToggleFavorite = {}, onNavigateToMusic = {}, onNavigateToSettings = {},
                    onTrackOptionsClick = {}, onOpenStats = {},
                )
            }
        }
        rule.waitForIdle()
        assertTrue(has("lib_cat_video_all") && has("lib_cat_video_fav"))
        click("lib_cat_video_edit")
        click("lib_cat_remove_all"); click("lib_cat_remove_ok")
        click("lib_cat_remove_fav"); click("lib_cat_remove_ok")
        assertFalse("All is off the tabs", has("lib_cat_video_all"))
        assertFalse("Favorites is off the tabs", has("lib_cat_video_fav"))
        assertTrue("the title is still saved", OnlineBookmarks.get("Api", "yu://cat-show") != null)
        assertTrue(has("lib_cat_restore"))
        click("lib_cat_restore")
        assertTrue("both come back", has("lib_cat_video_all") && has("lib_cat_video_fav"))
    }

    @Test fun longPressInBrowseSavesTheMangaToReading() {
        ctx.getSharedPreferences("manga_home", 0).edit().putString("source", fake.id).commit()
        SourceHub.publishManga("yu_test_r44_85_bridge", listOf(fake))
        rule.setContent { MTPlayerTheme { MangaHomeScreen(onBack = {}, onOpenTitle = {}, onOpenSources = {}) } }
        rule.waitUntil(10_000) { rule.mainClock.advanceTimeBy(100); has("manga_browse_yu85://t/1") }
        rule.mainClock.advanceTimeBy(1_000); rule.waitForIdle()
        longPress("manga_browse_yu85://t/1")
        assertTrue("saved", MangaLibrary.get(fake.id, "yu85://t/1")?.saved == true)
        longPress("manga_browse_yu85://t/1")
        assertTrue("a second long-press never removes it by itself", MangaLibrary.get(fake.id, "yu85://t/1")?.saved == true)
    }
}
