/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.asfakul.yumeiro.subtitles.auto

import android.content.Context
import dev.asfakul.yumeiro.intel.ai.AiError
import dev.asfakul.yumeiro.intel.ai.AiHttp
import dev.asfakul.yumeiro.intel.ai.AiPreset
import dev.asfakul.yumeiro.intel.ai.AiSettings
import dev.asfakul.yumeiro.subtitles.translate.SubCues
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.Executors
import java.util.concurrent.Future

/** #109 item 5: a speech recogniser fed 16 kHz mono PCM in order; [finish] gives the cues once the audio has ended. */
internal interface Recogniser : AutoAudio.Sink, AutoCloseable {
    fun finish(): List<SubCues.Cue>
}

/** "On this phone": Vosk, offline once the language's model is downloaded. Word times run from the first sample. */
internal class VoskRecogniser(modelDir: File, private val lang: String) : Recogniser {
    private val model = org.vosk.Model(modelDir.absolutePath)
    private val rec = org.vosk.Recognizer(model, AutoAudio.RATE.toFloat()).apply { setWords(true) }
    private val words = ArrayList<AutoCues.Word>()

    override fun accept(bytes: ByteArray, length: Int) {
        if (rec.acceptWaveForm(bytes, length)) words += AutoCues.voskWords(rec.result)
    }

    override fun finish(): List<SubCues.Cue> {
        words += AutoCues.voskWords(rec.finalResult)
        return AutoCues.fromWords(words, AutoCues.joinerFor(lang))
    }

    override fun close() { rec.close(); model.close() }
}

/**
 * "Yumeiro AI": the Whisper speech-to-text of the AI provider set up in Settings › Yumeiro AI (Groq's free tier,
 * OpenAI, Mistral, or an OpenAI-compatible server of one's own). The audio goes up in parts of about ten minutes
 * (cut at a quiet moment so no word is split; every provider takes 25 MB), sent while the rest is still being read.
 */
internal class WhisperRecogniser(context: Context, private val lang: String?, private val dir: File) : Recogniser {
    private val app = context.applicationContext
    private val cfg = AiSettings.get(app)
    private val preset = cfg.preset ?: throw AiError.NotSetUp()
    private val model = modelFor(preset) ?: throw AiError.Failed(NOT_SUPPORTED)
    private val base = if (preset == AiPreset.CUSTOM) cfg.extra else preset.base
    private val uploads = Executors.newSingleThreadExecutor()
    private val parts = ArrayList<Future<List<SubCues.Cue>>>()
    private var file: RandomAccessFile? = null
    private var partFile: File? = null
    private var partBytes = 0L
    private var partStart = 0L
    private var total = 0L

    override fun accept(bytes: ByteArray, length: Int) {
        val f = file ?: newPart()
        f.write(bytes, 0, length)
        partBytes += length
        total += length
        val quiet = partBytes >= SOFT_BYTES && rms(bytes, length) < QUIET_RMS
        if (quiet || partBytes >= HARD_BYTES) sendPart()
    }

    private fun newPart(): RandomAccessFile {
        val p = File(dir.apply { mkdirs() }, "part-${parts.size}.wav")
        partFile = p
        partStart = total
        partBytes = 0
        return RandomAccessFile(p, "rw").also { it.setLength(0); it.write(AutoCues.wavHeader(0)); file = it }
    }

    private fun sendPart() {
        val f = file ?: return
        val p = partFile ?: return
        f.seek(0); f.write(AutoCues.wavHeader(partBytes.toInt())); f.close()
        file = null
        val offset = AutoCues.msOf(partStart)
        parts += uploads.submit<List<SubCues.Cue>> { try { transcribe(p, offset) } finally { p.delete() } }
    }

    private fun transcribe(wav: File, offsetMs: Long): List<SubCues.Cue> {
        val url = AiHttp.url(base, "/audio/transcriptions")
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("file", "audio.wav", wav.asRequestBody("audio/wav".toMediaType()))
            .addFormDataPart("model", model)
            .addFormDataPart("response_format", "verbose_json")
            .addFormDataPart("timestamp_granularities[]", "segment")
            .apply { if (!lang.isNullOrBlank()) addFormDataPart("language", lang) }
            .build()
        val key = AiSettings.key(app)
        val req = Request.Builder().url(url).post(body).apply { if (key.isNotBlank()) header(HEADER, "Bearer $key") }.build()
        val res = try { AiHttp.scoped(url, HEADER).newCall(req).execute() } catch (e: java.io.IOException) { throw AiError.Offline().apply { initCause(e) } }
        return res.use { r ->
            val text = r.body.string()
            if (!r.isSuccessful) throw AiHttp.mapError(r.code, text, model)
            AutoCues.whisperSegments(text, offsetMs)
        }
    }

    override fun finish(): List<SubCues.Cue> {
        if (partBytes > 0) sendPart() else { file?.close(); partFile?.delete(); file = null }
        val out = ArrayList<SubCues.Cue>()
        for (f in parts) {
            try { out += f.get() } catch (e: java.util.concurrent.ExecutionException) { throw e.cause ?: e }
        }
        return out.sortedBy { it.startMs }
    }

    override fun close() {
        uploads.shutdownNow()
        runCatching { file?.close() }
        dir.deleteRecursively()
    }

    companion object {
        private const val HEADER = "Authorization"
        /** About ten minutes of 16 kHz 16-bit mono (19 MB), at most eleven; under every provider's 25 MB. */
        internal const val SOFT_BYTES = 10L * 60 * AutoAudio.RATE * 2
        internal const val HARD_BYTES = 11L * 60 * AutoAudio.RATE * 2
        private const val QUIET_RMS = 300.0
        const val NOT_SUPPORTED = "This AI provider has no speech-to-text. Use Groq (free), OpenAI, Mistral or your own server in Settings › Yumeiro AI."

        /** The provider's Whisper-style model, or null when it has no `/audio/transcriptions`. */
        fun modelFor(p: AiPreset): String? = when (p) {
            AiPreset.GROQ -> "whisper-large-v3-turbo"
            AiPreset.OPENAI -> "whisper-1"
            AiPreset.MISTRAL -> "voxtral-mini-latest"
            AiPreset.CUSTOM -> "whisper-1"
            else -> null
        }

        /** Loudness of a 16-bit little-endian block. */
        internal fun rms(b: ByteArray, n: Int): Double {
            var sum = 0.0
            var count = 0
            var i = 0
            while (i + 1 < n) {
                val s = ((b[i + 1].toInt() shl 8) or (b[i].toInt() and 0xff)).toShort().toDouble()
                sum += s * s; count++; i += 2
            }
            return if (count == 0) 0.0 else kotlin.math.sqrt(sum / count)
        }
    }
}
