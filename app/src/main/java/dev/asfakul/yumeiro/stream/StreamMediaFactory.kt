/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.stream

import android.content.Context
import android.net.Uri
import android.util.Base64
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.drm.DefaultDrmSessionManagerProvider
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import dev.asfakul.yumeiro.network.NetworkClient
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.drm.DefaultDrmSessionManager
import androidx.media3.exoplayer.drm.DrmSessionManager
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.drm.FrameworkMediaDrm
import androidx.media3.exoplayer.drm.LocalMediaDrmCallback
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import dev.asfakul.yumeiro.storage.StorageRoot
import java.io.File
import java.security.MessageDigest
import java.util.Collections
import java.util.WeakHashMap
import org.json.JSONArray
import org.json.JSONObject

/**
 * Builds ExoPlayer instances and MediaItems that can play local files and every supported network
 * format (HLS, DASH, SmoothStreaming, RTSP, progressive incl. MPEG-TS) with per-stream headers & DRM.
 */
@OptIn(UnstableApi::class)
object StreamMediaFactory {
    /** Media source factory of each player, so separate audio tracks can be merged with the video. */
    private val factories: MutableMap<ExoPlayer, MediaSource.Factory> = Collections.synchronizedMap(WeakHashMap())
    private val adFilters: MutableMap<ExoPlayer, AdFilterDataSource.Factory> = Collections.synchronizedMap(WeakHashMap())

    /**
     * True for links that are fetched over the network (as opposed to local files / content URIs).
     * TOR-2: a magnet link is one too. It wasn't, so a magnet opened from another app (or a shared info-hash) skipped
     * the player's resolve step and went to ExoPlayer as is: "Malformed URL" (field probe 45253665347).
     */
    fun isNetworkUri(uri: String): Boolean = uri.trim().lowercase().let {
        it.startsWith("http://") || it.startsWith("https://") || it.startsWith("rtsp://") || it.startsWith("rtmp://") || it.startsWith("magnet:")
    }

    /**
     * r58 item 28a ("a downloaded video still loads when I seek"): a saved file jumps to the key frame nearest the
     * chosen spot, as VLC and MX Player do by default, instead of decoding every frame from the key frame before it
     * (r58 runs: 450–820 ms of spinner per jump on a 10 s-GOP 720p file). Streams keep exact seeking.
     */
    fun seekParametersFor(uri: String): androidx.media3.exoplayer.SeekParameters =
        if (isNetworkUri(uri)) androidx.media3.exoplayer.SeekParameters.DEFAULT else androidx.media3.exoplayer.SeekParameters.CLOSEST_SYNC

    /** Network streams start once this much is buffered: a quick first frame. */
    const val START_AFTER_MS = 750
    /**
     * B15: after a stall, wait for this much before playing again. 3 s refilled just enough to stall again on a
     * jittery link. Four seconds give playback more room to recover while keeping the stall short.
     */
    const val RESUME_AFTER_REBUFFER_MS = 4_000

    /** Local-file buffer budget for a heap of [memoryClassMb]: ~1/6 of it, kept between 16 and 64 MB. */
    fun bufferBudgetBytes(memoryClassMb: Int): Int = (memoryClassMb / 6).coerceIn(16, 64) * 1024 * 1024

    /**
     * r37 item 23: memory budget of a network stream. ~1/5 of the heap, 24-128 MB: a 4 GB phone (256 MB heap) keeps
     * ~51 MB, a flagship (512 MB) ~102 MB, low-RAM phones and TV sticks (128-192 MB) 25-38 MB.
     */
    fun streamBudgetBytes(memoryClassMb: Int): Int = (memoryClassMb / 5).coerceIn(24, 128) * 1024 * 1024

    /**
     * r37 item 23: how far ahead a network stream may load. Far beyond any jitter: the memory budget
     * ([streamBudgetBytes]) is the real limit, so a stream loads as much ahead as memory allows.
     */
    const val STREAM_AHEAD_MS = 600_000

