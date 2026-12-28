/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.subtitles.auto

import android.content.Context
import android.util.Log
import androidx.media3.common.util.UnstableApi
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.WorldLanguages
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.online.OnlineSubtitle
import dev.asfakul.yumeiro.profiles.Profiles
import dev.asfakul.yumeiro.sources.manga.MangaTlOnline
import dev.asfakul.yumeiro.subtitles.translate.SubCues
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * #109 item 5: subtitles made from a video's own speech, for videos that have none. The person picks how
 * ([Engine.DEVICE] Vosk on the phone, offline; [Engine.AI] the Whisper of their Yumeiro AI provider), the spoken
 * language and, if wanted, a language to translate into (Google Translate). The audio is read faster than playback
 * ([AutoAudio]); the finished track is added to the player and kept, so the next time the same video plays its
 * generated subtitles are there at once ([saved]). One job at a time; it keeps going if the dialog is closed.
 */
@UnstableApi
object AutoSubs {
    private const val TAG = "AutoSubs"
    private const val ROOT = "auto-subs"
    /** Videos whose generated subtitles are kept (the oldest go first). */
    const val MAX_KEPT = 200

    enum class Engine { DEVICE, AI }

    sealed interface Status {
        data object Idle : Status
        data class Model(val percent: Int) : Status
        data class Listening(val percent: Int) : Status
        data object Translating : Status
        data class Ready(val label: String, val cues: Int) : Status
        data class Failed(val message: String) : Status
    }

    private val _status = MutableStateFlow<Status>(Status.Idle)
    val status: StateFlow<Status> = _status.asStateFlow()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var job: Job? = null
    @Volatile var jobKey: String? = null
        private set

    /** Can [Engine.AI] be used now (a provider with speech-to-text is set up)? */
    fun aiReady(c: Context): Boolean = dev.asfakul.yumeiro.intel.ai.AiSettings.get(c).let { cfg ->
        cfg.ready && cfg.preset?.let { WhisperRecogniser.modelFor(it) } != null
    }

    private fun dir(c: Context, key: String) = File(File(File(c.applicationContext.filesDir, ROOT), Profiles.currentId(c)), key)

    /** The subtitles made for [key] before (newest first), as tracks the player can add. */
    fun saved(c: Context, key: String): List<OnlineSubtitle> =
        dir(c, key).listFiles { f -> f.extension == "vtt" }.orEmpty().sortedByDescending { it.lastModified() }.map { track(it) }

    private fun track(f: File): OnlineSubtitle {
        val parts = f.nameWithoutExtension.split('~')
        val name = WorldLanguages.name(parts.last())
        val label = if (parts.size > 1) tr(R.string.auto_subs_translated_label, "%1\$s (auto, translated)", name) else tr(R.string.auto_subs_label, "%1\$s (auto)", name)
        return OnlineSubtitle(label, android.net.Uri.fromFile(f).toString(), emptyMap(), auto = true)
    }

    fun cancel() { job?.cancel(); job = null; jobKey = null; _status.value = Status.Idle }

    /**
     * One "make subtitles" job: the video at [uri] (the player's own address, so its headers apply), kept under
     * [key]. [lang] is the spoken language (null = let the AI find it); [translateTo] adds a translated copy;
     * [dub] (22-Dec #1) turns "Speak subtitles" on once the last track is in, so the video is heard in that language.
     */
    data class Request(val key: String, val uri: String, val engine: Engine, val lang: String?, val translateTo: String?, val dub: Boolean = false)

    /** Starts [req]; [deliver] gets each finished track on the main thread. */
    fun start(c: Context, req: Request, deliver: (OnlineSubtitle) -> Unit) {
        val app = c.applicationContext
        job?.cancel()
        jobKey = req.key
        _status.value = Status.Listening(0)
        job = scope.launch {
            val result = runCatching { make(app, req, deliver) }
            val e = result.exceptionOrNull() ?: return@launch
            if (e is CancellationException) throw e
            Log.w(TAG, "failed: ${e.javaClass.simpleName}")
            _status.value = Status.Failed(friendly(e))
        }
    }

