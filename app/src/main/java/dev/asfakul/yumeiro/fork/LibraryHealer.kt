/*
 * Yumeiro — Copyright (C) 2026 siamform
 * forkbycarl changes (2026-12-14): multi-purpose library healers for Manga, Anime, Novels, offline cache, filters, errors.
 * Licensed under the GNU General Public License v3.0 or later.
 */
package dev.asfakul.yumeiro.fork

import android.content.Context
import dev.asfakul.yumeiro.library.LibraryCategories
import dev.asfakul.yumeiro.online.OnlineBookmarks
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.manga.MangaLibrary
import dev.asfakul.yumeiro.sources.manga.MangaOfflineBook
import dev.asfakul.yumeiro.sources.novel.NovelLibrary
import dev.asfakul.yumeiro.ui.image.CoverRetry
import dev.asfakul.yumeiro.ui.screens.manga.MangaDetailMemory
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Repairs common library inconsistencies across Manga, Anime, and Novels:
 * 1. Broken cover URLs (`null/galleries/...`, `undefined/...`, `//...`) in Manga, Anime bookmarks, and Novels.
 * 2. Orphaned category IDs in [UpdateFilter].
 * 3. Stale [UpdateFailures] entries for titles no longer in any library or bookmarks.
 */
object LibraryHealer {
    private const val TAG = "LibraryHealer"
    private const val NHENTAI_THUMB_BASE = "https://t.nhentai.net/"
    private val failedCoverChecks = java.util.concurrent.ConcurrentHashMap<String, Long>()

    fun isBadCover(c: String?): Boolean {
        val raw = c?.trim() ?: return false
        return raw.startsWith("null/") || raw.startsWith("undefined/") || raw.startsWith("//") || (raw.startsWith("/") && !raw.startsWith("//"))
    }

    /** Rewrites known malformed, protocol-relative and root-relative cover addresses. */
    fun sanitizeCover(cover: String?, providerId: String? = null, sourceName: String? = null, baseUrl: String? = null): String? {
        val raw = cover?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (raw.startsWith("//")) return "https:$raw"
        if (raw.startsWith("null/galleries/") &&
            (sourceName?.contains("nhentai", ignoreCase = true) == true || providerId?.contains("nhentai", ignoreCase = true) == true || raw.contains("/thumb."))
        ) {
            return NHENTAI_THUMB_BASE + raw.removePrefix("null/")
        }
        if (raw.startsWith("null/") || raw.startsWith("undefined/")) return null
        if (raw.startsWith("/")) {
            val base = runCatching { java.net.URI(baseUrl?.trim() ?: return null) }.getOrNull() ?: return null
            if (!base.scheme.equals("https", ignoreCase = true) && !base.scheme.equals("http", ignoreCase = true)) return null
            val origin = base.rawAuthority ?: return null
            return "${base.scheme}://$origin$raw"
        }
        return raw
    }

    private fun shouldRefreshFailedCover(key: String): Boolean {
        val now = System.currentTimeMillis()
        val previous = failedCoverChecks.putIfAbsent(key, now)
        if (previous != null && now - previous < 10 * 60 * 1000L) return false
        if (previous != null) failedCoverChecks.replace(key, previous, now)
        if (failedCoverChecks.size > 512) failedCoverChecks.clear()
        return true
    }

