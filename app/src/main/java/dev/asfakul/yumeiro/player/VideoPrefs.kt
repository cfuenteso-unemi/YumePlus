/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.player

import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.R
import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Round 13: Settings → Audio → "Quality and audio" and Settings → Player → "Player info overlay".
 * Every value is read by the video player when it opens a video, so a change applies to the next
 * video (and to the one playing when the player can apply it live).
 */
object VideoPrefs {
    private const val PREFS = "yu_video_prefs"

    /** Default video quality. [height] 0 = Auto (adaptive). */
    enum class Quality(val label: String, val height: Int) {
        AUTO("Auto", 0), Q2160("2160p (4K)", 2160), Q1440("1440p", 1440), Q1080("1080p", 1080),
        Q720("720p", 720), Q480("480p", 480), Q360("360p", 360),
    }

    /** 22-Dec item 11: the muted trailer behind a title page's backdrop. Wi-Fi only by default (it is video data). */
    enum class HeroTrailer(val label: String, val detail: String) {
        WIFI("On Wi-Fi", "Plays muted after a second, only on Wi-Fi or another unmetered network"),
        ALWAYS("Always", "Also on mobile data"),
        OFF("Off", "The backdrop stays a still picture"),
    }

    enum class AudioDefault(val label: String, val detail: String) {
        SUB("Sub", "Original audio with subtitles"),
        DUB("Dub", "Dubbed audio when a source has it"),
    }

    enum class Decoder(val label: String, val detail: String) {
        // H-3 (owner item 3): Auto is the default. It is Hardware+ that also switches to the software decoder on its
        // own when a video fails to decode (DecoderAuto), so a video Hardware+ can't play still plays.
        AUTO("Auto", "Recommended. Phone decoders first, FFmpeg for audio the phone can't play, and the software decoder on its own when a video won't decode"),
        HARDWARE_PLUS("Hardware+", tr(R.string.phone_decoders_first_ffmpeg_for_audio, "Phone decoders first, FFmpeg for audio the phone can't play (AC-3, E-AC-3, DTS, TrueHD)")),
        HARDWARE("Hardware", "Only the phone's own decoders"),
        SOFTWARE("Software", "FFmpeg and software decoders first. Slower, but plays files the phone's decoders get wrong"),
    }

    /** r65: which playback engine plays videos. Auto = Media3, and libmpv for a video Media3 can't decode or read. */
    enum class Engine(val label: String, val detail: String) {
        AUTO("Auto", "Recommended. Media3 first; mpv takes over on its own when a video won't decode or its file can't be read"),
        MEDIA3("Media3", "Only Media3 (ExoPlayer): best for streaming, quality switching and protected video"),
        MPV("mpv", "mpv first for every video it can play (not protected streams). Plays the most file types; uses more battery"),
    }

    enum class Renderer(val label: String, val detail: String) {
        AUTO("Auto", "Recommended. Picks the best surface for this device and video"),
        SURFACE("SurfaceView", "Lowest battery use, best for HDR"),
        TEXTURE("TextureView", "Works with every animation and effect, uses a little more power"),
    }

    enum class GpuTier(val label: String, val detail: String) {
        LOW("Low-end", "Lightest pass, for older phones"),
        MID("Mid-range", "Light and smooth. Recommended"),
        HIGH("High-end", "Strongest line and detail restore"),
    }

    enum class DefaultPlayer(val label: String, val detail: String) {
        YUMEIRO("Yumeiro", "Play inside Yumeiro"),
        ASK(tr(R.string.ask_every_time, "Ask every time"), tr(R.string.choose_yumeiro_or_another_app_for, "Choose Yumeiro or another app for each video")),
        EXTERNAL(tr(R.string.another_app, "Another app"), tr(R.string.hand_videos_to_an_installed_player, "Hand videos to an installed player such as VLC or MX Player")),
    }

    /** Buttons in the player's top bar, in the user's order. */
    enum class Control(val label: String) {
        QUALITY("Quality"), AUDIO("Audio track"), SUBTITLES("Subtitles"), SPEED("Speed"),
        ASPECT("Aspect ratio"), PIP("Picture-in-picture"), LOCK("Lock"), INFO("Video info"),
        // ROT-1: new entries go last, so a saved order keeps its bar and this one starts in More.
        ROTATE(tr(R.string.rotate_video, "Rotate video")),
        // r73 item 51 (StreamLah #36): hidden until the person adds it (Settings › Player controls).
        MUTE(tr(R.string.mute, "Mute")),
    }

