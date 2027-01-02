/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.storage

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.util.Log
import androidx.core.content.edit
import dev.asfakul.yumeiro.BuildConfig
import dev.asfakul.yumeiro.sources.local.LocalSources
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

object StorageRoot {
    private const val TAG = "StorageRoot"
    private const val PREFS = "storage_root"
    private const val TREE_URI = "tree_uri"
    private const val PROMPTED_VERSION = "prompted_version"
    private val layout = listOf(
        "autobackup",
        "downloads",
        "downloads/anime",
        "downloads/streaming",
        "downloads/music",
        "downloads/manga",
        "downloads/novels",
        "local",
        "localanime",
        "localnovel",
        "logs",
        "cache",
    )

    data class State(val treeUri: String? = null, val fileRoot: String? = null)

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    private val _configurationRequested = MutableStateFlow(false)
    val configurationRequested: StateFlow<Boolean> = _configurationRequested.asStateFlow()

    fun refresh(context: Context) {
        val app = context.applicationContext
        val tree = storedTree(app)
        _state.value = State(tree?.toString(), tree?.let { fileRoot(app, it)?.absolutePath })
    }

    fun rootUri(context: Context): Uri? = storedTree(context.applicationContext)

    fun folderUri(context: Context, relativePath: String): Uri? {
        val app = context.applicationContext
        val tree = storedTree(app) ?: return null
        var parent = rootDocumentUri(tree)
        relativePath.split('/').filter(String::isNotBlank).forEach { segment ->
            requireSafeSegment(segment)
            parent = findDirectory(app, tree, parent, segment) ?: return null
        }
        return parent
    }

    fun folderFile(context: Context, relativePath: String): File? {
        val app = context.applicationContext
        val tree = storedTree(app) ?: return null
        val root = fileRoot(app, tree) ?: return null
        val segments = relativePath.split('/').filter(String::isNotBlank)
        segments.forEach(::requireSafeSegment)
        return File(root, segments.joinToString(File.separator)).apply {
            mkdirs()
            if (segments.firstOrNull() == "cache") protectCache(root)
        }
    }

    fun offlineFolder(context: Context, media: String, profile: String): File? =
        folderFile(context, "downloads/$media/$profile")?.takeIf { it.isDirectory && it.canWrite() }

    internal fun existingOfflineFolder(context: Context, media: String, profile: String): File? {
        requireSafeSegment(media)
        requireSafeSegment(profile)
        val tree = storedTree(context) ?: return null
        return fileRoot(context, tree)?.let { File(it, "downloads/$media/$profile") }?.takeIf { it.isDirectory }
    }

    internal const val CACHE_ASSETS = "assets"
    internal const val CACHE_VIDEO = "video"

    internal fun dataCacheFolder(context: Context): File? =
        folderFile(context, "cache")?.takeIf { it.isDirectory && it.canRead() && it.canWrite() }

    /** Rebuildable disk caches that can live in the selected folder. */
    fun cacheFile(context: Context, name: String): File {
        requireSafeSegment(name)
        val app = context.applicationContext
        val root = folderFile(app, "cache/$CACHE_ASSETS")?.takeIf { it.isDirectory && it.canRead() && it.canWrite() }
            ?: app.cacheDir
        return File(root, name)
    }

    fun displayPath(context: Context): String? {
        val app = context.applicationContext
        val tree = storedTree(app) ?: return null
        return fileRoot(app, tree)?.absolutePath ?: displayName(app, tree)
    }

    fun hasAllFilesAccess(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager()

    fun shouldPrompt(context: Context, version: String = BuildConfig.VERSION_NAME): Boolean {
        val app = context.applicationContext
        val tree = storedTree(app)
        if (tree != null && fileRoot(app, tree) != null) return false
        if (tree != null && Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        return app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(PROMPTED_VERSION, null) != version
    }

    fun requestConfiguration() {
        _configurationRequested.value = true
    }

    fun dismissPrompt(context: Context, version: String = BuildConfig.VERSION_NAME) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit { putString(PROMPTED_VERSION, version) }
        _configurationRequested.value = false
    }

    @Synchronized
    fun select(context: Context, uri: Uri) {
        val app = context.applicationContext
        require(uri.scheme == "content" && uri.authority == EXTERNAL_STORAGE_AUTHORITY) {
            "Elige una carpeta del almacenamiento interno o de una tarjeta SD."
        }
        val id = DocumentsContract.getTreeDocumentId(uri)
        require(id.substringAfter(':', "").isNotBlank()) {
            "Elige una carpeta dentro del almacenamiento, no la raíz completa."
        }
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { app.contentResolver.takePersistableUriPermission(uri, flags) }
            .onFailure { AppLog.storage(app, "error de permiso", "$uri $it") }.getOrThrow()
        AppLog.storage(app, "permiso persistente", "lectura/escritura $uri")
        val previous = storedTree(app)
        try {
            layout.forEach { ensureSafDirectory(app, uri, it) }
            ensureNoMediaFile(app, uri)
            if (previous != null && previous != uri) {
                val oldRoot = fileRoot(app, previous)
                val newRoot = fileRoot(app, uri)
                if (oldRoot != null && newRoot != null) {
                    StorageMigration.copyPreviousDownloads(oldRoot, newRoot)
                    AppLog.storage(app, "migración de descargas", "$oldRoot → $newRoot")
                }
            }
            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString(TREE_URI, uri.toString()) }
            refresh(app)
            if (previous != null && previous != uri) releaseGrant(app, previous)
        } catch (error: Exception) {
            AppLog.storage(app, "error de raíz", "$uri $error")
            if (previous != uri) releaseGrant(app, uri)
            throw error
        }
        LocalSources.start(app)
    }

