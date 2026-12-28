/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.online

import dev.asfakul.yumeiro.l10n.tr
import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.ui.components.Suggestion.Kind as SuggestionKind
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.CircularProgressIndicator
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.online.search.SearchFilters
import kotlinx.coroutines.flow.collectLatest
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.ui.components.StateMessage
import dev.asfakul.yumeiro.ui.components.SubPageHeader
import dev.asfakul.yumeiro.ui.theme.DarkOutline
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import dev.asfakul.yumeiro.ui.theme.yuRound

private sealed interface ProviderResult {
    data object Searching : ProviderResult
    data class Done(val items: List<OnlineItem>) : ProviderResult
    data class Failed(val message: String) : ProviderResult
}

/**
 * Last finished search, so coming back from a title page shows the same results instantly
 * instead of clearing the list and asking every extension again.
 */
private object OnlineSearchMemory {
    var key: String? = null
    var results: Map<String, ProviderResult> = emptyMap()
}

internal fun <T> filterSearchProviders(
    providers: List<T>,
    selectedName: String?,
    name: (T) -> String,
): List<T> = selectedName?.let { selected -> providers.filter { name(it) == selected } } ?: providers

/** Searches every enabled extension at once; results appear per source as they arrive. */
@Composable
fun OnlineSearchScreen(onBack: () -> Unit, onOpenTitle: (OnlineItem) -> Unit, onOpenExtensions: () -> Unit) {
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val engine by ExtensionManager.state.collectAsState()
    val sourceHub by dev.asfakul.yumeiro.sources.SourceHub.state.collectAsState()
    LaunchedEffect(Unit) { ExtensionManager.start(context) }
    LaunchedEffect(Unit) { SearchView.load(context) }
    // R28 item 42: advanced filters (per profile); the native lane reads NativeFilters.current while searching.
    LaunchedEffect(Unit) { SearchFilterStore.load(context) }
    val sf = SearchFilterStore.current
    var filtersOpen by rememberSaveable { mutableStateOf(false) }
    val nativeKey = remember(sf) { dev.asfakul.yumeiro.online.search.NativeFilters.key(sf) }
    // 18+ off: adult-only extensions that are still installed (18+ was on earlier) are not searched,
    // and NSFW-typed items from mixed sources are dropped. With 18+ on (private or not) search finds them.
    val adultOn by dev.asfakul.yumeiro.online.OnlineSettings.adult.collectAsState()
    // SPEED-4: search starts with the sources loaded so far. Bridged sources (for example Aniyomi) join
    // directly from SourceHub even if the CloudStream engine has not become usable yet.
    val providers = remember(engine.generation, sourceHub.generation, adultOn) {
        val engineProviders = if (engine.usable) ExtensionManager.providers() else emptyList()
        val bridgedProviders = dev.asfakul.yumeiro.sources.SourceHub.providers()
        val merged = (engineProviders + bridgedProviders).distinctBy { it.name }
        // R28 item 39: stream-only scrapers are one source each in Yumix, but they look titles up the same way: one per family is asked.
        dev.asfakul.yumeiro.sources.lookup.StreamLookup.oneLookupPerFamily(
            merged.filter { adultOn || !dev.asfakul.yumeiro.online.AdultContent.isAdultApi(it.name) })
    }

    // F-08: a search started from Upcoming arrives with its title already typed and submitted.
    val pending = remember { OnlineSearchPending.take() }
    var text by rememberSaveable { mutableStateOf(pending.orEmpty()) }
    var submitted by rememberSaveable { mutableStateOf(pending.orEmpty()) }
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedSearchProvider by rememberSaveable { mutableStateOf<String?>(null) }
    val searchProviders = remember(providers, selectedSearchProvider) {
        filterSearchProviders(providers, selectedSearchProvider) { it.name }
    }
    var attempt by remember { mutableStateOf(0) }
    val results = remember { mutableStateMapOf<String, ProviderResult>() }
    val history = remember { mutableStateListOf<String>().apply { addAll(SearchHistory.load(context)) } }
    val focus = remember { FocusRequester() }
    // True while the user is typing: shows the typeahead list until a search is committed.
    var typing by remember { mutableStateOf(false) }
    val bookmarks by dev.asfakul.yumeiro.online.OnlineBookmarks.items.collectAsState()
    val watched by dev.asfakul.yumeiro.online.OnlineHistory.entries.collectAsState()
    LaunchedEffect(Unit) { if (submitted.isEmpty()) runCatching { focus.requestFocus() } }
    // R31c item 9: once a search has answers the box steps aside (the results get the room); the search icon next to
    // Filters brings it back, focused. It stays while typing, while nothing has answered yet and when nothing is asked.
    var fieldOpen by rememberSaveable { mutableStateOf(false) }
    val answered = results.values.any { it is ProviderResult.Done }
    val showField = fieldOpen || typing || submitted.isBlank() || !answered
    var focusAsk by remember { mutableStateOf(0) }
    LaunchedEffect(focusAsk) { if (focusAsk > 0) runCatching { focus.requestFocus() } }

    // F3 (Group T): a pasted link, magnet or info-hash is played, not searched as words (and not kept in history).
    val link = remember(text) { dev.asfakul.yumeiro.stream.SearchLink.parse(text) }
    var linkBusy by remember { mutableStateOf(false) }
    var linkError by remember(link) { mutableStateOf<String?>(null) }
    val linkScope = androidx.compose.runtime.rememberCoroutineScope()
    val msgPlaylist = stringResource(R.string.search_link_playlist)
    val msgBrowser = stringResource(R.string.search_link_browser)
    val msgFailed = stringResource(R.string.search_link_failed)
    fun playLink(u: String) {
        if (linkBusy) return
        keyboard?.hide(); typing = false; linkError = null
        val request = dev.asfakul.yumeiro.stream.StreamRequest(url = u)
        if (!u.startsWith("http", ignoreCase = true) && !dev.asfakul.yumeiro.stream.LinkHosts.isTorrent(u)) {
            dev.asfakul.yumeiro.stream.IncomingMedia.open(context, request, recent = dev.asfakul.yumeiro.stream.IncomingMedia.Recent.LINK); return
        }
        linkBusy = true
        linkScope.launch {
            val r = runCatching { dev.asfakul.yumeiro.stream.StreamResolver.resolve(context, request, thorough = true) }.getOrNull()
            linkBusy = false
            when (r) {
                is dev.asfakul.yumeiro.stream.Resolution.Playable ->
                    dev.asfakul.yumeiro.stream.IncomingMedia.open(context, r.request, recent = dev.asfakul.yumeiro.stream.IncomingMedia.Recent.LINK)
                is dev.asfakul.yumeiro.stream.Resolution.Playlist -> linkError = msgPlaylist
                is dev.asfakul.yumeiro.stream.Resolution.NeedsBrowser, is dev.asfakul.yumeiro.stream.Resolution.Handoff -> linkError = msgBrowser
                is dev.asfakul.yumeiro.stream.Resolution.Failed -> linkError = String.format(msgFailed, r.message)
                null -> linkError = String.format(msgFailed, "")
            }
        }
    }

    // Debounced live search; pressing Search submits immediately.
    LaunchedEffect(text) {
        val q = text.trim()
        if (dev.asfakul.yumeiro.stream.SearchLink.parse(q) != null) return@LaunchedEffect
        if (q.length >= 2 && q != submitted) { delay(450); submitted = q }
        if (q.isEmpty()) submitted = ""
    }
    // Keyed on the *names* of the sources: a new engine snapshot (another extension finished
    // loading) used to clear the results mid-search and start over.
    val providerNames = remember(searchProviders) { searchProviders.map { it.name }.sorted() }
    // SPEED-4: the search is keyed on the words only. Extensions that finish loading during a search join it
    // (SearchJoin.plan); before, every newly loaded extension cancelled the whole search and started it again.
    val latestProviders = androidx.compose.runtime.rememberUpdatedState(searchProviders)
    LaunchedEffect(submitted, attempt, selectedSearchProvider, providerNames.isEmpty(), nativeKey) {
        val key = "$submitted|$nativeKey|" + providerNames.joinToString(",")
        // Retry always asks again; otherwise a finished search for the same words is reused.
        if (attempt == 0 && submitted.isNotBlank() && OnlineSearchMemory.key == key && OnlineSearchMemory.results.values.none { it is ProviderResult.Searching }) {
            if (results.isEmpty()) results.putAll(OnlineSearchMemory.results)
            return@LaunchedEffect
        }
        results.clear()
        if (submitted.isBlank() || searchProviders.isEmpty()) return@LaunchedEffect
        SearchHistory.add(context, submitted); history.clear(); history.addAll(SearchHistory.load(context))
        val q = submitted
        val started = mutableSetOf<String>()
        kotlinx.coroutines.coroutineScope {
            androidx.compose.runtime.snapshotFlow { latestProviders.value }.collect { now ->
                val step = dev.asfakul.yumeiro.online.SearchJoin.plan(started, now.map { it.name })
                step.drop.forEach { results.remove(it); started.remove(it) }
                val batch = now.filter { it.name in step.start }
                if (batch.isEmpty()) return@collect
                started += step.start
                batch.forEach { results[it.name] = ProviderResult.Searching }
                launch {
                    OnlineRepository.search(q, batch, retry = attempt > 0).collect { u ->
                        if (u.api !in started) return@collect
                        results[u.api] = if (u.error != null) ProviderResult.Failed(u.error)
                            else ProviderResult.Done(if (adultOn) u.items else u.items.filterNot { dev.asfakul.yumeiro.online.AdultContent.isAdultType(it.type) })
                        if (results.values.none { it is ProviderResult.Searching }) {
                            OnlineSearchMemory.key = "$q|$nativeKey|" + results.keys.sorted().joinToString(",")
                            OnlineSearchMemory.results = results.toMap()
                        }
                    }
                }
            }
        }
    }

    SearchAgainAfterPass(submitted, { latestProviders.value }, results, adultOn) { submitted }

    // F14 (Group U): BlackSource advanced search, opened from the header.
    var blackSource by rememberSaveable { mutableStateOf(false) }
    if (blackSource) {
        BlackSourceScreen(
            onBack = { blackSource = false }, onOpenTitle = onOpenTitle,
            onSearchWords = { w -> blackSource = false; text = w; submitted = w; typing = false; fieldOpen = false },
            providers = { latestProviders.value },
        )
        return
    }

    Column(Modifier.fillMaxSize().imePadding().testTag("online_search_screen")) {
        SubPageHeader(
            title = tr(R.string.search_online, "Search online"), onBack = onBack,
            subtitle = if (searchProviders.isEmpty()) null else listOfNotNull(submitted.takeIf { !showField && it.isNotBlank() }?.let { "“$it”" },
                "${searchProviders.size} source${if (searchProviders.size == 1) "" else "s"}").joinToString(" · "),
            actions = {
                // R31c item 9: the search box sits behind the search icon, next to Filters (the shared header icons).
                val closable = showField && answered && submitted.isNotBlank()
                dev.asfakul.yumeiro.ui.components.SearchIconButton(closable, {
                    if (closable) { fieldOpen = false; typing = false; keyboard?.hide() } else { fieldOpen = true; focusAsk++ }
                }, "online_search_open")
                dev.asfakul.yumeiro.ui.components.FilterIconButton(sf.count, { filtersOpen = true }, "online_search_filters")
                TextButton(onClick = { blackSource = true }, modifier = Modifier.testTag("online_search_blacksource")) {
                    Text(stringResource(R.string.bs_open), color = SpotifyGreen, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                }
            },
        )
        if (providers.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${tr(R.string.source, "Source")}:",
                    color = TextSecondary,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(end = 8.dp),
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item("all_sources") {
                        OnlineChip(
                            tr(R.string.all, "All"),
                            selectedSearchProvider == null,
                            { selectedSearchProvider = null; filter = null },
                            Modifier.testTag("online_search_pick_all"),
                        )
                    }
                    items(providers, key = { it.name }) { provider ->
                        OnlineChip(
                            provider.name,
                            selectedSearchProvider == provider.name,
                            {
                                selectedSearchProvider =
                                    if (selectedSearchProvider == provider.name) null else provider.name
                                filter = null
                            },
                            Modifier.testTag("online_search_pick_${provider.name}"),
                        )
                    }
                }
            }
        }
        androidx.compose.animation.AnimatedVisibility(
            showField,
            enter = if (dev.asfakul.yumeiro.ui.components.reducedMotion()) androidx.compose.animation.EnterTransition.None else androidx.compose.animation.expandVertically() + androidx.compose.animation.fadeIn(),
            exit = if (dev.asfakul.yumeiro.ui.components.reducedMotion()) androidx.compose.animation.ExitTransition.None else androidx.compose.animation.shrinkVertically() + androidx.compose.animation.fadeOut(),
            label = "search_field",
        ) { Column {
        OutlinedTextField(
            value = text, onValueChange = { text = it.take(120); typing = true },
            placeholder = { Text(stringResource(R.string.title_series_or_anime), color = TextTertiary, fontSize = 13.sp) },
            leadingIcon = { Icon(Icons.Default.Search, null, tint = SpotifyGreen, modifier = Modifier.size(20.dp)) },
            trailingIcon = { if (text.isNotEmpty()) IconButton(onClick = { text = ""; submitted = "" }) { Icon(Icons.Default.Close, stringResource(R.string.clear), tint = TextSecondary) } },
            singleLine = true, shape = yuRound(24),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { val l = link; if (l != null) playLink(l) else { submitted = text.trim(); typing = false; fieldOpen = false; keyboard?.hide() } }),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = SpotifyGreen, unfocusedBorderColor = DarkOutline,
                focusedContainerColor = GlassFill, unfocusedContainerColor = GlassFill,
                focusedTextColor = TextPrimary, unfocusedTextColor = TextPrimary,
            ),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).focusRequester(focus).testTag("online_search_input"),
        )
        Spacer(Modifier.height(8.dp))
        } }
        if (link != null) {
            SearchLinkCard(busy = linkBusy, error = linkError, onPlay = { playLink(link) })
            return@Column
        }
        if (filtersOpen) SearchFiltersSheet(sf, providers.map { it.name }.sorted(), view = true, onDismiss = { filtersOpen = false },
            onApply = { SearchFilterStore.set(context, it); filtersOpen = false })
        ActiveFiltersBar(sf, onOpen = { filtersOpen = true }, onClear = { SearchFilterStore.set(context, SearchFilters(showUnknown = sf.showUnknown)) })
        val catalogue = rememberCatalogue(submitted, sf)
        val searchWords: (String) -> Unit = { w -> text = w; submitted = w; typing = false; fieldOpen = false }

        val searching = results.values.count { it is ProviderResult.Searching }
        // SEARCH-CAP-1 (A0): how each source is searched (its own search, a title lookup, or its catalog here).
        val ways = remember(providers) { providers.associate { it.name to dev.asfakul.yumeiro.online.SearchAdapters.wayOf(it) } }
        // Ranked by match quality across every Hue (stable while results stream in), unique keys.
        val order = remember(providers) { providers.map { it.name } }
        // FE-S2 (docs/FEED-ENGINE-2.1.md FE-6): the ranking (Unicode normalize + regex per title, every result of every
        // extension) ran in composition on the main thread, again on each extension's answer. It now runs on
        // Dispatchers.Default; a newer answer replaces an older ranking (collectLatest).
        val ranked by androidx.compose.runtime.produceState(0 to SearchFilters.Applied(emptyList(), 0, 0), submitted, order, sf) {
            androidx.compose.runtime.snapshotFlow {
                results.entries.mapNotNull { (n, r) -> (r as? ProviderResult.Done)?.let { n to it.items } }.toMap()
            }.collectLatest { done ->
                value = done.size to kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    // R28 item 42: the extension lane, filtered and sorted after the match ranking.
                    sf.applyTo(dev.asfakul.yumeiro.online.SearchRanker.rank(submitted, done, order).map { it.item }, dev.asfakul.yumeiro.online.search.SearchMeta::of)
                }
            }
        }
        val applied = ranked.second
        val all = applied.items
        val shownResults: Map<String, ProviderResult> = if (!sf.active) results else {
            val keep = all.groupBy { it.api }
            results.mapValues { (n, r) -> if (r is ProviderResult.Done) ProviderResult.Done(keep[n].orEmpty()) else r }
                .filterKeys { sf.extensions.isEmpty() || it in sf.extensions }
        }
        // Answers that arrived but are not ranked yet: never say "No results" in that gap.
        val rankingBehind = ranked.first != results.values.count { it is ProviderResult.Done }
        // Typeahead: recent searches, My List, watched titles, titles seen while browsing and the live results.
        // FE-S2: the typeahead folds ~400 titles with regexes; it used to do that in composition on every keystroke.
        val historyNow = history.toList()
        val suggestions by androidx.compose.runtime.produceState(emptyList<dev.asfakul.yumeiro.ui.components.Suggestion>(), text, historyNow, bookmarks, watched, all.size) {
            if (text.isBlank()) { value = emptyList(); return@produceState }
            val liveTitles = all.take(60)
            // Item 58-D: autocomplete leaves out titles marked Not interested (the results list itself still shows them).
            val interest = dev.asfakul.yumeiro.intel.Interest.snapshot(context)
            val hidden: (OnlineItem) -> Boolean = { interest.notInterested(it.interestKind(), dev.asfakul.yumeiro.intel.TasteRefs.onlineKey(it.api, it.url)) }
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                fun S(t: String, k: SuggestionKind, d: String?) = dev.asfakul.yumeiro.ui.components.Suggestion(t, k, d)
                val c = buildList {
                    historyNow.forEach { add(S(it, SuggestionKind.RECENT, null)) }
                    bookmarks.forEach { add(S(it.name, SuggestionKind.TITLE, (if (it.listed) tr(R.string.my_list, "My List") else tr(R.string.favorites, "Favorites")) + " · ${it.api}")) }
                    watched.forEach { add(S(it.name, SuggestionKind.TITLE, tr(R.string.watched_2, "Watched · %1\$s", it.api))) }
                    liveTitles.filterNot(hidden).forEach { add(S(it.name, SuggestionKind.TITLE, it.api)) }
                    OnlineRepository.previews.values.take(300).filterNot(hidden).forEach { add(S(it.name, SuggestionKind.TITLE, it.api)) }
                }
                dev.asfakul.yumeiro.ui.components.SearchSuggest.rank(text, c, limit = 6)
            }
        }
        if (typing && text.isNotBlank()) {
            dev.asfakul.yumeiro.ui.components.SuggestionList(
                query = text, suggestions = suggestions,
                onPick = { sg -> text = sg.text; submitted = sg.text; typing = false; fieldOpen = false; keyboard?.hide() },
                onFill = { sg -> text = sg.text },
                tag = "online_search_suggestions",
            )
        }
        when {
            !engine.ready -> PosterGridSkeleton(rows = 3)
            providers.isEmpty() -> StateMessage(
                Icons.Default.Extension, tr(R.string.no_sources_to_search, "No sources to search"), tr(R.string.install_or_turn_on_an_extension, "Install or turn on an extension first."),
                primary = tr(R.string.extensions, "Extensions") to onOpenExtensions, testTag = "online_search_no_sources",
            )
            submitted.isBlank() && sf.active -> CatalogueBrowse(catalogue, onOpenTitle, searchWords) { filtersOpen = true }
            submitted.isBlank() -> RecentSearches(history, onClear = { SearchHistory.clear(context); history.clear() }) { h -> text = h; submitted = h }
            else -> androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
                // On a short screen (a TV, a phone on its side) the catalogue row and the hidden-results note used
                // to take the whole height, leaving the source results no room at all. There the catalogue row
                // starts folded (one header line, opens on tap/OK) with smaller posters, and the block takes at
                // most 40 % of the height, scrolling on its own; the results keep the rest.
                val short = maxHeight < 600.dp
                val topCap = maxHeight * 0.4f
                Column(Modifier.fillMaxSize()) {
                    Column(if (short) Modifier.fillMaxWidth().heightIn(max = topCap).verticalScroll(rememberScrollState()) else Modifier.fillMaxWidth()) {
                        CatalogueRow(catalogue, onOpenTitle, searchWords, posterWidth = if (short) 84.dp else 116.dp, collapsible = short)
                        if (sf.narrows) UnknownNote(applied.unknown, sf.showUnknown) { SearchFilterStore.set(context, sf.copy(showUnknown = !sf.showUnknown)) }
                    }
                    SearchResultsBody(
                    results = shownResults, all = all, rankingBehind = rankingBehind, filter = filter, onFilter = { filter = it },
                    searching = searching, ways = ways, submitted = submitted, onRetry = { attempt++ }, onOpenTitle = onOpenTitle,
                    )
                }
            }
        }
    }
}

