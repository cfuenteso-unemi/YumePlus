/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.online

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.OnlineErrors
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.online.OnlineSettings
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.manga.MangaItem
import dev.asfakul.yumeiro.sources.novel.NovelItem
import dev.asfakul.yumeiro.sources.novel.NovelSources
import dev.asfakul.yumeiro.ui.components.FilterPill
import dev.asfakul.yumeiro.ui.components.StateMessage
import dev.asfakul.yumeiro.ui.components.SubPageHeader
import dev.asfakul.yumeiro.ui.screens.manga.MangaCoverImage
import dev.asfakul.yumeiro.ui.theme.DarkOutline
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import dev.asfakul.yumeiro.ui.theme.yuRound
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

private enum class ExploreKind(val label: String, val tag: String) {
    MANGA("Manga", "explore_manga"),
    VIDEO("Anime / vídeo", "explore_video"),
    NOVELS("Novelas", "explore_novels"),
}

private enum class ExploreSection { SEARCH, SOURCES }

private data class ExploreSourceDescriptor(
    val key: String,
    val name: String,
    val language: String,
    val ecosystem: String,
)

private sealed interface ExploreResult<out T> {
    data object Loading : ExploreResult<Nothing>
    data class Ready<T>(val items: List<T>) : ExploreResult<T>
    data class Failed(val message: String) : ExploreResult<Nothing>
}

private data class ExploreSourceResult<T>(
    val key: String,
    val name: String,
    val state: ExploreResult<T>,
)

internal object ExploreSourceFilter {
    fun label(ecosystem: String): String = when (ecosystem.trim().lowercase()) {
        "mihon", "aniyomi" -> "Mihon / Aniyomi"
        else -> ecosystem.trim().ifEmpty { "Other" }
    }

    fun displayName(name: String, id: String): String = name.trim().ifEmpty { id }

    fun includes(selected: Set<String>, ecosystem: String): Boolean =
        selected.isEmpty() || label(ecosystem) in selected

    fun matches(query: String, name: String, language: String, ecosystem: String): Boolean {
        val q = query.trim()
        return q.isEmpty() || name.contains(q, ignoreCase = true) ||
            language.contains(q, ignoreCase = true) || ecosystem.contains(q, ignoreCase = true)
    }
}

