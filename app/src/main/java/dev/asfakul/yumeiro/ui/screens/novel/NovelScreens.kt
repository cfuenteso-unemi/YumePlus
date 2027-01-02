/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.novel

import dev.asfakul.yumeiro.ui.screens.details.richTabItems
import dev.asfakul.yumeiro.ui.components.tabItems
import androidx.compose.material.icons.filled.Wallpaper
import dev.asfakul.yumeiro.l10n.tr
import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.R
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import dev.asfakul.yumeiro.sources.novel.NovelChapterCache
import dev.asfakul.yumeiro.sources.novel.NovelOffline
import dev.asfakul.yumeiro.sources.novel.NovelReaderPrefs
import dev.asfakul.yumeiro.sources.novel.NovelSpeech
import dev.asfakul.yumeiro.sources.novel.NovelTranslations
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import dev.asfakul.yumeiro.ui.components.GlassOutlinedButton as OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.sources.manga.MangaTlEngineKind
import dev.asfakul.yumeiro.sources.manga.MangaTlPlan
import dev.asfakul.yumeiro.sources.manga.MangaTranslate
import dev.asfakul.yumeiro.sources.novel.NovelChapter
import dev.asfakul.yumeiro.sources.novel.NovelDetails
import dev.asfakul.yumeiro.sources.novel.NovelItem
import dev.asfakul.yumeiro.sources.novel.NovelLibrary
import dev.asfakul.yumeiro.sources.novel.NovelPlugin
import dev.asfakul.yumeiro.sources.novel.NovelSources
import dev.asfakul.yumeiro.sources.novel.NovelText
import dev.asfakul.yumeiro.ui.components.FilterPill
import dev.asfakul.yumeiro.ui.components.StateMessage
import dev.asfakul.yumeiro.ui.components.SubPageHeader
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.OnAccent
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import dev.asfakul.yumeiro.sources.reading.ReadingSpot
import dev.asfakul.yumeiro.sources.novel.NovelFeedMerge
import dev.asfakul.yumeiro.sources.reading.ReadingSaves
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import dev.asfakul.yumeiro.ui.theme.yuRound

/*
 * NOVEL-1 (owner item 26): the novel pages — Novels (library, browse, search across sources), Novel sources
 * (repositories and plugins), a novel's page (details, chapters, resume) and the reader (text, size, translation,
 * Previous / Next, position kept). Same building blocks and look as the manga pages.
 */

private fun prefs(c: Context) = c.getSharedPreferences("novel_reader", Context.MODE_PRIVATE)

private enum class Feed { POPULAR, LATEST, SAVED, HISTORY }

@Composable
fun NovelHomeScreen(onBack: () -> Unit, onOpenNovel: (NovelItem) -> Unit, onOpenSources: () -> Unit, onResume: ((NovelLibrary.Entry) -> Unit)? = null) {
    val context = LocalContext.current
    val state by NovelSources.state.collectAsState()
    val library by NovelLibrary.entries.collectAsState()
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { NovelSources.ensureLoaded(context); NovelLibrary.ensureLoaded(context) }
        ready = true
    }
    var selectedId by rememberSaveable { mutableStateOf(prefs(context).getString("source", null)) }
    // Group X (B4): "All sources" is the default once more than one source is installed (and nothing was chosen).
    val choice = remember(selectedId, state.installed) { NovelFeedMerge.pick(selectedId, state.installed.map { it.id }) }
    // A chosen source that fails or lists nothing switches the page to All sources for this visit (said in a note);
    // "Try <source> again" goes back to it and does not switch again.
    var fellBackFrom by rememberSaveable { mutableStateOf<String?>(null) }
    var noFallback by rememberSaveable { mutableStateOf<String?>(null) }
    val all = choice == NovelFeedMerge.ALL || (fellBackFrom != null && fellBackFrom == choice && state.installed.size > 1)
    val plugin = if (choice == NovelFeedMerge.ALL) null else state.installed.firstOrNull { it.id == choice }
    fun choose(id: String) { selectedId = id; fellBackFrom = null; noFallback = null; prefs(context).edit().putString("source", id).apply() }
    val barHide = dev.asfakul.yumeiro.ui.components.rememberHideOnScrollState()
    var feed by rememberSaveable { mutableStateOf(Feed.POPULAR) }
    var query by rememberSaveable { mutableStateOf("") }
    var submitted by rememberSaveable { mutableStateOf("") }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var sourceSheet by rememberSaveable { mutableStateOf(false) }
    // B20: a For You pick from elsewhere (Home) arrives as a search of every novel source.
    LaunchedEffect(Unit) { dev.asfakul.yumeiro.ui.screens.intel.IntelSearchPending.takeNovel()?.let { query = it.take(80); searchOpen = true } }
    LaunchedEffect(query) {
        val q = query.trim()
        if (q.isEmpty()) { submitted = ""; return@LaunchedEffect }
        if (q.length < 2) return@LaunchedEffect
        kotlinx.coroutines.delay(700)
        submitted = q
    }

    NovelHistoryAsk.entry.let { asked ->
        dev.asfakul.yumeiro.ui.components.RemoveFromHistorySheet(asked?.name, { asked?.let { dev.asfakul.yumeiro.ui.components.ReadingHistory.removeNovel(context, it) } }, { NovelHistoryAsk.entry = null })
    }
    Column(Modifier.fillMaxSize().testTag("novel_home")) {
        SubPageHeader(title = tr(R.string.novels, "Novels"), onBack = onBack, subtitle = if (state.installed.isEmpty()) tr(R.string.add_a_source_to_start_reading, "Add a source to start reading") else if (choice == NovelFeedMerge.ALL) stringResource(R.string.nx_all_sources) else plugin?.name) {
            // GROUP C: search and the source choice are icons; the box and the sheet open on demand.
            if (ready && state.installed.isNotEmpty()) {
                dev.asfakul.yumeiro.ui.components.SearchIconButton(searchOpen || query.isNotEmpty(), {
                    if (searchOpen || query.isNotEmpty()) { searchOpen = false; query = "" } else searchOpen = true
                }, "novel_search_open", tr(R.string.search_all_novel_sources, "Search all novel sources"))
                if (state.installed.size > 1 && submitted.isEmpty() && (feed == Feed.POPULAR || feed == Feed.LATEST))
                    dev.asfakul.yumeiro.ui.components.FilterIconButton(0, { sourceSheet = true }, "novel_source_filter", tr(R.string.choose_source, "Choose source"))
            }
            IconButton(onClick = onOpenSources, modifier = Modifier.testTag("novel_manage_sources")) { Icon(Icons.Default.Extension, stringResource(R.string.novel_sources), tint = TextPrimary) }
        }
        if (!ready) { Column(Modifier.fillMaxSize().padding(top = 8.dp)) { repeat(3) { dev.asfakul.yumeiro.ui.components.CoverRowSkeleton() } }; return@Column } // SKELETON-2
        if (state.installed.isEmpty()) {
            StateMessage(Icons.AutoMirrored.Filled.MenuBook, tr(R.string.no_novel_sources_yet, "No novel sources yet"),
                tr(R.string.novel_empty_formats, "Add an LNReader plugin list or Legado book sources, then install a source. Sora and Mangayomi novel sources from Sources show here too. YumePlus doesn't include any novel source."),
                primary = tr(R.string.open_novel_sources, "Open novel sources") to onOpenSources, testTag = "novel_empty")
            return@Column
        }
        dev.asfakul.yumeiro.ui.components.HeaderSearchField(searchOpen || query.isNotEmpty(), query, { query = it.take(80) }, tr(R.string.search_all_novel_sources, "Search all novel sources"), "novel_search")
        if (sourceSheet) dev.asfakul.yumeiro.ui.components.FilterSheet(onDismiss = { sourceSheet = false }, onReset = null, resultCount = null, tag = "novel_source_sheet") {
            dev.asfakul.yumeiro.ui.components.FilterGroup(tr(R.string.source, "Source")) {
                FilterPill(stringResource(R.string.nx_all_sources), choice == NovelFeedMerge.ALL, { choose(NovelFeedMerge.ALL) }, testTag = "novel_source_all")
                state.installed.forEach { p ->
                    FilterPill(p.name, p.id == choice, { choose(p.id) }, testTag = "novel_source_${p.id}")
                }
            }
        }
        if (submitted.isNotEmpty()) {
            SearchAllResults(submitted, onOpenNovel)
            return@Column
        }
        // Group X (B4): the feed chips (and the fallback note) slide away while scrolling down the list and come back
        // on the way up, like the Manga page; a new feed or source always shows them.
        dev.asfakul.yumeiro.ui.components.HideOnScrollColumn(Modifier.fillMaxSize(), state = barHide, showKey = Triple(feed, choice, all), header = {
            Column {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("novel_feeds")) {
                    item("f_pop") { FilterPill(tr(R.string.bs9_sort_popular, "Popular"), feed == Feed.POPULAR, { feed = Feed.POPULAR }, testTag = "novel_feed_popular") }
                    item("f_new") { FilterPill(tr(R.string.latest, "Latest"), feed == Feed.LATEST, { feed = Feed.LATEST }, testTag = "novel_feed_latest") }
                    item("f_saved") { FilterPill(tr(R.string.saved, "Saved"), feed == Feed.SAVED, { feed = Feed.SAVED }, testTag = "novel_feed_saved") }
                    item("f_hist") { FilterPill(tr(R.string.label_continue, "Continue"), feed == Feed.HISTORY, { feed = Feed.HISTORY }, testTag = "novel_feed_history") }
                }
                val from = fellBackFrom?.let { id -> state.installed.firstOrNull { it.id == id } }
                if (from != null && all && (feed == Feed.POPULAR || feed == Feed.LATEST)) Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp).clip(yuRound(12)).background(GlassFill)
                        .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp).testTag("novel_fallback_note"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.nx_fallback_note, from.name), color = TextSecondary, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = { noFallback = from.id; fellBackFrom = null }, modifier = Modifier.testTag("novel_fallback_retry")) {
                        Text(stringResource(R.string.nx_fallback_retry, from.name), color = SpotifyGreen, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }) {
            when (feed) {
                Feed.SAVED -> EntryGrid(library.values.filter { it.saved }.sortedByDescending { maxOf(it.readAt, it.addedAt) }, tr(R.string.nothing_saved_yet, "Nothing saved yet"), tr(R.string.tap_the_bookmark_on_a_novel, "Tap the bookmark on a novel to keep it here."), onOpenNovel)
                Feed.HISTORY -> EntryGrid(library.values.filter { it.readAt > 0 }.sortedByDescending { it.readAt }, tr(R.string.nothing_read_yet, "Nothing read yet"), tr(R.string.novels_you_open_are_listed_here, "Novels you open are listed here with the chapter you reached."), onOpenNovel, history = true)
                else -> {
                    // GROUP G3: the page opens on a banner: the novel you were reading, then this source's top picks.
                    val reading = remember(library) { library.values.filter { it.readAt > 0 }.maxByOrNull { it.readAt } }
                    // Group X (B5): Continue reading, newest first; a tap reopens the chapter at the exact line.
                    val continuing = remember(library) { library.values.filter { it.readAt > 0 && !it.chapterPath.isNullOrBlank() }.sortedByDescending { it.readAt }.take(10) }
                    val resume = onResume
                    // B20: a For You pick searches every novel source by its name.
                    val pick: (dev.asfakul.yumeiro.intel.Discovery.Rec) -> Unit = { r -> query = r.title.take(80); searchOpen = true }
                    if (all) BrowseAllGrid(feed == Feed.LATEST, onOpenNovel, reading, continuing, resume, onRec = pick)
                    else if (plugin != null) BrowseGrid(plugin, feed == Feed.LATEST, onOpenNovel, reading,
                        onUnusable = if (state.installed.size > 1 && noFallback != plugin.id) ({ fellBackFrom = plugin.id }) else null,
                        continuing = continuing, onResume = resume, onRec = pick)
                }
            }
        }
    }
}

/** r34 item 1: the title whose "Remove from history" sheet is open (one sheet for the whole Novels page). */
internal object NovelHistoryAsk { var entry by mutableStateOf<NovelLibrary.Entry?>(null) }

@Composable
private fun EntryGrid(entries: List<NovelLibrary.Entry>, emptyTitle: String, emptyText: String, onOpen: (NovelItem) -> Unit, history: Boolean = false) {
    val context = LocalContext.current
    if (entries.isEmpty()) { StateMessage(Icons.Default.BookmarkBorder, emptyTitle, emptyText, testTag = "novel_entries_empty"); return }
    LazyVerticalGrid(GridCells.Adaptive(108.dp), modifier = Modifier.fillMaxSize().testTag(if (history) "novel_history_grid" else "novel_entries_grid"),
        contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 48.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (history) item(span = { GridItemSpan(maxLineSpan) }, key = "clear") {
            dev.asfakul.yumeiro.ui.components.ClearHistoryBar(entries.size, { dev.asfakul.yumeiro.ui.components.ReadingHistory.clearNovels(context) }, "novel_history_clear")
        }
        itemsIndexed(entries, key = { _, e -> e.key }) { _, e ->
            NovelCover(NovelItem(e.pluginId, e.name, e.path, e.cover), e.chapterName, onLongClick = if (history) ({ NovelHistoryAsk.entry = e }) else null) { onOpen(it) }
        }
    }
}

/**
 * NOVEL-2: the error state of a novel page. A site check gets Yumeiro's sentence and "Open <site>" (Yumeiro's check
 * page; the person passes it), which loads again once passed; other errors keep their text and "Try again".
 */