    /**
     * Network streams (r37 item 23): min = max, so loading never stops and waits. Before, the player loaded up to
     * 50 s, then stopped until the buffer drained under 20 s (ExoPlayer's hysteresis) — the "load, stop, buffer,
     * load again" cycle on a good network. Now it keeps loading whenever there is room under the memory budget
     * (size wins over time, so 1080p/4K never grows past it). Local files read at disk speed: 15-30 s is plenty.
     */
    fun loadControl(memoryClassMb: Int, network: Boolean, readAheadMb: Int = 0): DefaultLoadControl = DefaultLoadControl.Builder()
        .setBufferDurationsMs(
            /* minBufferMs = */ if (network) STREAM_AHEAD_MS else LOCAL_MIN_MS,
            /* maxBufferMs = */ if (network) STREAM_AHEAD_MS else LOCAL_MAX_MS,
            /* bufferForPlaybackMs = */ if (network) START_AFTER_MS else 500,
            /* bufferForPlaybackAfterRebufferMs = */ if (network) RESUME_AFTER_REBUFFER_MS else 1_000,
        )
        .setTargetBufferBytes(
            (if (network) readAheadBytes(memoryClassMb, readAheadMb) else bufferBudgetBytes(memoryClassMb)).also { lastTargetBytes = it.toLong() },
        )
        .setPrioritizeTimeOverSizeThresholds(false)
        .build()

    /**
     * r52 Q15: a network stream's memory budget with the read-ahead chosen in Settings › Player. 0 (Auto) keeps
     * [streamBudgetBytes]; a chosen size is used up to half the heap (more risks running out of memory), never under 24 MB.
     */
    fun readAheadBytes(memoryClassMb: Int, chosenMb: Int): Int =
        if (chosenMb <= 0) streamBudgetBytes(memoryClassMb) else minOf(chosenMb, memoryClassMb / 2).coerceAtLeast(24) * 1024 * 1024

    /** Read-ahead each player was built with: one built before the setting changed isn't reused ([keepsReadAhead]). */
    private val readAheadOf: MutableMap<ExoPlayer, Int> = Collections.synchronizedMap(WeakHashMap())

    fun keepsReadAhead(player: ExoPlayer): Boolean =
        dev.asfakul.yumeiro.player.PlayerSettings.readAheadMb.value.let { now -> (readAheadOf[player] ?: now) == now }

    /** The buffer size the last player was given (device tests read it). */
    @Volatile var lastTargetBytes: Long = 0
        private set

    const val LOCAL_MIN_MS = 15_000
    const val LOCAL_MAX_MS = 30_000

    /** Players that ever ran GPU effects: never reused for another video (the effect pipeline stays). */
    private val withEffects: MutableSet<ExoPlayer> = Collections.newSetFromMap(Collections.synchronizedMap(WeakHashMap()))

    /** Every `setVideoEffects` goes through here so [PlaybackSession] knows the player can't be reused. */
    fun setEffects(player: ExoPlayer, effects: List<androidx.media3.common.Effect>) {
        effectSets.incrementAndGet()
        if (effects.isNotEmpty()) withEffects += player
        lastEffects = effects
        player.setVideoEffects(effects)
    }

    /** The effect list set last (device tests read which passes the chain built). */
    @Volatile var lastEffects: List<androidx.media3.common.Effect> = emptyList()
        private set

    fun usedEffects(player: androidx.media3.common.Player): Boolean = player in withEffects

    /** A4K-3: how many times an effect list was set (each one rebuilds or re-registers the graph). */
    val effectSets = java.util.concurrent.atomic.AtomicInteger()

    /** ClearKey / key-request-parameter licences from the stream's request; anything else uses the default provider. */
    private fun drmProvider(http: RequestAwareHttpFactory, uriNow: () -> String): DrmSessionManagerProvider {
        val defaultDrm = DefaultDrmSessionManagerProvider().apply { setDrmHttpDataSourceFactory(http) }
        return DrmSessionManagerProvider { item ->
            val request = StreamRepository.requestFor(uriNow())
            if (request != null && request.drmScheme == DrmScheme.CLEARKEY && !request.clearKeys.isNullOrBlank()) {
                DefaultDrmSessionManager.Builder()
                    .setUuidAndExoMediaDrmProvider(C.CLEARKEY_UUID, FrameworkMediaDrm.DEFAULT_PROVIDER)
                    .setKeyRequestParameters(request.drmKeyRequestParameters.takeIf { it.isNotEmpty() })
                    .build(LocalMediaDrmCallback(clearKeyJson(request.clearKeys).toByteArray()))
            } else if (request != null && request.licenseWithKeyParams()) {
                // Q1 (r52): a source that asks for key-request parameters (CloudStream keyRequestParameters) gets them.
                val uuid = if (request.drmScheme == DrmScheme.WIDEVINE) C.WIDEVINE_UUID else C.CLEARKEY_UUID
                DefaultDrmSessionManager.Builder()
                    .setUuidAndExoMediaDrmProvider(uuid, FrameworkMediaDrm.DEFAULT_PROVIDER)
                    .setMultiSession(request.drmScheme == DrmScheme.WIDEVINE)
                    .setKeyRequestParameters(request.drmKeyRequestParameters)
                    .build(androidx.media3.exoplayer.drm.HttpMediaDrmCallback(request.drmLicenseUrl.orEmpty(), http).apply {
                        request.requestHeaders().forEach { (k, v) -> setKeyRequestProperty(k, v) }
                    })
            } else defaultDrm.get(item)
        }
    }

