/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.websites

import dev.asfakul.yumeiro.network.NetworkClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request

/** Item 33: reads website pages through Yumeiro's network client, as a phone browser asks for them. */
object SiteHttp {
    private const val MAX_BYTES = 6L * 1024 * 1024

    /** The page's text. */
    suspend fun fetch(url: String, referer: String?): String = page(url, referer).first

    /**
     * The page's text and the address it ended at (after redirects). A 403 / 503 answer is returned too:
     * that is how a browser check looks, and the probe says so instead of "not a site".
     *
     * r62 item 4: a page read in the last [PageCache.TTL_MS] is served again (title page -> its links, home -> the
     * validator's title pick): the same page is never fetched twice in a row. Only full (2xx) pages are kept.
     */
    suspend fun page(url: String, referer: String?): Pair<String, String> = PageCache.get(url) ?: withContext(Dispatchers.IO) {
        val req = Request.Builder().url(url)
            // r57 item 33b: the shared network engine's agent (the WebView's own), so a browser check passed in its
            // hidden WebView matches the agent before and after the check (BrowserCheck owns the UA).
            .header("User-Agent", dev.asfakul.yumeiro.online.web.BrowserCheck.userAgent())
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .apply { referer?.let { header("Referer", it) } }.build()
        client().newCall(req).execute().use { r ->
            val out = capped(r) to r.request.url.toString()
            if (r.isSuccessful) PageCache.put(url, out)
            out
        }
    }

    /** r62 item 4: a few recent pages, briefly (memory only, bounded by count and size). */
    internal object PageCache {
        const val TTL_MS = 60_000L
        private const val MAX_PAGES = 8
        private const val MAX_CHARS = 4 * 1024 * 1024
        private class Entry(val page: Pair<String, String>, val at: Long)
        private val map = LinkedHashMap<String, Entry>(16, 0.75f, true)

        @Synchronized fun get(url: String, now: Long = System.currentTimeMillis()): Pair<String, String>? {
            val e = map[url]
            if (e != null && now - e.at > TTL_MS) map.remove(url)
            return e?.takeIf { now - it.at <= TTL_MS }?.page
        }

        @Synchronized fun put(url: String, page: Pair<String, String>, now: Long = System.currentTimeMillis()) {
            if (page.first.length > MAX_CHARS / 2) return
            map[url] = Entry(page, now)
            while (map.size > MAX_PAGES || map.values.sumOf { it.page.first.length } > MAX_CHARS) map.remove(map.keys.first())
        }

        @Synchronized fun clear() = map.clear()
    }

    /**
     * r59 item 33b: a form POST as the page's own script sends it (DooPlay's admin-ajax player request, see
     * [SiteDooPlay]); same client, agent and size cap as [page].
     */
    suspend fun post(url: String, form: Map<String, String>, referer: String): String = withContext(Dispatchers.IO) {
        val body = okhttp3.FormBody.Builder().apply { form.forEach { (k, v) -> add(k, v) } }.build()
        val req = Request.Builder().url(url).post(body)
            .header("User-Agent", dev.asfakul.yumeiro.online.web.BrowserCheck.userAgent())
            .header("Accept", "application/json, text/javascript, */*; q=0.01")
            .header("X-Requested-With", "XMLHttpRequest")
            .header("Referer", referer).build()
        client().newCall(req).execute().use { r -> capped(r) }
    }

    private fun client(): okhttp3.OkHttpClient {
        // r55 item 33: the extension client, so a solved browser check and the site's sign-in cookies (Sign in, in
        // the site's menu) go with every page, as for any other extension.
        val ctx = WebsiteSources.contextOrNull()
        return if (ctx != null) dev.asfakul.yumeiro.online.OnlineRuntime.extensionClient(ctx) else NetworkClient.get(null)
    }

    private fun capped(r: okhttp3.Response): String {
        if (!r.isSuccessful && r.code != 403 && r.code != 503) throw java.io.IOException("HTTP ${r.code}")
        // r55 SEC: a page sent without a length (chunked) is capped too, so a hostile site can't fill memory.
        val src = r.body.source()
        if (r.body.contentLength() <= MAX_BYTES) src.request(MAX_BYTES + 1)
        if (r.body.contentLength() > MAX_BYTES || src.buffer.size > MAX_BYTES) throw java.io.IOException("Page too large")
        return src.buffer.readString(r.body.contentType()?.charset() ?: Charsets.UTF_8)
    }

    /** One page of [p]'s site: as the site's scripts leave it for a [SiteProbe.Profile.rendered] site, else plain. */
    suspend fun read(p: SiteProbe.Profile, url: String): String =
        (if (p.rendered) rendered(url) else null) ?: fetch(url, p.base)

    /**
     * r55 item 33: the page after its scripts ran, in the same hardened off-screen WebView Hikari sources use
     * (http(s) only, no bridge, two at a time); null when it can't be shown in time.
     */
    suspend fun rendered(url: String): String? {
        val ctx = WebsiteSources.contextOrNull() ?: return null
        if (dev.asfakul.yumeiro.sources.ecosystem.HikariHost.app == null) dev.asfakul.yumeiro.sources.ecosystem.HikariHost.app = ctx
        return runCatching { dev.asfakul.yumeiro.sources.ecosystem.HikariHost.rendered(url, RENDER_MS) }.getOrNull()
    }

    private const val RENDER_MS = 20_000L
}
