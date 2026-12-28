/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.wwe

import android.content.Context
import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageData
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.SearchResponseList
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.newEpisode
import com.lagradost.cloudstream3.newHomePageResponse
import com.lagradost.cloudstream3.newSearchResponseList
import com.lagradost.cloudstream3.newTvSeriesLoadResponse
import com.lagradost.cloudstream3.newTvSeriesSearchResponse
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.newExtractorLink
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.youtube.YouTube
import dev.asfakul.yumeiro.youtube.YtItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

/**
 * 22-Dec item 39 (owner: "a dedicated WWE section inside Yumix: historical matches, weekly shows (Raw, SmackDown,
 * NXT), PPVs / Premium Live Events, documentaries … integrated into Yumeiro's own default extension ecosystem").
 *
 * "Yumeiro WWE": what WWE itself publishes free on its official YouTube channels (WWE, WWE Vault, WCW, WWE NXT;
 * ids checked against youtube.com's own channel feeds on 24 Dec 2026). A title is one of the channels' playlists
 * (a full-match collection, a Raw or SmackDown run, a Premium Live Event, a documentary series); its episodes are the
 * playlist's videos. Playback is YouTube's own stream through the app's login-free YouTube player, so YouTube's region
 * rules apply as they are. Whole weekly episodes and whole events are on WWE's paid partners (Netflix, Peacock), not on
 * these channels; nothing is bypassed and no re-upload or piracy site is used.
 *
 * Built in (no install), its own entry in "Show videos from" so it is a whole WWE page of its own, and it follows the
 * Yumeiro extension's one switch ([dev.asfakul.yumeiro.sources.hub.YumeiroHub.setEnabled]).
 */
object YumeiroWwe {
    val NAME: String get() = tr(R.string.r72_yumeiro_wwe, "Yumeiro WWE")
    const val PLUGIN = "yumeiro-builtin:wwe"
    private const val BRIDGE = "wwe"
    internal const val PREFS = "yumeiro_wwe"

    @Volatile internal var app: Context? = null

    fun start(context: Context) {
        app = context.applicationContext
        val on = dev.asfakul.yumeiro.FeatureFlags.on(context, dev.asfakul.yumeiro.FeatureFlags.Flag.OFFICIAL_WWE) &&
            dev.asfakul.yumeiro.sources.hub.YumeiroHub.switchedOn(context) &&
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("enabled", true)
        if (on) SourceHub.publishVideo(BRIDGE, SourceHub.Ecosystem.YUMEIRO, listOf(YumeiroWweProvider())) else SourceHub.remove(BRIDGE)
    }

    fun setEnabled(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("enabled", on).apply()
        start(context)
    }
}

/** One official WWE channel. */
internal data class WweChannel(val id: String, val label: String) {
    val url get() = "https://www.youtube.com/channel/$id"
}

/** The WWE page's shelves; a playlist goes on the first that fits it. */
enum class WweShelf(val title: String) {
    FULL("Full matches"), PLE("Premium Live Events & PPVs"), RAW("Raw"), SMACKDOWN("SmackDown"), NXT("NXT"),
    DOCS("Documentaries & stories"), WCW("WCW archive"), VAULT("From the WWE Vault"),
}

