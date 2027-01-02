/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online

import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.R
import android.content.Context
import android.util.Log
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.TvType
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull

/**
 * B17 (Beta chapter, Group N): play from whichever installed extension answers first.
 *
 * When a title plays, its own extension is asked for links as before. At the same time (or, in
 * "When needed" mode, only once the own extension is slow or empty) the other installed video
 * extensions are searched for the same title. A match must have the same cleaned name, a compatible
 * year and the same movie / series kind; its matching episode (same season and number, same Sub /
 * Dub version) is loaded and its links join the same source list, marked with [OnlineLink.via].
 *
 * The own extension's links always stay first in the list (a same-named video from elsewhere never
 * jumps ahead of the right one), but when the own extension has no playable link after
 * [OWN_HOLD_MS], or finishes with none, the first working link from anywhere starts. Failover then
 * walks the whole list, so a dead own link moves on to another extension's link.
 *
 * Background preparation uses a capped set. Foreground discovery schedules the installed candidates, with
 * [LOADS] title pages and fallback searches at once and a [SWEEP_MS] budget per episode.
 */
object OtherSources {
    private const val TAG = "OtherSources"
    const val MAX_SOURCES = 20
    /** forkbycarl SRC-1: extra places kept for Aniyomi sources, so a long list of streaming sources never pushes them out. */
    const val ANIYOMI_SLOTS = 6
    const val LOADS = 6
    const val OWN_HOLD_MS = 3_000L
    const val SWEEP_MS = 45_000L
    private const val LOAD_MS = 12_000L
    private const val PREFS = "yu_other_sources"

    enum class Mode(val label: String, val detail: String) {
        PARALLEL(tr(R.string.at_the_same_time, "At the same time"), tr(R.string.other_extensions_are_searched_while_the, "Other extensions are searched while the title's own one loads. The first working source plays")),
        WHEN_NEEDED(tr(R.string.when_needed, "When needed"), tr(R.string.other_extensions_are_searched_only_when, "Other extensions are searched only when the title's own one is slow, empty or fails")),
        OFF(tr(R.string.off, "Off"), tr(R.string.only_the_titles_own_extension_is_used, "Only the title's own extension is used")),
    }

    private val _mode = MutableStateFlow(Mode.PARALLEL)
    val mode: StateFlow<Mode> = _mode.asStateFlow()
    @Volatile private var loaded = false

    fun init(context: Context) {
        if (loaded) return
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val saved = p.getString("mode", null)?.let { s -> Mode.entries.firstOrNull { it.name == s } }
        _mode.value = saved ?: defaultMode(dev.asfakul.yumeiro.DeviceClass.lowEnd)
        loaded = true
    }

    /**
     * Item 82: the saved choice, loaded first. Every reader outside Settings and the player (title-page warm-up,
     * background preparing) must use this: before it, [mode] still held the default (At the same time) when nothing
     * had loaded the choice yet, and Off was not respected.
     */
    fun modeNow(context: Context): Mode { init(context); return _mode.value }

    /** Pure (item 82): a next episode prepared from another extension ([via]) may only play while that is allowed. */
    fun preparedAllowed(mode: Mode, via: String?): Boolean = via == null || mode != Mode.OFF

    /** Low-end phones search other extensions only when it is needed (less network, heat and memory). */
    fun defaultMode(lowEnd: Boolean): Mode = if (lowEnd) Mode.WHEN_NEEDED else Mode.PARALLEL

    fun setMode(context: Context, m: Mode) {
        _mode.value = m; loaded = true
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("mode", m.name).apply()
    }

    // region pure (OtherSourcesTest)

    private val VIDEO = setOf(TvType.Movie, TvType.AnimeMovie, TvType.TvSeries, TvType.Cartoon, TvType.Anime, TvType.OVA,
        TvType.Documentary, TvType.AsianDrama, TvType.Others)
    private val URLISH = Regex("""^\s*(https?://|www\.)|[?&][a-z_]+=|/search\b""", RegexOption.IGNORE_CASE)

    /** true = a series, false = a film, null = unknown, from the type label [OnlineRepository.typeLabel] gives. */
    fun seriesOf(typeLabel: String?): Boolean? = when (typeLabel?.trim()?.lowercase()) {
        "movie", "anime movie", "animemovie", "torrent" -> false
        "tv series", "tvseries", "anime", "ova", "asian drama", "asiandrama", "cartoon", "documentary" -> true
        else -> null
    }

