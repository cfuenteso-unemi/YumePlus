/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.online

import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.fork.ExploreSavedFeeds
import dev.asfakul.yumeiro.fork.ExploreSavedQuery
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
import kotlinx.coroutines.withTimeout

private sealed interface SavedFeedResult {
    data object Loading : SavedFeedResult
    data class Video(val items: List<OnlineItem>) : SavedFeedResult
    data class Manga(val items: List<MangaItem>) : SavedFeedResult
    data class Novel(val items: List<NovelItem>) : SavedFeedResult
    data class Failed(val message: String) : SavedFeedResult
}

@Composable
internal fun ExploreSavedFeedScreen(
    kind: String,
    sourceKind: String?,
    sourceId: String?,
    onOpenVideo: (OnlineItem) -> Unit,
    onOpenManga: (MangaItem) -> Unit,
    onOpenNovel: (NovelItem) -> Unit,
) {
    val context = LocalContext.current
    val saved by ExploreSavedFeeds.queries.collectAsState()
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
    var page by rememberSaveable(kind, sourceKind, sourceId) { mutableIntStateOf(0) }
    val pageCount = ((allEntries.size + 11) / 12).coerceAtLeast(1)
    val pageIndex = page.coerceAtMost(pageCount - 1)
    val entries = allEntries.drop(pageIndex * 12).take(12)
    val results = remember { mutableStateMapOf<String, SavedFeedResult>() }

    LaunchedEffect(context) {
        ExploreSavedFeeds.ensureLoaded(context)
        ExtensionManager.start(context)
        withContext(Dispatchers.IO) { NovelSources.ensureLoaded(context) }
    }
    LaunchedEffect(entries, videos, mangas, novels, adult) {
        results.clear()
        val semaphore = Semaphore(3)
        coroutineScope {
            entries.forEach { entry ->
                results[entry.key] = SavedFeedResult.Loading
                launch {
                    results[entry.key] = semaphore.withPermit {
                        loadSavedQuery(context, entry, videos, mangas, novels, adult)
                    }
                }
            }
        }
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (allEntries.isNotEmpty()) item("feed_summary") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("${pageIndex * 12 + 1}–${pageIndex * 12 + entries.size} de ${allEntries.size}", color = TextTertiary, fontSize = 12.sp, modifier = Modifier.weight(1f))
                TextButton(enabled = pageIndex > 0, onClick = { page = pageIndex - 1 }) { Text("Anterior", color = TextSecondary) }
                TextButton(enabled = pageIndex + 1 < pageCount, onClick = { page = pageIndex + 1 }) { Text("Siguiente", color = TextSecondary) }
            }
        }
        if (entries.isEmpty()) {
            item("empty_feed") {
                Column(Modifier.fillMaxWidth().padding(vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Tu feed está vacío", color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Text("Busca en Explorar y sigue una búsqueda para reunir aquí resultados de sus fuentes.", color = TextTertiary, fontSize = 13.sp)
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
                    is SavedFeedResult.Video -> {
                        if (result.items.isEmpty()) Text("Sin resultados", color = TextTertiary, fontSize = 12.sp)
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
                        if (result.items.isEmpty()) Text("Sin resultados", color = TextTertiary, fontSize = 12.sp)
                        else LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(result.items, key = { "${it.providerId}|${it.url}" }) { item ->
                                ExploreCover(item.title, item.cover, item.providerId, onClick = { onOpenManga(item) }, manga = item)
                            }
                        }
                    }
                    is SavedFeedResult.Novel -> {
                        if (result.items.isEmpty()) Text("Sin resultados", color = TextTertiary, fontSize = 12.sp)
                        else LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(result.items, key = { "${it.pluginId}|${it.path}" }) { item ->
                                ExploreCover(item.name, item.cover, item.pluginId, onClick = { onOpenNovel(item) }, novel = true)
                            }
                        }
                    }
                }
            }
        }
    }
}

private suspend fun loadSavedQuery(
    context: android.content.Context,
    saved: ExploreSavedQuery,
    videos: Map<String, MainAPI>,
    mangas: Map<String, MangaProvider>,
    novels: Map<String, dev.asfakul.yumeiro.sources.novel.NovelPlugin>,
    adult: Boolean,
): SavedFeedResult = try {
    withTimeout(35_000) {
        when (saved.sourceKind) {
            "VIDEO" -> {
                val api = videos[saved.sourceId] ?: error("${saved.sourceName} is no longer installed")
                if (!adult && dev.asfakul.yumeiro.online.AdultContent.isAdultApi(api.name)) {
                    SavedFeedResult.Failed("Adult content is disabled")
                } else {
                    val update = OnlineRepository.search(saved.query, listOf(api)).first()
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
    }
} catch (e: CancellationException) {
    throw e
} catch (e: OutOfMemoryError) {
    throw e
} catch (e: Throwable) {
    SavedFeedResult.Failed(OnlineErrors.friendly(e))
}