/** F3 (Group T): "Play this link" under the search field when the query is a link, magnet or info-hash. */
@Composable
private fun SearchLinkCard(busy: Boolean, error: String?, onPlay: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        androidx.compose.material3.Surface(
            onClick = onPlay, enabled = !busy, shape = yuRound(18), color = GlassFill,
            border = androidx.compose.foundation.BorderStroke(1.dp, SpotifyGreen.copy(alpha = 0.6f)),
            modifier = Modifier.fillMaxWidth().testTag("online_search_play_link"),
        ) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                if (busy) CircularProgressIndicator(Modifier.size(22.dp), color = SpotifyGreen, strokeWidth = 2.dp)
                else Icon(androidx.compose.material.icons.Icons.Default.PlayArrow, null, tint = SpotifyGreen, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(if (busy) R.string.search_link_opening else R.string.search_link_play), color = TextPrimary, fontSize = 15.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                    Text(stringResource(R.string.search_link_hint), color = TextSecondary, fontSize = 12.sp)
                }
            }
        }
        if (error != null) {
            Spacer(Modifier.height(8.dp))
            Text(error, color = TextSecondary, fontSize = 13.sp, modifier = Modifier.testTag("online_search_link_error"))
        }
    }
}

// B4 (Group M): a site's check was just passed; its sources that failed or found nothing for these words (the
// check page parsed as "no titles") are asked again. Before, they kept the old failure until Retry, and Retry
// inside 2 minutes got the remembered failure back.
@Composable
private fun SearchAgainAfterPass(
    submitted: String, providers: () -> List<com.lagradost.cloudstream3.MainAPI>,
    results: androidx.compose.runtime.snapshots.SnapshotStateMap<String, ProviderResult>, adultOn: Boolean, current: () -> String,
) {
    val adult by androidx.compose.runtime.rememberUpdatedState(adultOn)
    LaunchedEffect(submitted) {
        if (submitted.isBlank()) return@LaunchedEffect
        val q = submitted
        dev.asfakul.yumeiro.online.web.VerificationCenter.passed.collect { host ->
            val again = providers().filter { api ->
                dev.asfakul.yumeiro.online.web.SitePass.matches(runCatching { api.mainUrl }.getOrNull(), host) &&
                    results[api.name].let { it is ProviderResult.Failed || (it is ProviderResult.Done && it.items.isEmpty()) }
            }
            if (again.isEmpty()) return@collect
            android.util.Log.i("YuSearch", "check passed on $host: searching ${again.map { it.name }} again")
            again.forEach { results[it.name] = ProviderResult.Searching }
            launch {
                OnlineRepository.search(q, again, retry = true).collect { u ->
                    if (current() != q) return@collect
                    results[u.api] = if (u.error != null) ProviderResult.Failed(u.error)
                        else ProviderResult.Done(if (adult) u.items else u.items.filterNot { dev.asfakul.yumeiro.online.AdultContent.isAdultType(it.type) })
                }
            }
        }
    }
}

