/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.intel

import android.content.Context
import dev.asfakul.yumeiro.data.SafeJsonFile
import dev.asfakul.yumeiro.profiles.Profiles
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

/**
 * 22-Dec items 58-64: what the profile told the app about titles, tags, creators and songs, in one store.
 *
 * - 58 Interested / Not interested per title (Non-interacted = no mark). Not interested hides a title from discovery
 *   (Home rows, Yumix, Continue watching, For You, autocomplete) but never from a direct search, the Library,
 *   Downloads or History. Interested is explicit here, or implicit from [TasteSignals] (opened, played, saved).
 * - 59 More / Less like this per title, Show more / Show less per genre or tag, Recommend more / Don't recommend per
 *   creator (artist, author, channel, studio).
 * - 60/62 Don't play again and Snooze (30 days) per song or artist, Hide in this playlist.
 * - 64 Auto-detect (off by default): 5+ impressions without a tap mark a title "Non-interacted, low signal".
 *
 * Lists are separate per [Kind] (a same-named title of another kind is not touched). One file per profile
 * (`intel/interest.json`, `profiles/<id>/intel/` for the others), so it is profile-scoped and part of every backup
 * (Backup takes `intel/` JSON with the Library section). Nothing leaves the phone. Incognito / Private Session
 * records no implicit signal (impressions); explicit choices are always kept, because the user asked for them.
 */
@Suppress("TooManyFunctions") // one store, one file: the setters are the 58-64 actions, each one line
object Interest {
    const val FILE = "intel/interest.json"
    const val SNOOZE_MS = 30L * 86_400_000L
    const val AUTO_IMPRESSIONS = 5
    private const val MAX_ITEMS = 5_000

    enum class Kind(val code: String) {
        ANIME("anime"), VIDEO("video"), MANGA("manga"), NOVEL("novel"), MUSIC("music"),
        LIVE_TV("live"), SPORTS("sports"), TELEGRAM("telegram"), REDDIT("reddit");
        companion object {
            fun of(c: String?) = entries.firstOrNull { it.code == c }

            /** The list a taste-engine category belongs to (movies, series and YouTube share the video list). */
            fun of(cat: MediaCategory): Kind = when (cat) {
                MediaCategory.ANIME -> ANIME
                MediaCategory.MANGA -> MANGA
                MediaCategory.NOVEL -> NOVEL
                MediaCategory.MUSIC -> MUSIC
                else -> VIDEO
            }
        }
    }

    enum class State(val code: String) { INTERESTED("in"), NOT_INTERESTED("out"); companion object { fun of(c: String?) = entries.firstOrNull { it.code == c } } }
    enum class Lean(val code: String) { MORE("more"), LESS("less"); companion object { fun of(c: String?) = entries.firstOrNull { it.code == c } } }

    /** A title the user marked (or auto-detect marked, [auto]). [key]: the [TasteRefs] key (`o|api|url`, `m|..`, `n|..`). */
    data class Mark(val key: String, val kind: Kind, val title: String, val state: State, val at: Long, val auto: Boolean = false)

    /** More / Less like this one title ([tags]: its genres and tags, so similar titles move with it). */
    data class Like(val key: String, val kind: Kind, val title: String, val lean: Lean, val tags: List<String>, val at: Long)

    /** Show more / Show less of a genre or tag, or Recommend more / Don't recommend a creator. */
    data class Weight(val kind: Kind, val name: String, val lean: Lean, val at: Long, val creator: Boolean = false)

    /** Don't play again ([until] = 0) or snoozed until [until]; [artist] = the whole artist, not one song. */
    data class Song(val key: String, val title: String, val artist: String, val at: Long, val until: Long = 0, val artistWide: Boolean = false)

