/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.player

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.annotation.AnyThread
import androidx.annotation.MainThread
import androidx.annotation.OptIn
import androidx.annotation.VisibleForTesting
import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import dev.asfakul.yumeiro.stream.StreamMediaFactory
import dev.asfakul.yumeiro.stream.StreamRepository

/**
 * R15 (ADR-006): the one owner of the video player, for the whole process.
 *
 * Before, every video created its own `ExoPlayer` inside the player composable
 * (`remember(video.id)`), and the old one was released only after the new one had been built.
 * Opening the next episode on a 2 GB phone therefore held two players, two sets of codecs and two
 * media buffers at the same time. Now:
 *
 * - **One player at a time.** [acquire] hands out a [Lease]. The next video reuses the same player
 *   (stopped and reset) when it can, or releases it before a new one is created.
 * - **Leases are fenced.** Listeners go through the lease. When the player moves on to another
 *   video, the old lease is revoked: its listeners are removed first, so the old screen never
 *   reacts to the new video's events, and its last position and duration are frozen for its final
 *   progress save.
 * - **Short grace on close.** When the screen goes away, the player pauses and is released after
 *   [GRACE_MS], unless the same video is opened again (then it resumes where it was, with no reload).
 *
 * Main thread only, like ExoPlayer itself.
 */
@OptIn(UnstableApi::class)
@Suppress("TooManyFunctions") // one player session: lease, reuse, grace, release, engine switch
object PlaybackSession {
    const val GRACE_MS = 3_000L

    /** How long an open request keeps a closed player for the screen that is coming ([opening]). */
    const val OPEN_HOLD_MS = 10_000L
    /** Stop first, release this much later (ST-7: release() then has little left to wait for). */
    const val STOP_TO_RELEASE_MS = 1_000L

    /**
     * r65: [player] is the Media3 [Player] interface, so it is ExoPlayer (Media3, the first engine) or
     * [dev.asfakul.yumeiro.player.mpv.MpvPlayer] (libmpv, the second). [exo] is set only for ExoPlayer; Media3-only
     * features (effects, analytics, decoder counters, seek parameters) go through it and are skipped on mpv.
     */
    class Lease internal constructor(val key: String, val player: Player, val resumed: Boolean) {
        val exo: ExoPlayer? get() = player as? ExoPlayer
        val onMpv: Boolean get() = player is dev.asfakul.yumeiro.player.mpv.MpvPlayer
        private val listeners = ArrayList<Player.Listener>()
        private val analytics = ArrayList<AnalyticsListener>()
        var revoked = false; private set
        internal var detached = false
        private var frozenPos = C.TIME_UNSET
        private var frozenDur = C.TIME_UNSET

        fun addListener(l: Player.Listener) { if (revoked) return; listeners += l; player.addListener(l) }
        fun removeListener(l: Player.Listener) { listeners -= l; player.removeListener(l) }
        fun addAnalyticsListener(l: AnalyticsListener) { if (revoked) return; analytics += l; exo?.addAnalyticsListener(l) }
        fun removeAnalyticsListener(l: AnalyticsListener) { analytics -= l; exo?.removeAnalyticsListener(l) }

        /** Position of this lease's video; frozen once the player moved on to another one. */
        val positionMs: Long get() = if (revoked) frozenPos.coerceAtLeast(0L) else player.currentPosition
        val durationMs: Long get() = if (revoked) frozenDur else player.duration

        // ADR-006 step 3b: recovery timers belong to the lease, not to the screen. A retry
        // scheduled for this video can never fire on the next video, because revoke() and
        // detach() cancel every timer before the player moves on or pauses.
        private val timers = HashMap<String, Runnable>()

        /** Runs [block] after [delayMs] on the main thread, replacing any timer with the same [name]. */
        fun schedule(name: String, delayMs: Long, block: () -> Unit) {
            if (revoked) return
            cancel(name)
            val r = object : Runnable {
                override fun run() {
                    if (timers[name] === this) timers.remove(name)
                    if (!revoked && !detached) block()
                }
            }
            timers[name] = r
            main.postDelayed(r, delayMs)
        }

        fun cancel(name: String) { timers.remove(name)?.let { main.removeCallbacks(it) } }
        fun isScheduled(name: String): Boolean = name in timers
        internal fun cancelTimers() { timers.values.forEach { main.removeCallbacks(it) }; timers.clear() }

        internal fun revoke() {
            if (revoked) return
            cancelTimers()
            frozenPos = runCatching { player.currentPosition }.getOrDefault(0L)
            frozenDur = runCatching { player.duration }.getOrDefault(C.TIME_UNSET)
            listeners.forEach { runCatching { player.removeListener(it) } }
            analytics.forEach { runCatching { exo?.removeAnalyticsListener(it) } }
            listeners.clear(); analytics.clear()
            revoked = true
        }
    }

    private var current: Lease? = null
    private var network = false
    private var defaults: TrackSelectionParameters? = null
    internal val main by lazy { Handler(Looper.getMainLooper()) }
    private val releaseLater = Runnable { releaseInTwoSteps() }

