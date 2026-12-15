/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.backup

import android.content.Context
import org.json.JSONObject
import java.io.ByteArrayInputStream
import dev.asfakul.yumeiro.network.readAtMost
import java.util.zip.GZIPInputStream

/**
 * r48 item 19: brings a library over from another app's backup.
 *
 * - Mihon / Tachiyomi / Aniyomi (.tachibk / .proto.gz: gzip + protobuf): saved manga with read chapters, the
 *   last read chapter, categories, novels, and saved anime. Yumeiro runs the same extensions with the same source ids, so a
 *   title opens as soon as its extension is installed here ("mihon:<id>" for manga, the source's name for anime).
 * - CloudStream (.json): bookmarks with their status (Watching, Completed, On hold, Dropped, Plan to watch) and
 *   Favorites. CloudStream plugins keep their names here, so a title opens once its plugin is installed.
 *
 * Only the library is read; settings, sign-ins and extension files of the other app are ignored. Nothing already in
 * Yumeiro is removed or downgraded: imports only add titles, add read chapters and set a status where none is set.
 */
object ForeignImport {
    enum class Format(val label: String) { TACHI("Mihon / Aniyomi"), CLOUDSTREAM("CloudStream") }

    data class Manga(
        val source: Long,
        val url: String,
        val title: String,
        val cover: String?,
        val saved: Boolean,
        val read: List<String>,
        val lastUrl: String?,
        val lastName: String?,
        val lastPage: Int,
        val categoryIds: List<Long> = emptyList(),
    )
    data class Video(val api: String, val url: String, val title: String, val poster: String?, val type: String?,
                     val status: String, val favorite: Boolean, val sourceId: Long? = null)
    data class Parsed(
        val format: Format,
        val manga: List<Manga>,
        val video: List<Video>,
        val mangaSources: Map<Long, String>,
        val categories: Map<Long, String> = emptyMap(),
    )
    data class Result(val format: Format, val manga: Int, val video: Int, val missing: List<String>)

    private const val MAX_BYTES = 64L * 1024 * 1024

    /** Reads [bytes] as one of the supported backups; null when it's none of them (or a Yumeiro backup). */
    fun parse(bytes: ByteArray): Parsed? {
        if (bytes.size >= 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()) {
            val raw = runCatching { GZIPInputStream(ByteArrayInputStream(bytes)).use { limited(it.readAtMost(MAX_BYTES.toInt() + 1)) } }.getOrNull() ?: return null
            return runCatching { tachi(raw) }.getOrNull()
        }
        val head = String(bytes, 0, minOf(bytes.size, 4096), Charsets.UTF_8).trimStart()
        if (head.startsWith("{") && head.contains("\"datastore\"")) return runCatching { cloudstream(String(bytes, Charsets.UTF_8)) }.getOrNull()
        return null
    }

    private fun limited(b: ByteArray): ByteArray { require(b.size <= MAX_BYTES) { "too big" }; return b }

    // ---- Mihon / Aniyomi ------------------------------------------------------------------------------------------

    /** Minimal protobuf wire reader: field number to raw values (varint as Long, length-delimited as ByteArray). */
    internal class Proto(private val b: ByteArray, private var p: Int = 0, private val end: Int = b.size) {
        fun fields(): Map<Int, List<Any>> {
            val out = HashMap<Int, MutableList<Any>>()
            while (p < end) {
                val tag = varint()
                val field = (tag ushr 3).toInt(); val wire = (tag and 7).toInt()
                val v: Any = when (wire) {
                    0 -> varint()
                    1 -> { p += 8; 0L }
                    2 -> { val n = varint().toInt(); require(n >= 0 && p + n <= end); b.copyOfRange(p, p + n).also { p += n } }
                    5 -> { val v = (b[p].toInt() and 0xff) or ((b[p + 1].toInt() and 0xff) shl 8) or ((b[p + 2].toInt() and 0xff) shl 16) or ((b[p + 3].toInt() and 0xff) shl 24); p += 4; v }
                    else -> error("wire $wire")
                }
                out.getOrPut(field) { mutableListOf() }.add(v)
            }
            return out
        }
        private fun varint(): Long {
            var r = 0L; var s = 0
            while (true) { val x = b[p++].toInt(); r = r or ((x and 0x7f).toLong() shl s); if (x and 0x80 == 0) return r; s += 7; require(s < 70) }
        }
    }

    private fun Map<Int, List<Any>>.str(n: Int): String? = (this[n]?.firstOrNull() as? ByteArray)?.toString(Charsets.UTF_8)
    private fun Map<Int, List<Any>>.long(n: Int): Long? = this[n]?.firstOrNull() as? Long
    private fun Map<Int, List<Any>>.bool(n: Int, def: Boolean): Boolean = long(n)?.let { it != 0L } ?: def
    private fun Map<Int, List<Any>>.msgs(vararg n: Int): List<Map<Int, List<Any>>> =
        n.flatMap { f -> this[f].orEmpty().filterIsInstance<ByteArray>().map { Proto(it).fields() } }

