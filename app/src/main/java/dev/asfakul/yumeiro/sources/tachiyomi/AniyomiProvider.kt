/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.tachiyomi

import com.lagradost.cloudstream3.DubStatus
import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.SearchResponseList
import com.lagradost.cloudstream3.ShowStatus
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.addEpisodes
import com.lagradost.cloudstream3.mainPageOf
import com.lagradost.cloudstream3.newAnimeLoadResponse
import com.lagradost.cloudstream3.newAnimeSearchResponse
import com.lagradost.cloudstream3.newEpisode
import com.lagradost.cloudstream3.newHomePageResponse
import com.lagradost.cloudstream3.newSearchResponseList
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.newExtractorLink
import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import eu.kanade.tachiyomi.animesource.ConfigurableAnimeSource
import eu.kanade.tachiyomi.animesource.model.AnimesPage
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SEpisode
import eu.kanade.tachiyomi.animesource.model.Video
import eu.kanade.tachiyomi.animesource.online.AnimeHttpSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withPermit
import dev.asfakul.yumeiro.cache.DataCache
import dev.asfakul.yumeiro.online.ExtensionCall
import eu.kanade.tachiyomi.animesource.online.ParsedAnimeHttpSource
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

// Precompiled once (never during composition, scrolling or per call): see docs/STABILITY-R15.md.
private val RX_ANIYOMIPROVIDER_1 = Regex("""(\d{3,4})[pP]""")
/** Resolved preferences shared by the extension callbacks and one playback search. */
internal class AniyomiPlaybackPreferences :
    kotlin.coroutines.AbstractCoroutineContextElement(Key) {
    companion object Key : kotlin.coroutines.CoroutineContext.Key<AniyomiPlaybackPreferences> {
        private const val CACHE_NAMESPACE = "aniyomi_preferred"
        private val recent = android.util.LruCache<Pair<String, String>, Long>(512)

        private fun cacheKey(source: String, url: String): String =
            java.security.MessageDigest.getInstance("SHA-256")
                .digest("$source\n$url".toByteArray()).joinToString("") { "%02x".format(it) }

        fun wasPreferred(source: String, url: String): Boolean {
            val savedAt = recent.get(source to url)
            return (savedAt != null && System.currentTimeMillis() - savedAt in 0..DataCache.Settings.freshMs) ||
                DataCache.read(CACHE_NAMESPACE, cacheKey(source, url)) == "1"
        }

        fun savePreferred(source: String, url: String) {
            recent.put(source to url, System.currentTimeMillis())
            DataCache.write(CACHE_NAMESPACE, cacheKey(source, url), "1")
        }

        fun clearRecent() = recent.evictAll()
    }

    private val links = java.util.concurrent.ConcurrentHashMap<Pair<String, String>, Boolean>()

    private val pending = java.util.concurrent.ConcurrentHashMap<String, Int>()

    fun registerPending(source: String, count: Int) {
        if (count > 0) pending.merge(source, count, Int::plus)
    }

    fun finishPending(source: String) {
        pending.computeIfPresent(source) { _, count -> (count - 1).takeIf { it > 0 } }
    }

    fun hasPending(source: String): Boolean = pending.containsKey(source)

    fun record(source: String, url: String, preferred: Boolean) {
        links.merge(source to url, preferred) { old, new -> old || new }
    }

    fun hasResult(source: String, url: String): Boolean = links.containsKey(source to url)

    fun contains(source: String, url: String): Boolean = links[source to url] == true
}


/**
 * Presents one Aniyomi anime source as a CloudStream [MainAPI], so the whole online stack
 * (Home rows, search, details, player, downloads, bookmarks, new-episode checks) uses it as-is.
 *
 * Search results and details carry the source's own relative URLs; episodes carry the episode URL.
 */
class AniyomiProvider(val source: AnimeCatalogueSource, displayName: String) : MainAPI() {
    override var name = displayName
    override var lang = source.lang.ifBlank { "all" }
    override var mainUrl = (source as? AnimeHttpSource)?.baseUrl ?: ""
    override val hasMainPage = true
    override val hasQuickSearch = false
    override val supportedTypes = setOf(TvType.Anime, TvType.AnimeMovie, TvType.OVA)

    init { sourcePlugin = "yumeiro-bridge:aniyomi:" + source.id }

    private val http get() = source as? AnimeHttpSource
    private val posterHeaders get() = http?.headers?.toMap().orEmpty()

    val hasSettings: Boolean get() = source is ConfigurableAnimeSource