class YumeiroWweProvider(
    private val playlists: suspend (String) -> List<YouTube.YtPlaylistCard> = { url -> YouTube.channelPlaylists(ctx(), url, PAGES) },
    private val episodes: suspend (String) -> Pair<String, List<YtItem>> = { url -> YouTube.playlist(ctx(), url) },
) : MainAPI() {
    override var name = YumeiroWwe.NAME
    override var mainUrl = "https://www.youtube.com"
    override var lang = "en"
    override val hasMainPage = true
    override val supportedTypes = setOf(TvType.Others, TvType.Documentary, TvType.Live)

    init { sourcePlugin = YumeiroWwe.PLUGIN }

    /** First a mix of every shelf (what the "All" feed takes from a source), then one shelf per kind. */
    override val mainPage: List<MainPageData> = listOf(MainPageData(ALL_SHELF, ALL)) + WweShelf.entries.map { MainPageData("WWE · ${it.title}", it.name) }

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        if (page > 1) return newHomePageResponse(request.name, emptyList(), false)
        val all = everything(HOME_MS)
        val shown = if (request.data == ALL) WweRules.mix(all) else all.filter { it.shelf.name == request.data }
        return newHomePageResponse(request.name, shown.map { it.toResult() }, false)
    }

    override suspend fun search(query: String, page: Int): SearchResponseList {
        val words = WweRules.words(query)
        if (words.isEmpty() || page > 1) return newSearchResponseList(emptyList(), false)
        val hits = everything(SEARCH_MS).filter { WweRules.matches(it.title, words) }
        return newSearchResponseList(hits.map { it.toResult() }, false)
    }

    override suspend fun search(query: String): List<SearchResponse> = search(query, 1).items

    override suspend fun load(url: String): LoadResponse {
        val list = WweRules.playlistOf(url) ?: error("Not a Yumeiro WWE title")
        val card = known[list]
        val (rawTitle, videos) = episodes("https://www.youtube.com/playlist?list=$list")
        val full = WweRules.playable(videos)
        if (full.isEmpty()) error("This WWE playlist has nothing to play")
        val title = WweRules.cleanTitle(card?.title ?: rawTitle).ifBlank { rawTitle }
        val eps = full.mapIndexed { i, v ->
            // fix = false: the id is ours, not a page path.
            newEpisode("wwe:v:${v.id}", {
                name = v.title
                episode = i + 1
                posterUrl = v.thumbnail
                runTime = (v.durationSec / 60).toInt().takeIf { it > 0 }
            }, false)
        }
        return newTvSeriesLoadResponse(title, url, TvType.Others, eps) {
            posterUrl = card?.thumbnail ?: full.first().thumbnail
            backgroundPosterUrl = full.first().thumbnail
            plot = tr(R.string.r72_wwe_plot, "Published free by %1\$s on its official YouTube channel.", card?.channel ?: full.first().channel)
            tags = listOf("WWE", "Official", "Free")
        }
    }

    override suspend fun loadLinks(data: String, isCasting: Boolean, subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit): Boolean {
        val id = WweRules.videoOf(data) ?: return false
        // As Yumeiro Anime: the player resolves a YouTube watch link through the app's YouTube extractor.
        callback(newExtractorLink(name, "$name · YouTube", YouTube.watchUrl(id), ExtractorLinkType.VIDEO))
        return true
    }

    private fun WweRules.Title.toResult(): SearchResponse = newTvSeriesSearchResponse(title, "wwe:pl:$list", TvType.Others, fix = false) {
        posterUrl = poster
    }

    /** Every channel's titles; a slow channel keeps loading in the background and the rest are shown. */
    private suspend fun everything(limitMs: Long): List<WweRules.Title> =
        coroutineScope { CHANNELS.map { ch -> async { withTimeoutOrNull(limitMs) { warm(ch).await() }.orEmpty() } }.awaitAll() }.flatten()

    private fun warm(ch: WweChannel): Deferred<List<WweRules.Title>> {
        loading[ch.id]?.takeIf { it.isActive }?.let { return it }
        val d = background.async { titles(ch) }
        loading[ch.id] = d
        return d
    }

    @Suppress("ReturnCount") // Cached, failed (keeps the last good answer) or fresh.
    private suspend fun titles(ch: WweChannel): List<WweRules.Title> {
        cache[ch.id]?.takeIf { System.currentTimeMillis() - it.first < TTL_MS }?.let { return it.second }
        val cards = runCatching { playlists(ch.url) }
            .onFailure { runCatching { android.util.Log.w("YuWwe", "channel ${ch.label}: ${it.javaClass.simpleName}: ${it.message?.take(160)}") } }
            .getOrNull() ?: return cache[ch.id]?.second.orEmpty()
        val out = WweRules.titles(ch.id, cards).onEach { t -> cards.firstOrNull { WweRules.listId(it.url) == t.list }?.let { known[t.list] = it } }
        runCatching { android.util.Log.i("YuWwe", "channel ${ch.label}: ${cards.size} playlists, ${out.size} titles") }
        if (out.isNotEmpty()) cache[ch.id] = System.currentTimeMillis() to out
        return out
    }

    companion object {
        private const val TTL_MS = 6 * 60 * 60 * 1000L
        private const val SEARCH_MS = 6_000L
        private const val HOME_MS = 20_000L
        /** Playlist pages per channel (about 30 playlists each). */
        const val PAGES = 4
        const val ALL = "all"
        val ALL_SHELF: String get() = tr(R.string.r72_wwe_mega_archive, "WWE Mega Archive")
        private val background = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val loading = ConcurrentHashMap<String, Deferred<List<WweRules.Title>>>()
        private val cache = ConcurrentHashMap<String, Pair<Long, List<WweRules.Title>>>()
        private val known = ConcurrentHashMap<String, YouTube.YtPlaylistCard>()

        /** WWE's official channels (checked on youtube.com 2026-12-24). */
        internal val CHANNELS = listOf(
            WweChannel(WweRules.VAULT_ID, "WWE Vault"),
            WweChannel(WweRules.WWE_ID, "WWE"),
            WweChannel(WweRules.WCW_ID, "WCW"),
            WweChannel(WweRules.NXT_ID, "WWE NXT"),
        )

        internal fun resetForTests() { cache.clear(); known.clear(); loading.clear() }

        private fun ctx(): Context = YumeiroWwe.app ?: error("Yumeiro WWE isn't started")
    }
}

