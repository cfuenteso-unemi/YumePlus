/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.player

import android.os.Build
import android.os.SystemClock
import android.os.Trace
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.analytics.AnalyticsListener

/**
 * r62 item 28a (owner: "a downloaded video still shows loading, and seeking takes time"): what the player itself
 * takes, measured where it happens, apart from how busy the screen's main thread is.
 *
 * - A seek starts when the player is told to seek (the masked position jump, on the main thread at the call).
 * - It ends when the first frame at the new place is rendered: [AnalyticsListener.onRenderedFirstFrame] carries the
 *   playback thread's own render time, so a slow main thread later on does not add to it.
 * - The spinner time is what the person saw: the player screen reports when its loading circle shows and hides.
 *
 * r58 measured the seek from the test's gesture (incl. Compose's wait-for-idle) to the main thread seeing READY, and
 * called the difference "emulator GPU cost". The r58 api36 logcat shows the player went BUFFERING→READY in ~290 ms;
 * the rest was the main thread blocked by the home screen drawing under the full-screen player. Logged as "YuTiming".
 */
@OptIn(UnstableApi::class)
object PlaybackTimings {
    private const val TAG = "YuTiming"
    /** Async trace section from [opened] to the first rendered frame; the macrobenchmark reads it (PlayerOpenBenchmark). */
    internal const val OPEN_SECTION = "YuPlayerOpen"
    @Volatile private var traceCookie = 0
    @Volatile private var sectionOpen = false

    /** One finished seek: [ms] from the seek call to its first rendered frame, rendered at [frameAt] (elapsedRealtime). */
    data class Seek(val fromMs: Long, val toMs: Long, val ms: Long, val frameAt: Long = 0L)

    /** elapsedRealtime when the player was asked to open the current video (0 = none). */
    @Volatile var openAt = 0L; private set
    /** elapsedRealtime of the current video's first rendered frame (0 = not yet). */
    @Volatile var firstFrameAt = 0L; private set
    @Volatile private var seekAt = 0L
    @Volatile private var seekFrom = 0L
    @Volatile private var seekTo = 0L
    private val seeks = java.util.concurrent.CopyOnWriteArrayList<Seek>()
    @Volatile private var spinnerSince = 0L
    @Volatile var spinnerShows = 0; private set
    @Volatile var spinnerTotalMs = 0L; private set
    /** Time the platform took to set up the decoders before the first frame (part of [startMs] no app code runs in). */
    @Volatile var decoderInitMs = 0L; private set

    /** The finished seeks since [opened] (device tests, diagnostics). */
    val finishedSeeks: List<Seek> get() = seeks.toList()

    /** Open → first frame, or -1 while there is none. */
    val startMs: Long get() = if (openAt > 0L && firstFrameAt >= openAt) firstFrameAt - openAt else -1L

    /** A new video is being opened (PlaybackSession.acquire, or a reused player getting new media). */
    fun opened(now: Long = SystemClock.elapsedRealtime()) {
        endOpenSection()
        openAt = now; firstFrameAt = 0L; seekAt = 0L; seeks.clear(); decoderInitMs = 0L
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            traceCookie++; sectionOpen = true; Trace.beginAsyncSection(OPEN_SECTION, traceCookie)
        }
        spinnerSince = 0L; spinnerShows = 0; spinnerTotalMs = 0L
    }

    /** The player screen's loading circle came up ([shown] true) or went away. */
    fun spinner(shown: Boolean, now: Long = SystemClock.elapsedRealtime()) {
        if (shown && spinnerSince == 0L) { spinnerSince = now; spinnerShows++ }
        if (!shown && spinnerSince > 0L) { spinnerTotalMs += now - spinnerSince; spinnerSince = 0L }
    }

    /** Pure: the frame that ends a seek. A frame from before the seek call does not count. */
    internal fun seekLatency(seekAt: Long, frameAt: Long): Long = if (seekAt <= 0L || frameAt < seekAt) -1L else frameAt - seekAt

    internal fun onDecoderInit(ms: Long) { if (openAt > 0L && firstFrameAt == 0L && ms > 0L) decoderInitMs += ms }

    private fun endOpenSection() {
        if (sectionOpen && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) { sectionOpen = false; Trace.endAsyncSection(OPEN_SECTION, traceCookie) }
    }

    internal fun onSeek(from: Long, to: Long, at: Long) { seekAt = at; seekFrom = from; seekTo = to }

    internal fun onFrame(renderAt: Long) {
        if (openAt > 0L && firstFrameAt == 0L) {
            firstFrameAt = renderAt
            endOpenSection()
            Log.i(TAG, "open -> first frame ${renderAt - openAt} ms (decoder setup $decoderInitMs ms)")
        }
        val ms = seekLatency(seekAt, renderAt)
        if (ms >= 0L) {
            seeks += Seek(seekFrom, seekTo, ms, renderAt)
            Log.i(TAG, "seek $seekFrom -> $seekTo first frame $ms ms")
            seekAt = 0L
        }
    }

    /** Attached once to every player PlaybackSession builds (it outlives leases, like the player). */
    val listener: AnalyticsListener = object : AnalyticsListener {
        override fun onPositionDiscontinuity(
            eventTime: AnalyticsListener.EventTime,
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            if (reason == Player.DISCONTINUITY_REASON_SEEK) onSeek(oldPosition.positionMs, newPosition.positionMs, eventTime.realtimeMs)
        }

        override fun onRenderedFirstFrame(eventTime: AnalyticsListener.EventTime, output: Any, renderTimeMs: Long) = onFrame(renderTimeMs)

        override fun onVideoDecoderInitialized(eventTime: AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) =
            onDecoderInit(initializationDurationMs)

        override fun onAudioDecoderInitialized(eventTime: AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) =
            onDecoderInit(initializationDurationMs)
    }
}
