/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.download

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.MediaFormatUtil
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.FileDataSource
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.inspector.MediaExtractorCompat
import androidx.media3.muxer.MediaMuxerCompat
import androidx.media3.muxer.SeekableMuxerOutput
import androidx.media3.muxer.WebmMuxer
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer

/**
 * Joins a video-only and an audio-only file into one playable file (no re-encoding, so it is fast
 * and lossless). Samples are interleaved by timestamp.
 *
 * ADR-022: on Android 9+ (all phones, newer TVs) this uses the platform MediaExtractor and
 * MediaMuxer. Below Android 9 (TV builds on Android 7–8.1) MP4 output uses Media3's own reader and
 * writer instead: the old platform MPEG4Writer rejects B-frame video ("do not support out of order
 * frames", G8-9) and the old platform MediaExtractor can't open a joined DASH SegmentTemplate fMP4
 * track ("Failed to instantiate extractor", G8-10). WebM output always uses the platform muxer.
 */
@OptIn(markerClass = [UnstableApi::class]) // ADR-022: Media3 compat muxer/extractor, pinned version
object MediaMux {
    /** True when this device needs Media3's reader and writer for an MP4 join (ADR-022). */
    fun useMedia3(sdk: Int = Build.VERSION.SDK_INT, webm: Boolean): Boolean = !webm && sdk < Build.VERSION_CODES.P

    /**
     * r56 item 4: the platform MP4 writer refuses Opus and Vorbis ("Unsupported mime 'audio/opus'"), so a DASH
     * stream with H.264 video and only Opus audio never finished. Media3's MP4 writer takes them. Pure.
     */
    fun mp4NeedsMedia3Writer(audioMimes: List<String?>): Boolean =
        audioMimes.any { it == MimeTypes.AUDIO_OPUS || it == MimeTypes.AUDIO_VORBIS }

    /**
     * r62 item 6: the platform MP4 writer takes AV1 only from Android 14 ("Unsupported mime 'video/av01'" before), so
     * YouTube's AV1 downloads were hidden on Android 10–13. Media3's MP4 writer writes AV1 (av1C) on every version. Pure.
     */
    fun mp4NeedsMedia3ForVideo(videoMime: String?, sdk: Int = Build.VERSION.SDK_INT): Boolean =
        videoMime == MimeTypes.VIDEO_AV1 && sdk < Build.VERSION_CODES.UPSIDE_DOWN_CAKE

    /**
     * r56 item 4: the platform WebM writer takes Opus from Android 8 (TV api24: "Track (audio/opus) … is not
     * supported", the VP9 + Opus download never finished). Below that Media3's WebM writer joins it. Pure.
     */
    fun webmTakes(audioMimes: List<String?>, sdk: Int = Build.VERSION.SDK_INT): Boolean =
        sdk >= Build.VERSION_CODES.O || audioMimes.none { it == MimeTypes.AUDIO_OPUS }

    /** The few MediaExtractor calls the join needs, so both readers can drive it. */
    private interface Reader {
        val trackCount: Int
        fun format(i: Int): MediaFormat
        fun select(i: Int)
        fun read(buffer: ByteBuffer): Int
        val time: Long
        val isSync: Boolean
        fun advance()
        fun release()
    }

    private class PlatformReader(path: String) : Reader {
        private val ex = MediaExtractor()
        init { try { ex.setDataSource(path) } catch (t: Throwable) { ex.release(); throw t } }
        override val trackCount get() = ex.trackCount
        override fun format(i: Int): MediaFormat = ex.getTrackFormat(i)
        override fun select(i: Int) = ex.selectTrack(i)
        override fun read(buffer: ByteBuffer) = ex.readSampleData(buffer, 0)
        override val time get() = ex.sampleTime
        override val isSync get() = ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0
        override fun advance() { ex.advance() }
        override fun release() = ex.release()
    }

    private class Media3Reader(path: String) : Reader {
        private val ex = MediaExtractorCompat(dev.asfakul.yumeiro.stream.SampleGuardExtractorsFactory(DefaultExtractorsFactory()), FileDataSource.Factory())
        init { try { ex.setDataSource(path) } catch (t: Throwable) { ex.release(); throw t } }
        override val trackCount get() = ex.trackCount
        override fun format(i: Int): MediaFormat = ex.getTrackFormat(i)
        override fun select(i: Int) = ex.selectTrack(i)
        override fun read(buffer: ByteBuffer) = ex.readSampleData(buffer, 0)
        override val time get() = ex.sampleTime
        override val isSync get() = ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0
        override fun advance() { ex.advance() }
        override fun release() = ex.release()
    }