@Composable
private fun RecentSearches(history: List<String>, onClear: () -> Unit, onPick: (String) -> Unit) {
    LazyColumn(contentPadding = PaddingValues(horizontal = 8.dp)) {
        if (history.isNotEmpty()) item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.recent_searches), color = TextSecondary, fontSize = 13.sp, modifier = Modifier.weight(1f))
                TextButton(onClick = onClear) { Text(stringResource(R.string.clear), color = TextTertiary) }
            }
        }
        items(history, key = { it }) { h -> SearchHistoryRow(h) { onPick(h) } }
    }
}

/**
 * TV-API24-JIT (Group L/M, probe run 45861134577): Android 7's JIT crashed (SIGSEGV in the register allocator,
 * UsePosition::Dup recursion on the "Jit thread pool") while compiling OnlineSearchScreen as one very large method.
 * The results part is its own composable now, so no single method is that large.
 */
@Composable
private fun SearchResultsBody(
    results: Map<String, ProviderResult>, all: List<OnlineItem>, rankingBehind: Boolean, filter: String?, onFilter: (String?) -> Unit,
    searching: Int, ways: Map<String, dev.asfakul.yumeiro.online.SearchAdapters.Way>, submitted: String, onRetry: () -> Unit,
    onOpenTitle: (OnlineItem) -> Unit,
) {
    val names = results.keys.sorted()
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        item { OnlineChip(tr(R.string.all_3, "All (%1\$s)", all.size), filter == null, { onFilter(null) }) }
        items(names, key = { it }) { n ->
            val label = when (val r = results[n]) {
                ProviderResult.Searching -> "$n …"
                is ProviderResult.Done -> "$n (${r.items.size})"
                is ProviderResult.Failed -> "$n (!)"
                null -> n
            }
            OnlineChip(label, filter == n, { onFilter(if (filter == n) null else n) }, Modifier.testTag("online_search_source_$n"))
        }
    }
    val shown = if (filter == null) all else all.filter { it.api == filter }
    val failed = (results[filter] as? ProviderResult.Failed)?.message
    val way = filter?.let { ways[it] } ?: dev.asfakul.yumeiro.online.SearchAdapters.Way.NATIVE
    val summary = if (filter != null) null else dev.asfakul.yumeiro.online.SearchAdapters.summary(
        searching = searching,
        withResults = results.values.count { it is ProviderResult.Done && it.items.isNotEmpty() },
        empty = results.values.count { it is ProviderResult.Done && it.items.isEmpty() },
        failed = results.values.count { it is ProviderResult.Failed },
    )
    val note = filter?.let { dev.asfakul.yumeiro.online.SearchAdapters.note(way, it) }
    if (names.size > 1 && summary != null) Text(summary, color = TextTertiary, fontSize = 11.sp, modifier = Modifier.padding(start = 16.dp, top = 6.dp).testTag("online_search_summary"))
    if (note != null) Text(note, color = TextTertiary, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp).testTag("online_search_way"))
    when {
        shown.isEmpty() && (rankingBehind || searching > 0 && (filter == null || results[filter] is ProviderResult.Searching)) ->
            Column(Modifier.fillMaxWidth()) {
                if (searching > 0) Text(if (searching == 1) tr(R.string.l_searching_one_ext, "Searching 1 extension…") else tr(R.string.l_searching_exts, "Searching %1\$d extensions…", searching), color = TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(start = 16.dp, top = 8.dp))
                PosterGridSkeleton(rows = 3)
            }
        failed != null -> StateMessage(Icons.Default.SearchOff, tr(R.string.couldnt_search, "%1\$s couldn't search", filter), failed, tint = WarnColor,
            primary = tr(R.string.retry, "Retry") to onRetry, testTag = "online_search_failed")
        shown.isEmpty() && filter != null -> StateMessage(Icons.Default.SearchOff, tr(R.string.no_results_for, "No results for “%1\$s”", submitted),
            dev.asfakul.yumeiro.online.SearchAdapters.emptyReason(way, filter!!, submitted), testTag = "online_search_empty")
        shown.isEmpty() -> StateMessage(Icons.Default.SearchOff, tr(R.string.no_results_for, "No results for “%1\$s”", submitted), tr(R.string.try_another_spelling_or_a_shorter, "Try another spelling or a shorter title."), testTag = "online_search_empty")
        filter == null && names.size > 1 -> {
            // R28 item 4: Individual (one row per extension) or Combined (one card per title, every extension that
            // has it inside); chosen in the Filters sheet (R31c item 9). The body cross-fades so switching never jumps.
            androidx.compose.animation.Crossfade(SearchView.grouped, animationSpec = androidx.compose.animation.core.tween(180), label = "search_view") { grouped ->
                if (grouped) GroupedResults(results, all, onFilter, onRetry, onOpenTitle)
                else CombinedResults(all, searching, onOpenTitle)
            }
        }
        else -> {
            if (searching > 0) Text(if (searching == 1) tr(R.string.l_still_one_source, "Still searching 1 source…") else tr(R.string.l_still_sources, "Still searching %1\$d sources…", searching), color = TextTertiary, fontSize = 11.sp, modifier = Modifier.padding(start = 16.dp, top = 4.dp))
            LazyVerticalGrid(
                columns = GridCells.Fixed(gridColumns()),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxSize().testTag("online_search_results"),
            ) {
                items(shown, key = { it.key }) { item ->
                    PosterCard(item, onClick = { OnlineRepository.previews[item.key] = item; onOpenTitle(item) }, modifier = Modifier.fillMaxWidth(), showSource = false)
                }
            }
        }
    }
}