    /** r62 item 3: the one data source chain of a player (see [mediaChain]). */
    internal class MediaChain(val http: RequestAwareHttpFactory, val adFilter: AdFilterDataSource.Factory, val factory: DataSource.Factory)

    /**
     * The data sources every request of a player goes through: the HLS / DASH manifest, its media playlists,
     * segments, AES keys, init sections, subtitles and DRM licences all open through [RequestAwareHttpFactory],
     * which adds the playing video's Referer / Origin / User-Agent / Cookie / headers on each connection
     * (r62 item 3: unit-tested on manifest + segment + key, see WebsiteStreamHeadersTest).
     */
    internal fun mediaChain(appContext: Context, uriNow: () -> String): MediaChain =
        buildChain(appContext, uriNow, false)

    private fun buildChain(appContext: Context, uriNow: () -> String, trailer: Boolean): MediaChain {
        val defaultUa = Util.getUserAgent(appContext, "Yumeiro")
        // Headers are looked up on every connection so a stream resolved (or refreshed) after the
        // player was created still gets its Referer / Cookie / token headers.
        val http = RequestAwareHttpFactory(appContext, defaultUa) { StreamRepository.requestFor(uriNow()) }
        // HLS playlists pass through the ad-break filter (the mid-stream "black screen" ads).
        // r77: local files are read 64 KB at a time.
        val upstream = LocalReadAheadDataSource.Factory(DefaultDataSource.Factory(appContext, http))
        val adFilter = AdFilterDataSource.Factory {
            VideoCacheDataSource(appContext, upstream, trailer) { StreamRepository.requestFor(uriNow()) }
        }
        return MediaChain(http, adFilter, SafeSubtitleDataSource.Factory(adFilter))
    }

    /**
     * [uriNow] is the key of the video the player is playing now (headers, DRM): a player reused by
     * [dev.asfakul.yumeiro.player.PlaybackSession] for the next video looks up that video's request.
     */
    fun createPlayer(context: Context, uri: String, uriNow: () -> String = { uri }): ExoPlayer =
        buildPlayer(context, uri, uriNow, false)

    internal fun createTrailerPlayer(context: Context, uri: String): ExoPlayer =
        buildPlayer(context, uri, { uri }, true)