    data class Snapshot(
        val marks: Map<String, Mark> = emptyMap(),
        val likes: Map<String, Like> = emptyMap(),
        val weights: Map<String, Weight> = emptyMap(),
        val songs: Map<String, Song> = emptyMap(),
        /** playlist id -> song keys hidden in that playlist only. */
        val playlistHidden: Map<String, Set<String>> = emptyMap(),
        val impressions: Map<String, Int> = emptyMap(),
        val autoDetect: Boolean = false,
        val quickHide: Boolean = false,
    ) {
        fun mark(kind: Kind, key: String): Mark? = marks[id(kind, key)]
        fun notInterested(kind: Kind, key: String): Boolean = mark(kind, key)?.state == State.NOT_INTERESTED

        /** Autocomplete: a hidden title of one of [kinds] with this name (folded) is hidden too. */
        fun hiddenTitle(kinds: Set<Kind>, title: String): Boolean {
            val t = fold(title); if (t.isEmpty()) return false
            return marks.values.any { it.state == State.NOT_INTERESTED && it.kind in kinds && fold(it.title) == t }
        }

        /** Pure: a genre/tag/creator weight, -1..+1 (0 = no signal). */
        fun lean(kind: Kind, name: String, creator: Boolean = false): Int =
            when (weights[wid(kind, name, creator)]?.lean) { Lean.MORE -> 1; Lean.LESS -> -1; null -> 0 }

        /** Don't play again or snoozed now (the song itself or its whole artist). */
        fun blockedSong(key: String, artist: String?, now: Long): Boolean {
            fun live(s: Song?) = s != null && (s.until == 0L || s.until > now)
            if (live(songs["s#$key"])) return true
            val a = artist?.let { fold(it) }.orEmpty()
            return a.isNotEmpty() && live(songs["a#$a"])
        }

        fun hiddenInPlaylist(playlist: String, key: String) = playlistHidden[playlist]?.contains(key) == true

        /**
         * Pure: how much a title should move in a discovery list from what the user said. Explicit Interested +3,
         * More like this +2 (Less -2) for the title itself; each of its tags with Show more +1 / Show less -1, also
         * from titles marked More / Less like this that share the tag (59-A: similar titles move too).
         */
        fun score(kind: Kind, key: String, tags: List<String>): Int {
            var s = 0
            if (mark(kind, key)?.state == State.INTERESTED) s += 3
            when (likes[id(kind, key)]?.lean) { Lean.MORE -> s += 2; Lean.LESS -> s -= 2; null -> {} }
            return if (tags.isEmpty()) s else s + tagScore(kind, key, tags.map { fold(it) }.toSet())
        }

        private fun tagScore(kind: Kind, key: String, folded: Set<String>): Int {
            val direct = folded.sumOf { lean(kind, it) }
            val similar = likes.values.filter { it.kind == kind && it.key != key && it.tags.any { t -> fold(t) in folded } }
                .sumOf { if (it.lean == Lean.MORE) 1 else -1 }
            return direct + similar
        }
    }

    /**
     * Pure, 60-B/C: a queue without songs the user said not to play again or snoozed (song or whole artist). The one
     * the user picked ([picked] id) always stays: choosing a song by hand plays it.
     */
    fun <T> playable(s: Snapshot, queue: List<T>, picked: String?, now: Long, keyAndArtist: (T) -> Pair<String, String>): List<T> =
        if (s.songs.isEmpty()) queue else queue.filter { val (k, a) = keyAndArtist(it); k == picked || !s.blockedSong(k, a, now) }

    internal fun id(kind: Kind, key: String) = kind.code + "#" + key
    internal fun wid(kind: Kind, name: String, creator: Boolean) = (if (creator) "c" else "t") + "#" + kind.code + "#" + fold(name)
    private val SPACES = Regex("\\s+")
    internal fun fold(s: String): String = SPACES.replace(s.lowercase().trim(), " ")

