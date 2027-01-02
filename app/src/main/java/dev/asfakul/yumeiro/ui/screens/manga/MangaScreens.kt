/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.manga

import dev.asfakul.yumeiro.online.download.DownloadPolicy

import dev.asfakul.yumeiro.ui.screens.details.richTabItems
import dev.asfakul.yumeiro.ui.components.tabItems
import dev.asfakul.yumeiro.l10n.tr
import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.R
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.semantics.selected
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material.icons.filled.OpenInBrowser
import dev.asfakul.yumeiro.sources.manga.MangaOfflineBook
import dev.asfakul.yumeiro.sources.manga.MangaTlPlan
import dev.asfakul.yumeiro.sources.manga.MangaReaderControls
import dev.asfakul.yumeiro.sources.manga.MangaReaderPrefs
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import kotlin.math.roundToInt
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Settings
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.positionChanged
import kotlinx.coroutines.flow.collectLatest
import dev.asfakul.yumeiro.sources.manga.MangaTranslate
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material.icons.filled.Info
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import dev.asfakul.yumeiro.ui.components.MarkProgressSheet
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.MenuBook as MenuBookMirrored
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.ViewCarousel
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.wrapContentSize
import kotlinx.coroutines.ensureActive
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import dev.asfakul.yumeiro.online.OnlineErrors
import dev.asfakul.yumeiro.online.OnlineSettings
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.manga.MangaChapter
import dev.asfakul.yumeiro.sources.manga.MangaDetails
import dev.asfakul.yumeiro.online.meta.MangaFacts
import dev.asfakul.yumeiro.online.meta.AgeRating
import dev.asfakul.yumeiro.ui.screens.video.ViewerAdvisory
import dev.asfakul.yumeiro.sources.manga.MangaItem
import dev.asfakul.yumeiro.sources.manga.MangaLibrary
import dev.asfakul.yumeiro.sources.manga.MangaOffline
import dev.asfakul.yumeiro.sources.manga.MangaPageRef
import dev.asfakul.yumeiro.sources.manga.MangaProvider
import dev.asfakul.yumeiro.ui.components.FilterPill
import dev.asfakul.yumeiro.ui.components.StateMessage
import dev.asfakul.yumeiro.ui.components.SubPageHeader
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.OnAccent
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.takeWhile
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import dev.asfakul.yumeiro.ui.theme.yuRound

private enum class Feed { POPULAR, LATEST, SEARCH }

internal object MangaDetailMemory {
    data class Page(val details: MangaDetails?, val chapters: List<MangaChapter>?)
    // forkbycarl PERF-1: at most 40 title pages in memory (it grew without limit with a big library).
    private val pages = java.util.Collections.synchronizedMap(object : LinkedHashMap<String, Page>(48, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Page>?) = size > 40
    })
    private fun key(providerId: String, url: String) = "$providerId|$url"
    fun get(providerId: String, url: String): Page? = pages[key(providerId, url)]
    fun put(providerId: String, url: String, details: MangaDetails?, chapters: List<MangaChapter>?) {
        if (details == null && chapters.isNullOrEmpty()) return
        pages[key(providerId, url)] = Page(details, chapters)
    }
}

/**
 * Manga home, Round 13 redesign in the Yumix layout: a slim source strip on top (which source,
 * change it, manage sources) that slides away while scrolling down and returns on a small scroll
 * up; a search box that searches the chosen source as you type; Popular / Latest / Saved chips;
 * then the endless cover grid. Source choice is a sheet with search and a language filter, so
 * 50 installed sources stay easy to pick from.
 */
@Composable
fun MangaHomeScreen(onBack: () -> Unit, onOpenTitle: (MangaItem) -> Unit, onOpenSources: () -> Unit, onResume: ((MangaLibrary.Entry) -> Unit)? = null) {
    val context = LocalContext.current
    val hub by SourceHub.state.collectAsState()
    val adult by OnlineSettings.adult.collectAsState()
    // R16 (G7): the library file is read off the main thread (it was read on main at first open).
    LaunchedEffect(Unit) { dev.asfakul.yumeiro.sources.Bridges.start(context.applicationContext); kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { MangaLibrary.load(context) } }
    val providers = remember(hub.generation, adult) { SourceHub.mangaProviders().filter { adult || !it.nsfw }.sortedBy { it.name.lowercase() } }
    val prefs = remember { context.getSharedPreferences("manga_home", 0) }
    var selectedId by rememberSaveable { mutableStateOf(prefs.getString("source", null)) }
    val provider = providers.firstOrNull { it.id == selectedId } ?: providers.firstOrNull()
    var feed by rememberSaveable { mutableStateOf(Feed.POPULAR) }
    var savedOnly by rememberSaveable { mutableStateOf(false) }
    // r34 item 1: the reading history as its own list, with remove and clear.
    var historyOnly by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var submitted by rememberSaveable { mutableStateOf("") }
    var showSources by remember { mutableStateOf(false) }
    // R28 item 42: manga search filters (sort, status, genres) are set on the source's own filters (NativeFilters).
    var mangaFilters by remember { mutableStateOf(dev.asfakul.yumeiro.online.search.SearchFilters.decode(prefs.getString("search_filters_v1", null))) }
    LaunchedEffect(mangaFilters) { dev.asfakul.yumeiro.online.search.NativeFilters.manga = mangaFilters }
    var mangaFiltersOpen by remember { mutableStateOf(false) }
    val library by MangaLibrary.entries.collectAsState()
    val pal = dev.asfakul.yumeiro.ui.theme.LocalMtPalette.current
    // Search as you type, after a short pause (each search is a network call to the source).
    LaunchedEffect(query) {
        val q = query.trim()
        // r44: with the source's own filters in use an empty search still lists the filtered titles.
        if (q.isEmpty()) { submitted = ""; if (feed == Feed.SEARCH && (provider?.filtersInUse() ?: 0) == 0) feed = Feed.POPULAR; return@LaunchedEffect }
        if (q.length < 2) return@LaunchedEffect
        kotlinx.coroutines.delay(650)
        submitted = q; feed = Feed.SEARCH; savedOnly = false; historyOnly = false
    }
    val barHide = dev.asfakul.yumeiro.ui.components.rememberHideOnScrollState()
    // r44 (message 17, manga 2): the source's own filters and settings (Mihon extensions define both).
    var srcFiltersOpen by remember { mutableStateOf(false) }
    var srcSettingsOpen by remember { mutableStateOf(false) }
    var srcFilterGen by remember { mutableStateOf(0) }
    val srcHasFilters by produceState(false, provider?.id) {
        value = provider?.let { p -> kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { p.sourceFilters() != null } } ?: false
    }
    val srcFiltersInUse = remember(provider?.id, srcFilterGen) { provider?.filtersInUse() ?: 0 }
    // B20: a For You pick from elsewhere (Home) arrives as a search of the chosen source.
    LaunchedEffect(Unit) { dev.asfakul.yumeiro.ui.screens.intel.IntelSearchPending.takeManga()?.let { query = it.take(80); searchOpen = true } }

    Column(Modifier.fillMaxSize().testTag("manga_home")) {
        SubPageHeader(
            title = tr(R.string.manga, "Manga"), onBack = onBack,
            subtitle = if (providers.isEmpty()) tr(R.string.add_a_source_to_start_reading, "Add a source to start reading")
                else (provider?.name.orEmpty() + (provider?.lang?.takeIf { it.isNotBlank() && it != "all" }?.let { " · ${it.uppercase()}" } ?: "")),
        ) {
            // GROUP C catch-all (same pattern as the Novel home): search and the source choice are header icons.
            if (providers.isNotEmpty()) {
                dev.asfakul.yumeiro.ui.components.SearchIconButton(searchOpen || query.isNotEmpty(), {
                    if (searchOpen || query.isNotEmpty()) { searchOpen = false; query = "" } else searchOpen = true
                }, "manga_search_open", tr(R.string.search_2, "Search %1\$s", provider?.name.orEmpty()))
                if (providers.size > 1) dev.asfakul.yumeiro.ui.components.FilterIconButton(0, { showSources = true }, "manga_source_pick", tr(R.string.change_source, "Change source"))
            }
            if (provider?.settingsKey() != null) IconButton(onClick = { srcSettingsOpen = true }, modifier = Modifier.testTag("manga_source_settings")) {
                Icon(Icons.Default.Settings, tr(R.string.sst_title, "%1\$s settings", provider.name), tint = TextPrimary)
            }
            IconButton(onClick = onOpenSources, modifier = Modifier.testTag("manga_manage_sources")) { Icon(Icons.Default.Extension, stringResource(R.string.manage_sources), tint = TextPrimary) }
        }
        if (providers.isEmpty()) {
            StateMessage(Icons.AutoMirrored.Filled.MenuBook, tr(R.string.no_manga_sources_yet, "No manga sources yet"),
                tr(R.string.add_a_mihon_tachiyomi_repository_or, "Add a Mihon / Tachiyomi repository or a JavaScript (Mangayomi) repository, then install a source."),
                primary = tr(R.string.open_sources, "Open sources") to onOpenSources, testTag = "manga_empty")
            return@Column
        }
        val online by dev.asfakul.yumeiro.network.Connectivity.online.collectAsState()
        if (!online) dev.asfakul.yumeiro.ui.components.OfflineNotice(tr(R.string.reading_from_manga_sources, "Reading from manga sources"), tag = "offline_notice_manga")
        // B2/B3: the search field and filter chips move with the scroll (no expand/shrink layout animation).
        dev.asfakul.yumeiro.ui.components.HideOnScrollColumn(Modifier.fillMaxSize(), state = barHide, enabled = query.isEmpty(), showKey = Triple(feed, savedOnly, historyOnly), header = {
                Column {
                    dev.asfakul.yumeiro.ui.components.HeaderSearchField(
                        searchOpen || query.isNotEmpty(), query, { query = it.take(80) }, tr(R.string.search_2, "Search %1\$s", provider?.name.orEmpty()), "manga_search",
                    )
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (srcHasFilters) item("f_source") {
                            FilterPill(if (srcFiltersInUse > 0) tr(R.string.sfx_pill_n, "Source filters · %1\$d", srcFiltersInUse) else tr(R.string.sfx_pill, "Source filters"),
                                srcFiltersInUse > 0, { srcFiltersOpen = true }, testTag = "manga_source_filters", icon = Icons.Default.Tune)
                        }
                        if (feed == Feed.SEARCH && submitted.isNotBlank()) item("f_search") { FilterPill(tr(R.string.results_for, "Results for \"%1\$s\"", dev.asfakul.yumeiro.ui.components.SearchHistoryCodec.oneLine(submitted)), true, {}) }
                        if (feed == Feed.SEARCH) item("f_filters") {
                            Box(Modifier.testTag("manga_search_filters")) {
                                FilterPill(if (mangaFilters.count > 0) stringResource(R.string.sf_filters_n, mangaFilters.count) else stringResource(R.string.filters), mangaFilters.active, { mangaFiltersOpen = true })
                            }
                        }
                        item("f_pop") { FilterPill(tr(R.string.bs9_sort_popular, "Popular"), feed == Feed.POPULAR && !savedOnly && !historyOnly, { query = ""; feed = Feed.POPULAR; savedOnly = false; historyOnly = false }) }
                        if (provider?.supportsLatest == true) item("f_new") { FilterPill(tr(R.string.latest, "Latest"), feed == Feed.LATEST && !savedOnly && !historyOnly, { query = ""; feed = Feed.LATEST; savedOnly = false; historyOnly = false }) }
                        item("f_saved") { FilterPill(tr(R.string.saved, "Saved"), savedOnly, { query = ""; savedOnly = true; historyOnly = false }) }
                        item("f_hist") { FilterPill(tr(R.string.history, "History"), historyOnly, { query = ""; historyOnly = true; savedOnly = false }, testTag = "manga_feed_history") }
                    }
                }
            }) {
            if (showSources) MangaSourceSheet(providers, provider?.id, onPick = {
                selectedId = it; prefs.edit().putString("source", it).apply(); showSources = false
                if (feed == Feed.SEARCH && submitted.isBlank()) feed = Feed.POPULAR
            }, onDismiss = { showSources = false })
            if (srcFiltersOpen && provider != null) SourceFilterSheet(provider, onApply = {
                srcFiltersOpen = false; srcFilterGen++
                if (provider.filtersInUse() > 0) { feed = Feed.SEARCH; savedOnly = false; historyOnly = false }
                else if (feed == Feed.SEARCH && submitted.isBlank()) feed = Feed.POPULAR
            }, onDismiss = { srcFiltersOpen = false })
            if (srcSettingsOpen && provider != null) SourceSettingsSheet(provider, onDismiss = { srcSettingsOpen = false })
            if (mangaFiltersOpen) dev.asfakul.yumeiro.ui.screens.online.SearchFiltersSheet(mangaFilters, emptyList(), onDismiss = { mangaFiltersOpen = false },
                onApply = { f -> val c = f.cleaned(); dev.asfakul.yumeiro.online.search.NativeFilters.manga = c; mangaFilters = c
                    prefs.edit().putString("search_filters_v1", c.encode()).apply(); mangaFiltersOpen = false }, mangaOnly = true)
            val saved = library.filter { it.saved }
            when {
                historyOnly -> MangaHistoryGrid(library, onOpenTitle, onResume)
                savedOnly -> SavedGrid(saved, onOpenTitle)
                provider != null -> MangaGrid(provider, feed, submitted, library, onOpenTitle, onResume, onRec = { r -> query = r.title.take(80); searchOpen = true },
                    filterKey = if (feed == Feed.SEARCH) dev.asfakul.yumeiro.online.search.NativeFilters.key(mangaFilters) + "|s" + srcFilterGen else "")
            }
        }
    }
}

/** r34 item 1: every title in the reading history (all sources), newest first; long-press removes, Clear empties. */
@Composable
private fun MangaHistoryGrid(library: List<MangaLibrary.Entry>, onOpen: (MangaItem) -> Unit, onResume: ((MangaLibrary.Entry) -> Unit)?) {
    val context = LocalContext.current
    val history = remember(library) { library.filter { it.lastChapterUrl != null }.sortedByDescending { it.updatedAt } }
    var asking by remember { mutableStateOf<MangaLibrary.Entry?>(null) }
    dev.asfakul.yumeiro.ui.components.RemoveFromHistorySheet(asking?.title, { asking?.let { dev.asfakul.yumeiro.ui.components.ReadingHistory.removeManga(context, it) } }, { asking = null })
    if (history.isEmpty()) {
        StateMessage(Icons.AutoMirrored.Filled.MenuBook, tr(R.string.nothing_read_yet, "Nothing read yet"), tr(R.string.rh_manga_empty, "Titles you read are listed here with the chapter you reached."), testTag = "manga_history_empty")
        return
    }
    LazyVerticalGrid(GridCells.Adaptive(108.dp), modifier = Modifier.fillMaxSize().testTag("manga_history_grid"),
        contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 48.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }, key = "clear") {
            dev.asfakul.yumeiro.ui.components.ClearHistoryBar(history.size, { dev.asfakul.yumeiro.ui.components.ReadingHistory.clearManga(context) }, "manga_history_clear")
        }
        items(history, key = { it.key }, contentType = { "cover" }) { e ->
            Cover(MangaItem(e.providerId, e.url, e.title, e.cover), subtitle = e.lastChapterName, tag = "manga_history_${e.url}", onLongClick = { asking = e }) {
                if (onResume != null) onResume(e) else onOpen(it)
            }
        }
    }
}

/** Saved titles from every source, newest read first. */
@Composable
private fun SavedGrid(saved: List<MangaLibrary.Entry>, onOpen: (MangaItem) -> Unit) {
    if (saved.isEmpty()) {
        StateMessage(Icons.Default.BookmarkBorder, tr(R.string.nothing_saved_yet, "Nothing saved yet"), tr(R.string.tap_the_bookmark_on_a_title, "Tap the bookmark on a title to keep it here."), testTag = "manga_saved_empty")
        return
    }
    LazyVerticalGrid(GridCells.Adaptive(108.dp), modifier = Modifier.fillMaxSize().testTag("manga_saved_grid"),
        contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 48.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        items(saved, key = { it.key }, contentType = { "cover" }) { e ->
            Cover(MangaItem(e.providerId, e.url, e.title, e.cover), subtitle = e.lastChapterName) { onOpen(it) }
        }
    }
}

