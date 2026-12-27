/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.stream

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import androidx.media3.extractor.text.SubtitleParser
import java.util.concurrent.atomic.AtomicLong

/**
 * r34 item 8 (crash 2.4.0-beta.8, Redmi Note 8, ExoPlayer:Playback):
 * `OutOfMemoryError: Failed to allocate a 257535640 byte allocation` in
 * `DecoderInputBuffer.createReplacementByteBuffer` (a heap buffer, so a metadata / text / image renderer).
 *
 * Cause: one sample of a downloaded file claimed ~257 MB. A broken or concatenated container (a saved HLS stream
 * with an ID3 tag whose sync-safe size is garbage, a cut MP4 sample table, a timed-metadata track) makes the
 * extractor write a "sample" of hundreds of megabytes. The sample queue holds it all, then the renderer asks for a
 * second buffer of the same size: two copies of 257 MB on a 512 MB heap.
 *
 * Fix: every extractor's tracks go through [GuardedTrackOutput]. A single sample may not exceed a cap that no real
 * frame comes near ([capFor]). Bytes past the cap are read and thrown away (the extractor never notices) and the
 * sample is committed with what was kept; a broken non-audio/video track is silenced for the rest of the file. The
 * video and the sound keep playing; at worst one damaged frame shows, instead of the app closing.
 */
@OptIn(UnstableApi::class, androidx.media3.common.util.ExperimentalApi::class)
class SampleGuardExtractorsFactory(private val delegate: ExtractorsFactory) : ExtractorsFactory {
    // r77: [ForeignContainerExtractor] goes first, so a WMV/RealMedia file under another name fails in 16 bytes
    // (and moves to mpv) instead of after every Media3 sniff.
    override fun createExtractors(): Array<Extractor> =
        (listOf<Extractor>(ForeignContainerExtractor()) + delegate.createExtractors().map(::GuardedExtractor)).toTypedArray()

    override fun createExtractors(uri: Uri, responseHeaders: Map<String, List<String>>): Array<Extractor> =
        (listOf<Extractor>(ForeignContainerExtractor()) + delegate.createExtractors(uri, responseHeaders).map(::GuardedExtractor)).toTypedArray()

    override fun setSubtitleParserFactory(subtitleParserFactory: SubtitleParser.Factory): ExtractorsFactory {
        delegate.setSubtitleParserFactory(subtitleParserFactory); return this
    }

    @Suppress("DEPRECATION")
    @Deprecated("Forwarded for Media3; see ExtractorsFactory")
    override fun experimentalSetTextTrackTranscodingEnabled(textTrackTranscodingEnabled: Boolean): ExtractorsFactory {
        delegate.experimentalSetTextTrackTranscodingEnabled(textTrackTranscodingEnabled); return this
    }

    override fun experimentalSetCodecsToParseWithinGopSampleDependencies(codecFlags: Int): ExtractorsFactory {
        delegate.experimentalSetCodecsToParseWithinGopSampleDependencies(codecFlags); return this
    }

    companion object {
        /** Samples cut since the process started (device tests and the debug overlay read it). */
        val trimmed = AtomicLong()

        /**
         * Largest single sample kept for a track of [trackType]. Real 4K HEVC/AV1 intra frames stay under ~6 MB and
         * audio frames under 1 MB. The video cap must also stay at or below the smallest player buffer
         * ([StreamMediaFactory.bufferBudgetBytes], 16 MB): a sample larger than the buffer can never finish loading,
         * so a damaged file would freeze instead of crash.
         */
        fun capFor(trackType: Int): Int = when (trackType) {
            C.TRACK_TYPE_VIDEO -> 16 * MB
            C.TRACK_TYPE_AUDIO -> 2 * MB
            C.TRACK_TYPE_IMAGE -> 8 * MB
            else -> 2 * MB // metadata, text, camera motion
        }

        private const val MB = 1024 * 1024
    }
}