    private fun buildPlayer(context: Context, uri: String, uriNow: () -> String, trailer: Boolean): ExoPlayer {
        val appContext = context.applicationContext
        val chain = buildChain(appContext, uriNow, trailer)
        val http = chain.http
        val adFilter = chain.adFilter
        val dataSourceFactory: DataSource.Factory = chain.factory
        // Progressive files without a seek index (MP3/AAC/AMR streams, some TS) used to be
        // "unseekable": duration showed --:-- and every jump restarted the file at 0:00. Constant
        // bitrate seeking estimates both from the byte length, so those sources skip like any other.
        val extractors = androidx.media3.extractor.DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
            .setConstantBitrateSeekingAlwaysEnabled(true)
        // r34 item 8: no single sample of a broken file may claim hundreds of MB (SampleGuard).
        val msf = DefaultMediaSourceFactory(dataSourceFactory, SampleGuardExtractorsFactory(extractors))
            .setSubtitleParserFactory(SniffingSubtitleParserFactory())
            .setLoadErrorHandlingPolicy(dev.asfakul.yumeiro.player.StreamLoadErrorPolicy())
            .setLiveMinSpeed(0.97f)
            .setLiveMaxSpeed(1.03f)
            .setDrmSessionManagerProvider(drmProvider(http, uriNow))
        val trackSelector = DefaultTrackSelector(appContext).apply {
            setParameters(
                buildUponParameters()
                    // Let ABR switch between e.g. H.264 and HEVC variants of the same ladder.
                    .setAllowVideoMixedMimeTypeAdaptiveness(true)
                    .setAllowVideoNonSeamlessAdaptiveness(true)
                    .setExceedVideoConstraintsIfNecessary(true)
                    .setExceedRendererCapabilitiesIfNecessary(true)
            )
        }
        val builder = ExoPlayer.Builder(appContext, YumeiroRenderersFactory(appContext))
            .setMediaSourceFactory(msf as MediaSource.Factory)
            .setTrackSelector(trackSelector)
            .setBandwidthMeter(DefaultBandwidthMeter.getSingletonInstance(appContext))
            .setHandleAudioBecomingNoisy(true)
            // Request audio focus so music pauses while a video plays (and vice versa).
            .setAudioAttributes(
                androidx.media3.common.AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                /* handleAudioFocus = */ true
            )
        // Hold a CPU wake lock (+ Wi-Fi lock for network streams) while playing or buffering, so
        // Doze/screen-off never starves the decoder. The screen itself is kept on by the player UI.
        builder.setWakeMode(if (isNetworkUri(uri)) C.WAKE_MODE_NETWORK else C.WAKE_MODE_LOCAL)
        // r34 item 8: every player gets a heap-capped buffer. Local files used ExoPlayer's default (up to ~145 MB of
        // video + audio for a 50 s buffer) on any phone; with a 512 MB heap and a big sample that was the OOM. The
        // player can be reused for the next video (PlaybackSession), so the cap can't depend on this first uri.
        val memoryClass = (appContext.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager)?.memoryClass ?: 192
        dev.asfakul.yumeiro.player.PlayerSettings.init(appContext)
        builder.setLoadControl(StarvationSafeLoadControl(loadControl(memoryClass, isNetworkUri(uri), dev.asfakul.yumeiro.player.PlayerSettings.readAheadMb.value)))
        val readAhead = dev.asfakul.yumeiro.player.PlayerSettings.readAheadMb.value
        return builder.build().also { factories[it] = msf; adFilters[it] = adFilter; readAheadOf[it] = readAhead }
    }

    /**
     * Loads [uri] into [player] with its subtitles and, when the source provides separate audio
     * tracks, merges them with the video so the picture plays with sound.
     */
    fun setMedia(
        target: androidx.media3.common.Player,
        uri: String,
        subtitles: List<MediaItem.SubtitleConfiguration> = emptyList(),
        title: String? = null,
        startPositionMs: Long = C.TIME_UNSET,
    ) {
        val item = buildMediaItem(uri, subtitles, title)
        // r65: the second engine (libmpv) takes the plain item; it reads the separate audio tracks and the headers
        // from the same StreamRequest itself (MpvOptions.loadOptions).
        val player = target as? ExoPlayer ?: run {
            if (startPositionMs == C.TIME_UNSET) target.setMediaItem(item) else target.setMediaItem(item, startPositionMs)
            return
        }
        player.setSeekParameters(seekParametersFor(uri))
        val audio = StreamRepository.requestFor(uri)?.audioTracks.orEmpty()
        // Separate audio files must stay in step with the video: no per-playlist ad cutting.
        adFilters[player]?.disabled = audio.isNotEmpty()
        val factory = factories[player]
        if (audio.isEmpty() || factory == null) {
            if (startPositionMs == C.TIME_UNSET) player.setMediaItem(item) else player.setMediaItem(item, startPositionMs)
            return
        }
        val sources = buildList {
            add(factory.createMediaSource(item))
            audio.forEach { a ->
                val b = MediaItem.Builder().setUri(Uri.parse(a.url))
                detectFormat(a.url).mimeType?.let { b.setMimeType(it) }
                add(factory.createMediaSource(b.build()))
            }
        }
        player.setMediaSource(MergingMediaSource(/* adjustPeriodTimeOffsets = */ true, *sources.toTypedArray()), startPositionMs)
    }