    /** The few MediaMuxer calls the join needs. */
    private interface Writer {
        fun addTrack(format: MediaFormat): Int
        fun start()
        fun write(track: Int, buffer: ByteBuffer, info: MediaCodec.BufferInfo)
        fun stop()
        fun release()
    }

    private class PlatformWriter(path: String, webm: Boolean) : Writer {
        private val m = MediaMuxer(path, if (webm) MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM else MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        override fun addTrack(format: MediaFormat) = m.addTrack(format)
        override fun start() = m.start()
        override fun write(track: Int, buffer: ByteBuffer, info: MediaCodec.BufferInfo) = m.writeSampleData(track, buffer, info)
        override fun stop() = m.stop()
        override fun release() = m.release()
    }

    private class Media3Writer(path: String) : Writer {
        // Sample batching is off by default, so each sample is written before writeSampleData
        // returns and the one shared buffer can be reused.
        private val m = MediaMuxerCompat(path, MediaMuxerCompat.OUTPUT_FORMAT_MP4)
        override fun addTrack(format: MediaFormat) = m.addTrack(format)
        override fun start() = m.start()
        override fun write(track: Int, buffer: ByteBuffer, info: MediaCodec.BufferInfo) = m.writeSampleData(track, buffer, info)
        override fun stop() = m.stop()
        override fun release() = m.release()
    }

    /**
     * r56 item 4: Media3's WebM writer (Opus on Android 7, where the platform one refuses it); writes Cues. It numbers
     * one video and one audio track and needs a language on each, so extra audio languages are left out here.
     */
    private class Media3WebmWriter(path: String) : Writer {
        private val m = WebmMuxer.Builder(SeekableMuxerOutput.of(path)).build()
        private var closed = false
        private var audio = false
        override fun addTrack(format: MediaFormat): Int {
            val f = MediaFormatUtil.createFormatFromMediaFormat(format)
            if (MimeTypes.isAudio(f.sampleMimeType)) {
                if (audio) return -1
                audio = true
            }
            return m.addTrack(if (f.language == null) f.buildUpon().setLanguage(C.LANGUAGE_UNDETERMINED).build() else f)
        }
        override fun start() = Unit
        override fun write(track: Int, buffer: ByteBuffer, info: MediaCodec.BufferInfo) {
            if (track < 0) return
            val flags = if (info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0) C.BUFFER_FLAG_KEY_FRAME else 0
            m.writeSampleData(track, buffer, androidx.media3.muxer.BufferInfo(info.presentationTimeUs, info.size, flags))
        }
        override fun stop() { closed = true; m.close() }
        override fun release() { if (!closed) { closed = true; m.close() } }
    }

    fun merge(video: File, audio: File, out: File, webm: Boolean, onProgress: (Float) -> Unit = {}) =
        mergeAll(video, listOf(Audio(audio)), out, webm, onProgress)

    /** r37 item 22: one audio track to join, with its language (BCP 47 / ISO 639, null = unknown). */
    data class Audio(val file: File, val language: String? = null)

    /** Most audio tracks one download keeps (dub + sub + a few more; each is small next to the video). */
    const val MAX_AUDIO = 4

    /**
     * r57: a join that failed (a track the writer refuses, a file with no audio / video track, a broken sample). The
     * same files fail the same way every time, so the download stops at once with this message instead of being
     * retried as a network error ("Network error — Couldn't join…", ~4 min of "downloading"). The cause chain is
     * kept, so a full disk is still told apart ([DiskFull.isDiskFull]).
     */
    class JoinFailed(detail: String, cause: Throwable? = null) : IOException(
        if (detail.startsWith("Couldn't join")) detail else "Couldn't join video and audio: $detail", cause,
    )