@Composable
private fun NovelError(pluginId: String, title: String, error: String, testTag: String, onRetry: () -> Unit,
                       secondary: Pair<String, () -> Unit>? = null) {
    val p = NovelSources.plugin(pluginId)
    if (p != null && dev.asfakul.yumeiro.sources.novel.NovelSiteCheck.isSiteCheck(error)) {
        StateMessage(Icons.Default.ErrorOutline, title, dev.asfakul.yumeiro.sources.novel.NovelSiteCheck.message(p.name),
            primary = tr(R.string.dw_open, "Open %1\$s", p.name) to {
                dev.asfakul.yumeiro.online.web.BrowserCheck.openSite(p.site.trimEnd('/') + "/") { ok -> if (ok) onRetry() }
            },
            secondary = tr(R.string.try_again, "Try again") to onRetry, suggestions = false, testTag = "${testTag}_check")
    } else StateMessage(Icons.Default.ErrorOutline, title, error, primary = tr(R.string.try_again, "Try again") to onRetry, secondary = secondary, testTag = testTag)
}

@Composable
private fun BrowseGrid(plugin: NovelPlugin, latest: Boolean, onOpen: (NovelItem) -> Unit, reading: NovelLibrary.Entry? = null, onUnusable: (() -> Unit)? = null,
    continuing: List<NovelLibrary.Entry> = emptyList(), onResume: ((NovelLibrary.Entry) -> Unit)? = null, onRec: ((dev.asfakul.yumeiro.intel.Discovery.Rec) -> Unit)? = null) {
    val context = LocalContext.current
    val items = remember(plugin.id, latest) { mutableStateListOf<NovelItem>() }
    var page by remember(plugin.id, latest) { mutableIntStateOf(1) }
    var loading by remember(plugin.id, latest) { mutableStateOf(false) }
    var end by remember(plugin.id, latest) { mutableStateOf(false) }
    var error by remember(plugin.id, latest) { mutableStateOf<String?>(null) }
    var attempt by remember(plugin.id, latest) { mutableIntStateOf(0) }
    LaunchedEffect(plugin.id, latest, page, attempt) {
        if (end) return@LaunchedEffect
        loading = true; error = null
        try {
            val got = NovelSources.popular(context, plugin.id, page, latest)
            val fresh = got.filter { g -> items.none { it.path == g.path } }
            if (fresh.isEmpty()) end = true else items.addAll(fresh)
        } catch (e: CancellationException) { throw e } catch (e: Exception) { error = e.message ?: tr(R.string.couldnt_load, "Couldn't load") }
        loading = false
    }
    // Group X (B4): the first page failed or was empty: with other sources installed, the page switches to them.
    val unusable = items.isEmpty() && !loading && (error != null || end)
    val switchAway by rememberUpdatedState(onUnusable)
    LaunchedEffect(unusable) { if (unusable) switchAway?.invoke() }
    if (items.isEmpty() && error != null) {
        NovelError(plugin.id, tr(R.string.couldnt_load_2, "Couldn't load %1\$s", plugin.name), error!!, "novel_browse_error", onRetry = { attempt++ })
        return
    }
    if (items.isEmpty() && !loading && end) { StateMessage(Icons.AutoMirrored.Filled.MenuBook, tr(R.string.nx_all_none_title, "Nothing here"), "${plugin.name} listed no novels.", testTag = "novel_browse_empty"); return }
    val grid = rememberLazyGridState()
    LaunchedEffect(grid, items.size) {
        snapshotFlow { grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }.collect { last ->
            if (!loading && !end && error == null && items.isNotEmpty() && last >= items.size - 6) page++
        }
    }
    LazyVerticalGrid(GridCells.Adaptive(108.dp), state = grid, modifier = Modifier.fillMaxSize().testTag("novel_browse_grid"),
        contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 48.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        val banner = NovelBanner.slides(items, reading, plugin.name, latest)
        if (banner.isNotEmpty()) item(key = "novel_banner", span = { GridItemSpan(maxLineSpan) }, contentType = "banner") {
            Box(Modifier.padding(bottom = 6.dp)) {
                dev.asfakul.yumeiro.ui.screens.home.HeroCarousel(banner.map { it.slide }, tag = "novel_banner") { i ->
                    val r = reading
                    if (i == 0 && r != null && onResume != null && !r.chapterPath.isNullOrBlank()) onResume(r) else onOpen(banner[i].item)
                }
            }
        }
        novelContinueRow(continuing, onResume)
        novelForYouRow(onRec)
        itemsIndexed(items, key = { _, it -> it.path }) { _, it -> NovelCover(it, null) { n -> onOpen(n) } }
        // SKELETON-2: cover placeholders in the grid's own shape instead of a spinner.
        if (loading) items(dev.asfakul.yumeiro.ui.components.skeletonCells(items.isNotEmpty()), key = { "sk_$it" }, contentType = { "skeleton" }) {
            dev.asfakul.yumeiro.ui.components.CoverSkeleton()
        }
        if (error != null && items.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
            TextButton(onClick = { attempt++ }) { Text(stringResource(R.string.couldnt_load_more_try_again), color = SpotifyGreen) }
        }
    }
}

/**
 * Group X (B4): Popular / Latest from every installed source in one grid (taken in turns, the same novel once), each
 * cover saying its source. Sources that fail are named above the grid with "Try again"; one that runs out of pages
 * stops being asked.
 */
@Composable
private fun BrowseAllGrid(latest: Boolean, onOpen: (NovelItem) -> Unit, reading: NovelLibrary.Entry?, continuing: List<NovelLibrary.Entry> = emptyList(), onResume: ((NovelLibrary.Entry) -> Unit)? = null, onRec: ((dev.asfakul.yumeiro.intel.Discovery.Rec) -> Unit)? = null) {
    val context = LocalContext.current
    val state by NovelSources.state.collectAsState()
    val ids = state.installed.map { it.id }
    val items = remember(ids, latest) { mutableStateListOf<NovelItem>() }
    var page by remember(ids, latest) { mutableIntStateOf(1) }
    var loading by remember(ids, latest) { mutableStateOf(false) }
    var live by remember(ids, latest) { mutableStateOf(ids.toSet()) }
    var failed by remember(ids, latest) { mutableStateOf<List<NovelSources.SearchGroup>>(emptyList()) }
    var attempt by remember(ids, latest) { mutableIntStateOf(0) }
    LaunchedEffect(ids, latest, page, attempt) {
        if (live.isEmpty()) return@LaunchedEffect
        loading = true
        val groups = NovelSources.popularAll(context, page, latest, only = live)
        val ok = groups.filter { it.error == null }
        items.addAll(NovelFeedMerge.merge(items, ok.map { it.items }))
        // A source that answered with nothing has no more pages; a failing one stops being asked until "Try again".
        val bad = groups.filter { it.error != null }
        live = live - ok.filter { g -> g.items.isEmpty() }.map { it.plugin.id }.toSet() - bad.map { it.plugin.id }.toSet()
        failed = failed.filter { f -> groups.none { it.plugin.id == f.plugin.id } } + bad
        loading = false
    }
    val names = remember(state.installed) { state.installed.associate { it.id to it.name } }
    if (items.isEmpty() && loading) { Column(Modifier.fillMaxSize().padding(top = 8.dp).testTag("novel_all_loading")) { repeat(3) { dev.asfakul.yumeiro.ui.components.CoverRowSkeleton() } }; return }
    if (items.isEmpty()) {
        StateMessage(Icons.AutoMirrored.Filled.MenuBook, stringResource(R.string.nx_all_none_title),
            failed.joinToString("\n") { "${it.plugin.name}: ${it.error}" }.ifBlank { stringResource(R.string.nx_all_none_text) },
            primary = stringResource(R.string.nx_try_again) to { items.clear(); failed = emptyList(); live = ids.toSet(); page = 1; attempt++ }, testTag = "novel_all_empty")
        return
    }
    val grid = rememberLazyGridState()
    LaunchedEffect(grid, items.size) {
        snapshotFlow { grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }.collect { last ->
            if (!loading && live.isNotEmpty() && last >= items.size - 6) page++
        }
    }
    val label = stringResource(R.string.nx_all_sources)
    LazyVerticalGrid(GridCells.Adaptive(108.dp), state = grid, modifier = Modifier.fillMaxSize().testTag("novel_all_grid"),
        contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 48.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (failed.isNotEmpty()) item(key = "novel_all_failed", span = { GridItemSpan(maxLineSpan) }) {
            Row(Modifier.fillMaxWidth().clip(yuRound(12)).background(GlassFill).padding(start = 12.dp, end = 4.dp).testTag("novel_all_failed"), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.nx_some_failed, failed.joinToString(", ") { it.plugin.name }), color = TextSecondary, fontSize = 12.sp, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                TextButton(onClick = {
                    items.clear(); failed = emptyList(); live = ids.toSet(); page = 1; attempt++
                }) { Text(stringResource(R.string.nx_try_again), color = SpotifyGreen, fontSize = 12.sp) }
            }
        }
        val banner = NovelBanner.slides(items, reading, label, latest)
        if (banner.isNotEmpty()) item(key = "novel_banner", span = { GridItemSpan(maxLineSpan) }, contentType = "banner") {
            Box(Modifier.padding(bottom = 6.dp)) {
                dev.asfakul.yumeiro.ui.screens.home.HeroCarousel(banner.map { it.slide }, tag = "novel_banner") { i ->
                    val r = reading
                    if (i == 0 && r != null && onResume != null && !r.chapterPath.isNullOrBlank()) onResume(r) else onOpen(banner[i].item)
                }
            }
        }
        novelContinueRow(continuing, onResume)
        novelForYouRow(onRec)
        itemsIndexed(items, key = { _, it -> it.pluginId + "|" + it.path }) { _, it -> NovelCover(it, names[it.pluginId]) { n -> onOpen(n) } }
        if (loading) items(dev.asfakul.yumeiro.ui.components.skeletonCells(true), key = { "sk_$it" }, contentType = { "skeleton" }) {
            dev.asfakul.yumeiro.ui.components.CoverSkeleton()
        }
    }
}

/** One row per source, filled as each source answers; a failing source says so and doesn't hold up the rest. */
@Composable
private fun SearchAllResults(query: String, onOpen: (NovelItem) -> Unit) {
    val context = LocalContext.current
    var groups by remember(query) { mutableStateOf<List<NovelSources.SearchGroup>?>(null) }
    LaunchedEffect(query) { groups = null; groups = NovelSources.searchAll(context, query) }
    val g = groups
    if (g == null) { Column(Modifier.fillMaxSize().testTag("novel_search_loading")) { repeat(3) { dev.asfakul.yumeiro.ui.components.CoverRowSkeleton() } }; return } // SKELETON-2
    if (g.all { it.items.isEmpty() }) {
        StateMessage(Icons.AutoMirrored.Filled.MenuBook, tr(R.string.no_novels_found, "No novels found"), g.filter { it.error != null }.joinToString("\n") { "${it.plugin.name}: ${it.error}" }.ifBlank { tr(R.string.no_source_has, "No source has \"%1\$s\".", query) }, testTag = "novel_search_empty")
        return
    }
    LazyColumn(Modifier.fillMaxSize().testTag("novel_search_results"), contentPadding = PaddingValues(bottom = 48.dp)) {
        items(g.sortedByDescending { it.items.size }, key = { it.plugin.id }) { grp ->
            Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Text(grp.plugin.name + if (grp.items.isNotEmpty()) " · ${grp.items.size}" else "", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, modifier = Modifier.padding(horizontal = 16.dp))
                if (grp.error != null) Text(grp.error, color = TextTertiary, fontSize = 12.sp, maxLines = 2, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                else if (grp.items.isEmpty()) Text(stringResource(R.string.no_results), color = TextTertiary, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                else LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(grp.items, key = { it.path }) { NovelCover(it, null, width = 104.dp) { n -> onOpen(n) } }
                }
            }
        }
    }
}

/** Group X (B5): "Continue reading" across the grid's width; each cover reopens its chapter at the saved line. */
/** B20: novels picked from this profile's taste (its novels, else its manga or anime). */
private fun androidx.compose.foundation.lazy.grid.LazyGridScope.novelForYouRow(onRec: ((dev.asfakul.yumeiro.intel.Discovery.Rec) -> Unit)?) {
    if (onRec == null) return
    item(key = "novel_for_you", span = { GridItemSpan(maxLineSpan) }, contentType = "for_you") {
        dev.asfakul.yumeiro.ui.screens.intel.ForYouShelf(dev.asfakul.yumeiro.intel.MediaCategory.NOVEL, onOpen = onRec)
    }
}

