/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.youtube

import dev.asfakul.yumeiro.online.download.DownloadSize
import dev.asfakul.yumeiro.online.download.DownloadTracks.Pick
import dev.asfakul.yumeiro.online.download.MediaMux
import dev.asfakul.yumeiro.online.download.YtDownloadOptions
import dev.asfakul.yumeiro.online.download.YtDownloadOptions.Audio
import dev.asfakul.yumeiro.online.download.YtDownloadOptions.Video
import dev.asfakul.yumeiro.online.download.YtDownloads
import dev.asfakul.yumeiro.online.download.YtOneSheet
import dev.asfakul.yumeiro.ui.screens.downloads.DownloadSheet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r62 items 5 + 6 (owner): "YouTube audio download: file size is not shown"; "AV1 is missing from the codec list";
 * "after changing codec / format the size does not update". A 10-minute video with YouTube's usual itags and real
 * byte counts (contentLength): each pick of the popup (height x codec, or one audio file) has its own size, the
 * size follows a codec switch, every audio chip names its size, AV1 is offered on Android 10+.
 */
class R62YtDownloadSizeTest {
    private val videos = listOf(
        Video(137, 1080, 30, "mp4", "avc1.640028", 120_000_000, true), Video(248, 1080, 30, "webm", "vp9", 80_000_000, true),
        Video(399, 1080, 30, "mp4", "av01.0.08M.08", 60_000_000, true),
        Video(136, 720, 30, "mp4", "avc1.4d401f", 60_000_000, true), Video(247, 720, 30, "webm", "vp9", 40_000_000, true),
        Video(398, 720, 30, "mp4", "av01.0.05M.08", 30_000_000, true),
        Video(18, 360, 30, "mp4", "avc1.42001E", 25_000_000, false),
    )
    private val audios = listOf(
        Audio(140, 128_000, "m4a", "mp4a.40.2", 9_700_000, sampleRate = 44_100), Audio(139, 48_000, "m4a", "mp4a.40.5", 3_600_000, sampleRate = 22_050),
        Audio(251, 160_000, "webm", "opus", 10_100_000, sampleRate = 48_000), Audio(249, 50_000, "webm", "opus", 3_500_000, sampleRate = 48_000),
    )
    private fun choices(sdk: Int = 36) = YtDownloadOptions.build(videos, audios, sdk, durationSec = 600)
    private fun size(c: List<YtDownloadOptions.Choice>, pick: Pick, music: Boolean = false) = YtOneSheet.pickInfo(c, music, pick)?.size

    @Test fun eachCodecHasItsOwnSizeVideoPlusItsAudio() {
        val c = choices()
        assertEquals(DownloadSize.Size(120_000_000L + 9_700_000, exact = true), size(c, Pick(maxHeight = 1080, codec = "H.264")))
        assertEquals(DownloadSize.Size(80_000_000L + 10_100_000, exact = true), size(c, Pick(maxHeight = 1080, codec = "VP9")))
        assertEquals(DownloadSize.Size(60_000_000L + 9_700_000, exact = true), size(c, Pick(maxHeight = 1080, codec = "AV1")))
        assertEquals(DownloadSize.Size(40_000_000L + 10_100_000, exact = true), size(c, Pick(maxHeight = 720, codec = "VP9")))
        assertEquals(DownloadSize.Size(30_000_000L + 9_700_000, exact = true), size(c, Pick(maxHeight = 720, codec = "AV1")))
        // Switching the codec chip changes the size (the bug: it stayed on the first one).
        val sizes = listOf("H.264", "VP9", "AV1").map { size(c, Pick(maxHeight = 1080, codec = it)) }
        assertEquals(3, sizes.distinct().size)
        // The quality line follows the pick too (the facts row showed the first choice's detail).
        val q = YtOneSheet.pickInfo(c, false, Pick(maxHeight = 1080, codec = "VP9"))!!.quality
        assertTrue(q, q.startsWith("1080p") && "VP9" in q && "Opus" in q && "86 MB" in q)
    }

    @Test fun audioPickShowsTheAudioSizeNotTheVideos() {
        val c = choices()
        val opus = YtOneSheet.offer(c, false).audios.first { "160 kbps" in it }
        assertEquals("Audio only · Opus · 160 kbps · 10 MB", opus)
        assertEquals(DownloadSize.Size(10_100_000, exact = true), size(c, Pick(maxHeight = 1080, codec = "H.264", audio = opus)))
        val small = YtOneSheet.offer(c, false).audios.first { "48 kbps" in it }
        assertEquals(DownloadSize.Size(3_600_000, exact = true), size(c, Pick(audio = small)))
    }

    @Test fun everyAudioChipNamesItsSize() {
        for (music in listOf(false, true)) {
            val a = YtOneSheet.offer(choices(), music).audios
            assertEquals(4, a.size)
            assertTrue(a.toString(), a.all { it.endsWith(" MB") })
        }
    }

