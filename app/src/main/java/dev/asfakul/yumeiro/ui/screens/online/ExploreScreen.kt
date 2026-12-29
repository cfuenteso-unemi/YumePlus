/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.online

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.border
import androidx.core.content.edit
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.CircularProgressIndicator
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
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
import dev.asfakul.yumeiro.library.LibraryCategories
import dev.asfakul.yumeiro.library.LibraryCategories.Domain
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.OnlineBookmarks
import dev.asfakul.yumeiro.online.OnlineErrors
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.online.OnlineSettings
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.local.LocalSources
import dev.asfakul.yumeiro.sources.manga.MangaItem
import dev.asfakul.yumeiro.sources.manga.MangaLibrary
import dev.asfakul.yumeiro.sources.manga.MangaProvider
import dev.asfakul.yumeiro.sources.novel.NovelItem
import dev.asfakul.yumeiro.sources.novel.NovelLibrary
import dev.asfakul.yumeiro.sources.novel.NovelPlugin
import dev.asfakul.yumeiro.sources.novel.NovelSources
import dev.asfakul.yumeiro.ui.components.AppMessages
import dev.asfakul.yumeiro.ui.components.FilterPill
import dev.asfakul.yumeiro.ui.components.StateMessage
import dev.asfakul.yumeiro.ui.components.SubPageHeader
import dev.asfakul.yumeiro.ui.components.TsukiDialog
import dev.asfakul.yumeiro.ui.screens.library.CategoryPickSheet
import dev.asfakul.yumeiro.ui.screens.library.mangaCategoryKey
import dev.asfakul.yumeiro.ui.screens.library.novelCategoryKey
import dev.asfakul.yumeiro.ui.screens.manga.MangaCoverImage
import dev.asfakul.yumeiro.ui.theme.DarkOutline
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import dev.asfakul.yumeiro.ui.theme.yuRound
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlin.time.Duration.Companion.milliseconds

private enum class ExploreKind(val label: String, val tag: String) {
    ALL("Todo", "explore_all"),
    MANGA("Manga", "explore_manga"),
    VIDEO("Anime", "explore_video"),
    STREAMING("Streaming", "explore_streaming"),
    NOVELS("Novelas", "explore_novels"),
}

private enum class ExploreSection { SEARCH, SOURCES, EXTENSIONS, NEWS, MIGRATION }

private data class ExploreSourceDescriptor(
    val key: String,
    val name: String,
    val language: String,
    val ecosystem: String,
    val kind: ExploreKind,
    // forkbycarl: Chimahon-style rows (icon, +18 mark) and the source's own catalog on tap.
    val icon: String? = null,
    val adult: Boolean = false,
    val browse: (() -> Unit)? = null,
    val browseLabel: String? = null,
) {
    val prefId: String get() = kind.name + "|" + key
}

private sealed interface ExploreResult<out T> {
    data object Loading : ExploreResult<Nothing>
    data class Ready<T>(val items: List<T>) : ExploreResult<T>
    data class Failed(val message: String, val cloudflareUrl: String? = null) : ExploreResult<Nothing>
}

private data class ExploreSourceResult<T>(
    val key: String,
    val name: String,
    val state: ExploreResult<T>,
)

private sealed interface ExploreSelection {
    val key: String
    val domain: Domain

    data class Video(val item: OnlineItem) : ExploreSelection {
        override val key = "video|${item.key}"
        override val domain = Domain.VIDEO
    }

    data class Manga(val item: MangaItem) : ExploreSelection {
        override val key = mangaCategoryKey(item.providerId, item.url)
        override val domain = Domain.MANGA
    }

    data class Novel(val item: NovelItem) : ExploreSelection {
        override val key = novelCategoryKey(item.pluginId, item.path)
        override val domain = Domain.NOVEL
    }
}

private object ExploreSearchHistory {
    private const val PREFS = "explore_search"
    private const val KEY = "history"

    fun load(context: android.content.Context): List<String> {
        val raw = context.getSharedPreferences(PREFS, 0).getString(KEY, "[]") ?: "[]"
        val array = try {
            org.json.JSONArray(raw)
        } catch (error: org.json.JSONException) {
            android.util.Log.w("Explore", "Invalid search history", error)
            return emptyList()
        }
        val history = ArrayList<String>(minOf(array.length(), 8))
        for (index in 0 until array.length()) {
            val query = array.optString(index).trim()
            if (query.isNotEmpty()) history += query
            if (history.size == 8) break
        }
        return history
    }

    fun push(context: android.content.Context, history: List<String>, query: String): List<String> {
        val updated = (listOf(query) + history.filterNot { it.equals(query, ignoreCase = true) }).take(8)
        context.getSharedPreferences(PREFS, 0).edit { putString(KEY, org.json.JSONArray(updated).toString()) }
        return updated
    }

    fun clear(context: android.content.Context) {
        context.getSharedPreferences(PREFS, 0).edit { remove(KEY) }
    }
}

internal object ExploreSourceFilter {
    fun label(ecosystem: String): String = when (ecosystem.trim().lowercase()) {
        "mihon", "aniyomi" -> "Mihon / Aniyomi"
        else -> ecosystem.trim().ifEmpty { "Other" }
    }

    fun displayName(name: String, id: String): String = name.trim().ifEmpty { id }

    fun includes(selected: Set<String>, ecosystem: String): Boolean =
        selected.isEmpty() || (label(ecosystem) in selected)

    fun includesSource(
        selected: Boolean,
        currentKind: String,
        selectedKind: String,
        selectedId: String,
        sourceKind: String,
        sourceId: String,
    ): Boolean {
        val matches = (selectedKind == sourceKind) && (selectedId == sourceId) &&
            ((currentKind == "ALL") || (currentKind == sourceKind))
        return !selected || matches
    }

    fun matches(query: String, name: String, language: String, ecosystem: String): Boolean {
        val q = query.trim()
        return q.isEmpty() || name.contains(q, ignoreCase = true) ||
            language.contains(q, ignoreCase = true) || ecosystem.contains(q, ignoreCase = true)
    }
}

/** Global search across the installed manga, video and novel sources. */
enum class ExploreVideoCatalog { ANIME, STREAMING }