    /**
     * The other extensions worth asking for a title of [series] kind from [own]: video sources only, not
     * the same site (its clones read the same catalogue), not stream-lookup add-ons (they join through
     * [StreamAddons]), no 18+ source for a normal title, at most [cap].
     */
    fun candidates(own: String, series: Boolean?, adult: Boolean, apis: List<MainAPI>, isLookup: (MainAPI) -> Boolean, cap: Int = MAX_SOURCES, animeCap: Int = ANIYOMI_SLOTS): List<MainAPI> {
        val ownIsAnime = apis.firstOrNull { it.name == own }?.let(::isAniyomi)
        return apis.asSequence()
            .filter { api ->
                val sameName = api.name == own
                val sameBase = api.name.startsWith("$own · ") || own.startsWith("${api.name} · ")
                !sameName && (!sameBase || (ownIsAnime != null && ownIsAnime != isAniyomi(api)))
            }
            .filter { !isLookup(it) }
            .filter { a ->
                val t = runCatching { a.supportedTypes }.getOrDefault(emptySet())
                if (TvType.NSFW in t && !adult) return@filter false
                if (t.isEmpty()) return@filter true
                // An 18+ source lists only NSFW: for an 18+ title that is a video source (films and series alike).
                if (t.none { it in VIDEO || it == TvType.NSFW }) return@filter false
                if (TvType.NSFW in t) return@filter true
                when (series) {
                    true -> t.any { it != TvType.Movie && it != TvType.AnimeMovie && it in VIDEO }
                    false -> t.any { it == TvType.Movie || it == TvType.AnimeMovie || it == TvType.Others || it == TvType.Anime }
                    null -> true
                }
            }
            .distinctBy { it.name }
            .toList()
            .let { all ->
                val (bridge, rest) = all.partition(::isAniyomi)
                interleave(bridge.take(animeCap), rest.take(cap))
            }
    }

    private fun <T> interleave(first: List<T>, second: List<T>): List<T> = buildList {
        repeat(maxOf(first.size, second.size)) { index ->
            first.getOrNull(index)?.let(::add)
            second.getOrNull(index)?.let(::add)
        }
    }

    /** An anime source from an installed Aniyomi extension. */
    fun isAniyomi(api: MainAPI): Boolean {
        val plugin = api.sourcePlugin.orEmpty()
        val name = api.name
        return api is dev.asfakul.yumeiro.sources.tachiyomi.AniyomiProvider || plugin.contains("aniyomi", ignoreCase = true) || name.contains("aniyomi", ignoreCase = true)
    }

    /** The search result that is the same title as [name] / [year] / [series], or null. Same cleaned name only. */
    fun pick(name: String, year: Int?, series: Boolean?, items: List<OnlineItem>): OnlineItem? = picks(name, year, series, items).firstOrNull()

    /**
     * r53 item 9: every search result that may be the same title, best first (the same year first). Search results
     * often carry no year, so a same-named remake passes here; [sameRelease] checks the loaded page.
     */
    fun picks(name: String, year: Int?, series: Boolean?, items: List<OnlineItem>): List<OnlineItem> {
        val want = TitleDedupe.compute(name, null)
        val wantYear = year ?: want.year
        val ok = items.filter { i ->
            if (URLISH.containsMatchIn(i.name)) return@filter false
            val k = TitleDedupe.compute(i.name, null)
            if (k.base != want.base) return@filter false
            if (wantYear != null && k.year != null && k.year != wantYear) return@filter false
            val s = seriesOf(i.type)
            series == null || s == null || s == series
        }
        return ok.sortedByDescending { wantYear != null && TitleDedupe.compute(it.name, null).year == wantYear }
    }

