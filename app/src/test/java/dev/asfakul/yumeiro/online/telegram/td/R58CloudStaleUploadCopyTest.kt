/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.telegram.td

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/**
 * r58, live YTG Cloud run 50114709355 (d, f, g): a file this device just saved to Telegram kept TDLib's local copy
 * pointing at the upload's temp part (cache/ytg_cloud_up/<set>/pN), which the upload deletes when it is done.
 * TDLib still said "completed", so reading the file back opened a missing path (ENOENT) and the local link ended early
 * ("unexpected end of stream"). The source must drop that stale copy once and fetch the file from Telegram.
 */
class R58CloudStaleUploadCopyTest {
    private val size = 300_000L

    private fun done(path: String) = tdObject("file") {
        put("id", 9); put("size", size); put("expected_size", size)
        put("local", tdObject("localFile") {
            put("path", path); put("is_downloading_active", false); put("is_downloading_completed", true)
            put("download_offset", 0); put("downloaded_prefix_size", size); put("can_be_downloaded", true)
        })
    } as JsonObject

    @Test fun aDeletedUploadCopyIsFetchedFromTelegramInstead() {
        val gone = File(System.getProperty("java.io.tmpdir"), "ytg_cloud_up_gone/e0").apply { delete() }
        val bytes = ByteArray(size.toInt()) { (it % 241).toByte() }
        val fetched = File.createTempFile("tgfetched", ".bin").apply { writeBytes(bytes); deleteOnExit() }
        val td = FakeTd { req ->
            val extra = "@extra" to req["@extra"]!!
            when (req.type()) {
                "deleteFile" -> listOf(JsonObject(tdObject("ok") {} as JsonObject + extra))
                "downloadFile" -> listOf(JsonObject(done(fetched.path) + extra))
                else -> listOf(JsonObject(tdObject("error") { put("code", 400); put("message", "no") } as JsonObject + extra))
            }
        }
        val client = TdHub(td, pollSeconds = 0.02).newClient()
        client.remember(done(gone.path), authoritative = true)
        val src = TdFileSource(client, 9, size, "video/mp4", waitMs = 5_000)
        val out = ByteArray(size.toInt())
        var pos = 0
        while (pos < out.size) { val n = src.read(pos.toLong(), out, pos, out.size - pos); if (n <= 0) break; pos += n }
        assertEquals("whole file read", size.toInt(), pos)
        assertArrayEquals(bytes, out)
        assertEquals("stale copy dropped once", 1, td.sent.count { it.type() == "deleteFile" })
    }
}
