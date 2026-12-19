/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * r54 item 8 (D54-dub): the dub's mixer in the video player's audio sink. Spoken subtitle lines ([Clip], made by
 * [dev.asfakul.yumeiro.subtitles.dub.SubtitleDub]) are added to the decoded sound at their media time, and the
 * original is turned down ([DUCK_DB]) around each line. It runs on the player's own audio clock (before the speed
 * processor), so pause, seek and speed changes need nothing extra. Off or no line nearby = samples are copied
 * through unchanged. Encoded passthrough (AC-3 / DTS to a receiver) never reaches a PCM processor: then [lastBlockAt]
 * stays old and the dub says it isn't available.
 *
 * The maths ([Dsp]) is pure and unit-tested.
 */
object DubMixer {
    /** The original's level while a line is spoken. */
    const val DUCK_DB = -12f
    /** How long the original takes to go down before a line, and to come back after it. */
    const val ATTACK_US = 120_000L
    const val RELEASE_US = 300_000L
    /** The spoken line's own fade in and out (no clicks when a line is cut at the next one). */
    const val FADE_US = 10_000L

    /** One spoken line: 16-bit mono [pcm] at [rate] Hz, heard from [startUs] to at most [endUs] (media time). */
    class Clip(val id: Int, val startUs: Long, val endUs: Long, val pcm: ShortArray, val rate: Int, val late: Boolean = false) {
        /** Where the line really stops: its own end, or [endUs] when it is longer than its slot. */
        val stopUs: Long get() = minOf(endUs, startUs + pcm.size * 1_000_000L / rate.coerceAtLeast(1))
    }

    /** True while a dub is on in the player (set by SubtitleDub). */
    @Volatile var on: Boolean = false
    /** The lines placed now, by start (copy-on-write: the audio thread reads it without a lock). */
    @Volatile internal var clips: List<Clip> = emptyList()
        private set
    private val lock = Any()

    /** Media position (µs) of the last block the mixer saw; [C.TIME_UNSET] before the first. */
    @Volatile var mediaUs: Long = C.TIME_UNSET
        internal set
    /** System uptime (ms) of the last decoded block: old while the sound goes out undecoded (passthrough). */
    @Volatile var lastBlockAt: Long = 0L
        internal set
    /** Counts the sound restarting at a new place (seeks, a new stream): the lines are placed again from there. */
    @Volatile var restarts: Int = 0
        internal set
    /** Frames that had a spoken line mixed in (device tests and the info overlay). */
    @Volatile var framesMixed: Long = 0L

    fun put(c: Clip) = synchronized(lock) { clips = (clips.filterNot { it.id == c.id } + c).sortedBy { it.startUs } }
    fun ids(): Set<Int> = clips.mapTo(HashSet()) { it.id }

    /** Forgets lines that ended before [us] (and, after a seek far ahead or back, the ones too far away). */
    fun keepAround(us: Long, aheadUs: Long) = synchronized(lock) {
        clips = clips.filter { it.stopUs + RELEASE_US >= us && it.startUs <= us + aheadUs }
    }

    fun clear() = synchronized(lock) { clips = emptyList() }

    /** After a seek: lines placed on their own time stay; the ones that started late are made again. */
    fun dropLate() = synchronized(lock) { clips = clips.filterNot { it.late } }

    // region test trace (device tests read it by name; off in normal use)

    @Volatile private var trace: StringBuilder? = null

    /** Starts recording one line per block: "mediaMs inPeak outPeak gain". */
    fun startTraceForTest() { trace = StringBuilder() }

    /** The recorded blocks so far (recording goes on). */
    fun traceForTest(): String = trace?.let { synchronized(it) { it.toString() } }.orEmpty()

    fun stopTraceForTest() { trace = null }

    /** A note in the trace ("# …"): what the dub did, for the device test's report. */
    fun note(text: String) {
        val t = trace ?: return
        synchronized(t) { if (t.length < 400_000) t.append("# ").append(text).append('\n') }
    }

    internal fun record(mediaMs: Long, inPeak: Float, outPeak: Float, gain: Float) {
        val t = trace ?: return
        synchronized(t) { if (t.length < 400_000) t.append(mediaMs).append(' ').append(inPeak).append(' ').append(outPeak).append(' ').append(gain).append('\n') }
    }

    // endregion

    /** A block of audio: where it starts (media µs), how many frames, channels, sample rate. */
    data class Block(val startUs: Long, val frames: Int, val channels: Int, val rate: Int)

    /** Pure mixing maths for one block. */
    object Dsp {
        val duckLin: Float = 10f.pow(DUCK_DB / 20f)

        /** The original's gain at [tUs]: 1 away from lines, [duck] during them, ramps before and after. */
        fun gainAt(tUs: Long, clips: List<Clip>, duck: Float = duckLin): Float {
            var g = 1f
            for (c in clips) {
                val s = c.startUs
                val e = c.stopUs
                val v = when {
                    tUs < s - ATTACK_US || tUs > e + RELEASE_US -> 1f
                    tUs < s -> 1f - (1f - duck) * (tUs - (s - ATTACK_US)).toFloat() / ATTACK_US
                    tUs <= e -> duck
                    else -> duck + (1f - duck) * (tUs - e).toFloat() / RELEASE_US
                }
                if (v < g) g = v
            }
            return g
        }

