/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.library.LocalLibrary
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.player.PlayerSettings
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Issue #91 (local library) and its comment, through the real UI on the shared test clip in Movies/YumeiroTest:
 *  a: Videos → Device → Folders → "Make this folder a title" opens the title page with the clip as an episode; Play shows a frame.
 *  b: the title renamed to a real show, "Find details" searches AniList live and the picked match fills the plot; Remove title
 *     asks first and leaves the video file in place.
 *  c: Settings → Video → "Show device videos" off: the Device page only shows the note and My titles.
 *  d: phone only, "Start in full screen" on: the clip opens straight in the full-screen player.
 * Log tag YuR48Lib; R48LIB_<x>_RESULT PASS lines are the evidence.
 */
@RunWith(AndroidJUnit4::class)
@org.junit.FixMethodOrder(org.junit.runners.MethodSorters.NAME_ASCENDING)
class GroupR48LocalLibraryDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val inst get() = InstrumentationRegistry.getInstrumentation()

    private fun log(s: String) = Log.i("YuR48Lib", s)
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun hasText(t: String) = rule.onAllNodesWithText(t, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun wait(what: String, ms: Long = 30_000, cond: () -> Boolean) {
        val ok = runCatching { rule.waitUntil(ms) { cond() }; true }.getOrDefault(false)
        if (!ok) FirstRun.shot("r48lib_${what.replace(' ', '_')}")
        assertTrue("$what (after ${ms}ms) · playback=${PlaybackDiagnostics.state.value} · ${FirstRun.onScreen(rule)}", ok)
    }
    private fun tap(tag: String) = FirstRun.tapVisible(rule, tag)
    private var clip: Uri? = null

    @Before fun setUp() {
        listOf("android.permission.READ_MEDIA_VIDEO", "android.permission.READ_EXTERNAL_STORAGE", "android.permission.POST_NOTIFICATIONS")
            .forEach { runCatching { inst.uiAutomation.grantRuntimePermission(ctx.packageName, it) } }
        clip = TestClip.put(ctx, NAME, asset = "yumeiro_test_clip.mp4")
        PlayerSettings.setShowDeviceVideos(ctx, true)
        PlayerSettings.setStartFullscreen(ctx, false)
        rule.runOnUiThread { PlaybackSession.releaseNow() }
        FirstRun.toTabs(rule)
        PlaybackDiagnostics.reset("")
    }

    @After fun tearDown() {
        runCatching { rule.runOnUiThread { PlaybackSession.releaseNow() } }
        runCatching { PlayerSettings.setShowDeviceVideos(ctx, true) }
        runCatching { PlayerSettings.setStartFullscreen(ctx, false) }
        runCatching { LocalLibrary.titles.value.filter { !it.auto }.forEach { LocalLibrary.remove(ctx, it.id) } }
        clip?.let { TestClip.remove(ctx, it, NAME) }
    }

    /** Videos → Device. */
    private fun openDevice() {
        wait("Videos tab") { FirstRun.hasNav(rule, "nav_tab_yumix") }
        tap("nav_tab_yumix")
        wait("video source switch", 20_000) { has("space_tile_device_videos") || has("yumix_logo") }
        if (!has("space_tile_device_videos")) tap("yumix_logo")
        wait("device source", 15_000) { has("space_tile_device_videos") }
        tap("space_tile_device_videos")
        wait("device page", 20_000) { has("video_screen_root") }
    }

    private fun tagStarts(p: String) = SemanticsMatcher("testTag starts with $p") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith(p) == true }

    /** Videos → Device → Folders → the YumeiroTest folder's "Make this folder a title" → the title page. */
    private fun makeTitle() {
        openDevice()
        tap("video_tab_1")
        val card = tagStarts("video_folder_") and hasAnyDescendant(hasText("YumeiroTest", substring = true))
        repeat(4) {
            if (rule.onAllNodes(card, true).fetchSemanticsNodes().isNotEmpty()) return@repeat
            if (has("video_rescan_btn")) runCatching { tap("video_rescan_btn") }
            runCatching { rule.waitUntil(10_000) { rule.onAllNodes(card, true).fetchSemanticsNodes().isNotEmpty() } }
        }
        wait("YumeiroTest folder card", 30_000) { rule.onAllNodes(card, true).fetchSemanticsNodes().isNotEmpty() }
        val id = rule.onAllNodes(card, true).fetchSemanticsNodes()[0].config[SemanticsProperties.TestTag].removePrefix("video_folder_")
        tap("folder_to_title_btn_$id")
        wait("title page", 20_000) { has("local_title") }
        wait("the clip as an episode", 20_000) { has("local_episode") }
    }

    @Test fun a_folderBecomesATitleAndPlays() {
        makeTitle()
        assertTrue("title is named after the folder · ${FirstRun.onScreen(rule)}", hasText("YumeiroTest"))
        assertTrue("stored", LocalLibrary.titles.value.any { it.name == "YumeiroTest" && it.folder?.endsWith("YumeiroTest") == true })
        tap("local_title_play")
        wait("first frame", 60_000) { PlaybackDiagnostics.state.value.firstFrame }
        log("R48LIB_A_RESULT PASS · title page, episode, playback")
    }

    @Test fun b_findDetailsFromAniListAndRemove() {
        makeTitle()
        // Q7 (issue #97): the title's actions are in its top-right menu.
        tap("local_title_menu")
        tap("local_title_rename")
        wait("rename sheet") { has("local_title_rename_sheet_field") }
        rule.onAllNodesWithTag("local_title_rename_sheet_field", true)[0].performTextReplacement("Frieren")
        tap("local_title_rename_sheet_save")
        wait("renamed", 10_000) { LocalLibrary.titles.value.any { it.name == "Frieren" } }
        tap("local_title_menu")
        tap("local_title_find")
        wait("find sheet") { has("local_find_go") }
        tap("local_find_go")
        wait("AniList answers", 60_000) { has("local_find_hit") || has("local_find_error") || has("local_find_none") }
        assertTrue("AniList found it · ${FirstRun.onScreen(rule)}", has("local_find_hit"))
        rule.onAllNodesWithTag("local_find_hit", true)[0].performClick()
        wait("plot from AniList", 20_000) { has("local_title_plot") }
        val t = LocalLibrary.titles.value.first { it.name == "Frieren" }
        assertTrue("AniList id and description saved: $t", t.anilistId != null && !t.description.isNullOrBlank())
        // Remove asks first, then goes; the clip stays.
        FirstRun.scrollTo(rule, "local_title_menu")
        tap("local_title_menu")
        tap("local_title_remove")
        wait("remove confirmation") { has("local_title_remove_ok") }
        tap("local_title_remove_ok")
        wait("title gone", 10_000) { LocalLibrary.titles.value.none { it.id == t.id } }
        val still = ctx.contentResolver.query(clip!!, null, null, null, null)?.use { it.count } ?: 0
        assertTrue("the video file stays", still == 1)
        log("R48LIB_B_RESULT PASS · AniList details saved (${t.anilistId}), removed, file kept")
    }

    @Test fun c_hidingDeviceVideosLeavesMyTitles() {
        PlayerSettings.setShowDeviceVideos(ctx, false)
        openDevice()
        wait("hidden note", 15_000) { has("device_videos_hidden_note") }
        assertTrue("no device tabs", !has("video_tab_0") && !has("video_tab_1"))
        assertTrue("My titles shown", has("local_titles_grid"))
        log("R48LIB_C_RESULT PASS · device videos hidden, My titles kept")
    }

    @Test fun d_startInFullScreen() {
        assumeFalse("TV always opens full screen", Edition.isTv)
        PlayerSettings.setStartFullscreen(ctx, true)
        openDevice()
        val title = NAME.substringBeforeLast('.')
        repeat(4) {
            if (hasText(title)) return@repeat
            if (hasText("YumeiroTest")) runCatching { rule.onAllNodesWithText("YumeiroTest", substring = true)[0].performClick() }
            else if (has("video_rescan_btn")) runCatching { tap("video_rescan_btn") }
            runCatching { rule.waitUntil(10_000) { hasText(title) || hasText("YumeiroTest") } }
        }
        wait("the clip", 30_000) { hasText(title) }
        FirstRun.openClip(rule, title)
        wait("first frame", 60_000) { PlaybackDiagnostics.state.value.firstFrame }
        wait("opened full screen", 15_000) { has("video_fullscreen_on") }
        log("R48LIB_D_RESULT PASS · opened in full screen")
    }

    companion object { const val NAME = "yumeiro_r48lib_clip.mp4" }
}
