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
        val provider = dev.asfakul.yumeiro.sources.SourceHub.manga(data.providerId) ?: error("Source not loaded")
        val img = provider.coverBytes(data.url) ?: error("No source client")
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

    object Factory : Fetcher.Factory<SourceCover> {
        override fun create(data: SourceCover, options: Options, imageLoader: ImageLoader): Fetcher = SourceCoverFetcher(data, options, imageLoader)
    }
}