    fun settingsKey(): String? = source.takeIf { it is ConfigurableAnimeSource }?.let { "source_${source.id}" }

    fun setupSettings(screen: androidx.preference.PreferenceScreen) {
        (source as? ConfigurableAnimeSource)?.setupPreferenceScreen(screen)
    }

    override val mainPage = if (source.supportsLatest) mainPageOf("popular" to "Popular", "latest" to "Latest") else mainPageOf("popular" to "Popular")

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse = io {
        val res = if (request.data == "latest") source.getLatestUpdates(page) else source.getPopularAnime(page)
        newHomePageResponse(request.name, res.toResults(), res.hasNextPage)
    }

    override suspend fun search(query: String, page: Int): SearchResponseList = io {
        // R28 item 42: the search screen's filters set this extension's own filters by name (NativeFilters).
        val filters = source.getFilterList().also { runCatching { dev.asfakul.yumeiro.online.search.NativeFilters.applyAnime(it.list) } }
        val res = source.getSearchAnime(page, query, filters)
        newSearchResponseList(res.toResults(), res.hasNextPage)
    }

    override suspend fun search(query: String): List<SearchResponse> = search(query, 1).items

    override suspend fun load(url: String): LoadResponse = io {
        val anime = SAnime.create().apply { this.url = url; title = "" }
        val details = runCatching { source.getAnimeDetails(anime) }.getOrDefault(anime)
        details.url = url
        // Aniyomi lists newest first; the player expects episode 1 first.
        val episodes = source.getEpisodeList(details).reversed()
        newAnimeLoadResponse(details.title.ifBlank { url }, url, TvType.Anime) {
            posterUrl = details.thumbnail_url
            posterHeaders = this@AniyomiProvider.posterHeaders
            backgroundPosterUrl = details.background_url
            plot = details.description
            tags = details.genre?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() }
            showStatus = when (details.status) {
                SAnime.ONGOING -> ShowStatus.Ongoing
                SAnime.COMPLETED, SAnime.PUBLISHING_FINISHED -> ShowStatus.Completed
                else -> null
            }
            addEpisodes(DubStatus.None, episodes.mapIndexed { i, ep ->
                // N4-2: fix = false. Aniyomi requests are baseUrl + episode.url; fixUrl() made it baseUrl + baseUrl + path.
                newEpisode(ep.url, {
                    name = ep.name
                    episode = ep.episode_number.takeIf { it >= 0 }?.toInt() ?: (i + 1)
                    posterUrl = ep.preview_url
                    description = ep.summary
                    date = ep.date_upload.takeIf { it > 0 }
                }, false)
            })
        }
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit,
    ): Boolean = loadLinksWithHosters(data, subtitleCallback, callback) { _, _, _ -> }

    internal suspend fun loadLinksWithHosters(
        data: String,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit,
        onHoster: (index: Int, label: String, pending: Boolean) -> Unit,
    ): Boolean = io {
        val episode = SEpisode.create().apply { url = data; name = "" }
        var any = false
        val preferences = kotlinx.coroutines.currentCoroutineContext()[AniyomiPlaybackPreferences]
        channelFlow {
            val slots = kotlinx.coroutines.sync.Semaphore(4)
            val delivered = java.util.concurrent.atomic.AtomicBoolean()
            suspend fun emitVideo(raw: Video, hoster: String?) {
                val api = http
                val video = if (api != null && !raw.initialized) {
                    tryServer { api.resolveVideo(raw) } ?: raw
                } else raw
                val url = video.videoUrl.takeIf(::hasVideoUrl)
                    ?: tryServer { api?.getVideoUrl(video) }?.takeIf(::hasVideoUrl)
                    ?: return
                val preferred = raw.preferred || video.preferred
                preferences?.record(name, url, preferred)
                if (preferred) AniyomiPlaybackPreferences.savePreferred(name, url)
                send(Triple(video, url, hoster))
                delivered.set(true)
            }

            suspend fun emitVideos(videos: List<Video>, hoster: String? = null) = coroutineScope {
                val sorted = tryServer { http?.run { videos.sortVideos() } } ?: videos
                val (ready, pending) = sorted.sortedByDescending { it.preferred }.partition { it.initialized && hasVideoUrl(it.videoUrl) }
                val sourceName = name
                preferences?.registerPending(sourceName, pending.count { it.preferred })
                ready.forEach { emitVideo(it, hoster) }
                pending.forEach { video ->
                    launch {
                        try {
                            slots.withPermit { emitVideo(video, hoster) }
                        } finally {
                            if (video.preferred) preferences?.finishPending(sourceName)
                        }
                    }
                }
            }

            if (hasHosterApi) {
                val hosters = tryServer {
                    val available = source.getHosterList(episode)
                    http?.run { available.sortHosters() } ?: available
                }.orEmpty()
                coroutineScope {
                    hosters.forEachIndexed { index, hoster -> onHoster(index, hoster.hosterName, true) }
                    hosters.forEachIndexed { index, hoster ->
                        launch {
                            try {
                                val videos = hoster.videoList ?: slots.withPermit { tryServer { source.getVideoList(hoster) } }.orEmpty()
                                emitVideos(videos, hoster.hosterName)
                            } finally {
                                onHoster(index, hoster.hosterName, false)
                            }
                        }
                    }
                }
            }
            if (!delivered.get()) {
                emitVideos(tryServer { source.getVideoList(episode) }.orEmpty())
            }
        }.collect { (video, url, hoster) ->
            val type = if (url.contains(".m3u8", true)) ExtractorLinkType.M3U8 else if (url.contains(".mpd", true)) ExtractorLinkType.DASH else ExtractorLinkType.VIDEO
            val headers = (video.headers ?: http?.headers)?.toMap().orEmpty()
            val label = when {
                hoster.isNullOrBlank() || video.videoTitle.contains(hoster, ignoreCase = true) -> video.videoTitle.ifBlank { name }
                video.videoTitle.isBlank() -> hoster
                else -> "$hoster · ${video.videoTitle}"
            }
            callback(newExtractorLink(name, label, url, type) {
                this.headers = headers
                referer = headers["Referer"] ?: headers["referer"] ?: ""
                quality = video.resolution ?: qualityOf(video.videoTitle)
                // 22-Dec item 26: the source's separate audio files (often the dub) play as tracks, with their names.
                audioTracks = video.audioTracks.filter { it.url.isNotBlank() }.map { t ->
                    dev.asfakul.yumeiro.online.AudioLabels.note(t.url, t.lang)
                    com.lagradost.cloudstream3.newAudioFile(t.url) { this.headers = headers }
                }
            })
            video.subtitleTracks.forEach { subtitleCallback(SubtitleFile(it.lang, it.url)) }
            any = true
        }
        any
    }

    private fun hasVideoUrl(url: String): Boolean = url.isNotBlank() && !url.equals("null", ignoreCase = true)

    private suspend fun <T> tryServer(call: suspend () -> T): T? = try {
        ExtensionCall.bounded(12_000L, call)
    } catch (timeout: TimeoutCancellationException) {
        kotlinx.coroutines.currentCoroutineContext().ensureActive()
        android.util.Log.w("AniyomiProvider", "$name: tiempo de espera del servidor agotado")
        null
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        android.util.Log.w("AniyomiProvider", "$name: fallo al cargar servidor", failure)
        null
    } catch (failure: LinkageError) {
        android.util.Log.w("AniyomiProvider", "$name: extensión incompatible", failure)
        null
    }

    private val hasHosterApi by lazy { usesHosters() }

    /** Lib 16+ sources that override the hoster API; older ones only implement getVideoList(episode). */
    private fun usesHosters(): Boolean {
        var c: Class<*>? = source.javaClass
        while (c != null && c != AnimeHttpSource::class.java && c != ParsedAnimeHttpSource::class.java && c != Any::class.java) {
            if (c.declaredMethods.any { it.name == "getHosterList" || it.name == "hosterListRequest" || it.name == "hosterListParse" }) return true
            c = c.superclass
        }
        return false
    }

    private fun AnimesPage.toResults(): List<SearchResponse> = animes.map { a ->
        // R28 item 42: status and genres, when the extension gives them with the result, feed the search filters.
        runCatching {
            dev.asfakul.yumeiro.online.search.SearchMeta.put(name, a.url, dev.asfakul.yumeiro.online.search.SearchMeta.Meta(
                status = dev.asfakul.yumeiro.online.search.SearchMeta.statusOf(a.status),
                genres = dev.asfakul.yumeiro.online.search.SearchMeta.genresOf(a.genre)))
        }
        // N4-2: fix = false, the source wants its own relative url back (baseUrl + anime.url).
        newAnimeSearchResponse(a.title, a.url, TvType.Anime, fix = false) {
            posterUrl = a.thumbnail_url
            posterHeaders = this@AniyomiProvider.posterHeaders
        }
    }

    private suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) { block() }

    companion object {
        fun qualityOf(title: String): Int = RX_ANIYOMIPROVIDER_1.find(title)?.groupValues?.get(1)?.toIntOrNull() ?: 0
    }
}
