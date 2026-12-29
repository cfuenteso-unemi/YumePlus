/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.online

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.fork.ExploreSavedFeeds
import dev.asfakul.yumeiro.fork.ExploreFeedSource
import dev.asfakul.yumeiro.fork.ExploreSavedQuery
import dev.asfakul.yumeiro.fork.ExploreLatestFeedCache
import dev.asfakul.yumeiro.fork.ExploreLatestItems
import dev.asfakul.yumeiro.online.OnlineErrors
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.online.OnlineSettings
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.manga.MangaItem
import dev.asfakul.yumeiro.sources.manga.MangaProvider
import dev.asfakul.yumeiro.sources.novel.NovelItem
import dev.asfakul.yumeiro.sources.novel.NovelSources
import dev.asfakul.yumeiro.ui.components.Icon
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import dev.asfakul.yumeiro.ui.theme.yuRound
import com.lagradost.cloudstream3.MainAPI
import dev.asfakul.yumeiro.online.ExtensionManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private sealed interface SavedFeedResult {
    data object Loading : SavedFeedResult
    data class Video(val items: List<OnlineItem>) : SavedFeedResult
    data class Manga(val items: List<MangaItem>) : SavedFeedResult
    data class Novel(val items: List<NovelItem>) : SavedFeedResult
    data class Failed(val message: String) : SavedFeedResult
    data class Stale(val fallback: SavedFeedResult, val message: String) : SavedFeedResult
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ExploreSavedFeedScreen(
    kind: String,
    sourceKind: String?,
    sourceId: String?,
    availableSources: List<ExploreFeedSource>,
    onOpenVideo: (OnlineItem) -> Unit,
    onOpenManga: (MangaItem) -> Unit,
    onOpenNovel: (NovelItem) -> Unit,
) {
    val context = LocalContext.current
    val saved by ExploreSavedFeeds.queries.collectAsState()
    val followed by ExploreSavedFeeds.sources.collectAsState()
    val engine = ExtensionManager.state.collectAsState().value
    val adult by OnlineSettings.adult.collectAsState()
    val sourceHub by SourceHub.state.collectAsState()
    val novelState by NovelSources.state.collectAsState()
    val videos = remember(engine.generation, sourceHub.generation) {
        (ExtensionManager.providers() + SourceHub.providers()).distinct().associateBy { it.name }
    }
    val mangas = remember(sourceHub.generation) { SourceHub.mangaProviders().associateBy { it.id } }
    val novels = remember(novelState.installed) { novelState.installed.associateBy { it.id } }
    val allEntries = remember(saved, kind, sourceKind, sourceId) {
        ExploreSavedFeeds.matching(saved, kind, sourceKind, sourceId)
    }
    val feedSources = remember(followed, kind, sourceKind, sourceId) {
        ExploreSavedFeeds.matchingSources(followed, kind, sourceKind, sourceId)
    }
    val addableSources = remember(availableSources, followed, kind, sourceKind, sourceId) {
        val existing = followed.mapTo(HashSet()) { it.key }
        ExploreSavedFeeds.matchingSources(availableSources, kind, sourceKind, sourceId)
            .filter { it.key !in existing }
            .sortedWith(compareBy({ it.sourceKind }, { it.sourceName.lowercase() }))
    }
    var page by rememberSaveable(kind, sourceKind, sourceId) { mutableIntStateOf(0) }
    val pageCount = ((allEntries.size + 11) / 12).coerceAtLeast(1)
    val pageIndex = page.coerceAtMost(pageCount - 1)
    val entries = allEntries.drop(pageIndex * 12).take(12)
    val results = remember { mutableStateMapOf<String, SavedFeedResult>() }
    val profile by dev.asfakul.yumeiro.profiles.Profiles.currentFlow.collectAsState()
    val latestResults = remember(profile, adult) { mutableStateMapOf<String, SavedFeedResult>() }
    var refreshVersion by remember { mutableIntStateOf(0) }
    var refreshedQueries by remember { mutableIntStateOf(0) }
    var refreshedSources by remember { mutableIntStateOf(0) }
    val refresh = refreshVersion
    val refreshing = refreshedQueries != refresh || refreshedSources != refresh
    var showSourcePicker by rememberSaveable { mutableStateOf(false) }
    var sourcePickerQuery by rememberSaveable { mutableStateOf("") }
    var pendingSources by remember { mutableStateOf(emptySet<String>()) }

    LaunchedEffect(context) {
        ExploreSavedFeeds.ensureLoaded(context)
        dev.asfakul.yumeiro.cache.DataCache.init(context)
        ExtensionManager.start(context)
        withContext(Dispatchers.IO) { NovelSources.ensureLoaded(context) }
    }
    LaunchedEffect(entries, videos, mangas, novels, adult, refresh) {
        results.clear()
        val semaphore = Semaphore(3)
        coroutineScope {
            entries.forEach { entry ->
                results[entry.key] = SavedFeedResult.Loading
                launch {
                    results[entry.key] = semaphore.withPermit {
                        loadSavedQuery(context, entry, videos, mangas, novels, adult, force = refreshedQueries != refresh)
                    }
                }
            }
        }
        refreshedQueries = refresh
    }
    LaunchedEffect(feedSources, videos, mangas, novels, adult, profile, refresh) {
        val forceRefresh = refreshedSources != refresh
        latestResults.keys.retainAll(feedSources.map { it.key }.toSet())
        val semaphore = Semaphore(3)
        coroutineScope {
            feedSources.forEach { source ->
                if (source.key !in latestResults) latestResults[source.key] = SavedFeedResult.Loading
                launch {
                    val cached = withContext(Dispatchers.IO) { ExploreLatestFeedCache.read(source) }
                    val cachedResult = cached?.toSavedFeedResult()
                    val previous = cachedResult ?: latestResults[source.key]?.takeIf {
                        it !is SavedFeedResult.Failed && it != SavedFeedResult.Loading && it !is SavedFeedResult.Stale
                    }
                    if (cachedResult != null) latestResults[source.key] = cachedResult
                    if (cachedResult != null && !forceRefresh) return@launch
                    val fresh = semaphore.withPermit {
                        loadLatestSource(context, source, videos, mangas, novels, adult)
                    }
                    if (fresh !is SavedFeedResult.Failed) {
                        fresh.toLatestItems()?.let { data ->
                            withContext(Dispatchers.IO) { ExploreLatestFeedCache.write(source, data) }
                        }
                    }
                    latestResults[source.key] = if (fresh is SavedFeedResult.Failed && previous != null) {
                        SavedFeedResult.Stale(previous, fresh.message)
                    } else fresh
                }
            }
        }
        refreshedSources = refresh
    }

    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = { if (!refreshing) refreshVersion++ },
        modifier = Modifier.fillMaxSize(),
    ) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 48.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item("followed_sources_header") {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Fuentes seguidas", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                        Text("Últimas publicaciones de tus fuentes", color = TextTertiary, fontSize = 12.sp)
                    }
                    IconButton(
                        onClick = {
                            pendingSources = emptySet()
                            sourcePickerQuery = ""
                            showSourcePicker = true
                        },
                        modifier = Modifier.testTag("explore_news_add_source"),
                    ) {
                        dev.asfakul.yumeiro.ui.components.Icon(Icons.Default.Add, "Añadir fuente", tint = SpotifyGreen)
                    }
                }
            }
            if (feedSources.isEmpty()) item("empty_followed_sources") {
                Text(
                    "Pulsa + para seguir fuentes y reunir aquí sus novedades.",
                    color = TextTertiary,
                    fontSize = 13.sp,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                )
            }
            items(feedSources, key = { "source:${it.key}" }) { source ->
                Column(Modifier.fillMaxWidth().clip(yuRound(18)).background(GlassFill).padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(source.sourceName, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOfNotNull(sourceKindLabel(source.sourceKind), source.language.takeIf { it.isNotBlank() }, "Últimos añadidos").joinToString(" · "),
                                color = TextSecondary,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = { ExploreSavedFeeds.unfollow(context, source.key) }) {
                            dev.asfakul.yumeiro.ui.components.Icon(Icons.Default.Delete, "Dejar de seguir", tint = TextTertiary)
                        }
                    }
                    SavedFeedItems(latestResults[source.key] ?: SavedFeedResult.Loading, onOpenVideo, onOpenManga, onOpenNovel)
                }
            }
            if (allEntries.isNotEmpty()) item("queries_header") {
                Text("Búsquedas guardadas", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, modifier = Modifier.padding(top = 8.dp))
            }
            if (allEntries.isNotEmpty()) item("feed_summary") {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("${pageIndex * 12 + 1}–${pageIndex * 12 + entries.size} de ${allEntries.size}", color = TextTertiary, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    TextButton(enabled = pageIndex > 0, onClick = { page = pageIndex - 1 }) { Text("Anterior", color = TextSecondary) }
                    TextButton(enabled = pageIndex + 1 < pageCount, onClick = { page = pageIndex + 1 }) { Text("Siguiente", color = TextSecondary) }
                }
            }
            if (entries.isEmpty() && feedSources.isEmpty()) {
                item("empty_feed") {
                    Column(Modifier.fillMaxWidth().padding(vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Tu feed está vacío", color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        Text("Sigue fuentes con + o guarda búsquedas desde Explorar.", color = TextTertiary, fontSize = 13.sp)
                    }
                }
            }
            items(entries, key = { it.key }) { entry ->
                Column(Modifier.fillMaxWidth().clip(yuRound(18)).background(GlassFill).padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(entry.sourceName, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(entry.query, color = TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = { ExploreSavedFeeds.remove(context, entry.key) }) {
                            Icon(Icons.Default.Delete, "Remove saved search", tint = TextTertiary)
                        }
                    }
                    when (val result = results[entry.key] ?: SavedFeedResult.Loading) {
                        SavedFeedResult.Loading -> Text("Cargando resultados…", color = TextTertiary, fontSize = 12.sp)
                        is SavedFeedResult.Failed -> Text(result.message, color = TextTertiary, fontSize = 12.sp)
                        else -> SavedFeedItems(result, onOpenVideo, onOpenManga, onOpenNovel)
                    }
                }
            }
        }
    }
    if (showSourcePicker) {
        val visibleSources = addableSources.filter {
            it.sourceName.contains(sourcePickerQuery.trim(), ignoreCase = true) ||
                it.language.contains(sourcePickerQuery.trim(), ignoreCase = true) ||
                sourceKindLabel(it.sourceKind).contains(sourcePickerQuery.trim(), ignoreCase = true)
        }
        AlertDialog(
            onDismissRequest = { showSourcePicker = false },
            title = { Text("Añadir fuentes a Novedades") },
            text = {
                Column {
                    OutlinedTextField(
                        value = sourcePickerQuery,
                        onValueChange = { sourcePickerQuery = it.take(80) },
                        singleLine = true,
                        label = { Text("Buscar fuente") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (visibleSources.isEmpty()) {
                        Text(
                            if (addableSources.isEmpty()) "No hay más fuentes disponibles para esta categoría."
                            else "No se encontraron fuentes.",
                            color = TextTertiary,
                            modifier = Modifier.padding(top = 12.dp),
                        )
                    } else {
                        LazyColumn(Modifier.height(320.dp)) {
                            items(visibleSources, key = { it.key }) { source ->
                                Row(
                                    Modifier.fillMaxWidth().clickable {
                                        pendingSources = if (source.key in pendingSources) pendingSources - source.key else pendingSources + source.key
                                    }.padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Checkbox(
                                        checked = source.key in pendingSources,
                                        onCheckedChange = { checked ->
                                            pendingSources = if (checked) pendingSources + source.key else pendingSources - source.key
                                        },
                                    )
                                    Column(Modifier.weight(1f)) {
                                        Text(source.sourceName, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            listOfNotNull(sourceKindLabel(source.sourceKind), source.language.takeIf { it.isNotBlank() }).joinToString(" · "),
                                            color = TextTertiary,
                                            fontSize = 11.sp,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = pendingSources.isNotEmpty(),
                    onClick = {
                        val selected = addableSources.filter { it.key in pendingSources }
                        val count = ExploreSavedFeeds.follow(context, selected)
                        android.widget.Toast.makeText(context, "Siguiendo $count fuentes", android.widget.Toast.LENGTH_SHORT).show()
                        showSourcePicker = false
                    },
                ) { Text("Seguir", color = SpotifyGreen) }
            },
            dismissButton = { TextButton(onClick = { showSourcePicker = false }) { Text("Cancelar") } },
        )
    }
}

private suspend fun loadSavedQuery(
    context: android.content.Context,
    saved: ExploreSavedQuery,
    videos: Map<String, MainAPI>,
    mangas: Map<String, MangaProvider>,
    novels: Map<String, dev.asfakul.yumeiro.sources.novel.NovelPlugin>,
    adult: Boolean,
    force: Boolean,
): SavedFeedResult = try {
    withTimeoutOrNull(35_000) {
        when (saved.sourceKind) {
        "VIDEO", "STREAMING" -> {
                val api = videos[saved.sourceId] ?: error("${saved.sourceName} is no longer installed")
                if (!adult && dev.asfakul.yumeiro.online.AdultContent.isAdultApi(api.name)) {
                    SavedFeedResult.Failed("Adult content is disabled")
                } else {
                    val update = OnlineRepository.search(saved.query, listOf(api), retry = force, force = force).first()
                    update.error?.let { SavedFeedResult.Failed(it) } ?: SavedFeedResult.Video(
                        if (adult) update.items else update.items.filterNot { dev.asfakul.yumeiro.online.AdultContent.isAdultType(it.type) },
                    )
                }
            }
            "MANGA" -> {
                val provider = mangas[saved.sourceId] ?: error("${saved.sourceName} is no longer installed")
                if (!adult && provider.nsfw) SavedFeedResult.Failed("Adult content is disabled")
                else SavedFeedResult.Manga(provider.search(saved.query, 1).items)
            }
            "NOVELS" -> {
                val plugin = novels[saved.sourceId] ?: error("${saved.sourceName} is no longer installed")
                SavedFeedResult.Novel(NovelSources.search(context, plugin.id, saved.query))
            }
            else -> error("Unknown source type")
        }
    } ?: SavedFeedResult.Failed("La fuente no respondió a tiempo")
} catch (e: CancellationException) {
    throw e
} catch (e: OutOfMemoryError) {
    throw e
} catch (e: Throwable) {
    SavedFeedResult.Failed(OnlineErrors.friendly(e))
}

private suspend fun loadLatestSource(
    context: android.content.Context,
    source: ExploreFeedSource,
    videos: Map<String, MainAPI>,
    mangas: Map<String, MangaProvider>,
    novels: Map<String, dev.asfakul.yumeiro.sources.novel.NovelPlugin>,
    adult: Boolean,
): SavedFeedResult = try {
    withTimeoutOrNull(35_000) {
        when (source.sourceKind) {
            "VIDEO", "STREAMING" -> {
                val api = videos[source.sourceId] ?: error("${source.sourceName} is no longer installed")
                if (!adult && dev.asfakul.yumeiro.online.AdultContent.isAdultApi(api.name)) {
                    SavedFeedResult.Failed("Adult content is disabled")
                } else {
                    val pages = api.mainPage
                    val latest = pages.firstOrNull {
                        LATEST_PAGE_NAME.containsMatchIn(it.name)
                    } ?: pages.firstOrNull() ?: error("This source has no latest page")
                    val items = OnlineRepository.page(api, latest.name, latest.data, 1).items
                    SavedFeedResult.Video(
                        if (adult) items else items.filterNot { dev.asfakul.yumeiro.online.AdultContent.isAdultType(it.type) },
                    )
                }
            }
            "MANGA" -> {
                val provider = mangas[source.sourceId] ?: error("${source.sourceName} is no longer installed")
                if (!adult && provider.nsfw) SavedFeedResult.Failed("Adult content is disabled")
                else if (!provider.supportsLatest) SavedFeedResult.Failed("This source does not support latest updates")
                else SavedFeedResult.Manga(provider.latest(1).items)
            }
            "NOVELS" -> {
                val plugin = novels[source.sourceId] ?: error("${source.sourceName} is no longer installed")
                SavedFeedResult.Novel(NovelSources.popular(context, plugin.id, 1, latest = true))
            }
            else -> error("Unknown source type")
        }
    } ?: SavedFeedResult.Failed("La fuente no respondió a tiempo")
} catch (e: CancellationException) {
    throw e
} catch (e: OutOfMemoryError) {
    throw e
} catch (e: Throwable) {
    SavedFeedResult.Failed(OnlineErrors.friendly(e))
}

private val LATEST_PAGE_NAME = Regex("""latest|recent|update|new""", RegexOption.IGNORE_CASE)

private fun ExploreLatestItems.toSavedFeedResult(): SavedFeedResult = when (this) {
    is ExploreLatestItems.Video -> SavedFeedResult.Video(items)
    is ExploreLatestItems.Manga -> SavedFeedResult.Manga(items)
    is ExploreLatestItems.Novel -> SavedFeedResult.Novel(items)
}

private fun SavedFeedResult.toLatestItems(): ExploreLatestItems? = when (this) {
    is SavedFeedResult.Video -> ExploreLatestItems.Video(items)
    is SavedFeedResult.Manga -> ExploreLatestItems.Manga(items)
    is SavedFeedResult.Novel -> ExploreLatestItems.Novel(items)
    is SavedFeedResult.Failed, is SavedFeedResult.Stale, SavedFeedResult.Loading -> null
}

private fun sourceKindLabel(kind: String): String = when (kind) {
    "VIDEO" -> "Anime"
    "STREAMING" -> "Streaming"
    "MANGA" -> "Manga"
    "NOVELS" -> "Novelas"
    else -> kind
}

@Composable
private fun SavedFeedItems(
    result: SavedFeedResult,
    onOpenVideo: (OnlineItem) -> Unit,
    onOpenManga: (MangaItem) -> Unit,
    onOpenNovel: (NovelItem) -> Unit,
) {
    when (result) {
        SavedFeedResult.Loading -> Text("Cargando novedades…", color = TextTertiary, fontSize = 12.sp)
        is SavedFeedResult.Failed -> Text(result.message, color = TextTertiary, fontSize = 12.sp)
        is SavedFeedResult.Stale -> {
            Text("No se pudo actualizar: ${result.message}", color = TextTertiary, fontSize = 11.sp)
            SavedFeedItems(result.fallback, onOpenVideo, onOpenManga, onOpenNovel)
        }
        is SavedFeedResult.Video -> {
            if (result.items.isEmpty()) Text("Sin novedades", color = TextTertiary, fontSize = 12.sp)
            else LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(result.items, key = { it.key }) { item ->
                    ExploreCover(item.name, item.posterUrl, item.api, item.posterHeaders, onClick = {
                        OnlineRepository.previews[item.key] = item
                        onOpenVideo(item)
                    })
                }
            }
        }
        is SavedFeedResult.Manga -> {
            if (result.items.isEmpty()) Text("Sin novedades", color = TextTertiary, fontSize = 12.sp)
            else LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(result.items, key = { "${it.providerId}|${it.url}" }) { item ->
                    ExploreCover(item.title, item.cover, item.providerId, onClick = { onOpenManga(item) }, manga = item)
                }
            }
        }
        is SavedFeedResult.Novel -> {
            if (result.items.isEmpty()) Text("Sin novedades", color = TextTertiary, fontSize = 12.sp)
            else LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(result.items, key = { "${it.pluginId}|${it.path}" }) { item ->
                    ExploreCover(item.name, item.cover, item.pluginId, onClick = { onOpenNovel(item) }, novel = true)
                }
            }
        }
    }
}
