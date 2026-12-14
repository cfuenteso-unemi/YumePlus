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
    private const val NHENTAI_THUMB_BASE = "https://t.nhentai.net/"

    fun isBadCover(c: String?): Boolean =
        c != null && ((c.startsWith("null/") || c.startsWith("undefined/")) || c.startsWith("//"))

    /** Rewrites known broken cover patterns (such as NHentai `null/galleries/...`) on the fly. */
    fun sanitizeCover(cover: String?, providerId: String? = null, sourceName: String? = null): String? {
        val raw = cover?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (raw.startsWith("//")) return "https:$raw"
        if (raw.startsWith("null/galleries/") &&
            (sourceName?.contains("nhentai", ignoreCase = true) == true || providerId?.contains("nhentai", ignoreCase = true) == true || raw.contains("/thumb."))
        ) {
            return NHENTAI_THUMB_BASE + raw.removePrefix("null/")
        }
        if (raw.startsWith("null/") || raw.startsWith("undefined/")) return null
        return raw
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
            val rescue = sanitizeCover(brokenUrl, entry.providerId, provider?.name ?: "nhentai")
                ?: sanitizeCover(entry.cover, entry.providerId, provider?.name ?: "nhentai")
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
        return "Reparadas: $totalCovers portadas (M/A/N), $cats filtros huérfanos, $errors errores obsoletos"
    }
}