/** "Read from": every source in one searchable list, with a language filter. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun MangaSourceSheet(providers: List<MangaProvider>, selected: String?, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val pal = dev.asfakul.yumeiro.ui.theme.LocalMtPalette.current
    var q by rememberSaveable { mutableStateOf("") }
    var lang by rememberSaveable { mutableStateOf<String?>(null) }
    val langs = remember(providers) { providers.map { it.lang.ifBlank { "all" } }.distinct().sorted() }
    val shown = remember(providers, q, lang) {
        val byLang = providers.filter { lang == null || it.lang.ifBlank { "all" } == lang }
        val names = dev.asfakul.yumeiro.ui.screens.online.filterExtensionNames(byLang.map { it.name }, q)
        val order = names.withIndex().associate { it.value to it.index }
        byLang.filter { it.name in order }.sortedBy { order[it.name] }
    }
    dev.asfakul.yumeiro.ui.components.YuSheet(
        onDismissRequest = onDismiss, containerColor = pal.surface,
        shape = dev.asfakul.yumeiro.ui.theme.Yume.shapeSheet,
        dragHandle = dev.asfakul.yumeiro.ui.components.sheetDragHandle(),
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().testTag("manga_source_sheet")) {
            Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 4.dp)) {
                Text(stringResource(R.string.read_from), color = pal.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.manga_sources_installed, providers.size), color = pal.textSecondary, fontSize = 12.sp)
            }
            if (providers.size >= 6) dev.asfakul.yumeiro.ui.screens.watch.WatchSearchField(
                query = q, onQuery = { q = it.take(60) }, hint = tr(R.string.search_sources, "Search %1\$s sources", providers.size),
                tag = "manga_source_search", modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            )
            if (langs.size > 1) LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item("l_all") { FilterPill(tr(R.string.all_languages, "All languages"), lang == null, { lang = null }) }
                items(langs, key = { it }) { l -> FilterPill(if (l == "all") tr(R.string.multi, "Multi") else l.uppercase(), lang == l, { lang = l }) }
            }
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 520.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
                if (shown.isEmpty()) item("none") {
                    Text(stringResource(R.string.no_source_matches), color = pal.textSecondary, fontSize = 13.sp, modifier = Modifier.padding(24.dp).testTag("manga_source_none"))
                }
                items(shown, key = { it.id }) { p ->
                    val sel = p.id == selected
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp)
                            .background(if (sel) pal.accent.copy(alpha = 0.14f) else Color.Transparent, yuRound(16))
                            .clickable { onPick(p.id) }.padding(horizontal = 10.dp, vertical = 8.dp).testTag("manga_source_${p.id}"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        dev.asfakul.yumeiro.ui.screens.online.ChannelAvatar(p.name, selected = sel, size = 40.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.name, color = pal.textPrimary, fontSize = 15.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOfNotNull(p.lang.takeIf { it.isNotBlank() && it != "all" }?.uppercase() ?: tr(R.string.multi_language, "Multi-language"), p.ecosystem.takeIf { it.isNotBlank() }, if (p.supportsLatest) tr(R.string.latest, "Latest") else null, if (p.nsfw) "18+" else null).joinToString(" · "),
                                color = pal.textSecondary, fontSize = 12.sp, maxLines = 1,
                            )
                        }
                        if (sel) Icon(Icons.Default.Check, stringResource(R.string.selected), tint = pal.accent, modifier = Modifier.size(22.dp))
                    }
                }
            }
        }
    }
}

/** r44 #85: long-press in browse / search: add [m] to Reading, or offer Remove when it is there already. */
internal fun saveFromBrowse(context: android.content.Context, haptics: androidx.compose.ui.hapticfeedback.HapticFeedback?, m: MangaItem) {
    haptics?.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
    val reading = tr(R.string.reading, "Reading")
    MangaLibrary.load(context)
    if (MangaLibrary.get(m.providerId, m.url)?.saved == true) {
        dev.asfakul.yumeiro.ui.components.AppMessages.show(context, tr(R.string.r44_already_in, "Already in %1\$s", reading),
            actionLabel = tr(R.string.r44_cat_remove, "Remove")) {
            if (MangaLibrary.get(m.providerId, m.url)?.saved == true) MangaLibrary.toggleSaved(context, m)
            dev.asfakul.yumeiro.ui.components.AppMessages.info(context, tr(R.string.removed_from, "Removed from %1\$s", reading))
        }
    } else {
        MangaLibrary.toggleSaved(context, m)
        dev.asfakul.yumeiro.ui.components.AppMessages.show(context, tr(R.string.added_to, "Added to %1\$s", reading),
            dev.asfakul.yumeiro.ui.components.AppMessages.Kind.SUCCESS, actionLabel = tr(R.string.hx_undo, "Undo")) {
            if (MangaLibrary.get(m.providerId, m.url)?.saved == true) MangaLibrary.toggleSaved(context, m)
        }
    }
}

@Composable
private fun MangaGrid(provider: MangaProvider, feed: Feed, query: String, library: List<MangaLibrary.Entry>, onOpen: (MangaItem) -> Unit, onResume: ((MangaLibrary.Entry) -> Unit)? = null, onRec: ((dev.asfakul.yumeiro.intel.Discovery.Rec) -> Unit)? = null, filterKey: String = "") {
    val items = remember(provider.id, feed, query, filterKey) { mutableStateListOf<MangaItem>() }
    val historyContext = LocalContext.current
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    var asking by remember { mutableStateOf<MangaLibrary.Entry?>(null) }
    dev.asfakul.yumeiro.ui.components.RemoveFromHistorySheet(asking?.title, { asking?.let { dev.asfakul.yumeiro.ui.components.ReadingHistory.removeManga(historyContext, it) } }, { asking = null })
    var page by remember(provider.id, feed, query, filterKey) { mutableStateOf(0) }
    var hasNext by remember(provider.id, feed, query, filterKey) { mutableStateOf(true) }
    var loading by remember(provider.id, feed, query, filterKey) { mutableStateOf(false) }
    var error by remember(provider.id, feed, query, filterKey) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val grid = dev.asfakul.yumeiro.ui.components.ScrollMemory.grid("manga_browse:" + provider.id + ":" + feed + ":" + query)

    fun more() {
        if (loading || !hasNext) return
        loading = true; error = null
        scope.launch {
            runCatching {
                val next = page + 1
                when (feed) { Feed.POPULAR -> provider.popular(next); Feed.LATEST -> provider.latest(next); Feed.SEARCH -> provider.search(query, next) }
            }.onSuccess { r -> page++; hasNext = r.hasNext && r.items.isNotEmpty(); // G7-MB1: a title repeated inside one page is added once too (the grid is keyed by URL).
                val seen = items.mapTo(HashSet()) { it.url }; items.addAll(r.items.filter { seen.add(it.url) }) }
                .onFailure { error = OnlineErrors.friendly(it) }
            loading = false
        }
    }
    LaunchedEffect(provider.id, feed, query, filterKey) { more() }
    LaunchedEffect(grid) {
        snapshotFlow { grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }.distinctUntilChanged().collect { last ->
            if (last >= items.size - 6) more()
        }
    }
    LazyVerticalGrid(GridCells.Adaptive(108.dp), state = grid, modifier = Modifier.fillMaxSize().testTag("manga_grid"),
        contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 48.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Group X (B5): every title being read (saved or not), newest first; a tap goes straight back into the
        // chapter at the exact spot (the reader restores page + offset), not to the title page.
        val continueReading = library.filter { it.lastChapterUrl != null }.sortedByDescending { it.updatedAt }.take(10)
        if (continueReading.isNotEmpty() && feed != Feed.SEARCH) item(span = { GridItemSpan(maxLineSpan) }, key = "continue") {
            Column {
                Text(stringResource(R.string.continue_reading), color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(continueReading, key = { it.key }) { e ->
                        Cover(MangaItem(e.providerId, e.url, e.title, e.cover), subtitle = listOfNotNull(e.lastChapterName, stringResource(R.string.xr_page, e.lastPage + 1)).joinToString(" · "), width = 96.dp,
                            tag = "manga_continue_${e.url}", onLongClick = { asking = e }) { if (onResume != null) onResume(e) else onOpen(it) }
                    }
                }
            }
        }
        // B20: manga picked from this profile's taste (its manga, else its anime); a pick searches this source.
        if (onRec != null && feed != Feed.SEARCH) item(span = { GridItemSpan(maxLineSpan) }, key = "for_you", contentType = "for_you") {
            dev.asfakul.yumeiro.ui.screens.intel.ForYouShelf(dev.asfakul.yumeiro.intel.MediaCategory.MANGA, onOpen = onRec)
        }
        // r44 #85: a long-press puts the title in Reading (like a library add in Aniyomi / Mihon browse); one already
        // there says so and offers Remove, so a long-press never takes a title away by itself.
        items(items, key = { it.url }, contentType = { "cover" }) { m ->
            Cover(m, null, tag = "manga_browse_${m.url}", onLongClick = { saveFromBrowse(historyContext, haptics, m) }) { onOpen(it) }
        }
        // SKELETON-2: cover placeholders in the grid's own shape instead of a spinner.
        if (loading) items(dev.asfakul.yumeiro.ui.components.skeletonCells(items.isNotEmpty()), key = { "sk_$it" }, contentType = { "skeleton" }) {
            dev.asfakul.yumeiro.ui.components.CoverSkeleton()
        }
        error?.let { e -> item(span = { GridItemSpan(maxLineSpan) }, key = "error") {
            StateMessage(Icons.Default.ErrorOutline, tr(R.string.couldnt_load, "Couldn't load"), e, primary = tr(R.string.retry, "Retry") to { more() }, testTag = "manga_error")
        } }
        if (!loading && error == null && items.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }, key = "empty") {
            StateMessage(Icons.AutoMirrored.Filled.MenuBook, tr(R.string.nothing_in_this_list, "Nothing in this list"), tr(R.string.this_source_returned_no_titles_here, "This source returned no titles here. Try another list, another source, or search."), testTag = "manga_nothing")
        }
    }
}

