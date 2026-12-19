/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.websites

import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import kotlinx.coroutines.async

/** r55 item 33: reads a website's home page into a [SiteProbe.Profile], and the messages shown when it can't. */
object SiteReader {
    /**
     * The probe of one home page: the plain page first, then (r55 item 33) the page after its scripts ran, for sites
     * that build their lists in the browser. Then the search link is checked with a title from the front page.
     */
    suspend fun read(url: String): SiteProbe.Profile {
        val (html, finalUrl) = SiteHttp.page(url, null)
        var r = SiteProbe.probe(html, finalUrl)
        var page = html
        var rendered = false
        if (r is SiteProbe.Result.NotASite) {
            val shown = SiteHttp.rendered(finalUrl)
            val again = shown?.let { SiteProbe.probe(it, finalUrl) }
            if (again is SiteProbe.Result.Ok) {
                r = again; page = shown; rendered = true
            } else if (r.why == SiteProbe.Why.NO_TITLES && SiteTraits.scriptOnly(html)) {
                r = SiteProbe.Result.NotASite(SiteProbe.Why.SCRIPT_ONLY)
            }
        }
        val ok = r as? SiteProbe.Result.Ok ?: error(reason((r as SiteProbe.Result.NotASite).why))
        val p = ok.profile.copy(rendered = rendered)
        return p.copy(search = checkedSearch(p, page, finalUrl))
    }

    /**
     * r55 item 33: the first search link (the site's own box, then the usual shapes) whose results hold a word of a
     * title on the front page; the box's own link when none can be checked. At most [SEARCH_TRIES] pages.
     */
    private suspend fun checkedSearch(p: SiteProbe.Profile, html: String, pageUrl: String): String? {
        val series = p.media != SiteProbe.Media.VIDEO
        val word = SiteCards.parse(html, pageUrl, series).asSequence().flatMap { c -> c.title.split(' ', ':', '-', ',', '(', ')').asSequence() }
            .map { it.trim() }.firstOrNull { w -> w.length >= 5 && w.all(Char::isLetter) }
        // r62 item 4: the candidates are asked together (was one after another, up to 4 page loads in a row); the
        // first one in the list's own order that finds the title still wins.
        val hit = word?.let { w ->
            val candidates = SiteProbe.searchCandidates(html, pageUrl).take(SEARCH_TRIES)
            kotlinx.coroutines.coroutineScope {
                candidates.map { candidate ->
                    async {
                        val url = candidate.replace("%s", java.net.URLEncoder.encode(w, "UTF-8"))
                        kotlinx.coroutines.withTimeoutOrNull(SEARCH_MS) {
                            runCatching { SiteCards.parse(SiteHttp.read(p, url), url, series) }.getOrDefault(emptyList()).any { it.title.contains(w, true) }
                        } == true
                    }
                }.let { jobs -> candidates.indices.firstOrNull { jobs[it].await() }?.let { candidates[it] }.also { jobs.forEach { j -> j.cancel() } } }
            }
        }
        return hit ?: p.search
    }

    private const val SEARCH_TRIES = 4
    private const val SEARCH_MS = 15_000L

    fun reason(why: SiteProbe.Why): String = when (why) {
        SiteProbe.Why.BROWSER_CHECK -> tr(R.string.ws_browser_check, "This website shows a browser check first, so Yumeiro can't read its pages yet.")
        SiteProbe.Why.NO_TITLES -> tr(R.string.ws_no_titles, "Yumeiro couldn't find any titles on this website's front page.")
        SiteProbe.Why.SCRIPT_ONLY -> tr(R.string.ws_script_only, "This website builds its pages with scripts Yumeiro can't run, so it can't read its titles.")
        SiteProbe.Why.LOGIN_WALL -> SiteValidator.loginWallReason
    }

    /** r56 item 33: the title's player is copy-protected; Yumeiro doesn't work around that. */
    fun drmProtected(): String = tr(R.string.ws_drm, "This title's player is copy-protected (DRM), so it only plays on the website itself.")

    /** r62 item 3: every page on the way to the video refused or failed, with the hosts' HTTP answers. */
    fun hostsRefused(codes: String): String = tr(R.string.ws_hosts_refused, "The video hosts of this title refused to answer (HTTP %1\$s). Try another title or later.", codes)

    fun noPages(): String = tr(R.string.ws_no_pages, "Yumeiro found no pictures on this chapter's page.")
    fun noText(): String = tr(R.string.ws_no_text, "Yumeiro found no story text on this chapter's page.")
}