    internal fun tachi(raw: ByteArray): Parsed {
        val root = Proto(raw).fields()
        val mangaSources = root.msgs(101).mapNotNull { s -> s.long(2)?.let { it to (s.str(1) ?: "") } }.toMap()
        // Aniyomi: anime in 3 (current) or 501 (older), their sources in 103 or 503.
        val animeSources = root.msgs(103, 503).mapNotNull { s -> s.long(2)?.let { it to (s.str(1) ?: "") } }.toMap()
        val categories = root.msgs(102).mapNotNull { c ->
            val id = c.long(1) ?: return@mapNotNull null
            val name = c.str(2) ?: return@mapNotNull null
            id to name
        }.toMap()
        val manga = root.msgs(1).mapNotNull { m ->
            val url = m.str(2)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val source = m.long(1) ?: return@mapNotNull null
            val chapters = m.msgs(16)
            val read = chapters.filter { it.bool(4, false) }.mapNotNull { it.str(1) }
            val history = m.msgs(104).mapNotNull { h -> h.str(1)?.let { it to (h.long(2) ?: 0L) } }.maxByOrNull { it.second }
            val last = history?.first?.let { u -> chapters.firstOrNull { it.str(1) == u } }
            val saved = m.bool(100, true)
            val catIds = m[11].orEmpty().filterIsInstance<Long>()
            if (!saved && read.isEmpty() && history == null) return@mapNotNull null
            Manga(source, url, m.str(3).orEmpty().ifBlank { url }, m.str(9)?.takeIf { it.isNotBlank() }, saved, read.distinct(),
                history?.first, last?.str(2), (last?.long(6) ?: 0L).toInt().coerceAtLeast(0), catIds)
        }
        val video = root.msgs(3, 501).mapNotNull { a ->
            val url = a.str(2)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            if (!a.bool(100, true)) return@mapNotNull null
            val source = a.long(1) ?: return@mapNotNull null
            val seen = a.msgs(16).count { it.bool(4, false) }
            Video(animeSources[source].orEmpty(), url, a.str(3).orEmpty().ifBlank { url }, a.str(9)?.takeIf { it.isNotBlank() }, "Anime",
                if (seen > 0) "WATCHING" else "PLAN", false, source)
        }
        require(manga.isNotEmpty() || video.isNotEmpty() || root.containsKey(1) || root.containsKey(101))
        return Parsed(Format.TACHI, manga, video, mangaSources, categories)
    }

    // ---- CloudStream ----------------------------------------------------------------------------------------------

    private val CS_STATUS = mapOf("0" to "WATCHING", "1" to "COMPLETED", "2" to "ON_HOLD", "3" to "DROPPED", "4" to "PLAN")

    internal fun cloudstream(text: String): Parsed {
        val strings = JSONObject(text).getJSONObject("datastore").optJSONObject("_String") ?: JSONObject()
        val state = HashMap<String, String>()
        val books = LinkedHashMap<String, Pair<JSONObject, Boolean>>()
        for (k in strings.keys()) {
            val parts = k.split('/')
            if (parts.size < 3) continue
            val acct = parts[parts.size - 3]; val folder = parts[parts.size - 2]; val id = parts.last()
            val v = strings.optString(k)
            when (folder) {
                "result_watch_state" -> state["$acct/$id"] = v.trim('"')
                "result_watch_state_data" -> runCatching { JSONObject(v) }.getOrNull()?.let { books["$acct/$id"] = it to (books["$acct/$id"]?.second ?: false) }
                "result_favorites_state_data" -> runCatching { JSONObject(v) }.getOrNull()?.let { o -> books["$acct/$id"] = (books["$acct/$id"]?.first ?: o) to true }
            }
        }
        val video = books.mapNotNull { (key, pair) ->
            val (o, fav) = pair
            val api = o.optString("apiName").ifBlank { return@mapNotNull null }
            val url = o.optString("url").ifBlank { return@mapNotNull null }
            val st = CS_STATUS[state[key]] ?: if (fav) "NONE" else return@mapNotNull null
            Video(api, url, o.optString("name").ifBlank { url }, o.optString("posterUrl").takeIf { it.isNotBlank() && it != "null" },
                o.optString("type").takeIf { it.isNotBlank() && it != "null" }, st, fav)
        }.distinctBy { it.api + "|" + it.url }
        return Parsed(Format.CLOUDSTREAM, emptyList(), video, emptyMap())
    }

    // ---- Applying -------------------------------------------------------------------------------------------------

