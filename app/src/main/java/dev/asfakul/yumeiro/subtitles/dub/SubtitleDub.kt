/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.subtitles.dub

import android.content.Context
import android.os.SystemClock
import android.util.Log
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.player.DubMixer
import dev.asfakul.yumeiro.profiles.Profiles
import dev.asfakul.yumeiro.sources.novel.NovelSpeech
import dev.asfakul.yumeiro.subtitles.SubtitleCharset
import dev.asfakul.yumeiro.subtitles.translate.SubCues
import dev.asfakul.yumeiro.subtitles.translate.SubtitleTranslate
import dev.asfakul.yumeiro.ui.components.AppMessages
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/**
 * r54 item 8 (D54-dub), slice 1: "Speak subtitles". The subtitle file that is on in the player (a translated one from
 * [SubtitleTranslate], or any loaded file) is read line by line by the device's own text-to-speech engine, a little
 * ahead of the position, and each line is mixed into the video's sound at its time with the original turned down
 * ([DubMixer] in the audio sink). Offline, no key, no download. The choice is the profile's (with the translation's).
 */
object SubtitleDub {
    private const val TAG = "SubtitleDub"
    /** The subtitle translation's per-profile preferences (already a profile file); the dub's switch lives there. */
    private const val PREFS = "sub_tl"
    /** No decoded sound for this long while playing = the sound goes out undecoded (passthrough). */
    const val PASSTHROUGH_MS = 4_000L
    /** A line made after its start begins this far after the current sound (never half a line from the past). */
    private const val LATE_US = 150_000L

    sealed interface Status {
        data object Off : Status
        data object Preparing : Status
        data class Speaking(val language: String) : Status
        data class Unavailable(val message: String) : Status
    }

    /** The subtitle the dub reads: its address and language tag. */
    data class Source(val uri: String, val language: String?)

    private val _on = MutableStateFlow(false)
    val on: StateFlow<Boolean> = _on.asStateFlow()
    private val _status = MutableStateFlow<Status>(Status.Off)
    val status: StateFlow<Status> = _status.asStateFlow()

    /** Set by the player: playing now (not paused, not buffering). */
    @Volatile var playing: Boolean = false
    @Volatile private var offsetMs = 0L
    @Volatile private var job: Job? = null
    @Volatile private var current: Source? = null
    @Volatile private var following = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** The voice; device tests may give another one. */
    @Volatile internal var voiceFactory: (Context) -> DubVoice = { SystemDubVoice(it) }

    /** Reads the profile's choice (the player calls it when it opens). */
    suspend fun load(c: Context) {
        _on.value = withContext(Dispatchers.IO) { c.getSharedPreferences(Profiles.prefsName(c, PREFS), Context.MODE_PRIVATE).getBoolean("dub", false) }
    }

    fun setEnabled(c: Context, on: Boolean) {
        _on.value = on
        c.getSharedPreferences(Profiles.prefsName(c, PREFS), Context.MODE_PRIVATE).edit().putBoolean("dub", on).apply()
        if (!on) stop()
    }

    /** The subtitle delay in the player (positive = later). A change makes the lines again at their new times. */
    fun setOffset(ms: Long) {
        if (ms == offsetMs) return
        offsetMs = ms
        DubMixer.clear()
    }

    /**
     * The player says which subtitle is on ([source], null = none or one inside the video file). Called again and
     * again; only a change does something.
     */
    fun follow(c: Context, source: Source?) {
        val changed = !following || source != current
        if (!_on.value) { if (following) stop() } else if (changed) start(c.applicationContext, source)
    }

    private fun start(app: Context, source: Source?) {
        stop()
        following = true
        current = source
        if (source == null) {
            // Said in the switch's own line only: a video without a subtitle file is no error.
            fail(app, tr(R.string.dub_needs_subtitle_file, "Speak subtitles reads a subtitle file. Turn on a loaded or translated subtitle"), announce = false)
        } else {
            DubMixer.mediaUs = androidx.media3.common.C.TIME_UNSET
            DubMixer.on = true
            job = scope.launch { run(app, source) }
        }
    }

