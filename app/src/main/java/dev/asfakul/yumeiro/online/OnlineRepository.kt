/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online

import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.R
import android.util.Log
import com.lagradost.cloudstream3.AnimeLoadResponse
import com.lagradost.cloudstream3.DubStatus
import com.lagradost.cloudstream3.EpisodeResponse
import com.lagradost.cloudstream3.LiveStreamLoadResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.MovieLoadResponse
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.TorrentLoadResponse
import com.lagradost.cloudstream3.TvSeriesLoadResponse
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.utils.DrmExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.supervisorScope
import java.util.concurrent.ConcurrentHashMap

// Precompiled once (R15 audit): these ran a regex compile on every call.
private val RX_ONLINEREPOSITORY_HOT_1 = Regex("<br\\s*/?>", RegexOption.IGNORE_CASE)
private val RX_ONLINEREPOSITORY_HOT_2 = Regex("<[^>]+>")

// region UI models (app-owned; screens never touch extension objects directly)

enum class OnlineKind { MOVIE, SERIES, ANIME, LIVE, OTHER }

data class OnlineItem(
    val name: String,
    val url: String,
    val api: String,
    val posterUrl: String?,
    val posterHeaders: Map<String, String> = emptyMap(),
    val type: String? = null,
    val quality: String? = null,
    val score: Double? = null,
    /** Anime dub / sub status names from the extension ("Dubbed", "Subbed"). */
    val dub: Set<String> = emptySet(),
    /** R28 item 42: release year and episode count when the extension gives them with the result (search filters). */
    val year: Int? = null,
    val episodes: Int? = null,
) {
    val key: String get() = "$api|$url"
    /** Poster tags (language, release source, resolution, kind) — see [ReleaseTags]. */
    val tags: List<ReleaseTags.Tag> by lazy(LazyThreadSafetyMode.PUBLICATION) { ReleaseTags.parse(name, quality, type, dub) }
    /** DEDUP-1: the title's identity across extensions, worked out once per card (the feed re-checks on each update). */
    internal val titleKey: TitleDedupe.Key by lazy(LazyThreadSafetyMode.PUBLICATION) { TitleDedupe.compute(name, type) }
}

data class OnlineRow(
    val api: String,
    val title: String,
    val items: List<OnlineItem>,
    val horizontal: Boolean = false,
    /** The provider's main-page request this row came from, for "See all" paging. */
    val pageName: String? = null,
    val pageData: String? = null,
    val hasNext: Boolean = false,
)

data class OnlinePage(val items: List<OnlineItem>, val hasNext: Boolean)

data class OnlineEpisode(
    val data: String,
    val name: String?,
    val season: Int?,
    val episode: Int?,
    val posterUrl: String?,
    val description: String?,
    val runtimeMin: Int?,
    /** R28-47: air date (epoch ms) and the episode's own score out of 10, when the extension sends them. */
    val date: Long? = null,
    val score: Double? = null,
) {
    val label: String get() = buildString {
        if (episode != null) append("E").append(episode)
        val n = name?.takeIf { it.isNotBlank() }
        if (n != null) { if (isNotEmpty()) append(" · "); append(n) }
        if (isEmpty()) append("Episode")
    }
}

data class OnlineSeason(val number: Int?, val title: String)

data class OnlineDetail(
    val api: String,
    val url: String,
    val name: String,
    val kind: OnlineKind,
    val type: String,
    val posterUrl: String?,
    val backgroundUrl: String?,
    val posterHeaders: Map<String, String>,
    val plot: String?,
    val year: Int?,
    val tags: List<String>,
    val durationMin: Int?,
    val score: Double?,
    val contentRating: String?,
    /** Movie / live stream data for loadLinks. */
    val playData: String?,
    /** Episodes per audio version ("Sub", "Dub", "" when the source has no versions). */
    val episodes: Map<String, List<OnlineEpisode>>,
    val seasonNames: Map<Int, String>,
    val recommendations: List<OnlineItem>,
    /** Ids on tracking/metadata sites (when the extension provides them). */
    val malId: Int? = null,
    val aniListId: Int? = null,
    val imdbId: String? = null,
    val tmdbId: Int? = null,
    val unsupportedReason: String? = null,
    /** META-1: cast and trailer addresses the extension gave (CloudStream `actors` / `trailers`). */
    val cast: List<OnlineCast> = emptyList(),
    val trailers: List<String> = emptyList(),
    /** R28-47: everything else a CloudStream answer carries, so the page can show all of it. */
    val status: String? = null,
    val nextAiring: OnlineNextAiring? = null,
    val comingSoon: Boolean = false,
    val altTitles: List<String> = emptyList(),
    val logoUrl: String? = null,
    val syncIds: Map<String, String> = emptyMap(),
    val playbackDescriptors: List<String> = emptyList(),
) {
    val versions: List<String> get() = episodes.keys.toList()
    fun seasons(version: String): List<OnlineSeason> =
        episodes[version].orEmpty().map { it.season }.distinct().sortedBy { it ?: Int.MAX_VALUE }.map { s ->
            OnlineSeason(s, s?.let { seasonNames[it] ?: "Season $it" } ?: "Episodes")
        }
}

/** META-1: one cast member: name, character (or role) and photo when the extension has them. */
data class OnlineCast(val name: String, val role: String? = null, val image: String? = null, val voiceActor: String? = null, val voiceImage: String? = null)

/** R28-47: the next episode the source knows of (CloudStream `nextAiring`). [unixTime] is in seconds. */
data class OnlineNextAiring(val episode: Int, val season: Int?, val unixTime: Long)

data class OnlineLink(
    val name: String,
    val source: String,
    val url: String,
    val referer: String?,
    val quality: Int,
    val isHls: Boolean,
    val isDash: Boolean,
    val headers: Map<String, String>,
    /** The extension's own link object (needed for its video interceptor). Not compared. */
    val raw: ExtractorLink? = null,
    /** Separate audio files that play together with this video (url → headers). */
    val audioTracks: List<Pair<String, Map<String, String>>> = emptyList(),
    /** B17: the other extension this link came from (null = the title's own extension). */
    val via: String? = null,
    /**
     * r50 item 11 (owner: "in source, sub and dub show the same source"): true when the link's audio is not tied to
     * the Sub / Dub version that is playing (stream add-ons, another extension's title with one unnamed version).
     * The provider's own version and explicit audio tags can still identify it.
     */
    val audioUnknown: Boolean = false,
    /**
     * Q1 (r52): a DRM link the player can open with standard Media3 DRM, as CloudStream does: Widevine through the
     * link's own license server, or ClearKey with the key the source itself supplies. Null = a clear stream. Not compared.
     */
    val drm: OnlineDrm? = null,
    /** Version selected on the other provider, independent of the playing title's version. */
    val providerVersion: String? = null,
) {
    // Keep signed URLs out of the classifier cache. Only use explicit path tags as a last resort.
    private val pathAudio = if (audioUnknown || providerVersion.isNullOrBlank()) {
        val path = url.substringBefore('?').substringBefore('#').substringAfter("://").substringAfter('/', "")
        audioTag.find(path)?.groupValues?.get(1)
    } else null

    fun audioVersion(version: String): String {
        val selected = providerVersion ?: if (audioUnknown) "" else version
        return selected.ifBlank { pathAudio.orEmpty() }
    }

    private companion object {
        val audioTag = Regex("""(?i)(?:^|[/_.-])(latino|latam|castellano|es[-_](?:419|mx|es)|vose|sub(?:titulado|esp)?)(?=$|[/_.-])""")
    }

    /** What the link says about itself (name + source), the text its audio is read from. */
    val audioText: String get() = "$name $source"
    override fun equals(other: Any?): Boolean = other is OnlineLink && other.url == url && other.name == name && other.source == source &&
        other.referer == referer && other.quality == quality && other.isHls == isHls && other.isDash == isDash && other.headers == headers &&
        other.via == via && other.audioUnknown == audioUnknown && other.providerVersion == providerVersion
    override fun hashCode(): Int = listOf(name, source, url, referer, quality, isHls, isDash, headers, via, audioUnknown, providerVersion).hashCode()
    val qualityLabel: String get() = when (quality) {
        0 -> "Auto"; 400, -1 -> ""; 2160 -> "4K"; in 1..4320 -> "${quality}p"; else -> ""
    }
    val formatLabel: String get() = when { isHls -> "HLS"; isDash -> "DASH"; audioOnly -> "Audio only"; else -> container?.uppercase() ?: "Direct" }
    /** File extension of the link's path, lowercase ("mp4", "mp3", "m3u8"…). */
    val container: String? get() = url.substringBefore('?').substringBefore('#').substringAfterLast('/').substringAfterLast('.', "").lowercase().takeIf { it.length in 2..5 }
    /** Plain audio files (no picture). Never preferred over a video. */
    val audioOnly: Boolean get() = !isHls && !isDash && (container in AUDIO_EXT || AUDIO_NAME_RX.containsMatchIn(name))
    /** Comparable quality: "unknown" ranks like a typical 720p source. */
    internal val rank: Int get() = when { quality in 1..4320 && quality != 400 -> quality; else -> 720 }
}