@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun Cover(m: MangaItem, subtitle: String?, width: androidx.compose.ui.unit.Dp? = null, tag: String? = null, onLongClick: (() -> Unit)? = null, onClick: (MangaItem) -> Unit) {
    Column((if (width != null) Modifier.width(width) else Modifier.fillMaxWidth()).combinedClickable(onLongClick = onLongClick) { onClick(m) }.then(if (tag != null) Modifier.testTag(tag) else Modifier)) {
        Box(Modifier.fillMaxWidth().aspectRatio(0.7f).clip(yuRound(12)).background(GlassFill), contentAlignment = Alignment.Center) {
            MangaCoverImage(m.providerId, m.cover, Modifier.fillMaxSize())
        dev.asfakul.yumeiro.ui.screens.library.SourceMark(m.providerId, "manga")
        }
        Spacer(Modifier.height(6.dp))
        Text(m.title, color = TextPrimary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
        if (subtitle != null) Text(subtitle, color = TextTertiary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Title page: cover, description, save toggle and the chapter list. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun MangaDetailScreen(providerId: String, url: String, title: String, cover: String? = null, onBack: () -> Unit, onRead: (MangaItem, MangaChapter, MangaFacts.Info) -> Unit,
    onOpenTitle: ((MangaItem) -> Unit)? = null, onSearchGenre: ((String) -> Unit)? = null) {
    val context = LocalContext.current
    val provider = remember(providerId) { SourceHub.manga(providerId) }
    var details by remember { mutableStateOf<MangaDetails?>(null) }
    dev.asfakul.yumeiro.ui.theme.PosterTheme.Report(details?.cover ?: cover)
    var chapters by remember { mutableStateOf<List<MangaChapter>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var newestFirst by rememberSaveable { mutableStateOf(true) }
    var markFor by remember { mutableStateOf<MangaChapter?>(null) }
    var onlySaved by rememberSaveable { mutableStateOf(false) }
    var onlyUnread by rememberSaveable { mutableStateOf(false) }
    var categoriesOpen by remember { mutableStateOf(false) }
    // Q4 (r52): saving asks for the title's categories right away.
    var askCategories by remember { mutableStateOf(false) }
    var newCategorySave by remember { mutableStateOf(false) }
    var migrateOpen by remember { mutableStateOf(false) }
    var relatedAsked by rememberSaveable(url) { mutableStateOf(false) }
    var related by remember(url) { mutableStateOf<List<MangaItem>?>(null) }
    LaunchedEffect(url, relatedAsked) {
        if (relatedAsked && related == null) provider?.let { related = dev.asfakul.yumeiro.fork.relatedTitles(it, title, url) }
    }
    var attempt by remember { mutableStateOf(0) }
    // forkbycarl CACHE-ALL: pull down on the page to ask the source again (the only automatic way the kept copy changes).
    var pulling by remember { mutableStateOf(false) }
    val library by MangaLibrary.entries.collectAsState()
    LaunchedEffect(Unit) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { MangaLibrary.load(context) } }
    var updatingMetadata by remember(providerId, url) { mutableStateOf(false) }
    var resolvingCatalog by remember(providerId, url) { mutableStateOf(false) }
    LaunchedEffect(providerId, url, attempt) {
        // forkbycarl REFRESH-2: the pull-to-refresh circle always stops when this load ends (with the same chapters
        // as before the state did not change, so it spun until its 20 s limit and the refresh looked stuck).
        try {
        // CACH-1: show the kept page immediately and only ask the source when it is absent or the person pressed
        // Refresh. This avoids a network reload and skeleton every time the reader returns to the title.
        val pageKey = providerId + "|" + url
        val freshPage = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            dev.asfakul.yumeiro.cache.DataCache.read("manga_page_age", pageKey) != null
        }
        val memory = if (attempt == 0) MangaDetailMemory.get(providerId, url) else null
        if (memory != null) {
            if (details == null) details = memory.details
            if (chapters == null) chapters = memory.chapters
            if (freshPage && !memory.chapters.isNullOrEmpty()) return@LaunchedEffect
        }
        val kept = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { MangaOfflineBook.get(context, providerId, url) }
        if (kept != null && chapters == null) { details = kept.details; chapters = kept.chapters }
        if (attempt == 0 && freshPage && kept != null) { error = null; return@LaunchedEffect }
        if (attempt == 0 && (freshPage || provider == null) && chapters != null) { error = null; return@LaunchedEffect }
        if (kept != null && provider != null && !dev.asfakul.yumeiro.network.Connectivity.isOnline(context)) { error = null; return@LaunchedEffect }
        if (provider == null) {
            error = tr(R.string.this_source_isnt_installed_any_more, "This source isn't installed any more")
            // F-13: chapters saved on the phone still open without the source.
            // MANGA-ORDER-1: in chapter order, not download order.
            chapters = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { MangaOffline.chapters(context, providerId, url) }.takeIf { it.isNotEmpty() }
            // r39 item 38: the whole page kept with the downloads (every chapter, not only the saved ones).
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { MangaOfflineBook.get(context, providerId, url) }?.let { b ->
                details = b.details; chapters = b.chapters; error = null
            }
            return@LaunchedEffect
        }
        error = null
        // R16 (G7): runCatching also caught the cancellation of an old load (Retry, or leaving the
        // page), which then put "Couldn't load" over the new one. Cancellation is rethrown now.
        // G7-MB1: the chapter list is keyed by URL; a chapter listed twice is shown once.
        try {
            // forkbycarl REFRESH-2: never waits for ever on a source that hangs (the page said nothing for minutes).
            updatingMetadata = true
            val previousDetails = details
            val previousChapters = chapters
            val got = kotlinx.coroutines.withTimeoutOrNull(60_000) { provider.details(url) to provider.chapters(url).distinctBy { it.url } }
                ?: throw java.io.IOException("La fuente no respondió en 60 segundos")
            val d = got.first; val ch = got.second
            // Issue #79: an empty answer (an extension that hides its network error) keeps the kept page.
            details = MangaOfflineBook.merge(d, kept?.details)
            chapters = if (ch.isEmpty() && kept != null) kept.chapters else ch
            MangaDetailMemory.put(providerId, url, details, chapters)
            if (ch.isNotEmpty()) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                dev.asfakul.yumeiro.cache.DataCache.write("manga_page_age", pageKey, "1")
            }
            // forkbycarl REFRESH-1: a refresh says it worked (the page stays on screen while it runs, no skeleton).
            if (previousDetails != details || previousChapters != chapters) {
                dev.asfakul.yumeiro.ui.components.AppMessages.success(context, "Datos de la extensión actualizados")
            }
            // forkbycarl NEWS-NOW: a saved title refreshed here sends its new chapters to Novedades right away (Chimahon).
            MangaLibrary.get(providerId, url)?.takeIf { it.saved && ch.isNotEmpty() }?.let { saved ->
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    dev.asfakul.yumeiro.fork.UpdateFailures.clear(context, "manga", saved.key)
                    val fresh = dev.asfakul.yumeiro.fork.UpdateBaseline.mangaSeen(context, saved, ch)
                    if (fresh.isNotEmpty()) dev.asfakul.yumeiro.fork.NewsHistory.addChapters(context, saved, fresh)
                }
            }
        }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) {
            // F-13: no connection (or the source broke): the chapters saved on this phone stay readable.
            val saved = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { MangaOffline.chapters(context, providerId, url) }
            if (saved.isNotEmpty()) chapters = saved
            // r39 item 38: with downloads, the full page as it was online (all chapters; the saved ones open).
            val book = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { MangaOfflineBook.get(context, providerId, url) }
            if (book != null) { details = book.details; chapters = book.chapters }
            error = if (book != null) null else OnlineErrors.friendly(e)
            // forkbycarl REFRESH-1: a failed refresh used to keep the saved page in silence (it looked like it did nothing).
            if (book != null && attempt > 0) dev.asfakul.yumeiro.ui.components.AppMessages.error(context, "No se pudo actualizar: " + OnlineErrors.friendly(e))
        }
        } finally {
            updatingMetadata = false
            pulling = false
            // forkbycarl COVER-3: a refresh also asks again for a cover that failed before.
            if (attempt > 0) dev.asfakul.yumeiro.ui.image.CoverRetry.bump()
        }
    }
    val offlineGen by MangaOffline.changes.collectAsState()
    val offlineOn = remember { dev.asfakul.yumeiro.FeatureFlags.on(context, dev.asfakul.yumeiro.FeatureFlags.Flag.OFFLINE_MANGA) }
    val saving by MangaOffline.progress.collectAsState()
    val savedUrls by produceState(emptySet<String>(), offlineGen, chapters) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { MangaOffline.list(context) }
            .filter { it.providerId == providerId && it.mangaUrl == url }.map { it.chapterUrl }.toSet()
    }
    val entry = library.firstOrNull { it.providerId == providerId && it.url == url }
    // r39 item 38: a title with saved chapters keeps its whole page for offline (refreshed on every online load).
    // forkbycarl CACHE-LIB: a title in the library keeps its page too, so opening it from the library shows the last
    // copy at once with no reload (Refresh, or an update that finds new chapters, renews it).
    // forkbycarl CACHE-ALL: every title opened keeps its page (details, cover address and chapters) in the app's files,
    // so the next open shows it at once with no reload, even after closing the app. Pull down to refresh it.
    LaunchedEffect(details, chapters) {
        val d = details; val ch = chapters
        if (d != null && !ch.isNullOrEmpty() && error == null) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { MangaOfflineBook.save(context, d, ch) }
        pulling = false
    }
    LaunchedEffect(pulling) { if (pulling) { kotlinx.coroutines.delay(75_000); pulling = false } }
    LaunchedEffect(error) { if (error != null) pulling = false }
    // r39 item 39: with no connection a saved chapter opens; another one says to connect (the list stays whole).
    var dlSheet by remember { mutableStateOf(false) }
    val item = MangaItem(providerId, url, details?.title?.takeIf { it.isNotBlank() } ?: title,
        details?.cover?.takeIf { it.isNotBlank() } ?: entry?.cover ?: cover?.takeIf { it.isNotBlank() })
    val advisory = rememberMangaInfo(providerId, url, item.title, details, provider?.name, provider?.lang, cacheOnly = details == null, revision = attempt, onResolving = { resolvingCatalog = it })
    val openChapter: (MangaItem, MangaChapter) -> Unit = { it, ch ->
        if (ch.url !in savedUrls && !dev.asfakul.yumeiro.network.Connectivity.isOnline(context))
            dev.asfakul.yumeiro.ui.components.AppMessages.error(context, tr(R.string.offline_cant_load, "Can't load — connect to the internet"))
        else onRead(it, ch, advisory)
    }
    // r53 item 18: progress on the user's trackers marks the chapters up to it read here (only adds).
    LaunchedEffect(providerId, url, chapters?.size) {
        val ch = chapters
        if (ch.isNullOrEmpty()) return@LaunchedEffect
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val remote = dev.asfakul.yumeiro.tracking.TrackPull.remoteProgress(context, dev.asfakul.yumeiro.tracking.mal.MalTrack.mangaKey(providerId, url), item.title, true)
            val read = MangaLibrary.get(providerId, url)?.readChapters.orEmpty().toSet()
            val mark = dev.asfakul.yumeiro.tracking.TrackPull.chaptersToMark(ch, remote, read)
            if (mark.isNotEmpty()) MangaLibrary.markRead(context, item, mark, true)
        }
    }
    // Saved before the details arrived (or saved from an older build without a cover): fill it in now.
    // FINAL-18: refreshMeta loads the library file when it is not loaded yet; with a fast source the
    // details arrived before the IO load above finished, so the file was read on the main thread
    // (MangaRetryDeviceTest.libraryLoadIsOffMain, run 44640073858). It runs on IO now.
    LaunchedEffect(details, entry?.key) {
        details?.let { d -> kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { MangaLibrary.refreshMeta(context, providerId, url, d.title, d.cover ?: cover) } }
    }
    // B20: this profile opened the title (weak interest); its genres stand in until AniList's tags arrive.
    val tasteRef = remember(providerId, url, item.title, details) { dev.asfakul.yumeiro.intel.TasteRefs.manga(providerId, url, item.title, item.cover, details?.genres.orEmpty()) }
    // r41 item 63: rich details (AniList, then MangaDex / MangaBaka), saved for offline; tabs above the chapters.
    val richRequest = remember(item.title) { dev.asfakul.yumeiro.meta.MediaDetailService.Request(dev.asfakul.yumeiro.meta.MediaDetails.Kind.MANGA, item.title) }
    val rich = dev.asfakul.yumeiro.ui.screens.details.rememberMediaDetails(richRequest)
    val richTabs = remember(rich) { dev.asfakul.yumeiro.ui.screens.details.RichTab.available(rich) }
    // 22-Dec item 5: the saved title keeps its score for its Reading poster.
    LaunchedEffect(rich?.score, entry != null) {
        rich?.score?.let { sc -> kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { dev.asfakul.yumeiro.sources.manga.MangaLibrary.setScore(context, providerId, url, sc) } }
    }
    var richTabId by rememberSaveable(url) { mutableStateOf("chapters") }
    val richTab = richTabs.firstOrNull { it.id == richTabId } ?: dev.asfakul.yumeiro.ui.screens.details.RichTab.CHAPTERS
    // r70 item 7: the new tab's rows glide in like every other in-page tab (TabItems.kt).
    val tabSwitch = dev.asfakul.yumeiro.ui.components.rememberTabSwitch(richTabs.indexOf(richTab))
    val readCount = entry?.readChapters?.size ?: 0
    val richProgress = dev.asfakul.yumeiro.ui.screens.details.RichDetails.Progress(readCount, rich?.chapters ?: chapters?.size, dev.asfakul.yumeiro.ui.screens.details.RichDetails.Measure.CHAPTER)
    val openRecManga = dev.asfakul.yumeiro.ui.screens.intel.LocalRecOpener.current
    LaunchedEffect(details != null) {
        if (details != null) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { dev.asfakul.yumeiro.intel.TasteSignals.opened(context, tasteRef) } }
    }
    // r44 (message 17, manga 1): the scanlation groups this person hid for the title (the list, Continue and the
    // downloads use the groups left).
    val scanGen by dev.asfakul.yumeiro.sources.manga.MangaScanlators.changes.collectAsState()
    val hiddenGroups by produceState(emptySet<String>(), scanGen, providerId, url) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { dev.asfakul.yumeiro.sources.manga.MangaScanlators.hidden(context, providerId, url) }
    }
    val groups = remember(chapters) { dev.asfakul.yumeiro.sources.manga.MangaScanlators.groups(chapters.orEmpty()) }
    var groupSheet by remember { mutableStateOf(false) }
    // r48: every path (source, kept page, saved chapters) reaches the URL-keyed list once per URL.
    val shown = remember(chapters, hiddenGroups) { chapters?.let { dev.asfakul.yumeiro.sources.manga.MangaScanlators.filter(it.distinctBy { c -> c.url }, hiddenGroups) } }
    if (groupSheet) ScanlatorSheet(groups, hiddenGroups, onChange = { dev.asfakul.yumeiro.sources.manga.MangaScanlators.setHidden(context, providerId, url, it) },
        onDismiss = { groupSheet = false })
    val sorted = shown?.let { if (newestFirst) it else it.reversed() }
    // r36 B1 (#62-1): hold a chapter to mark it (and every older one) read or not read.
    run {
        val m = markFor
        val all = shown.orEmpty()
        MarkProgressSheet(
            title = m?.name, done = m != null && entry?.readChapters?.contains(m.url) == true, reading = true,
            canMarkEarlier = m != null && all.indexOf(m) in 0 until all.size - 1,
            onMark = { on -> m?.let { MangaLibrary.markRead(context, item, listOf(it.url), on) } },
            onMarkUpToHere = { m?.let { c -> val i = all.indexOf(c); if (i >= 0) MangaLibrary.markRead(context, item, all.drop(i).map { it.url }, true) } },
            onDismiss = { markFor = null },
        )
    }

    // r39 item 31: download several chapters at once (next 1 / 5 / 10 / 25, unread, all), stop, or remove them all.
    run {
        val all = shown.orEmpty()
        // The title page lists newest first; reading order is the reverse.
        val order = remember(all) { all.asReversed().map { it.url } }
        val readSet = entry?.readChapters.orEmpty().toSet()
        val waitingKeys = all.map { MangaOffline.folderName(providerId, it.url) }.filter { it in saving }
        fun picked(c: dev.asfakul.yumeiro.sources.reading.ReadingDownloads.Choice) =
            dev.asfakul.yumeiro.sources.reading.ReadingDownloads.pick(order, readSet, savedUrls, entry?.lastChapterUrl, c)
        dev.asfakul.yumeiro.ui.components.ReadingDownloadSheet(
            open = dlSheet, title = item.title, savedCount = savedUrls.size, waiting = waitingKeys.size,
            count = { c -> if (provider == null) 0 else picked(c).count { u -> MangaOffline.folderName(providerId, u) !in saving } },
            onPick = { c ->
                val p = provider ?: return@ReadingDownloadSheet
                val urls = picked(c).toSet()
                val list = all.asReversed().filter { it.url in urls }
                var told = false // one error message for the batch, not one per chapter
                list.forEach { ch -> MangaOffline.enqueue(context, p, item, ch) { e ->
                    if (e != null && e !is kotlinx.coroutines.CancellationException && !told) { told = true
                        dev.asfakul.yumeiro.ui.components.AppMessages.error(context, "Couldn't save: ${OnlineErrors.friendly(e)}") }
                } }
                if (list.isNotEmpty()) dev.asfakul.yumeiro.ui.components.AppMessages.success(context, tr(R.string.rd_queued, "Downloading %1\$d chapters", list.size))
            },
            onStop = { all.forEach { ch -> if (MangaOffline.folderName(providerId, ch.url) in saving) MangaOffline.cancel(providerId, ch.url) } },
            onRemoveAll = {
                savedUrls.forEach { u -> MangaOffline.delete(context, providerId, u) }
                dev.asfakul.yumeiro.ui.components.AppMessages.success(context, tr(R.string.removed_from_this_device, "Removed from this device"))
            },
            onDismiss = { dlSheet = false },
        )
    }

    // r39 items 40-42: the person's own poster / banner and note for this title (on the phone; offline too).
    val artKey = dev.asfakul.yumeiro.library.TitleArt.mangaKey(providerId, url)
    val myCover = dev.asfakul.yumeiro.ui.components.rememberTitleArt(artKey, banner = false, fallback = item.cover)
    val myBanner = dev.asfakul.yumeiro.ui.components.rememberTitleArt(artKey, banner = true, fallback = null)
    var artSheet by remember { mutableStateOf(false) }
    dev.asfakul.yumeiro.ui.components.TitleArtSheet(artKey, artSheet) { artSheet = false }
    val web = remember(provider, url) { provider?.let { p -> runCatching { p.webUrl(url) }.getOrNull() } }
    if (categoriesOpen) entry?.takeIf { it.saved }?.let { e ->
        val cats = dev.asfakul.yumeiro.ui.screens.library.readingCategories(dev.asfakul.yumeiro.library.LibraryCategories.Domain.MANGA)
        val key = dev.asfakul.yumeiro.ui.screens.library.mangaCategoryKey(e)
        dev.asfakul.yumeiro.ui.screens.library.CategoryPickSheet(
            dev.asfakul.yumeiro.library.LibraryCategories.Domain.MANGA, item.title, cats.of(key),
            onDismiss = { categoriesOpen = false }, onRemove = null,
        ) { picked ->
            dev.asfakul.yumeiro.library.LibraryCategories.Store.update(context, dev.asfakul.yumeiro.library.LibraryCategories.Domain.MANGA) { it.assign(key, picked.toSet()) }
        }
    }
    if (askCategories) dev.asfakul.yumeiro.ui.screens.library.SaveCategoryPrompt(
        dev.asfakul.yumeiro.library.LibraryCategories.Domain.MANGA, item.title,
        dev.asfakul.yumeiro.ui.screens.library.mangaCategoryKey(item.providerId, item.url),
        newlySaved = newCategorySave,
        onRemove = { if (entry?.saved == true) MangaLibrary.toggleSaved(context, item) },
    ) { askCategories = false }
    if (migrateOpen) entry?.let { e ->
        dev.asfakul.yumeiro.fork.SourceMigrationSheet(e, onDismiss = { migrateOpen = false }, onDone = onBack)
    }
    Column(Modifier.fillMaxSize().testTag("manga_detail")) {
        SubPageHeader(title = item.title, onBack = onBack, subtitle = if (updatingMetadata || resolvingCatalog) stringResource(R.string.metadata_updating) else provider?.name) {
            IconButton(onClick = { artSheet = true }, modifier = Modifier.testTag("title_art_button")) {
                Icon(Icons.Default.Wallpaper, tr(R.string.title_art_edit, "Poster & banner"), tint = TextPrimary)
            }
            if (offlineOn && (provider != null || savedUrls.isNotEmpty()) && !chapters.isNullOrEmpty())
                dev.asfakul.yumeiro.ui.components.ReadingDownloadButton(saved = savedUrls.isNotEmpty()) { dlSheet = true }
            IconButton(onClick = { attempt++ }) {
                Icon(androidx.compose.material.icons.Icons.Default.Refresh, "Actualizar")
            }
            dev.asfakul.yumeiro.fork.MangaTitleMenu(
                onRefresh = { attempt++; dev.asfakul.yumeiro.ui.components.AppMessages.success(context, "Actualizando…") },
                onCategories = {
                    if (entry?.saved != true) MangaLibrary.toggleSaved(context, item)
                    categoriesOpen = true
                },
                onMigrate = if (entry?.saved == true) ({ migrateOpen = true }) else null,
                onShare = { dev.asfakul.yumeiro.fork.shareTitle(context, item.title, web) },
                onMarkAll = shown?.takeIf { it.isNotEmpty() }?.let { all -> { read: Boolean -> MangaLibrary.markRead(context, item, all.map { it.url }, read) } },
            )
        }
        val resume = entry?.lastChapterUrl?.let { u -> chapters?.firstOrNull { it.url == u } }
        val target = resume ?: shown?.lastOrNull()
        Box(Modifier.fillMaxSize()) {
        androidx.compose.material3.pulltorefresh.PullToRefreshBox(isRefreshing = pulling, onRefresh = { pulling = true; attempt++ }, modifier = Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().testTag("manga_detail_list"), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            item("head") {
                var coverPreview by remember(providerId, url) { mutableStateOf(false) }
                dev.asfakul.yumeiro.ui.screens.online.ArtworkPreviewDialog(coverPreview, onDismiss = { coverPreview = false }, onEdit = { artSheet = true }) { modifier ->
                    MangaCoverImage(providerId, myCover, modifier, contentScale = androidx.compose.ui.layout.ContentScale.Fit)
                }
                dev.asfakul.yumeiro.fork.MangaTitleHeader(
                    providerId, myCover, item.title, details?.author, details?.status?.takeIf { it.isNotBlank() } ?: advisory.status, provider?.name,
                        catalogueScore = advisory.score,
                    banner = myBanner, titleKey = artKey, revision = attempt,
                        description = details?.description.orEmpty(), sourceUrl = url,
                    onCoverClick = { coverPreview = true },
                    metadata = listOfNotNull(advisory.type.takeIf { it.isNotBlank() }, advisory.year?.toString()) + dev.asfakul.yumeiro.fork.titleSourceMetadata(
                        provider?.ecosystem,
                        provider?.lang,
                        chapters?.size?.takeIf { it > 0 }?.let { stringResource(R.string.chapters_2, it) },
                    ),
                )
            }
            AgeRating.from(advisory.age)?.let { rating ->
                item("manga_advisory") {
                    ViewerAdvisory(rating, advisory.warnings, Modifier.padding(horizontal = 16.dp))
                }
            }
            item("actions") {
                dev.asfakul.yumeiro.fork.MangaActionRow(
                    saved = entry?.saved == true,
                    onCategories = {
                        newCategorySave = entry?.saved != true
                        if (newCategorySave) MangaLibrary.toggleSaved(context, item)
                        askCategories = true
                    },
                    onToggleSaved = {
                        val adding = entry?.saved != true; MangaLibrary.toggleSaved(context, item); newCategorySave = adding; askCategories = adding
                        // forkbycarl: the chapters on screen are the starting point of the next update (Mihon / Chimahon).
                        val known = chapters.orEmpty()
                        if (adding && known.isNotEmpty()) kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                            dev.asfakul.yumeiro.fork.UpdateBaseline.remember(context, dev.asfakul.yumeiro.fork.UpdateBaseline.MANGA, item.providerId + "|" + item.url, dev.asfakul.yumeiro.fork.UpdateBaseline.mangaRecord(known))
                        }
                    },
                    nextText = dev.asfakul.yumeiro.fork.nextChapterText(chapters),
                    onNext = {
                        val today = dev.asfakul.yumeiro.fork.ChapterCalendar.localDay(System.currentTimeMillis())
                        val p = dev.asfakul.yumeiro.fork.ChapterCalendar.predict(chapters.orEmpty().map { it.dateUpload }, today)
                        dev.asfakul.yumeiro.ui.components.AppMessages.success(context,
                            if (p == null) "La fuente no da fechas suficientes para calcularlo"
                            else "Suele salir cada ${p.everyDays} días. Próximo: ${dev.asfakul.yumeiro.fork.ChapterCalendar.label(p.day, today)}")
                    },
                    onWeb = web?.let { w -> { openMangaInBrowser(context, w) } },
                ) {
                    dev.asfakul.yumeiro.ui.screens.tracking.TrackButton(dev.asfakul.yumeiro.tracking.mal.MalTrack.mangaKey(providerId, url), item.title, manga = true)
                }
            }
            details?.description?.takeIf { it.isNotBlank() }?.let { description -> item("desc") {
                dev.asfakul.yumeiro.fork.TitleSynopsis(artKey, description, Modifier.padding(top = 4.dp))
            } }
            details?.genres.orEmpty().ifEmpty { advisory.genres }.takeIf { it.isNotEmpty() }?.let { raw -> item("genres") {
                // Group W (B2): one tidy name per genre, as everywhere else.
                val g = dev.asfakul.yumeiro.ui.components.rememberCleanGenres(raw)
                if (g.isNotEmpty()) dev.asfakul.yumeiro.fork.MangaGenreChips(g.distinct(), onSearchGenre)
            } }
            item("extra_title_actions") {
                dev.asfakul.yumeiro.fork.TitleExtras(artKey) {
                    dev.asfakul.yumeiro.ui.components.TitleNoteCard(artKey)
                    if (details != null) {
                        dev.asfakul.yumeiro.ui.screens.intel.TasteRateButton(tasteRef, Modifier.padding(top = 10.dp))
                        // 2.7.3 item 58: Interested / Not interested, here in the fork's title page.
                        dev.asfakul.yumeiro.ui.screens.online.InterestEntry(
                            dev.asfakul.yumeiro.ui.screens.online.InterestTarget(dev.asfakul.yumeiro.intel.Interest.Kind.MANGA, dev.asfakul.yumeiro.intel.TasteRefs.mangaKey(providerId, url), item.title, details?.genres.orEmpty(), tasteRef),
                            "manga_detail_interest", Modifier.padding(top = 8.dp),
                        )
                        dev.asfakul.yumeiro.ui.screens.intel.SimilarByStory(tasteRef, Modifier.padding(top = 8.dp))
                        if (provider != null && onOpenTitle != null) {
                            dev.asfakul.yumeiro.fork.MangaRelatedRow(
                                asked = relatedAsked, onAsk = { relatedAsked = true }, list = related,
                                inLibrary = library.filter { it.saved && it.providerId == providerId }.mapTo(HashSet()) { it.url },
                                onOpen = onOpenTitle,
                            )
                        }
                    }
                }
            }
            if (richTabs.size > 1) item("md_tabs") { dev.asfakul.yumeiro.ui.screens.details.RichTabRow(richTabs, richTab, dev.asfakul.yumeiro.meta.MediaDetails.Kind.MANGA) { richTabId = it.id } }
            if (richTab != dev.asfakul.yumeiro.ui.screens.details.RichTab.CHAPTERS) rich?.let {
                tabItems(tabSwitch) { richTabItems(richTab, it, richProgress, showSynopsis = details?.description.isNullOrBlank(), onOpen = openRecManga) }
            }
            error?.let { e -> item("err") { StateMessage(Icons.Default.ErrorOutline, tr(R.string.couldnt_load, "Couldn't load"), e, primary = tr(R.string.retry, "Retry") to { attempt++ }) } }
            if (richTab == dev.asfakul.yumeiro.ui.screens.details.RichTab.CHAPTERS && chapters == null && error == null) item("loading") {
                dev.asfakul.yumeiro.ui.components.SkeletonList(rows = 6, modifier = Modifier.padding(top = 12.dp))
            }
            if (richTab == dev.asfakul.yumeiro.ui.screens.details.RichTab.CHAPTERS) sorted?.let { all ->
                // Issue #79: "Downloaded" shows only the chapters saved on this phone.
                val savedOnly = onlySaved && savedUrls.isNotEmpty()
                val downloaded = if (savedOnly) all.filter { it.url in savedUrls } else all
                val readUrls = entry?.readChapters.orEmpty().toHashSet()
                val list = if (onlyUnread) downloaded.filter { it.url !in readUrls } else downloaded
                item("ch_head") {
                    dev.asfakul.yumeiro.fork.ChapterHeader(
                        title = stringResource(R.string.chapters_2, all.size),
                        actions = {
                            if (groups.size > 1) dev.asfakul.yumeiro.ui.components.FilterIconButton(hiddenGroups.count { h -> groups.any { it.first == h } }, { groupSheet = true },
                                "manga_scanlators", tr(R.string.scan_groups, "Scanlation groups"))
                            IconButton(onClick = { newestFirst = !newestFirst }) { Icon(Icons.Default.SwapVert, stringResource(R.string.sort), tint = TextSecondary) }
                        },
                        chips = {
                            dev.asfakul.yumeiro.ui.screens.online.OnlineChip("No leídos", onlyUnread,
                                onClick = { onlyUnread = !onlyUnread }, modifier = Modifier.testTag("manga_filter_unread"))
                            if (savedUrls.isNotEmpty()) dev.asfakul.yumeiro.ui.screens.online.OnlineChip(
                                stringResource(R.string.ym_downloaded) + " · " + all.count { it.url in savedUrls }, savedOnly,
                                onClick = { onlySaved = !onlySaved }, modifier = Modifier.testTag("manga_filter_downloaded"),
                            )
                        },
                    )
                }
                tabItems(tabSwitch) { items(list, key = { it.url }) { ch ->
                    val meta = listOfNotNull(
                        ch.dateUpload.takeIf { it > 0 }?.let { dev.asfakul.yumeiro.fork.chapterDateText(it) },
                        ch.scanlator, if (entry?.lastChapterUrl == ch.url) tr(R.string.page_2, "Page %1\$s", entry.lastPage + 1) else null,
                    ).joinToString(" • ")
                    dev.asfakul.yumeiro.fork.MangaChapterLine(
                        name = ch.name, read = ch.url in readUrls, meta = meta,
                        onClick = { openChapter(item, ch) }, onLongClick = { markFor = ch },
                        thumb = { MangaCoverImage(providerId, myCover, Modifier.fillMaxSize()) },
                    ) {
                        // F-13: save this chapter on the phone / saving (tap to stop) / saved (tap to remove).
                        val key = MangaOffline.folderName(providerId, ch.url)
                        val pct = saving[key]
                        val isSaved = ch.url in savedUrls
                        if (offlineOn || isSaved) IconButton(
                            onClick = {
                                when {
                                    pct != null -> MangaOffline.cancel(providerId, ch.url)
                                    isSaved -> { MangaOffline.delete(context, providerId, ch.url); dev.asfakul.yumeiro.ui.components.AppMessages.success(context, tr(R.string.removed_from_this_device, "Removed from this device")) }
                                    provider != null -> MangaOffline.enqueue(context, provider, item, ch) { e ->
                                        if (e == null) dev.asfakul.yumeiro.ui.components.AppMessages.success(context, tr(R.string.saved_for_offline_reading, "Saved for offline reading")) else dev.asfakul.yumeiro.ui.components.AppMessages.error(context, "Couldn't save: ${OnlineErrors.friendly(e)}")
                                    }
                                }
                            },
                            modifier = Modifier.testTag("manga_offline_${ch.url.hashCode()}"),
                        ) {
                            when {
                                pct != null -> CircularProgressIndicator(progress = { pct }, color = SpotifyGreen, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                                isSaved -> Icon(Icons.Default.DownloadDone, stringResource(R.string.saved_on_this_device_tap_to), tint = SpotifyGreen)
                                else -> Icon(Icons.Default.Download, stringResource(R.string.save_for_offline_reading), tint = TextSecondary)
                            }
                        }
                    }
                } }
            }
        }
        }
        target?.let { ch ->
            androidx.compose.material3.ExtendedFloatingActionButton(
                onClick = { openChapter(item, ch) }, containerColor = SpotifyGreen, contentColor = OnAccent, shape = yuRound(18),
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp).testTag("manga_read"),
            ) {
                Icon(Icons.Default.PlayArrow, null)
                Spacer(Modifier.width(8.dp))
                Text(if (resume != null) "Continuar" else tr(R.string.start_reading, "Start reading"), maxLines = 1)
            }
        }
        }
    }
}

