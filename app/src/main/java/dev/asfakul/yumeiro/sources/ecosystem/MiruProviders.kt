/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.ecosystem

import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageData
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.SearchResponseList
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.newEpisode
import com.lagradost.cloudstream3.newHomePageResponse
import com.lagradost.cloudstream3.newMovieLoadResponse
import com.lagradost.cloudstream3.newMovieSearchResponse
import com.lagradost.cloudstream3.newSearchResponseList
import com.lagradost.cloudstream3.newTvSeriesLoadResponse
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.newExtractorLink
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.manga.MangaChapter
import dev.asfakul.yumeiro.sources.manga.MangaDetails
import dev.asfakul.yumeiro.sources.manga.MangaImage
import dev.asfakul.yumeiro.sources.manga.MangaItem
import dev.asfakul.yumeiro.sources.manga.MangaListPage
import dev.asfakul.yumeiro.sources.manga.MangaPageRef
import dev.asfakul.yumeiro.sources.manga.MangaProvider
import dev.asfakul.yumeiro.sources.novel.NovelBackend
import dev.asfakul.yumeiro.sources.novel.NovelChapter
import dev.asfakul.yumeiro.sources.novel.NovelDetails
import dev.asfakul.yumeiro.sources.novel.NovelItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.luaj.vm2.LuaValue

/** #109 item 6: a MiruTime video plugin (`content_type = "video"`): series are books, episodes chapters, seasons volumes. */
internal class MiruVideoProvider(private val p: MiruPlugin, displayName: String, adult: Boolean) : MainAPI(), EcosystemLogo {
    override val logoUrl: String? get() = p.plugin.logoUrl()
    override var name = displayName
    override var lang = p.plugin.lang ?: "all"
    override var mainUrl = p.baseUrl.ifBlank { "https://${p.plugin.id}.mirutime.invalid" }
    override val hasMainPage = true
    override val mainPage = listOf(MainPageData(tr(R.string.browse, "Browse"), "catalog"))
    override val supportedTypes = if (adult) setOf(TvType.NSFW) else setOf(TvType.Anime, TvType.Movie, TvType.TvSeries)

    init { sourcePlugin = "yumeiro-bridge:mirutime:" + p.plugin.key }

    private fun hits(items: List<MiruMap.Item>) = items.map { i -> newMovieSearchResponse(i.title, i.url, TvType.Anime, fix = false) { posterUrl = i.cover } }

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val (items, next) = p.run { catalog(page - 1, null) }
        return newHomePageResponse(request.name, hits(items), next)
    }

    override suspend fun search(query: String, page: Int): SearchResponseList {
        val (items, next) = p.run { catalog(page - 1, query) }
        return newSearchResponseList(hits(items), next)
    }

    override suspend fun search(query: String): List<SearchResponse> = search(query, 1).items

    override suspend fun load(url: String): LoadResponse {
        val b = p.run(MiruPlugin.SLOW_BUDGET_MS) { book(url, allPages = true) }
        val title = b.title ?: url.substringAfterLast('/').ifBlank { url }
        if (b.chapters.size <= 1) {
            return newMovieLoadResponse(title, url, TvType.Movie, b.chapters.firstOrNull()?.url ?: url) { plot = b.description; tags = b.genres; posterUrl = b.cover }
        }
        val eps = b.chapters.mapIndexed { i, c -> newEpisode(c.url, { name = c.title; episode = i + 1; season = MiruMap.season(c.volume) }, false) }
        return newTvSeriesLoadResponse(title, url, TvType.Anime, eps) { plot = b.description; tags = b.genres; posterUrl = b.cover }
    }

    override suspend fun loadLinks(data: String, isCasting: Boolean, subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit): Boolean {
        val videos = p.run { MiruMap.videos(call("getVideoList", LuaValue.valueOf(data))) }
        videos.forEachIndexed { i, v ->
            val type = when (MiruMap.streamKind(v.mime, v.url)) { "hls" -> ExtractorLinkType.M3U8; "dash" -> ExtractorLinkType.DASH; else -> ExtractorLinkType.VIDEO }
            callback(newExtractorLink(name, v.quality?.let { "$name $it" } ?: if (videos.size > 1) "$name ${i + 1}" else name, v.url, type) {
                headers = v.headers
                referer = v.headers.entries.firstOrNull { it.key.equals("Referer", true) }?.value ?: ""
                quality = VegaAdapter.qualityOf(v.quality)
            })
        }
        videos.flatMap { it.subs }.distinctBy { it.url }.forEach { s -> subtitleCallback(SubtitleFile(s.label, s.url)) }
        return videos.isNotEmpty()
    }
}