// R15: was compiled on every `audioOnly` read (sorting, filters and list items called it per link).
private val AUDIO_NAME_RX = Regex("""\((mp3|m4a|aac|flac|ogg|opus|wav|vbr mp3)\)""", RegexOption.IGNORE_CASE)
private val AUDIO_EXT = setOf("mp3", "m4a", "aac", "flac", "oga", "opus", "wav", "wma", "ogg")

data class OnlineSubtitle(
    val language: String, val url: String, val headers: Map<String, String>,
    /** B20 S6: made by Yumeiro (a translation); turned on when added and never offered as "more from the source". */
    val auto: Boolean = false,
)

/**
 * Q1 (r52): why a source was not offered. The player used to call every one of these "protected"; most are not.
 * [DRM] is only a DRM scheme Android can't open here (PlayReady, or Widevine / ClearKey without a license server or key).
 */
enum class SkipKind { DRM, TORRENT, UNSUPPORTED, FAILED, TIMEOUT }

/** Q1 (r52): standard DRM data from a CloudStream DrmExtractorLink. [clearKeys] are "kid:key" hex pairs. */
data class OnlineDrm(
    val scheme: dev.asfakul.yumeiro.stream.DrmScheme,
    val licenseUrl: String? = null,
    val clearKeys: String? = null,
    val keyRequestParameters: Map<String, String> = emptyMap(),
)

/** Events while resolving links for one title / episode. */
sealed interface LinkEvent {
    data class Link(val link: OnlineLink) : LinkEvent
    data class Subtitle(val subtitle: OnlineSubtitle) : LinkEvent
    /** [url]: set for torrents, which the player skips but a forced download can fetch through TorrServer. */
    data class Skipped(val reason: String, val url: String? = null, val kind: SkipKind = SkipKind.FAILED) : LinkEvent
    data class Hoster(val index: Int, val label: String, val pending: Boolean) : LinkEvent
    data class Done(val ok: Boolean, val error: String? = null) : LinkEvent
}

// endregion

/**
 * Calls into extension providers with timeouts, error isolation and caching, and maps their
 * results to the app's models. One slow or broken provider never blocks the others.
 */
object OnlineRepository {
    /** A provider interceptor is executable state, not a serializable request header. */
    internal fun canRestore(api: MainAPI?, link: OnlineLink): Boolean {
        val raw = link.raw ?: return true
        return api != null && runCatching { api.getVideoInterceptor(raw) == null }.getOrDefault(false)
    }

    internal suspend fun renew(api: MainAPI, data: String, old: OnlineLink): Pair<OnlineLink, List<OnlineSubtitle>>? {
        val candidates = mutableListOf<OnlineLink>()
        val subtitles = mutableListOf<OnlineSubtitle>()
        links(api, data, reportHosters = true).collect { event ->
            when (event) {
                is LinkEvent.Link -> event.link.takeIf {
                    !it.audioOnly && it.name == old.name && it.source == old.source &&
                        it.quality == old.quality && it.url.isNotBlank()
                }?.let { candidates.add(it) }
                is LinkEvent.Subtitle -> subtitles.add(event.subtitle)
                else -> Unit
            }
        }
        val fresh = candidates.firstOrNull { it.url != old.url || it.headers != old.headers }
            ?: candidates.firstOrNull() ?: return null
        return fresh to subtitles
    }

    private const val TAG = "Online"
    private const val HOME_TIMEOUT_MS = 25_000L
    /** One home row call's limit; also the budget for asking more batches (FE-2b). Changed only by tests. */
    @androidx.annotation.VisibleForTesting @Volatile internal var homeTimeoutMs = HOME_TIMEOUT_MS
    /**
     * r61 (owner message 15, PixarM "The server took too long to answer"): one home row's own limit, CloudStream's
     * APIRepository rule: the extension's `getMainPageTimeoutMs` within 5 s..8 min, else 2 min. CNC Verse Mobile's
     * PixarM answers its home in ~45 s (CI 50432799956); 25 s gave up on it. Rows still land one by one ([homeBatch]),
     * and [homeTimeoutMs] still bounds asking further batches (FE-2b), so a dead site does not get three slow rounds.
     */
    internal const val HOME_ROW_TIMEOUT = 120_000L
    /** r61: CloudStream's search default (`searchTimeoutMs`, else 2 min); fast measured sites still get less (FE-S4). */
    private const val SEARCH_TIMEOUT = 120_000L
    internal fun homeRowLimit(api: MainAPI): Long =
        if (homeTimeoutMs != HOME_TIMEOUT_MS) homeTimeoutMs else budgetMs(runCatching { api.getMainPageTimeoutMs }.getOrNull(), HOME_ROW_TIMEOUT)
    private fun searchLimit(api: MainAPI): Long = budgetMs(runCatching { api.searchTimeoutMs }.getOrNull(), SEARCH_TIMEOUT)
    /** R35b item 7: a title page's default budget when the extension declares none (CloudStream's own default). */
    internal const val LOAD_TIMEOUT = 120_000L
    /**
     * R35 item 7: slow extractor chains (cinefreak's: a play ticket, then the file host) need longer than 75 s; Hikari
     * gives CloudStream extensions their full 2 min, like the CloudStream app. Links found earlier still stream in at once.
     */
    internal const val LINKS_TIMEOUT = 120_000L

    /**
     * R35b item 7 (pure): the time an extension call gets. A CloudStream extension may declare its own budget
     * (`loadTimeoutMs`, `loadLinksTimeoutMs`); slow chains such as cinefreak's do. It is honoured within 5 s..8 min,
     * as CloudStream and Hikari do; with none declared the call gets [fallback].
     */
    internal fun budgetMs(declared: Long?, fallback: Long): Long = declared?.coerceIn(5_000L, 480_000L) ?: fallback
    private const val CACHE_MS = 15 * 60 * 1000L
    /** Same query, same Hue: reuse results for a while (typing back and forth, retries). */
    private const val SEARCH_CACHE_MS = 10 * 60 * 1000L
    /** Searches saved on the phone stay fresh for at most an hour (new uploads show up). */
    private const val SEARCH_DISK_MS = 60 * 60 * 1000L
    /** Rows requested per provider for the home page. */
    private const val ROWS_PER_PROVIDER = 4
    /** At most this many batches of [ROWS_PER_PROVIDER] pages while earlier ones came back empty. */
    private const val MAX_PAGE_BATCHES = 3

    /** Round 2: extension calls at once follow the phone's heat (6 cool, 4 warm, 2 hot). */
    private object parallel { suspend fun <T> withPermit(block: suspend () -> T): T = dev.asfakul.yumeiro.player.HeatGuard.limited(block = block) }
    private const val MAX_ROW_ITEMS = 40
    private const val MAX_ROWS_PER_PROVIDER = 12
    private data class Timed<T>(val at: Long, val value: T)
    private val homeCache = ConcurrentHashMap<String, Timed<List<OnlineRow>>>()
    private val detailCache = ConcurrentHashMap<String, Timed<OnlineDetail>>()
    /** Search results the user tapped, so details can show a title + poster instantly. */
    val previews = ConcurrentHashMap<String, OnlineItem>()
    var globalOpenInfo: ((OnlineItem) -> Unit)? = null

    /** B9: searches kept for a quick reopen (memory and the phone's copies) go with the search history. */
    fun clearSearchCache(immediate: Boolean = false) {
        searchCache.clear()
        searchPageCache.clear()
        searchFails.clear()
        runCatching {
            dev.asfakul.yumeiro.cache.DataCache.dropNamespace("search", immediate)
            dev.asfakul.yumeiro.cache.DataCache.dropNamespace("search-page", immediate)
        }
    }

    /** Forgets loaded pages (memory and the copy saved on the phone): settings or extensions changed. */
    fun clearCaches() {
        synchronized(playable) { playable.clear() }
        homeCache.clear(); detailCache.clear(); searchCache.clear(); searchPageCache.clear()
        runCatching { dev.asfakul.yumeiro.cache.DataCache.invalidateAll() }
    }