/** Global search across the installed manga, video and novel sources. */
@Composable
fun ExploreScreen(
    onBack: () -> Unit,
    onOpenVideo: (OnlineItem) -> Unit,
    onOpenManga: (MangaItem) -> Unit,
    onOpenNovel: (NovelItem) -> Unit,
    onOpenExtensions: () -> Unit,
    onOpenMangaSources: () -> Unit,
    onOpenNovelSources: () -> Unit,
) {
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val engine by ExtensionManager.state.collectAsState()
    val sourceHub by SourceHub.state.collectAsState()
    val adult by OnlineSettings.adult.collectAsState()
    val novels by NovelSources.state.collectAsState()
    var section by rememberSaveable { mutableStateOf(ExploreSection.SEARCH) }
    var kind by rememberSaveable { mutableStateOf(ExploreKind.MANGA) }
    var query by rememberSaveable { mutableStateOf("") }
    var sourceQuery by rememberSaveable { mutableStateOf("") }
    var submitted by rememberSaveable { mutableStateOf("") }
    var selectedSourceId by rememberSaveable { mutableStateOf("") }
    var selectedSourceKind by rememberSaveable { mutableStateOf("") }
    var selectedSourceName by rememberSaveable { mutableStateOf("") }
    var mangaFilters by rememberSaveable { mutableStateOf(emptySet<String>()) }
    var videoFilters by rememberSaveable { mutableStateOf(emptySet<String>()) }
    var novelFilters by rememberSaveable { mutableStateOf(emptySet<String>()) }
    val videoResults = remember { mutableStateMapOf<String, ExploreResult<OnlineItem>>() }
    val mangaResults = remember { mutableStateMapOf<String, ExploreResult<MangaItem>>() }
    val novelResults = remember { mutableStateMapOf<String, ExploreResult<NovelItem>>() }

    LaunchedEffect(Unit) {
        ExtensionManager.start(context)
        dev.asfakul.yumeiro.sources.Bridges.start(context.applicationContext)
        withContext(Dispatchers.IO) { NovelSources.ensureLoaded(context) }
    }

    val videoProviders = remember(engine.generation, adult) {
        if (!engine.usable) emptyList()
        else dev.asfakul.yumeiro.sources.lookup.StreamLookup.oneLookupPerFamily(
            ExtensionManager.providers().filter { adult || !dev.asfakul.yumeiro.online.AdultContent.isAdultApi(it.name) }
        )
    }
    val mangaProviders = remember(sourceHub.generation, adult) {
        SourceHub.mangaProviders().filter { adult || !it.nsfw }
    }
    val novelPlugins = remember(novels.installed) { novels.installed }
    val videoLabels = remember(videoProviders, sourceHub.generation) {
        videoProviders.associate { it.name to ExploreSourceFilter.label(SourceHub.ecosystemOf(it).label) }
    }
    val mangaLabels = remember(mangaProviders) {
        mangaProviders.associate { it.id to ExploreSourceFilter.label(it.ecosystem) }
    }
    val novelLabels = remember(novelPlugins) {
        novelPlugins.associate { it.id to ExploreSourceFilter.label(it.formatLabel) }
    }
    val selectedFilters = when (kind) {
        ExploreKind.MANGA -> mangaFilters
        ExploreKind.VIDEO -> videoFilters
        ExploreKind.NOVELS -> novelFilters
    }
    val updateFilters: (Set<String>) -> Unit = when (kind) {
        ExploreKind.MANGA -> { selected -> mangaFilters = selected }
        ExploreKind.VIDEO -> { selected -> videoFilters = selected }
        ExploreKind.NOVELS -> { selected -> novelFilters = selected }
    }
    val sourceLabels = when (kind) {
        ExploreKind.MANGA -> mangaLabels
        ExploreKind.VIDEO -> videoLabels
        ExploreKind.NOVELS -> novelLabels
    }
    val filterOptions = sourceLabels.values.groupingBy { it }.eachCount().toList().sortedBy { it.first }
    val selectedSourceActive = selectedSourceId.isNotBlank() && selectedSourceKind == kind.name
    val filteredVideoProviders = videoProviders.filter {
        ExploreSourceFilter.includes(videoFilters, videoLabels[it.name].orEmpty()) &&
            (!selectedSourceActive || kind != ExploreKind.VIDEO || it.name == selectedSourceId)
    }
    val filteredMangaProviders = mangaProviders.filter {
        ExploreSourceFilter.includes(mangaFilters, mangaLabels[it.id].orEmpty()) &&
            (!selectedSourceActive || kind != ExploreKind.MANGA || it.id == selectedSourceId)
    }
    val filteredNovelPlugins = novelPlugins.filter {
        ExploreSourceFilter.includes(novelFilters, novelLabels[it.id].orEmpty()) &&
            (!selectedSourceActive || kind != ExploreKind.NOVELS || it.id == selectedSourceId)
    }
    val sourceCatalog = when (kind) {
        ExploreKind.VIDEO -> videoProviders.map { source ->
            ExploreSourceDescriptor(source.name, source.name, source.lang, SourceHub.ecosystemOf(source).label)
        }
        ExploreKind.MANGA -> mangaProviders.map { source ->
            ExploreSourceDescriptor(source.id, ExploreSourceFilter.displayName(source.name, source.id), source.lang, source.ecosystem)
        }
        ExploreKind.NOVELS -> novelPlugins.map { source ->
            ExploreSourceDescriptor(source.id, ExploreSourceFilter.displayName(source.name, source.id), source.language, source.formatLabel)
        }
    }.sortedWith(compareBy({ it.ecosystem.lowercase() }, { it.language.lowercase() }, { it.name.lowercase() }))
        .filter { ExploreSourceFilter.matches(sourceQuery, it.name, it.language, it.ecosystem) }
    val manageSources = when (kind) {
        ExploreKind.VIDEO -> tr(R.string.extensions, "Extensions") to onOpenExtensions
        ExploreKind.MANGA -> tr(R.string.as_sources, "Manga sources") to onOpenMangaSources
        ExploreKind.NOVELS -> tr(R.string.novel_sources, "Novel sources") to onOpenNovelSources
    }

    LaunchedEffect(query, kind, section) {
        if (section != ExploreSection.SEARCH) return@LaunchedEffect
        val q = query.trim()
        if (q.length < 2) {
            submitted = ""
            return@LaunchedEffect
        }
        delay(450)
        submitted = q
    }

    LaunchedEffect(submitted, section, filteredVideoProviders.map { it.name }) {
        videoResults.clear()
        if (section != ExploreSection.SEARCH || submitted.isBlank() || filteredVideoProviders.isEmpty()) return@LaunchedEffect
        filteredVideoProviders.forEach { videoResults[it.name] = ExploreResult.Loading }
        OnlineRepository.search(submitted, filteredVideoProviders).collect { update ->
            videoResults[update.api] = if (update.error != null) ExploreResult.Failed(update.error)
            else ExploreResult.Ready(
                if (adult) update.items
                else update.items.filterNot { dev.asfakul.yumeiro.online.AdultContent.isAdultType(it.type) }
            )
        }
    }

    LaunchedEffect(submitted, section, filteredMangaProviders.map { it.id }) {
        mangaResults.clear()
        if (section != ExploreSection.SEARCH || submitted.isBlank() || filteredMangaProviders.isEmpty()) return@LaunchedEffect
        filteredMangaProviders.forEach { mangaResults[it.id] = ExploreResult.Loading }
        val semaphore = Semaphore(5)
        kotlinx.coroutines.coroutineScope {
            filteredMangaProviders.forEach { provider ->
                launch {
                    val result = try {
                        ExploreResult.Ready(semaphore.withPermit { provider.search(submitted, 1).items })
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        ExploreResult.Failed(OnlineErrors.friendly(e))
                    }
                    mangaResults[provider.id] = result
                }
            }
        }
    }

    LaunchedEffect(submitted, section, filteredNovelPlugins.map { it.id }) {
        novelResults.clear()
        if (section != ExploreSection.SEARCH || submitted.isBlank() || filteredNovelPlugins.isEmpty()) return@LaunchedEffect
        filteredNovelPlugins.forEach { novelResults[it.id] = ExploreResult.Loading }
        val groups = NovelSources.searchAll(context, submitted, only = filteredNovelPlugins.mapTo(mutableSetOf()) { it.id })
        groups.forEach { group ->
            novelResults[group.plugin.id] = group.error?.let { ExploreResult.Failed(it) }
                ?: ExploreResult.Ready(group.items)
        }
    }

    Column(Modifier.fillMaxSize().imePadding().testTag("explore_screen")) {
        SubPageHeader(title = tr(R.string.explore, "Explore"), onBack = onBack)
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item("search") {
                FilterPill(tr(R.string.search, "Search"), section == ExploreSection.SEARCH, { section = ExploreSection.SEARCH }, testTag = "explore_tab_search")
            }
            item("sources") {
                FilterPill(tr(R.string.as_sources, "Sources"), section == ExploreSection.SOURCES, { section = ExploreSection.SOURCES }, testTag = "explore_tab_sources")
            }
        }
        OutlinedTextField(
            value = if (section == ExploreSection.SEARCH) query else sourceQuery,
            onValueChange = { value ->
                if (section == ExploreSection.SEARCH) query = value.take(120) else sourceQuery = value.take(120)
            },
            placeholder = {
                Text(
                    if (section == ExploreSection.SEARCH) "Anime, manga, series o novelas" else tr(R.string.name_language_or_source, "Nombre, idioma o fuente"),
                    color = TextTertiary,
                    fontSize = 13.sp,
                )
            },
            leadingIcon = { Icon(Icons.Default.Search, null, tint = SpotifyGreen, modifier = Modifier.size(20.dp)) },
            trailingIcon = {
                val value = if (section == ExploreSection.SEARCH) query else sourceQuery
                if (value.isNotEmpty()) {
                    IconButton(onClick = {
                        if (section == ExploreSection.SEARCH) { query = ""; submitted = "" } else sourceQuery = ""
                    }) {
                        Icon(Icons.Default.Close, tr(R.string.clear, "Clear"), tint = TextSecondary)
                    }
                }
            },
            singleLine = true,
            shape = yuRound(24),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = {
                if (section == ExploreSection.SEARCH) submitted = query.trim()
                keyboard?.hide()
            }),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = SpotifyGreen,
                unfocusedBorderColor = DarkOutline,
                focusedContainerColor = GlassFill,
                unfocusedContainerColor = GlassFill,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary,
            ),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                .testTag(if (section == ExploreSection.SEARCH) "explore_search_input" else "explore_source_search_input"),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(ExploreKind.entries, key = { it.name }) { item ->
                FilterPill(item.label, kind == item, {
                    if (kind != item) {
                        kind = item
                        selectedSourceId = ""
                        selectedSourceKind = ""
                        selectedSourceName = ""
                    }
                }, testTag = item.tag)
            }
        }

        if (section == ExploreSection.SOURCES) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item("manage") {
                    FilterPill(manageSources.first, onClick = manageSources.second, testTag = "explore_manage_sources")
                }
            }
            ExploreSourceCatalog(
                sources = sourceCatalog,
                emptyAction = manageSources,
                onSelect = { source ->
                    selectedSourceId = source.key
                    selectedSourceKind = kind.name
                    selectedSourceName = source.name
                    when (kind) {
                        ExploreKind.MANGA -> mangaFilters = emptySet()
                        ExploreKind.VIDEO -> videoFilters = emptySet()
                        ExploreKind.NOVELS -> novelFilters = emptySet()
                    }
                    section = ExploreSection.SEARCH
                },
            )
        } else {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.testTag("explore_source_filters"),
            ) {
                item("all") {
                    FilterPill(
                        "Todas",
                        selectedFilters.isEmpty(),
                        { updateFilters(emptySet()) },
                        testTag = "explore_filter_all",
                    )
                }
                items(filterOptions, key = { it.first }) { (label, count) ->
                    val selected = label in selectedFilters
                    val tag = "explore_filter_" + label.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
                    FilterPill(
                        "$label · $count",
                        selected,
                        { updateFilters(if (selected) selectedFilters - label else selectedFilters + label) },
                        testTag = tag,
                    )
                }
            }
            if (selectedSourceActive) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item("selected") {
                        FilterPill("Solo: $selectedSourceName", true, {
                            selectedSourceId = ""
                            selectedSourceKind = ""
                            selectedSourceName = ""
                        }, testTag = "explore_selected_source")
                    }
                }
            }

            if (submitted.length < 2) {
                StateMessage(
                    Icons.Default.Search,
                    "Busca en tus fuentes",
                    "Escribe al menos dos caracteres y elige Anime / vídeo, Manga o Novelas.",
                    testTag = "explore_prompt",
                )
            } else {
                when (kind) {
                    ExploreKind.MANGA -> ExploreResults(
                        entries = filteredMangaProviders.map { source ->
                            ExploreSourceResult(
                                source.id,
                                ExploreSourceFilter.displayName(source.name, source.id),
                                mangaResults[source.id] ?: ExploreResult.Loading,
                            )
                        },
                        query = submitted,
                        emptyTitle = "No hay fuentes de manga",
                        emptyBody = "Instala o activa fuentes desde Fuentes para buscar manga.",
                        emptyAction = tr(R.string.as_sources, "Sources") to onOpenMangaSources,
                        itemKey = { "${it.providerId}|${it.url}" },
                    ) { item ->
                        ExploreCover(item.title, item.cover, item.providerId, onClick = { onOpenManga(item) }, manga = item)
                    }
                    ExploreKind.VIDEO -> ExploreResults(
                        entries = filteredVideoProviders.map { source ->
                            ExploreSourceResult(source.name, source.name, videoResults[source.name] ?: ExploreResult.Loading)
                        },
                        query = submitted,
                        emptyTitle = "No hay extensiones de vídeo",
                        emptyBody = "Instala extensiones para buscar anime, series y películas.",
                        emptyAction = tr(R.string.extensions, "Extensions") to onOpenExtensions,
                        itemKey = { it.key },
                    ) { item ->
                        ExploreCover(item.name, item.posterUrl, item.api, item.posterHeaders, onClick = {
                            OnlineRepository.previews[item.key] = item
                            onOpenVideo(item)
                        })
                    }
                    ExploreKind.NOVELS -> ExploreResults(
                        entries = filteredNovelPlugins.map { source ->
                            ExploreSourceResult(
                                source.id,
                                ExploreSourceFilter.displayName(source.name, source.id),
                                novelResults[source.id] ?: ExploreResult.Loading,
                            )
                        },
                        query = submitted,
                        emptyTitle = "No hay fuentes de novelas",
                        emptyBody = "Instala plugins o fuentes de novelas para empezar.",
                        emptyAction = tr(R.string.novel_sources, "Novel sources") to onOpenNovelSources,
                        itemKey = { "${it.pluginId}|${it.path}" },
                    ) { item ->
                        ExploreCover(item.name, item.cover, item.pluginId, onClick = { onOpenNovel(item) }, novel = true)
                    }
                }
            }
        }
    }
}

