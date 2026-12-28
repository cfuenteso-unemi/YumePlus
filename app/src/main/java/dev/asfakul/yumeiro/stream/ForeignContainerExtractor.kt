/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.stream

import androidx.annotation.OptIn
import androidx.media3.common.ParserException
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder

/**
 * r77 (api36 run 52001402367, TV run 51999705696): a WMV named `.mp4` has no extension or MIME type for
 * [dev.asfakul.yumeiro.player.mpv.MpvEngine.media3CannotRead] to catch, so Media3 tried every extractor on it. The
 * last one, the MP3 sync search, walks the first 32 KB byte by byte with ID3 peeks: 8.7 s of CPU on an emulator
 * before the file reached mpv. This extractor goes first and peeks 16 bytes. A container Media3 has no reader for
 * (ASF/WMV/WMA, RealMedia) fails at once with the same "container unsupported" parsing error the full search ends
 * with, so the existing recovery path ([dev.asfakul.yumeiro.player.RecoveryRouter.ENGINE_PARSING_CODES]) moves it to
 * mpv straight away. Every other file is untouched: sniff answers false and Media3 carries on as before.
 */
@OptIn(UnstableApi::class)
internal class ForeignContainerExtractor : Extractor {
    private val head = ByteArray(HEADER)

    // A file shorter than the header ends the peek part-way (EOFException): not one of ours.
    override fun sniff(input: ExtractorInput): Boolean = try {
        input.peekFully(head, 0, HEADER, true) && foreignContainer(head) != null
    } catch (_: java.io.EOFException) {
        false
    }

    override fun init(output: ExtractorOutput) = Unit

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int =
        throw ParserException.createForUnsupportedContainerFeature("${foreignContainer(head) ?: "foreign"} container: Media3 has no reader")

    override fun seek(position: Long, timeUs: Long) = Unit

    override fun release() = Unit

    companion object {
        const val HEADER = 16

        /** ASF header object GUID 75B22630-668E-11CF-A6D9-00AA0062CE6C (WMV, WMA, ASF), as stored on disk. */
        private val ASF = byteArrayOf(
            0x30, 0x26, 0xB2.toByte(), 0x75, 0x8E.toByte(), 0x66, 0xCF.toByte(), 0x11,
            0xA6.toByte(), 0xD9.toByte(), 0x00, 0xAA.toByte(), 0x00, 0x62, 0xCE.toByte(), 0x6C,
        )

        /** RealMedia file header ".RMF". */
        private val RMF = byteArrayOf(0x2E, 0x52, 0x4D, 0x46)

        /** The container Media3 can't read that [bytes] (the file's first bytes) start with, or null. Pure. */
        fun foreignContainer(bytes: ByteArray): String? = when {
            startsWith(bytes, ASF) -> "ASF"
            startsWith(bytes, RMF) -> "RealMedia"
            else -> null
        }

        private fun startsWith(bytes: ByteArray, magic: ByteArray): Boolean =
            bytes.size >= magic.size && magic.indices.all { bytes[it] == magic[it] }
    }
}
