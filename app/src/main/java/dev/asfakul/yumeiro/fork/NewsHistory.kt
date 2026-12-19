/*
 * Yumeiro — Copyright (C) 2026 siamform
 * forkbycarl changes (2026-12-12): per-profile history of new chapters and episodes.
 * Licensed under the GNU General Public License v3.0 or later.
 */
package dev.asfakul.yumeiro.fork

import android.content.Context
import android.util.Log
import dev.asfakul.yumeiro.data.SafeJsonFile
import dev.asfakul.yumeiro.online.OnlineBookmarks
import dev.asfakul.yumeiro.online.OnlineDetail
import dev.asfakul.yumeiro.profiles.Profiles
import dev.asfakul.yumeiro.sources.manga.MangaChapter
import dev.asfakul.yumeiro.sources.manga.MangaLibrary
import dev.asfakul.yumeiro.sources.novel.NovelChapter
import dev.asfakul.yumeiro.sources.novel.NovelLibrary
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

object NewsHistory {
    private val OPEN_ENTRY_TOKEN = Regex("[A-Za-z0-9_-]{1,2048}")
    private const val MAX = 500

    data class Entry(
        val id: String,
        val anime: Boolean,
        /** Manga provider id, or the video extension's api name. */
        val sourceId: String,
        /** The title's address in that source. */
        val url: String,
        val title: String,
        val cover: String?,
        /** Manga only: the chapter's address. */
        val chapterUrl: String?,
        val label: String,
        val at: Long,
        /** Anime only: the episode's data and audio version, to mark it watched and to download it. */
        val data: String? = null,
        val version: String? = null,
        /** A novel chapter ([chapterUrl] is its path). */
        val novel: Boolean = false,
    )

    data class State(val entries: List<Entry> = emptyList(), val checkedManga: Long = 0, val checkedAnime: Long = 0, val checkedNovel: Long = 0)

    private val _changes = MutableStateFlow(0)
    /** Goes up after every write, so the page reads again. */
    val changes: StateFlow<Int> = _changes.asStateFlow()
    private val _pendingOpenEntry = MutableStateFlow<String?>(null)
    val pendingOpenEntry: StateFlow<String?> = _pendingOpenEntry.asStateFlow()

    private const val OPEN_ENTRY_PREFIX = "news-entry:"

    fun actionForEntry(id: String): String = OPEN_ENTRY_PREFIX + android.util.Base64.encodeToString(
        id.toByteArray(Charsets.UTF_8), android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING,
    )

    fun requestOpenEntry(action: String): Boolean {
        if (!action.startsWith(OPEN_ENTRY_PREFIX)) return false
        val encoded = action.removePrefix(OPEN_ENTRY_PREFIX)
        if (!encoded.matches(OPEN_ENTRY_TOKEN)) return false
        val id = runCatching {
            android.util.Base64.decode(encoded, android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING)
                .toString(Charsets.UTF_8)
        }.getOrNull()?.takeIf { it.isNotBlank() && it.length <= 2048 } ?: return false
        _pendingOpenEntry.value = id
        return true
    }

    fun consumePendingOpenEntry(id: String) {
        if (_pendingOpenEntry.value == id) _pendingOpenEntry.value = null
    }

    private fun file(c: Context) = Profiles.file(c, "fork/news.json").also { it.parentFile?.mkdirs() }

    @Synchronized
    fun read(c: Context): State = SafeJsonFile.read(file(c)) { text ->
        val o = JSONObject(text)
        val a = o.optJSONArray("entries") ?: JSONArray()
        State(
            (0 until a.length()).map { from(a.getJSONObject(it)) },
            o.optLong("checkedManga"), o.optLong("checkedAnime"), o.optLong("checkedNovel"),
        )
    }.value ?: State()

    private fun write(c: Context, s: State) {
        val a = JSONArray()
        s.entries.forEach { e ->
            a.put(
                JSONObject().put("id", e.id).put("anime", e.anime).put("sourceId", e.sourceId).put("url", e.url)
                    .put("title", e.title).put("cover", e.cover).put("chapterUrl", e.chapterUrl)
                    .put("label", e.label).put("at", e.at).put("data", e.data).put("version", e.version).put("novel", e.novel),
            )
        }
        val o = JSONObject().put("entries", a).put("checkedManga", s.checkedManga).put("checkedAnime", s.checkedAnime).put("checkedNovel", s.checkedNovel)
        runCatching { SafeJsonFile.write(file(c), o.toString()) }.onFailure { Log.w("NewsHistory", "save", it) }
        _changes.value++
    }

