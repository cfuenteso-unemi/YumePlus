/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.youtube

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.okhttp.OkHttpDataSource
import dev.asfakul.yumeiro.network.NetworkClient

/**
 * Music-player data source that understands `mtyt://v/<videoId>` (YouTube Music tracks).
 *
 * The stream URL is resolved lazily on ExoPlayer's loader thread — right when the track starts —
 * so queued songs never hold expired links (the ArchiveTune / AuraMusic approach). If googlevideo
 * answers 403 (expired / client-bound URL), the link is re-extracted once and the read retried
 * transparently. Every other scheme (content://, file://, http) goes to the normal data source.
 */
@OptIn(UnstableApi::class)
class YouTubeAudioDataSource private constructor(
    private val context: Context,
    private val upstream: DataSource,
) : DataSource {

    private var opened: DataSource? = null

    override fun addTransferListener(transferListener: TransferListener) = upstream.addTransferListener(transferListener)

    override fun open(dataSpec: DataSpec): Long {
        val id = videoIdOf(dataSpec.uri) ?: return upstream.open(dataSpec).also { opened = upstream }
        // r37 item 18: a downloaded song plays from its saved copy (works offline); a removed copy streams.
        dev.asfakul.yumeiro.online.download.OnlineDownloads.savedSongUri(context, id)?.let { local ->
            try {
                return upstream.open(dataSpec.buildUpon().setUri(local).build()).also { opened = upstream }
            } catch (e: java.io.IOException) {
                runCatching { upstream.close() }
            }
        }
        YouTube.init(context)
        return try {
            openResolved(dataSpec, id, force = false)
        } catch (e: HttpDataSource.InvalidResponseCodeException) {
            if (e.responseCode !in RETRY_CODES) throw e
            runCatching { upstream.close() }
            openResolved(dataSpec, id, force = true) // fresh URL, once
        }
    }

    private fun openResolved(spec: DataSpec, id: String, force: Boolean): Long {
        // r34 item 10: YouTube page / extraction failures are not IOExceptions, so the player treated them as a
        // crash-like "unexpected" error and never retried. Raised as a network-class error they get the player's
        // normal retries and then the music recovery (fresh link, then next song).
        val (url, headers) = try {
            YouTubeStreams.audioBlocking(id, force)
        } catch (e: java.io.IOException) {
            throw e
        } catch (e: Exception) {
            throw HttpDataSource.HttpDataSourceException(
                e.message ?: "YouTube did not give a stream", java.io.IOException(e), spec,
                androidx.media3.common.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, HttpDataSource.HttpDataSourceException.TYPE_OPEN,
            )
        }
        val resolved = spec.buildUpon()
            .setUri(Uri.parse(url))
            .setHttpRequestHeaders(spec.httpRequestHeaders + headers)
            .build()
        opened = upstream
        return upstream.open(resolved)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int = (opened ?: upstream).read(buffer, offset, length)

    override fun getUri(): Uri? = (opened ?: upstream).uri

    override fun getResponseHeaders(): Map<String, List<String>> = (opened ?: upstream).responseHeaders

    override fun close() {
        try { (opened ?: upstream).close() } finally { opened = null }
    }

    class Factory(private val context: Context) : DataSource.Factory {
        private val upstream: DataSource.Factory by lazy {
            DefaultDataSource.Factory(
                context.applicationContext,
                OkHttpDataSource.Factory(NetworkClient.forTransfer(context.applicationContext)).setUserAgent(NewPipeDownloader.USER_AGENT),
            )
        }

        override fun createDataSource(): DataSource = CachingRouter(context.applicationContext, direct())

        /** The stream-resolving source without the song cache (the background fill writes the cache itself). */
        fun direct(): YouTubeAudioDataSource = YouTubeAudioDataSource(context.applicationContext, upstream.createDataSource())
    }

    /**
     * r48 item 15: streamed songs go through [dev.asfakul.yumeiro.youtube.music.SongCache] (a song played once plays
     * again offline). Downloaded songs and every other scheme skip the cache.
     */
    private class CachingRouter(private val context: Context, private val direct: YouTubeAudioDataSource) : DataSource {
        private val cached: DataSource by lazy { dev.asfakul.yumeiro.youtube.music.SongCache.dataSource(context, direct) }
        private var opened: DataSource? = null
        private var openedId: String? = null
        override fun addTransferListener(transferListener: TransferListener) { direct.addTransferListener(transferListener) }
        override fun open(dataSpec: DataSpec): Long {
            val id = videoIdOf(dataSpec.uri)
            // 22-Dec item 17: "Cache played songs for offline" off = stream only. A cached play restarts its 15 days.
            val useCache = id != null && dev.asfakul.yumeiro.youtube.music.SongCache.isEnabled(context) &&
                dev.asfakul.yumeiro.online.download.OnlineDownloads.savedSongUri(context, id) == null &&
                runCatching { dev.asfakul.yumeiro.youtube.music.SongCache.get(context) }.isSuccess
            val src = if (useCache) cached else direct
            opened = src; openedId = id.takeIf { useCache }
            if (useCache && dataSpec.position == 0L) dev.asfakul.yumeiro.youtube.music.SongCache.touch(context, id!!)
            return src.open(dataSpec)
        }
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int = (opened ?: direct).read(buffer, offset, length)
        override fun getUri(): Uri? = (opened ?: direct).uri
        override fun getResponseHeaders(): Map<String, List<String>> = (opened ?: direct).responseHeaders
        override fun close() {
            val id = openedId
            try { (opened ?: direct).close() } finally {
                opened = null; openedId = null
                if (id != null && runCatching { dev.asfakul.yumeiro.youtube.music.SongCache.isComplete(context, id) }.getOrDefault(false)) {
                    dev.asfakul.yumeiro.youtube.music.SongCache.notifyChanged()
                }
            }
        }
    }

    companion object {
        const val SCHEME = "mtyt"
        private val RETRY_CODES = setOf(401, 403, 404, 410)

        /** `mtyt://v/<id>` — the id lives in the path so its case is never normalised. */
        fun uriFor(videoId: String): String = "$SCHEME://v/$videoId"

        fun videoIdOf(uri: Uri?): String? = uri?.takeIf { it.scheme == SCHEME }?.lastPathSegment?.takeIf { it.isNotBlank() }
    }
}
