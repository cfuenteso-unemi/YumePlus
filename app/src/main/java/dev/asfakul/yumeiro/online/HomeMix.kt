/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

/**
 * 22-Dec item 35 A/C/D: the Home shelves (Hot right now, All-time greats, Popular / New / Top rated movies, series and
 * anime) mix in titles from every installed extension, not only Yumeiro Cloud's catalog. Each extension's own home
 * rows that match the shelf's intent (a "Trending" row for Hot right now, a "Top rated" row for All-time greats, and so
 * on) and its kind (films, series, anime) are taken, folded so one title shows once, and slotted between the
 * catalog's cards in a fixed rhythm, so the shelf keeps its ranking and the order does not jump between visits.
 *
 * Sources: "Show videos from" decides (one picked extension, else the default set, else all), 18+ never. Speed: the
 * saved home pages show at once (no network); extensions with none are asked in the background, two at a time, each
 * with a limit, and the shelf grows as each answers. One run per app session; [refresh] runs it again. A slow or
 * failing extension is skipped and named in [skipped]. Tapping an extension card opens it in that extension.
 */
object HomeMix {
    enum class Intent { HOT, TOP, NEW }
    enum class Kind { ANY, MOVIE, TV, ANIME }

    data class Spec(val intent: Intent, val kind: Kind)

    /** Pure: what a Discover row key asks for; null = the row takes no extension titles. */
    fun specOf(rowKey: String): Spec? = when (rowKey) {
        "hot" -> Spec(Intent.HOT, Kind.ANY)
        "top_all" -> Spec(Intent.TOP, Kind.ANY)
        "m_pop", "hot_m" -> Spec(Intent.HOT, Kind.MOVIE)
        "t_pop", "hot_t" -> Spec(Intent.HOT, Kind.TV)
        "a_pop" -> Spec(Intent.HOT, Kind.ANIME)
        "a_mov" -> Spec(Intent.HOT, Kind.ANIME)
        "m_new" -> Spec(Intent.NEW, Kind.MOVIE)
        "t_new" -> Spec(Intent.NEW, Kind.TV)
        "a_new" -> Spec(Intent.NEW, Kind.ANIME)
        "m_top", "top_m" -> Spec(Intent.TOP, Kind.MOVIE)
        "t_top", "top_t" -> Spec(Intent.TOP, Kind.TV)
        "a_top", "top_a" -> Spec(Intent.TOP, Kind.ANIME)
        else -> null
    }

    private val HOT_WORDS = listOf("trending", "popular", "hot", "most watched", "most viewed", "top today", "this week", "featured", "spotlight", "airing")
    private val TOP_WORDS = listOf("top rated", "top-rated", "highest", "best", "all time", "all-time", "imdb top", "top 250", "top 100", "classic", "masterpiece")
    private val NEW_WORDS = listOf("latest", "new", "recent", "recently", "updated", "release", "just added", "fresh", "ongoing")

    /** Pure: does an extension's home row title fit [intent]? A Top row is never taken as Hot, or the other way. */
    fun rowFits(title: String, intent: Intent): Boolean {
        val t = title.lowercase()
        val top = TOP_WORDS.any { it in t }
        return when (intent) {
            Intent.TOP -> top
            Intent.HOT -> !top && HOT_WORDS.any { it in t }
            Intent.NEW -> !top && NEW_WORDS.any { it in t }
        }
    }

    /** Pure: the kind of a card, from its type, else from its row's title; null = unknown. */
    fun kindOf(type: String?, rowTitle: String): Kind? = MixKinds.typeKind(type?.lowercase().orEmpty()) ?: MixKinds.rowKind(rowTitle.lowercase())

    /** One extra card after every [EVERY] catalog cards, up to [MAX_EXTRA]. */
    const val EVERY = 2
    const val MAX_EXTRA = 24

    /**
     * Pure: [catalog] (ranked) with the fitting titles of [homes] (extension name → its home rows, in the user's
     * extension order) slotted in. Extensions take turns, so no single one fills the shelf; a title the catalog or an
     * earlier extension already has shows once (the earlier card stays); 18+ titles never.
     */
    fun mix(catalog: List<OnlineItem>, homes: List<Pair<String, List<OnlineRow>>>, spec: Spec, adult: (String, String?) -> Boolean = { _, _ -> false }): List<OnlineItem> {
        val seen = TitleDedupe.Seen()
        catalog.forEach { seen.add(it) }
        val extras = MixParts.takeTurns(homes.map { (api, rows) -> MixParts.fitting(api, rows, spec, adult) }.filter { it.isNotEmpty() }, seen)
        return if (extras.isEmpty()) catalog else MixParts.interleave(catalog, extras)
    }

    /** Pure: the extensions Home mixes from ("Show videos from": the picked one, else the defaults, else all). */
    fun namesFor(all: List<String>, picked: String?, defaults: Set<String>): List<String> =
        if (picked != null && picked in all) listOf(picked) else YumixDefaults.inMix(all, defaults)

    // ── Runtime: the homes, saved first then live ───────────────────────────────────────────────────────────────
    private const val TAG = "HomeMix"
    private const val LIVE_MAX = 8
    private const val LIVE_AT_ONCE = 2
    private const val PER_HOME_MS = 15_000L

    private val _homes = MutableStateFlow<List<Pair<String, List<OnlineRow>>>>(emptyList())
    /** Extension name → home rows, in the user's extension order. Grows as extensions answer. */
    val homes: StateFlow<List<Pair<String, List<OnlineRow>>>> = _homes.asStateFlow()
    /** Extensions that were slow or failed on the last run (not shown; they never block a shelf). */
    val skipped: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val lock = Mutex()
    @Volatile private var ranAt = 0L

