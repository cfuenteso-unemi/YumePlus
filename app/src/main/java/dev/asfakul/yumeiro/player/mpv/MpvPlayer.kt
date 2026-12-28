/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.player.mpv

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dev.asfakul.yumeiro.stream.StreamRepository
import `is`.xyz.mpv.MPV
import `is`.xyz.mpv.MPVNode
import java.util.concurrent.Executors
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * r65 (agent-1-player): libmpv as Yumeiro's second playback engine, behind the Media3 [Player] interface, so the
 * player screen, its controls, the media session and the notification drive it the same way they drive ExoPlayer.
 * Media3 stays the first engine; [dev.asfakul.yumeiro.player.PlaybackSession.switchToMpv] brings this one in when
 * Media3 cannot decode or parse a file.
 *
 * Threads: every Player call arrives on the main looper. libmpv reports on its own event thread; those reports
 * only write the fields below (volatile) and post [invalidateState] to main. Creating and closing libmpv
 * (native, can take a moment) happen on one background thread, in order.
 *
 * Licence: the wrapper `io.github.abdallahmehiz:mpv-android-lib` is MIT, libmpv and FFmpeg are GPL builds, both
 * fine with Yumeiro's GPL-3.0. Yumeiro's own code; no player code was copied from other apps.
 */
// A Player implementation: SimpleBasePlayer's handle* overrides plus the libmpv glue belong together.
@Suppress("TooManyFunctions")
@OptIn(UnstableApi::class)
class MpvPlayer(context: Context) : SimpleBasePlayer(Looper.getMainLooper()) {
    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val nativeThread = Executors.newSingleThreadExecutor { r -> Thread(r, "YuMpvNative") }
    @Volatile private var mpv: MPV? = null
    @Volatile private var released = false

