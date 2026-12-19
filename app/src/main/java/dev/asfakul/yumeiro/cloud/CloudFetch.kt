/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.cloud

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile

/** r53 item 27 (2, 3): the bytes of one YTG Cloud part — a slice of a saved file, or byte ranges of a direct link. */
internal object CloudFetch {
    fun slice(file: File, range: LongRange, out: File): File {
        RandomAccessFile(file, "r").use { src ->
            src.seek(range.first)
            out.outputStream().buffered(1 shl 16).use { dst -> copyExactly({ b, n -> src.read(b, 0, n) }, { b, n -> dst.write(b, 0, n) }, range.last - range.first + 1, "File ended early") }
        }
        return out
    }

    /** Fetches [range] of the [link] into [out] over [conns] parallel ranged requests. */
    suspend fun fetch(http: OkHttpClient, link: CloudUpload.Link, range: LongRange, out: File, conns: Int) = withContext(Dispatchers.IO) {
        val len = range.last - range.first + 1
        RandomAccessFile(out, "rw").use { it.setLength(len) }
        val step = (len + conns - 1) / conns
        (0 until conns).mapNotNull { c -> (c * step).takeIf { it < len }?.let { a -> a until minOf(len, a + step) } }.map { sub ->
            async { fetchRange(http, link, (range.first + sub.first)..(range.first + sub.last), out, sub.first) }
        }.awaitAll()
    }

    /** Bytes [span] of the link, written into [out] from [at]. */
    private fun fetchRange(http: OkHttpClient, link: CloudUpload.Link, span: LongRange, out: File, at: Long) {
        val req = Request.Builder().url(link.url).apply { link.headers.forEach { (k, v) -> header(k, v) } }.header("Range", "bytes=${span.first}-${span.last}").build()
        http.newCall(req).execute().use { r ->
            val body = r.body?.takeIf { r.code == 206 } ?: throw IOException("Server answered HTTP ${r.code}")
            RandomAccessFile(out, "rw").use { raf ->
                raf.seek(at)
                body.byteStream().use { input -> copy(input, raf, span.last - span.first + 1) }
            }
        }
    }

    private fun copy(input: InputStream, raf: RandomAccessFile, len: Long) =
        copyExactly({ b, n -> input.read(b, 0, n) }, { b, n -> raf.write(b, 0, n) }, len, "Connection closed early")

    /** Copies exactly [len] bytes; throws [IOException] ([early]) when the source ends first. */
    private inline fun copyExactly(read: (ByteArray, Int) -> Int, write: (ByteArray, Int) -> Unit, len: Long, early: String) {
        val buf = ByteArray(1 shl 16)
        var left = len
        while (left > 0) {
            val n = read(buf, minOf(buf.size.toLong(), left).toInt())
            if (n < 0) throw IOException(early)
            write(buf, n); left -= n
        }
    }

    /** The total size when [url] serves byte ranges (206 with a Content-Range); null when it doesn't. */
    fun rangeTotal(http: OkHttpClient, url: String, headers: Map<String, String>): Long? = runCatching {
        val req = Request.Builder().url(url).apply { headers.forEach { (k, v) -> header(k, v) } }.header("Range", "bytes=0-0").build()
        http.newCall(req).execute().use { r -> if (r.code == 206) r.header("Content-Range")?.substringAfterLast('/')?.toLongOrNull() else null }
    }.getOrNull()
}
