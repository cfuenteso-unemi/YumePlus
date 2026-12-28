/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.download

import dev.asfakul.yumeiro.online.download.TsTables.patPmtPid
import dev.asfakul.yumeiro.online.download.TsTables.payloadOffset
import dev.asfakul.yumeiro.online.download.TsTables.pidOf
import dev.asfakul.yumeiro.online.download.TsTables.pmtStreams
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream

/**
 * r72 item 42 (owner: "downloaded anime episodes have no audio"). An HLS download is every segment joined into one
 * MPEG-TS file. Sites splice in parts made by another encoder after `#EXT-X-DISCONTINUITY`: a short video-only intro
 * (its own program table, no audio) or a part whose tracks use other PIDs. The player reads each segment on its own
 * and plays sound; a reader of the joined file takes the FIRST program table only, so an intro without audio made the
 * whole file silent, and a part with other PIDs was lost.
 *
 * A run is a byte range of the file in which the program (PMT streams: type + PID) stays the same. [scan] finds the
 * runs from the TS packets themselves (no playlist needed, so direct .ts files are covered too).
 */
object TsRuns {
    const val PACKET = 188
    private const val SYNC = 0x47

    /** One elementary stream of a program: TS stream_type and PID. */
    data class Stream(val type: Int, val pid: Int) {
        val video get() = type in VIDEO_TYPES
        val audio get() = type in AUDIO_TYPES
    }

    /** Bytes [start, end) of the file that carry one program. */
    class Run(val start: Long, val end: Long, val streams: List<Stream>, internal val pat: ByteArray?, internal val pmt: ByteArray?) {
        val size get() = end - start
        override fun toString() = "Run($start..$end $streams)"
    }

    /** MPEG-1/2 video, MPEG-4 part 2, H.264, H.265. */
    private val VIDEO_TYPES = setOf(0x01, 0x02, 0x10, 0x1B, 0x24)
    /** MPEG audio, AAC ADTS / LATM, AC-3, E-AC-3 (ATSC and DVB private), DTS. */
    private val AUDIO_TYPES = setOf(0x03, 0x04, 0x0F, 0x11, 0x81, 0x87, 0x82, 0x85, 0x86, 0x8A)

    /** True when [f] starts with TS packets (sync byte every 188 bytes). */
    fun isTs(f: File): Boolean = runCatching {
        FileInputStream(f).use { s ->
            val b = ByteArray(PACKET * 3 + 1)
            val n = s.read(b)
            n >= PACKET * 2 + 1 && b[0].toInt() and 0xFF == SYNC && b[PACKET].toInt() and 0xFF == SYNC && b[PACKET * 2].toInt() and 0xFF == SYNC
        }
    }.getOrDefault(false)

    /**
     * The runs of [f], in file order. One run (the whole file) when the program never changes, or when no program
     * table is found at all. A run starts at the last PAT before the first PMT that lists other streams.
     */
    fun scan(f: File): List<Run> {
        val builder = RunBuilder(f.length())
        BufferedInputStream(FileInputStream(f), 1 shl 16).use { input ->
            val p = ByteArray(PACKET)
            var pos = 0L
            var at = nextPacket(input, p, pos)
            while (at >= 0) {
                builder.packet(p, at)
                pos = at + PACKET
                at = nextPacket(input, p, pos)
            }
        }
        return builder.finish()
    }

    /**
     * Reads the next packet into [p], re-syncing on the next 0x47 when the file has junk (a disguised segment
     * header). Returns its file offset, or -1 at the end of the file.
     */
    private fun nextPacket(input: BufferedInputStream, p: ByteArray, from: Long): Long {
        var pos = from
        var first = input.read()
        while (first >= 0 && first != SYNC) { pos++; first = input.read() }
        if (first < 0) return -1
        p[0] = first.toByte()
        var got = 1
        var n = 0
        while (got < PACKET && n >= 0) {
            n = input.read(p, got, PACKET - got)
            if (n > 0) got += n
        }
        return if (got == PACKET) pos else -1
    }

    /** Collects the runs while [scan] feeds it packets in file order. */
    private class RunBuilder(private val len: Long) {
        private val runs = ArrayList<Run>()
        private var pmtPid = -1
        private var current: List<Stream>? = null
        private var runStart = 0L
        private var lastPat = -1L
        private var lastPatBytes: ByteArray? = null
        private var runPat: ByteArray? = null
        private var runPmt: ByteArray? = null