    /**
     * SPD-2 (ADR-038): an extension was installed or updated in the background. Before, this used [clearCaches],
     * which deleted every saved page on the phone, so the next Yumix / Home visit asked every extension again
     * (slow feed after almost every launch). Now only the memory copies go; saved pages stay and are shown at
     * once, then refreshed in the background (stale-while-revalidate) because they predate the change.
     */
    internal fun clearTitleMemory() {
        synchronized(playable) { playable.clear() }
        homeCache.clear()
        detailCache.clear()
    }

    fun refreshAfterExtensionChange() {
        staleBefore = System.currentTimeMillis()
        homeCache.clear(); detailCache.clear(); searchCache.clear(); searchPageCache.clear()
    }
    @Volatile private var staleBefore = 0L

    /** Items a home row already showed (for an instant "See all"). */
    fun cachedRow(api: String, pageData: String): List<OnlineItem>? =
        homeCache[api]?.value?.filter { it.pageData == pageData }?.flatMap { it.items }?.distinctBy { it.url }?.takeIf { it.isNotEmpty() }

    // region home

    private val homeRequests = Array(64) { kotlinx.coroutines.sync.Mutex() }

    /** Home rows of [api] (its main page). Cached for a while unless [force]. */
    suspend fun home(api: MainAPI, force: Boolean = false, onRows: ((List<OnlineRow>) -> Unit)? = null): List<OnlineRow> = withContext(ExtensionGuard.dispatcher + ExtensionGuard.coroutineHandler) {
        if (!force) cachedHomeNow(api)?.let { return@withContext it }
        val diskKey = diskKey(api, "home")
        val gate = homeRequests[diskKey.hashCode() and (homeRequests.size - 1)]
        gate.lock()
        try {
            if (!force) cachedHomeNow(api)?.let { return@withContext it }
            if (!runCatching { api.hasMainPage }.getOrDefault(false)) return@withContext emptyList()
            // VERIFY-2: a site whose check pass ran out is passed again in the background while the home loads.
            warmCheck(api)
            // E4: every live fetch is timed; failures count towards quarantine (ExtensionSpeed).
            // A fetch cancelled by a newer one (Retry, leaving the screen) is not the extension's fault.
            val started = System.currentTimeMillis()
            val live = try {
                homeLive(api, diskKey, onRows)
            } catch (c: kotlinx.coroutines.CancellationException) {
                throw c
            } catch (t: Throwable) {
                if (dev.asfakul.yumeiro.FeatureFlags.isOn(dev.asfakul.yumeiro.FeatureFlags.Flag.E4_SPEED_ORDER)) ExtensionSpeed.record(api.name, System.currentTimeMillis() - started, ok = false)
                throw serverDown(api, t)
            }
            if (dev.asfakul.yumeiro.FeatureFlags.isOn(dev.asfakul.yumeiro.FeatureFlags.Flag.E4_SPEED_ORDER)) ExtensionSpeed.record(api.name, System.currentTimeMillis() - started, ok = live.isNotEmpty())
            live
        } finally {
            gate.unlock()
        }
    }

    /**
     * SPEED-1: the home rows of [api] from memory or the phone, without asking the extension; null when there are
     * none. Runs on Dispatchers.IO, not the extension pool, so a saved page never waits behind live fetches (the
     * Yumix gate of three and the 8-thread extension pool used to queue cached pages behind slow sites).
     */
    suspend fun cachedHome(api: MainAPI): List<OnlineRow>? = withContext(Dispatchers.IO) { cachedHomeNow(api) }

    /**
     * FE-1 (docs/FEED-ENGINE-2.1.md, FE-RC2): what a feed shows at once for [api]. The fresh copy when there is one,
     * else the last saved page of any age up to keepDays, marked stale so the caller refreshes it live behind it
     * ([takeStaleHome]). Before, a saved page older than 6 h counted as nothing, so after a night away or an app
     * update every extension went back through the live queue of three (minutes of skeletons with pages on disk).
     * Disk read: Dispatchers.IO. The stale copy is not put in the memory cache, so [home] still fetches live.
     */
    suspend fun feedHome(api: MainAPI): List<OnlineRow>? = withContext(Dispatchers.IO) {
        cachedHomeNow(api) ?: savedHome(api)?.filter { it.items.isNotEmpty() }?.takeIf { it.isNotEmpty() }?.also { diskServed.add(api.name) }
    }

    private fun cachedHomeNow(api: MainAPI): List<OnlineRow>? {
        homeCache[api.name]?.takeIf { System.currentTimeMillis() - it.at < CACHE_MS }?.let { return it.value }
        // Round 12: saved on the phone too, so reopening Yumix doesn't ask every extension again.
        val diskKey = diskKey(api, "home")
        val rows = dev.asfakul.yumeiro.cache.DataCache.read("home", diskKey)?.let(dev.asfakul.yumeiro.cache.OnlineCodec::rows)?.takeIf { it.isNotEmpty() } ?: return null
        homeCache[api.name] = Timed(System.currentTimeMillis(), rows)
        // R15: a saved page is shown at once, but it may be hours old. The caller refreshes it
        // in the background (stale-while-revalidate) instead of leaving the old copy up.
        val age = dev.asfakul.yumeiro.cache.DataCache.ageOf("home", diskKey) ?: 0L
        if (age > CACHE_MS || System.currentTimeMillis() - age < staleBefore) diskServed.add(api.name)
        return rows
    }

    /**
     * [onRows] (FE-3, docs/FEED-ENGINE-2.1.md): called with the rows so far each time one row answers, so a screen can
     * show the extension at its first row. Before, the whole batch waited for its slowest row (up to 25 s) even
     * when the other rows were back in under a second. Called on the extension pool; may run concurrently.
     */
    private suspend fun homeLive(api: MainAPI, diskKey: String, onRows: ((List<OnlineRow>) -> Unit)? = null): List<OnlineRow> {
        val allPages = runCatching { api.mainPage }.getOrDefault(emptyList())
        // R15: the first ROWS_PER_PROVIDER pages are asked; when they come back empty or broken
        // (a studio that is down, a row that timed out) the next pages are asked too, up to
        // MAX_PAGE_BATCHES batches. Before, a provider whose first four rows were empty (Yumeiro
        // Drama with four busy studios) vanished from the feed although it had other rows.
        val rows = mutableListOf<OnlineRow>()
        val failures = java.util.Collections.synchronizedList(mutableListOf<Throwable>())
        var asked = 0
        var batch = 0
        // FE-2b (docs/FEED-ENGINE-2.1.md FE-RC1): more batches only while this home is still within one row timeout.
        // Before, a dead site (every row timing out) was asked three batches in a row, 25 s each, and held one of
        // Yumix's three slots for 75 s; quickly failing rows (a busy studio answering an error) still get batch 2 and 3.
        val started = System.currentTimeMillis()
        while (batch < MAX_PAGE_BATCHES && rows.size < ROWS_PER_PROVIDER && (batch == 0 || System.currentTimeMillis() - started < homeTimeoutMs)) {
            val pages = allPages.drop(batch * ROWS_PER_PROVIDER).take(ROWS_PER_PROVIDER)
            if (pages.isEmpty()) break
            asked += pages.size
            val before = rows.toList()
            rows += homeBatch(api, pages, failures, onRows?.let { cb -> { soFar: List<OnlineRow> -> cb(shownRows(before + soFar)) } })
            batch++
        }
        val result = shownRows(rows)
        // G7-L1: when every page threw (QuickIPTV's sites sending a web page instead of a playlist),
        // the section said "Nothing came back from this extension" and Source Health "Home page is
        // empty". The first page error is passed on so both can show the reason.
        if (result.isEmpty() && asked > 0 && failures.size >= asked) {
            val first = failures.first()
            // A timeout is a CancellationException; callers must not mistake it for their own cancellation.
            throw if (first is kotlinx.coroutines.CancellationException) java.io.InterruptedIOException("Home page timed out").apply { initCause(first) } else first
        }
        if (result.isNotEmpty()) {
            homeCache[api.name] = Timed(System.currentTimeMillis(), result)
            dev.asfakul.yumeiro.cache.DataCache.write("home", diskKey, dev.asfakul.yumeiro.cache.OnlineCodec.rows(result))
        }
        return result
    }

