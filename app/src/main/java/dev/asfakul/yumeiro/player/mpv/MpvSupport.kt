/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.asfakul.yumeiro.player.mpv

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import com.google.common.collect.ImmutableList
import dev.asfakul.yumeiro.stream.StreamRequest
import `is`.xyz.mpv.MPVNode
import java.util.Locale

private val FONT_UNSAFE = Regex("[,=\\r\\n\"]")

/** r77: software decoding is on when the stall check turned it on, or libmpv already chose it ("no"). Pure. */
fun decodesInSoftware(switched: Boolean, hwdecCurrent: String): Boolean = switched || hwdecCurrent == "no"

/** r65: the libmpv settings Yumeiro uses (pure, unit-tested in MpvSupportTest). */
object MpvOptions {
    /** Hardware decoding first (MediaCodec, copied back); see [hardwareStalled] for the way out when it gives nothing. */
    const val HWDEC = "mediacodec-copy"

    /** r66: how long a file that should be playing may show no picture before mpv decodes it in software. */
    const val HW_STALL_MS = 6_000L

    /** r66: what the stall check looks at, read from the player at one moment. */
    data class Playing(val loaded: Boolean, val wanted: Boolean, val buffering: Boolean, val hasSurface: Boolean, val frame: Boolean, val posS: Double, val software: Boolean) {
        /** A picture came, the clock moved or software decoding is already on: nothing more to watch. */
        val settled: Boolean get() = frame || posS >= STALL_POS_S || software
    }

    /**
     * r66: the hardware decoder is stuck: the file is loaded and should play (not paused, not waiting for the
     * network), a picture can be shown, yet no frame came and the clock did not move. Pure.
     */
    fun hardwareStalled(p: Playing): Boolean = p.loaded && p.wanted && !p.buffering && p.hasSurface && !p.settled

    /** r66: the stall check runs again later (paused or buffering, not started yet). */
    fun watchAgain(p: Playing): Boolean = p.loaded && !p.settled

    private const val STALL_POS_S = 0.25

    /** What one file needs: the address to open, plain string properties and string-list properties. */
    data class File(val url: String, val strings: Map<String, String>, val lists: Map<String, List<String>>)

    /**
     * Set once when libmpv starts. Hardware decoding first (MediaCodec, copied back so the GPU output and filters
     * work), software FFmpeg when the phone has no decoder for the codec. That fallback is the reason mpv is here.
     */
    fun global(lowEnd: Boolean, caFile: String): Map<String, String> = linkedMapOf(
        // r65 (online player, run 51264845173): no picture output until a surface is attached. With "gpu" here a
        // file opened before the surface made libmpv fail its video output ("Missing surface pointer") and play the
        // file without video; the surface turns "gpu" on when it arrives.
        "vo" to "null",
        "gpu-context" to "android",
        "opengl-es" to "yes",
        "hwdec" to HWDEC,
        "hwdec-codecs" to "h264,hevc,mpeg4,mpeg2video,vp8,vp9,av1",
        "ao" to "audiotrack,opensles",
        "audio-set-media-role" to "yes",
        "tls-verify" to "yes",
        "tls-ca-file" to caFile,
        "cache" to "yes",
        "demuxer-max-bytes" to if (lowEnd) "48MiB" else "150MiB",
        "demuxer-max-back-bytes" to if (lowEnd) "16MiB" else "50MiB",
        "network-timeout" to "30",
        "keep-open" to "yes",
        "save-position-on-quit" to "no",
        "input-default-bindings" to "no",
        "idle" to "yes",
        "sub-ass" to "yes",
        "sub-auto" to "no",
        "subs-with-matching-audio" to "yes",
        // r77 (run 51990788245, R65 wmv first frame 8.6 s): mpv's own Lua scripts are not used (Yumeiro draws its own
        // controls and resolves links itself), but the on-screen controller set up libass right after the first frame
        // and scanned every system font on mpv's play thread (4 s with no picture moving). Off: subtitles still use
        // libass, only when a file has them.
        "osc" to "no",
        "ytdl" to "no",
        "load-stats-overlay" to "no",
        "load-console" to "no",
        "load-auto-profiles" to "no",
    )

