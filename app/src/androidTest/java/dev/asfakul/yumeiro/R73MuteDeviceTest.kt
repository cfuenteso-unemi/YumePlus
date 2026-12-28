/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.media3.common.Player
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.player.PlayerSettings
import dev.asfakul.yumeiro.player.PlayerSettings.StartOrientation
import dev.asfakul.yumeiro.player.VideoPrefs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r73 item 51 (StreamLah #36): the player's Mute button and the size of the player controls.
 *  a. Settings → Player → Player controls lists Mute (hidden until added), it can be shown, and the size row offers
 *     100 / 115 / 130 %;
 *  b. in the full-screen player the Mute button silences the real player (volume 0) and shows Unmute;
 *  c. the next video (the player is opened again) stays muted until Unmute is pressed;
 *  d. at 130 % the Mute button is drawn 1.3 times as wide as at 100 %.
 * The player's volume is read from the real Media3 player. Log tag R73MU: R73MU_RESULT <part> PASS, RESULT PASS.
 */
@RunWith(AndroidJUnit4::class)
class R73MuteDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private var clip: Uri? = null
    private var was = StartOrientation.PORTRAIT
    private var wasOrder: List<VideoPrefs.Control> = emptyList()
    private var wasHidden: Set<VideoPrefs.Control> = emptySet()
    private val title get() = NAME.substringBeforeLast('.')

    private fun log(s: String) = Log.i("R73MU", s)
    private fun has(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun hasText(t: String) = rule.onAllNodesWithText(t, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun hasDesc(d: String) = runCatching { rule.onAllNodesWithContentDescription(d, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun wait(what: String, ms: Long = 30_000, cond: () -> Boolean) {
        val ok = runCatching { rule.waitUntil(ms) { cond() }; true }.getOrDefault(false)
        if (!ok) FirstRun.shot("r73mu_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · playback=${PlaybackDiagnostics.state.value} · ${FirstRun.onScreen(rule)}", ok)
    }
    private fun tap(tag: String) {
        val n = rule.onAllNodesWithTag(tag, true)[0]
        runCatching { n.performScrollTo() }
        if (Edition.isTv) n.performSemanticsAction(SemanticsActions.OnClick) else n.performClick()
        rule.waitForIdle()
    }

    /** The player on screen, read through the sleep timer's hold on it (the same player the Mute button acts on). */
    private fun player(): Player? = runCatching {
        val f = Class.forName("dev.asfakul.yumeiro.player.VideoSleepTimer").getDeclaredField("player").apply { isAccessible = true }
        f.get(null) as? Player
    }.getOrNull()
    private fun volume(): Float = rule.runOnUiThread { player()?.volume ?: -1f }

    @Before fun setUp() {
        FirstRun.grant()
        listOf("android.permission.READ_MEDIA_VIDEO", "android.permission.READ_EXTERNAL_STORAGE", "android.permission.POST_NOTIFICATIONS")
            .forEach { runCatching { inst.uiAutomation.grantRuntimePermission(ctx.packageName, it) } }
        VideoPrefs.init(ctx)
        wasOrder = VideoPrefs.controls.value; wasHidden = VideoPrefs.hidden.value
        was = PlayerSettings.startOrientation.value
        // Full screen from the start: the Mute button sits in the row under the seek bar there.
        PlayerSettings.setStartOrientation(ctx, StartOrientation.LANDSCAPE)
        clip = TestClip.put(ctx, NAME, "yumeiro_test_clip.mp4")
        FirstRun.toTabs(rule)
        FirstRun.dismissPrompts(rule)
    }

    @After fun tearDown() {
        runCatching { rule.runOnUiThread { PlaybackSession.releaseNow() } }
        PlayerSettings.setStartOrientation(ctx, was)
        runCatching { VideoPrefs.setControls(ctx, wasOrder, wasHidden) }
        clip?.let { TestClip.remove(ctx, it, NAME) }
    }

    private fun openSettingsControls() {
        FirstRun.toTabs(rule)
        FirstRun.openSettingsCategory(rule, "player")
        wait("Player page", 15_000) { has("settings_page_player") }
        FirstRun.scrollTo(rule, "qa_control_mute")
        wait("Mute in Player controls", 10_000) { has("qa_control_mute") }
    }

    private fun openClip() {
        PlaybackDiagnostics.reset("")
        // On TV one Back from a Settings page lands on Settings home, which has no tab bar (run 51585560081).
        repeat(4) { if (!FirstRun.hasNav(rule, "nav_tab_yumix")) { FirstRun.shell("input keyevent 4"); Thread.sleep(700); runCatching { rule.waitForIdle() } } }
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
        rule.waitForIdle()
    }

    /** Shows the controls (they hide after a few seconds) and waits for the Mute button. */
    private fun muteButton() {
        repeat(3) {
            if (has("video_mute_btn")) return
            if (Edition.isTv) FirstRun.shell("input keyevent 23")
            else runCatching { rule.onAllNodesWithTag("video_player_root", true)[0].performTouchInput { click(center) } }
            runCatching { rule.waitUntil(4_000) { has("video_mute_btn") } }
        }
        wait("the Mute button in the player", 5_000) { has("video_mute_btn") }
    }

    private fun muteWidth(): Float = rule.onAllNodesWithTag("video_mute_btn", true).fetchSemanticsNodes()[0].boundsInRoot.width

    private fun shutPlayer() {
        rule.runOnUiThread { PlaybackSession.releaseNow() }
        runCatching { rule.runOnUiThread { androidx.lifecycle.ViewModelProvider(rule.activity)[dev.asfakul.yumeiro.ui.viewmodel.MainViewModel::class.java].closeVideoPlayer() } }
        val gone = runCatching { rule.waitUntil(10_000) { !has("video_player_root") && !has("video_floating_player") }; true }.getOrDefault(false)
        if (!gone) { FirstRun.shell("input keyevent 4"); runCatching { rule.waitUntil(5_000) { !has("video_player_root") && !has("video_floating_player") } } }
        rule.waitForIdle()
        FirstRun.toTabs(rule)
    }

    @Test fun muteButtonAndControlSize() {
        wait("tabs") { FirstRun.hasNav(rule, "nav_tab_yumix") }

        // a. Settings: Mute is listed, can be shown; the size row has three sizes.
        openSettingsControls()
        if (VideoPrefs.hidden.value.any { it.name == "MUTE" }) tap("qa_control_toggle_mute")
        wait("Mute shown", 5_000) { VideoPrefs.hidden.value.none { it.name == "MUTE" } }
        FirstRun.scrollTo(rule, "qa_control_scale")
        listOf(100, 115, 130).forEach { p -> wait("size $p %", 5_000) { has("qa_control_scale_$p") } }
        tap("qa_control_scale_100")
        assertEquals("100 % saved", 100, ctx.getSharedPreferences("yu_video_prefs", 0).getInt("control_scale", -1))
        log("R73MU_RESULT settings PASS")
        FirstRun.shell("input keyevent 4"); rule.waitForIdle()

        // b. Mute silences the real player and lights up as Unmute.
        openClip()
        muteButton()
        val w100 = muteWidth()
        assertEquals("sound on before", 1f, volume(), 0.01f)
        tap("video_mute_btn")
        wait("the player is silent", 5_000) { volume() == 0f }
        wait("the button says Unmute", 5_000) { hasDesc("Unmute") }
        log("R73MU_RESULT mute PASS volume=${volume()} w100=$w100")
        shutPlayer()

        // d (setting). 130 %.
        openSettingsControls()
        FirstRun.scrollTo(rule, "qa_control_scale")
        tap("qa_control_scale_130")
        assertEquals("130 % saved", 130, ctx.getSharedPreferences("yu_video_prefs", 0).getInt("control_scale", -1))
        FirstRun.shell("input keyevent 4"); rule.waitForIdle()

        // c. The next video stays muted.
        openClip()
        wait("the next video starts muted", 5_000) { volume() == 0f }
        muteButton()
        assertTrue("still Unmute on the next video", hasDesc("Unmute"))
        log("R73MU_RESULT next PASS")

        // d. Bigger controls.
        val w130 = muteWidth()
        log("R73MU_CASE size w100=$w100 w130=$w130 ratio=${w130 / w100}")
        assertEquals("130 % draws the button 1.3 times as wide", 1.3f, w130 / w100, 0.06f)
        log("R73MU_RESULT size PASS")

        // Unmute gives the sound back.
        tap("video_mute_btn")
        wait("sound back", 5_000) { volume() == 1f }
        wait("the button says Mute", 5_000) { hasDesc("Mute") && !hasDesc("Unmute") }
        log("R73MU_RESULT unmute PASS")
        shutPlayer()
        runCatching {
            openSettingsControls(); FirstRun.scrollTo(rule, "qa_control_scale"); tap("qa_control_scale_100")
        }
        log("RESULT PASS")
    }

    private companion object {
        const val NAME = "yumeiro_r73mu_clip.mp4"
    }
}
