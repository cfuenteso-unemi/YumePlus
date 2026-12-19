/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.video

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.ui.components.AppMessages
import java.io.File

/**
 * r55 item 21 (owner: "access to ... screenshot"): saves the frame on screen to Pictures/Yumeiro. The picture is copied
 * from the video surface itself (TextureView bitmap, or PixelCopy of a SurfaceView), so the controls are never in it.
 * A protected (DRM) surface copies as a black frame; that is reported instead of saving a black picture.
 * Android 10+ needs no permission (MediaStore); on Android 9 the picture goes to the public Pictures folder when the
 * storage permission is already granted, else to the app's own Pictures folder (still indexed by the gallery).
 */
object PlayerScreenshot {
    /** The video surface view of the player on screen (set by its AndroidView, cleared on release). */
    class Holder { var view: View? = null }

    const val FOLDER = "Yumeiro"

    fun take(context: Context, view: View?, title: String) {
        when {
            view == null || view.width <= 0 || view.height <= 0 -> failed(context)
            view is TextureView -> runCatching { view.bitmap }.getOrNull()?.let { handle(context, it, title) } ?: failed(context)
            view is SurfaceView -> copySurface(context, view, title)
            else -> failed(context)
        }
    }

    private fun failed(context: Context) =
        AppMessages.error(context, tr(R.string.player_screenshot_failed, "Couldn't take a screenshot"))

    private fun copySurface(context: Context, view: SurfaceView, title: String) {
        val frame = view.holder.surfaceFrame
        val w = frame.width().takeIf { it > 0 } ?: view.width
        val h = frame.height().takeIf { it > 0 } ?: view.height
        val bmp = runCatching { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888) }.getOrNull()
        if (bmp == null) { failed(context); return }
        runCatching {
            PixelCopy.request(view, bmp, { result ->
                when (result) {
                    PixelCopy.SUCCESS -> handle(context, bmp, title)
                    // A secure (DRM) surface refuses the copy.
                    PixelCopy.ERROR_SOURCE_INVALID, PixelCopy.ERROR_SOURCE_NO_DATA -> protectedFrame(context)
                    else -> failed(context)
                }
            }, Handler(Looper.getMainLooper()))
        }.onFailure { failed(context) }
    }

    private fun protectedFrame(context: Context) =
        AppMessages.error(context, tr(R.string.player_screenshot_protected, "This video is protected, so it can't be captured"))

    private fun handle(context: Context, bmp: Bitmap, title: String) {
        val app = context.applicationContext
        if (isBlankFrame(samplePixels(bmp))) { bmp.recycle(); protectedFrame(context); return }
        val name = fileName(title, System.currentTimeMillis())
        Thread({
            val where = runCatching { ScreenshotStore.save(app, bmp, name) }.getOrNull()
            bmp.recycle()
            Handler(Looper.getMainLooper()).post {
                if (where != null) AppMessages.success(context, tr(R.string.player_screenshot_saved, "Screenshot saved to %1\$s", where))
                else failed(context)
            }
        }, "yumeiro-screenshot").start()
    }

    /** A 16 x 9 grid of pixels across the frame (enough to tell a black frame from a dark scene). */
    private fun samplePixels(bmp: Bitmap): IntArray {
        val out = IntArray(16 * 9)
        var i = 0
        for (y in 0 until 9) for (x in 0 until 16) {
            out[i++] = bmp.getPixel(((x + 0.5f) * bmp.width / 16f).toInt().coerceIn(0, bmp.width - 1), ((y + 0.5f) * bmp.height / 9f).toInt().coerceIn(0, bmp.height - 1))
        }
        return out
    }

    /** True when every sampled pixel is (almost) black or fully transparent: what a protected surface copies as. Pure. */
    fun isBlankFrame(argb: IntArray): Boolean = argb.all { p ->
        val a = p ushr 24 and 0xFF
        val r = p shr 16 and 0xFF
        val g = p shr 8 and 0xFF
        val b = p and 0xFF
        a == 0 || maxOf(r, g, b) <= 6
    }

    /** Anything but letters, digits, dot, underscore and dash (compiled once; see RegexWarmup). */
    private val UNSAFE_NAME = Regex("[^\\p{L}\\p{N}._-]+")

    /** "Show name - Ep 3" at [now] → "Show_name_-_Ep_3_20261217-081500.jpg" (safe on every file system). Pure. */
    fun fileName(title: String, now: Long): String {
        val base = title.replace(UNSAFE_NAME, "_").trim('_', '.').take(60).ifBlank { "Yumeiro" }
        val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US).format(java.util.Date(now))
        return "${base}_$stamp.jpg"
    }
}

/** r55 item 21: writes the screenshot JPEG (MediaStore on Android 10+, a Pictures folder on Android 9). */
private object ScreenshotStore {
    private const val FOLDER = PlayerScreenshot.FOLDER

    /** Writes the JPEG; returns the folder shown to the user, or null. Throws on I/O errors (the caller catches). */
    fun save(app: Context, bmp: Bitmap, name: String): String? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) saveToMediaStore(app, bmp, name) else saveToFolder(app, bmp, name)

    private fun saveToMediaStore(app: Context, bmp: Bitmap, name: String): String? {
        val resolver = app.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/" + FOLDER)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
        val ok = uri != null && runCatching {
            resolver.openOutputStream(uri)?.use { bmp.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) } == true
        }.getOrDefault(false)
        if (uri == null || !ok) {
            if (uri != null) runCatching { resolver.delete(uri, null, null) }
            return null
        }
        resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        return Environment.DIRECTORY_PICTURES + "/" + FOLDER
    }

    /** Android 9: the public Pictures folder when storage is already granted, else the app's own Pictures folder. */
    private fun saveToFolder(app: Context, bmp: Bitmap, name: String): String? {
        val granted = app.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) == android.content.pm.PackageManager.PERMISSION_GRANTED
        @Suppress("DEPRECATION")
        val root = if (granted) Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES) else app.getExternalFilesDir(Environment.DIRECTORY_PICTURES)
        val dir = root?.let { File(it, FOLDER) }?.takeIf { it.exists() || it.mkdirs() }
        val file = dir?.let { File(it, name) }
        val ok = file != null && file.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it) }
        if (dir == null || file == null || !ok) return null
        android.media.MediaScannerConnection.scanFile(app, arrayOf(file.absolutePath), arrayOf("image/jpeg"), null)
        return if (granted) Environment.DIRECTORY_PICTURES + "/" + FOLDER else dir.absolutePath
    }

    private const val JPEG_QUALITY = 92
}

/**
 * r55 item 21: the controls' scrim. Dark only behind the top bar and the seek row; the middle of the picture stays clear
 * (each glass circle carries its own wash), so the overlay blends with the video instead of dimming all of it.
 */
object PlayerScrim {
    const val TOP = 0.60f
    const val BOTTOM = 0.72f
    val brush = Brush.verticalGradient(
        0f to Color.Black.copy(alpha = TOP),
        0.26f to Color.Transparent,
        0.60f to Color.Transparent,
        1f to Color.Black.copy(alpha = BOTTOM),
    )
}
