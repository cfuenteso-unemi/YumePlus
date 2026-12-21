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
import dev.asfakul.yumeiro.sources.novel.NovelSources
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
    private const val NOVEL_TREE = "novel_tree"
    private const val MANGA_FILES = "manga_files"

    data class State(
        val mangaTree: String? = null,
        val animeTree: String? = null,
        val novelTree: String? = null,
        val mangaFiles: Set<String> = emptySet(),
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    @Volatile private var loaded = false
    private val refreshScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val publishLock = Any()

    @Synchronized
    fun ensureLoaded(context: Context) {
        if (loaded) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _state.value = State(
            mangaTree = prefs.getString(MANGA_TREE, null),
            animeTree = prefs.getString(ANIME_TREE, null),
            novelTree = prefs.getString(NOVEL_TREE, null),
            mangaFiles = prefs.getStringSet(MANGA_FILES, emptySet()).orEmpty().toSet(),
        )
        loaded = true
    }

    fun start(context: Context) {
        val app = context.applicationContext
        if (!loaded) ensureLoaded(app)
        refreshScope.launch { synchronized(publishLock) { publish(app) } }
    }

    private fun publish(app: Context) {
        val configured = _state.value
        val root = StorageRoot.rootUri(app)
        fun folder(selected: String?, path: String): Pair<Uri, Uri>? {
            selected?.let { return Uri.parse(it).let { tree -> tree to tree } }
            val tree = root ?: return null
            return runCatching { StorageRoot.folderUri(app, path)?.let { tree to it } }
                .onFailure { Log.w(TAG, "Couldn't open local folder $path", it) }.getOrNull()
        }

        val mangaFolder = folder(configured.mangaTree, "local")
        val manga = if (mangaFolder != null || configured.mangaFiles.isNotEmpty()) {
            LocalMangaProvider(app, mangaFolder?.first, mangaFolder?.second, configured.mangaFiles.map(Uri::parse))
        } else null
        SourceHub.publishManga(BRIDGE, listOfNotNull(manga))

        val anime = folder(configured.animeTree, "localanime")?.let { (tree, directory) ->
            LocalAnimeProvider(app, tree, directory)
        }
        SourceHub.publishVideo(BRIDGE, SourceHub.Ecosystem.LOCAL, listOfNotNull(anime))

        val novel = folder(configured.novelTree, "localnovel")?.let { (tree, directory) ->
            LocalNovelProvider.plugin to LocalNovelProvider(app, tree, directory)
        }
        NovelSources.publishExternal(BRIDGE, listOfNotNull(novel))
    }

    @Synchronized
    fun setFolder(context: Context, media: Media, tree: Uri) {
        val app = context.applicationContext
        ensureLoaded(app)
        app.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        updateFolder(app, media, tree.toString())
    }

    @Synchronized
    fun clearFolder(context: Context, media: Media) {
        val app = context.applicationContext
        ensureLoaded(app)
        updateFolder(app, media, null)
    }

    private fun updateFolder(app: Context, media: Media, value: String?) {
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val previous = prefs.getString(media.key, null)
        prefs.edit { putString(media.key, value) }
        _state.value = when (media) {
            Media.MANGA -> _state.value.copy(mangaTree = value)
            Media.ANIME -> _state.value.copy(animeTree = value)
            Media.NOVEL -> _state.value.copy(novelTree = value)
        }
        if (previous != null && previous != value) {
            val uri = Uri.parse(previous)
            if (!usesFolderGrant(app, uri) && StorageRoot.rootUri(app) != uri) releaseReadGrant(app, uri)
        }
        start(app)
    }

    @Synchronized
    fun addMangaFiles(context: Context, uris: List<Uri>) {
        val app = context.applicationContext
        ensureLoaded(app)
        val current = _state.value.mangaFiles
        val existing = app.contentResolver.persistedUriPermissions.filter { it.isReadPermission }.map { it.uri }.toSet()
        val selected = uris.distinct().filter { it.toString() !in current || it !in existing }
        if (selected.isEmpty()) return
        selected.forEach { uri ->
            val entry = LocalTree.document(app, uri)
            require(LocalMediaRules.isMangaFile(entry)) {
                "Formato de manga incompatible: ${entry.name}. Elige imágenes, ZIP o CBZ."
            }
        }

        val acquired = mutableListOf<Uri>()
        try {
            selected.forEach { uri ->
                if (uri !in existing) {
                    app.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    acquired += uri
                }
            }
        } catch (error: Exception) {
            acquired.forEach { releaseReadGrant(app, it) }
            throw error
        }
        val files = current + selected.map(Uri::toString)
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putStringSet(MANGA_FILES, files) }
        _state.value = _state.value.copy(mangaFiles = files)
        start(app)
    }

    internal fun usesFolderGrant(context: Context, uri: Uri): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return Media.entries.any { prefs.getString(it.key, null) == uri.toString() }
    }

    private fun releaseReadGrant(context: Context, uri: Uri) {
        runCatching {
            context.contentResolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }.onFailure { Log.w(TAG, "Couldn't release local read grant", it) }
    }

    enum class Media(internal val key: String) { MANGA(MANGA_TREE), ANIME(ANIME_TREE), NOVEL(NOVEL_TREE) }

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
    fun isMangaFile(entry: LocalTree.Entry): Boolean =
        !entry.directory && (isArchive(entry.name) || extension(entry.name) in IMAGE_EXTENSIONS ||
            (extension(entry.name).isEmpty() && isImage(entry.name, entry.mime)))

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
        return document(context, DocumentsContract.buildDocumentUriUsingTree(tree, id))
    }

    fun document(context: Context, documentUri: Uri): Entry {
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
