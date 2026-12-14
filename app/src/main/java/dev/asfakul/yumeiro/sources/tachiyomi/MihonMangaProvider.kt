/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.tachiyomi

import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.sources.manga.MangaChapter
import dev.asfakul.yumeiro.sources.manga.MangaDetails
import dev.asfakul.yumeiro.sources.manga.MangaImage
import dev.asfakul.yumeiro.sources.manga.MangaItem
import dev.asfakul.yumeiro.sources.manga.MangaListPage
import dev.asfakul.yumeiro.sources.manga.MangaPageRef
import dev.asfakul.yumeiro.sources.manga.MangaProvider
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.SMangaUpdate
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * One Mihon / Tachiyomi manga source behind Yumeiro's [MangaProvider].
 *
 * Details and chapters go through [eu.kanade.tachiyomi.source.Source.getMangaUpdate] (extensions-lib
 * 1.6; older extensions fall back to getMangaDetails / getChapterList), so a 1.6 source that loads
 * both in one request is asked once: the chapters from the details call are kept for a minute.
 * Calls for the same manga are serialised (1.6 sources refuse concurrent ones), and the sources'
 * hidden memo data is kept in [memos] and handed back.
 */
class MihonMangaProvider(
    private val source: CatalogueSource,
    private val memos: MemoStore = MemoStore(null),
    displayName: String = source.name,
) : MangaProvider {
    override val id = "mihon:" + source.id
    override val name = displayName
    override val lang = source.lang
    override val ecosystem = "Mihon"
    override val nsfw = false
    override val supportsLatest = source.supportsLatest
    override val baseUrl = (source as? HttpSource)?.let { runCatching { it.getHomeUrl() }.getOrNull() ?: it.baseUrl }

    private val http get() = source as? HttpSource

    private val locks = ConcurrentHashMap<String, Mutex>()
    private class Cached(val at: Long, val chapters: List<SChapter>)
    private val chapterCache = ConcurrentHashMap<String, Cached>()

    override suspend fun popular(page: Int) = io { source.getPopularManga(page).toPage() }
    override suspend fun latest(page: Int) = io { source.getLatestUpdates(page).toPage() }
    override suspend fun search(query: String, page: Int) = io {
        // R28 item 42: the manga search filters set this extension's own filters by name (NativeFilters).
        // r44 (message 17, manga 2a): the source's own filters set on its filter sheet win over the shared ones.
        val filters = chosen?.let { c -> source.getFilterList().also { SourceFilterState.copy(c.list, it.list) } }
            ?: source.getFilterList().also { runCatching { dev.asfakul.yumeiro.online.search.NativeFilters.applyManga(it.list) } }
        source.getSearchManga(page, query, filters).toPage()
    }

    @Volatile private var chosen: FilterList? = null
    override fun sourceFilters(): FilterList? = runCatching { source.getFilterList() }.getOrNull()?.takeIf { it.list.isNotEmpty() }
        ?.also { f -> chosen?.let { SourceFilterState.copy(it.list, f.list) } }
    override fun useFilters(filters: FilterList?) {
        chosen = filters?.takeIf { f -> runCatching { SourceFilterState.changed(source.getFilterList().list, f.list) }.getOrDefault(0) > 0 }
    }
    override fun filtersInUse(): Int = chosen?.let { c -> runCatching { SourceFilterState.changed(source.getFilterList().list, c.list) }.getOrDefault(0) } ?: 0

    override fun settingsKey(): String? = (source as? eu.kanade.tachiyomi.source.ConfigurableSource)?.let { "source_${source.id}" }
    override fun setupSettings(screen: androidx.preference.PreferenceScreen) {
        (source as? eu.kanade.tachiyomi.source.ConfigurableSource)?.setupPreferenceScreen(screen)
    }

    override suspend fun details(url: String): MangaDetails = io {
        val update = update(url, details = true, chapters = true)
        val m = update.manga
        chapterCache[url] = Cached(System.currentTimeMillis(), update.chapters)
        MangaDetails(id, url, m.title, cleanCover(m.thumbnail_url), m.author ?: m.artist, m.description,
            m.genre?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty(), statusLabel(m.status))
    }

    override suspend fun chapters(url: String): List<MangaChapter> = io {
        val cached = chapterCache.remove(url)?.takeIf { System.currentTimeMillis() - it.at < CHAPTER_CACHE_MS }
        val list = cached?.chapters ?: update(url, details = false, chapters = true).chapters
        list.map { MangaChapter(it.url, it.name, it.chapter_number, it.date_upload, it.scanlator) }
    }

    override suspend fun pages(chapterUrl: String): List<MangaPageRef> = io {
        source.getPageList(chapter(chapterUrl)).map { MangaPageRef(it.index, it.url, it.imageUrl) }
    }

    override suspend fun image(page: MangaPageRef): MangaImage = io {
        val src = http ?: error("This source can't load images")
        val p = Page(page.index, page.url, page.imageUrl)
        if (p.imageUrl == null) p.imageUrl = src.getImageUrl(p)
        src.getImage(p).use { r ->
            if (!r.isSuccessful) error("Image failed (HTTP ${r.code})")
            MangaImage(r.body.bytes(), r.body.contentType()?.toString())
        }
    }

    override suspend fun coverBytes(url: String): MangaImage? = io {
        val src = http ?: return@io null
        // A relative cover address is resolved on the source's site, as Mihon does.
        val full = when {
            url.startsWith("http", true) -> url
            url.startsWith("//") -> "https:$url" // protocol-relative CDN address
            else -> src.baseUrl.trimEnd('/') + "/" + url.trimStart('/')
        }
        val req = okhttp3.Request.Builder().url(full).headers(src.headers).build()
        src.client.newCall(req).execute().use { r ->
            if (!r.isSuccessful) error("Cover failed (HTTP ${r.code})")
            MangaImage(r.body.bytes(), r.body.contentType()?.toString())
        }
    }

    override fun coverHeaders(): Map<String, String> =
        runCatching { http?.headers?.let { h -> h.names().associateWith { n -> h[n].orEmpty() } } }.getOrNull().orEmpty()

    private suspend fun update(url: String, details: Boolean, chapters: Boolean): SMangaUpdate =
        locks.getOrPut(url) { Mutex() }.withLock {
            val known = chapterCache[url]?.chapters.orEmpty()
            val u = source.getMangaUpdate(manga(url), known, details, chapters)
            memos.putAll(listOf(MemoStore.mangaKey(url) to u.manga.memo) +
                u.chapters.map { MemoStore.chapterKey(it.url) to it.memo })
            u
        }

    /** r44: the extension's own address for the title (HttpSource.getMangaUrl), else the source's address + path. */
    override fun webUrl(url: String): String? =
        http?.let { h -> runCatching { h.getMangaUrl(manga(url)) }.getOrNull()?.takeIf { it.startsWith("http") } }
            ?: dev.asfakul.yumeiro.sources.manga.MangaWeb.join(baseUrl, url)

    /** r48 item 26: the extension's own chapter address (HttpSource.getChapterUrl), else the source's address + path. */
    override fun chapterWebUrl(chapterUrl: String): String? =
        http?.let { h -> runCatching { h.getChapterUrl(eu.kanade.tachiyomi.source.model.SChapter.create().apply { url = chapterUrl; name = "" }) }.getOrNull()?.takeIf { it.startsWith("http") } }
            ?: dev.asfakul.yumeiro.sources.manga.MangaWeb.join(baseUrl, chapterUrl)

    private fun manga(url: String) = SManga.create().apply {
        this.url = url
        title = ""
        memos.get(MemoStore.mangaKey(url))?.let { memo = it }
    }

    private fun chapter(url: String) = SChapter.create().apply {
        this.url = url
        name = ""
        memos.get(MemoStore.chapterKey(url))?.let { memo = it }
    }

    private fun MangasPage.toPage(): MangaListPage {
        memos.putAll(mangas.map { MemoStore.mangaKey(it.url) to it.memo })
        return MangaListPage(mangas.map { MangaItem(id, it.url, it.title, cleanCover(it.thumbnail_url)) }, hasNextPage)
    }

    /** forkbycarl EXT-1: a cover built with a missing server ("null/…", "undefined/…") is no cover: the kept one stays. */
    private fun cleanCover(url: String?): String? = url?.trim()?.takeIf { it.isNotEmpty() && !it.startsWith("null/") && !it.startsWith("undefined/") && it != "null" }

    private suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) { block() }

    companion object {
        private const val CHAPTER_CACHE_MS = 60_000L

        fun statusLabel(status: Int): String? = when (status) {
            SManga.ONGOING -> "Ongoing"
            SManga.COMPLETED -> "Completed"
            SManga.PUBLISHING_FINISHED -> "Finished"
            SManga.CANCELLED -> "Cancelled"
            SManga.ON_HIATUS -> tr(R.string.bs9_s_hiatus, "On hiatus")
            else -> null
        }
    }
}