    /**
     * r37 item 22: joins a video-only file and every audio file in [audios] into one file with one track each, so
     * the person can switch dub / original offline. The first audio is the default. A track's language goes into
     * the file (the player names it). Samples of all tracks are interleaved by timestamp.
     */
    fun mergeAll(video: File, audios: List<Audio>, out: File, webm: Boolean, onProgress: (Float) -> Unit = {}) {
        require(audios.isNotEmpty()) { "No audio to join" }
        out.delete()
        val media3 = useMedia3(webm = webm)
        // r73: an audio file that holds a track but no samples (TV api34 run 51585560081: the first of four Ravok
        // renditions decoded to nothing and the player never started) is left out; the next one becomes the default.
        val sounding = audios.filter { a -> runCatching { TsRuns.unifyInPlace(a.file); hasSamples(a.file, "audio/", media3) }.getOrDefault(true) }
        if (sounding.isEmpty()) throw JoinFailed("No audio track has any sound")
        val inputs = listOf(Audio(video) to "video/") + sounding.take(MAX_AUDIO).map { it to "audio/" }
        val sources = ArrayList<Pair<Reader, MediaFormat>>(inputs.size)
        try {
            for ((input, prefix) in inputs) {
                val f = input.file
                // r72 item 42: a TS track whose program changes partway is read as one program.
                TsRuns.unifyInPlace(f)
                val ex: Reader = if (media3) Media3Reader(f.absolutePath) else PlatformReader(f.absolutePath)
                val track = (0 until ex.trackCount).firstOrNull { ex.format(it).getString(MediaFormat.KEY_MIME)?.startsWith(prefix) == true }
                    ?: run { ex.release(); throw IOException("No ${prefix.trimEnd('/')} track in ${f.name}") }
                ex.select(track)
                val format = ex.format(track)
                input.language?.let { lang -> iso3(lang)?.let { format.setString(MediaFormat.KEY_LANGUAGE, it) } }
                sources += ex to format
            }
        } catch (t: Throwable) {
            sources.forEach { runCatching { it.first.release() } }
            throw if (t is kotlinx.coroutines.CancellationException) t else JoinFailed(t.message ?: t.javaClass.simpleName, t)
        }
        var muxer: Writer? = null
        try {
            val audioMimes = sources.drop(1).map { it.second.getString(MediaFormat.KEY_MIME) }
            val w: Writer = when {
                webm && !webmTakes(audioMimes) -> Media3WebmWriter(out.absolutePath)
                media3 || (!webm && (mp4NeedsMedia3Writer(audioMimes) || mp4NeedsMedia3ForVideo(sources[0].second.getString(MediaFormat.KEY_MIME)))) -> Media3Writer(out.absolutePath)
                else -> PlatformWriter(out.absolutePath, webm)
            }
            muxer = w
            val ids = sources.map { (_, format) -> w.addTrack(format) }
            val durationUs = sources.maxOf { (_, f) -> if (f.containsKey(MediaFormat.KEY_DURATION)) f.getLong(MediaFormat.KEY_DURATION) else 0L }
            w.start()
            val size = sources.maxOf { (_, f) -> if (f.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) f.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) else 0 }
                .coerceAtLeast(4 * 1024 * 1024)
            val buffer = ByteBuffer.allocateDirect(size)
            val info = MediaCodec.BufferInfo()
            val done = BooleanArray(sources.size)
            var lastReport = 0L
            while (true) {
                // Next sample: the source whose timestamp is behind (keeps audio and video interleaved).
                var i = -1
                for (k in sources.indices) if (!done[k] && (i < 0 || sources[k].first.time < sources[i].first.time)) i = k
                if (i < 0) break
                val ex = sources[i].first
                buffer.clear()
                val n = ex.read(buffer)
                if (n < 0) { done[i] = true; continue }
                info.offset = 0; info.size = n
                info.presentationTimeUs = ex.time.coerceAtLeast(0)
                info.flags = if (ex.isSync) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                buffer.position(0); buffer.limit(n)
                w.write(ids[i], buffer, info)
                ex.advance()
                if (durationUs > 0 && info.presentationTimeUs - lastReport > 2_000_000) {
                    lastReport = info.presentationTimeUs
                    onProgress((info.presentationTimeUs.toFloat() / durationUs).coerceIn(0f, 1f))
                }
            }
            w.stop()
        } catch (t: Throwable) {
            out.delete()
            throw if (t is kotlinx.coroutines.CancellationException) t else JoinFailed(t.message ?: t.javaClass.simpleName, t)
        } finally {
            muxer?.let { m -> runCatching { m.release() } }
            sources.forEach { runCatching { it.first.release() } }
        }
    }

