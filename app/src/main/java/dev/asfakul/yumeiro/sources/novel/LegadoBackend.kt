/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.novel

import android.content.Context
import dev.asfakul.yumeiro.online.OnlineRuntime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.nio.charset.Charset

/**
 * R28 item 39: reads a [LegadoSource] (search, browse, details, chapters, text) with its rules.
 * Requests go through the same client as LNReader plugins (browser checks apply). Pages are decoded with
 * the source's charset, else the page's own (`<meta charset>`), as many of these sites are GBK.
 */
class LegadoBackend(private val context: Context, private val id: String, private val src: LegadoSource) : NovelBackend {
    override val hasPopular: Boolean get() = src.explore.isNotEmpty()

    /** r55 SEC (SRC-2 sweep): a source's rules never reach the user's own network (router, NAS, loopback servers). */
    private val http by lazy {
        OnlineRuntime.init(context)
        OnlineRuntime.extensionClient(context).newBuilder().addNetworkInterceptor(dev.asfakul.yumeiro.network.PublicOnly)
            .addNetworkInterceptor(dev.asfakul.yumeiro.network.AccountCookies.Strip).build() // r56 SEC3: no Google session
    }

    private suspend fun fetch(r: LegadoRequest): Pair<String, String> = withContext(Dispatchers.IO) {
        val b = Request.Builder().url(r.url)
        (src.headers + r.headers).forEach { (k, v) -> runCatching { b.header(k, v) } }
        if (r.method == "POST") {
            val body = r.body.orEmpty()
            val type = if (body.trimStart().startsWith("{")) "application/json" else "application/x-www-form-urlencoded"
            b.post(body.toByteArray(r.charset?.let { runCatching { Charset.forName(it) }.getOrNull() } ?: Charsets.UTF_8).toRequestBody(type.toMediaTypeOrNull()))
        }
        OnlineRuntime.init(context)
        http.newCall(b.build()).execute().use { res ->
            if (!res.isSuccessful) error("${src.name} answered HTTP ${res.code}")
            val bytes = res.body.bytes()
            val cs = r.charset ?: res.body.contentType()?.charset()?.name() ?: sniff(bytes)
            res.request.url.toString() to String(bytes, runCatching { Charset.forName(cs) }.getOrDefault(Charsets.UTF_8))
        }
    }

    private fun sniff(bytes: ByteArray): String {
        val head = String(bytes, 0, minOf(bytes.size, 2048), Charsets.ISO_8859_1)
        return LegadoRules.charsetMeta.find(head)?.groupValues?.get(1) ?: "UTF-8"
    }

    private suspend fun page(link: String, key: String? = null, page: Int = 1): Pair<String, LNode> {
        val (url, text) = fetch(LegadoRules.request(link, src.url, key, page, emptyMap()))
        return url to LegadoRules.nodeOf(text, url)
    }

    private fun books(node: LNode, base: String, rules: Map<String, String>): List<NovelItem> =
        LegadoRules.list(node, rules["bookList"]).mapNotNull { n ->
            val name = LegadoRules.string(n, rules["name"], base)?.lineSequence()?.first()?.trim() ?: return@mapNotNull null
            val link = LegadoRules.string(n, rules["bookUrl"], base)?.lineSequence()?.first()?.let { LegadoRules.absolute(base, it) } ?: base
            NovelItem(id, name, link, LegadoRules.string(n, rules["coverUrl"], base)?.lineSequence()?.first()?.let { LegadoRules.absolute(base, it) })
        }.distinctBy { it.path }.take(MAX_ITEMS)

    override suspend fun popular(page: Int, latest: Boolean): List<NovelItem> {
        if (src.explore.isEmpty()) {
            if (page > 1) return emptyList()
            error("${src.name} has no list of its own; search it instead")
        }
        // Popular is the source's first list, Latest its second when it has one.
        val (_, link) = if (latest && src.explore.size > 1) src.explore[1] else src.explore[0]
        val rules = src.exploreRule.takeIf { it["bookList"] != null } ?: src.search
        val (url, node) = page(link, null, page)
        return books(node, url, rules)
    }

