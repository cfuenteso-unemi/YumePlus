/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.websites

import kotlinx.serialization.Serializable
import org.jsoup.Jsoup
import org.jsoup.nodes.Element

// Precompiled once (never during composition, scrolling or per call): see docs/STABILITY-R15.md.
private val RX_LINKS_JS_NAV = Regex("""(?:location(?:\.href)?\s*=|location\.(?:assign|replace)\(|window\.open\()\s*['"]([^'"]+)['"]""")
private val RX_LINKS_ESCAPED = Regex(""""(https?:\\?/\\?/[^"\s<>]{6,400})"""")
// r63 item 2: a copy-protection key server named in a player script (`licenseUrl = "https://…"`) is not a player.
private val RX_LINKS_LICENSE_KEY = Regex("""(?:licen[cs]e\w*|laUrl|serverCertificate)["']?\s*[:=]\s*$""", RegexOption.IGNORE_CASE)
private val RX_LINKS_QUALITY = Regex("""(2160|1440|1080|720|576|480|360)\s*[pP]""")
private val RX_LINKS_WORDS = Regex("""watch|stream|play|server|download|continue|link|mirror|embed|দেখুন|ডাউনলোড""", RegexOption.IGNORE_CASE)
private val RX_LINKS_SERVER = Regex("""\b(?:server|mirror)\b""", RegexOption.IGNORE_CASE)
private val RX_LINKS_TRAILER = Regex("""\b(?:trailer|teaser)\b""", RegexOption.IGNORE_CASE)
// r57: a host's player page named after its file (`/e/dZ008XkVDdFg/Show.E01.mp4`, Streamtape mirrors) is a page, not the file.
private val RX_LINKS_EMBED_FILE = Regex("""/(?:e|embed)/[A-Za-z0-9_-]{6,}/[^/]+$""", RegexOption.IGNORE_CASE)

/**
 * Item 33: the places a website page sends its viewer to play a title: player frames, video
 * files, and buttons to the hosts that keep the video ("Watch online", "Download 720p", "Server 2").
 * Social, app-store, analytics, font and picture links are never players. Pure (Jsoup only).
 */
object SiteLinks {
    @Serializable
    data class Link(val url: String, val label: String = "", val frame: Boolean = false) {
        val quality: Int? get() = RX_LINKS_QUALITY.find(label)?.groupValues?.get(1)?.toIntOrNull()
    }

    private val NOT_PLAYERS = listOf(
        "facebook.com", "fb.com", "t.me", "telegram.", "twitter.com", "x.com/", "instagram.com", "whatsapp", "pinterest.",
        "reddit.com", "linkedin.com", "tiktok.com", "play.google.com", "apps.apple.com", "googletagmanager", "google-analytics",
        "doubleclick", "googlesyndication", "fonts.googleapis", "fonts.gstatic", "cdnjs.", "jsdelivr", "gravatar.com",
        "wp.com/i", "jdownloader.org", "internetdownloadmanager.com", "videolan.org", "disqus", "addtoany", "schema.org",
        "w3.org", "ogp.me", "gmpg.org", "wordpress.org", "/wp-json", "/xmlrpc.php", "/feed", "/cdn-cgi/", "/comments",
        "about:blank", "s.w.org", "wp.me/", "javascript:", "mailto:", "/wp-content/themes/", "/wp-content/plugins/", "/wp-includes/",
    )
    private val PICTURE = setOf("jpg", "jpeg", "png", "webp", "gif", "svg", "ico", "css", "js", "woff", "woff2", "ttf", "json", "xml")
    private val MEDIA = setOf("m3u8", "mp4", "mkv", "webm", "mpd", "mov", "avi", "ts", "m4v")

    /** The player links of a page. */
    fun of(html: String, pageUrl: String): List<Link> = from(Jsoup.parse(html, pageUrl), pageUrl)

    /** The player links inside [root] (a whole page or one episode block). */
    fun from(root: Element, pageUrl: String): List<Link> {
        val site = SiteText.host(pageUrl)?.let(SiteText::bare).orEmpty()
        val out = LinkedHashMap<String, Link>()
        fun add(raw: String, label: String, frame: Boolean) {
            val u = SiteText.resolve(pageUrl, raw.replace("\\/", "/").replace("&#038;", "&").replace("&amp;", "&")) ?: return
            if (usable(u, site, label, frame) && u !in out) out[u] = Link(u, SiteCards.cleanTitle(label).take(80), frame)
        }
        collect(root, ::add)
        return out.values.sortedWith(
            compareByDescending<Link> { it.frame || isMedia(it.url) }.thenByDescending { RX_LINKS_SERVER.containsMatchIn(it.label) }.thenByDescending { SiteText.host(it.url)?.let(SiteText::bare) != site }.thenByDescending { it.quality ?: 0 },
        )
    }

    /** Every place a page puts a link: frames, video tags, anchors, server pickers, onclick handlers and script values. */
    private fun collect(root: Element, add: (String, String, Boolean) -> Unit) {
        root.select("iframe[src], iframe[data-src], iframe[data-lazy-src]").forEach { f -> add(f.attr("data-src").ifBlank { f.attr("data-lazy-src") }.ifBlank { f.attr("src") }, f.attr("title").ifBlank { "Player" }, true) }
        root.select("video[src], video source[src]").forEach { v -> add(v.attr("src"), v.attr("label").ifBlank { v.attr("title") }, true) }
        root.select("a[href]").forEach { a -> a.attr("href").takeIf { it.isNotBlank() }?.let { add(it, a.text().ifBlank { a.attr("title") }, false) } }
        // r56: a server picker (`<select><option value="…/v/2/">Server 2</option>`) names each mirror's page.
        root.select("option[value]").forEach { o -> o.attr("value").takeIf { it.startsWith("http") || it.startsWith("/") }?.let { add(it, o.text(), false) } }
        root.select("[onclick]").forEach { b -> RX_LINKS_JS_NAV.find(b.attr("onclick"))?.let { add(it.groupValues[1], b.text(), false) } }
        root.select("script:not([type=application/ld+json])").forEach { s ->
            val js = s.data()
            RX_LINKS_JS_NAV.findAll(js).forEach { add(it.groupValues[1], "", false) }
            RX_LINKS_ESCAPED.findAll(js).filterNot { RX_LINKS_LICENSE_KEY.containsMatchIn(js.substring(maxOf(0, it.range.first - 40), it.range.first)) }
                .forEach { add(it.groupValues[1], "", true) }
        }
    }

    fun isMedia(url: String): Boolean = extOf(url) in MEDIA && !RX_LINKS_EMBED_FILE.containsMatchIn(url.substringBefore('?').substringBefore('#'))

    private fun extOf(url: String): String = url.substringBefore('?').substringBefore('#').substringAfterLast('/').substringAfterLast('.', "").lowercase()

    /** Another site's page, or a page of this site whose words say it plays or downloads. */
    private fun usable(url: String, site: String, label: String, frame: Boolean): Boolean {
        val lower = url.lowercase()
        // 22-Dec #2: an ad frame or a video-ad link (ad network, VAST / pre-roll path) is never a player, so an
        // ad-heavy page's sponsor frame is not followed and its clip is never handed to the player.
        val clean = lower.startsWith("http") && NOT_PLAYERS.none { lower.contains(it) } && (extOf(url) !in PICTURE || isMedia(url)) &&
            !dev.asfakul.yumeiro.online.web.AdShield.blockRequest(url)
        return clean && !RX_LINKS_TRAILER.containsMatchIn(label) &&
            (isMedia(url) || says(label, lower, frame, SiteText.host(url)?.let(SiteText::bare) != site))
    }

    /**
     * A frame on another site always counts; a link needs words that say it plays or downloads. A link of the
     * same site may say it with its file name alone (`/download.php?id=7`, `/embed/7`), as a countdown button does.
     */
    private fun says(label: String, lower: String, frame: Boolean, other: Boolean): Boolean {
        val words = RX_LINKS_WORDS.containsMatchIn(label)
        val path = lower.substringAfter("://").substringAfter('/', "").substringBefore('?').substringBefore('#')
        return if (other) frame || words || RX_LINKS_WORDS.containsMatchIn(lower.substringAfter("://").substringAfter('/'))
        else words || path.split('/').any { it.substringBefore('.') in SAME_SITE_PLAYERS }
    }

    private val SAME_SITE_PLAYERS = setOf("download", "stream", "watch", "embed", "player")
}
