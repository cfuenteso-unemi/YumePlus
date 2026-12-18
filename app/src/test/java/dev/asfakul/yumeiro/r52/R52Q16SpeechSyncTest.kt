/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r52

import dev.asfakul.yumeiro.stream.SpeechSync
import dev.asfakul.yumeiro.stream.StreamMediaFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** r52 Q16 "Time by speech" matching and Q15 read-ahead sizing (pure parts). */
class R52Q16SpeechSyncTest {
    private val speech = listOf(1000L..3110L, 3810L..5940L, 6700L..8189L, 9310L..11150L, 13120L..16140L, 16950L..18800L, 20050L..21930L, 23610L..25700L)

    /** Energies: loud noise on speech, faint noise elsewhere. */
    private fun energies(totalMs: Long, startMs: Long = 0): FloatArray {
        val r = Random(7)
        return FloatArray((totalMs / SpeechSync.FRAME_MS).toInt()) { i ->
            val t = startMs + i * SpeechSync.FRAME_MS
            val on = speech.any { t in it }
            (if (on) 0.05f else 0.0005f) * (0.5f + r.nextFloat())
        }
    }

    private fun cuesShifted(ms: Long) = speech.map { (it.first + ms)..(it.last + ms) }

    @Test fun lateSubtitlesGetANegativeDelay() {
        val frames = SpeechSync.speechFrames(energies(30_000))
        assertEquals(-2_500L, SpeechSync.bestOffsetMs(frames, cuesShifted(2_500), 0))
    }

    @Test fun earlySubtitlesGetAPositiveDelay() {
        val frames = SpeechSync.speechFrames(energies(30_000))
        assertEquals(1_200L, SpeechSync.bestOffsetMs(frames, cuesShifted(-1_200), 0))
    }

    @Test fun inSyncStaysAtZero() {
        val frames = SpeechSync.speechFrames(energies(30_000))
        assertEquals(0L, SpeechSync.bestOffsetMs(frames, cuesShifted(0), 0))
    }

    @Test fun aWindowLaterInTheFileUsesFileTimes() {
        val frames = SpeechSync.speechFrames(energies(20_000, startMs = 5_000))
        assertEquals(-700L, SpeechSync.bestOffsetMs(frames, cuesShifted(700), 5_000))
    }

    @Test fun silenceOrTooFewLinesGiveNoAnswer() {
        assertTrue(SpeechSync.speechFrames(FloatArray(3_000) { 0.001f }).none { it })
        assertNull(SpeechSync.bestOffsetMs(BooleanArray(3_000), cuesShifted(0), 0))
        assertNull(SpeechSync.bestOffsetMs(SpeechSync.speechFrames(energies(30_000)), cuesShifted(0).take(2), 0))
    }

    @Test fun readAheadAutoKeepsTheHeapBudgetAndAChoiceIsCappedAtHalfTheHeap() {
        val mb = 1024 * 1024
        assertEquals(StreamMediaFactory.streamBudgetBytes(256), StreamMediaFactory.readAheadBytes(256, 0))
        assertEquals(128 * mb, StreamMediaFactory.readAheadBytes(512, 128))
        assertEquals(96 * mb, StreamMediaFactory.readAheadBytes(192, 256))
        assertEquals(24 * mb, StreamMediaFactory.readAheadBytes(32, 64))
    }
}
