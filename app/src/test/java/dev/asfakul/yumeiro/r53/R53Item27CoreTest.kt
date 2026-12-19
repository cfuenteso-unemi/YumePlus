/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r53

import dev.asfakul.yumeiro.cloud.CloudCrypt
import dev.asfakul.yumeiro.cloud.XChaCha
import dev.asfakul.yumeiro.cloud.CloudEntry
import dev.asfakul.yumeiro.cloud.CloudIndex
import dev.asfakul.yumeiro.cloud.CloudIndexData
import dev.asfakul.yumeiro.cloud.CloudNaming
import dev.asfakul.yumeiro.cloud.CloudPart
import dev.asfakul.yumeiro.cloud.CloudSplit
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.security.SecureRandom
import javax.crypto.Cipher

/** r53 item 27: YTG Cloud's pure parts: names, TDMP1 parts, TDENC2 encryption, the index. */
class R53Item27CoreTest {
    private fun hex(s: String) = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    private fun range(a: Int, n: Int) = ByteArray(n) { (a + it).toByte() }

    @Test fun namingTemplateDropsEmptyPiecesAndIsSafe() {
        val f = CloudNaming.Fields(title = "Frieren: Beyond/Journey's End", season = 1, episode = 3, quality = "1080p", source = "", ext = "MKV")
        assertEquals("Frieren Beyond Journey's End - S01E03 - 1080p.mkv", CloudNaming.render(CloudNaming.DEFAULT, f))
        assertEquals("Movie.mp4", CloudNaming.render("", CloudNaming.Fields(title = "Movie", ext = "mp4")))
        assertEquals("Untitled", CloudNaming.sanitize(" ... "))
    }

    @Test fun splitPlansAndTagsRoundTrip() {
        val r = CloudSplit.plan(10, part = 4)
        assertEquals(listOf(0L..3L, 4L..7L, 8L..9L), r)
        assertTrue(CloudSplit.plan(0).isEmpty())
        assertEquals(1, CloudSplit.plan(CloudSplit.MAX_OBJECT).size)
        assertEquals(2, CloudSplit.plan(CloudSplit.MAX_OBJECT + 1).size)
        val tag = CloudSplit.parse("Show.mkv\n" + CloudSplit.caption("abc123XYZ", 1, 3, 5_000_000_000))!!
        assertEquals(CloudSplit.PartTag("abc123XYZ", 1, 3, 5_000_000_000), tag)
        assertNull(CloudSplit.parse("TDMP1 abc123XYZ 4/3 10"))
        assertEquals("a.mkv.tdmp1.002of003", CloudSplit.partName("a.mkv", 1, 3))
    }

    @Test fun hchacha20MatchesTheDraftVector() {
        val sub = XChaCha.hchacha20(range(0, 32), hex("000000090000004a0000000031415927"))
        assertArrayEquals(hex("82413b4227b27bfed30e42508a877d73a0f9e4d58a74a853c12ec41326d3ecdc"), sub)
    }

    @Test fun xchachaAeadMatchesTheDraftVector() {
        val pt = "Ladies and Gentlemen of the class of '99: If I could offer you only one tip for the future, sunscreen would be it.".toByteArray()
        val ct = XChaCha.crypt(Cipher.ENCRYPT_MODE, range(0x80, 32), range(0x40, 24), pt, hex("50515253c0c1c2c3c4c5c6c7"))
        assertArrayEquals(hex("bd6d179d3e83d43b9576579493c0e939"), ct.copyOfRange(0, 16))
        assertArrayEquals(hex("c0875924c1c7987947deafd8780acf49"), ct.copyOfRange(ct.size - 16, ct.size))
        assertArrayEquals(pt, XChaCha.crypt(Cipher.DECRYPT_MODE, range(0x80, 32), range(0x40, 24), ct, hex("50515253c0c1c2c3c4c5c6c7")))
    }

    @Test fun chunksAreBoundToTheirPlaceAndHeader() {
        val h = CloudCrypt.newHeader(SecureRandom())
        val back = CloudCrypt.readHeader(h.bytes())
        assertNotNull(back)
        assertArrayEquals(h.bytes(), back!!.bytes())
        val key = ByteArray(32) { 7 }
        val c0 = CloudCrypt.sealChunk(key, h, 0, "hello".toByteArray(), last = false)
        assertArrayEquals("hello".toByteArray(), CloudCrypt.openChunk(key, h, 0, c0, last = false))
        listOf<() -> Unit>(
            { CloudCrypt.openChunk(key, h, 1, c0, last = false) }, // moved
            { CloudCrypt.openChunk(key, h, 0, c0, last = true) }, // cut off
            { CloudCrypt.openChunk(key, h, 0, c0.also { it[0] = (it[0] + 1).toByte() }, last = false) }, // changed
        ).forEach { runCatching(it).onSuccess { fail("a tampered chunk was accepted") } }
        assertNull(CloudCrypt.readHeader(ByteArray(CloudCrypt.HEADER)))
    }

    @Test fun sizesRoundTrip() {
        for (n in listOf(0L, 1L, CloudCrypt.CHUNK.toLong(), CloudCrypt.CHUNK + 1L, 5L * CloudCrypt.CHUNK + 17)) {
            assertEquals(n, CloudCrypt.plainSize(CloudCrypt.encryptedSize(n)).coerceAtLeast(0))
        }
    }

    @Test fun indexFoldersRenameDeleteAndInsights() {
        fun e(id: String, folder: String, size: Long, name: String = id, at: Long = 0) =
            CloudEntry(id, name, folder, 1, listOf(CloudPart(1, size = size)), size, addedAt = at)
        var d = CloudIndex.Rules.add(CloudIndexData(), e("a", "Anime/Frieren", 10, at = 1))
        d = CloudIndex.Rules.add(d, e("b", "Anime", 30, at = 2))
        d = CloudIndex.Rules.add(d, e("c", "", 30, name = "b", at = 3))
        assertEquals(listOf("Anime", "Anime/Frieren"), d.folders)
        val (subs, files) = CloudIndex.Rules.listing(d, "Anime")
        assertEquals(listOf("Anime/Frieren"), subs); assertEquals(listOf("b"), files.map { it.id })
        d = CloudIndex.Rules.renameFolder(d, "Anime", "Shows")
        assertEquals(listOf("Shows", "Shows/Frieren"), d.folders)
        assertEquals("Shows/Frieren", d.entries.first { it.id == "a" }.folder)
        d = CloudIndex.Rules.deleteFolder(d, "Shows/Frieren")
        assertEquals(listOf("Shows"), d.folders)
        assertEquals("Shows", d.entries.first { it.id == "a" }.folder)
        val i = CloudIndex.Rules.insights(d)
        assertEquals(70, i.used); assertEquals(3, i.count)
        assertEquals(listOf("c", "b", "a"), i.recent.map { it.id })
        assertEquals(1, i.duplicates.size)
    }
}