    /**
     * r53 item 9 (\"Signal\" 2016 played the 2018 remake behind the 2016 poster): the loaded page of another source's
     * match is the same release when both years are known and at most a year apart (sites differ on air vs release
     * year), and a series is not a movie. Unknown stays allowed. Pure.
     */
    fun sameRelease(want: OnlineDetail, other: OnlineDetail, aniyomi: Boolean = false): Boolean {
        val wy = want.year
        val oy = other.year
        val yearOk = wy == null || oy == null || kotlin.math.abs(wy - oy) <= 1
        val ws = kindSeries(want.kind)
        val os = kindSeries(other.kind)
        // Aniyomi can represent a film as a one-episode series. dataFor checks its playable structure.
        return yearOk && (aniyomi || ws == null || os == null || ws == os)
    }
    private fun kindSeries(k: OnlineKind): Boolean? = when (k) { OnlineKind.MOVIE -> false; OnlineKind.SERIES -> true; else -> null }

    /**
     * The other title's version for the playing [want] version (\"Sub\", \"Dub\", or \"\"): the same name, else the
     * same Sub / Dub kind, else its only version. Null when it has the other kind only (never Sub for a Dub).
     */
    fun versionFor(want: String, versions: List<String>): String? {
        if (versions.isEmpty()) return ""
        versions.firstOrNull { it.equals(want, ignoreCase = true) }?.let { return it }
        val dub = want.contains("dub", true); val sub = want.contains("sub", true)
        if (dub) return versions.firstOrNull { it.contains("dub", true) } ?: versions.singleOrNull()?.takeIf { !it.contains("sub", true) }
        if (sub) return versions.firstOrNull { it.contains("sub", true) } ?: versions.singleOrNull()?.takeIf { !it.contains("dub", true) }
        return versions.firstOrNull { !it.contains("dub", true) } ?: versions.first()
    }

    /**
     * r50 item 11: true when [other]'s links can't be said to be the playing [want] Sub / Dub version: the other title
     * has a single unnamed version (a site without Sub / Dub) while a Sub or Dub version plays. Pure.
     */
    fun audioUnknownFor(want: String, versions: List<String>): Boolean {
        val kind = want.contains("dub", true) || want.contains("sub", true)
        if (!kind) return false
        val v = versionFor(want, versions) ?: return false
        return !(v.contains("dub", true) || v.contains("sub", true))
    }

    /** What to ask [other]'s loadLinks for: its film, or its copy of [episode] in the matching version. */
    fun dataFor(other: OnlineDetail, version: String, episode: OnlineEpisode?): String? {
        if (episode == null) return other.playData ?: other.episodes.values.singleOrNull()?.singleOrNull()?.data
        val v = versionFor(version, other.versions) ?: return null
        val eps = OnlineSession.episodesOf(other, v)
        return eps.getOrNull(EpisodeMatcher.match(episode, eps))?.data
    }

    /** \"Solo Leveling (2024) [Hindi]\" → \"Solo Leveling\": what is typed into the other sites' search. */
    fun queryFor(name: String): String = name.replace(QUERY_NOISE, " ").replace(SPACES, " ").trim().ifBlank { name.trim() }
    private val QUERY_NOISE = Regex("""[\[(（【{][^\])）】}]*[\])）】}]""")
    private val SPACES = Regex("""\s+""")

    // endregion

    /** One event from another extension: the link events of its matching episode, or that it matched. */
    sealed interface Hit {
        val api: String
        data class Matched(override val api: String, val title: String, val url: String = "") : Hit
        /** [audioUnknown] (r50 item 11): the other title has no Sub / Dub split, so its links' audio isn't the version's. */
        data class Event(override val api: String, val event: LinkEvent, val audioUnknown: Boolean = false, val providerVersion: String? = null) : Hit
    }