    /**
     * Pure: a discovery list without the titles marked Not interested, interested / More-like-this titles moved up
     * (stable: equal scores keep their order). [keyOf] gives the store key, [tagsOf] the item's genres if known.
     */
    fun <T> discovery(s: Snapshot, kind: (T) -> Kind, keyOf: (T) -> String, items: List<T>, tagsOf: (T) -> List<String> = { emptyList() }): List<T> {
        val kept = if (s.marks.isEmpty()) items else items.filterNot { s.notInterested(kind(it), keyOf(it)) }
        val ranks = s.marks.values.any { it.state == State.INTERESTED } || s.likes.isNotEmpty() || s.weights.isNotEmpty()
        return if (!ranks) kept
        else kept.withIndex().sortedWith(compareByDescending<IndexedValue<T>> { s.score(kind(it.value), keyOf(it.value), tagsOf(it.value)) }.thenBy { it.index }).map { it.value }
    }

    // region store

    private val lock = Any()
    private val _state = MutableStateFlow(Snapshot())
    val state: StateFlow<Snapshot> = _state.asStateFlow()
    private var loadedFor: String? = null
    private val writer = Executors.newSingleThreadExecutor { r -> Thread(r, "interest").apply { isDaemon = true } }
    @Volatile internal var clock: () -> Long = { System.currentTimeMillis() }

    private fun fileFor(c: Context, id: String): java.io.File =
        if (id == Profiles.DEFAULT) java.io.File(c.applicationContext.filesDir, FILE)
        else java.io.File(java.io.File(c.applicationContext.filesDir, "profiles/$id"), FILE)

    /** The current profile's snapshot (loads it after a profile switch). */
    fun snapshot(c: Context): Snapshot = synchronized(lock) { ensure(c); _state.value }

    private fun ensure(c: Context) {
        val id = Profiles.currentId(c)
        if (loadedFor == id) return
        val o = SafeJsonFile.read(fileFor(c, id)) { JSONObject(it) }.value
        _state.value = o?.let { decode(it) } ?: Snapshot()
        loadedFor = id
    }

    private fun change(c: Context, f: (Snapshot) -> Snapshot): Snapshot = synchronized(lock) {
        ensure(c)
        val before = _state.value
        val after = f(before)
        if (after != before) {
            _state.value = after
            val file = fileFor(c, loadedFor ?: Profiles.DEFAULT)
            val text = encode(after).toString()
            writer.execute { runCatching { SafeJsonFile.write(file, text) } }
        }
        before
    }

    /** Undo of any change below: puts the whole snapshot back. */
    fun restore(c: Context, before: Snapshot) { change(c) { before } }

    fun setMark(c: Context, kind: Kind, key: String, title: String, state: State?): Snapshot = change(c) { s ->
        val k = id(kind, key)
        s.copy(marks = if (state == null) s.marks - k else trim(s.marks + (k to Mark(key, kind, title, state, clock()))), impressions = s.impressions - k)
    }

    @Suppress("LongParameterList") // the title, what was said, and its tags (so similar titles move)
    fun setLike(c: Context, kind: Kind, key: String, title: String, lean: Lean?, tags: List<String>): Snapshot = change(c) { s ->
        val k = id(kind, key)
        s.copy(likes = if (lean == null) s.likes - k else trim(s.likes + (k to Like(key, kind, title, lean, tags.take(24), clock()))))
    }

    fun setWeight(c: Context, kind: Kind, name: String, lean: Lean?, creator: Boolean = false): Snapshot = change(c) { s ->
        val k = wid(kind, name, creator)
        s.copy(weights = if (lean == null) s.weights - k else s.weights + (k to Weight(kind, name.trim(), lean, clock(), creator)))
    }

    /** 60-B Don't play again (forever) or 60-C Snooze 30 days; [artistWide] = the whole artist. Null [untilMs] removes. */
    @Suppress("LongParameterList") // a song: its key, title, artist, until when, and song or whole artist
    fun setSong(c: Context, key: String, title: String, artist: String, untilMs: Long?, artistWide: Boolean = false): Snapshot = change(c) { s ->
        val k = if (artistWide) "a#" + fold(artist) else "s#$key"
        s.copy(songs = if (untilMs == null) s.songs - k else s.songs + (k to Song(key, title, artist, clock(), untilMs, artistWide)))
    }

