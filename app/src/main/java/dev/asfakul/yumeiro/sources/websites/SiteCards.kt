/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.websites

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.net.URI

// Precompiled once (never during composition, scrolling or per call): see docs/STABILITY-R15.md.
private val RX_CARDS_SPACE = Regex("""\s+""")
private val RX_CARDS_SRCSET = Regex("""\s+\d+[wx]\s*$""")
private val RX_CARDS_YEAR = Regex("""\b(19[3-9]\d|20[0-4]\d)\b""")

/**
 * Item 33: the title cards of one listing page (home, category, search) of any website.
 *
 * A card is a link to a page of the same site that shows a picture: `<a href><img></a>`, or a
 * block (`article`, list item) holding one such link and one picture. Navigation links (category,
 * tag, page, author …) are never cards. Pure (Jsoup only), unit tested on saved pages.
 */
object SiteCards {
    data class Card(val url: String, val title: String, val poster: String?)

    /** Path words of links that list titles instead of being one. */
    private val NAV = setOf(
        "category", "categories", "tag", "tags", "genre", "genres", "page", "author", "feed", "search", "wp-admin",
        "wp-login.php", "wp-content", "login", "register", "contact", "about", "privacy-policy", "dmca", "year", "quality",
        "language", "country", "release", "series-list", "movies-list", "az-list", "cdn-cgi",
    )

    fun parse(html: String, pageUrl: String, series: Boolean = false): List<Card> = parse(Jsoup.parse(html, pageUrl), pageUrl, series)

    /**
     * r55 item 33: with [series] (manga and novel sites) a card that opens one chapter ("Blue Lock Chapter 371")
     * stands for its series: the series link next to it, or no card when there is none.
     */
    fun parse(doc: Document, pageUrl: String, series: Boolean = false): List<Card> {
        val host = SiteText.host(pageUrl) ?: return emptyList()
        val out = LinkedHashMap<String, Card>()
        for (img in doc.select("a[href] img, article img, li img, .item img, .post img, div img")) {
            val c = cardOf(img, host, series) ?: continue
            val prev = out[c.url]
            if (prev == null || (prev.poster == null && c.poster != null)) out[c.url] = c
        }
        return out.values.toList()
    }

    private fun cardOf(img: Element, host: String, series: Boolean): Card? {
        val first = img.closest("a[href]") ?: blockLink(img)
        val a = if (first != null && series && SitePages.chapterLike(first)) seriesLink(img, host) else first
        val url = a?.absUrl("href")?.substringBefore('#')?.takeIf { isTitlePage(it, host) } ?: return null
        val title = (if (a.selectFirst("img") == null) cleanTitle(a.text()).takeIf { it.length >= 2 } else null) ?: titleOf(a, img)
        return title?.let { Card(url, it, posterOf(img)) }
    }

    /**
     * The single title link of the block that holds [img], when the picture is not inside the link: the nearest
     * enclosing element with links. Outside a post / list item the picture's own name must match the link's.
     */
    private fun blockLink(img: Element): Element? {
        val p = img.parents().take(BLOCK_UP).firstOrNull { it.selectFirst("a[href]") != null } ?: return null
        val one = p.select("a[href]").distinctBy { it.absUrl("href") }.filterNot(SitePages::chapterLike).singleOrNull()
        val block = p.tagName() in setOf("article", "li") || p.hasClass("item") || p.hasClass("post")
        val named = img.attr("alt").let { alt -> one != null && alt.length >= 2 && (one.attr("title").equals(alt, true) || one.text().equals(alt, true)) }
        return one?.takeIf { block || named }
    }

    /** The series link beside a chapter card's picture (same small block), or null. */
    private fun seriesLink(img: Element, host: String): Element? = img.parents().take(BLOCK_UP).firstNotNullOfOrNull { p ->
        p.select("a[href]").firstOrNull { !SitePages.chapterLike(it) && isTitlePage(it.absUrl("href"), host) && it.text().isNotBlank() }
    }

    private const val BLOCK_UP = 4

    /** A page of the same site (www. or not) that is not the home page or a listing / account page. */
    fun isTitlePage(url: String, host: String): Boolean {
        val u = runCatching { URI(url) }.getOrNull() ?: return false
        val sameSite = SiteText.bare(u.host.orEmpty()) == SiteText.bare(host)
        val segs = u.path.orEmpty().split('/').filter { it.isNotEmpty() }
        val nav = segs.isEmpty() || segs.any { it.lowercase() in NAV } || u.rawQuery?.contains("s=") == true
        val file = segs.lastOrNull()?.substringAfterLast('.', "")?.lowercase() in setOf("jpg", "jpeg", "png", "webp", "gif", "svg", "css", "js", "xml")
        return sameSite && !nav && !file
    }

    private fun titleOf(a: Element, img: Element): String? {
        val near = a.parent()?.selectFirst("h1, h2, h3, h4, .title, .entry-title")?.text().orEmpty()
        val all = listOf(a.attr("title"), img.attr("alt"), img.attr("title"), a.text(), near).map(::cleanTitle).filter { it.length >= 2 }
        return all.firstOrNull { !it.endsWith("...") && !it.endsWith("…") } ?: all.firstOrNull()
    }

    fun cleanTitle(s: String): String = s.replace(RX_CARDS_SPACE, " ").removePrefix("Permalink to ").trim()

    /** The real picture of a lazy-loaded image (placeholders and spinners are skipped). */
    fun posterOf(img: Element): String? = POSTER_KEYS.asSequence()
        .map { k -> k to img.attr(k).trim() }.filter { it.second.isNotEmpty() }
        .map { (k, v) -> if (k.endsWith("srcset")) v.split(", ").last().trim().replace(RX_CARDS_SRCSET, "") else v }
        .mapNotNull { SiteText.resolve(img.baseUri(), it) }
        .firstOrNull { !it.startsWith("data:") && !it.substringBefore('?').endsWith(".svg") && !it.contains("loader") && !it.contains("placeholder") }

    private val POSTER_KEYS = listOf("data-src", "data-lazy-src", "data-original", "data-srcset", "srcset", "src")
}

/** Small text and link helpers shared by the website engine. Pure. */
object SiteText {
    fun host(url: String): String? = runCatching { URI(url.trim()).host }.getOrNull()?.lowercase()

    fun bare(host: String): String = host.lowercase().removePrefix("www.")

    /** Whether [url] is on the site [site] (a host, with or without www.). */
    fun sameSite(url: String, site: String): Boolean = host(url)?.let(::bare) == bare(site)

    fun resolve(base: String, href: String): String? = runCatching { URI(base).resolve(href.trim().replace(" ", "%20")).toString() }.getOrNull()

    /**
     * `https://www.site.tld` for any page of the site; a site on its own port keeps it (r62: `http://host:8080` was
     * read as `http://host`, so its pages were asked on the wrong port).
     */
    fun origin(url: String): String = runCatching {
        URI(url).let { "${it.scheme}://${it.host}" + if (it.port != -1 && it.port != defaultPort(it.scheme)) ":${it.port}" else "" }
    }.getOrDefault(url.trimEnd('/'))

    private fun defaultPort(scheme: String?): Int = if (scheme.equals("http", true)) 80 else 443

    fun withScheme(raw: String): String = raw.trim().let { if (it.startsWith("http://") || it.startsWith("https://")) it else "https://$it" }

    /** The four-digit year in a title, if any. */
    fun yearOf(title: String): Int? = RX_CARDS_YEAR.find(title)?.value?.toIntOrNull()
}