    /** forkbycarl REPAIR-LOG: the download folders (anime, streaming, music, manga, novels…) that do not exist in the selected tree. */
    fun missingDownloadFolders(context: Context): List<String> {
        val app = context.applicationContext
        val tree = storedTree(app) ?: return emptyList()
        return layout.filter { it == "downloads" || it.startsWith("downloads/") }
            .filter { runCatching { folderUri(app, it) == null }.getOrDefault(true) }
    }

    fun repairDownloadFolders(context: Context) {
        val app = context.applicationContext
        val tree = storedTree(app) ?: error("Selecciona una carpeta para las descargas.")
        check(app.contentResolver.persistedUriPermissions.any { it.uri == tree && it.isReadPermission && it.isWritePermission }) {
            "Android retiró el acceso a la carpeta seleccionada. Vuelve a elegirla."
        }
        synchronized(safDirectoryLock) {
            layout.filter { it == "downloads" || it.startsWith("downloads/") }
                .forEach { ensureSafDirectory(app, tree, it) }
        }
        refresh(app)
    }

    fun activate(context: Context): File? {
        val app = context.applicationContext
        val tree = storedTree(app) ?: return null
        val root = fileRoot(app, tree) ?: return null
        layout.forEach {
            val directory = File(root, it.replace('/', File.separatorChar))
            check(directory.isDirectory || directory.mkdirs()) { "No se pudo crear ${directory.absolutePath}." }
        }
        protectCache(root)
        val noMedia = File(root, "downloads/.nomedia")
        check(noMedia.exists() || noMedia.createNewFile()) { "No se pudo crear .nomedia en descargas." }
        refresh(app)
        return root
    }

