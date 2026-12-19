/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.net.Uri
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import dev.asfakul.yumeiro.data.model.VideoItem
import dev.asfakul.yumeiro.online.download.DownloadSettings
import dev.asfakul.yumeiro.online.download.OnlineDownloads
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.player.PlaybackTimings
import dev.asfakul.yumeiro.ui.screens.downloads.DownloadsNav
import dev.asfakul.yumeiro.ui.viewmodel.MainViewModel
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r62 item 28a (owner: "a downloaded video still shows loading, and seeking to another timestamp takes time").
 *
 * Measured as a person feels it, with real input (UiAutomation taps, not Compose test actions that first wait for
 * the app to be idle): from the finger leaving the glass to the first picture at the new place, rendered by the
 * player ([PlaybackTimings], render time taken on the playback thread). The file is the r57 720p H.264 + AAC asset
 * with a key frame every 10 s, saved as a finished download.
 *  a) opened from Downloads (as a person does): tap on the episode → first frame < [START_MS];
 *     then double-tap forward, forward, back: each jump → first frame at the new place < [SEEK_MS].
 *  b) opened over the home tabs (the r58 case: Yumix drew under the full-screen player): same bars.
 * r63: no Compose test rule. Its test clock moves the app's frames only while the test syncs with it, so the
 * first frame waited on the harness (run 50492197160: YuStall kind=harness at the player's effects, start 2.1 s
 * in-app while the decoders were ready 0.4 s after open). The app now runs on the real frame clock
 * (ActivityScenario) and is driven the way a person drives it: UiAutomator finds the rows by their text and the
 * taps are real touch events.
 * The start bar is the app's own part: tap → first frame minus the time the platform spent setting up the decoders
 * (PlaybackTimings.decoderInitMs, ExoPlayer's decoder-initialized events), which no app code runs in and which on the
 * emulators' goldfish codecs alone is 0.2-0.5 s. The full time is logged next to it.
 * The spinner time (what was seen as "loading") is logged. Markers: R62PLAY <case> ... and R62PLAY_RESULT PASS|FAIL.
 */
@RunWith(AndroidJUnit4::class)
@org.junit.FixMethodOrder(org.junit.runners.MethodSorters.NAME_ASCENDING)
class R62OfflinePlayDeviceTest {
    @get:Rule val hang = HangDumpRule()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private val device by lazy { UiDevice.getInstance(inst) }
    private var scenario: ActivityScenario<MainActivity>? = null
    private fun log(s: String) = Log.i("R62PLAY", s)

    private val item = OnlineDownloads.Item(
        "r62-offline-1", "R62 Offline Show", "R62Api", "u-r62", "Episode 1", null, emptyMap(), "", false, emptyMap(), "Ep 1.mp4",
        status = OnlineDownloads.Status.DONE, bytes = 4096, total = 4096, kind = OnlineDownloads.Kind.EPISODE, folder = "R62 Offline Show", order = 0,
        finishedAt = System.currentTimeMillis() - 60_000, quality = "720p",
    )
    private var before: List<OnlineDownloads.Item> = emptyList()
    private var tipsBefore = true

    /** Plain polling: with no test rule the app keeps its own frame clock, so nothing here holds it back. */
    private fun wait(what: String, ms: Long = 30_000, cond: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + ms
        while (SystemClock.uptimeMillis() < end) { if (runCatching(cond).getOrDefault(false)) return; SystemClock.sleep(50) }
        assertTrue("$what (after ${ms}ms)", runCatching(cond).getOrDefault(false))
    }
    private fun pause(ms: Long) = SystemClock.sleep(ms)
    private fun onMain(block: (MainActivity) -> Unit) { scenario!!.onActivity { block(it) } }
    private fun vm(a: MainActivity) = ViewModelProvider(a)[MainViewModel::class.java]
    private fun position(): Long { var p = -1L; inst.runOnMainSync { p = PlaybackSession.playerForTest?.currentPosition ?: -1L }; return p }
    private fun playerUp(): Boolean = PlaybackSession.playerForTest != null

    @Before fun setUp() {
        FirstRun.grant()
        runCatching { dev.asfakul.yumeiro.notify.ReliabilityGuide.markPrompted(ctx) }
        // The welcome guide counts as answered, as after a person's first run (FirstRun.toTabs taps Skip).
        dev.asfakul.yumeiro.ui.screens.extras.SetupGuide.close(ctx)
        DownloadSettings.init(ctx); OnlineDownloads.ensureLoaded(ctx)
        tipsBefore = DownloadSettings.showTips.value; DownloadSettings.setShowTips(ctx, false)
        before = OnlineDownloads.items.value
        val out = OnlineDownloads.fileOf(ctx, item)
        out.parentFile?.mkdirs()
        inst.context.assets.open("r57_longgop720.mp4").use { i -> out.outputStream().use { i.copyTo(it) } }
        OnlineDownloads.setItemsForTest(ctx, listOf(item.copy(bytes = out.length(), total = out.length())))
        scenario = ActivityScenario.launch(MainActivity::class.java)
        dev.asfakul.yumeiro.online.OnboardingGate.release()
        FirstRun.touchMode()
        wait("the app on screen", 30_000) { device.hasObject(By.pkg(ctx.packageName).depth(0)) }
        pause(4_000) // the start settles, as a person looks at Home before going anywhere
    }

    @After fun tearDown() {
        runCatching { onMain { a -> runCatching { vm(a).closeVideoPlayer() }; PlaybackSession.releaseNow() } }
        runCatching { scenario?.close() }
        runCatching { OnlineDownloads.removeFiles(OnlineDownloads.fileOf(ctx, item)) }
        OnlineDownloads.setItemsForTest(ctx, before)
        DownloadSettings.setShowTips(ctx, tipsBefore)
    }

    /** Uptime → elapsedRealtime (PlaybackTimings' clock). */
    private fun toRealtime(uptime: Long) = uptime + (SystemClock.elapsedRealtime() - SystemClock.uptimeMillis())

    /** One real tap; returns the up event's time (elapsedRealtime). Not synchronous: a busy app gets it late, as a finger's. */
    private fun tap(x: Float, y: Float): Long {
        val down = SystemClock.uptimeMillis()
        inject(MotionEvent.obtain(down, down, MotionEvent.ACTION_DOWN, x, y, 0))
        Thread.sleep(40)
        val up = SystemClock.uptimeMillis()
        inject(MotionEvent.obtain(down, up, MotionEvent.ACTION_UP, x, y, 0))
        return toRealtime(up)
    }

    private fun inject(e: MotionEvent) {
        e.source = InputDevice.SOURCE_TOUCHSCREEN
        inst.uiAutomation.injectInputEvent(e, false)
        e.recycle()
    }

    private fun tapText(text: String): Long {
        val o = device.findObject(By.text(text)) ?: throw AssertionError("'$text' not on screen")
        val r = o.visibleBounds
        return tap(r.exactCenterX(), r.exactCenterY())
    }

    /** A double tap at [fx] of the screen's width, half way down (the player is full screen). */
    private fun doubleTap(fx: Float): Long {
        val x = device.displayWidth * fx; val y = device.displayHeight * 0.5f
        tap(x, y)
        Thread.sleep(70)
        return tap(x, y)
    }

    private data class Jump(val case: String, val ms: Long, val pos: Long)

    /** A double tap at [fx] of the player's width; the time to the first frame of the seek it made. */
    private fun jump(case: String, fx: Float): Jump {
        val n = PlaybackTimings.finishedSeeks.size
        val from = position()
        val t = doubleTap(fx)
        val end = SystemClock.uptimeMillis() + 15_000
        while (SystemClock.uptimeMillis() < end && PlaybackTimings.finishedSeeks.size <= n) SystemClock.sleep(20)
        val s = PlaybackTimings.finishedSeeks.getOrNull(n)
        val ms = if (s == null) -1L else s.frameAt - t
        val pos = position()
        log("R62PLAY $case ms=$ms player=${s?.ms} from=$from to=${s?.toMs} pos=$pos spinner=${PlaybackTimings.spinnerTotalMs}ms/${PlaybackTimings.spinnerShows}")
        return Jump(case, ms, pos)
    }

    private fun jumps(prefix: String): List<Pair<String, Boolean>> {
        val out = ArrayList<Pair<String, Boolean>>()
        for ((case, fx) in listOf("$prefix-fwd1" to 0.85f, "$prefix-fwd2" to 0.85f, "$prefix-back" to 0.15f)) {
            var j = jump(case, fx)
            // A double tap lost to the input pipeline (no seek at all) is made once more; a slow seek is not retried.
            if (j.ms < 0L) { log("R62PLAY $case no seek, once more"); j = jump(case, fx) }
            out += case to (j.ms in 0..SEEK_MS)
            pause(1_200)
        }
        return out
    }

    private fun finish(name: String, results: List<Pair<String, Boolean>>) {
        val ok = results.all { it.second }
        log("R62PLAY_RESULT $name ${if (ok) "PASS" else "FAIL"} $results spinner=${PlaybackTimings.spinnerTotalMs}ms/${PlaybackTimings.spinnerShows}")
        assertTrue("item 28a $name: $results", ok)
    }

    @Test fun a_fromDownloadsStartsAndSeeksAtOnce() {
        onMain { PlaybackSession.releaseNow(); PlaybackTimings.opened() }
        onMain { DownloadsNav.open() }
        wait("show folder", 20_000) { device.hasObject(By.text("R62 Offline Show")) || device.hasObject(By.text("Episode 1")) }
        if (!device.hasObject(By.text("Episode 1"))) { tapText("R62 Offline Show") }
        wait("episode row", 15_000) { device.hasObject(By.text("Episode 1")) }
        pause(1_500) // the page settles, as a person reads it before tapping
        val t = tapText("Episode 1")
        wait("first frame", 30_000) { PlaybackTimings.firstFrameAt > 0L }
        val start = PlaybackTimings.firstFrameAt - t
        val ownMs = start - PlaybackTimings.decoderInitMs
        log("R62PLAY a-start ms=$start player=${PlaybackTimings.startMs} decoders=${PlaybackTimings.decoderInitMs} app=$ownMs")
        wait("player shown", 10_000) { playerUp() }
        pause(1_500)
        finish("a", listOf("a-start" to (ownMs in 0..START_MS)) + jumps("a"))
    }

    @Test fun b_overHomeTabsStartsAndSeeksAtOnce() {
        onMain { PlaybackSession.releaseNow(); PlaybackTimings.opened() }
        pause(1_500)
        val file = OnlineDownloads.fileOf(ctx, item)
        val v = VideoItem(id = "r62-play", title = "R62 play", durationMs = 40_000L, uri = Uri.fromFile(file).toString(), playbackPositionMs = 0L)
        var t = 0L
        onMain { a -> t = SystemClock.elapsedRealtime(); vm(a).playVideo(v) }
        wait("first frame", 30_000) { PlaybackTimings.firstFrameAt > 0L }
        val start = PlaybackTimings.firstFrameAt - t
        val ownMs = start - PlaybackTimings.decoderInitMs
        log("R62PLAY b-start ms=$start player=${PlaybackTimings.startMs} decoders=${PlaybackTimings.decoderInitMs} app=$ownMs")
        wait("player shown", 10_000) { playerUp() }
        pause(1_500)
        finish("b", listOf("b-start" to (ownMs in 0..START_MS)) + jumps("b"))
    }

    private companion object {
        const val START_MS = 500L
        const val SEEK_MS = 500L
    }
}
