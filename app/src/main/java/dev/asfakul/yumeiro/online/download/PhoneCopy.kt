/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.download

import android.content.Context
import android.net.Uri
import android.util.Log
import java.io.File

/**
 * r46 Q2 (owner: "permanent means it must be saved and show in the user's gallery and file manager"): a Permanent
 * download is copied to the phone's shared Movies/Yumeiro/<series> (songs: Music/Yumeiro) through MediaStore, so
 * Gallery, Files and other players see it; the app copy is removed once the copy is complete, so space is not used
 * twice. Subtitles and intro / outro times stay next to where the file was in the app folder and still play with it.
 * Offline downloads stay in the app's own folder (the auto-delete timer's), as before. Private (vault) downloads never
 * leave the app.
 */
object PhoneCopy {
    private const val TAG = "PhoneCopy"

    /** Pure: [item] should get a phone copy now (Permanent, finished file present, not private, not copied yet). */
    internal fun wanted(item: OnlineDownloads.Item, fileExists: Boolean): Boolean =
        item.keep && !item.hidden && item.publicUri == null && item.fileName.isNotBlank() && fileExists

    /**
     * Pure: the sub folder under Movies/Yumeiro. r73 item 52 (StreamLah #39): `/<Anime | Shows | Movies>/<Title>`, the
     * folder named after the title ([DownloadFolders]); YouTube items and songs keep their old place.
     */
    internal fun subFolder(item: OnlineDownloads.Item): String = when {
        !byTitle(item) -> ""
        else -> "/" + DownloadFolders.relative(DownloadFolders.categoryOf(item), item.title.ifBlank { item.folder })
    }

    /** r73 item 52: videos from extensions and links are sorted by title; YouTube and songs are not. */
    internal fun byTitle(item: OnlineDownloads.Item): Boolean =
        item.kind != OnlineDownloads.Kind.YT_VIDEO && item.kind != OnlineDownloads.Kind.YT_AUDIO && !item.toMusic

    /** Pure: the name shown in the gallery (YouTube and link files carry "-<id>" in the app; it is dropped). */
    internal fun displayName(item: OnlineDownloads.Item, fileName: String): String {
        val ext = fileName.substringAfterLast('.', "")
        val stem = fileName.substringBeforeLast('.')
        val clean = when (item.kind) {
            OnlineDownloads.Kind.EPISODE -> stem
            else -> stem.substringBeforeLast('-').ifBlank { stem }
        }
        return if (ext.isBlank()) clean else "$clean.$ext"
    }

    /** Pure: the MIME type MediaStore files it under. */
    internal fun mimeOf(item: OnlineDownloads.Item, fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return when (item.kind) {
            OnlineDownloads.Kind.YT_AUDIO -> YtDownloads.mimeOf(item.container ?: ext, true)
            OnlineDownloads.Kind.YT_VIDEO -> YtDownloads.mimeOf(item.container ?: ext, false)
            else -> YtDownloads.linkMime(ext)
        }
    }

    /**
     * Copies [item]'s finished file to the phone when [wanted]; returns the public Uri (null = not needed or it
     * failed, and the app copy stays and keeps playing). Off the main thread (a full file copy).
     */
    fun ensure(context: Context, item: OnlineDownloads.Item, file: File = OnlineDownloads.fileOf(context, item)): Uri? {
        if (!wanted(item, file.isFile && file.length() > 0)) return null
        val music = item.kind == OnlineDownloads.Kind.YT_AUDIO
        // r73 item 52: the folder picked in Settings › Downloads first (<folder>/<category>/<title>/), else Movies/Yumeiro.
        val picked = if (byTitle(item) && DownloadFolders.root(context) != null) DownloadFolders.write(context, DownloadFolders.categoryOf(item),
            item.title.ifBlank { item.folder }, DownloadFolders.videoName(displayName(item, file.name), item.version), mimeOf(item, file.name), file) else null
        val uri = picked ?: YtDownloads.publish(context, file, DownloadFolders.videoName(displayName(item, file.name), item.version), mimeOf(item, file.name), music, item.profile, subFolder(item))
            ?: return null.also { Log.w(TAG, "phone copy failed for ${item.id}; the app copy stays") }
        // The list is saved before the app copy goes, so a crash in between never loses the download.
        OnlineDownloads.replace(item.id) { it.copy(publicUri = uri.toString()) }
        file.delete()
        return uri
    }

    /** Every finished Permanent download still only in the app (pinned earlier, or before r46) gets its phone copy. */
    fun sweep(context: Context): Int {
        OnlineDownloads.ensureLoaded(context)
        return OnlineDownloads.allItems().filter { it.status == OnlineDownloads.Status.DONE }
            .count { runCatching { ensure(context, it) != null }.getOrDefault(false) }
    }
}
