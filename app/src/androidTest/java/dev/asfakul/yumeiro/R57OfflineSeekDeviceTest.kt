/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.ViewModelProvider
import androidx.media3.common.Player
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.data.model.VideoItem
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.player.PlaybackTimings
import dev.asfakul.yumeiro.ui.viewmodel.MainViewModel
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * r57 item 28a (owner: "a downloaded video still loads when I seek"), in the real player with a real downloaded-style
 * file: 720p H.264 + AAC, a key frame only every 10 s (what anime encodes and many HLS renditions use), normal MP4 with
 * a seek index (so no SeekRepair). Every jump goes through the player's own controls.
 *
 * For each jump the time from the seek call to the first frame rendered at the new place (the player's own record,
 * PlaybackTimings, the item 28a measure since r62) and how long the player sat in BUFFERING (= the spinner) are
 * measured; the player must also be READY at the new place. r77: the r58 measure started before the gesture, so it
 * also counted the test's tap, its wait for the controls and Compose's wait-for-idle (seconds on a loaded
 * software-GPU emulator: c-bar-37 4179 ms while the player's own seek -> first frame was 202 ms, api36 run
 * 52012606721); that total is still logged as total=<n>. r58: a saved file jumps to the nearest key frame (VLC / MX
 * Player default), so each jump must land on one (20 s, 30 s, 10 s here) and be READY within [EMULATOR_MS]. The
 * emulators decode in software (SwiftShader / goldfish codecs: 270–1500 ms per decoder flush in r58 runs), so the
 * 400 ms "instant" bar is checked on real hardware (MANUAL_TESTS M58-28a); the time is logged here. Markers: R57SEEK <case> ms=<n> buffering=<n> pos=<n> and R57SEEK_RESULT <case> PASS|FAIL.
 *  a) seek bar drag to 62 % (24.8 s, 4.8 s past the key frame at 20 s);
 *  b) double-tap forward (+10 s) from there;
 *  c) seek bar drag back to 37 % (14.8 s).
 */
