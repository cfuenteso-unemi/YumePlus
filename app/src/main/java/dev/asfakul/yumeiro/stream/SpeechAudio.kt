/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.stream

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.text.SubtitleParser
import androidx.media3.extractor.text.ssa.SsaParser
import androidx.media3.extractor.text.subrip.SubripParser
import androidx.media3.extractor.text.webvtt.WebvttParser
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * r52 Q16: reads what "Time by speech" compares: the speech-band loudness of the video's sound (decoded on the
 * phone, nothing leaves it) and the times of the subtitle file's lines. Call off the main thread.
 */
object SpeechAudio {
    /** How much sound is read around the current position: enough lines to match, quick to decode. */
    const val WINDOW_MS = 180_000L
    const val LEAD_MS = 30_000L

    /**
     * The subtitle delay (ms) that puts [subUri]'s lines on the speech of [videoUri] around [positionMs]; null when
     * the sound or the file can't be read (a playlist stream, an embedded track) or nothing clearly matches.
     */
    fun findShift(context: Context, videoUri: String, subUri: Uri, language: String?, positionMs: Long): Long? {
        val headers = StreamRepository.requestFor(videoUri)?.requestHeaders().orEmpty()
        val start = (positionMs - LEAD_MS).coerceAtLeast(0)
        val speech = energies(context, videoUri, headers, start, WINDOW_MS)?.let { SpeechSync.speechFrames(it) }
        return speech?.let { SpeechSync.bestOffsetMs(it, cueTimes(context, subUri, headers, language), start) }
    }

