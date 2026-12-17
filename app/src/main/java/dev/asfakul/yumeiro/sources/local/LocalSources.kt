/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.local

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import androidx.core.content.edit
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.manga.MangaProvider
import dev.asfakul.yumeiro.storage.StorageRoot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object LocalSources {
    private const val TAG = "LocalSources"
    private const val PREFS = "local_sources"
    private const val MANGA_TREE = "manga_tree"
    private const val ANIME_TREE = "anime_tree"

    data class State(
        val mangaTree: String? = null,
        val animeTree: String? = null,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    @Volatile private var loaded = false
    private val refreshScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Synchronized
    fun ensureLoaded(context: Context) {
        if (loaded) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _state.value = State(
            mangaTree = prefs.getString(MANGA_TREE, null),
            animeTree = prefs.getString(ANIME_TREE, null),
        )
        loaded = true
    }

    fun start(context: Context) {
        val app = context.applicationContext
        ensureLoaded(app)
        val configured = _state.value
        refreshScope.launch {
            val root = StorageRoot.rootUri(app)
            val manga = configured.mangaTree?.let { uri -> LocalMangaProvider(app, Uri.parse(uri)) }
                ?: root?.let { tree -> StorageRoot.folderUri(app, "local")?.let { LocalMangaProvider(app, tree, it) } }
            SourceHub.publishManga(BRIDGE, listOfNotNull(manga))
            val anime = configured.animeTree?.let { uri -> LocalAnimeProvider(app, Uri.parse(uri)) }
                ?: root?.let { tree -> StorageRoot.folderUri(app, "localanime")?.let { LocalAnimeProvider(app, tree, it) } }
            SourceHub.publishVideo(BRIDGE, SourceHub.Ecosystem.LOCAL, listOfNotNull(anime))
        }
    }

    fun setFolder(context: Context, media: Media, tree: Uri) {
        val app = context.applicationContext
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
        app.contentResolver.takePersistableUriPermission(tree, flags)
        ensureLoaded(app)
        val key = if (media == Media.MANGA) MANGA_TREE else ANIME_TREE
        val previous = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(key, null)
        if (previous != null && previous != tree.toString()) {
            runCatching {
                app.contentResolver.releasePersistableUriPermission(Uri.parse(previous), flags)
            }.onFailure { Log.w(TAG, "Couldn't release previous $media folder grant", it) }
        }
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString(key, tree.toString()) }
        _state.value = if (media == Media.MANGA) _state.value.copy(mangaTree = tree.toString())
        else _state.value.copy(animeTree = tree.toString())
        start(app)
    }

    fun clearFolder(context: Context, media: Media) {
        val app = context.applicationContext
        ensureLoaded(app)
        val key = if (media == Media.MANGA) MANGA_TREE else ANIME_TREE
        val previous = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(key, null)
        if (previous != null) {
            runCatching {
                app.contentResolver.releasePersistableUriPermission(
                    Uri.parse(previous),
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }.onFailure { Log.w(TAG, "Couldn't release $media folder grant", it) }
        }
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { remove(key) }
        _state.value = if (media == Media.MANGA) _state.value.copy(mangaTree = null)
        else _state.value.copy(animeTree = null)
        start(app)
    }

    enum class Media { MANGA, ANIME }

    private const val BRIDGE = "local-files"
}

internal object LocalMediaRules {
    private val IMAGE_EXTENSIONS = setOf("avif", "bmp", "gif", "jpeg", "jpg", "png", "webp")
    private val VIDEO_EXTENSIONS = setOf("avi", "m4v", "mkv", "mov", "mp4", "mpeg", "mpg", "ts", "webm")
    private val ARCHIVE_EXTENSIONS = setOf("cbz", "zip")

    fun extension(name: String): String = name.substringAfterLast('.', "").lowercase()
    fun isImage(name: String, mime: String? = null): Boolean =
        mime?.startsWith("image/", ignoreCase = true) == true || extension(name) in IMAGE_EXTENSIONS

    fun isVideo(name: String, mime: String? = null): Boolean =
        mime?.startsWith("video/", ignoreCase = true) == true || extension(name) in VIDEO_EXTENSIONS

    fun isArchive(name: String): Boolean = extension(name) in ARCHIVE_EXTENSIONS
    fun withoutExtension(name: String): String = name.substringBeforeLast('.', name)
}

internal object LocalTree {
    data class Entry(
        val uri: Uri,
        val name: String,
        val directory: Boolean,
        val mime: String?,
        val modified: Long,
    )

    fun children(context: Context, tree: Uri, parent: Uri = tree): List<Entry> {
        val parentId = if (parent == tree) DocumentsContract.getTreeDocumentId(tree)
        else DocumentsContract.getDocumentId(parent)
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId)
        val columns = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        val result = ArrayList<Entry>()
        context.contentResolver.query(childrenUri, columns, null, null, null)?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val modifiedColumn = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
            while (cursor.moveToNext()) {
                val id = cursor.getString(idColumn) ?: continue
                val mime = cursor.getString(mimeColumn)
                result += Entry(
                    uri = DocumentsContract.buildDocumentUriUsingTree(tree, id),
                    name = cursor.getString(nameColumn).orEmpty(),
                    directory = mime == DocumentsContract.Document.MIME_TYPE_DIR,
                    mime = mime,
                    modified = if (modifiedColumn >= 0) cursor.getLong(modifiedColumn) else 0L,
                )
            }
        } ?: error("No se pudo leer la carpeta local. Vuelve a seleccionarla.")
        return result
    }

    fun find(context: Context, tree: Uri, uri: Uri): Entry {
        val id = DocumentsContract.getDocumentId(uri)
        val documentUri = DocumentsContract.buildDocumentUriUsingTree(tree, id)
        val columns = arrayOf(
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        context.contentResolver.query(documentUri, columns, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val name = cursor.getString(0).orEmpty()
                val mime = cursor.getString(1)
                val modifiedColumn = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                val modified = if (modifiedColumn >= 0) cursor.getLong(modifiedColumn) else 0L
                return Entry(documentUri, name, mime == DocumentsContract.Document.MIME_TYPE_DIR, mime, modified)
            }
        }
        error("El elemento local ya no está disponible.")
    }

    fun images(context: Context, tree: Uri, parent: Uri): List<Entry> =
        children(context, tree, parent)
            .filter { !it.directory && LocalMediaRules.isImage(it.name, it.mime) }
            .sortedWith(NAME_ORDER)

    fun videos(context: Context, tree: Uri, parent: Uri, depth: Int = 0): List<Entry> {
        if (depth > 4) return emptyList()
        return children(context, tree, parent).flatMap { entry ->
            when {
                entry.directory -> videos(context, tree, entry.uri, depth + 1)
                LocalMediaRules.isVideo(entry.name, entry.mime) -> listOf(entry)
                else -> emptyList()
            }
        }.sortedWith(NAME_ORDER)
    }

    fun compareNames(left: String, right: String): Int = NAME_ORDER.compare(
        Entry(Uri.EMPTY, left, false, null, 0),
        Entry(Uri.EMPTY, right, false, null, 0),
    )

    private val DIGITS = Regex("""\d+""")
    private val NAME_ORDER = Comparator<Entry> { left, right ->
        naturalName(left.name).compareTo(naturalName(right.name))
    }

    private fun naturalName(value: String): String =
        DIGITS.replace(value.lowercase(java.util.Locale.ROOT)) { it.value.padStart(10, '0') }
}
