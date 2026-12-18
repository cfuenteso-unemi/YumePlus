/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.websites

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

// Precompiled once (never during composition, scrolling or per call): see docs/STABILITY-R15.md.
private val RX_DETAIL_EPISODE = Regex("""^\s*(?:episode|ep|e|পর্ব|এপিসোড|bölüm|capitulo|capítulo|episodio)\s*[.:#-]?\s*(\d{1,4})\b""", RegexOption.IGNORE_CASE)
private val RX_DETAIL_SEASON = Regex("""(?:season|সিজন|\bS)\s*0*(\d{1,2})\b""", RegexOption.IGNORE_CASE)

/**
 * Item 33: one title page of any website: name, picture, story, and its episodes when the page
 * lists them as blocks (a heading "Episode 3" / "EP 3" / "পর্ব ৩" with that episode's own links).
 * A page without such blocks is one movie (or one video). Pure (Jsoup only).
 */
object SiteDetail {
    data class Episode(val number: Int, val name: String, val links: List<SiteLinks.Link>)

    data class Detail(
        val title: String,
        val poster: String?,
        val plot: String?,
        val year: Int?,
        val season: Int?,
        val episodes: List<Episode>,
    )

    fun parse(html: String, pageUrl: String): Detail = parse(Jsoup.parse(html, pageUrl), pageUrl)

    fun parse(doc: Document, pageUrl: String): Detail {
        val title = SiteCards.cleanTitle(
            meta(doc, "og:title") ?: doc.selectFirst("h1")?.text() ?: doc.title().substringBefore(" | ").substringBefore(" – "),
        ).ifBlank { pageUrl }
        val poster = meta(doc, "og:image") ?: doc.selectFirst("article img, .poster img, .entry-content img")?.let(SiteCards::posterOf)
        val plot = meta(doc, "og:description") ?: meta(doc, "description")
        return Detail(title, poster, plot, SiteText.yearOf(title), RX_DETAIL_SEASON.find(title)?.groupValues?.get(1)?.toIntOrNull(), episodes(doc, pageUrl))
    }

    private fun meta(doc: Document, key: String): String? =
        doc.selectFirst("meta[property=$key], meta[name=$key]")?.attr("content")?.trim()?.takeIf { it.isNotEmpty() }

    /**
     * Episode blocks: each heading whose text starts with an episode word and number, widened to the
     * largest ancestor that still holds no other episode heading; that block's links are the episode's.
     */
    fun episodes(doc: Document, pageUrl: String): List<Episode> {
        val heads = doc.select("h1, h2, h3, h4, h5, h6, strong, b, span, p, div, button").filter { el ->
            el.ownText().isNotBlank() && RX_DETAIL_EPISODE.containsMatchIn(el.ownText()) && el.ownText().length < 60
        }
        if (heads.size < 2) return emptyList()
        val set = heads.toHashSet()
        val out = LinkedHashMap<Int, Episode>()
        for (h in heads) {
            val n = RX_DETAIL_EPISODE.find(h.ownText())?.groupValues?.get(1)?.toIntOrNull() ?: continue
            val links = SiteLinks.from(blockOf(h, set), pageUrl)
            if (links.isNotEmpty() && n !in out) out[n] = Episode(n, SiteCards.cleanTitle(h.ownText()), links)
        }
        return if (out.size >= 2) out.values.sortedBy { it.number } else emptyList()
    }

    private fun blockOf(head: Element, heads: Set<Element>): Element {
        var block = head
        var up = head.parent()
        while (up != null && widens(up, head, heads)) {
            block = up
            up = up.parent()
        }
        return block
    }

    /** [up] still holds only this episode's heading (and is not the page body). */
    private fun widens(up: Element, head: Element, heads: Set<Element>): Boolean =
        up.tagName() != "body" && up.getAllElements().none { it !== head && it in heads }
}
