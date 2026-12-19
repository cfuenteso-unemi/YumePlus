/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.subtitles.dub

import dev.asfakul.yumeiro.subtitles.translate.SubCues

/**
 * r54 item 8 (D54-dub): which subtitle lines the dub speaks, when, and how fast. Pure → unit tested.
 *
 * Each cue is one spoken line. Its slot runs from its start to the next line's start (at most [MAX_TAIL_MS] past its
 * own end). A line too long for its slot is said faster, up to [MAX_RATE]; what is still too long stops at the next
 * line. Lines are made [AHEAD_MS] ahead of the position, at most [MAX_AHEAD] at a time.
 */
object DubPlan {
    const val MAX_RATE = 1.3f
    const val AHEAD_MS = 40_000L
    const val MAX_AHEAD = 10
    const val MAX_TAIL_MS = 1_500L

    /** One line to speak: subtitle times (ms, before the subtitle delay) and the words. */
    data class Line(val index: Int, val startMs: Long, val endMs: Long, val slotEndMs: Long, val text: String) {
        val slotMs: Long get() = slotEndMs - startMs
    }

    private val TAGS = Regex("""</?[a-zA-Z][^>]*>|\{[^}]*\}""")
    private val SOUNDS = Regex("""\[[^\]]*\]|\([^)]*\)""")
    private val SPEAKER = Regex("""^\s*[\p{Lu}][\p{Lu}\d .'-]{1,24}:\s+""")
    private val DASH = Regex("""^\s*[-–—]\s*""")
    private val MUSIC = Regex("""[♪♫]""")
    private val SPACES = Regex("""\s+""")

    /**
     * The words of a cue as they are said: no tags, no sound notes ("[door opens]", "(sighs)"), no speaker names or
     * dialogue dashes. Song lines (♪) are not spoken. Empty when nothing is left to say.
     */
    fun spoken(text: String): String {
        if (MUSIC.containsMatchIn(text)) return ""
        val parts = text.replace(TAGS, "").replace("\\N", "\n").split('\n').map { l ->
            l.replace(SOUNDS, " ").replace(SPEAKER, "").replace(DASH, "").trim()
        }
        val t = parts.filter { it.isNotEmpty() }.joinToString(" ").replace(SPACES, " ").trim()
        return if (t.any { it.isLetterOrDigit() }) t else ""
    }

    /** The lines of [cues] (sorted by start), with their slots. Cues with nothing to say are left out. */
    fun lines(cues: List<SubCues.Cue>): List<Line> {
        val sorted = cues.sortedBy { it.startMs }
        val out = ArrayList<Line>(sorted.size)
        sorted.forEachIndexed { i, c ->
            val words = spoken(c.text)
            if (words.isEmpty()) return@forEachIndexed
            var j = i + 1
            while (j < sorted.size && sorted[j].startMs <= c.startMs) j++
            val next = if (j < sorted.size) sorted[j].startMs else Long.MAX_VALUE
            val slotEnd = minOf(next, maxOf(c.endMs, c.startMs + 1) + MAX_TAIL_MS)
            out += Line(out.size, c.startMs, c.endMs, slotEnd, words)
        }
        return out
    }

    /**
     * The next lines to make: not made yet ([have]), not over at [positionMs], starting within [AHEAD_MS]; nearest
     * first, at most [MAX_AHEAD]. [offsetMs] is the subtitle delay (positive = later).
     */
    fun due(lines: List<Line>, positionMs: Long, offsetMs: Long, have: Set<Int>): List<Line> =
        lines.asSequence()
            .filter { it.index !in have && it.slotEndMs + offsetMs > positionMs && it.startMs + offsetMs < positionMs + AHEAD_MS }
            .take(MAX_AHEAD).toList()

    /** Speech rate for a line that took [clipMs] at normal speed in a slot of [slotMs]: 1 when it fits. */
    fun rateFor(clipMs: Long, slotMs: Long): Float =
        if (slotMs <= 0 || clipMs <= slotMs) 1f else (clipMs.toFloat() / slotMs).coerceAtMost(MAX_RATE)

    /** Whether a line said at normal speed in [clipMs] needs saying again faster (5 % slack). */
    fun tooLong(clipMs: Long, slotMs: Long): Boolean = slotMs > 0 && clipMs * 100 > slotMs * 105

    /** Media times (µs) of a line with the subtitle delay: where it starts and where it must stop. */
    fun timesUs(line: Line, offsetMs: Long): Pair<Long, Long> =
        ((line.startMs + offsetMs).coerceAtLeast(0) * 1000) to ((line.slotEndMs + offsetMs).coerceAtLeast(0) * 1000)
}
