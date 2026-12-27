/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r65

import dev.asfakul.yumeiro.player.SeekBuffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

/** 22-Dec item 10: the seek bar's loaded bar follows what the player really loaded; a downloaded file is all there. */
class SeekBufferTest {
    @After fun tearDown() = SeekBuffer.clear()

    @Test fun aStreamShowsWhatIsLoaded() {
        assertEquals(0.25f, SeekBuffer.fraction(bufferedMs = 30_000, durationMs = 120_000, local = false), 0.0001f)
        assertEquals(1f, SeekBuffer.fraction(bufferedMs = 200_000, durationMs = 120_000, local = false), 0.0001f)
        assertEquals(0f, SeekBuffer.fraction(bufferedMs = 30_000, durationMs = 0, local = false), 0.0001f)
    }

    @Test fun aDownloadedFileIsAllThere() {
        assertEquals(1f, SeekBuffer.fraction(bufferedMs = 5_000, durationMs = 120_000, local = true), 0.0001f)
    }

    @Test fun itGrowsLiveAndTinyStepsAreNotSent() {
        SeekBuffer.set(0.10f); assertEquals(0.10f, SeekBuffer.fraction.value, 0.0001f)
        SeekBuffer.set(0.1005f); assertEquals(0.10f, SeekBuffer.fraction.value, 0.0001f)
        SeekBuffer.set(0.30f); assertEquals(0.30f, SeekBuffer.fraction.value, 0.0001f)
        SeekBuffer.set(1f); assertEquals(1f, SeekBuffer.fraction.value, 0.0001f)
        SeekBuffer.clear(); assertEquals(0f, SeekBuffer.fraction.value, 0.0001f)
    }
}
