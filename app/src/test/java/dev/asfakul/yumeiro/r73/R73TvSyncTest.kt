/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r73

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.EncodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import dev.asfakul.yumeiro.sync.TvSync
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** r73 item 57 (StreamLah #6): phone → TV extension sync by QR on the home network. */
@RunWith(RobolectricTestRunner::class)
class R73TvSyncTest {
    private val key = ByteArray(32) { it.toByte() }

    @Test fun a_codeRoundTrip() {
        val c = TvSync.Code("192.168.1.23", 47391, key, "Living room TV")
        val text = TvSync.format(c)
        assertTrue(text.startsWith("yumeiro-sync:1:192.168.1.23:47391:"))
        assertEquals(c, TvSync.parse(text))
        assertEquals("spaces around are fine", c, TvSync.parse("  $text\n"))
    }

    @Test fun b_badCodes() {
        val good = TvSync.format(TvSync.Code("10.0.0.5", 5000, key, "TV"))
        assertNull(TvSync.parse(null))
        assertNull(TvSync.parse("https://example.com"))
        assertNull("bad host", TvSync.parse(good.replace("10.0.0.5", "10.0.0.500")))
        assertNull("not IPv4", TvSync.parse(good.replace("10.0.0.5", "evil.example")))
        assertNull("low port", TvSync.parse(good.replace(":5000:", ":80:")))
        assertNull("short key", TvSync.parse("yumeiro-sync:1:10.0.0.5:5000:AAAA:TV"))
        assertEquals("no name → TV", "TV", TvSync.parse("yumeiro-sync:1:10.0.0.5:5000:" + TvSync.b64(key))?.name)
    }

    @Test fun c_sealOpen() {
        val msg = "hello tv".toByteArray()
        val sealed = TvSync.seal(key, msg)
        assertEquals("hello tv", String(TvSync.open(key, sealed)!!))
        val other = ByteArray(32) { 7 }
        assertNull("wrong key", TvSync.open(other, sealed))
        val tampered = sealed.copyOf().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 1).toByte() }
        assertNull("changed on the way", TvSync.open(key, tampered))
        assertNull("too short", TvSync.open(key, ByteArray(5)))
        assertTrue("a new IV each time", !TvSync.seal(key, msg).contentEquals(TvSync.seal(key, msg)))
    }

    private fun ext(k: String, on: Boolean = true) = TvSync.Ext(k, "https://r/repo.json", k, "N$k", "https://r/$k.cs3", on, false)

    @Test fun d_json() {
        val s = TvSync.State(42, "Pixel", listOf("https://r/repo.json"), listOf(ext("a"), ext("b", false)), mapOf("a/opt" to "\"x\""))
        assertEquals(s, TvSync.fromJson(TvSync.toJson(s)))
        assertNull(TvSync.fromJson("not json"))
    }

    @Test fun e_plan() {
        val s = TvSync.State(1, "P", listOf("https://r/repo.json", "https://r2/repo.json"), listOf(ext("a"), ext("b", false), ext("c")), mapOf("k" to "1", "same" to "v"))
        val p = TvSync.plan(s, installed = mapOf("a" to true, "b" to true, "old" to true, "tvOwn" to true),
            repos = listOf("https://r/repo.json"), fromPhone = setOf("old", "a"), current = mapOf("same" to "v"))
        assertEquals(listOf("https://r2/repo.json"), p.addRepos)
        assertEquals(listOf("c"), p.install.map { it.key })
        assertEquals("only what the phone gave", listOf("old"), p.remove)
        assertEquals(mapOf("b" to false), p.setEnabled)
        assertEquals(mapOf("k" to "1"), p.settings)
        val again = TvSync.plan(s, mapOf("a" to true, "b" to false, "c" to true), s.repos, setOf("a", "c"), s.settings)
        assertTrue("nothing to do the second time", again.empty)
    }

    @Test fun f_qrReadsBack() {
        val text = TvSync.format(TvSync.Code("192.168.0.10", 47391, TvSync.newKey(), "TV"))
        val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 400, 400, mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.H, EncodeHintType.MARGIN to 1))
        val px = IntArray(m.width * m.height) { i -> if (m[i % m.width, i / m.width]) 0xFF101418.toInt() else -1 }
        val read = QRCodeReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(m.width, m.height, px)))).text
        assertEquals(text, read)
        assertNotNull(TvSync.parse(read))
    }

    /** TV api34 emulator (run 51585560081): the address pick must not need a site-local one, and never the loopback. */
    @Test fun theTvAddressIsAReachableIpv4() {
        fun a(vararg b: Int) = java.net.InetAddress.getByAddress(b.map { it.toByte() }.toByteArray())
        val pick = dev.asfakul.yumeiro.sync.TvSyncLink::pickAddress
        assertEquals("192.168.1.20", pick(listOf(a(127, 0, 0, 1), a(169, 254, 3, 4), a(100, 70, 1, 2), a(192, 168, 1, 20))))
        assertEquals("100.70.1.2", pick(listOf(a(127, 0, 0, 1), a(100, 70, 1, 2))))
        assertEquals("10.0.2.15", pick(listOf(a(10, 0, 2, 15))))
        assertEquals(null, pick(listOf(a(127, 0, 0, 1), a(169, 254, 3, 4))))
    }

    /** The TV page drew its code with the Telegram-only QR helper and showed no QR (TV api34, run 51592845637). */
    @Test fun theTvCodeIsDrawnAsAQr() {
        val text = TvSync.format(TvSync.Code("10.0.2.15", 47391, key, "Android TV"))
        val m = dev.asfakul.yumeiro.online.telegram.td.TgQr.syncMatrix(text, 600)
        assertNotNull("a pairing code becomes a QR", m)
        val w = m!!.width; val h = m.height
        val px = IntArray(w * h) { i -> if (m[i % w, i / w]) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
        val read = QRCodeReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(w, h, px)))).text
        assertEquals("and reads back as the same code", text, read)
        assertNull("anything else is not drawn", dev.asfakul.yumeiro.online.telegram.td.TgQr.syncMatrix("https://example.com", 600))
        assertNull("the Telegram helper still draws Telegram links only", dev.asfakul.yumeiro.online.telegram.td.TgQr.matrix(text, 600))
    }
}