    /**
     * The sweep for [detail]'s [episode] in [version]: searches [apis] together, loads the matching titles
     * ([LOADS] at a time) and streams their links. Waits for [start] first ("When needed" mode): true searches, false skips.
     */
    fun sweep(detail: OnlineDetail, version: String, episode: OnlineEpisode?, apis: List<MainAPI>, start: CompletableDeferred<Boolean>? = null, lane: Int = PriorityGate.PICKED, trace: SourceTrace? = null, sharedSlots: Semaphore = Semaphore(LOADS), force: Boolean = false): Flow<Hit> = channelFlow {
        if (start?.await() == false) return@channelFlow
        if (apis.isEmpty()) return@channelFlow
        val series = seriesOf(detail.type) ?: when (detail.kind) { OnlineKind.MOVIE -> false; OnlineKind.SERIES -> true; else -> if (episode == null) false else null }
        val mixed = apis.any(::isAniyomi) && apis.any { !isAniyomi(it) }
        val concurrency = if (mixed) LOADS / 2 else LOADS
        val streamingLoads = Semaphore(concurrency)
        val streamingExtractions = Semaphore(concurrency)
        val animeLoads = if (mixed) Semaphore(concurrency) else streamingLoads
        val animeExtractions = if (mixed) Semaphore(concurrency) else streamingExtractions
        val byName = apis.associateBy { it.name }
        val q = queryFor(detail.name)
        val animeOrigin = ExtensionManager.provider(detail.api)?.let(::isAniyomi) == true
        // forkbycarl SRC-4: other names of the title (romaji, Japanese, synonyms) for the Aniyomi sources, which often
        // list it under another name; looked up in the background (the title's own alt names, else AniList).
        val streamingRetries = Semaphore(concurrency)
        val animeRetries = if (mixed) Semaphore(concurrency) else streamingRetries
        val knownNames = detail.altTitles.map(::queryFor).filter { it.isNotBlank() && !it.equals(q, true) }
            .distinctBy { it.lowercase() }.take(ALT_QUERIES)
        Log.i(TAG, "Looking for alternatives in ${apis.size} sources")
        val sweepStarted = System.nanoTime()
        trace?.queue(apis)
        withTimeoutOrNull(SWEEP_MS) {
            coroutineScope {
                var aliases: kotlinx.coroutines.Deferred<List<String>>? = null
                OnlineRepository.search(q, apis, lane = lane, preserveOrder = true, onSearching = { trace?.start(it) }).collect { update ->
                    val api = byName[update.api] ?: return@collect
                    trace?.start(update.api)
                    if (update.error != null) {
                        trace?.finish(update.api, update.error)
                        return@collect
                    }
                    val anime = isAniyomi(api)
                    // Aniyomi search labels films as Anime. The loaded detail still has to expose one playable film.
                    val matchAliases = anime || animeOrigin
                    val expectedSeries = if (anime && series == false) null else series
                    val first = (picks(detail.name, detail.year, expectedSeries, update.items) +
                        if (matchAliases) knownNames.flatMap { picks(it, detail.year, expectedSeries, update.items) } else emptyList())
                        .distinctBy { it.url }.take(MAX_TRIES)
                    val animeAliases = if (first.isEmpty() && matchAliases) {
                        aliases ?: async {
                            try {
                                altQueries(detail, q)
                            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                emptyList()
                            }
                        }.also { aliases = it }
                    } else null
                    launch {
                        try {
                            val retries = if (anime) animeRetries else streamingRetries
                            suspend fun searchNames(names: List<String>): OnlineItem? = retries.withPermit {
                                names.firstNotNullOfOrNull { alias ->
                                    pick(alias, detail.year, expectedSeries, withTimeoutOrNull(6500L) { OnlineRepository.searchPage(api, alias, 1) }.orEmpty())
                                }
                            }
                            val match = if (first.isEmpty() && matchAliases) {
                                searchNames(knownNames)
                                    ?: searchNames(animeAliases?.await().orEmpty().filterNot { it in knownNames })
                            } else null
                            val selected = when {
                                first.isNotEmpty() -> first
                                match != null -> listOf(match)
                                update.items.size >= FULL_PAGE -> retries.withPermit {
                                    picks(detail.name, detail.year, expectedSeries, OnlineRepository.searchPage(api, q, 2)).take(MAX_TRIES)
                                }
                                else -> emptyList()
                            }
                            val completed = withTimeoutOrNull(25000L) {
                            if (selected.isNotEmpty()) follow(
                                api, update.api, selected, detail, version, episode,
                                if (anime) animeLoads else streamingLoads,
                                if (anime) animeExtractions else streamingExtractions, trace, sharedSlots, force,
                            )
                                true
                            }
                            trace?.finish(update.api, if (completed == null) "timeout" else null)
                        } catch (cancel: kotlinx.coroutines.CancellationException) {
                            throw cancel
                        } catch (error: Exception) {
                            trace?.finish(update.api, error.message.orEmpty())
                            Log.w(TAG, "Lookup failed: ${api.name} (${error.javaClass.simpleName})")
                        }
                    }
                }
            }
        }
        trace?.finishPending(byName.keys)
        Log.i(TAG, "Sweep ${apis.size} sources · ${(System.nanoTime() - sweepStarted) / 1000000} ms")
    }

