/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.media.AudioManager
import android.net.Uri
import android.util.Log
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.ui.viewmodel.MainViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r73 item 55 (StreamLah #47): Settings › Player › "Swipe between episodes".
 *  a. the switch is in Player settings (on by default); a tap turns it off;
 *  b. off: in the full-screen vertical player a centre swipe up / down keeps the same video (the swipe up raises the volume);
 *  c. on again: a centre swipe moves to the other video of the queue (the old behaviour).
 * TV: the switch is not shown (no vertical mode on TV, ADR-056). Log tag R73SW: R73SW_RESULT <part> PASS, RESULT PASS.
 */
@RunWith(AndroidJUnit4::class)
class R73SwipeEpisodesDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val names = listOf("yumeiro_r73sw_a.mp4", "yumeiro_r73sw_b.mp4")
    private val clips = mutableListOf<Uri>()
    private var clingSetting: String? = null
    private var volumeWas = -1

    private fun log(s: String) = Log.i("R73SW", s)
    private fun has(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun hasText(t: String) = runCatching { rule.onAllNodesWithText(t, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun ok(ms: Long, cond: () -> Boolean) = runCatching { rule.waitUntil(ms) { runCatching { cond() }.getOrDefault(false) }; true }.getOrDefault(false)
    private fun wait(what: String, ms: Long = 30_000, cond: () -> Boolean) {
        val good = ok(ms, cond)
        if (!good) FirstRun.shot("r73sw_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · playback=${PlaybackDiagnostics.state.value} · ${FirstRun.onScreen(rule)}", good)
    }
    private fun <T> onPlayer(read: (androidx.media3.exoplayer.ExoPlayer) -> T): T? {
        var out: T? = null
        rule.runOnUiThread { PlaybackSession.playerForTest?.let { out = read(it) } }
        return out
    }
    private fun playingUri(): String? = onPlayer { it.currentMediaItem?.localConfiguration?.uri?.toString() }
    private fun vm() = ViewModelProvider(rule.activity)[MainViewModel::class.java]
    private val audio get() = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    /** PlayerSettings.setSwipeEpisodes by reflection: the test also runs on the code from before item 55. */
    private fun setSwipe(on: Boolean) = runCatching {
        val c = Class.forName("dev.asfakul.yumeiro.player.PlayerSettings")
        c.getMethod("setSwipeEpisodes", Context::class.java, Boolean::class.javaPrimitiveType).invoke(c.getField("INSTANCE").get(null), ctx, on)
    }.isSuccess

    @Before fun setUp() {
        clingSetting = FirstRun.shell("settings get secure immersive_mode_confirmations").trim()
        FirstRun.shell("settings put secure immersive_mode_confirmations confirmed")
        FirstRun.grant()
        listOf("android.permission.READ_MEDIA_VIDEO", "android.permission.READ_EXTERNAL_STORAGE")
            .forEach { runCatching { inst.uiAutomation.grantRuntimePermission(ctx.packageName, it) } }
        FeatureFlags.set(ctx, FeatureFlags.Flag.SHORTS_VERTICAL, true)
        FeatureFlags.set(ctx, FeatureFlags.Flag.VERTICAL_MODE, true)
        setSwipe(true)
        volumeWas = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        names.forEach { clips += TestClip.put(ctx, it, asset = "yumeiro_portrait_clip.mp4") }
        FirstRun.toTabs(rule)
        FirstRun.dismissPrompts(rule)
        PlaybackDiagnostics.reset("")
    }

    @After fun tearDown() {
        clingSetting?.let { v -> if (v.isEmpty() || v == "null") FirstRun.shell("settings delete secure immersive_mode_confirmations") else FirstRun.shell("settings put secure immersive_mode_confirmations $v") }
        runCatching { rule.runOnUiThread { PlaybackSession.releaseNow() } }
        clips.forEachIndexed { i, u -> TestClip.remove(ctx, u, names[i]) }
        setSwipe(true)
        if (volumeWas >= 0) runCatching { audio.setStreamVolume(AudioManager.STREAM_MUSIC, volumeWas, 0) }
        FeatureFlags.set(ctx, FeatureFlags.Flag.SHORTS_VERTICAL, FeatureFlags.Flag.SHORTS_VERTICAL.default)
        FeatureFlags.set(ctx, FeatureFlags.Flag.VERTICAL_MODE, FeatureFlags.Flag.VERTICAL_MODE.default)
    }

    private fun openFirstClip() {
        PlaybackDiagnostics.reset("")
        // Back out of the Settings page the switch is on (a sub-page hides the tab bar; run 51573162034).
        repeat(3) { if (has("subpage_back") && !FirstRun.hasNav(rule, "nav_tab_yumix")) { runCatching { FirstRun.tapVisible(rule, "subpage_back") }; rule.waitForIdle() } }
        FirstRun.toTabs(rule)
        wait("Videos tab") { FirstRun.hasNav(rule, "nav_tab_yumix") }
        FirstRun.tapVisible(rule, "nav_tab_yumix")
        wait("video source switch", 20_000) { has("space_tile_device_videos") || has("yumix_logo") }
        if (!has("space_tile_device_videos")) FirstRun.tapVisible(rule, "yumix_logo")
        wait("device source", 15_000) { has("space_tile_device_videos") }
        FirstRun.tapVisible(rule, "space_tile_device_videos")
        val title = names[0].substringBeforeLast('.')
        repeat(4) {
            if (hasText(title)) return@repeat
            if (hasText("YumeiroTest")) runCatching { rule.onAllNodesWithText("YumeiroTest", substring = true)[0].performTouchInput { click(center) } }
            else if (has("video_rescan_btn")) runCatching { FirstRun.tapVisible(rule, "video_rescan_btn") }
            ok(10_000) { hasText(title) || hasText("YumeiroTest") }
        }
        wait("the portrait clip in Videos → Device", 30_000) { hasText(title) }
        FirstRun.openClip(rule, title)
        wait("first frame of the portrait clip", 45_000) { PlaybackDiagnostics.state.value.firstFrame }
        onPlayer { it.repeatMode = androidx.media3.common.Player.REPEAT_MODE_ONE }
        wait("vertical mode on a portrait clip", 10_000) { has("video_vertical_mode") }
    }

    private fun swipeCentre(up: Boolean) {
        rule.onAllNodesWithTag("video_player_root", true)[0].performTouchInput {
            if (up) swipeUp(startY = height * 0.75f, endY = height * 0.25f, durationMillis = 250)
            else swipeDown(startY = height * 0.25f, endY = height * 0.75f, durationMillis = 250)
        }
    }

    @Test fun swipeBetweenEpisodesCanBeTurnedOff() {
        // a. the switch in Settings › Player
        FirstRun.openSettingsCategory(rule, "player")
        wait("Player page", 15_000) { has("settings_page_player") }
        if (Edition.isTv) {
            Thread.sleep(1_500)
            assertTrue("TV has no vertical mode, so no switch", !has("toggle_swipe_episodes"))
            log("R73SW_RESULT tv PASS (no switch)"); log("RESULT PASS"); return
        }
        FirstRun.scrollTo(rule, "toggle_swipe_episodes")
        wait("Swipe between episodes in Player settings", 10_000) { has("toggle_swipe_episodes") }
        FirstRun.tapVisible(rule, "toggle_swipe_episodes")
        Thread.sleep(600)
        val on = dev.asfakul.yumeiro.player.PlayerSettings.javaClass.getMethod("getSwipeEpisodes").invoke(dev.asfakul.yumeiro.player.PlayerSettings)
            .let { (it as kotlinx.coroutines.flow.StateFlow<*>).value }
        assertEquals("the switch turned it off", false, on)
        FirstRun.shot("r73sw_a_setting_off")
        log("R73SW_RESULT a PASS")

        // b. off: centre swipes keep the video
        openFirstClip()
        val firstUri = playingUri()
        val hasNext = vm().nextVideoInQueue() != null
        val hasPrev = vm().previousVideoInQueue() != null
        assertTrue("the second clip is in the queue", hasNext || hasPrev)
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, max / 3, 0)
        val v0 = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        swipeCentre(up = true)
        Thread.sleep(2_000)
        assertEquals("off: a centre swipe up changed the video", firstUri, playingUri())
        val v1 = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        log("volume $v0 -> $v1 (max $max)")
        assertTrue("off: the centre swipe up should raise the volume ($v0 -> $v1)", v1 > v0)
        swipeCentre(up = false)
        Thread.sleep(2_000)
        assertEquals("off: a centre swipe down changed the video", firstUri, playingUri())
        assertTrue("off: still in the vertical player", has("video_vertical_mode"))
        FirstRun.shot("r73sw_b_off_same_clip")
        log("R73SW_RESULT b PASS")

        // c. on again: the old behaviour
        assertTrue("turn it on", setSwipe(true))
        Thread.sleep(800)
        swipeCentre(up = hasNext)
        wait("on: a centre swipe moved to the other clip", 15_000) { playingUri() != null && playingUri() != firstUri }
        log("R73SW_RESULT c PASS now=${playingUri()}")
        log("RESULT PASS")
    }
}
