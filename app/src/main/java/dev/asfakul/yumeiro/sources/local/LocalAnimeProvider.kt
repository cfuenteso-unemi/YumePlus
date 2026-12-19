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
import org.json.JSONArray
import java.io.IOException
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Locale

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
            .filter { it.directory && !it.name.startsWith('.') && episodeFolders(it.uri).isNotEmpty() }
            .sortedByDescending { it.modified }
        newHomePageResponse(request.name, entries.map(::searchResponse), false)
    }

    override suspend fun search(query: String, page: Int): SearchResponseList = withContext(Dispatchers.IO) {
        if (page > 1) return@withContext newSearchResponseList(emptyList(), false)
        val q = query.trim()
        val entries = LocalTree.children(context, tree, sourceRoot)
            .filter {
                it.directory && !it.name.startsWith('.') && it.name.contains(q, ignoreCase = true) &&
                    episodeFolders(it.uri).isNotEmpty()
            }
            .sortedWith { a, b -> LocalTree.compareNames(a.name, b.name) }
        newSearchResponseList(entries.map(::searchResponse), false)
    }

    override suspend fun search(query: String): List<SearchResponse> = search(query, 1).items

    override suspend fun load(url: String): LoadResponse = withContext(Dispatchers.IO) {
        val title = LocalTree.find(context, tree, Uri.parse(url))
        require(title.directory) { "Este elemento local no es una carpeta de anime." }
        val folders = episodeFolders(title.uri)
        require(folders.isNotEmpty()) { "No se encontraron episodios de vídeo en esta carpeta." }
        val episodes = folders.flatMap { folder ->
            val metadata = episodeMetadata(folder.uri)
            folder.videos.mapIndexed { index, file ->
                val filename = LocalMediaRules.withoutExtension(file.name)
                val number = episodeNumber(filename, title.name)
                val details = number?.let { n -> metadata.entries.firstOrNull { kotlin.math.abs(it.key - n) < 0.0001 }?.value }
                newEpisode(file.uri.toString(), {
                    name = details?.text("name") ?: filename
                    episode = number?.takeIf { (folder.season != null || details != null) && it % 1.0 == 0.0 }
                        ?.toInt() ?: (index + 1)
                    season = folder.season
                    description = details?.text("summary")
                    date = details?.text("date_upload")?.let(::parseEpisodeDate) ?: file.modified
                }, fix = false)
            }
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

    private data class EpisodeFolder(val uri: Uri, val season: Int?, val videos: List<LocalTree.Entry>)

    private fun episodeFolders(title: Uri): List<EpisodeFolder> = buildList {
        val direct = LocalTree.videos(context, tree, title)
        if (direct.isNotEmpty()) add(EpisodeFolder(title, null, direct))
        val folders = LocalTree.children(context, tree, title)
            .filter { it.directory && !it.name.startsWith('.') }
            .sortedWith { a, b -> LocalTree.compareNames(a.name, b.name) }
        val used = mutableSetOf<Int>()
        var next = 1
        for (folder in folders) {
            val videos = LocalTree.videos(context, tree, folder.uri)
            if (videos.isEmpty()) continue
            val explicit = SEASON_NUMBER.find(folder.name)?.groupValues?.get(1)?.toIntOrNull()
            val season = explicit?.takeIf(used::add) ?: run {
                while (!used.add(next)) next++
                next++
            }
            add(EpisodeFolder(folder.uri, season, videos))
        }
    }

    private fun episodeMetadata(folder: Uri): Map<Double, org.json.JSONObject> {
        val file = LocalTree.children(context, tree, folder).firstOrNull { !it.directory && it.name == "episodes.json" }
            ?: return emptyMap()
        return try {
            val data = context.contentResolver.openInputStream(file.uri)?.bufferedReader(Charsets.UTF_8)
                ?.use { reader ->
                    val data = StringBuilder()
                    val buffer = CharArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        val count = reader.read(buffer)
                        if (count < 0) break
                        if (data.length + count > MAX_EPISODE_METADATA_CHARS) return emptyMap()
                        data.appendRange(buffer, 0, count)
                    }
                    data.toString()
                } ?: return emptyMap()
            val episodes = JSONArray(data)
            buildMap {
                for (index in 0 until episodes.length()) {
                    val entry = episodes.optJSONObject(index) ?: continue
                    val number = entry.optDouble("episode_number")
                    if (number.isFinite() && number !in this) put(number, entry)
                }
            }
        } catch (_: IOException) {
            emptyMap()
        } catch (_: org.json.JSONException) {
            emptyMap()
        } catch (_: SecurityException) {
            emptyMap()
        }
    }

    private fun org.json.JSONObject.text(key: String): String? =
        if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

    private fun parseEpisodeDate(date: String): Long? =
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.getDefault()).apply { isLenient = false }
            .parse(date, ParsePosition(0))?.time

    private fun episodeNumber(filename: String, title: String): Double? {
        val suffix = if (filename.startsWith(title, ignoreCase = true)) filename.drop(title.length) else filename
        val match = EPISODE_MARKER.find(suffix) ?: EPISODE_SUFFIX.find(suffix)
        return match?.groupValues?.get(1)?.toDoubleOrNull()
    }

    private fun searchResponse(entry: LocalTree.Entry): SearchResponse =
        newAnimeSearchResponse(entry.name, entry.uri.toString(), TvType.Anime, fix = false) {
            posterUrl = cover(entry.uri)
        }

    private fun cover(title: Uri): String? =
        LocalTree.images(context, tree, title).firstOrNull()?.uri?.toString()

    companion object {
        private const val MAX_EPISODE_METADATA_CHARS = 1024 * 1024
        private val SEASON_NUMBER = Regex("""(?i)(?:^|\b)(?:(?:season|temporada|s)\s*)?(\d+)(?:\b|$)""")
        private val EPISODE_MARKER = Regex("""(?i)(?:S\d+E|\b(?:episode|episodio|ep|e)\s*[-._ ]?)(\d+(?:\.\d+)?)""")
        private val EPISODE_SUFFIX = Regex("""(?:^|[\s_-])(\d+(?:\.\d+)?)(?=$|[\s_\[(-])""")
        const val SOURCE = "Anime local"
        const val PAGE_NAME = "Local"
        const val PAGE_DATA = "local"
    }
}