/** Item 39: the pure rules (which shelf a playlist is on, what plays, ids), in their own holder for tests and RegexWarmup. */
object WweRules {
    const val WWE_ID = "UCJ5v_MCY6GNUBTO8-D3XoAg"
    const val VAULT_ID = "UCNSnSemXKDc9UEZ7m31wY9Q"
    const val WCW_ID = "UCbGG2hv4cWmIrBAIhGiCdSg"
    const val NXT_ID = "UC9YHZGzVhgZJRhqYOoBQ_zA"
    /** Shorter than this is a clip or a Short, not a match or a segment. */
    const val MIN_VIDEO_SEC = 90L

    data class Title(val list: String, val title: String, val poster: String?, val count: Long, val shelf: WweShelf)

    private val RX_LIST = Regex("[A-Za-z0-9_-]{10,64}")
    private val RX_VIDEO = Regex("[A-Za-z0-9_-]{11}")
    private val RX_FULL = Regex("""\bfull[ -]?(length )?match(es)?\b|\bmatches\b|\bclassic matches\b""", RegexOption.IGNORE_CASE)
    private val RX_PLE = Regex(
        """wrestlemania|summerslam|royal rumble|survivor series|premium live|pay[- ]?per[- ]?view|\bppvs?\b|money in the bank|elimination chamber|""" +
            """backlash|crown jewel|hell in a cell|night of champions|extreme rules|starrcade|halloween havoc|great american bash|takeover|""" +
            """king of the ring|saturday night'?s main event|bad blood|clash at|no mercy|judgment day|unforgiven|armageddon|in your house""",
        RegexOption.IGNORE_CASE,
    )
    private val RX_RAW = Regex("""\b(monday night )?raw\b""", RegexOption.IGNORE_CASE)
    private val RX_SMACKDOWN = Regex("""smack ?down|friday night""", RegexOption.IGNORE_CASE)
    private val RX_NXT = Regex("""\bnxt\b""", RegexOption.IGNORE_CASE)
    private val RX_DOCS = Regex(
        """documentar|untold|biograph|\bstor(y|ies)\b|chronicle|\bwwe 24\b|\bwwe 365\b|history|legends?|hall of fame|rivalr|ruthless aggression|""" +
            """attitude era|evolution""",
        RegexOption.IGNORE_CASE,
    )
    private val RX_SKIP = Regex(
        """#?shorts?\b|podcast|asmr|gaming|\b2k\d*\b|upupdowndown|workout|music|theme songs?|trailers?|promos?\b|press conference|reaction|vlog|kids""",
        RegexOption.IGNORE_CASE,
    )
    private val RX_TAIL = Regex("""\s*[|｜:\-–]\s*(WWE|WCW|WWE NXT|WWE Vault)\s*$""", RegexOption.IGNORE_CASE)
    private val RX_WORD = Regex("""[^\p{L}\p{N}]+""")
    private val RX_SPACE = Regex("""\s+""")