/** #109 item 6: a MiruTime manga plugin (`content_type = "manga"`), read in the manga reader. */
internal class MiruManga(private val p: MiruPlugin) : MangaProvider {
    override val id = "mirutime:" + p.plugin.key
    override val name = p.plugin.name
    override val lang = p.plugin.lang ?: "all"
    override val ecosystem = SourceHub.Ecosystem.MIRUTIME.label
    override val nsfw = EcosystemRegistry.isAdult(p.plugin)
    override val supportsLatest = false
    override val baseUrl: String? = p.baseUrl.ifBlank { null }

    override fun coverHeaders(): Map<String, String> = MiruTimeAdapter.imageHeaders(p.plugin)

    private suspend fun list(page: Int, query: String?): MangaListPage {
        val (items, next) = p.run { catalog(page - 1, query) }
        return MangaListPage(items.map { MangaItem(id, it.url, it.title, it.cover) }, next)
    }

    override suspend fun popular(page: Int) = list(page, null)
    override suspend fun latest(page: Int) = list(page, null)
    override suspend fun search(query: String, page: Int) = list(page, query)

    override suspend fun details(url: String): MangaDetails {
        val b = p.run { book(url, allPages = false) }
        return MangaDetails(id, url, b.title ?: url.substringAfterLast('/'), b.cover, b.author, b.description, b.genres, b.status)
    }

    override suspend fun chapters(url: String): List<MangaChapter> =
        p.run(MiruPlugin.SLOW_BUDGET_MS) { book(url, allPages = true) }.chapters.mapIndexed { i, c -> MangaChapter(c.url, c.title, (i + 1).toFloat(), 0, c.volume) }.asReversed()

    override suspend fun pages(chapterUrl: String): List<MangaPageRef> = p.run {
        val html = page(chapterUrl)
        fun ask(fn: String) = MiruMap.images(call(fn, LuaValue.valueOf(html), LuaValue.valueOf(chapterUrl)), chapterUrl)
        (if (has("getPageList")) ask("getPageList") else emptyList()).ifEmpty { ask("getChapterText") }
    }.ifEmpty { error("$name returned no pages for this chapter") }.mapIndexed { i, u -> MangaPageRef(i, chapterUrl, u) }

    override suspend fun image(page: MangaPageRef): MangaImage = withContext(Dispatchers.IO) {
        val url = page.imageUrl ?: error("No image")
        val b = Request.Builder().url(url)
        MiruTimeAdapter.imageHeaders(p.plugin, page.url).forEach { (k, v) -> b.header(k, v) }
        MiruPlugin.client(p.app).newCall(b.build()).execute().use { r ->
            if (!r.isSuccessful) error("Image failed (HTTP ${r.code})")
            MangaImage(r.body.bytes(), r.body.contentType()?.toString())
        }
    }
}

/** #109 item 6: a MiruTime novel plugin (the default kind), read in Novels. */
internal class MiruNovel(private val p: MiruPlugin) : NovelBackend {
    private val pid = "mirutime:" + p.plugin.key

    private suspend fun list(page: Int, query: String?): List<NovelItem> =
        p.run { catalog(page - 1, query) }.first.map { NovelItem(pid, it.title, it.url, it.cover) }

    override suspend fun popular(page: Int, latest: Boolean): List<NovelItem> = list(page, null)
    override suspend fun search(query: String, page: Int): List<NovelItem> = list(page, query)

    private fun chapter(c: MiruMap.Chapter, n: Int) = NovelChapter(c.title, c.url, n.toDouble(), null)

    override suspend fun details(path: String): NovelDetails {
        val b = p.run { book(path, allPages = false) }
        return NovelDetails(pid, path, b.title ?: path.substringAfterLast('/').ifBlank { path }, b.cover, b.author, b.status, b.description, b.genres,
            b.chapters.mapIndexed { i, c -> chapter(c, i + 1) }, b.totalPages)
    }

    override suspend fun chapterPage(path: String, page: Int): List<NovelChapter> =
        p.run { MiruMap.page(call("parsePage", LuaValue.valueOf(path), LuaValue.valueOf(page))).first }.map { NovelChapter(it.title, it.url, null, null) }

    override suspend fun chapterHtml(path: String): String = p.run {
        text("getChapterText", LuaValue.valueOf(page(path)), LuaValue.valueOf(path))
    } ?: error("${p.plugin.name} returned no text for this chapter")

    override fun webUrl(path: String): String? = path.takeIf { it.startsWith("http") }
}