    fun customAccessSettingsIntent(context: Context): Intent =
        Intent(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION
            } else {
                android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION
            },
            Uri.parse("package:${context.packageName}"),
        )

    private fun storedTree(context: Context): Uri? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(TREE_URI, null)?.let(Uri::parse)

    private fun fileRoot(context: Context, tree: Uri): File? {
        if (tree.authority != EXTERNAL_STORAGE_AUTHORITY) return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) return null
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val documentId = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull() ?: return null
        val split = documentId.indexOf(':')
        if (split <= 0) return null
        val volume = documentId.substring(0, split)
        val relative = documentId.substring(split + 1)
        if (relative.isBlank()) return null
        return runCatching {
            val volumeRoot = if (volume.equals("primary", true)) {
                Environment.getExternalStorageDirectory()
            } else {
                File("/storage", volume)
            }.canonicalFile
            val resolved = File(volumeRoot, relative).canonicalFile
            val prefix = volumeRoot.path.trimEnd(File.separatorChar) + File.separator
            if (!resolved.path.startsWith(prefix, ignoreCase = true)) return null
            val segments = resolved.path.split(File.separatorChar)
            if (segments.zipWithNext().any { (parent, child) ->
                    parent.equals("Android", ignoreCase = true) &&
                        (child.equals("data", ignoreCase = true) || child.equals("obb", ignoreCase = true))
                }
            ) return null
            resolved.takeIf { it.isDirectory || it.mkdirs() }
        }.getOrNull()
    }

    private fun ensureSafDirectory(context: Context, tree: Uri, relativePath: String): Uri {
        var parent = rootDocumentUri(tree)
        relativePath.split('/').forEach { segment ->
            requireSafeSegment(segment)
            parent = findDirectory(context, tree, parent, segment)
                ?: DocumentsContract.createDocument(
                    context.contentResolver,
                    parent,
                    DocumentsContract.Document.MIME_TYPE_DIR,
                    segment,
                )?.let { created ->
                    DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getDocumentId(created))
                }
                ?: error("No se pudo crear la carpeta $segment.")
            if (segment == "cache" && relativePath.substringBefore('/') == "cache") {
                runCatching { ensureMarker(context, tree, parent) }
                    .onFailure { Log.w("StorageRoot", "cache/.nomedia", it) }
            }
        }
        return parent
    }

    private val safDirectoryLock = Any()
    private val safWriteLocks = Array(32) { Any() }

    /** Publishes a complete document in the selected tree. Repeated saves reuse the same final name. */
    private val activeDownloadGrants = mutableMapOf<Uri, Int>()

    private fun <T> withDownloadGrant(context: Context, tree: Uri, write: () -> T): T {
        synchronized(this) {
            check(storedTree(context) == tree) { "La carpeta de descargas cambió antes de publicar." }
            activeDownloadGrants[tree] = (activeDownloadGrants[tree] ?: 0) + 1
        }
        try {
            return write()
        } finally {
            synchronized(this) {
                val remaining = activeDownloadGrants.getValue(tree) - 1
                if (remaining == 0) {
                    activeDownloadGrants.remove(tree)
                    if (storedTree(context) != tree) releaseGrant(context, tree)
                } else {
                    activeDownloadGrants[tree] = remaining
                }
            }
        }
    }

    internal fun writeDownloadDocument(
        context: Context,
        tree: Uri,
        folder: String,
        name: String,
        mime: String,
        alternateName: String? = null,
        matches: ((Uri) -> Boolean)? = null,
        reuse: ((Uri) -> Boolean)? = matches,
        write: (java.io.OutputStream) -> Unit,
    ): Uri = withDownloadGrant(context, tree) {
        requireSafeSegment(name)
        AppLog.storage(context, "publicando", "$tree/$folder/$name")
        val parent = synchronized(safDirectoryLock) { ensureSafDirectory(context, tree, folder) }
        val lock = safWriteLocks[("$parent/$name".hashCode() and Int.MAX_VALUE) % safWriteLocks.size]
        synchronized(lock) {
            val existing = findDirectory(context, tree, parent, name, directory = false)
            if (existing != null && reuse?.invoke(existing) == true) return@synchronized existing
            check(existing == null || alternateName != null) { "Ya existe un documento sin verificar: $name" }
            val destination = if (existing == null) name else checkNotNull(alternateName)
            requireSafeSegment(destination)
            if (destination != name) {
                findDirectory(context, tree, parent, destination, directory = false)?.let {
                    check(reuse?.invoke(it) == true) { "Ya existe otro archivo llamado $destination" }
                    return@synchronized it
                }
            }
            val resolver = context.contentResolver
            val temporary = checkNotNull(DocumentsContract.createDocument(
                resolver, parent, mime, ".pending-${java.util.UUID.randomUUID()}",
            )) { "Could not create a document in the download folder" }
            var published = false
            try {
                checkNotNull(resolver.openOutputStream(temporary, "w")).use(write)
                if (matches != null) check(matches(temporary)) { "Incomplete temporary document" }
                checkNotNull(DocumentsContract.renameDocument(resolver, temporary, destination)) {
                    "Could not publish the finished download"
                }.also {
                    if (matches != null && !matches(it)) {
                        runCatching { DocumentsContract.deleteDocument(resolver, it) }
                        error("Incomplete published document")
                    }
                    published = true
                    AppLog.storage(context, "publicado", "$folder/$destination uri=$it")
                }
            } finally {
                if (!published) runCatching { DocumentsContract.deleteDocument(resolver, temporary) }
            }
        }
    }

    /** Only derived data. A missing or revoked tree must never interrupt a title load. */
    internal fun mirrorTitle(context: Context, folder: String, identity: String, mime: String, bytes: ByteArray): Boolean {
        if (!dev.asfakul.yumeiro.cache.DataCache.Settings.enabled || bytes.size > 2 * 1024 * 1024) return false
        return runCatching {
            val tree = storedTree(context) ?: return false
            val profile = dev.asfakul.yumeiro.profiles.Profiles.currentId(context)
            val name = dev.asfakul.yumeiro.library.TitleArt.hash("$profile|$identity") +
                if (mime == "application/json") ".json" else ".png"
            withDownloadGrant(context, tree) {
                val parent = synchronized(safDirectoryLock) { ensureSafDirectory(context, tree, "cache/$folder") }
                val resolver = context.contentResolver
                synchronized(safWriteLocks[(name.hashCode() and Int.MAX_VALUE) % safWriteLocks.size]) {
                    val uri = findDirectory(context, tree, parent, name, directory = false)
                        ?: checkNotNull(DocumentsContract.createDocument(resolver, parent, mime, name))
                    checkNotNull(resolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
                }
            }
        }.onFailure { Log.w("StorageRoot", "cache/$folder", it) }
            .isSuccess
    }

    internal fun readMirror(context: Context, folder: String, identity: String, image: Boolean = false): ByteArray? {
        if (!dev.asfakul.yumeiro.cache.DataCache.Settings.enabled) return null
        return runCatching {
            val tree = storedTree(context) ?: return null
            val profile = dev.asfakul.yumeiro.profiles.Profiles.currentId(context)
            val name = dev.asfakul.yumeiro.library.TitleArt.hash("$profile|$identity") + if (image) ".png" else ".json"
            withDownloadGrant(context, tree) {
                val parent = synchronized(safDirectoryLock) { ensureSafDirectory(context, tree, "cache/$folder") }
                synchronized(safWriteLocks[(name.hashCode() and Int.MAX_VALUE) % safWriteLocks.size]) {
                    val uri = findDirectory(context, tree, parent, name, directory = false) ?: return@synchronized null
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        val output = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        while (output.size() <= 2097152) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            output.write(buffer, 0, n)
                        }
                        output.toByteArray().takeIf { it.size in 1..2097152 }
                    }
                }
            }
        }.getOrNull()
    }
    private fun findDirectory(context: Context, tree: Uri, parent: Uri, name: String, directory: Boolean = true): Uri? {
        val parentId = if (parent == tree || parent == rootDocumentUri(tree)) {
            DocumentsContract.getTreeDocumentId(tree)
        } else {
            DocumentsContract.getDocumentId(parent)
        }
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId)
        val columns = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )
        context.contentResolver.query(children, columns, null, null, null)?.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val typeColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
            while (cursor.moveToNext()) {
                if (cursor.getString(nameColumn) == name &&
                    (cursor.getString(typeColumn) == DocumentsContract.Document.MIME_TYPE_DIR) == directory
                ) {
                    return DocumentsContract.buildDocumentUriUsingTree(tree, cursor.getString(idColumn))
                }
            }
        } ?: error("No se pudo leer la carpeta seleccionada.")
        return null
    }

    private fun protectCache(root: File) {
        runCatching {
            val marker = File(root, "cache/.nomedia")
            if (!marker.exists()) marker.createNewFile()
        }.onFailure { Log.w("StorageRoot", "cache/.nomedia", it) }
    }

    internal fun ensureCacheMarker(context: Context) {
        runCatching {
            val tree = storedTree(context) ?: return
            synchronized(safDirectoryLock) { ensureSafDirectory(context, tree, "cache") }
        }.onFailure { Log.w("StorageRoot", "cache/.nomedia", it) }
    }

    private fun ensureNoMediaFile(context: Context, tree: Uri) {
        val downloads = ensureSafDirectory(context, tree, "downloads")
        ensureMarker(context, tree, downloads)
    }

    private fun ensureMarker(context: Context, tree: Uri, downloads: Uri) {
        val parentId = DocumentsContract.getDocumentId(downloads)
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId)
        context.contentResolver.query(
            children,
            arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { cursor ->
            val nameColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            while (cursor.moveToNext()) if (cursor.getString(nameColumn) == ".nomedia") return
        } ?: error("No se pudo leer la carpeta de descargas.")
        DocumentsContract.createDocument(context.contentResolver, downloads, "application/octet-stream", ".nomedia")
            ?: error("No se pudo crear .nomedia en descargas.")
    }

    private fun rootDocumentUri(tree: Uri): Uri =
        DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))

    private fun displayName(context: Context, uri: Uri): String? =
        context.contentResolver.query(
            uri,
            arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { if (it.moveToFirst()) it.getString(0) else null }

    private fun releaseGrant(context: Context, uri: Uri) {
        if (uri in activeDownloadGrants) return
        val flags = if (LocalSources.usesFolderGrant(context, uri)) Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        else Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching {
            context.contentResolver.releasePersistableUriPermission(uri, flags)
        }.onFailure { Log.w(TAG, "Couldn't release previous storage root grant", it) }
    }

    private fun requireSafeSegment(segment: String) {
        require(segment.isNotBlank() && segment != "." && segment != ".." && '/' !in segment && '\\' !in segment) {
            "La ruta de almacenamiento no es válida."
        }
    }

    private const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"
}