    /**
     * r44 N4 (owner): an extension's own page shows every section it has, not only the first [ROWS_PER_PROVIDER]
     * the mixed feed asks for. Rows of [pages] (sections of [api].mainPage), asked side by side; failures are skipped.
     */
    suspend fun sections(api: MainAPI, pages: List<com.lagradost.cloudstream3.MainPageData>): List<OnlineRow> =
        if (pages.isEmpty()) emptyList() else homeBatch(api, pages).filter { it.items.isNotEmpty() }

    private fun shownRows(rows: List<OnlineRow>): List<OnlineRow> =
        rows.filter { it.items.isNotEmpty() }.distinctBy { it.title + "|" + it.pageData }.take(MAX_ROWS_PER_PROVIDER)

    private suspend fun homeBatch(
        api: MainAPI,
        pages: List<com.lagradost.cloudstream3.MainPageData>,
        failures: MutableList<Throwable>? = null,
        onRows: ((List<OnlineRow>) -> Unit)? = null,
    ): List<OnlineRow> {
        // FE-3: rows answered so far, by page position, handed to [onRows] as each one lands (page order kept).
        val landed = java.util.TreeMap<Int, List<OnlineRow>>()
        // supervisorScope: one broken row (or one extension bug) never cancels the others.
        return supervisorScope {
            pages.mapIndexed { i, page ->
                async {
                    parallel.withPermit {
                        runCatching {
                            ExtensionCall.bounded(homeRowLimit(api)) { api.getMainPage(1, MainPageRequest(page.name, page.data, page.horizontalImages)) }
                        }.onFailure { Log.w(TAG, "home ${api.name}/${page.name}", it); if (it !is kotlinx.coroutines.CancellationException || it is kotlinx.coroutines.TimeoutCancellationException) failures?.add(it) }.getOrNull()?.let { pageRows(api, page, it) }
                    }?.also { rows ->
                        if (onRows != null && rows.isNotEmpty()) {
                            // Snapshot and hand-over under one lock: two rows landing together can't hand an older,
                            // shorter list after the newer one (CI 45902671041 saw [Fast, Slow 1, Slow 3] last).
                            synchronized(landed) { landed[i] = rows; runCatching { onRows(landed.values.flatten()) } }
                        }
                    }
                }
            }.mapNotNull { runCatching { it.await() }.getOrNull() }
        }.flatten()
    }

    private fun pageRows(api: MainAPI, page: com.lagradost.cloudstream3.MainPageData, resp: com.lagradost.cloudstream3.HomePageResponse): List<OnlineRow> =
        run {
            // Extension objects can break Kotlin's null-safety (reflection / Java), so mapping is guarded too.
            runCatching {
                resp.items.orEmpty().map { r ->
                    OnlineRow(
                        api.name, r.name.orEmpty(), r.list.orEmpty().mapNotNull { runCatching { it.toItem(api.name, feed = true) }.getOrNull() }.distinctBy { it.url }.take(MAX_ROW_ITEMS),
                        r.isHorizontalImages,
                        pageName = page.name, pageData = page.data, hasNext = resp.hasNext && resp.items.size == 1,
                    )
                }
            }.onFailure { Log.w(TAG, "home rows ${api.name}/${page.name}", it) }.getOrDefault(emptyList())
        }.filter { it.items.isNotEmpty() }

    /** FE-5: age of [api]'s saved home page in ms, or null when none is saved. Disk metadata: call off main. */
    fun homeAgeMs(api: MainAPI): Long? = dev.asfakul.yumeiro.cache.DataCache.ageOf("home", diskKey(api, "home"))

    private val diskServed = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /** True once after [home] answered [api] from an old saved copy (the caller should refresh it). */
    fun takeStaleHome(api: String): Boolean = diskServed.remove(api)

    /** Disk cache key: the provider and its current domain (a domain change starts fresh). */
    private fun diskKey(api: MainAPI, what: String, extra: String = ""): String =
        "$what|${api.name}|${runCatching { api.mainUrl }.getOrDefault("")}|$extra"

    /** Rows saved on the phone for [api] regardless of age (shown while fresh ones load), or null. */
    fun savedHome(api: MainAPI): List<OnlineRow>? =
        dev.asfakul.yumeiro.cache.DataCache.read("home", diskKey(api, "home"), maxAgeMs = dev.asfakul.yumeiro.cache.DataCache.Settings.keepDays * 86_400_000L)
            ?.let(dev.asfakul.yumeiro.cache.OnlineCodec::rows)

    /** One page of a home row ("See all"), [page] starting at 1. */
    suspend fun page(api: MainAPI, pageName: String, pageData: String, page: Int): OnlinePage = withContext(Dispatchers.IO) {
        val req = api.mainPage.firstOrNull { it.name == pageName && it.data == pageData } ?: api.mainPage.firstOrNull { it.data == pageData }
        // FE-2c: the next page under the finger goes before background feed rows.
        val resp = withContext(PriorityGate.Lane(PriorityGate.VISIBLE)) { parallel.withPermit {
            ExtensionCall.bounded(homeRowLimit(api)) { api.getMainPage(page, MainPageRequest(pageName, pageData, req?.horizontalImages ?: false)) }
        } } ?: return@withContext OnlinePage(emptyList(), false)
        val items = resp.items.flatMap { r -> r.list.mapNotNull { it.toItem(api.name, feed = true) } }.distinctBy { it.url }
        OnlinePage(items, resp.hasNext && items.isNotEmpty())
    }

    // endregion

    // region search

    data class SearchUpdate(val api: String, val items: List<OnlineItem>, val error: String? = null)

    /** Searches every provider in parallel; emits each provider's results as soon as they arrive. */
    fun search(
        query: String,
        apis: List<MainAPI>,
        retry: Boolean = false,
        lane: Int = PriorityGate.PICKED,
        preserveOrder: Boolean = false,
        force: Boolean = false,
        onSearching: ((String) -> Unit)? = null,
    ): Flow<SearchUpdate> = channelFlow {
        val q = query.trim()
        if (q.isEmpty()) return@channelFlow
        val failMemory = dev.asfakul.yumeiro.FeatureFlags.isOn(dev.asfakul.yumeiro.FeatureFlags.Flag.FE_S3_FAIL_MEMORY)
        val adaptive = dev.asfakul.yumeiro.FeatureFlags.isOn(dev.asfakul.yumeiro.FeatureFlags.Flag.FE_S4_ADAPTIVE_TIMEOUT)
        val speed = dev.asfakul.yumeiro.FeatureFlags.isOn(dev.asfakul.yumeiro.FeatureFlags.Flag.E4_SPEED_ORDER)
        // SPEED-2: fastest measured searchers take the permits first; quarantined ones go last.
        val ordered = if (speed && !preserveOrder) ExtensionSpeed.order(apis, { it.name }, null, { ExtensionSpeed.stat(searchKey(it)) }, System.currentTimeMillis()) else apis
        for (api in ordered) {
            launch {
                // SPEED-2: a saved answer is sent at once, without waiting for a permit behind slow live searches.
                if (!force) cachedSearch(api, q)?.let { send(SearchUpdate(api.name, it)); return@launch }
                // FE-S3 (lowram run 44884969625: a repeated search waited 15 s for a site that had just timed out): a site
                // that failed this query in the last 2 minutes answers with that failure at once; Retry asks again.
                val failKey = "${api.name}|${searchQueryKey(api, q)}"
                if (failMemory && !retry) searchFails[failKey]?.takeIf { System.currentTimeMillis() - it.at < SEARCH_FAIL_MS }
                    ?.let { send(SearchUpdate(api.name, emptyList(), it.value)); return@launch }
                // 22-Dec item 71: the engine's own sweeps (other sources, Black Source) skip an extension whose breaker is
                // open (3 failures in a row, 30 s, then one probe). A search the person starts always asks.
                if (lane == PriorityGate.BACKGROUND && !retry && !dev.asfakul.yumeiro.diagnostics.Breakers.sources.allow(api.name)) {
                    send(SearchUpdate(api.name, emptyList(), PAUSED)); return@launch
                }
                val update = parallel.withPermit {
                onSearching?.invoke(api.name)
                    val started = System.currentTimeMillis()
                    runCatching {
                        // FE-S4: measured sites get a timeout from their own speed; Retry and unknown sites the full 25 s.
                        val limit = if (speed && adaptive) ExtensionSpeed.searchTimeoutMs(ExtensionSpeed.stat(searchKey(api.name)), retry, started, searchLimit(api)) else searchLimit(api)
                        withContext(ProviderBase(runCatching { api.mainUrl }.getOrDefault(""))) { ExtensionCall.bounded(limit) { searchOne(api, q) } }
                    }.fold(
                        { if (speed) ExtensionSpeed.record(searchKey(api.name), System.currentTimeMillis() - started, ok = true)
                          dev.asfakul.yumeiro.diagnostics.Breakers.sources.success(api.name)
                          SourceStatusLog.record(api.name, ok = true, ms = System.currentTimeMillis() - started) // 22-Dec item 67
                          searchFails.remove(failKey)
                          SearchUpdate(api.name, it) },
                        { if (it is kotlinx.coroutines.CancellationException && it !is kotlinx.coroutines.TimeoutCancellationException) throw it
                          if (speed) ExtensionSpeed.record(searchKey(api.name), System.currentTimeMillis() - started, ok = false)
                          dev.asfakul.yumeiro.diagnostics.Breakers.sources.failure(api.name)
                          // 22-Dec item 24: a site whose server stayed down after the retry says so.
                          val msg = ServerRetry.downMessage(runCatching { api.mainUrl }.getOrNull()) ?: OnlineErrors.friendly(it)
                          SourceStatusLog.record(api.name, ok = false, ms = System.currentTimeMillis() - started, error = msg) // 22-Dec item 67
                          if (failMemory) { if (searchFails.size > 256) searchFails.clear(); searchFails[failKey] = Timed(System.currentTimeMillis(), msg) }
                          SearchUpdate(api.name, emptyList(), msg) },
                    )
                }
                send(update)
            }
        }
    }.flowOn(Dispatchers.IO + PriorityGate.Lane(lane)) // FE-2c: the user is waiting for a search (B23: the engine's own searches go BACKGROUND).