/**
 * R28 item 4: Combined view. Results of every extension merged and de-duplicated ([dev.asfakul.yumeiro.online.TitleDedupe.combine]),
 * still in match order. A card found by several extensions says how many; tapping it asks which one to open.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun CombinedResults(all: List<OnlineItem>, searching: Int, onOpenTitle: (OnlineItem) -> Unit) {
    val combined by androidx.compose.runtime.produceState(emptyList<dev.asfakul.yumeiro.online.TitleDedupe.Combined>(), all) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { dev.asfakul.yumeiro.online.TitleDedupe.combine(all) }
    }
    var picking by remember { mutableStateOf<dev.asfakul.yumeiro.online.TitleDedupe.Combined?>(null) }
    fun open(item: OnlineItem) { OnlineRepository.previews[item.key] = item; onOpenTitle(item) }
    Column(Modifier.fillMaxSize()) {
        if (searching > 0) Text(if (searching == 1) tr(R.string.l_still_one_source, "Still searching 1 source…") else tr(R.string.l_still_sources, "Still searching %1\$d sources…", searching), color = TextTertiary, fontSize = 11.sp, modifier = Modifier.padding(start = 16.dp, top = 4.dp))
        LazyVerticalGrid(
            columns = GridCells.Fixed(gridColumns()),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize().testTag("online_search_combined"),
        ) {
            items(combined, key = { it.key }) { c ->
                Column(Modifier.testTag("online_search_combined_card")) {
                    PosterCard(c.lead, onClick = { if (c.also.isEmpty()) open(c.lead) else picking = c }, modifier = Modifier.fillMaxWidth(), showSource = c.also.isEmpty())
                    if (c.also.isNotEmpty()) Text(
                        stringResource(R.string.sources, c.all.size), color = SpotifyGreen, fontSize = 11.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, maxLines = 1,
                        // The "N sources" line opens the same picker as the poster.
                        modifier = Modifier.clickable { picking = c }.padding(top = 2.dp).testTag("online_search_combined_count"),
                    )
                }
            }
        }
    }
    picking?.let { c ->
        val p = dev.asfakul.yumeiro.ui.theme.LocalMtPalette.current
        dev.asfakul.yumeiro.ui.components.YuSheet(onDismissRequest = { picking = null }, containerColor = p.surfaceContainerHigh,
            dragHandle = dev.asfakul.yumeiro.ui.components.sheetDragHandle(), modifier = Modifier.testTag("online_search_combined_sheet")) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(c.lead.name, style = dev.asfakul.yumeiro.ui.theme.SectionTitleStyle, color = p.textPrimary, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text(stringResource(R.string.found_on_extensions_pick_one_to, c.all.size), color = p.textTertiary, fontSize = 12.sp)
                c.all.forEach { item ->
                    Row(
                        Modifier.fillMaxWidth().clip(yuRound(12)).clickable { picking = null; open(item) }.padding(vertical = 12.dp, horizontal = 4.dp).testTag("online_search_combined_pick_${item.api}"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(item.api, color = p.textPrimary, fontSize = 14.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, maxLines = 1)
                            val facts = listOfNotNull(item.name.takeIf { it != c.lead.name }, item.type, item.quality).joinToString(" · ")
                            if (facts.isNotBlank()) Text(facts, color = p.textTertiary, fontSize = 12.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

/** F13: how results are shown (grouped by extension or one mixed grid) and how groups are sorted; kept on the device. */
internal object SearchView {
    private const val PREFS = "online"
    var grouped by mutableStateOf(true)
    var sort by mutableStateOf(dev.asfakul.yumeiro.online.SearchGroups.Sort.BEST)
    private var loaded = false
    /** Reads the saved choice off the main thread (first prefs read is disk I/O). */
    suspend fun load(c: Context) {
        if (loaded) return
        loaded = true
        val (g, s) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            p.getBoolean("search_grouped", true) to p.getString("search_sort", null)
        }
        grouped = g
        sort = runCatching { dev.asfakul.yumeiro.online.SearchGroups.Sort.valueOf(s ?: "BEST") }.getOrDefault(dev.asfakul.yumeiro.online.SearchGroups.Sort.BEST)
    }
    fun save(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("search_grouped", grouped).putString("search_sort", sort.name).apply()
    /** Tests only. */
    internal fun resetForTest() { loaded = false; grouped = true; sort = dev.asfakul.yumeiro.online.SearchGroups.Sort.BEST }
}