private fun androidx.compose.foundation.lazy.grid.LazyGridScope.novelContinueRow(continuing: List<NovelLibrary.Entry>, onResume: ((NovelLibrary.Entry) -> Unit)?) {
    if (continuing.isEmpty() || onResume == null) return
    item(key = "novel_continue", span = { GridItemSpan(maxLineSpan) }, contentType = "continue") {
        Column(Modifier.testTag("novel_continue")) {
            Text(stringResource(R.string.continue_reading), color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Spacer(Modifier.height(8.dp))
            androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(continuing.size, key = { continuing[it].key }) { i ->
                    val e = continuing[i]
                    Box(Modifier.testTag("novel_continue_${e.path}")) {
                        NovelCover(NovelItem(e.pluginId, e.name, e.path, e.cover), e.chapterName, width = 96.dp, onLongClick = { NovelHistoryAsk.entry = e }) { onResume(e) }
                    }
                }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun NovelCover(n: NovelItem, subtitle: String?, width: androidx.compose.ui.unit.Dp? = null, onLongClick: (() -> Unit)? = null, onClick: (NovelItem) -> Unit) {
    Column((if (width != null) Modifier.width(width) else Modifier.fillMaxWidth()).combinedClickable(onClickLabel = "Open ${n.name}", onLongClick = onLongClick) { onClick(n) }.testTag("novel_cover")) {
        Box(Modifier.fillMaxWidth().aspectRatio(0.7f).clip(yuRound(12)).background(GlassFill), contentAlignment = Alignment.Center) {
            dev.asfakul.yumeiro.ui.screens.online.PosterImage(n.cover, dev.asfakul.yumeiro.sources.novel.NovelImageHeaders.of(n.pluginId), Modifier.fillMaxSize(), fallbackIcon = Icons.AutoMirrored.Filled.MenuBook)
        dev.asfakul.yumeiro.ui.screens.library.SourceMark(n.pluginId, "novel")
        }
        Spacer(Modifier.height(6.dp))
        Text(n.name, color = TextPrimary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
        if (subtitle != null) Text(subtitle, color = TextTertiary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Repositories and plugins: add an LNReader index, install / update / remove sources. */
@Composable
fun NovelSourcesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by NovelSources.state.collectAsState()
    var repoField by rememberSaveable { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    var available by remember { mutableStateOf<List<NovelPlugin>?>(null) }
    var filter by rememberSaveable { mutableStateOf("") }
    var lang by rememberSaveable { mutableStateOf<String?>(null) }
    var addOpen by rememberSaveable { mutableStateOf(false) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var langSheet by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.repos) {
        withContext(Dispatchers.IO) { NovelSources.ensureLoaded(context) }
        available = if (NovelSources.state.value.repos.isEmpty()) emptyList() else NovelSources.available(context)
    }
    suspend fun addRepoNow(url: String): Boolean {
        busy = "repo"; message = null
        val r = NovelSources.addRepo(context, url)
        r.onSuccess { message = tr(R.string.novel_sources_added_n, "Sources added: %1\$d").format(it); repoField = "" }.onFailure { message = it.message ?: tr(R.string.couldnt_add_that_link, "Couldn't add that link") }
        busy = null
        return r.isSuccess
    }
    fun addRepo(url: String) { scope.launch { addRepoNow(url) } }
    Column(Modifier.fillMaxSize().testTag("novel_sources")) {
        SubPageHeader(title = tr(R.string.novel_sources, "Novel sources"), onBack = onBack, subtitle = stringResource(R.string.novel_sources_counts, state.installed.size, state.repos.size)) {
            // GROUP C: + opens the add sheet, ? explains the page (no link box or paragraph in the page).
            dev.asfakul.yumeiro.ui.components.AddIconButton(tr(R.string.add_a_novel_repository, "Add a novel repository"), "novel_repo_plus", { addOpen = true })
            dev.asfakul.yumeiro.ui.components.HelpIconButton(tr(R.string.about_novel_sources, "About novel sources"),
                tr(R.string.novel_sources_help_formats, "Novel sources come from an LNReader plugin list (plugins.min.json), Legado book sources (JSON) or a Tsundoku novel extension repository (NovelSourcery). Add a list with +, then install the sources you want. Sora and Mangayomi novel sources installed in Sources show here too. Sources are made by others; YumePlus only runs them."),
                "novel_sources_help")
        }
        LazyColumn(Modifier.fillMaxSize().testTag("novel_sources_list"), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 48.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item("repo_status") {
                Column {
                    if (state.repos.isEmpty()) Text(stringResource(R.string.no_repositories_yet_tap_to_add), color = TextSecondary, fontSize = 13.sp, modifier = Modifier.testTag("novel_repo_empty"))
                    if (busy == "repo") LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 6.dp), color = SpotifyGreen)
                    message?.let { Text(it, color = TextSecondary, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp).testTag("novel_sources_message")) }
                }
            }
            items(state.repos, key = { "r_$it" }) { r ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(r, color = TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    TextButton(onClick = { scope.launch(Dispatchers.IO) { NovelSources.removeRepo(context, r) } }) { Text(stringResource(R.string.remove_2), color = TextTertiary) }
                }
            }
            // r37 item 3: Discover lists the LNReader plugin lists and Legado book sources found on GitHub.
            item("market") {
                val have = state.repos.map { it.trimEnd('/') }.toSet()
                dev.asfakul.yumeiro.ui.screens.sources.RepoMarket(
                    kind = dev.asfakul.yumeiro.sources.SourceMarket.Kind.NOVELS, label = tr(R.string.novel, "Novel"),
                    isAdded = { it.trimEnd('/') in have }, startExpanded = state.repos.isEmpty(), onAdd = { addRepo(it) },
                )
            }
            if (state.installed.isNotEmpty()) {
                item("inst_h") { Text(stringResource(R.string.installed), color = TextPrimary, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp)) }
                items(state.installed, key = { "i_${it.id}" }) { p ->
                    val newer = available?.firstOrNull { it.id == p.id && it.version != p.version }
                    PluginRow(p, installed = true, busy = busy == p.id, update = newer != null, onInstall = {
                        busy = p.id; dev.asfakul.yumeiro.online.ExtensionJobs.launch { NovelSources.install(context, newer ?: p).onFailure { if (!dev.asfakul.yumeiro.online.ExtensionJobs.isCancel(it)) message = it.message }; busy = null }
                    }, onRemove = { scope.launch(Dispatchers.IO) { NovelSources.uninstall(context, p.id) } },
                        onTrust = if (p.owner == dev.asfakul.yumeiro.sources.tachiyomi.TsundokuNovels.BRIDGE && dev.asfakul.yumeiro.sources.tachiyomi.TsundokuNovels.needsTrust(p.id)) {
                            { busy = p.id; scope.launch(Dispatchers.IO) { dev.asfakul.yumeiro.sources.tachiyomi.TsundokuNovels.trust(context, p.id); busy = null } }
                        } else null)
                }
            }
            val all = available
            if (all == null && state.repos.isNotEmpty()) item("loading") { dev.asfakul.yumeiro.ui.components.SkeletonList(rows = 4, trailing = true) } // SKELETON-2
            if (!all.isNullOrEmpty()) {
                item("avail_h") {
                    Column(Modifier.padding(top = 8.dp)) {
                        dev.asfakul.yumeiro.ui.components.YuSectionHeader(tr(R.string.available, "Available"), lang?.let { tr(R.string.novel_language_is, "Language: %1\$s").format(it) }) {
                            dev.asfakul.yumeiro.ui.components.SearchIconButton(searchOpen || filter.isNotEmpty(), {
                                if (searchOpen || filter.isNotEmpty()) { searchOpen = false; filter = "" } else searchOpen = true
                            }, "novel_plugin_search", tr(R.string.find_a_source, "Find a source"))
                            dev.asfakul.yumeiro.ui.components.FilterIconButton(if (lang != null) 1 else 0, { langSheet = true }, "novel_lang_filter", tr(R.string.l10n_language, "Language"))
                        }
                        dev.asfakul.yumeiro.ui.components.HeaderSearchField(searchOpen || filter.isNotEmpty(), filter, { filter = it.take(40) }, tr(R.string.find_a_source, "Find a source"), "novel_plugin_filter", horizontalPadding = 0.dp)
                    }
                }
                val shown = all.filter { p -> state.installed.none { it.id == p.id } && (lang == null || p.language == lang) && (filter.isBlank() || p.name.contains(filter, true)) }
                items(shown, key = { "a_${it.id}" }) { p ->
                    PluginRow(p, installed = false, busy = busy == p.id, update = false, onInstall = {
                        busy = p.id; dev.asfakul.yumeiro.online.ExtensionJobs.launch { NovelSources.install(context, p).onSuccess { message = tr(R.string.novel_source_installed_name, "%1\$s installed").format(p.name) }.onFailure { message = it.message }; busy = null }
                    }, onRemove = {})
                }
            }
        }
    }
    if (addOpen) dev.asfakul.yumeiro.ui.components.AddLinkSheet(
        tr(R.string.add_a_novel_repository, "Add a novel repository"), "https://…/plugins.min.json", tr(R.string.novel_repo_kinds, "An LNReader plugin list (plugins.min.json), Legado book sources (JSON) or a Tsundoku repository (NovelSourcery)."), "novel_repo",
        onDismiss = { addOpen = false }, onAdd = { addRepoNow(it) },
    ) {
        if (NovelSources.LNREADER_INDEX !in state.repos) OutlinedButton(onClick = { addRepo(NovelSources.LNREADER_INDEX); addOpen = false }, enabled = busy == null,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("novel_repo_lnreader")) { Text(stringResource(R.string.add_lnreaders_list), color = TextPrimary) }
    }
    val allForLang = available.orEmpty()
    if (langSheet) dev.asfakul.yumeiro.ui.components.FilterSheet(onDismiss = { langSheet = false }, onReset = { lang = null }, resultCount = null, tag = "novel_lang_sheet") {
        dev.asfakul.yumeiro.ui.components.FilterGroup(tr(R.string.l10n_language, "Language")) {
            FilterPill(tr(R.string.all, "All"), lang == null, { lang = null }, testTag = "novel_lang_all")
            allForLang.groupingBy { it.language }.eachCount().entries.sortedByDescending { it.value }.map { it.key }.forEach { l ->
                FilterPill(l, lang == l, { lang = if (lang == l) null else l }, testTag = "novel_lang_$l")
            }
        }
    }
}

@Composable
private fun PluginRow(p: NovelPlugin, installed: Boolean, busy: Boolean, update: Boolean, onInstall: () -> Unit, onRemove: () -> Unit, onTrust: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().clip(yuRound(12)).background(GlassFill).padding(horizontal = 12.dp, vertical = 8.dp).testTag("novel_plugin_${p.id}"), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).clip(yuRound(8))) { dev.asfakul.yumeiro.ui.screens.online.PosterImage(p.iconUrl, emptyMap(), Modifier.fillMaxSize(), fallbackIcon = Icons.AutoMirrored.Filled.MenuBook) }
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(p.name, color = TextPrimary, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            // R28 item 39: which kind of source it is (LNReader, Legado, Sora, Mangayomi), so mixed lists stay clear.
            Text(stringResource(R.string.v, p.language.ifBlank { p.formatLabel }, p.version) + if (p.language.isNotBlank()) " · " + p.formatLabel else "", color = TextTertiary, fontSize = 12.sp, maxLines = 1)
        }
        when {
            busy -> CircularProgressIndicator(color = SpotifyGreen, modifier = Modifier.size(22.dp))
            // Installed in Sources (Script sources / Mangayomi sources): removed there, not here.
            // r73 item 48: Tsundoku extensions are installed here, so they update, trust and remove here too.
            installed && p.owner != null && p.owner != dev.asfakul.yumeiro.sources.tachiyomi.TsundokuNovels.BRIDGE -> Text(stringResource(R.string.novel_managed_in_sources), color = TextTertiary, fontSize = 12.sp, modifier = Modifier.testTag("novel_plugin_owner"))
            installed -> Row {
                if (onTrust != null) TextButton(onClick = onTrust, modifier = Modifier.testTag("novel_plugin_trust")) { Text(stringResource(R.string.trust), color = SpotifyGreen) }
                // r73 item 50 (StreamLah #34): open the source's site in Yumeiro's browser (Cloudflare, a site's own check).
                val site = remember(p.site) { dev.asfakul.yumeiro.online.web.OpenSite.urlOf(p.site) }
                if (onTrust == null && site != null) {
                    val ctx = androidx.compose.ui.platform.LocalContext.current
                    IconButton(onClick = {
                        dev.asfakul.yumeiro.online.web.BrowserCheck.openSite(site) { ok ->
                            if (ok) dev.asfakul.yumeiro.ui.components.AppMessages.success(ctx, tr(R.string.site_opened_reload, "%1\$s will reload with this visit", p.name))
                        }
                    }, modifier = Modifier.testTag("novel_plugin_open_site")) { Icon(Icons.Default.Language, tr(R.string.open_site_in_app, "Open site in the app"), tint = TextSecondary) }
                }
                if (update) TextButton(onClick = onInstall) { Text(stringResource(R.string.update), color = SpotifyGreen) }
                TextButton(onClick = onRemove, modifier = Modifier.testTag("novel_plugin_remove")) { Text(stringResource(R.string.remove_2), color = TextTertiary) }
            }
            else -> TextButton(onClick = onInstall, modifier = Modifier.testTag("novel_plugin_install")) { Text(stringResource(R.string.install), color = SpotifyGreen, fontWeight = FontWeight.SemiBold) }
        }
    }
}

/** A novel: cover, author, status, summary, save, resume, chapter list (with more pages when the site splits it). */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun NovelDetailScreen(pluginId: String, path: String, name: String, cover: String?, onBack: () -> Unit, onRead: (NovelItem, NovelChapter) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var details by remember { mutableStateOf(NovelSources.cachedDetails(pluginId, path)) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var pulling by remember { mutableStateOf(false) }
    LaunchedEffect(pulling) { if (pulling) { kotlinx.coroutines.delay(75_000); pulling = false } }
    var morePage by remember { mutableIntStateOf(1) }
    var loadingMore by remember { mutableStateOf(false) }
    var newestFirst by rememberSaveable { mutableStateOf(false) }
    var markFor by remember { mutableStateOf<NovelChapter?>(null) }
    var onlySaved by rememberSaveable { mutableStateOf(false) }
    val library by NovelLibrary.entries.collectAsState()
    val entry = library[NovelLibrary.key(pluginId, path)]
    var updatingMetadata by remember(pluginId, path) { mutableStateOf(false) }
    val metadataLoaded = stringResource(R.string.metadata_loaded)
    LaunchedEffect(pluginId, path, attempt) {
        // forkbycarl REFRESH-2: the pull-to-refresh circle always stops when this load ends.
        try {
        withContext(Dispatchers.IO) { NovelSources.ensureLoaded(context); NovelLibrary.ensureLoaded(context) }
        if (details != null && attempt == 0) return@LaunchedEffect
        // forkbycarl CACHE-ALL: the page kept from the last open shows at once, with no reload (pull down / Refresh).
        if (attempt == 0) withContext(Dispatchers.IO) { NovelOffline.details(context, pluginId, path) }?.takeIf { it.chapters.isNotEmpty() }?.let {
            details = it; NovelSources.rememberDetails(it); return@LaunchedEffect
        }
        error = null
        // Issue #79: with no connection the page kept with the downloads is the page (summary and every chapter).
        if (!dev.asfakul.yumeiro.network.Connectivity.isOnline(context)) {
            withContext(Dispatchers.IO) { NovelOffline.details(context, pluginId, path) }?.let { details = it; return@LaunchedEffect }
        }
        try {
            // forkbycarl REFRESH-2: a plugin that hangs no longer keeps the page waiting for ever.
            updatingMetadata = true
            val previousDetails = details
            val online = kotlinx.coroutines.withTimeoutOrNull(60_000) { NovelSources.details(context, pluginId, path) }
                ?: throw java.io.IOException("La fuente no respondió en 60 segundos")
            details = withContext(Dispatchers.IO) { NovelOffline.merge(online, NovelOffline.details(context, pluginId, path)) }; morePage = 1
            details?.let { dd -> withContext(Dispatchers.IO) { NovelOffline.keepPage(context, dd) } }
            if (previousDetails != details) dev.asfakul.yumeiro.ui.components.AppMessages.success(context, metadataLoaded)
            // forkbycarl NEWS-NOW: a saved novel refreshed here sends its new chapters to Novedades now (Chimahon-like).
            NovelLibrary.get(pluginId, path)?.takeIf { it.saved }?.let { saved ->
                withContext(Dispatchers.IO) {
                    runCatching {
                        val all = online.chapters + if (online.totalPages > 1) NovelSources.chapterPage(context, pluginId, path, online.totalPages) else emptyList()
                        if (all.isNotEmpty()) dev.asfakul.yumeiro.fork.UpdateFailures.clear(context, "novel", saved.key)
                    val fresh = dev.asfakul.yumeiro.fork.UpdateBaseline.novelSeen(context, saved, all.distinctBy { it.path })
                        if (fresh.isNotEmpty()) dev.asfakul.yumeiro.fork.NewsHistory.addNovelChapters(context, saved, fresh)
                    }
                }
            }
        }
        catch (e: CancellationException) { throw e } catch (e: Exception) {
            // r39 item 31: no connection, or the source broke / was removed: the chapters saved on this phone open.
            val saved = withContext(Dispatchers.IO) { NovelOffline.details(context, pluginId, path) }
            if (saved != null && details == null) details = saved
            else error = e.message ?: tr(R.string.couldnt_load_this_novel, "Couldn't load this novel")
            if (attempt > 0 && details != null) dev.asfakul.yumeiro.ui.components.AppMessages.error(context, "No se pudo actualizar: " + (e.message ?: e.javaClass.simpleName))
        }
        } finally {
            updatingMetadata = false
            pulling = false
        }
    }
    val d = details
    dev.asfakul.yumeiro.ui.theme.PosterTheme.Report(d?.cover ?: cover)
    val offlineGen by NovelOffline.changes.collectAsState()
    val saving by NovelOffline.progress.collectAsState()
    val savedPaths by produceState(emptySet<String>(), offlineGen, pluginId, path) {
        value = withContext(Dispatchers.IO) { NovelOffline.savedPaths(context, pluginId, path) }
    }
    var dlSheet by remember { mutableStateOf(false) }
    d?.let { dd ->
        val readSet = entry?.readChapters.orEmpty().toSet()
        val order = remember(dd.chapters) { dd.chapters.map { it.path } }
        val waiting = dd.chapters.count { NovelOffline.chapterKey(pluginId, it.path) in saving }
        fun picked(c: dev.asfakul.yumeiro.sources.reading.ReadingDownloads.Choice) =
            dev.asfakul.yumeiro.sources.reading.ReadingDownloads.pick(order, readSet, savedPaths, entry?.chapterPath, c)
                .filter { NovelOffline.chapterKey(pluginId, it) !in saving }
        dev.asfakul.yumeiro.ui.components.ReadingDownloadSheet(
            open = dlSheet, title = dd.name, savedCount = savedPaths.size, waiting = waiting,
            count = { c -> picked(c).size },
            onPick = { c ->
                val want = picked(c).toSet()
                val list = dd.chapters.filter { it.path in want }
                var told = false // one error message for the batch
                NovelOffline.enqueue(context, dd, list) { e ->
                    if (e != null && e !is CancellationException && !told) { told = true
                        dev.asfakul.yumeiro.ui.components.AppMessages.error(context, tr(R.string.rd_failed, "Couldn't save a chapter: %1\$s", e.message ?: "")) }
                }
                if (list.isNotEmpty()) dev.asfakul.yumeiro.ui.components.AppMessages.success(context, tr(R.string.rd_queued, "Downloading %1\$d chapters", list.size))
            },
            onStop = { NovelOffline.cancel(pluginId, dd.chapters) },
            onRemoveAll = {
                scope.launch(Dispatchers.IO) { NovelOffline.deleteBook(context, pluginId, path) }
                dev.asfakul.yumeiro.ui.components.AppMessages.success(context, tr(R.string.removed_from_this_device, "Removed from this device"))
            },
            onDismiss = { dlSheet = false },
        )
    }
    val item = NovelItem(pluginId, d?.name ?: name, path, d?.cover ?: cover)
    val sourcePlugin = NovelSources.plugin(pluginId)
    // r53 item 18: progress on the user's trackers marks the chapters up to it read here (only adds).
    LaunchedEffect(pluginId, path, d?.chapters?.size) {
        val ch = d?.chapters
        if (ch.isNullOrEmpty()) return@LaunchedEffect
        withContext(Dispatchers.IO) {
            val remote = dev.asfakul.yumeiro.tracking.TrackPull.remoteProgress(context, dev.asfakul.yumeiro.tracking.mal.MalTrack.novelKey(pluginId, path), item.name, true)
            val read = NovelLibrary.entries.value[NovelLibrary.key(pluginId, path)]?.readChapters.orEmpty().toSet()
            val mark = dev.asfakul.yumeiro.tracking.TrackPull.numberedToMark(ch.map { Triple(it.path, it.name, it.number) }, remote, read)
            if (mark.isNotEmpty()) NovelLibrary.markRead(context, item, mark, true)
        }
    }
    // B20: this profile opened the novel (weak interest); its genres stand in until AniList's tags arrive.
    val tasteRef = remember(pluginId, path, item.name, d) { dev.asfakul.yumeiro.intel.TasteRefs.novel(pluginId, path, item.name, item.cover, d?.genres.orEmpty()) }
    // r41 item 63: rich details (AniList novels, then MangaBaka), saved for offline; tabs above the chapters.
    val richRequest = remember(item.name) { dev.asfakul.yumeiro.meta.MediaDetailService.Request(dev.asfakul.yumeiro.meta.MediaDetails.Kind.NOVEL, item.name) }
    val rich = dev.asfakul.yumeiro.ui.screens.details.rememberMediaDetails(richRequest)
    val richTabs = remember(rich) { dev.asfakul.yumeiro.ui.screens.details.RichTab.available(rich) }
    var richTabId by rememberSaveable(path) { mutableStateOf("chapters") }
    val richTab = richTabs.firstOrNull { it.id == richTabId } ?: dev.asfakul.yumeiro.ui.screens.details.RichTab.CHAPTERS
    // r70 item 7: the new tab's rows glide in like every other in-page tab (TabItems.kt).
    val tabSwitch = dev.asfakul.yumeiro.ui.components.rememberTabSwitch(richTabs.indexOf(richTab))
    val onChapters = richTab == dev.asfakul.yumeiro.ui.screens.details.RichTab.CHAPTERS
    val openRecNovel = dev.asfakul.yumeiro.ui.screens.intel.LocalRecOpener.current
    LaunchedEffect(d != null) {
        if (d != null) withContext(Dispatchers.IO) { runCatching { dev.asfakul.yumeiro.intel.TasteSignals.opened(context, tasteRef) } }
    }
    // r39 item 39: with no connection a saved chapter opens; another one says to connect (the list stays whole).
    val openChapter: (NovelItem, NovelChapter) -> Unit = { it, ch ->
        if (ch.path !in savedPaths && !dev.asfakul.yumeiro.network.Connectivity.isOnline(context))
            dev.asfakul.yumeiro.ui.components.AppMessages.error(context, tr(R.string.offline_cant_load, "Can't load — connect to the internet"))
        else onRead(it, ch)
    }
    // r39 items 40-42: the person's own poster / banner and note for this title.
    val artKey = dev.asfakul.yumeiro.library.TitleArt.novelKey(pluginId, path)
    val myCover = dev.asfakul.yumeiro.ui.components.rememberTitleArt(artKey, banner = false, fallback = d?.cover ?: cover)
    val myBanner = dev.asfakul.yumeiro.ui.components.rememberTitleArt(artKey, banner = true, fallback = null)
    var artSheet by remember { mutableStateOf(false) }
    dev.asfakul.yumeiro.ui.components.TitleArtSheet(artKey, artSheet) { artSheet = false }
    Column(Modifier.fillMaxSize().testTag("novel_detail")) {
        // forkbycarl: the manga page's top bar (artwork · download · menu); tracking and Save are in the row below.
        val webUrl = remember(sourcePlugin?.site, path) { dev.asfakul.yumeiro.fork.novelWebUrl(sourcePlugin?.site, path) }
        SubPageHeader(title = d?.name ?: name, onBack = onBack, subtitle = if (updatingMetadata) stringResource(R.string.metadata_updating) else sourcePlugin?.name) {
            IconButton(onClick = { artSheet = true }, modifier = Modifier.testTag("title_art_button")) {
                Icon(Icons.Default.Wallpaper, tr(R.string.title_art_edit, "Poster & banner"), tint = TextPrimary)
            }
            if (d != null && d.chapters.isNotEmpty()) dev.asfakul.yumeiro.ui.components.ReadingDownloadButton(saved = savedPaths.isNotEmpty()) { dlSheet = true }
            val saved = entry?.saved == true
            // Q4 (r52): saving asks for the title's categories right away.
            var askCategories by remember { mutableStateOf(false) }
            if (askCategories) dev.asfakul.yumeiro.ui.screens.library.SaveCategoryPrompt(
                dev.asfakul.yumeiro.library.LibraryCategories.Domain.NOVEL, item.name,
                dev.asfakul.yumeiro.ui.screens.library.novelCategoryKey(item.pluginId, item.path),
            ) { askCategories = false }
            IconButton(onClick = { attempt++ }) {
                Icon(androidx.compose.material.icons.Icons.Default.Refresh, "Actualizar")
            }
            dev.asfakul.yumeiro.fork.MangaTitleMenu(
                onRefresh = { attempt++ },
                onCategories = { if (!saved) scope.launch(Dispatchers.IO) { NovelLibrary.setSaved(context, item, true) }; askCategories = true },
                onMigrate = null,
                onShare = { dev.asfakul.yumeiro.fork.shareTitle(context, item.name, webUrl) },
                onMarkAll = d?.chapters?.takeIf { it.isNotEmpty() }?.let { all -> { on: Boolean -> scope.launch(Dispatchers.IO) { NovelLibrary.markRead(context, item, all.map { it.path }, on) }; Unit } },
            )
        }
        if (d == null) {
            val e = error
            if (e != null) NovelError(pluginId, tr(R.string.couldnt_open_this_novel, "Couldn't open this novel"), e, "novel_detail_error", onRetry = { attempt++ })
            else dev.asfakul.yumeiro.ui.components.CoverDetailSkeleton() // SKELETON-2
            return@Column
        }
        // Issue #79: "Downloaded" shows only the chapters saved on this phone.
        var onlyUnread by rememberSaveable { mutableStateOf(false) }
        val savedOnly = onlySaved && savedPaths.isNotEmpty()
        val chapters = (if (newestFirst) d.chapters.asReversed() else d.chapters).let { all -> if (savedOnly) all.filter { it.path in savedPaths } else all }
        // r36 B1 (#62-1): hold a chapter to mark it (and every earlier one) read or not read.
        markFor.let { m ->
            dev.asfakul.yumeiro.ui.components.MarkProgressSheet(
                title = m?.name, done = m != null && entry?.readChapters?.contains(m.path) == true, reading = true,
                canMarkEarlier = m != null && d.chapters.indexOf(m) > 0,
                onMark = { on -> m?.let { c -> scope.launch(Dispatchers.IO) { NovelLibrary.markRead(context, item, listOf(c.path), on) } } },
                onMarkUpToHere = { m?.let { c -> val i = d.chapters.indexOf(c); if (i >= 0) { val up = d.chapters.take(i + 1).map { it.path }; scope.launch(Dispatchers.IO) { NovelLibrary.markRead(context, item, up, true) } } } },
                onDismiss = { markFor = null },
            )
        }
        Box(Modifier.fillMaxSize()) {
        // forkbycarl CACHE-ALL: pull down to ask the site again (the kept page shows until then).
        androidx.compose.material3.pulltorefresh.PullToRefreshBox(isRefreshing = pulling, onRefresh = { pulling = true; attempt++ }, modifier = Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().testTag("novel_chapters"), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 96.dp)) {
            item("head") {
                // forkbycarl: the same header and action row as the manga page.
                val imageHeaders = remember(d.pluginId) { dev.asfakul.yumeiro.sources.novel.NovelImageHeaders.of(d.pluginId) }
                var coverPreview by remember(pluginId, path) { mutableStateOf(false) }
                dev.asfakul.yumeiro.ui.screens.online.ArtworkPreviewDialog(coverPreview, onDismiss = { coverPreview = false }, onEdit = { artSheet = true }) { modifier ->
                    dev.asfakul.yumeiro.ui.screens.online.PosterImage(
                        myCover, imageHeaders, modifier,
                        fallbackIcon = Icons.AutoMirrored.Filled.MenuBook,
                        contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                    )
                }
                dev.asfakul.yumeiro.fork.TitleHeader(
                    imageHeaders, myCover, d.name, d.author, d.status, sourcePlugin?.name,
                    banner = myBanner,
                    onCoverClick = { coverPreview = true },
                    poster = {
                        dev.asfakul.yumeiro.ui.screens.online.PosterImage(
                            myCover, imageHeaders, Modifier.fillMaxSize(), titleKey = artKey,
                            fallbackIcon = Icons.AutoMirrored.Filled.MenuBook,
                        )
                    },
                    details = {
                        dev.asfakul.yumeiro.fork.ReadingCatalogueScore(d.name, novel = true, revision = attempt, description = d.summary.orEmpty(), url = path)
                        val local = remember(d) {
                            dev.asfakul.yumeiro.online.meta.MangaFacts.local(d.genres.orEmpty(), d.summary.orEmpty(), "Novel", d.name)
                        }
                        dev.asfakul.yumeiro.online.meta.AgeRating.from(local.age)?.let {
                            dev.asfakul.yumeiro.ui.screens.video.ViewerAdvisory(it, local.warnings)
                        }
                        val count = d.chapters.size.takeIf { it > 0 }?.let {
                            stringResource(R.string.chapters_2, it) + if (d.totalPages > morePage) "+" else ""
                        }
                        dev.asfakul.yumeiro.fork.TitleMetadataChips(
                            dev.asfakul.yumeiro.fork.titleSourceMetadata(sourcePlugin?.formatLabel, sourcePlugin?.language, count),
                        )
                    },
                )
                var askSave by remember { mutableStateOf(false) }
                if (askSave) dev.asfakul.yumeiro.ui.screens.library.SaveCategoryPrompt(
                    dev.asfakul.yumeiro.library.LibraryCategories.Domain.NOVEL, item.name,
                    dev.asfakul.yumeiro.ui.screens.library.novelCategoryKey(item.pluginId, item.path),
                ) { askSave = false }
                dev.asfakul.yumeiro.fork.MangaActionRow(
                    saved = entry?.saved == true,
                    onToggleSaved = { val on = entry?.saved != true; askSave = on; scope.launch(Dispatchers.IO) {
                        NovelLibrary.setSaved(context, item, on)
                        // forkbycarl: the chapters on screen are the starting point of the next update (Mihon / Chimahon).
                        if (on && d.chapters.isNotEmpty()) dev.asfakul.yumeiro.fork.UpdateBaseline.remember(
                            context, dev.asfakul.yumeiro.fork.UpdateBaseline.NOVEL, NovelLibrary.key(item.pluginId, item.path),
                            dev.asfakul.yumeiro.fork.UpdateBaseline.record(d.chapters.map { it.path }, listName = "paths"),
                        )
                    } },
                    nextText = "Sin datos",
                    onNext = { dev.asfakul.yumeiro.ui.components.AppMessages.success(context, "Las fuentes de novelas no dan fechas para calcularlo") },
                    onWeb = webUrl?.let { w -> { dev.asfakul.yumeiro.fork.WebOpen.open(context, w) } },
                ) { dev.asfakul.yumeiro.ui.screens.tracking.TrackButton(dev.asfakul.yumeiro.tracking.mal.MalTrack.novelKey(pluginId, path), item.name, manga = true, novel = true) }
                d.summary?.takeIf { it.isNotBlank() }?.let {
                    dev.asfakul.yumeiro.fork.TitleSynopsis(artKey, it, Modifier.padding(top = 8.dp))
                }
                val genres = dev.asfakul.yumeiro.ui.components.rememberCleanGenres(d.genres)
                if (genres.isNotEmpty()) dev.asfakul.yumeiro.fork.MangaGenreChips(genres.distinct(), null)
                dev.asfakul.yumeiro.fork.TitleExtras(artKey) {
                    dev.asfakul.yumeiro.ui.components.TitleNoteCard(artKey)
                    dev.asfakul.yumeiro.ui.screens.intel.TasteRateButton(tasteRef, Modifier.padding(top = 10.dp))
                    dev.asfakul.yumeiro.ui.screens.online.InterestEntry(
                        dev.asfakul.yumeiro.ui.screens.online.InterestTarget(dev.asfakul.yumeiro.intel.Interest.Kind.NOVEL, dev.asfakul.yumeiro.intel.TasteRefs.novelKey(pluginId, path), item.name, d?.genres.orEmpty(), tasteRef),
                        "novel_detail_interest", Modifier.padding(top = 8.dp),
                    )
                    dev.asfakul.yumeiro.ui.screens.intel.SimilarByStory(tasteRef, Modifier.padding(top = 8.dp))
                }
                if (richTabs.size > 1) dev.asfakul.yumeiro.ui.screens.details.RichTabRow(richTabs, richTab, dev.asfakul.yumeiro.meta.MediaDetails.Kind.NOVEL) { richTabId = it.id }
                if (onChapters) dev.asfakul.yumeiro.fork.ChapterHeader(
                    title = stringResource(R.string.chapters),
                    actions = {
                        TextButton(onClick = { newestFirst = !newestFirst }, modifier = Modifier.testTag("novel_order")) { Text(if (newestFirst) "Newest first" else "First first", color = TextSecondary) }
                    },
                    chips = {
                        dev.asfakul.yumeiro.ui.screens.online.OnlineChip("No leídos", onlyUnread, onClick = { onlyUnread = !onlyUnread }, modifier = Modifier.testTag("novel_filter_unread"))
                        if (savedPaths.isNotEmpty()) dev.asfakul.yumeiro.ui.screens.online.OnlineChip(
                            stringResource(R.string.ym_downloaded) + " · " + d.chapters.count { it.path in savedPaths }, savedOnly,
                            onClick = { onlySaved = !onlySaved }, modifier = Modifier.testTag("novel_filter_downloaded"),
                        )
                    },
                )
            }
            if (!onChapters) rich?.let {
                val progress = dev.asfakul.yumeiro.ui.screens.details.RichDetails.Progress(entry?.readChapters?.size ?: 0, it.chapters ?: d.chapters.size.takeIf { n -> n > 0 && d.totalPages <= morePage }, dev.asfakul.yumeiro.ui.screens.details.RichDetails.Measure.CHAPTER)
                tabItems(tabSwitch) { richTabItems(richTab, it, progress, showSynopsis = d.summary.isNullOrBlank(), onOpen = openRecNovel) }
            }
            if (onChapters && d.chapters.isEmpty()) item("none") { Text(stringResource(R.string.this_source_listed_no_chapters), color = TextTertiary, modifier = Modifier.padding(vertical = 12.dp)) }
            if (onChapters) tabItems(tabSwitch) { items(if (onlyUnread) chapters.filter { entry?.readChapters?.contains(it.path) != true } else chapters, key = { it.path }) { ch ->
                val current = entry?.chapterPath == ch.path
                val read = entry?.readChapters?.contains(ch.path) == true
                dev.asfakul.yumeiro.fork.MangaChapterLine(
                    name = ch.name, read = read,
                    meta = listOfNotNull(ch.released?.take(16), if (current) "Continuar aquí" else null).joinToString(" • "),
                    onClick = { openChapter(item, ch) }, onLongClick = { markFor = ch },
                    thumb = { dev.asfakul.yumeiro.ui.screens.online.PosterImage(myCover, dev.asfakul.yumeiro.sources.novel.NovelImageHeaders.of(d.pluginId), Modifier.fillMaxSize(), fallbackIcon = Icons.AutoMirrored.Filled.MenuBook) },
                ) {
                    // r39 item 31: save this chapter / waiting (tap to stop) / saved (tap to remove).
                    val waitingCh = NovelOffline.chapterKey(pluginId, ch.path) in saving
                    val isSaved = ch.path in savedPaths
                    IconButton(onClick = {
                        when {
                            waitingCh -> NovelOffline.cancel(pluginId, listOf(ch))
                            isSaved -> scope.launch(Dispatchers.IO) { NovelOffline.delete(context, pluginId, path, ch.path) }
                            else -> NovelOffline.enqueue(context, d, listOf(ch)) { e ->
                                if (e == null) dev.asfakul.yumeiro.ui.components.AppMessages.success(context, tr(R.string.saved_for_offline_reading, "Saved for offline reading"))
                                else if (e !is CancellationException) dev.asfakul.yumeiro.ui.components.AppMessages.error(context, tr(R.string.rd_failed, "Couldn't save a chapter: %1\$s", e.message ?: ""))
                            }
                        }
                    }, modifier = Modifier.size(40.dp).testTag("novel_offline_${ch.path.hashCode()}")) {
                        when {
                            waitingCh -> CircularProgressIndicator(color = SpotifyGreen, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                            isSaved -> Icon(Icons.Default.DownloadDone, stringResource(R.string.saved_on_this_device_tap_to), tint = SpotifyGreen, modifier = Modifier.size(20.dp))
                            else -> Icon(Icons.Default.Download, stringResource(R.string.save_for_offline_reading), tint = TextTertiary, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            } }
            if (onChapters && d.totalPages > morePage) item("more") {
                TextButton(onClick = {
                    if (loadingMore) return@TextButton
                    loadingMore = true
                    scope.launch {
                        runCatching { NovelSources.chapterPage(context, pluginId, path, morePage + 1) }
                            .onSuccess { more ->
                                val merged = (d.chapters + more.filter { m -> d.chapters.none { it.path == m.path } })
                                details = d.copy(chapters = merged).also(NovelSources::rememberDetails); morePage++
                            }.onFailure { error = it.message }
                        loadingMore = false
                    }
                }, modifier = Modifier.fillMaxWidth().testTag("novel_more_chapters")) { Text(if (loadingMore) "Loading…" else "Load more chapters (${morePage}/${d.totalPages})", color = SpotifyGreen) }
            }
        }
        }
        val resume = entry?.chapterPath?.let { p -> d.chapters.firstOrNull { it.path == p } }
        (resume ?: d.chapters.firstOrNull())?.let { start ->
            androidx.compose.material3.ExtendedFloatingActionButton(
                onClick = { openChapter(item, start) }, containerColor = SpotifyGreen, contentColor = OnAccent, shape = yuRound(18),
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp).testTag("novel_read"),
            ) {
                Icon(Icons.Default.PlayArrow, null)
                Spacer(Modifier.width(8.dp))
                Text(if (resume != null) "Continuar" else tr(R.string.start_reading, "Start reading"), maxLines = 1)
            }
        }
        }
    }
}

/** The reader: the chapter's text, sized and spaced for reading, translated on request, position kept. */
@OptIn(FlowPreview::class)
@Composable
fun NovelReaderScreen(pluginId: String, path: String, name: String, chapterPath: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val hostView = androidx.compose.ui.platform.LocalView.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    var savedCover by remember(pluginId, path) { mutableStateOf(NovelLibrary.get(pluginId, path)?.cover) }
    var details by remember { mutableStateOf(NovelSources.cachedDetails(pluginId, path)) }
    var current by rememberSaveable { mutableStateOf(chapterPath) }
    var paras by remember { mutableStateOf<List<NovelText.Para>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    // R29 item 3: the reader's look and controls (text size, page colour, font, spacing, keys, read aloud …).
    var st by remember { mutableStateOf(NovelReaderPrefs.load(context)) }
    fun update(s: NovelReaderPrefs.Settings) { st = s; NovelReaderPrefs.save(context, s) }
    var showSize by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var showChapters by remember { mutableStateOf(false) }
    var translated by remember { mutableStateOf<List<String>?>(null) }
    var translating by remember { mutableStateOf(false) }
    var tlOn by remember { mutableStateOf(false) }
    var tlNote by remember { mutableStateOf<String?>(null) }
    var tlDst by remember { mutableStateOf(MangaTranslate.settings(context).dst) }
    var tlEngine by remember { mutableStateOf(MangaTranslate.settings(context).engine) }
    /** #109 item 2: the translation on screen is saved on the phone; [tlRedo] asks for a fresh one. */
    var tlSaved by remember { mutableStateOf(false) }
    var tlRedo by remember { mutableIntStateOf(0) }
    val list = rememberLazyListState()
    val surface = remember { androidx.compose.ui.focus.FocusRequester() }
    val nextButton = remember { androidx.compose.ui.focus.FocusRequester() }
    var surfaceFocused by remember { mutableStateOf(false) }

    LaunchedEffect(pluginId, path) {
        withContext(Dispatchers.IO) { NovelSources.ensureLoaded(context); NovelLibrary.ensureLoaded(context) }
        savedCover = NovelLibrary.get(pluginId, path)?.cover
        if (details == null) details = runCatching { NovelSources.details(context, pluginId, path) }.getOrNull()
            ?: withContext(Dispatchers.IO) { NovelOffline.details(context, pluginId, path) } // r39 item 31: offline
    }
    val artKey = dev.asfakul.yumeiro.library.TitleArt.novelKey(pluginId, path)
    val cover = details?.cover?.takeIf { it.isNotBlank() } ?: savedCover
    val poster = dev.asfakul.yumeiro.ui.components.rememberTitleArt(artKey, banner = false, fallback = cover)
    dev.asfakul.yumeiro.ui.theme.PosterTheme.Report(poster)
    val chapters = details?.chapters.orEmpty()
    val index = chapters.indexOfFirst { it.path == current }
    val chapter = chapters.getOrNull(index) ?: NovelChapter(name, current, null, null)
    val item = NovelItem(pluginId, details?.name ?: name, path, cover)
    // r76 DRP: "Reading — <title>" on Discord (no-op unless turned on); clears when the reader closes.
    LaunchedEffect(current, chapter.name, item.name) { dev.asfakul.yumeiro.discord.DiscordPresence.reading(item.name, chapter.name) }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { dev.asfakul.yumeiro.discord.DiscordPresence.clear("reader") } }
    // The chapter loads before the novel's details may arrive: progress always uses the latest of both.
    val where by rememberUpdatedState(Triple(item, chapter, index))
    // B20: the last chapter completes the novel, known only when the whole chapter list is loaded (one page).
    val chapterCount by rememberUpdatedState(if ((details?.totalPages ?: 1) <= 1) chapters.size else 0)

    var spot by remember { mutableFloatStateOf(0f) }
    // The spot when the text layout was changed (taken at the tap, before the paragraphs change height).
    var resizeSpot by remember { mutableStateOf<Float?>(null) }
    fun relayout(s: NovelReaderPrefs.Settings) { resizeSpot = resizeSpot ?: spot; update(s) }
    // The chapter whose saved spot is back on screen; nothing is saved before (it used to write the top first).
    var restoredFor by remember { mutableStateOf<String?>(null) }

    // ---- Read aloud and auto-scroll (R29 item 3) ----
    var speech by remember { mutableStateOf<NovelSpeech?>(null) }
    var ttsOn by remember { mutableStateOf(false) }       // the read-aloud bar is shown
    var ttsPlaying by remember { mutableStateOf(false) }
    var ttsAt by remember { mutableIntStateOf(-1) }       // paragraph being read
    var ttsWaiting by remember { mutableStateOf(false) }  // play asked before the engine was up
    var ttsNextChapter by remember { mutableStateOf(false) } // go on from the top of the chapter that loads next
    var autoOn by remember { mutableStateOf(false) }
    fun shownTexts(): List<String> = paras.orEmpty().mapIndexed { i, p -> translated?.getOrNull(i)?.takeIf { it.isNotBlank() } ?: p.text }
    fun speakLang(): String? = if (translated != null) tlDst else NovelSources.plugin(pluginId)?.languageCode
    fun firstVisiblePara(): Int = (list.firstVisibleItemIndex - 1).coerceIn(0, (paras?.size ?: 1) - 1)
    fun startSpeaking(from: Int) {
        val sp = speech ?: return
        if (!sp.isReady) { ttsWaiting = true; return }
        ttsPlaying = sp.speak(shownTexts(), from.coerceAtLeast(0), st.ttsRate, speakLang())
        if (ttsPlaying) ttsAt = from
    }
    val onSpeech by rememberUpdatedState<(NovelSpeech.Event) -> Unit> { ev ->
        when (ev) {
            is NovelSpeech.Event.Ready -> if (!ev.ok) {
                tlNote = tr(R.string.novel_no_tts_engine, "There is no text-to-speech engine on this device. Install one in the phone's settings.")
                ttsOn = false; ttsPlaying = false; ttsWaiting = false
            } else if (ttsWaiting) { ttsWaiting = false; startSpeaking(if (ttsAt >= 0) ttsAt else firstVisiblePara()) }
            is NovelSpeech.Event.Speaking -> {
                ttsAt = ev.index
                val row = ev.index + 1
                if (list.layoutInfo.visibleItemsInfo.none { it.index == row && it.offset >= 0 }) scope.launch { runCatching { list.animateScrollToItem(row) } }
            }
            NovelSpeech.Event.Finished -> {
                ttsPlaying = false
                val (_, _, ix) = where
                if (st.ttsContinue && ix >= 0 && ix < chapters.size - 1) { ttsNextChapter = true; current = chapters[ix + 1].path }
                else { ttsAt = -1 }
            }
            is NovelSpeech.Event.Failed -> { ttsPlaying = false; tlNote = tr(R.string.novel_tts_failed, "Read aloud stopped: %1\$s", ev.message) }
        }
    }
    fun ttsStart() {
        autoOn = false
        ttsOn = true
        if (speech == null) speech = NovelSpeech(context) { onSpeech(it) }
        startSpeaking(if (ttsAt >= 0) ttsAt else firstVisiblePara())
    }
    fun ttsPause() { speech?.stop(); ttsPlaying = false; ttsWaiting = false }
    fun ttsStop() { speech?.stop(); ttsPlaying = false; ttsWaiting = false; ttsOn = false; ttsAt = -1; ttsNextChapter = false }
    DisposableEffect(Unit) { onDispose { speech?.shutdown() } }

    LaunchedEffect(current, attempt) {
        paras = null; error = null; translated = null; tlNote = null; restoredFor = null
        if (!ttsNextChapter) { speech?.stop(); ttsPlaying = false; ttsAt = -1 }
        try {
            // The next chapter is often already here (fetched while the previous one was read).
            // r39 item 31: a chapter saved on the phone reads from disk (no network, works with the source removed).
            val html = NovelChapterCache.get(pluginId, current)
                ?: withContext(Dispatchers.IO) { NovelOffline.read(context, pluginId, path, current) }
                ?: NovelSources.chapterHtml(context, pluginId, current).also { NovelChapterCache.put(pluginId, current, it) }
            val ps = withContext(Dispatchers.Default) { NovelText.paragraphs(html) }
            if (ps.isEmpty()) error("This chapter has no text")
            paras = ps
            withContext(Dispatchers.IO) { NovelLibrary.ensureLoaded(context) }
            val saved = NovelLibrary.get(pluginId, path)
            // Group X (B5): back to the exact line: the paragraph and how far into it (a long paragraph re-opened at
            // its first line before, and the spot was then rewritten without the part inside the paragraph).
            val (at, inPara) = if (saved?.chapterPath == current && !ttsNextChapter) ReadingSpot.decode(saved.position, ps.size) else (0 to 0f)
            NovelSpot.restore(list, at, inPara)
            spot = if (saved?.chapterPath == current && !ttsNextChapter) saved.position.coerceIn(0f, 1f) else 0f
            restoredFor = current
            if (ttsNextChapter) { ttsNextChapter = false; if (!tlOn) { ttsAt = 0; startSpeaking(0) } }
            runCatching { if (!surfaceFocused) surface.requestFocus() }
        } catch (e: CancellationException) { throw e } catch (e: Exception) { ttsNextChapter = false; error = e.message ?: tr(R.string.couldnt_load_this_chapter, "Couldn't load this chapter") }
    }
    // Fetch the next chapter's text while this one is read, so Next (or read aloud going on) opens at once.
    LaunchedEffect(paras, index) {
        if (paras == null || index < 0) return@LaunchedEffect
        val next = chapters.getOrNull(index + 1) ?: return@LaunchedEffect
        if (NovelChapterCache.get(pluginId, next.path) != null) return@LaunchedEffect
        if (withContext(Dispatchers.IO) { NovelOffline.read(context, pluginId, path, next.path) } != null) return@LaunchedEffect
        kotlinx.coroutines.delay(1_500)
        runCatching { NovelSources.chapterHtml(context, pluginId, next.path) }.getOrNull()?.let { NovelChapterCache.put(pluginId, next.path, it) }
    }
    // The spot follows the reading (also while the text grows or shrinks), saved 0.5 s after the list settles.
    LaunchedEffect(current, paras, restoredFor) {
        val ps = paras ?: return@LaunchedEffect
        if (restoredFor != current) return@LaunchedEffect
        snapshotFlow { NovelSpot.read(list, ps.size) }.collect { spot = it }
    }
    LaunchedEffect(current, restoredFor) {
        if (restoredFor != current) return@LaunchedEffect
        snapshotFlow { spot }.debounce(500).collect { s ->
            val (it0, ch0, ix0) = where
            withContext(Dispatchers.IO) { NovelLibrary.progress(context, it0, ch0, ix0, s, total = chapterCount) }
        }
    }
    // A new text layout keeps the same line at the top (the paragraphs change height; the share into one does not).
    LaunchedEffect(st.size, st.lineHeight, st.margin, st.font) {
        val keep = resizeSpot ?: return@LaunchedEffect
        val ps = paras
        if (ps == null || restoredFor != current) { resizeSpot = null; return@LaunchedEffect }
        restoredFor = null
        val (at, inPara) = ReadingSpot.decode(keep, ps.size)
        NovelSpot.restore(list, at, inPara)
        spot = keep; resizeSpot = null; restoredFor = current
    }
    // Leaving the chapter or the app keeps the very last spot (the 0.5 s save could still be waiting).
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val keep = {
            if (restoredFor == current && paras != null) {
                val (it0, ch0, ix0) = where; val s = spot
                ReadingSaves.scope.launch { NovelLibrary.progress(context, it0, ch0, ix0, s, total = chapterCount) }
            }
        }
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_STOP) keep() }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs); keep() }
    }
    // #109 item 2: a chapter translated before opens translated (from the phone, no network).
    LaunchedEffect(paras, tlDst) {
        if (paras != null && !tlOn && withContext(Dispatchers.IO) { NovelTranslations.has(context, NovelTranslations.Key(pluginId, current, tlDst)) }) tlOn = true
    }
    LaunchedEffect(tlOn, paras, tlDst, tlRedo) {
        val ps = paras ?: return@LaunchedEffect
        tlSaved = false
        if (!tlOn) { translated = null; return@LaunchedEffect }
        val originals = ps.map { it.text }
        val kept = withContext(Dispatchers.IO) { NovelTranslations.load(context, NovelTranslations.Key(pluginId, current, tlDst), originals) }
        if (kept != null) { translated = kept; tlSaved = true; tlNote = null; return@LaunchedEffect }
        val s = MangaTranslate.settings(context)
        // ML Kit's terms exclude TVs; an online engine (#109 item 1: Google Translate) works there too.
        if (s.engine == MangaTlEngineKind.MLKIT && !MangaTranslate.allowedOn(context)) { tlNote = tr(R.string.translation_isnt_available_on_this_device, "Translation isn't available on this device"); tlOn = false; return@LaunchedEffect }
        val from = NovelSources.plugin(pluginId)?.languageCode ?: MangaTlPlan.detect(ps.take(20).joinToString(" ") { it.text })
        if (from == s.dst) { tlNote = tr(R.string.this_chapter_is_already_in_your, "This chapter is already in your language"); tlOn = false; return@LaunchedEffect }
        translating = true; tlNote = null
        try {
            val out = ArrayList<String>(ps.size)
            for (chunk in ps.chunked(40)) {
                out += MangaTranslate.texts(context, chunk.map { it.text }, from, s)
                translated = out.toList() + ps.drop(out.size).map { it.text }
            }
            if (out.all { it.isBlank() }) { tlNote = tr(R.string.translation_failed_check_the_language_pack, "Translation failed. Check the language pack in Manga translation settings."); translated = null; tlOn = false } else if (NovelTranslations.complete(originals, out)) {
                val chapterAt = current
                tlSaved = withContext(Dispatchers.IO) { NovelTranslations.save(context, NovelTranslations.Key(pluginId, chapterAt, s.dst), originals, out) }
            }
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            tlNote = tr(R.string.novel_translation_failed, "Translation failed: %1\$s", e.message ?: "error"); translated = null; tlOn = false
        }
        translating = false
    }
    // r53 item 16: hold the reader in portrait or landscape while it is open.
    dev.asfakul.yumeiro.ui.components.HoldReaderRotation(st.rotation)
    DisposableEffect(st.keepScreenOn) {
        hostView.keepScreenOn = st.keepScreenOn
        onDispose { hostView.keepScreenOn = false }
    }
    // Auto-scroll: moves the text at the chosen speed; a finger on the text pauses it, the end of the chapter stops it.
    val dragged by list.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(autoOn, st.autoSpeed, paras) {
        if (!autoOn || paras == null) return@LaunchedEffect
        val pxPerSec = with(density) { NovelReaderPrefs.autoDpPerSecond(st.autoSpeed).dp.toPx() }
        var last = 0L
        while (autoOn) {
            val now = androidx.compose.runtime.withFrameNanos { it }
            val dt = if (last == 0L) 0f else (now - last) / 1_000_000_000f
            last = now
            if (dragged) continue
            if (!list.canScrollForward) { autoOn = false; break }
            if (dt > 0f) list.scrollBy(pxPerSec * dt.coerceAtMost(0.1f))
        }
    }

    fun go(to: Int) { chapters.getOrNull(to)?.let { current = it.path } }
    fun page(dir: Int) {
        if (dir > 0 && !list.canScrollForward) { runCatching { nextButton.requestFocus() }; return }
        val h = list.layoutInfo.viewportSize.height.toFloat()
        scope.launch { list.animateScrollBy(dir * h * 0.85f) }
    }
    val theme = st.theme
    val palette = dev.asfakul.yumeiro.ui.theme.LocalMtPalette.current
    val bg = if (theme == NovelReaderPrefs.Theme.APP) palette.background else androidx.compose.ui.graphics.Color(theme.bg)
    val fg = if (theme == NovelReaderPrefs.Theme.APP) palette.textPrimary else androidx.compose.ui.graphics.Color(theme.fg)
    val highlight = remember(bg, fg, palette.accent) {
        val tint = androidx.compose.ui.graphics.lerp(bg, palette.accent, 0.16f)
        if (dev.asfakul.yumeiro.ui.theme.InkOn.contrast(fg, tint) >= 4.5) tint else bg
    }
    val secondary = remember(bg, fg, highlight) {
        val ink = androidx.compose.ui.graphics.lerp(bg, fg, 0.75f)
        if (dev.asfakul.yumeiro.ui.theme.InkOn.contrast(ink, bg) >= 4.5 &&
            dev.asfakul.yumeiro.ui.theme.InkOn.contrast(ink, highlight) >= 4.5
        ) ink else fg
    }
    val family = when (st.font) {
        NovelReaderPrefs.Font.SANS -> androidx.compose.ui.text.font.FontFamily.SansSerif
        NovelReaderPrefs.Font.SERIF -> androidx.compose.ui.text.font.FontFamily.Serif
        NovelReaderPrefs.Font.MONO -> androidx.compose.ui.text.font.FontFamily.Monospace
    }
    val size = st.size
    val webUrl = remember(current) { NovelSources.webUrl(context, pluginId, current) }
    fun openWeb() { webUrl?.let { url -> dev.asfakul.yumeiro.fork.WebOpen.open(context, url) } }

    Column(Modifier.fillMaxSize().testTag("novel_reader")) {
        val progress = if (paras != null) " · ${NovelReaderPrefs.percent(spot)}%" else ""
        SubPageHeader(title = chapter.name, onBack = onBack, subtitle = (details?.name ?: name) + (if (index >= 0) " · ${index + 1}/${chapters.size}" else "") + progress) {
            IconButton(onClick = { showSize = !showSize }, modifier = Modifier.testTag("novel_text_size")) { Icon(Icons.Default.FormatSize, stringResource(R.string.text_size), tint = if (showSize) SpotifyGreen else TextPrimary) }
            IconButton(onClick = { tlOn = !tlOn }, modifier = Modifier.testTag("novel_translate")) {
                Icon(Icons.Default.Translate, if (tlOn) tr(R.string.novel_show_original, "Show original") else tr(R.string.translate, "Translate"), tint = if (tlOn) SpotifyGreen else TextPrimary)
            }
            Box {
                IconButton(onClick = { menu = true }, modifier = Modifier.testTag("novel_more")) { Icon(Icons.Default.MoreVert, tr(R.string.more_options, "More options"), tint = TextPrimary) }
                dev.asfakul.yumeiro.ui.components.YuMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    dev.asfakul.yumeiro.ui.components.YuMenuItem(text = { Text(tr(R.string.novel_read_aloud, "Read aloud")) }, leadingIcon = { Icon(Icons.Default.RecordVoiceOver, null) },
                        onClick = { menu = false; ttsStart() }, modifier = Modifier.testTag("novel_menu_tts"))
                    dev.asfakul.yumeiro.ui.components.YuMenuItem(text = { Text(tr(R.string.novel_auto_scroll, "Auto-scroll")) }, leadingIcon = { Icon(Icons.Default.UnfoldMore, null) },
                        onClick = { menu = false; ttsStop(); autoOn = true }, modifier = Modifier.testTag("novel_menu_autoscroll"))
                    if (chapters.isNotEmpty()) dev.asfakul.yumeiro.ui.components.YuMenuItem(text = { Text(tr(R.string.chapters, "Chapters")) }, leadingIcon = { Icon(Icons.Default.FormatListNumbered, null) },
                        onClick = { menu = false; showChapters = true }, modifier = Modifier.testTag("novel_menu_chapters"))
                    if (tlSaved) dev.asfakul.yumeiro.ui.components.YuMenuItem(text = { Text(tr(R.string.novel_translate_again, "Translate again")) }, leadingIcon = { Icon(Icons.Default.Translate, null) },
                        onClick = {
                            menu = false; NovelTranslations.delete(context, NovelTranslations.Key(pluginId, current, tlDst)); tlOn = true; tlRedo++
                        }, modifier = Modifier.testTag("novel_menu_tl_again"))
                    if (tlSaved) dev.asfakul.yumeiro.ui.components.YuMenuItem(text = { Text(tr(R.string.novel_delete_translation, "Delete saved translation")) }, leadingIcon = { Icon(Icons.Default.Delete, null) },
                        onClick = {
                            menu = false; NovelTranslations.delete(context, NovelTranslations.Key(pluginId, current, tlDst)); tlOn = false; tlSaved = false
                        }, modifier = Modifier.testTag("novel_menu_tl_delete"))
                    if (webUrl != null) dev.asfakul.yumeiro.ui.components.YuMenuItem(text = { Text(tr(R.string.open_in_browser, "Open in browser")) }, leadingIcon = { Icon(Icons.Default.OpenInBrowser, null) },
                        onClick = { menu = false; openWeb() }, modifier = Modifier.testTag("novel_menu_browser"))
                }
            }
        }
        val advisory = remember(details, name) {
            dev.asfakul.yumeiro.online.meta.MangaFacts.local(details?.genres.orEmpty(), details?.summary.orEmpty(), "Novel", details?.name ?: name)
        }
        val rating = dev.asfakul.yumeiro.online.meta.AgeRating.from(advisory.age)
        var noticeFinished by rememberSaveable(current) { mutableStateOf(false) }
        LaunchedEffect(current, rating) {
            if (rating == null || noticeFinished) return@LaunchedEffect
            kotlinx.coroutines.delay(dev.asfakul.yumeiro.cache.DataCache.Settings.duration(
                dev.asfakul.yumeiro.cache.DataCache.Settings.Notice.MANGA) * 1000L)
            noticeFinished = true
        }
        if (!noticeFinished && rating != null) {
            dev.asfakul.yumeiro.ui.screens.video.ViewerAdvisory(rating, advisory.warnings)
        }
        if (showSize) NovelReaderPanel(st, tlDst, tlEngine,
            onSize = { relayout(st.copy(size = it.coerceIn(NovelReaderPrefs.MIN_SIZE, NovelReaderPrefs.MAX_SIZE))) },
            onLayout = { relayout(it) }, onChange = { update(it) },
            onTarget = { code -> MangaTranslate.save(context, MangaTranslate.settings(context).copy(dst = code)); tlDst = code },
            onEngine = { e -> MangaTranslate.save(context, MangaTranslate.settings(context).copy(engine = e)); tlEngine = e },
            onDone = { showSize = false })
        if (translating) LinearProgressIndicator(Modifier.fillMaxWidth(), color = SpotifyGreen)
        tlNote?.let { Text(it, color = TextSecondary, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).testTag("novel_tl_note")) }
        val ps = paras
        Box(Modifier.weight(1f).fillMaxWidth().background(bg)
            .onFocusChanged { surfaceFocused = it.isFocused }
            .onKeyEvent { e ->
                // Keys scroll the text only while the text has focus: on a button, the remote moves between buttons.
                if (!surfaceFocused || ps == null) return@onKeyEvent false
                val dir = NovelReaderPrefs.key(e.nativeKeyEvent.keyCode, st.volumeKeys) ?: return@onKeyEvent false
                if (e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown) page(dir)
                true
            }
            .focusRequester(surface).focusable()
            .then(if (st.tapToScroll) Modifier.pointerInput(Unit) {
                detectTapGestures { o -> NovelReaderPrefs.tap(o.y, this.size.height.toFloat(), true).takeIf { it != 0 }?.let { page(it) } }
            } else Modifier)) {
            // Carried r32 item 22: swipe left for the next chapter, right for the previous one.
            val prevName = chapters.getOrNull(index - 1)?.takeIf { index > 0 }?.name
            val nextName = chapters.getOrNull(index + 1)?.takeIf { index >= 0 }?.name
            val prevLabel = prevName?.let { stringResource(R.string.previous_chapter) + " · " + it }
            val nextLabel = nextName?.let { stringResource(R.string.next_chapter) + " · " + it }
            dev.asfakul.yumeiro.ui.components.ChapterSwipeBox(prevLabel, nextLabel, onPrev = { go(index - 1) }, onNext = { go(index + 1) },
                modifier = Modifier.fillMaxSize().testTag("novel_swipe"), blocked = { ps == null }) {
            when {
                error != null -> NovelError(pluginId, tr(R.string.couldnt_load_this_chapter, "Couldn't load this chapter"), error!!, "novel_reader_error", onRetry = { attempt++ },
                    secondary = webUrl?.let { tr(R.string.open_in_browser, "Open in browser") to { openWeb() } })
                ps == null -> dev.asfakul.yumeiro.ui.components.TextPageSkeleton(Modifier.padding(horizontal = st.margin.dp))
                else -> LazyColumn(Modifier.fillMaxSize().testTag("novel_text"), state = list, contentPadding = PaddingValues(start = st.margin.dp, end = st.margin.dp, bottom = if (ttsOn || autoOn) 96.dp else 32.dp)) {
                    item("top") { Spacer(Modifier.height(4.dp)) }
                    itemsIndexed(ps, key = { i, _ -> "$current#$i" }) { i, para ->
                        val tl = translated?.getOrNull(i)?.takeIf { it.isNotBlank() }
                        val text = tl ?: para.text
                        val reading = ttsOn && i == ttsAt
                        Column(Modifier.fillMaxWidth().then(if (reading) Modifier.background(highlight, yuRound(6)).testTag("novel_tts_para") else Modifier)
                            .then(if (ttsOn) Modifier.clickable { ttsAt = i; if (ttsPlaying) startSpeaking(i) } else Modifier)
                            .padding(vertical = (size / 3).dp)) {
                            Text(text, color = fg, fontSize = (if (para.heading) size + 3 else size).sp, lineHeight = (size * st.lineHeight).sp, fontFamily = family,
                                textAlign = if (st.justify && !para.heading) androidx.compose.ui.text.style.TextAlign.Justify else null,
                                fontWeight = if (para.heading) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.fillMaxWidth())
                            if (st.bilingual && tl != null && tl != para.text) Text(para.text, color = secondary, fontSize = (size - 3).coerceAtLeast(12).sp,
                                lineHeight = ((size - 3) * st.lineHeight).sp, fontFamily = family, modifier = Modifier.fillMaxWidth().padding(top = 4.dp).testTag("novel_original"))
                        }
                    }
                    item("nav") {
                        Row(Modifier.fillMaxWidth().padding(top = 24.dp).navigationBarsPadding(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedButton(onClick = { go(index - 1) }, enabled = index > 0, modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("novel_prev")) {
                                Icon(Icons.Default.SkipPrevious, null, tint = fg); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.previous), color = fg)
                            }
                            Button(onClick = { go(index + 1) }, enabled = index >= 0 && index < chapters.size - 1, colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = OnAccent),
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp).focusRequester(nextButton).testTag("novel_next")) {
                                Text(stringResource(R.string.next), fontWeight = FontWeight.Bold); Spacer(Modifier.width(6.dp)); Icon(Icons.Default.SkipNext, null)
                            }
                        }
                        if (index == chapters.size - 1 && chapters.isNotEmpty()) Text(stringResource(R.string.youve_reached_the_last_chapter_this), color = secondary, fontSize = 12.sp,
                            modifier = Modifier.fillMaxWidth().padding(top = 10.dp).widthIn(max = 420.dp))
                    }
                }
            }
            }
            if (ttsOn) Row(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp).background(palette.surfaceContainerHigh, yuRound(28))
                .padding(horizontal = 6.dp).testTag("novel_tts_bar"), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { val to = (ttsAt - 1).coerceAtLeast(0); ttsAt = to; if (ttsPlaying) startSpeaking(to) }, modifier = Modifier.testTag("novel_tts_prev")) {
                    Icon(Icons.Default.SkipPrevious, tr(R.string.novel_tts_prev_para, "Previous paragraph"), tint = palette.textPrimary)
                }
                IconButton(onClick = { if (ttsPlaying || ttsWaiting) ttsPause() else ttsStart() }, modifier = Modifier.testTag("novel_tts_pause")) {
                    Icon(if (ttsPlaying || ttsWaiting) Icons.Default.Pause else Icons.Default.PlayArrow, if (ttsPlaying) tr(R.string.pause, "Pause") else tr(R.string.play, "Play"), tint = SpotifyGreen)
                }
                IconButton(onClick = { val to = (ttsAt + 1).coerceAtMost((paras?.size ?: 1) - 1); ttsAt = to; if (ttsPlaying) startSpeaking(to) }, modifier = Modifier.testTag("novel_tts_next")) {
                    Icon(Icons.Default.SkipNext, tr(R.string.novel_tts_next_para, "Next paragraph"), tint = palette.textPrimary)
                }
                Text(tr(R.string.novel_read_aloud, "Read aloud"), color = palette.textPrimary, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 6.dp))
                IconButton(onClick = { ttsStop() }, modifier = Modifier.testTag("novel_tts_stop")) { Icon(Icons.Default.Close, tr(R.string.stop, "Stop"), tint = palette.textPrimary) }
            }
            if (autoOn) Row(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp).background(palette.surfaceContainerHigh, yuRound(28))
                .padding(horizontal = 6.dp).testTag("novel_auto_bar"), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { update(st.copy(autoSpeed = (st.autoSpeed - 1).coerceAtLeast(NovelReaderPrefs.MIN_AUTO))) }, modifier = Modifier.testTag("novel_as_slower")) {
                    Icon(Icons.Default.Remove, tr(R.string.novel_slower, "Slower"), tint = palette.textPrimary)
                }
                Text(tr(R.string.novel_auto_speed, "Speed %1\$d", st.autoSpeed), color = palette.textPrimary, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 6.dp).testTag("novel_as_speed"))
                IconButton(onClick = { update(st.copy(autoSpeed = (st.autoSpeed + 1).coerceAtMost(NovelReaderPrefs.MAX_AUTO))) }, modifier = Modifier.testTag("novel_as_faster")) {
                    Icon(Icons.Default.Add, tr(R.string.novel_faster, "Faster"), tint = palette.textPrimary)
                }
                IconButton(onClick = { autoOn = false }, modifier = Modifier.testTag("novel_as_stop")) { Icon(Icons.Default.Close, tr(R.string.stop, "Stop"), tint = androidx.compose.ui.graphics.Color.White) }
            }
        }
    }
    if (showChapters) NovelChaptersSheet(chapters, index, onPick = { i -> showChapters = false; go(i) }, onDismiss = { showChapters = false })
}

