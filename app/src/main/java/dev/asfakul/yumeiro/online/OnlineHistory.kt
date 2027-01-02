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

/**
 * Watch history for online titles: "Continue watching" and per-episode progress.
 * Small JSON file in app storage; never holds stream links (they expire).
 */
object OnlineHistory {
    private const val TAG = "OnlineHistory"
    private const val MAX_TITLES = 120
    private const val MAX_PROGRESS = 3000
    /** Watched to here (or more) counts as finished. */
    private const val DONE_FRACTION = 0.92

    data class Entry(
        val api: String,
        val url: String,
        val name: String,
        val posterUrl: String?,
        val posterHeaders: Map<String, String>,
        val type: String?,
        val version: String,
        /** Episode being watched (null for movies / live). */
        val episodeData: String?,
        val episodeLabel: String?,
        val positionMs: Long,
        val durationMs: Long,
        val updatedAt: Long,
        /** From an 18+ extension or an 18+ title (kept out of feeds when 18+ activity is private). */
        val adult: Boolean = false,
        /** r48 item 40: season and episode number of [episodeData], so another source of the title can resume it. */
        val season: Int? = null,
        val number: Int? = null,
        /**
         * Q3 (r52): a movie watched to the end. It used to be deleted from this list (to leave Continue watching), and
         * this list is also the History page, so finished movies vanished from History. Now it stays, marked.
         */
        val finished: Boolean = false,
        val ageLabel: String? = null,
    ) {
        val key: String get() = "$api|$url"
        val fraction: Float get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
        fun toItem() = OnlineItem(name, url, api, posterUrl, posterHeaders, type)
    }

    /** [done]: r37 item 15, played through to the end credits (marked watched though the outro was not played). */
    data class Progress(val positionMs: Long, val durationMs: Long, val at: Long, val done: Boolean = false) {
        val fraction: Float get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
        val finished: Boolean get() = done || (durationMs > 0 && positionMs >= durationMs * DONE_FRACTION)
    }

    private val _entries = MutableStateFlow<List<Entry>>(emptyList())
    /** Most recent first. */
    val entries: StateFlow<List<Entry>> = _entries.asStateFlow()
    private val progress = LinkedHashMap<String, Progress>()
    private val _version = MutableStateFlow(0)
    /** Bumps whenever progress changes (for recomposition). */
    val version: StateFlow<Int> = _version.asStateFlow()
    @Volatile private var loaded = false
    private var file: File? = null

    /** Count stable season/episode marks once per library refresh, across audio variants. */
    internal fun pendingByTitle(items: List<OnlineBookmarks.Bookmark>): Map<String, Int> {
        val keys = synchronized(this) { progress.filterValues { it.finished }.keys.toList() }
        val counts = keys.asSequence().filter { it.startsWith("#e|") }
            .groupingBy { it.substringBeforeLast('|').substringBeforeLast('|') }.eachCount()
        return items.associate { b ->
            val prefix = "#e|" + b.api + "|" + hostFree(b.url)
            val remaining = if (b.status == OnlineBookmarks.Status.COMPLETED) 0
                else (b.episodes - (counts[prefix] ?: 0)).coerceAtLeast(0)
            b.key to maxOf(remaining, b.newEpisodes)
        }
    }

    fun progressKey(api: String, data: String) = "$api|$data"