@OptIn(UnstableApi::class)
private class GuardedExtractor(private val inner: Extractor) : Extractor {
    override fun sniff(input: ExtractorInput): Boolean = inner.sniff(input)
    override fun init(output: ExtractorOutput) = inner.init(GuardedOutput(output))
    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int = inner.read(input, seekPosition)
    override fun seek(position: Long, timeUs: Long) = inner.seek(position, timeUs)
    override fun release() = inner.release()
    override fun getSniffFailureDetails() = inner.sniffFailureDetails
    override fun getUnderlyingImplementation(): Extractor = inner.underlyingImplementation
}

@OptIn(UnstableApi::class)
private class GuardedOutput(private val inner: ExtractorOutput) : ExtractorOutput {
    override fun track(id: Int, type: Int): TrackOutput =
        GuardedTrackOutput(inner.track(id, type), SampleGuardExtractorsFactory.capFor(type), type)
    override fun endTracks() = inner.endTracks()
    override fun seekMap(seekMap: SeekMap) = inner.seekMap(seekMap)
}

/**
 * A [TrackOutput] that never lets one sample grow past [cap] bytes. Pure byte bookkeeping, so it is unit tested
 * without a player (SampleGuardTest).
 */
@OptIn(UnstableApi::class)
internal class GuardedTrackOutput(
    private val inner: TrackOutput,
    private val cap: Int,
    private val trackType: Int,
) : TrackOutput {
    /** Bytes the extractor wrote since the last committed sample, and how many of them reached [inner]. */
    private var seen = 0L
    private var kept = 0L
    /** A broken metadata / text / image track: nothing more is passed on for this file. */
    private var silenced = false
    private val scratch by lazy { ByteArray(SCRATCH) }

    private val audioVideo get() = trackType == C.TRACK_TYPE_VIDEO || trackType == C.TRACK_TYPE_AUDIO

    /**
     * The container's own "largest sample" claim goes to the decoder as its input buffer size (MP4 takes it from the
     * sample table). A damaged table claims hundreds of MB, and the codec would allocate that per input buffer.
     */
    override fun format(format: Format) = inner.format(
        if (format.maxInputSize != Format.NO_VALUE && format.maxInputSize > cap) format.buildUpon().setMaxInputSize(cap).build() else format,
    )

    override fun sampleData(input: DataReader, length: Int, allowEndOfInput: Boolean, sampleDataPart: Int): Int {
        val room = if (silenced) 0L else cap - kept
        if (room >= length) {
            val n = inner.sampleData(input, length, allowEndOfInput, sampleDataPart)
            if (n > 0) { seen += n; kept += n }
            return n
        }
        if (room > 0) {
            val n = inner.sampleData(input, room.toInt(), allowEndOfInput, sampleDataPart)
            if (n > 0) { seen += n; kept += n }
            return n
        }
        // Over the cap: read and drop, so the extractor's position stays right.
        val n = input.read(scratch, 0, minOf(length, SCRATCH))
        if (n == C.RESULT_END_OF_INPUT) {
            if (allowEndOfInput) return C.RESULT_END_OF_INPUT
            throw java.io.EOFException()
        }
        seen += n
        return n
    }

    override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) {
        val room = if (silenced) 0L else (cap - kept).coerceAtLeast(0)
        val pass = minOf(room, length.toLong()).toInt()
        if (pass > 0) inner.sampleData(data, pass, sampleDataPart)
        if (length > pass) data.skipBytes(length - pass)
        seen += length; kept += pass
    }

    override fun sampleMetadata(timeUs: Long, flags: Int, size: Int, offset: Int, cryptoData: TrackOutput.CryptoData?) {
        val dropped = seen - kept
        if (dropped == 0L && !silenced) {
            inner.sampleMetadata(timeUs, flags, size, offset, cryptoData)
            seen = offset.toLong(); kept = offset.toLong()
            return
        }
        if (dropped > 0) SampleGuardExtractorsFactory.trimmed.incrementAndGet()
        if (silenced) { seen = offset.toLong(); kept = offset.toLong(); return }
        // An over-cap sample is garbage whatever the track: it is never committed (decoders skip a missing frame;
        // a cut one is corrupt anyway and could exceed the codec's buffer). The bytes already queued are released
        // with the next committed sample. A broken metadata / text / image track stops for the rest of the file.
        silenced = !audioVideo
        seen = offset.toLong().coerceAtMost(kept); kept = seen
    }

    companion object { private const val SCRATCH = 64 * 1024 }
}