    /** 22-Dec item 71: the quiet reason a sweep skipped an extension (never shown as an error). */
    const val PAUSED = "Paused after repeated failures"

    private val searchCache = ConcurrentHashMap<String, Timed<List<OnlineItem>>>()
    private val searchPageCache = ConcurrentHashMap<String, Timed<List<OnlineItem>>>()
    /** FE-S3: memory only, 2 minutes: a site that just failed a query is not asked again until Retry. */
    private val searchFails = ConcurrentHashMap<String, Timed<String>>()
    private const val SEARCH_FAIL_MS = 2 * 60_000L

    private fun searchKey(api: String) = "search|$api"

    /** SPEED-2: this query's results for [api] from memory or the phone (fresh enough), or null. Disk read: call off main. */
    /**
     * R28 item 42: the cache key's query part. An extension that applies its own filters (Aniyomi, via NativeFilters)
     * answers differently with them, so their key carries the filters; everyone else's key is the words alone.
     */
    internal fun searchQueryKey(api: MainAPI, q: String): String {
        val base = q.lowercase()
        if (api !is dev.asfakul.yumeiro.sources.tachiyomi.AniyomiProvider) return base
        val k = dev.asfakul.yumeiro.online.search.NativeFilters.key()
        return if (k.isEmpty()) base else "$base#f=$k"
    }

    fun cachedSearch(api: MainAPI, q: String): List<OnlineItem>? {
        val key = "${api.name}|${searchQueryKey(api, q)}"
        searchCache[key]?.takeIf { System.currentTimeMillis() - it.at < SEARCH_CACHE_MS }?.let { return it.value }
        val dk = diskKey(api, "search", searchQueryKey(api, q))
        return dev.asfakul.yumeiro.cache.DataCache.read("search", dk, maxAgeMs = minOf(dev.asfakul.yumeiro.cache.DataCache.Settings.freshMs, SEARCH_DISK_MS))
            // FE-S1: an empty answer is saved too (a site that has nothing for this query), so it isn't asked again.
            ?.let { raw -> runCatching { dev.asfakul.yumeiro.cache.OnlineCodec.items(raw) }.getOrNull() }?.also { saved ->
                searchCache[key] = Timed(System.currentTimeMillis(), saved)
            }
    }

