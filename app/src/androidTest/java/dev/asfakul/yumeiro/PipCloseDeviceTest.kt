/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.player.PlayerSettings
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r52 PIP-CLOSE-1 (owner report, 13 Dec 2026): a video goes to picture-in-picture (Home, or Back), the person closes the
 * PiP window, and with Background play off the video keeps playing in the background until Yumeiro is removed from
 * Recents. Real app, real clip, real system PiP window, closed with the system's own Close button when it can be found
 * (otherwise the same system call through the shell). Phones; TV PiP closing is in MANUAL_TESTS. Log tag YuPipClose.
 */
@RunWith(AndroidJUnit4::class)
@org.junit.FixMethodOrder(org.junit.runners.MethodSorters.NAME_ASCENDING)
class PipCloseDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val device get() = UiDevice.getInstance(inst)
    private fun log(s: String) = Log.i("YuPipClose", s)
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun hasText(t: String) = rule.onAllNodesWithText(t, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(what: String, ms: Long, cond: () -> Boolean) {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) { if (cond()) return; Thread.sleep(200) }
        FirstRun.shot("pipclose_missing_${what.replace(' ', '_')}")
        throw AssertionError("$what (after ${ms}ms) · playback=${PlaybackDiagnostics.state.value}")
    }
    private fun inPip(): Boolean { var p = false; inst.runOnMainSync { p = Build.VERSION.SDK_INT >= 24 && rule.activity.isInPictureInPictureMode }; return p }
    private fun playing(): Boolean? { var p: Boolean? = null; inst.runOnMainSync { PlaybackSession.playerForTest?.let { p = it.isPlaying || it.playWhenReady } }; return p }

    private var clip: Uri? = null

    @Before fun setUp() {
        org.junit.Assume.assumeTrue("PiP from Android 8 (app design)", Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
        org.junit.Assume.assumeTrue("no PiP on this device", ctx.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE))
        org.junit.Assume.assumeTrue("phones: TV PiP closing is a manual check (MANUAL_TESTS)", !Edition.isTv)
        listOf("android.permission.READ_MEDIA_VIDEO", "android.permission.READ_EXTERNAL_STORAGE", "android.permission.POST_NOTIFICATIONS")
            .forEach { runCatching { inst.uiAutomation.grantRuntimePermission(ctx.packageName, it) } }
        PlayerSettings.setBackgroundPlay(ctx, false)
        PlayerSettings.setAutoPip(ctx, true)
        clip = TestClip.put(ctx, NAME)
        FirstRun.toTabs(rule)
        PlaybackDiagnostics.reset("")
    }

    @After fun tearDown() {
        runCatching { inst.runOnMainSync { PlaybackSession.releaseNow() } }
        clip?.let { u -> TestClip.remove(ctx, u, NAME) }
    }

    private fun openClip() {
        rule.waitUntil(30_000) { FirstRun.hasNav(rule, "nav_tab_yumix") }
        FirstRun.tapVisible(rule, "nav_tab_yumix")
        rule.waitUntil(20_000) { has("space_tile_device_videos") || has("yumix_logo") }
        if (!has("space_tile_device_videos")) FirstRun.tapVisible(rule, "yumix_logo")
        rule.waitUntil(15_000) { has("space_tile_device_videos") }
        FirstRun.tapVisible(rule, "space_tile_device_videos")
        val title = NAME.substringBeforeLast('.')
        repeat(4) {
            if (hasText(title)) return@repeat
            if (hasText("YumeiroTest")) runCatching { rule.onAllNodesWithText("YumeiroTest", substring = true)[0].performClick() }
            else if (has("video_rescan_btn")) runCatching { FirstRun.tapVisible(rule, "video_rescan_btn") }
            runCatching { rule.waitUntil(10_000) { hasText(title) || hasText("YumeiroTest") } }
        }
        rule.waitUntil(30_000) { hasText(title) }
        FirstRun.openClip(rule, title)
        rule.waitUntil(45_000) { PlaybackDiagnostics.state.value.firstFrame }
        inst.runOnMainSync { PlaybackSession.playerForTest?.repeatMode = androidx.media3.common.Player.REPEAT_MODE_ONE }
    }

    /** Closes the system PiP window the way a person does: tap it for its menu, then the system's Close (X). */
    private fun closePip() {
        val win = device.findObject(By.pkg(ctx.packageName))
        val b = win?.visibleBounds
        log("pip window bounds=$b")
        if (b != null) {
            device.click(b.centerX(), b.centerY())
            val close = device.wait(Until.findObject(By.res("com.android.systemui", "dismiss")), 4_000)
                ?: device.findObject(By.desc(java.util.regex.Pattern.compile("(?i)close|dismiss")))
            if (close != null) { log("closing with the system Close button (${close.resourceName} '${close.contentDescription}')"); close.click(); return }
        }
        // The same system call SystemUI's Close makes (remove the pinned root task), when its menu can't be found.
        val list = FirstRun.shell("am stack list")
        val id = Regex("""RootTask id=(\d+)[^\n]*pinned""").find(list)?.groupValues?.get(1)
            ?: Regex("""taskId=(\d+)[^\n]*${Regex.escape(ctx.packageName)}""").find(list)?.groupValues?.get(1)
        log("closing through the shell, pinned root task=$id")
        assertTrue("found the PiP window to close: ${list.take(600)}", id != null)
        FirstRun.shell("am stack remove $id")
    }

    private fun closeAndCheck(how: String) {
        waitFor("picture-in-picture after $how", 15_000) { inPip() }
        Thread.sleep(1_500)
        assertTrue("plays in PiP", playing() == true)
        closePip()
        waitFor("PiP closed", 15_000) { !inPip() }
        Thread.sleep(3_000)
        val p = playing()
        log("after closing PiP ($how): playing=$p state=${rule.activity.lifecycle.currentState}")
        FirstRun.shot("pipclose_after_$how")
        assertTrue("video still playing in the background after PiP was closed (Background play off)", p != true)
        log("PIPCLOSE_${how.uppercase()}_RESULT PASS")
    }

    @Test fun a_homeThenClosePipStopsPlayback() {
        openClip()
        FirstRun.shell("input keyevent 3")
        closeAndCheck("home")
    }

    @Test fun b_backThenClosePipStopsPlayback() {
        openClip()
        FirstRun.shell("input keyevent 4")
        Thread.sleep(1_500)
        // Back goes to PiP when the setting says so, else to the floating player; Home then makes that PiP.
        if (!inPip()) FirstRun.shell("input keyevent 3")
        closeAndCheck("back")
    }

    private companion object { const val NAME = "yumeiro_test_clip.mp4" }
}
