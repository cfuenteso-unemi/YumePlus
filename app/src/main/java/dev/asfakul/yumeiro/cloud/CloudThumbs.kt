/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.cloud

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import dev.asfakul.yumeiro.profiles.Profiles
import java.io.File

/** r53 item 27 (5, 8): a video's duration, size and a small picture for the YTG Cloud browser (kept on the phone). */
object CloudThumbs {
    data class Facts(val durationSec: Int = 0, val width: Int = 0, val height: Int = 0)

    fun file(context: Context, id: String): File = File(Profiles.file(context, "ytg_cloud_thumbs").apply { mkdirs() }, id.filter { it.isLetterOrDigit() || it == '@' } + ".jpg")

    /** Reads [video]'s facts and saves its picture; empty facts for anything that isn't a readable video. */
    fun facts(context: Context, video: File, id: String): Facts = runCatching {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(video.absolutePath)
            read(context, r, id)
        } finally {
            r.release()
        }
    }.getOrDefault(Facts())

    private fun read(context: Context, r: MediaMetadataRetriever, id: String): Facts {
        val ms = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        val w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
        val h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
        if (w > 0) r.getFrameAtTime(minOf(ms * 1000 / 10, 60_000_000L))?.let { save(it, file(context, id)) }
        return Facts((ms / 1000).toInt(), w, h)
    }

    /** r55: [video]'s facts read over HTTP(S) (a streamed upload whose first part didn't hold them); empty when it can't. */
    fun factsUrl(context: Context, url: String, headers: Map<String, String>, id: String): Facts = runCatching {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(url, headers)
            read(context, r, id)
        } finally {
            r.release()
        }
    }.getOrDefault(Facts())

    /** The saved picture as Telegram's thumbnail (JPEG, at most 320 px a side, under 200 KB); null when there is none. */
    fun telegramThumb(pic: File): CloudTd.Thumb? {
        if (!pic.isFile || pic.length() !in 1..MAX_THUMB_BYTES) return null
        val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(pic.absolutePath, o)
        return if (o.outWidth in 1..SIDE && o.outHeight in 1..SIDE) CloudTd.Thumb(pic.absolutePath, o.outWidth, o.outHeight) else null
    }

    /** r55: [w] x [h] scaled to fit a [SIDE] square (Telegram refuses a bigger thumbnail; a portrait one was 320 x 568). Pure. */
    fun fit(w: Int, h: Int): Pair<Int, Int> {
        if (w <= 0 || h <= 0) return 1 to 1
        val scale = minOf(1f, SIDE.toFloat() / maxOf(w, h))
        return (w * scale).toInt().coerceAtLeast(1) to (h * scale).toInt().coerceAtLeast(1)
    }

    private const val SIDE = 320
    private const val MAX_THUMB_BYTES = 200L * 1024

    private fun save(bmp: Bitmap, out: File) {
        val (w, h) = fit(bmp.width, bmp.height)
        val small = if (w != bmp.width || h != bmp.height) Bitmap.createScaledBitmap(bmp, w, h, true) else bmp
        out.outputStream().use { small.compress(Bitmap.CompressFormat.JPEG, 80, it) }
        if (small !== bmp) small.recycle()
        bmp.recycle()
    }
}
