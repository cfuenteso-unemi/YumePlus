/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.ecosystem

import org.jsoup.Jsoup
import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaValue

private val DIGITS = Regex("\\d+")

/** A non-blank string field of a plugin table. */
private fun LuaValue.s(k: String): String? = get(k).takeIf { it.isstring() }?.tojstring()?.trim()?.takeIf { it.isNotEmpty() }

private fun list(v: LuaValue): List<LuaValue> = if (!v.istable()) emptyList() else (1..minOf(v.length(), MiruMap.MAX_CHAPTERS)).map { v.get(it) }
private fun web(u: String?): String? = u?.trim()?.takeIf { it.startsWith("https://") || it.startsWith("http://") }

/** #109 item 6: plugin answers (Lua tables) → plain values (pure, unit-tested). */
object MiruMap {
    const val MAX_ITEMS = 200
    const val MAX_CHAPTERS = 5000
    const val MAX_PAGES = 60

    data class Item(val title: String, val url: String, val cover: String?)
    data class Chapter(val title: String, val url: String, val volume: String?)
    data class Sub(val url: String, val label: String, val lang: String?)
    data class Video(val url: String, val quality: String?, val mime: String?, val headers: Map<String, String>, val subs: List<Sub>)
    data class Book(
        val title: String?, val cover: String?, val description: String?, val genres: List<String>,
        val status: String?, val author: String?, val chapters: List<Chapter>, val totalPages: Int,
    )

    /** `{items = {{title, url, cover}}, hasNext}` → items and whether there's a next page. */
    fun catalog(v: LuaValue): Pair<List<Item>, Boolean> {
        if (!v.istable()) return emptyList<Item>() to false
        val items = list(v.get("items")).filter { it.istable() }.mapNotNull { o ->
            val url = o.s("url") ?: return@mapNotNull null
            Item(o.s("title") ?: url, url, web(o.s("cover")))
        }.distinctBy { it.url }.take(MAX_ITEMS)
        return items to (v.get("hasNext").toboolean() && items.isNotEmpty())
    }

    fun chapters(v: LuaValue): List<Chapter> = list(v).filter { it.istable() }.mapNotNull { o ->
        val url = o.s("url") ?: return@mapNotNull null
        Chapter(o.s("title") ?: url, url, o.s("volume"))
    }.distinctBy { it.url }

    /** `{chapters, totalPages}` of `parsePage`. */
    fun page(v: LuaValue): Pair<List<Chapter>, Int> =
        if (!v.istable()) emptyList<Chapter>() to 1 else chapters(v.get("chapters")) to v.get("totalPages").optint(1).coerceIn(1, MAX_PAGES * 100)

    fun genres(v: LuaValue): List<String> = when {
        v.istable() -> list(v).filter { it.isstring() }.map { it.tojstring().trim() }.filter { it.isNotEmpty() }
        v.isstring() -> v.tojstring().split(',').map { it.trim() }.filter { it.isNotEmpty() }
        else -> emptyList()
    }

    /** `getPageList` answers image URLs (strings, or `{url}`); the legacy `getChapterText` answers HTML with `<img>`. */
    fun images(v: LuaValue, base: String): List<String> = when {
        v.istable() -> list(v).mapNotNull { if (it.istable()) it.s("url") else it.takeIf { x -> x.isstring() }?.tojstring() }
            .map { MiruText.resolve(base, it.trim()) }.mapNotNull(::web).distinct()
        v.isstring() -> Jsoup.parse(v.tojstring(), base).select("img").mapNotNull { e ->
            web(e.absUrl("src").ifEmpty { e.absUrl("data-src") })
        }.distinct()
        else -> emptyList()
    }

    /** `getVideoList`: variants with a web `url`; `mime = "embed"` pages need a browser and are left out. */
    fun videos(v: LuaValue): List<Video> = list(v).filter { it.istable() }.mapNotNull { o ->
        val url = web(o.s("url")) ?: return@mapNotNull null
        val mime = o.s("mime")?.lowercase()
        if (mime == "embed") return@mapNotNull null
        Video(url, o.s("quality"), mime, headers(o.get("headers")), list(o.get("subtitles")).filter { it.istable() }.mapNotNull { s ->
            web(s.s("url"))?.let { Sub(it, s.s("label") ?: s.s("lang") ?: "Subtitle", s.s("lang")) }
        })
    }.distinctBy { it.url }

    fun headers(v: LuaValue): Map<String, String> {
        if (!v.istable()) return emptyMap()
        val out = LinkedHashMap<String, String>()
        var k = LuaValue.NIL
        while (true) {
            val n = (v as LuaTable).next(k); k = n.arg1()
            if (k.isnil()) break
            if (n.arg(2).isstring()) out[k.tojstring()] = n.arg(2).tojstring()
        }
        return out
    }

    /** "Season 2" / "2" → 2; anything else → null. */
    fun season(volume: String?): Int? = volume?.let { DIGITS.find(it)?.value?.toIntOrNull() }

    /** `hls`/`m3u8`, `mpd`/`dash` and ready MIME types first, then the URL's extension. */
    fun streamKind(mime: String?, url: String): String {
        val m = mime?.lowercase().orEmpty()
        val byMime = when {
            m.isEmpty() -> null
            "hls" in m || "m3u8" in m || "mpegurl" in m -> "hls"
            "mpd" in m || "dash" in m -> "dash"
            "mp4" in m || m.startsWith("video/") -> "video"
            else -> null
        }
        val u = url.substringBefore('?').lowercase()
        return byMime ?: if ("m3u8" in u) "hls" else if (u.endsWith(".mpd")) "dash" else "video"
    }
}

/** Loads the book page through the plugin: metadata plus every chapter (all `parsePage` pages up to a cap). */
internal fun MiruCall.book(url: String, allPages: Boolean): MiruMap.Book {
    val u = LuaValue.valueOf(url)
    val (chapters, total) = if (has("parsePage")) {
        val (first, total) = MiruMap.page(call("parsePage", u, LuaValue.valueOf(1)))
        val more = if (!allPages) emptyList() else (2..minOf(total, MiruMap.MAX_PAGES)).flatMap { p -> MiruMap.page(call("parsePage", u, LuaValue.valueOf(p))).first }
        (first + more).distinctBy { it.url } to if (allPages) 1 else total
    } else MiruMap.chapters(call("getChapterList", u)) to 1
    return MiruMap.Book(
        text("getBookTitle", u), web(text("getBookCoverImageUrl", u)), text("getBookDescription", u),
        MiruMap.genres(call("getBookGenres", u)), text("getBookStatus", u), text("getBookAuthor", u), chapters.take(MiruMap.MAX_CHAPTERS), total,
    )
}

internal fun MiruCall.catalog(page: Int, query: String?): Pair<List<MiruMap.Item>, Boolean> = MiruMap.catalog(
    if (query.isNullOrBlank()) call("getCatalogList", LuaValue.valueOf(page)) else call("getCatalogSearch", LuaValue.valueOf(page), LuaValue.valueOf(query)),
)
