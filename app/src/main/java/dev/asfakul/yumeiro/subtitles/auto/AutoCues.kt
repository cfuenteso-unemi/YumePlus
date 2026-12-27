/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.asfakul.yumeiro.subtitles.auto

import dev.asfakul.yumeiro.subtitles.translate.SubCues
import org.json.JSONObject

/**
 * #109 item 5: recognised speech into subtitle cues (pure, unit-tested). Words (Vosk) are grouped into cues the way
 * subtitlers do: a new cue after a pause, at sentence ends, and before a cue gets too long to read; segments (Whisper)
 * are cues already and are only split when long. Times are milliseconds from the start of the video.
 */
object AutoCues {
    data class Word(val text: String, val startMs: Long, val endMs: Long)

    /** A pause this long starts a new cue. */
    const val GAP_MS = 700L
    /** Longest cue on screen, and the most text in one (two lines of [SubCues.wrap]'s 42). */
    const val MAX_MS = 6_000L
    const val MAX_CHARS = 84
    /** A cue stays at least this long so it can be read. */
    const val MIN_MS = 900L

    private val SENTENCE_END = Regex("""[.!?…。！？]$""")

    /** Vosk's result JSON (`{"result":[{"word","start","end"}],"text"}`) as words, shifted by [offsetMs]. */
    fun voskWords(json: String, offsetMs: Long = 0): List<Word> {
        val arr = runCatching { JSONObject(json).optJSONArray("result") }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val w = o.optString("word").trim().takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            Word(w, offsetMs + (o.optDouble("start") * 1000).toLong(), offsetMs + (o.optDouble("end") * 1000).toLong())
        }
    }

    /** Words into cues; [joiner] is " " for spaced languages and "" for Japanese and Chinese. */
    fun fromWords(words: List<Word>, joiner: String = " "): List<SubCues.Cue> {
        val out = ArrayList<SubCues.Cue>()
        var group = ArrayList<Word>()
        fun flush() {
            if (group.isEmpty()) return
            out += cue(group.first().startMs, group.last().endMs, group.joinToString(joiner) { it.text })
            group = ArrayList()
        }
        for (w in words) {
            val last = group.lastOrNull()
            if (last != null) {
                val text = group.joinToString(joiner) { it.text }
                val gap = w.startMs - last.endMs
                val long = w.endMs - group.first().startMs > MAX_MS || text.length + joiner.length + w.text.length > MAX_CHARS
                if (gap >= GAP_MS || long || SENTENCE_END.containsMatchIn(last.text)) flush()
            }
            group += w
        }
        flush()
        return spaced(out)
    }

    /** Whisper's `verbose_json` segments as cues, shifted by [offsetMs]; long ones split at word boundaries. */
    fun whisperSegments(json: String, offsetMs: Long = 0): List<SubCues.Cue> {
        val arr = runCatching { JSONObject(json).optJSONArray("segments") }.getOrNull() ?: return emptyList()
        val out = ArrayList<SubCues.Cue>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i)
            val text = o?.optString("text")?.trim().orEmpty()
            if (o == null || text.isEmpty()) continue
            val start = offsetMs + (o.optDouble("start") * 1000).toLong()
            val end = offsetMs + (o.optDouble("end") * 1000).toLong()
            out += splitLong(start, maxOf(end, start + MIN_MS), text)
        }
        return spaced(out)
    }

    /** A long segment as several cues, its time shared by length. */
    internal fun splitLong(start: Long, end: Long, text: String): List<SubCues.Cue> {
        if (text.length <= MAX_CHARS) return listOf(cue(start, end, text))
        val parts = ArrayList<String>()
        var line = StringBuilder()
        for (w in text.split(' ').filter { it.isNotEmpty() }) {
            if (line.isNotEmpty() && line.length + 1 + w.length > MAX_CHARS) { parts += line.toString(); line = StringBuilder() }
            if (line.isNotEmpty()) line.append(' ')
            line.append(w)
        }
        if (line.isNotEmpty()) parts += line.toString()
        val total = parts.sumOf { it.length }.coerceAtLeast(1)
        var at = start
        return parts.mapIndexed { i, p ->
            val to = if (i == parts.lastIndex) end else at + (end - start) * p.length / total
            cue(at, to, p).also { at = to }
        }
    }

    private fun cue(start: Long, end: Long, text: String) = SubCues.Cue(start, maxOf(end, start + MIN_MS), SubCues.wrap(text.trim()))

    /** No overlap: a cue stretched to [MIN_MS] ends where the next one starts. */
    private fun spaced(cues: List<SubCues.Cue>): List<SubCues.Cue> = cues.mapIndexed { i, c ->
        val next = cues.getOrNull(i + 1)?.startMs
        if (next != null && c.endMs > next) c.copy(endMs = maxOf(next, c.startMs + 1)) else c
    }

    /** Languages written without spaces between words. */
    fun joinerFor(lang: String): String = if (lang.substringBefore('-') in setOf("ja", "zh", "cn", "th")) "" else " "

    /** 16-bit mono PCM at [rate] as a WAV file header for [dataBytes] of samples. */
    fun wavHeader(dataBytes: Int, rate: Int = AutoAudio.RATE): ByteArray {
        val b = java.nio.ByteBuffer.allocate(44).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + dataBytes).put("WAVE".toByteArray())
        b.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
        b.put("data".toByteArray()).putInt(dataBytes)
        return b.array()
    }

    /** Milliseconds of 16-bit mono PCM at [AutoAudio.RATE] in [bytes]. */
    fun msOf(bytes: Long): Long = bytes * 1000 / (AutoAudio.RATE * 2)
}