    /** Time the last [ExoPlayer.release] call held the main thread (diagnostics, ST-7 device runs). */
    @Volatile var lastReleaseMs = -1L; private set

    /**
     * ST-7: [ExoPlayer.release] runs on the main thread (the player's looper) and waits for the
     * playback thread to free the decoders, which held main for hundreds of ms in stall traces.
     * After the grace, the player is first stopped, which frees the decoders on the playback thread
     * without blocking main; release() follows [STOP_TO_RELEASE_MS] later and has little left to do.
     */
    @MainThread
    private fun releaseInTwoSteps() {
        val cur = current ?: return
        val left = holdLeft(openAt, android.os.SystemClock.uptimeMillis())
        if (left > 0L && cur.detached) { main.postDelayed(releaseLater, left); return }
        current = null
        dev.asfakul.yumeiro.stats.ActivityLog.VideoClock.stop(); dev.asfakul.yumeiro.online.PlayingNow.video(false)
        cur.revoke()
        currentUri = null
        val p = cur.player
        runCatching { p.stop() }
        main.postDelayed({ timedRelease(p) }, STOP_TO_RELEASE_MS)
    }

    private fun timedRelease(p: Player) {
        val t0 = android.os.SystemClock.uptimeMillis()
        runCatching { p.release() }
        lastReleaseMs = android.os.SystemClock.uptimeMillis() - t0
        android.util.Log.i("YuSession", "player release held main ${lastReleaseMs} ms")
    }

    /** Key (video uri) the player is serving now: its headers and DRM are looked up with it. */
    @Volatile var currentUri: String? = null
        private set

    /** Counters for the device test and the diagnostics overlay. */
    @Volatile var created = 0; private set
    @Volatile var reused = 0; private set
    @Volatile var resumedCount = 0; private set

    /** When a screen last let its player go and the grace began (uptime ms; the device test times its reopen by it). */
    @Volatile var detachedAt = 0L; private set

    @VisibleForTesting
    var factory: (Context, String, () -> String) -> ExoPlayer = { c, uri, now -> StreamMediaFactory.createPlayer(c, uri, now) }

    /** r65: the second engine's player (tests swap it). */
    @VisibleForTesting
    var mpvFactory: (Context) -> Player = { c -> dev.asfakul.yumeiro.player.mpv.MpvPlayer(c) }

    /** r65: videos handed to mpv this process (diagnostics, device tests). */
    @Volatile var engineSwitches = 0; private set

    /** Players alive right now (0 or 1). */
    val alive: Int get() = if (current != null) 1 else 0

    @MainThread
    fun acquire(context: Context, key: String, uri: String): Lease {
        val request = StreamRepository.requestFor(uri)
        val engineWantsMpv = dev.asfakul.yumeiro.player.mpv.MpvEngine.startOnMpv(VideoPrefs.engine.value, request) { dev.asfakul.yumeiro.player.mpv.MpvEngine.media3CannotRead(context, uri, request) }
        val wantMpv = engineWantsMpv && !mpvCrashedHere(context, key, uri, request?.url)
        main.removeCallbacks(releaseLater)
        openAt = 0L // the screen that was opening has come
        val cur = current
        val net = StreamMediaFactory.isNetworkUri(uri)
        if (cur != null && cur.key == key && cur.detached && !cur.revoked) {
            // The same video again, before the grace ran out: keep its media and position.
            cur.revoke()
            currentUri = uri
            resumedCount++
            return Lease(key, cur.player, resumed = true).also { current = it }
        }
        if (cur != null) {
            cur.revoke()
            val p = cur.player
            val e = reusableExo(p, wantMpv)
            if (net == network && e != null && runCatching { reset(e) }.isSuccess) {
                currentUri = uri
                PlaybackTimings.opened()
                reused++
                return Lease(key, p, resumed = false).also { current = it }
            }
            dev.asfakul.yumeiro.stats.ActivityLog.VideoClock.stop(); dev.asfakul.yumeiro.online.PlayingNow.video(false)
            runCatching { p.release() }
            current = null
        }
        currentUri = uri
        PlaybackTimings.opened()
        val p: Player = if (wantMpv) mpvFactory(context.applicationContext) else factory(context.applicationContext, uri) { currentUri ?: uri }
        return fresh(context, key, p, net)
    }

