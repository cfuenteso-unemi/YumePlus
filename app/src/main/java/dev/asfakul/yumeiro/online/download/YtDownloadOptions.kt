/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.download

import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.R

/**
 * Every YouTube quality we can save, built from the streams NewPipe Extractor reports.
 * Pure → unit-tested; [dev.asfakul.yumeiro.online.download.YtDownloads] maps StreamInfo into it.
 *
 * YouTube serves HD as separate video and audio. We download both and join them on the phone
 * with Android's own MediaMuxer (the approach NewPipe takes with its own muxers, without
 * bundling yt-dlp + ffmpeg): MP4 video (H.264 / AV1) + AAC, or WebM VP9 + Opus.
 */
object YtDownloadOptions {
    /** r62 item 6: first Android with an AV1 decoder (Android 10); AV1 downloads are offered from here. */
    const val AV1_MIN_SDK = 29

    /** OL-12: audio itag "best audio, picked when the download starts" (bulk playlist downloads). */
    const val AUTO_AUDIO = -2

    /** OL-12: the choice a playlist batch queues for every song (resolved by [bestAudio] at start). */
    val AUTO_AUDIO_CHOICE = Choice(label = tr(R.string.best_audio, "Best audio"), detail = tr(R.string.m4a_when_offered, "M4A when offered"), videoItag = -1, audioItag = AUTO_AUDIO, container = "m4a", sizeBytes = -1, audioOnly = true)

    /** r37 item 28: the playlist-batch choice for [format] (WebM when Opus is asked for, else M4A). */
    fun autoAudioChoice(format: AudioFormat): Choice =
        if (format == AudioFormat.OPUS) AUTO_AUDIO_CHOICE.copy(detail = "WebM · Opus", container = "webm") else AUTO_AUDIO_CHOICE

    /**
     * OL-12: best audio-only choice of [choices]: M4A (AAC, plays everywhere) first, then any; highest bitrate.
     * r37 item 28: [format] from Settings → YouTube picks the container first (M4A or WebM Opus) when offered.
     */
    fun bestAudio(choices: List<Choice>, format: AudioFormat = AudioFormat.AUTO): Choice? {
        val audio = choices.filter { it.audioOnly && it.audioItag > 0 }
        if (audio.isNotEmpty() && audio.first().preferred) return audio.first()
        fun kbps(c: Choice) = c.label.filter(Char::isDigit).toIntOrNull() ?: 0
        val first = if (format == AudioFormat.OPUS) "webm" else "m4a"
        return audio.filter { it.container == first }.maxByOrNull(::kbps) ?: audio.maxByOrNull(::kbps)
    }

    /** r37 item 28: audio format for downloads (Settings → YouTube). AUTO = M4A (AAC) when offered, it plays everywhere. */
    enum class AudioFormat(val label: String, val container: String?) {
        AUTO("Auto", null), M4A("M4A · AAC", "m4a"), OPUS("WebM · Opus", "webm");
        companion object { fun from(s: String?): AudioFormat = entries.firstOrNull { it.name == s } ?: AUTO }
    }

    /** r34 item 27: preferred video codec for downloads (Settings → YouTube). AUTO = H.264 first (plays everywhere). */
    enum class Codec(val label: String) {
        AUTO("Auto"), H264("H.264"), VP9("VP9"), AV1("AV1");
        companion object { fun from(s: String?): Codec = entries.firstOrNull { it.name == s } ?: AUTO }
    }

    /** r34 item 27: what Settings → YouTube asks for. [audioRate] in Hz, 0 = Auto (highest). */
    data class Pref(val codec: Codec = Codec.AUTO, val audioRate: Int = 0, val audioFormat: AudioFormat = AudioFormat.AUTO)

    /** [bitrate] in bits per second (0 = unknown): r48 item 23 estimates the size from it when YouTube sends none. */
    data class Video(val itag: Int, val height: Int, val fps: Int, val container: String, val codec: String, val size: Long, val videoOnly: Boolean, val bitrate: Int = 0)
    data class Audio(val itag: Int, val bitrate: Int, val container: String, val codec: String, val size: Long, val original: Boolean = true, val sampleRate: Int = 0)

    /** r48 item 23: the stream's real size, else bitrate × length (estimated = true), else 0. Pure. */
    internal fun sizeOrEstimate(size: Long, bps: Int, durationSec: Long): Pair<Long, Boolean> = when {
        size > 0 -> size to false
        bps > 0 && durationSec > 0 -> (bps.toLong() * durationSec / 8) to true
        else -> 0L to false
    }

    /**
     * "123 MB", "≈123 MB" for an estimate, "" when unknown. r62 item 6: in the same units as the popup's size line
     * ([DownloadSize.sizeText], 1 MB = 2^20 bytes) so a chip and the size line never show two numbers for one file.
     */
    internal fun sizeLabel(bytes: Long, estimated: Boolean): String =
        (if (bytes <= 0) "" else if (bytes < 1L shl 20) "<1 MB" else DownloadSize.sizeText(bytes)).let { if (it.isNotBlank() && estimated) "≈$it" else it }

