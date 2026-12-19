/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.download

import dev.asfakul.yumeiro.online.download.YtDownloadOptions.Audio
import dev.asfakul.yumeiro.online.download.YtDownloadOptions.Codec
import dev.asfakul.yumeiro.online.download.YtDownloadOptions.Pref
import dev.asfakul.yumeiro.online.download.YtDownloadOptions.Video
import dev.asfakul.yumeiro.youtube.YtItem
import dev.asfakul.yumeiro.youtube.YtWatch
import dev.asfakul.yumeiro.youtube.ytUpNext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r34 item 27: Settings → YouTube picks the download video codec and the audio sample rate (Auto = best).
 * r34 item 26: Autoplay next plays the first Up next video (not a live stream or a Short when others exist).
 */
class YtDownloadPrefsTest {
    private val videos = listOf(
        Video(137, 1080, 30, "mp4", "avc1.640028", 100_000_000, true),
        Video(248, 1080, 30, "webm", "vp9", 80_000_000, true),
        Video(399, 1080, 30, "mp4", "av01.0.08M.08", 60_000_000, true),
        Video(136, 720, 30, "mp4", "avc1.4d401f", 50_000_000, true),
    )
    private val audios = listOf(
        Audio(139, 48_000, "m4a", "mp4a.40.5", 2_000_000, sampleRate = 22_050),
        Audio(140, 128_000, "m4a", "mp4a.40.2", 5_000_000, sampleRate = 44_100),
        Audio(250, 70_000, "webm", "opus", 3_000_000, sampleRate = 48_000),
        Audio(251, 160_000, "webm", "opus", 6_000_000, sampleRate = 48_000),
    )

    private fun video1080(pref: Pref, sdk: Int = 36) = YtDownloadOptions.build(videos, audios, sdk, pref).first { !it.audioOnly && it.height == 1080 }

    @Test fun autoKeepsH264AndBestAudio() {
        val c = video1080(Pref())
        assertEquals(137, c.videoItag); assertEquals(140, c.audioItag)
        assertTrue("detail shows the audio rate: ${c.detail}", "44.1 kHz" in c.detail)
    }

    @Test fun pickedCodecIsUsedWhenOffered() {
        assertEquals(248, video1080(Pref(Codec.VP9)).videoItag)
        assertEquals("VP9 joins Opus (WebM)", 251, video1080(Pref(Codec.VP9)).audioItag)
        assertEquals(399, video1080(Pref(Codec.AV1)).videoItag)
        // r62: AV1 from Android 10 (Media3 writes it below 14); before 10 (no AV1 decoder) H.264, never nothing.
        assertEquals(399, video1080(Pref(Codec.AV1), sdk = 33).videoItag)
        assertEquals(137, video1080(Pref(Codec.AV1), sdk = 28).videoItag)
        // 720p has no VP9: the best other codec.
        assertEquals(136, YtDownloadOptions.build(videos, audios, 36, Pref(Codec.VP9)).first { it.height == 720 }.videoItag)
    }

    @Test fun pickedSampleRateLeadsAudioOnly() {
        val auto = YtDownloadOptions.build(videos, audios, 36, Pref()).filter { it.audioOnly }
        assertEquals("Auto = highest rate, then bitrate", 251, auto.first().audioItag)
        val low = YtDownloadOptions.build(videos, audios, 36, Pref(audioRate = 22_050))
        assertEquals(139, low.first { it.audioOnly }.audioItag)
        assertEquals("the song download uses the picked rate", 139, YtDownloadOptions.bestAudio(low)!!.audioItag)
        assertEquals("H.264 video joins the 22.05 kHz AAC", 139, low.first { !it.audioOnly && it.height == 1080 }.audioItag)
        // A rate the video doesn't offer: Auto.
        assertEquals(251, YtDownloadOptions.build(videos, audios, 36, Pref(audioRate = 96_000)).first { it.audioOnly }.audioItag)
    }

    private fun yt(id: String, live: Boolean = false, vertical: Boolean = false) = YtItem(id = id, url = "https://youtu.be/$id", title = id, channel = "c", live = live, vertical = vertical)

    @Test fun upNextSkipsLiveAndShorts() {
        val s = YtWatch.State(yt("now"), related = listOf(yt("now"), yt("live", live = true), yt("short", vertical = true), yt("next")))
        assertEquals("next", ytUpNext(s)?.id)
        assertEquals("only live left: still something to play", "live", ytUpNext(YtWatch.State(yt("now"), related = listOf(yt("live", live = true))))?.id)
        assertEquals(null, ytUpNext(YtWatch.State(yt("now"))))
    }
}
