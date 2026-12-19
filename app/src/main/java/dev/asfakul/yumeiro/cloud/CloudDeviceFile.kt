/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.cloud

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream

/**
 * r62 new 11: a file the person picked on the device (Storage Access Framework, any provider) as the source of a
 * YTG Cloud upload. Nothing is copied whole: each part's byte range is read straight from the provider into the
 * part file in the app's cache, which is deleted once Telegram has it (the same transient part as a link upload).
 */
object CloudDeviceFile {
    /** What the provider says about a picked file. [size] < 0 = unknown. */
    data class Info(val uri: Uri, val name: String, val size: Long, val mime: String?)

    fun info(context: Context, uri: Uri): Info {
        var name = ""
        var size = -1L
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 && !c.isNull(it) }?.let { name = c.getString(it).orEmpty() }
                    c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 && !c.isNull(it) }?.let { size = c.getLong(it) }
                }
            }
        }
        // Some providers leave SIZE empty; the descriptor knows it for a real file.
        if (size < 0) size = runCatching { context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } }.getOrNull() ?: -1L
        val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull()
        return Info(uri, name.ifBlank { uri.lastPathSegment?.substringAfterLast('/').orEmpty().ifBlank { "file" } }, size, mime)
    }

    /** Keeps read access across restarts (the queue retries after a reboot); false when the provider can't. */
    fun keep(context: Context, uri: Uri): Boolean = runCatching {
        context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION); true
    }.getOrDefault(false)

    /** Gives the grant back once the upload is done or deleted (Android keeps a limited number per app). */
    fun release(context: Context, uri: Uri) {
        runCatching { context.contentResolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }

    /** Bytes [range] of [uri] into [out]. A seekable descriptor jumps to the start; a stream provider skips to it. */
    fun slice(context: Context, uri: Uri, range: LongRange, out: File): File {
        val len = range.last - range.first + 1
        val pfd = runCatching { context.contentResolver.openFileDescriptor(uri, "r") }.getOrNull()
        if (pfd != null && pfd.use { seekCopy(it, range.first, out, len) }) return out
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException("The file can't be read any more")
        input.use { skipExactly(it, range.first); copy(it, out, len) }
        return out
    }

    /** [len] bytes from [start] of a seekable descriptor into [out]; false (nothing written) when it can't seek. */
    private fun seekCopy(d: android.os.ParcelFileDescriptor, start: Long, out: File, len: Long): Boolean =
        FileInputStream(d.fileDescriptor).use { input ->
            val seeked = runCatching { input.channel.position(start); true }.getOrDefault(false)
            if (seeked) copy(input, out, len)
            seeked
        }

    private fun skipExactly(input: InputStream, n: Long) {
        var left = n
        val buf = ByteArray(1 shl 16)
        while (left > 0) {
            val s = input.skip(left)
            if (s > 0) { left -= s; continue }
            // skip() may return 0 without the end; read to move on.
            val r = input.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
            if (r < 0) throw IOException("The file is shorter than it was")
            left -= r
        }
    }

    private fun copy(input: InputStream, out: File, len: Long) {
        out.outputStream().buffered(1 shl 16).use { dst ->
            val buf = ByteArray(1 shl 16)
            var left = len
            while (left > 0) {
                val n = input.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                if (n < 0) throw IOException("The file is shorter than it was")
                dst.write(buf, 0, n); left -= n
            }
        }
    }

    /**
     * Pure rule: the size of each Telegram part for a [total]-byte device file. One part (up to [max], the account's
     * per-file limit) when the cache has room for it next to [margin]; else parts of [small] bytes, so a full phone
     * still uploads. Null when not even one small part fits.
     */
    fun partSize(total: Long, free: Long, max: Long, small: Long, margin: Long = 64L * 1024 * 1024): Long? {
        val whole = minOf(total.coerceAtLeast(1), max)
        if (free < 0 || free >= whole + margin) return max
        val s = minOf(small, max)
        return if (free >= minOf(total, s) + margin) s else null
    }

    /** r62: a device file keeps its own extension (any 1–8 letters or digits, none when it has none). Pure. */
    internal fun ext(name: String): String =
        name.substringAfterLast('.', "").takeIf { it.length in 1..8 && it.all(Char::isLetterOrDigit) && it.length < name.length - 1 }?.lowercase().orEmpty()

    /** r62: a typed name for a device file keeps the picked file's extension ("Holiday" for a.mkv → "Holiday.mkv"). Pure. */
    internal fun withOwnExt(typed: String, original: String): String {
        val e = ext(original)
        return if (e.isEmpty() || ext(typed).equals(e, true)) typed else "$typed.$e"
    }
}