    private fun khz(hz: Int): String = when {
        hz <= 0 -> ""
        hz % 1000 == 0 -> "${hz / 1000} kHz"
        hz % 100 == 0 -> String.format(java.util.Locale.US, "%.1f kHz", hz / 1000.0)
        else -> String.format(java.util.Locale.US, "%.2f kHz", hz / 1000.0)
    }

    /** Best audio of [list] for [pref]: the asked sample rate when offered, else the highest; then bitrate. */
    internal fun pickAudio(list: List<Audio>, pref: Pref): Audio? {
        val asked = if (pref.audioRate > 0) list.filter { it.sampleRate == pref.audioRate } else emptyList()
        return asked.ifEmpty { list }.sortedWith(compareByDescending<Audio> { if (pref.audioRate > 0) 0 else it.sampleRate }.thenByDescending { it.bitrate }).firstOrNull()
    }

    data class Choice(
        val label: String,
        val detail: String,
        val videoItag: Int,
        val audioItag: Int,
        /** Output container: mp4, webm (video), m4a, webm (audio only). */
        val container: String,
        val sizeBytes: Long,
        val audioOnly: Boolean,
        val height: Int = 0,
        /** r34 item 27: audio sample rate in Hz (0 = unknown). */
        val sampleRate: Int = 0,
        /** r34 item 27: matches the codec / sample rate picked in Settings → YouTube (listed first). */
        val preferred: Boolean = false,
        /** r37 item 12: video codec name ("H.264", "VP9", "AV1"); empty for audio only. */
        val codec: String = "",
        /** r44 N7: the audio's codec ("AAC", "Opus"): the sound saved with the video, or the audio-only file's. */
        val audioCodec: String = "",
        /** r44 N7: the audio's bitrate in kbps (0 = unknown). */
        val audioKbps: Int = 0,
        /** r48 item 23: [sizeBytes] is worked out from the bitrate (YouTube sent no size). */
        val sizeEstimated: Boolean = false,
    )

    internal fun codecName(c: String): String = c.lowercase().let {
        when {
            it.startsWith("avc") -> "H.264"; it.startsWith("av01") -> "AV1"; it.startsWith("vp9") || it.startsWith("vp09") -> "VP9"
            it.startsWith("mp4a") -> "AAC"; it.startsWith("opus") -> "Opus"; it.startsWith("vorbis") -> "Vorbis"
            else -> c.substringBefore('.').uppercase().ifBlank { "?" }
        }
    }

    /**
     * Muxable on this Android version. r62 item 6: AV1 in MP4 from Android 10 (the platform MediaMuxer writes AV1 only
     * from Android 14, so [MediaMux] joins it with Media3's MP4 writer below that; Android 10 is also the first with an
     * AV1 decoder, so an AV1 file saved on Android 9 or older could not play there anyway).
     */
    fun muxable(v: Video, sdk: Int): Boolean {
        val c = v.codec.lowercase()
        return when (v.container) {
            "mp4" -> c.startsWith("avc") || (c.startsWith("av01") && sdk >= AV1_MIN_SDK) || c.startsWith("hev") || c.startsWith("hvc")
            "webm" -> c.startsWith("vp9") || c.startsWith("vp09") || c.startsWith("vp8")
            else -> false
        }
    }

    fun mb(bytes: Long): String = when {
        bytes <= 0 -> ""
        bytes >= 1_000_000_000 -> String.format(java.util.Locale.US, "%.1f GB", bytes / 1e9)
        bytes < 1_000_000 -> "<1 MB"
        else -> String.format(java.util.Locale.US, "%.0f MB", bytes / 1e6)
    }