    /** True when [f]'s first [prefix] track gives at least one sample (a reader of its own; released). */
    private fun hasSamples(f: File, prefix: String, media3: Boolean): Boolean {
        val ex: Reader = if (media3) Media3Reader(f.absolutePath) else PlatformReader(f.absolutePath)
        try {
            val track = (0 until ex.trackCount).firstOrNull { ex.format(it).getString(MediaFormat.KEY_MIME)?.startsWith(prefix) == true } ?: return false
            ex.select(track)
            val buffer = ByteBuffer.allocateDirect(4 * 1024 * 1024)
            return ex.read(buffer) > 0
        } finally { runCatching { ex.release() } }
    }

    /** The three-letter code an MP4 track keeps (\"en\" / \"en-US\" / \"eng\" → \"eng\"); null when unknown. Pure. */
    fun iso3(language: String): String? {
        val tag = language.trim().replace('_', '-').substringBefore('-')
        if (tag.isEmpty() || tag.equals("und", true)) return null
        return runCatching { java.util.Locale.forLanguageTag(tag).isO3Language }.getOrNull()?.takeIf { it.length == 3 }
            ?: tag.lowercase().takeIf { it.length == 3 && it.all { c -> c in 'a'..'z' } }
    }

    /**
     * NF-2b-3: rewrites a one-file MPEG-TS download as MP4 without re-encoding (fast, lossless; galleries,
     * TVs and other players seek in it). Media3's reader and writer on every Android version (ADR-022:
     * pure Java, B-frames and Annex-B H.264 handled, same code on TV api24 and phones). Every video and
     * audio track is copied in file order; the video starts at its first key frame. Throws when the input
     * can't be read or a codec can't go into MP4 (for example AC-3 audio); [out] is then removed and the
     * caller keeps the TS file. [keepGoing] is checked every few hundred samples (a pause or delete).
     */
    fun remux(input: File, out: File, keepGoing: () -> Boolean = { true }) =
        remux(input.name, { it.setDataSource(input.toURI().toString()) }, null, out, keepGoing)

    /**
     * R29 (seek): the same lossless rewrite for any source the Media3 reader opens ([open] sets the data source; a
     * content:// file needs [dataSourceFactory] = a DefaultDataSource). Used to give a file that has no seek index
     * (fragmented MP4 saved from HLS/DASH, MPEG-TS, Matroska without Cues) a normal MP4 index, so the player can
     * jump anywhere. [onProgress] gets 0..1 when the duration is known.
     *
     * Timestamps: a file joined from HLS segments can restart its clock at a discontinuity (ad splices, a
     * re-encoded segment). The MP4 writer needs each track to move forward, so a jump back of more than
     * [GAP_BACK_US] or forward of more than [GAP_FORWARD_US] is folded into that track's offset (the next sample
     * lands one frame after the last). Normal B-frame reordering (tens of ms) is never touched.
     */
    fun remux(
        name: String,
        open: (MediaExtractorCompat) -> Unit,
        dataSourceFactory: androidx.media3.datasource.DataSource.Factory?,
        out: File,
        keepGoing: () -> Boolean = { true },
        onProgress: (Float) -> Unit = {},
    ) {
        out.delete()
        val ex = MediaExtractorCompat(dev.asfakul.yumeiro.stream.SampleGuardExtractorsFactory(DefaultExtractorsFactory()), dataSourceFactory ?: FileDataSource.Factory())
        var muxer: MediaMuxerCompat? = null
        var ok = false
        try {
            open(ex)
            val w = MediaMuxerCompat(out.absolutePath, MediaMuxerCompat.OUTPUT_FORMAT_MP4).also { muxer = it }
            val ids = HashMap<Int, Int>()
            var video = -1
            var maxSize = 0
            var durationUs = 0L
            for (i in 0 until ex.trackCount) {
                val f = ex.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                val isVideo = mime.startsWith("video/")
                if (!isVideo && !mime.startsWith("audio/")) continue // ID3 / captions stay out
                if (isVideo && video >= 0) continue // one picture track
                ids[i] = w.addTrack(f)
                ex.selectTrack(i)
                if (isVideo) video = i
                if (f.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) maxSize = maxOf(maxSize, f.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE))
                if (f.containsKey(MediaFormat.KEY_DURATION)) durationUs = maxOf(durationUs, f.getLong(MediaFormat.KEY_DURATION))
            }
            if (ids.isEmpty()) throw IOException("No video or audio track in $name")
            w.start()
            val buffer = ByteBuffer.allocateDirect(maxSize.coerceAtLeast(4 * 1024 * 1024))
            val info = MediaCodec.BufferInfo()
            var videoStarted = video < 0
            var samples = 0
            val clocks = HashMap<Int, TrackClock>()
            var lastReport = 0L
            while (true) {
                val track = ex.sampleTrackIndex
                if (track < 0) break
                buffer.clear()
                val n = ex.readSampleData(buffer, 0)
                if (n < 0) break
                val key = ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0
                if (track == video && !videoStarted) { if (key) videoStarted = true else { ex.advance(); continue } }
                val id = ids[track]
                if (id != null && n > 0) {
                    val t = clocks.getOrPut(track) { TrackClock() }.map(ex.sampleTime)
                    info.set(0, n, t, if (key) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                    buffer.position(0); buffer.limit(n)
                    w.writeSampleData(id, buffer, info)
                    samples++
                    if (samples % 400 == 0 && !keepGoing()) throw kotlinx.coroutines.CancellationException("Remux stopped")
                    if (durationUs > 0 && t - lastReport > 2_000_000) { lastReport = t; onProgress((t.toFloat() / durationUs).coerceIn(0f, 1f)) }
                }
                ex.advance()
            }
            if (samples == 0 || !videoStarted) throw IOException("No samples to convert in $name")
            w.stop()
            ok = true
            onProgress(1f)
        } catch (t: Throwable) {
            throw if (t is IOException || t is kotlinx.coroutines.CancellationException) t else IOException("Couldn't convert to MP4: ${t.message}", t)
        } finally {
            muxer?.let { m -> runCatching { m.release() } }
            runCatching { ex.release() }
            if (!ok) out.delete()
        }
    }