    /**
     * 22-Dec item 18: libmpv's subtitle font. [family] null = libass's default; otherwise text subtitles use it and
     * ASS / SSA styles take it too (only the font is overridden). Commas and '=' would split mpv's list. Pure.
     */
    fun subtitleFont(family: String?): Map<String, String> {
        val f = family?.replace(FONT_UNSAFE, " ")?.trim()?.takeIf { it.isNotEmpty() }
        return linkedMapOf(
            "sub-font" to (f ?: "sans-serif"),
            "sub-ass-style-overrides" to (f?.let { "FontName=$it" } ?: ""),
        )
    }

    /**
     * Owner 2026-12-23 (22-Dec item 18, "it should support all kind of file type"): the subtitle style for every
     * subtitle libmpv draws: SRT, VTT, TTML and other text subtitles take size, colour, edge, bold and height; ASS / SSA
     * take the size and font, and everything else as well when "keep the file's styling" is off. [style] null = follow
     * Android's caption settings, already turned into a style by the caller ([fromSystem]). Pure.
     */
    fun subtitleLook(style: dev.asfakul.yumeiro.player.SubtitleStyle, color: Int = style.color.argb): Map<String, String> {
        val s = dev.asfakul.yumeiro.player.SubtitleStyleSettings.sanitize(style)
        val box = s.edge == dev.asfakul.yumeiro.player.SubtitleStyle.Edge.BOX
        return linkedMapOf(
            "sub-scale" to String.format(Locale.US, "%.2f", s.size),
            "sub-color" to argb(color),
            "sub-bold" to if (s.bold) "yes" else "no",
            "sub-border-style" to if (box) "background-box" else "outline-and-shadow",
            "sub-back-color" to if (box) argb(BOX_ARGB) else argb(0),
            "sub-border-size" to when (s.edge) { dev.asfakul.yumeiro.player.SubtitleStyle.Edge.OUTLINE -> "3"; dev.asfakul.yumeiro.player.SubtitleStyle.Edge.BOX -> "2"; else -> "0" },
            "sub-shadow-offset" to if (s.edge == dev.asfakul.yumeiro.player.SubtitleStyle.Edge.SHADOW) "2" else "0",
            // mpv's margin is in pixels of a 720-line picture; 22 is its own default.
            "sub-margin-y" to (DEFAULT_MARGIN + (s.lift * PICTURE_LINES).toInt()).toString(),
            "sub-ass-override" to if (s.keepFileStyling) "scale" else "force",
        )
    }

    /** mpv's colour text: #AARRGGBB. */
    fun argb(c: Int): String = String.format(Locale.US, "#%08X", c)

    /** Android's caption settings as a style and its text colour (the Media3 side follows them too). Pure. */
    fun fromSystem(scale: Float, foreground: Int, edgeType: Int, background: Int): Pair<dev.asfakul.yumeiro.player.SubtitleStyle, Int> {
        val edge = when {
            android.graphics.Color.alpha(background) > 0 -> dev.asfakul.yumeiro.player.SubtitleStyle.Edge.BOX
            edgeType == EDGE_DROP_SHADOW -> dev.asfakul.yumeiro.player.SubtitleStyle.Edge.SHADOW
            edgeType == EDGE_NONE -> dev.asfakul.yumeiro.player.SubtitleStyle.Edge.NONE
            else -> dev.asfakul.yumeiro.player.SubtitleStyle.Edge.OUTLINE
        }
        val color = if (android.graphics.Color.alpha(foreground) == 0) android.graphics.Color.WHITE else foreground
        return dev.asfakul.yumeiro.player.SubtitleStyle(followSystem = true, size = scale, edge = edge) to color
    }

    private const val BOX_ARGB = 0xB3000000.toInt()
    private const val DEFAULT_MARGIN = 22
    private const val PICTURE_LINES = 720
    private const val EDGE_NONE = 0
    private const val EDGE_DROP_SHADOW = 2