    fun setPlaylistHidden(c: Context, playlist: String, key: String, hidden: Boolean): Snapshot = change(c) { s ->
        val now = s.playlistHidden[playlist].orEmpty()
        val next = if (hidden) now + key else now - key
        s.copy(playlistHidden = if (next.isEmpty()) s.playlistHidden - playlist else s.playlistHidden + (playlist to next))
    }

    fun setAutoDetect(c: Context, on: Boolean): Snapshot = change(c) { it.copy(autoDetect = on) }
    fun setQuickHide(c: Context, on: Boolean): Snapshot = change(c) { it.copy(quickHide = on) }

    /**
     * 64-C: a card was shown. With auto-detect on, the 5th impression without a tap marks it Non-interacted (low
     * signal, [Mark.auto]); a tap ([tapped]) clears the count. [protected]: Library / Downloads / History titles are
     * never auto-marked. Nothing is recorded in a Private Session (incognito) or with auto-detect off.
     */
    @Suppress("LongParameterList") // the card shown, and whether it was tapped or is in the Library
    fun impression(c: Context, kind: Kind, key: String, title: String, tapped: Boolean = false, protected: Boolean = false) {
        val k = id(kind, key)
        val s = snapshot(c)
        val skip = dev.asfakul.yumeiro.security.Privacy.incognito.value || !s.autoDetect || protected || s.marks.containsKey(k)
        if (!skip) change(c) { x -> counted(x, k, Mark(key, kind, title, State.NOT_INTERESTED, clock(), auto = true), tapped) }
    }

    /** Pure: one more impression of [k] (or a tap that clears its count); the 5th marks it [auto]. */
    private fun counted(x: Snapshot, k: String, auto: Mark, tapped: Boolean): Snapshot {
        val n = (x.impressions[k] ?: 0) + 1
        return when {
            tapped -> x.copy(impressions = x.impressions - k)
            n >= AUTO_IMPRESSIONS -> x.copy(marks = trim(x.marks + (k to auto)), impressions = x.impressions - k)
            else -> x.copy(impressions = trimImpressions(x.impressions + (k to n)))
        }
    }

    /** 63-B: Clear all of one kind ([kind] null = every kind; songs and playlist hides count as Music). */
    fun clearAll(c: Context, kind: Kind?): Snapshot = change(c) { s ->
        if (kind == null) Snapshot(autoDetect = s.autoDetect, quickHide = s.quickHide)
        else s.copy(
            marks = s.marks.filterValues { it.kind != kind }, likes = s.likes.filterValues { it.kind != kind },
            weights = s.weights.filterValues { it.kind != kind },
            songs = if (kind == Kind.MUSIC) emptyMap() else s.songs,
            playlistHidden = if (kind == Kind.MUSIC) emptyMap() else s.playlistHidden,
            impressions = s.impressions.filterKeys { !it.startsWith(kind.code + "#") },
        )
    }

    private fun <V> trim(m: Map<String, V>): Map<String, V> = if (m.size <= MAX_ITEMS) m else m.entries.drop(m.size - MAX_ITEMS).associate { it.key to it.value }
    private fun trimImpressions(m: Map<String, Int>): Map<String, Int> = if (m.size <= MAX_ITEMS) m else m.entries.drop(m.size - MAX_ITEMS).associate { it.key to it.value }

    /** Tests: forget what is loaded. */
    internal fun resetForTest() = synchronized(lock) { loadedFor = null; _state.value = Snapshot() }

    // endregion

    // region json