/** r44 (message 17, manga 3): auto scroll is on (kept across chapters while the reader is open). */
object MangaAutoScroll {
    var on by mutableStateOf(false)
}

/** r44 (message 17, manga 1): which scanlation groups' chapters this title lists (Mihon-style choice). */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun ScanlatorSheet(groups: List<Pair<String, Int>>, hidden: Set<String>, onChange: (Set<String>) -> Unit, onDismiss: () -> Unit) {
    dev.asfakul.yumeiro.ui.components.YuSheet(onDismissRequest = onDismiss, modifier = Modifier.testTag("manga_scanlator_sheet")) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(tr(R.string.scan_groups, "Scanlation groups"), color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text(tr(R.string.scan_groups_sub, "Only chapters from the ticked groups are listed and read next"), color = TextTertiary, fontSize = 12.sp)
                }
                if (hidden.isNotEmpty()) androidx.compose.material3.TextButton(onClick = { onChange(emptySet()) }, modifier = Modifier.testTag("manga_scanlator_all")) { Text(tr(R.string.scan_show_all, "Show all")) }
            }
            Spacer(Modifier.height(8.dp))
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                items(groups, key = { it.first }) { (name, count) ->
                    val on = name !in hidden
                    // The last ticked group can't be unticked (an empty list helps nobody).
                    val canToggle = !on || groups.count { it.first !in hidden } > 1
                    Row(Modifier.fillMaxWidth().clip(yuRound(12)).clickable(enabled = canToggle) { onChange(if (on) hidden + name else hidden - name) }
                        .padding(vertical = 4.dp).testTag("manga_scanlator_row"), verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.Checkbox(checked = on, onCheckedChange = if (canToggle) { _ -> onChange(if (on) hidden + name else hidden - name) } else null,
                            colors = androidx.compose.material3.CheckboxDefaults.colors(checkedColor = SpotifyGreen, checkmarkColor = OnAccent))
                        Text(name.ifBlank { tr(R.string.scan_unknown, "No group name") }, color = TextPrimary, fontSize = 14.sp, maxLines = 2,
                            overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text(count.toString(), color = TextTertiary, fontSize = 12.sp, modifier = Modifier.padding(end = 6.dp))
                    }
                }
            }
        }
    }
}

/** Cover art with the headers its source needs; falls back to a book glyph when it can't load. */
@Composable
fun MangaCoverImage(
    providerId: String,
    cover: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    mangaUrl: String? = null,
    titleKey: String? = null,
) {
    val hub by SourceHub.state.collectAsState()
    val provider = remember(providerId, hub.generation) { SourceHub.manga(providerId) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val safeCover = remember(cover, providerId, provider) {
        dev.asfakul.yumeiro.fork.LibraryHealer.sanitizeCover(cover, providerId, provider?.name, provider?.baseUrl)
            ?: cover?.let { dev.asfakul.yumeiro.sources.manga.MangaWeb.join(provider?.baseUrl, it) }
            ?: cover
    }
    val headers = remember(provider) { runCatching { provider?.coverHeaders() }.getOrNull().orEmpty() }
    // forkbycarl COVER-1: Mihon extensions load covers with their own client (cookies, Cloudflare), as in Chimahon.
    val viaSource = remember(provider) { provider is dev.asfakul.yumeiro.sources.tachiyomi.MihonMangaProvider }
    dev.asfakul.yumeiro.ui.screens.online.PosterImage(
        safeCover, headers, modifier, titleKey = titleKey,
        fallbackIcon = Icons.AutoMirrored.Filled.MenuBookMirrored,
        contentScale = contentScale,
        sourceId = if (viaSource && safeCover != null && !safeCover.startsWith("file:") && !safeCover.startsWith("content:") && !safeCover.startsWith("/")) providerId else null,
        onLoadError = {
            scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                dev.asfakul.yumeiro.fork.LibraryHealer.repairFailedMangaCover(context, providerId, cover, safeCover, mangaUrl)
            }
        },
    )
}

/** A decoded page: one bitmap, or strips top to bottom for a tall page (G7-MR1, [MangaPagePlan]). */
internal class PageBitmap(val strips: List<Bitmap>, val width: Int, val height: Int) {
    val bytes: Int get() = strips.sumOf { it.byteCount }
}

// r57 item 28 (#102, "downloaded manga: black page, still loading"): 64 MB held only four 1080x3200 pages (14 MB
// each), so reading ahead pushed out the very page that came next and it was decoded again on screen. The cache
// now grows with the app's memory (a quarter of the heap, 64–256 MB) and reading ahead stops before it would push
// out what it made ([readAheadBudget]).
private val pageCache = object : android.util.LruCache<String, PageBitmap>(
    (Runtime.getRuntime().maxMemory() / 4).coerceIn(64L * 1024 * 1024, 256L * 1024 * 1024).toInt(),
) {
    override fun sizeOf(key: String, value: PageBitmap) = value.bytes
}

/**
 * r58 item 28: changes each time a decoded page lands in [pageCache]. The strip composes the next page ahead of time
 * (its prefetch), often before reading ahead has decoded it; a page composed then kept "not ready" and showed the
 * black placeholder for a frame or two when scrolled to (r58 runs 50109916191 / 50109928775: placeholder@0, then the
 * cached picture 33–104 ms later). Reading this makes such a page look in the cache again.
 */
private val pageCacheGen = androidx.compose.runtime.mutableIntStateOf(0)

/**
 * r62 (crash lane, P0 app closing): decoded pages were never given back, so after reading manga they stayed in
 * native memory while the person watched video (A35 killed at PSS 1012 MB). Called from the app's onTrimMemory and
 * the memory ceiling: hidden UI / running low keeps a quarter (the pages just read, so going back is still instant),
 * critical or the app in the background frees them all. Downloaded page bytes on disk are not touched.
 */
@Suppress("DEPRECATION")
fun trimMangaPages(level: Int) {
    when {
        level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND ||
            level == android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL -> pageCache.evictAll()
        level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
            level == android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> pageCache.trimToSize(pageCache.maxSize() / 4)
    }
}

/** Decoded bytes reading ahead may hold (with the page on screen) without pushing a page it made out of the cache. */
private fun readAheadBudget(): Int = pageCache.maxSize() / 4 * 3

/** The decoded page if it is ready (no wait), so a page scrolled to shows on its first frame. */
private fun cachedPage(provider: MangaProvider, page: MangaPageRef, original: Boolean): PageBitmap? {
    val bytesKey = dev.asfakul.yumeiro.sources.manga.MangaChapterPreload.key(provider.id, page)
    return pageCache.get(if (original) "$bytesKey|o" else bytesKey)
}

private suspend fun loadPage(context: android.content.Context, provider: MangaProvider, page: MangaPageRef, lowRam: Boolean, original: Boolean = false): PageBitmap = withContext(Dispatchers.IO) {
    val bytesKey = dev.asfakul.yumeiro.sources.manga.MangaChapterPreload.key(provider.id, page)
    val key = if (original) "$bytesKey|o" else bytesKey
    pageCache.get(key)?.let { return@withContext it }
    // r36 A4: online pages come from the disk copy after the first load (saved chapters are already on disk).
    val img = if (provider.ecosystem == "offline") provider.image(page)
        else dev.asfakul.yumeiro.sources.manga.MangaImage(dev.asfakul.yumeiro.sources.manga.MangaPageBytes.of(context).get(bytesKey) { provider.image(page).bytes }, null)
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(img.bytes, 0, img.bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) error("This page isn't an image")
    val plan = dev.asfakul.yumeiro.sources.manga.MangaPagePlan.plan(bounds.outWidth, bounds.outHeight,
        if (lowRam) dev.asfakul.yumeiro.sources.manga.MangaPagePlan.PAGE_BUDGET_LOW_RAM else dev.asfakul.yumeiro.sources.manga.MangaPagePlan.PAGE_BUDGET,
        if (original) Int.MAX_VALUE else dev.asfakul.yumeiro.sources.manga.MangaPagePlan.MAX_WIDTH)
    val opts = BitmapFactory.Options().apply { inSampleSize = plan.sample }
    // r48 (#91): two decodes at a time at most (a fling no longer decodes a dozen big pages at once).
    pageCache.get(key)?.let { return@withContext it }
    val strips: List<Bitmap> = dev.asfakul.yumeiro.sources.manga.MangaPageLoad.decode { pageCache.get(key)?.strips ?: decodeStrips(img.bytes, bounds.outWidth, plan, opts) }
    pageCache.get(key)?.let { return@withContext it }
    PageBitmap(strips, strips.maxOf { it.width }, strips.sumOf { it.height }).also { pageCache.put(key, it); pageCacheGen.intValue += 1; dev.asfakul.yumeiro.sources.manga.MangaPageLoad.noteWidth(it.width) }
}

/** A page's bitmaps: one, or one per band of a tall page (a format that can't be split stays one bitmap). */
private suspend fun decodeStrips(bytes: ByteArray, width: Int, plan: dev.asfakul.yumeiro.sources.manga.MangaPagePlan.Plan, opts: BitmapFactory.Options): List<Bitmap> {
    fun whole() = listOf(BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: error("This page isn't an image"))
    dev.asfakul.yumeiro.sources.manga.MangaPageLoad.noteDecoded() // r62: tests check retranslating decodes nothing
    if (plan.bands.size == 1) return whole()
    @Suppress("DEPRECATION")
    val dec = runCatching { android.graphics.BitmapRegionDecoder.newInstance(bytes, 0, bytes.size, false) }.getOrNull()
    // A format that can't be split (GIF): one bitmap as before, now within the page budget (under the draw limit).
    return if (dec == null) whole() else try {
        plan.bands.map { b ->
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            dec.decodeRegion(android.graphics.Rect(0, b.top, width, b.bottom), opts) ?: error("This page isn't an image")
        }
    } finally { dec.recycle() }
}

/**
 * Reader: vertical (webtoon) or paged (manga), pinch to zoom, progress saved per chapter.
 * F-18: previous / next chapter in the top bar, and a "Next chapter" card at the end of a chapter, so reading
 * goes on without going back to the title page. Each chapter gets fresh reader state ([key]).
 */
