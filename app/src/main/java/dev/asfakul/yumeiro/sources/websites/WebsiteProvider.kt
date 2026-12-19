/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.websites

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
import dev.asfakul.yumeiro.sources.BridgeIds
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Item 33: one website the user added, as a source. Home rows are the site's front page and its
 * category menu; search uses the site's own search; a title page becomes a movie or a series (its
 * episode blocks); playing follows the page's player links through [SitePlay].
 *
 * Title ids are the site's own page links. Episode data is a small JSON ([Play]) with that
 * episode's links, so no page is fetched twice.
 */
class WebsiteProvider(val profile: SiteProbe.Profile, displayName: String) : MainAPI() {
    override var name = displayName
    override var mainUrl = profile.base
    override var lang = "all"
    override val hasMainPage = true
    override val supportedTypes = setOf(TvType.Movie, TvType.TvSeries, TvType.Others)

    init { sourcePlugin = WebsiteSources.PLUGIN_PREFIX + SiteText.bare(SiteText.host(profile.base).orEmpty()) }

    override val mainPage = listOf(MainPageData(dev.asfakul.yumeiro.l10n.tr(dev.asfakul.yumeiro.R.string.ws_latest, "Latest"), profile.base + "/")) + profile.groups.map { MainPageData(it.name, it.url) }

    /** What `loadLinks` gets: the title page and, for an episode, that episode's links. */
    @Serializable
    data class Play(val page: String, val links: List<SiteLinks.Link> = emptyList())

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val url = profile.pageOf(request.data, page) ?: return newHomePageResponse(request.name, emptyList(), false)
        val (cards, more) = profile.listing(url, page, request.data)
        return newHomePageResponse(request.name, cards.map { it.toResult() }, more)
    }

    override suspend fun search(query: String, page: Int): SearchResponseList {
        val listing = SiteProbe.searchUrl(profile, query)
        val url = listing?.let { profile.pageOf(it, page) }
        // A site without a search box: its front page, filtered by the words.
        val (cards, more) = if (url != null) profile.listing(url, page, listing)
        else if (page <= 1) profile.listing(profile.base + "/", 1, profile.base + "/").first.filter { it.title.contains(query.trim(), true) } to false
        else emptyList<SiteCards.Card>() to false
        return newSearchResponseList(cards.map { it.toResult() }, more)
    }

    override suspend fun search(query: String): List<SearchResponse> = search(query, 1).items

    override suspend fun load(url: String): LoadResponse {
        val page = BridgeIds.unfix(mainUrl, url).let { if (it.startsWith("http")) it else "$mainUrl/$it" }
        val doc = org.jsoup.Jsoup.parse(SiteHttp.read(profile, page), page)
        val d = SiteDetail.parse(doc, page)
        // r55 item 33: a series page that lists one link per episode page ("Episode 6"): each episode plays the
        // links of its own page. A page with its own player (a frame or a video file) keeps playing as a movie;
        // buttons alone do not make one (r56: a "Trailer" or a "Watch" card on a series page made every series a movie).
        val player = SiteLinks.from(doc, page).any { l -> l.frame || SiteLinks.isMedia(l.url) }
        val list = if (d.episodes.isNotEmpty()) emptyList() else SitePages.numbered(doc, page).sortedBy { it.number }
            .takeIf { it.size >= 2 && !player }.orEmpty()
        val eps = when {
            d.episodes.isNotEmpty() -> d.episodes.map { e -> newEpisode(json.encodeToString(Play(page, e.links))) { name = e.name; episode = e.number; season = d.season } }
            else -> list.map { e -> newEpisode(json.encodeToString(Play(e.url))) { name = e.name; episode = e.number.toInt().takeIf { n -> n.toFloat() == e.number } } }
        }
        return if (eps.isNotEmpty()) newTvSeriesLoadResponse(d.title, page, TvType.TvSeries, eps) { fill(d) }
        // r57: a one-part title's page with no player of its own plays the one page it links to (kissasian: a movie
        // under /series/ links only its /movie-name/ page, which holds the servers).
        else newMovieLoadResponse(d.title, page, TvType.Movie, json.encodeToString(Play(SitePages.part(doc, page)?.takeIf { !player } ?: page))) { fill(d) }
    }

    private fun LoadResponse.fill(d: SiteDetail.Detail) {
        posterUrl = d.poster; plot = d.plot; year = d.year
    }

    override suspend fun loadLinks(data: String, isCasting: Boolean, subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit): Boolean {
        val raw = BridgeIds.unfix(mainUrl, data)
        val play = runCatching { json.decodeFromString<Play>(raw) }.getOrElse { Play(raw) }
        val html = if (play.links.isEmpty()) SiteHttp.read(profile, play.page) else null
        // r59 item 33b: a DooPlay page (mlfbd.best) names its servers only through its player request; those embeds
        // come first, so the site's own default server is the frame opened off-screen when no extractor knows it.
        val links = play.links.ifEmpty {
            val page = SiteLinks.of(html.orEmpty(), play.page)
            val doo = runCatching { SiteDooPlay.links(html.orEmpty(), play.page) }.getOrDefault(emptyList())
            (doo + page).distinctBy { it.url }
        }
        // r62 item 3: the pages read for these links are not kept, so the player's fresh re-extract (a link that
        // expired or was refused) reads the site again and gets newly signed links.
        return try {
            SitePlay(name, play.page, html != null && SiteTraits.drm(html)).run(links, subtitleCallback, callback)
        } finally { SiteHttp.PageCache.clear() }
    }

    private fun SiteCards.Card.toResult(): SearchResponse = newMovieSearchResponse(title, url, TvType.Movie) { posterUrl = poster }

    companion object {
        /** r55 item 33: the next-page links learned from each listing page (sites without WordPress paging). */
        private val nextPages = java.util.concurrent.ConcurrentHashMap<String, String>()

        /** Page [page] of [listing]: WordPress' own page links, else the "next" link seen on the page before. */
        internal fun SiteProbe.Profile.pageOf(listing: String, page: Int): String? =
            SiteProbe.pageUrl(this, listing, page) ?: nextPages["$listing#$page"]

        /** The cards of one listing page and whether there is a next one (and where, for [pageOf]). */
        internal suspend fun SiteProbe.Profile.listing(url: String, page: Int, listing: String): Pair<List<SiteCards.Card>, Boolean> {
            val doc = org.jsoup.Jsoup.parse(SiteHttp.read(this, url), url)
            val cards = SiteCards.parse(doc, url, series = media != SiteProbe.Media.VIDEO)
            if (kind == SiteProbe.Kind.WORDPRESS) return cards to cards.isNotEmpty()
            val next = SitePaging.next(doc, url, page)?.takeIf { cards.isNotEmpty() }
            if (next != null) nextPages["$listing#${page + 1}"] = next
            return cards to (next != null)
        }

        internal val json = Json { ignoreUnknownKeys = true }
    }
}