    fun buildMediaItem(
        uri: String,
        subtitles: List<MediaItem.SubtitleConfiguration> = emptyList(),
        title: String? = null,
    ): MediaItem {
        val request = StreamRepository.requestFor(uri)
        // A link resolved from a page / redirect plays from its resolved URL but stays keyed by the original.
        subtitles.forEach { SafeSubtitleDataSource.register(it.uri) }
        // R29 (seek): a device file that had no seek index plays from its indexed copy (SeekRepair). It is an MP4
        // now, so the original's MIME hint (e.g. video/mp2t) must not come along.
        dev.asfakul.yumeiro.player.SeekRepair.redirectFor(uri)?.let { fixed ->
            val b = MediaItem.Builder().setUri(Uri.fromFile(java.io.File(fixed))).setSubtitleConfigurations(subtitles)
            if (!title.isNullOrBlank()) b.setMediaMetadata(androidx.media3.common.MediaMetadata.Builder().setTitle(title).setDisplayTitle(title).build())
            return b.build()
        }
        val builder = MediaItem.Builder().setUri(Uri.parse(request?.url ?: uri)).setSubtitleConfigurations(subtitles)
        if (isNetworkUri(request?.url ?: uri)) {
            // Applies only when the stream turns out to be live: keep close to the edge, adjust gently.
            builder.setLiveConfiguration(
                MediaItem.LiveConfiguration.Builder().setMinPlaybackSpeed(0.97f).setMaxPlaybackSpeed(1.03f).build()
            )
        }
        // Title shown in the media notification / lock screen during background play.
        if (!title.isNullOrBlank()) {
            builder.setMediaMetadata(
                androidx.media3.common.MediaMetadata.Builder().setTitle(title).setDisplayTitle(title).build()
            )
        }
        if (request != null) {
            request.resolvedFormat().mimeType?.let { builder.setMimeType(it) }
            when (request.drmScheme) {
                DrmScheme.WIDEVINE -> request.drmLicenseUrl?.let { license ->
                    builder.setDrmConfiguration(
                        MediaItem.DrmConfiguration.Builder(C.WIDEVINE_UUID)
                            .setLicenseUri(license)
                            .setLicenseRequestHeaders(request.requestHeaders())
                            .build(),
                    )
                }
                DrmScheme.CLEARKEY -> if (request.clearKeys.isNullOrBlank()) request.drmLicenseUrl?.let { license ->
                    builder.setDrmConfiguration(
                        MediaItem.DrmConfiguration.Builder(C.CLEARKEY_UUID).setLicenseUri(license)
                            .setLicenseRequestHeaders(request.requestHeaders()).build(),
                    )
                } else {
                    builder.setDrmConfiguration(MediaItem.DrmConfiguration.Builder(C.CLEARKEY_UUID).build())
                }
                DrmScheme.NONE -> Unit
            }
        }
        return builder.build()
    }

    /** "kid:key" hex pairs → ClearKey JSON Web Key set. */
    internal fun clearKeyJson(pairs: String): String {
        val keys = JSONArray()
        pairs.split(',', '\n', ';', ' ').map { it.trim() }.filter { it.contains(':') }.forEach { pair ->
            val (kid, key) = pair.split(':', limit = 2).map { it.trim() }
            keys.put(JSONObject().put("kty", "oct").put("kid", hexToB64Url(kid)).put("k", hexToB64Url(key)))
        }
        return JSONObject().put("keys", keys).put("type", "temporary").toString()
    }

    private fun hexToB64Url(hex: String): String {
        val clean = hex.replace("-", "")
        val bytes = ByteArray(clean.length / 2) { clean.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    }
}

@OptIn(UnstableApi::class)
internal object VideoDiskCache {
    private const val TAG = "VideoDiskCache"
    internal const val PRIVATE_DIR = "ym_video_cache"
    private const val MAX_BYTES = 256L * 1024 * 1024
    private const val TRAILERS = "trailers"
    private const val TRAILER_BYTES = 64L * 1024 * 1024
    private val openCaches = mutableMapOf<File, SimpleCache>()

    private fun customDir(context: Context, trailer: Boolean = false): File? =
        runCatching { StorageRoot.folderFile(context, if (trailer) "cache/trailers" else "cache/${StorageRoot.CACHE_VIDEO}") }
            .getOrNull()?.takeIf { it.isDirectory && it.canWrite() }