@OptIn(kotlinx.coroutines.FlowPreview::class)
@Composable
internal fun MangaReaderScreen(
    providerId: String, mangaUrl: String, mangaTitle: String, chapterUrl: String, chapterName: String,
    onBack: () -> Unit, initialAdvisory: MangaFacts.Info? = null,
    onTitle: () -> Unit = onBack,
) {
    val source = remember(providerId) { SourceHub.manga(providerId) }
    val known = remember(providerId, mangaUrl) { MangaDetailMemory.get(providerId, mangaUrl)?.details }
    val advisory = rememberMangaInfo(providerId, mangaUrl, mangaTitle, known, source?.name, source?.lang,
        cacheOnly = source == null || AgeRating.from(initialAdvisory?.age) != null, initial = initialAdvisory)
    var cover by remember(providerId, mangaUrl) {
        mutableStateOf(
            MangaDetailMemory.get(providerId, mangaUrl)?.details?.cover?.takeIf { it.isNotBlank() }
                ?: MangaLibrary.get(providerId, mangaUrl)?.cover,
        )
    }
    val artKey = dev.asfakul.yumeiro.library.TitleArt.mangaKey(providerId, mangaUrl)
    val poster = dev.asfakul.yumeiro.ui.components.rememberTitleArt(artKey, banner = false, fallback = cover)
    var cur by rememberSaveable { mutableStateOf(chapterUrl to chapterName) }
    // r76 DRP: "Reading — <title>" on Discord (no-op unless turned on); clears when the reader closes.
    LaunchedEffect(cur.first) { dev.asfakul.yumeiro.discord.DiscordPresence.reading(mangaTitle, cur.second) }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { dev.asfakul.yumeiro.discord.DiscordPresence.clear("reader") } }
    var chapters by remember { mutableStateOf<List<MangaChapter>>(emptyList()) }
    val readerContext = LocalContext.current
    val pageListCache = remember(providerId, mangaUrl) { dev.asfakul.yumeiro.sources.manga.MangaChapterPageCache() }
    val onlineProvider = remember(providerId) { SourceHub.manga(providerId) }
    // r62 (crash lane): leaving the reader keeps only a quarter of the decoded pages in memory.
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { pageCache.trimToSize(pageCache.maxSize() / 4) } }
    LaunchedEffect(providerId, mangaUrl) {
        // MANGA-ORDER-1: no connection, a broken source or a removed one: Previous / Next move through the chapters
        // saved on the phone (in chapter order), with no network request for chapters that aren't there.
        // The saved list comes first (from disk, at once), so the buttons work while the source is still timing out.
        chapters = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { MangaOffline.chapters(readerContext, providerId, mangaUrl) }
        val memoryChapters = MangaDetailMemory.get(providerId, mangaUrl)?.chapters.orEmpty()
        if (memoryChapters.isNotEmpty()) chapters = memoryChapters
        val kept = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { MangaOfflineBook.get(readerContext, providerId, mangaUrl) }
        if (cover.isNullOrBlank()) cover = kept?.details?.cover ?: MangaLibrary.get(providerId, mangaUrl)?.cover
        kept?.chapters?.takeIf { it.isNotEmpty() }?.let { chapters = it }
        val online = SourceHub.manga(providerId)?.let { p ->
            if (memoryChapters.isNotEmpty() || !kept?.chapters.isNullOrEmpty()) null
            else try { p.chapters(mangaUrl) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null }
        }
        if (!online.isNullOrEmpty()) chapters = online
    }
    // r44 (message 17, manga 1): Previous / Next skip the scanlation groups hidden for this title.
    val scanGen by dev.asfakul.yumeiro.sources.manga.MangaScanlators.changes.collectAsState()
    val hiddenGroups by produceState(emptySet<String>(), scanGen, providerId, mangaUrl) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { dev.asfakul.yumeiro.sources.manga.MangaScanlators.hidden(readerContext, providerId, mangaUrl) }
    }
    // r44 (message 17, manga 3): auto scroll keeps going into the next chapter and stops when the reader closes.
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { MangaAutoScroll.on = false } }
    val navChapters = remember(chapters, hiddenGroups, cur.first) { dev.asfakul.yumeiro.sources.manga.MangaScanlators.filter(chapters, hiddenGroups, keepUrl = cur.first)
        .let { if (dev.asfakul.yumeiro.fork.SkipDuplicates.get(readerContext)) dev.asfakul.yumeiro.fork.SkipDuplicates.filter(it, cur.first) else it } }
    val (prev, next) = remember(navChapters, cur.first) { dev.asfakul.yumeiro.sources.manga.MangaChapterNav.neighbours(navChapters, cur.first) }
    val lowRamReader = remember {
        (readerContext.getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager).isLowRamDevice
    }
    var session by remember { mutableStateOf(0) }
    var stripActive by remember { mutableStateOf(true) }
    val continuous = remember { readerContext.getSharedPreferences("plus_media", 0).getBoolean("continuous", true) }
    LaunchedEffect(stripActive, pageListCache, onlineProvider, providerId, next?.url, lowRamReader) {
        val upcoming = next ?: return@LaunchedEffect
        if (onlineProvider != null && DownloadPolicy.enabled(readerContext, "ahead") &&
            !dev.asfakul.yumeiro.security.Privacy.incognito.value) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                if (MangaOffline.saved(readerContext, providerId, upcoming.url) == null)
                    MangaOffline.enqueue(readerContext, onlineProvider, MangaItem(providerId, mangaUrl, mangaTitle, cover), upcoming)
            }
        }
        if (continuous && stripActive) return@LaunchedEffect
        val prefetchProvider = MangaOffline.provider(readerContext, providerId, upcoming.url, onlineProvider?.name ?: "Saved")
            ?: onlineProvider ?: return@LaunchedEffect
        val upcomingPages = try {
            pageListCache.get(providerId, upcoming.url) { prefetchProvider.pages(upcoming.url) }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            return@LaunchedEffect
        }
        for (index in MangaReaderControls.chapterStartPages(upcomingPages.size, lowRamReader)) {
            runCatching { loadPage(readerContext, prefetchProvider, upcomingPages[index], lowRamReader) }
                .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
        }
    }
    // r53 item 28: Reader settings → Preload next chapters (off, or 5–10 chapters after this one, nearest first).
    LaunchedEffect(cur.first, navChapters) {
        val n = MangaReaderPrefs.settings(readerContext).preloadChapters
        val online = SourceHub.manga(providerId) ?: return@LaunchedEffect
        if (n <= 0 || online.ecosystem == "offline") return@LaunchedEffect
        kotlinx.coroutines.delay(1_500)
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val ahead = dev.asfakul.yumeiro.sources.manga.MangaChapterNav.after(navChapters, cur.first, n).filter { MangaOffline.saved(readerContext, providerId, it.url) == null }
            // r62 item 28: Wi-Fi only (checked before each chapter) and a data limit per run; Stop in Reader settings.
            val rp = MangaReaderPrefs.settings(readerContext)
            dev.asfakul.yumeiro.sources.manga.MangaChapterPreload.run(readerContext, online, ahead, limitBytes = rp.preloadLimitMb.toLong() * 1024 * 1024,
                allowed = { !rp.preloadWifiOnly || !dev.asfakul.yumeiro.sources.manga.MangaChapterPreload.metered(readerContext) })
        }
    }
    dev.asfakul.yumeiro.ui.theme.PosterThemed(poster, tintSurfaces = true) {
        androidx.compose.runtime.key(session) {
            MangaReaderChapter(
                providerId, mangaUrl, mangaTitle, cur.first, cur.second, onBack,
                pageListCache = pageListCache, advisory = advisory,
                onTitle = onTitle,
                prev = prev, next = next, onGo = { c -> session++; cur = c.url to c.name },
                continuous = continuous, onStrip = { stripActive = it },
                onCross = { cur = it.url to it.name },
                // B20: only a known chapter list can say this is the last chapter (completes the title in the taste).
                isLast = navChapters.size > 1 && next == null && navChapters.any { it.url == cur.first },
            )
        }
    }
}

