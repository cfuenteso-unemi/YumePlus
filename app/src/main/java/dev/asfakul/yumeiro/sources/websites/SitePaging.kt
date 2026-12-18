/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.websites

import org.jsoup.nodes.Document

// Precompiled once (never during composition, scrolling or per call): see docs/STABILITY-R15.md.
private val RX_PAGING_PARAM = Regex("""([?&](?:page|p|pg)=)(\d+)|(/page/)(\d+)""", RegexOption.IGNORE_CASE)

/**
 * r55 item 33: a website's own paging links (a listing's next page, a novel's chapter-list pages), so pages are
 * followed the way the site links them instead of guessed. Pure (Jsoup only), unit tested.
 */
object SitePaging {
    private const val MAX_PAGES = 5_000
    private val NEXT_WORDS = setOf("next", "next »", "next ›", "next page", "›", "»", ">", "older posts", "next >", "next>>")

    /** The address of the listing's page [page] + 1, from its own paging links; null on the last page. */
    fun next(doc: Document, pageUrl: String, page: Int): String? {
        val host = SiteText.host(pageUrl) ?: return null
        val self = pageUrl.trimEnd('/')
        fun ok(u: String?) = u?.takeIf { it.isNotBlank() && it.trimEnd('/') != self && SiteText.sameSite(it, host) }
        val links = doc.select("a[href]")
        val want = (page + 1).toString()
        return ok(doc.selectFirst("link[rel=next], a[rel=next]")?.absUrl("href"))
            ?: ok(links.firstOrNull { a -> a.className().contains("next", true) || a.text().trim().lowercase() in NEXT_WORDS }?.absUrl("href"))
            ?: ok(links.firstOrNull { a -> a.text().trim() == want && a.parents().take(3).any { p -> p.className().contains("pag", true) || p.tagName() == "nav" } }?.absUrl("href"))
    }

    /** The highest page number the paging links of [doc] go to (1 when there are none) and one such link. */
    fun lastPage(doc: Document, pageUrl: String): Pair<Int, String?> {
        val host = SiteText.host(pageUrl) ?: return 1 to null
        val best = doc.select("a[href]").mapNotNull { a ->
            val u = a.absUrl("href")
            RX_PAGING_PARAM.find(u)?.takeIf { SiteText.sameSite(u, host) }
                ?.let { m -> m.groupValues[2].ifEmpty { m.groupValues[4] }.toIntOrNull() }
                ?.takeIf { it in 2 until MAX_PAGES }?.let { it to u }
        }.maxByOrNull { it.first }
        return best?.let { it.first to it.second } ?: (1 to null)
    }

    /** [link] (a paging link) turned into page [n]. */
    fun pageOf(link: String, n: Int): String = RX_PAGING_PARAM.replace(link) { m ->
        if (m.groupValues[1].isNotEmpty()) m.groupValues[1] + n else m.groupValues[3] + n
    }
}
