/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.websites

import org.jsoup.Jsoup
import org.jsoup.nodes.Document

// Precompiled once (never during composition, scrolling or per call): see docs/STABILITY-R15.md.
private val RX_TRAITS_MANGA = Regex("""\b(?:manga|manhwa|manhua|comics?|webtoons?|scans?)\b""", RegexOption.IGNORE_CASE)
private val RX_TRAITS_NOVEL = Regex("""\b(?:novels?|light ?novels?|web ?novels?|lightnovel|webnovel)\b""", RegexOption.IGNORE_CASE)
private val RX_TRAITS_VIDEO = Regex("""\b(?:movies?|films?|series|tv|drama|anime|watch|stream(?:ing)?|episodes?)\b""", RegexOption.IGNORE_CASE)
// r56 item 33: a player set up for copy protection (EME key systems or a licence server in its setup).
private val RX_TRAITS_DRM = Regex(
    """com\.widevine\.alpha|com\.microsoft\.playready|com\.apple\.fps|widevine[-_ ]?(?:license|licence|proxy|server)|\b(?:licenseUrl|licenceUrl|laUrl|drm_license|serverCertificate)["']?\s*[:=]|requestMediaKeySystemAccess""",
    RegexOption.IGNORE_CASE,
)
private val RX_TRAITS_LATEST = Regex("""\b(?:latest|new|updates?|recent)\b""", RegexOption.IGNORE_CASE)

/** r55 item 33: what kind of website a page belongs to (video, manga or novel) and whether it is only a script shell. */
object SiteTraits {
    /**
     * r55 item 33: manga / novel sites say so in their name, title or description ("Read Manga Online",
     * "Light Novel"); everything else is read as video. The user can change it in the site's menu.
     */
    fun mediaOf(doc: Document): SiteProbe.Media {
        val words = listOf(
            doc.title(), doc.selectFirst("meta[property=og:site_name]")?.attr("content"),
            doc.selectFirst("meta[name=description]")?.attr("content"), doc.selectFirst("meta[property=og:description]")?.attr("content"),
        ).filterNotNull().joinToString(" ")
        val manga = RX_TRAITS_MANGA.findAll(words).count()
        val novel = RX_TRAITS_NOVEL.findAll(words).count()
        val video = RX_TRAITS_VIDEO.findAll(words).count()
        return when {
            novel > 0 && novel >= manga && novel >= video -> SiteProbe.Media.NOVEL
            manga > 0 && manga >= video -> SiteProbe.Media.MANGA
            else -> SiteProbe.Media.VIDEO
        }
    }

    /** r55 item 33: a page that is an empty shell for its scripts (React / Vue / Next apps): almost no text, a mount point. */
    fun scriptOnly(html: String): Boolean {
        val doc = Jsoup.parse(html)
        val mount = doc.selectFirst("#root, #app, #__next, #__nuxt, [data-reactroot], app-root") != null
        return doc.body().text().length < SHELL_TEXT && (mount || doc.select("script[src]").size >= SHELL_SCRIPTS)
    }

    /**
     * r56 item 33: the page's player asks for copy protection (Widevine, PlayReady, FairPlay or a licence server).
     * Yumeiro never works around it; such a title says so instead of "No playable sources".
     */
    fun drm(html: String): Boolean = RX_TRAITS_DRM.containsMatchIn(html)

    /** The id of a site's manga / novel source (stable across refreshes of the same host). */
    fun idOf(p: SiteProbe.Profile): String = "website:" + SiteText.bare(SiteText.host(p.base).orEmpty())

    /** The site's own "latest" listing, when its menu has one. */
    fun latestOf(p: SiteProbe.Profile): String? = p.groups.firstOrNull { RX_TRAITS_LATEST.containsMatchIn(it.name) }?.url

    /** r55 item 33: the user's own name for the site (blank = the site's name). */
    fun renamed(p: SiteProbe.Profile, name: String): SiteProbe.Profile = p.copy(custom = name.trim().takeIf { n -> n.isNotEmpty() && n != p.name })

    private const val SHELL_TEXT = 400
    private const val SHELL_SCRIPTS = 3
}
