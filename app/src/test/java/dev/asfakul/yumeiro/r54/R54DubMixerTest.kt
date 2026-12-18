/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r54

import dev.asfakul.yumeiro.player.DubMixer
import dev.asfakul.yumeiro.subtitles.dub.Wav
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** r54 item 8 (D54-dub): ducking, placing and mixing the spoken line, and reading the engine's WAV. */
class R54DubMixerTest {
    private val dsp = DubMixer.Dsp
    private fun clip(startUs: Long, endUs: Long, ms: Int = 1000, value: Short = 16384, rate: Int = 16_000) =
        DubMixer.Clip(1, startUs, endUs, ShortArray(rate * ms / 1000) { value }, rate)

    @Test fun duckIsMinus12DbWithRampsAround() {
        assertEquals(0.2512f, dsp.duckLin, 1e-3f)
        val c = clip(1_000_000, 5_000_000) // 1 s line in a 4 s slot: stops at 2 s
        assertEquals(2_000_000L, c.stopUs)
        val l = listOf(c)
        assertEquals(1f, dsp.gainAt(800_000, l))
        assertEquals((1f + dsp.duckLin) / 2, dsp.gainAt(1_000_000 - DubMixer.ATTACK_US / 2, l), 1e-3f)
        assertEquals(dsp.duckLin, dsp.gainAt(1_500_000, l))
        assertEquals((1f + dsp.duckLin) / 2, dsp.gainAt(2_000_000 + DubMixer.RELEASE_US / 2, l), 1e-3f)
        assertEquals(1f, dsp.gainAt(2_400_000, l))
        assertEquals(1f, dsp.gainAt(0, emptyList()))
    }

    @Test fun voiceIsPlacedInterpolatedFadedAndCutAtTheSlot() {
        val pcm = ShortArray(16_000) { (it % 2 * 16384).toShort() } // 0, .5, 0, .5 …
        val c = DubMixer.Clip(1, 1_000_000, 1_500_000, pcm, 16_000) // slot ends before the line
        val l = listOf(c)
        assertEquals(1_500_000L, c.stopUs)
        assertEquals(0f, dsp.voiceAt(999_999, l))
        assertEquals(0f, dsp.voiceAt(1_500_000, l))
        // half-way between sample 200 (0) and 201 (.5), well inside the fades
        assertEquals(0.25f, dsp.voiceAt(1_000_000 + 12_531, l), 0.01f)
        val early = dsp.voiceAt(1_000_000 + 62 + 1, l) // sample ≈1 after 0.06 ms: faded almost to 0
        assertTrue(early < 0.01f)
    }

    @Test fun mixingDucksTheOriginalAddsTheVoiceToFrontChannelsAndClamps() {
        val c = clip(0, 10_000_000, value = 32767) // full-scale voice
        val frames = 480
        val buf = FloatArray(frames * 6) { 0.8f }
        val g = dsp.process(buf, DubMixer.Block(100_000, frames, 6, 48_000), listOf(c))
        assertEquals(dsp.duckLin, g)
        val voice = 32767 / 32768f
        assertEquals((0.8f * dsp.duckLin + voice).coerceAtMost(1f), buf[6 * 400], 1e-3f) // left
        assertEquals((0.8f * dsp.duckLin + voice).coerceAtMost(1f), buf[6 * 400 + 2], 1e-3f) // centre
        assertEquals(0.8f * dsp.duckLin, buf[6 * 400 + 3], 1e-3f) // LFE: ducked, no voice
        assertTrue(dsp.peak(buf, buf.size) <= 1f)
        val far = FloatArray(10) { 0.5f }
        dsp.process(far, DubMixer.Block(20_000_000, 5, 2, 48_000), listOf(c))
        assertEquals(0.5f, far[0])
    }

    @Test fun nearFindsLinesTouchingTheBlockWithRamps() {
        val c = clip(1_000_000, 2_000_000)
        assertEquals(1, dsp.near(listOf(c), 0, 1_000_000 - DubMixer.ATTACK_US).size)
        assertEquals(0, dsp.near(listOf(c), 0, 1_000_000 - DubMixer.ATTACK_US - 1).size)
        assertEquals(1, dsp.near(listOf(c), 2_000_000 + DubMixer.RELEASE_US, 3_000_000).size)
        assertEquals(0, dsp.near(listOf(c), 2_000_000 + DubMixer.RELEASE_US + 1, 3_000_000).size)
    }

    private fun wav(channels: Int, rate: Int, samples: ShortArray, dataSize: Int? = null): ByteArray {
        val data = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN).also { b -> samples.forEach { b.putShort(it) } }.array()
        val out = ByteArrayOutputStream()
        fun i32(v: Int) = out.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array())
        fun i16(v: Int) = out.write(ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN).putShort(v.toShort()).array())
        out.write("RIFF".toByteArray()); i32(36 + data.size + 12); out.write("WAVE".toByteArray())
        out.write("LIST".toByteArray()); i32(4); out.write("INFO".toByteArray()) // a chunk to step over
        out.write("fmt ".toByteArray()); i32(16); i16(1); i16(channels); i32(rate); i32(rate * channels * 2); i16(channels * 2); i16(16)
        out.write("data".toByteArray()); i32(dataSize ?: data.size); out.write(data)
        return out.toByteArray()
    }

    @Test fun wavIsReadDownmixedAndAnOpenEndedDataChunkRunsToTheEnd() {
        val mono = Wav.parse(wav(1, 22_050, shortArrayOf(1, 2, 3, 4)))
        assertNotNull(mono)
        assertEquals(22_050, mono!!.rate)
        assertEquals(listOf<Short>(1, 2, 3, 4), mono.samples.toList())
        val stereo = Wav.parse(wav(2, 16_000, shortArrayOf(100, 300, -100, -300)))!!
        assertEquals(listOf<Short>(200, -200), stereo.samples.toList())
        val open = Wav.parse(wav(1, 16_000, shortArrayOf(5, 6, 7), dataSize = 0))!!
        assertEquals(3, open.samples.size)
        assertNull(Wav.parse("nope".toByteArray()))
    }
}
