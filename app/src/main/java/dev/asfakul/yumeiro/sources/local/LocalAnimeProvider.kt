/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.local

import android.content.Context
import android.net.Uri
import com.lagradost.cloudstream3.DubStatus
import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageData
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.SearchResponseList
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.addEpisodes
import com.lagradost.cloudstream3.newAnimeLoadResponse
import com.lagradost.cloudstream3.newAnimeSearchResponse
import com.lagradost.cloudstream3.newEpisode
import com.lagradost.cloudstream3.newHomePageResponse
import com.lagradost.cloudstream3.newSearchResponseList
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.newExtractorLink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class LocalAnimeProvider(
    private val context: Context,
    private val tree: Uri,
    private val sourceRoot: Uri = tree,
) : MainAPI() {
    override var name = SOURCE
    override var mainUrl = "content://yumeiro.local"
    override var lang = "other"
    override val hasMainPage = true
    override val supportedTypes = setOf(TvType.Anime)
    override val mainPage = listOf(MainPageData(PAGE_NAME, PAGE_DATA))

    init {
        sourcePlugin = "yumeiro-local:anime"
    }

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse = withContext(Dispatchers.IO) {
        if (page > 1) return@withContext newHomePageResponse(request.name, emptyList(), false)
        val entries = LocalTree.children(context, tree, sourceRoot)
            .filter { it.directory && !it.name.startsWith('.') && LocalTree.videos(context, tree, it.uri).isNotEmpty() }
            .sortedByDescending { it.modified }
        newHomePageResponse(request.name, entries.map(::searchResponse), false)
    }

    override suspend fun search(query: String, page: Int): SearchResponseList = withContext(Dispatchers.IO) {
        if (page > 1) return@withContext newSearchResponseList(emptyList(), false)
        val q = query.trim()
        val entries = LocalTree.children(context, tree, sourceRoot)
            .filter {
                it.directory && !it.name.startsWith('.') && it.name.contains(q, ignoreCase = true) &&
                    LocalTree.videos(context, tree, it.uri).isNotEmpty()
            }
            .sortedWith { a, b -> LocalTree.compareNames(a.name, b.name) }
        newSearchResponseList(entries.map(::searchResponse), false)
    }

    override suspend fun search(query: String): List<SearchResponse> = search(query, 1).items

    override suspend fun load(url: String): LoadResponse = withContext(Dispatchers.IO) {
        val title = LocalTree.find(context, tree, Uri.parse(url))
        require(title.directory) { "Este elemento local no es una carpeta de anime." }
        val files = LocalTree.videos(context, tree, title.uri)
        require(files.isNotEmpty()) { "No se encontraron episodios de vídeo en esta carpeta." }
        val episodes = files.mapIndexed { index, file ->
            newEpisode(file.uri.toString(), {
                name = LocalMediaRules.withoutExtension(file.name)
                episode = index + 1
            }, fix = false)
        }
        newAnimeLoadResponse(title.name, url, TvType.Anime) {
            posterUrl = cover(title.uri)
            plot = "Archivos locales de esta carpeta."
            addEpisodes(DubStatus.None, episodes)
        }
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit,
    ): Boolean {
        val uri = Uri.parse(data)
        require(uri.scheme == "content") { "La ruta del episodio local no es válida." }
        callback(newExtractorLink(name, "Local · ${data.substringAfterLast('/').take(80)}", data, ExtractorLinkType.VIDEO))
        return true
    }

    private fun searchResponse(entry: LocalTree.Entry): SearchResponse =
        newAnimeSearchResponse(entry.name, entry.uri.toString(), TvType.Anime, fix = false) {
            posterUrl = cover(entry.uri)
        }

    private fun cover(title: Uri): String? =
        LocalTree.images(context, tree, title).firstOrNull()?.uri?.toString()

    companion object {
        const val SOURCE = "Anime local"
        const val PAGE_NAME = "Local"
        const val PAGE_DATA = "local"
    }
}