    @Synchronized
    fun get(context: Context, trailer: Boolean = false): SimpleCache? {
        val fallback = File(context.cacheDir, if (trailer) TRAILERS else PRIVATE_DIR)
        return customDir(context, trailer)?.let { open(context, it) } ?: open(context, fallback)
    }

    private fun open(context: Context, dir: File): SimpleCache? {
        openCaches[dir]?.let { return it }
        return runCatching {
            val cache = SimpleCache(dir, LeastRecentlyUsedCacheEvictor(if (dir.name == TRAILERS) TRAILER_BYTES else MAX_BYTES), StandaloneDatabaseProvider(context))
            try {
                cache.checkInitialization()
            } catch (error: Exception) {
                cache.release()
                throw error
            }
            cache.also { openCaches[dir] = it }
        }.onFailure { Log.w(TAG, "Couldn't open video cache", it) }.getOrNull()
    }

    @Synchronized
    fun clear(context: Context): Long {
        val folders = openCaches.keys + listOfNotNull(File(context.cacheDir, PRIVATE_DIR), customDir(context),
            File(context.cacheDir, TRAILERS), customDir(context, true))
        return folders.sumOf { dir ->
            val cache = openCaches[dir]
            if (cache != null) {
                val before = cache.cacheSpace
                cache.keys.forEach { cache.removeResource(it) }
                (before - cache.cacheSpace).coerceAtLeast(0L)
            } else if (dir.isDirectory) {
                val before = dir.walkTopDown().filter(File::isFile).sumOf(File::length)
                SimpleCache.delete(dir, StandaloneDatabaseProvider(context))
                before - dir.walkTopDown().filter(File::isFile).sumOf(File::length)
            } else {
                0L
            }
        }
    }
}

@OptIn(UnstableApi::class)
private class VideoCacheDataSource(
    private val context: Context,
    private val upstream: DataSource.Factory,
    private val trailer: Boolean,
    private val request: () -> StreamRequest?,
) : DataSource {
    private val listeners = mutableListOf<TransferListener>()
    private var delegate: DataSource? = null

    override fun addTransferListener(transferListener: TransferListener) {
        listeners += transferListener
        delegate?.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        val path = dataSpec.uri.lastPathSegment.orEmpty()
        val extension = path.substringAfterLast('.', "").lowercase()
        // Playlists, live segments and local files must always use their normal upstream.
        val useCache = dataSpec.uri.scheme in setOf("http", "https") &&
            !isLoopbackUrl(dataSpec.uri.toString()) && dataSpec.httpMethod == DataSpec.HTTP_METHOD_GET &&
            (extension in videoExtensions || (trailer && dataSpec.uri.getQueryParameter("itag") != null))
        val cache = if (useCache) VideoDiskCache.get(context, trailer) else null
        val source = if (cache == null) upstream.createDataSource() else CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(upstream)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
            .setCacheKeyFactory { spec ->
                val stream = request()
                val headers = stream?.requestHeaders().orEmpty() + stream?.headersFor(spec.uri.toString()).orEmpty() +
                    spec.httpRequestHeaders
                val identity = buildString {
                    val track = if (trailer) spec.uri.getQueryParameter("itag") else null
                    val page = stream?.pageUrl
                    if (trailer && !page.isNullOrBlank() && track != null) {
                        appendLine("$page|$track|" + spec.uri.getQueryParameter("lmt") + "|" + spec.uri.getQueryParameter("range"))
                    } else appendLine(spec.key ?: spec.uri.toString())
                    appendLine(stream?.userAgent.orEmpty())
                    headers.toSortedMap().forEach { (name, value) -> appendLine("$name: $value") }
                }
                MessageDigest.getInstance("SHA-256").digest(identity.toByteArray())
                    .joinToString("") { "%02x".format(it) }
            }
            .createDataSource()
        delegate = source
        listeners.forEach(source::addTransferListener)
        return source.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        checkNotNull(delegate).read(buffer, offset, length)

    override fun getUri(): Uri? = delegate?.uri

    override fun getResponseHeaders(): Map<String, List<String>> = delegate?.responseHeaders.orEmpty()

    override fun close() {
        val source = delegate
        delegate = null
        source?.close()
    }

    private companion object {
        val videoExtensions = setOf("mp4", "m4v", "mkv", "webm", "mov", "avi")
    }
}

/** R35 item 6: the app's own loopback streams get their own client ([NetworkClient.loopback]); the rest the shared one. */
internal fun baseClientFor(url: String?, context: Context?): okhttp3.OkHttpClient =
    if (url != null && isLoopbackUrl(url)) NetworkClient.loopback() else NetworkClient.forTransfer(context)

/** A link to this phone's own loopback server (plain Java parsing; works off the main thread and in tests). */
fun isLoopbackUrl(url: String): Boolean = runCatching { java.net.URI(url).host?.trim('[', ']')?.lowercase() }.getOrNull()
    .let { h -> h == "127.0.0.1" || h == "localhost" || h == "::1" }

/**
 * HTTP data source factory backed by the shared OkHttp client (smart DNS fallback, redirects incl.
 * cross-protocol, session cookies). Per-stream User-Agent and headers are read at connection time.
 */
@OptIn(UnstableApi::class)
class RequestAwareHttpFactory(
    private val context: Context,
    private val defaultUserAgent: String,
    private val request: () -> StreamRequest?,
) : HttpDataSource.Factory {
    private val extra = HttpDataSource.RequestProperties()

    override fun createDataSource(): HttpDataSource {
        val r = request()
        val client = StreamInterceptors.clientFor(r?.url, baseClientFor(r?.url, context))
        val delegate = OkHttpDataSource.Factory(client)
            .setUserAgent(r?.userAgent ?: defaultUserAgent)
            .setDefaultRequestProperties(extra.snapshot + (r?.requestHeaders() ?: emptyMap()))
            .createDataSource()
        val base = if (r == null || (r.subtitles.none { it.headers.isNotEmpty() } && r.audioTracks.none { it.headers.isNotEmpty() })) delegate
        else PerUrlHeadersDataSource(delegate) { uri -> r.headersFor(uri) }
        return SizeProbeDataSource(base, r?.url)
    }

    override fun setDefaultRequestProperties(defaultRequestProperties: Map<String, String>): HttpDataSource.Factory {
        extra.clearAndSet(defaultRequestProperties); return this
    }
}

/**
 * Round 12: reads the real file size from the response of the video's own URL (progressive MP4 /
 * MKV links from extensions), so "Video details" and the facts under the player stop saying 0.
 * Costs nothing: the headers are already there. Only the main URL counts, never subtitles,
 * audio tracks, playlists or segments.
 */
@OptIn(UnstableApi::class)
internal class SizeProbeDataSource(private val delegate: HttpDataSource, private val resolvedUrl: String? = null) : HttpDataSource by delegate {
    override fun open(dataSpec: DataSpec): Long {
        val n = delegate.open(dataSpec)
        runCatching {
            val snap = dev.asfakul.yumeiro.player.PlaybackDiagnostics.state.value
            val u = dataSpec.uri.toString()
            if (snap.sizeBytes <= 0 && snap.uri.isNotBlank() && (u == snap.uri || u == resolvedUrl)) {
                val total = dev.asfakul.yumeiro.player.PlaybackFacts.totalSizeFromHeaders(delegate.responseHeaders, dataSpec.position == 0L)
                if (total > 0) dev.asfakul.yumeiro.player.PlaybackDiagnostics.update { if (it.uri == snap.uri && it.sizeBytes <= 0) it.copy(sizeBytes = total) else it }
            }
        }
        return n
    }
    override fun addTransferListener(transferListener: TransferListener) = delegate.addTransferListener(transferListener)
}

/** Sends a subtitle's / audio track's own headers (they can differ from the video's). */
@OptIn(UnstableApi::class)
internal class PerUrlHeadersDataSource(
    private val delegate: HttpDataSource,
    private val headersFor: (String) -> Map<String, String>?,
) : HttpDataSource by delegate {
    override fun open(dataSpec: DataSpec): Long {
        val own = headersFor(dataSpec.uri.toString())
        return delegate.open(if (own.isNullOrEmpty()) dataSpec else dataSpec.withAdditionalHeaders(own))
    }
    override fun addTransferListener(transferListener: TransferListener) = delegate.addTransferListener(transferListener)
}

/** Q1 (r52): a DRM stream with a license server whose source asked for key-request parameters. */
private fun StreamRequest.licenseWithKeyParams(): Boolean =
    drmScheme != DrmScheme.NONE && drmKeyRequestParameters.isNotEmpty() && !drmLicenseUrl.isNullOrBlank()