    /** Refreshes a saved manga's metadata after Coil confirms its current cover cannot be loaded. */
    suspend fun repairFailedMangaCover(ctx: Context, providerId: String, originalCover: String?, failedUrl: String?, mangaUrl: String? = null): Int {
        val failed = failedUrl?.trim()?.takeIf { it.startsWith("http://") || it.startsWith("https://") } ?: return 0
        if (!shouldRefreshFailedCover("manga|$providerId|${mangaUrl.orEmpty()}|${originalCover.orEmpty()}|$failed")) return 0
        MangaLibrary.load(ctx)
        val provider = SourceHub.manga(providerId) ?: return 0
        val entry = MangaLibrary.entries.value.firstOrNull { candidate ->
            candidate.saved && candidate.providerId == providerId && (mangaUrl == null || candidate.url == mangaUrl) &&
                (candidate.cover == originalCover || sanitizeCover(candidate.cover, providerId, provider.name, provider.baseUrl) == failed)
        } ?: return 0
        val details = withTimeoutOrNull(20.seconds) {
            try {
                provider.details(entry.url)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w(TAG, "cover refresh ${entry.title}", e)
                null
            }
        } ?: return 0
        val cover = sanitizeCover(details.cover, providerId, provider.name, provider.baseUrl)
            ?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
            ?.takeIf { it != failed && it != originalCover } ?: return 0
        MangaLibrary.refreshMeta(ctx, providerId, entry.url, details.title, cover)
        MangaOfflineBook.get(ctx, providerId, entry.url)?.let { kept ->
            val fixed = kept.details.copy(cover = cover)
            MangaOfflineBook.save(ctx, fixed, kept.chapters)
            MangaDetailMemory.put(providerId, entry.url, fixed, kept.chapters)
        }
        CoverRetry.bump()
        return 1
    }

    /** Refreshes a saved anime poster after Coil reports a failed request. */
    suspend fun repairFailedAnimePoster(ctx: Context, api: String, url: String, originalPoster: String?): Int {
        val failed = originalPoster?.trim()?.takeIf { it.startsWith("http://") || it.startsWith("https://") } ?: return 0
        if (!shouldRefreshFailedCover("anime|$api|$url|$failed")) return 0
        OnlineBookmarks.ensureLoaded(ctx)
        val bookmark = OnlineBookmarks.get(api, url)?.takeIf {
            it.posterUrl == originalPoster || sanitizeCover(it.posterUrl, api, api) == failed
        } ?: return 0
        val provider = dev.asfakul.yumeiro.online.ExtensionManager.provider(api) ?: return 0
        val details = withTimeoutOrNull(20.seconds) {
            try {
                dev.asfakul.yumeiro.online.OnlineRepository.load(provider, url, force = true)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w(TAG, "anime poster refresh ${bookmark.name}", e)
                null
            }
        } ?: return 0
        val cover = sanitizeCover(details.posterUrl, api, api, runCatching { provider.mainUrl }.getOrNull())
            ?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
            ?.takeIf { it != failed && it != originalPoster } ?: return 0
        OnlineBookmarks.refreshPoster(ctx, api, url, cover, details.posterHeaders)
        CoverRetry.bump()
        return 1
    }

    /** Refreshes a saved novel cover after Coil reports a failed request. */
    suspend fun repairFailedNovelCover(ctx: Context, pluginId: String, path: String, originalCover: String?): Int {
        val failed = originalCover?.trim()?.takeIf { it.startsWith("http://") || it.startsWith("https://") } ?: return 0
        if (!shouldRefreshFailedCover("novel|$pluginId|$path|$failed")) return 0
        NovelLibrary.ensureLoaded(ctx)
        val entry = NovelLibrary.get(pluginId, path)?.takeIf { it.saved && it.cover == originalCover } ?: return 0
        val details = withTimeoutOrNull(20.seconds) {
            try {
                dev.asfakul.yumeiro.sources.novel.NovelSources.details(ctx, pluginId, path)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w(TAG, "novel cover refresh ${entry.name}", e)
                null
            }
        } ?: return 0
        val cover = sanitizeCover(details.cover, pluginId, pluginId)
            ?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
            ?.takeIf { it != failed && it != originalCover } ?: return 0
        NovelLibrary.refreshCover(ctx, pluginId, path, cover)
        CoverRetry.bump()
        return 1
    }

