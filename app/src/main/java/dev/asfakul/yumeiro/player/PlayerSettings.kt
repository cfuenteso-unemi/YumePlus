/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.asfakul.yumeiro.player

import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.R
import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Persisted video-player preferences. */
object PlayerSettings {
    private const val PREFS = "mt_player"
    private val _backgroundPlay = MutableStateFlow(false) // r33 item 34: off by default
    val backgroundPlay: StateFlow<Boolean> = _backgroundPlay.asStateFlow()
    private val _autoPip = MutableStateFlow(true)
    val autoPip: StateFlow<Boolean> = _autoPip.asStateFlow()
    /** r73 item 55 (StreamLah #47): a swipe up / down in the centre changes the episode (vertical mode). Off: only brightness / volume. */
    private val _swipeEpisodes = MutableStateFlow(true)
    val swipeEpisodes: StateFlow<Boolean> = _swipeEpisodes.asStateFlow()
    /** What Back does while a video plays: shrink to the floating player, system PiP, or close. */
    enum class BackAction(val label: String, val detail: String) {
        MINIMIZE(tr(R.string.floating_player, "Floating player"), tr(R.string.shrink_into_a_small_player_over, "Shrink into a small player over the app so you can keep browsing (like YouTube). Leaving the app turns it into picture-in-picture")),
        PIP("Picture-in-picture", "Send the whole app into Android's picture-in-picture window right away"),
        CLOSE("Close", "Stop the video and close the player"),
    }
    private val _backAction = MutableStateFlow(BackAction.MINIMIZE)
    val backAction: StateFlow<BackAction> = _backAction.asStateFlow()
    private val _captionsDefault = MutableStateFlow(true)
    val captionsDefault: StateFlow<Boolean> = _captionsDefault.asStateFlow()
    /** F-06: swipe past 100 % into a volume boost (up to 200 %). Phones only; TVs leave loudness to the TV / receiver. */
    private val _volumeBoost = MutableStateFlow(true)
    val volumeBoost: StateFlow<Boolean> = _volumeBoost.asStateFlow()
    private val _subtitleLanguage = MutableStateFlow("eng")
    val subtitleLanguage: StateFlow<String> = _subtitleLanguage.asStateFlow()
    /** r48 item 42: the picture size chosen in Aspect ratio (Fit, Fill screen, Stretch, Original), kept for the next video. */
    private val _resizeMode = MutableStateFlow(androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT)
    val resizeMode: StateFlow<Int> = _resizeMode.asStateFlow()
    /** Issue #91 (comment): open every video straight in full screen (phones; the TV player always is). */
    private val _startFullscreen = MutableStateFlow(false)
    val startFullscreen: StateFlow<Boolean> = _startFullscreen.asStateFlow()
    /** r72 item 49: how the player opens on a phone. Landscape = the old "Start videos in full screen". */
    enum class StartOrientation { PORTRAIT, LANDSCAPE, VIDEO }
    private val _startOrientation = MutableStateFlow(StartOrientation.PORTRAIT)
    val startOrientation: StateFlow<StartOrientation> = _startOrientation.asStateFlow()
    internal fun startOrientationFrom(stored: String?, oldFullscreen: Boolean): StartOrientation =
        StartOrientation.entries.firstOrNull { it.name == stored } ?: if (oldFullscreen) StartOrientation.LANDSCAPE else StartOrientation.PORTRAIT
    /** Issue #91 (comment): off hides the device's own videos; the local library's titles stay. */
    private val _showDeviceVideos = MutableStateFlow(true)
    val showDeviceVideos: StateFlow<Boolean> = _showDeviceVideos.asStateFlow()
    /** r53 item 28: videos that are an episode of one of My titles stay out of Videos → All videos (reached through the title). */
    private val _hideTitledVideos = MutableStateFlow(true)
    val hideTitledVideos: StateFlow<Boolean> = _hideTitledVideos.asStateFlow()
    /** r52 Q14: the time and the battery level in the player's top bar (off by default). */
    private val _showClock = MutableStateFlow(false)
    val showClock: StateFlow<Boolean> = _showClock.asStateFlow()
    private val _showBattery = MutableStateFlow(false)
    val showBattery: StateFlow<Boolean> = _showBattery.asStateFlow()
    /** r52 Q15: how much of a stream may load ahead, in MB (0 = Auto, sized from the phone's memory). */
    private val _readAheadMb = MutableStateFlow(0)
    val readAheadMb: StateFlow<Int> = _readAheadMb.asStateFlow()
    /** Read-ahead choices offered in Settings › Player (0 = Auto). */
    val READ_AHEAD_CHOICES = listOf(0, 32, 64, 128, 256)
    @Volatile private var loaded = false