@Composable
private fun MangaReaderChapter(
    providerId: String, mangaUrl: String, mangaTitle: String, chapterUrl: String, chapterName: String, onBack: () -> Unit,
    onTitle: () -> Unit,
    pageListCache: dev.asfakul.yumeiro.sources.manga.MangaChapterPageCache,
    continuous: Boolean, onStrip: (Boolean) -> Unit, onCross: (MangaChapter) -> Unit,
    advisory: MangaFacts.Info,
    prev: MangaChapter?, next: MangaChapter?, onGo: (MangaChapter) -> Unit, isLast: Boolean = false,
) {
    val context = LocalContext.current
    val online = remember(providerId) { SourceHub.manga(providerId) }
    // F-13: a chapter saved on the phone reads from disk (no network, works with the source removed).
    val provider = remember(providerId, chapterUrl, online) { MangaOffline.provider(context, providerId, chapterUrl, online?.name ?: "Saved") ?: online }
    var pageVisible by remember(chapterUrl) { mutableStateOf(false) }
    var pages by remember(pageListCache, providerId, chapterUrl) {
        mutableStateOf(pageListCache.peek(providerId, chapterUrl))
    }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableStateOf(0) }
    // R29 item 3: reading mode per title (strip, pages left to right, pages right to left) and the reader's options.
    var mode by remember { mutableStateOf(MangaReaderPrefs.mode(context, providerId, mangaUrl)) }
    LaunchedEffect(advisory.type) {
        if (!MangaReaderPrefs.hasOwnMode(context, providerId, mangaUrl) &&
            context.getSharedPreferences("plus_media", 0).getBoolean("autoMode", true)) {
            mode = when (advisory.type.trim().lowercase()) {
                "manhwa", "manhua", "webtoon" -> MangaReaderControls.Mode.WEBTOON
                "manga", "comic", "cómic" -> MangaReaderControls.Mode.PAGED_RTL
                else -> mode
            }
        }
    }
    val vertical = mode == MangaReaderControls.Mode.WEBTOON
    LaunchedEffect(vertical) { onStrip(vertical) }
    var rs by remember { mutableStateOf(MangaReaderPrefs.settings(context)) }
    dev.asfakul.yumeiro.ui.components.HoldReaderRotation(rs.rotation)
    var settingsOpen by remember { mutableStateOf(false) }
    val nav = remember { ReaderNav() }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val surface = remember { androidx.compose.ui.focus.FocusRequester() }
    val backButton = remember { androidx.compose.ui.focus.FocusRequester() }
    var surfaceFocused by remember { mutableStateOf(false) }
    var chrome by remember { mutableStateOf(true) }
    var current by remember { mutableStateOf(0) }
    // F-11 (ADR-044): Translate pages (on-device). Off until the user turns it on in the reader.
    val tlAllowed = remember { dev.asfakul.yumeiro.FeatureFlags.on(context, dev.asfakul.yumeiro.FeatureFlags.Flag.MANGA_TRANSLATE) && MangaTranslate.allowedOn(context) }
    var tl by remember { mutableStateOf(MangaTranslate.settings(context)) }
    // TL-2: Auto reads the source's language (a Spanish source is translated from Spanish, not as English).
    val tlEff = remember(tl, provider) { MangaTranslate.resolve(tl, provider?.lang) }
    var tlSheet by remember { mutableStateOf(false) }
    var tlReady by remember { mutableStateOf(false) }
    var tlStatus by remember { mutableStateOf<String?>(null) }
    var tlTry by remember { mutableStateOf(0) }
    LaunchedEffect(tlAllowed, tlEff, tlTry) {
        tlReady = false
        if (!tlAllowed || !tlEff.on) { tlStatus = null; return@LaunchedEffect }
        val toName = MangaTlPlan.TARGETS[tlEff.dst] ?: tlEff.dst
        if (tlEff.from == tlEff.dst) {
            // The first version did nothing here (an English chapter on an English phone): say why.
            tlStatus = tr(R.string.this_chapter_is_already_in_tap, "This chapter is already in %1\$s. Tap to pick another language.", toName)
            return@LaunchedEffect
        }
        val pair = "${MangaTlPlan.FROM[tlEff.from] ?: tlEff.from} → $toName"
        tlStatus = if (MangaTranslate.ready(context, tlEff)) null else tr(R.string.getting_the_language_pack, "Getting the %1\$s language pack…", pair)
        MangaTranslate.prepare(context, tlEff)
            .onSuccess { tlReady = true; tlStatus = null }
            .onFailure { tlStatus = tr(R.string.couldnt_get_the_language_pack_check, "Couldn't get the %1\$s language pack. Check the connection, then tap to try again.", pair) }
    }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { MangaTranslate.release() } }
    val tlUse = if (tlAllowed && tlEff.on && tlReady) tlEff else null
    // r62 item 10 (4, 5): text style, original / translated, and retranslating a page or the chapter. Retranslating
    // forgets the old translation and runs again on the bitmaps the pages already hold (no image is loaded again).
    var tlStyle by remember { mutableStateOf(dev.asfakul.yumeiro.sources.manga.MangaTlStyle.get(context)) }
    var tlOriginal by remember { mutableStateOf(false) }
    var tlGen by remember { mutableStateOf(0) }
    var tlPageGen by remember { mutableStateOf(emptyMap<Int, Int>()) }
    val tlView = TlView(tlStyle, tlOriginal, tlGen, tlPageGen, mode == MangaReaderControls.Mode.PAGED_RTL)
    fun retranslate(all: Boolean) {
        val prov = provider ?: return
        val list = pages ?: return
        if (all) {
            MangaTranslate.forget(context, list.map { tlPageId(prov, it) }, tlEff); tlGen++
        } else list.getOrNull(current)?.let { p ->
            MangaTranslate.forget(context, listOf(tlPageId(prov, p)), tlEff)
            tlPageGen = tlPageGen + (p.index to (tlPageGen[p.index] ?: 0) + 1)
        }
    }
    val item = MangaItem(providerId, mangaUrl, mangaTitle, MangaLibrary.get(providerId, mangaUrl)?.cover)
    val chapter = MangaChapter(chapterUrl, chapterName)
    LaunchedEffect(attempt, provider, chapterUrl, pageListCache) {
        if (provider == null) { error = tr(R.string.this_source_isnt_installed_any_more, "This source isn't installed any more"); return@LaunchedEffect }
        error = null
        // r53 item 28: a preloaded chapter keeps its page list in memory (saved chapters read their own list).
        try { pages = pageListCache.get(providerId, chapterUrl) { if (provider.ecosystem == "offline") provider.pages(chapterUrl) else dev.asfakul.yumeiro.sources.manga.MangaChapterPreload.pages(provider, chapterUrl) } }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { error = OnlineErrors.friendly(e) }
    }
    // Group X (B5): the exact spot: the page at the top and how far into it (a webtoon page is often several screens
    // tall; before, only the page was kept and a chapter re-opened at that page's top). [anchor] is where a new list
    // or pager opens: the saved spot first, then (after a switch between vertical and paged) where the reader was.
    var crossing by remember { mutableStateOf<Pair<String, Int>?>(null) }
    var anchor by remember(chapterUrl, pages) {
        mutableStateOf(crossing?.takeIf { it.first == chapterUrl }?.let { it.second to 0f } ?: MangaLibrary.get(providerId, mangaUrl)?.takeIf { it.lastChapterUrl == chapterUrl }?.let { it.lastPage to it.lastOffset } ?: (0 to 0f))
    }
    var within by remember { mutableFloatStateOf(0f) }
    // Nothing is saved until the saved spot is back on screen (it used to write page 0 first, then the real page).
    var restored by remember(pages, vertical) { mutableStateOf(false) }
    val latest by rememberUpdatedState(Triple(current, within, pages?.size ?: 0))
    // The leave / background save below outlives this state's re-creation (it is keyed on the page list), so it
    // reads the current one through this (run 46055991744: it read the first, never-restored one and saved nothing).
    val restoredNow by rememberUpdatedState(restored)
    val isLastNow by rememberUpdatedState(isLast)
    val finishAtEnd by rememberUpdatedState(!continuous || !vertical || next == null)
    val currentAge by rememberUpdatedState(AgeRating.from(advisory.age)?.label)
    val activeChapter by rememberUpdatedState(chapter)
    LaunchedEffect(chapterUrl, pages, restored) {
        if (!restored || (pages?.size ?: 0) == 0) return@LaunchedEffect
        snapshotFlow { latest }.debounce(400).collect { (page, w, n) ->
            if (n > 0) MangaLibrary.progress(context, item, chapter, page, finished = finishAtEnd && page >= n - 1, offset = w, isLast = isLastNow, pageCount = n, ageLabel = currentAge)
        }
    }
    // Leaving the chapter (or the app going to the background) keeps the very last spot, not one 0.4 s old.
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    androidx.compose.runtime.DisposableEffect(lifecycle) {
        val keep = { val (page, w, n) = latest; if (restoredNow && n > 0) MangaLibrary.progress(context, item, activeChapter, page, finished = finishAtEnd && page >= n - 1, offset = w, isLast = isLastNow, pageCount = n, ageLabel = currentAge) }
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_STOP) keep() }
        lifecycle.addObserver(obs)
        onDispose {
            lifecycle.removeObserver(obs)
            keep()
            val (page, _, count) = latest
            if (finishAtEnd && restoredNow && count > 0 && page >= count - 1 && !dev.asfakul.yumeiro.security.Privacy.incognito.value)
                MangaOffline.removeRead(context, item, listOf(activeChapter.url), "finished")
        }
    }

    fun act(a: MangaReaderControls.Action, fromKey: Boolean) {
        when (a) {
            MangaReaderControls.Action.MENU -> {
                chrome = !chrome
                // A remote opens the menu onto its first button, and closing it returns to the page.
                if (fromKey) scope.launch { kotlinx.coroutines.delay(60); runCatching { if (chrome) backButton.requestFocus() else surface.requestFocus() } }
            }
            MangaReaderControls.Action.PREV -> scope.launch { nav.step?.invoke(-1) }
            MangaReaderControls.Action.NEXT -> scope.launch { nav.step?.invoke(1) }
        }
    }
    fun tapAt(at: androidx.compose.ui.geometry.Offset, box: androidx.compose.ui.unit.IntSize) {
        // With the menu open a tap only closes it (no page turns under the person's thumb while they look at it).
        if (chrome) { chrome = false; return }
        act(MangaReaderControls.tap(at.x, at.y, box.width.toFloat(), box.height.toFloat(), mode, rs.tapZones), fromKey = false)
    }
    fun changeMode(m: MangaReaderControls.Mode, own: Boolean) {
        if (m == mode) {
            if (own) MangaReaderPrefs.setMode(context, m, providerId, mangaUrl)
            return
        }
        anchor = current to within
        mode = m
        if (own) MangaReaderPrefs.setMode(context, m, providerId, mangaUrl) else MangaReaderPrefs.setMode(context, m)
    }
    // Pages ahead are fetched while this one is read, so turning a page shows it at once (nearest first).
    val lowRamReader = remember { (context.getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager).isLowRamDevice }
    LaunchedEffect(pages, provider, rs.originalQuality) {
        val list = pages ?: return@LaunchedEffect
        val pr = provider ?: return@LaunchedEffect
        snapshotFlow { current }.distinctUntilChanged().collectLatest { c ->
            kotlinx.coroutines.delay(250)
            var held = list.getOrNull(c)?.let { cachedPage(pr, it, rs.originalQuality)?.bytes } ?: 0
            for (i in MangaReaderControls.preload(c, list.size, lowRamReader)) {
                if (held >= readAheadBudget()) break
                runCatching { held += loadPage(context, pr, list[i], lowRamReader, rs.originalQuality).bytes }
                    .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
            }
        }
    }
    val hostView = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.DisposableEffect(rs.keepScreenOn) {
        hostView.keepScreenOn = rs.keepScreenOn
        onDispose { hostView.keepScreenOn = false }
    }
    // Full screen while reading: the system bars hide with the menu and come back with it (and on leaving).
    androidx.compose.runtime.DisposableEffect(chrome) {
        val window = generateSequence(hostView.context) { (it as? android.content.ContextWrapper)?.baseContext }
            .filterIsInstance<android.app.Activity>().firstOrNull()?.window
        val ctl = window?.let { androidx.core.view.WindowCompat.getInsetsController(it, hostView) }
        if (ctl != null) {
            if (chrome) ctl.show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            else {
                ctl.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                ctl.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose { ctl?.show(androidx.core.view.WindowInsetsCompat.Type.systemBars()) }
    }
    // r48 item 26: full-screen pages on phones with a notch or punch hole. With "Use the notch area" on, the window
    // draws into the cutout (short edges) while reading and the menus keep clear of it; off, the pages stay below
    // it. Leaving the reader puts back the window's own mode.
    androidx.compose.runtime.DisposableEffect(rs.cutout) {
        val window = generateSequence(hostView.context) { (it as? android.content.ContextWrapper)?.baseContext }
            .filterIsInstance<android.app.Activity>().firstOrNull()?.window
        window?.let { dev.asfakul.yumeiro.ui.screens.video.PlayerCutout.apply(it, rs.cutout) }
        onDispose { window?.let { dev.asfakul.yumeiro.ui.screens.video.PlayerCutout.apply(it, false) } }
    }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(100); runCatching { surface.requestFocus() } }
    // R29 item 3: the menu shows for a moment when the chapter opens, then gets out of the way, so the first tap
    // on a side turns the page instead of only closing the menu. The page takes the remote's focus again once it
    // is on screen (the request above can come before the window has focus, and then a TV remote did nothing).
    val hasPages = (pages?.size ?: 0) > 0
    LaunchedEffect(hasPages) {
        if (!hasPages) return@LaunchedEffect
        runCatching { if (!surfaceFocused) surface.requestFocus() }
        kotlinx.coroutines.delay(2_500)
        if (chrome && !settingsOpen) { chrome = false; runCatching { surface.requestFocus() } }
    }

    Box(
        Modifier.fillMaxSize().background(Color(rs.background.argb)).testTag("manga_reader")
            .onFocusChanged { surfaceFocused = it.isFocused }
            .onKeyEvent { e ->
                // Keys act on the page only while the page has focus: on a button, the remote moves between buttons.
                if (!surfaceFocused) return@onKeyEvent false
                val a = MangaReaderControls.key(e.nativeKeyEvent.keyCode, mode, rs.volumeKeys) ?: return@onKeyEvent false
                if (e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown) act(a, fromKey = true)
                true
            }
            .focusRequester(surface).focusable(),
    ) {
        var selectedPage by remember(providerId, chapterUrl) { mutableStateOf<Pair<MangaPageRef, PageBitmap>?>(null) }
        selectedPage?.let { (page, image) ->
            if (provider != null) ReaderPageActions(provider, page, providerId, mangaUrl, image, tlUse) { selectedPage = null }
        }
        val list = pages
        // r48 (#91): the next pages are downloaded while this one is read (they used to start only on screen).
        if (list != null && provider != null && provider.ecosystem != "offline") LaunchedEffect(list, current, rs.loadAll) {
            // r53 item 28: "Load the whole chapter at once" downloads every page, not only the next few.
            for (i in dev.asfakul.yumeiro.sources.manga.MangaPageLoad.ahead(current, list.size, if (rs.loadAll) list.size else dev.asfakul.yumeiro.sources.manga.MangaPageLoad.AHEAD)) {
                val p = list[i]
                val key = dev.asfakul.yumeiro.sources.manga.MangaChapterPreload.key(provider.id, p)
                launch { runCatching { dev.asfakul.yumeiro.sources.manga.MangaPageBytes.of(context).get(key) { provider.image(p).bytes } } }
            }
        }
        // r44 (DeepSync study): greyscale / inverted pages for night reading.
        val pageFilter = remember(rs.grayscale, rs.invert) {
            MangaReaderPrefs.colorMatrix(rs.grayscale, rs.invert)?.let { androidx.compose.ui.graphics.ColorFilter.colorMatrix(androidx.compose.ui.graphics.ColorMatrix(it)) }
        }
        // Carried r32 item 22: swipe left / right to the next / previous chapter (strip: anywhere; pages: past the
        // first or last page, where the pager stops).
        val zoomed = remember { booleanArrayOf(false) }
        val swipePrev = prev?.let { stringResource(R.string.previous_chapter) + " · " + it.name }
        val swipeNext = next?.let { stringResource(R.string.next_chapter) + " · " + it.name }
        when {
            error != null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                StateMessage(Icons.Default.ErrorOutline, tr(R.string.couldnt_open_chapter, "Couldn't open chapter"), error, primary = tr(R.string.retry, "Retry") to { attempt++ })
            }
            list == null -> dev.asfakul.yumeiro.ui.components.ReaderPageSkeleton()
            vertical -> {
                val startPage = anchor.first.coerceIn(0, (list.size - 1).coerceAtLeast(0))
                val state = rememberLazyListState(initialFirstVisibleItemIndex = startPage)
                // Stable keys keep the visible page anchored as the oldest chapter leaves the window.
                var previous by remember { mutableStateOf<StripChapter?>(null) }
            var previousFailed by remember(prev?.url) { mutableStateOf(false) }
            val nearStart = current <= 2
            LaunchedEffect(continuous, prev?.url, nearStart, restored, previousFailed) {
                if (!continuous || !restored || prev == null || !nearStart || previousFailed || previous?.chapter?.url == prev.url) return@LaunchedEffect
                try {
                    previous = withContext(Dispatchers.IO) {
                        val src = MangaOffline.provider(context, providerId, prev.url, online?.name ?: "Saved")
                            ?: requireNotNull(online)
                        val refs = pageListCache.get(providerId, prev.url) {
                            src.pages(prev.url).also { check(it.isNotEmpty()) }
                        }
                        StripChapter(prev, src, refs)
                    }
                } catch (cancel: kotlinx.coroutines.CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    previousFailed = true
                }
            }
                var upcoming by remember(next?.url) {
                    mutableStateOf(next?.let { adjacent ->
                        pageListCache.peek(providerId, adjacent.url)?.takeIf { it.isNotEmpty() }?.let { refs ->
                            val src = MangaOffline.provider(context, providerId, adjacent.url, online?.name ?: "Saved") ?: online
                            if (continuous && src != null) StripChapter(adjacent, src, refs) else null
                        }
                    })
                }
                var failed by remember(next?.url) { mutableStateOf(false) }
                var retry by remember { mutableStateOf(0) }
                val near = current >= minOf(list.size * 4 / 5, list.size - 5)
                LaunchedEffect(near, next?.url, retry) {
                    if (!near || next == null) return@LaunchedEffect
                    if (!continuous || upcoming != null) return@LaunchedEffect
                    failed = false
                    try {
                        val loaded = withContext(Dispatchers.IO) {
                            val src = MangaOffline.provider(context, providerId, next.url, online?.name ?: "Saved")
                                ?: requireNotNull(online)
                            val refs = pageListCache.get(providerId, next.url) {
                                src.pages(next.url).also { check(it.isNotEmpty()) }
                            }
                            StripChapter(next, src, refs)
                        }
                        upcoming = loaded
                        for (index in MangaReaderControls.chapterStartPages(loaded.refs.size, lowRamReader)) {
                            runCatching { loadPage(context, loaded.source, loaded.refs[index], lowRamReader, rs.originalQuality) }
                                .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
                        }
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        failed = true
                    }
                }
                val base = previous?.let { it.refs.size + 1 } ?: 0
                LaunchedEffect(state, chapterUrl, next, base) {
                    nav.step = { dir ->
                        if (!continuous && dir > 0 && !state.canScrollForward && next != null) onGo(next)
                        else state.animateScrollBy(dir * state.layoutInfo.viewportSize.height * 0.85f)
                    }
                    nav.jump = { i -> state.scrollToItem(base + i.coerceIn(0, (list.size - 1).coerceAtLeast(0))) }
                    if (!restored) {
                        current = startPage; within = anchor.second
                        MangaSpot.restore(state, base + startPage, anchor.second)
                        restored = true
                    crossing = null
                    }
                    var crossed = false
                    snapshotFlow {
                        val visible = state.layoutInfo.visibleItemsInfo
                        val top = visible.firstOrNull()
                        val forward = upcoming?.takeIf { target ->
                            top?.key.toString().startsWith("page:${target.chapter.url}#") ||
                                (!state.canScrollForward && visible.any { it.key == "page:${target.chapter.url}#0" })
                        }
                        val backward = previous?.takeIf { state.canScrollForward && top?.key.toString().startsWith("page:${it.chapter.url}#") }
                        Triple(forward, backward, MangaSpot.read(state, list.size, base))
                    }.collect { (forward, backward, spot) ->
                        if (crossed) return@collect
                        val target = forward ?: backward
                        if (target == null) {
                            current = spot.first
                            within = spot.second
                        } else {
                            crossed = true
                            if (forward != null) {
                                MangaLibrary.progress(context, item, chapter, list.lastIndex, finished = true, offset = 0.999f, isLast = false, pageCount = list.size, ageLabel = currentAge)
                                previous = StripChapter(chapter, requireNotNull(provider), list)
                            } else {
                                previous = null
                            }
                            current = if (forward != null) 0 else target.refs.lastIndex
                            within = 0f
                        crossing = target.chapter.url to current
                            onCross(target.chapter)
                        }
                    }
                }
                // r44 (message 17, manga 3): auto scroll moves the strip smoothly, frame by frame; a finger on the
                // page, the menu or the settings pause it, and the end of the strip opens the next chapter.
                val dragged by state.interactionSource.collectIsDraggedAsState()
                val density = androidx.compose.ui.platform.LocalDensity.current
                LaunchedEffect(state, MangaAutoScroll.on, chrome, settingsOpen, dragged, rs.autoSpeed, next) {
                    if (!MangaAutoScroll.on || chrome || settingsOpen || dragged) return@LaunchedEffect
                    val pxPerSecond = with(density) { MangaReaderPrefs.autoDpPerSecond(rs.autoSpeed).dp.toPx() }
                    var last = androidx.compose.runtime.withFrameNanos { it }
                    while (true) {
                        val now = androidx.compose.runtime.withFrameNanos { it }
                        val dt = ((now - last) / 1_000_000_000f).coerceAtMost(0.1f); last = now
                        if (zoomed[0]) continue
                        if (!state.canScrollForward) {
                            if (continuous && next != null && !failed) continue
                            if (!continuous && next != null) onGo(next) else MangaAutoScroll.on = false
                            break
                        }
                        state.scrollBy(pxPerSecond * dt)
                    }
                }
                dev.asfakul.yumeiro.ui.components.ChapterSwipeBox(swipePrev, swipeNext, onPrev = { prev?.let(onGo) }, onNext = { next?.let(onGo) },
                    modifier = Modifier.fillMaxSize().testTag("reader_swipe"), blocked = { zoomed[0] }) {
                ZoomBox(strip = true, onTap = { at, box -> tapAt(at, box) }, zoomed = zoomed, listState = state) {
                    LazyColumn(state = state, modifier = Modifier.fillMaxSize().testTag("reader_strip"),
                        verticalArrangement = Arrangement.spacedBy(if (rs.webtoonGap) 8.dp else 0.dp)) {
                        val active = StripChapter(chapter, requireNotNull(provider), list)
                        for (part in listOfNotNull(previous, active, upcoming)) {
                            itemsIndexed(part.refs, key = { i, _ -> "page:${part.chapter.url}#$i" }) { _, p ->
                                androidx.compose.runtime.CompositionLocalProvider(LocalOriginalPages provides rs.originalQuality, LocalTlView provides tlView) {
                                    PageImage(provider = part.source, page = p, fillWidth = rs.webtoonFitWidth,
                                        tl = tlUse, filter = pageFilter, onVisible = { if (part === active) pageVisible = true },
                                        onHold = { ref, image -> selectedPage = ref to image })
                                }
                            }
                            if (continuous && part !== upcoming) item("end:" + part.chapter.url) {
                                val following = if (part === active) next else chapter
                            Column(Modifier.fillMaxWidth().background(Color(0xFF121214)).clickable(enabled = following != null) {
                                if (part === active) following?.let(onGo)
                                else scope.launch { state.scrollToItem((base - 2).coerceAtLeast(0)) }
                            }.padding(24.dp)) {
                                    Text(if (part === active) "Finalizado:" else "Anterior:", color = Color.Gray)
                                    Text(part.chapter.name, color = Color.White)
                                    Spacer(Modifier.height(16.dp))
                                    if (following == null) {
                                        Row(Modifier.border(1.dp, Color.DarkGray, androidx.compose.foundation.shape.RoundedCornerShape(12.dp)).padding(14.dp),
                                            verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Default.Info, null, tint = Color.LightGray)
                                            Text("  No hay ningún capítulo más", color = Color.LightGray)
                                        }
                                    } else {
                                        Text(if (part === active) "Siguiente:" else "Actual:", color = Color.Gray)
                                        Text(following.name, color = Color.White)
                                        if (part === active && upcoming == null) {
                                            if (failed) androidx.compose.material3.TextButton(onClick = { retry++ }) { Text("Reintentar") }
                                            else Text("Cargando siguiente capítulo…", color = Color.LightGray)
                                        }
                                    }
                                }
                            }
                        }
                        if (continuous && previousFailed && prev != null) item("retry_previous") {
                            androidx.compose.material3.TextButton(onClick = { previousFailed = false }) { Text("Reintentar anterior · ${prev.name}") }
                        }
                        if (!continuous && next != null) item(key = "next_chapter") { NextChapterCard(next) { onGo(next) } }
                        else if (!continuous && provider?.ecosystem == "offline") item(key = "saved_end") { SavedEndCard() }
                    }
                }
                }
            }
            else -> {
                // F-18: one extra page after the last one offers the next chapter.
                val extra = if (next != null || provider?.ecosystem == "offline") 1 else 0
                val pager = rememberPagerState(initialPage = anchor.first.coerceIn(0, (list.size - 1).coerceAtLeast(0))) { list.size + extra }
                LaunchedEffect(pager) {
                    nav.step = { dir ->
                        val last = pager.pageCount - 1
                        if (dir > 0 && pager.currentPage >= last && next != null) onGo(next)
                        else pager.animateScrollToPage((pager.currentPage + dir).coerceIn(0, last.coerceAtLeast(0)))
                    }
                    nav.jump = { i -> pager.scrollToPage(i.coerceIn(0, (list.size - 1).coerceAtLeast(0))) }
                    restored = true
                    // A paged reader shows a whole page: the share into it is kept as it was (so going back to
                    // vertical returns to the same line when the page did not change).
                    snapshotFlow { pager.currentPage }.collect { val p = it.coerceAtMost(list.size - 1); if (p != current) within = 0f; current = p }
                }
                // r44 (message 17, manga 3): auto scroll in pages turns one page at a time on a timer.
                LaunchedEffect(pager, MangaAutoScroll.on, chrome, settingsOpen, rs.autoSpeed, next) {
                    if (!MangaAutoScroll.on || chrome || settingsOpen) return@LaunchedEffect
                    while (true) {
                        kotlinx.coroutines.delay(MangaReaderPrefs.autoPageMillis(rs.autoSpeed))
                        if (zoomed[0] || pager.isScrollInProgress) continue
                        val last = pager.pageCount - 1
                        if (pager.currentPage >= last) { if (next != null) onGo(next) else MangaAutoScroll.on = false; break }
                        pager.animateScrollToPage(pager.currentPage + 1)
                    }
                }
                dev.asfakul.yumeiro.ui.components.ChapterSwipeBox(swipePrev, swipeNext, onPrev = { prev?.let(onGo) }, onNext = { next?.let(onGo) },
                    modifier = Modifier.fillMaxSize().testTag("reader_swipe"), rtl = mode == MangaReaderControls.Mode.PAGED_RTL, observeOnly = true,
                    canPrev = { pager.currentPage == 0 }, canNext = { pager.currentPage >= pager.pageCount - 1 }, blocked = { zoomed[0] }) {
                HorizontalPager(pager, modifier = Modifier.fillMaxSize().testTag("reader_pager"), reverseLayout = mode == MangaReaderControls.Mode.PAGED_RTL,
                    beyondViewportPageCount = 1) { i ->
                    if (i >= list.size) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { next?.let { n -> NextChapterCard(n) { onGo(n) } } ?: SavedEndCard() }
                    else ZoomBox(strip = false, onTap = { at, box -> tapAt(at, box) }, zoomed = if (i == pager.currentPage) zoomed else null) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { androidx.compose.runtime.CompositionLocalProvider(LocalOriginalPages provides rs.originalQuality, LocalTlView provides tlView) { PageImage(provider = provider!!, page = list[i], fillWidth = false, tl = tlUse, filter = pageFilter, onVisible = { if (i == pager.currentPage) pageVisible = true }, onHold = { ref, image -> selectedPage = ref to image }) } } }
                }
                }
            }
        }
        // r44 (DeepSync study): dims the pages below the phone's lowest brightness (touches pass through).
        if (rs.dim > 0) Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = rs.dim / 100f)).testTag("reader_dim"))
        val bars = dev.asfakul.yumeiro.ui.theme.LocalMtPalette.current
        val total = pages?.size ?: 0
        var noticeFinished by rememberSaveable(chapterUrl) { mutableStateOf(false) }
        LaunchedEffect(chapterUrl, chrome, advisory.age) {
            if (!chrome || noticeFinished || AgeRating.from(advisory.age) == null) return@LaunchedEffect
            val settings = dev.asfakul.yumeiro.cache.DataCache.Settings
            kotlinx.coroutines.delay(settings.duration(dev.asfakul.yumeiro.cache.DataCache.Settings.Notice.MANGA) * 1000L)
            noticeFinished = true
        }
        val noticeRating = MangaFacts.noticeRating(advisory, true, noticeFinished)
        Column(
            Modifier.align(Alignment.TopCenter).fillMaxWidth().zIndex(2f)
                .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Top)),
        ) {
            AnimatedVisibility(chrome, enter = fadeIn(), exit = fadeOut()) {
                Column {
                Row(Modifier.fillMaxWidth().background(bars.surfaceContainerHigh)
                    .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                    .padding(4.dp).testTag("reader_top_bar"), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack, modifier = Modifier.focusRequester(backButton).testTag("reader_back")) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), tint = bars.textPrimary) }
                    Column(Modifier.weight(1f)) {
                        Text(mangaTitle, color = bars.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(chapterName, color = bars.textSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = onTitle, modifier = Modifier.testTag("reader_title")) {
                        Icon(Icons.Default.Info, "Ficha del manga", tint = bars.textPrimary)
                    }
                }
            if (noticeRating != null) {
                ViewerAdvisory(noticeRating, advisory.warnings, Modifier
                    .testTag("manga_age_notice"),
                    overlay = true, workType = advisory.type.ifBlank { "Manga" })
            }
                }
            }
        }
        // r48 item 26: the chapter's actions sit at the bottom, just above the page slider, where a thumb reaches
        // them (the top bar keeps only Back and the titles). Bars and the notch: the panel stays clear of both.
        val chapterWeb = remember(online, chapterUrl) { online?.let { p -> runCatching { p.chapterWebUrl(chapterUrl) }.getOrNull() } }
        AnimatedVisibility(chrome, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.BottomCenter)) {
            Column(Modifier.fillMaxWidth().background(bars.surfaceContainerHigh)
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)))
                .testTag("reader_bottom_bar")) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp).testTag("reader_actions"), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { prev?.let(onGo) }, enabled = prev != null, modifier = Modifier.size(48.dp).testTag("reader_prev")) {
                        Icon(Icons.Default.SkipPrevious, stringResource(R.string.previous_chapter), tint = if (prev != null) bars.textPrimary else bars.textPrimary.copy(alpha = 0.3f))
                    }
                    if (tlAllowed) IconButton(onClick = { tlSheet = true }, modifier = Modifier.size(48.dp).testTag("reader_translate")) {
                        Icon(Icons.Default.Translate, if (tl.on) tr(R.string.translate_pages_on, "Translate pages: on") else tr(R.string.translate_pages_off, "Translate pages: off"), tint = if (tl.on) SpotifyGreen else bars.textPrimary)
                    }
                    // r62 item 10 (5): one tap between the translation and the original page.
                    if (tlAllowed && tl.on) IconButton(onClick = { tlOriginal = !tlOriginal }, modifier = Modifier.size(48.dp).testTag("reader_tl_original").semantics { selected = tlOriginal }) {
                        Icon(if (tlOriginal) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            tr(R.string.mtl_show_original, "Show the original page"), tint = if (tlOriginal) SpotifyGreen else bars.textPrimary)
                    }
                    IconButton(onClick = {
                        val to = if (vertical) MangaReaderControls.Mode.of(context.getSharedPreferences("manga_reader", 0).getString("paged", null))?.takeIf { it.paged } ?: MangaReaderControls.Mode.PAGED_LTR
                            else MangaReaderControls.Mode.WEBTOON
                        changeMode(to, own = true)
                    }, modifier = Modifier.size(48.dp).testTag("reader_mode")) {
                        Icon(if (vertical) Icons.Default.ViewCarousel else Icons.Default.SwapVert, if (vertical) tr(R.string.paged_mode, "Paged mode") else tr(R.string.vertical_mode, "Vertical mode"), tint = bars.textPrimary)
                    }
                    IconButton(onClick = { MangaAutoScroll.on = !MangaAutoScroll.on; if (MangaAutoScroll.on) { chrome = false; runCatching { surface.requestFocus() } } },
                        modifier = Modifier.size(48.dp).testTag("reader_autoscroll")) {
                        Icon(if (MangaAutoScroll.on) Icons.Default.Pause else Icons.Default.PlayArrow,
                            if (MangaAutoScroll.on) tr(R.string.rd_auto_stop, "Stop auto scroll") else tr(R.string.rd_auto_start, "Auto scroll"),
                            tint = if (MangaAutoScroll.on) SpotifyGreen else bars.textPrimary)
                    }
                    IconButton(onClick = { settingsOpen = true }, modifier = Modifier.size(48.dp).testTag("reader_settings")) {
                        Icon(Icons.Default.Tune, tr(R.string.reader_settings, "Reader settings"), tint = bars.textPrimary)
                    }
                    // r48 item 26: this chapter on the source's own website (to read or post comments there).
                    if (chapterWeb != null) IconButton(onClick = { openMangaInBrowser(context, chapterWeb) }, modifier = Modifier.size(48.dp).testTag("reader_open_browser")) {
                        Icon(Icons.Default.OpenInBrowser, tr(R.string.rd_open_chapter_in_browser, "Open this chapter in the browser"), tint = bars.textPrimary)
                    }
                    IconButton(onClick = { next?.let(onGo) }, enabled = next != null, modifier = Modifier.size(48.dp).testTag("reader_next")) {
                        Icon(Icons.Default.SkipNext, stringResource(R.string.next_chapter), tint = if (next != null) bars.textPrimary else bars.textPrimary.copy(alpha = 0.3f))
                    }
                }
                var drag by remember { mutableStateOf<Float?>(null) }
                if (total > 0) Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    val shown = drag?.let { it.toInt() + 1 } ?: (current + 1)
                    Text("$shown / $total", color = bars.textPrimary, fontSize = 12.sp, modifier = Modifier.testTag("reader_page_label"))
                    if (total > 1) androidx.compose.runtime.CompositionLocalProvider(
                        androidx.compose.ui.platform.LocalLayoutDirection provides
                            if (mode == MangaReaderControls.Mode.PAGED_RTL) androidx.compose.ui.unit.LayoutDirection.Rtl else androidx.compose.ui.unit.LayoutDirection.Ltr,
                    ) {
                        androidx.compose.material3.Slider(
                            value = drag ?: current.toFloat(), valueRange = 0f..(total - 1).toFloat(),
                            onValueChange = { drag = it },
                            onValueChangeFinished = { val to = (drag ?: current.toFloat()).toInt(); drag = null; scope.launch { nav.jump?.invoke(to) } },
                            colors = androidx.compose.material3.SliderDefaults.colors(thumbColor = bars.textPrimary, activeTrackColor = SpotifyGreen, inactiveTrackColor = bars.textPrimary.copy(alpha = 0.25f)),
                            modifier = Modifier.weight(1f).padding(start = 12.dp).testTag("reader_page_slider"),
                        )
                    }
                }
            }
        }
        if (total > 0 && !chrome && rs.pageNumber) Text("${current + 1} / $total", color = bars.textPrimary, fontSize = 11.sp,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(6.dp)
                .background(bars.surfaceContainerHigh, yuRound(10)).padding(horizontal = 8.dp, vertical = 2.dp).testTag("reader_page_number"))
        tlStatus?.let { msg ->
            Text(msg, color = bars.textPrimary, fontSize = 12.sp,
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = if (chrome) 112.dp else 44.dp)
                    .background(bars.surfaceContainerHigh, yuRound(12)).clickable { if (tlEff.from == tlEff.dst) tlSheet = true else tlTry++ }
                    .padding(horizontal = 12.dp, vertical = 6.dp).testTag("tl_status"))
        }
        if (tlSheet) TranslateSheet(tl, MangaTlPlan.fromProvider(provider?.lang), tlStyle, tlOriginal, TlSheetActions(
            onChange = { tl = it; MangaTranslate.save(context, it) },
            onStyle = { tlStyle = it; dev.asfakul.yumeiro.sources.manga.MangaTlStyle.save(context, it) },
            onShowOriginal = { tlOriginal = it },
            onRetranslatePage = { retranslate(false) }, onRetranslateChapter = { retranslate(true) },
            onDismiss = { tlSheet = false },
        ))
        if (settingsOpen) MangaReaderSettingsSheet(mode, rs, onMode = { changeMode(it, own = true) }, onChange = { rs = it; MangaReaderPrefs.save(context, it) },
            onDismiss = { settingsOpen = false; scope.launch { kotlinx.coroutines.delay(60); runCatching { surface.requestFocus() } } })
        // Back closes a menu reached with the remote first (focus on its buttons), then leaves the reader.
        androidx.activity.compose.BackHandler {
            if (chrome && !surfaceFocused && dev.asfakul.yumeiro.Edition.isTv) { chrome = false; runCatching { surface.requestFocus() } } else onBack()
        }
    }
}