    private suspend fun make(app: Context, req: Request, deliver: (OnlineSubtitle) -> Unit) {
        val lang = req.lang
        val translateTo = req.translateTo
        val cues = recognise(app, req.uri, req.engine, lang)
        check(cues.isNotEmpty()) { tr(R.string.auto_subs_no_speech, "No speech was found in this video.") }
        val spoken = lang ?: "und"
        val out = dir(app, req.key).apply { mkdirs() }
        val original = File(out, "$spoken.vtt").apply { writeText(SubCues.toVtt(cues)) }
        var last = track(original)
        if (!translateTo.isNullOrBlank() && translateTo != lang) {
            _status.value = Status.Translating
            val texts = MangaTlOnline.googleTexts(cues.map { it.text.replace('\n', ' ') }, lang ?: "auto", translateTo)
            val translated = cues.mapIndexed { i, q -> q.copy(text = SubCues.wrap(texts.getOrNull(i)?.trim().orEmpty().ifEmpty { q.text })) }
            last = track(File(out, "$spoken~$translateTo.vtt").apply { writeText(SubCues.toVtt(translated)) })
            withContext(Dispatchers.Main) { deliver(track(original)) }
        }
        prune(app)
        withContext(Dispatchers.Main) {
            deliver(last)
            // 22-Dec #1 AI dub: the finished (translated) track is the one turned on; the voice reads it from here.
            if (req.dub) dev.asfakul.yumeiro.subtitles.dub.SubtitleDub.setEnabled(app, true)
        }
        Log.i(TAG, "made ${cues.size} cues (${req.engine}, $spoken → ${translateTo ?: "-"})")
        _status.value = Status.Ready(last.language, cues.size)
    }

    private suspend fun recognise(app: Context, uri: String, engine: Engine, lang: String?): List<SubCues.Cue> {
        val rec: Recogniser = when (engine) {
            Engine.DEVICE -> {
                val code = lang ?: error(tr(R.string.auto_subs_pick_language, "Pick the language spoken in the video."))
                val model = AutoModels.available(app).firstOrNull { it.lang == code }
                    ?: error(tr(R.string.auto_subs_no_model, "There is no on-device speech model for this language yet. Try Yumeiro AI."))
                _status.value = Status.Model(0)
                val dir = AutoModels.download(app, model) { _status.value = Status.Model(it) }
                VoskRecogniser(dir, code)
            }
            Engine.AI -> WhisperRecogniser(app, lang, File(app.cacheDir, "auto-subs-parts-${System.nanoTime()}"))
        }
        return rec.use { r ->
            _status.value = Status.Listening(0)
            AutoAudio.read(app, uri, r) { p -> _status.value = Status.Listening(p) }
            r.finish()
        }
    }

    private fun friendly(e: Throwable): String = when (e) {
        is dev.asfakul.yumeiro.intel.ai.AiError, is IllegalStateException -> e.message.orEmpty()
        is java.io.IOException -> tr(R.string.auto_subs_offline, "The video or the speech service couldn't be reached. Check your connection.")
        is androidx.media3.transformer.ExportException -> tr(R.string.auto_subs_cant_read, "The sound of this video can't be read.")
        else -> e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
    }.ifBlank { e.javaClass.simpleName }

    /** Keeps the [MAX_KEPT] most recent videos' subtitles. */
    private fun prune(c: Context) {
        val all = File(c.applicationContext.filesDir, ROOT).listFiles().orEmpty().flatMap { it.listFiles().orEmpty().toList() }.filter { it.isDirectory }
        if (all.size <= MAX_KEPT) return
        all.sortedByDescending { it.lastModified() }.drop(MAX_KEPT).forEach { it.deleteRecursively() }
    }
}