    /** r73 item 51: buttons that start hidden, on a fresh install and once for anyone upgrading. */
    val DEFAULT_HIDDEN: Set<Control> = setOf(Control.MUTE)

    /**
     * PC-1 (owner list 11): the player's other buttons, each can be switched off in Settings > Video player.
     * Off = not drawn; the gestures (double tap to seek, swipe) and the keys keep working.
     */
    enum class Extra(val label: String, val hint: String) {
        PREV_NEXT(tr(R.string.previous_and_next_video, "Previous and next video"), tr(R.string.the_skip_buttons_beside_rewind_and, "The skip buttons beside rewind and forward")),
        SEEK(tr(R.string.rewind_and_forward_buttons, "Rewind and forward buttons"), tr(R.string.the_round_10_s_buttons_beside, "The round buttons beside play (they jump by the seek step); double tap still seeks")),
        FULLSCREEN(tr(R.string.fullscreen_button, "Fullscreen button"), tr(R.string.the_button_at_the_end_of, "The button at the end of the seek bar; turning the phone still works")),
    }

    /** PC-1: how many top-bar buttons stay on the bar before the rest go into More (OWN-19 default 3). */
    const val BAR_MIN = 1
    const val BAR_MAX = 6
    const val BAR_DEFAULT = 3

    /** Fields the "Stats for nerds" style overlay can show. */
    enum class InfoField(val label: String) {
        RESOLUTION("Resolution"), SOURCE("Source"), PROVIDER("Provider"), QUALITY("Quality"),
        VIDEO_CODEC(tr(R.string.video_codec, "Video codec")), AUDIO_CODEC(tr(R.string.audio_codec, "Audio codec")), FRAME_RATE(tr(R.string.frame_rate, "Frame rate")),
        VIDEO_BITRATE("Video bitrate"), BUFFER("Buffer"), DROPPED_FRAMES("Dropped frames"),
        DECODER("Decoder"), SPEED("Speed"), AUDIO_TRACK("Audio track"), SUBTITLE_TRACK("Subtitle track"),
        AUDIO_BOOST(tr(R.string.audio_boost, "Audio boost")),
    }

    val DEFAULT_INFO_FIELDS: Set<InfoField> = setOf(
        InfoField.RESOLUTION, InfoField.SOURCE, InfoField.VIDEO_CODEC, InfoField.AUDIO_CODEC,
        InfoField.FRAME_RATE, InfoField.BUFFER, InfoField.DROPPED_FRAMES,
    )

    val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