@Composable
fun ExploreScreen(
    onBack: () -> Unit,
    onOpenVideo: (OnlineItem) -> Unit,
    onOpenManga: (MangaItem) -> Unit,
    onOpenNovel: (NovelItem) -> Unit,
    onOpenExtensions: () -> Unit,
    onOpenMangaSources: () -> Unit,
    onOpenNovelSources: () -> Unit,
    // forkbycarl: a tapped source opens its own catalog (popular / latest / filters), as in Mihon and Chimahon.
    onBrowseManga: ((providerId: String) -> Unit)? = null,
    onBrowseNovel: ((pluginId: String) -> Unit)? = null,
    onBrowseVideo: ((api: String, pageName: String, pageData: String) -> Unit)? = null,
    onOpenMigration: () -> Unit = {},
    extensionsContent: (@Composable (kind: String, onBack: () -> Unit) -> Unit)? = null,
    migrationContent: (@Composable (onBack: () -> Unit) -> Unit)? = null,
    videoCatalog: ExploreVideoCatalog? = null,
    initialLibrary: String? = null,
) {
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val engine by ExtensionManager.state.collectAsState()
    val (_, _, sourceHubGeneration) = SourceHub.state.collectAsState().value
    val adult by OnlineSettings.adult.collectAsState()
    val (_, installedNovelPlugins) = NovelSources.state.collectAsState().value
    val fixedKind = when (videoCatalog) {
        ExploreVideoCatalog.ANIME -> ExploreKind.VIDEO
        ExploreVideoCatalog.STREAMING -> ExploreKind.STREAMING
        null -> null
    }
    val homeSection = if (fixedKind == null) ExploreSection.SEARCH else ExploreSection.SOURCES
    var section by rememberSaveable(videoCatalog) { mutableStateOf(homeSection) }
    BackHandler(enabled = section != homeSection) { section = homeSection }
    var kind by rememberSaveable(videoCatalog, initialLibrary) {
        mutableStateOf(fixedKind ?: ExploreKind.entries.firstOrNull { it.name == initialLibrary } ?: ExploreKind.MANGA)
    }
    dev.asfakul.yumeiro.ui.components.MarkFeatureSeen(
        dev.asfakul.yumeiro.ui.components.FeatureNovelty.EXTENSIONS.takeIf { section == ExploreSection.EXTENSIONS },
    )
    var query by rememberSaveable { mutableStateOf("") }
    var sourceQuery by rememberSaveable { mutableStateOf("") }
    var submitted by rememberSaveable { mutableStateOf("") }
    var selectedSourceId by rememberSaveable { mutableStateOf("") }
    var selectedSourceKind by rememberSaveable { mutableStateOf("") }
    var selectedSourceName by rememberSaveable { mutableStateOf("") }
    var mangaFilters by rememberSaveable { mutableStateOf(emptySet<String>()) }
    var videoFilters by rememberSaveable { mutableStateOf(emptySet<String>()) }
    var novelFilters by rememberSaveable { mutableStateOf(emptySet<String>()) }
    var allFilters by rememberSaveable { mutableStateOf(emptySet<String>()) }
    var onlyWithResults by rememberSaveable { mutableStateOf(value = false) }
    var onlyPinned by rememberSaveable { mutableStateOf(value = false) }
    var compactSources by rememberSaveable { mutableStateOf(value = false) }
    var searchHistory by remember(context) { mutableStateOf(ExploreSearchHistory.load(context)) }
    val pinnedSources by dev.asfakul.yumeiro.fork.ExploreSourcePrefs.pinned.collectAsState()
    val videoResults = remember { mutableStateMapOf<String, ExploreResult<OnlineItem>>() }
    val mangaResults = remember { mutableStateMapOf<String, ExploreResult<MangaItem>>() }
    val novelResults = remember { mutableStateMapOf<String, ExploreResult<NovelItem>>() }

    LaunchedEffect(Unit) {
        dev.asfakul.yumeiro.fork.ExploreSourcePrefs.ensureLoaded(context)
        ExtensionManager.start(context)
        dev.asfakul.yumeiro.sources.Bridges.start(context.applicationContext)
        withContext(Dispatchers.IO) { NovelSources.ensureLoaded(context) }
    }
    LaunchedEffect(submitted, section) {
        if ((section == ExploreSection.SEARCH) && (submitted.length >= 2)) {
            searchHistory = ExploreSearchHistory.push(context, searchHistory, submitted)
        }
    }

    val videoProviders = remember(engine.generation, sourceHubGeneration, adult) {
        val engineProviders = if (engine.usable) ExtensionManager.providers() else emptyList()
        val bridgedProviders = SourceHub.providers()
        // The same bridge instance can be exposed by both registries. Deduplicate by instance,
        // not display name: different ecosystems may legitimately use the same source name.
        val merged = (engineProviders + bridgedProviders).distinct()
        dev.asfakul.yumeiro.sources.lookup.StreamLookup.oneLookupPerFamily(
            merged.filter { adult || !dev.asfakul.yumeiro.online.AdultContent.isAdultApi(it.name) },
        )
    }
    val mangaProviders = remember(sourceHubGeneration, adult) {
        SourceHub.mangaProviders().filter { adult || !it.nsfw }
    }
    val novelPlugins = remember(installedNovelPlugins) { installedNovelPlugins }
    val videoLabels = remember(videoProviders, sourceHubGeneration) {
        videoProviders.associateBy({ it.name }) { ExploreSourceFilter.label(SourceHub.ecosystemOf(it).label) }
    }
    val mangaLabels = remember(mangaProviders) {
        mangaProviders.associateBy({ it.id }) { ExploreSourceFilter.label(it.ecosystem) }
    }
    val novelLabels = remember(novelPlugins) {
        novelPlugins.associateBy(NovelPlugin::id, NovelPlugin::formatLabel)
            .mapValues { (_, label) -> ExploreSourceFilter.label(label) }
    }
    val selectedFilters = when (kind) {
        ExploreKind.ALL -> allFilters
        ExploreKind.MANGA -> mangaFilters
        ExploreKind.VIDEO -> videoFilters
        ExploreKind.STREAMING -> videoFilters
        ExploreKind.NOVELS -> novelFilters
    }
    val updateFilters: (Set<String>) -> Unit = when (kind) {
        ExploreKind.ALL -> { selected -> allFilters = selected }
        ExploreKind.MANGA -> { selected -> mangaFilters = selected }
        ExploreKind.VIDEO -> { selected -> videoFilters = selected }
        ExploreKind.STREAMING -> { selected -> videoFilters = selected }
        ExploreKind.NOVELS -> { selected -> novelFilters = selected }
    }
    val sourceLabels: Map<String, String> = if (kind == ExploreKind.ALL) {
        (mangaLabels.values + videoLabels.values + novelLabels.values).distinct().associateWith { it }
    } else when (kind) {
        ExploreKind.MANGA -> mangaLabels
        ExploreKind.VIDEO -> videoLabels
        ExploreKind.STREAMING -> videoLabels
        ExploreKind.NOVELS -> novelLabels
        ExploreKind.ALL -> emptyMap()
    }
    val filterOptions = sourceLabels.values.groupingBy { it }.eachCount().toSortedMap().map { (label, count) ->
        label to count
    }
    val selectedSourceActive = (selectedSourceId.isNotBlank()) &&
        ((kind == ExploreKind.ALL) || (selectedSourceKind == kind.name))
    val filteredVideoProviders = videoProviders.filter { provider ->
        val sourceKind = if (dev.asfakul.yumeiro.ui.screens.online.ExtensionShelf.videoMedia(provider) == ExtensionShelf.Media.ANIME) {
            ExploreKind.VIDEO
        } else {
            ExploreKind.STREAMING
        }
        val isPinned = (!onlyPinned) || (section != ExploreSection.SEARCH) ||
            ("${sourceKind.name}|${provider.name}" in pinnedSources) ||
            ("VIDEO|${provider.name}" in pinnedSources)
        val kindMatches = kind == ExploreKind.ALL || kind == sourceKind
        val matchesFilters = ExploreSourceFilter.includes(
            if (kind == ExploreKind.ALL) allFilters else videoFilters,
            videoLabels[provider.name].orEmpty(),
        )
        val matchesSource = ExploreSourceFilter.includesSource(
            selectedSourceActive, kind.name, selectedSourceKind, selectedSourceId, sourceKind.name, provider.name,
        )
        isPinned && kindMatches && matchesFilters && matchesSource
    }
    val filteredMangaProviders = mangaProviders.filter { provider ->
        val isPinned = (!onlyPinned) || (section != ExploreSection.SEARCH) || ("MANGA|${provider.id}" in pinnedSources)
        val matchesFilters = ExploreSourceFilter.includes(
            if (kind == ExploreKind.ALL) allFilters else mangaFilters,
            mangaLabels[provider.id].orEmpty(),
        )
        val matchesSource = ExploreSourceFilter.includesSource(
            selectedSourceActive, kind.name, selectedSourceKind, selectedSourceId, ExploreKind.MANGA.name, provider.id,
        )
        isPinned && matchesFilters && matchesSource
    }
    val filteredNovelPlugins = novelPlugins.filter { (id, _, _, _, _, _, _, _, _, _) ->
        val isPinned = (!onlyPinned) || (section != ExploreSection.SEARCH) || ("NOVELS|$id" in pinnedSources)
        val matchesFilters = ExploreSourceFilter.includes(
            if (kind == ExploreKind.ALL) allFilters else novelFilters,
            novelLabels[id].orEmpty(),
        )
        val matchesSource = ExploreSourceFilter.includesSource(
            selectedSourceActive, kind.name, selectedSourceKind, selectedSourceId, ExploreKind.NOVELS.name, id,
        )
        isPinned && matchesFilters && matchesSource
    }
    val feedTargets = buildList {
        if ((kind == ExploreKind.ALL) || (kind == ExploreKind.VIDEO) || (kind == ExploreKind.STREAMING)) filteredVideoProviders.forEach {
            val sourceKind = if (dev.asfakul.yumeiro.ui.screens.online.ExtensionShelf.videoMedia(it) == ExtensionShelf.Media.ANIME) "VIDEO" else "STREAMING"
            add(dev.asfakul.yumeiro.fork.ExploreSavedQuery(sourceKind, it.name, it.name, submitted))
        }
        if ((kind == ExploreKind.ALL) || (kind == ExploreKind.MANGA)) filteredMangaProviders.forEach {
            add(dev.asfakul.yumeiro.fork.ExploreSavedQuery("MANGA", it.id, ExploreSourceFilter.displayName(it.name, it.id), submitted))
        }
        if ((kind == ExploreKind.ALL) || (kind == ExploreKind.NOVELS)) filteredNovelPlugins.forEach { plugin ->
            add(dev.asfakul.yumeiro.fork.ExploreSavedQuery("NOVELS", plugin.id, ExploreSourceFilter.displayName(plugin.name, plugin.id), submitted))
        }
    }
    val tachiyomi by dev.asfakul.yumeiro.sources.tachiyomi.TachiyomiExtensions.state.collectAsState()
    val mangaIcons = remember(tachiyomi.installed) {
        tachiyomi.installed.flatMap { ext -> ext.sourceIds.map { id -> "mihon:$id" to ext.iconUrl } }.toMap()
    }
    fun videoSource(source: com.lagradost.cloudstream3.MainAPI): ExploreSourceDescriptor {
        val firstPage = runCatching { source.mainPage.firstOrNull() }.getOrNull()
        val sourceKind = if (ExtensionShelf.videoMedia(source) == ExtensionShelf.Media.ANIME) ExploreKind.VIDEO else ExploreKind.STREAMING
        return ExploreSourceDescriptor(
            source.name, source.name, source.lang, SourceHub.ecosystemOf(source).label, sourceKind,
            icon = null, adult = dev.asfakul.yumeiro.online.AdultContent.isAdultApi(source.name),
            browse = if (firstPage == null) null else onBrowseVideo?.let { open -> { open(source.name, firstPage.name, firstPage.data) } },
            browseLabel = firstPage?.name,
        )
    }
    fun mangaSource(source: MangaProvider) = ExploreSourceDescriptor(
        source.id, ExploreSourceFilter.displayName(source.name, source.id), source.lang, source.ecosystem, ExploreKind.MANGA,
        icon = mangaIcons[source.id]?.replace("%size%", "64") ?: ExtensionLogos.pick(null, source.baseUrl),
        adult = source.nsfw, browse = onBrowseManga?.let { open -> { open(source.id) } }, browseLabel = "Catálogo",
    )
    fun novelSource(source: NovelPlugin) = ExploreSourceDescriptor(
        source.id, ExploreSourceFilter.displayName(source.name, source.id), source.languageCode ?: source.language, source.formatLabel, ExploreKind.NOVELS,
        icon = source.iconUrl.takeIf { it.startsWith("http") } ?: ExtensionLogos.pick(null, source.site),
        browse = onBrowseNovel?.let { open -> { open(source.id) } }, browseLabel = "Catálogo",
    )
    val availableFeedSources = remember(videoProviders, mangaProviders, novelPlugins, mangaIcons) {
        buildList {
            videoProviders.forEach { source ->
                val category = if (ExtensionShelf.videoMedia(source) == ExtensionShelf.Media.ANIME) "VIDEO" else "STREAMING"
                if (runCatching { source.mainPage.isNotEmpty() }.getOrDefault(false)) {
                    add(dev.asfakul.yumeiro.fork.ExploreFeedSource(category, source.name, source.name, source.lang))
                }
            }
            mangaProviders.filter { it.supportsLatest }.forEach { source ->
                add(dev.asfakul.yumeiro.fork.ExploreFeedSource("MANGA", source.id, source.name, source.lang, mangaIcons[source.id]))
            }
            novelPlugins.forEach { source ->
                add(dev.asfakul.yumeiro.fork.ExploreFeedSource("NOVELS", source.id, source.name, source.language, source.iconUrl))
            }
        }.distinctBy { it.key }
    }
    // forkbycarl PERF-1: built only on the Sources tab and only when its inputs change (it ran on every recomposition,
    // also while search results streamed in, which made the search lag).
    val sourceCatalog = remember(section, kind, sourceQuery, videoProviders, mangaProviders, novelPlugins, mangaIcons) { if (section != ExploreSection.SOURCES) emptyList() else (if (kind == ExploreKind.ALL) {
        buildList {
            videoProviders.forEach { add(videoSource(it)) }
            mangaProviders.forEach { add(mangaSource(it)) }
            novelPlugins.forEach { add(novelSource(it)) }
        }
    } else when (kind) {
        ExploreKind.VIDEO -> videoProviders.map(::videoSource)
        ExploreKind.STREAMING -> videoProviders.map(::videoSource)
        ExploreKind.MANGA -> mangaProviders.map(::mangaSource)
        ExploreKind.NOVELS -> novelPlugins.map(::novelSource)
        ExploreKind.ALL -> emptyList()
    }).filter { kind == ExploreKind.ALL || it.kind == kind }.filter {
        ExploreSourceFilter.matches(sourceQuery, it.name, it.language, it.ecosystem) ||
            dev.asfakul.yumeiro.fork.ExploreSourceSections.languageName(dev.asfakul.yumeiro.fork.ExploreSourceSections.languageKey(it.language))
                .contains(sourceQuery.trim(), ignoreCase = true)
    } }
    val manageSources = when (kind) {
        ExploreKind.ALL -> tr(R.string.as_sources, "Sources") to onOpenMangaSources
        ExploreKind.VIDEO -> tr(R.string.extensions, "Extensions") to onOpenExtensions
        ExploreKind.STREAMING -> tr(R.string.extensions, "Extensions") to onOpenExtensions
        ExploreKind.MANGA -> tr(R.string.as_sources, "Sources") to onOpenMangaSources
        ExploreKind.NOVELS -> tr(R.string.novel_sources, "Novel sources") to onOpenNovelSources
    }
    val searchScope = listOf(submitted, kind, section, selectedSourceId, selectedFilters, onlyPinned)
    var selectionMode by remember(searchScope) { mutableStateOf(false) }
    var selectedKeys by remember(searchScope) { mutableStateOf(emptySet<String>()) }
    var categoryBatch by remember(searchScope) { mutableStateOf(emptyList<ExploreSelection>()) }

    fun clearSelection() {
        selectionMode = false
        selectedKeys = emptySet()
    }
    BackHandler(enabled = selectionMode) { clearSelection() }

    val toggleSelection: (ExploreSelection) -> Unit = { item ->
        selectionMode = true
        selectedKeys = if (item.key in selectedKeys) selectedKeys - item.key else selectedKeys + item.key
    }

    val selectSource: (ExploreKind, String, String) -> Unit = { sourceKind, key, name ->
        kind = sourceKind
        selectedSourceId = key
        selectedSourceKind = sourceKind.name
        selectedSourceName = name
        when (sourceKind) {
            ExploreKind.ALL -> allFilters = emptySet()
            ExploreKind.VIDEO -> videoFilters = emptySet()
            ExploreKind.STREAMING -> videoFilters = emptySet()
            ExploreKind.MANGA -> mangaFilters = emptySet()
            ExploreKind.NOVELS -> novelFilters = emptySet()
        }
        section = ExploreSection.SEARCH
    }

    LaunchedEffect(query, kind, section) {
        if (section != ExploreSection.SEARCH) return@LaunchedEffect
        val q = query.trim()
        if (q.length < 2) {
            submitted = ""
            return@LaunchedEffect
        }
        delay(450.milliseconds)
        submitted = q
    }

    // Only the kind on screen is searched (before, all three ran at once and competed for the same connections).
    val scope = rememberCoroutineScope()
    val searchVideo = section == ExploreSection.SEARCH && kind in setOf(ExploreKind.ALL, ExploreKind.VIDEO, ExploreKind.STREAMING)
    val searchManga = section == ExploreSection.SEARCH && kind in setOf(ExploreKind.ALL, ExploreKind.MANGA)
    val searchNovels = section == ExploreSection.SEARCH && kind in setOf(ExploreKind.ALL, ExploreKind.NOVELS)
    val latestVideo = rememberUpdatedState(filteredVideoProviders)

    suspend fun searchVideoBatch(q: String, batch: List<com.lagradost.cloudstream3.MainAPI>, retry: Boolean, still: () -> Boolean) {
        batch.forEach { videoResults[it.name] = ExploreResult.Loading }
        OnlineRepository.search(q, batch, retry = retry).collect { update ->
            if (!still()) return@collect
            videoResults[update.api] = if (update.error != null) ExploreResult.Failed(update.error)
            else ExploreResult.Ready(
                if (adult) update.items
                else update.items.filterNot { dev.asfakul.yumeiro.online.AdultContent.isAdultType(it.type) },
            )
        }
    }

    suspend fun searchMangaOne(q: String, provider: MangaProvider, gate: Semaphore) {
        mangaResults[provider.id] = ExploreResult.Loading
        // Throwable, not only Exception: an incompatible extension throws an Error (a missing class or method), and one
        // of them among hundreds of sources closed the app. The hard limit frees the turn of a source that hangs.
        val result: ExploreResult<MangaItem> = try {
            val items = gate.withPermit { dev.asfakul.yumeiro.fork.UpdateGuard.limit(30_000) { provider.search(q, 1).items } }
            if (items == null) ExploreResult.Failed("La fuente no respondió a tiempo") else ExploreResult.Ready(items)
        } catch (e: OutOfMemoryError) {
            throw e
        } catch (e: Throwable) {
            if (!currentCoroutineContext().isActive) throw e
            android.util.Log.w("Explore", "search failed: ${provider.name}", e)
            dev.asfakul.yumeiro.diagnostics.CrashLog.nonFatal("Extension search: ${provider.name}", e)
            ExploreResult.Failed(OnlineErrors.friendly(e), dev.asfakul.yumeiro.online.web.CloudflareBlockedException.urlOf(e))
        }
        mangaResults[provider.id] = result
    }

    suspend fun searchNovelBatch(q: String, ids: Set<String>) {
        ids.forEach { novelResults[it] = ExploreResult.Loading }
        NovelSources.searchAll(context, q, only = ids).forEach { group ->
            novelResults[group.plugin.id] = group.error?.let { ExploreResult.Failed(it) } ?: ExploreResult.Ready(group.items)
        }
    }

    // Video: like the app's own search, the words start the search and sources that finish loading later (Aniyomi,
    // CloudStream, Stremio…) join it, instead of cancelling it and starting over each time one more loads.
    LaunchedEffect(submitted, searchVideo) {
        videoResults.clear()
        if (!searchVideo || submitted.isBlank()) return@LaunchedEffect
        val q = submitted
        val started = mutableSetOf<String>()
        coroutineScope {
            snapshotFlow { latestVideo.value }.collect { now ->
                val step = dev.asfakul.yumeiro.online.SearchJoin.plan(started, now.map { it.name })
                step.drop.forEach { videoResults.remove(it); started.remove(it) }
                val batch = now.filter { it.name in step.start }
                if (batch.isEmpty()) return@collect
                started += step.start
                this@coroutineScope.launch { searchVideoBatch(q, batch, retry = false) { true } }
            }
        }
    }

    // A site's browser check was just passed: its sources that failed or found nothing are asked again.
    LaunchedEffect(submitted, searchVideo) {
        if (!searchVideo || submitted.isBlank()) return@LaunchedEffect
        val q = submitted
        dev.asfakul.yumeiro.online.web.VerificationCenter.passed.collect { host ->
            val again = latestVideo.value.filter { api ->
                dev.asfakul.yumeiro.online.web.SitePass.matches(runCatching { api.mainUrl }.getOrNull(), host) &&
                    videoResults[api.name].let { it is ExploreResult.Failed || (it is ExploreResult.Ready && it.items.isEmpty()) }
            }
            if (again.isNotEmpty()) scope.launch { searchVideoBatch(q, again, retry = true) { submitted == q } }
        }
    }

    LaunchedEffect(submitted, searchManga, filteredMangaProviders.map { it.id }) {
        mangaResults.clear()
        if (!searchManga || submitted.isBlank() || filteredMangaProviders.isEmpty()) return@LaunchedEffect
        val gate = Semaphore(5)
        coroutineScope { filteredMangaProviders.forEach { provider -> launch { searchMangaOne(submitted, provider, gate) } } }
    }

    LaunchedEffect(submitted, searchNovels, filteredNovelPlugins.map { it.id }) {
        novelResults.clear()
        if (!searchNovels || submitted.isBlank() || filteredNovelPlugins.isEmpty()) return@LaunchedEffect
        searchNovelBatch(submitted, filteredNovelPlugins.mapTo(mutableSetOf()) { it.id })
    }

    val selectableResults = if (section == ExploreSection.SEARCH && submitted.length >= 2) {
        buildList {
            if (searchVideo) filteredVideoProviders.forEach { source ->
                (videoResults[source.name] as? ExploreResult.Ready)?.items?.forEach { add(ExploreSelection.Video(it)) }
            }
            if (searchManga) filteredMangaProviders.forEach { source ->
                (mangaResults[source.id] as? ExploreResult.Ready)?.items?.forEach { add(ExploreSelection.Manga(it)) }
            }
            if (searchNovels) filteredNovelPlugins.forEach { source ->
                (novelResults[source.id] as? ExploreResult.Ready)?.items?.forEach { add(ExploreSelection.Novel(it)) }
            }
        }.associateBy { it.key }
    } else emptyMap()
    val selectedResults = selectedKeys.mapNotNull(selectableResults::get)

    if (categoryBatch.isNotEmpty()) {
        ExploreBatchCategoryPicker(
            items = categoryBatch,
            onDismiss = { categoryBatch = emptyList() },
            onSave = { groups, choices ->
                try {
                    groups.forEach { (domain, items) -> addExploreBatch(context, domain, items, choices.getValue(domain)) }
                    AppMessages.success(context, "${categoryBatch.size} títulos añadidos a la biblioteca")
                    clearSelection()
                } catch (e: Exception) {
                    android.util.Log.w("Explore", "Could not add selected titles", e)
                    AppMessages.info(context, "No se completó la operación. Puedes volver a intentarlo.")
                }
                categoryBatch = emptyList()
            },
        )
    }

    /** "Reintentar": asks again only the sources of this kind that failed. */
    val retryFailed: () -> Unit = {
        val q = submitted
        when (kind) {
            ExploreKind.ALL -> {
                val videos = filteredVideoProviders.filter { videoResults[it.name] is ExploreResult.Failed }
                val mangas = filteredMangaProviders.filter { mangaResults[it.id] is ExploreResult.Failed }
                val novels = buildSet {
                    filteredNovelPlugins.forEach { if (novelResults[it.id] is ExploreResult.Failed) add(it.id) }
                }
                if (videos.isNotEmpty()) scope.launch { searchVideoBatch(q, videos, retry = true) { submitted == q } }
                if (mangas.isNotEmpty()) scope.launch {
                    val gate = Semaphore(5)
                    coroutineScope { mangas.forEach { provider -> launch { searchMangaOne(q, provider, gate) } } }
                }
                if (novels.isNotEmpty()) scope.launch { searchNovelBatch(q, novels) }
            }
            ExploreKind.VIDEO, ExploreKind.STREAMING -> {
                val again = filteredVideoProviders.filter { videoResults[it.name] is ExploreResult.Failed }
                if (again.isNotEmpty()) scope.launch { searchVideoBatch(q, again, retry = true) { submitted == q } }
            }
            ExploreKind.MANGA -> {
                val again = filteredMangaProviders.filter { mangaResults[it.id] is ExploreResult.Failed }
                if (again.isNotEmpty()) scope.launch {
                    val gate = Semaphore(5)
                    coroutineScope { again.forEach { provider -> launch { searchMangaOne(q, provider, gate) } } }
                }
            }
            ExploreKind.NOVELS -> {
                val ids = buildSet {
                    filteredNovelPlugins.forEach { if (novelResults[it.id] is ExploreResult.Failed) add(it.id) }
                }
                if (ids.isNotEmpty()) scope.launch { searchNovelBatch(q, ids) }
            }
        }
    }

    Column(Modifier.fillMaxSize().imePadding().testTag("explore_screen")) {
        if (section == ExploreSection.SEARCH || section == ExploreSection.SOURCES) {
            SubPageHeader(
                title = fixedKind?.label ?: tr(R.string.explore, "Explore"),
                onBack = { if (selectionMode) clearSelection() else if (section == homeSection) onBack() else section = homeSection },
            )
        }
        if (section != ExploreSection.MIGRATION && (fixedKind == null || section == ExploreSection.SEARCH || (section == ExploreSection.NEWS && selectedSourceActive))) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(ExploreKind.entries.filter { fixedKind == null && (section != ExploreSection.EXTENSIONS || it != ExploreKind.ALL) }, key = { it.name }) { item ->
                    FilterPill(
                        item.label,
                        selected = kind == item,
                        onClick = {
                            if (kind != item) {
                                kind = item
                                selectedSourceId = ""
                                selectedSourceKind = ""
                                selectedSourceName = ""
                            }
                        },
                        testTag = item.tag,
                    )
                }
                if (section == ExploreSection.NEWS && selectedSourceActive) {
                    item("selected_news_source") {
                        FilterPill(
                            "Fuente: $selectedSourceName",
                            selected = true,
                            onClick = {
                                selectedSourceId = ""
                                selectedSourceKind = ""
                                selectedSourceName = ""
                            },
                            testTag = "explore_news_source_filter",
                        )
                    }
                }
                if (section == ExploreSection.SEARCH) {
                    item("pinned_only") {
                        FilterPill("Solo fijadas", onlyPinned, { onlyPinned = !onlyPinned }, testTag = "explore_filter_pinned_only")
                    }
                }
            }
        }

        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp)) {
            val tabs = listOf(
                Triple(ExploreSection.SOURCES, "Fuentes", "explore_tab_sources"),
                Triple(ExploreSection.NEWS, "Novedades", "explore_tab_news"),
                Triple(ExploreSection.EXTENSIONS, "Extensiones", "explore_tab_extensions"),
                Triple(ExploreSection.MIGRATION, "Migrar", "explore_tab_migration"),
                Triple(ExploreSection.SEARCH, tr(R.string.search, "Search"), "explore_tab_search"),
            )
            items(tabs.filter { fixedKind == null || it.first != ExploreSection.MIGRATION }, key = { it.third }) { (tab, label, tag) ->
                androidx.compose.material3.Tab(
                    selected = section == tab,
                    onClick = {
                        if (tab == ExploreSection.EXTENSIONS && kind == ExploreKind.ALL) kind = ExploreKind.VIDEO
                        section = tab
                    },
                    modifier = Modifier.testTag(tag),
                    text = {
                        val feature = when (tab) {
                            ExploreSection.EXTENSIONS -> dev.asfakul.yumeiro.ui.components.FeatureNovelty.EXTENSIONS
                            ExploreSection.MIGRATION -> dev.asfakul.yumeiro.ui.components.FeatureNovelty.MIGRATION
                            else -> null
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(label, maxLines = 1)
                            if (dev.asfakul.yumeiro.ui.components.FeatureNovelties.hasUnseen(listOfNotNull(feature))) {
                                dev.asfakul.yumeiro.ui.components.NewFeatureDot()
                            }
                        }
                    },
                    selectedContentColor = SpotifyGreen,
                    unselectedContentColor = TextSecondary,
                )
            }
        }
        androidx.compose.material3.HorizontalDivider(color = DarkOutline)
        if (section == ExploreSection.SEARCH || section == ExploreSection.SOURCES) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = if (section == ExploreSection.SEARCH) query else sourceQuery,
                    onValueChange = { value ->
                        if (section == ExploreSection.SEARCH) query = value.take(120) else sourceQuery = value.take(120)
                    },
                    placeholder = {
                        Text(
                            if (section == ExploreSection.SEARCH) "Anime, manga, series o novelas" else tr(R.string.name_language_or_source, "Name, language or source"),
                            color = TextTertiary,
                            fontSize = 13.sp,
                        )
                    },
                    leadingIcon = { Icon(Icons.Default.Search, null, tint = SpotifyGreen, modifier = Modifier.size(20.dp)) },
                    trailingIcon = {
                        val value = if (section == ExploreSection.SEARCH) query else sourceQuery
                        if (value.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    if (section == ExploreSection.SEARCH) { query = ""; submitted = "" } else sourceQuery = ""
                                },
                            ) {
                                Icon(Icons.Default.Close, tr(R.string.clear, "Clear"), tint = TextSecondary)
                            }
                        }
                    },
                    singleLine = true,
                    shape = yuRound(24),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            if (section == ExploreSection.SEARCH) submitted = query.trim()
                            keyboard?.hide()
                        },
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = SpotifyGreen,
                        unfocusedBorderColor = DarkOutline,
                        focusedContainerColor = GlassFill,
                        unfocusedContainerColor = GlassFill,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                    ),
                    modifier = Modifier.weight(1f)
                        .testTag(if (section == ExploreSection.SEARCH) "explore_search_input" else "explore_source_search_input"),
                )
                if (section == ExploreSection.SOURCES && fixedKind == null) {
                    LocalSourceAddButton { media ->
                        kind = if (media == LocalSources.Media.NOVEL) ExploreKind.NOVELS else ExploreKind.MANGA
                        sourceQuery = ""
                    }
                }
            }
        }

        if (selectionMode) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = ::clearSelection) {
                    Icon(Icons.Default.Close, "Cancelar selección", tint = TextSecondary)
                }
                Text("${selectedResults.size}", color = TextPrimary, modifier = Modifier.weight(1f))
                IconButton(onClick = { selectedKeys = selectableResults.keys }, enabled = selectableResults.isNotEmpty()) {
                    Icon(Icons.Default.DoneAll, "Seleccionar todos")
                }
                IconButton(
                    onClick = { selectedKeys = selectableResults.keys - selectedKeys },
                    enabled = selectableResults.isNotEmpty(),
                ) {
                    Icon(Icons.Default.SwapHoriz, "Invertir selección")
                }
                TextButton(
                    onClick = { categoryBatch = selectedResults },
                    enabled = selectedResults.isNotEmpty(),
                    modifier = Modifier.testTag("explore_save_selected"),
                ) { Text("Añadir a categoría", color = if (selectedResults.isEmpty()) TextTertiary else SpotifyGreen) }
            }
        }

        if (section == ExploreSection.EXTENSIONS) {
            if (extensionsContent != null) extensionsContent(kind.name) { section = ExploreSection.SEARCH }
            else StateMessage(Icons.AutoMirrored.Filled.MenuBook, "Extensiones", "Abre el administrador de extensiones.", primary = "Abrir" to onOpenExtensions)
        } else if (section == ExploreSection.NEWS) {
            ExploreSavedFeedScreen(
                kind = kind.name,
                sourceKind = selectedSourceKind.takeIf { selectedSourceActive },
                sourceId = selectedSourceId.takeIf { selectedSourceActive },
                availableSources = availableFeedSources,
                onOpenVideo = onOpenVideo,
                onOpenManga = onOpenManga,
                onOpenNovel = onOpenNovel,
            )
        } else if (section == ExploreSection.MIGRATION) {
            if (migrationContent != null) migrationContent { section = ExploreSection.SEARCH }
            else StateMessage(Icons.AutoMirrored.Filled.MenuBook, "Migrar", "Abre tu biblioteca manga para elegir obras y migrar su fuente.", primary = "Abrir" to onOpenMigration)
        }

        if (section == ExploreSection.SOURCES) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (kind == ExploreKind.ALL) {
                    item("manage_video") { FilterPill(tr(R.string.extensions, "Extensions"), onClick = onOpenExtensions, testTag = "explore_manage_video_sources") }
                    item("manage_manga") { FilterPill(tr(R.string.as_sources, "Sources"), onClick = onOpenMangaSources, testTag = "explore_manage_manga_sources") }
                    item("manage_novels") { FilterPill(tr(R.string.novel_sources, "Novel sources"), onClick = onOpenNovelSources, testTag = "explore_manage_novel_sources") }
                } else {
                    item("manage") {
                        FilterPill(manageSources.first, onClick = manageSources.second, testTag = "explore_manage_sources")
                    }
                }
                item("compact_sources") {
                    FilterPill("Compacto", compactSources, { compactSources = !compactSources }, testTag = "explore_sources_compact")
                }
            }
            ExploreSourceCatalog(
                sources = sourceCatalog,
                emptyAction = manageSources,
                showKind = kind == ExploreKind.ALL,
                compact = compactSources,
            ) { source ->
                dev.asfakul.yumeiro.fork.ExploreSourcePrefs.used(context, source.prefId)
                selectSource(source.kind, source.key, source.name)
            }
        } else if (section == ExploreSection.SEARCH) {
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
                    val tag = "explore_filter_" + label.lowercase().replace(EXPLORE_TAG_SEPARATOR, "_").trim('_')
                    FilterPill(
                        "$label · $count",
                        selected,
                        { updateFilters(if (selected) selectedFilters - label else selectedFilters + label) },
                        testTag = tag,
                    )
                }
                item("with_results") {
                    FilterPill(
                        "Solo con resultados",
                        onlyWithResults,
                        { onlyWithResults = !onlyWithResults },
                        testTag = "explore_filter_with_results",
                    )
                }
            }
            if (section == ExploreSection.SEARCH && submitted.length < 2 && searchHistory.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    item("history_label") { Text("Recientes", color = TextSecondary, fontSize = 12.sp) }
                    items(searchHistory, key = { it }) { term ->
                        FilterPill(term, selected = false, onClick = { query = term; submitted = term }, testTag = "explore_history_item")
                    }
                    item("history_clear") {
                        TextButton(onClick = { searchHistory = emptyList(); ExploreSearchHistory.clear(context) }) {
                            Text("Borrar", color = TextTertiary, fontSize = 12.sp)
                        }
                    }
                }
            }
            if (selectedSourceActive) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item("selected") {
                        FilterPill(
                            "Solo: $selectedSourceName",
                            selected = true,
                            onClick = {
                                selectedSourceId = ""
                                selectedSourceKind = ""
                                selectedSourceName = ""
                            },
                            testTag = "explore_selected_source",
                        )
                    }
                }
            }
            if (!selectionMode && submitted.length >= 2 && feedTargets.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = {
                        val added = dev.asfakul.yumeiro.fork.ExploreSavedFeeds.add(context, feedTargets)
                        if (added > 0) dev.asfakul.yumeiro.ui.components.AppMessages.success(context, "$added búsquedas añadidas al feed")
                        else dev.asfakul.yumeiro.ui.components.AppMessages.info(context, "Esta búsqueda ya está en tu feed")
                    }, modifier = Modifier.testTag("explore_follow_search")) {
                        Text("Seguir búsqueda · ${feedTargets.size} fuentes", color = SpotifyGreen)
                    }
                    Spacer(Modifier.weight(1f))
                    if (selectableResults.isNotEmpty()) {
                        TextButton(onClick = { selectionMode = true; keyboard?.hide() }) {
                            Text("Seleccionar", color = SpotifyGreen)
                        }
                    }
                }
            }

            if (submitted.length < 2) {
                StateMessage(
                    Icons.Default.Search,
                    "Busca en tus fuentes",
                    "Escribe al menos dos caracteres y elige Todo, Anime, Streaming, Manga o Novelas.",
                    testTag = "explore_prompt",
                )
            } else {
                when (kind) {
                    ExploreKind.ALL -> ExploreMixedResults(
                        videoEntries = filteredVideoProviders.filter {
                            ExtensionShelf.videoMedia(it) == ExtensionShelf.Media.ANIME
                        }.map { source ->
                            ExploreSourceResult(source.name, source.name, videoResults[source.name] ?: ExploreResult.Loading)
                        },
                        streamingEntries = filteredVideoProviders.filter {
                            ExtensionShelf.videoMedia(it) == ExtensionShelf.Media.STREAMING
                        }.map { source ->
                            ExploreSourceResult(source.name, source.name, videoResults[source.name] ?: ExploreResult.Loading)
                        },
                        mangaEntries = filteredMangaProviders.map { source ->
                            ExploreSourceResult(
                                source.id,
                                ExploreSourceFilter.displayName(source.name, source.id),
                                mangaResults[source.id] ?: ExploreResult.Loading,
                            )
                        },
                        novelEntries = filteredNovelPlugins.map { source ->
                            ExploreSourceResult(
                                source.id,
                                ExploreSourceFilter.displayName(source.name, source.id),
                                novelResults[source.id] ?: ExploreResult.Loading,
                            )
                        },
                        onlyWithResults = onlyWithResults,
                        onRetry = retryFailed,
                        onSelectSource = selectSource,
                        onOpenVideo = onOpenVideo,
                        onOpenManga = onOpenManga,
                        onOpenNovel = onOpenNovel,
                        selectionMode = selectionMode,
                        selectedKeys = selectedKeys,
                        onToggleSelection = toggleSelection,
                    )
                    ExploreKind.MANGA -> ExploreResults(
                        entries = filteredMangaProviders.map { source ->
                            ExploreSourceResult(
                                source.id,
                                ExploreSourceFilter.displayName(source.name, source.id),
                                mangaResults[source.id] ?: ExploreResult.Loading,
                            )
                        },
                        query = submitted,
                        sourceKind = ExploreKind.MANGA,
                        onSelectSource = selectSource,
                        onRetry = retryFailed,
                        emptyTitle = "No hay fuentes de manga",
                        emptyBody = "Instala o activa fuentes desde Fuentes para buscar manga.",
                        emptyAction = tr(R.string.as_sources, "Sources") to onOpenMangaSources,
                        itemKey = { "${it.providerId}|${it.url}" },
                    ) { item ->
                        val selection = ExploreSelection.Manga(item)
                        ExploreCover(
                            item.title, item.cover, item.providerId,
                            onClick = { if (selectionMode) toggleSelection(selection) else onOpenManga(item) },
                            manga = item, selected = selection.key in selectedKeys,
                        ) { toggleSelection(selection) }
                    }
                    ExploreKind.VIDEO, ExploreKind.STREAMING -> if (filteredVideoProviders.isEmpty() && !engine.ready) StateMessage(
                        Icons.Default.Search,
                        "Cargando extensiones…",
                        "Las fuentes de Aniyomi, CloudStream y otras todavía se están cargando. La búsqueda empieza sola cuando estén listas.",
                        testTag = "explore_loading_sources",
                    ) else ExploreResults(
                        entries = filteredVideoProviders.map { source ->
                            ExploreSourceResult(source.name, source.name, videoResults[source.name] ?: ExploreResult.Loading)
                        },
                        query = submitted,
                        sourceKind = kind,
                        onSelectSource = selectSource,
                        onRetry = retryFailed,
                        emptyTitle = if (kind == ExploreKind.VIDEO) "No hay fuentes de anime" else "No hay fuentes de streaming",
                        emptyBody = if (kind == ExploreKind.VIDEO) "Instala extensiones de anime para buscar." else "Instala fuentes para buscar series y películas.",
                        emptyAction = tr(R.string.extensions, "Extensions") to onOpenExtensions,
                        itemKey = { it.key },
                    ) { item ->
                        val selection = ExploreSelection.Video(item)
                        ExploreCover(
                            item.name, item.posterUrl, item.api, item.posterHeaders,
                            onClick = {
                                if (selectionMode) toggleSelection(selection) else {
                                    OnlineRepository.previews[item.key] = item
                                    onOpenVideo(item)
                                }
                            },
                            selected = selection.key in selectedKeys,
                        ) { toggleSelection(selection) }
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
                        sourceKind = ExploreKind.NOVELS,
                        onSelectSource = selectSource,
                        onRetry = retryFailed,
                        emptyTitle = "No hay fuentes de novelas",
                        emptyBody = "Instala plugins o fuentes de novelas para empezar.",
                        emptyAction = tr(R.string.novel_sources, "Novel sources") to onOpenNovelSources,
                        itemKey = { "${it.pluginId}|${it.path}" },
                    ) { item ->
                        val selection = ExploreSelection.Novel(item)
                        ExploreCover(
                            item.name, item.cover, item.pluginId,
                            onClick = { if (selectionMode) toggleSelection(selection) else onOpenNovel(item) },
                            novel = true, selected = selection.key in selectedKeys,
                        ) { toggleSelection(selection) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExploreBatchCategoryPicker(
    items: List<ExploreSelection>,
    onDismiss: () -> Unit,
    onSave: (Map<Domain, List<ExploreSelection>>, Map<Domain, List<String>>) -> Unit,
) {
    val context = LocalContext.current
    val groups = remember(items) { items.groupBy { it.domain } }
    var choices by remember(items) { mutableStateOf(emptyMap<Domain, List<String>>()) }
    var index by remember(items) { mutableStateOf(0) }
    var ready by remember(items) { mutableStateOf(false) }
    LaunchedEffect(items) {
        withContext(Dispatchers.IO) {
            groups.keys.forEach { domain ->
                LibraryCategories.Store.ensureLoaded(context, domain)
                when (domain) {
                    Domain.VIDEO -> OnlineBookmarks.ensureLoaded(context)
                    Domain.MANGA -> MangaLibrary.load(context)
                    Domain.NOVEL -> NovelLibrary.ensureLoaded(context)
                }
            }
        }
        ready = true
    }
    if (!ready) return
    val domain = groups.keys.elementAt(index)
    val label = when (domain) {
        Domain.VIDEO -> "Vídeos"
        Domain.MANGA -> "Manga"
        Domain.NOVEL -> "Novelas"
    }
    key(domain) {
        CategoryPickSheet(
            domain = domain,
            title = "$label · ${groups.getValue(domain).size} títulos",
            initial = emptySet(),
            onDismiss = {
                when {
                    domain !in choices -> onDismiss()
                    index == groups.size - 1 -> onSave(groups, choices)
                    else -> index++
                }
            },
            onRemove = null,
            onSave = { choices = choices + (domain to it) },
        )
    }
}

private val EXPLORE_TAG_SEPARATOR = Regex("[^a-z0-9]+")

private fun addExploreBatch(
    context: Context,
    domain: Domain,
    items: List<ExploreSelection>,
    picked: List<String>,
) {
    val videoPick = LibraryCategories.videoPick(picked)
    val keys = items.map { selection ->
        when (selection) {
            is ExploreSelection.Video -> {
                val item = selection.item
                val bookmark = OnlineBookmarks.get(item.api, item.url)
                val status = videoPick.status.takeUnless { it == OnlineBookmarks.Status.NONE }
                if (bookmark == null) {
                    val initial = status ?: if (videoPick.favorite) OnlineBookmarks.Status.NONE else OnlineBookmarks.Status.PLAN
                    OnlineBookmarks.save(context, item, initial)
                } else if (status != null && status != bookmark.status) {
                    OnlineBookmarks.setStatus(context, item.api, item.url, status)
                }
                if (videoPick.favorite && bookmark?.favorite != true) {
                    OnlineBookmarks.setFavorite(context, item.api, item.url, true)
                }
                item.key
            }
            is ExploreSelection.Manga -> {
                val item = selection.item
                if (MangaLibrary.get(item.providerId, item.url)?.saved != true) MangaLibrary.toggleSaved(context, item)
                selection.key
            }
            is ExploreSelection.Novel -> {
                val item = selection.item
                if (NovelLibrary.get(item.pluginId, item.path)?.saved != true) NovelLibrary.setSaved(context, item, saved = true)
                selection.key
            }
        }
    }
    val categoryIds = if (domain == Domain.VIDEO) videoPick.custom else picked.toSet()
    if (categoryIds.isNotEmpty()) {
        LibraryCategories.Store.update(context, domain) { data ->
            val validIds = data.categories.mapTo(HashSet()) { it.id }.intersect(categoryIds)
            if (validIds.isEmpty()) data else data.copy(members = data.members.toMutableMap().apply {
                keys.forEach { key -> put(key, data.of(key) + validIds) }
            })
        }
    }
}

@Composable
private fun LocalSourceAddButton(onAdded: (LocalSources.Media) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showDialog by rememberSaveable { mutableStateOf(false) }
    var pendingFolder by rememberSaveable { mutableStateOf<LocalSources.Media?>(null) }
    var saving by remember { mutableStateOf(false) }

    fun save(media: LocalSources.Media, action: () -> Unit) {
        saving = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) { action() }
                onAdded(media)
                AppMessages.success(context, "Fuente local añadida")
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                AppMessages.error(context, OnlineErrors.friendly(error))
            } finally {
                saving = false
            }
        }
    }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val media = pendingFolder
        pendingFolder = null
        if (uri != null && media != null) save(media) { LocalSources.setFolder(context, media, uri) }
    }
    val filesPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) save(LocalSources.Media.MANGA) { LocalSources.addMangaFiles(context, uris) }
    }

    IconButton(onClick = { showDialog = true }, enabled = !saving, modifier = Modifier.testTag("explore_add_local")) {
        Icon(Icons.Default.Add, "Añadir", tint = SpotifyGreen)
    }
    if (!showDialog) return

    fun chooseFolder(media: LocalSources.Media) {
        showDialog = false
        pendingFolder = media
        folderPicker.launch(null)
    }

    TsukiDialog(
        onDismissRequest = { showDialog = false },
        title = { Text("Añadir") },
        text = {
            Column {
                ListItem(
                    headlineContent = { Text("Manga Folder") },
                    supportingContent = { Text("Carpeta con subcarpetas de series. Admite imágenes, ZIP y CBZ.") },
                    modifier = Modifier.clickable { chooseFolder(LocalSources.Media.MANGA) },
                )
                ListItem(
                    headlineContent = { Text("Manga Files") },
                    supportingContent = { Text("Selecciona imágenes, ZIP o CBZ. Cada archivo aparece como un título.") },
                    modifier = Modifier.clickable {
                        showDialog = false
                        filesPicker.launch(arrayOf("*/*"))
                    },
                )
                ListItem(
                    headlineContent = { Text("Novel") },
                    supportingContent = { Text("Carpeta con novelas en archivos TXT (UTF-8).") },
                    modifier = Modifier.clickable { chooseFolder(LocalSources.Media.NOVEL) },
                )
            }
        },
        confirmButton = { TextButton(onClick = { showDialog = false }) { Text(tr(R.string.cancel, "Cancel")) } },
    )
}

