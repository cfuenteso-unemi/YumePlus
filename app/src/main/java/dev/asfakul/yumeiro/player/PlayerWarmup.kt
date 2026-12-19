/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.player

import android.content.Context
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import java.util.concurrent.atomic.AtomicBoolean

/**
 * r62 item 28a: the first video of a session opened slowly. Building the player read the compressor's settings file
 * on the main thread (r58 api36 logcat: a 560 ms StrictMode disk read in YumeiroRenderersFactory → DynamicRangeCompressor
 * .load), and the first codec lookup (MediaCodecUtil) ran when the file was already opening.
 *
 * Screens a video is usually started from (Downloads, a downloaded title, My titles, the Video tab) call [start]: one
 * background thread reads the player's settings and asks the platform for its usual decoders, so the player is built
 * from memory. Runs once per process; reads only, writes nothing.
 *
 * r63 (run 50494392568, api33): the first open still paid on the main thread for the player view: loading and
 * verifying PlayerView / SubtitleView and the player screen's classes, and a binder call from SubtitleView's
 * CaptioningManager.isEnabled (YuStall > 700 ms in PlayerView.<init>). The same thread now loads those classes and
 * reads the captioning settings once, which fills the process's settings cache. Nothing is inflated or kept.
 */
@OptIn(UnstableApi::class)
object PlayerWarmup {
    private val started = AtomicBoolean(false)

    /** True once the warm-up finished (device tests). */
    @Volatile var done = false; private set

    private val MIMES = listOf("video/avc", "video/hevc", "audio/mp4a-latm")

    private val CLASSES = listOf(
        "androidx.media3.ui.PlayerView", "androidx.media3.ui.SubtitleView", "androidx.media3.ui.AspectRatioFrameLayout",
        "dev.asfakul.yumeiro.ui.screens.video.VideoPlayerModalKt",
    )

    fun start(context: Context) {
        if (!started.compareAndSet(false, true)) return
        val app = context.applicationContext
        Thread({
            val t0 = android.os.SystemClock.elapsedRealtime()
            runCatching { PlayerSettings.init(app) }
            runCatching { VideoPrefs.init(app) }
            runCatching { DynamicRangeCompressor.load(app) }
            runCatching { AudioQuality.init(app) }
            runCatching { SeekRepair.ownedRoots(app) }
            MIMES.forEach { m -> runCatching { androidx.media3.exoplayer.mediacodec.MediaCodecUtil.getDecoderInfos(m, false, false) } }
            CLASSES.forEach { n -> runCatching { Class.forName(n, true, app.classLoader) } }
            runCatching {
                (app.getSystemService(Context.CAPTIONING_SERVICE) as? android.view.accessibility.CaptioningManager)?.let { cm ->
                    cm.isEnabled; cm.userStyle; cm.fontScale
                }
            }
            done = true
            Log.i("YuTiming", "player warm-up ${android.os.SystemClock.elapsedRealtime() - t0} ms")
        }, "YuPlayerWarm").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 }.start()
    }
}