    /** Per-10 ms speech-band energies of [lengthMs] of sound from [startMs]; null when the sound can't be read. */
    fun energies(context: Context, uri: String, headers: Map<String, String>, startMs: Long, lengthMs: Long): FloatArray? = runCatching {
        val ex = MediaExtractor()
        try {
            if (uri.startsWith("http", ignoreCase = true)) ex.setDataSource(uri, headers) else ex.setDataSource(context, Uri.parse(uri), headers)
            val track = (0 until ex.trackCount).firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
            track?.let {
                ex.selectTrack(it)
                ex.seekTo(startMs * 1000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                decode(ex, ex.getTrackFormat(it), EnergyMeter(startMs * 1000, (lengthMs / SpeechSync.FRAME_MS).toInt()), (startMs + lengthMs) * 1000)
            }
        } finally {
            ex.release()
        }
    }.getOrNull()

    private fun decode(ex: MediaExtractor, fmt: MediaFormat, meter: EnergyMeter, toUs: Long): FloatArray {
        val codec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME).orEmpty())
        meter.format(fmt)
        codec.configure(fmt, null, null, 0)
        codec.start()
        try {
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            while (!outputDone) {
                if (!inputDone) inputDone = feed(ex, codec, toUs)
                outputDone = drain(codec, info, meter)
            }
        } finally {
            runCatching { codec.stop() }
            codec.release()
        }
        return meter.energies()
    }

    /** Queues one sample; true once the end (of the file or of the window) is queued. */
    private fun feed(ex: MediaExtractor, codec: MediaCodec, toUs: Long): Boolean {
        val i = codec.dequeueInputBuffer(10_000)
        if (i < 0) return false
        val n = ex.readSampleData(codec.getInputBuffer(i) ?: ByteBuffer.allocate(0), 0)
        val end = n < 0 || ex.sampleTime > toUs
        if (end) codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
        else { codec.queueInputBuffer(i, 0, n, ex.sampleTime, 0); ex.advance() }
        return end
    }

    /** Takes one decoded buffer into [meter]; true at the end of the stream. */
    private fun drain(codec: MediaCodec, info: MediaCodec.BufferInfo, meter: EnergyMeter): Boolean {
        val o = codec.dequeueOutputBuffer(info, 10_000)
        if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) meter.format(codec.outputFormat)
        if (o < 0) return false
        codec.getOutputBuffer(o)?.let { if (info.size > 0) meter.add(it, info.offset, info.size, info.presentationTimeUs) }
        codec.releaseOutputBuffer(o, false)
        return info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
    }

    /** Line times (ms, as written in the file) of a subtitle file; empty when it can't be read. */
    @OptIn(UnstableApi::class)
    fun cueTimes(context: Context, uri: Uri, headers: Map<String, String>, language: String?): List<LongRange> = runCatching {
        val bytes = read(context, uri, headers)
        val kind = SubtitleSniffer.kind(SubtitleSniffer.decode(bytes, 0, bytes.size))
        val parser: SubtitleParser? = when (kind) {
            SubtitleKind.WEBVTT, SubtitleKind.VTT_NO_HEADER -> WebvttParser()
            SubtitleKind.SUBRIP -> SubripParser()
            SubtitleKind.SSA -> SsaParser()
            SubtitleKind.UNKNOWN -> null
        }
        val data = SubtitleSniffer.prepare(bytes, 0, bytes.size, kind, language)
        val out = mutableListOf<LongRange>()
        parser?.parse(data, 0, data.size, SubtitleParser.OutputOptions.allCues()) { c ->
            if (c.startTimeUs != C.TIME_UNSET && c.durationUs > 0 && c.cues.isNotEmpty()) out += (c.startTimeUs / 1000)..((c.startTimeUs + c.durationUs) / 1000)
        }
        out.toList()
    }.getOrDefault(emptyList())

    private fun read(context: Context, uri: Uri, headers: Map<String, String>): ByteArray =
        if (uri.scheme == "http" || uri.scheme == "https") {
            val req = okhttp3.Request.Builder().url(uri.toString()).apply { headers.forEach { (k, v) -> header(k, v) } }.build()
            baseClientFor(uri.toString(), context).newCall(req).execute().use { it.body.bytes() }
        } else {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: ByteArray(0)
        }

    /** Mean square of the speech band (≈300-3400 Hz) per 10 ms frame, from 16-bit or float PCM. */
    private class EnergyMeter(private val fromUs: Long, frames: Int) {
        private val sum = DoubleArray(frames)
        private val count = IntArray(frames)
        private var rate = 44_100
        private var channels = 2
        private var isFloat = false
        private var hpPrevIn = 0.0
        private var hpPrevOut = 0.0
        private var lp = 0.0

        fun format(f: MediaFormat) {
            if (f.containsKey(MediaFormat.KEY_SAMPLE_RATE)) rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            if (f.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
            isFloat = f.containsKey(MediaFormat.KEY_PCM_ENCODING) && f.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
        }

        fun add(buf: ByteBuffer, offset: Int, size: Int, ptsUs: Long) {
            val b = buf.duplicate().order(ByteOrder.nativeOrder())
            b.position(offset)
            b.limit(offset + size)
            val bytesPerFrame = channels * if (isFloat) 4 else 2
            val dt = 1.0 / rate
            val hpA = 1.0 / (1.0 + 2 * Math.PI * 300.0 * dt)
            val lpA = 2 * Math.PI * 3400.0 * dt / (1.0 + 2 * Math.PI * 3400.0 * dt)
            for (k in 0 until size / bytesPerFrame) {
                var mono = 0.0
                repeat(channels) { mono += if (isFloat) b.float.toDouble() else b.short / 32768.0 }
                mono /= channels
                val hp = hpA * (hpPrevOut + mono - hpPrevIn)
                hpPrevIn = mono
                hpPrevOut = hp
                lp += lpA * (hp - lp)
                val frame = ((ptsUs + k * 1_000_000L / rate - fromUs) / (SpeechSync.FRAME_MS * 1000)).toInt()
                if (frame in sum.indices) { sum[frame] += lp * lp; count[frame]++ }
            }
        }

        /** Frames with no sound decoded (past the end of the file) are cut off. */
        fun energies(): FloatArray {
            val last = count.indexOfLast { it > 0 }
            return FloatArray(last + 1) { if (count[it] > 0) (sum[it] / count[it]).toFloat() else 0f }
        }
    }
}