    private val _quality = MutableStateFlow(Quality.AUTO); val quality: StateFlow<Quality> = _quality.asStateFlow()
    private val _audio = MutableStateFlow(AudioDefault.SUB); val audio: StateFlow<AudioDefault> = _audio.asStateFlow()
    private val _speed = MutableStateFlow(1f); val speed: StateFlow<Float> = _speed.asStateFlow()
    /** r76 Q3b: default speed for anime; 0 = the same as [speed] (Movies & Dramas). Shorts keep their own; live is 1x. */
    private val _animeSpeed = MutableStateFlow(0f); val animeSpeed: StateFlow<Float> = _animeSpeed.asStateFlow()
    /** #109 item 4: audio languages in order of preference (ISO 639-1); empty = the video's own default track. */
    private val _audioLangs = MutableStateFlow<List<String>>(emptyList()); val audioLangs: StateFlow<List<String>> = _audioLangs.asStateFlow()
    private val _decoder = MutableStateFlow(Decoder.AUTO); val decoder: StateFlow<Decoder> = _decoder.asStateFlow()
    private val _engine = MutableStateFlow(Engine.AUTO); val engine: StateFlow<Engine> = _engine.asStateFlow()
    private val _renderer = MutableStateFlow(Renderer.AUTO); val renderer: StateFlow<Renderer> = _renderer.asStateFlow()
    private val _heroTrailer = MutableStateFlow(HeroTrailer.WIFI); val heroTrailer: StateFlow<HeroTrailer> = _heroTrailer.asStateFlow()
    // r72 item 43 C: the trailer's Dubbed / Original switch; null = follow the preferred audio languages.
    private val _trailerDub = MutableStateFlow<Boolean?>(null); val trailerDub: StateFlow<Boolean?> = _trailerDub.asStateFlow()
    private val _anime4k = MutableStateFlow(false); val anime4k: StateFlow<Boolean> = _anime4k.asStateFlow()
    private val _gpuTier = MutableStateFlow(GpuTier.MID); val gpuTier: StateFlow<GpuTier> = _gpuTier.asStateFlow()
    private val _defaultPlayer = MutableStateFlow(DefaultPlayer.YUMEIRO); val defaultPlayer: StateFlow<DefaultPlayer> = _defaultPlayer.asStateFlow()
    /** F-07: the other app to hand videos to ("" = Android's chooser each time). Package name of an [ExternalPlayers.App]. */
    private val _externalApp = MutableStateFlow(""); val externalApp: StateFlow<String> = _externalApp.asStateFlow()
    /** r72 item 46: the player Live TV channels open in (see [LivePlayer]). */
    private val _livePlayer = MutableStateFlow(LivePlayer.SAME); val livePlayer: StateFlow<String> = _livePlayer.asStateFlow()
    private val _controls = MutableStateFlow(Control.entries.toList()); val controls: StateFlow<List<Control>> = _controls.asStateFlow()
    private val _hidden = MutableStateFlow<Set<Control>>(DEFAULT_HIDDEN); val hidden: StateFlow<Set<Control>> = _hidden.asStateFlow()
    /** r44 N15: off on a fresh install (and for anyone who never changed these switches). */
    val DEFAULT_EXTRAS_OFF: Set<Extra> = setOf(Extra.SEEK)
    private val _extrasOff = MutableStateFlow<Set<Extra>>(DEFAULT_EXTRAS_OFF); val extrasOff: StateFlow<Set<Extra>> = _extrasOff.asStateFlow()
    /** r73 item 51: the size of the player's controls in percent ([ControlScale.CHOICES]); this device only. */
    private val _controlScale = MutableStateFlow(ControlScale.DEFAULT); val controlScale: StateFlow<Int> = _controlScale.asStateFlow()
    fun setControlScale(c: Context, percent: Int) {
        val v = ControlScale.sanitize(percent); _controlScale.value = v; edit(c) { putInt("control_scale", v) }
    }
    private val _barCount = MutableStateFlow(BAR_DEFAULT); val barCount: StateFlow<Int> = _barCount.asStateFlow()
    private val _resume = MutableStateFlow(true); val resume: StateFlow<Boolean> = _resume.asStateFlow()
    private val _infoOverlay = MutableStateFlow(false); val infoOverlay: StateFlow<Boolean> = _infoOverlay.asStateFlow()
    private val _infoFields = MutableStateFlow(DEFAULT_INFO_FIELDS); val infoFields: StateFlow<Set<InfoField>> = _infoFields.asStateFlow()
    /**
     * r50 item 12: how far double tap, the round rewind / forward buttons, the TV remote's left / right and the
     * picture-in-picture buttons jump. 10 s unless the person picks another length (any whole seconds in range).
     */
    const val SEEK_STEP_DEFAULT = 10
    const val SEEK_STEP_MIN = 5
    const val SEEK_STEP_MAX = 600
    val SEEK_STEP_CHOICES = listOf(5, 10, 15, 30, 42, 85)
    private val _seekStepSec = MutableStateFlow(SEEK_STEP_DEFAULT); val seekStepSec: StateFlow<Int> = _seekStepSec.asStateFlow()
    /** The seek step in milliseconds (read on every jump, so a change applies to a player that is already open). */
    fun seekStepMs(): Long = _seekStepSec.value * 1_000L

    @Volatile private var loaded = false

