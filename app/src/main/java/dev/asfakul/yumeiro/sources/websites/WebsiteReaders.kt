/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.websites

import android.content.Context
import dev.asfakul.yumeiro.online.OnlineRuntime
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
import dev.asfakul.yumeiro.sources.novel.NovelParse
import dev.asfakul.yumeiro.sources.websites.WebsiteProvider.Companion.listing
import dev.asfakul.yumeiro.sources.websites.WebsiteProvider.Companion.pageOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.util.concurrent.ConcurrentHashMap

/**
 * r55 item 33: a manga website as a manga source (Manga tab, its reader, downloads and updates), read by the same
 * engine as video sites: cards for lists, [SitePages.numbered] for chapters, [SitePages.images] for pages.
 */
internal class WebsiteManga(private val context: Context, private val profile: SiteProbe.Profile) : MangaProvider {
    override val id = SiteTraits.idOf(profile)
    override val name = profile.shown
    override val lang = "all"
    override val ecosystem = SourceHub.Ecosystem.WEBSITE.label
    override val nsfw = false
    override val supportsLatest = SiteTraits.latestOf(profile) != null
    override val baseUrl: String = profile.base

    override fun coverHeaders(): Map<String, String> = mapOf("Referer" to profile.base + "/")

    private suspend fun list(listing: String, page: Int): MangaListPage {
        val url = profile.pageOf(listing, page) ?: return MangaListPage(emptyList(), false)
        val (cards, more) = profile.listing(url, page, listing)
        return MangaListPage(cards.map { MangaItem(id, it.url, it.title, it.poster) }, more)
    }

    override suspend fun popular(page: Int) = list(profile.base + "/", page)
    override suspend fun latest(page: Int) = list(SiteTraits.latestOf(profile) ?: (profile.base + "/"), page)
    override suspend fun search(query: String, page: Int): MangaListPage =
        SiteProbe.searchUrl(profile, query)?.let { list(it, page) } ?: MangaListPage(emptyList(), false)

    override suspend fun details(url: String): MangaDetails {
        val d = SiteDetail.parse(doc(url), url)
        return MangaDetails(id, url, d.title, d.poster, description = d.plot)
    }

    /** Newest first, as manga sources list them. */
    override suspend fun chapters(url: String): List<MangaChapter> =
        SitePages.numbered(doc(url), url).sortedByDescending { it.number }.map { MangaChapter(it.url, it.name, it.number) }

    override suspend fun pages(chapterUrl: String): List<MangaPageRef> =
        SitePages.images(doc(chapterUrl)).mapIndexed { i, u -> MangaPageRef(i, chapterUrl, u) }.ifEmpty { error(SiteReader.noPages()) }

    override suspend fun image(page: MangaPageRef): MangaImage = withContext(Dispatchers.IO) {
        val url = page.imageUrl ?: error("No image")
        val req = Request.Builder().url(url).header("Referer", page.url.ifBlank { profile.base + "/" }).build()
        OnlineRuntime.extensionClient(context).newCall(req).execute().use { r ->
            if (!r.isSuccessful) error("Image failed (HTTP ${r.code})")
            MangaImage(r.body.bytes(), r.body.contentType()?.toString())
        }
    }

    private suspend fun doc(url: String): Document = Jsoup.parse(SiteHttp.read(profile, url), url)
}

/**
 * r55 item 33: a novel website as a novel source (Novels tab and its reader). Chapter lists split in pages
 * ("1 2 3 … Last") are read page by page through [chapterPage].
 */
internal class WebsiteNovel(private val profile: SiteProbe.Profile) : NovelBackend {
    private val pid = SiteTraits.idOf(profile)
    private val pagingLink = ConcurrentHashMap<String, String>()

    private fun item(c: SiteCards.Card) = NovelItem(pid, c.title, c.url, c.poster)

    override suspend fun popular(page: Int, latest: Boolean): List<NovelItem> {
        val listing = (if (latest) SiteTraits.latestOf(profile) else null) ?: (profile.base + "/")
        val url = profile.pageOf(listing, page) ?: return emptyList()
        return profile.listing(url, page, listing).first.map(::item)
    }

    override suspend fun search(query: String, page: Int): List<NovelItem> {
        val (listing, url) = SiteProbe.searchUrl(profile, query)?.let { l -> profile.pageOf(l, page)?.let { l to it } } ?: return emptyList()
        return profile.listing(url, page, listing).first.map(::item)
    }

    override suspend fun details(path: String): NovelDetails {
        val doc = doc(path)
        val d = SiteDetail.parse(doc, path)
        val chapters = chaptersOf(doc, path)
        val (last, link) = if (chapters.isEmpty()) 1 to null else SitePaging.lastPage(doc, path)
        if (link != null) pagingLink[path] = link
        return NovelDetails(pid, path, d.title, d.poster, null, null, d.plot, emptyList(), chapters, totalPages = if (link != null) last else 1)
    }

    override suspend fun chapterPage(path: String, page: Int): List<NovelChapter> {
        val link = pagingLink[path] ?: SitePaging.lastPage(doc(path), path).second?.also { pagingLink[path] = it } ?: return emptyList()
        val url = SitePaging.pageOf(link, page)
        return chaptersOf(doc(url), path)
    }

    private fun chaptersOf(doc: Document, path: String): List<NovelChapter> =
        NovelParse.readingOrder(SitePages.numbered(doc, path).map { NovelChapter(it.name, it.url, it.number.toDouble(), null) })

    override suspend fun chapterHtml(path: String): String = SitePages.text(doc(path)) ?: error(SiteReader.noText())

    override fun webUrl(path: String): String? = path.takeIf { it.startsWith("http") }

    private suspend fun doc(url: String): Document = Jsoup.parse(SiteHttp.read(profile, url), url)
}