/** F13: one row per extension (name, count, See all), the ones with nothing folded into summary lines. */
@Composable
private fun GroupedResults(
    results: Map<String, ProviderResult>, all: List<OnlineItem>, onFilter: (String?) -> Unit, onRetry: () -> Unit, onOpenTitle: (OnlineItem) -> Unit,
) {
    val states = results.mapValues { (_, r) ->
        when (r) {
            ProviderResult.Searching -> dev.asfakul.yumeiro.online.SearchGroups.State.SEARCHING
            is ProviderResult.Done -> dev.asfakul.yumeiro.online.SearchGroups.State.DONE
            is ProviderResult.Failed -> dev.asfakul.yumeiro.online.SearchGroups.State.FAILED
        }
    }
    val sort = SearchView.sort
    val plan = remember(all, states, sort) { dev.asfakul.yumeiro.online.SearchGroups.plan(all, states, sort) }
    // A new sort starts from its first row: the list would otherwise keep the old first row in place
    // and hide the new one above it (seen on TV, where only a couple of rows fit).
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    var shownSort by remember { mutableStateOf(sort) }
    LaunchedEffect(sort) { if (shownSort != sort) { shownSort = sort; listState.scrollToItem(0) } }
    LazyColumn(Modifier.fillMaxSize().testTag("online_search_groups"), state = listState, contentPadding = PaddingValues(bottom = 32.dp)) {
        items(plan.groups, key = { "g_" + it.name }, contentType = { "group" }) { g ->
            Column(Modifier.testTag("online_search_group_${g.name}")) {
                SectionHeader(g.name, subtitle = "${g.items.size} result${if (g.items.size == 1) "" else "s"}") {
                    TextButton(onClick = { onFilter(g.name) }, modifier = Modifier.testTag("online_search_group_all_${g.name}")) { Text(stringResource(R.string.see_all), color = SpotifyGreen, fontSize = 13.sp) }
                }
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(g.items.take(GROUP_ROW_MAX), key = { it.key }) { item ->
                        PosterCard(item, onClick = { OnlineRepository.previews[item.key] = item; onOpenTitle(item) }, width = 112.dp)
                    }
                }
            }
        }
        if (plan.searching.isNotEmpty()) item("g_searching") {
            Text(tr(R.string.l_still_searching_prefix, "Still searching: ") + plan.searching.joinToString(", "), color = TextTertiary, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).testTag("online_search_group_searching"))
        }
        if (plan.empty.isNotEmpty()) item("g_empty") {
            Text(tr(R.string.l_nothing_found_prefix, "Nothing found in: ") + plan.empty.joinToString(", "), color = TextTertiary, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).testTag("online_search_group_none"))
        }
        if (plan.failed.isNotEmpty()) item("g_failed") {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).testTag("online_search_group_failed"), verticalAlignment = Alignment.CenterVertically) {
                Text(tr(R.string.couldnt_search_2, "Couldn't search: ") + plan.failed.joinToString(", "), color = WarnColor, fontSize = 12.sp, modifier = Modifier.weight(1f))
                TextButton(onClick = onRetry, modifier = Modifier.testTag("online_search_group_retry")) { Text(stringResource(R.string.retry), color = SpotifyGreen) }
            }
        }
    }
}

