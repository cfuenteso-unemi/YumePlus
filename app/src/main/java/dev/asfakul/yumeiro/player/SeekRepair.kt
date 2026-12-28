/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.player

import android.content.Context
import android.net.Uri
import android.os.StatFs
import android.provider.OpenableColumns
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import dev.asfakul.yumeiro.online.download.MediaMux
import dev.asfakul.yumeiro.stream.StreamMediaFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * R29 (seek bug): makes a video on the device seekable when the player reports it can't jump in it.
 *
 * A file without a seek index (fMP4 fragments saved from HLS/DASH before R29, an MPEG-TS file whose clock restarts,
 * Matroska without Cues) plays from the start only: the player used to refuse every jump. Here it is rewritten once,
 * losslessly ([MediaMux.remux], stream copy, no re-encoding), while it keeps playing:
 *
 * - a file in Yumeiro's own folders (downloads) is replaced in place, so it is fixed for good;
 * - any other file (gallery, another app's content:// link) is never modified: the indexed copy goes to the cache
 *   ([MAX_CACHED] newest kept) and [redirectFor] makes the player use it, also after a restart ([restore]).
 *
 * Network streams never come here (their bytes aren't ours to rewrite); see VideoPlayerModal.seekPlayer.
 */
@OptIn(UnstableApi::class)
object SeekRepair {
    const val MAX_CACHED = 2
    private const val MARGIN = 64L * 1024 * 1024

    private val redirects = ConcurrentHashMap<String, String>()
    private val locks = ConcurrentHashMap<String, Mutex>()

    /** The indexed copy the player should open instead of [uri], if one was made. */
    fun redirectFor(uri: String): String? = redirects[uri]

    fun isLocal(uri: String): Boolean = uri.isNotBlank() && !StreamMediaFactory.isNetworkUri(uri)

    internal fun fileOf(uri: String): File? = when {
        uri.startsWith("file://") -> Uri.parse(uri).path?.let(::File)
        uri.startsWith("/") -> File(uri)
        else -> null
    }

    /** True when [file] is inside the app's own storage, the only place a file may be rewritten in place. */
    internal fun isOwned(context: Context, file: File): Boolean {
        val path = runCatching { file.canonicalPath }.getOrNull() ?: return false
        return ownedRoots(context).any { r -> path.startsWith(r + File.separator) }
    }

    // r62 item 28a: the app's storage roots resolved once (PlayerWarmup does it off the main thread); before, every
    // video opened did four canonicalPath lookups (disk) on the main thread while the player was being built.
    @Volatile private var roots: List<String>? = null

    internal fun ownedRoots(context: Context): List<String> = roots ?: listOfNotNull(
        context.filesDir, context.cacheDir, context.getExternalFilesDir(null)?.parentFile, context.externalCacheDir,
    ).mapNotNull { r -> runCatching { r.canonicalPath }.getOrNull() }.also { roots = it }

    private fun dir(context: Context) = File(context.cacheDir, "seekable").apply { mkdirs() }

    /** Key of this exact file version: the same name with another size or date is another file. */
    private fun key(context: Context, uri: String): String? {
        val (size, stamp) = fileOf(uri)?.let { f -> if (!f.isFile) return null; f.length() to f.lastModified() }
            ?: runCatching {
                context.contentResolver.query(Uri.parse(uri), arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getLong(0) to 0L else null
                }
            }.getOrNull() ?: return null
        val d = MessageDigest.getInstance("SHA-256").digest("$uri|$size|$stamp".toByteArray())
        return d.joinToString("") { "%02x".format(it) }.take(24)
    }

    /** Re-attaches an indexed copy made in an earlier session (cheap: one stat or one content query). */
    fun restore(context: Context, uri: String) {
        if (!isLocal(uri) || redirects.containsKey(uri)) return
        fileOf(uri)?.let { f -> if (isOwned(context, f)) return } // owned files were fixed in place
        val k = key(context, uri) ?: return
        val f = File(dir(context), "$k.mp4")
        if (f.isFile && f.length() > 0) { redirects[uri] = f.absolutePath; f.setLastModified(System.currentTimeMillis()) }
    }

    /** What [repair] did: the uri to play now and whether the original file itself was fixed. */
    data class Outcome(val playUri: String, val inPlace: Boolean)

    /**
     * Rewrites the media at [uri] with a seek index. Runs on IO; [onProgress] gets 0..1. Throws [IOException] with a
     * user-readable message when it can't (no space, a codec MP4 can't hold, unreadable file).
     */
    suspend fun repair(context: Context, uri: String, onProgress: (Float) -> Unit = {}): Outcome = withContext(Dispatchers.IO) {
        require(isLocal(uri)) { "Only files on this device can be repaired" }
        locks.getOrPut(uri) { Mutex() }.withLock {
            redirects[uri]?.let { return@withLock Outcome(it, false) }
            val app = context.applicationContext
            val src = fileOf(uri)
            val inPlace = src != null && src.isFile && isOwned(app, src) && src.canWrite()
            val target = if (inPlace) File(src!!.parentFile, src.name + ".seekfix")
                else File(dir(app), (key(app, uri) ?: throw IOException("Can't read this file")) + ".mp4")
            val size = src?.length() ?: runCatching {
                app.contentResolver.query(Uri.parse(uri), arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c -> if (c.moveToFirst()) c.getLong(0) else 0L }
            }.getOrNull() ?: 0L
            val free = runCatching { StatFs(target.parentFile!!.absolutePath).availableBytes }.getOrDefault(-1L)
            if (free in 0 until size + MARGIN) throw IOException("Not enough free space to make this video skippable")
            val tmp = File(target.parentFile, target.name + ".part")
            try {
                // r72 item 42: a joined TS whose program changes partway (silent intro, other encoder) is made one
                // program first, so the rewrite keeps its sound. Only Yumeiro's own files are changed.
                if (inPlace) dev.asfakul.yumeiro.online.download.TsRuns.unifyInPlace(src!!)
                if (src != null) MediaMux.remux(src.name, { it.setDataSource(src.absolutePath) }, null, tmp, onProgress = onProgress)
                else MediaMux.remux(uri.substringAfterLast('/'), { it.setDataSource(Uri.parse(uri), 0) }, DefaultDataSource.Factory(app), tmp, onProgress = onProgress)
            } catch (t: Throwable) { tmp.delete(); throw t }
            if (inPlace) {
                // Rename over the original: the player still holding the old file keeps reading it until reloaded.
                if (!tmp.renameTo(src!!)) { tmp.copyTo(src, overwrite = true); tmp.delete() }
                Outcome(uri, true)
            } else {
                if (!tmp.renameTo(target)) { tmp.copyTo(target, overwrite = true); tmp.delete() }
                redirects[uri] = target.absolutePath
                trim(app, keep = target)
                Outcome(target.absolutePath, false)
            }
        }
    }

    private fun trim(context: Context, keep: File) {
        val files = dir(context).listFiles { f -> f.isFile && f.name.endsWith(".mp4") }?.sortedByDescending { it.lastModified() } ?: return
        files.filter { it != keep }.drop(MAX_CACHED - 1).forEach { old ->
            redirects.entries.removeIf { it.value == old.absolutePath }
            old.delete()
        }
    }
}
