/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online

import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.R
import android.content.Context
import dev.asfakul.yumeiro.cache.EpisodeSources
import android.util.Log
import dev.asfakul.yumeiro.data.model.VideoItem
import dev.asfakul.yumeiro.stream.IncomingMedia
import dev.asfakul.yumeiro.online.web.HeadlessCapture
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import dev.asfakul.yumeiro.sources.tachiyomi.AniyomiPlaybackPreferences
import dev.asfakul.yumeiro.sources.tachiyomi.AniyomiProvider
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * What's playing from an extension: the title, its episode list (current Sub/Dub version), the
 * resolved links and which one is in use. Drives direct play (no "pick a source" step), the
 * in-player Episodes / Sources panels, next episode, automatic fallback to the next source when
 * one fails, and watch progress.
 */
object OnlineSession {
    private const val TAG = "OnlineSession"
    /**
     * After the first playable link arrives, wait this long for a better one in the same burst
     * before starting. Round 13: was 2 s; playback now starts almost the moment the user taps.
     */
    private const val GATHER_MS = 120L
    /** r48 item 39: the longest a start waits for a link with the chosen audio once other links are in. */
    internal const val AUDIO_WAIT_MS = 3_000L
    /** Sources are shown (and handed to the UI) ten at a time; "Load more" adds ten. */
    const val PAGE = 10
    /** Hard cap on waiting for any link. */
    private const val FIRST_LINK_TIMEOUT_MS = 80_000L
    /** Longest the link gathering runs before [State.linksDone] is set (all sources answered, or this bound). */
    internal const val LINKS_DONE_BOUND_MS = FIRST_LINK_TIMEOUT_MS + 60_000L

    enum class Phase { RESOLVING, PLAYING, FAILED }

    /** B23: an alternative prepared by the Anticipation Engine, from [via], for an episode [own] has no source for. */
    data class Offer(val via: String, val own: String)

    data class State(
        val api: String,
        val detail: OnlineDetail,
        val version: String,
        /** Every episode of [version] in order (all seasons); empty for movies / live. */
        val episodes: List<OnlineEpisode>,
        /** Index into [episodes]; -1 for movies / live. */
        val index: Int,
        val phase: Phase = Phase.RESOLVING,
        val links: List<OnlineLink> = emptyList(),
        val subtitles: List<OnlineSubtitle> = emptyList(),
        val linkIndex: Int = 0,
        val linksDone: Boolean = false,
        val skipped: Int = 0,
        /** Q1 (r52): [skipped] split by the real reason (the player used to call them all "protected"). */
        val skips: Map<SkipKind, Int> = emptyMap(),
        val message: String? = null,
        val videoId: String? = null,
        /** Links that already failed in this session (skipped by automatic fallback). */
        val failed: Set<String> = emptySet(),
        /** Fresh `loadLinks` already done after every link was refused (tokens may have expired). */
        val refreshed: Boolean = false,
        val sourceKey: String? = null,
        val cached: Boolean = false,
        val resumeAt: Long? = null,
        val rejected: OnlineLink? = null,
        val attempt: Int = 0,
        /** Headless page capture already tried for this episode. */
        val captured: Boolean = false,
        /** Round 13: how many sources the lists show ([PAGE] at a time, "Load more" adds a page). */
        val visible: Int = PAGE,
        /** B17: other extensions that have this title and gave links (their links carry [OnlineLink.via]). */
        val others: List<String> = emptyList(),
        /** B17: every link so far failed while sources were still arriving; the next one that arrives plays (at [awaitPos]). */
        val awaiting: Boolean = false,
        val awaitPos: Long = 0L,
        /** B23: this episode's own extension has no source, but [Offer.via] was prepared; the player asks first (ADR-B23-5). */
        val offer: Offer? = null,
        /** R28 item 3: an extension that isn't installed found this episode; the player offers to install it. */
        val suggest: MarketProbe.Suggestion? = null,
        /**
         * r37 item 24: the title was opened from one extension picked in "Show videos from". Its own sources come
         * first and alone; other extensions' links wait in [held] until "Show similar sources" (or the fallback).
         */
        val focused: Boolean = false,
        val held: List<OnlineLink> = emptyList(),
        /** r37 item 24: the own extension has answered with every source it has. */
        val ownDone: Boolean = false,
        /** r37 item 24: the own extension found nothing playable, other extensions did: the player says so and goes on. */
        val fallback: Boolean = false,
        /** forkbycarl PLAY-2: "Search again" is asking the title's own extension by hand, with more patience. */
        val ownSearching: Boolean = false,
        val pendingHosters: Map<Int, String> = emptyMap(),
        val trace: SourceTrace? = null,
        val ageNoticeStarted: java.util.concurrent.atomic.AtomicLong = java.util.concurrent.atomic.AtomicLong(),
        /** 22-Dec item 30: Streaming → "Let me pick" (or a failed source with auto-switch off): waiting for a pick. */
        val picking: Boolean = false,
    ) {
        /** r37 item 24: "Show similar sources" is offered once the own extension finished and others found links. */
        val canShowSimilar: Boolean get() = focused && (ownDone || phase == Phase.PLAYING) && !fallback && held.any { !it.audioOnly }
        /** Sources the lists show right now (the playing one always included). */
        val shownLinks: Int get() = maxOf(visible, linkIndex + 1).coerceAtMost(links.size)
        val hiddenLinks: Int get() = (links.size - shownLinks).coerceAtLeast(0)
        val episode: OnlineEpisode? get() = episodes.getOrNull(index)
        val data: String? get() = episode?.data ?: detail.playData
        val hasNext: Boolean get() = index >= 0 && index < episodes.lastIndex
        val hasPrevious: Boolean get() = index > 0
        val title: String get() = titleFor(detail, episode)
        val link: OnlineLink? get() = links.getOrNull(linkIndex)
    }