    /** Adds [p] to this profile's library; returns counts and the sources whose extension isn't installed yet. */
    fun apply(context: Context, p: Parsed): Result {
        val installedManga = dev.asfakul.yumeiro.sources.SourceHub.mangaProviders().map { it.id }.toSet()
        val aniyomi = dev.asfakul.yumeiro.sources.SourceHub.providers().filterIsInstance<dev.asfakul.yumeiro.sources.tachiyomi.AniyomiProvider>()
        val videoNames = dev.asfakul.yumeiro.sources.SourceHub.providers().map { it.name }.toSet() +
            runCatching { com.lagradost.cloudstream3.APIHolder.allProviders.toList().map { it.name } }.getOrDefault(emptyList())
        val missing = LinkedHashSet<String>()

        val (novelList, mangaList) = p.manga.partition { it.source == 99999L }
        novelList.forEach { n ->
            runCatching { dev.asfakul.yumeiro.sources.novel.NovelLibrary.setSaved(context, dev.asfakul.yumeiro.sources.novel.NovelItem("yumeiro_novel", n.title, n.url, n.cover), true) }
        }

        val manga = mangaList.map { m ->
            val id = "mihon:${m.source}"
            if (id !in installedManga) missing += p.mangaSources[m.source]?.ifBlank { null } ?: id
            dev.asfakul.yumeiro.sources.manga.MangaLibrary.Entry(id, m.url, m.title, m.cover, m.saved, m.lastUrl, m.lastName, m.lastPage, 0f, m.read)
        }
        val video = p.video.map { v ->
            val api = v.sourceId?.let { sid -> aniyomi.firstOrNull { it.source.id == sid }?.name } ?: v.api
            if (api !in videoNames) missing += api.ifBlank { "?" }
            v.copy(api = api)
        }.filter { it.api.isNotBlank() }
        val m = dev.asfakul.yumeiro.sources.manga.MangaLibrary.importAll(context, manga)
        if (p.categories.isNotEmpty() && manga.isNotEmpty()) {
            runCatching {
                dev.asfakul.yumeiro.library.LibraryCategories.Store.ensureLoaded(context, dev.asfakul.yumeiro.library.LibraryCategories.Domain.MANGA)
                dev.asfakul.yumeiro.library.LibraryCategories.Store.update(context, dev.asfakul.yumeiro.library.LibraryCategories.Domain.MANGA) { d ->
                    var nextId = d.nextId
                    val nameToId = d.categories.associate { it.name to it.id }
                    val newCats = d.categories.toMutableList()
                    val idMapping = HashMap<Long, String>()
                    p.categories.forEach { (tachiCatId, catName) ->
                        val existingId = nameToId[catName] ?: newCats.firstOrNull { it.name.equals(catName, ignoreCase = true) }?.id
                        if (existingId != null) {
                            idMapping[tachiCatId] = existingId
                        } else {
                            val newId = "c$nextId"
                            nextId++
                            newCats.add(dev.asfakul.yumeiro.library.LibraryCategories.Category(newId, catName))
                            idMapping[tachiCatId] = newId
                        }
                    }
                    val mem = d.members.toMutableMap()
                    mangaList.forEach { entryItem ->
                        val entry = dev.asfakul.yumeiro.sources.manga.MangaLibrary.Entry(
                            providerId = "mihon:${entryItem.source}", url = entryItem.url, title = entryItem.title, cover = entryItem.cover, saved = entryItem.saved,
                            lastChapterUrl = entryItem.lastUrl, lastChapterName = entryItem.lastName, lastPage = entryItem.lastPage,
                            readChapters = entryItem.read, updatedAt = System.currentTimeMillis()
                        )
                        val k = dev.asfakul.yumeiro.ui.screens.library.mangaCategoryKey(entry)
                        val assigned = entryItem.categoryIds.mapNotNull { idMapping[it] }.toSet()
                        if (assigned.isNotEmpty()) {
                            mem[k] = (mem[k].orEmpty() + assigned)
                        }
                    }
                    dev.asfakul.yumeiro.library.LibraryCategories.Data(categories = newCats, members = mem, nextId = nextId, hidden = d.hidden)
                }
            }
        }
        val o = dev.asfakul.yumeiro.online.OnlineBookmarks.importAll(context, video.map {
            dev.asfakul.yumeiro.online.OnlineBookmarks.Imported(it.api, it.url, it.title, it.poster, it.type, it.status, it.favorite)
        })
        runCatching { dev.asfakul.yumeiro.diagnostics.DiagLog.log(dev.asfakul.yumeiro.diagnostics.DiagLog.Cat.FEATURE, "import", "${p.format.label}: $m manga, $o videos, ${missing.size} sources missing") }
        return Result(p.format, m, o, missing.toList())
    }
}
