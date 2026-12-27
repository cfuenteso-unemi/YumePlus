/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.download

import java.io.File
import java.io.RandomAccessFile

/**
 * R29 (seek bug): tells whether a saved video has a seek index the player can use.
 *
 * Why: an HLS stream with `EXT-X-MAP` (fMP4) and a one-track DASH stream are saved as the init segment followed by
 * every media fragment (`moof`+`mdat` pairs). That file plays, but it has no `sidx` covering it, so Media3 builds an
 * unseekable map: the player then refused every jump ("This source can't skip ahead"), offline as well. The same
 * holds for an MPEG-TS file whose clock restarts between segments. Such files are rewritten once as a normal MP4
 * ([MediaMux.remux]); everything else is left alone.
 *
 * The probe reads only box headers (8–16 bytes each, skipping payloads), so it costs a few reads even on a 4 GB file.
 */
object SeekIndex {
    enum class Kind {
        /** A normal MP4 (`moov` with sample tables), or a fragmented one whose single `sidx` covers the file. */
        INDEXED,
        /** Fragmented MP4 without a covering index: the player can't seek in it. */
        FRAGMENTED,
        /** MPEG transport stream. Seekable only while its clock is continuous; rewritten when the player says no. */
        MPEG_TS,
        /** Anything else (Matroska/WebM, audio files, unknown): left to the player. */
        OTHER,
    }

    private val TOP_LEVEL = setOf(
        "ftyp", "styp", "moov", "moof", "mdat", "sidx", "free", "skip", "emsg", "prft", "uuid", "wide", "pdin", "meta",
        "mfra", "ssix", "udta",
    )

    fun probe(file: File): Kind {
        if (!file.isFile || file.length() < 16) return Kind.OTHER
        return try { RandomAccessFile(file, "r").use { probe(it, file.length()) } } catch (_: Throwable) { Kind.OTHER }
    }

    internal fun probe(f: RandomAccessFile, length: Long): Kind {
        val head = ByteArray(16)
        f.seek(0); f.readFully(head, 0, 16)
        if (isTs(f, length, head)) return Kind.MPEG_TS
        if (type(head, 4) !in TOP_LEVEL) return Kind.OTHER
        var pos = 0L
        var sidxCovers = false
        var boxes = 0
        while (pos + 8 <= length && boxes++ < 100_000) {
            f.seek(pos); f.readFully(head, 0, 8)
            var size = u32(head, 0)
            val type = type(head, 4)
            var header = 8L
            if (size == 1L) {
                if (pos + 16 > length) break
                f.readFully(head, 8, 8); size = u64(head, 8); header = 16
            } else if (size == 0L) size = length - pos
            if (type !in TOP_LEVEL || size < header) return if (boxes == 1) Kind.OTHER else Kind.INDEXED
            when (type) {
                "moof" -> return if (sidxCovers) Kind.INDEXED else Kind.FRAGMENTED
                "sidx" -> if (!sidxCovers) sidxCovers = sidxCovers(f, pos, header, size, length)
            }
            pos += size
        }
        return Kind.INDEXED
    }

    /** True when the `sidx` at [pos] references fragments that reach (about) the end of the file. */
    private fun sidxCovers(f: RandomAccessFile, pos: Long, header: Long, size: Long, length: Long): Boolean {
        if (size < header + 24) return false
        val b = ByteArray(16)
        f.seek(pos + header); f.readFully(b, 0, 4)
        val version = b[0].toInt()
        f.skipBytes(8) // reference_ID, timescale
        val firstOffset: Long
        if (version == 0) { f.readFully(b, 0, 8); firstOffset = u32(b, 4) } else { f.readFully(b, 0, 16); firstOffset = u64(b, 8) }
        f.readFully(b, 0, 4)
        val count = ((b[2].toInt() and 0xff) shl 8) or (b[3].toInt() and 0xff)
        var sum = 0L
        val entry = ByteArray(12)
        for (i in 0 until count) {
            if (f.filePointer + 12 > pos + size) return false
            f.readFully(entry); sum += u32(entry, 0) and 0x7fffffffL
        }
        return pos + size + firstOffset + sum >= length - 1024
    }

    private fun isTs(f: RandomAccessFile, length: Long, head: ByteArray): Boolean {
        if (head[0] != 0x47.toByte() || length < 188 * 3) return false
        val b = ByteArray(1)
        for (k in 1..2) { f.seek(188L * k); f.readFully(b); if (b[0] != 0x47.toByte()) return false }
        return true
    }

    private fun type(b: ByteArray, o: Int): String = String(CharArray(4) { (b[o + it].toInt() and 0xff).toChar() })
    private fun u32(b: ByteArray, o: Int): Long =
        ((b[o].toLong() and 0xff) shl 24) or ((b[o + 1].toLong() and 0xff) shl 16) or ((b[o + 2].toLong() and 0xff) shl 8) or (b[o + 3].toLong() and 0xff)
    private fun u64(b: ByteArray, o: Int): Long = (u32(b, o) shl 32) or u32(b, o + 4)

    /**
     * After a download: rewrites [part] as an indexed MP4 when it is fragmented without an index (always) or an
     * MPEG-TS file (when [tsToo]; HLS TS is already remuxed by [MediaMux.tsToMp4]). Needs room for a second copy
     * ([freeBytes] below 0 = unknown). Returns "mp4" when [part] is now an indexed MP4, null when it was left as it was.
     * A pause or delete during the rewrite is rethrown; any other failure keeps the original file (it still plays).
     */
    fun ensure(part: File, freeBytes: Long, tsToo: Boolean = false, keepGoing: () -> Boolean = { true }): String? {
        val kind = probe(part)
        if (kind != Kind.FRAGMENTED && !(tsToo && kind == Kind.MPEG_TS)) return null
        if (freeBytes in 0 until part.length() + DiskFull.MARGIN) return null
        // r72 item 42: a TS file whose program changes partway (an intro without audio) is made one program first.
        if (kind == Kind.MPEG_TS) TsRuns.unifyInPlace(part, keepGoing)
        val tmp = File(part.parentFile, part.name + ".index")
        return try {
            MediaMux.remux(part, tmp, keepGoing)
            if (!tmp.renameTo(part)) { tmp.copyTo(part, overwrite = true); tmp.delete() }
            "mp4"
        } catch (e: kotlinx.coroutines.CancellationException) {
            tmp.delete(); throw e
        } catch (e: Throwable) {
            android.util.Log.w("SeekIndex", "index rewrite failed, keeping the file: ${e.message}")
            tmp.delete(); null
        }
    }
}
