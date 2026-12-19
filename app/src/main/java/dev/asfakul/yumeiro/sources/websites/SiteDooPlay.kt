/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.websites

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import org.jsoup.Jsoup
import org.jsoup.nodes.Document

// Precompiled once: see docs/STABILITY-R15.md.
private val RX_DOO_API = Regex(""""player_api"\s*:\s*"([^"]+)"""")
private val RX_DOO_AJAX = Regex(""""url"\s*:\s*"([^"]*admin-ajax\.php)"""")
private val RX_DOO_METHOD = Regex(""""play_method"\s*:\s*"([a-z_]+)"""")

/**
 * r59 item 33b (mlfbd.best): DooPlay, a common WordPress movie theme, keeps no player in the page. Its
 * "Video Sources" list (`li.dooplay_player_option[data-post][data-type][data-nume]`) asks the site for each server's
 * embed when tapped: `POST admin-ajax.php action=doo_player_ajax` or `GET wp-json/dooplayer/v2/{post}/{type}/{nume}`,
 * answering `{"embed_url": "...", "type": "iframe"}`. The trailer option is skipped. Parsing is pure; [links] asks.
 */
object SiteDooPlay {
    data class Option(val post: String, val type: String, val nume: String, val label: String)
    data class Endpoints(val ajax: String?, val api: String?, val restFirst: Boolean)

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private const val MAX_OPTIONS = 6

    fun options(doc: Document): List<Option> = doc.select("li.dooplay_player_option[data-post][data-nume]")
        .mapNotNull { li ->
            val nume = li.attr("data-nume").trim()
            if (nume.isEmpty() || nume.equals("trailer", true)) return@mapNotNull null
            Option(li.attr("data-post").trim(), li.attr("data-type").trim().ifEmpty { "movie" }, nume, li.select(".title").text().ifBlank { "Server $nume" })
        }
        .filter { it.post.all(Char::isDigit) && it.post.isNotEmpty() }
        .distinctBy { it.post + "/" + it.nume }.take(MAX_OPTIONS)

    fun endpoints(html: String, pageUrl: String): Endpoints {
        val unescape = { s: String -> s.replace("\\/", "/") }
        val ajax = RX_DOO_AJAX.find(html)?.groupValues?.get(1)?.let(unescape) ?: "/wp-admin/admin-ajax.php"
        val api = RX_DOO_API.find(html)?.groupValues?.get(1)?.let(unescape)
        val method = RX_DOO_METHOD.find(html)?.groupValues?.get(1)
        return Endpoints(SiteText.resolve(pageUrl, ajax), api?.let { SiteText.resolve(pageUrl, it) }, method == "wp_json")
    }

    /** The server's embed address in a DooPlay answer: a plain URL, or an `<iframe src>` in `embed_url`. */
    fun embed(answer: String, pageUrl: String): String? {
        val obj = runCatching { json.parseToJsonElement(answer.trim()) as? JsonObject }.getOrNull()
        val raw = obj?.get("embed_url")?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }?.trim().orEmpty()
        val url = if (raw.startsWith("<")) Jsoup.parse(raw).selectFirst("iframe[src]")?.attr("src") else raw.ifEmpty { null }
        return url?.let { SiteText.resolve(pageUrl, it.replace("\\/", "/")) }?.takeIf { it.startsWith("http") }
    }

    /** Each server's embed, as a player frame for [SitePlay]. Empty for a page that is not DooPlay. */
    suspend fun links(html: String, pageUrl: String): List<SiteLinks.Link> {
        val opts = if (html.contains("dooplay_player_option")) options(Jsoup.parse(html, pageUrl)) else emptyList()
        val ep = endpoints(html, pageUrl)
        // r62 item 4: every server is asked at the same time (was one after another: up to 6 round-trips in a row).
        return kotlinx.coroutines.coroutineScope {
            opts.map { o ->
                async {
                    val rest = ep.api?.let { suspend { SiteHttp.fetch(it.trimEnd('/') + "/${o.post}/${o.type}/${o.nume}", pageUrl) } }
                    val ajax = ep.ajax?.let { suspend { SiteHttp.post(it, mapOf("action" to "doo_player_ajax", "post" to o.post, "nume" to o.nume, "type" to o.type), pageUrl) } }
                    val order = if (ep.restFirst) listOfNotNull(rest, ajax) else listOfNotNull(ajax, rest)
                    order.firstNotNullOfOrNull { ask -> runCatching { embed(ask(), pageUrl) }.getOrNull() }
                        ?.let { SiteLinks.Link(it, o.label.take(80), frame = true) }
                }
            }.awaitAll().filterNotNull().distinctBy { it.url }
        }
    }
}
