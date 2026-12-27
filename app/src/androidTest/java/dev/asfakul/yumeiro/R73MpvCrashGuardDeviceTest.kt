/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.net.Uri
import android.util.Log
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.data.model.VideoItem
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.player.VideoPrefs
import dev.asfakul.yumeiro.player.mpv.MpvPlayer
import dev.asfakul.yumeiro.ui.viewmodel.MainViewModel
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Item 70 (spec C): a native crash inside libmpv must not become a crash loop.
 *  a. The app died while mpv had this video loaded (the marker file another process left, as a crash leaves it):
 *     with Player engine = mpv the same video now plays on Media3, with a picture.
 *  b. A normal mpv run keeps the marker (this process id + address) only while the video is loaded; it is gone once
 *     the player is released, so a normal close never moves a video off mpv.
 * The test only touches files and the real player screen (it compiles on code without the guard: fail-before).
 * Log tag R73MG; "R73MG PASS".
 */
@RunWith(AndroidJUnit4::class)
class R73MpvCrashGuardDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    // v2 rule: composition runs on a StandardTestDispatcher, so an effect resuming from withContext(IO) is queued back
    // to the main thread. The v1 rule's unconfined dispatcher applied a frame on the IO worker in fail-before run
    // 51684339043 (TreeMap NPE in DepthSortedSet; https://issuetracker.google.com/issues/254115946). Test-only.
    @get:Rule(order = 1) val rule = createAndroidComposeRule<MainActivity>()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private val marker get() = File(ctx.filesDir, "mpv_playing")
    private fun log(s: String) = Log.i("R73MG", s)

    private fun enginePlayer(): Pair<Boolean, Long> {
        var r = false to 0L
        inst.runOnMainSync { val p = PlaybackSession.enginePlayerForTest; r = (p is MpvPlayer) to (p?.currentPosition ?: 0L) }
        return r
    }

    /** Plays [f] on the real player screen until it shows a picture past 2 s; returns (on mpv, line). Leaves it open. */
    private fun play(f: File): Pair<Boolean?, String> {
        val item = VideoItem(id = "r73mg-${f.name}", title = f.name, durationMs = 6_000L, uri = Uri.fromFile(f).toString(), playbackPositionMs = 0L)
        rule.runOnUiThread { ViewModelProvider(rule.activity)[MainViewModel::class.java].playVideo(item) }
        fun done(): Boolean { val st = PlaybackDiagnostics.state.value; return st.uri.contains(f.name) && st.firstFrame && enginePlayer().second >= 2_000 }
        // Only a timeout is an expected outcome; any other error (a composition error caught by the rule) fails the test.
        try { rule.waitUntil(60_000) { done() } } catch (e: ComposeTimeoutException) { log("wait timed out: ${e.message}") }
        val st = PlaybackDiagnostics.state.value
        val (mpv, pos) = enginePlayer()
        return (if (done()) mpv else null) to "frame=${st.firstFrame} pos=$pos onMpv=$mpv err=${st.error}"
    }

    private fun close() {
        rule.runOnUiThread { ViewModelProvider(rule.activity)[MainViewModel::class.java].closeVideoPlayer() }
        Thread.sleep(500)
        inst.runOnMainSync { PlaybackSession.releaseNow() }
        Thread.sleep(1_500) // release runs on mpv's native thread
    }

    @After fun restore() { VideoPrefs.setEngine(ctx, VideoPrefs.Engine.AUTO); marker.delete() }

    @Test fun mpvCrashDoesNotLoop() {
        FirstRun.toTabs(rule)
        val dir = File(ctx.getExternalFilesDir(null), "r73mg").apply { mkdirs() }
        val crashed = File(dir, "crashed_on_mpv.mp4").apply { writeBytes(inst.context.assets.open("yumeiro_test_clip.mp4").use { it.readBytes() }) }
        val normal = File(dir, "normal_on_mpv.mp4").apply { writeBytes(inst.context.assets.open("yumeiro_test_clip.mp4").use { it.readBytes() }) }
        val fails = mutableListOf<String>()
        VideoPrefs.setEngine(ctx, VideoPrefs.Engine.MPV)

        // a. What a process that died inside mpv leaves behind: its process id (not ours) and the address.
        marker.writeText("999999\n${Uri.fromFile(crashed)}")
        // The user is told once, through the app's own message (watched while the video opens).
        val notice = ctx.getString(dev.asfakul.yumeiro.R.string.mpv_crashed_fallback)
        val seen = java.util.concurrent.atomic.AtomicBoolean(false)
        val watching = java.util.concurrent.atomic.AtomicBoolean(true)
        val watcher = Thread {
            while (watching.get()) {
                if (dev.asfakul.yumeiro.ui.components.AppMessages.current.value?.text == notice) seen.set(true)
                Thread.sleep(50)
            }
        }.apply { start() }
        val (aMpv, aLine) = play(crashed)
        watching.set(false); watcher.join(1_000)
        log("a: $aLine notice=${seen.get()}")
        if (aMpv != false) fails += "a: the video that crashed mpv did not play on Media3 ($aLine)"
        if (!seen.get()) fails += "a: no message told the user why the video plays on the built-in player"
        close()

        // b. A normal mpv run: the marker names this process while the video is loaded, and is gone after release.
        val (bMpv, bLine) = play(normal)
        val during = runCatching { marker.readLines() }.getOrDefault(emptyList())
        log("b: $bLine marker=$during")
        if (bMpv != true) fails += "b: Player engine = mpv did not play a normal video on mpv ($bLine)"
        if (during.getOrNull(0) != android.os.Process.myPid().toString() || during.getOrNull(1)?.contains(normal.name) != true) {
            fails += "b: no marker with this process and address while mpv plays ($during)"
        }
        close()
        // Release closes libmpv on its own thread: give it up to 10 s, and log how long it took.
        val t0 = android.os.SystemClock.uptimeMillis()
        while (marker.exists() && android.os.SystemClock.uptimeMillis() - t0 < 10_000) Thread.sleep(100)
        log("b: marker gone ${!marker.exists()} after ${android.os.SystemClock.uptimeMillis() - t0} ms past close()")
        if (marker.exists()) fails += "b: marker still there 10 s after release (${marker.readText()})"

        crashed.delete(); normal.delete()
        log("R73MG ${if (fails.isEmpty()) "PASS" else "FAIL $fails"}")
        assertTrue(fails.toString(), fails.isEmpty())
    }
}
