package dev.asfakul.yumeiro.cache

import android.content.Context
import coil.imageLoader
import dev.asfakul.yumeiro.diagnostics.CrashLog
import dev.asfakul.yumeiro.diagnostics.DiagLog
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.storage.AppLog
import dev.asfakul.yumeiro.storage.RepairLog
import dev.asfakul.yumeiro.storage.StorageRoot
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal object CacheManager {
    enum class Category(val label: String) {
        IMAGES("Portadas e imágenes"), MANGA("Páginas de manga en caché"),
        DETAILS("Fichas y metadatos"), FEED("Novedades y feeds"),
        SEARCH("Búsquedas temporales"), DIAGNOSTICS("Diagnósticos y reparaciones"),
    }

    val safeCategories = Category.entries.toSet() - Category.DIAGNOSTICS
    val sourceCategories = setOf(Category.DETAILS, Category.FEED, Category.SEARCH)
    private val details = setOf("detail", "home", "facts", "facts_studios", "facts_id", "title_relations", "ratings")
    private val lock = Mutex()

    private fun assetFolders(c: Context, name: String): Set<File> = buildSet {
        add(File(c.cacheDir, name))
        StorageRoot.folderFile(c, "cache/assets")?.let { add(File(it, name)) }
    }

    private fun size(files: Iterable<File>): Long? = runCatching {
        files.sumOf { file -> file.walkTopDown().onFail { _, error -> throw error }
            .filter(File::isFile).sumOf(File::length) }
    }.getOrNull()

    private fun snapshot(c: Context): Map<Category, Long?> {
        val disk = c.imageLoader.diskCache
        val ns = DataCache.namespaceSizes()
        val inaccessibleTree = StorageRoot.rootUri(c) != null &&
            StorageRoot.folderFile(c, "cache/assets")?.let { it.isDirectory && it.canRead() } != true
        fun assets(name: String) = if (inaccessibleTree) null else size(assetFolders(c, name))
        return mapOf(
            Category.IMAGES to if (inaccessibleTree) null else size(inactiveImageFolders(c))?.let { it + (disk?.size ?: 0L) },
            Category.MANGA to assets("manga_pages"),
            Category.DETAILS to assets("intel-meta")?.let { bytes -> ns?.let { bytes + details.sumOf { key -> it[key] ?: 0L } } },
            Category.FEED to ns?.getOrDefault("explore_latest", 0L),
            Category.SEARCH to ns?.let { (it["search"] ?: 0L) + (it["searchpage"] ?: 0L) },
            Category.DIAGNOSTICS to size(listOf("diagnostics", "diag/events.jsonl", "repair-log.jsonl", "crash").map { File(c.filesDir, it) }),
        )
    }

    suspend fun sizes(context: Context) = withContext(Dispatchers.IO) {
        lock.withLock { snapshot(context.applicationContext) }
    }

    suspend fun clear(context: Context, selected: Set<Category>): Long = withContext(Dispatchers.IO) {
        lock.withLock {
            val c = context.applicationContext
            val before = snapshot(c)
            for (category in selected) when (category) {
                Category.IMAGES -> {
                    c.imageLoader.diskCache?.clear()
                    c.imageLoader.memoryCache?.clear()
                    inactiveImageFolders(c).forEach(::clearCacheFiles)
                }
                Category.MANGA -> assetFolders(c, "manga_pages").forEach(::clearCacheFiles)
                Category.DETAILS -> {
                    details.forEach { DataCache.dropNamespace(it, immediate = true) }
                    OnlineRepository.clearTitleMemory()
                    assetFolders(c, "intel-meta").forEach(::clearCacheFiles)
                }
                Category.FEED -> DataCache.dropNamespace("explore_latest", immediate = true)
                Category.SEARCH -> OnlineRepository.clearSearchCache(immediate = true)
                Category.DIAGNOSTICS -> {
                    AppLog.clear(c, null)
                    DiagLog.clear(c, waitForDisk = true)
                    RepairLog.clear(c)
                    CrashLog.clear(c)
                }
            }
            val after = snapshot(c)
            selected.sumOf { category ->
                val previous = before[category]
                val remaining = after[category]
                if (previous == null || remaining == null) 0L else (previous - remaining).coerceAtLeast(0L)
            }
        }
    }

    private fun inactiveImageFolders(c: Context): List<File> {
        val active = c.imageLoader.diskCache?.directory?.toFile()?.canonicalFile
        return assetFolders(c, "image_cache").filter { it.canonicalFile != active }
    }

    private fun clearCacheFiles(root: File) {
        fun isLocal(file: File): Boolean = runCatching {
            file.canonicalFile == File(file.parentFile?.canonicalFile, file.name)
        }.getOrDefault(false)
        if (!isLocal(root)) return
        val protectedSuffixes = setOf("part", "chunks", "pieces", "size", "tmp")
        root.walkTopDown()
            .onEnter { isLocal(it) && it.name.split('.').none(protectedSuffixes::contains) }
            .filter { it.isFile && isLocal(it) }
            .filter { it.name.split('.').none(protectedSuffixes::contains) }
            .forEach { it.delete() }
    }
}