    fun init(context: Context) {
        if (loaded) return
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _backgroundPlay.value = p.getBoolean("background_play", false)
        _autoPip.value = p.getBoolean("auto_pip", true)
        _swipeEpisodes.value = p.getBoolean("swipe_episodes", true)
        _captionsDefault.value = p.getBoolean("captions_default", true)
        _volumeBoost.value = p.getBoolean("volume_boost", true)
        _backAction.value = backActionFrom(p.getString(KEY_BACK_ACTION, null), p.getString("back_action", null))
        _subtitleLanguage.value = p.getString("subtitle_language", "eng") ?: "eng"
        _resizeMode.value = resizeModeFrom(p.getInt(KEY_RESIZE, androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT))
        _startOrientation.value = startOrientationFrom(p.getString("start_orientation", null), p.getBoolean("start_fullscreen", false))
        _startFullscreen.value = _startOrientation.value == StartOrientation.LANDSCAPE
        _showDeviceVideos.value = p.getBoolean("show_device_videos", true)
        _hideTitledVideos.value = p.getBoolean("hide_titled_videos", true)
        _showClock.value = p.getBoolean("show_clock", false)
        _showBattery.value = p.getBoolean("show_battery", false)
        _readAheadMb.value = p.getInt("read_ahead_mb", 0).coerceAtLeast(0)
        loaded = true
    }

    private fun put(context: Context, key: String, value: Any) {
        val e = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        when (value) { is Boolean -> e.putBoolean(key, value); is String -> e.putString(key, value); is Int -> e.putInt(key, value) }
        e.apply()
    }

    fun setBackgroundPlay(c: Context, v: Boolean) { _backgroundPlay.value = v; put(c, "background_play", v) }
    fun setAutoPip(c: Context, v: Boolean) { _autoPip.value = v; put(c, "auto_pip", v) }
    fun setSwipeEpisodes(c: Context, v: Boolean) { _swipeEpisodes.value = v; put(c, "swipe_episodes", v) }
    fun setBackAction(c: Context, v: BackAction) { _backAction.value = v; put(c, KEY_BACK_ACTION, v.name) }

    // v2: the default moved from system PiP (which shrank the whole app) to the in-app floating
    // player. Old saved values migrate: CLOSE stays, PIP / MINIMIZE become the floating player.
    private const val KEY_BACK_ACTION = "back_action_v2"

    internal fun backActionFrom(v2: String?, legacy: String?): BackAction {
        BackAction.entries.firstOrNull { it.name == v2 }?.let { return it }
        return if (legacy == BackAction.CLOSE.name) BackAction.CLOSE else BackAction.MINIMIZE
    }
    fun setCaptionsDefault(c: Context, v: Boolean) { _captionsDefault.value = v; put(c, "captions_default", v) }
    fun setVolumeBoost(c: Context, v: Boolean) { _volumeBoost.value = v; put(c, "volume_boost", v); if (!v) VolumeBoost.reset() }
    fun setSubtitleLanguage(c: Context, v: String) { _subtitleLanguage.value = v; put(c, "subtitle_language", v) }

    private const val KEY_RESIZE = "resize_mode"
    /** Only the four choices the dialog offers; anything else (an old or broken value) is Fit. */
    internal fun resizeModeFrom(v: Int): Int = when (v) {
        androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM, androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FILL,
        androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH -> v
        else -> androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
    }
    fun setStartFullscreen(c: Context, v: Boolean) = setStartOrientation(c, if (v) StartOrientation.LANDSCAPE else StartOrientation.PORTRAIT)
    fun setStartOrientation(c: Context, v: StartOrientation) {
        _startOrientation.value = v
        _startFullscreen.value = v == StartOrientation.LANDSCAPE
        put(c, "start_fullscreen", v == StartOrientation.LANDSCAPE)
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("start_orientation", v.name).apply()
    }
    fun setShowDeviceVideos(c: Context, v: Boolean) { _showDeviceVideos.value = v; put(c, "show_device_videos", v) }
    fun setHideTitledVideos(c: Context, v: Boolean) { _hideTitledVideos.value = v; put(c, "hide_titled_videos", v) }
    fun setShowClock(c: Context, v: Boolean) { _showClock.value = v; put(c, "show_clock", v) }
    fun setShowBattery(c: Context, v: Boolean) { _showBattery.value = v; put(c, "show_battery", v) }
    fun setReadAheadMb(c: Context, v: Int) { val mb = v.coerceAtLeast(0); _readAheadMb.value = mb; put(c, "read_ahead_mb", mb) }
    fun setResizeMode(c: Context, v: Int) { val m = resizeModeFrom(v); _resizeMode.value = m; put(c, KEY_RESIZE, m) }
}
