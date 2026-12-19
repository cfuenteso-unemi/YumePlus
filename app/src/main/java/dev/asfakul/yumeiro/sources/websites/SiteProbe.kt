/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.websites

import kotlinx.serialization.Serializable
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.net.URLEncoder

/** Adult menu groups are not made into home rows (their titles still show in the site's own listing). */
private val RX_PROBE_ADULT = Regex("""18\+|\badult|\bxxx|\bporn|\berotic|\bmature\b|\bhentai|\becchi|\bsmut""", RegexOption.IGNORE_CASE)
private val RX_PROBE_LISTING = Regex(
    """(?:^|/)(?:category|genre|genres|type|movies?|series|tv-?shows?|tv|anime|drama|dramas|manga|manhwa|manhua|novels?|latest|popular|ongoing|completed|hot|new|trending|top|list|browse|directory)(?:[-/.?]|$)""",
    RegexOption.IGNORE_CASE,
)

/**
 * Item 33: what kind of website a home page belongs to, and how to page, search and group it.
 *
 * - WordPress (any theme: `generator` WordPress or `wp-content/` links): search `/?s=…`, pages `/page/N/`,
 *   groups from its category / genre menu links.
 * - Any other site: search from its own search form (`<form>` with a search box), first page only.
 *
 * A site becomes a source only when its home page shows at least [MIN_CARDS] title cards. Pure.
 */
object SiteProbe {
    const val MIN_CARDS = 4
    private const val MAX_GROUPS = 8

    enum class Kind { WORDPRESS, GENERIC }

    /** r55 item 33: what the site's titles are, so they open in the player, the manga reader or the novel reader. */
    enum class Media { VIDEO, MANGA, NOVEL }

    @Serializable
    data class Group(val name: String, val url: String)

    /** How the engine reads one site. [search] holds `%s` for the words; null = the site can't be searched. */
    @Serializable
    data class Profile(
        val base: String,
        val name: String,
        val kind: Kind,
        val search: String? = null,
        val groups: List<Group> = emptyList(),
        val icon: String? = null,
        /** r55 item 33: what the titles are; [mediaSet] = chosen by the user (a refresh keeps it). */
        val media: Media = Media.VIDEO,
        val mediaSet: Boolean = false,
        /** r55 item 33: the user's own name for the site (a refresh keeps it). */
        val custom: String? = null,
        /** r55 item 33: shown as a tile in Spaces. */
        val pinned: Boolean = false,
        /** r55 item 33: the site builds its lists with scripts; its pages are read after they ran (off-screen). */
        val rendered: Boolean = false,
    ) {
        val shown: String get() = custom?.takeIf { it.isNotBlank() } ?: name
    }

    sealed interface Result {
        data class Ok(val profile: Profile, val cards: Int) : Result
        data class NotASite(val why: Why) : Result
    }

    enum class Why { BROWSER_CHECK, NO_TITLES, SCRIPT_ONLY, LOGIN_WALL }

    fun probe(html: String, pageUrl: String): Result {
        val doc = Jsoup.parse(html, pageUrl)
        val cards = SiteCards.parse(doc, pageUrl).size
        return when {
            challenge(doc) -> Result.NotASite(Why.BROWSER_CHECK)
            // r62 item 2A: a members-only site (only a sign-in form) says so instead of "no titles".
            SiteValidator.loginWall(doc, cards) -> Result.NotASite(Why.LOGIN_WALL)
            cards < MIN_CARDS -> Result.NotASite(Why.NO_TITLES)
            else -> Result.Ok(profileOf(doc, pageUrl), cards)
        }
    }

    /** Cloudflare / DDoS-Guard "checking your browser" pages carry no titles. */
    fun challenge(doc: Document): Boolean =
        doc.title().let { it.contains("Just a moment", true) || it.contains("Attention Required", true) || it.contains("DDoS-Guard", true) } ||
            doc.selectFirst("#challenge-form, #cf-challenge-running, script[src*=challenge-platform]") != null