    // ---- state written by libmpv's event thread, read by getState() on main ----
    @Volatile private var timePosS = 0.0
    @Volatile private var durationS = 0.0
    @Volatile private var cacheS = 0.0
    @Volatile private var pausedForCache = false
    @Volatile private var fileLoaded = false
    @Volatile private var ended = false
    @Volatile private var seekable = true
    @Volatile private var width = 0
    @Volatile private var height = 0
    // First frame: mpv's video output is configured and the clock moved; reported once per file (onRenderedFirstFrame).
    @Volatile private var voReady = false
    @Volatile private var frameShown = false
    @Volatile private var framePending = false
    @Volatile private var trackList: List<MpvTracks.Track> = emptyList()
    @Volatile private var error: PlaybackException? = null
    /** r66 (TV run 51310669650): the hardware decoder gave no picture, so this file is decoded in software. */
    @Volatile internal var softwareDecoding = false
        private set
    /** libmpv's decoder in use ("no" = software, "" = none yet), from the hwdec-current property. */
    @Volatile private var hwdecCurrent = ""
    // 22-Dec item 18: the chosen subtitle font follows the style while this player lives.
    private val fontScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate)

    // ---- state owned by main ----
    private var item: MediaItem? = null
    private var startMs = C.TIME_UNSET
    private var prepared = false
    private var playWhenReady = false
    @Volatile private var speed = 1f
    private var volume = 1f
    private var trackParams: TrackSelectionParameters = TrackSelectionParameters.DEFAULT
    @Volatile private var surface: Surface? = null
    private var surfaceSize = "0x0"
    private val holderCallback = object : SurfaceHolder.Callback {
        override fun surfaceCreated(holder: SurfaceHolder) = attach(holder.surface)
        override fun surfaceChanged(holder: SurfaceHolder, format: Int, w: Int, h: Int) = sized(w, h)
        override fun surfaceDestroyed(holder: SurfaceHolder) = detach()
    }
    private var holder: SurfaceHolder? = null

    private val observer = object : MPV.EventObserver {
        override fun eventProperty(property: String) = Unit
        override fun eventProperty(property: String, value: Long) {
            when (property) { "width" -> width = value.toInt(); "height" -> height = value.toInt() }
            changed()
        }
        override fun eventProperty(property: String, value: Boolean) {
            when (property) {
                "paused-for-cache" -> pausedForCache = value
                "eof-reached" -> if (value) ended = true
                "seekable" -> seekable = value
                "vo-configured" -> voReady = value
            }
            changed()
        }
        override fun eventProperty(property: String, value: String) { if (property == "hwdec-current") hwdecCurrent = value }
        override fun eventProperty(property: String, value: Double) {
            when (property) {
                "time-pos" -> {
                    timePosS = value
                    if (voReady && surface != null && !frameShown) { frameShown = true; framePending = true; changed() }
                }
                "duration" -> durationS = value
                "demuxer-cache-time" -> cacheS = value
            }
            if (property != "time-pos") changed()
        }
        override fun eventProperty(property: String, value: MPVNode) {
            if (property == "track-list") { trackList = MpvTracks.parse(value); changed() }
        }
        override fun event(eventId: Int, data: MPVNode) {
            when (eventId) {
                MPV.mpvEvent.MPV_EVENT_FILE_LOADED -> {
                    fileLoaded = true; ended = false; error = null
                    main.removeCallbacks(stallCheck); main.postDelayed(stallCheck, MpvOptions.HW_STALL_MS)
                }
                MPV.mpvEvent.MPV_EVENT_END_FILE -> {
                    val reason = MpvTracks.endReason(data)
                    if (reason == "error") error = MpvErrors.toPlaybackException(MpvTracks.endError(data))
                    else if (reason == "eof") ended = true
                }
                else -> return
            }
            changed()
        }
    }

    private fun changed() { if (!released) main.post { if (!released) invalidateState() } }

    /**
     * r66 (TV api34 run 51310669650): MediaCodec in copy mode started but never gave a frame (c2.goldfish.h264 on
     * Android TV; some real decoders do the same), so the clock stayed at 0 and the video never began. When a file
     * that should be playing shows no picture and no time after [MpvOptions.HW_STALL_MS], mpv decodes it in
     * software from then on (FFmpeg). A video that started is left alone; a paused or buffering one is looked at again.
     */
    private val stallCheck: Runnable = object : Runnable {
        override fun run() {
            if (released) return
            // r77: a codec mpv decodes in software anyway (wmv2 is not on the hardware list) has no hardware decoder
            // to be stuck in: hwdec-current "no" counts as software, so the file is never reloaded for nothing.
            val now = MpvOptions.Playing(fileLoaded, playWhenReady, pausedForCache, surface != null, frameShown, timePosS, decodesInSoftware(softwareDecoding, hwdecCurrent))
            if (!MpvOptions.hardwareStalled(now)) {
                // Paused or waiting for the network: look again later, until a picture or the clock shows it started.
                if (MpvOptions.watchAgain(now)) main.postDelayed(this, MpvOptions.HW_STALL_MS)
                return
            }
            softwareDecoding = true
            android.util.Log.w(TAG, "no picture from the hardware decoder after ${MpvOptions.HW_STALL_MS} ms: decoding in software")
            onNative { m -> m.setPropertyString("hwdec", "no") }
        }
    }

    override fun getState(): State {
        val pos = { (timePosS * 1000).toLong().coerceAtLeast(0L) }
        val buffered = { ((timePosS + cacheS) * 1000).toLong().coerceAtLeast(pos()) }
        val playbackState = when {
            error != null || item == null || !prepared -> Player.STATE_IDLE
            ended -> Player.STATE_ENDED
            !fileLoaded || pausedForCache -> Player.STATE_BUFFERING
            else -> Player.STATE_READY
        }
        val b = State.Builder()
            .setAvailableCommands(COMMANDS)
            .setPlayWhenReady(playWhenReady, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setPlaybackState(playbackState)
            .setPlayerError(error)
            .setIsLoading(playbackState == Player.STATE_BUFFERING)
            .setPlaybackParameters(PlaybackParameters(speed))
            .setVolume(volume)
            .setTrackSelectionParameters(trackParams)
            .setVideoSize(if (width > 0 && height > 0) VideoSize(width, height) else VideoSize.UNKNOWN)
            .setSurfaceSize(androidx.media3.common.util.Size.UNKNOWN)
            .setNewlyRenderedFirstFrame(framePending.also { framePending = false })
        item?.let { mi ->
            val dur = durationS
            b.setPlaylist(listOf(
                MediaItemData.Builder(mi.mediaId.ifBlank { "mpv" })
                    .setMediaItem(mi)
                    .setDurationUs(if (dur > 0) (dur * 1_000_000).toLong() else C.TIME_UNSET)
                    .setIsSeekable(seekable)
                    .setIsPlaceholder(!fileLoaded)
                    .setTracks(MpvTracks.toTracks(trackList))
                    .build(),
            ))
                .setCurrentMediaItemIndex(0)
                .setContentPositionMs(pos)
                .setContentBufferedPositionMs(buffered)
                .setTotalBufferedDurationMs { (cacheS * 1000).toLong().coerceAtLeast(0L) }
        }
        return b.build()
    }

    override fun handleSetMediaItems(mediaItems: MutableList<MediaItem>, startIndex: Int, startPositionMs: Long): ListenableFuture<*> {
        item = mediaItems.getOrNull(startIndex.coerceAtLeast(0)) ?: mediaItems.firstOrNull()
        startMs = startPositionMs
        fileLoaded = false; ended = false; error = null; timePosS = 0.0; durationS = 0.0; cacheS = 0.0; trackList = emptyList()
        frameShown = false; framePending = false; softwareDecoding = false
        main.removeCallbacks(stallCheck)
        if (prepared) load()
        return Futures.immediateVoidFuture()
    }

    override fun handlePrepare(): ListenableFuture<*> {
        prepared = true
        error = null
        load()
        return Futures.immediateVoidFuture()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        this.playWhenReady = playWhenReady
        onNative { it.setPropertyBoolean("pause", !playWhenReady) }
        return Futures.immediateVoidFuture()
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        if (positionMs != C.TIME_UNSET) {
            timePosS = positionMs / 1000.0; ended = false
            onNative { it.command("seek", MpvOptions.seconds(positionMs), "absolute+exact") }
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleStop(): ListenableFuture<*> {
        prepared = false; fileLoaded = false
        onNative { it.command("stop"); MpvCrashGuard.stopped(app) }
        return Futures.immediateVoidFuture()
    }

    override fun handleRelease(): ListenableFuture<*> {
        released = true
        main.removeCallbacks(stallCheck)
        fontScope.cancel()
        holder?.removeCallback(holderCallback); holder = null
        val m = mpv; mpv = null
        // r77: the surface stays this player's until close returns; a new player waits for it (MpvSurfaceHandoff).
        if (m != null) MpvSurfaceHandoff.releasing()
        val queued = runCatching {
            nativeThread.execute {
                try { closeNative(m) } finally { if (m != null) MpvSurfaceHandoff.released() }
            }
        }
        if (queued.isFailure && m != null) MpvSurfaceHandoff.released() // never left pending
        nativeThread.shutdown()
        return Futures.immediateVoidFuture()
    }

    private fun closeNative(m: MPV?) {
        val t0 = android.os.SystemClock.uptimeMillis()
        runCatching { m?.removeObserver(observer) }
        // Item 70: unload the file before turning the video output off. vo=null with the file still loaded made
        // libmpv rebuild the video chain (a new MediaCodec decoder with no surface) during close; the close
        // had not finished 1.4 s later in device run 51686065201 (api36). Same order as the surface-gone path.
        runCatching { m?.command("stop") }
        val tStop = android.os.SystemClock.uptimeMillis()
        runCatching { m?.setPropertyString("vo", "null"); m?.detachSurface() }
        runCatching { m?.close() }
        MpvCrashGuard.stopped(app)
        val t1 = android.os.SystemClock.uptimeMillis()
        android.util.Log.i("YuMpv", "released: stop ${tStop - t0} ms, close ${t1 - tStop} ms")
    }

    override fun handleSetPlaybackParameters(playbackParameters: PlaybackParameters): ListenableFuture<*> {
        val requested = playbackParameters.speed
        speed = requested
        onNative { it.setPropertyDouble("speed", requested.toDouble()) }
        return Futures.immediateVoidFuture()
    }

    override fun handleSetVolume(volume: Float, volumeOperationType: Int): ListenableFuture<*> {
        this.volume = volume.coerceIn(0f, 1f)
        onNative { it.setPropertyDouble("volume", (this.volume * 100).toDouble()) }
        return Futures.immediateVoidFuture()
    }

    override fun handleSetTrackSelectionParameters(trackSelectionParameters: TrackSelectionParameters): ListenableFuture<*> {
        trackParams = trackSelectionParameters
        val pick = MpvTracks.selection(trackSelectionParameters, trackList)
        onNative { m -> pick.forEach { (prop, v) -> m.setPropertyString(prop, v) } }
        return Futures.immediateVoidFuture()
    }

    override fun handleSetVideoOutput(videoOutput: Any): ListenableFuture<*> {
        holder?.removeCallback(holderCallback); holder = null
        dropTexture()
        when (videoOutput) {
            is SurfaceView -> useHolder(videoOutput.holder)
            is SurfaceHolder -> useHolder(videoOutput)
            is Surface -> attach(videoOutput)
            is TextureView -> useTexture(videoOutput)
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleClearVideoOutput(videoOutput: Any?): ListenableFuture<*> {
        holder?.removeCallback(holderCallback); holder = null
        dropTexture()
        detach()
        return Futures.immediateVoidFuture()
    }

    /**
     * r65 (runs 51264845173, 51271896076): a TextureView handed over before it is laid out has no texture yet. mpv
     * used to look once and never again, so a video started on mpv (WMV, the mpv setting) played with no picture.
     * Now the texture is taken when it arrives, resized and let go with the view, like Media3 does.
     */
    private fun useTexture(v: TextureView) {
        texture = v
        v.surfaceTextureListener = textureListener
        v.surfaceTexture?.let { st -> attach(Surface(st)); sized(v.width, v.height) }
    }

    private fun dropTexture() {
        texture?.let { if (it.surfaceTextureListener === textureListener) it.surfaceTextureListener = null }
        texture = null
    }

    private var texture: TextureView? = null
    private val textureListener = object : TextureView.SurfaceTextureListener {
        override fun onSurfaceTextureAvailable(st: android.graphics.SurfaceTexture, w: Int, h: Int) { attach(Surface(st)); sized(w, h) }
        override fun onSurfaceTextureSizeChanged(st: android.graphics.SurfaceTexture, w: Int, h: Int) = sized(w, h)
        override fun onSurfaceTextureDestroyed(st: android.graphics.SurfaceTexture): Boolean { detach(); return true }
        override fun onSurfaceTextureUpdated(st: android.graphics.SurfaceTexture) = Unit
    }

    private fun useHolder(h: SurfaceHolder) {
        holder = h
        h.addCallback(holderCallback)
        h.surface?.takeIf { it.isValid }?.let { s -> attach(s); h.surfaceFrame?.let { sized(it.width(), it.height()) } }
    }

    private fun attach(s: Surface) {
        surface = s
        onNative { m ->
            surfaceFree()
            m.attachSurface(s); m.setOptionString("force-window", "yes"); m.setPropertyString("vo", VO); m.setPropertyString("android-surface-size", surfaceSize)
            // A file that started with no picture output has its video track off; turn it back on.
            // r70 (api36 run 51353528229): tracked here, not read back from mpv (mid-load it does not read "no").
            MpvVideoTrack.onAttach(videoOff)?.let { v -> videoOff = false; runCatching { m.setPropertyString("vid", v) } }
        }
    }

    /** Native thread: a player released just before this one may still hold the surface (r77, MpvSurfaceHandoff). */
    private fun surfaceFree() {
        if (MpvSurfaceHandoff.pendingNow == 0) return
        val waited = MpvSurfaceHandoff.awaitFree()
        android.util.Log.i(TAG, "surface handed over after $waited ms")
    }

        private fun sized(w: Int, h: Int) {
        surfaceSize = "${w}x$h"
        onNative { it.setPropertyString("android-surface-size", surfaceSize) }
    }

    /** The video track was turned off for want of a surface (read / written on the native thread only). */
    @Volatile private var videoOff = false

    private fun detach() {
        if (surface == null) return
        surface = null
        // r70: no picture output, no video decoding (it is reopened, once, when a surface comes back; see load()).
        onNative { m -> videoOff = true; runCatching { m.setPropertyString("vid", MpvVideoTrack.onLoad(false)) }; m.setPropertyString("vo", "null"); m.setOptionString("force-window", "no"); m.detachSurface() }
    }

    /** Loads [item] into libmpv with the video's headers, its separate audio tracks, subtitles and the start position. */
    private fun load() {
        val mi = item ?: return
        val uri = mi.localConfiguration?.uri?.toString() ?: return
        val request = StreamRepository.requestFor(uri) ?: StreamRepository.requestFor(mi.mediaId)
        val target = request?.url ?: uri
        val http = target.toHttpUrlOrNull()
        val jar = http?.let { u -> dev.asfakul.yumeiro.network.NetworkClient.cookies.cookiesFor(u).associate { it.name to it.value } }.orEmpty()
        val pass = http?.let { dev.asfakul.yumeiro.online.web.BrowserCheck.clearanceFor(it.host) }?.let { it.cookies to it.userAgent }
        val file = MpvOptions.loadOptions(request, uri, startMs, mi.localConfiguration?.subtitleConfigurations.orEmpty().map { it.uri.toString() }, MpvOptions.Cookies(jar, pass))
        val pause = !playWhenReady
        val s = surface
        onNative { m ->
            m.setPropertyBoolean("pause", pause)
            m.setPropertyString("hwdec", MpvOptions.HWDEC)
            file.strings.forEach { (k, v) -> m.setPropertyString(k, v) }
            subtitleStyle(m)
            file.lists.forEach { (k, v) -> m.setPropertyNode(k, MPVNode.ArrayNode(v.map { MPVNode.StringNode(it) }.toTypedArray())) }
            if (s != null) { surfaceFree(); m.attachSurface(s); m.setOptionString("force-window", "yes"); m.setPropertyString("vo", VO); m.setPropertyString("android-surface-size", surfaceSize) }
            // r70 (TV api34 run 51340498405, api36 run 51349149340): a file opened with no surface used to start its
            // video decoder with no output and open it again when the surface came; that second MediaCodec open
            // (c2.goldfish.h264, mediacodec-copy) could hang and hold libmpv's core, so the picture and even the
            // software fallback never came. With no surface the file opens with its video off; [attach] turns it
            // on, so the decoder opens once, with its output in place.
            videoOff = s == null
            m.setPropertyString("vid", MpvVideoTrack.onLoad(s != null))
            MpvCrashGuard.playing(app, uri) // item 70: on disk before libmpv touches the file
            m.command("loadfile", file.url, "replace")
        }
    }

    /**
     * 22-Dec item 18: the subtitle style for every subtitle libmpv draws: the font, and (owner 2026-12-23: "it should
     * support all kind of file type") size, colour, edge, bold and height for SRT / VTT / TTML / ASS / SSA alike.
     * "Follow Android" reads Android's caption settings, as Media3 does. Native thread.
     */
    private fun subtitleStyle(m: MPV) {
        val st = dev.asfakul.yumeiro.player.SubtitleStyleSettings.style.value
        val family = if (st.followSystem) null else dev.asfakul.yumeiro.player.SubtitleFonts.mpvFamily(app, st.font)
        val look = if (st.followSystem) systemLook() else MpvOptions.subtitleLook(st)
        (MpvOptions.subtitleFont(family) + look).forEach { (k, v) ->
            runCatching { m.setPropertyString(k, v) }.onFailure { android.util.Log.w(TAG, "subtitle option $k refused") }
        }
    }

    private fun systemLook(): Map<String, String> {
        val cm = app.getSystemService(Context.CAPTIONING_SERVICE) as? android.view.accessibility.CaptioningManager
        if (cm == null || !cm.isEnabled) return MpvOptions.subtitleLook(dev.asfakul.yumeiro.player.SubtitleStyle())
        val u = cm.userStyle
        val (style, color) = MpvOptions.fromSystem(cm.fontScale, u.foregroundColor, u.edgeType, u.backgroundColor)
        return MpvOptions.subtitleLook(style, color)
    }

    /** Test hook: one libmpv command on the native thread; [done] gets whether it ran. */
    @androidx.annotation.VisibleForTesting
    internal fun commandForTest(vararg args: String, done: (Boolean) -> Unit) =
        onNative { m -> done((runCatching { m.command(*args) }.getOrNull() ?: -1) >= 0) }

    /** Test hook: a libmpv property as text, read on the native thread. */
    @androidx.annotation.VisibleForTesting
    internal fun propertyForTest(name: String, done: (String?) -> Unit) =
        onNative { m -> done(runCatching { m.getPropertyString(name) }.getOrNull()) }

    init {
        fontScope.launch {
            dev.asfakul.yumeiro.player.SubtitleStyleSettings.style
                .drop(1)
                .collect { onNative { m -> subtitleStyle(m) } }
        }
    }

    /** Runs [block] on the native thread with libmpv, creating it the first time. */
    private fun onNative(block: (MPV) -> Unit) {
        if (released) return
        nativeThread.execute {
            if (released) return@execute
            val m = mpv ?: runCatching { create() }.onFailure { e ->
                error = PlaybackException("libmpv could not start: ${e.message}", e, PlaybackException.ERROR_CODE_DECODER_INIT_FAILED)
                changed()
            }.getOrNull() ?: return@execute
            runCatching { block(m) }.onFailure { android.util.Log.w(TAG, "mpv call failed", it) }
        }
    }

    private fun create(): MPV {
        `is`.xyz.mpv.Utils.copyAssets(app) // cacert.pem for libmpv's own TLS, fonts.conf for libass
        // r77: the library writes fonts.conf (system font folders + a cache folder) but nothing pointed fontconfig at
        // it ("No usable fontconfig configuration file found, using fallback"), so every run scanned the fonts again
        // with no cache. Read before libmpv starts libass; the scan is then kept in the app's cache folder.
        runCatching { android.system.Os.setenv("FONTCONFIG_FILE", app.filesDir.resolve("fonts.conf").path, true) }
        val m = MPV(app, app.filesDir.resolve("mpv").path, app.cacheDir.resolve("mpv").path)
        MpvOptions.global(dev.asfakul.yumeiro.DeviceClass.lowEnd, app.filesDir.resolve("cacert.pem").path).forEach { (k, v) -> m.setOptionString(k, v) }
        // 22-Dec item 18: fonts the user added are found by name.
        m.setOptionString("sub-fonts-dir", dev.asfakul.yumeiro.player.SubtitleFonts.dir(app).apply { mkdirs() }.path)
        m.setPropertyDouble("speed", speed.toDouble())
        m.setPropertyDouble("volume", (volume * 100).toDouble())
        m.addObserver(observer)
        OBSERVED.forEach { (name, format) -> m.observeProperty(name, format) }
        mpv = m
        return m
    }

    companion object {
        private const val TAG = "YuMpv"
        private const val VO = "gpu"
        private val OBSERVED = listOf(
            "time-pos" to MPV.mpvFormat.MPV_FORMAT_DOUBLE, "duration" to MPV.mpvFormat.MPV_FORMAT_DOUBLE,
            "demuxer-cache-time" to MPV.mpvFormat.MPV_FORMAT_DOUBLE, "paused-for-cache" to MPV.mpvFormat.MPV_FORMAT_FLAG,
            "eof-reached" to MPV.mpvFormat.MPV_FORMAT_FLAG, "seekable" to MPV.mpvFormat.MPV_FORMAT_FLAG,
            "width" to MPV.mpvFormat.MPV_FORMAT_INT64, "height" to MPV.mpvFormat.MPV_FORMAT_INT64,
            "track-list" to MPV.mpvFormat.MPV_FORMAT_NODE, "vo-configured" to MPV.mpvFormat.MPV_FORMAT_FLAG,
            "hwdec-current" to MPV.mpvFormat.MPV_FORMAT_STRING,
        )
        private val COMMANDS = Player.Commands.Builder().addAll(
            Player.COMMAND_PLAY_PAUSE, Player.COMMAND_PREPARE, Player.COMMAND_STOP, Player.COMMAND_RELEASE,
            Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM, Player.COMMAND_SEEK_TO_DEFAULT_POSITION, Player.COMMAND_SEEK_BACK,
            Player.COMMAND_SEEK_FORWARD, Player.COMMAND_SET_SPEED_AND_PITCH, Player.COMMAND_SET_VOLUME,
            Player.COMMAND_GET_VOLUME, Player.COMMAND_SET_VIDEO_SURFACE, Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
            Player.COMMAND_GET_TIMELINE, Player.COMMAND_GET_TRACKS, Player.COMMAND_SET_TRACK_SELECTION_PARAMETERS,
            Player.COMMAND_SET_MEDIA_ITEM, Player.COMMAND_CHANGE_MEDIA_ITEMS, Player.COMMAND_GET_METADATA,
        ).build()

        /** Formats Media3 builds for its own track list; mpv's tracks use the same shape (see [MpvTracks]). */
        internal fun format(t: MpvTracks.Track): Format = Format.Builder()
            .setId("mpv:${t.type}:${t.id}")
            .setLanguage(t.lang)
            .setLabel(t.title)
            .setSampleMimeType(when (t.type) { "audio" -> MimeTypes.BASE_TYPE_AUDIO + "/" + (t.codec ?: "unknown"); "video" -> MimeTypes.BASE_TYPE_VIDEO + "/" + (t.codec ?: "unknown"); else -> MimeTypes.TEXT_UNKNOWN })
            .setCodecs(t.codec)
            .setChannelCount(t.channels ?: Format.NO_VALUE)
            .setWidth(t.w ?: Format.NO_VALUE).setHeight(t.h ?: Format.NO_VALUE)
            .setSelectionFlags(if (t.default) C.SELECTION_FLAG_DEFAULT else 0)
            .build()

        internal fun group(t: MpvTracks.Track): Tracks.Group =
            Tracks.Group(TrackGroup("mpv:${t.type}:${t.id}", format(t)), false, intArrayOf(C.FORMAT_HANDLED), booleanArrayOf(t.selected))
    }
}