    /** The player closed or the dub was turned off. */
    fun stop() {
        job?.cancel(); job = null
        current = null; following = false
        DubMixer.on = false
        DubMixer.clear()
        _status.value = Status.Off
    }

    internal fun fail(app: Context, message: String, announce: Boolean = true) {
        Log.i(TAG, "unavailable: $message")
        DubMixer.on = false
        DubMixer.clear()
        _status.value = Status.Unavailable(message)
        if (announce) AppMessages.show(app, message)
    }

    private suspend fun run(app: Context, src: Source) {
        _status.value = Status.Preparing
        val lines = withContext(Dispatchers.IO) {
            runCatching { DubPlan.lines(SubCues.parse(SubtitleCharset.decode(SubtitleTranslate.readBytes(app, src.uri, emptyMap()), src.language))) }.getOrDefault(emptyList())
        }
        if (lines.isEmpty()) { fail(app, tr(R.string.dub_cant_read, "Couldn't read this subtitle to speak it")); return }
        val lang = NovelSpeech.voiceLang(lines.take(20).joinToString(" ") { it.text }, src.language)
        val name = lang?.let { SubtitleTranslate.nameOf(it) } ?: tr(R.string.dub_default_voice, "the default voice")
        val voice = voiceFactory(app)
        try {
            when (voice.prepare(lang)) {
                VoiceCheck.NO_ENGINE -> fail(app, tr(R.string.dub_no_engine, "This device has no text-to-speech engine. Add one in the system settings to hear subtitles"))
                VoiceCheck.NO_LANGUAGE -> fail(app, tr(R.string.dub_no_voice, "No %1\$s voice on this device. Add it in the system text-to-speech settings", name))
                VoiceCheck.OK -> { _status.value = Status.Speaking(name); speakAlong(app, voice, lines) }
            }
        } finally {
            voice.close()
        }
    }

    /** Makes the next lines as the position moves (one per turn, so a seek is followed at once). */
    private suspend fun speakAlong(app: Context, voice: DubVoice, lines: List<DubPlan.Line>) {
        val started = SystemClock.uptimeMillis()
        val skipped = HashSet<Int>()
        var restarts = DubMixer.restarts
        while (coroutineContext.isActive) {
            val silentFor = SystemClock.uptimeMillis() - maxOf(started, DubMixer.lastBlockAt)
            if (playing && silentFor > PASSTHROUGH_MS) {
                fail(app, tr(R.string.dub_passthrough, "Speak subtitles isn't available while the sound goes to the receiver undecoded (passthrough)"))
                return
            }
            val pos = DubMixer.mediaUs
            // A seek: lines that couldn't be placed before may fit now.
            if (DubMixer.restarts != restarts) { restarts = DubMixer.restarts; skipped.clear() }
            val next = if (pos == androidx.media3.common.C.TIME_UNSET) null else {
                DubMixer.keepAround(pos, DubPlan.AHEAD_MS * 1000)
                DubPlan.due(lines, pos / 1000, offsetMs, DubMixer.ids() + skipped).firstOrNull()
            }
            if (next == null) delay(250) else if (!make(voice, next)) skipped += next.index
        }
    }

    /** Says one line (faster when it is longer than its slot) and gives it to the mixer; false when it can't be heard. */
    private suspend fun make(voice: DubVoice, line: DubPlan.Line): Boolean {
        val began = SystemClock.uptimeMillis()
        var pcm = voice.speak(line.text, 1f)
        if (pcm != null && DubPlan.tooLong(pcm.ms, line.slotMs)) pcm = voice.speak(line.text, DubPlan.rateFor(pcm.ms, line.slotMs)) ?: pcm
        val (start, end) = DubPlan.timesUs(line, offsetMs)
        val now = DubMixer.mediaUs
        val at = if (now != androidx.media3.common.C.TIME_UNSET && now + LATE_US > start) now + LATE_US else start
        DubMixer.note("line ${line.index} cue ${start / 1000} at ${at / 1000} pcm ${pcm?.ms} took ${SystemClock.uptimeMillis() - began}")
        if (pcm != null && at < end) DubMixer.put(DubMixer.Clip(line.index, at, end, pcm.samples, pcm.rate, late = at != start))
        return pcm != null && at < end
    }
}