    /** Repairs broken covers in [MangaLibrary], [MangaOfflineBook], and [MangaDetailMemory]. */
    suspend fun healMangaCovers(
        ctx: Context,
        library: List<MangaLibrary.Entry>,
        log: (String) -> Unit = {},
        shouldStop: () -> Boolean = { false },
    ): Int {
        val candidates = library.filter { entry ->
            isBadCover(entry.cover) || MangaOfflineBook.get(ctx, entry.providerId, entry.url)?.details?.cover?.let(::isBadCover) == true
        }
        if (candidates.isEmpty()) return 0
        log("PORTADAS MANGA · reparando ${candidates.size} con dirección rota")
        var fixed = 0
        candidates.take(60).forEach { entry ->
            if (shouldStop()) return@forEach
            val provider = SourceHub.manga(entry.providerId)
            val kept = MangaOfflineBook.get(ctx, entry.providerId, entry.url)
            val brokenUrl = entry.cover?.takeIf(::isBadCover) ?: kept?.details?.cover?.takeIf(::isBadCover)
            val rescue = sanitizeCover(brokenUrl, entry.providerId, provider?.name ?: "nhentai", provider?.baseUrl)
                ?: sanitizeCover(entry.cover, entry.providerId, provider?.name ?: "nhentai", provider?.baseUrl)
            val details = if (rescue == null && provider != null) {
                withTimeoutOrNull(20.seconds) { runCatching { provider.details(entry.url) }.getOrNull() }
            } else null
            val cover = details?.cover?.takeIf { it.isNotBlank() && !isBadCover(it) } ?: rescue
            if (cover == null) return@forEach
            if (entry.cover != cover) {
                MangaLibrary.refreshMeta(ctx, entry.providerId, entry.url, null, cover)
            }
            if (kept != null && kept.details.cover != cover) {
                val fixedDetails = kept.details.copy(cover = cover)
                MangaOfflineBook.save(ctx, fixedDetails, kept.chapters)
                MangaDetailMemory.put(entry.providerId, entry.url, fixedDetails, kept.chapters)
            }
            fixed++
            log("PORTADA MANGA · reparada · ${entry.title} → $cover")
            dev.asfakul.yumeiro.storage.RepairLog.add(ctx, dev.asfakul.yumeiro.storage.RepairLog.COVERS, "Reparar portada de manga", entry.title, "Reparada")
        }
        if (fixed > 0) CoverRetry.bump()
        return fixed
    }

    /** Repairs broken covers in anime bookmarks ([OnlineBookmarks]). */
    suspend fun healAnimeCovers(
        ctx: Context,
        bookmarks: List<OnlineBookmarks.Bookmark>,
        log: (String) -> Unit = {},
    ): Int {
        val bad = bookmarks.filter { isBadCover(it.posterUrl) }
        if (bad.isEmpty()) return 0
        log("PORTADAS ANIME · reparando ${bad.size} con dirección rota")
        var fixed = 0
        bad.take(40).forEach { b ->
            val rescue = sanitizeCover(b.posterUrl, b.api, b.api)
            if (rescue != null) {
                OnlineBookmarks.refreshPoster(ctx, b.api, b.url, rescue, b.posterHeaders)
                fixed++
                log("PORTADA ANIME · reparada · ${b.name} → $rescue")
                dev.asfakul.yumeiro.storage.RepairLog.add(ctx, dev.asfakul.yumeiro.storage.RepairLog.COVERS, "Reparar portada de anime", b.name, "Reparada")
            }
        }
        return fixed
    }

    /** Repairs broken covers in novel library entries ([NovelLibrary]). */
    fun healNovelCovers(
        ctx: Context,
        novels: List<NovelLibrary.Entry>,
        log: (String) -> Unit = {},
    ): Int {
        val bad = novels.filter { isBadCover(it.cover) }
        if (bad.isEmpty()) return 0
        log("PORTADAS NOVELA · reparando ${bad.size} con dirección rota")
        var fixed = 0
        bad.take(40).forEach { n ->
            val rescue = sanitizeCover(n.cover, n.pluginId, n.pluginId)
            if (rescue != null) {
                NovelLibrary.refreshCover(ctx, n.pluginId, n.path, rescue)
                fixed++
                log("PORTADA NOVELA · reparada · ${n.name} → $rescue")
                dev.asfakul.yumeiro.storage.RepairLog.add(ctx, dev.asfakul.yumeiro.storage.RepairLog.COVERS, "Reparar portada de novela", n.name, "Reparada")
            }
        }
        return fixed
    }