@Composable
private fun ExploreSourceCatalog(
    sources: List<ExploreSourceDescriptor>,
    emptyAction: Pair<String, () -> Unit>,
    onSelect: (ExploreSourceDescriptor) -> Unit,
) {
    if (sources.isEmpty()) {
        StateMessage(
            Icons.AutoMirrored.Filled.MenuBook,
            "No hay fuentes activas",
            "Instala una extensión o activa una fuente para buscar desde aquí.",
            primary = emptyAction,
            testTag = "explore_sources_empty",
        )
        return
    }
    LazyColumn(
        Modifier.fillMaxSize().testTag("explore_sources"),
        contentPadding = PaddingValues(bottom = 48.dp),
    ) {
        item("count") {
            Text(
                "${sources.size} fuentes activas · toca una para buscar ahí",
                color = TextSecondary,
                fontSize = 12.sp,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
        items(sources, key = { it.key }) { source ->
            val details = listOf(source.language, source.ecosystem).filter { it.isNotBlank() }.joinToString(" · ")
            val tag = source.key.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
            Row(
                Modifier.fillMaxWidth()
                    .clickable { onSelect(source) }
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .testTag("explore_source_$tag"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(source.name, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (details.isNotBlank()) {
                        Text(details, color = TextTertiary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Icon(Icons.Default.Search, "Buscar en ${source.name}", tint = SpotifyGreen, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun <T> ExploreResults(
    entries: List<ExploreSourceResult<T>>,
    query: String,
    emptyTitle: String,
    emptyBody: String,
    emptyAction: Pair<String, () -> Unit>,
    itemKey: (T) -> String,
    itemContent: @Composable (T) -> Unit,
) {
    if (entries.isEmpty()) {
        StateMessage(Icons.AutoMirrored.Filled.MenuBook, emptyTitle, emptyBody, primary = emptyAction, testTag = "explore_no_sources")
        return
    }
    val allFinishedEmpty = entries.all { entry ->
        entry.state is ExploreResult.Failed || entry.state is ExploreResult.Ready && entry.state.items.isEmpty()
    }
    LazyColumn(
        Modifier.fillMaxSize().testTag("explore_results"),
        contentPadding = PaddingValues(bottom = 48.dp),
    ) {
        if (allFinishedEmpty) {
            item("empty") {
                Text(
                    "No se encontraron resultados para “$query”.",
                    color = TextSecondary,
                    fontSize = 13.sp,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        }
        items(entries, key = { it.key }) { entry ->
            val result = entry.state
            Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Text(
                    entry.name + if (result is ExploreResult.Ready && result.items.isNotEmpty()) " · ${result.items.size}" else "",
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                when (result) {
                    ExploreResult.Loading -> Row(
                        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(Modifier.size(16.dp), color = SpotifyGreen, strokeWidth = 2.dp)
                        Text("Buscando…", color = TextTertiary, fontSize = 12.sp, modifier = Modifier.padding(start = 8.dp))
                    }
                    is ExploreResult.Failed -> Text(
                        result.message,
                        color = TextTertiary,
                        fontSize = 12.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                    is ExploreResult.Ready -> if (result.items.isEmpty()) {
                        Text(tr(R.string.no_results, "No results"), color = TextTertiary, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                    } else {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(result.items, key = itemKey) { item -> itemContent(item) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExploreCover(
    title: String,
    cover: String?,
    sourceId: String,
    headers: Map<String, String> = emptyMap(),
    onClick: () -> Unit,
    manga: MangaItem? = null,
    novel: Boolean = false,
) {
    Column(Modifier.width(112.dp).clickable(onClick = onClick).testTag("explore_result_$sourceId")) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(0.7f).clip(yuRound(12)).background(GlassFill),
            contentAlignment = Alignment.Center,
        ) {
            when {
                manga != null -> MangaCoverImage(manga.providerId, cover, Modifier.fillMaxSize())
                else -> PosterImage(
                    cover,
                    headers,
                    Modifier.fillMaxSize(),
                    fallbackIcon = if (novel) Icons.AutoMirrored.Filled.MenuBook else Icons.Default.Search,
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(title, color = TextPrimary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
    }
}
