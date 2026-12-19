/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r44

import dev.asfakul.yumeiro.online.download.YtDownloadOptions
import dev.asfakul.yumeiro.online.download.YtDownloadOptions.Audio
import dev.asfakul.yumeiro.online.download.YtDownloadOptions.Video
import dev.asfakul.yumeiro.online.download.YtOneSheet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** r44 N7: the YouTube popup names the real formats: each codec with its audio, each audio-only file with its codec. */
class GroupR44YtFormatsTest {
    private val videos = listOf(
        Video(137, 1080, 30, "mp4", "avc1.640028", 100, true), Video(248, 1080, 30, "webm", "vp9", 90, true),
        Video(399, 1080, 30, "mp4", "av01.0.08M.08", 80, true),
    )
    private val audios = listOf(Audio(140, 129_000, "m4a", "mp4a.40.2", 5), Audio(251, 160_000, "webm", "opus", 6))

    @Test fun codecsNameTheirAudio() {
        val choices = YtDownloadOptions.build(videos, audios, 34)
        val o = YtOneSheet.offer(choices, music = false)
        assertEquals(mapOf("H.264" to "H.264 + AAC", "VP9" to "VP9 + Opus", "AV1" to "AV1 + AAC"), o.codecLabels)
        assertTrue(o.audios.toString(), o.audios.containsAll(listOf("Audio only · Opus · 160 kbps · <1 MB", "Audio only · AAC · 129 kbps · <1 MB")))
        assertTrue("a codec row even for one codec", YtOneSheet.offer(YtDownloadOptions.build(videos.take(1), audios, 34), false).hasChoices)
    }

    @Test fun pickedAudioOnlyStillResolves() {
        val choices = YtDownloadOptions.build(videos, audios, 34)
        val c = YtOneSheet.choose(choices, false, dev.asfakul.yumeiro.online.download.DownloadTracks.Pick(audio = "Audio only · Opus · 160 kbps · <1 MB"))
        assertEquals(251, c?.audioItag); assertTrue(c!!.audioOnly)
    }

    /** NewPipe gives averageBitrate in kbps; a missing codec comes from the format (M4A = AAC, WebM Opus = Opus). */
    @Test fun newPipeAudioUnitsAndCodec() {
        val d = dev.asfakul.yumeiro.online.download.YtDownloads
        assertEquals(160_000, d.audioBps(160, 0))
        assertEquals(129_000, d.audioBps(0, 129_000))
        assertEquals("AAC", YtDownloadOptions.codecName(d.audioCodecOf(null, org.schabi.newpipe.extractor.MediaFormat.M4A)))
        assertEquals("Opus", YtDownloadOptions.codecName(d.audioCodecOf("", org.schabi.newpipe.extractor.MediaFormat.WEBMA_OPUS)))
        assertEquals("opus", d.audioCodecOf("opus", org.schabi.newpipe.extractor.MediaFormat.M4A))
    }
}