    /** Wires a just-built player of either engine into the session (watch time, timings) and leases it. */
    private fun fresh(context: Context, key: String, p: Player, net: Boolean): Lease {
        // r62 item 28a: open / seek → first frame, timed on the playback thread (PlaybackTimings).
        runCatching { (p as? ExoPlayer)?.addAnalyticsListener(PlaybackTimings.listener) }
        // F-17: watching time for the profile statistics (on-device only).
        val app = context.applicationContext
        runCatching {
            p.addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    dev.asfakul.yumeiro.stats.ActivityLog.VideoClock.playing(app, isPlaying)
                    dev.asfakul.yumeiro.online.PlayingNow.video(isPlaying) // FE-P
                }
            })
        }
        if (p is ExoPlayer) defaults = p.trackSelectionParameters
        network = net
        created++
        return Lease(key, p, resumed = false).also { current = it }
    }

    /** The screen that held [lease] is gone: pause now, release after [GRACE_MS] unless reopened. */
    @MainThread
    fun detach(lease: Lease) {
        if (lease.revoked || current !== lease) return
        lease.detached = true
        detachedAt = android.os.SystemClock.uptimeMillis()
        lease.cancelTimers()
        runCatching { lease.player.pause() }
        main.removeCallbacks(releaseLater)
        main.postDelayed(releaseLater, GRACE_MS)
    }

    /**
     * r76: a video is being opened. A closed player waiting out its grace is kept up to [OPEN_HOLD_MS] from now, so
     * the screen that is about to open can still take it back even when the screen is slow to come (CI API 36 run
     * 51926023069: a 2.6 s framework stall; API 33 low-RAM run 51928687268: a 4 s rotation back to the player).
     */
    @AnyThread
    fun opening() {
        // r76 (weekly 51945459701, API 33 low-RAM): a posted re-arm lost the race with the grace on a stalled main
        // thread. The request is now a time the release itself checks, so the order of close / open does not matter.
        openAt = android.os.SystemClock.uptimeMillis()
    }

    /** When [opening] was last called and no screen has taken a player since (uptime ms, 0 = none). */
    @Volatile private var openAt = 0L

    /** Ms the release must still wait for a screen that is opening, 0 when none is. Pure. */
    internal fun holdLeft(openAt: Long, now: Long): Long = if (openAt <= 0L) 0L else (openAt + OPEN_HOLD_MS - now).coerceAtLeast(0L)

    /** Releases the player now (memory pressure, app exit, tests). */
    @MainThread
    fun releaseNow() {
        main.removeCallbacks(releaseLater)
        openAt = 0L
        val cur = current ?: return
        current = null
        dev.asfakul.yumeiro.stats.ActivityLog.VideoClock.stop(); dev.asfakul.yumeiro.online.PlayingNow.video(false)
        cur.revoke()
        timedRelease(cur.player)
        currentUri = null
    }

    /** True while the session's player is playing (tests, diagnostics). */
    @MainThread
    fun isPlaying(): Boolean = current?.player?.isPlaying == true

    /** Device tests read the live player (main thread only). */
    internal val playerForTest: ExoPlayer? get() = current?.exo

    /** r65: the live player of either engine (device tests). */
    internal val enginePlayerForTest: Player? get() = current?.player

    /**
     * r65: Media3 could not decode or read [lease]'s video: release Media3 and lease an [mpv.MpvPlayer] for the same
     * video. The screen keeps its key and loads the same media at the same position into the new lease's player.
     * Returns null when [lease] is no longer the current one (the screen moved on).
     */
    @MainThread
    fun switchToMpv(context: Context, lease: Lease): Lease? {
        if (lease.revoked || current !== lease || lease.onMpv) return null
        main.removeCallbacks(releaseLater)
        lease.revoke()
        val old = lease.player
        runCatching { old.stop() }
        main.postDelayed({ timedRelease(old) }, STOP_TO_RELEASE_MS)
        current = null
        engineSwitches++
        val p = mpvFactory(context.applicationContext)
        return fresh(context, lease.key, p, network)
    }

    /** Memory pressure: drop a closed player now instead of waiting for the grace. */
    @MainThread
    fun releaseIfDetached() { if (current?.detached == true) releaseNow() }

    /** Back to a just-built player: no media, no overrides, normal speed and volume. */
    private fun reset(p: ExoPlayer) {
        p.stop()
        p.clearMediaItems()
        p.playWhenReady = false
        p.playbackParameters = PlaybackParameters.DEFAULT
        p.volume = PlayerMute.volumeFor(1f)
        p.repeatMode = Player.REPEAT_MODE_OFF
        p.shuffleModeEnabled = false
        p.skipSilenceEnabled = false
        defaults?.let { p.trackSelectionParameters = it }
    }
}

/** Media3's player can take the next video unless it ran effects or a different read-ahead, or mpv is wanted. */
private fun reusableExo(p: Player, wantMpv: Boolean): ExoPlayer? =
    (p as? ExoPlayer)?.takeIf { !wantMpv && !StreamMediaFactory.usedEffects(it) && StreamMediaFactory.keepsReadAhead(it) }

/** Item 70: mpv crashed the app on this video last time: Media3 plays it this run, and the user is told once. */
private fun mpvCrashedHere(context: Context, key: String, uri: String, url: String?): Boolean {
    val crashed = dev.asfakul.yumeiro.player.mpv.MpvCrashGuard.blocked(context, key, uri, url)
    if (crashed && dev.asfakul.yumeiro.player.mpv.MpvCrashGuard.takeNotice() != null) {
        dev.asfakul.yumeiro.ui.components.AppMessages.info(context, dev.asfakul.yumeiro.l10n.tr(dev.asfakul.yumeiro.R.string.mpv_crashed_fallback,
            "This video closed Yumeiro last time it played with mpv, so it plays with the built-in player now."))
    }
    return crashed
}
