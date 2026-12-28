/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.subtitles.auto

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultAssetLoaderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import dev.asfakul.yumeiro.stream.StreamMediaFactory
import dev.asfakul.yumeiro.stream.StreamRepository
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.nio.ByteBuffer
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * #109 item 5: the sound of any video the player can open (a file, a progressive link, HLS, DASH, with the stream's
 * own headers and cookies) as 16 kHz mono 16-bit PCM, the input speech recognisers take. Media3 Transformer reads
 * and decodes it faster than playback, mixes it to mono and resamples it; [Capture] hands each block to [sink].
 * The re-encoded audio file Transformer writes is only a by-product and is deleted.
 */
@UnstableApi
object AutoAudio {
    const val RATE = 16_000

    /** Receives PCM blocks in order on Transformer's thread; [bytes] is reused after the call returns. */
    fun interface Sink { fun accept(bytes: ByteArray, length: Int) }

    /** The item to read for [uri]: a stream's separate audio file when it has one, else the player's own item. */
    internal fun itemFor(uri: String): MediaItem {
        val audio = StreamRepository.requestFor(uri)?.audioTracks.orEmpty().firstOrNull()
        if (audio != null) {
            val b = MediaItem.Builder().setUri(Uri.parse(audio.url))
            dev.asfakul.yumeiro.stream.detectFormat(audio.url).mimeType?.let { b.setMimeType(it) }
            return b.build()
        }
        return StreamMediaFactory.buildMediaItem(uri)
    }

    /** Reads all of [uri]'s audio into [sink]; [progress] gets 0..100. Suspends until done; cancelling stops it. */
    suspend fun read(context: Context, uri: String, sink: Sink, progress: (Int) -> Unit) {
        val app = context.applicationContext
        val out = File(app.cacheDir, "auto-subs-${System.nanoTime()}.m4a")
        val thread = HandlerThread("AutoAudio").apply { start() }
        val handler = Handler(thread.looper)
        try {
            suspendCancellableCoroutine { cont ->
                handler.post {
                    // Any setup failure (unsupported item, decoder, factory) ends this read with an error the dialog
                    // shows. Thrown on this looper it would be uncaught and close the whole app (run 51298483948).
                    @Suppress("TooGenericExceptionCaught")
                    try {
                        start(app, Job(uri, out, sink, progress), cont)
                    } catch (e: Exception) {
                        running = null
                        if (cont.isActive) cont.resumeWithException(e)
                    }
                }
                cont.invokeOnCancellation { handler.post { running?.cancel(); running = null } }
            }
        } finally {
            thread.quitSafely()
            out.delete()
        }
    }

    @Volatile private var running: Transformer? = null

    /** One read: [uri]'s audio goes to [sink]; [out] is the throwaway file the export writes. */
    private class Job(val uri: String, val out: File, val sink: Sink, val progress: (Int) -> Unit)

    /** Runs on the reader's own looper thread (Transformer calls back on the thread that started it). */
    private fun start(app: Context, job: Job, cont: CancellableContinuation<Unit>) {
        val uri = job.uri
        val out = job.out
        val sink = job.sink
        val progress = job.progress
        val looper = checkNotNull(android.os.Looper.myLooper())
        val handler = Handler(looper)
        val mixer = ChannelMixingAudioProcessor().apply {
            for (n in 1..MAX_CHANNELS) putChannelMixingMatrix(toMono(n))
        }
        val sonic = SonicAudioProcessor().apply { setOutputSampleRateHz(RATE) }
        val edited = EditedMediaItem.Builder(itemFor(uri)).setRemoveVideo(true)
            .setEffects(Effects(listOf<AudioProcessor>(mixer, sonic, Capture(sink)), emptyList())).build()
        val chain = StreamMediaFactory.mediaChain(app) { uri }
        val loader = DefaultAssetLoaderFactory(
            app, androidx.media3.transformer.DefaultDecoderFactory.Builder(app).build(), androidx.media3.common.util.Clock.DEFAULT,
            DefaultMediaSourceFactory(chain.factory), androidx.media3.datasource.DataSourceBitmapLoader.Builder(app).build(),
        )
        val t = Transformer.Builder(app).setLooper(looper).setAssetLoaderFactory(loader)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    running = null
                    progress(100)
                    if (cont.isActive) cont.resume(Unit)
                }
                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                    running = null
                    if (cont.isActive) cont.resumeWithException(exportException)
                }
            }).build()
        running = t
        t.start(edited, out.absolutePath)
        val holder = ProgressHolder()
        handler.post(object : Runnable {
            override fun run() {
                if (running !== t) return
                if (t.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) progress(holder.progress.coerceIn(0, 99))
                handler.postDelayed(this, PROGRESS_EVERY_MS)
            }
        })
    }

    internal const val MAX_CHANNELS = 8

    /**
     * The n-to-mono mix. Media3's own constant-gain matrices exist only for 1 and 2 inputs (3 and up throw
     * UnsupportedOperationException), so they are built here. Weights add up to 1 (no clipping). In the 5.1 / 7.1
     * layouts (L R C LFE …) speech lives in the centre: it counts double and the LFE (index 3) is left out; other
     * layouts get an even mix.
     */
    internal fun toMono(n: Int): ChannelMixingMatrix {
        require(n in 1..MAX_CHANNELS)
        if (n <= 2) return ChannelMixingMatrix.createForConstantGain(n, 1)
        val w = FloatArray(n) { 1f }
        if (n == 6 || n == 8) {
            w[2] = 2f
            w[3] = 0f
        }
        val sum = w.sum()
        return ChannelMixingMatrix(n, 1, FloatArray(n) { w[it] / sum })
    }
    private const val PROGRESS_EVERY_MS = 500L

    /** The last step: 16 kHz mono 16-bit blocks copied out to the sink and passed on unchanged. */
    internal class Capture(private val sink: Sink) : BaseAudioProcessor() {
        private var scratch = ByteArray(0)

        override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
            if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT || inputAudioFormat.channelCount != 1) {
                throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
            }
            return inputAudioFormat
        }

        override fun queueInput(inputBuffer: ByteBuffer) {
            val n = inputBuffer.remaining()
            if (n == 0) return
            if (scratch.size < n) scratch = ByteArray(n)
            inputBuffer.duplicate().get(scratch, 0, n)
            sink.accept(scratch, n)
            replaceOutputBuffer(n).put(inputBuffer).flip()
        }
    }
}