    /** The shelf of a playlist [title] on channel [channel]; null = not a WWE title worth a shelf (Shorts, podcasts, games). */
    @Suppress("ReturnCount") // One early answer per rule, in the shelf order.
    fun shelfOf(title: String, channel: String): WweShelf? {
        if (title.isBlank() || RX_SKIP.containsMatchIn(title)) return null
        val byWords = listOf(
            WweShelf.FULL to RX_FULL, WweShelf.PLE to RX_PLE, WweShelf.RAW to RX_RAW, WweShelf.SMACKDOWN to RX_SMACKDOWN,
            WweShelf.NXT to RX_NXT, WweShelf.DOCS to RX_DOCS,
        ).firstOrNull { it.second.containsMatchIn(title) }?.first
        if (byWords != null) return byWords
        return when (channel) {
            WCW_ID -> WweShelf.WCW
            VAULT_ID -> WweShelf.VAULT
            NXT_ID -> WweShelf.NXT
            else -> null
        }
    }

    /** A channel's playlists as titles (2+ videos, on a shelf), each list once. */
    fun titles(channel: String, cards: List<YouTube.YtPlaylistCard>): List<Title> = cards.mapNotNull { c ->
        val list = listId(c.url) ?: return@mapNotNull null
        if (c.count in 0..1) return@mapNotNull null
        val shelf = shelfOf(c.title, channel) ?: return@mapNotNull null
        Title(list, cleanTitle(c.title).ifBlank { c.title }, c.thumbnail, c.count, shelf)
    }.distinctBy { it.list }

    /** The "WWE Mega Archive" row: one title from each shelf in turn, so no single kind fills it. */
    fun mix(all: List<Title>, max: Int = 40): List<Title> {
        val byShelf = WweShelf.entries.map { s -> all.filter { it.shelf == s } }
        return dev.asfakul.yumeiro.sources.hub.YumeiroHubProvider.interleave(byShelf).distinctBy { it.list }.take(max)
    }

    /** What plays: no Shorts, no live waiting rooms, nothing under [MIN_VIDEO_SEC]; each video once, order kept. */
    fun playable(videos: List<YtItem>): List<YtItem> =
        videos.filter { !it.live && !it.vertical && it.durationSec >= MIN_VIDEO_SEC }.distinctBy { it.id }

    fun listId(url: String): String? = url.substringAfter("list=", "").substringBefore('&').takeIf { RX_LIST.matches(it) }

    /** "wwe:pl:<id>" (anywhere, since fixUrl may put a host in front) → playlist id. */
    fun playlistOf(s: String): String? = s.substringAfter("wwe:pl:", "").substringBefore('/').substringBefore('?').takeIf { RX_LIST.matches(it) }

    /** "wwe:v:<id>" → YouTube video id. */
    fun videoOf(s: String): String? = s.substringAfter("wwe:v:", "").take(11).takeIf { RX_VIDEO.matches(it) }

    /** "WrestleMania 40 full matches | WWE" → "WrestleMania 40 full matches". */
    fun cleanTitle(t: String): String = t.replace(RX_TAIL, "").replace(RX_SPACE, " ").trim()

    fun words(q: String): List<String> = q.lowercase().split(RX_WORD).filter { it.length >= 2 }.take(8)

    fun matches(title: String, words: List<String>): Boolean = title.lowercase().let { t -> words.all { it in t } }
}
