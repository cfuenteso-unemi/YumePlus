/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r48

import dev.asfakul.yumeiro.online.download.YtDownloadOptions
import dev.asfakul.yumeiro.online.download.YtDownloadOptions.Audio
import dev.asfakul.yumeiro.online.download.YtDownloadOptions.Video
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** r48 item 23: every YouTube download choice shows a size; AV1 is listed where Android can save it. */
class YtDownloadSizeTest {
    private val audio = Audio(140, 128_000, "m4a", "mp4a.40.2", size = 0)
    private val v1080 = Video(137, 1080, 30, "mp4", "avc1.640028", size = 0, videoOnly = true, bitrate = 4_000_000)
    private val av1 = Video(399, 1080, 30, "mp4", "av01.0.08M.08", size = 90_000_000, videoOnly = true)

    @Test fun missingSizesAreEstimatedFromBitrate() {
        val c = YtDownloadOptions.build(listOf(v1080), listOf(audio), sdk = 34, durationSec = 600).first { !it.audioOnly }
        assertEquals((4_000_000L + 128_000L) * 600 / 8, c.sizeBytes)
        assertTrue(c.sizeEstimated)
        assertTrue(c.detail, c.detail.contains("≈295 MB"))
        val a = YtDownloadOptions.build(emptyList(), listOf(audio), sdk = 34, durationSec = 600).first { it.audioOnly }
        assertEquals(128_000L * 600 / 8, a.sizeBytes)
    }

    @Test fun realSizesStayExact() {
        val c = YtDownloadOptions.build(listOf(av1), listOf(audio.copy(size = 9_600_000)), sdk = 34, durationSec = 600).first { !it.audioOnly }
        assertEquals(99_600_000L, c.sizeBytes); assertFalse(c.sizeEstimated); assertTrue(c.detail.contains("95 MB"))
    }

    @Test fun av1IsListedFromAndroid10() {
        assertTrue(YtDownloadOptions.build(listOf(av1, v1080), listOf(audio), sdk = 34).any { it.codec == "AV1" })
        // r62 item 6: Android 10–13 too (Media3's MP4 writer joins AV1 there).
        assertTrue(YtDownloadOptions.build(listOf(av1, v1080), listOf(audio), sdk = 33).any { it.codec == "AV1" })
        assertFalse(YtDownloadOptions.build(listOf(av1, v1080), listOf(audio), sdk = 28).any { it.codec == "AV1" })
    }
}
