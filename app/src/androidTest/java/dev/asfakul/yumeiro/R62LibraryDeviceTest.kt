/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasAnyChild
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.library.LibraryCategories
import dev.asfakul.yumeiro.library.LocalLibrary
import dev.asfakul.yumeiro.library.LocalTitleShelf
import dev.asfakul.yumeiro.player.PlayerSettings
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r62 item 28 (library), in the real app with a real device video (Movies/YumeiroTest) made one of My titles:
 *  a: hide a video in the title: it leaves the episode list and All videos, "Hidden · 1" lists it, Unhide brings it
 *     back (the file stays, nothing else changes).
 *  b: My titles has the same category tabs as saved titles (All, Favorites, Watching, Completed, ... + Edit); a
 *     long-press sets a title's categories (Favorites + Completed), and the tabs show it there and not under Watching.
 * Log tag R62LIB: RESULT_<x> PASS.
 */
@RunWith(AndroidJUnit4::class)
@org.junit.FixMethodOrder(org.junit.runners.MethodSorters.NAME_ASCENDING)
class R62LibraryDeviceTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private fun log(s: String) = Log.i("R62LIB", s)
    private fun has(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun wait(what: String, ms: Long = 30_000, cond: () -> Boolean) {
        val ok = runCatching { rule.waitUntil(ms) { cond() }; true }.getOrDefault(false)
        if (!ok) FirstRun.shot("r62_lib_${what.replace(' ', '_')}")
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", ok)
    }
    private fun tap(tag: String) = FirstRun.tapVisible(rule, tag)
    private var clip: Uri? = null
    private val clipItem get() = "video_item_" + ContentUris.parseId(clip!!)

    @Before fun setUp() {
        listOf("android.permission.READ_MEDIA_VIDEO", "android.permission.READ_EXTERNAL_STORAGE", "android.permission.POST_NOTIFICATIONS")
            .forEach { runCatching { inst.uiAutomation.grantRuntimePermission(ctx.packageName, it) } }
        clip = TestClip.put(ctx, NAME, asset = "yumeiro_test_clip.mp4")
        PlayerSettings.init(ctx)
        PlayerSettings.setShowDeviceVideos(ctx, true)
        PlayerSettings.setHideTitledVideos(ctx, true)
        LocalLibrary.init(ctx)
        LocalLibrary.titles.value.filter { !it.auto }.forEach { LocalLibrary.remove(ctx, it.id) }
        LibraryCategories.Store.ensureLoaded(ctx, LibraryCategories.Domain.VIDEO)
        catsBefore = LibraryCategories.Store.state(LibraryCategories.Domain.VIDEO).value
        LibraryCategories.Store.update(ctx, LibraryCategories.Domain.VIDEO) { it.restoreRemoved() }
        FirstRun.toTabs(rule)
    }
    private var catsBefore: LibraryCategories.Data? = null

    @After fun tearDown() {
        runCatching { PlayerSettings.setHideTitledVideos(ctx, true) }
        runCatching { LocalLibrary.titles.value.filter { !it.auto }.forEach { LocalLibrary.remove(ctx, it.id) } }
        clip?.let { TestClip.remove(ctx, it, NAME) }
        catsBefore?.let { b -> runCatching { LibraryCategories.Store.update(ctx, LibraryCategories.Domain.VIDEO) { b } } }
    }

    /** Videos → Device, All videos tab, with the clip scanned. */
    private fun openAllVideos() {
        wait("Videos tab") { FirstRun.hasNav(rule, "nav_tab_yumix") }
        tap("nav_tab_yumix")
        wait("video source switch", 20_000) { has("space_tile_device_videos") || has("yumix_logo") }
        if (!has("space_tile_device_videos")) tap("yumix_logo")
        wait("device source", 15_000) { has("space_tile_device_videos") }
        tap("space_tile_device_videos")
        wait("device page", 20_000) { has("video_screen_root") }
        tap("video_tab_0")
        rule.waitForIdle()
    }

    // MediaStore gives the clip as …/external_primary/…; the app's scan lists it as …/external/…: same id.
    private fun isClip(v: dev.asfakul.yumeiro.data.model.VideoItem) = v.id == ContentUris.parseId(clip!!).toString()
    private fun clipFolder(): String = LocalLibrary.deviceVideos.value.first { isClip(it) }.folderPath

    /** The clip in the app's scan (Scan again until it is there, as a person would). */
    private fun scanClip() {
        repeat(4) {
            if (has(clipItem)) return@repeat
            if (has("video_rescan_btn")) runCatching { tap("video_rescan_btn") }
            runCatching { rule.waitUntil(10_000) { has(clipItem) } }
        }
        wait("the clip in All videos before it is in a title", 30_000) { has(clipItem) }
        wait("the clip scanned", 10_000) { LocalLibrary.deviceVideos.value.any { isClip(it) } }
    }

    private fun myTitles() {
        // My titles is the sixth tab, off the edge of the tab row on a phone: scroll it in, as a person would.
        rule.onNode(hasAnyChild(hasTestTag("video_tab_0")) and hasScrollToIndexAction(), useUnmergedTree = true)
            .performScrollToNode(hasTestTag("video_tab_5"))
        tap("video_tab_5")
        wait("My titles", 15_000) { has("local_titles_grid") && has("lib_cat_video_all") }
    }

    private fun title(name: String) = LocalLibrary.titles.value.first { it.name == name }

    @Test fun a_hideAndUnhideAVideoInATitle() {
        openAllVideos()
        scanClip()
        LocalLibrary.create(ctx, "R62 Hide", folder = clipFolder())
        myTitles()
        FirstRun.tapVisible(rule, "local_title_card")
        wait("title page with its episode", 15_000) { has("local_episode") && !has("local_title_hidden") }
        tap("local_episode_hide")
        wait("the episode leaves the list", 10_000) { !has("local_episode") && has("local_title_hidden") }
        assertTrue("hidden is kept", title("R62 Hide").hidden.size == 1)
        assertTrue("the file stays", LocalLibrary.deviceVideos.value.any { isClip(it) })
        tap("local_title_hidden")
        wait("the Hidden view lists it", 10_000) { has("local_hidden_episode") }
        FirstRun.shot("r62_lib_hidden")
        tap("local_episode_unhide")
        wait("back in the episode list", 10_000) { has("local_episode") && !has("local_hidden_episode") && !has("local_title_hidden") }
        assertTrue("unhidden is kept", title("R62 Hide").hidden.isEmpty())
        log("RESULT_A PASS")
    }

    @Test fun b_myTitlesUseTheLibraryCategoryTabs() {
        openAllVideos()
        scanClip()
        LocalLibrary.create(ctx, "R62 Sections", folder = clipFolder())
        myTitles()
        for (t in listOf("lib_cat_video_fav", "lib_cat_video_watching", "lib_cat_video_completed", "lib_cat_video_edit")) {
            wait("tab $t", 10_000) { has(t) }
        }
        tap("lib_cat_video_completed")
        wait("Completed is empty first", 10_000) { has("lib_cat_empty") && !has("local_title_card") }
        tap("lib_cat_video_all")
        wait("the title on All", 10_000) { has("local_title_card") }
        rule.onAllNodesWithTag("local_title_card", true)[0].performTouchInput { longClick() }
        wait("Set categories", 10_000) { has("lib_cat_pick_sheet") }
        tap("lib_cat_pick_fav")
        tap("lib_cat_pick_completed")
        tap("lib_cat_pick_save")
        wait("saved", 10_000) { !has("lib_cat_pick_sheet") && title("R62 Sections").favorite }
        val key = LocalTitleShelf.categoryKey(title("R62 Sections"))
        assertTrue("Completed kept for $key", "completed" in LibraryCategories.Store.state(LibraryCategories.Domain.VIDEO).value.of(key))
        tap("lib_cat_video_completed")
        wait("under Completed", 10_000) { has("local_title_card") && !has("lib_cat_empty") }
        tap("lib_cat_video_fav")
        wait("under Favorites", 10_000) { has("local_title_card") && !has("lib_cat_empty") }
        tap("lib_cat_video_watching")
        wait("not under Watching", 10_000) { has("lib_cat_empty") && !has("local_title_card") }
        FirstRun.shot("r62_lib_sections")
        log("RESULT_B PASS")
    }

    companion object { const val NAME = "yumeiro_r62_lib_clip.mp4" }
}