@Composable
private fun ExploreMixedResults(
    videoEntries: List<ExploreSourceResult<OnlineItem>>,
    streamingEntries: List<ExploreSourceResult<OnlineItem>>,
    mangaEntries: List<ExploreSourceResult<MangaItem>>,
    novelEntries: List<ExploreSourceResult<NovelItem>>,
    onlyWithResults: Boolean,
    onRetry: () -> Unit,
    onSelectSource: (ExploreKind, String, String) -> Unit,
    onOpenVideo: (OnlineItem) -> Unit,
    onOpenManga: (MangaItem) -> Unit,
    onOpenNovel: (NovelItem) -> Unit,
    selectionMode: Boolean,
    selectedKeys: Set<String>,
    onToggleSelection: (ExploreSelection) -> Unit,
) {
    val allEntries = buildList<ExploreSourceResult<*>> {
        addAll(videoEntries)
        addAll(streamingEntries)
        addAll(mangaEntries)
        addAll(novelEntries)
    }
    val total = allEntries.size
    val finished = allEntries.count { (_, _, state) ->
        (state is ExploreResult.Ready) || (state is ExploreResult.Failed)
    }
    val failed = allEntries.count { it.state is ExploreResult.Failed }

    LazyColumn(
        Modifier.fillMaxSize().testTag("explore_mixed_results"),
        contentPadding = PaddingValues(bottom = 48.dp),
    ) {
        item("mixed_summary") {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "$finished/$total fuentes" + if (failed > 0) " · $failed con error" else "",
                    color = TextSecondary,
                    fontSize = 12.sp,
                    modifier = Modifier.weight(1f).testTag("explore_summary"),
                )
                if (failed > 0 && finished == total) {
                    TextButton(onClick = onRetry, modifier = Modifier.testTag("explore_retry")) {
                        Text("Reintentar", color = SpotifyGreen)
                    }
                }
            }
        }
        item("manga_section") {
            ExploreMixedSection(
                onRetry = onRetry,
                title = "Manga",
                kind = ExploreKind.MANGA,
                entries = mangaEntries,
                onlyWithResults = onlyWithResults,
                onSelectSource = onSelectSource,
                itemKey = { "${it.providerId}|${it.url}" },
                itemContent = { item ->
                    val selection = ExploreSelection.Manga(item)
                    ExploreCover(
                        item.title, item.cover, item.providerId,
                        onClick = { if (selectionMode) onToggleSelection(selection) else onOpenManga(item) },
                        manga = item, selected = selection.key in selectedKeys,
                    ) { onToggleSelection(selection) }
                },
            )
        }
        item("video_section") {
            ExploreMixedSection(
                onRetry = onRetry,
                title = "Anime",
                kind = ExploreKind.VIDEO,
                entries = videoEntries,
                onlyWithResults = onlyWithResults,
                onSelectSource = onSelectSource,
                itemKey = { it.key },
                itemContent = { item ->
                    val selection = ExploreSelection.Video(item)
                    ExploreCover(
                        item.name, item.posterUrl, item.api, item.posterHeaders,
                        onClick = {
                            if (selectionMode) onToggleSelection(selection) else {
                                OnlineRepository.previews[item.key] = item
                                onOpenVideo(item)
                            }
                        },
                        selected = selection.key in selectedKeys,
                    ) { onToggleSelection(selection) }
                },
            )
        }
        item("streaming_section") {
            ExploreMixedSection(
                onRetry = onRetry,
                title = "Streaming",
                kind = ExploreKind.STREAMING,
                entries = streamingEntries,
                onlyWithResults = onlyWithResults,
                onSelectSource = onSelectSource,
                itemKey = { it.key },
                itemContent = { item ->
                    val selection = ExploreSelection.Video(item)
                    ExploreCover(
                        item.name, item.posterUrl, item.api, item.posterHeaders,
                        onClick = {
                            if (selectionMode) onToggleSelection(selection) else {
                                OnlineRepository.previews[item.key] = item
                                onOpenVideo(item)
                            }
                        },
                        selected = selection.key in selectedKeys,
                    ) { onToggleSelection(selection) }
                },
            )
        }
        item("novel_section") {
            ExploreMixedSection(
                onRetry = onRetry,
                title = "Novelas",
                kind = ExploreKind.NOVELS,
                entries = novelEntries,
                onlyWithResults = onlyWithResults,
                onSelectSource = onSelectSource,
                itemKey = { "${it.pluginId}|${it.path}" },
                itemContent = { item ->
                    val selection = ExploreSelection.Novel(item)
                    ExploreCover(
                        item.name, item.cover, item.pluginId,
                        onClick = { if (selectionMode) onToggleSelection(selection) else onOpenNovel(item) },
                        novel = true, selected = selection.key in selectedKeys,
                    ) { onToggleSelection(selection) }
                },
            )
        }
    }
}