/** MANGA-ORDER-1: the last saved chapter, read offline: say why there is no next one instead of a silent dead end. */
@Composable
private fun SavedEndCard() {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp)
            .background(dev.asfakul.yumeiro.ui.theme.LocalMtPalette.current.surfaceContainerHigh, yuRound(16)).padding(20.dp).testTag("reader_saved_end"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.end_of_your_saved_chapters), color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Text(stringResource(R.string.connect_to_the_internet_or_save), color = TextSecondary, fontSize = 13.sp)
    }
}

/** F-18: end-of-chapter card that opens the next chapter. */
@Composable
private fun NextChapterCard(next: MangaChapter, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp)
            .background(dev.asfakul.yumeiro.ui.theme.LocalMtPalette.current.surfaceContainerHigh, yuRound(16))
            .clickable(onClick = onClick).padding(20.dp).testTag("reader_next_card"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.end_of_chapter), color = TextSecondary, fontSize = 12.sp)
        Spacer(Modifier.height(6.dp))
        Text(stringResource(R.string.next_2, next.name), color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.SkipNext, null, tint = SpotifyGreen)
            Text(stringResource(R.string.read_next_chapter), color = SpotifyGreen, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** TL-2: one page's translation state. */
private sealed interface TlPage {
    data object Off : TlPage
    data object Working : TlPage
    data class Done(val bubbles: List<MangaTlPlan.Bubble>) : TlPage
    data class Same(val language: String) : TlPage
    data object Failed : TlPage
}

/** TL-2: small corner note on a page: translating, failed (tap to retry), or already in the target language. */
@Composable
private fun TlPill(state: TlPage, pageIndex: Int, modifier: Modifier, onRetry: () -> Unit) {
    val text = when (state) {
        TlPage.Working -> tr(R.string.translating, "Translating…")
        TlPage.Failed -> tr(R.string.couldnt_translate_tap_to_retry, "Couldn't translate · tap to retry")
        is TlPage.Same -> tr(R.string.already_in, "Already in %1\$s", state.language)
        else -> return
    }
    Text(text, color = Color.White, fontSize = 11.sp,
        modifier = modifier.padding(8.dp).background(Color.Black.copy(alpha = 0.7f), yuRound(10))
            .then(if (state == TlPage.Failed) Modifier.clickable(onClick = onRetry) else Modifier)
            .padding(horizontal = 8.dp, vertical = 4.dp).testTag("tl_page_${pageIndex}_state"))
}


/** R29 item 3: page turns for the reader's taps, keys and slider, set by whichever layout (strip or pages) is on. */
private class ReaderNav {
    var step: (suspend (Int) -> Unit)? = null
    var jump: (suspend (Int) -> Unit)? = null
}

/** ZOOM-2: last zoomed-out width of the continuous strip (1 = full width). */
private var stripShrinkMemory = 1f

/**
 * Pinch to zoom (1–4x; the strip also down to 0.5x), double-tap to zoom in at the tapped spot (again to reset), pan while zoomed.
 * R29 item 3: one finger at 1x is left to the pager / strip underneath, so pages turn and the strip scrolls (the
 * earlier handler took every drag, so paged mode could not be swiped). Zoomed into a page, a drag pans it, and at
 * the page's edge the drag goes on to the next page. Zoomed into the strip, up / down still scrolls and only the
 * sideways part pans. A single tap reports where it landed, for the tap zones.
 */
@Composable
private fun ZoomBox(strip: Boolean, onTap: (androidx.compose.ui.geometry.Offset, androidx.compose.ui.unit.IntSize) -> Unit, zoomed: BooleanArray? = null, listState: androidx.compose.foundation.lazy.LazyListState? = null, content: @Composable () -> Unit) {
    // ZOOM-2: the zoomed-out width of the strip is kept from one chapter to the next (until the app closes).
    var scale by remember { mutableFloatStateOf(if (strip) stripShrinkMemory else 1f) }
    // Carried r32 item 22: the chapter swipe stays out of a zoomed page (a drag there pans it).
    if (zoomed != null) androidx.compose.runtime.SideEffect { zoomed[0] = scale > 1.01f }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    // forkbycarl ZOOM-1: the continuous strip (manhwa) can also be zoomed OUT, down to half size, like Mihon / Chimahon.
    val minScale = if (strip) 0.5f else 1f
    val shrink = if (strip && scale < 1f) scale.coerceAtLeast(minScale) else 1f
    val layerScale = if (strip && scale < 1f) 1f else scale
    Box(
        Modifier.fillMaxSize()
            .pointerInput(strip) {
                detectTapGestures(
                    onTap = { onTap(it, size) },
                    onDoubleTap = { at ->
                        if (strip) stripShrinkMemory = 1f
                        if (scale != 1f) {
                            // Back to full width: the first visible page keeps the same share scrolled away.
                            if (strip && scale < 1f) listState?.let { it.requestScrollToItem(it.firstVisibleItemIndex, (it.firstVisibleItemScrollOffset / scale).toInt()) }
                            scale = 1f; offsetX = 0f; offsetY = 0f
                        }
                        else {
                            scale = 2f
                            val (x, y) = MangaReaderControls.zoomAt(at.x, at.y, 2f, size.width.toFloat(), size.height.toFloat())
                            offsetX = x; offsetY = if (strip) 0f else y
                        }
                    },
                )
            }
            .pointerInput(strip) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                    // ZOOM-3: pages get narrower / wider with the zoom, so their height changes too. The panel you were on
                    // stays: the first visible page keeps the same share of itself scrolled away (taken once, then scaled
                    // from that start, so many events before one layout do not pile up).
                    var base: IntArray? = null
                    var baseShrink = 1f
                    fun setScale(new: Float) {
                        val before = if (strip && scale < 1f) scale else 1f
                        scale = new
                        val after = if (strip && scale < 1f) scale else 1f
                        val ls = listState
                        if (ls != null && strip && after != before) {
                            val b = base ?: intArrayOf(ls.firstVisibleItemIndex, ls.firstVisibleItemScrollOffset).also { base = it; baseShrink = before }
                            ls.requestScrollToItem(b[0], (b[1] * (after / baseShrink)).toInt())
                        }
                    }
                    do {
                        val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                        val fingers = event.changes.count { it.pressed }
                        val w = size.width.toFloat(); val h = size.height.toFloat()
                        if (fingers >= 2) {
                            setScale((scale * event.calculateZoom()).coerceIn(minScale, 4f))
                            val pan = event.calculatePan()
                            if (scale > 1f) {
                                val (x, y) = MangaReaderControls.clampPan(offsetX + pan.x, if (strip) 0f else offsetY + pan.y, scale, w, h)
                                offsetX = x; offsetY = y
                            } else { offsetX = 0f; offsetY = 0f }
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        } else if (fingers == 1 && scale > 1f) {
                            val pan = event.calculatePan()
                            val (x, y) = MangaReaderControls.clampPan(offsetX + pan.x, if (strip) 0f else offsetY + pan.y, scale, w, h)
                            val moved = x != offsetX || y != offsetY
                            offsetX = x; offsetY = y
                            if (!strip && moved) event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                    // Fingers up close to 1x: snap back to the normal size.
                    if (kotlin.math.abs(scale - 1f) < 0.04f) { setScale(1f); offsetX = 0f; offsetY = 0f }
                    if (strip) stripShrinkMemory = if (scale < 1f) scale else 1f
                }
            },
    ) {
        // ZOOM-2: zoomed out, the strip does not shrink a drawn layer (that cut the pages off and showed black). The
        // pages simply get NARROWER (the strip's own width), centred, and more of them fit on the screen, like
        // Mihon / Chimahon. Zoomed in (above 1x) it is still the enlarged layer that pans.
        Box(
            Modifier.fillMaxSize()
                .wrapContentWidth(Alignment.CenterHorizontally)
                .fillMaxWidth(shrink)
                .graphicsLayer(scaleX = layerScale, scaleY = layerScale, translationX = offsetX, translationY = offsetY),
        ) { content() }
    }
}

@Composable
private fun MangaReaderSettingsSheet(
    mode: MangaReaderControls.Mode, s: MangaReaderPrefs.Settings,
    onMode: (MangaReaderControls.Mode) -> Unit, onChange: (MangaReaderPrefs.Settings) -> Unit, onDismiss: () -> Unit,
) {
    dev.asfakul.yumeiro.ui.components.TsukiDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss, modifier = Modifier.testTag("reader_settings_done")) { Text(stringResource(R.string.done)) }
        },
        title = { Text(tr(R.string.reader_settings, "Reader settings")) },
        text = {
            Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()).testTag("reader_settings_sheet")) {
                MangaReaderOptions(mode, s, onMode, onChange, perTitle = true)
            }
        },
    )
}

@Composable
internal fun MangaReaderDefaults() {
    val context = LocalContext.current
    var mode by remember(context) { mutableStateOf(MangaReaderPrefs.defaultMode(context)) }
    var settings by remember(context) { mutableStateOf(MangaReaderPrefs.settings(context)) }
    MangaReaderOptions(mode, settings, onMode = {
        mode = it
        MangaReaderPrefs.setMode(context, it)
    }, onChange = {
        settings = it
        MangaReaderPrefs.save(context, it)
    }, perTitle = false)
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun MangaReaderOptions(
    mode: MangaReaderControls.Mode,
    s: MangaReaderPrefs.Settings,
    onMode: (MangaReaderControls.Mode) -> Unit,
    onChange: (MangaReaderPrefs.Settings) -> Unit,
    perTitle: Boolean,
) {
    @Composable fun Chip(label: String, on: Boolean, tag: String, click: () -> Unit) {
        Text(label, color = if (on) OnAccent else TextPrimary, fontSize = 13.sp,
            modifier = Modifier.padding(end = 6.dp, bottom = 6.dp).background(if (on) SpotifyGreen else Color.White.copy(alpha = 0.08f), yuRound(16))
                .clickable(onClick = click).padding(horizontal = 12.dp, vertical = 8.dp).testTag(tag)
                .semantics { selected = on })
    }
    @Composable fun Toggle(label: String, on: Boolean, tag: String, set: (Boolean) -> Unit) {
        Row(Modifier.fillMaxWidth().clickable { set(!on) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), color = TextPrimary, fontSize = 14.sp)
            androidx.compose.material3.Switch(on, set, modifier = Modifier.testTag(tag))
        }
    }
    var page by rememberSaveable { mutableStateOf(0) }
    Column {
        dev.asfakul.yumeiro.ui.components.SegmentedTabs(
            labels = listOf("Lectura", "General", "Color"),
            selected = page,
            onSelect = { page = it },
            tagFor = { "reader_options_tab_$it" },
            modifier = Modifier.padding(bottom = 12.dp),
        )
        when (page) {
            0 -> {
                androidx.compose.foundation.layout.FlowRow {
                    Chip(tr(R.string.reader_mode_strip, "Long strip"), mode == MangaReaderControls.Mode.WEBTOON, "reader_mode_webtoon") { onMode(MangaReaderControls.Mode.WEBTOON) }
                    Chip(tr(R.string.reader_mode_ltr, "Pages, left to right"), mode == MangaReaderControls.Mode.PAGED_LTR, "reader_mode_ltr") { onMode(MangaReaderControls.Mode.PAGED_LTR) }
                    Chip(tr(R.string.reader_mode_rtl, "Pages, right to left"), mode == MangaReaderControls.Mode.PAGED_RTL, "reader_mode_rtl") { onMode(MangaReaderControls.Mode.PAGED_RTL) }
                }
                Text(
                    if (perTitle) tr(R.string.reader_mode_saved_for_title, "Kept for this title. New titles start with it too.")
                    else "Modo para las obras que siguen el ajuste general.",
                    color = TextTertiary, fontSize = 12.sp,
                )
                // r53 item 16: hold the reader in portrait or landscape (phones and tablets; a TV does not rotate).
                Spacer(Modifier.height(10.dp))
                dev.asfakul.yumeiro.ui.components.ReaderRotationChips(s.rotation, "reader", { l, on, t, c -> Chip(l, on, t, c) }) { onChange(s.copy(rotation = it)) }
            }
            1 -> {
                Toggle(tr(R.string.reader_tap_zones, "Tap the sides to turn pages"), s.tapZones, "reader_opt_tap") { onChange(s.copy(tapZones = it)) }
                Toggle(tr(R.string.reader_volume_keys, "Volume keys turn pages"), s.volumeKeys, "reader_opt_volume") { onChange(s.copy(volumeKeys = it)) }
                Toggle(tr(R.string.reader_keep_screen_on, "Keep the screen on"), s.keepScreenOn, "reader_opt_keep_on") { onChange(s.copy(keepScreenOn = it)) }
                Toggle(tr(R.string.rd_cutout, "Use the notch area in full screen"), s.cutout, "reader_opt_cutout") { onChange(s.copy(cutout = it)) }
                Toggle(tr(R.string.reader_page_number, "Show the page number"), s.pageNumber, "reader_opt_page_number") { onChange(s.copy(pageNumber = it)) }
                Toggle(tr(R.string.reader_strip_gap, "Space between pages in the strip"), s.webtoonGap, "reader_opt_gap") { onChange(s.copy(webtoonGap = it)) }
                Toggle("Ajustar al ancho de pantalla", s.webtoonFitWidth, "reader_opt_fit_width") { onChange(s.copy(webtoonFitWidth = it)) }
                // r53 item 28: loading — the whole chapter at once, original quality, and chapters ahead.
                ReaderLoadingSection(s, onChange, { l, on, t, c -> Chip(l, on, t, c) }) { l, on, t, set -> Toggle(l, on, t, set) }
                // r44 (message 17, manga 3): auto scroll speed (the play button in the reader's bar starts it).
                Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(tr(R.string.rd_auto_speed, "Auto scroll speed"), Modifier.weight(1f), color = TextPrimary, fontSize = 14.sp)
                    Text(s.autoSpeed.toString(), color = SpotifyGreen, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.testTag("reader_opt_auto_speed_value"))
                }
                androidx.compose.material3.Slider(s.autoSpeed.toFloat(), { onChange(s.copy(autoSpeed = it.roundToInt().coerceIn(1, 10))) }, valueRange = 1f..10f, steps = 8,
                    modifier = Modifier.testTag("reader_opt_auto_speed"))
                Text(tr(R.string.rd_auto_hint, "Strip: the page moves on by itself. Pages: the page turns on a timer. Touching the page or opening the menu pauses it."),
                    color = TextTertiary, fontSize = 12.sp)
                Text(tr(R.string.reader_controls_hint, "Tap the middle for the menu. A remote or keyboard turns pages with the arrow keys; OK opens the menu."),
                    color = TextTertiary, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            }
            2 -> {
                Text(tr(R.string.rd_colour, "Page colour"), color = TextSecondary, fontSize = 12.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr(R.string.rd_dim, "Dim the pages"), Modifier.weight(1f), color = TextPrimary, fontSize = 14.sp)
                    Text("${s.dim}%", color = SpotifyGreen, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.testTag("reader_opt_dim_value"))
                }
                androidx.compose.material3.Slider(s.dim.toFloat(), { onChange(s.copy(dim = (it.roundToInt() / 5 * 5).coerceIn(0, 80))) }, valueRange = 0f..80f,
                    modifier = Modifier.testTag("reader_opt_dim"))
                Toggle(tr(R.string.rd_gray, "Greyscale pages"), s.grayscale, "reader_opt_gray") { onChange(s.copy(grayscale = it)) }
                Toggle(tr(R.string.rd_invert, "Invert colours (night reading)"), s.invert, "reader_opt_invert") { onChange(s.copy(invert = it)) }
                Spacer(Modifier.height(8.dp))
                Text(tr(R.string.reader_background, "Background"), color = TextSecondary, fontSize = 12.sp)
                androidx.compose.foundation.layout.FlowRow {
                    for (bg in MangaReaderPrefs.Background.entries) {
                        val label = when (bg) {
                            MangaReaderPrefs.Background.BLACK -> tr(R.string.reader_bg_black, "Black")
                            MangaReaderPrefs.Background.GRAY -> tr(R.string.reader_bg_gray, "Gray")
                            MangaReaderPrefs.Background.WHITE -> tr(R.string.reader_bg_white, "White")
                        }
                        Chip(label, s.background == bg, "reader_bg_${bg.key}") { onChange(s.copy(background = bg)) }
                    }
                }
            }
        }
    }
}