    /** mpv takes seconds as text. */
    fun seconds(ms: Long): String = String.format(Locale.US, "%.3f", ms / 1000.0)

    /**
     * Everything for one file: the resolved address, its User-Agent and headers (Referer, Origin, Cookie and the
     * source's own), separate audio tracks the source gives (played together with the video, like Media3's
     * merging source), side-loaded subtitles and where to start.
     */
    fun loadOptions(
        request: StreamRequest?, uri: String, startMs: Long, subtitles: List<String>,
        cookies: Cookies = Cookies(),
    ): File {
        val (headers, passAgent) = withCookies(request?.requestHeaders().orEmpty(), cookies.jar, cookies.pass)
        val ua = passAgent ?: request?.userAgent?.takeIf { it.isNotBlank() } ?: headers.entries.firstOrNull { it.key.equals("User-Agent", true) }?.value
        val strings = linkedMapOf(
            "start" to if (startMs > 0L && startMs != C.TIME_UNSET) seconds(startMs) else "none",
            "user-agent" to (ua ?: DEFAULT_UA),
        )
        val fields = headers.filterKeys { !it.equals("User-Agent", true) }
            .filter { (k, v) -> k.isNotBlank() && v.isNotBlank() && '\n' !in v && '\r' !in v }
            .map { (k, v) -> "$k: $v" }
        return File(
            url = request?.url ?: uri,
            strings = strings,
            lists = linkedMapOf(
                "http-header-fields" to fields,
                "audio-files" to request?.audioTracks.orEmpty().map { it.url },
                "sub-files" to subtitles.distinct(),
            ),
        )
    }

    /** The cookies the app holds for one stream: the shared client's [jar] and a passed browser check ([pass]). */
    data class Cookies(val jar: Map<String, String> = emptyMap(), val pass: Pair<Map<String, String>, String>? = null)

    /**
     * 22-Dec item 20: libmpv fetches with its own HTTP stack, so it never saw the cookies Media3 gets from the shared
     * client: the stream server's session cookies ([jar]) and a passed browser check for the host ([pass]: cookies and
     * the agent that earned them). The source's own Cookie names win; a pass the source brings itself is left alone.
     * Returns the headers and, when the app's pass is used, the agent to send with it. Pure.
     */
    fun withCookies(headers: Map<String, String>, jar: Map<String, String>, pass: Pair<Map<String, String>, String>?): Pair<Map<String, String>, String?> {
        val key = headers.keys.firstOrNull { it.equals("Cookie", true) }
        val own = key?.let { headers[it] }.orEmpty().split(';').mapNotNull { part ->
            part.substringBefore('=').trim().takeIf { it.isNotEmpty() }?.let { it to part.substringAfter('=', "").trim() }
        }.toMap()
        val usePass = pass != null && own.keys.none { it == "cf_clearance" }
        val merged = own + (jar + (if (usePass) pass!!.first else emptyMap())).filterKeys { it !in own }
        if (merged == own) return headers to null
        val out = headers.filterKeys { it != key } + ("Cookie" to merged.entries.joinToString("; ") { "${it.key}=${it.value}" })
        return out to (if (usePass) pass!!.second else null)
    }

    /** The same browser-like default the extension client sends when a source gives none. */
    const val DEFAULT_UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36"
}

/** r65: libmpv's track list in Media3's shape, and Media3's track choices back to mpv (pure, unit-tested). */
@OptIn(UnstableApi::class)
object MpvTracks {
    data class Track(
        val id: Int, val type: String, val lang: String?, val title: String?, val codec: String?,
        val selected: Boolean, val default: Boolean, val channels: Int?, val w: Int?, val h: Int?,
    )

    fun parse(node: MPVNode): List<Track> = node.asArray().orEmpty().mapNotNull { t ->
        val id = t["id"]?.asInt()?.toInt() ?: return@mapNotNull null
        val type = t["type"]?.asString() ?: return@mapNotNull null
        Track(
            id = id, type = type, lang = t["lang"]?.asString(), title = t["title"]?.asString(),
            codec = t["codec"]?.asString(), selected = t["selected"]?.asBoolean() == true,
            default = t["default"]?.asBoolean() == true, channels = t["demux-channel-count"]?.asInt()?.toInt(),
            w = t["demux-w"]?.asInt()?.toInt(), h = t["demux-h"]?.asInt()?.toInt(),
        )
    }