    fun init(context: Context) {
        if (loaded) return
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _quality.value = enumOf(p.getString("quality", null), Quality.AUTO)
        _audio.value = enumOf(p.getString("audio", null), AudioDefault.SUB)
        _audioLangs.value = AudioPriority.parse(p.getString("audio_langs", null))
        _speed.value = p.getFloat("speed", 1f).takeIf { it in 0.25f..4f } ?: 1f
        _animeSpeed.value = p.getFloat("speed_anime", 0f).takeIf { it == 0f || it in 0.25f..4f } ?: 0f
        _decoder.value = enumOf(p.getString("decoder", null), Decoder.AUTO)
        _renderer.value = enumOf(p.getString("renderer", null), Renderer.AUTO)
        _engine.value = enumOf(p.getString("engine", null), Engine.AUTO)
        _anime4k.value = p.getBoolean("anime4k", false)
        _heroTrailer.value = enumOf(p.getString("hero_trailer", null), HeroTrailer.WIFI)
        _trailerDub.value = p.getString("trailer_dub", null)?.toBooleanStrictOrNull()
        _gpuTier.value = enumOf(p.getString("gpu_tier", null), GpuTier.MID)
        _defaultPlayer.value = enumOf(p.getString("default_player", null), DefaultPlayer.YUMEIRO)
        _externalApp.value = p.getString("external_app", "").orEmpty()
        _livePlayer.value = LivePlayer.sanitize(p.getString("live_player", null))
        _controls.value = orderFrom(p.getString("controls", null))
        _hidden.value = hiddenFrom(p.getString("hidden_controls", null), p.getBoolean("mute_seen", false))
        // r44 N15 (owner): the round 10 s buttons are off until the person turns them on (double tap still seeks).
        _extrasOff.value = p.getString("extras_off", null)?.split(',')?.mapNotNull { n -> Extra.entries.firstOrNull { it.name == n } }?.toSet() ?: DEFAULT_EXTRAS_OFF
        _barCount.value = p.getInt("bar_count", BAR_DEFAULT).coerceIn(BAR_MIN, BAR_MAX)
        _resume.value = p.getBoolean("resume", true)
        _infoOverlay.value = p.getBoolean("info_overlay", false)
        _seekStepSec.value = p.getInt("seek_step_sec", SEEK_STEP_DEFAULT).coerceIn(SEEK_STEP_MIN, SEEK_STEP_MAX)
        _controlScale.value = ControlScale.sanitize(p.getInt("control_scale", ControlScale.DEFAULT))
        _infoFields.value = p.getString("info_fields", null)?.let { s -> s.split(',').mapNotNull { n -> InfoField.entries.firstOrNull { it.name == n } }.toSet() } ?: DEFAULT_INFO_FIELDS
        loaded = true
    }

    /**
     * r73 item 51: the saved hidden buttons. Mute is new and starts hidden: a set saved before it existed ([muteSeen]
     * false) gets it added once; after the person's next save it is theirs to show or hide. Pure.
     */
    internal fun hiddenFrom(saved: String?, muteSeen: Boolean): Set<Control> {
        val set = saved.orEmpty().split(',').mapNotNull { n -> Control.entries.firstOrNull { it.name == n } }.toSet()
        return if (saved == null || !muteSeen) set + DEFAULT_HIDDEN else set
    }

    /** Saved order, with any button added in a later version appended at the end. */
    internal fun orderFrom(saved: String?): List<Control> {
        val list = saved.orEmpty().split(',').mapNotNull { n -> Control.entries.firstOrNull { it.name == n } }.distinct()
        return list + Control.entries.filter { it !in list }
    }

    private inline fun <reified E : Enum<E>> enumOf(name: String?, fallback: E): E = enumValues<E>().firstOrNull { it.name == name } ?: fallback

    private fun edit(c: Context, block: android.content.SharedPreferences.Editor.() -> Unit) =
        c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply(block).apply()

    fun setQuality(c: Context, v: Quality) { _quality.value = v; edit(c) { putString("quality", v.name) } }
    fun setAudio(c: Context, v: AudioDefault) {
        _audio.value = v; edit(c) { putString("audio", v.name) }
        // The source lists and the audio track picker follow the same default.
        dev.asfakul.yumeiro.online.AudioLanguages.setPreferred(c, if (v == AudioDefault.SUB) dev.asfakul.yumeiro.online.AudioLanguages.ORIG else dev.asfakul.yumeiro.online.AudioLanguages.DUB_OTHER)
    }
    /**
     * #109 item 4: the ordered list. The first language also orders the source list (links in that language first);
     * clearing the list gives that back to Default audio (Sub / Dub).
     */
    fun setAudioLangs(c: Context, v: List<String>) {
        val list = AudioPriority.parse(AudioPriority.encode(v))
        _audioLangs.value = list; edit(c) { putString("audio_langs", AudioPriority.encode(list)) }
        dev.asfakul.yumeiro.online.AudioLanguages.setPreferred(c, list.firstOrNull()
            ?: if (_audio.value == AudioDefault.SUB) dev.asfakul.yumeiro.online.AudioLanguages.ORIG else dev.asfakul.yumeiro.online.AudioLanguages.DUB_OTHER)
    }
    fun setSeekStep(c: Context, sec: Int) { val v = sec.coerceIn(SEEK_STEP_MIN, SEEK_STEP_MAX); _seekStepSec.value = v; edit(c) { putInt("seek_step_sec", v) } }
    fun setSpeed(c: Context, v: Float) { _speed.value = v; edit(c) { putFloat("speed", v) } }
    fun setAnimeSpeed(c: Context, v: Float) { _animeSpeed.value = v; edit(c) { putFloat("speed_anime", v) } }

