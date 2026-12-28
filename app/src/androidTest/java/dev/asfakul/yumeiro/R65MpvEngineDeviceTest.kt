/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.net.Uri
import android.util.Log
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
 * r65 agent-1-player: libmpv is the second engine. With Settings › Quality and audio › Player engine = Auto, a file
 * Media3 can't read (an ASF/WMV clip: no Media3 extractor) moves to mpv by itself and plays from the same place;
 * with "mpv" a normal MP4 starts on mpv; with Auto a normal MP4 stays on Media3. Real files, real player screen.
 * Log tag YuR65Mpv; "R65_MPV PASS".
 */
@RunWith(AndroidJUnit4::class)
class R65MpvEngineDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    // v2 rule (StandardTestDispatcher), as R73MpvCrashGuardDeviceTest: with the v1 rule's unconfined effect dispatcher
    // an effect resuming from withContext(IO) ran the test frame clock's layout pass on a Dispatchers worker while the
    // main thread was laying out ("performMeasureAndLayout called during measure layout", api33 low-RAM repeat run
    // 52012606721 run 2/3). Test harness thread only; the app's own frame clock is the Choreographer on main.
    @get:Rule(order = 1) val rule = createAndroidComposeRule<MainActivity>()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private fun log(s: String) = Log.i("YuR65Mpv", s)

    private data class Run(val ok: Boolean, val onMpv: Boolean, val switches: Int, val line: String, val frameMs: Long = 0L)

    private fun engineState(): Triple<Long, Boolean, String> {
        var r = Triple(0L, false, "none")
        inst.runOnMainSync {
            val p = PlaybackSession.enginePlayerForTest
            r = Triple(p?.currentPosition ?: 0L, p is MpvPlayer, p?.javaClass?.simpleName ?: "none")
        }
        return r
    }

    private fun play(asset: String, wantMpv: Boolean, saveAs: String = asset): Run {
        val dir = File(ctx.getExternalFilesDir(null), "r65mpv").apply { mkdirs() }
        val f = File(dir, saveAs).apply { writeBytes(inst.context.assets.open(asset).use { it.readBytes() }) }
        val started = android.os.SystemClock.elapsedRealtime()
        var frameAt = 0L
        val before = PlaybackSession.engineSwitches
        val item = VideoItem(id = "r65-$saveAs", title = saveAs, durationMs = 6_000L, uri = Uri.fromFile(f).toString(), playbackPositionMs = 0L)
        rule.runOnUiThread { ViewModelProvider(rule.activity)[MainViewModel::class.java].playVideo(item) }
        fun done(): Boolean {
            val st = PlaybackDiagnostics.state.value
            val (pos, mpv, _) = engineState()
            if (frameAt == 0L && st.uri.contains(saveAs) && st.firstFrame && mpv == wantMpv) frameAt = android.os.SystemClock.elapsedRealtime()
            return st.uri.contains(saveAs) && st.firstFrame && pos >= 2_000 && mpv == wantMpv
        }
        val sampler = MainStallSampler("YuR65Stall").also { it.start() }
        try { runCatching { rule.waitUntil(60_000) { done() } } } finally { sampler.stop() }
        val st = PlaybackDiagnostics.state.value
        val (pos, mpv, name) = engineState()
        val ok = done()
        val switches = PlaybackSession.engineSwitches - before
        val frameMs = if (frameAt > 0L) frameAt - started else -1L
        val line = "$saveAs ok=$ok engine=$name switches=$switches frame=${st.firstFrame} ${st.width}x${st.height} pos=$pos firstFrameMs=$frameMs err=${st.error}"
        log(line)
        rule.runOnUiThread { ViewModelProvider(rule.activity)[MainViewModel::class.java].closeVideoPlayer() }
        Thread.sleep(800)
        f.delete()
        return Run(ok, mpv, switches, line, frameMs)
    }

    @After fun restore() { VideoPrefs.setEngine(ctx, VideoPrefs.Engine.AUTO) }

    @Test fun mpvTakesOverWhatMedia3CannotPlay() {
        FirstRun.toTabs(rule)
        val fails = mutableListOf<String>()
        VideoPrefs.setEngine(ctx, VideoPrefs.Engine.AUTO)
        play("yumeiro_test_clip.mp4", wantMpv = false).let { if (!it.ok || it.switches != 0) fails += "auto mp4: ${it.line}" }
        // Owner 2026-12-23 ("3 to 5 sec"): a .wmv starts on mpv at once (no Media3 failure first), first frame within 5 s.
        play("r65_asf_wmv2.wmv", wantMpv = true).let { if (!it.ok || it.switches != 0 || it.frameMs !in 0..MAX_FIRST_FRAME_MS) fails += "auto wmv: ${it.line}" }
        // A WMV named .mp4 still reaches mpv through Media3's failure (the fallback), within 5 s too.
        play("r65_asf_wmv2.wmv", wantMpv = true, saveAs = "disguised_wmv.mp4").let { if (!it.ok || it.switches != 1 || it.frameMs !in 0..MAX_FIRST_FRAME_MS) fails += "auto disguised wmv: ${it.line}" }
        VideoPrefs.setEngine(ctx, VideoPrefs.Engine.MPV)
        play("yumeiro_test_clip.mp4", wantMpv = true).let { if (!it.ok || it.switches != 0) fails += "mpv mp4: ${it.line}" }
        log("R65_MPV ${if (fails.isEmpty()) "PASS" else "FAIL $fails"}")
        assertTrue(fails.toString(), fails.isEmpty())
    }

    private companion object { const val MAX_FIRST_FRAME_MS = 5_000L }
}