    private val scope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate) } // lazy: pure helpers (upNextArt) stay usable off the main looper
    /**
     * Round 13: source gathering, de-duplication and sorting run here, one event at a time, so
     * the main thread only receives finished state (it used to do all of it, a cause of ANRs).
     */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val gather = Dispatchers.Default.limitedParallelism(1)
    private var lastFailoverAt = 0L
    private var failoverJob: kotlinx.coroutines.Job? = null
    private const val FAILOVER_GAP_MS = 900L
    private const val PUBLISH_GAP_MS = 220L
    /** Q1 (r52): at most this many distinct skip reasons per title reach the diagnostics log. */
    private const val SKIP_LOG_MAX = 24
    private val _state = MutableStateFlow<State?>(null)
    /** BUG-1 (D4): the session that just closed, for the player's final position save. */
    @Volatile private var ended: State? = null
    val state: StateFlow<State?> = _state.asStateFlow()
    private var job: Job? = null
    /** r37 item 24: other extensions' links are shown (always, unless the title came from one picked extension). */
    @Volatile private var revealed = true
    /** r37 item 24: the fallback (or Show similar) already started playback outside the gathering loop. */
    @Volatile private var startedOutside = false
    @Volatile private var fallbackResume: Long? = null
    /** 22-Dec item 30: where a picked source starts (the resume point, or where the failed one stopped). */
    @Volatile private var pickResume: Long? = null

    /** 22-Dec item 30: the person picked source [linkIndex] while [State.picking]. */
    fun pick(context: Context, linkIndex: Int) = switchSource(context, linkIndex, pickResume ?: 0L)

    /** r37 item 24, pure: whether a title of [api] was opened from one extension picked in "Show videos from". */
    internal fun focusedOn(api: String, picked: String?, ownInstalled: Boolean): Boolean = ownInstalled && picked != null && picked == api

    /** r37 item 24: "Show similar sources" — the other extensions' links join the list under the own ones. */
    fun showSimilar() {
        revealed = true
        _state.update { cur -> if (cur == null || cur.held.isEmpty()) cur else cur.copy(links = cur.links + cur.held, held = emptyList()) }
    }

    /** Explicitly looks in both families while keeping the current playback and its position. */
    fun searchOtherSources(context: Context) {
        val current = _state.value ?: return
        if (current.ownSearching || !current.linksDone || current.phase != Phase.PLAYING || OtherSources.mode.value == OtherSources.Mode.OFF) return
        _state.value = current.copy(linksDone = false)
        resolve(context.applicationContext, null, keepPlaying = true)
    }

    /** r37 item 24: "No source found from this extension, but Yumeiro has sources ready" → Continue: play them. */
    fun continueFallback(context: Context) {
        val cur = _state.value ?: return
        if (!cur.fallback) return
        revealed = true; startedOutside = true
        _state.value = cur.copy(links = cur.links + cur.held, held = emptyList(), fallback = false, linkIndex = cur.links.size, phase = Phase.RESOLVING, message = null)
        playCurrent(context.applicationContext, cur.links.size, fallbackResume)
    }

    private val _opening = MutableStateFlow<OnlineItem?>(null)
    /** A tapped title whose details are loading (before playback or the episode list). */
    val opening: StateFlow<OnlineItem?> = _opening.asStateFlow()
    private val _handoff = MutableStateFlow(false)
    /** OWN-1: the title page is already pushed under the loading layer; Back belongs to the page. */
    val handoff: StateFlow<Boolean> = _handoff.asStateFlow()

    private fun showsPageFirst(app: Context, item: OnlineItem, always: Boolean): Boolean {
        if (always) return true
        if (!dev.asfakul.yumeiro.FeatureFlags.isOn(dev.asfakul.yumeiro.FeatureFlags.Flag.FAST_TITLE_OPEN)) return false
        // A known direct-play result still takes priority over an ambiguous extension label.
        return OpeningKinds.opensPage(app, item) ?: OpenFlow.episodicCard(item)
    }

    /**
     * Tap on a poster: movies and live streams start playing straight away; series (or anything
     * that can't play directly) go to [onShowTitle] — the episode list.
     */
    fun open(context: Context, item: OnlineItem, pageFirst: Boolean = false, onShowTitle: (OnlineItem) -> Unit) {
        val app = context.applicationContext
        job?.cancel()
        // OWN-6: a source known to open a title page goes there at once; the page shows the card while the
        // details load (CloudStream / Hikari open the details shell first too).
        // 22-Dec item 15: [pageFirst] (Library): always the title page first, also for a film; Play there starts it.
        if (showsPageFirst(app, item, pageFirst)) {
            _opening.value = null
            onShowTitle(item)
            job = scope.launch {
                val provider = kotlinx.coroutines.withContext(Dispatchers.Default) { ExtensionManager.provider(item.api) }
                val detail = provider?.let { p -> runCatching { OnlineRepository.load(p, item.url) }.getOrNull() }
                if (detail != null) OpeningKinds.learn(app, item, opensPage = !OpenFlow.direct(detail))
            }
            return
        }
        _opening.value = item
        job = scope.launch {
            val provider = kotlinx.coroutines.withContext(Dispatchers.Default) { ExtensionManager.provider(item.api) }
            val detail = provider?.let { p -> runCatching { OnlineRepository.load(p, item.url) }.onFailure { Log.w(TAG, "open ${item.name}", it) }.getOrNull() }
            if (_opening.value != item) return@launch
            // 22-Dec item 25: a film plays at once only when the site answered the tapped title; another answer opens
            // the page, so the person sees what it is instead of another film starting.
            val direct = OpenFlow.playsAtOnce(item.name, detail)
            if (!direct && dev.asfakul.yumeiro.FeatureFlags.isOn(dev.asfakul.yumeiro.FeatureFlags.Flag.FAST_TITLE_OPEN)) {
                // OWN-1: the page slides in under the loading layer, which goes only after the slide. Before, the
                // layer vanished first, the feed flashed, then the page came in: it looked like a page closing.
                if (detail != null) OpeningKinds.learn(app, item, opensPage = true)
                onShowTitle(item)
                _handoff.value = true
                try { kotlinx.coroutines.delay(OpenFlow.HANDOFF_MS) } finally { _handoff.value = false }
                if (_opening.value == item) _opening.value = null
                return@launch
            }
            _opening.value = null
            // Round 13: remembered so the next tap on this source shows the right skeleton.
            if (detail != null) OpeningKinds.learn(app, item, opensPage = !direct)
            when {
                direct && detail != null -> play(app, detail)
                else -> onShowTitle(item) // episodes to choose, or the title page explains the problem
            }
        }
    }

    /**
     * r48 item 38: a tap in Continue watching plays the episode being watched straight away, at the saved spot, in
     * the player, instead of opening the title page from scratch. The details come from the cache when they are
     * there (memory, then disk), so it is quick and works on a slow network; only when the episode can no longer be
     * found (the source changed its list) or the source is gone does the title page open ([onShowTitle]).
     */
    fun resume(context: Context, entry: OnlineHistory.Entry, onShowTitle: (OnlineItem) -> Unit) {
        val app = context.applicationContext
        val item = entry.toItem()
        job?.cancel()
        _opening.value = item
        job = scope.launch {
            val provider = kotlinx.coroutines.withContext(Dispatchers.Default) { ExtensionManager.provider(entry.api) }
            val detail = provider?.let { p -> runCatching { OnlineRepository.load(p, entry.url) }.onFailure { Log.w(TAG, "resume ${entry.name}", it) }.getOrNull() }
            if (_opening.value != item) return@launch
            _opening.value = null
            OnlineHistory.ensureLoaded(app)
            val target = detail?.let { d -> resumeTarget(d, entry, defaultVersion(d.versions)) { data -> OnlineHistory.progressOf(entry.api, data)?.finished == true } }
            if (detail == null || target == null) { onShowTitle(item); return@launch }
            play(app, detail, target.first, target.second)
        }
    }

    /**
     * r48 item 38: what Continue watching plays: (version, episode index; -1 = the movie). The saved version and
     * episode when they are still listed (the episode is looked for in the other versions too); a finished episode
     * goes on to the next one. Null when nothing fits (the title page opens instead). Pure.
     */
    internal fun resumeTarget(d: OnlineDetail, e: OnlineHistory.Entry, fallbackVersion: String, finished: (String) -> Boolean): Pair<String, Int>? {
        val data = e.episodeData
        if (data == null) {
            val v = e.version.takeIf { it in d.versions } ?: fallbackVersion
            return if (d.playData != null || episodesOf(d, v).isNotEmpty()) v to -1 else null
        }
        val order = listOf(e.version) + d.versions.filter { it != e.version }
        for (v in order) {
            if (v !in d.versions) continue
            val eps = episodesOf(d, v)
            val i = eps.indexOfFirst { it.data == data }
            if (i < 0) continue
            return v to (if (finished(data) && i + 1 < eps.size) i + 1 else i)
        }
        return null
    }

    /**
     * Round 13: the version that plays when the user didn't pick one, from Settings → Audio →
     * Quality and audio → Default audio (Sub unless the user chose Dub).
     */
    fun defaultVersion(versions: List<String>): String {
        val dub = dev.asfakul.yumeiro.player.VideoPrefs.audio.value == dev.asfakul.yumeiro.player.VideoPrefs.AudioDefault.DUB
        val want = if (dub) "dub" else "sub"
        return versions.firstOrNull { it.contains(want, ignoreCase = true) } ?: versions.firstOrNull().orEmpty()
    }

    private fun defaultAudioKey(): String =
        if (dev.asfakul.yumeiro.player.VideoPrefs.audio.value == dev.asfakul.yumeiro.player.VideoPrefs.AudioDefault.DUB) AudioLanguages.DUB_OTHER else AudioLanguages.ORIG

    fun cancelOpening() { _opening.value = null; _handoff.value = false; job?.cancel() }

    fun titleFor(d: OnlineDetail, e: OnlineEpisode?): String = buildString {
        append(d.name)
        if (e == null) return@buildString
        if (e.season != null) append(" · S").append(e.season)
        if (e.episode != null) append(if (e.season != null) "E" else " · E").append(e.episode)
        e.name?.takeIf { it.isNotBlank() && !it.equals("Episode ${e.episode}", true) }?.let { append(" · ").append(it) }
    }

    fun videoIdFor(api: String, data: String) = "online:" + "$api|$data".hashCode().toUInt().toString(16)

    fun isOnline(video: VideoItem?) = video != null && video.id.startsWith("online:") && _state.value?.videoId == video.id

    /** All episodes of [version] in watch order. */
    fun episodesOf(detail: OnlineDetail, version: String): List<OnlineEpisode> = labelledEpisodes(detail, version).map { it.first }

    private val watchOrder = compareBy<OnlineEpisode>({ it.season ?: 0 }, { it.episode ?: Int.MAX_VALUE })
    private fun inWatchOrder(list: List<OnlineEpisode>): List<OnlineEpisode> =
        list.sortedWith(watchOrder).let { sorted -> if (sorted.all { it.episode == null }) list else sorted }

    /** NBUG-5: language marker an extension appends to an episode name, e.g. "The Journey's End (Spanish)" → "Spanish". */
    internal fun languageTag(e: OnlineEpisode): String? =
        e.name?.let { EPISODE_LANGUAGE_TAG.find(it) }?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }

    /**
     * Episodes of [version] in watch order, each with the label of its language run (null when the list is
     * a single language — the usual case, unchanged).
     *
     * NBUG-5 (signal D): some extensions put several languages in one Sub/Dub list, one run per language
     * ("… (Spanish)" 1..12, then "… (Dub)" 1..12). Sorting the whole list by number interleaved the runs, so
     * "next" went from Dub 1 to Spanish 1 and the grid read 1, 1, 1, 2, 2, 2. When the list has repeated
     * numbers AND at least two different name tags, each run (tag + how many times that number was already
     * seen under the tag) is kept together and sorted on its own; the run named like the version comes
     * first, the rest keep the extension's order. Nothing is dropped or merged.
     */
    fun labelledEpisodes(detail: OnlineDetail, version: String): List<Pair<OnlineEpisode, String?>> {
        val raw = detail.episodes[version].orEmpty()
        val keys = raw.map { it.season to it.episode }
        val repeats = keys.size != keys.toSet().size
        val tags = if (repeats) raw.map(::languageTag) else emptyList()
        if (!repeats) return inWatchOrder(raw).map { it to null }
        // r36 R1 (#33): repeats with no (or one) language tag are copies from other sources (1, 1, 2, 2 …):
        // each copy becomes its own run "#2", "#3" … so the page shows one card per episode and a Source picker.
        if (tags.filterNotNull().distinct().size < 2) {
            val seenN = HashMap<Pair<Int?, Int?>, Int>()
            val copies = LinkedHashMap<Int, MutableList<OnlineEpisode>>()
            raw.forEach { e -> copies.getOrPut(seenN.merge(e.season to e.episode, 1) { a, b -> a + b }!!) { ArrayList() }.add(e) }
            if (copies.size < 2 || raw.any { it.episode == null }) return inWatchOrder(raw).map { it to null }
            return copies.entries.flatMap { (n, list) -> inWatchOrder(list).map { it to "#$n" } }
        }
        val seen = HashMap<Triple<String?, Int?, Int?>, Int>()
        val runs = LinkedHashMap<Pair<String?, Int>, MutableList<OnlineEpisode>>()
        raw.forEachIndexed { i, e ->
            val n = seen.merge(Triple(tags[i], e.season, e.episode), 1) { a, b -> a + b }!!
            runs.getOrPut(tags[i] to n) { ArrayList() }.add(e)
        }
        val order = runs.keys.sortedBy { (tag, n) -> if (n == 1 && tag != null && tag.equals(version, ignoreCase = true)) 0 else 1 } // stable
        return order.flatMap { key ->
            val label = key.first?.let { if (key.second == 1) it else "$it ${key.second}" }
            inWatchOrder(runs.getValue(key)).map { it to label }
        }
    }

    /** r36 R1: the run the page shows: the picked one, else the one being watched, else the first (null = no runs). */
    fun runToShow(runs: List<String>, picked: String?, watching: String?): String? =
        picked?.takeIf { it in runs } ?: watching?.takeIf { it in runs } ?: runs.firstOrNull()

    /** r36 R1: a run label for the picker ("#2" = the second copy from another source). */
    fun runLabel(run: String): String = if (run.startsWith("#")) tr(R.string.ep_run_copy, "Source %1\$s", run.drop(1)) else run

    /** Number of different episodes (season + number) in [list]; the header count when runs repeat numbers. */
    fun distinctEpisodeCount(list: List<OnlineEpisode>): Int =
        if (list.any { it.episode == null }) list.size else list.distinctBy { it.season to it.episode }.size

    /**
     * Resolves and plays [episodeIndex] of [version] (or the movie when there are no episodes).
     * [resumeMs] null → resume from watch history.
     */
    fun play(context: Context, detail: OnlineDetail, version: String = defaultVersion(detail.versions), episodeIndex: Int = -1, resumeMs: Long? = null) {
        val app = context.applicationContext
        appContext = app
        cancelLookups()
        dev.asfakul.yumeiro.subtitles.translate.SubtitleTranslate.cancel() // B20 S6: a new title
        OnlineHistory.ensureLoaded(app)
        val episodes = episodesOf(detail, version)
        val index = if (detail.playData != null && episodes.isEmpty()) -1 else episodeIndex.coerceIn(0, (episodes.size - 1).coerceAtLeast(0))
        val s = State(detail.api, detail, version, episodes, if (episodes.isEmpty()) -1 else index)
        if (s.data == null) {
            _state.value = s.copy(phase = Phase.FAILED, message = detail.unsupportedReason ?: tr(R.string.theres_nothing_to_play_for_this, "There's nothing to play for this title."))
            return
        }
        _state.value = s
        dev.asfakul.yumeiro.online.anticipation.Anticipator.start(app) // B23: prepares the next episodes while this one plays
        dev.asfakul.yumeiro.player.StartTimeline.begin("${detail.api}: ${detail.name}")
        dev.asfakul.yumeiro.data.PlayCounts.record(
            app, dev.asfakul.yumeiro.data.PlayCounts.Kind.ONLINE, "${detail.api}|${detail.url}", detail.name, detail.api,
            detail.posterUrl, detail.posterHeaders, api = detail.api, url = detail.url,
            adult = AdultContent.isAdult(detail.api, detail.type), // NBUG-11 (ADR-023)
        )
        if (playSaved(app, s, resumeMs)) return
        restoreOrResolve(app, resumeMs)
    }

    /**
     * Issue #79: a downloaded episode plays its saved file, online too, instead of searching the sources. It stays
     * this session's link (resume, next episode, tracking, the player's controls) with the subtitles and intro /
     * outro times saved with it. Sources are searched only when the file is gone or refuses to play (failover).
     * False: this episode isn't downloaded.
     */
    private fun playSaved(app: Context, s: State, resumeMs: Long?): Boolean {
        dev.asfakul.yumeiro.online.download.OnlineDownloads.ensureLoaded(app)
        val saved = dev.asfakul.yumeiro.online.download.OnlineDownloads.savedEpisode(s.api, s.detail.url, s.data, s.version.ifBlank { null }, s.episode?.label) ?: return false
        job?.cancel()
        job = scope.launch {
            val local = kotlinx.coroutines.withContext(Dispatchers.IO) { savedLink(app, saved) }
            val cur = _state.value
            if (cur == null || cur.api != s.api || cur.detail.url != s.detail.url || cur.data != s.data || cur.links.isNotEmpty()) return@launch
            if (local == null) { Log.w(TAG, "saved file of ${s.title} is gone → sources"); resolve(app, resumeMs); return@launch }
            if (local.skips.isNotEmpty()) dev.asfakul.yumeiro.online.anime.AnimeSync.useSaved(s.detail, s.episode, s.index, local.skips)
            Log.i(TAG, "play ${s.title} from the saved file")
            _state.value = cur.copy(links = listOf(local.link), subtitles = local.subtitles, linksDone = true, ownDone = true, linkIndex = 0)
            playCurrent(app, 0, resumeMs)
        }
        return true
    }

    internal class SavedLink(val link: OnlineLink, val subtitles: List<OnlineSubtitle>, val skips: List<dev.asfakul.yumeiro.online.anime.AniSkip.Segment>)

    /** Issue #79: the saved file of [d] as a link (null = the file is gone). Call off the main thread. */
    internal fun savedLink(context: Context, d: dev.asfakul.yumeiro.online.download.OnlineDownloads.Item): SavedLink? {
        val f = if (d.fileName.isNotBlank()) dev.asfakul.yumeiro.online.download.OnlineDownloads.fileOf(context, d) else null
        fun link(url: String) = OnlineLink(name = tr(R.string.ym_downloaded, "Downloaded"), source = tr(R.string.on_this_phone, "On this phone"), url = url, referer = null, quality = d.quality?.filter { it.isDigit() }?.toIntOrNull() ?: 0,
            isHls = false, isDash = false, headers = emptyMap(), via = SAVED_VIA)
        return when {
            f != null && f.isFile && f.length() > 0 -> SavedLink(
                link(android.net.Uri.fromFile(f).toString()),
                dev.asfakul.yumeiro.ui.screens.downloads.subtitleSidecars(f).map { OnlineSubtitle(it.label, it.url, emptyMap()) },
                dev.asfakul.yumeiro.online.download.OfflineSkips.read(f).orEmpty(),
            )
            // r46 Q2: the gallery copy of a Permanent download plays with the subtitles and skip times kept in the app.
            d.publicUri != null && runCatching {
                context.contentResolver.openAssetFileDescriptor(android.net.Uri.parse(d.publicUri), "r")?.use { true } == true
            }.getOrDefault(false) -> SavedLink(
                link(d.publicUri),
                f?.let { v -> dev.asfakul.yumeiro.ui.screens.downloads.subtitleSidecars(v).map { OnlineSubtitle(it.label, it.url, emptyMap()) } }.orEmpty(),
                f?.let { v -> dev.asfakul.yumeiro.online.download.OfflineSkips.read(v) }.orEmpty(),
            )
            else -> null
        }
    }

    /** Issue #79: [OnlineLink.via] of a saved file (no extension's interceptors or site apply to it). */
    const val SAVED_VIA = "Downloaded"

    /**
     * B23: the episode was prepared in the background (fresh links, subtitles, availability checked): it starts at
     * once with the session's own player path and failover. An alternative from another source is offered first
     * unless the person chose "Never show again". False: nothing usable was prepared, the normal resolve runs.
     */
    /**
     * The links prepared for [s]'s episode that may be used now; null = none with video.
     * Item 82: prepared from another extension while that was allowed, then Other extensions was turned Off:
     * it is not played, offered or announced; the title's own extension is asked as usual.
     */
    private fun usablePrepared(app: Context, s: State): dev.asfakul.yumeiro.online.anticipation.Anticipator.Prepared? {
        val e = s.episode ?: return null
        val p = runCatching { dev.asfakul.yumeiro.online.anticipation.Anticipator.take(s.api, s.detail.url, s.version, e.data) }.getOrNull()
        val allowed = p != null && p.links.any { !it.audioOnly } && OtherSources.preparedAllowed(OtherSources.modeNow(app), p.via)
        if (p != null && !allowed && p.via != null) Log.i(TAG, "prepared alternative from ${p.via} dropped: Other extensions is Off")
        return p.takeIf { allowed }
    }

    private fun startPrepared(app: Context, s: State, resumeMs: Long?): Boolean {
        val e = s.episode ?: return false
        val p = runCatching { dev.asfakul.yumeiro.online.anticipation.Anticipator.take(s.api, s.detail.url, s.version, e.data) }.getOrNull() ?: return false
        if (p.links.none { !it.audioOnly }) return false
        // forkbycarl PLAY-1: a background preparation with no link from the title's own extension (a WebView plugin is
        // held back while the app is closed, or it was slow then) no longer replaces asking it now: the second play of
        // an episode listed "MhdFlix · Sin fuentes" next to other extensions' links. The normal search asks it first.
        if (p.links.none { it.via == null && !it.audioOnly } && runCatching { ExtensionManager.provider(s.api) }.getOrNull() != null) {
            Log.i(TAG, "prepared ${s.title}: no link from ${s.api}; asking it again")
            return false
        }
        job?.cancel() // the previous episode's gathering, if still running
        dev.asfakul.yumeiro.player.StartTimeline.mark("prepared", "${p.links.size} links")
        // r48 item 39: the chosen audio first among the prepared links too.
        val sorted = OnlineRepository.audioFirst(p.links, AudioLanguages.preferred.value ?: defaultAudioKey(), s.version)
        val via = p.via
        fun sourceOf(link: OnlineLink) = link.via ?: via ?: s.api
        val sources = sorted.map(::sourceOf).distinct()
            .filter { ExtensionManager.provider(it) is AniyomiProvider }.toSet()
        if (sources.isEmpty()) {
            playPrepared(app, s, sorted, p.subtitles, p.others, via, resumeMs)
        } else {
            job = scope.launch {
                val ranked = kotlinx.coroutines.withContext(Dispatchers.IO) {
                    val (own, alternatives) = sorted.partition { it.via == null }
                    fun preferred(link: OnlineLink): Boolean {
                        val source = sourceOf(link)
                        return !link.audioOnly && source in sources && AniyomiPlaybackPreferences.wasPreferred(source, link.url)
                    }
                    own.sortedByDescending(::preferred) + alternatives.sortedByDescending(::preferred)
                }
                if (_state.value == s) playPrepared(app, s, ranked, p.subtitles, p.others, via, resumeMs)
            }
        }
        return true
    }

    private fun playPrepared(
        app: Context,
        s: State,
        links: List<OnlineLink>,
        subtitles: List<OnlineSubtitle>,
        others: List<String>,
        via: String?,
        resumeMs: Long?,
    ) {
        val seeded = s.copy(links = links, subtitles = subtitles, others = others, linksDone = true, linkIndex = 0, offer = null)
        if (via != null && dev.asfakul.yumeiro.online.anticipation.AnticipationPrefs.askBeforeAlternative.value) {
            Log.i(TAG, "prepared alternative from $via for ${s.title}: asking first")
            _state.value = seeded.copy(phase = Phase.RESOLVING, offer = Offer(via, s.api))
            return
        }
        // r72: "Let me pick" holds a prepared next episode too: its sources are listed and wait for a tap.
        if (StreamPrefs.pick.value == StreamPrefs.Pick.ASK) {
            pickResume = resumeMs
            _state.value = seeded.copy(phase = Phase.RESOLVING, picking = true)
            return
        }
        _state.value = seeded
        Log.i(TAG, "prepared ${s.title}: ${links.size} links${via?.let { " from $it" }.orEmpty()}")
        if (via != null) dev.asfakul.yumeiro.ui.components.AppMessages.show(app, app.getString(dev.asfakul.yumeiro.R.string.an_playing_from, via, s.api))
        playCurrent(app, 0, resumeMs)
        if (s.cached) return
        OtherSources.init(app)
        if (OtherSources.mode.value == OtherSources.Mode.PARALLEL) {
            val prepared = links.mapNotNull { it.via }.toSet()
            resolve(app, null, keepPlaying = true, prepared = prepared)
        }
    }

    /** B23 offer: "Play alternative". */
    fun acceptOffer(context: Context) {
        val s = _state.value ?: return
        if (s.offer == null) return
        _state.value = s.copy(offer = null)
        playCurrent(context.applicationContext, 0, null)
    }

    /** B23 offer: "Skip" — on to the episode after it (or the normal search when it is the last one). */
    fun skipOffer(context: Context) {
        val s = _state.value ?: return
        if (s.offer == null) return
        if (s.hasNext) playEpisode(context, s.index + 1)
        else { _state.value = s.copy(offer = null, links = emptyList(), linksDone = false); resolve(context.applicationContext, null) }
    }

    /** B23 offer: "Never show again" — alternatives play without asking from now on (still with a note), this one too. */
    fun neverAskOffer(context: Context) {
        dev.asfakul.yumeiro.online.anticipation.AnticipationPrefs.setAskBeforeAlternative(context, false)
        acceptOffer(context)
    }

    /**
     * forkbycarl PLAY-2: the title's own extension, asked once more when its first answer has no video. Opening the
     * same episode again ran into the title page's background preparation: its extension call keeps running after
     * Play cancels it, and the extension (MhdFlix) answered the second, simultaneous call with nothing ("Sin fuentes").
     * The retry waits a moment and asks again; only one Done is sent.
     */
    private fun ownLinks(provider: com.lagradost.cloudstream3.MainAPI, data: String): kotlinx.coroutines.flow.Flow<LinkEvent> = kotlinx.coroutines.flow.flow {
        val begun = System.currentTimeMillis()
        var got = false
        var firstDone: LinkEvent.Done? = null
        OnlineRepository.links(provider, data, reportHosters = true).collect { ev ->
            if (ev is LinkEvent.Link && !ev.link.audioOnly) got = true
            if (ev is LinkEvent.Done) firstDone = ev else emit(ev)
        }
        // Aniyomi may finish its hoster and legacy lookups after the fast retry window.
        // Let it retry once within the session budget before reporting an empty result.
        val retry = provider is AniyomiProvider ||
            System.currentTimeMillis() - begun <= OWN_RETRY_WITHIN_MS
        if (got || !retry || firstDone?.error?.contains("429") == true) {
            firstDone?.let { emit(it) }
            return@flow
        }
        Log.i(TAG, "${provider.name}: no video on the first answer; asking once more")
        delay(OWN_RETRY_DELAY_MS)
        var done = false
        OnlineRepository.links(provider, data, reportHosters = true, force = true).collect { ev -> if (ev is LinkEvent.Done) done = true; emit(ev) }
        if (!done) firstDone?.let { emit(it) }
    }
    private const val OWN_RETRY_WITHIN_MS = 20_000L
    private const val OWN_RETRY_DELAY_MS = 1_500L

    private suspend fun ensureSourceRegistries(context: Context, onRegistryReady: () -> Unit) {
        dev.asfakul.yumeiro.sources.Bridges.start(context)
        onRegistryReady()
        kotlinx.coroutines.supervisorScope {
            listOf(
                async(Dispatchers.IO) {
                    loadRegistry("CloudStream") { ExtensionManager.ensureLoaded(context) }
                    onRegistryReady()
                },
                async(Dispatchers.IO) {
                    loadRegistry("Mihon/Aniyomi") { dev.asfakul.yumeiro.sources.tachiyomi.TachiyomiExtensions.ensureLoaded(context) }
                    onRegistryReady()
                },
                async(Dispatchers.IO) {
                    loadRegistry("ecosystem") { dev.asfakul.yumeiro.sources.ecosystem.EcosystemRegistry.ensureReady(context) }
                    onRegistryReady()
                },
            ).awaitAll()
        }
    }

    private suspend fun loadRegistry(name: String, load: suspend () -> Unit) {
        try {
            load()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "$name registry warm-up failed; continuing with other sources", e)
        }
    }

    private var renewal: Job? = null
    private var verifiedId: String? = null

    private suspend fun sourceEntry(app: Context, d: OnlineDetail, data: String, version: String) =
        kotlinx.coroutines.withContext(EpisodeSources.io) {
            AudioLanguages.init(app)
            val profile = dev.asfakul.yumeiro.profiles.Profiles.currentFlow.first().toString()
            val audio = AudioLanguages.preferred.value ?: defaultAudioKey()
            val key = EpisodeSources.key(profile, d.api, d.url, data, version, audio)
            key to EpisodeSources.get(app, key)
        }

    internal suspend fun hasSource(app: Context, d: OnlineDetail, data: String, version: String) =
        sourceEntry(app, d, data, version).second != null

    private fun restoreOrResolve(app: Context, resume: Long?) {
        cancelLookups()
        val initial = _state.value ?: return
        val data = initial.data ?: return
        job = scope.launch {
            val (key, hit) = sourceEntry(app, initial.detail, data, initial.version)
            if (_state.value?.ageNoticeStarted !== initial.ageNoticeStarted) return@launch
            val state = (_state.value ?: return@launch).copy(sourceKey = key, cached = hit != null, resumeAt = resume)
            _state.value = state
            if (hit == null && startPrepared(app, state, resume)) return@launch
            state.episode?.let {
                dev.asfakul.yumeiro.online.anticipation.Anticipator.cancelWarm(state.api, state.detail.url, state.version, data)
            }
            if (hit == null) {
                resolve(app, resume)
                return@launch
            }
            playPrepared(app, state, listOf(hit.link), hit.subs, emptyList(), null, resume)
            if (hit.stale(System.currentTimeMillis())) renewal = scope.launch(Dispatchers.IO) renew@{
                val api = ExtensionManager.provider(state.api) ?: return@renew
                val fresh = runCatching { kotlinx.coroutines.withTimeoutOrNull(25_000L) {
                    OnlineRepository.renew(api, data, hit.link)
                } }.getOrNull() ?: return@renew
                kotlinx.coroutines.withContext(EpisodeSources.io) {
                    if (EpisodeSources.get(app, key) === hit) {
                        EpisodeSources.put(app, key, fresh.first, fresh.second, OnlineRepository.canRestore(api, fresh.first))
                    }
                }
            }
        }
    }

    private fun cancelLookups() {
        renewal?.cancel()
        verifiedId = null
        job?.cancel()
        searchJob?.cancel()
        failoverJob?.cancel()
    }

    private fun resolve(context: Context, resumeMs: Long?, keepPlaying: Boolean = false, prepared: Set<String> = emptySet()) {
        cancelLookups()
        val start = _state.value ?: return
        val data = start.data ?: return
        val trace = SourceTrace()
        val restartOwn = CompletableDeferred<Unit>()
        ownRestart = restartOwn
        _state.value = start.copy(pendingHosters = emptyMap(), ownSearching = false, linksDone = false, trace = trace)
        job = scope.launch(gather) {
            val ownProvider = CompletableDeferred<com.lagradost.cloudstream3.MainAPI?>()
            fun findOwnProvider() {
                if (!ownProvider.isCompleted) ExtensionManager.provider(start.api)?.let { ownProvider.complete(it) }
            }
            findOwnProvider()
            val changes = kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.CONFLATED)
            changes.trySend(Unit)
            launch {
                try {
                    ensureSourceRegistries(context) {
                        findOwnProvider()
                        changes.trySend(Unit)
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "source registry warm-up failed; using providers loaded so far", e)
                } finally {
                    findOwnProvider()
                    ownProvider.complete(null)
                    changes.close()
                }
            }
            AudioLanguages.init(context)
            OtherSources.init(context)
            ServerMemory.ensureLoaded(context)
            val provider = withTimeoutOrNull(15_000L) { ownProvider.await() }
            if (provider != null && !keepPlaying && !restartOwn.isCompleted) {
                trace.queue(listOf(provider))
                trace.start(start.api)
            }
            // r37 item 24: opened from one extension picked in "Show videos from": its own sources first and alone.
            val focused = focusedOn(start.api, dev.asfakul.yumeiro.ui.screens.online.YumixPick.selected.value, provider != null)
            revealed = !focused || keepPlaying; startedOutside = false; fallbackResume = resumeMs
            val missingOwn = if (provider == null) "The extension “${start.api}” isn't installed or is turned off." else null
            ExtensionManager.releaseProbes(keep = start.suggest?.remote?.key)
            val probeApis = java.util.concurrent.ConcurrentHashMap<String, ExtensionManager.Probe>()
            dev.asfakul.yumeiro.player.StartTimeline.mark("provider")
            var started = keepPlaying
            val begun = System.currentTimeMillis()
            var firstAt = 0L
            var firstOwnAt = 0L
            var ownDone = provider == null || keepPlaying
            var ownError: String? = missingOwn
            fun linkKey(link: OnlineLink) = (link.via ?: start.api) to link.url
            val links = LinkedHashMap<Pair<String, String>, OnlineLink>()
            val subs = LinkedHashMap<String, OnlineSubtitle>()
            val matched = LinkedHashSet<String>()
            if (keepPlaying) {
                (start.links + start.held).forEach { links[linkKey(it)] = it }
                trace.seedCounts(links.values.filterNot { it.audioOnly }.groupingBy { it.via ?: start.api }.eachCount())
                start.subtitles.forEach { subs[it.url] = it }
                matched += start.others
            }
            var skipped = 0
            val skipKinds = java.util.EnumMap<SkipKind, Int>(SkipKind::class.java)
            val skipNoted = HashSet<String>()
            // B17: other extensions join at once (PARALLEL), or once the own one is slow, empty or refused (WHEN_NEEDED).
            val mode = OtherSources.mode.value
            val need = CompletableDeferred<Boolean>()
            if (mode == OtherSources.Mode.PARALLEL || start.refreshed || provider == null || keepPlaying) need.complete(true)
            var mayHaveOtherCandidates = mode != OtherSources.Mode.OFF
            fun isAniyomiSource(name: String): Boolean =
                ExtensionManager.provider(name)?.let(OtherSources::isAniyomi) == true
            // Extensions can emit dozens of links/subtitles in a burst. They are gathered silently
            // here and handed to the UI in staggered batches, never one recomposition per link.
            var lastPublish = 0L
            var pendingPublish = false
            // r52 (run 49019290636 d_, api33-lowram): the list finished in 301 ms, before the picture started; the start that
            // followed published again with done=false and the list stayed "not done" for good. Once gathered, it stays done.
            var gathered = false
            var heldNoted = false
            val preferences = AniyomiPlaybackPreferences()
            fun preferred(link: OnlineLink): Boolean =
                !link.audioOnly && preferences.contains(link.via ?: start.api, link.url)
            fun publish(doneNow: Boolean, error: String? = null) {
                val t = System.currentTimeMillis()
                if (!doneNow && t - lastPublish < PUBLISH_GAP_MS) { pendingPublish = true; return }
                val done = doneNow || gathered
                lastPublish = t; pendingPublish = false
                val audio = AudioLanguages.preferred.value ?: defaultAudioKey()
                val v = _state.value?.version.orEmpty()
                val h = dev.asfakul.yumeiro.player.VideoPrefs.quality.value.height
                // B17: the title's own extension stays first (Hikari learned that a same-named video from elsewhere must never jump ahead).
                val (own, other) = links.values.partition { it.via == null }
                val ownSorted = OnlineRepository.sortLinks(own, audio, v, h, start.api)
                    .sortedByDescending(::preferred)
                val (otherAni, otherStream) = other.partition { it.via?.let(::isAniyomiSource) == true }
                val otherSorted = OnlineRepository.sortLinks(otherStream, audio, v, h) + OnlineRepository.sortLinks(otherAni, audio, v, h)
                    .sortedByDescending(::preferred)
                // r37 item 24: until revealed, a focused title lists only its own extension's sources.
                val show = revealed
                val sorted = if (show) ownSorted + otherSorted else ownSorted
                val held = if (show) emptyList() else otherSorted
                val fallback = !show && ownDone && own.none { !it.audioOnly } && other.any { !it.audioOnly }
                val subList = subs.values.toList()
                _state.update { cur ->
                    if (cur == null || cur.trace !== trace) return@update cur
                    // A manual retry can finish while the other providers are still publishing batches.
                    val retried = restartOwn.isCompleted
                    val combined = if (retried) cur.links.filter { linkKey(it) !in links } + sorted else sorted
                    val subtitles = if (retried) subList + cur.subtitles.filter { it.url !in subs } else subList
                    val keep = cur.link?.let(::linkKey)
                    val idx = keep?.let { key -> combined.indexOfFirst { linkKey(it) == key } }?.takeIf { it >= 0 } ?: cur.linkIndex
                    cur.copy(links = combined, subtitles = subtitles, linkIndex = idx, linksDone = done, skipped = skipped, skips = skipKinds.toMap(), others = matched.toList(),
                        focused = focused, held = held, ownDone = if (retried) cur.ownDone else ownDone,
                        fallback = (fallback || (cur.fallback && !show)) && !startedOutside && combined.none { it.via == null && !it.audioOnly },
                        message = if (done && sorted.isEmpty() && held.isEmpty()) error ?: tr(R.string.no_playable_sources_were_found, "No playable sources were found.") else cur.message)
                }
                resumeAwaiting(context, data, done)
            }
            suspend fun startIfReady(force: Boolean) {
                if (startedOutside) { started = true; return }
                if (started || links.isEmpty()) return
                val now = System.currentTimeMillis()
                val ownPlayable = links.values.any { it.via == null && !it.audioOnly }
                // r37 item 24: a focused title never starts on another extension's link by itself; when its own
                // extension is done with nothing, the player says so (fallback) and the person continues.
                if (!revealed && !ownPlayable) { if (ownDone && links.values.any { !it.audioOnly }) { lastPublish = 0L; publish(false) }; return }
                val anyPlayable = links.values.any { !it.audioOnly }
                if (!anyPlayable) return
                val preferredAudioReady = ownPlayable && !preferences.hasPending(start.api) &&
                    !AudioLanguages.waitForPreferredLinks(links.values.filter { it.via == null && !it.audioOnly },
                        start.version, AudioLanguages.preferred.value ?: defaultAudioKey())
                val ready = force || preferredAudioReady || when {
                    // Starts on the first link that has a picture (an audio-only link waits for the burst).
                    // r48 item 39: with Dub (or a language) chosen, a start on only other-audio links waits up to
                    // AUDIO_WAIT_MS for a fitting one from the same extension (Sub links often arrive first).
                    ownPlayable && provider is AniyomiProvider && !ownDone &&
                        now - firstOwnAt < (if (preferences.hasPending(start.api)) AUDIO_WAIT_MS else GATHER_MS) ->
                        links.values.any { it.via == null && preferred(it) }
                    ownPlayable -> (ownDone || now - firstOwnAt >= GATHER_MS) && (ownDone || now - firstOwnAt >= AUDIO_WAIT_MS ||
                        !AudioLanguages.waitForPreferredLinks(links.values.filter { it.via == null && !it.audioOnly },
                            _state.value?.version.orEmpty(), AudioLanguages.preferred.value ?: defaultAudioKey()))
                    // B17: the fastest working source wins once the own extension is slow or has nothing.
                    anyPlayable -> ownDone || now - begun >= OtherSources.OWN_HOLD_MS
                    else -> false
                }
                if (!ready) return
                started = true
                lastPublish = 0L
                publish(false)
                // 22-Dec item 30: "Let me pick": the list stays up (and keeps filling), nothing starts by itself.
                // r72 (run 51420219544): also when the list finishes first (the forced start at the end of the
                // gathering used to skip this check and played the first source).
                if (StreamPrefs.pick.value == StreamPrefs.Pick.ASK) {
                    pickResume = resumeMs
                    _state.update { cur -> if (cur?.data == data) cur.copy(picking = true) else cur }
                    return
                }
                kotlinx.coroutines.withContext(Dispatchers.Main.immediate) {
                    // r55 i33 (run 50040194488, phones): links were gathered, the start never reached the player and the
                    // session sat on RESOLVING for good. A start that finds the session changed or its list still empty
                    // says why and is tried again on the next tick instead of being spent.
                    val cur = _state.value
                    if (cur != null && cur.trace === trace && cur.links.isNotEmpty()) playCurrent(context, 0, resumeMs)
                    else {
                        if (!heldNoted) Log.w(TAG, "start held: same=${cur?.data == data} listed=${cur?.links?.size} gathered=${links.size}")
                        heldNoted = true; started = false
                    }
                }
            }

            val ticker = launch {
                while (true) {
                    delay(dev.asfakul.yumeiro.player.HeatGuard.interval(if (started) 250 else 120))
                    if (!need.isCompleted && System.currentTimeMillis() - begun >= OtherSources.OWN_HOLD_MS && links.values.none { it.via == null && !it.audioOnly }) need.complete(true)
                    startIfReady(false); if (pendingPublish) publish(false)
                }
            }
            // F-05-N (ADR-057): stream-only add-ons (Nuvio scrapers) join with their own links when on.
            val ownFlow = if (provider == null || keepPlaying) emptyFlow() else channelFlow<OtherSources.Hit> {
                val lookup = launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
                    StreamAddons.withAddons(context, start.detail, start.episode, if (start.refreshed) OnlineRepository.links(provider, data, reportHosters = true, force = true) else ownLinks(provider, data))
                        .catch { emit(LinkEvent.Done(false, it.javaClass.simpleName)) }
                        .collect { send(OtherSources.Hit.Event("", it)) }
                }
                val handle = restartOwn.invokeOnCompletion {
                    need.complete(true)
                    lookup.cancel()
                }
                try {
                    lookup.join()
                } finally {
                    handle.dispose()
                }
            }
            val sweep = channelFlow<OtherSources.Hit> {
                if (mode == OtherSources.Mode.OFF || !need.await()) {
                    mayHaveOtherCandidates = false
                    return@channelFlow
                }
                // Start installed providers immediately. Registries only add unseen names.
                val asked = prepared.toMutableSet()
                val slots = kotlinx.coroutines.sync.Semaphore(OtherSources.LOADS)
                while (changes.receiveCatching().isSuccess) {
                    val others = OtherSources.candidates(
                        start.api, OtherSources.seriesOf(start.detail.type) ?: (start.episode != null).takeIf { it },
                        AdultContent.isAdult(start.detail.api, start.detail.type),
                        ExtensionManager.providers(), { it is dev.asfakul.yumeiro.sources.lookup.StreamLookupProvider },
                        cap = Int.MAX_VALUE, animeCap = Int.MAX_VALUE,
                    ).filter { asked.add(it.name) }
                    if (others.isEmpty()) continue
                    launch {
                        OtherSources.sweep(start.detail, start.version, start.episode, others, need,
                            trace = trace, sharedSlots = slots, force = start.refreshed).collect { send(it) }
                    }
                }
                mayHaveOtherCandidates = asked.isNotEmpty()
            }.catch { e -> Log.w(TAG, "sweep error: ${e.javaClass.simpleName}") }
            // R28 item 3: still no picture after MarketProbe.AFTER_MS → extensions that aren't installed are asked too.
            val market = MarketProbe.sweep(context, start.detail, start.version, start.episode, AdultContent.isAdult(start.detail.api, start.detail.type), begun,
                trace = trace,
                anyPlayable = { started || _state.value?.links?.any { !it.audioOnly } == true },
                loaded = { p -> p.apis.forEach { a -> probeApis[a.name] = p } }).catch { e -> Log.w(TAG, "market error: ${e.message}") }
            val ok = withTimeoutOrNull(if (start.refreshed) 35_000L else LINKS_DONE_BOUND_MS) {
                merge(ownFlow, sweep, market).flowOn(preferences).transformWhile { ev ->
                    emit(ev)
                    // Round 2 (heat): once a video plays and enough backups are in, stop asking the
                    // extensions for more mirrors (each one is more network, parsing and battery).
                    // forkbycarl PLAY-1: the title's own extension is always heard to the end; only the extra mirrors stop.
                    val enough = GatherCap.enough(started, links.values.count { !it.audioOnly }, subs.size, System.currentTimeMillis() - firstAt)
                    mayHaveOtherCandidates || !ownDone || !enough
                }.collect { hit ->
                    val via = hit.api.ifEmpty { null }
                    if (via == null && restartOwn.isCompleted) return@collect
                    if (hit is OtherSources.Hit.Matched) { matched += hit.api; return@collect }
                    when (val ev = (hit as OtherSources.Hit.Event).event) {
                        is LinkEvent.Link -> {
                            if (!acceptSource(start.rejected, ev.link)) return@collect
                            val now = System.currentTimeMillis()
                            if (links.isEmpty()) { firstAt = now; dev.asfakul.yumeiro.player.StartTimeline.mark("first link", ev.link.name) }
                            if (via == null && !ev.link.audioOnly && firstOwnAt == 0L) firstOwnAt = now
                            val unknown = ev.link.audioUnknown || hit.audioUnknown
                            val link = if (via == null) ev.link else ev.link.copy(
                                via = via, audioUnknown = unknown, providerVersion = hit.providerVersion,
                            )
                            val key = linkKey(link)
                            val source = key.first
                            val fromAniyomi = if (via == null) provider is AniyomiProvider else isAniyomiSource(via)
                            if (fromAniyomi && !link.audioOnly && key !in links && !preferences.hasResult(source, link.url) &&
                                kotlinx.coroutines.withContext(Dispatchers.IO) { AniyomiPlaybackPreferences.wasPreferred(source, link.url) }
                            ) {
                                preferences.record(source, link.url, preferred = true)
                            }
                            if (via == null && restartOwn.isCompleted) return@collect
                            if (links.putIfAbsent(key, link) == null && !link.audioOnly) trace.link(source)
                            if (via != null && !ev.link.audioOnly) probeApis[via]?.let { p -> offerInstall(data, p, via) }
                            if (started) publish(false) else {
                                startIfReady(false)
                                if (!started) publish(false)
                            }
                        }
                        is LinkEvent.Subtitle -> { subs.putIfAbsent(ev.subtitle.url, ev.subtitle); if (started) publish(false) }
                        is LinkEvent.Skipped -> {
                            skipped++
                            skipKinds[ev.kind] = (skipKinds[ev.kind] ?: 0) + 1
                            // Q1 (r52): the reason reaches the diagnostics log once per extension and reason (scrubbed).
                            val from = via ?: start.api
                            if (skipNoted.add("$from|${ev.kind}|${ev.reason}") && skipNoted.size <= SKIP_LOG_MAX) SkipReport.log(from, ev)
                        }
                        is LinkEvent.Hoster -> if (via == null) showHosterProgress(data, ev)
                        is LinkEvent.Done -> if (via == null && !ownDone) {
                            trace.finish(start.api, ev.error)
                            ownDone = true; ownError = ev.error
                            // WHEN_NEEDED: an own extension that gave a picture skips the sweep; one that gave nothing starts it.
                            need.complete(links.values.none { it.via == null && !it.audioOnly })
                            startIfReady(false)
                        }
                    }
                }
                true
            }
            ticker.cancel()
            if (_state.value?.trace !== trace) return@launch
            trace.finishPending(trace.snapshot().map { it.name })
            _state.update { if (it?.data == data && !it.ownSearching) it.copy(pendingHosters = emptyMap()) else it }
            // r52 (run 49016559367 d_): say when and how the gathering ended; a list that never reached "done" left no trace.
            Log.i(TAG, "links gathered ok=$ok links=${links.size} subs=${subs.size} skipped=$skipped after ${System.currentTimeMillis() - begun} ms")
            need.complete(false)
            gathered = true
            // Probes that found nothing are unloaded now; the one offered for install stays until the session ends.
            ExtensionManager.releaseProbes(keep = _state.value?.suggest?.remote?.key)
            if (ok == true && _state.value?.let { it.data == data && !it.linksDone } == true) publish(true, ownError)
            if (ok == null) publish(true, tr(R.string.the_source_took_too_long_to, "The source took too long to answer."))
            startIfReady(true)
            // r37 item 24: waiting on "No source from this extension … Continue" is not a failure.
            if (!start.refreshed && !started && !startedOutside && _state.value?.fallback == true) return@launch
            if (!started && !startedOutside) _state.update {
                if (it?.trace === trace) it.copy(phase = Phase.FAILED, fallback = false, message = unavailable()) else it
            }
        }
    }

    private val declinedInstall = java.util.Collections.synchronizedSet(HashSet<String>())

    /** R28 item 3: the first picture from an uninstalled extension → the player offers it ([State.suggest]). */
    private fun offerInstall(data: String, p: ExtensionManager.Probe, via: String) {
        if (p.remote.key in declinedInstall) return
        _state.update { cur ->
            if (cur == null || cur.data != data || cur.suggest != null) cur
            else cur.copy(suggest = MarketProbe.Suggestion(p.remote, p.report.level, p.report.summary, via))
        }
    }

    /** "Install" on the offer: the extension is installed (asking first only when its check flagged something). */
    fun installSuggested(context: Context, onDone: (Result<InstalledExtension>) -> Unit = {}) {
        val s = _state.value?.suggest ?: return
        val app = context.applicationContext
        scope.launch {
            val r = runCatching { ExtensionManager.install(app, s.remote, ExtensionReview.Mode.IF_RISKY) }
            if (r.isSuccess) {
                ExtensionManager.releaseProbes()
                OnlineRepository.clearCaches()
                _state.update { it?.copy(suggest = null) }
            }
            onDone(r)
        }
    }

    /** "Not now": the offer goes and isn't shown again for this extension until the app restarts. */
    fun dismissSuggested() {
        val s = _state.value?.suggest ?: return
        declinedInstall += s.remote.key
        _state.update { it?.copy(suggest = null) }
    }

    /**
     * B17: failover found every link so far dead while other extensions were still answering. The first new
     * link that hasn't failed plays; when the search ends with none, the usual last steps run.
     */
    private fun resumeAwaiting(context: Context, data: String, done: Boolean) {
        val cur = _state.value ?: return
        if (!cur.awaiting || cur.data != data) return
        val i = cur.links.indexOfFirst { !it.audioOnly && it.url !in cur.failed }
        if (i < 0 && !done) return
        if (cur.videoId != null && cur.phase == Phase.PLAYING) {
            _state.update { it?.copy(awaiting = false) }
            return
        }
        _state.update { it?.copy(awaiting = false, phase = Phase.PLAYING) }
        scope.launch {
            if (_state.value?.data != data) return@launch
            if (i >= 0) { Log.w(TAG, "failover (late source) → ${cur.links[i].name}"); playCurrent(context, i, cur.awaitPos) }
            else if (!failover(context, cur.awaitPos)) _state.update { it?.copy(phase = Phase.FAILED, message = it.message ?: tr(R.string.every_source_failed_to_play, "Every source failed to play.")) }
        }
    }

    /** "Load more" in the source lists: shows the next [PAGE] sources (already gathered in the background). */
    fun loadMore() {
        _state.update { it?.copy(visible = (it.shownLinks + PAGE).coerceAtMost(it.links.size.coerceAtLeast(PAGE))) }
    }

    private fun playCurrent(context: Context, linkIndex: Int, resumeMs: Long?) {
        val s = _state.value ?: return
        val link = s.links.getOrNull(linkIndex) ?: return
        val data = s.data ?: return
        // NBUG-12 NB12-4: after the fresh loadLinks the same link must really play again. With the same
        // id IncomingMedia publishes an equal item, its StateFlow drops it, the player never reloads
        // and the session sat on the old error forever (the last resort was never reached).
        val id = videoIdFor(s.api, data) + ":" + ((link.via ?: s.api) + "|" + link.url).hashCode().toUInt().toString(16) + (if (s.refreshed) "r" + s.attempt else "")
        val resume = resumeMs ?: OnlineHistory.progressFor(s.api, s.detail.url, data, s.episode)?.takeIf { !it.finished }?.positionMs ?: 0L
        _state.update { cur -> (cur ?: s).copy(phase = Phase.PLAYING, linkIndex = linkIndex, resumeAt = resume, videoId = id, message = null, visible = maxOf(s.visible, linkIndex + 1), offer = null, picking = false) }
        dev.asfakul.yumeiro.player.StartTimeline.mark("player start", link.qualityLabel)
        Log.i(TAG, "play ${s.title} via ${link.name}${link.via?.let { " from $it" }.orEmpty()} (${link.qualityLabel}, ${link.formatLabel}) ${link.url.substringBefore('?').take(120)}")
        // B17: a link from another extension uses that extension's interceptors and site address.
        val provider = ExtensionManager.provider(link.via ?: s.api)
        OnlinePlayback.registerInterceptors(provider, link)
        val request = OnlinePlayback.request(s.title, link, s.subtitles, s.detail.posterUrl)
        // ANIME-3: a source that links a YouTube watch page (Yumeiro Anime's official channels) plays
        // through the app's own YouTube streams, as the YouTube tab does; the stream resolver only
        // hands YouTube links to the YouTube app, so the episode never played in Yumeiro.
        val ytId = if (OnlinePlayback.isYouTubePage(link.url)) dev.asfakul.yumeiro.youtube.YouTube.idFrom(link.url) else null
        if (ytId != null) { playYouTube(context, ytId, request, id, resume, s.detail.api); return }
        val site = runCatching { provider?.mainUrl }.getOrNull()
        AccessLadder.reset(request.url); AccessLadder.hint(request.url, site)
        IncomingMedia.open(context, request, id = id, positionMs = resume, folder = s.detail.api)
    }

    private var ytJob: Job? = null

    private fun playYouTube(context: Context, ytId: String, base: dev.asfakul.yumeiro.stream.StreamRequest, id: String, resume: Long, folder: String) {
        ytJob?.cancel()
        val app = context.applicationContext
        ytJob = scope.launch {
            runCatching { dev.asfakul.yumeiro.youtube.YouTubeStreams.videoRequest(app, ytId) }
                .onSuccess { yt ->
                    if (_state.value?.videoId != id) return@onSuccess // another episode or source was picked meanwhile
                    Log.i(TAG, "youtube $ytId -> ${yt.format}")
                    // Group YouTube: YouTubePlayback's refresher renews an expired or refused link (403).
                    IncomingMedia.open(app, yt.copy(title = base.title, logoUrl = base.logoUrl ?: yt.logoUrl,
                        subtitles = base.subtitles + yt.subtitles), id = id, positionMs = resume, folder = folder)
                }
                .onFailure { e ->
                    if (e is kotlinx.coroutines.CancellationException) return@onFailure
                    Log.w(TAG, "youtube $ytId failed: ${e.javaClass.simpleName}: ${e.message}")
                    if (_state.value?.videoId != id) return@onFailure
                    _state.update { it?.copy(phase = Phase.FAILED, message = dev.asfakul.yumeiro.youtube.YtAccount.refusalMessage(e) ?: "YouTube couldn't play this episode: ${OnlineErrors.friendly(e)}") }
                }
        }
    }

    /** Switches to another link of the same episode, keeping the position. */
    /** Adds a subtitle found by search and reloads the current source at [positionMs]. */
    fun addSubtitle(context: Context, subtitle: OnlineSubtitle, positionMs: Long) {
        val s = _state.value ?: return
        _state.value = s.copy(subtitles = (listOf(subtitle) + s.subtitles).distinctBy { it.url })
        if (s.link != null) playCurrent(context.applicationContext, s.linkIndex, positionMs)
    }

    /** B20 S6: subtitles the player should add and turn on now (a translation); no re-resolve. */
    private val _subtitlePicks = kotlinx.coroutines.flow.MutableSharedFlow<Pair<String, OnlineSubtitle>>(extraBufferCapacity = 4)
    val subtitlePicks: kotlinx.coroutines.flow.SharedFlow<Pair<String, OnlineSubtitle>> = _subtitlePicks

    /** B20 S6: adds a Yumeiro-made track to this episode; the open player adds it at the same position and selects it. */
    fun offerSubtitle(subtitle: OnlineSubtitle) {
        val s = _state.value ?: return
        val id = s.videoId ?: return
        _state.value = s.copy(subtitles = (s.subtitles.filter { it.url != subtitle.url }) + subtitle)
        _subtitlePicks.tryEmit(id to subtitle)
    }

    private var searchJob: Job? = null
    private var ownRestart: CompletableDeferred<Unit>? = null

    /**
     * forkbycarl PLAY-2: manual "Search again" for the title's own extension when it showed no sources. It asks the
     * extension once more (up to [MANUAL_SEARCH_MS]), adds what it finds to the list and, if nothing is playing, plays
     * the first one. Only the original provider is restarted. Other lookups continue publishing.
     */
    fun searchOwnAgain(context: Context, positionMs: Long) {
        val s = _state.value ?: return
        val data = s.data ?: return
        val provider = ExtensionManager.provider(s.api) ?: return
        val app = context.applicationContext
        val trace = s.trace ?: SourceTrace()
        searchJob?.cancel()
        ownRestart?.complete(Unit)
        _state.update { cur ->
            if (cur?.data != data || cur.trace !== s.trace) cur
            else cur.copy(ownSearching = true, ownDone = false, pendingHosters = emptyMap(), trace = trace)
        }
        trace.restart(provider, s.links.count { (it.via ?: s.api) == s.api && !it.audioOnly })
        searchJob = scope.launch {
            var found = 0
            try {
                val completed = withTimeoutOrNull(MANUAL_SEARCH_MS) {
                    // forkbycarl SRC-3: the same sources as the first search, add-ons included (the button used to ask the extension only).
                    StreamAddons.withAddons(app, s.detail, s.episode, ownLinks(provider, data)).flowOn(Dispatchers.IO).collect { ev ->
                        kotlinx.coroutines.currentCoroutineContext().ensureActive()
                        val cur = _state.value?.takeIf { it.trace === trace && it.data == data } ?: return@collect
                        when (ev) {
                            is LinkEvent.Link -> {
                                val link = ev.link
                                val source = link.via ?: s.api
                                if (!link.audioOnly) found++
                                if (cur.links.any { it.url == link.url && (it.via ?: s.api) == source }) return@collect
                                val wasEmpty = cur.links.none { !it.audioOnly }
                                _state.update { current ->
                                    if (current == null || current.trace !== trace) current
                                    else current.copy(links = listOf(link) + current.links,
                                        linkIndex = if (current.links.isEmpty()) 0 else current.linkIndex + 1,
                                        visible = current.visible + 1)
                                }
                                if (!link.audioOnly) trace.link(source)
                                if (wasEmpty && !link.audioOnly && cur.phase != Phase.PLAYING) {
                                    startedOutside = true
                                    playCurrent(app, 0, positionMs)
                                }
                            }
                            is LinkEvent.Hoster -> showHosterProgress(data, ev)
                            is LinkEvent.Subtitle -> _state.update { current ->
                                if (current == null || current.trace !== trace || current.subtitles.any { it.url == ev.subtitle.url }) current
                                else current.copy(subtitles = current.subtitles + ev.subtitle)
                            }
                            is LinkEvent.Done -> trace.finish(s.api, ev.error, manual = true)
                            else -> Unit
                        }
                    }
                    true
                }
                trace.finish(s.api, if (completed == null) "timeout" else null, manual = true)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e
            } catch (e: Exception) { trace.finish(s.api, e.javaClass.simpleName, manual = true) }
            finally {
                if (_state.value?.trace === trace && kotlinx.coroutines.currentCoroutineContext()[Job]?.isActive == true) {
                    _state.update { it?.copy(ownSearching = false, ownDone = true, pendingHosters = emptyMap()) }
                    if (found == 0) dev.asfakul.yumeiro.ui.components.AppMessages.show(app, tr(R.string.no_sources_found_for_this_episode, "No sources found for this episode"))
                }
            }
        }
    }
    private fun showHosterProgress(data: String, event: LinkEvent.Hoster) {
        _state.update { current ->
            if (current == null || current.data != data) current
            else current.copy(pendingHosters = if (event.pending) current.pendingHosters + (event.index to event.label) else current.pendingHosters - event.index)
        }
    }

    private const val MANUAL_SEARCH_MS = 90_000L

    fun switchSource(context: Context, linkIndex: Int, positionMs: Long) {
        val s = _state.value ?: return
        if (linkIndex !in s.links.indices) return
        // R15: a manual pick wins. A failover that was still waiting for its gap used to fire after
        // the pick and replace it; and the picked link gets a fresh chance (it may have failed before),
        // so when it is dead the normal rotation moves on from it again.
        failoverJob?.cancel(); failoverJob = null
        val picked = s.links[linkIndex].url
        if (picked in s.failed) _state.update { cur -> cur?.copy(failed = cur.failed - picked) }
        playCurrent(context.applicationContext, linkIndex, positionMs)
    }

    /**
     * Device tests only: adds [link] (for example a dead one) to the current episode's sources and
     * returns its index, so a test can pick it by hand through [switchSource].
     */
    /** Device tests only (Group Y): show [s] as the current session without resolving or playing anything. */
    @androidx.annotation.VisibleForTesting
    internal fun setStateForTest(s: State?) { _state.value = s }

    @androidx.annotation.VisibleForTesting
    internal fun addLinkForTest(link: OnlineLink): Int {
        var index = -1
        _state.update { cur -> cur?.let { index = it.links.size; it.copy(links = it.links + link) } }
        return index
    }

    /** R28-26: the current link drew its first frame; its server is remembered as working for this extension. */
    fun firstFrame(context: Context, videoId: String? = _state.value?.videoId) {
        val s = _state.value ?: return
        if (videoId == null || videoId != s.videoId || s.phase != Phase.PLAYING || verifiedId == videoId) return
        val l = s.link ?: return
        verifiedId = videoId
        val key = s.sourceKey
        if (key != null && !s.cached && l.url !in s.failed) {
            val app = context.applicationContext
            scope.launch(EpisodeSources.io) {
                val api = runCatching { ExtensionManager.provider(s.api) }.getOrNull()
                EpisodeSources.put(app, key, l, s.subtitles, OnlineRepository.canRestore(api, l))
            }
        }
        if (l.via == null && s.phase == Phase.PLAYING) runCatching { ServerMemory.played(context.applicationContext, s.api, l) }
    }

    /**
     * r37 item 17: the playing link has no sound (no audio track, or only silence from the start). The next
     * untried link plays from the same spot; the silent one is not tried again for this episode. Unlike
     * [failover] nothing is refreshed or captured: the video itself plays. Returns false when no other link is
     * left (the video keeps playing, with a note).
     */
    fun silentSource(context: Context, positionMs: Long, fromVideoId: String?): Boolean {
        val s = _state.value ?: return false
        if (fromVideoId != null && s.videoId != null && fromVideoId != s.videoId) return false
        if (s.phase != Phase.PLAYING) return false
        val app = context.applicationContext
        val url = s.link?.url ?: return false
        val failed = s.failed + url
        val next = dev.asfakul.yumeiro.player.SilenceWatch.nextLink(s.links, s.linkIndex, failed)
        if (next == null) {
            _state.update { cur -> (cur ?: s).copy(failed = failed) }
            dev.asfakul.yumeiro.ui.components.AppMessages.show(app, tr(R.string.sv_no_sound_last, "This source has no sound, and no other source is left."), dev.asfakul.yumeiro.ui.components.AppMessages.Kind.WARNING)
            return false
        }
        Log.w(TAG, "silent source ${s.link?.name} → ${s.links[next].name}")
        _state.update { cur -> (cur ?: s).copy(failed = failed) }
        dev.asfakul.yumeiro.ui.components.AppMessages.show(app, tr(R.string.sv_no_sound, "No sound from this source. Playing the next one."))
        playCurrent(app, next, positionMs)
        return true
    }


    fun failover(context: Context, positionMs: Long, fromVideoId: String? = null): Boolean {
        val s = _state.value ?: return false
        // Single owner: only the player that is playing the current link may fail it over. A late
        // error from a player that was already replaced (or a second error for the same link while
        // a refresh / page capture runs) must not skip a link or tear the new one down.
        if (fromVideoId != null && s.videoId != null && fromVideoId != s.videoId) return true
        if (s.phase != Phase.PLAYING) return true
        val app = context.applicationContext
        // 22-Dec item 30: Streaming → "Switch to the next source" off: the failed source is marked and the person picks.
        val dead = s.link
        s.sourceKey?.let { key -> scope.launch(EpisodeSources.io) { EpisodeSources.remove(app, key) } }
        if (shouldRefresh(s.cached, s.refreshed, exhausted = false)) {
            refresh(app, s, positionMs, manual = false)
            return true
        }
        if (!s.refreshed && !StreamPrefs.autoSwitch.value && dead != null && s.links.size > 1) {
            dead.takeIf { it.via == null && it.url !in s.failed }?.let { runCatching { ServerMemory.failed(app, s.api, it) } }
            pickResume = positionMs
            _state.update { cur -> (cur ?: s).copy(failed = s.failed + dead.url, picking = true, phase = Phase.RESOLVING,
                message = tr(R.string.r71_source_failed_pick, "This source didn't play. Pick another one.")) }
            return true
        }
        s.link?.takeIf { it.via == null && it.url !in s.failed }?.let { runCatching { ServerMemory.failed(app, s.api, it) } } // R28-26
        val failed = s.failed + (s.link?.url ?: "")
        val next = s.links.indices.firstOrNull { it != s.linkIndex && !s.links[it].audioOnly && s.links[it].url !in failed }
        if (next != null) {
            _state.update { cur -> (cur ?: s).copy(failed = failed) }
            Log.w(TAG, "failover → ${s.links[next].name}")
            // Dead links can fail within milliseconds of each other; tearing players down and up
            // that fast starved the main thread (ANR / force close). Space failovers out.
            val now = System.currentTimeMillis()
            val wait = (lastFailoverAt + FAILOVER_GAP_MS - now).coerceIn(0L, FAILOVER_GAP_MS)
            lastFailoverAt = now + wait
            failoverJob?.cancel()
            val nextUrl = s.links[next].url
            val go = { val cur = _state.value; val i = cur?.links?.indexOfFirst { it.url == nextUrl } ?: -1; if (cur?.data == s.data && i >= 0) playCurrent(app, i, positionMs) }
            if (wait == 0L) go()
            else failoverJob = scope.launch { delay(wait); go() }
            return true
        }
        // r37 item 24: every own source of a focused title failed, other extensions have links: say so and go on.
        if (!s.refreshed && s.held.any { !it.audioOnly }) {
            Log.w(TAG, "failover: own extension exhausted, offering the other extensions' sources")
            fallbackResume = positionMs
            _state.update { cur -> (cur ?: s).copy(failed = failed, fallback = true, phase = Phase.RESOLVING, message = null) }
            return true
        }
        // B17: other extensions are still answering; the next link that arrives plays (see resumeAwaiting).
        if (!s.linksDone) {
            Log.w(TAG, "failover: no link left yet, waiting for the sources still answering")
            _state.update { cur -> (cur ?: s).copy(failed = failed, awaiting = true, awaitPos = positionMs, phase = Phase.RESOLVING, message = tr(R.string.trying_other_sources, "Trying other sources…")) }
            return true
        }
        // Every link refused. Signed links expire / bind to the extraction session, so extract
        // a fresh set once before giving up (CloudStream users do this by hand with "reload").
        if (shouldRefresh(s.cached, s.refreshed, exhausted = true)) {
            refresh(app, s, positionMs, manual = false)
            return true
        }
        if (s.sourceKey != null) {
            _state.value = s.copy(phase = Phase.FAILED, fallback = false, failed = failed, message = unavailable(),
                resumeAt = positionMs.takeIf { it > 0 } ?: s.resumeAt)
            return true
        }
        // Last resort: play what the site's own page plays. First the stream its HTML publishes
        // (NBUG-12: KVS player config, <video>, JSON-LD; one request through the app's DNS), then the
        // page in a headless WebView (cookies, UA and referer of a real browser).
        val page = pageFor(s)
        if (!s.captured && page != null) {
            Log.w(TAG, "fresh links failed too → source page $page")
            _state.value = s.copy(phase = Phase.RESOLVING, message = tr(R.string.opening_the_source_page, "Opening the source page…"), failed = failed, captured = true)
            job?.cancel()
            job = scope.launch {
                val site = runCatching { ExtensionManager.provider(s.api)?.mainUrl }.getOrNull()
                val fromHtml = fromPageHtml(app, page, s.title, site)
                Log.w(TAG, if (fromHtml != null) "source page HTML gave a stream" else "source page HTML gave nothing → headless capture")
                val req = fromHtml ?: HeadlessCapture.capture(app, page, s.title, referer = site)
                val cur = _state.value ?: return@launch
                if (cur.data != s.data) return@launch
                if (req == null) {
                    _state.value = cur.copy(phase = Phase.FAILED, message = tr(R.string.every_source_refused_playback_even_from, "Every source refused playback, even from the site's own page."))
                    dev.asfakul.yumeiro.ui.components.AppMessages.error(app, "Every source refused playback (HTTP 403), even from the site's own page. Try another episode or update the extension.")
                    return@launch
                }
                val id = videoIdFor(cur.api, cur.data ?: "") + ":web"
                _state.value = cur.copy(phase = Phase.PLAYING, videoId = id, message = null)
                IncomingMedia.open(app, req, id = id, positionMs = positionMs, folder = cur.detail.api)
            }
            return true
        }
        _state.value = s.copy(failed = failed)
        return false
    }

    /**
     * NBUG-12: the stream [page]'s HTML publishes for its own player, checked reachable by
     * [dev.asfakul.yumeiro.stream.StreamResolver] (it probes each candidate), or null.
     */
    private suspend fun fromPageHtml(app: Context, page: String, title: String, site: String?): dev.asfakul.yumeiro.stream.StreamRequest? = runCatching {
        val referer = site?.takeIf { it.isNotBlank() }?.let { if (it.endsWith("/")) it else "$it/" }
        val r = dev.asfakul.yumeiro.stream.StreamResolver.resolve(app,
            dev.asfakul.yumeiro.stream.StreamRequest(url = page, title = title, referer = referer, userAgent = com.lagradost.cloudstream3.USER_AGENT))
        (r as? dev.asfakul.yumeiro.stream.Resolution.Playable)?.request?.takeIf { it.url != page }
    }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; Log.w(TAG, "source page HTML", it) }.getOrNull()

    /** The web page that plays this episode (NBUG-12: never a refused stream file), see [CapturePage]. */
    private fun pageFor(s: State): String? =
        CapturePage.pick(s.links.map { it.referer }, s.links.map { it.url }, s.data, s.detail.url)

    /** B20 S6: for clean-up when the player closes ([end] has no context). */
    @Volatile private var appContext: Context? = null

    fun playEpisode(context: Context, index: Int) {
        val s = _state.value ?: return
        if (index !in s.episodes.indices) return
        // B20 S6: another episode starts, so the last one's translation files go (and its translation stops).
        dev.asfakul.yumeiro.subtitles.translate.SubtitleTranslate.cancel()
        dev.asfakul.yumeiro.subtitles.translate.SubtitleTemp.keepOnly(context, dev.asfakul.yumeiro.subtitles.translate.SubtitleTemp.keyFor(s.api, s.detail.url, s.episodes[index].data))
        cancelLookups()
        _state.value = State(s.api, s.detail, s.version, s.episodes, index)
        if (playSaved(context.applicationContext, _state.value ?: return, null)) return
        restoreOrResolve(context.applicationContext, null)
    }

    fun next(context: Context) { _state.value?.let { if (it.hasNext) playEpisode(context, it.index + 1) } }
    fun previous(context: Context) { _state.value?.let { if (it.hasPrevious) playEpisode(context, it.index - 1) } }

    /** Switches Sub ↔ Dub, staying on the same episode number when it exists. */
    /** True when [version] (e.g. "Dub") has the episode that is playing right now. */
    fun hasEpisodeIn(version: String): Boolean {
        val s = _state.value ?: return false
        return EpisodeMatcher.match(s.episode, episodesOf(s.detail, version)) >= 0
    }

    fun switchVersion(context: Context, version: String) {
        val s = _state.value ?: return
        if (version == s.version || version !in s.detail.versions) return
        val eps = episodesOf(s.detail, version)
        val cur = s.episode
        val idx = EpisodeMatcher.match(cur, eps)
        if (idx < 0) {
            // The other version doesn't have this episode: keep playing instead of jumping to a
            // different episode that happens to sit at the same list position.
            val what = cur?.episode?.let { "episode $it" } ?: "this episode"
            dev.asfakul.yumeiro.ui.components.AppMessages.show(context, "${version.ifBlank { "That version" }} isn't available for $what yet. Still playing ${s.version.ifBlank { "the current version" }}.", dev.asfakul.yumeiro.ui.components.AppMessages.Kind.WARNING)
            return
        }
        dev.asfakul.yumeiro.subtitles.translate.SubtitleTranslate.cancel() // B20 S6: other version, other subtitles
        _state.value = State(s.api, s.detail, version, eps, idx)
        dev.asfakul.yumeiro.online.anticipation.Anticipator.cancelWarm(s.api, s.detail.url, version, eps[idx].data)
        restoreOrResolve(context.applicationContext, null)
    }

    private fun unavailable() = tr(R.string.source_unavailable, "Source invalid or unavailable")

    internal fun shouldRefresh(cached: Boolean, refreshed: Boolean, exhausted: Boolean) =
        !refreshed && (cached || exhausted)

    internal fun acceptSource(broken: OnlineLink?, candidate: OnlineLink): Boolean =
        candidate.url.isNotBlank() && (broken == null || candidate.url != broken.url ||
            candidate.headers != broken.headers || candidate.referer != broken.referer)

    private fun refresh(app: Context, s: State, position: Long?, manual: Boolean) {
        val resume = position?.takeIf { it > 0 } ?: s.resumeAt
        _state.value = s.copy(phase = Phase.RESOLVING, links = emptyList(), subtitles = emptyList(),
            linkIndex = 0, linksDone = false, message = tr(R.string.refresh_source_now, "Refreshing source..."),
            failed = emptySet(), visible = PAGE, refreshed = true, cached = false, resumeAt = resume,
            rejected = if (manual) null else s.link, attempt = s.attempt + 1, picking = false,
            held = emptyList(), fallback = false, awaiting = false, captured = false, offer = null)
        resolve(app, resume)
    }

    fun retry(context: Context) {
        val s = _state.value ?: return
        if (s.phase == Phase.RESOLVING && s.refreshed) return
        s.sourceKey?.let { key -> scope.launch(EpisodeSources.io) { EpisodeSources.remove(context.applicationContext, key) } }
        refresh(context.applicationContext, s, s.resumeAt, manual = true)
    }

    /** Progress callback from the player. */
    fun onProgress(context: Context, videoId: String, positionMs: Long, durationMs: Long) {
        // BUG-1 (D4): Close runs end() before the player's last save; that save still belongs here.
        val s = _state.value?.takeIf { it.videoId == videoId } ?: ended?.takeIf { it.videoId == videoId } ?: return
        // r37 item 15: played up to the end credits = watched (the intro and outro are not needed).
        val watchedAt = dev.asfakul.yumeiro.online.anime.AnimeSync.watchedAt(
            dev.asfakul.yumeiro.online.anime.AnimeSync.segmentsFor(s.detail, s.episode, s.index, durationMs), durationMs)
        OnlineHistory.record(context.applicationContext, s.detail, s.version, s.episode, positionMs, durationMs, watchedAt)
        // B20 S6: an episode watched to the end loses its translation files when the player closes.
        if (durationMs > 0 && positionMs >= durationMs * 0.92) dev.asfakul.yumeiro.subtitles.translate.SubtitleTranslate.keyOf(s)?.let { dev.asfakul.yumeiro.subtitles.translate.SubtitleTemp.markFinished(it) }
        // B20: the same progress feeds this profile's taste (start / substantial / complete / rewatch marks).
        dev.asfakul.yumeiro.intel.TasteRefs.online(s.detail)?.let { ref ->
            runCatching { dev.asfakul.yumeiro.intel.TasteSignals.played(context.applicationContext, ref, s.episode?.data, positionMs, durationMs, s.index, s.episodes.size) }
        }
        dev.asfakul.yumeiro.online.anime.AnimeSync.onProgress(context, s.detail, s.episode, s.index, positionMs, durationMs)
        dev.asfakul.yumeiro.online.anticipation.Anticipator.onProgress(videoId, positionMs, durationMs) // B23
    }

    /** Placeholder for the player's "Up next" card. */
    fun nextItem(): VideoItem? {
        val s = _state.value ?: return null
        if (!s.hasNext) return null
        val e = s.episodes[s.index + 1]
        return VideoItem(id = "online-next:" + e.data.hashCode(), title = titleFor(s.detail, e), durationMs = 0L, uri = "", thumbnailUri = upNextArt(e.posterUrl, s.detail.backgroundUrl, s.detail.posterUrl), resolution = "", folderName = s.detail.api)
    }

    /**
     * r50 item 9 (owner: "the next episode shows only its title, no banner"): the episode's still, else the show's wide
     * banner, else its poster; blank links count as none. Pure, unit-tested.
     */
    fun upNextArt(episodeStill: String?, banner: String?, poster: String?): String? =
        listOf(episodeStill, banner, poster).firstOrNull { !it.isNullOrBlank() && (it.startsWith("http") || it.startsWith("content:") || it.startsWith("file:")) }

    /** r50 item 9: the headers the source's images need (Referer, cookies), for the up-next artwork. */
    fun upNextHeaders(): Map<String, String> = _state.value?.detail?.posterHeaders.orEmpty()

    /** The player closed, or the user cancelled resolving. */
    fun end() {
        cancelLookups()
        job = null
        failoverJob = null
        searchJob = null
        ownRestart = null
        ended = _state.value?.takeIf { it.videoId != null }
        ended?.let { e -> dev.asfakul.yumeiro.subtitles.translate.SubtitleTranslate.keyOf(e)?.let { k -> appContext?.let { dev.asfakul.yumeiro.subtitles.translate.SubtitleTemp.onPlayerClosed(it, k) } } }
        dev.asfakul.yumeiro.subtitles.translate.SubtitleTranslate.cancel()
        _state.value = null
        ExtensionManager.releaseProbes()
    }

    /** Cancels resolving but keeps the session if something is already playing. */
    fun cancelResolving() {
        val s = _state.value ?: return
        if (s.phase != Phase.PLAYING) end()
    }
}

/** Round 2 (heat): when collecting more backup links stops being worth it. */
internal object GatherCap {
    /** Subtitles often arrive late, so without any we keep listening for [SUB_WAIT_MS]. */
    const val SUB_WAIT_MS = 20_000L
    fun enough(started: Boolean, playable: Int, subtitles: Int, sinceFirstMs: Long, cap: Int = dev.asfakul.yumeiro.player.HeatGuard.linkCap()): Boolean =
        started && playable >= cap && (subtitles > 0 || sinceFirstMs >= SUB_WAIT_MS)
}

/** NBUG-5: trailing "(Spanish)"-style language marker; top level so RegexWarmup can load it off main (OnlineSessionKt). */
private val EPISODE_LANGUAGE_TAG = Regex("""\((\p{L}[\p{L} .\-]{1,23})\)\s*$""")