    /** Loads the homes once per app session (a second call is a no-op); [force] runs it again (pull to refresh). */
    suspend fun ensure(context: Context, force: Boolean = false) {
        if (!force && ranAt != 0L) return
        lock.withLock {
            if (!force && ranAt != 0L) return
            ranAt = System.currentTimeMillis()
            runCatching { load(context.applicationContext) }.onFailure { Log.w(TAG, "load", it) }
        }
    }

    fun refresh() { ranAt = 0L }

    private suspend fun load(context: Context) = withContext(Dispatchers.IO) {
        YumixDefaults.init(context)
        val apis = ExtensionManager.feedProviders(adultOn = false, adultPrivate = true)
            .filter { dev.asfakul.yumeiro.sources.hub.YumeiroCatalog.eligible(listOf(it)).isNotEmpty() }
            .filter { runCatching { it.hasMainPage }.getOrDefault(false) }
        val names = namesFor(apis.map { it.name }, YumixDefaults.picked.value, YumixDefaults.names.value).toSet()
        val use = apis.filter { it.name in names }
        val got = ConcurrentHashMap<String, List<OnlineRow>>()
        fun publish() { _homes.value = use.mapNotNull { a -> got[a.name]?.let { a.name to it } } }
        // Saved pages: at once, no network.
        use.forEach { a -> OnlineRepository.feedHome(a)?.let { got[a.name] = it } }
        publish()
        skipped.clear()
        val live = use.filter { !got.containsKey(it.name) }.take(LIVE_MAX)
        if (live.isEmpty()) return@withContext
        val gate = Semaphore(LIVE_AT_ONCE)
        coroutineScope {
            live.map { a ->
                async {
                    gate.withPermit {
                        val rows = withTimeoutOrNull(PER_HOME_MS) { runCatching { OnlineRepository.home(a) }.getOrNull() }
                        if (rows.isNullOrEmpty()) skipped += a.name else { got[a.name] = rows; publish() }
                    }
                }
            }.awaitAll()
        }
        Log.i(TAG, "homes ${got.size}/${use.size} skipped=${skipped.size}")
    }

    internal fun setForTest(h: List<Pair<String, List<OnlineRow>>>) { _homes.value = h; ranAt = if (h.isEmpty()) 0L else 1L }
}

/** The kind rules behind [HomeMix.kindOf]. */
private object MixKinds {
    private val TV_TYPES = setOf("tvseries", "asiandrama", "cartoon", "documentary")

    fun typeKind(t: String): HomeMix.Kind? = when {
        "anime" in t || t == "ova" -> HomeMix.Kind.ANIME
        "movie" in t -> HomeMix.Kind.MOVIE
        t in TV_TYPES -> HomeMix.Kind.TV
        else -> null
    }

    private val TV_WORDS = listOf("series", "show", "drama", " tv")

    fun rowKind(r: String): HomeMix.Kind? = when {
        "anime" in r -> HomeMix.Kind.ANIME
        "movie" in r || "film" in r -> HomeMix.Kind.MOVIE
        TV_WORDS.any { it in " $r" } -> HomeMix.Kind.TV
        else -> null
    }

    fun kindOk(want: HomeMix.Kind, got: HomeMix.Kind?, type: String?): Boolean = when (want) {
        HomeMix.Kind.ANY -> true
        // An anime film is anime and a film; an unknown kind only joins a shelf of any kind.
        HomeMix.Kind.MOVIE -> got == HomeMix.Kind.MOVIE || (got == HomeMix.Kind.ANIME && type?.contains("movie", true) == true)
        else -> got == want
    }
}

/** The shelf-building steps behind [HomeMix.mix]. */
private object MixParts {
    fun fitting(api: String, rows: List<OnlineRow>, spec: HomeMix.Spec, adult: (String, String?) -> Boolean): ArrayDeque<OnlineItem> =
        rows.filter { HomeMix.rowFits(it.title, spec.intent) }
            .flatMap { r -> r.items.filter { MixKinds.kindOk(spec.kind, HomeMix.kindOf(it.type, r.title), it.type) } }
            .filter { !adult(api, it.type) && !it.posterUrl.isNullOrBlank() }
            .distinctBy { it.url }
            .let { ArrayDeque(it) }

    /** Each extension in turn gives its next title nobody showed yet, up to [HomeMix.MAX_EXTRA]. */
    fun takeTurns(queues: List<ArrayDeque<OnlineItem>>, seen: TitleDedupe.Seen): List<OnlineItem> {
        val extras = ArrayList<OnlineItem>()
        while (extras.size < HomeMix.MAX_EXTRA && queues.any { it.isNotEmpty() }) {
            for (q in queues) {
                nextNew(q, seen)?.let { extras += it }
                if (extras.size >= HomeMix.MAX_EXTRA) break
            }
        }
        return extras
    }

    fun nextNew(q: ArrayDeque<OnlineItem>, seen: TitleDedupe.Seen): OnlineItem? {
        while (q.isNotEmpty()) q.removeFirst().let { if (seen.offer(it)) return it }
        return null
    }

    fun interleave(catalog: List<OnlineItem>, extras: List<OnlineItem>): List<OnlineItem> {
        val out = ArrayList<OnlineItem>(catalog.size + extras.size)
        var e = 0
        catalog.forEachIndexed { idx, c ->
            out += c
            if ((idx + 1) % HomeMix.EVERY == 0 && e < extras.size) out += extras[e++]
        }
        while (e < extras.size) out += extras[e++]
        return out
    }
}
