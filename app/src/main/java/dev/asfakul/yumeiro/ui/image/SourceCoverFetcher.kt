/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.image

import coil.ImageLoader
import coil.annotation.ExperimentalCoilApi
import coil.decode.DataSource
import coil.decode.ImageSource
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.fetch.SourceResult
import coil.request.Options
import okio.Buffer

/**
 * forkbycarl COVER-3: a cover that failed is asked again after a title refresh or after the WebView closes (new
 * cookies): its request didn't change (same address), so it was never tried again before.
 */
object CoverRetry {
    private val _gen = kotlinx.coroutines.flow.MutableStateFlow(0)
    val gen: kotlinx.coroutines.flow.StateFlow<Int> = _gen
    fun bump() { _gen.value = _gen.value + 1 }

    private val seen: MutableSet<String> = java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap())
    fun report(context: android.content.Context, url: String, e: Throwable) {
        if (!seen.add(url)) return
        dev.asfakul.yumeiro.fork.UpdateLog.line(context, dev.asfakul.yumeiro.fork.UpdateLog.MANGA,
            "PORTADA (no se mostró) · $url · ${e.javaClass.simpleName}: ${e.message ?: ""}")
    }
}

/** forkbycarl COVER-1: a manga cover to load through its source's own client ([dev.asfakul.yumeiro.sources.manga.MangaProvider.coverBytes]). */
data class SourceCover(val providerId: String, val url: String)

/**
 * forkbycarl COVER-1: like Mihon / Chimahon's MangaCoverFetcher, the cover is downloaded with the extension's OkHttp
 * client (its headers, cookies and Cloudflare / rate-limit interceptors). The app's picture client has none of that, so
 * covers of sites like NHentai stayed blank in Yumeiro while Chimahon showed them. Kept in the app's image disk cache.
 */
@OptIn(ExperimentalCoilApi::class)
class SourceCoverFetcher(private val data: SourceCover, private val options: Options, private val loader: ImageLoader) : Fetcher {
    override suspend fun fetch(): FetchResult {
        val key = options.diskCacheKey ?: data.url
        val disk = loader.diskCache
        disk?.openSnapshot(key)?.let { snap ->
            return SourceResult(ImageSource(snap.data, disk.fileSystem, key, snap), null, DataSource.DISK)
        }
        val provider = dev.asfakul.yumeiro.sources.SourceHub.manga(data.providerId)
        val img = try {
            provider?.coverBytes(data.url) ?: error(if (provider == null) "la fuente no está cargada" else "la fuente no tiene cliente propio")
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) {
            val original = data.url.takeIf { e.message?.contains("HTTP 404") == true && "/wp-content/uploads/" in it }
                ?.replace(wordPressThumbnail, "")
                ?.takeIf { it != data.url }
            original?.let { url ->
                try {
                    provider?.coverBytes(url)
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    plain(provider, url)
                }
            } ?: plain(provider, data.url) ?: throw e
        }
        if (disk != null) runCatching {
            disk.openEditor(key)?.let { ed ->
                try {
                    disk.fileSystem.write(ed.data) { write(img.bytes) }
                    ed.commitAndOpenSnapshot()?.let { snap -> return SourceResult(ImageSource(snap.data, disk.fileSystem, key, snap), img.mime, DataSource.NETWORK) }
                } catch (e: Exception) { runCatching { ed.abort() }; throw e }
            }
        }
        return SourceResult(ImageSource(Buffer().write(img.bytes), options.context), img.mime, DataSource.NETWORK)
    }

    private fun plain(provider: dev.asfakul.yumeiro.sources.manga.MangaProvider?, address: String): dev.asfakul.yumeiro.sources.manga.MangaImage? = runCatching {
        val url = if (address.startsWith("//")) "https:" + address else address
        if (!url.startsWith("http", true)) return null
        val req = okhttp3.Request.Builder().url(url).apply { provider?.coverHeaders()?.forEach { (k, v) -> runCatching { header(k, v) } } }.build()
        ImageHttp.client(options.context).newCall(req).execute().use { r ->
            if (!r.isSuccessful) error("HTTP ${r.code}")
            dev.asfakul.yumeiro.sources.manga.MangaImage(r.body.bytes(), r.body.contentType()?.toString())
        }
    }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.getOrNull()

    companion object {
        private val wordPressThumbnail = Regex("""-\d+x\d+(?=\.(?:jpe?g|png|webp)(?:[?#]|$))""", RegexOption.IGNORE_CASE)
    }

    object Factory : Fetcher.Factory<SourceCover> {
        override fun create(data: SourceCover, options: Options, imageLoader: ImageLoader): Fetcher = SourceCoverFetcher(data, options, imageLoader)
    }
}
