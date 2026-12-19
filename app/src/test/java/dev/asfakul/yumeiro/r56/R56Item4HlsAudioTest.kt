/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r56

import dev.asfakul.yumeiro.online.download.HlsDownloader
import dev.asfakul.yumeiro.online.download.MediaMux
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r56 item 4 (downloads without audio): playlists whose video variant does not point at its audio rendition by group.
 * The player (Media3) plays every audio rendition of the playlist, so these streams play with sound; the downloader
 * used to save the variant alone (silent).
 */
class R56Item4HlsAudioTest {
    private val base = "https://cdn.example.com/show/master.m3u8"
    private val v = "https://cdn.example.com/show/vo.m3u8"
    private val a = "https://cdn.example.com/show/ao.m3u8"

    @Test fun variantWithoutAudioGroupUsesTheListedRendition() {
        val m = """#EXTM3U
#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aac",NAME="English",LANGUAGE="en",DEFAULT=YES,URI="ao.m3u8"
#EXT-X-STREAM-INF:BANDWIDTH=300000,RESOLUTION=320x180,CODECS="avc1.42c01e"
vo.m3u8
"""
        assertEquals(listOf(a to "en"), HlsDownloader.audioRenditions(m, base, v))
    }

    @Test fun groupNameNoRenditionHasUsesTheListedRendition() {
        val m = """#EXTM3U
#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aac",NAME="English",DEFAULT=YES,URI="ao.m3u8"
#EXT-X-STREAM-INF:BANDWIDTH=300000,RESOLUTION=320x180,AUDIO="audio"
vo.m3u8
"""
        assertEquals(a, HlsDownloader.audioRendition(m, base, v))
    }

    @Test fun noCodecsAndNoGroupStillJoinsTheRendition() {
        val m = "#EXTM3U\n#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"a\",NAME=\"Main\",URI=\"ao.m3u8\"\n#EXT-X-STREAM-INF:BANDWIDTH=1\nvo.m3u8\n"
        assertEquals(a, HlsDownloader.audioRendition(m, base, v))
    }

    @Test fun variantWithMuxedAudioIsLeftAlone() {
        // CODECS name an audio codec: the variant carries its own sound, an unrelated rendition must not replace it.
        val m = """#EXTM3U
#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aac",NAME="Commentary",URI="ao.m3u8"
#EXT-X-STREAM-INF:BANDWIDTH=300000,CODECS="avc1.42c01e,mp4a.40.2"
vo.m3u8
"""
        assertEquals(null, HlsDownloader.audioRendition(m, base, v))
    }

    @Test fun linkedGroupsBehaveAsBefore() {
        val linked = "#EXTM3U\n#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"g\",NAME=\"E\",DEFAULT=YES,URI=\"ao.m3u8\"\n#EXT-X-STREAM-INF:BANDWIDTH=1,AUDIO=\"g\"\nvo.m3u8\n"
        assertEquals(a, HlsDownloader.audioRendition(linked, base, v))
        // The group exists but its audio is muxed into the variant (no URI): nothing separate to save.
        val muxed = "#EXTM3U\n#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"g\",NAME=\"E\",DEFAULT=YES\n#EXT-X-STREAM-INF:BANDWIDTH=1,AUDIO=\"g\"\nvo.m3u8\n"
        assertEquals(null, HlsDownloader.audioRendition(muxed, base, v))
        // No renditions at all.
        assertEquals(null, HlsDownloader.audioRendition("#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\nvo.m3u8\n", base, v))
    }

    @Test fun codecListIsReadForAudio() {
        assertTrue(HlsDownloader.variantHasAudio("#EXT-X-STREAM-INF:BANDWIDTH=1,CODECS=\"avc1.64001f,ec-3\""))
        assertTrue(HlsDownloader.variantHasAudio("#EXT-X-STREAM-INF:CODECS=\"hvc1.1.6.L93.B0, Opus\""))
        assertFalse(HlsDownloader.variantHasAudio("#EXT-X-STREAM-INF:BANDWIDTH=1,CODECS=\"avc1.64001f\""))
        assertFalse(HlsDownloader.variantHasAudio("#EXT-X-STREAM-INF:BANDWIDTH=1"))
        // SUPPLEMENTAL-CODECS is not CODECS.
        assertFalse(HlsDownloader.variantHasAudio("#EXT-X-STREAM-INF:CODECS=\"dvh1.08.07\",SUPPLEMENTAL-CODECS=\"mp4a.40.2\""))
    }

    @Test fun opusOrVorbisInMp4UsesMedia3Writer() {
        assertTrue(MediaMux.mp4NeedsMedia3Writer(listOf("audio/opus")))
        assertTrue(MediaMux.mp4NeedsMedia3Writer(listOf("audio/mp4a-latm", "audio/vorbis")))
        assertFalse(MediaMux.mp4NeedsMedia3Writer(listOf("audio/mp4a-latm", null)))
        assertFalse(MediaMux.mp4NeedsMedia3Writer(emptyList()))
    }

    @Test fun opusInWebmNeedsAndroid8ForThePlatformWriter() {
        assertFalse(MediaMux.webmTakes(listOf("audio/opus"), sdk = 24))
        assertTrue(MediaMux.webmTakes(listOf("audio/vorbis"), sdk = 24))
        assertTrue(MediaMux.webmTakes(listOf("audio/opus"), sdk = 26))
    }
}