    /** Try same-named results until the matching release yields a playable video. */
    private suspend fun kotlinx.coroutines.channels.ProducerScope<Hit>.follow(api: MainAPI, apiName: String, candidates: List<OnlineItem>, detail: OnlineDetail, version: String, episode: OnlineEpisode?, loads: Semaphore, extractions: Semaphore, trace: SourceTrace?, slots: Semaphore, force: Boolean) {
        var error: String? = null
        for (candidate in candidates) {
            val other = try {
                loads.withPermit {
                    slots.withPermit {
                        withTimeoutOrNull(LOAD_MS) { OnlineRepository.load(api, candidate.url) }
                    }
                }
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                error = failure.message.orEmpty()
                continue
            }
            if (other == null) {
                error = "timeout"
                continue
            }
            if (!sameRelease(detail, other, isAniyomi(api))) continue
            val data = dataFor(other, version, episode) ?: continue
            val shared = audioUnknownFor(version, other.versions)
            val providerVersion = versionFor(version, other.versions).orEmpty()
            var playable = false
            val pendingMedia = mutableListOf<LinkEvent>()
            extractions.withPermit {
                slots.withPermit {
                    OnlineRepository.links(api, data, force = force, alternative = true).collect { event ->
                        if (event is LinkEvent.Done && event.error != null) error = event.error
                        if (!playable && event is LinkEvent.Link && !event.link.audioOnly) {
                            playable = true
                            send(Hit.Matched(apiName, candidate.name, candidate.url))
                            pendingMedia.forEach { send(Hit.Event(apiName, it, shared, providerVersion)) }
                            pendingMedia.clear()
                        }
                        when {
                            playable || event is LinkEvent.Skipped -> send(Hit.Event(apiName, event, shared, providerVersion))
                            event is LinkEvent.Subtitle || event is LinkEvent.Link -> {
                                pendingMedia.add(event)
                            }
                            else -> Unit
                        }
                    }
                }
            }
            if (playable) return
        }
        trace?.finish(apiName, error)
        Log.i(TAG, "$apiName: no playable video for this release and episode")
    }

    private const val ALT_QUERIES = 3

    /** Other names to search an Aniyomi source with: the title's own alternative names, then AniList's (at most [ALT_QUERIES]). */
    internal suspend fun altQueries(detail: OnlineDetail, q: String): List<String> {
        val names = ArrayList<String>(detail.altTitles)
        if (names.size < 2) names += withTimeoutOrNull(6_000) { aniListNames(detail) }.orEmpty()
        return names.map { queryFor(it) }.filter { it.isNotBlank() && !it.equals(q, ignoreCase = true) }
            .distinctBy { it.lowercase() }.take(ALT_QUERIES)
    }

    private suspend fun aniListNames(detail: OnlineDetail): List<String> = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val client = dev.asfakul.yumeiro.network.NetworkClient.get()
        val (arg, vars) = when {
            detail.aniListId != null -> "id:\$v" to org.json.JSONObject().put("v", detail.aniListId)
            detail.malId != null -> "idMal:\$v" to org.json.JSONObject().put("v", detail.malId)
            else -> "search:\$v" to org.json.JSONObject().put("v", queryFor(detail.name))
        }
        val type = if (arg.startsWith("search")) "String" else "Int"
        val query = "query(\$v:$type){Media($arg,type:ANIME){title{romaji english native} synonyms}}"
        val media = dev.asfakul.yumeiro.online.anime.AniList.graphqlOrThrow(client, query, vars, null)?.optJSONObject("Media")
            ?: return@withContext emptyList<String>()
        val out = ArrayList<String>()
        val t = media.optJSONObject("title")
        for (k in listOf("romaji", "english", "native")) t?.optString(k)?.takeIf { it.isNotBlank() && it != "null" }?.let { out += it }
        media.optJSONArray("synonyms")?.let { a -> for (i in 0 until minOf(a.length(), 3)) a.optString(i).takeIf { it.isNotBlank() }?.let { out += it } }
        out
    }

    /** r53 item 9: same-named results loaded per source before giving up (a remake listed first). */
    private const val MAX_TRIES = 3

    /** A search page this size or larger may have more on the next page. */
    private const val FULL_PAGE = 20
}
