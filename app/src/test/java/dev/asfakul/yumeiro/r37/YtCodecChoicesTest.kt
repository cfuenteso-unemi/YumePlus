/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r37

import dev.asfakul.yumeiro.online.download.DownloadTracks
import dev.asfakul.yumeiro.online.download.YtDownloadOptions
import dev.asfakul.yumeiro.online.download.YtDownloadOptions.Audio
import dev.asfakul.yumeiro.online.download.YtDownloadOptions.Codec
import dev.asfakul.yumeiro.online.download.YtDownloadOptions.Pref
import dev.asfakul.yumeiro.online.download.YtDownloadOptions.Video
import dev.asfakul.yumeiro.online.download.YtOneSheet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** r37 item 12: YouTube downloads offer AV1, VP9 and H.264 (all the source has), picked in the download popup. */
class YtCodecChoicesTest {
    private val videos = listOf(
        Video(137, 1080, 30, "mp4", "avc1.640028", 100_000_000, true),
        Video(248, 1080, 30, "webm", "vp9", 80_000_000, true),
        Video(399, 1080, 30, "mp4", "av01.0.08M.08", 60_000_000, true),
        Video(136, 720, 30, "mp4", "avc1.4d401f", 50_000_000, true),
        Video(247, 720, 30, "webm", "vp9", 40_000_000, true),
        Video(18, 360, 30, "mp4", "avc1.42001E", 20_000_000, false),
    )
    private val audios = listOf(Audio(140, 128_000, "m4a", "mp4a.40.2", 5_000_000), Audio(251, 160_000, "webm", "opus", 6_000_000))

    @Test fun everyCodecIsListedPerQuality() {
        val c = YtDownloadOptions.build(videos, audios, 34).filter { !it.audioOnly }
        assertEquals(listOf("H.264", "VP9", "AV1"), c.filter { it.height == 1080 }.map { it.codec })
        assertEquals(listOf("H.264", "VP9"), c.filter { it.height == 720 }.map { it.codec })
        val vp9 = c.first { it.height == 1080 && it.codec == "VP9" }
        assertEquals("VP9 joins Opus in WebM", 251, vp9.audioItag); assertEquals("webm", vp9.container)
        assertTrue(c.first { it.codec == "AV1" }.detail.contains("AV1"))
    }

    @Test fun av1OnlyWhereTheMuxerTakesIt() {
        // r62 item 6: AV1 is offered from Android 10 (Media3's MP4 writer below 14); Android 9 has no AV1 decoder.
        val c = YtDownloadOptions.build(videos, audios, 28).filter { !it.audioOnly }
        assertEquals(listOf("H.264", "VP9"), c.filter { it.height == 1080 }.map { it.codec })
    }

    @Test fun settingsCodecComesFirst() {
        val c = YtDownloadOptions.build(videos, audios, 34, Pref(Codec.AV1)).filter { !it.audioOnly }
        assertEquals("AV1", c.first { it.height == 1080 }.codec)
    }

    @Test fun popupOffersTheCodecsAndPicksThem() {
        val all = YtDownloadOptions.build(videos, audios, 34)
        val offer = YtOneSheet.offer(all, music = false)
        assertEquals(listOf("H.264", "VP9", "AV1"), offer.codecs)
        assertTrue(offer.hasChoices)
        assertEquals(137, YtOneSheet.choose(all, false, DownloadTracks.Pick())!!.videoItag)
        assertEquals(248, YtOneSheet.choose(all, false, DownloadTracks.Pick(codec = "VP9"))!!.videoItag)
        assertEquals(399, YtOneSheet.choose(all, false, DownloadTracks.Pick(codec = "AV1"))!!.videoItag)
        assertEquals("VP9 at 720p", 247, YtOneSheet.choose(all, false, DownloadTracks.Pick(maxHeight = 720, codec = "VP9"))!!.videoItag)
        assertEquals("AV1 missing at 720p → the best AV1 below or the lowest AV1", 399, YtOneSheet.choose(all, false, DownloadTracks.Pick(maxHeight = 720, codec = "AV1"))!!.videoItag)
        assertEquals("songs have no codec row", emptyList<String>(), YtOneSheet.offer(all, music = true).codecs)
    }
}
