/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.player.PlayerSettings
import dev.asfakul.yumeiro.player.PlayerSettings.StartOrientation
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r72 item 49 (StreamLah #32): Settings → Player → "Player opens in" Portrait / Landscape / Match the video.
 *  a. the choice is made in Settings (radio rows) and saved;
 *  b. Match the video: the wide test clip opens in full screen landscape by itself;
 *  c. Portrait: the same clip opens in the normal layout;
 *  d. Landscape: it opens in full screen (the old switch, still kept for older settings).
 * Phone only (the TV player is always full screen). Log tag R72ORI: R72ORI_RESULT <part> PASS, RESULT PASS.
 */
@RunWith(AndroidJUnit4::class)
class R72OrientationDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private var clip: Uri? = null
    private var was = StartOrientation.PORTRAIT
    private val title get() = NAME.substringBeforeLast('.')

    private fun log(s: String) = Log.i("R72ORI", s)
    private fun has(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun hasText(t: String) = rule.onAllNodesWithText(t, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun wait(what: String, ms: Long = 30_000, cond: () -> Boolean) {
        val ok = runCatching { rule.waitUntil(ms) { cond() }; true }.getOrDefault(false)
        if (!ok) FirstRun.shot("r72ori_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · playback=${PlaybackDiagnostics.state.value} · ${FirstRun.onScreen(rule)}", ok)
    }

    @Before fun setUp() {
        listOf("android.permission.READ_MEDIA_VIDEO", "android.permission.READ_EXTERNAL_STORAGE", "android.permission.POST_NOTIFICATIONS")
            .forEach { runCatching { inst.uiAutomation.grantRuntimePermission(ctx.packageName, it) } }
        was = PlayerSettings.startOrientation.value
        PlayerSettings.setStartOrientation(ctx, StartOrientation.PORTRAIT)
        clip = TestClip.put(ctx, NAME, "yumeiro_test_clip.mp4")
        FirstRun.toTabs(rule)
        FirstRun.dismissPrompts(rule)
    }

    @After fun tearDown() {
        runCatching { rule.runOnUiThread { PlaybackSession.releaseNow() } }
        PlayerSettings.setStartOrientation(ctx, was)
        clip?.let { TestClip.remove(ctx, it, NAME) }
    }

    private fun openClip() {
        PlaybackDiagnostics.reset("")
        FirstRun.tapVisible(rule, "nav_tab_yumix")
        wait("video source switch", 20_000) { has("space_tile_device_videos") || has("yumix_logo") }
        if (!has("space_tile_device_videos")) FirstRun.tapVisible(rule, "yumix_logo")
        wait("device source", 15_000) { has("space_tile_device_videos") }
        FirstRun.tapVisible(rule, "space_tile_device_videos")
        repeat(4) {
            if (hasText(title)) return@repeat
            if (hasText("YumeiroTest")) runCatching { rule.onAllNodesWithText("YumeiroTest", substring = true)[0].performClick() }
            else if (has("video_rescan_btn")) runCatching { FirstRun.tapVisible(rule, "video_rescan_btn") }
            runCatching { rule.waitUntil(10_000) { hasText(title) || hasText("YumeiroTest") } }
        }
        wait("the clip in Videos → Device") { hasText(title) }
        FirstRun.openClip(rule, title)
        wait("first frame", 45_000) { PlaybackDiagnostics.state.value.firstFrame }
        Thread.sleep(2_500) // time for the size to be known and any switch to happen
        rule.waitForIdle()
    }

    /** Closes the player as the app does and waits for it to go (blind Back presses raced the close animation and,
     *  once the player was gone, the next Back left the app: run 51527632087). */
    private fun shutPlayer() {
        rule.runOnUiThread { PlaybackSession.releaseNow() }
        runCatching { rule.runOnUiThread { androidx.lifecycle.ViewModelProvider(rule.activity)[dev.asfakul.yumeiro.ui.viewmodel.MainViewModel::class.java].closeVideoPlayer() } }
        val gone = runCatching { rule.waitUntil(10_000) { !has("video_player_root") && !has("video_floating_player") }; true }.getOrDefault(false)
        if (!gone) { FirstRun.shell("input keyevent 4"); runCatching { rule.waitUntil(5_000) { !has("video_player_root") && !has("video_floating_player") } } }
        rule.waitForIdle()
        FirstRun.toTabs(rule)
    }
    private fun closePlayer() = shutPlayer()

    @Test fun playerOpensInTheChosenOrientation() {
        wait("tabs") { FirstRun.hasNav(rule, "nav_tab_yumix") }
        if (Edition.isTv) { log("R72ORI_RESULT all SKIP tv (the TV player is always full screen)"); return }

        // a. Settings → Player: three radio rows, the choice is saved.
        FirstRun.openSettingsCategory(rule, "player")
        wait("Player page", 15_000) { has("settings_page_player") }
        listOf("portrait", "landscape", "video").forEach { o ->
            wait("row $o", 10_000) { has("start_orientation_$o") }
        }
        rule.onAllNodesWithTag("start_orientation_video", true)[0].performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(StartOrientation.VIDEO, PlayerSettings.startOrientation.value)
        assertEquals("saved", "VIDEO", ctx.getSharedPreferences("mt_player", 0).getString("start_orientation", null))
        assertFalse("the old switch is gone", has("toggle_start_fullscreen"))
        log("R72ORI_RESULT settings PASS")
        FirstRun.shell("input keyevent 4"); rule.waitForIdle()
        FirstRun.toTabs(rule)

        // b. Match the video: the wide clip goes full screen by itself.
        openClip()
        val f = PlaybackDiagnostics.state.value
        log("R72ORI_CASE match playback=$f fullscreen=${has("video_fullscreen_on")}")
        wait("a wide clip opens full screen with Match the video", 10_000) { has("video_fullscreen_on") }
        log("R72ORI_RESULT match PASS")
        closePlayer()

        // c. Portrait: stays in the normal layout.
        PlayerSettings.setStartOrientation(ctx, StartOrientation.PORTRAIT)
        openClip()
        log("R72ORI_CASE portrait fullscreen=${has("video_fullscreen_on")}")
        assertFalse("Portrait keeps the normal layout · ${FirstRun.onScreen(rule)}", has("video_fullscreen_on"))
        log("R72ORI_RESULT portrait PASS")
        closePlayer()

        // d. Landscape: full screen from the start.
        PlayerSettings.setStartOrientation(ctx, StartOrientation.LANDSCAPE)
        assertTrue("Landscape is the old start-full-screen rule", PlayerSettings.startFullscreen.value)
        openClip()
        wait("Landscape opens full screen", 10_000) { has("video_fullscreen_on") }
        log("R72ORI_RESULT landscape PASS")
        closePlayer()
        log("RESULT PASS")
    }

    private companion object {
        const val NAME = "yumeiro_r72ori_clip.mp4"
    }
}
