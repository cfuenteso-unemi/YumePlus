/*
 * Copyright (C) 2026 Yumeiro contributors.
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 */
package dev.asfakul.yumeiro.r72

import dev.asfakul.yumeiro.online.AudioLanguages
import dev.asfakul.yumeiro.online.OnlineLink
import dev.asfakul.yumeiro.online.SourceDetails
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 22-Dec item 34: every fact a source gives, nothing it doesn't. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class R72SourceDetailsTest {
    private fun link(name: String, source: String = "Torrentio", quality: Int = 0) =
        OnlineLink(name, source, "https://example.invalid/v.mkv", null, quality, false, false, emptyMap())

    @Test fun aRichTorrentNameGivesEveryField() {
        val d = SourceDetails.of(link("Dune.Part.Two.2024.2160p.WEB-DL.DV.HDR10.x265.DDP5.1.Hindi.English-FLUX 👤 152 💾 12.4 GB"))
        assertEquals("4K", d.quality)
        assertEquals("12 GB", d.size)
        assertEquals(listOf("hi", "en"), d.languages)
        assertTrue(d.multiAudio)
        assertEquals("x265", d.videoCodec)
        assertEquals("Dolby Vision", d.hdr)
        assertEquals("WEB-DL", d.release)
        assertEquals(152, d.seeders)
        assertTrue(d.sound.orEmpty().contains("5.1"))
    }

    @Test fun aPlainServerShowsOnlyWhatItSays() {
        val d = SourceDetails.of(link("Vidstream", "Vidstream", 720), "Dub")
        assertEquals("720p", d.quality)
        assertEquals(AudioLanguages.Kind.DUB, d.kind)
        assertNull(d.size); assertNull(d.videoCodec); assertNull(d.hdr); assertNull(d.group); assertNull(d.seeders)
        assertFalse(d.multiAudio)
        assertEquals(listOf("720p", "Dub"), SourceDetails.badges(d))
    }

    @Test fun releaseGroupAndFlags() {
        assertEquals("RARBG", SourceDetails.group("Movie.2019.1080p.BluRay.x264-RARBG.mkv"))
        assertNull(SourceDetails.group("Movie 1080p WEB-DL"))
        assertEquals("\uD83C\uDDEF\uD83C\uDDF5", SourceDetails.flag("ja"))
        assertNull(SourceDetails.flag("xx"))
    }
}
