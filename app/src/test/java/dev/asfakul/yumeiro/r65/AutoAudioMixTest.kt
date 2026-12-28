/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r65

import androidx.media3.common.util.UnstableApi
import dev.asfakul.yumeiro.subtitles.auto.AutoAudio
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** #109 item 5: every channel count 1..8 mixes to mono (3+ used to throw and close the app, run 51298483948). */
@UnstableApi
class AutoAudioMixTest {
    @Test fun everyChannelCountHasAMonoMixThatDoesNotClip() {
        for (n in 1..AutoAudio.MAX_CHANNELS) {
            val m = AutoAudio.toMono(n)
            assertEquals(n, m.inputChannelCount)
            assertEquals(1, m.outputChannelCount)
            val sum = (0 until n).sumOf { m.getMixingCoefficient(it, 0).toDouble() }
            assertTrue("n=$n sum=$sum", sum in 0.99..1.01)
        }
    }

    @Test fun surroundKeepsTheCentreAndDropsTheLfe() {
        val m = AutoAudio.toMono(6)
        assertTrue(m.getMixingCoefficient(2, 0) > m.getMixingCoefficient(0, 0))
        assertEquals(0f, m.getMixingCoefficient(3, 0))
    }
}