        /** The spoken sample at [tUs] (-1..1), 0 outside every line. Linear interpolation, short fades at both ends. */
        fun voiceAt(tUs: Long, clips: List<Clip>): Float {
            val c = clips.firstOrNull { tUs >= it.startUs && tUs < it.stopUs && (tUs - it.startUs) * it.rate / 1_000_000 < it.pcm.size }
                ?: return 0f
            val pos = (tUs - c.startUs) * c.rate / 1_000_000.0
            val i = pos.toInt()
            val a = c.pcm[i] / 32768f
            val b = if (i + 1 < c.pcm.size) c.pcm[i + 1] / 32768f else a
            val fade = minOf(1f, (tUs - c.startUs).toFloat() / FADE_US, (c.stopUs - tUs).toFloat() / FADE_US)
            return (a + (b - a) * (pos - i).toFloat()) * fade
        }

        /** The lines that touch the block [fromUs]..[toUs] (with the duck ramps). */
        fun near(clips: List<Clip>, fromUs: Long, toUs: Long): List<Clip> =
            clips.filter { it.startUs - ATTACK_US <= toUs && it.stopUs + RELEASE_US >= fromUs }

        /**
         * Mixes in place the [block]'s interleaved frames in [buf] (float, -1..1). The voice goes into the front
         * channels (left, right, centre). Returns the gain at the block start.
         */
        fun process(buf: FloatArray, block: Block, clips: List<Clip>): Float {
            val channels = block.channels
            val voiceCh = minOf(channels, 3)
            var first = 1f
            var i = 0
            for (f in 0 until block.frames) {
                val t = block.startUs + f * 1_000_000L / block.rate
                val g = gainAt(t, clips)
                if (f == 0) first = g
                val v = voiceAt(t, clips)
                for (c in 0 until channels) {
                    var x = buf[i + c] * g
                    if (c < voiceCh) x += v
                    buf[i + c] = x.coerceIn(-1f, 1f)
                }
                i += channels
            }
            return first
        }

        fun peak(buf: FloatArray, n: Int): Float {
            var p = 0f
            for (k in 0 until n) { val a = abs(buf[k]); if (a > p) p = a }
            return p
        }
    }

    /** The Media3 processor: 16-bit or float PCM in, the same out. */
    @OptIn(UnstableApi::class)
    class Processor : BaseAudioProcessor() {
        private var offsetUs = 0L
        private var frames = 0L
        private var scratch = FloatArray(0)

        override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
            val enc = inputAudioFormat.encoding
            if (enc != C.ENCODING_PCM_16BIT && enc != C.ENCODING_PCM_FLOAT) return AudioProcessor.AudioFormat.NOT_SET
            return inputAudioFormat
        }

        /** Media3 1.11 gives the stream position the next buffers start at (after a seek too). */
        override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
            offsetUs = streamMetadata.positionOffsetUs
            frames = 0L
            // A seek: lines that started late (after their time) are made again for the new place.
            dropLate()
            mediaUs = offsetUs
            restarts++
        }

        override fun queueInput(inputBuffer: ByteBuffer) {
            val size = inputBuffer.remaining()
            if (size == 0) return
            val fmt = inputAudioFormat
            val ch = fmt.channelCount.coerceAtLeast(1)
            val rate = fmt.sampleRate.coerceAtLeast(1)
            val float = fmt.encoding == C.ENCODING_PCM_FLOAT
            val n = size / (if (float) 4 else 2)
            val count = n / ch
            val startUs = offsetUs + frames * 1_000_000L / rate
            val endUs = startUs + count * 1_000_000L / rate
            frames += count
            mediaUs = startUs
            lastBlockAt = android.os.SystemClock.uptimeMillis()
            val out = replaceOutputBuffer(size)
            val near = if (on) Dsp.near(clips, startUs, endUs) else emptyList()
            if (near.isEmpty()) {
                if (trace != null) record(startUs / 1000, -1f, -1f, 1f)
                out.put(inputBuffer); out.flip(); return
            }
            if (scratch.size < n) scratch = FloatArray(n)
            toFloats(inputBuffer.order(ByteOrder.nativeOrder()), n, float)
            val inPeak = if (trace != null) Dsp.peak(scratch, n) else 0f
            val g = Dsp.process(scratch, Block(startUs, count, ch, rate), near)
            framesMixed += count
            if (trace != null) record(startUs / 1000, inPeak, Dsp.peak(scratch, n), g)
            fromFloats(out, n, float)
            out.flip()
        }

        private fun toFloats(src: ByteBuffer, n: Int, float: Boolean) {
            if (float) for (k in 0 until n) scratch[k] = src.getFloat() else for (k in 0 until n) scratch[k] = src.getShort() / 32768f
        }

        private fun fromFloats(out: ByteBuffer, n: Int, float: Boolean) {
            if (float) for (k in 0 until n) out.putFloat(scratch[k])
            else for (k in 0 until n) out.putShort((scratch[k] * 32767f).roundToInt().coerceIn(-32768, 32767).toShort())
        }

        override fun onReset() { scratch = FloatArray(0); offsetUs = 0L; frames = 0L }
    }
}
