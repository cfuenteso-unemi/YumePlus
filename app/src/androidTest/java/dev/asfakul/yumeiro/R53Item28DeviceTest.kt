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
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.library.LocalLibrary
import dev.asfakul.yumeiro.player.PlayerSettings
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r53 item 28 (offline), in the real app with a real device video (Movies/YumeiroTest):
 *  a: once the clip's folder is one of My titles, Videos → All videos no longer lists the clip; Settings → Video →
 *     "Hide videos that are in My titles" off brings it back.
 *  b: My titles has All / Favourites / Watching; Favourites is empty until the title's heart is tapped, then shows it.
 * Log tag R53_I28: RESULT_<x> PASS.
 */
@RunWith(AndroidJUnit4::class)
@org.junit.FixMethodOrder(org.junit.runners.MethodSorters.NAME_ASCENDING)
class R53Item28DeviceTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private fun log(s: String) = Log.i("R53_I28", s)
    private fun has(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun wait(what: String, ms: Long = 30_000, cond: () -> Boolean) {
        val ok = runCatching { rule.waitUntil(ms) { cond() }; true }.getOrDefault(false)
        if (!ok) FirstRun.shot("r53_28_${what.replace(' ', '_')}")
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
        FirstRun.toTabs(rule)
    }

    @After fun tearDown() {
        runCatching { PlayerSettings.setHideTitledVideos(ctx, true) }
        runCatching { LocalLibrary.titles.value.filter { !it.auto }.forEach { LocalLibrary.remove(ctx, it.id) } }
        clip?.let { TestClip.remove(ctx, it, NAME) }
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

    @Test fun a_videosInTitlesLeaveAllVideos() {
        openAllVideos()
        scanClip()
        val folder = clipFolder()
        LocalLibrary.create(ctx, "R53 Hidden", folder = folder)
        wait("the clip leaves All videos once its folder is a title", 15_000) { !has(clipItem) }
        log("R_A hidden; empty view=${has("all_videos_in_titles")}")
        FirstRun.shot("r53_28a_hidden")
        PlayerSettings.setHideTitledVideos(ctx, false)
        wait("the clip is back with the setting off", 15_000) { has(clipItem) }
        log("RESULT_A PASS")
    }

    @Test fun b_myTitlesShelves() {
        openAllVideos()
        scanClip()
        LocalLibrary.create(ctx, "R53 Shelf", folder = clipFolder())
        // My titles is the sixth tab, off the edge of the tab row on a phone: scroll it in, as a person would.
        rule.onNode(hasAnyChild(hasTestTag("video_tab_0")) and hasScrollToIndexAction(), useUnmergedTree = true)
            .performScrollToNode(hasTestTag("video_tab_5"))
        tap("video_tab_5")
        wait("My titles", 15_000) { has("local_titles_grid") && has("lib_cat_video_all") }
        tap("lib_cat_video_fav")
        wait("Favourites is empty first", 10_000) { has("lib_cat_empty") && !has("local_title_card") }
        tap("lib_cat_video_all")
        wait("the title on All", 10_000) { has("local_title_card") }
        FirstRun.tapVisible(rule, "local_title_card")
        wait("title page", 15_000) { has("local_title_fav") }
        tap("local_title_fav")
        wait("marked favourite", 10_000) { LocalLibrary.titles.value.any { it.name == "R53 Shelf" && it.favorite } }
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        wait("back on My titles", 15_000) { has("lib_cat_video_fav") }
        tap("lib_cat_video_fav")
        wait("the favourite title shows under Favourites", 10_000) { has("local_title_card") && !has("lib_cat_empty") }
        FirstRun.shot("r53_28b_favourites")
        log("RESULT_B PASS")
    }

    companion object { const val NAME = "yumeiro_r53_28_clip.mp4" }
}
