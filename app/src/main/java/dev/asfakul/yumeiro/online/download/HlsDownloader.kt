/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.download

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.ensureActive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.coroutines.coroutineContext

// Precompiled once (never during composition, scrolling or per call): see docs/STABILITY-R15.md.
private val RX_HLSDOWNLOADER_1 = Regex("""#EXT-X-KEY:.*METHOD=(SAMPLE-AES|SAMPLE-AES-CTR)""")
private val RX_HLSDOWNLOADER_2 = Regex("""(?<![A-Z-])BANDWIDTH=(\d+)""")
private val RX_HLSDOWNLOADER_3 = Regex("""#EXT-X-MEDIA-SEQUENCE:(\d+)""")
private val RX_HLSDOWNLOADER_4 = Regex("""METHOD=([A-Z0-9-]+)""")
private val RX_HLS_RESOLUTION = Regex("""RESOLUTION=\d+x(\d+)""")
private val RX_HLS_URI = Regex("""URI="([^"]+)"""")
private val RX_HLSDOWNLOADER_5 = Regex("""IV=0[xX]([0-9a-fA-F]+)""")
private val RX_HLS_AUDIO_GROUP = Regex("""(?<![A-Z-])AUDIO="([^"]+)"""")
private val RX_HLS_GROUP_ID = Regex("""GROUP-ID="([^"]+)"""")
private val RX_HLS_CODECS = Regex("""(?<![A-Z-])CODECS="([^"]*)"""")
private val RX_HLS_MAP_BYTERANGE = Regex("""BYTERANGE="(\d+)(?:@(\d+))?"""")

/**
 * Saves an HLS stream into a single file: picks the best variant, then appends the init section
 * (fMP4) and every segment in order. Clear AES-128 segments are decrypted with the key the
 * playlist points to (the same thing any HLS player does). SAMPLE-AES / DRM is refused.
 * Resumes by skipping segments already written (tracked in a small side file).
 */
class HlsDownloader(
    private val client: OkHttpClient, private val headers: Map<String, String>, private val maxHeight: Int = 0,
    /** OL-5: audio track picked in the download popup (label / language); null = the stream's default. */
    private val audioWant: String? = null,
    /** r52 Q17: segments in flight at once (the "Connections per download" setting); 1 = one at a time. */
    private val parallel: Int = DownloadSettings.connectionsFor(dev.asfakul.yumeiro.DeviceClass.lowEnd),
) {

    /**
     * One media segment. G8-1: [start]/[length] is its `#EXT-X-BYTERANGE` inside [url] (-1 = the whole
     * resource), [initStart]/[initLength] the `EXT-X-MAP` `BYTERANGE` of [initUrl].
     */
    data class Segment(
        val url: String, val keyUrl: String?, val iv: ByteArray?, val sequence: Long, val initUrl: String?,
        val start: Long = -1, val length: Long = -1, val initStart: Long = -1, val initLength: Long = -1,
    )

    /**
     * Saves the stream at [url] into [out]. G8-2: when the chosen variant takes its audio from a separate
     * rendition (`AUDIO="group"` + `EXT-X-MEDIA:TYPE=AUDIO,URI=…`), the video and the audio are saved to
     * side files `out.v` / `out.a` (each with its own resume record) and joined into [out] by [join]
     * (MediaMuxer on the device); [onContainer] is then told the result is "mp4". Without a [join] such a
     * stream fails instead of being saved silent. G8-6: an fMP4 stream (`EXT-X-MAP`) is an MP4 file, not
     * MPEG-TS; [onContainer] is told "mp4" once it is saved, so the worker names it .mp4.
     */
    suspend fun download(
        url: String, out: File,
        join: ((video: File, audios: List<MediaMux.Audio>, out: File) -> Unit)? = null,
        onContainer: (String) -> Unit = {},
        progress: (Long, Long) -> Unit,
    ): Long {
        var playlistUrl = url
        var text = fetchText(url)
        if ("#EXT-X-STREAM-INF" in text) {
            playlistUrl = bestVariant(text, url, maxHeight) ?: throw IOException("No playable variant in the playlist")
            val audios = audioRenditions(text, url, playlistUrl, audioWant)
            text = fetchText(playlistUrl)
            if (audios.isNotEmpty()) return downloadJoined(playlistUrl, text, audios, out, join, onContainer, progress)
        }
        var fmp4 = false
        return saveMedia(playlistUrl, text, out, { fmp4 = true }, progress).also { if (fmp4) onContainer("mp4") }
    }

    private suspend fun downloadJoined(
        videoUrl: String, videoText: String, audios: List<Pair<String, String?>>, out: File,
        join: ((File, List<MediaMux.Audio>, File) -> Unit)?, onContainer: (String) -> Unit, progress: (Long, Long) -> Unit,
    ): Long {
        val v = File(out.parentFile, out.name + ".v")
        // r37 item 22: every audio rendition of the variant's group (dub + original…), the picked one first.
        // The first keeps the old name (.a) so a download paused before this change resumes.
        val files = audios.indices.map { i -> File(out.parentFile, out.name + if (i == 0) ".a" else ".a$i") }
        var vb = 0L; var vt = 0L
        val ab = LongArray(audios.size); val at = LongArray(audios.size)
        fun report() = progress(vb + ab.sum(), if (vt > 0 && at.all { it > 0 }) vt + at.sum() else -1)
        saveMedia(videoUrl, videoText, v, {}) { d, t -> vb = d; vt = t; report() }
        val kept = ArrayList<MediaMux.Audio>(audios.size)
        audios.forEachIndexed { i, (url, lang) ->
            // The picked track must save; an extra track that fails is left out (the video still has audio).
            val ok = if (i == 0) { saveMedia(url, fetchText(url), files[i], {}) { d, t -> ab[i] = d; at[i] = t; report() }; true }
                else runCatching { saveMedia(url, fetchText(url), files[i], {}) { d, t -> ab[i] = d; at[i] = t; report() } }
                    .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.isSuccess
            if (ok) kept += MediaMux.Audio(files[i], lang) else { ab[i] = 0; at[i] = 1 }
        }
        if (join == null) throw IOException("This stream keeps its audio in a separate track and can't be joined here")
        coroutineContext.ensureActive()
        join(v, kept, out)
        onContainer("mp4")
        (listOf(v) + files).forEach { f -> f.delete(); File(f.parentFile, f.name + ".idx").delete(); File(f.parentFile, f.name + STATE_FILTERED).delete() }
        return out.length()
    }

    private suspend fun saveMedia(playlistUrl: String, rawText: String, out: File, onFmp4: () -> Unit, progress: (Long, Long) -> Unit): Long {
        if (RX_HLSDOWNLOADER_1.containsMatchIn(rawText)) throw IOException("This stream is DRM-protected and can't be saved")
        if ("#EXT-X-ENDLIST" !in rawText) throw IOException("Live streams can't be downloaded")
        // NF-2b-2: the same ad-break filter the player uses (HlsAdFilter, conservative and capped), so a saved
        // file has no spliced ads that turn black or stall. A filtered list keeps its resume record in its own
        // side file: a record written for the unfiltered list (before this change) must not be reused.
        val filtered = dev.asfakul.yumeiro.stream.HlsAdFilter.clean(rawText, playlistUrl)
        val text = filtered.text
        val segments = parseMedia(text, playlistUrl)
        if (segments.isEmpty()) throw IOException("The playlist has no segments")
        if (segments.first().initUrl != null) onFmp4()
        val state = File(out.parentFile, out.name + if (filtered.removedSegments > 0) STATE_FILTERED else ".idx")
        // R16 (G8): the side file now records "segments:bytes". It is written every 5 segments, so
        // after a pause the file can hold a few segments more than recorded; they were appended a
        // second time on resume (repeated video). The file is cut back to the recorded length.
        val (resumeCount, resumeBytes) = HlsResume.read(if (out.exists() && state.exists()) state.readText() else null, out.length())
        var doneCount = resumeCount
        if (doneCount == 0) { out.delete() } else if (out.length() > resumeBytes) {
            java.io.RandomAccessFile(out, "rw").use { it.setLength(resumeBytes) }
        }
        val keys = HashMap<String, ByteArray>()
        var bytes = if (doneCount > 0) resumeBytes else 0L
        val window = if (DownloadSettings.hlsParallel) parallel.coerceIn(1, MAX_PARALLEL) else 1
        val timer = SegmentTimer()
        FileOutputStream(out, doneCount > 0).use { fos ->
            if (doneCount == 0) segments.first().let { f -> f.initUrl?.let { init -> val b = fetchBytes(init, f.initStart, f.initLength); fos.write(b); bytes += b.size } }
            // r52 Q17: up to [window] segments are fetched at once (a stalled one gets a second request, see
            // [fetchHedged]); they are written strictly in order, so the file and its resume record stay the same.
            coroutineScope {
                val pending = java.util.ArrayDeque<kotlinx.coroutines.Deferred<ByteArray>>()
                var next = doneCount
                fun fill() {
                    while (next < segments.size && pending.size < window) {
                        val seg = segments[next++]
                        pending.add(async(Dispatchers.IO) { fetchHedged(seg, timer) })
                    }
                }
                for (i in doneCount until segments.size) {
                    coroutineContext.ensureActive()
                    fill()
                    val seg = segments[i]
                    var data = pending.removeFirst().await()
                    if (seg.keyUrl != null) {
                        val key = keys.getOrPut(seg.keyUrl) { fetchBytes(seg.keyUrl) }
                        data = decrypt(data, key, seg.iv ?: ivFor(seg.sequence))
                    }
                    fos.write(data); bytes += data.size
                    doneCount = i + 1
                    if (doneCount % 5 == 0 || doneCount == segments.size) { fos.flush(); state.writeText(HlsResume.write(doneCount, bytes)) }
                    // Estimate the final size from the average segment so far.
                    val estimate = bytes * segments.size / doneCount
                    progress(bytes, if (doneCount == segments.size) bytes else estimate)
                }
            }
        }
        // G8-3: the record stays (all segments done) so a rerun skips a finished track; the worker removes
        // it after the rename (OnlineDownloads.removeSideFiles), the joined path right after the join.
        return bytes
    }

    private fun request(url: String, start: Long = -1, length: Long = -1): Request {
        val b = Request.Builder().url(url)
        if (start >= 0 && length > 0) b.header("Range", "bytes=$start-${start + length - 1}")
        headers.forEach { (k, v) -> runCatching { b.header(k, v) } }
        return b.build()
    }

    /** OL-5: text of [url] with this download's headers (subtitle playlists and segments). */
    internal fun text(url: String): String = fetchText(url)

    private fun fetchText(url: String): String = client.newCall(request(url)).execute().use { r ->
        if (r.code == 206) throw IOException("Incomplete playlist")
        if (!r.isSuccessful) throw HttpStatus(r.code); r.body.string()
    }

    /**
     * The resource at [url], or only [length] bytes from [start] (G8-1, a byte-range segment). A host that
     * ignores the Range header answers 200 with the whole file; the range is cut out of it.
     */
    /**
     * r52 Q17: [seg] with a second request once the first is clearly slower than the segments so far
     * ([SegmentTimer.hedgeAfterMs]); the first answer wins and the other request is cancelled.
     */
    private suspend fun fetchHedged(seg: Segment, timer: SegmentTimer): ByteArray = coroutineScope {
        val t0 = System.nanoTime()
        val first = async { fetchBytesRetry(seg.url, seg.start, seg.length) }
        val quick = withTimeoutOrNull(timer.hedgeAfterMs()) { first.await() }
        val data = quick ?: run {
            val second = async { fetchBytesRetry(seg.url, seg.start, seg.length) }
            kotlinx.coroutines.selects.select<ByteArray> { first.onAwait { it }; second.onAwait { it } }
                .also { first.cancel(); second.cancel() }
        }
        timer.record((System.nanoTime() - t0) / 1_000_000)
        data
    }

    /**
     * The resource at [url] (see [fetchBytesNow]); a cancelled coroutine cancels the HTTP call, so a stalled
     * request lets go at once instead of holding its thread until the read timeout.
     */
    private suspend fun fetchBytes(url: String, start: Long = -1, length: Long = -1): ByteArray = withContext(Dispatchers.IO) {
        val call = client.newCall(request(url, start, length))
        val watch = launch { try { kotlinx.coroutines.awaitCancellation() } finally { call.cancel() } }
        try { fetchBytesNow(call, start, length) } finally { watch.cancel() }
    }

    private fun fetchBytesNow(call: okhttp3.Call, start: Long, length: Long): ByteArray = call.execute().use { r ->
        if (!r.isSuccessful) throw HttpStatus(r.code)
        val body = r.body.bytes()
        if (r.code == 206) {
            val range = r.header("Content-Range")
            val end = RangeResume.endOfRange(range, start.coerceAtLeast(0L), null, body.size.toLong())
                ?: throw IOException("Invalid HLS range")
            if (length > 0 && body.size.toLong() != length ||
                length <= 0 && end + 1 != range!!.substringAfter('/').trim().toLong()) throw IOException("Incomplete HLS segment")
        }
        when {
            start < 0 || length <= 0 || r.code == 206 -> body
            body.size < start + length -> throw IOException("Byte range $start+$length is past the end of ${body.size} bytes")
            else -> body.copyOfRange(start.toInt(), (start + length).toInt())
        }
    }

    /**
     * G8-5: the back-off is a coroutine delay, so a pause or delete during it stops at once; it was a
     * Thread.sleep (0.5 + 1 + 2 + 4 s) that held the worker after the job was cancelled.
     */
    private suspend fun fetchBytesRetry(url: String, start: Long = -1, length: Long = -1): ByteArray {
        // Item 85: was 4 tries in ~7.5 s, so a short outage failed the whole stream. Now the shared back-off (1 … 30 s,
        // up to DownloadRetry.MAX_IDLE_TRIES); 4xx other than 408 / 429 still stops at once (the link went stale).
        var last: IOException? = null
        for (attempt in 1..DownloadRetry.MAX_IDLE_TRIES) {
            coroutineContext.ensureActive()
            try { return fetchBytes(url, start, length) } catch (e: HttpStatus) { last = e.takeIf { DownloadRetry.transient(it.code) } ?: throw e } catch (e: IOException) { last = e }
            delay(DownloadRetry.backoffMs(attempt))
        }
        throw last ?: IOException("Segment failed")
    }

    companion object {
        /** NF-2b-2: resume record of an ad-filtered playlist (see [saveMedia]). */
        internal const val STATE_FILTERED = ".aidx"

        /** r52 Q17: most segments held in memory at once. */
        const val MAX_PARALLEL = 16 // item 85: segments at once, at most (32 connections still means 16 for HLS)

        fun resolve(base: String, ref: String): String =
            base.toHttpUrlOrNull()?.resolve(ref.trim())?.toString() ?: ref.trim()

        /**
         * Variant to save. [maxHeight] 0 = highest bandwidth. G8 (R17): with a limit (Settings →
         * Downloads → Quality) the best variant at or under it, then one without a RESOLUTION, then
         * the smallest above it, like [DownloadNaming.pickLink] and DASH. HLS ignored the setting
         * and always saved the top variant.
         */
        fun bestVariant(master: String, base: String, maxHeight: Int = 0): String? {
            val lines = master.lines()
            val all = ArrayList<Triple<Long, Int, String>>() // bandwidth, height (0 = unknown), url
            for (i in lines.indices) {
                val l = lines[i].trim()
                if (!l.startsWith("#EXT-X-STREAM-INF")) continue
                val bw = RX_HLSDOWNLOADER_2.find(l)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                val h = RX_HLS_RESOLUTION.find(l)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                val uri = lines.drop(i + 1).firstOrNull { it.isNotBlank() && !it.startsWith("#") }?.trim() ?: continue
                all += Triple(bw, h, resolve(base, uri))
            }
            if (all.isEmpty()) return null
            if (maxHeight <= 0) return all.maxWith(compareBy<Triple<Long, Int, String>> { it.first }.thenBy { it.second }).third
            return (all.filter { it.second in 1..maxHeight }.maxWithOrNull(compareBy<Triple<Long, Int, String>> { it.second }.thenBy { it.first })
                ?: all.filter { it.second <= 0 }.maxByOrNull { it.first }
                ?: all.minWith(compareBy<Triple<Long, Int, String>> { it.second }.thenBy { it.first })).third
        }

        /**
         * G8-2: media playlist of the separate audio rendition the chosen [variant] of [master] plays with
         * (its `AUDIO="group"`; the `DEFAULT=YES` rendition of that group first), or null when the variant
         * has no audio group or the group's audio is muxed into the variant (no `URI`).
         */
        fun audioRendition(master: String, base: String, variant: String, want: String? = null): String? =
            audioRenditions(master, base, variant, want).firstOrNull()?.first

        /**
         * r37 item 22: every audio rendition (url → language) of the chosen [variant]'s group, so a download keeps
         * dub and original: the one [audioRendition] picks first, then the rest of the group (distinct URIs, at most
         * [MediaMux.MAX_AUDIO]). Empty when the variant's audio is muxed in. Pure.
         */
        fun audioRenditions(master: String, base: String, variant: String, want: String? = null): List<Pair<String, String?>> {
            val first = firstAudio(master, base, variant, want) ?: return emptyList()
            val m = DownloadTracks.parseMaster(master, base)
            val group = m?.audios?.firstOrNull { it.uri == first }?.group
            val all = m?.audios.orEmpty().filter { it.uri != null && it.group == group }
            val lang = { r: DownloadTracks.Rendition -> r.language ?: DownloadTracks.languageOf(r.name) }
            val head = first to all.firstOrNull { it.uri == first }?.let(lang)
            return (listOf(head) + all.filter { it.uri != first }.distinctBy { it.uri }.map { it.uri!! to lang(it) })
                .distinctBy { it.first }.take(MediaMux.MAX_AUDIO)
        }

        private fun firstAudio(master: String, base: String, variant: String, want: String? = null): String? {
            val lines = master.lines().map { it.trim() }
            val inf = lines.indices.firstNotNullOfOrNull { i ->
                val l = lines[i]
                if (!l.startsWith("#EXT-X-STREAM-INF")) return@firstNotNullOfOrNull null
                val uri = lines.drop(i + 1).firstOrNull { it.isNotBlank() && !it.startsWith("#") } ?: return@firstNotNullOfOrNull null
                l.takeIf { resolve(base, uri) == variant }
            } ?: return null
            val audioLines = lines.filter { it.startsWith("#EXT-X-MEDIA:") && "TYPE=AUDIO" in it }
            val named = RX_HLS_AUDIO_GROUP.find(inf)?.groupValues?.get(1)
            // r56 item 4: a variant that names no audio group (or a group no EXT-X-MEDIA has) while the playlist lists
            // audio renditions with a URI and the variant's CODECS name no audio. The player plays such a rendition (Media3
            // uses every audio rendition, whatever the group), so it streamed with sound; the download saved the variant
            // alone, silent. The renditions' own group is used then.
            val group = named?.takeIf { g -> audioLines.any { RX_HLS_GROUP_ID.find(it)?.groupValues?.get(1) == g } }
                ?: audioLines.firstOrNull { RX_HLS_URI.containsMatchIn(it) }?.takeIf { !variantHasAudio(inf) }
                    ?.let { RX_HLS_GROUP_ID.find(it)?.groupValues?.get(1) }
                ?: return null
            val media = audioLines.filter { RX_HLS_GROUP_ID.find(it)?.groupValues?.get(1) == group }
            // OL-5: the audio track picked in the download popup, when this group has it.
            if (want != null) DownloadTracks.parseMaster(master, base)?.let { m -> DownloadTracks.pickAudio(m.audios, group, want)?.uri?.let { return it } }
            val pick = media.firstOrNull { "DEFAULT=YES" in it && RX_HLS_URI.containsMatchIn(it) } ?: media.firstOrNull { RX_HLS_URI.containsMatchIn(it) } ?: return null
            return RX_HLS_URI.find(pick)?.groupValues?.get(1)?.let { resolve(base, it) }
        }

        /** r56 item 4: true when the `#EXT-X-STREAM-INF` line's CODECS name an audio codec (audio muxed in). Pure. */
        internal fun variantHasAudio(inf: String): Boolean =
            RX_HLS_CODECS.find(inf)?.groupValues?.get(1).orEmpty().split(',').map { it.trim().lowercase() }
                .any { c -> AUDIO_CODECS.any { c.startsWith(it) } }

        private val AUDIO_CODECS = listOf("mp4a", "ac-3", "ec-3", "ac-4", "opus", "flac", "vorbis", "alac", "dts", "mha1", "mhm1")

        /**
         * Segments of a media playlist. G8-1: `#EXT-X-BYTERANGE:<n>[@<o>]` makes the next segment bytes
         * o … o+n-1 of its URI; without `@o` it starts where the previous range of the same URI ended
         * (RFC 8216 §4.3.2.2). `EXT-X-MAP` takes its `BYTERANGE` attribute (offset 0 when absent).
         */
        fun parseMedia(text: String, base: String): List<Segment> {
            val out = ArrayList<Segment>()
            var key: String? = null; var iv: ByteArray? = null; var init: String? = null
            var initStart = -1L; var initLength = -1L
            var range: Pair<Long, Long?>? = null // length, offset
            val rangeEnd = HashMap<String, Long>()
            var seq = RX_HLSDOWNLOADER_3.find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
            for (raw in text.lines()) {
                val l = raw.trim()
                when {
                    l.startsWith("#EXT-X-KEY") -> {
                        val method = RX_HLSDOWNLOADER_4.find(l)?.groupValues?.get(1)
                        if (method == null || method == "NONE") { key = null; iv = null } else {
                            key = RX_HLS_URI.find(l)?.groupValues?.get(1)?.let { resolve(base, it) }
                            iv = RX_HLSDOWNLOADER_5.find(l)?.groupValues?.get(1)?.let(::hex)
                        }
                    }
                    l.startsWith("#EXT-X-MAP") -> {
                        init = RX_HLS_URI.find(l)?.groupValues?.get(1)?.let { resolve(base, it) }
                        val m = RX_HLS_MAP_BYTERANGE.find(l)
                        initLength = m?.groupValues?.get(1)?.toLongOrNull() ?: -1L
                        initStart = if (m != null) m.groupValues[2].toLongOrNull() ?: 0L else -1L
                    }
                    l.startsWith("#EXT-X-BYTERANGE:") -> {
                        val spec = l.substringAfter(':').trim()
                        range = spec.substringBefore('@').toLongOrNull()?.let { n -> n to (if ('@' in spec) spec.substringAfter('@').toLongOrNull() else null) }
                    }
                    l.isNotEmpty() && !l.startsWith("#") -> {
                        val u = resolve(base, l)
                        val r = range; range = null
                        out += if (r == null) Segment(u, key, iv, seq, init, initStart = initStart, initLength = initLength) else {
                            val from = r.second ?: rangeEnd[u] ?: 0L
                            rangeEnd[u] = from + r.first
                            Segment(u, key, iv, seq, init, from, r.first, initStart, initLength)
                        }
                        seq++
                    }
                }
            }
            return out
        }

        fun hex(s: String): ByteArray {
            val h = s.padStart(32, '0').takeLast(32)
            return ByteArray(16) { i -> h.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
        }

        fun ivFor(sequence: Long): ByteArray = ByteArray(16).also { b -> for (i in 0 until 8) b[15 - i] = (sequence shr (8 * i)).toByte() }

        fun decrypt(data: ByteArray, key: ByteArray, iv: ByteArray): ByteArray {
            val c = Cipher.getInstance("AES/CBC/PKCS5Padding")
            c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
            return c.doFinal(data)
        }
    }
}

/**
 * r52 Q17: how long a segment may take before it gets a second request: 4× the average segment so far, at least
 * 3 s (8 s before any segment finished, so a slow start isn't doubled). Thread-safe.
 */
internal class SegmentTimer {
    private var total = 0L
    private var count = 0
    @Synchronized fun record(ms: Long) { total += ms; count++ }
    @Synchronized fun hedgeAfterMs(): Long = if (count == 0) FIRST_MS else maxOf(MIN_MS, total / count * 4)
    private companion object { const val FIRST_MS = 8_000L; const val MIN_MS = 3_000L }
}

/** R16 (G8): resume point of a segmented download, stored as "segments:bytes". */
internal object HlsResume {
    fun write(segments: Int, bytes: Long) = "$segments:$bytes"

    /** Segments to skip and the file length they fill. Old or bad state, or a short file, starts over. */
    fun read(state: String?, fileLength: Long): Pair<Int, Long> {
        val parts = state?.trim()?.split(':') ?: return 0 to 0L
        val n = parts.getOrNull(0)?.toIntOrNull(); val b = parts.getOrNull(1)?.toLongOrNull()
        if (parts.size != 2 || n == null || b == null || n <= 0 || b <= 0 || fileLength < b) return 0 to 0L
        return n to b
    }
}