private const val GROUP_ROW_MAX = 30

/** One recent search. SEARCH-ML-1: shown whole (every line), at least one row high. */
@Composable
internal fun SearchHistoryRow(h: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp).heightIn(min = 44.dp)
            .then(Modifier.testTag("online_search_history")),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Default.History, null, tint = TextTertiary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(12.dp))
        TextButton(onClick = onClick, modifier = Modifier.weight(1f)) {
            Text(h, color = TextPrimary, fontSize = 14.sp, modifier = Modifier.fillMaxWidth().testTag("online_search_history_text"))
        }
    }
}

/** Last searches, kept on the device. */
internal object SearchHistory {
    private const val KEY = "online_search_history"
    // B19 (GH-47): each profile keeps its own searches ("online" for the default profile, "online@p<id>" otherwise).
    private fun prefs(c: Context) = c.getSharedPreferences(dev.asfakul.yumeiro.profiles.Profiles.prefsName(c, "online"), Context.MODE_PRIVATE)
    // SEARCH-ML-1: kept as a JSON array, so a search with line breaks stays one search (see SearchHistoryCodec).
    fun load(c: Context): List<String> = dev.asfakul.yumeiro.ui.components.SearchHistoryCodec.decode(prefs(c).getString(KEY, ""))
    fun add(c: Context, q: String) {
        if (dev.asfakul.yumeiro.security.Privacy.incognito.value) return // 22-Dec item 62-D
        val t = dev.asfakul.yumeiro.ui.components.SearchHistoryCodec.clean(q).ifEmpty { return }
        val list = dev.asfakul.yumeiro.ui.components.SearchHistoryCodec.push(load(c), t, 12)
        prefs(c).edit().putString(KEY, dev.asfakul.yumeiro.ui.components.SearchHistoryCodec.encode(list)).apply()
    }
    fun clear(c: Context) = prefs(c).edit().remove(KEY).apply()
}
