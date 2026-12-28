/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * r73 item 54 (StreamLah #44): bookmarks of moments in an episode. The player's More menu has "Bookmark this
 * moment"; the title page lists them as `S01E05 - 12:34 - 24 Dec 2026` and plays the episode from that time.
 *  - The episode part follows the source: season + episode (S01E05), episode only (E05), else the episode's own
 *    name, else its place in the list when it was bookmarked (E7); a film has no episode part.
 *  - One list per profile (`moments.json`), newest first, at most [MAX] (the oldest go).
 */
object MomentBookmarks {
    private const val TAG = "MomentBookmarks"
    const val MAX = 500

    data class Moment(
        val id: String,
        val api: String,
        val titleUrl: String,
        val title: String,
        val version: String,
        val episodeData: String?,
        /** The episode's place in its list when bookmarked (0-based; -1 for a film). */
        val episodeIndex: Int,
        val season: Int?,
        val episode: Int?,
        val episodeName: String?,
        val positionMs: Long,
        val createdAt: Long,
    )

    private val _items = MutableStateFlow<List<Moment>>(emptyList())
    val items: StateFlow<List<Moment>> = _items.asStateFlow()
    @Volatile private var file: File? = null
    private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "yu-moments").apply { isDaemon = true } }

    // region Pure (unit-tested)

    /** "S01E05", "E05", the episode's name, "E7" by its place, or null for a film. */
    fun episodePart(season: Int?, episode: Int?, name: String?, index: Int): String? = when {
        season != null && episode != null -> String.format(Locale.ROOT, "S%02dE%02d", season, episode)
        episode != null -> String.format(Locale.ROOT, "E%02d", episode)
        !name.isNullOrBlank() -> name.trim().take(40)
        index >= 0 -> "E${index + 1}"
        else -> null
    }

    /** 12:34 or 1:02:03. */
    fun clock(ms: Long): String {
        val s = (ms.coerceAtLeast(0L) / 1000L)
        val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
        return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, sec) else String.format(Locale.ROOT, "%d:%02d", m, sec)
    }

    fun date(at: Long, locale: Locale = Locale.getDefault()): String = SimpleDateFormat("d MMM yyyy", locale).format(Date(at))

    /** The card's line: "S01E05 - 12:34 - 24 Dec 2026" (a film: "12:34 - 24 Dec 2026"). */
    fun line(m: Moment, locale: Locale = Locale.getDefault()): String =
        listOfNotNull(episodePart(m.season, m.episode, m.episodeName, m.episodeIndex), clock(m.positionMs), date(m.createdAt, locale)).joinToString(" - ")

    // endregion

    fun ensureLoaded(context: Context) {
        val f = dev.asfakul.yumeiro.profiles.Profiles.file(context, "moments.json")
        if (file == f) return
        file = f
        _items.value = runCatching {
            if (!f.isFile) emptyList() else JSONArray(f.readText()).let { a -> (0 until a.length()).mapNotNull { from(a.optJSONObject(it)) } }
        }.onFailure { Log.w(TAG, "load", it) }.getOrDefault(emptyList())
    }

    fun forTitle(api: String, url: String): List<Moment> = _items.value.filter { it.api == api && it.titleUrl == url }

    /** Bookmarks [positionMs] of what [state] plays; returns the new moment. */
    fun add(context: Context, state: OnlineSession.State, positionMs: Long, now: Long = System.currentTimeMillis()): Moment {
        ensureLoaded(context)
        val e = state.episode
        val m = Moment(
            id = "m$now" + (positionMs % 1000), api = state.api, titleUrl = state.detail.url, title = state.detail.name,
            version = state.version, episodeData = e?.data, episodeIndex = if (e == null) -1 else state.index,
            season = e?.season, episode = e?.episode, episodeName = e?.name?.takeIf { it.isNotBlank() },
            positionMs = positionMs.coerceAtLeast(0L), createdAt = now,
        )
        update { (listOf(m) + it).take(MAX) }
        return m
    }

    fun remove(context: Context, id: String) { ensureLoaded(context); update { l -> l.filterNot { it.id == id } } }

    /** The episode index to play [m] in [detail] (by its data first; its old place if the list changed), or -1. */
    fun indexIn(m: Moment, episodes: List<OnlineEpisode>): Int =
        m.episodeData?.let { d -> episodes.indexOfFirst { it.data == d } }?.takeIf { it >= 0 }
            ?: m.episodeIndex.takeIf { it in episodes.indices } ?: -1

    private fun update(change: (List<Moment>) -> List<Moment>) {
        val next = synchronized(this) { change(_items.value).also { _items.value = it } }
        val f = file ?: return
        io.execute { runCatching { f.parentFile?.mkdirs(); val tmp = File(f.path + ".tmp"); tmp.writeText(JSONArray(next.map(::json)).toString()); tmp.renameTo(f) }.onFailure { Log.w(TAG, "save", it) } }
    }

    private fun json(m: Moment) = JSONObject().put("id", m.id).put("api", m.api).put("url", m.titleUrl).put("title", m.title).put("v", m.version)
        .put("data", m.episodeData).put("i", m.episodeIndex).put("s", m.season).put("e", m.episode).put("n", m.episodeName)
        .put("pos", m.positionMs).put("at", m.createdAt)

    internal fun from(o: JSONObject?): Moment? = runCatching {
        o ?: return null
        fun str(k: String) = if (o.isNull(k)) null else o.optString(k).ifBlank { null }
        fun int(k: String) = if (o.isNull(k) || !o.has(k)) null else o.optInt(k)
        Moment(o.getString("id"), o.getString("api"), o.getString("url"), o.optString("title"), o.optString("v"), str("data"),
            o.optInt("i", -1), int("s"), int("e"), str("n"), o.optLong("pos"), o.optLong("at"))
    }.getOrNull()

    /** For tests. */
    fun clearForTest(context: Context) { ensureLoaded(context); update { emptyList() } }
}