    fun toTracks(list: List<Track>): Tracks =
        if (list.isEmpty()) Tracks.EMPTY else Tracks(ImmutableList.copyOf(list.map { MpvPlayer.group(it) }))

    /**
     * Media3's choice to mpv: an explicit override of an mpv track wins, a switched-off subtitle type means none,
     * and otherwise the preferred languages decide (mpv's alang / slang).
     */
    fun selection(p: TrackSelectionParameters, tracks: List<Track>): Map<String, String> {
        val out = linkedMapOf<String, String>()
        p.preferredAudioLanguages.takeIf { it.isNotEmpty() }?.let { out["alang"] = it.joinToString(",") }
        p.preferredTextLanguages.takeIf { it.isNotEmpty() }?.let { out["slang"] = it.joinToString(",") }
        p.overrides.values.forEach { o -> overrideOf(o.mediaTrackGroup.id, tracks)?.let { (k, v) -> out[k] = v } }
        if (C.TRACK_TYPE_TEXT in p.disabledTrackTypes) out["sid"] = "no"
        if (C.TRACK_TYPE_AUDIO in p.disabledTrackTypes) out["aid"] = "no"
        return out
    }

    private val OVERRIDE_KEYS = mapOf("audio" to "aid", "sub" to "sid", "video" to "vid")

    /** "mpv:<type>:<id>" (MpvPlayer.group) back to mpv's aid / sid / vid, when that track still exists. */
    private fun overrideOf(groupId: String, tracks: List<Track>): Pair<String, String>? {
        val parts = groupId.split(':').takeIf { it.size == 3 && it[0] == "mpv" }
        val key = parts?.let { OVERRIDE_KEYS[it[1]] }
        val n = parts?.get(2)?.toIntOrNull()
        val exists = parts != null && n != null && tracks.any { it.type == parts[1] && it.id == n }
        return if (key != null && exists) key to "$n" else null
    }

    /** END_FILE's reason as mpv's word (libmpv may hand the number). */
    fun endReason(data: MPVNode): String? = data["reason"]?.let { r ->
        r.asString() ?: when (r.asInt()?.toInt()) { 0 -> "eof"; 2 -> "stop"; 3 -> "quit"; 4 -> "error"; 5 -> "redirect"; else -> null }
    }

    fun endError(data: MPVNode): Int = data["error"]?.asInt()?.toInt() ?: data["file_error"]?.asInt()?.toInt() ?: 0
}

/** r65: mpv's error codes as Media3's, so the existing recovery (link failover, the next source) handles them. */
object MpvErrors {
    fun code(mpvError: Int): Int = when (mpvError) {
        -13 -> PlaybackException.ERROR_CODE_IO_UNSPECIFIED // loading failed: network / HTTP, the link chain decides
        -16, -17 -> PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED
        -18 -> PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED
        -14 -> PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED
        -15 -> PlaybackException.ERROR_CODE_DECODER_INIT_FAILED
        else -> PlaybackException.ERROR_CODE_UNSPECIFIED
    }

    fun toPlaybackException(mpvError: Int): PlaybackException =
        PlaybackException("mpv could not play this file (mpv error $mpvError)", null, code(mpvError))
}

/** r70 (TV run 51340498405, api36 run 51349149340): the video track a file opens with (MpvPlayer.load / attach). */
object MpvVideoTrack {
    /** Pure: with a surface the video plays at once; without one it stays off until the surface comes. */
    fun onLoad(hasSurface: Boolean): String = if (hasSurface) "auto" else "no"

    /** Pure: the `vid` to set when a surface arrives; only a track this player turned off is turned back on. */
    fun onAttach(videoOff: Boolean): String? = if (videoOff) onLoad(hasSurface = true) else null
}
