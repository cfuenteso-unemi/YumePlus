/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.download

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import java.io.File
import java.io.InputStream

/**
 * r73 item 52 (StreamLah #39): where saved files go on the phone, sorted the way a person looks for them:
 * `<Root>/<Anime | Shows | Movies | Manga | Novels>/<Title>/<file>`.
 *
 * The root is the phone's `Movies/Yumeiro` (as before), or a folder the person picks in Settings › Downloads
 * (internal storage or a memory card, through Android's folder picker; the permission is kept across restarts).
 * What lands there:
 *  - videos saved as Permanent (the ones that already got a copy on the phone); Offline downloads stay in the app's
 *    own folder, where the auto-delete timer looks after them;
 *  - manga chapters (one `.cbz` per chapter) and novel chapters (one `.html` per chapter) when a folder is picked;
 *    the reader keeps reading its own copy, so a moved or deleted file never breaks reading.
 * Songs and YouTube downloads keep their places (Music/Yumeiro is what the music library reads).
 * The naming rules are pure (unit tested); [write] does the disk work, off the main thread.
 */
object DownloadFolders {
    private const val TAG = "DownloadFolders"

    enum class Category(val folder: String) { ANIME("Anime"), SHOWS("Shows"), MOVIES("Movies"), MANGA("Manga"), NOVELS("Novels") }

    private val ANIME_TYPES = setOf("anime", "anime movie", "animemovie", "ova")
    private val MOVIE_TYPES = setOf("movie", "anime movie", "animemovie", "documentary")

    /**
     * A video's category from the title's type (CloudStream's TvType label, as saved on the download) and whether it
     * is an episode. Anime films go to Anime with the series (that's where a person looks for them).
     */
    fun categoryOf(type: String?, episode: Boolean): Category {
        val t = type?.trim()?.lowercase().orEmpty()
        return when {
            t in ANIME_TYPES -> Category.ANIME
            t in MOVIE_TYPES -> Category.MOVIES
            episode -> Category.SHOWS
            t.isNotEmpty() -> Category.SHOWS
            else -> Category.MOVIES
        }
    }

    fun categoryOf(item: OnlineDownloads.Item): Category =
        categoryOf(item.category, item.kind == OnlineDownloads.Kind.EPISODE || !item.episodeLabel.isNullOrBlank())

    /** The title's folder name: the title itself, made safe for every file system (FAT on memory cards too). */
    fun titleFolder(title: String): String = DownloadNaming.clean(title, 70)

    /** `Anime/One Piece` (no root, no slashes at the ends). */
    fun relative(category: Category, title: String): String = category.folder + "/" + titleFolder(title)

    /** A video's file name in its folder; a dubbed / other-version copy says so, so Sub and Dub never collide. */
    fun videoName(displayName: String, version: String?): String {
        val v = version?.trim()?.takeIf { it.isNotBlank() && !it.equals("Original", true) && !it.equals("Default", true) } ?: return displayName
        val ext = displayName.substringAfterLast('.', "")
        val stem = if (ext.isEmpty()) displayName else displayName.substringBeforeLast('.')
        if (stem.endsWith("($v)", true)) return displayName
        val named = "$stem (${DownloadNaming.clean(v, 20)})"
        return if (ext.isEmpty()) named else "$named.$ext"
    }

    /** A chapter's file name: `0012 - Chapter name.cbz` (the number keeps them in order in any file manager). */
    fun chapterName(number: Float, index: Int, name: String, ext: String): String {
        val n = if (number >= 0f) number else (index + 1).toFloat()
        val num = if (n == n.toInt().toFloat()) String.format(java.util.Locale.ROOT, "%04d", n.toInt())
        else String.format(java.util.Locale.ROOT, "%06.1f", n)
        val clean = name.trim().takeIf { it.isNotBlank() }?.let { " - " + DownloadNaming.clean(it, 80) }.orEmpty()
        return "$num$clean.$ext"
    }

    // region The picked folder

    /** The picked folder (a document tree), or null for the phone's Movies/Yumeiro. */
    fun root(context: Context): Uri? {
        DownloadSettings.init(context)
        return DownloadSettings.folderUri.value.takeIf { it.isNotBlank() }?.let(Uri::parse)
    }