    @Test fun musicSizesFollowThePickedAudio() {
        val c = choices()
        val chips = YtOneSheet.offer(c, music = true).audios
        assertEquals(listOf(9_700_000L, 3_600_000L, 10_100_000L, 3_500_000L).sorted(), chips.map { size(c, Pick(audio = it), music = true)!!.bytes }.sorted())
        // Default (no chip): the best audio, M4A first.
        assertEquals(DownloadSize.Size(9_700_000, exact = true), size(c, Pick(), music = true))
    }

    @Test fun missingByteCountIsAnApproximateNeverExact() {
        val c = YtDownloadOptions.build(listOf(videos[0].copy(size = 0, bitrate = 4_000_000)), listOf(audios[0].copy(size = 0)), 36, durationSec = 600)
        val v = size(c, Pick(maxHeight = 1080))!!
        assertEquals((4_000_000L + 128_000) * 600 / 8, v.bytes); assertFalse(v.exact)
        assertTrue(DownloadSize.label(v)!!.startsWith("about "))
        val chip = YtOneSheet.offer(c, false).audios.single()
        assertTrue(chip, chip.endsWith("≈9 MB"))
        assertFalse(size(c, Pick(audio = chip))!!.exact)
        // One part known, the other worked out: still approximate.
        val mixed = YtDownloadOptions.build(listOf(videos[0].copy(size = 0, bitrate = 4_000_000)), listOf(audios[0]), 36, durationSec = 600)
        assertFalse(size(mixed, Pick(maxHeight = 1080))!!.exact)
    }

    @Test fun av1OfferedFromAndroid10OnlyWhenStreamsExist() {
        for (sdk in listOf(29, 33, 34, 36)) assertTrue("sdk $sdk", "AV1" in YtOneSheet.offer(choices(sdk), false).codecs)
        assertFalse("AV1" in YtOneSheet.offer(choices(28), false).codecs)
        val noAv1 = YtDownloadOptions.build(videos.filterNot { it.codec.startsWith("av01") }, audios, 36, durationSec = 600)
        assertEquals(listOf("H.264", "VP9"), YtOneSheet.offer(noAv1, false).codecs)
        assertEquals("AV1 + AAC", YtOneSheet.offer(choices(33), false).codecLabels["AV1"])
    }

    @Test fun av1JoinsWithMedia3WriterBelowAndroid14() {
        assertTrue(MediaMux.mp4NeedsMedia3ForVideo("video/av01", 33))
        assertTrue(MediaMux.mp4NeedsMedia3ForVideo("video/av01", 29))
        assertFalse(MediaMux.mp4NeedsMedia3ForVideo("video/av01", 34))
        assertFalse(MediaMux.mp4NeedsMedia3ForVideo("video/avc", 33))
    }

    @Test fun popupOpensOnThePicksOwnSize() {
        val picked = DownloadSize.Size(5_000_000, exact = false)
        assertEquals(DownloadSheet.SizeState.Known(picked), DownloadSheet.initialSize(9_000_000, picked, canProbe = true))
        assertEquals(DownloadSheet.SizeState.Known(DownloadSize.Size(9_000_000, true)), DownloadSheet.initialSize(9_000_000, null, canProbe = true))
        assertEquals(DownloadSheet.SizeState.Checking, DownloadSheet.initialSize(0, null, canProbe = true))
        assertEquals(DownloadSheet.SizeState.Unknown, DownloadSheet.initialSize(0, null, canProbe = false))
    }

    @Test fun clenFromTheLinkWhenContentLengthIsMissing() {
        assertEquals(9_700_000L, YtDownloads.clenOf("https://rr1---sn-x.googlevideo.com/videoplayback?expire=1&itag=140&clen=9700000&dur=600.1"))
        assertEquals(0L, YtDownloads.clenOf("https://rr1---sn-x.googlevideo.com/videoplayback?expire=1&itag=140"))
        assertEquals(0L, YtDownloads.clenOf("https://x/videoplayback?xclen=5"))
        assertEquals(0L, YtDownloads.clenOf(null))
    }

    /** The queued itag means the progressive, original-language stream (itag 140 is listed once per dub too). */
    @Test fun queuedItagTakesOriginalProgressive() {
        data class S(val itag: Int, val progressive: Boolean, val original: Boolean, val name: String)
        val list = listOf(S(140, true, false, "dub"), S(140, false, true, "otf"), S(140, true, true, "orig"), S(251, true, true, "opus"))
        assertEquals("orig", YtDownloads.byItag(list, 140, { it.itag }, { it.progressive }, { it.original })?.name)
        assertEquals(null, YtDownloads.byItag(list, 999, { it.itag }, { it.progressive }, { it.original }))
        assertNotEquals("dub", YtDownloads.byItag(list.reversed(), 140, { it.itag }, { it.progressive }, { it.original })?.name)
    }
}