@RunWith(AndroidJUnit4::class)
@org.junit.FixMethodOrder(org.junit.runners.MethodSorters.NAME_ASCENDING)
class R57OfflineSeekDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private fun log(s: String) = Log.i("R57SEEK", s)

    @After fun tearDown() {
        rule.runOnUiThread { runCatching { vm().closeVideoPlayer() } }
    }

    private fun vm() = ViewModelProvider(rule.activity)[MainViewModel::class.java]
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun position(): Long { var p = -1L; inst.runOnMainSync { p = PlaybackSession.playerForTest?.currentPosition ?: -1L }; return p }
    private fun state(): Int { var s = Player.STATE_IDLE; inst.runOnMainSync { s = PlaybackSession.playerForTest?.playbackState ?: Player.STATE_IDLE }; return s }

    private fun controlsUp() {
        if (has("video_seekbar")) return
        rule.onNodeWithTag("video_player_root", true).performClick()
        rule.waitUntil(10_000) { has("video_seekbar") }
    }

    /** Runs [jump], then waits until the player left the old place and is READY; returns (ms, buffering ms, position). */
    private fun measure(case: String, from: Long, jump: () -> Unit): Triple<Long, Long, Long> {
        val seeksBefore = PlaybackTimings.finishedSeeks.size
        val t0 = SystemClock.uptimeMillis()
        jump()
        var buffering = 0L
        // r62: counted from the end of the gesture (Compose's wait-for-idle inside jump() is not the spinner).
        var last = SystemClock.uptimeMillis()
        var readyAt = -1L
        var pos = from
        while (SystemClock.uptimeMillis() - t0 < 15_000) {
            val now = SystemClock.uptimeMillis()
            val s = state()
            pos = position()
            if (s == Player.STATE_BUFFERING) buffering += now - last
            last = now
            if (s == Player.STATE_READY && kotlin.math.abs(pos - from) > 2_500) { readyAt = now; break }
            Thread.sleep(10)
        }
        val total = if (readyAt < 0) -1L else readyAt - t0
        // The seek's own record lands when its first frame is rendered; no record (no frame) = -1 = FAIL.
        var seek: PlaybackTimings.Seek? = null
        if (readyAt >= 0) {
            val until = SystemClock.uptimeMillis() + 3_000
            while (seek == null && SystemClock.uptimeMillis() < until) {
                seek = PlaybackTimings.finishedSeeks.drop(seeksBefore).lastOrNull()
                if (seek == null) Thread.sleep(20)
            }
        }
        val ms = seek?.ms ?: -1L
        log("R57SEEK $case ms=$ms buffering=$buffering pos=$pos from=$from total=$total seek=${seek?.fromMs}->${seek?.toMs}")
        return Triple(ms, buffering, pos)
    }

    private fun check(case: String, r: Triple<Long, Long, Long>, range: LongRange) {
        val ok = r.first in 0..EMULATOR_MS && r.third in range
        log("R57SEEK_RESULT $case ${if (ok) "PASS" else "FAIL"} ms=${r.first} buffering=${r.second} pos=${r.third}")
        assertTrue("item 28a $case: jump took ${r.first} ms (buffering ${r.second} ms), landed at ${r.third} (want $range)", ok)
    }

    @Test fun a_downloadedFileSeeksAtOnce() {
        FirstRun.toTabs(rule)
        val dir = File(ctx.getExternalFilesDir(null), "r57seek").apply { mkdirs() }
        val f = File(dir, "longgop_${System.currentTimeMillis()}.mp4")
        inst.context.assets.open("r57_longgop720.mp4").use { i -> f.outputStream().use { i.copyTo(it) } }
        val item = VideoItem(id = "r57-seek", title = "Seek test", durationMs = 40_000L, uri = Uri.fromFile(f).toString(), playbackPositionMs = 0L)
        PlaybackDiagnostics.reset("")
        rule.runOnUiThread { vm().playVideo(item) }
        rule.waitUntil(60_000) { PlaybackDiagnostics.state.value.firstFrame }
        rule.waitUntil(10_000) { has("video_player_root") }
        Thread.sleep(2_000)
        val results = ArrayList<Pair<String, Boolean>>()
        fun step(case: String, range: LongRange, jump: () -> Unit) {
            var r = measure(case, position(), jump)
            // r58 api33-lowram: under a 1 s GC pause the two taps of a double tap arrived as one (YuGesture logged a
            // single press) and the video just played on: no spinner, not in range. That gesture is made once more
            // (a lost gesture, not a slow jump); a slow or wrong jump still fails.
            if (r.second == 0L && r.third !in range) {
                log("R57SEEK $case gesture not taken (played on to ${r.third}), once more")
                r = measure(case, position(), jump)
            }
            results += case to runCatching { check(case, r, range) }.isSuccess
            Thread.sleep(1_500)
        }
        step("a-bar-62", 19_500L..21_000L) {
            controlsUp()
            rule.onAllNodesWithTag("video_seekbar", true)[0].performSemanticsAction(SemanticsActions.SetProgress) { it(0.62f) }
        }
        step("b-double-tap-forward", 29_000L..32_000L) {
            rule.onNodeWithTag("video_player_root", true).performTouchInput { doubleClick(Offset(width * 0.85f, height * 0.5f)) }
        }
        step("c-bar-37", 9_500L..11_000L) {
            controlsUp()
            rule.onAllNodesWithTag("video_seekbar", true)[0].performSemanticsAction(SemanticsActions.SetProgress) { it(0.37f) }
        }
        f.delete()
        log("R57SEEK_SUMMARY $results")
        assertTrue("item 28a: $results", results.all { it.second })
    }

    private companion object {
        const val EMULATOR_MS = 1_500L
    }
}