@Composable
private fun NovelChip(label: String, on: Boolean, tag: String, click: () -> Unit) {
    Text(label, color = if (on) OnAccent else TextPrimary, fontSize = 13.sp, maxLines = 1,
        modifier = Modifier.padding(end = 6.dp, bottom = 6.dp).background(if (on) SpotifyGreen else androidx.compose.ui.graphics.Color.White.copy(alpha = 0.08f), yuRound(16))
            .clickable(onClick = click).padding(horizontal = 12.dp, vertical = 8.dp).testTag(tag)
            .semantics { selected = on })
}

@Composable
private fun NovelToggle(label: String, on: Boolean, tag: String, set: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { set(!on) }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = TextPrimary, fontSize = 14.sp)
        androidx.compose.material3.Switch(on, set, modifier = Modifier.testTag(tag))
    }
}

/** #109 item 1: who translates (the same choice as in the manga reader's translation settings). */
@Composable
private fun NovelEngineChips(tlEngine: MangaTlEngineKind, onEngine: (MangaTlEngineKind) -> Unit) {
    Text(tr(R.string.mtl_engine, "Translated by"), color = TextSecondary, fontSize = 12.sp)
    androidx.compose.foundation.layout.FlowRow {
        for (e in MangaTlEngineKind.entries) NovelChip(dev.asfakul.yumeiro.ui.screens.manga.engineLabel(e), tlEngine == e, "novel_tl_engine_${e.code}") { onEngine(e) }
    }
}