    /** A jump back larger than this is a clock restart, not B-frame reordering. */
    const val GAP_BACK_US = 1_000_000L
    /** A jump forward larger than this is a clock jump (no real video has a 10 s hole between two samples). */
    const val GAP_FORWARD_US = 10_000_000L

    /** R29: keeps one track's timestamps moving forward across clock restarts (see [remux]). */
    internal class TrackClock {
        private var offset = 0L
        private var last = Long.MIN_VALUE
        private var step = 40_000L // one frame at 25 fps until the real spacing is known
        fun map(raw: Long): Long {
            val src = raw.coerceAtLeast(0L)
            var t = src + offset
            if (last != Long.MIN_VALUE) {
                val d = t - last
                if (d < -GAP_BACK_US || d > GAP_FORWARD_US) {
                    offset += last + step - t
                    t = last + step
                } else if (d in 1..GAP_BACK_US) {
                    step = (step * 7 + d) / 8
                }
            }
            if (t > last) last = t
            return t
        }
    }

    /**
     * NF-2b-4: after a TS HLS download, turns [part] into MP4 when [enabled] (kill switch `dl_ts_remux`)
     * and the free space ([freeBytes], below 0 = unknown) holds a second copy. Writes `part.remux`, then
     * replaces [part]. Returns the container of [part] afterwards: "mp4", or "ts" when it was kept as TS
     * (switch off, no space, or the remux failed). r72: a file whose program changes partway is made one program
     * first ([TsRuns.unifyInPlace]), whether or not it then becomes MP4. A pause or delete during it is rethrown.
     */
    fun tsToMp4(part: File, enabled: Boolean, freeBytes: Long, keepGoing: () -> Boolean = { true }): String {
        if (!part.isFile) return "ts"
        if (freeBytes in 0 until part.length() + DiskFull.MARGIN) return "ts"
        // r72 item 42: one program for the whole file first (an intro without audio made it silent), also when the
        // MP4 step is off or refuses the audio codec and the TS file is kept.
        TsRuns.unifyInPlace(part, keepGoing)
        if (!enabled) return "ts"
        val tmp = File(part.parentFile, part.name + ".remux")
        return try {
            remux(part, tmp, keepGoing)
            if (!tmp.renameTo(part)) { tmp.copyTo(part, overwrite = true); tmp.delete() }
            "mp4"
        } catch (e: kotlinx.coroutines.CancellationException) {
            tmp.delete(); throw e
        } catch (e: Throwable) {
            android.util.Log.w("MediaMux", "TS to MP4 failed, keeping TS: ${e.message}")
            tmp.delete(); "ts"
        }
    }
}
