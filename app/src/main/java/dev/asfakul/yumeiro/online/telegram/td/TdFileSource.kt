/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.telegram.td

import dev.asfakul.yumeiro.stream.local.ByteSource
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

/**
 * F-02 / ADR-052: a Telegram video as a [ByteSource] for [dev.asfakul.yumeiro.stream.local.LocalStreamServer].
 * A read asks TDLib (`downloadFile`, priority 32, from the read position, no limit) only when the position is outside
 * the part TDLib is already fetching, then sleeps on the client's file lock until an `updateFile` brings bytes
 * (event-driven, no timer polling). The file TDLib writes is read directly; nothing is copied.
 * Runs on the local server's threads, never on the main thread.
 *
 * r34 item 4: a play source ([window] > 0) asks TDLib for a bounded window ahead of the read position (like Hikari's
 * 64 MB read-ahead; ours is [window]) instead of asking for the whole rest of the file (`limit 0`). Stopping or
 * leaving the player therefore leaves at most one window on disk, and [TgAccounts.released] deletes that too.
 * Downloads use window 0 (the whole file).
 *
 * r49 item 43: the window slides with the reader. Every [slideStep] the player reads, the window is asked again from
 * the read position, while TDLib is still fetching, so its download never runs out and never has to start again.
 * Before, the next window was asked only after TDLib had stopped at the end of the last one (and the player was
 * within 12 MB of it): every 32 MB the download stopped and restarted, and on a link not far above the video's
 * bitrate the player stalled at each window end ("buffers most of the time").
 *
 * r34 item 29 (studied from how TMPlayer starts Telegram videos, our own code): the player reads far from where it
 * plays all the time (an MP4's moov or an MKV's Cues at the end of the file, index lookups). Such a read used to aim
 * TDLib's one download there with a full [window], so the first frame waited for 32 MB at the far end. A read far
 * past the main window is now a small [PROBE_BYTES] fetch ([planAt]), the main download goes back to the playhead
 * on the next read there, and a reader that keeps going past [PROMOTE_AFTER] probes was a real seek: it gets the
 * window from there.
 */
