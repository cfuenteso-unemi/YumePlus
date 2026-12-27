/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.player.PipController
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.player.PlaybackSession
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r72 item 45 (StreamLah #20): the in-app miniplayer. A device clip is opened and minimised; the user browses with it
 * floating. Then, on a phone:
 *  1. dragged to the upper left part of the screen and let go, it snaps into the top-start corner;
 *  2. thrown off the side it sits on, it closes the player;
 *  3. the next video minimised floats in the corner chosen last;
 *  4. the device Home button still turns it into system picture-in-picture (where the device has PiP).
 * Log tag R72MINI: R72MINI_CASE / R72MINI_RESULT <part> PASS|SKIP, RESULT PASS.
 */
@RunWith(AndroidJUnit4::class)
class R72MiniPlayerDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private var clip: Uri? = null
    private val title get() = NAME.substringBeforeLast('.')

    private fun log(s: String) = Log.i("R72MINI", s)
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun hasText(t: String) = rule.onAllNodesWithText(t, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun bounds(tag: String): Rect? = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().firstOrNull()?.boundsInRoot
    private fun wait(what: String, ms: Long = 30_000, cond: () -> Boolean) {
        val ok = runCatching { rule.waitUntil(ms) { cond() }; true }.getOrDefault(false)
        if (!ok) FirstRun.shot("r72mini_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · playback=${PlaybackDiagnostics.state.value} · ${FirstRun.onScreen(rule)}", ok)
    }

    @Before fun setUp() {
        listOf("android.permission.READ_MEDIA_VIDEO", "android.permission.READ_EXTERNAL_STORAGE", "android.permission.POST_NOTIFICATIONS")
            .forEach { runCatching { inst.uiAutomation.grantRuntimePermission(ctx.packageName, it) } }
        clip = TestClip.put(ctx, NAME, "yumeiro_test_clip.mp4")
        dev.asfakul.yumeiro.player.FloatingSnap.last = dev.asfakul.yumeiro.player.FloatingSnap.Corner.BOTTOM_END
        FirstRun.toTabs(rule)
    }

    @After fun tearDown() {
        runCatching { rule.runOnUiThread { PlaybackSession.releaseNow() } }
        clip?.let { TestClip.remove(ctx, it, NAME) }
    }

    private fun openAndMinimise() {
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
        var presses = 0
        while (presses < 3 && !has("floating_close")) {
            FirstRun.shell("input keyevent 4"); presses++
            runCatching { rule.waitUntil(4_000) { has("floating_close") } }
        }
        wait("floating player after back", 10_000) { has("floating_close") && has("video_floating_player") }
        rule.waitForIdle()
    }

    @Test fun miniplayerSnapsClosesRemembersAndGoesToPip() {
        wait("tabs") { FirstRun.hasNav(rule, "nav_tab_yumix") }
        if (Edition.isTv) { log("R72MINI_RESULT all SKIP tv (no touch; the TV keeps Back = full screen)"); return }
        openAndMinimise()
        val root = rule.onRoot().fetchSemanticsNode().boundsInRoot
        val density = ctx.resources.displayMetrics.density
        val start = bounds("video_floating_player")!!
        log("R72MINI_CASE root=$root start=$start")
        assertTrue("starts at the bottom end", start.center.x > root.width / 2 && start.center.y > root.height / 2)

        // 1. Drag to the upper left part (not into the corner) and let go slowly.
        val target = Offset(root.width * 0.45f, root.height * 0.35f)
        rule.onAllNodesWithTag("video_floating_player", true)[0].performTouchInput {
            swipe(center, center + (target - start.center), durationMillis = 1500)
        }
        rule.waitForIdle()
        Thread.sleep(900)
        rule.waitForIdle()
        val snapped = bounds("video_floating_player")!!
        log("R72MINI_CASE dropped near $target → $snapped")
        assertTrue("snapped into the top-start corner: $snapped", snapped.left <= 40 * density && snapped.top < root.height * 0.3f)
        assertTrue("still playing in the window", has("floating_close"))
        log("R72MINI_RESULT snap PASS")

        // 2. Thrown off the side it sits on: the player closes.
        rule.onAllNodesWithTag("video_floating_player", true)[0].performTouchInput {
            swipe(center, center - Offset(width * 0.9f, 0f), durationMillis = 60)
        }
        wait("a throw off the side closes the player", 8_000) { !has("video_floating_player") && !has("video_player_root") }
        log("R72MINI_RESULT fling PASS")

        // 3. The next video floats where the user put the last one.
        openAndMinimise()
        Thread.sleep(500)
        val again = bounds("video_floating_player")!!
        log("R72MINI_CASE next window $again")
        assertTrue("the next window opens in the corner chosen last: $again", again.left <= 40 * density && again.top < root.height * 0.3f)
        log("R72MINI_RESULT remember PASS")

        // 4. Home turns the floating player into system PiP.
        if (!PipController.isSupported(ctx)) {
            log("R72MINI_RESULT pip SKIP device has no picture-in-picture")
        } else {
            FirstRun.shell("input keyevent 3")
            val ok = runCatching { rule.waitUntil(10_000) { PipController.inPip.value }; true }.getOrDefault(false)
            log("R72MINI_CASE home → inPip=${PipController.inPip.value}")
            assertTrue("Home puts the floating player into system picture-in-picture", ok)
            log("R72MINI_RESULT pip PASS")
            FirstRun.shell("am start -n ${ctx.packageName}/dev.asfakul.yumeiro.MainActivity")
            runCatching { rule.waitUntil(10_000) { !PipController.inPip.value } }
        }
        log("RESULT PASS")
    }

    private companion object { const val NAME = "yumeiro_r72mini_clip.mp4" }
}
