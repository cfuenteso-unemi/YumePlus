/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.graphics.ImageFormat
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lagradost.cloudstream3.APIHolder
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.ExtensionReview
import dev.asfakul.yumeiro.online.LinkEvent
import dev.asfakul.yumeiro.online.OnlineLink
import dev.asfakul.yumeiro.online.OnlinePlayback
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.stream.StreamMediaFactory
import dev.asfakul.yumeiro.stream.StreamRepository
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * r72 item 40 (owner: "Clown IPTV's Indian channels don't play in Yumeiro, they play in Stremio and Nuvio").
 * End to end through the app's own engine: the real ClownIPTVProvider (CNC Verse repo) → search an Indian channel →
 * load → links → the app's player factory with the extension's headers. Real network, no fakes.
 *
 * What is measured per link: first frame, the audio decoder that opened (the Indian channels carry E-AC-3 5.1, which
 * most phones can't decode in hardware), and whether the position moves for 6 s (a channel that renders one frame
 * and stalls is not "playing"). Output tag: R72CLOWN.
 *
 * Run: Device check workflow, test = dev.asfakul.yumeiro.R72ClownIptvDeviceTest.
 */
@RunWith(AndroidJUnit4::class)
class R72ClownIptvDeviceTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val ctx = ins.targetContext.applicationContext
    private fun log(m: String) = Log.w("R72CLOWN", m)

    private data class Outcome(val frameMs: Long, val advancedMs: Long, val audio: String?, val error: String?)

    @Test fun indianChannelsPlayWithSound() = runBlocking<Unit> {
        ExtensionManager.start(ctx); ExtensionManager.ensureLoaded(ctx)
        val ext = ExtensionManager.installFromUrl(ctx, PLUGIN, ExtensionReview.Mode.AUTO)
        log("installed ${ext.name} v${ext.version}")
        val api = APIHolder.allProviders.firstOrNull { it.name.contains("Clown", true) }
        assertTrue("ClownIPTV provider not registered: ${APIHolder.allProviders.map { it.name }}", api != null)
        api!!

        val found = QUERIES.flatMap { q ->
            runCatching { api.search(q).orEmpty() }.onFailure { log("R72CLOWN_SEARCH_FAIL $q: $it") }.getOrDefault(emptyList())
        }.distinctBy { it.url }
        log("R72CLOWN_SEARCH ${found.size} first=${found.take(6).map { it.name }}")
        assertTrue("Clown IPTV search returned no Indian channels", found.isNotEmpty())

        val results = mutableListOf<String>()
        var good = 0
        for (item in found.take(4)) {
            val detail = runCatching { OnlineRepository.load(api, item.url, force = true) }
                .onFailure { log("R72CLOWN_LOAD_FAIL ${item.name}: $it") }.getOrNull() ?: continue
            val data = detail.playData ?: detail.episodes.values.flatten().firstOrNull()?.data ?: continue
            val events = withTimeoutOrNull(60_000) { OnlineRepository.links(api, data).takeWhile { it !is LinkEvent.Done }.toList() }.orEmpty()
            val links = events.filterIsInstance<LinkEvent.Link>().map { it.link }
            log("R72CLOWN_LINKS ${item.name}: ${links.map { "hls=${it.isHls} hdr=${it.headers.keys} ${it.url.take(60)}" }}")
            val link = links.firstOrNull() ?: continue
            val o = play(item.name, link)
            val ok = o.frameMs > 0 && o.advancedMs >= ADVANCE_MS && o.audio != null
            if (ok) good++
            results += "${item.name}: frame=${o.frameMs} advanced=${o.advancedMs} audio=${o.audio} error=${o.error}"
            log("R72CLOWN_RESULT ${if (ok) "PASS" else "FAIL"} ${results.last()}")
        }
        assertTrue("no Indian Clown IPTV channel played with sound: $results", good > 0)
    }

    private fun play(title: String, link: OnlineLink): Outcome {
        val req = OnlinePlayback.request(title, link, emptyList())
        StreamRepository.register(req)
        var player: ExoPlayer? = null
        var reader: ImageReader? = null
        val drain = HandlerThread("r72-clown").apply { start() }
        val first = AtomicLong(0)
        val audio = AtomicReference<String?>(null)
        val error = AtomicReference<PlaybackException?>(null)
        val pos = AtomicLong(-1)
        val t0 = SystemClock.elapsedRealtime()
        try {
            ins.runOnMainSync {
                val fmt = if (android.os.Build.VERSION.SDK_INT >= 29) ImageFormat.PRIVATE else ImageFormat.YUV_420_888
                reader = ImageReader.newInstance(1280, 720, fmt, 4).apply {
                    setOnImageAvailableListener({ r -> runCatching { r.acquireLatestImage()?.close() } }, Handler(drain.looper))
                }
                player = StreamMediaFactory.createPlayer(ctx, req.url).apply {
                    setVideoSurface(reader!!.surface)
                    volume = 0f
                    addListener(object : Player.Listener {
                        override fun onRenderedFirstFrame() { if (first.get() == 0L) first.set(SystemClock.elapsedRealtime()) }
                        override fun onPlayerError(e: PlaybackException) { error.set(e) }
                    })
                    addAnalyticsListener(object : AnalyticsListener {
                        override fun onAudioDecoderInitialized(t: AnalyticsListener.EventTime, name: String, initializedTimestampMs: Long, initializationDurationMs: Long) {
                            audio.set(name)
                        }
                    })
                    setMediaItem(StreamMediaFactory.buildMediaItem(req.url, title = title))
                    playWhenReady = true
                    prepare()
                }
            }
            while (first.get() == 0L && error.get() == null && SystemClock.elapsedRealtime() - t0 < FRAME_WAIT_MS) SystemClock.sleep(100)
            var advanced = 0L
            if (first.get() > 0 && error.get() == null) {
                ins.runOnMainSync { pos.set(player!!.currentPosition) }
                val start = pos.get()
                var until = SystemClock.elapsedRealtime() + ADVANCE_MS + 2_000
                var recovered = false
                while (SystemClock.elapsedRealtime() < until) {
                    SystemClock.sleep(250)
                    // As the app's player does (RecoveryRouter H-3): a hardware decoder that fails mid-stream (the
                    // low-RAM emulator's c2.goldfish.h264) moves the stream to software decoders once, then plays on.
                    val e = error.get()
                    if (e != null) {
                        if (recovered || e.errorCode != PlaybackException.ERROR_CODE_DECODING_FAILED) break
                        recovered = true
                        dev.asfakul.yumeiro.stream.DecoderAuto.switchToSoftware()
                        log("R72CLOWN_SOFTWARE $title after ${pos.get() - start} ms: ${e.cause}")
                        error.set(null)
                        until += RECOVER_MS
                        ins.runOnMainSync { player!!.prepare(); player!!.playWhenReady = true }
                        continue
                    }
                    ins.runOnMainSync { pos.set(player!!.currentPosition) }
                    advanced = pos.get() - start
                    if (advanced >= ADVANCE_MS) break
                }
            }
            val e = error.get()
            return Outcome(if (first.get() > 0) first.get() - t0 else -1, advanced, audio.get(), e?.let { "${it.errorCodeName} ${it.cause}" })
        } finally {
            dev.asfakul.yumeiro.stream.DecoderAuto.reset()
            ins.runOnMainSync { player?.release() }
            reader?.close(); drain.quitSafely()
        }
    }

    private companion object {
        const val PLUGIN = "https://raw.githubusercontent.com/NivinCNC/CNCVerse-Cloud-Stream-Extension/builds/ClownIPTVProvider.cs3"
        val QUERIES = listOf("STAR SPORTS 1 HINDI", "SONY", "ZEE")
        const val FRAME_WAIT_MS = 45_000L
        const val ADVANCE_MS = 6_000L
        const val RECOVER_MS = 12_000L
    }
}