    @Synchronized
    fun ensureLoaded(context: Context) {
        if (loaded) return
        loaded = true
        val f = dev.asfakul.yumeiro.profiles.Profiles.file(context, "online_history.json") /* PR-1 */.also { file = it }
        // R16 (G5): an unreadable file is kept as .bad and a leftover .tmp is used (SafeJsonFile).
        val o = dev.asfakul.yumeiro.data.SafeJsonFile.read(f) { JSONObject(it) }.value ?: return
        val list = o.optJSONArray("titles")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it)?.let(::entryFrom) } }.orEmpty()
        _entries.value = list.sortedByDescending { it.updatedAt }
        o.optJSONObject("progress")?.let { p ->
            p.keys().forEach { k -> p.optJSONArray(k)?.let { v -> progress[k] = Progress(v.optLong(0), v.optLong(1), v.optLong(2), v.optInt(3) == 1) } }
            looseIndex = null
        }
        _version.value++
    }

    fun progressOf(api: String, data: String): Progress? = synchronized(this) {
        progress[progressKey(api, data)] ?: run {
            // BUG-1 (D5): extension data often embeds the site's domain, which rotates. When the exact
            // string misses, the same api + the data without scheme/host still finds the spot.
            val loose = hostFree(data)
            // N4-2: Aniyomi and JS ids are now kept as the source gave them ("/anime/1"); spots saved
            // before under CloudStream's "https://site/anime/1" are found through the same host-free index.
            // Plain ids ("ep-1", "rk:12") never borrow.
            if (loose == data && !data.contains('/')) null
            else hostIndex().get(progressKey(api, loose))
                ?: if (loose == data && !loose.startsWith("/")) hostIndex().get(progressKey(api, "/$loose")) else null
        }
    }

    /**
     * r53 item 6 (owner: "Yumeiro does not keep my last position"): a key that survives an extension changing its
     * episode data between loads. Title page address without its host + season + episode number; a movie (no episode)
     * uses the title alone. Null for an episode without a number (nothing stable to match on). Pure.
     */
    internal fun stableKey(api: String, titleUrl: String, episode: OnlineEpisode?): String? {
        val t = titleUrl.takeIf { it.isNotBlank() }?.let(::hostFree)
        return when {
            t == null -> null
            episode == null -> "#m|$api|$t"
            else -> episode.episode?.let { n -> "#e|$api|$t|${episode.season ?: 0}|$n" }
        }
    }

    /** Saved spot of one episode (or movie): the exact data first, then [stableKey]. */
    fun progressFor(api: String, titleUrl: String, data: String, episode: OnlineEpisode?): Progress? =
        progressOf(api, data) ?: stableKey(api, titleUrl, episode)?.let { k -> synchronized(this) { progress[k] } }

    /** hostFree(key) → newest progress (rebuilt after a change; guarded by `this`). */
    private var looseIndex: HashMap<String, Progress>? = null
    private fun hostIndex(): HashMap<String, Progress> = looseIndex ?: HashMap<String, Progress>(progress.size * 2).also { m ->
        for ((k, p) in progress) {
            val lk = hostFree(k)
            val old = m[lk]
            if (old == null || p.at >= old.at) m[lk] = p
        }
        looseIndex = m
    }

    fun entry(api: String, url: String): Entry? = _entries.value.let { list ->
        list.firstOrNull { it.api == api && it.url == url }
            ?: hostFree(url).takeIf { it != url || url.contains('/') }?.let { loose ->
                list.firstOrNull { it.api == api && hostFree(it.url).let { h -> h == loose || (loose == url && h == "/$loose") } }
            }
    }

    /**
     * BUG-1 (D5): [s] with every `http(s)://host` (also JSON-escaped `https:\\/\\/host`) removed (path, query and JSON around it kept), so
     * `https://a.example/ep/1` and `https://b.example/ep/1` match. No regex (main-thread safe). Pure.
     */
    internal fun hostFree(s: String): String {
        if (!s.contains("://") && !s.contains(":\\/\\/")) return s
        val sb = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val skip = when {
                s.startsWith("https://", i, ignoreCase = true) -> 8
                s.startsWith("http://", i, ignoreCase = true) -> 7
                s.startsWith("https:\\/\\/", i, ignoreCase = true) -> 10 // JSON-escaped
                s.startsWith("http:\\/\\/", i, ignoreCase = true) -> 9
                else -> 0
            }
            if (skip == 0) { sb.append(s[i]); i++; continue }
            var j = i + skip
            while (j < s.length && s[j] !in HOST_END) j++
            i = j
        }
        return sb.toString()
    }
    private const val HOST_END = "/\\\"'?# ,}]"

    /**
     * Records progress of what's playing. Finished movies leave "Continue watching".
     * r37 item 15: [watchedAtMs] (the start of the end credits, when known) marks it watched from there on.
     */
    fun record(context: Context, detail: OnlineDetail, version: String, episode: OnlineEpisode?, positionMs: Long, durationMs: Long, watchedAtMs: Long? = null) {
        ensureLoaded(context)
        if (dev.asfakul.yumeiro.security.Privacy.incognito.value) return
        // BUG-1 (D2): position 0 is a player that has not loaded or not started; it never replaces a saved spot.
        if (positionMs <= 0L) return
        if (detail.kind == OnlineKind.LIVE) return
        val now = System.currentTimeMillis()
        val data = episode?.data ?: detail.playData ?: return
        synchronized(this) {
            progress.remove(progressKey(detail.api, data))
            val p = Progress(positionMs, durationMs, now, done = watchedAtMs != null && positionMs >= watchedAtMs)
            progress[progressKey(detail.api, data)] = p
            // r53 item 6: the same spot under the title + episode number, for sources whose episode data changes
            // between loads (tokens, timestamps, signed links): the exact key never matched again.
            stableKey(detail.api, detail.url, episode)?.let { k -> progress.remove(k); progress[k] = p }
            while (progress.size > MAX_PROGRESS) progress.remove(progress.keys.first())
            looseIndex = null
        }
        val finishedMovie = episode == null && durationMs > 0 && (positionMs >= durationMs * DONE_FRACTION || (watchedAtMs != null && positionMs >= watchedAtMs))
        val entry = Entry(
            detail.api, detail.url, detail.name, detail.posterUrl, detail.posterHeaders, detail.type, version,
            episode?.data, episode?.label, positionMs, durationMs, now,
            ageLabel = dev.asfakul.yumeiro.online.meta.AgeRating.from(detail.contentRating)?.label,
            adult = AdultContent.isAdult(detail.api, detail.type), season = episode?.season, number = episode?.episode,
        )
        _entries.value = listOf(entry.copy(finished = finishedMovie)) + _entries.value.filterNot { it.key == entry.key }.take(MAX_TITLES - 1)
        _version.value++
        save()
        dev.asfakul.yumeiro.widget.ContinueWidget.maybeRefresh(context, "${entry.key}|${entry.episodeData}")
    }

    /**
     * r48 item 40: the newest activity on the same title from another source (another extension, or the same one under
     * another address), matched by its folded name and kind (series vs movie). Pure.
     */
    fun elsewhere(list: List<Entry>, api: String, url: String, name: String, series: Boolean): Entry? {
        fun fold(t: String) = SearchRanker.normalize(t.replace("'", "").replace("\u2019", ""))
        val want = fold(name).ifEmpty { return null }
        // Q3 (r52): a finished movie is kept for History only; it is nothing to continue (it used to be deleted).
        return list.filter { !it.finished && !(it.api == api && it.url == url) && (it.episodeData != null) == series && fold(it.name) == want }
            .maxByOrNull { it.updatedAt }
    }

    /**
     * r50 items 40/46 (finA 48938910422: "Resume here" played Sub episode 2 of a Dub watch). The version to resume a
     * watch from another source in: the same name when this title offers it, else the same kind (Dub / Sub / Raw by
     * name), else [current]. Pure, unit-tested (r50/ResumeVersionTest).
     */
    fun resumeVersion(saved: String, offered: List<String>, current: String): String {
        if (saved.isBlank() || offered.isEmpty()) return current
        offered.firstOrNull { it == saved }?.let { return it }
        offered.firstOrNull { it.equals(saved, ignoreCase = true) }?.let { return it }
        val kinds = listOf("dub", "sub", "raw")
        val kind = kinds.firstOrNull { saved.contains(it, ignoreCase = true) } ?: return current
        return offered.firstOrNull { o -> o.contains(kind, ignoreCase = true) && kinds.none { it != kind && o.contains(it, ignoreCase = true) } }
            ?: offered.firstOrNull { it.contains(kind, ignoreCase = true) } ?: current
    }

    /**
     * r48 item 40: the episode of [episodes] (this page's list) that [e] was watching elsewhere: same season and
     * number, or the same number when either has no season. -1 for a movie; null when this list does not have it. Pure.
     */
    fun episodeIndexFor(e: Entry, episodes: List<OnlineEpisode>): Int? {
        if (e.episodeData == null) return -1
        val n = e.number ?: return null
        val exact = episodes.indexOfFirst { it.episode == n && it.season == e.season }
        if (exact >= 0) return exact
        return episodes.indexOfFirst { it.episode == n && (it.season == null || e.season == null) }.takeIf { it >= 0 }
    }

    /**
     * r36 B1 (#62-1): marks episodes [datas] of [api] watched (a finished mark, like playing to the end) or not
     * watched (its mark removed, also one saved under the site's old domain). "Continue watching" is not touched.
     */
    fun markWatched(context: Context, api: String, datas: List<String>, watched: Boolean) {
        ensureLoaded(context)
        if (datas.isEmpty() || dev.asfakul.yumeiro.security.Privacy.incognito.value) return
        if (watched) dev.asfakul.yumeiro.online.download.OnlineDownloads.removeWatched(context, api, datas.toSet(), "manual")
        val now = System.currentTimeMillis()
        synchronized(this) {
            for (data in datas) {
                val key = progressKey(api, data)
                if (watched) { progress.remove(key); progress[key] = Progress(1L, 1L, now) }
                else {
                    val loose = hostFree(key)
                    progress.keys.filter { it == key || (loose != key && hostFree(it) == loose) }.forEach { progress.remove(it) }
                }
            }
            while (progress.size > MAX_PROGRESS) progress.remove(progress.keys.first())
            looseIndex = null
        }
        _version.value++
        save()
    }

    /**
     * Group Y (B6): what a delete took away, so Undo can put it back exactly (titles with their resume spot, and
     * the per-episode progress marks that went with them).
     */
    data class Removed(val entries: List<Entry>, val marks: Map<String, Progress>, val plays: List<dev.asfakul.yumeiro.data.PlayCounts.Entry> = emptyList()) {
        val count: Int get() = entries.size
        val isEmpty: Boolean get() = entries.isEmpty() && marks.isEmpty()
    }

    /**
     * Group Y (B6): removes every title matching [pick] and its current episode's progress mark; with [marksSince]
     * also every progress mark recorded from then on ("delete the last hour" forgets everything watched in it).
     */
    fun removeWhere(context: Context, marksSince: Long? = null, pick: (Entry) -> Boolean): Removed {
        ensureLoaded(context)
        val gone = _entries.value.filter(pick)
        val goneMarks = LinkedHashMap<String, Progress>()
        synchronized(this) {
            val keys = gone.mapNotNull { e -> e.episodeData?.let { progressKey(e.api, it) } }.toHashSet()
            val it = progress.entries.iterator()
            while (it.hasNext()) {
                val (k, p) = it.next()
                if (k in keys || (marksSince != null && p.at >= marksSince)) { goneMarks[k] = p; it.remove() }
            }
            looseIndex = null
        }
        if (gone.isEmpty() && goneMarks.isEmpty()) return Removed(emptyList(), emptyMap())
        val keys = gone.map { it.key }.toHashSet()
        _entries.value = _entries.value.filterNot { it.key in keys }
        _version.value++
        save()
        dev.asfakul.yumeiro.widget.ContinueWidget.refresh(context)
        // R28 item 40: a title removed from history leaves Home's Most played too.
        val ids = gone.map { dev.asfakul.yumeiro.data.PlayCounts.onlineId(it.api, it.url) }.toHashSet()
        val plays = forgetPlays(context) { it.id in ids }
        return Removed(gone, goneMarks, plays)
    }

    /** Group Y (B6): Undo. A title watched again since the delete keeps its newer spot. */
    fun restore(context: Context, r: Removed) {
        ensureLoaded(context)
        if (r.isEmpty) return
        val now = _entries.value.associateBy { it.key }
        val back = r.entries.filter { e -> now[e.key].let { it == null || it.updatedAt < e.updatedAt } }
        val backKeys = back.map { it.key }.toHashSet()
        _entries.value = (_entries.value.filterNot { it.key in backKeys } + back).sortedByDescending { it.updatedAt }.take(MAX_TITLES)
        synchronized(this) {
            r.marks.forEach { (k, p) -> val cur = progress[k]; if (cur == null || cur.at < p.at) progress[k] = p }
            looseIndex = null
        }
        _version.value++
        save()
        dev.asfakul.yumeiro.widget.ContinueWidget.refresh(context)
        runCatching { dev.asfakul.yumeiro.data.PlayCounts.restore(context, r.plays) }
    }

    /** R28 item 40: the matching Yumix plays (Home › Most played) go with the history. */
    private fun forgetPlays(context: Context, pick: (dev.asfakul.yumeiro.data.PlayCounts.Entry) -> Boolean): List<dev.asfakul.yumeiro.data.PlayCounts.Entry> =
        runCatching { dev.asfakul.yumeiro.data.PlayCounts.forget(context) { it.kind == dev.asfakul.yumeiro.data.PlayCounts.Kind.ONLINE && pick(it) } }.getOrDefault(emptyList())

    fun remove(context: Context, api: String, url: String) {
        ensureLoaded(context)
        _entries.value = _entries.value.filterNot { it.api == api && it.url == url }
        save()
        dev.asfakul.yumeiro.widget.ContinueWidget.refresh(context)
        val id = dev.asfakul.yumeiro.data.PlayCounts.onlineId(api, url)
        forgetPlays(context) { it.id == id }
    }

    /** Removes only 18+ titles (and their resume positions). */
    fun clearAdult(context: Context) {
        ensureLoaded(context)
        val gone = _entries.value.filter { isAdult(it) }
        // R28 item 40: 18+ plays leave Most played even when the history list no longer holds the title.
        val adultIds = gone.map { dev.asfakul.yumeiro.data.PlayCounts.onlineId(it.api, it.url) }.toHashSet()
        forgetPlays(context) { it.id in adultIds || it.adult == true || (it.api != null && AdultContent.isAdultApi(it.api)) }
        if (gone.isEmpty()) return
        _entries.value = _entries.value.filterNot { isAdult(it) }
        synchronized(this) { progress.keys.removeAll { k -> AdultContent.isAdultApi(k.substringBefore('|')) }; looseIndex = null }
        _version.value++
        save()
    }

    fun isAdult(e: Entry): Boolean = e.adult || AdultContent.isAdult(e.api, e.type)

    /**
     * What feeds, Home and Continue watching may show. 18+ titles are left out when 18+ content is
     * off, or when it is on but kept private; they stay saved and findable through search.
     */
    fun forFeed(
        list: List<Entry>, adultOn: Boolean = OnlineSettings.adult.value, private: Boolean = OnlineSettings.adultPrivate.value,
        keepFinished: Boolean = false,
    ): List<Entry> {
        // Q3 (r52): finished movies stay in History ([keepFinished]) but never in Continue watching.
        val open = if (keepFinished) list else list.filterNot { it.finished }
        return if (adultOn && !private) open else open.filterNot { isAdult(it) }
    }

    fun clear(context: Context) {
        ensureLoaded(context)
        forgetPlays(context) { true } // R28 item 40
        _entries.value = emptyList()
        synchronized(this) { progress.clear(); looseIndex = null }
        _version.value++
        save()
        dev.asfakul.yumeiro.widget.ContinueWidget.refresh(context)
    }

    // R16 (ST-7): the history was turned into JSON and written to disk on the caller's thread.
    // The player calls [record] on main every few seconds and again while it closes, so with up to
    // 120 titles and 3,000 progress marks that write ran inside the player's dispose (run 43671209244).
    // The caller now only copies the lists; one background thread builds and writes the file, and a
    // newer copy replaces one that has not been written yet.
    private val pending = java.util.concurrent.atomic.AtomicReference<Pair<List<Entry>, Map<String, Progress>>?>(null)
    private val writer = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "yu-history").apply { isDaemon = true } }

    private fun save() {
        val f = file ?: return
        val snap = _entries.value to synchronized(this) { LinkedHashMap(progress) }
        if (pending.getAndSet(snap) != null) return // a write is already queued; it will take this copy
        writer.execute { pending.getAndSet(null)?.let { write(f, it.first, it.second) } }
    }

    /** Blocks until queued writes are on disk (backup, tests). */
    fun flush() { runCatching { writer.submit {}.get(5, java.util.concurrent.TimeUnit.SECONDS) } }

    private fun write(f: File, entries: List<Entry>, marks: Map<String, Progress>) {
        val o = JSONObject()
            .put("version", 1)
            .put("titles", JSONArray().apply { entries.forEach { put(entryJson(it)) } })
            .put("progress", JSONObject().apply { marks.forEach { (k, p) -> put(k, JSONArray().put(p.positionMs).put(p.durationMs).put(p.at).apply { if (p.done) put(1) }) } })
        runCatching { dev.asfakul.yumeiro.data.SafeJsonFile.write(f, o.toString()) }.onFailure { Log.w(TAG, "save", it) }
    }

    internal fun entryJson(e: Entry) = JSONObject()
        .put("api", e.api).put("url", e.url).put("name", e.name).put("poster", e.posterUrl)
        .put("posterHeaders", JSONObject(e.posterHeaders)).put("type", e.type).put("version", e.version)
        .put("episodeData", e.episodeData).put("episodeLabel", e.episodeLabel)
        .put("ageLabel", e.ageLabel).put("position", e.positionMs).put("duration", e.durationMs).put("at", e.updatedAt).put("adult", e.adult)
        .apply { e.season?.let { put("season", it) }; e.number?.let { put("epNo", it) }; if (e.finished) put("finished", true) }

    internal fun entryFrom(o: JSONObject): Entry? {
        val api = o.optString("api").ifBlank { return null }
        val url = o.optString("url").ifBlank { return null }
        val headers = o.optJSONObject("posterHeaders")?.let { h -> h.keys().asSequence().associateWith { h.optString(it) } }.orEmpty()
        return Entry(
            api, url, o.optString("name").ifBlank { "Untitled" }, o.optString("poster").ifBlank { null }, headers,
            o.optString("type").ifBlank { null }, o.optString("version"), o.optString("episodeData").ifBlank { null },
            o.optString("episodeLabel").ifBlank { null }, o.optLong("position"), o.optLong("duration"), o.optLong("at"),
            adult = o.optBoolean("adult", false),
            season = if (o.has("season")) o.optInt("season") else null, number = if (o.has("epNo")) o.optInt("epNo") else null,
            finished = o.optBoolean("finished", false),
            ageLabel = o.optString("ageLabel").ifBlank { null },
        )
    }

    /** For tests (Group Y): replace the history with [list] and [marks] (written to disk like real use). */
    internal fun seedForTests(context: Context, list: List<Entry>, marks: Map<String, Progress> = emptyMap()) {
        ensureLoaded(context)
        _entries.value = list.sortedByDescending { it.updatedAt }
        synchronized(this) { progress.clear(); progress.putAll(marks); looseIndex = null }
        _version.value++
        save()
    }

    internal fun resetForTests() { flush(); loaded = false; file = null; _entries.value = emptyList(); synchronized(this) { progress.clear(); looseIndex = null } }

    /** For tests: forget the loaded state, so the next call reads the file again. */
    @Synchronized internal fun unloadForTests() { _entries.value = emptyList(); progress.clear(); looseIndex = null; loaded = false; file = null }
}