    /** Keeps the permission for [tree] (picked with ACTION_OPEN_DOCUMENT_TREE) and makes it the root. */
    fun choose(context: Context, tree: Uri): Boolean = runCatching {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        context.contentResolver.takePersistableUriPermission(tree, flags)
        val old = root(context)
        DownloadSettings.setFolderUri(context, tree.toString())
        if (old != null && old != tree) runCatching { context.contentResolver.releasePersistableUriPermission(old, flags) }
        true
    }.onFailure { Log.w(TAG, "choose", it) }.getOrDefault(false)

    /** Back to the phone's Movies/Yumeiro. */
    fun reset(context: Context) {
        root(context)?.let { u -> runCatching { context.contentResolver.releasePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) } }
        DownloadSettings.setFolderUri(context, "")
    }

    /** True while the picked folder can still be written (the card is in, the permission was not taken back). */
    fun usable(context: Context, tree: Uri? = root(context)): Boolean = tree != null &&
        context.contentResolver.persistedUriPermissions.any { it.uri == tree && it.isWritePermission } &&
        runCatching { treeDoc(tree); true }.getOrDefault(false)

    /** "Internal storage/Yumeiro" style label of the picked folder (or null). */
    fun label(context: Context): String? = root(context)?.let { u ->
        runCatching {
            val id = DocumentsContract.getTreeDocumentId(u)
            val vol = id.substringBefore(':'); val path = id.substringAfter(':', "")
            val where = if (vol.equals("primary", true)) "Internal storage" else "Memory card"
            if (path.isBlank()) where else "$where/$path"
        }.getOrNull()
    }

    private fun treeDoc(tree: Uri): Uri = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))

    /** The child named [name] of [parent] (a document in [tree]), or null. */
    private fun child(context: Context, tree: Uri, parent: Uri, name: String): Pair<Uri, Boolean>? {
        val kids = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getDocumentId(parent))
        context.contentResolver.query(kids, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE), null, null, null)?.use { c ->
            while (c.moveToNext()) if (c.getString(1) == name) {
                return DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0)) to (c.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR)
            }
        }
        return null
    }

    private fun dir(context: Context, tree: Uri, parent: Uri, name: String): Uri =
        child(context, tree, parent, name)?.takeIf { it.second }?.first
            ?: DocumentsContract.createDocument(context.contentResolver, parent, DocumentsContract.Document.MIME_TYPE_DIR, name)
            ?: throw java.io.IOException("Couldn't make the folder $name")

    /**
     * Writes [source] as `<picked folder>/<category>/<title>/<name>`; an existing file of that name is replaced.
     * Returns the new file's Uri, or null when no folder is picked or it can't be written (the caller keeps its
     * old place then). Off the main thread.
     */
    fun write(context: Context, category: Category, title: String, name: String, mime: String, source: () -> InputStream): Uri? {
        val tree = root(context) ?: return null
        if (!usable(context, tree)) { Log.w(TAG, "the picked folder can't be written now"); return null }
        var made: Uri? = null
        return try {
            val r = context.contentResolver
            val cat = dir(context, tree, treeDoc(tree), category.folder)
            val t = dir(context, tree, cat, titleFolder(title))
            child(context, tree, t, name)?.let { (u, isDir) -> if (!isDir) DocumentsContract.deleteDocument(r, u) }
            val m = DocumentsContract.createDocument(r, t, mime, name) ?: throw java.io.IOException("Couldn't make $name")
            made = m
            r.openOutputStream(m, "w")?.use { os -> source().use { it.copyTo(os, 256 * 1024) } } ?: throw java.io.IOException("No output stream")
            m
        } catch (t: Throwable) {
            Log.w(TAG, "write $name", t)
            made?.let { u -> runCatching { DocumentsContract.deleteDocument(context.contentResolver, u) } }
            null
        }
    }

    fun write(context: Context, category: Category, title: String, name: String, mime: String, file: File): Uri? =
        write(context, category, title, name, mime) { file.inputStream() }

    /** Deletes a saved copy, whether MediaStore's (Movies/Yumeiro) or the picked folder's. */
    fun delete(context: Context, uri: Uri): Boolean = runCatching {
        if (DocumentsContract.isDocumentUri(context, uri)) DocumentsContract.deleteDocument(context.contentResolver, uri)
        else context.contentResolver.delete(uri, null, null) > 0
    }.getOrDefault(false)

    // endregion
}