/** R29 item 3: the reader's "Aa" panel: text size, page colour, font, spacing, margins, keys, read aloud, translation. */
@Composable
private fun NovelReaderPanel(
    st: NovelReaderPrefs.Settings, tlDst: String, tlEngine: MangaTlEngineKind,
    onSize: (Int) -> Unit, onLayout: (NovelReaderPrefs.Settings) -> Unit, onChange: (NovelReaderPrefs.Settings) -> Unit,
    onTarget: (String) -> Unit, onEngine: (MangaTlEngineKind) -> Unit, onDone: () -> Unit,
) {
    // r53 item 16: in landscape the screen is short; the panel takes at most 40% of it (under half of the reader) so the text shows.
    val panelMax = minOf(340.dp, (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.40f).dp)
    Column(Modifier.fillMaxWidth().heightIn(max = panelMax).background(GlassFill).verticalScroll(androidx.compose.foundation.rememberScrollState())
        .padding(horizontal = 16.dp, vertical = 6.dp).testTag("novel_settings")) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { onSize(st.size - 1) }, modifier = Modifier.testTag("novel_size_down")) { Text(stringResource(R.string.a), color = TextPrimary, fontSize = 15.sp) }
            Text("${st.size}", color = TextSecondary, modifier = Modifier.padding(horizontal = 8.dp).testTag("novel_size_value"))
            TextButton(onClick = { onSize(st.size + 1) }, modifier = Modifier.testTag("novel_size_up")) { Text(stringResource(R.string.a_2), color = TextPrimary, fontSize = 19.sp) }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onDone, modifier = Modifier.testTag("novel_settings_done")) { Text(stringResource(R.string.done), color = SpotifyGreen) }
        }
        Text(tr(R.string.novel_page_colour, "Page colour"), color = TextSecondary, fontSize = 12.sp)
        androidx.compose.foundation.layout.FlowRow {
            for (t in NovelReaderPrefs.Theme.entries) {
                val label = when (t) {
                    NovelReaderPrefs.Theme.APP -> tr(R.string.novel_theme_app, "App")
                    NovelReaderPrefs.Theme.BLACK -> tr(R.string.reader_bg_black, "Black")
                    NovelReaderPrefs.Theme.SEPIA -> tr(R.string.novel_theme_sepia, "Sepia")
                    NovelReaderPrefs.Theme.PAPER -> tr(R.string.novel_theme_paper, "Paper")
                    NovelReaderPrefs.Theme.NIGHT -> tr(R.string.novel_theme_night, "Night blue")
                }
                NovelChip(label, st.theme == t, "novel_theme_${t.key}") { onChange(st.copy(theme = t)) }
            }
        }
        Text(tr(R.string.novel_font, "Font"), color = TextSecondary, fontSize = 12.sp)
        androidx.compose.foundation.layout.FlowRow {
            for (f in NovelReaderPrefs.Font.entries) {
                val label = when (f) {
                    NovelReaderPrefs.Font.SANS -> tr(R.string.novel_font_sans, "Clean")
                    NovelReaderPrefs.Font.SERIF -> tr(R.string.novel_font_serif, "Book")
                    NovelReaderPrefs.Font.MONO -> tr(R.string.novel_font_mono, "Typewriter")
                }
                NovelChip(label, st.font == f, "novel_font_${f.key}") { onLayout(st.copy(font = f)) }
            }
        }
        Text(tr(R.string.novel_line_spacing, "Line spacing"), color = TextSecondary, fontSize = 12.sp)
        androidx.compose.foundation.layout.FlowRow {
            NovelReaderPrefs.LINE_HEIGHTS.forEachIndexed { i, h -> NovelChip("×$h", st.lineHeight == h, "novel_lh_$i") { onLayout(st.copy(lineHeight = h)) } }
        }
        Text(tr(R.string.novel_margins, "Side margins"), color = TextSecondary, fontSize = 12.sp)
        androidx.compose.foundation.layout.FlowRow {
            NovelReaderPrefs.MARGINS.forEachIndexed { i, m -> NovelChip("$m", st.margin == m, "novel_margin_$i") { onLayout(st.copy(margin = m)) } }
        }
        dev.asfakul.yumeiro.ui.components.ReaderRotationChips(st.rotation, "novel", { l, on, t, c -> NovelChip(l, on, t, c) }) { onChange(st.copy(rotation = it)) }
        NovelToggle(tr(R.string.novel_justify, "Justify text"), st.justify, "novel_opt_justify") { onChange(st.copy(justify = it)) }
        NovelToggle(tr(R.string.reader_keep_screen_on, "Keep the screen on"), st.keepScreenOn, "novel_opt_keep_on") { onChange(st.copy(keepScreenOn = it)) }
        NovelToggle(tr(R.string.novel_volume_keys, "Volume keys scroll the text"), st.volumeKeys, "novel_opt_volume") { onChange(st.copy(volumeKeys = it)) }
        NovelToggle(tr(R.string.novel_tap_scroll, "Tap the top or bottom to scroll a screen"), st.tapToScroll, "novel_opt_tap") { onChange(st.copy(tapToScroll = it)) }
        NovelToggle(tr(R.string.novel_bilingual, "Show the original under the translation"), st.bilingual, "novel_opt_bilingual") { onChange(st.copy(bilingual = it)) }
        NovelToggle(tr(R.string.novel_tts_continue, "Read aloud goes on to the next chapter"), st.ttsContinue, "novel_opt_tts_continue") { onChange(st.copy(ttsContinue = it)) }
        Text(tr(R.string.novel_tts_speed, "Read aloud speed"), color = TextSecondary, fontSize = 12.sp)
        androidx.compose.foundation.layout.FlowRow {
            NovelReaderPrefs.TTS_RATES.forEachIndexed { i, r -> NovelChip("${r}×", st.ttsRate == r, "novel_rate_$i") { onChange(st.copy(ttsRate = r)) } }
        }
        Text(tr(R.string.novel_translate_to, "Translate to"), color = TextSecondary, fontSize = 12.sp)
        androidx.compose.foundation.layout.FlowRow {
            for ((code, label) in MangaTlPlan.TARGETS) {
                val shown = runCatching { java.util.Locale.forLanguageTag(code).getDisplayLanguage(java.util.Locale.getDefault()).replaceFirstChar { it.titlecase() } }.getOrNull()?.takeIf { it.isNotBlank() } ?: label
                NovelChip(shown, tlDst == code, "novel_tl_$code") { onTarget(code) }
            }
        }
        NovelEngineChips(tlEngine, onEngine)
        Spacer(Modifier.height(6.dp))
    }
}