    private val warmScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)

    /** VERIFY-2: see BrowserCheck.warm. Never waits; never shows a page. */
    private fun warmCheck(api: MainAPI) {
        val url = runCatching { api.mainUrl }.getOrNull()?.takeIf { it.startsWith("http") } ?: return
        noteSite(api.name, url)
        warmScope.launch { runCatching { dev.asfakul.yumeiro.online.web.BrowserCheck.warm(url) } }
    }

    /** B4: the site address of every extension asked so far (to find the ones a passed check belongs to). */
    private val siteOf = ConcurrentHashMap<String, String>()

    private fun noteSite(name: String, url: String) { if (siteOf.size < 1024 || siteOf.containsKey(name)) siteOf[name] = url }

    /** B4: names of the extensions asked so far whose site is [host]. Pure on the map; unit-tested. */
    internal fun extensionsOf(host: String): Set<String> =
        siteOf.entries.filter { dev.asfakul.yumeiro.online.web.SitePass.matches(it.value, host) }.mapTo(HashSet()) { it.key }

    /**
     * B4 (Group M): [host]'s check was just passed. What the failed attempt left in memory for its extensions goes:
     * the 2-minute search failure memory (FE-S3 answered every search with the old failure), empty search answers
     * and home / title pages, and the failure count that quarantined it (E4: a quarantined site got the shortest
     * search timeout and went last), so the reload that follows asks the site again with the pass. Cheap: maps only.
     */
    fun onSitePassed(host: String) {
        val names = extensionsOf(host)
        if (names.isEmpty()) return
        fun mine(key: String) = names.any { key == it || key.startsWith("$it|") }
        searchFails.keys.removeAll(::mine)
        val emptyAnswers = searchCache.entries.filter { mine(it.key) && it.value.value.isEmpty() }.map { it.key }
        emptyAnswers.forEach { k ->
            searchCache.remove(k)
            val name = k.substringBefore('|'); val q = k.substringAfter('|')
            // The phone's copy too (same key as diskKey(api, "search", q)); DataCache writes off this thread.
            siteOf[name]?.let { site -> runCatching { dev.asfakul.yumeiro.cache.DataCache.remove("search", "search|$name|$site|$q") } }
        }
        homeCache.keys.removeAll(::mine)
        detailCache.keys.removeAll(::mine)
        names.forEach { ExtensionSpeed.forgive(it); ExtensionSpeed.forgive(searchKey(it)) }
    }

    /** Additional search pages are cached like page one; extension links themselves are never cached. */
    suspend fun searchPage(api: MainAPI, q: String, page: Int): List<OnlineItem> = withContext(Dispatchers.IO) {
        val query = q.trim()
        if (query.isEmpty() || page < 1) return@withContext emptyList()
        val queryKey = searchQueryKey(api, query)
        val key = "${api.name}|$queryKey|$page"
        searchPageCache[key]?.takeIf { System.currentTimeMillis() - it.at < SEARCH_CACHE_MS }?.let { return@withContext it.value }
        val diskKey = diskKey(api, "search-page", "$queryKey|$page")
        val maxAge = minOf(dev.asfakul.yumeiro.cache.DataCache.Settings.freshMs, SEARCH_DISK_MS)
        dev.asfakul.yumeiro.cache.DataCache.read("search-page", diskKey, maxAgeMs = maxAge)
            ?.let { raw -> runCatching { dev.asfakul.yumeiro.cache.OnlineCodec.items(raw) }.getOrNull() }
            ?.takeIf { it.isNotEmpty() }
            ?.let { cached ->
                searchPageCache[key] = Timed(System.currentTimeMillis(), cached)
                return@withContext cached
            }

        val asked = System.currentTimeMillis()
        val url = runCatching { api.mainUrl }.getOrDefault("")
        val results = runCatching {
            withContext(ProviderBase(url)) { ExtensionCall.bounded(searchLimit(api)) { api.search(query, page)?.items } }
        }.getOrElse {
            if (it is kotlinx.coroutines.CancellationException && it !is kotlinx.coroutines.TimeoutCancellationException) throw it
            Log.w(TAG, "search page ${api.name}", it)
            return@withContext emptyList()
        }
        val items = results.orEmpty().mapNotNull { runCatching { it.toItem(api.name) }.getOrNull() }.distinctBy { it.url }
        if (items.isNotEmpty() && !dev.asfakul.yumeiro.online.web.BrowserCheck.challengedSince(url, asked)) {
            if (searchPageCache.size > 96) searchPageCache.clear()
            searchPageCache[key] = Timed(System.currentTimeMillis(), items)
            dev.asfakul.yumeiro.cache.DataCache.write("search-page", diskKey, dev.asfakul.yumeiro.cache.OnlineCodec.items(items))
        }
        items
    }

    /** Live search of [api]; the caller already checked [cachedSearch] (FE-S1: the second disk read on a miss is gone). */
    private suspend fun searchOne(api: MainAPI, q: String): List<OnlineItem> {
        warmCheck(api)
        val key = "${api.name}|${searchQueryKey(api, q)}"
        val dk = diskKey(api, "search", searchQueryKey(api, q))
        val asked = System.currentTimeMillis()
        val results = api.searchFirstPage(q)
        val items = results.mapNotNull { runCatching { it.toItem(api.name) }.getOrNull() }.distinctBy { it.url }
        // FE-S1 (SpeedDeviceTest run 44883372732: a repeated search took 15.1 s): empty answers are kept as well
        // (memory 10 min, phone 1 h like any search); errors and timeouts are not, so Retry still asks again.
        // B4: an empty answer made while the site showed its check page is the check page, not "nothing found".
        if (items.isEmpty() && dev.asfakul.yumeiro.online.web.BrowserCheck.challengedSince(runCatching { api.mainUrl }.getOrNull(), asked)) return items
        if (searchCache.size > 64) searchCache.clear()
        searchCache[key] = Timed(System.currentTimeMillis(), items)
        dev.asfakul.yumeiro.cache.DataCache.write("search", dk, dev.asfakul.yumeiro.cache.OnlineCodec.items(items))
        return items
    }

    // endregion

    // region details

    /**
     * OWN-6: one extension `load` per title at a time. The tap (OnlineSession.open) and the title page both asked
     * the extension for the same details at once, so the page waited for a second, slower network call.
     */
    private val loadsInFlight = ConcurrentHashMap<String, kotlinx.coroutines.Deferred<OnlineDetail>>()
    private val loadScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)

    suspend fun load(api: MainAPI, url: String, force: Boolean = false): OnlineDetail {
        runCatching { api.mainUrl }.getOrNull()?.let { noteSite(api.name, it) }
        if (force || !dev.asfakul.yumeiro.FeatureFlags.isOn(dev.asfakul.yumeiro.FeatureFlags.Flag.FAST_TITLE_OPEN)) return loadOnce(api, url, force)
        val key = "${api.name}|$url"
        detailCache[key]?.takeIf { System.currentTimeMillis() - it.at < CACHE_MS }?.let { return it.value }
        // A LAZY deferred isn't active until started. Awaiting it also starts it atomically.
        val request = loadScope.async(start = kotlinx.coroutines.CoroutineStart.LAZY) { loadOnce(api, url, false) }
        val existing = loadsInFlight.putIfAbsent(key, request)
        if (existing != null) {
            request.cancel()
            return existing.await()
        }
        request.invokeOnCompletion { loadsInFlight.remove(key, request) }
        return request.await()
    }

    internal fun loadsRunning(): Int = loadsInFlight.size

    /**
     * 22-Dec item 24: when [api]'s server stayed down (502 / 503 / 504 after [ServerRetry]'s retry), the failure says
     * that, not the parser's or the extension's words; any other failure is passed on as it was.
     */
    internal fun serverDown(api: MainAPI, e: Throwable): Throwable {
        val cancelled = e is kotlinx.coroutines.CancellationException && e !is kotlinx.coroutines.TimeoutCancellationException
        val msg = if (cancelled) null else ServerRetry.downMessage(runCatching { api.mainUrl }.getOrNull())
        return if (msg != null) ServerDownException(msg, e) else e
    }

    private suspend fun loadOnce(api: MainAPI, url: String, force: Boolean): OnlineDetail = withContext(Dispatchers.IO) {
        val key = "${api.name}|$url"
        detailCache[key]?.takeIf { !force && System.currentTimeMillis() - it.at < CACHE_MS }?.let { return@withContext it.value }
        val dk = diskKey(api, "detail", url)
        // Q6 (r52): a saved copy with no episodes (written by an older build) is not served; the site is asked again.
        if (!force) dev.asfakul.yumeiro.cache.DataCache.read("detail", dk, maxAgeMs = dev.asfakul.yumeiro.cache.DataCache.Settings.freshMs)?.let(dev.asfakul.yumeiro.cache.OnlineCodec::detail)?.takeUnless(::isHollow)?.let { saved ->
            detailCache[key] = Timed(System.currentTimeMillis() - (dev.asfakul.yumeiro.cache.DataCache.ageOf("detail", dk) ?: 0L), saved)
            return@withContext saved
        }
        val resp = try {
            withContext(ProviderBase(runCatching { api.mainUrl }.getOrDefault(""))) { ExtensionCall.bounded(budgetMs(runCatching { api.loadTimeoutMs }.getOrNull(), LOAD_TIMEOUT)) { api.load(url) } } ?: throw IllegalStateException("This title isn't available anymore")
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) {
            // r39 items 37-39: a title with downloads opens its full page from the copy kept with them (no connection,
            // or the site is down). Its saved episodes play; the others say to connect.
            dev.asfakul.yumeiro.online.download.OfflineMeta.snapshot(api.name, url)?.let { kept ->
                detailCache[key] = Timed(System.currentTimeMillis() - CACHE_MS + 30_000L, kept)
                return@withContext kept
            }
            throw serverDown(api, e)
        }
        val detail = map(api, resp)
        if (isHollow(detail)) {
            // Q6 (r52): one empty answer (the site was busy, or a version list came back blank) used to be kept for 15
            // minutes in memory and 6 hours on the phone, so the series looked gone (also as another source) until the
            // copy expired. It is shown this once and never kept; the next open asks the site again.
            Log.i(TAG, "${api.name}: details came back with no episodes; not kept")
            detailCache.remove(key)
            return@withContext detail
        }
        detailCache[key] = Timed(System.currentTimeMillis(), detail)
        if (detail.unsupportedReason == null) dev.asfakul.yumeiro.cache.DataCache.write("detail", dk, dev.asfakul.yumeiro.cache.OnlineCodec.detail(detail))
        detail
    }

    /** Q6 (r52): a series / anime answer with nothing to play (no episodes in any version, no movie data). Pure. */
    internal fun isHollow(d: OnlineDetail): Boolean =
        d.unsupportedReason == null && d.playData.isNullOrBlank() && d.episodes.values.all { it.isEmpty() } &&
            (d.kind == OnlineKind.SERIES || d.kind == OnlineKind.ANIME)

    /** Q6 (r52): how old the phone's saved copy of this title page is (null when none). Disk read: call off main. */
    fun detailAgeMs(api: MainAPI, url: String): Long? = dev.asfakul.yumeiro.cache.DataCache.ageOf("detail", diskKey(api, "detail", url))

    /**
     * Q6 (r52): a title page opened from a saved copy older than this is refreshed in the background, so new episodes
     * and new dub versions show without a pull to refresh (they used to wait up to 6 hours). Pure.
     */
    internal fun shouldRevalidate(ageMs: Long?): Boolean = ageMs != null && ageMs > REVALIDATE_MS
    private const val REVALIDATE_MS = 20 * 60 * 1000L

    /**
     * r48 item 11: some extensions put the very same episodes (same play data) under both Subbed and Dubbed, so the
     * Sub and Dub chips opened one identical source list twice. A version whose episodes are exactly another's is
     * dropped; its links still split into Sub / Dub groups by their own labels. Pure.
     */
    internal fun mergeSameVersions(versions: Map<String, List<OnlineEpisode>>): Map<String, List<OnlineEpisode>> {
        if (versions.size < 2) return versions
        val kept = LinkedHashMap<String, List<OnlineEpisode>>()
        for ((k, list) in versions) {
            val sig = list.map { it.data }
            if (kept.values.none { it.size == sig.size && it.map { e -> e.data } == sig }) kept[k] = list
        }
        return kept
    }

    internal fun map(api: MainAPI, r: LoadResponse): OnlineDetail {
        val seasonNames = (r as? EpisodeResponse)?.seasonNames.orEmpty()
            .mapNotNull { s -> s.name?.takeIf { it.isNotBlank() }?.let { s.season to it } }.toMap()
        var playData: String? = null
        var unsupported: String? = null
        val episodes: Map<String, List<OnlineEpisode>> = when (r) {
            is MovieLoadResponse -> { playData = r.dataUrl; emptyMap() }
            is LiveStreamLoadResponse -> { playData = r.dataUrl; emptyMap() }
            is TvSeriesLoadResponse -> mapOf("" to r.episodes.map { it.toEpisode() })
            is AnimeLoadResponse -> r.episodes.entries
                .filter { it.value.isNotEmpty() }
                .sortedBy { when (it.key) { DubStatus.Subbed -> 0; DubStatus.Dubbed -> 1; else -> 2 } }
                .associate { (status, list) -> versionLabel(status) to list.map { it.toEpisode() } }
                .let { mergeSameVersions(it) }
            is TorrentLoadResponse -> { unsupported = tr(R.string.torrent_sources_arent_supported, "Torrent sources aren't supported"); emptyMap() }
            else -> { unsupported = tr(R.string.this_kind_of_title_isnt_supported, "This kind of title isn't supported yet"); emptyMap() }
        }
        val kind = when {
            r is LiveStreamLoadResponse || r.type == TvType.Live -> OnlineKind.LIVE
            r is AnimeLoadResponse -> OnlineKind.ANIME
            r is TvSeriesLoadResponse -> OnlineKind.SERIES
            r is MovieLoadResponse -> OnlineKind.MOVIE
            else -> OnlineKind.OTHER
        }
        return OnlineDetail(
            api = api.name, url = r.url, name = r.name, kind = kind, type = typeLabel(r.type),
            posterUrl = r.posterUrl, backgroundUrl = r.backgroundPosterUrl, posterHeaders = r.posterHeaders.orEmpty(),
            plot = r.plot?.let { cleanHtml(it) }, year = r.year, tags = r.tags.orEmpty().filter { it.isNotBlank() }.distinct().take(MAX_TAGS),
            durationMin = r.duration?.takeIf { it > 0 }, score = runCatching { r.score?.toDouble(10) }.getOrNull(),
            contentRating = r.contentRating, playData = playData,
            episodes = episodes.mapValues { (_, l) -> l.sortedWith(compareBy({ it.season ?: 0 }, { it.episode ?: Int.MAX_VALUE })) },
            seasonNames = seasonNames,
            recommendations = r.recommendations.orEmpty().mapNotNull { it.toItem(api.name, feed = true) }.distinctBy { it.url }.take(MAX_RECS),
            unsupportedReason = unsupported,
            malId = runCatching { with(LoadResponse) { r.getMalId() }?.toIntOrNull() }.getOrNull(),
            aniListId = runCatching { with(LoadResponse) { r.getAniListId() }?.toIntOrNull() }.getOrNull(),
            imdbId = runCatching { with(LoadResponse) { r.getImdbId() } }.getOrNull()?.takeIf { it.startsWith("tt") },
            tmdbId = runCatching { with(LoadResponse) { r.getTMDbId() }?.toIntOrNull() }.getOrNull(),
            cast = runCatching {
                r.actors.orEmpty().mapNotNull { a ->
                    a.actor.name.trim().takeIf { it.isNotEmpty() }?.let {
                        OnlineCast(
                            it, a.roleString?.trim()?.ifBlank { null } ?: a.role?.let { role -> roleLabel(role.name) },
                            a.actor.image?.takeIf { u -> u.startsWith("http") },
                            voiceActor = a.voiceActor?.name?.trim()?.ifBlank { null },
                            voiceImage = a.voiceActor?.image?.takeIf { u -> u.startsWith("http") },
                        )
                    }
                }.distinctBy { it.name + "|" + it.role }.take(MAX_CAST)
            }.getOrDefault(emptyList()),
            trailers = runCatching { r.trailers.map { it.extractorUrl.trim() }.filter { it.startsWith("http") }.distinct().take(MAX_TRAILERS) }.getOrDefault(emptyList()),
            status = runCatching { (r as? EpisodeResponse)?.showStatus?.name }.getOrNull(),
            nextAiring = runCatching { (r as? EpisodeResponse)?.nextAiring?.takeIf { it.unixTime > 0 }?.let { OnlineNextAiring(it.episode, it.season, it.unixTime) } }.getOrNull(),
            comingSoon = runCatching { r.comingSoon }.getOrDefault(false),
            altTitles = runCatching { altTitles(r) }.getOrDefault(emptyList()),
            logoUrl = runCatching { r.logoUrl?.takeIf { it.startsWith("http") } }.getOrNull(),
            syncIds = runCatching { r.syncData.filter { (k, v) -> k.isNotBlank() && v.isNotBlank() && v.length <= 200 }.toMap() }.getOrDefault(emptyMap()),
        )
    }

    /** R28-47 caps: wide enough for the richest extensions (Hikari-class pages), still bounded. */
    internal const val MAX_TAGS = 48
    internal const val MAX_RECS = 72
    internal const val MAX_CAST = 96
    internal const val MAX_TRAILERS = 16

    /** Other names of the title (English, Japanese, synonyms), without the main name and repeats. */
    internal fun altTitles(r: LoadResponse): List<String> {
        val a = r as? AnimeLoadResponse ?: return emptyList()
        val main = r.name.trim().lowercase()
        return (listOfNotNull(a.engName, a.japName) + a.synonyms.orEmpty())
            .map { it.trim() }.filter { it.isNotEmpty() && it.length <= 200 }
            .distinctBy { it.lowercase() }.filter { it.lowercase() != main }.take(12)
    }

    private fun roleLabel(n: String) = when (n) { "Main" -> "Main"; "Supporting" -> "Supporting"; "Background" -> "Background"; else -> n }

    private fun versionLabel(s: DubStatus) = when (s) { DubStatus.Subbed -> "Sub"; DubStatus.Dubbed -> "Dub"; else -> "Original" }

    // endregion

    // region links

    private data class LinkKey(val profile: String, val provider: MainAPI, val data: String)
    private val playable = LinkedHashMap<LinkKey, Timed<List<LinkEvent>>>()

    /** Keep session-bound links in memory only. Failed and cancelled flows never replace a good answer. */
    fun links(api: MainAPI, data: String, reportHosters: Boolean = false, force: Boolean = false, alternative: Boolean = false): Flow<LinkEvent> = kotlinx.coroutines.flow.flow {
        val key = LinkKey(dev.asfakul.yumeiro.profiles.Profiles.currentFlow.value.toString(), api, data)
        val start = System.nanoTime()
        val cached = synchronized(playable) { playable[key] }
        if (alternative && !force && cached != null && start - cached.at in 0L..45000000000L) {
            cached.value.forEach { emit(it) }
            return@flow
        }
        val events = mutableListOf<LinkEvent>()
        resolveLinks(api, data, reportHosters).collect { event ->
            if (event !is LinkEvent.Hoster) events += event
            emit(event)
        }
        val elapsed = (System.nanoTime() - start) / 1000000
        val done = events.lastOrNull() as? LinkEvent.Done
        val ok = done != null && done.error == null && events.any { it is LinkEvent.Link && !it.link.audioOnly }
        Log.i(TAG, "links ${api.name} · ${elapsed}ms · ${if (ok) "OK" else done?.error ?: "empty"}")
        if (alternative && ok && events.size <= 256) synchronized(playable) {
            if (playable.size >= 32) playable.remove(playable.keys.first())
            playable[key] = Timed(System.nanoTime(), events.toList())
        }
    }

    private fun resolveLinks(api: MainAPI, data: String, reportHosters: Boolean): Flow<LinkEvent> = callbackFlow {
        val base = runCatching { api.mainUrl }.getOrNull().orEmpty()
        val job = launch(Dispatchers.IO + ProviderBase(base)) {
            val result = runCatching {
                ExtensionCall.bounded(budgetMs(runCatching { api.loadLinksTimeoutMs }.getOrNull(), LINKS_TIMEOUT)) {
                    val subtitles: (com.lagradost.cloudstream3.SubtitleFile) -> Unit = { sub ->
                        UrlFix.normalize(sub.url, base).takeIf { UrlFix.isHttp(it) }?.let {
                            trySend(LinkEvent.Subtitle(OnlineSubtitle(sub.lang.ifBlank { "Unknown" }, it, sub.headers.orEmpty())))
                        }
                    }
                    val links: (ExtractorLink) -> Unit = { trySend(mapLink(it, base)) }
                    if (reportHosters && api is dev.asfakul.yumeiro.sources.tachiyomi.AniyomiProvider) {
                        api.loadLinksWithHosters(data, subtitles, links) { index, label, pending ->
                            trySend(LinkEvent.Hoster(index, label, pending))
                        }
                    } else api.loadLinks(data, false, subtitles, links)
                }
            }
            val event = result.fold(
                { ok -> LinkEvent.Done(ok) },
                { e -> if (e is kotlinx.coroutines.CancellationException && e !is kotlinx.coroutines.TimeoutCancellationException) throw e
                    val reason = OnlineErrors.friendly(e, "Couldn't get links")
                    Log.w(TAG, "links ${api.name}: ${e.javaClass.simpleName} · $reason")
                    LinkEvent.Done(false, reason)
                },
            )
            trySend(event)
            channel.close()
        }
        awaitClose { job.cancel() }
    }.buffer(kotlinx.coroutines.channels.Channel.UNLIMITED)

    internal fun mapLink(link: ExtractorLink, base: String? = null): LinkEvent {
        val url = if (link.type == ExtractorLinkType.TORRENT || link.type == ExtractorLinkType.MAGNET) link.url
            else UrlFix.normalize(link.url, link.referer.takeIf { UrlFix.isHttp(it) } ?: base)
        return mapLinkFixed(link, url)
    }

    private fun mapLinkFixed(link: ExtractorLink, url: String): LinkEvent {
        // Q1 (r52): a DRM link plays when Android can open it the standard way (the license server the link names, or
        // the ClearKey key the source supplies), as in CloudStream. Nothing is circumvented; other DRM stays skipped.
        val drm = if (link is DrmExtractorLink) DrmLinks.of(link) ?: return LinkEvent.Skipped(
            tr(R.string.drm_protected_source_skipped, "DRM-protected source skipped") + " (" + DrmLinks.schemeName(link) + ")", kind = SkipKind.DRM,
        ) else null
        return when {
        link.type == ExtractorLinkType.TORRENT || link.type == ExtractorLinkType.MAGNET -> LinkEvent.Skipped(tr(R.string.torrent_source_skipped, "Torrent source skipped"), link.url, SkipKind.TORRENT)
        !UrlFix.isPlayable(url) && !(link.source == dev.asfakul.yumeiro.sources.local.LocalAnimeProvider.SOURCE && url.startsWith("content://", true)) ->
            LinkEvent.Skipped(tr(R.string.unsupported_link, "Unsupported link") + ": " + UrlFix.schemeOf(url), kind = SkipKind.UNSUPPORTED)
        else -> LinkEvent.Link(
            OnlineLink(
                name = link.name.ifBlank { link.source }, source = link.source, url = url,
                referer = link.referer.takeIf { it.isNotBlank() }, quality = link.quality,
                isHls = link.type == ExtractorLinkType.M3U8, isDash = link.type == ExtractorLinkType.DASH,
                headers = link.headers,
                raw = link,
                audioTracks = runCatching { link.audioTracks }.getOrNull().orEmpty()
                    .map { UrlFix.normalize(it.url, url) to it.headers.orEmpty() }.filter { UrlFix.isHttp(it.first) },
                drm = drm,
            )
        )
        }
    }

    /**
     * Best first: real video before audio-only files, then quality (CloudStream's "unknown" is 400
     * or 0 — ranked like a typical 720p), adaptive formats, MP4 before other containers, then name.
     */
    /**
     * r48 item 39: prepared links (found before Play) keep their order except that links labelled with another
     * audio than [preferAudio] go after the rest, so a prepared Sub link never starts first when Dub was chosen.
     */
    fun audioFirst(links: List<OnlineLink>, preferAudio: String?, version: String = ""): List<OnlineLink> {
        if (preferAudio.isNullOrEmpty()) return links
        return links.sortedBy { l -> AudioLanguages.classify(l.audioText, l.audioVersion(version)).let { a -> if (AudioLanguages.filterKey(a).isNotEmpty() && !AudioLanguages.prefers(a, preferAudio)) 1 else 0 } }
    }

    fun sortLinks(links: List<OnlineLink>, preferAudio: String? = null, version: String = "", maxHeight: Int = 0, memoryApi: String? = null): List<OnlineLink> {
        // Round 13: the audio key is worked out once per link, not inside the comparator (which
        // ran the language regexes thousands of times per re-sort).
        val unique = links.distinctBy { it.url }
        val audioMiss = if (preferAudio == null) null else unique.associate { l -> l.url to AudioLanguages.classify(l.audioText, l.audioVersion(version)).let { a -> AudioLanguages.filterKey(a).isNotEmpty() && !AudioLanguages.prefers(a, preferAudio) } }
        return unique.sortedWith(
            compareBy<OnlineLink> { it.audioOnly }
                // Round 9: the user's remembered audio language plays first when a source has it.
                .thenBy { if (audioMiss?.get(it.url) == true) 1 else 0 }
                // Round 13: Settings → Quality and audio → Default quality. Links above it go last
                // (a link with no known quality is never pushed down).
                .thenBy { if (maxHeight > 0 && it.quality > maxHeight) 1 else 0 }
                // R28-26: a server of this extension that played before goes first, one that failed goes last.
                .thenByDescending { if (memoryApi == null) 0 else ServerMemory.bucket(memoryApi, it) }
                .thenByDescending { it.rank }
                .thenByDescending { it.isHls || it.isDash }
                .thenBy { if (it.container == "mp4" || it.container == "m3u8" || it.container == "mpd") 0 else 1 }
                .thenBy { it.name.lowercase() }
        )
    }

    // endregion

    // region mapping helpers

    /**
     * [owner] is the extension that returned this result. Extensions often copy each other's code
     * and leave a wrong `apiName`, so trusting it attributed results to another Hue (opening them
     * with the wrong extension, and colliding list keys that could crash the results grid).
     */
    internal fun SearchResponse.toItem(owner: String = apiName, feed: Boolean = false): OnlineItem? {
        val n = name.trim()
        if (n.isEmpty() && (posterUrl.isNullOrBlank() || url.isBlank())) return null
        if (AdultContent.dropNsfw(type == TvType.NSFW, feed, OnlineSettings.adult.value, OnlineSettings.adultPrivate.value)) return null
        return OnlineItem(
            name = n, url = url, api = owner.ifBlank { apiName }, posterUrl = posterUrl?.takeIf { it.isNotBlank() },
            posterHeaders = posterHeaders.orEmpty(), type = type?.let(::typeLabel),
            quality = quality?.name, score = runCatching { score?.toDouble(10) }.getOrNull(),
            dub = (this as? com.lagradost.cloudstream3.AnimeSearchResponse)?.dubStatus.orEmpty()
                .filter { it != DubStatus.None }.mapTo(HashSet()) { it.name },
            year = yearOf(this), episodes = episodesOf(this),
        ).also { it.tags } // R15: poster tags are computed here (extension thread), never while a card composes.
    }

    /** R28 item 42: the year / episode count CloudStream search results can carry (null when the extension left them out). */
    private fun yearOf(r: SearchResponse): Int? = when (r) {
        is com.lagradost.cloudstream3.MovieSearchResponse -> r.year
        is com.lagradost.cloudstream3.TvSeriesSearchResponse -> r.year
        is com.lagradost.cloudstream3.AnimeSearchResponse -> r.year
        else -> null
    }?.takeIf { it in 1880..2100 }

    private fun episodesOf(r: SearchResponse): Int? = when (r) {
        is com.lagradost.cloudstream3.TvSeriesSearchResponse -> r.episodes
        is com.lagradost.cloudstream3.AnimeSearchResponse -> r.episodes.values.maxOrNull()
        else -> null
    }?.takeIf { it in 1..20000 }

    private fun com.lagradost.cloudstream3.Episode.toEpisode() = OnlineEpisode(
        data = data, name = name?.trim(), season = season, episode = episode, posterUrl = posterUrl,
        description = description?.let { cleanHtml(it) }, runtimeMin = runTime,
        date = date?.takeIf { it > 0 }?.let { if (it < 100_000_000_000L) it * 1000 else it },
        score = runCatching { score?.toDouble(10) }.getOrNull()?.takeIf { it > 0 },
    )

    fun typeLabel(t: TvType?): String = when (t) {
        TvType.Movie -> "Movie"; TvType.AnimeMovie -> "Anime movie"; TvType.TvSeries -> "TV series"; TvType.Cartoon -> "Cartoon"
        TvType.Anime -> "Anime"; TvType.OVA -> "OVA"; TvType.Documentary -> "Documentary"; TvType.AsianDrama -> "Asian drama"
        TvType.Live -> "Live"; TvType.Music -> "Music"; TvType.AudioBook -> "Audiobook"; TvType.Audio -> "Audio"
        TvType.Podcast -> "Podcast"; TvType.Torrent -> "Torrent"; null -> "Video"; else -> t.name
    }

    fun typeLabel(name: String): String =
        TvType.entries.firstOrNull { it.name.equals(name, ignoreCase = true) }?.let { typeLabel(it) } ?: name

    private fun cleanHtml(s: String): String =
        s.replace(RX_ONLINEREPOSITORY_HOT_1, "\n").replace(RX_ONLINEREPOSITORY_HOT_2, "")
            .replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&nbsp;", " ").trim()

    // endregion
}