        fun packet(p: ByteArray, at: Long) {
            val pid = pidOf(p)
            val start = p[1].toInt() and 0x40 != 0
            val payload = if (start && (pid == 0 || pid == pmtPid)) payloadOffset(p) else null
            when {
                payload == null -> Unit
                pid == 0 -> pat(p, payload, at)
                else -> pmtStreams(p, payload)?.let { pmt(p, it, at) }
            }
        }

        private fun pat(p: ByteArray, payload: Int, at: Long) {
            lastPat = at
            lastPatBytes = p.copyOf()
            patPmtPid(p, payload)?.let { pmtPid = it }
        }

        private fun pmt(p: ByteArray, streams: List<Stream>, at: Long) {
            val was = current
            if (was != null && streams != was) {
                val cut = if (lastPat in (runStart + 1) until at) lastPat else at
                runs += Run(runStart, cut, was, runPat, runPmt)
                runStart = cut
            }
            if (was == null || streams != was) {
                current = streams
                runPat = lastPatBytes
                runPmt = p.copyOf()
            }
        }

        fun finish(): List<Run> {
            runs += Run(runStart, len, current.orEmpty(), runPat, runPmt)
            return runs.filter { it.size > 0 }
        }
    }

    /**
     * The run whose program the joined file keeps: the biggest run that has audio (the episode itself, not an intro
     * or an ad), else the biggest run.
     */
    fun main(runs: List<Run>): Run = runs.filter { r -> r.streams.any { it.audio } }.maxByOrNull { it.size } ?: runs.maxBy { it.size }

    /**
     * For a TS file that can't become MP4 (an audio codec the MP4 writer refuses, the convert switch off): rewrites
     * [input] into [out] as one program, so every reader finds the audio. Packets of a run whose streams match the
     * main run's by type get the main run's PIDs; the other runs' program tables are left out, and so is a run that
     * can't fill every audio and video track of the main run (a video-only intro: kept, it would put the sound out of
     * sync by its length). The main run's tables are written first.
     * Returns false (and writes nothing) when there is one run only.
     */
    fun normalize(input: File, runs: List<Run>, out: File, keepGoing: () -> Boolean = { true }): Boolean {
        if (runs.size < 2) return false
        val main = main(runs)
        out.delete()
        java.io.RandomAccessFile(input, "r").use { src ->
            java.io.BufferedOutputStream(java.io.FileOutputStream(out), 1 shl 16).use { dst ->
                // The main program's tables first, so a reader knows every stream from the first byte on.
                main.pat?.let { dst.write(it) }
                main.pmt?.let { dst.write(it) }
                // A part that can't give every track the episode has (an intro or ad without audio) is left out
                // whole: kept, its picture would push the sound out of sync by its length.
                runs.map { r -> r to (if (r === main) null else pidMap(r, main)) }
                    .filter { (_, map) -> map == null || covers(map, main) }
                    .forEach { (r, map) -> copyRun(src, dst, r, map, keepGoing) }
            }
        }
        return true
    }

    /** Copies the packets of [r] to [dst], giving them the main run's PIDs by [map] (null: as they are). */
    private fun copyRun(
        src: java.io.RandomAccessFile,
        dst: java.io.OutputStream,
        r: Run,
        map: Map<Int, Int>?,
        keepGoing: () -> Boolean,
    ) {
        val buf = ByteArray(PACKET)
        src.seek(r.start)
        var at = r.start
        var n = 0
        while (at + PACKET <= r.end) {
            src.readFully(buf)
            if (buf[0].toInt() and 0xFF != SYNC) {
                at++
                src.seek(at)
            } else {
                at += PACKET
                if (remap(buf, map)) dst.write(buf)
                if (++n % 20_000 == 0 && !keepGoing()) throw kotlinx.coroutines.CancellationException("Convert stopped")
            }
        }
    }

    /** Puts the main PID into [buf] by [map]; false when the packet has no place in the main program (drop it). */
    private fun remap(buf: ByteArray, map: Map<Int, Int>?): Boolean {
        val to = if (map == null) pidOf(buf) else map[pidOf(buf)]
        if (to != null && map != null) {
            buf[1] = ((buf[1].toInt() and 0xE0) or (to shr 8 and 0x1F)).toByte()
            buf[2] = (to and 0xFF).toByte()
        }
        return to != null
    }