/** R29 item 3: every chapter of the novel, the one being read marked and in view; a tap opens it. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun NovelChaptersSheet(chapters: List<NovelChapter>, index: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    dev.asfakul.yumeiro.ui.components.YuSheet(onDismissRequest = onDismiss, dragHandle = dev.asfakul.yumeiro.ui.components.sheetDragHandle()) {
        val state = rememberLazyListState(initialFirstVisibleItemIndex = (index - 3).coerceAtLeast(0))
        Text(tr(R.string.chapters, "Chapters") + " · ${chapters.size}", color = TextPrimary, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 520.dp).testTag("novel_chapters_sheet"), state = state, contentPadding = PaddingValues(bottom = 24.dp)) {
            itemsIndexed(chapters, key = { i, c -> "$i|${c.path}" }) { i, c ->
                val on = i == index
                Row(Modifier.fillMaxWidth().clickable { onPick(i) }.then(if (on) Modifier.background(SpotifyGreen.copy(alpha = 0.14f)) else Modifier)
                    .padding(horizontal = 20.dp, vertical = 12.dp).testTag("novel_chapter_$i").semantics { selected = on }, verticalAlignment = Alignment.CenterVertically) {
                    Text("${i + 1}", color = TextTertiary, fontSize = 12.sp, modifier = Modifier.width(44.dp))
                    Text(c.name, color = if (on) SpotifyGreen else TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

/**
 * GROUP G3: the Novel page's banner. The novel being read comes first ("Continue reading" with its chapter), then the
 * first few novels of the source's list that have a cover. Built only from real data; empty → no banner. Pure.
 */
