/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r75

import dev.asfakul.yumeiro.sources.ecosystem.HikariManifest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * r75 bundle parity: the real Hikari "Anime" file lists its provider classes as a JSON array and carries the
 * CloudStream plugins its bridge runs. Before, [HikariManifest.classes] read mainClass only as one string, so the file
 * could never load. A single class still works; the packed `.cs3` files are still refused until the user accepted
 * the file on the review sheet. These files carry no classes.dex, so the scanner refuses them while unreviewed
 * ("No code found"); manifest reading is checked on the reviewed path, the real files on device
 * (R75BundleParityDeviceTest, GroupR28HikariDeviceTest).
 */
class HikariBundleTest {
    private fun hiki(manifest: String, cs3: Boolean = false): File = File.createTempFile("r75", ".hiki").apply {
        deleteOnExit()
        ZipOutputStream(outputStream()).use { z ->
            z.putNextEntry(ZipEntry("manifest.json")); z.write(manifest.toByteArray()); z.closeEntry()
            if (cs3) { z.putNextEntry(ZipEntry("cs3/anime/AniKoto.cs3")); z.write(byteArrayOf(1, 2, 3)); z.closeEntry() }
        }
    }

    @Test fun oneClassStillReads() {
        assertEquals(listOf("com.hikari.ext.providers.AniChanProvider"), HikariManifest.classes(hiki("""{"name":"AniChan","mainClass":"com.hikari.ext.providers.AniChanProvider"}"""), reviewed = true))
    }

    @Test fun reviewedBundleGivesEveryClass() {
        val f = hiki("""{"name":"Anime","mainClass":["com.hikari.ext.providers.AnimeAniKoto"," com.hikari.ext.providers.AnimeAnikage ","","com.hikari.ext.providers.AnimeAniKoto"]}""", cs3 = true)
        assertEquals(listOf("com.hikari.ext.providers.AnimeAniKoto", "com.hikari.ext.providers.AnimeAnikage"), HikariManifest.classes(f, reviewed = true))
    }

    @Test fun unreviewedBundleIsStillRefused() {
        val f = hiki("""{"name":"Anime","mainClass":["com.hikari.ext.providers.AnimeAniKoto"]}""", cs3 = true)
        val e = runCatching { HikariManifest.classes(f) }.exceptionOrNull()
        assertTrue("${e?.message}", e?.message.orEmpty().let { "Blocked by the extension check" in it || "bundles CloudStream plugins" in it })
    }

    @Test fun emptyMainClassIsRefused() {
        val e = runCatching { HikariManifest.classes(hiki("""{"name":"x","mainClass":[]}"""), reviewed = true) }.exceptionOrNull()
        assertTrue("${e?.message}", e?.message.orEmpty().contains("no mainClass"))
    }
}
