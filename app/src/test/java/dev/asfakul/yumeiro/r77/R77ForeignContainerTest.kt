/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r77

import android.net.Uri
import androidx.media3.common.ParserException
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.PositionHolder
import dev.asfakul.yumeiro.player.RecoveryRouter
import dev.asfakul.yumeiro.stream.ForeignContainerExtractor
import dev.asfakul.yumeiro.stream.SampleGuardExtractorsFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** r77 (api36 run 52001402367): a WMV under another name is recognised in 16 bytes, before Media3's MP3 search. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class R77ForeignContainerTest {
    private val asf = byteArrayOf(
        0x30, 0x26, 0xB2.toByte(), 0x75, 0x8E.toByte(), 0x66, 0xCF.toByte(), 0x11,
        0xA6.toByte(), 0xD9.toByte(), 0x00, 0xAA.toByte(), 0x00, 0x62, 0xCE.toByte(), 0x6C,
    ) + ByteArray(4096)

    private fun input(bytes: ByteArray): DefaultExtractorInput {
        val src = ByteArrayDataSource(bytes)
        val len = src.open(DataSpec(Uri.parse("file:///x/disguised.mp4")))
        return DefaultExtractorInput(src, 0, len)
    }

    @Test fun asfAndRealMediaHeadersAreForeign() {
        assertEquals("ASF", ForeignContainerExtractor.foreignContainer(asf))
        assertEquals("RealMedia", ForeignContainerExtractor.foreignContainer(".RMF".toByteArray() + ByteArray(12)))
    }

    @Test fun mediaMedia3ReadsIsNotForeign() {
        val mp4 = byteArrayOf(0, 0, 0, 0x20) + "ftypisom".toByteArray() + ByteArray(4)
        val mkv = byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte()) + ByteArray(12)
        val id3 = "ID3".toByteArray() + ByteArray(13)
        listOf(mp4, mkv, id3, ByteArray(16), ByteArray(3)).forEach { assertNull(ForeignContainerExtractor.foreignContainer(it)) }
        // Almost the ASF GUID (last byte differs): not ASF.
        assertNull(ForeignContainerExtractor.foreignContainer(asf.copyOf(16).also { it[15] = 0 }))
    }

    @Test fun sniffClaimsAsfAndReadFailsAsAnUnsupportedContainerTheEngineSwitchTakes() {
        val ex = ForeignContainerExtractor()
        val i = input(asf)
        assertTrue(ex.sniff(i))
        try {
            ex.read(i, PositionHolder())
            fail("read must fail")
        } catch (e: ParserException) {
            assertFalse(e.contentIsMalformed)
            // ExoPlayer maps a non-malformed media ParserException to this code; RecoveryRouter switches on it.
            assertTrue(PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED in RecoveryRouter.ENGINE_PARSING_CODES)
        }
    }

    @Test fun sniffLeavesOtherFilesAndTinyFilesAlone() {
        val mp4 = byteArrayOf(0, 0, 0, 0x20) + "ftypisom".toByteArray() + ByteArray(64)
        assertFalse(ForeignContainerExtractor().sniff(input(mp4)))
        assertFalse(ForeignContainerExtractor().sniff(input(ByteArray(5)))) // shorter than the header: no EOF error
    }

    @Test fun theGuardFactoryAsksItFirst() {
        val all = SampleGuardExtractorsFactory(DefaultExtractorsFactory()).createExtractors(Uri.parse("file:///x/a.mp4"), emptyMap())
        assertTrue(all.first() is ForeignContainerExtractor)
        assertEquals(1, all.count { it is ForeignContainerExtractor })
        assertEquals(DefaultExtractorsFactory().createExtractors().size + 1, SampleGuardExtractorsFactory(DefaultExtractorsFactory()).createExtractors().size)
    }
}