@Composable
private fun <T> ExploreMixedSection(
    title: String,
    kind: ExploreKind,
    entries: List<ExploreSourceResult<T>>,
    onlyWithResults: Boolean,
    onSelectSource: (ExploreKind, String, String) -> Unit,
    itemKey: (T) -> String,
    onRetry: () -> Unit = {},
    itemContent: @Composable (T) -> Unit,
) {
    val visibleEntries = if ((onlyWithResults) || (entries.size > 40)) {
        entries.filter { (_, _, state) ->
            (state is ExploreResult.Ready) && (state.items.isNotEmpty())
        }
    } else entries
    if (visibleEntries.isEmpty()) return

    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Text(
            title,
            color = TextPrimary,
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        )
        visibleEntries.forEach { entry ->
            Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        entry.name + if (entry.state is ExploreResult.Ready && entry.state.items.isNotEmpty()) " · ${entry.state.items.size}" else "",
                        color = TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (visibleEntries.size > 1) {
                        val sourceTag = entry.key.lowercase().replace(EXPLORE_TAG_SEPARATOR, "_").trim('_')
                        TextButton(
                            onClick = { onSelectSource(kind, entry.key, entry.name) },
                            modifier = Modifier.testTag("explore_search_only_${kind.name.lowercase()}_$sourceTag"),
                        ) {
                            Text("Buscar aquí", color = SpotifyGreen, fontSize = 12.sp, maxLines = 1)
                        }
                    }
                }
                when (val result = entry.state) {
                    ExploreResult.Loading -> Row(
                        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(Modifier.size(16.dp), color = SpotifyGreen, strokeWidth = 2.dp)
                        Text("Buscando…", color = TextTertiary, fontSize = 12.sp, modifier = Modifier.padding(start = 8.dp))
                    }
                    is ExploreResult.Failed -> ExploreFailedLine(result, onRetry)
                    is ExploreResult.Ready -> if (result.items.isEmpty()) {
                        Text(tr(R.string.no_results, "No results"), color = TextTertiary, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                    } else {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(result.items.distinctBy(itemKey), key = itemKey) { item -> itemContent(item) }
                        }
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
    showKind: Boolean,
    compact: Boolean,
    onSearchHere: (ExploreSourceDescriptor) -> Unit,
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { dev.asfakul.yumeiro.fork.ExploreSourcePrefs.ensureLoaded(context) }
    val pinned by dev.asfakul.yumeiro.fork.ExploreSourcePrefs.pinned.collectAsState()
    val recent by dev.asfakul.yumeiro.fork.ExploreSourcePrefs.recent.collectAsState()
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
    // forkbycarl: Mihon / Chimahon layout: recently used, pinned, then every source by language.
    val sections = remember(sources, pinned, recent) {
        dev.asfakul.yumeiro.fork.ExploreSourceSections.arrange(
            sources, id = { it.prefId }, language = { it.language }, name = { it.name }, pinned = pinned, recent = recent,
        )
    }
    LazyColumn(
        Modifier.fillMaxSize().testTag("explore_sources"),
        contentPadding = PaddingValues(bottom = 48.dp),
    ) {
        sections.forEach { section ->
            item("h_" + section.key) {
                Text(
                    section.title,
                    color = TextSecondary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
                )
            }
            items(section.items, key = { section.key + "|" + it.prefId }) { source ->
                val open: () -> Unit = {
                    dev.asfakul.yumeiro.fork.ExploreSourcePrefs.used(context, source.prefId)
                    source.browse?.invoke() ?: onSearchHere(source)
                }
                ExploreSourceRow(source, showKind, source.prefId in pinned, compact, open, { onSearchHere(source) }) {
                    dev.asfakul.yumeiro.fork.ExploreSourcePrefs.togglePin(context, source.prefId)
                }
            }
        }
    }
}

@Composable
private fun ExploreSourceRow(
    source: ExploreSourceDescriptor,
    showKind: Boolean,
    pinned: Boolean,
    compact: Boolean,
    onOpen: () -> Unit,
    onSearchHere: () -> Unit,
    onPin: () -> Unit,
) {
    val langKey = dev.asfakul.yumeiro.fork.ExploreSourceSections.languageKey(source.language)
    val flag = dev.asfakul.yumeiro.fork.ExploreSourceSections.flag(langKey)
    val details = listOfNotNull(
        (flag + " " + dev.asfakul.yumeiro.fork.ExploreSourceSections.languageName(langKey)).trim(),
        source.kind.label.takeIf { showKind },
        source.ecosystem.takeIf { it.isNotBlank() },
        "+18".takeIf { source.adult },
    ).joinToString(" · ")
    val tag = source.key.lowercase().replace(EXPLORE_TAG_SEPARATOR, "_").trim('_')
    Row(
        Modifier.fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(start = 16.dp, end = 4.dp, top = if (compact) 4.dp else 8.dp, bottom = if (compact) 4.dp else 8.dp)
            .testTag("explore_source_$tag"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(if (compact) 36.dp else 44.dp).clip(yuRound(12)).background(GlassFill), contentAlignment = Alignment.Center) {
            Text(source.name.take(1).uppercase(), color = SpotifyGreen, fontWeight = FontWeight.Black, fontSize = 18.sp)
            if (!source.icon.isNullOrBlank()) PosterImage(source.icon, emptyMap(), Modifier.fillMaxSize().clip(yuRound(12)), Icons.AutoMirrored.Filled.MenuBook)
            else if (source.kind in setOf(ExploreKind.VIDEO, ExploreKind.STREAMING)) ExtensionLogo(source.key, if (compact) 36.dp else 44.dp)
        }
        Spacer(Modifier.width(if (compact) 10.dp else 14.dp))
        Column(Modifier.weight(1f)) {
            Text(source.name, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(details, color = TextTertiary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        source.browse?.let {
            TextButton(onClick = onOpen, modifier = Modifier.testTag("explore_source_feed_$tag")) {
                Text(source.browseLabel ?: "Abrir", color = SpotifyGreen, fontSize = 11.sp, maxLines = 1)
            }
        }
        IconButton(onClick = onSearchHere, modifier = Modifier.testTag("explore_source_search_$tag")) {
            Icon(Icons.Default.Search, "Buscar en ${source.name}", tint = TextSecondary, modifier = Modifier.size(20.dp))
        }
        IconButton(onClick = onPin, modifier = Modifier.testTag("explore_source_pin_$tag")) {
            Icon(
                if (pinned) Icons.Default.PushPin else Icons.Outlined.PushPin,
                if (pinned) "Desanclar" else "Anclar",
                tint = if (pinned) SpotifyGreen else TextTertiary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun <T> ExploreResults(
    entries: List<ExploreSourceResult<T>>,
    query: String,
    sourceKind: ExploreKind,
    onSelectSource: (ExploreKind, String, String) -> Unit,
    emptyTitle: String,
    emptyBody: String,
    emptyAction: Pair<String, () -> Unit>,
    itemKey: (T) -> String,
    onRetry: () -> Unit = {},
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
        val loading = entries.count { it.state is ExploreResult.Loading }
        val failed = entries.count { it.state is ExploreResult.Failed }
        item("summary") {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${entries.size - loading}/${entries.size} fuentes" + if (failed > 0) " · $failed con error" else "",
                    color = TextSecondary, fontSize = 12.sp, modifier = Modifier.weight(1f).testTag("explore_summary"),
                )
                if (failed > 0 && loading == 0) TextButton(onClick = onRetry, modifier = Modifier.testTag("explore_retry")) {
                    Text("Reintentar", color = SpotifyGreen)
                }
            }
        }
        items(entries, key = { it.key }) { entry ->
            val result = entry.state
            Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        entry.name + if (result is ExploreResult.Ready && result.items.isNotEmpty()) " · ${result.items.size}" else "",
                        color = TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (entries.size > 1) {
                        val sourceTag = entry.key.lowercase().replace(EXPLORE_TAG_SEPARATOR, "_").trim('_')
                        TextButton(
                            onClick = { onSelectSource(sourceKind, entry.key, entry.name) },
                            modifier = Modifier.testTag("explore_search_only_${sourceKind.name.lowercase()}_$sourceTag"),
                        ) {
                            Text("Buscar aquí", color = SpotifyGreen, fontSize = 12.sp, maxLines = 1)
                        }
                    }
                }
                when (result) {
                    ExploreResult.Loading -> Row(
                        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(Modifier.size(16.dp), color = SpotifyGreen, strokeWidth = 2.dp)
                        Text("Buscando…", color = TextTertiary, fontSize = 12.sp, modifier = Modifier.padding(start = 8.dp))
                    }
                    is ExploreResult.Failed -> ExploreFailedLine(result, onRetry)
                    is ExploreResult.Ready -> if (result.items.isEmpty()) {
                        Text(tr(R.string.no_results, "No results"), color = TextTertiary, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                    } else {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(result.items.distinctBy(itemKey), key = itemKey) { item -> itemContent(item) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ExploreCover(
    title: String,
    cover: String?,
    sourceId: String,
    headers: Map<String, String> = emptyMap(),
    onClick: () -> Unit,
    manga: MangaItem? = null,
    novel: Boolean = false,
    selected: Boolean = false,
    onLongClick: () -> Unit = {},
) {
    Column(Modifier.width(112.dp).combinedClickable(onClick = onClick, onLongClick = onLongClick).testTag("explore_result_$sourceId")) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(0.7f).clip(yuRound(12)).background(GlassFill)
                .then(if (selected) Modifier.border(2.dp, SpotifyGreen, yuRound(12)) else Modifier),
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

/** forkbycarl CF-UI: a failed source; a Cloudflare block says so and offers the WebView, like Mihon / Chimahon. */
@Composable
private fun ExploreFailedLine(result: ExploreResult.Failed, onRetry: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            result.message,
            color = if (result.cloudflareUrl != null) WarnColor else TextTertiary,
            fontSize = 12.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        result.cloudflareUrl?.let { url ->
            TextButton(
                onClick = { dev.asfakul.yumeiro.online.web.BrowserCheck.openSite(url) { ok -> if (ok) onRetry() } },
                modifier = Modifier.testTag("explore_cloudflare_webview"),
            ) { Text("WebView", color = SpotifyGreen) }
        }
    }
}
