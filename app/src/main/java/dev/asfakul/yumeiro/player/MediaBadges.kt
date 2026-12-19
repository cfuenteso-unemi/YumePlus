/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.player

import androidx.media3.common.C
import androidx.media3.common.Format

/**
 * r55 item 21: the short media badges under the player title (owner reference: resolution, codec, bit depth, audio
 * format and channels): "1080p", "HEVC", "10-bit", "HDR10", "E-AC-3 5.1". Built from the formats that are playing.
 * Unknown parts are left out. Pure.
 */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class]) // Format.colorInfo / lumaBitdepth, pinned Media3
object MediaBadges {
    fun of(video: Format?, audio: Format?): List<String> = video(
        width = video?.width ?: Format.NO_VALUE,
        height = video?.height ?: Format.NO_VALUE,
        mime = video?.sampleMimeType,
        bitDepth = video?.colorInfo?.lumaBitdepth ?: Format.NO_VALUE,
        transfer = video?.colorInfo?.colorTransfer ?: Format.NO_VALUE,
    ) + listOfNotNull(audio(audio?.sampleMimeType, audio?.channelCount ?: Format.NO_VALUE))

    /** "1080p", "HEVC", "10-bit", "HDR10" (the parts that are known). */
    fun video(width: Int, height: Int, mime: String?, bitDepth: Int, transfer: Int): List<String> = buildList {
        if (width > 0 && height > 0) add(resolution(minOf(width, height)))
        videoCodec(mime)?.let { add(it) }
        if (bitDepth > 8) add("$bitDepth-bit")
        when {
            mime == "video/dolby-vision" -> add("DV")
            transfer == C.COLOR_TRANSFER_ST2084 -> add("HDR10")
            transfer == C.COLOR_TRANSFER_HLG -> add("HLG")
        }
    }

    /** "E-AC-3 5.1", "AAC", "2.0", or null when nothing is known. */
    fun audio(mime: String?, channels: Int): String? {
        val parts = listOfNotNull(audioCodec(mime), channelLabel(channels))
        return parts.joinToString(" ").ifEmpty { null }
    }

    fun resolution(shortSide: Int): String = when (val h = QualityEngine.snap(shortSide)) {
        4320 -> "8K"; 2160 -> "4K"; else -> "${h}p"
    }

    fun videoCodec(mime: String?): String? = when (mime) {
        "video/avc" -> "H.264"; "video/hevc" -> "HEVC"; "video/av01" -> "AV1"; "video/x-vnd.on2.vp9" -> "VP9"
        "video/x-vnd.on2.vp8" -> "VP8"; "video/mp4v-es" -> "MPEG-4"; "video/mpeg2" -> "MPEG-2"; "video/dolby-vision" -> "HEVC"
        else -> null
    }

    fun audioCodec(mime: String?): String? = when (mime) {
        "audio/mp4a-latm" -> "AAC"; "audio/ac3" -> "AC-3"; "audio/eac3" -> "E-AC-3"; "audio/eac3-joc" -> "Atmos"
        "audio/opus" -> "Opus"; "audio/vorbis" -> "Vorbis"; "audio/flac" -> "FLAC"; "audio/mpeg" -> "MP3"
        "audio/true-hd" -> "TrueHD"; "audio/vnd.dts", "audio/vnd.dts.hd" -> "DTS"; "audio/raw" -> "PCM"
        else -> null
    }

    fun channelLabel(n: Int): String? = when (n) {
        1 -> "1.0"; 2 -> "2.0"; 6 -> "5.1"; 8 -> "7.1"; else -> if (n > 2) "${n}ch" else null
    }
}