/** r53 item 28: Reader settings → Loading (whole chapter, original quality, chapters ahead). */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ReaderLoadingSection(
    s: MangaReaderPrefs.Settings, onChange: (MangaReaderPrefs.Settings) -> Unit,
    chip: @Composable (String, Boolean, String, () -> Unit) -> Unit, toggle: @Composable (String, Boolean, String, (Boolean) -> Unit) -> Unit,
) {
    Spacer(Modifier.height(6.dp))
    Text(tr(R.string.rd_loading, "Loading"), color = TextSecondary, fontSize = 12.sp)
    toggle(tr(R.string.rd_load_all, "Load the whole chapter at once"), s.loadAll, "reader_opt_load_all") { onChange(s.copy(loadAll = it)) }
    toggle(tr(R.string.rd_original_quality, "Original quality"), s.originalQuality, "reader_opt_original") { onChange(s.copy(originalQuality = it)) }
    Text(tr(R.string.rd_preload_chapters, "Preload next chapters"), color = TextPrimary, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
    androidx.compose.foundation.layout.FlowRow {
        for (n in MangaReaderPrefs.PRELOAD_CHOICES) {
            chip(if (n == 0) tr(R.string.off, "Off") else n.toString(), s.preloadChapters == n, "reader_preload_$n") { onChange(s.copy(preloadChapters = n)) }
        }
    }
    if (s.preloadChapters > 0) {
        // r62 item 28: data rules for preloading, and what it is doing now (with Stop).
        toggle(tr(R.string.rd_preload_wifi, "Preload on Wi-Fi only"), s.preloadWifiOnly, "reader_preload_wifi") { onChange(s.copy(preloadWifiOnly = it)) }
        Text(tr(R.string.rd_preload_limit, "Data per session"), color = TextPrimary, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
        androidx.compose.foundation.layout.FlowRow {
            for (mb in MangaReaderPrefs.PRELOAD_LIMITS_MB) chip("$mb MB", s.preloadLimitMb == mb, "reader_preload_limit_$mb") { onChange(s.copy(preloadLimitMb = mb)) }
        }
        val st by dev.asfakul.yumeiro.sources.manga.MangaChapterPreload.status.collectAsState()
        st?.let { now ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                val mb = now.bytes / (1024 * 1024)
                Text(when {
                    now.running -> tr(R.string.rd_preload_running, "Preloading: %1\$s of %2\$s chapters, %3\$s MB", now.done, now.total, mb)
                    now.stopped == dev.asfakul.yumeiro.sources.manga.MangaChapterPreload.Reason.METERED -> tr(R.string.rd_preload_metered, "Paused: on mobile data")
                    now.stopped == dev.asfakul.yumeiro.sources.manga.MangaChapterPreload.Reason.LIMIT -> tr(R.string.rd_preload_limit_hit, "Stopped at the data limit (%1\$s MB)", mb)
                    now.stopped == dev.asfakul.yumeiro.sources.manga.MangaChapterPreload.Reason.CANCELLED -> tr(R.string.rd_preload_stopped, "Stopped")
                    else -> tr(R.string.rd_preload_done, "Preloaded %1\$s chapters", now.done)
                }, color = TextSecondary, fontSize = 12.sp, modifier = Modifier.weight(1f).testTag("reader_preload_status"))
                if (now.running) androidx.compose.material3.TextButton(onClick = { dev.asfakul.yumeiro.sources.manga.MangaChapterPreload.cancel() },
                    modifier = Modifier.testTag("reader_preload_stop")) { Text(tr(R.string.stop, "Stop")) }
            }
        }
    }
    Text(tr(R.string.rd_loading_hint, "Uses more data and storage. Preloaded chapters open at once."), color = TextTertiary, fontSize = 12.sp)
}

/** r62 item 10: how the open chapter's translations are shown, and their retranslate counters (page index → count). */
internal data class TlView(
    val style: dev.asfakul.yumeiro.sources.manga.MangaTlStyle.Style = dev.asfakul.yumeiro.sources.manga.MangaTlStyle.Style(),
    val original: Boolean = false, val gen: Int = 0, val pageGen: Map<Int, Int> = emptyMap(), val pagedRtl: Boolean = false,
)
private val LocalTlView = androidx.compose.runtime.compositionLocalOf { TlView() }

/** The id a page's translation is cached under (the same for the reader and retranslate). */
internal fun tlPageId(provider: MangaProvider, page: MangaPageRef): String = provider.id + "|" + (page.imageUrl ?: page.url) + "|" + page.index

/** r53 item 28: Reader settings → Original quality, for the pages of the open chapter. */
private val LocalOriginalPages = androidx.compose.runtime.staticCompositionLocalOf { false }

/** A page's bitmap, loaded off the main thread (null while loading); [attempt] retries a failed page. */
@Composable
private fun rememberPageBitmap(provider: MangaProvider, page: MangaPageRef, attempt: Int): Result<PageBitmap>? {
    val original = LocalOriginalPages.current
    val context = LocalContext.current
    val lowRam = remember { (context.getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager).isLowRamDevice }
    // r57 item 28: a page already decoded starts with its picture (no frame of the black placeholder).
    val gen = pageCacheGen.intValue
    val ready = remember(provider, page, original, gen) { cachedPage(provider, page, original) }
    val bmp by produceState<Result<PageBitmap>?>(ready?.let { Result.success(it) }, page, attempt, original) {
        if (attempt == 0 && value?.getOrNull()?.let { it === cachedPage(provider, page, original) } == true) return@produceState
        value = try { Result.success(loadPage(context, provider, page, lowRam, original)) }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Throwable) { Result.failure(e) }
    }
    return if (bmp == null && ready != null) Result.success(ready) else bmp
}

@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun PageImage(onHold: (MangaPageRef, PageBitmap) -> Unit, provider: MangaProvider, page: MangaPageRef, fillWidth: Boolean, tl: MangaTranslate.Settings? = null,
    filter: androidx.compose.ui.graphics.ColorFilter? = null, onVisible: () -> Unit = {}) {
    var attempt by remember { mutableStateOf(0) }
    val context = LocalContext.current
    val r = rememberPageBitmap(provider, page, attempt)
    val loaded = r?.getOrNull()
    // TL-2: the page says what translation is doing instead of staying silent (the first version showed nothing
    // while working, and nothing when a translation failed).
    var tlTry by remember { mutableStateOf(0) }
    val view = LocalTlView.current
    val redo = view.gen * 1000 + (view.pageGen[page.index] ?: 0)
    val tlState by produceState<TlPage>(TlPage.Off, loaded, tl, tlTry, redo, view.pagedRtl) {
        value = TlPage.Off
        if (loaded == null || tl == null) return@produceState
        value = TlPage.Working
        value = try {
            TlPage.Done(MangaTranslate.page(context, tlPageId(provider, page), loaded.strips, tl, view.pagedRtl))
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: MangaTranslate.SameLanguage) { TlPage.Same(MangaTlPlan.TARGETS[e.lang] ?: e.lang) }
        catch (e: Throwable) { TlPage.Failed }
    }
    val bubbles = (tlState as? TlPage.Done)?.bubbles?.takeIf { !view.original }
    when {
        r == null -> Box(Modifier.fillMaxWidth().aspectRatio(0.7f), contentAlignment = Alignment.Center) {
            // MangaPageBytes returns a completed byte array, without byte progress.
            CircularProgressIndicator(modifier = Modifier.size(46.dp), color = SpotifyGreen,
                strokeWidth = 3.dp, trackColor = Color.White.copy(alpha = 0.16f))
            Text((page.index + 1).toString(), color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
        }
        r.isFailure -> Box(Modifier.fillMaxWidth().aspectRatio(0.7f).clickable { attempt++ }, contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.page_failed_tap_to_retry, page.index + 1), color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
        }
        else -> {
            val p = r.getOrThrow()
            val hold = Modifier.onGloballyPositioned { coordinates ->
                val bounds = coordinates.boundsInRoot()
                if (bounds.width > 0f && bounds.height > 0f) onVisible()
            }.pointerInput(page, p) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (awaitLongPressOrCancellation(down.id) != null) {
                        onHold(page, p)
                        do {
                            val event = awaitPointerEvent()
                            event.changes.forEach { it.consume() }
                        } while (event.changes.any { it.pressed })
                    }
                }
            }
            if (p.strips.size == 1) Box(if (fillWidth) hold.fillMaxWidth() else hold.fillMaxSize()) {
                Image(p.strips[0].asImageBitmap(), tr(R.string.page_2, "Page %1\$s", page.index + 1), contentScale = if (fillWidth) ContentScale.FillWidth else ContentScale.Fit,
                    colorFilter = filter, modifier = if (fillWidth) Modifier.fillMaxWidth() else Modifier.fillMaxSize())
                bubbles?.let { TlOverlay(TlPageBoxes(it, page.index, p.width, p.height), fillWidth, view.style, Modifier.matchParentSize()) }
                TlPill(tlState, page.index, Modifier.align(Alignment.TopEnd)) { tlTry++ }
            } else {
                // A tall page: each strip is drawn on its own, so no single bitmap passes the draw or texture limit.
                val images = remember(p) { p.strips.map { it.asImageBitmap() } }
                val ratio = p.width.toFloat() / p.height
                val box = if (fillWidth) Modifier.fillMaxWidth().aspectRatio(ratio) else Modifier.fillMaxSize().wrapContentSize().aspectRatio(ratio)
                Box(box.then(hold)) {
                androidx.compose.foundation.Canvas(Modifier.fillMaxSize().semantics { contentDescription = "Page ${page.index + 1}" }) {
                    val k = size.width / p.width
                    var top = 0f
                    for (img in images) {
                        val h = img.height * k
                        drawImage(img, dstOffset = androidx.compose.ui.unit.IntOffset(0, top.toInt()),
                            dstSize = androidx.compose.ui.unit.IntSize(size.width.toInt(), (top + h).toInt() - top.toInt()), colorFilter = filter)
                        top += h
                    }
                }
                bubbles?.let { TlOverlay(TlPageBoxes(it, page.index, p.width, p.height), true, view.style, Modifier.matchParentSize()) }
                TlPill(tlState, page.index, Modifier.align(Alignment.TopEnd)) { tlTry++ }
                }
            }
        }
    }
}

private class StripChapter(val chapter: MangaChapter, val source: MangaProvider, val refs: List<MangaPageRef>)

/**
 * Group X (B5): reading and restoring the exact spot in the vertical (webtoon) reader. A page shows a 0.7 placeholder
 * until its image is decoded, then takes the image's height, so the spot is applied again each time the page's
 * height changes, until the person scrolls or the page settles (5 s at most).
 */
internal object MangaSpot {
    /** The page at the top of [state] and the share of it scrolled past. */
    fun read(state: androidx.compose.foundation.lazy.LazyListState, pages: Int, base: Int = 0): Pair<Int, Float> {
        if (!state.canScrollForward && pages > 0) return (pages - 1) to 0.999f
        val i = (state.firstVisibleItemIndex - base).coerceAtLeast(0)
        if (i >= pages) return (pages - 1).coerceAtLeast(0) to 0.999f
        val size = state.layoutInfo.visibleItemsInfo.firstOrNull { it.index == i + base }?.size ?: 0
        val spot = dev.asfakul.yumeiro.sources.reading.ReadingSpot.encode(i, state.firstVisibleItemScrollOffset, size, pages)
        return dev.asfakul.yumeiro.sources.reading.ReadingSpot.decode(spot, pages).let { (p, w) -> if (p != i) i to 0f else p to w }
    }

    suspend fun restore(state: androidx.compose.foundation.lazy.LazyListState, page: Int, within: Float) {
        if (within <= 0f) return
        var touched = false
        kotlinx.coroutines.coroutineScope {
            val watch = launch { state.interactionSource.interactions.collect { if (it is androidx.compose.foundation.interaction.DragInteraction.Start) touched = true } }
            kotlinx.coroutines.withTimeoutOrNull(5_000) {
                snapshotFlow { state.layoutInfo.visibleItemsInfo.firstOrNull { it.index == page }?.size ?: 0 }
                    .filter { it > 0 }.distinctUntilChanged()
                    .takeWhile { !touched }
                    .collect { h -> state.scrollToItem(page, dev.asfakul.yumeiro.sources.reading.ReadingSpot.offsetPx(within, h)) }
            }
            watch.cancel()
        }
    }
}

/** r44: the title's web page in the browser the person picked; a message when no browser is installed. */
internal fun openMangaInBrowser(context: android.content.Context, url: String) {
    // forkbycarl WEB-INAPP: the app's own WebView (Chimahon-like).
    if (dev.asfakul.yumeiro.fork.WebOpen.inApp(url)) { dev.asfakul.yumeiro.fork.WebOpen.open(context, url); return }
    val i = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))
        .addCategory(android.content.Intent.CATEGORY_BROWSABLE).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(i) }.onFailure {
        dev.asfakul.yumeiro.ui.components.AppMessages.error(context, context.getString(R.string.r44_no_browser))
    }
}

@Composable
private fun rememberMangaInfo(
    id: String, url: String, title: String, details: MangaDetails?, source: String?, language: String?,
    cacheOnly: Boolean = false, revision: Int = 0, initial: MangaFacts.Info? = null,
    onResolving: ((Boolean) -> Unit)? = null,
): MangaFacts.Info {
    val context = LocalContext.current
    var info by remember(id, url) { mutableStateOf(initial ?: MangaFacts.Info()) }
    LaunchedEffect(id, url, title, details, source, language, cacheOnly, revision) {
        if (title.isBlank()) return@LaunchedEffect
        onResolving?.invoke(!cacheOnly)
        try {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val cache = dev.asfakul.yumeiro.cache.DataCache
                val key = MangaFacts.stableKey(id, url, title)
                val snapshot = cache.read("manga_advisory", key, Long.MAX_VALUE)
                if (snapshot != null) {
                    runCatching { kotlinx.serialization.json.Json.decodeFromString(MangaFacts.Info.serializer(), snapshot) }
                        .getOrNull()?.let { info = MangaFacts.prefer(initial, info.merge(it)) }
                }
                val book = details ?: runCatching { MangaOfflineBook.get(context, id, url)?.details }.getOrNull()
                val name = book?.title?.takeIf { it.isNotBlank() } ?: title
                val description = book?.description.orEmpty()
                val local = MangaFacts.local(book?.genres.orEmpty(), description, source.orEmpty(), name)
            val days = dev.asfakul.yumeiro.online.meta.MetadataPolicy.days(context)
            val fresh = dev.asfakul.yumeiro.online.meta.MetadataPolicy.fresh(
                cache.ageOf("manga_advisory", key) ?: cache.ageOf("manga_advisory", MangaFacts.key(id, url, name)), days, revision > 0)
                MangaFacts.resolve(key, name, description, language.orEmpty(), local, cacheOnly = cacheOnly || (days == 0 && revision == 0), url = url, received = initial,
                    legacyKey = MangaFacts.key(id, url, name), alternateLegacyKey = MangaFacts.key(id, url, title),
                    fresh = fresh, force = revision > 0, shared = true) {
                    info = it
                }
            }
        } finally {
            onResolving?.invoke(false)
        }
    }
    return info
}
