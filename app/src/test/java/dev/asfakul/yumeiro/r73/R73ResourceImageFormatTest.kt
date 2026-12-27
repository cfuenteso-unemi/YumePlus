/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r73

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Weekly run 51632555911, job "weekly-upgrade / upgrade": the release build stopped at mergeMobileReleaseResources
 * ("brand_refract.png: AAPT: error: file failed to compile") because the file was a JPEG with a .png name. Debug
 * builds skip PNG crunching, so only a release build showed it. Every image resource must be what its name says.
 */
class R73ResourceImageFormatTest {
    private fun kind(h: ByteArray): String = when {
        h.size >= 8 && h[0] == 0x89.toByte() && String(h, 1, 3, Charsets.US_ASCII) == "PNG" -> "png"
        h.size >= 3 && h[0] == 0xFF.toByte() && h[1] == 0xD8.toByte() && h[2] == 0xFF.toByte() -> "jpg"
        h.size >= 12 && String(h, 0, 4, Charsets.US_ASCII) == "RIFF" && String(h, 8, 4, Charsets.US_ASCII) == "WEBP" -> "webp"
        h.size >= 3 && String(h, 0, 3, Charsets.US_ASCII) == "GIF" -> "gif"
        else -> "?"
    }

    @Test fun everyImageResourceMatchesItsExtension() {
        val src = listOf(File("src"), File("app/src")).first { it.isDirectory }
        val images = src.walkTopDown()
            .filter { it.isFile && it.parentFile?.parentFile?.name == "res" && it.extension.lowercase() in setOf("png", "jpg", "jpeg", "webp", "gif") }
            .toList()
        assertTrue("found the resources (${src.absolutePath})", images.size > 10)
        val wrong = images.mapNotNull { f ->
            val ext = f.extension.lowercase().let { if (it == "jpeg") "jpg" else it }
            val head = f.inputStream().use { s -> ByteArray(12).also { s.read(it) } }
            val k = kind(head)
            // A 9-patch is a PNG too; anything else must match its name.
            if (k == ext) null else "${f.path} is $k"
        }
        assertTrue("image resources whose contents don't match the name: $wrong", wrong.isEmpty())
    }
}