    private fun from(o: JSONObject) = Entry(
        o.getString("id"), o.optBoolean("anime"), o.optString("sourceId"), o.optString("url"), o.optString("title"),
        o.optString("cover").ifBlank { null }, o.optString("chapterUrl").ifBlank { null }, o.optString("label"), o.optLong("at"),
        o.optString("data").ifBlank { null }, o.optString("version").ifBlank { null }, o.optBoolean("novel"),
    )

    @Synchronized
    fun add(c: Context, fresh: List<Entry>, gather: Boolean = false) {
        val s = read(c)
        val known = s.entries.mapTo(HashSet()) { it.id }
        val added = fresh.filter { it.id !in known }
        if (added.isEmpty()) return
        // forkbycarl NEWS-GATHER: new chapters of a title pull its other news of the last week to the same moment,
        // so Novedades shows them together in one group (44 to 48, not 47-48 today and 44-46 on another day).
        val old = if (!gather) s.entries else {
            val at = added.maxOf { it.at }; val since = at - GATHER_MS
            val titles = added.mapTo(HashSet()) { gatherKey(it) }
            s.entries.map { e -> if (gatherKey(e) in titles && e.at in since until at) e.copy(at = at) else e }
        }
        write(c, s.copy(entries = (added + old).sortedByDescending { it.at }.take(MAX)))
    }

    private const val GATHER_MS = 7L * 24 * 60 * 60 * 1000
    internal fun gatherKey(e: Entry) = e.sourceId + "\u0001" + e.url + "\u0001" + e.anime + e.novel

    /** A check of [anime] or manga finished now. */
    @Synchronized
    fun checked(c: Context, anime: Boolean) {
        val s = read(c)
        val now = System.currentTimeMillis()
        write(c, if (anime) s.copy(checkedAnime = now) else s.copy(checkedManga = now))
    }

    @Synchronized
    fun checkedNovels(c: Context) = write(c, read(c).copy(checkedNovel = System.currentTimeMillis()))

    /** [chapters] come in reading order; the newest goes on top. */
    fun addNovelChapters(c: Context, novel: NovelLibrary.Entry, chapters: List<NovelChapter>) {
        val now = System.currentTimeMillis()
        add(
            c,
            chapters.asReversed().map {
                Entry("n|${novel.key}|${it.path}", false, novel.pluginId, novel.path, novel.name, novel.cover, it.path, it.name, now, novel = true)
            },
        )
    }

    fun addChapters(c: Context, manga: MangaLibrary.Entry, chapters: List<MangaChapter>, byUploadDate: Boolean = false) {
        val now = System.currentTimeMillis()
        add(
            c,
            chapters.sortedByDescending { it.number }.map {
                Entry("m|${manga.key}|${it.url}", false, manga.providerId, manga.url, manga.title, manga.cover, it.url, it.name, if (byUploadDate && it.dateUpload in 1..now) it.dateUpload else now)
            },
            gather = !byUploadDate,
        )
    }

    fun addEpisodes(c: Context, b: OnlineBookmarks.Bookmark, detail: OnlineDetail, count: Int) {
        val now = System.currentTimeMillis()
        val longest = detail.episodes.entries.maxByOrNull { it.value.size }
        val list = longest?.value.orEmpty()
        fun entry(id: String, label: String, data: String? = null) =
            Entry("a|${b.key}|$id", true, b.api, b.url, b.name, b.posterUrl, null, label, now, data, longest?.key)
        // Sources list episodes in either order: only the numbers say which ones are the newest.
        val fresh = if (list.all { it.episode != null }) {
            list.sortedWith(compareByDescending<dev.asfakul.yumeiro.online.OnlineEpisode> { it.season ?: 0 }.thenByDescending { it.episode }).take(count)
                .map { entry("${it.season}|${it.episode}", it.label, it.data) }
        } else {
            listOf(entry("total|${list.size}", if (count == 1) "1 episodio nuevo" else "$count episodios nuevos"))
        }
        add(c, fresh)
    }
}