    /** Pure (r76 Q3b): the speed a video starts at. Live is always 1x; anime uses its own default when set. */
    fun startSpeed(general: Float, anime: Float, isAnime: Boolean, isLive: Boolean): Float = when {
        isLive -> 1f
        isAnime && anime > 0f -> anime
        else -> general
    }
    fun setDecoder(c: Context, v: Decoder) { _decoder.value = v; edit(c) { putString("decoder", v.name) } }
    fun setEngine(c: Context, v: Engine) { _engine.value = v; edit(c) { putString("engine", v.name) } }
    fun setRenderer(c: Context, v: Renderer) { _renderer.value = v; edit(c) { putString("renderer", v.name) } }
    fun setTrailerDub(c: Context, v: Boolean) { _trailerDub.value = v; edit(c) { putString("trailer_dub", v.toString()) } }
    fun setHeroTrailer(c: Context, v: HeroTrailer) { _heroTrailer.value = v; edit(c) { putString("hero_trailer", v.name) } }
    fun setAnime4k(c: Context, v: Boolean) { _anime4k.value = v; edit(c) { putBoolean("anime4k", v) } }
    fun setGpuTier(c: Context, v: GpuTier) { _gpuTier.value = v; edit(c) { putString("gpu_tier", v.name) } }
    fun setExternalApp(c: Context, pkg: String) { _externalApp.value = pkg; edit(c) { putString("external_app", pkg) } }
    fun setLivePlayer(c: Context, v: String) { val s = LivePlayer.sanitize(v); _livePlayer.value = s; edit(c) { putString("live_player", s) } }
    fun setDefaultPlayer(c: Context, v: DefaultPlayer) { _defaultPlayer.value = v; edit(c) { putString("default_player", v.name) } }
    fun setControls(c: Context, order: List<Control>, hidden: Set<Control>) {
        _controls.value = order; _hidden.value = hidden
        edit(c) { putString("controls", order.joinToString(",") { it.name }); putString("hidden_controls", hidden.joinToString(",") { it.name }); putBoolean("mute_seen", true) }
    }
    fun setExtra(c: Context, e: Extra, on: Boolean) {
        val next = if (on) _extrasOff.value - e else _extrasOff.value + e
        _extrasOff.value = next; edit(c) { putString("extras_off", next.joinToString(",") { it.name }) }
    }
    fun setBarCount(c: Context, n: Int) { val v = n.coerceIn(BAR_MIN, BAR_MAX); _barCount.value = v; edit(c) { putInt("bar_count", v) } }

    /** PC-1: where each top-bar button shows: on the bar (first [barCount] shown), in More, or hidden. Pure. */
    enum class Place { BAR, MORE, HIDDEN }
    fun placeOf(order: List<Control>, hidden: Set<Control>, barCount: Int): Map<Control, Place> {
        var shown = 0
        return order.associateWith { c -> if (c in hidden) Place.HIDDEN else if (shown++ < barCount) Place.BAR else Place.MORE }
    }

    fun setResume(c: Context, v: Boolean) { _resume.value = v; edit(c) { putBoolean("resume", v) } }
    fun setInfoOverlay(c: Context, v: Boolean) { _infoOverlay.value = v; edit(c) { putBoolean("info_overlay", v) } }
    fun setInfoFields(c: Context, v: Set<InfoField>) { _infoFields.value = v; edit(c) { putString("info_fields", v.joinToString(",") { it.name }) } }

    /** Moves [control] one place up (-1) or down (+1) in [order]. Pure so it is unit-tested. */
    fun move(order: List<Control>, control: Control, by: Int): List<Control> {
        val i = order.indexOf(control); val j = i + by
        if (i < 0 || j !in order.indices) return order
        return order.toMutableList().apply { removeAt(i); add(j, control) }
    }
}
