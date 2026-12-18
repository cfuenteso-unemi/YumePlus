/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.subtitles.dub

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/** r54 item 8 (D54-dub): spoken audio, 16-bit mono. */
class Pcm(val samples: ShortArray, val rate: Int) {
    val ms: Long get() = samples.size * 1000L / rate.coerceAtLeast(1)
}

/** What a voice can do for a language. */
enum class VoiceCheck { OK, NO_ENGINE, NO_LANGUAGE }

/** Turns a line into speech. Slice 1 has one: the device's own text-to-speech engine ([SystemDubVoice]). */
interface DubVoice {
    /** Starts the engine and picks [lang] (null = the engine's default). */
    suspend fun prepare(lang: String?): VoiceCheck

    /** [text] said at [rate] (1 = normal), or null when the engine couldn't. */
    suspend fun speak(text: String, rate: Float): Pcm?

    fun close()
}

/** Reads a WAV file's 16-bit PCM (any channel count, mixed down to mono). Pure → unit tested. */
object Wav {
    fun parse(bytes: ByteArray): Pcm? = runCatching { read(ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)) }.getOrNull()

    private const val RIFF = 0x46464952
    private const val WAVE = 0x45564157
    private const val FMT = 0x20746d66
    private const val DATA = 0x61746164

    /** channels, rate, bits from the "fmt " chunk. */
    private class Fmt(val channels: Int, val rate: Int, val bits: Int) {
        val ok: Boolean get() = bits == 16 && channels > 0 && rate > 0
    }

    private fun read(b: ByteBuffer): Pcm? {
        val riff = b.remaining() >= 12 && b.int == RIFF && b.int.let { true } && b.int == WAVE
        var fmt: Fmt? = null
        var out: Pcm? = null
        while (riff && b.remaining() >= 8 && out == null) {
            val id = b.int
            val size = chunkSize(b, id)
            val next = b.position() + size + (size and 1)
            val f = fmt
            if (id == FMT && size >= 16) fmt = readFmt(b)
            else if (id == DATA && f != null && f.ok) out = Pcm(mono(b, size / 2 / f.channels, f.channels), f.rate)
            b.position(next.coerceAtMost(b.limit()))
        }
        return out
    }

    /** A header written before the length was known says 0: the data then runs to the end of the file. */
    private fun chunkSize(b: ByteBuffer, id: Int): Int {
        val raw = b.int.toLong().and(0xffffffffL)
        return (if (raw == 0L && id == DATA) b.remaining().toLong() else raw).coerceAtMost(b.remaining().toLong()).toInt()
    }

    private fun readFmt(b: ByteBuffer): Fmt {
        b.short
        val channels = b.short.toInt()
        val rate = b.int
        b.int; b.short
        return Fmt(channels, rate, b.short.toInt())
    }

    private fun mono(b: ByteBuffer, frames: Int, channels: Int): ShortArray = ShortArray(frames) {
        var sum = 0
        repeat(channels) { sum += b.short }
        (sum / channels).toShort()
    }
}

/**
 * The device's own text-to-speech engine (offline with the engine's voices, nothing to download in the app). Lines
 * are written to a temporary WAV with synthesizeToFile, never played by the engine itself: the player mixes them.
 */
class SystemDubVoice(context: Context) : DubVoice {
    private val app = context.applicationContext
    private var tts: TextToSpeech? = null
    private val waiting = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()
    private val seq = AtomicInteger()
    private val dir: File get() = File(app.cacheDir, "sub-dub").apply { mkdirs() }

    private val listener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) = Unit
        override fun onDone(utteranceId: String?) { utteranceId?.let { waiting.remove(it)?.complete(true) } }
        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) { utteranceId?.let { waiting.remove(it)?.complete(false) } }
        override fun onError(utteranceId: String?, errorCode: Int) { utteranceId?.let { waiting.remove(it)?.complete(false) } }
    }

    override suspend fun prepare(lang: String?): VoiceCheck {
        val started = CompletableDeferred<Boolean>()
        // Made on the main thread like every other engine in the app; its answer comes back there too.
        val engine = withContext(Dispatchers.Main) { TextToSpeech(app) { status -> started.complete(status == TextToSpeech.SUCCESS) } }
        tts = engine
        val ok = withTimeoutOrNull(INIT_MS) { started.await() } == true && !engine.engines.isNullOrEmpty()
        val loc = lang?.let { Locale.forLanguageTag(it) }
        val r = when {
            !ok -> TextToSpeech.ERROR
            loc == null -> TextToSpeech.LANG_AVAILABLE
            else -> runCatching { engine.setLanguage(loc) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
        }
        if (r >= 0) {
            engine.setOnUtteranceProgressListener(listener)
            pickBest(engine, loc)
            // r55: the engine's first synthesis loads the voice (7.8 s on the 2 GB phone, run 50057617951), which made
            // the first line late; warm it up here, while the sheet still says "Getting the voice ready".
            speak(WARM_UP, 1f)
        }
        return when {
            !ok -> VoiceCheck.NO_ENGINE
            r < 0 -> VoiceCheck.NO_LANGUAGE
            else -> VoiceCheck.OK
        }
    }

    /** The best installed offline voice of the language (the engine's default is often a compact one). */
    private fun pickBest(t: TextToSpeech, loc: Locale?) = runCatching {
        val cur = t.voice
        val lng = (loc ?: cur?.locale ?: return@runCatching).language
        val best = t.voices.orEmpty().filter { it.locale.language == lng && "notInstalled" !in it.features.orEmpty() && !it.isNetworkConnectionRequired }
            .maxWithOrNull(compareBy<android.speech.tts.Voice>({ it.quality }, { if (it.locale.country == cur?.locale?.country) 1 else 0 }))
        if (best != null && best.name != cur?.name && best.quality >= (cur?.quality ?: 0)) t.setVoice(best)
    }

    override suspend fun speak(text: String, rate: Float): Pcm? {
        val t = tts ?: return null
        val id = "dub${seq.incrementAndGet()}"
        val file = File(dir, "$id.wav")
        val done = CompletableDeferred<Boolean>()
        waiting[id] = done
        t.setSpeechRate(rate.coerceIn(0.5f, 2f))
        val queued = t.synthesizeToFile(text, Bundle(), file, id) == TextToSpeech.SUCCESS
        val ok = queued && withTimeoutOrNull(LINE_MS) { done.await() } == true
        waiting.remove(id)
        val pcm = if (ok) runCatching { Wav.parse(file.readBytes()) }.getOrNull() else null
        file.delete()
        return pcm?.takeIf { it.samples.isNotEmpty() }
    }

    override fun close() {
        waiting.values.forEach { it.complete(false) }
        waiting.clear()
        runCatching { tts?.stop(); tts?.shutdown() }
        tts = null
        dir.listFiles()?.forEach { it.delete() }
    }

    private companion object {
        const val INIT_MS = 15_000L
        const val LINE_MS = 20_000L
        const val WARM_UP = "OK."
    }
}
