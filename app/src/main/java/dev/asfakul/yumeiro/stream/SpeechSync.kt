/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.stream

import kotlin.math.abs
import kotlin.math.log10

/**
 * r52 Q16 "Time by speech": finds the subtitle delay that puts the subtitle lines on the speech. The sound is cut
 * into 10 ms frames; a frame is speech when its speech-band loudness stands well above the quiet parts. Every
 * candidate delay is scored by how much of the shifted lines lands on speech (+1) rather than on quiet (-1); the
 * best score wins. Pure → unit tested ([SpeechAudio] reads the sound on the device).
 */
object SpeechSync {
    const val FRAME_MS = 10L
    /** Delays tried: up to 10 s either way (the delay slider covers ±5 s, the steppers go further). */
    const val MAX_SHIFT_MS = 10_000L

    /** Speech frames from per-frame energies (mean square of the speech-band signal). */
    fun speechFrames(energy: FloatArray): BooleanArray {
        val db = FloatArray(energy.size) { (10 * log10(energy[it].toDouble() + 1e-10)).toFloat() }
        val sorted = db.sortedArray()
        val quiet = sorted.getOrElse((sorted.size * 0.15).toInt()) { 0f }
        val loud = sorted.getOrElse((sorted.size * 0.95).toInt()) { 0f }
        // Too little contrast (silence or constant noise): nothing is speech.
        val gate = if (loud - quiet < 6f) Float.MAX_VALUE else quiet + (loud - quiet) * 0.4f
        return BooleanArray(db.size) { db[it] > gate }
    }

    /**
     * The delay (ms, negative = earlier) that best lines [cues] (ms, file times) up with [speech] (frames from
     * [startMs]), or null when the window holds too few lines or no clear match.
     */
    fun bestOffsetMs(speech: BooleanArray, cues: List<LongRange>, startMs: Long, maxShiftMs: Long = MAX_SHIFT_MS): Long? {
        val frames = speech.size
        val prefix = IntArray(frames + 1)
        for (i in 0 until frames) prefix[i + 1] = prefix[i] + if (speech[i]) 1 else -1
        val endMs = startMs + frames * FRAME_MS
        val near = cues.filter { it.last > startMs - maxShiftMs && it.first < endMs + maxShiftMs && it.last > it.first }
        val speechFrames = speech.count { it }
        if (near.size < 3 || speechFrames < frames / 20) return null
        var best = Long.MIN_VALUE
        var bestShift = 0L
        var shift = -maxShiftMs
        while (shift <= maxShiftMs) {
            val score = near.sumOf { c -> span(prefix, frameOf(c.first + shift - startMs), frameOf(c.last + shift - startMs) + 1) }
            if (score > best || (score == best && abs(shift) < abs(bestShift))) { best = score; bestShift = shift }
            shift += FRAME_MS
        }
        return bestShift.takeIf { best > 0 }
    }

    /** The frame holding [ms] (window time); rounds down, also before the window starts. */
    private fun frameOf(ms: Long): Long = Math.floorDiv(ms, FRAME_MS)

    /** +1 per speech frame, -1 per quiet frame in [from, to) (clipped to the window). A cue's end is inclusive. */
    private fun span(prefix: IntArray, from: Long, to: Long): Long {
        val a = from.coerceIn(0, prefix.size - 1L).toInt()
        val b = to.coerceIn(0, prefix.size - 1L).toInt()
        return if (b > a) (prefix[b] - prefix[a]).toLong() else 0L
    }
}