class TdFileSource(
    private val client: TdClient,
    fileId: Int,
    override val length: Long,
    override val mimeType: String,
    private val waitMs: Long = 25_000,
    /** A read this far ahead of what TDLib has is still "on the way": no new request (avoids restart thrash). */
    private val aheadBytes: Long = 4L * 1024 * 1024,
    /**
     * R28 item 50: reads the post again and returns its file object (a fresh file reference / id), for when TDLib
     * refuses the old one (FILE_REFERENCE_EXPIRED, or the file can no longer be downloaded). Tried once per source.
     */
    private val refresh: (suspend () -> JsonObject?)? = null,
    /** r34 item 4: bytes TDLib fetches ahead of the read position; 0 = the whole rest of the file (downloads). */
    val window: Long = 0L,
) : ByteSource {
    /** r49 item 43: how far the reader moves before the window is asked again from it (a quarter window: 8 MB). */
    private val slideStep: Long = (window / 4).coerceAtLeast(1L)
    /** r34 item 4: when the player last read from this source (monotonic ms); a released link waits for quiet. */
    @Volatile var lastReadAt: Long = System.nanoTime() / 1_000_000
        private set
    @Volatile var fileId: Int = fileId
        private set
    @Volatile private var repaired = false
    /** The last error TDLib gave for this file (shown to the person if nothing can be read). */
    @Volatile var lastError: String? = null
        private set
    private val fileGuard = Any()
    private var raf: RandomAccessFile? = null
    private var rafPath = ""
    @Volatile private var askedAt = Long.MIN_VALUE
    /** R28-05: the newest connection's number; only it may move TDLib's single download cursor. */
    private val newest = java.util.concurrent.atomic.AtomicLong(0)
    private val mine = ThreadLocal<Long>()

    override fun begin(start: Long) { mine.set(newest.incrementAndGet()) }

    /** A connection the player already replaced (it seeked or reopened) but whose thread is still waiting here. */
    private fun superseded(): Boolean = mine.get()?.let { it < newest.get() } ?: false

    // Not synchronized as a whole: a player that left a connection waiting must not block its next one.
    override fun read(position: Long, buffer: ByteArray, offset: Int, count: Int): Int {
        if (position >= length) return -1
        lastReadAt = System.nanoTime() / 1_000_000
        var deadline = System.currentTimeMillis() + waitMs
        while (true) {
            if (client.closed) throw IOException("Telegram is closed")
            val f = client.file(fileId)
            var ready = if (f != null) readyFrom(f, position) else 0L
            // R28 item 50: TDLib keeps every part it ever fetched, but the file object only describes the part it is
            // fetching now. Ask it what is on disk at this place before moving its cursor (moov-at-end files read
            // the end, then the start again: the start is already there and must not be fetched a second time).
            if (ready <= 0 && f != null && hasDisk(f) && !onTheWay(f, position)) ready = prefixAt(position)
            if (ready > 0) {
                val path = f!!.obj("local")?.str("path").orEmpty()
                // r58 (live YTG Cloud run 50114709355): TDLib's copy of a file this device uploaded is the upload's
                // temp part, deleted once it is sent; TDLib still says "on disk". Drop that copy once and fetch it.
                if (path.isNotEmpty() && !onDisk(path, position) && dropStaleCopy(position)) continue
                if (path.isNotEmpty()) {
                    if (window > 0 && !superseded()) {
                        topUp(f, position, ready)
                        // r49 item 43, round 4: see [holding]. The player waits here, before its first frame,
                        // instead of starting on the last bytes on disk and stalling while TDLib starts again.
                        if (holding(position, ready)) { synchronized(client.fileLock) { client.fileLock.wait(200) }; continue }
                    }
                    return readFile(path, position, buffer, offset, minOf(count.toLong(), ready).toInt())
                }
            }
            // R28-05: an abandoned connection must not pull the download back to its old place (that starved the
            // player's new connection: moov-at-end files stayed on "Reading video details…"); it just ends.
            if (superseded()) {
                if (System.currentTimeMillis() > deadline - waitMs + SUPERSEDED_GRACE_MS) throw IOException("Superseded by a newer request")
            } else if (f == null || !onTheWay(f, position)) request(position)
            if (System.currentTimeMillis() > deadline) {
                // R28 item 50: nothing came at all: the file object may be stale; read the post again once.
                if (!superseded() && repair()) { deadline = System.currentTimeMillis() + waitMs; request(position); continue }
                throw IOException(lastError ?: "Telegram didn't send this part in time")
            }
            synchronized(client.fileLock) { client.fileLock.wait(400) }
        }
    }

    /**
     * R35 item 6 (like TMPlayer's tap-and-play): TDLib starts fetching the file the moment Play publishes its link,
     * while the player is still being built, instead of on the player's first read. Nothing happens when a read
     * already asked.
     */
    fun warm(position: Long = 0L) {
        if (askedAt != Long.MIN_VALUE || length <= 0L || client.closed) return
        runCatching { request(position.coerceIn(0L, length - 1)) }
    }

    /** Bytes TDLib has on disk from [position] on, wherever its cursor is (0 when it can't say). */
    private fun prefixAt(position: Long): Long {
        if (!prefixWorks) return 0L
        return runCatching {
            runBlocking { client.call("getFileDownloadedPrefixSize", timeoutMs = 3_000) { put("file_id", fileId); put("offset", position) } }.long("size")
        }.getOrElse { e ->
            // No answer at all: stop asking (a TDLib build without it must not slow every read by the timeout).
            if (e is kotlinx.coroutines.TimeoutCancellationException) prefixWorks = false
            0L
        }.coerceIn(0L, (length - position).coerceAtLeast(0L))
    }
    @Volatile private var prefixWorks = true

    private fun hasDisk(f: JsonObject): Boolean = f.obj("local")?.str("path").orEmpty().isNotEmpty()

    /** r34 item 29: end of the last main window asked for (-1 before the first), and the probe run past it. */
    @Volatile private var mainEnd = -1L
    @Volatile private var probeEnd = -1L
    @Volatile private var probeStart = -1L
    @Volatile private var probeRun = 0

    private fun request(position: Long) {
        askedAt = position
        val plan = planAt(position, length, window, mainEnd, probeEnd, probeRun)
        if (plan.probe) { probeRun = if (position == probeEnd) probeRun + 1 else 1; probeStart = position; probeEnd = position + plan.limit }
        else { if (window > 0) mainEnd = position + plan.limit; probeRun = 0; probeEnd = -1L; probeStart = -1L }
        ask(position, plan.limit)
    }

    private fun ask(position: Long, limit: Long) {
        val f = runCatching {
            runBlocking {
                client.call("downloadFile") {
                    put("file_id", fileId); put("priority", 32); put("offset", position); put("limit", limit); put("synchronous", false)
                }
            }
        }.getOrElse { e ->
            lastError = TgAuth.errorText(e)
            // R28 item 50: an old file reference (the post was edited, or the reference expired) is mended once by
            // reading the post again; the new file object replaces the old id for this and every later read.
            if (repair()) return request(position)
            throw IOException(lastError)
        }
        if (f.obj("local")?.bool("can_be_downloaded") == false && readyFrom(f, position) <= 0 && repair()) return request(position)
        // R28-05: TDLib's answer to downloadFile says where it is fetching now; it wins over an older object with a
        // longer prefix at offset 0, or onTheWay() never saw the new place and kept asking again every 400 ms.
        client.remember(f, authoritative = true)
    }

    /** r49 item 43: the reader moved [slideStep] into the window: ask it again from here, so TDLib never stops. */
    private fun topUp(f: JsonObject, position: Long, ready: Long) {
        // r34 item 29: only the main window slides; a probe (the file's index far away) stays small.
        if (mainEnd < 0 || position > mainEnd) return
        // A probe TDLib is still fetching finishes first (the player is waiting for it); the window slides after.
        if (probing(f)) return
        val local = f.obj("local")
        val idle = local != null && !local.bool("is_downloading_active") && !local.bool("is_downloading_completed")
        // r49 item 43 (round 3): TDLib went idle with a gap before the window's end (it was sent to the file's index
        // and stopped there). Resume from the reader at once, while the player still has bytes on disk, instead of
        // when they run out: a stopped download needs seconds to start again, and that was the last stall.
        val now = System.nanoTime() / 1_000_000
        // At most one resume every RESUME_GAP_MS: a download TDLib keeps refusing must not cost a call per read.
        val resume = if (now - resumedAt >= RESUME_GAP_MS) resumeAt(position, ready, mainEnd, length, idle) else null
        val next = resume ?: slideAt(position, mainEnd, window, length, slideStep) ?: return
        if (askedAt == next) return
        if (resume != null) {
            resumedAt = now
            // Start-up only (the reader is still inside the first window): the bytes left on disk are the few the
            // player read before it went to the index; hold them until TDLib is fetching again (see [holding]).
            if (position < window) { holdEnd = position + ready; holdUntil = now + HOLD_MAX_MS }
        }
        runCatching { request(next) }
    }

    /** r49 item 43, round 4: end of the on-disk run a start-up resume found, and until when reads wait past it. */
    @Volatile private var holdEnd = -1L
    @Volatile private var holdUntil = 0L

    /**
     * r49 item 43, round 4: after a start-up resume, reads wait until TDLib delivers bytes past [holdEnd] (it is
     * fetching again) or [HOLD_MAX_MS] passed. A stopped TDLib download takes seconds to start again; serving the
     * few bytes before [holdEnd] made the player start, play them, and stall right after its first frame.
     */
    private fun holding(position: Long, ready: Long): Boolean {
        val end = holdEnd
        if (end < 0) return false
        val now = System.nanoTime() / 1_000_000
        if (!holdOn(position, ready, end, holdUntil, now)) { holdEnd = -1L; return false }
        return true
    }

    @Volatile private var resumedAt = Long.MIN_VALUE / 2

    /** r49 item 43: TDLib is fetching the last probe right now. */
    private fun probing(f: JsonObject): Boolean {
        val local = f.obj("local") ?: return false
        if (probeEnd < 0 || !local.bool("is_downloading_active")) return false
        val at = local.long("download_offset")
        return at >= probeStart && at < probeEnd
    }

    private fun onTheWay(f: JsonObject, position: Long): Boolean {
        val local = f.obj("local") ?: return false
        if (!local.bool("is_downloading_active")) return false
        val start = local.long("download_offset")
        val end = start + local.long("downloaded_prefix_size")
        return askedAt != Long.MIN_VALUE && position >= start && position <= end + aheadBytes
    }

    @Volatile private var droppedStale = false

    private fun onDisk(path: String, position: Long): Boolean =
        (rafPath == path && raf != null) || File(path).length() > position

    /** True once: TDLib forgets the missing local copy and is asked for the file from [position]. */
    private fun dropStaleCopy(position: Long): Boolean {
        if (droppedStale) return false
        droppedStale = true
        synchronized(fileGuard) { runCatching { raf?.close() }; raf = null; rafPath = "" }
        runCatching { runBlocking { client.call("deleteFile") { put("file_id", fileId) } } }
        runCatching { request(position) }.onFailure { lastError = it.message }
        return true
    }

    private fun readFile(path: String, position: Long, buffer: ByteArray, offset: Int, count: Int): Int = synchronized(fileGuard) {
        if (raf == null || rafPath != path) {
            runCatching { raf?.close() }
            raf = RandomAccessFile(path, "r"); rafPath = path
        }
        val r = raf!!
        r.seek(position)
        val n = r.read(buffer, offset, count)
        if (n < 0) throw IOException("Telegram's file is shorter than expected")
        n
    }

    /** One fresh read of the post per source; true when it gave a usable file to retry with. */
    private fun repair(): Boolean {
        if (repaired) return false
        repaired = true
        val fresh = refresh ?: return false
        val file = runCatching { runBlocking { fresh() } }.getOrNull() ?: return false
        val id = file.int("id").takeIf { it != 0 } ?: return false
        client.remember(file, authoritative = true)
        if (id != fileId) { synchronized(fileGuard) { runCatching { raf?.close() }; raf = null }; fileId = id }
        return true
    }

    override fun release(position: Long) {
        // Keep the file open for the next request of the same player; it closes with the source.
    }

    /** Its Telegram client still runs (a link to a closed client is never handed out again). */
    val alive: Boolean get() = !client.closed

    /** Closes the file handle only; TDLib keeps downloading for whoever else reads this file. */
    fun closeQuietly() { synchronized(fileGuard) { runCatching { raf?.close() }; raf = null } }

    fun close() {
        synchronized(fileGuard) { runCatching { raf?.close() }; raf = null }
        runCatching { client.send("cancelDownloadFile") { put("file_id", fileId); put("only_if_pending", false) } }
    }

    /** r34 item 29: what one TDLib request fetches ([limit] 0 = the rest of the file) and whether it is a probe. */
    data class Plan(val limit: Long, val probe: Boolean)

    companion object {
        private const val SUPERSEDED_GRACE_MS = 2_000L
        /** r49 item 43, round 3: the shortest gap between two resumes of a window TDLib stopped short of. */
        private const val RESUME_GAP_MS = 500L
        /** r49 item 43, round 4: the longest a start-up read waits for TDLib to fetch again after a resume. */
        const val HOLD_MAX_MS = 6_000L
        /** r34 item 4: what a play source keeps ahead of the player. */
        const val PLAY_WINDOW = 32L * 1024 * 1024
        /** r34 item 29: a read far from the playhead (a file's index) fetches this much, not a whole window. */
        const val PROBE_BYTES = 4L * 1024 * 1024
        /** r34 item 29: probes read straight through this many times were a seek; the next one gets the window. */
        const val PROMOTE_AFTER = 2

        /**
         * r34 item 29 (pure): how much TDLib fetches for a read at [position]. Downloads ([window] 0) take the rest
         * of the file. A play source takes its window, except far past the main window ([mainEnd] + [window]):
         * there a [PROBE_BYTES] probe, until the reader has read straight through [PROMOTE_AFTER] of them.
         */
        fun planAt(position: Long, length: Long, window: Long, mainEnd: Long, probeEnd: Long, probeRun: Int): Plan {
            val left = (length - position).coerceAtLeast(0L)
            if (window <= 0) return Plan(0L, false)
            val far = mainEnd >= 0 && position > mainEnd + window
            val seek = position == probeEnd && probeRun >= PROMOTE_AFTER
            return if (far && !seek) Plan(minOf(PROBE_BYTES, left), true) else Plan(minOf(window, left), false)
        }

        /**
         * r49 item 43 (pure): where the window is asked again from, or null. When the reader at [position] (inside the
         * main window that ends at [mainEnd]) has moved [step] or more since it was asked, and the window does not
         * reach the end of the file yet: the window is asked again from [position], whether TDLib is still fetching
         * or not, so the download runs on without a stop at the window's end. TDLib keeps the parts it has; only
         * the new end is fetched.
         */
        fun slideAt(position: Long, mainEnd: Long, window: Long, length: Long, step: Long): Long? {
            if (window <= 0 || mainEnd < 0 || mainEnd >= length || position > mainEnd) return null
            return if (position + window - mainEnd >= step) position else null
        }

        /**
         * r49 item 43, round 3 (pure): where the main window is asked again because TDLib stopped short of it, or
         * null. The reader at [position] has [ready] bytes on disk ahead; the window was asked up to [mainEnd]. When
         * TDLib is [idle] (not fetching, file not complete) and those bytes end before the window's end (or the file's
         * end), TDLib was moved away (a probe for the index) and did not come back: ask again from [position]. A
         * window TDLib filled to its end is left to [slideAt], so a fast link never re-asks on every read.
         */
        fun resumeAt(position: Long, ready: Long, mainEnd: Long, length: Long, idle: Boolean): Long? {
            if (!idle || mainEnd < 0 || position > mainEnd || position >= length) return null
            return if (position + ready.coerceAtLeast(0L) < minOf(mainEnd, length)) position else null
        }

        /**
         * r49 item 43, round 4 (pure): whether a read at [position] with [ready] bytes on disk still waits after a
         * start-up resume that found the on-disk run ending at [holdEnd]: yes until bytes past it are on disk, the
         * reader is past it, or [now] reached [holdUntil].
         */
        fun holdOn(position: Long, ready: Long, holdEnd: Long, holdUntil: Long, now: Long): Boolean =
            holdEnd >= 0 && now < holdUntil && position < holdEnd && position + ready <= holdEnd

        /** How many bytes from [position] are on disk, from TDLib's file object alone. */
        fun readyFrom(f: JsonObject, position: Long): Long {
            val local = f.obj("local") ?: return 0L
            val size = f.long("size").takeIf { it > 0 } ?: f.long("expected_size")
            if (local.bool("is_downloading_completed")) return (size - position).coerceAtLeast(0L)
            val start = local.long("download_offset")
            val end = start + local.long("downloaded_prefix_size")
            return if (position in start until end) end - position else 0L
        }
    }
}
