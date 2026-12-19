/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r62

import dev.asfakul.yumeiro.player.PlaybackTimings
import dev.asfakul.yumeiro.player.SpinnerRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** r62 item 28a: open / seek → first frame and the delayed loading circle of saved files. */
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
class R62PlaybackTimingsTest {
    @Test fun startIsOpenToFirstFrame() {
        PlaybackTimings.opened(now = 1_000L)
        assertEquals(-1L, PlaybackTimings.startMs)
        PlaybackTimings.onFrame(1_180L)
        assertEquals(180L, PlaybackTimings.startMs)
        PlaybackTimings.onFrame(1_400L) // later frames do not move it
        assertEquals(180L, PlaybackTimings.startMs)
    }

    @Test fun aSeekEndsAtItsFirstFrame() {
        PlaybackTimings.opened(now = 0L)
        PlaybackTimings.onFrame(100L)
        PlaybackTimings.onSeek(from = 2_000L, to = 12_000L, at = 5_000L)
        PlaybackTimings.onFrame(5_240L)
        val s = PlaybackTimings.finishedSeeks.single()
        assertEquals(240L, s.ms)
        assertEquals(5_240L, s.frameAt)
        assertEquals(12_000L, s.toMs)
        PlaybackTimings.onFrame(6_000L) // no seek pending: nothing added
        assertEquals(1, PlaybackTimings.finishedSeeks.size)
    }

    @Test fun aFrameFromBeforeTheSeekDoesNotEndIt() {
        assertEquals(-1L, PlaybackTimings.seekLatency(seekAt = 5_000L, frameAt = 4_990L))
        assertEquals(-1L, PlaybackTimings.seekLatency(seekAt = 0L, frameAt = 4_990L))
        assertEquals(10L, PlaybackTimings.seekLatency(seekAt = 5_000L, frameAt = 5_010L))
    }

    @Test fun spinnerTimeIsWhatWasShown() {
        PlaybackTimings.opened(now = 0L)
        PlaybackTimings.spinner(true, now = 100L)
        PlaybackTimings.spinner(true, now = 150L) // still the same showing
        PlaybackTimings.spinner(false, now = 400L)
        PlaybackTimings.spinner(false, now = 500L)
        assertEquals(1, PlaybackTimings.spinnerShows)
        assertEquals(300L, PlaybackTimings.spinnerTotalMs)
        PlaybackTimings.opened(now = 600L)
        assertEquals(0, PlaybackTimings.spinnerShows)
        assertTrue(PlaybackTimings.finishedSeeks.isEmpty())
    }

    @Test fun decoderSetupCountsOnlyBeforeTheFirstFrame() {
        PlaybackTimings.opened(now = 1_000L)
        PlaybackTimings.onDecoderInit(220L) // video
        PlaybackTimings.onDecoderInit(80L) // audio
        assertEquals(300L, PlaybackTimings.decoderInitMs)
        PlaybackTimings.onFrame(1_900L)
        PlaybackTimings.onDecoderInit(150L) // a later re-init (format change) is not part of the start
        assertEquals(300L, PlaybackTimings.decoderInitMs)
        assertEquals(900L, PlaybackTimings.startMs)
        PlaybackTimings.opened(now = 5_000L)
        assertEquals(0L, PlaybackTimings.decoderInitMs)
    }

    @Test fun savedFilesWaitBeforeTheCircleStreamsDoNot() {
        assertEquals(0L, SpinnerRule.delayMs(network = true))
        assertTrue(SpinnerRule.delayMs(network = false) in 300L..500L)
    }
}