    override suspend fun search(query: String, page: Int): List<NovelItem> {
        val link = src.searchUrl ?: error("${src.name} can't be searched")
        val (url, node) = page(link, query, page)
        val list = books(node, url, src.search)
        // A search that lands on one book's page (no list) is that book.
        if (list.isEmpty() && page == 1 && src.info["name"] != null)
            LegadoRules.string(node, src.info["name"], url)?.let { return listOf(NovelItem(id, it.lineSequence().first(), url, null)) }
        return list
    }

    override suspend fun details(path: String): NovelDetails {
        val (url, node0) = page(path)
        val node = src.info["init"]?.takeUnless { it.startsWith(":") || LegadoRules.isJs(it) }?.let { LegadoRules.list(node0, it).firstOrNull() } ?: node0
        fun v(k: String) = LegadoRules.string(node, src.info[k], url)
        val tocUrl = v("tocUrl")?.lineSequence()?.first()?.let { LegadoRules.absolute(url, it) }
        val chapters = chapters(tocUrl ?: url, if (tocUrl == null) node0 else null)
        return NovelDetails(
            id, path, v("name")?.lineSequence()?.first() ?: path, v("coverUrl")?.lineSequence()?.first()?.let { LegadoRules.absolute(url, it) },
            v("author"), null, v("intro"),
            v("kind")?.split(LegadoRules.kindSplit).orEmpty().map { it.trim() }.filter { it.isNotEmpty() },
            chapters,
        )
    }

    private suspend fun chapters(tocUrl: String, first: LNode?): List<NovelChapter> {
        val out = ArrayList<NovelChapter>()
        val seen = HashSet<String>()
        var url = tocUrl
        var node = first ?: page(tocUrl).let { url = it.first; it.second }
        for (i in 0 until MAX_TOC_PAGES) {
            LegadoRules.list(node, src.toc["chapterList"]).forEach { n ->
                val name = LegadoRules.string(n, src.toc["chapterName"], url)?.lineSequence()?.first() ?: return@forEach
                val link = LegadoRules.string(n, src.toc["chapterUrl"], url)?.lineSequence()?.first()?.let { LegadoRules.absolute(url, it) } ?: return@forEach
                if (seen.add(link)) out += NovelChapter(name, link, null, LegadoRules.string(n, src.toc["updateTime"], url))
            }
            val next = LegadoRules.string(node, src.toc["nextTocUrl"], url)?.lineSequence()?.first()?.let { LegadoRules.absolute(url, it) }
            if (next == null || next == url || out.size >= MAX_CHAPTERS) break
            page(next).let { url = it.first; node = it.second }
        }
        return out.take(MAX_CHAPTERS)
    }

    override suspend fun chapterHtml(path: String): String {
        val parts = ArrayList<String>()
        var link = path
        val seen = HashSet<String>()
        for (i in 0 until MAX_CONTENT_PAGES) {
            if (!seen.add(link)) break
            val (url, node) = page(link)
            var text = LegadoRules.string(node, src.content["content"], url).orEmpty()
            src.content["replaceRegex"]?.takeUnless(LegadoRules::isJs)?.let { r -> text = LegadoRules.replace(text, r.removePrefix("##")) }
            if (text.isNotBlank()) parts += NovelBackends.asHtml(text)
            link = LegadoRules.string(node, src.content["nextContentUrl"], url)?.lineSequence()?.first()?.let { LegadoRules.absolute(url, it) } ?: break
        }
        if (parts.isEmpty()) error("${src.name} returned no text for this chapter")
        return parts.joinToString("\n")
    }

    override fun webUrl(path: String): String? = LegadoRules.splitOptions(path).first.takeIf { it.startsWith("http") }

    companion object {
        const val MAX_ITEMS = 100
        const val MAX_TOC_PAGES = 30
        const val MAX_CHAPTERS = 5000
        const val MAX_CONTENT_PAGES = 8
    }
}