    /** Removes category IDs from [UpdateFilter] that no longer exist in [LibraryCategories]. */
    fun pruneOrphanedFilterCategories(ctx: Context): Int {
        var removed = 0
        for (kind in UpdateFilter.Kind.entries) {
            LibraryCategories.Store.ensureLoaded(ctx, kind.domain)
            val valid = LibraryCategories.Store.state(kind.domain).value.categories.asSequence().map { it.id }.toSet()
            val inc = UpdateFilter.included(ctx, kind)
            val exc = UpdateFilter.excluded(ctx, kind)
            val cleanInc = inc.filterTo(LinkedHashSet()) { it in valid }
            val cleanExc = exc.filterTo(LinkedHashSet()) { it in valid }
            val diff = (inc.size - cleanInc.size) + (exc.size - cleanExc.size)
            if (diff > 0) {
                UpdateFilter.set(ctx, kind, cleanInc, cleanExc)
                removed += diff
                dev.asfakul.yumeiro.storage.RepairLog.add(ctx, dev.asfakul.yumeiro.storage.RepairLog.UPDATES, "Limpiar filtro de categorías (${kind.label})", "$diff categorías que ya no existen", "Quitadas")
            }
        }
        return removed
    }

    /** Removes [UpdateFailures] for titles that are no longer in the user's libraries. */
    fun pruneStaleFailures(ctx: Context): Int {
        MangaLibrary.load(ctx)
        OnlineBookmarks.ensureLoaded(ctx)
        NovelLibrary.ensureLoaded(ctx)
        val mangaKeys = MangaLibrary.entries.value.filter { it.saved }.mapTo(HashSet()) { it.key }
        val animeKeys = OnlineBookmarks.items.value.mapTo(HashSet()) { it.key }
        val novelKeys = NovelLibrary.saved().mapTo(HashSet()) { it.key }
        val failures = UpdateFailures.read(ctx)
        var cleared = 0
        for (f in failures) {
            val keep = when (f.kind) {
                "manga" -> f.id in mangaKeys
                "anime" -> f.id in animeKeys
                "novel" -> f.id in novelKeys
                else -> true
            }
            if (!keep) {
                UpdateFailures.clear(ctx, f.kind, f.id)
                cleared++
                dev.asfakul.yumeiro.storage.RepairLog.add(ctx, dev.asfakul.yumeiro.storage.RepairLog.UPDATES, "Quitar error obsoleto", f.title, "El título ya no está en la biblioteca")
            }
        }
        return cleared
    }

    /** Runs all library healers across Manga, Anime, Novels, filters, and failures, returning a short Spanish summary. */
    suspend fun repairAll(ctx: Context): String {
        MangaLibrary.load(ctx)
        OnlineBookmarks.ensureLoaded(ctx)
        NovelLibrary.ensureLoaded(ctx)
        val mangaCovers = healMangaCovers(ctx, MangaLibrary.entries.value.filter { it.saved })
        val animeCovers = healAnimeCovers(ctx, OnlineBookmarks.items.value)
        val novelCovers = healNovelCovers(ctx, NovelLibrary.saved())
        val totalCovers = mangaCovers + animeCovers + novelCovers
        val cats = pruneOrphanedFilterCategories(ctx)
        val errors = pruneStaleFailures(ctx)
        if (totalCovers + cats + errors == 0) dev.asfakul.yumeiro.storage.RepairLog.add(ctx, dev.asfakul.yumeiro.storage.RepairLog.UPDATES, "Revisar biblioteca", "Portadas, filtros y errores", "Sin problemas")
        return "Reparadas: $totalCovers portadas (M/A/N), $cats filtros huérfanos, $errors errores obsoletos"
    }
}