internal object NovelBanner {
    data class Slide(val item: NovelItem, val slide: dev.asfakul.yumeiro.ui.screens.home.HeroSlide)
    const val PICKS = 5

    fun slides(items: List<NovelItem>, reading: NovelLibrary.Entry?, source: String, latest: Boolean): List<Slide> {
        val out = ArrayList<Slide>(PICKS + 1)
        if (reading != null) {
            val it = NovelItem(reading.pluginId, reading.name, reading.path, reading.cover)
            out += Slide(it, dev.asfakul.yumeiro.ui.screens.home.HeroSlide(
                key = "read:" + reading.key, name = reading.name, poster = reading.cover, headers = dev.asfakul.yumeiro.sources.novel.NovelImageHeaders.of(reading.pluginId), badge = "Continue reading",
                fresh = false, line = reading.chapterName, meta = NovelSources.plugin(reading.pluginId)?.name.orEmpty(), cta = tr(R.string.label_continue, "Continue"),
            ))
        }
        items.asSequence().filter { !it.cover.isNullOrBlank() && (reading == null || it.path != reading.path) }.take(PICKS).forEach {
            out += Slide(it, dev.asfakul.yumeiro.ui.screens.home.HeroSlide(
                key = "pick:" + it.path, name = it.name, poster = it.cover, headers = dev.asfakul.yumeiro.sources.novel.NovelImageHeaders.of(it.pluginId), badge = if (latest) "Latest" else "Popular",
                fresh = latest, line = null, meta = source, cta = tr(R.string.read, "Read"),
            ))
        }
        return out
    }
}