    private fun profileOf(doc: Document, pageUrl: String): Profile {
        val base = SiteText.origin(doc.location().ifBlank { pageUrl })
        val wp = doc.selectFirst("meta[name=generator][content^=WordPress]") != null || doc.html().contains("/wp-content/")
        val icon = doc.selectFirst("link[rel~=(?i)apple-touch-icon], link[rel~=(?i)icon]")?.absUrl("href")?.takeIf { it.isNotBlank() }
        return Profile(base, nameOf(doc, base), if (wp) Kind.WORDPRESS else Kind.GENERIC, if (wp) "$base/?s=%s" else searchForm(doc), groups(doc, base), icon, SiteTraits.mediaOf(doc))
    }

    /**
     * r55 item 33: search links to try when the home page shows no search form: the site's own box first, then the
     * usual shapes. [WebsiteSources] keeps the first one whose results hold a known title.
     */
    fun searchCandidates(html: String, pageUrl: String): List<String> {
        val doc = Jsoup.parse(html, pageUrl)
        val base = SiteText.origin(doc.location().ifBlank { pageUrl })
        val wp = doc.selectFirst("meta[name=generator][content^=WordPress]") != null || doc.html().contains("/wp-content/")
        return (listOfNotNull(if (wp) "$base/?s=%s" else null, searchForm(doc), looseSearchBox(doc, base)) +
            listOf("$base/search?q=%s", "$base/?s=%s", "$base/search?keyword=%s", "$base/search/%s")).distinct()
    }

    /** A search box that is not inside a form (script-driven sites): `/search?<its name>=`. */
    private fun looseSearchBox(doc: Document, base: String): String? =
        doc.selectFirst("input[type=search][name], input[name=q], input[name=keyword], input[name=query]")?.takeIf { it.closest("form") == null }
            ?.let { "$base/search?" + it.attr("name") + "=%s" }

    fun nameOf(doc: Document, base: String): String {
        val og = doc.selectFirst("meta[property=og:site_name]")?.attr("content")?.trim().orEmpty()
        val title = doc.title().split(" | ", " – ", " - ", " — ", " :: ").first().trim()
        return listOf(og, title).firstOrNull { it.length in 2..40 } ?: SiteText.bare(SiteText.host(base) ?: base)
    }

    /** The site's own search box: its form action with the box's name, or null. */
    private fun searchForm(doc: Document): String? {
        val input = doc.selectFirst(
            "form input[type=search][name], form input[name=s], form input[name=q], form input[name=query], form input[name=keyword], form input[name=search], form input[name=title]",
        )
        return input?.closest("form")?.let { form ->
            val action = form.absUrl("action").ifBlank { SiteText.origin(doc.location()) + "/" }
            action + (if (action.contains('?')) "&" else "?") + input.attr("name") + "=%s"
        }
    }

    /**
     * Menu links to listings (categories, genres, "Movies", "Latest", "Completed" …), as extra home rows.
     * r55 item 33: any listing word in the path, not only WordPress category / genre links.
     */
    private fun groups(doc: Document, base: String): List<Group> = doc.select("nav a[href], .menu a[href], header a[href], [class*=menu] a[href], [class*=nav] a[href]")
        .map { Group(SiteCards.cleanTitle(it.text()), it.absUrl("href").substringBefore('#')) }
        .filter { g ->
            val path = runCatching { java.net.URI(g.url).path }.getOrNull().orEmpty()
            g.name.length in 2..30 && SiteText.sameSite(g.url, SiteText.host(base).orEmpty()) && path.trim('/').isNotEmpty() && RX_PROBE_LISTING.containsMatchIn(path) &&
                !RX_PROBE_ADULT.containsMatchIn(g.name + " " + g.url)
        }
        .distinctBy { it.url }.distinctBy { it.name.lowercase() }.take(MAX_GROUPS)

    /** The search link for [query]. */
    fun searchUrl(p: Profile, query: String): String? = p.search?.replace("%s", URLEncoder.encode(query.trim(), "UTF-8"))

    /** Page [page] (1-based) of a listing; null when the site has no pages beyond the first. */
    fun pageUrl(p: Profile, listing: String, page: Int): String? = when {
        page <= 1 -> listing
        p.kind != Kind.WORDPRESS -> null
        listing.contains("?s=") -> listing.replaceFirst("/?s=", "/page/$page/?s=")
        else -> listing.trimEnd('/') + "/page/$page/"
    }
}