    /**
     * Rewrites [part] in place as one program when its program changes partway ([normalize]); true when it did.
     * Needs room for one more copy for a moment; any failure keeps [part] as it was. A pause or delete is rethrown.
     */
    @Suppress("TooGenericExceptionCaught") // any failure must keep the download as it was
    fun unifyInPlace(part: File, keepGoing: () -> Boolean = { true }): Boolean {
        val tmp = File(part.parentFile, part.name + ".unify")
        return try {
            val runs = if (part.isFile && isTs(part)) scan(part) else emptyList()
            val done = runs.size > 1 && normalize(part, runs, tmp, keepGoing)
            if (done) {
                android.util.Log.i("TsRuns", "${part.name}: ${runs.size} programs, keeping ${main(runs)}")
                if (!tmp.renameTo(part)) {
                    tmp.copyTo(part, overwrite = true)
                    tmp.delete()
                }
            }
            done
        } catch (e: kotlinx.coroutines.CancellationException) {
            tmp.delete()
            throw e
        } catch (e: Throwable) {
            android.util.Log.w("TsRuns", "couldn't join the programs of ${part.name}: ${e.message}")
            tmp.delete()
            false
        }
    }

    /** True when [map] gives every audio and video stream of [main] a source. */
    internal fun covers(map: Map<Int, Int>, main: Run): Boolean =
        main.streams.filter { it.audio || it.video }.all { it.pid in map.values }

    /** Run PID → main PID for streams of the same kind and type, in PID order (PAT / PMT not mapped: dropped). */
    internal fun pidMap(r: Run, main: Run): Map<Int, Int> {
        val map = HashMap<Int, Int>()
        val taken = HashSet<Int>()
        for (s in r.streams) {
            val target = main.streams.firstOrNull { it.type == s.type && it.pid !in taken } ?: continue
            taken += target.pid
            map[s.pid] = target.pid
        }
        return map
    }
}

/** Reads the program tables (PAT, PMT) of single TS packets for [TsRuns]. */
private object TsTables {
    fun pidOf(p: ByteArray) = ((p[1].toInt() and 0x1F) shl 8) or (p[2].toInt() and 0xFF)

    /** Offset of the payload in a TS packet, or null when it has none. */
    fun payloadOffset(p: ByteArray): Int? {
        val afc = (p[3].toInt() shr 4) and 0x3
        if (afc == 0 || afc == 2) return null
        val off = if (afc == 3) 5 + (p[4].toInt() and 0xFF) else 4
        return off.takeIf { it < TsRuns.PACKET }
    }

    /** PMT PID of the first real program in a PAT section starting in this packet. */
    fun patPmtPid(p: ByteArray, payload: Int): Int? {
        val s = payload + 1 + (p[payload].toInt() and 0xFF) // pointer field
        if (s + 8 > TsRuns.PACKET || p[s].toInt() and 0xFF != 0x00) return null
        val sectionLength = ((p[s + 1].toInt() and 0x0F) shl 8) or (p[s + 2].toInt() and 0xFF)
        val end = minOf(s + 3 + sectionLength - 4, TsRuns.PACKET)
        return (s + 8 until end - 3 step 4).firstOrNull { i ->
            ((p[i].toInt() and 0xFF) shl 8) or (p[i + 1].toInt() and 0xFF) != 0
        }?.let { i -> ((p[i + 2].toInt() and 0x1F) shl 8) or (p[i + 3].toInt() and 0xFF) }
    }

    /** Streams of a PMT section starting in this packet (sorted by PID), or null when it isn't one. */
    fun pmtStreams(p: ByteArray, payload: Int): List<TsRuns.Stream>? {
        val s = payload + 1 + (p[payload].toInt() and 0xFF)
        if (s + 12 > TsRuns.PACKET || p[s].toInt() and 0xFF != 0x02) return null
        val sectionLength = ((p[s + 1].toInt() and 0x0F) shl 8) or (p[s + 2].toInt() and 0xFF)
        val end = minOf(s + 3 + sectionLength - 4, TsRuns.PACKET)
        val infoLength = ((p[s + 10].toInt() and 0x0F) shl 8) or (p[s + 11].toInt() and 0xFF)
        var i = s + 12 + infoLength
        val out = ArrayList<TsRuns.Stream>()
        while (i + 5 <= end) {
            val type = p[i].toInt() and 0xFF
            val pid = ((p[i + 1].toInt() and 0x1F) shl 8) or (p[i + 2].toInt() and 0xFF)
            val esInfo = ((p[i + 3].toInt() and 0x0F) shl 8) or (p[i + 4].toInt() and 0xFF)
            out += TsRuns.Stream(type, pid)
            i += 5 + esInfo
        }
        return out.sortedBy { it.pid }
    }
}