    internal fun encode(s: Snapshot): JSONObject = JSONObject().put("v", 1).put("auto", s.autoDetect).put("quick", s.quickHide)
        .put("marks", JSONArray().apply { s.marks.values.forEach { put(JSONObject().put("k", it.key).put("t", it.kind.code).put("n", it.title).put("s", it.state.code).put("at", it.at).put("a", it.auto)) } })
        .put("likes", JSONArray().apply { s.likes.values.forEach { put(JSONObject().put("k", it.key).put("t", it.kind.code).put("n", it.title).put("l", it.lean.code).put("g", JSONArray(it.tags)).put("at", it.at)) } })
        .put("weights", JSONArray().apply { s.weights.values.forEach { put(JSONObject().put("t", it.kind.code).put("n", it.name).put("l", it.lean.code).put("at", it.at).put("c", it.creator)) } })
        .put("songs", JSONArray().apply { s.songs.values.forEach { put(JSONObject().put("k", it.key).put("n", it.title).put("ar", it.artist).put("at", it.at).put("u", it.until).put("w", it.artistWide)) } })
        .put("pl", JSONObject().apply { s.playlistHidden.forEach { (p, keys) -> put(p, JSONArray(keys.toList())) } })
        .put("imp", JSONObject().apply { s.impressions.forEach { (k, n) -> put(k, n) } })

    internal fun decode(o: JSONObject): Snapshot {
        val pl = LinkedHashMap<String, Set<String>>()
        o.optJSONObject("pl")?.let { p -> p.keys().forEach { name -> p.optJSONArray(name)?.let { a -> pl[name] = strings(a).toSet() } } }
        val imp = LinkedHashMap<String, Int>()
        o.optJSONObject("imp")?.let { p -> p.keys().forEach { k -> imp[k] = p.optInt(k) } }
        return Snapshot(
            objects(o, "marks").mapNotNull(::decodeMark).associateBy { id(it.kind, it.key) },
            objects(o, "likes").mapNotNull(::decodeLike).associateBy { id(it.kind, it.key) },
            objects(o, "weights").mapNotNull(::decodeWeight).associateBy { wid(it.kind, it.name, it.creator) },
            objects(o, "songs").mapNotNull(::decodeSong).associateBy { if (it.artistWide) "a#" + fold(it.artist) else "s#" + it.key },
            pl, imp, o.optBoolean("auto"), o.optBoolean("quick"),
        )
    }

    private fun objects(o: JSONObject, name: String): List<JSONObject> = o.optJSONArray(name)?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty()
    private fun strings(a: JSONArray?): List<String> = a?.let { g -> (0 until g.length()).map { g.optString(it) } }.orEmpty()

    private fun decodeMark(j: JSONObject): Mark? {
        val kind = Kind.of(j.optString("t")); val st = State.of(j.optString("s")); val k = j.optString("k")
        return if (kind == null || st == null || k.isEmpty()) null else Mark(k, kind, j.optString("n"), st, j.optLong("at"), j.optBoolean("a"))
    }

    private fun decodeLike(j: JSONObject): Like? {
        val kind = Kind.of(j.optString("t")); val l = Lean.of(j.optString("l")); val k = j.optString("k")
        return if (kind == null || l == null || k.isEmpty()) null else Like(k, kind, j.optString("n"), l, strings(j.optJSONArray("g")), j.optLong("at"))
    }

    private fun decodeWeight(j: JSONObject): Weight? {
        val kind = Kind.of(j.optString("t")); val l = Lean.of(j.optString("l")); val n = j.optString("n")
        return if (kind == null || l == null || n.isBlank()) null else Weight(kind, n, l, j.optLong("at"), j.optBoolean("c"))
    }

    private fun decodeSong(j: JSONObject): Song? {
        val w = j.optBoolean("w"); val k = j.optString("k"); val ar = j.optString("ar")
        return if (k.isEmpty() && !(w && ar.isNotBlank())) null else Song(k, j.optString("n"), ar, j.optLong("at"), j.optLong("u"), w)
    }

    // endregion
}