    fun build(videos: List<Video>, audios: List<Audio>, sdk: Int, pref: Pref = Pref(), durationSec: Long = 0): List<Choice> {
        fun vSize(v: Video) = sizeOrEstimate(v.size, v.bitrate, durationSec)
        fun aSize(a: Audio) = sizeOrEstimate(a.size, a.bitrate, durationSec)
        val main = audios.filter { it.original }.ifEmpty { audios }
        val bestM4a = pickAudio(main.filter { it.container == "m4a" }, pref)
        val bestWebmA = pickAudio(main.filter { it.container == "webm" }, pref)
        val out = ArrayList<Choice>()
        // r37 item 12: every codec of every resolution + frame rate (H.264, VP9, AV1 …), the one Settings → YouTube
        // prefers first (Auto: H.264, plays everywhere), then VP9, AV1. One file per codec: the largest (best) one.
        val split = videos.filter { it.videoOnly && it.height > 0 && muxable(it, sdk) }
        split.groupBy { it.height to (if (it.fps > 30) 60 else 30) }
            .toSortedMap(compareByDescending<Pair<Int, Int>> { it.first }.thenByDescending { it.second })
            .forEach { (key, list) ->
              list.filter { v -> if (v.container == "mp4") bestM4a != null else bestWebmA != null }
                .sortedWith(compareBy<Video>({ codecRank(it.codec, pref.codec) }, { -it.size }))
                .distinctBy { codecName(it.codec) }
                .forEach { pick ->
                val a = if (pick.container == "mp4") bestM4a!! else bestWebmA!!
                // r48 item 23: video + its audio; a part YouTube sent no size for is worked out from its bitrate.
                val (vs, ve) = vSize(pick); val (asz, ae) = aSize(a)
                val total = if (vs > 0 && asz > 0) vs + asz else 0
                val est = total > 0 && (ve || ae)
                out += Choice(
                    label = "${key.first}p" + if (key.second == 60) "60" else "",
                    detail = listOf(pick.container.uppercase(), codecName(pick.codec), "${codecName(a.codec)} ${khz(a.sampleRate)}".trim(), sizeLabel(total, est)).filter { it.isNotBlank() }.joinToString(" · "),
                    videoItag = pick.itag, audioItag = a.itag, container = pick.container, sizeBytes = total, audioOnly = false, height = key.first,
                    sampleRate = a.sampleRate, preferred = pref.codec == Codec.AUTO || codecRank(pick.codec, pref.codec) < 0,
                    codec = codecName(pick.codec), audioCodec = codecName(a.codec), audioKbps = a.bitrate / 1000, sizeEstimated = est,
                )
                }
            }
        // Ready-made (muxed) files cover qualities the split list lacks (usually 360p).
        videos.filter { !it.videoOnly && it.height > 0 }.sortedByDescending { it.height }.forEach { v ->
            val (vs, ve) = vSize(v)
            if (out.none { !it.audioOnly && it.height == v.height }) out += Choice(
                label = "${v.height}p", detail = listOf(v.container.uppercase(), codecName(v.codec), sizeLabel(vs, ve)).filter { it.isNotBlank() }.joinToString(" · "),
                videoItag = v.itag, audioItag = -1, container = v.container, sizeBytes = vs, audioOnly = false, height = v.height,
                codec = codecName(v.codec), audioCodec = if (v.container == "mp4") "AAC" else "", sizeEstimated = ve,
            )
        }
        out.sortByDescending { it.height } // stable: the preferred codec stays first within a height
        // Audio only (music): every bitrate, original language track.
        // r34 item 27: the audio that matches Settings → YouTube (rate, Auto = highest) comes first.
        val audioPool = main.filter { it.container == "m4a" || it.container == "webm" }
        // r37 item 28: the audio format asked for in Settings (M4A or WebM Opus) comes first when the video offers it.
        val formatPool = pref.audioFormat.container?.let { c -> audioPool.filter { it.container == c } }.orEmpty().ifEmpty { audioPool }
        val bestAudio = pickAudio(formatPool, pref)
        audioPool.sortedWith(compareByDescending<Audio> { it == bestAudio }.thenByDescending { it.bitrate }).forEach { a ->
            val (asz, ae) = aSize(a)
            out += Choice(
                label = "Audio ${(a.bitrate / 1000).coerceAtLeast(1)} kbps",
                detail = listOf(if (a.container == "m4a") "M4A" else "WebM", codecName(a.codec), khz(a.sampleRate), sizeLabel(asz, ae)).filter { it.isNotBlank() }.joinToString(" · "),
                videoItag = -1, audioItag = a.itag, container = a.container, sizeBytes = asz, audioOnly = true, sizeEstimated = ae,
                sampleRate = a.sampleRate, preferred = a == bestAudio && (pref.audioRate > 0 || pref.audioFormat != AudioFormat.AUTO),
                audioCodec = codecName(a.codec), audioKbps = (a.bitrate / 1000).coerceAtLeast(1),
            )
        }
        return out.distinctBy { Triple(it.videoItag, it.audioItag, it.audioOnly) }
    }

    private fun codecOf(c: String): Codec? = c.lowercase().let { when { it.startsWith("avc") -> Codec.H264; it.startsWith("vp9") || it.startsWith("vp09") -> Codec.VP9; it.startsWith("av01") -> Codec.AV1; else -> null } }

    /** Lower first. The codec asked for in Settings ranks -1; the rest keep H.264, VP9, AV1 (plays everywhere first). */
    private fun codecRank(c: String, preferred: Codec = Codec.AUTO): Int {
        val k = codecOf(c)
        if (preferred != Codec.AUTO && k == preferred) return -1
        return when (k) { Codec.H264 -> 0; Codec.VP9 -> 1; Codec.AV1 -> 2; else -> 3 }
    }
}