/**
 * Group X (B5): the novel reader's exact spot. The list is a top spacer (0), the paragraphs (1..n) and the chapter
 * buttons (n+1); the spot is the paragraph at the top and the share of it scrolled past ([ReadingSpot]).
 */
internal object NovelSpot {
    fun read(list: androidx.compose.foundation.lazy.LazyListState, paras: Int): Float {
        if (paras <= 0) return 0f
        if (!list.canScrollForward && list.firstVisibleItemIndex > 0) return 1f
        val i = list.firstVisibleItemIndex
        if (i == 0) return 0f
        if (i > paras) return 1f
        val size = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == i }?.size ?: 0
        return ReadingSpot.encode(i - 1, list.firstVisibleItemScrollOffset, size, paras)
    }

    suspend fun restore(list: androidx.compose.foundation.lazy.LazyListState, para: Int, within: Float) {
        list.scrollToItem(para + 1)
        if (within <= 0f) return
        // The paragraph's height is known once it is laid out (the frame after the jump).
        val h = kotlinx.coroutines.withTimeoutOrNull(2_000) {
            snapshotFlow { list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == para + 1 }?.size ?: 0 }.first { it > 0 }
        } ?: return
        list.scrollToItem(para + 1, ReadingSpot.offsetPx(within, h))
    }
}
