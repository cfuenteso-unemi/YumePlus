/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.online

import dev.asfakul.yumeiro.ui.components.tabSwipe
import dev.asfakul.yumeiro.l10n.tr
import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.R
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Star
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import dev.asfakul.yumeiro.online.ExtensionFormats
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import dev.asfakul.yumeiro.ui.components.GlassOutlinedButton as OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.ExtensionSources
import dev.asfakul.yumeiro.online.OnlineErrors
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.online.OnlineRuntime
import dev.asfakul.yumeiro.online.RemoteExtension
import dev.asfakul.yumeiro.ui.components.AppMessages
import dev.asfakul.yumeiro.ui.components.SkeletonRow
import dev.asfakul.yumeiro.ui.components.StateMessage
import dev.asfakul.yumeiro.ui.components.SubPageHeader
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.OnAccent
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import kotlinx.coroutines.launch
import dev.asfakul.yumeiro.ui.theme.yuRound

private enum class MarketTab(val label: String) { DISCOVER(tr(R.string.discover, "Discover")), REPOS(tr(R.string.repositories, "Repositories")), INSTALLED(tr(R.string.installed, "Installed")) }
private enum class MarketSort(val label: String) { TOP(tr(R.string.reddit_sort_top, "Top")), UPDATED(tr(R.string.recently_updated, "Recently updated")), NAME("A–Z") }

/**
 * Videos → Online → Market. Every extension the market workflow found (curated, CloudStream's
 * community list and GitHub search), ranked by popularity and freshness, plus the user's own
 * repositories. Same extension in many repositories shows once (best copy).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExtensionMarketScreen(onBack: () -> Unit, onOpenExtensions: () -> Unit, onOpenScriptRepos: () -> Unit = onOpenExtensions) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val engine by ExtensionManager.state.collectAsState()
    LaunchedEffect(Unit) { ExtensionManager.start(context) }

    var data by remember { mutableStateOf<ExtensionSources.Available?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var refreshing by remember { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var tab by rememberSaveable { mutableStateOf(MarketTab.DISCOVER) }
    var category by rememberSaveable { mutableStateOf("All") }
    var language by rememberSaveable { mutableStateOf<String?>(null) }
    var sort by rememberSaveable { mutableStateOf(MarketSort.TOP) }
    var repoFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var originFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var repoQuery by rememberSaveable { mutableStateOf("") }
    var showRepos by remember { mutableStateOf(false) }
    var showRepoDialog by remember { mutableStateOf(false) }
    // UX-MARKET-1: the extension whose details sheet is open (by key, so a list refresh keeps it).
    var infoKey by rememberSaveable { mutableStateOf<String?>(null) }
    var showLanguages by remember { mutableStateOf(false) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var showFilters by remember { mutableStateOf(false) }
    // R28 item 18: the Repos tab gets its own search and type / origin filters.
    var repoSearch by rememberSaveable { mutableStateOf("") }
    var repoType by rememberSaveable { mutableStateOf<String?>(null) }
    var repoOrigin by rememberSaveable { mutableStateOf<String?>(null) }
    val scripts by dev.asfakul.yumeiro.sources.ecosystem.EcosystemRegistry.state.collectAsState()

    suspend fun load(force: Boolean) {
        refreshing = true
        runCatching { ExtensionSources.all(context, force) }
            .onSuccess { data = it; error = if (it.items.isEmpty()) it.warning else null }
            .onFailure { if (data == null) error = OnlineErrors.friendly(it) else AppMessages.error(context, OnlineErrors.friendly(it)) }
        refreshing = false
    }
    LaunchedEffect(engine.repos.size) { load(false) }

    // Round 13: the market hung on phones with thousands of listings, because filtering and
    // sorting ran on the main thread on every keystroke and every engine update. All of it now
    // runs on a background thread; the screen keeps showing the last result until the new one is ready.
    val installedKeys = remember(engine.installed) { engine.installed.associateBy { it.key } }
    val adult by dev.asfakul.yumeiro.online.OnlineSettings.adult.collectAsState()
    val derived by androidx.compose.runtime.produceState(MarketDerived(), data, adult, engine.installed) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            val items = data?.items.orEmpty()
            val updates = ExtensionManager.updatesFrom(items).associate { it.first.key to it.second }
            // 18+ extensions only when the user turned them on (Settings → Online videos).
            val safe = items.filter { adult || !it.isNsfw }
            val categories = listOf("All") + PICK_CATEGORIES.filter { c -> c == "Short drama" || safe.any { c in it.categories } } + listOf("Other", "18+").filter { c -> safe.any { c in it.categories } }
            val languages = safe.mapNotNull { it.language?.lowercase()?.takeIf { l -> l.isNotBlank() } }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
            MarketDerived(safe, updates, categories, languages, dev.asfakul.yumeiro.online.MarketFacets.origins(safe))
        }
    }
    val safe = derived.safe
    val updates = derived.updates
    val categories = derived.categories
    val languages = derived.languages
    val origins = derived.origins
    // The repositories offered follow the picked source (MKT-FILTER-1).
    val repoFacets = remember(safe, originFilter) { dev.asfakul.yumeiro.online.MarketFacets.repositories(safe, originFilter) }
    // Typing waits a moment before filtering so each key press stays instant.
    val visible by androidx.compose.runtime.produceState(emptyList<RemoteExtension>(), safe, query, tab, category, language, sort, repoFilter, originFilter, installedKeys, updates) {
        if (query.isNotBlank()) kotlinx.coroutines.delay(120)
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            marketVisible(safe, query, tab, category, language, sort, repoFilter, installedKeys.keys, updates.keys, originFilter)
        }
    }
    val activeFilters = (if (category != "All") 1 else 0) + (if (language != null) 1 else 0) + (if (sort != MarketSort.TOP) 1 else 0) + (if (repoFilter != null) 1 else 0) + (if (originFilter != null) 1 else 0)
    val repos = remember(data) { data?.repos.orEmpty().sortedWith(compareByDescending<ExtensionSources.RepoListing> { it.origin == "user" }.thenByDescending { it.verified }.thenByDescending { it.stars ?: 0 }.thenByDescending { it.count }) }

    fun install(remote: RemoteExtension) {
        if (remote.apiVersion > OnlineRuntime.API_VERSION) {
            AppMessages.error(context, "${remote.name} needs a newer app version"); return
        }
        dev.asfakul.yumeiro.online.ExtensionJobs.launch {
            runCatching { ExtensionManager.install(context, remote) }
                .onSuccess {
                    OnlineRepository.clearCaches()
                    val err = ExtensionManager.state.value.info(it.key).error
                    if (err != null) AppMessages.error(context, "${it.name} installed but couldn't start: $err")
                    else AppMessages.show(context, "${it.name} installed", AppMessages.Kind.SUCCESS, tr(R.string.manage, "Manage")) { onOpenExtensions() }
                }
                .onFailure { if (it !is dev.asfakul.yumeiro.online.ExtensionReview.Declined && !dev.asfakul.yumeiro.online.ExtensionJobs.isCancel(it)) AppMessages.error(context, OnlineErrors.friendly(it), "Retry") { install(remote) } }
        }
    }
    fun updateAll() {
        val list = safe.filter { it.key in updates }
        dev.asfakul.yumeiro.online.ExtensionJobs.launch {
            // R16 Group 2: failures were counted silently ("Updated 3 of 5", always a success toast).
            val o = dev.asfakul.yumeiro.online.ExtensionBulk.runEach(list, { it.name }) { r -> ExtensionManager.install(context, r, dev.asfakul.yumeiro.online.ExtensionReview.Mode.IF_RISKY) }
            OnlineRepository.clearCaches()
            val msg = dev.asfakul.yumeiro.online.ExtensionBulk.summary(tr(R.string.updated_2, "Updated"), o)
            if (o.failed.isEmpty()) AppMessages.success(context, msg) else AppMessages.error(context, msg)
        }
    }

    // r34 item 13: swipe left / right anywhere on the page to change tab (sideways rows keep their own drags).
    Column(Modifier.fillMaxSize().testTag("market_screen").tabSwipe(tab.ordinal, MarketTab.entries.size, { tab = MarketTab.entries[it] })) {
        SubPageHeader(
            title = tr(R.string.extension_market, "Extension market"), onBack = onBack,
            subtitle = data?.let { d -> "${safe.count { it.primary }} extensions · ${d.repos.size} repositories" } ?: tr(R.string.loading_2, "Loading…"),
        ) {
            if (tab != MarketTab.REPOS) {
                dev.asfakul.yumeiro.ui.components.SearchIconButton(searchOpen || query.isNotEmpty(), { if (searchOpen || query.isNotEmpty()) { searchOpen = false; query = "" } else searchOpen = true }, "market_search_toggle", tr(R.string.search_the_market, "Search the market"))
            } else {
                dev.asfakul.yumeiro.ui.components.SearchIconButton(searchOpen || repoSearch.isNotEmpty(), { if (searchOpen || repoSearch.isNotEmpty()) { searchOpen = false; repoSearch = "" } else searchOpen = true }, "market_repo_search_toggle", tr(R.string.search_repositories, "Search repositories"))
            }
            if (tab == MarketTab.DISCOVER) dev.asfakul.yumeiro.ui.components.FilterIconButton(activeFilters, { showFilters = true }, "market_filter")
            IconButton(onClick = { showRepoDialog = true }, modifier = Modifier.testTag("market_add_repo")) { Icon(Icons.Default.Add, stringResource(R.string.add_repository), tint = TextPrimary) }
        }
        dev.asfakul.yumeiro.ui.components.HeaderSearchField(
            open = tab != MarketTab.REPOS && (searchOpen || query.isNotEmpty()), query = query, onQuery = { query = it },
            placeholder = tr(R.string.name_site_author_or_repository, "Name, site, author or repository"), tag = "market_search",
        )
        dev.asfakul.yumeiro.ui.components.HeaderSearchField(
            open = tab == MarketTab.REPOS && (searchOpen || repoSearch.isNotEmpty()), query = repoSearch, onQuery = { repoSearch = it },
            placeholder = tr(R.string.repository_name_link_or_github, "Repository name, link or GitHub"), tag = "market_repo_search",
        )
        // B2: the tab switch and the applied-filter chips slide away on scroll down, back on scroll up.
        dev.asfakul.yumeiro.ui.components.HideOnScrollColumn(showKey = tab, header = {
        // Tabs
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(yuRound(22)).background(GlassFill).padding(4.dp)) {
            MarketTab.entries.forEach { t ->
                val sel = t == tab
                val label = when (t) {
                    MarketTab.INSTALLED -> tr(R.string.installed, "Installed") + if (updates.isNotEmpty()) " · ${updates.size}" else ""
                    MarketTab.REPOS -> tr(R.string.repos, "Repos")
                    else -> t.label
                }
                Box(
                    Modifier.weight(1f).height(36.dp).clip(yuRound(18)).background(if (sel) SpotifyGreen else Color.Transparent)
                        .clickable { tab = t }.testTag("market_tab_${t.name.lowercase()}"),
                    contentAlignment = Alignment.Center,
                ) { Text(label, color = if (sel) OnAccent else TextSecondary, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1) }
            }
        }
        // Only what is applied shows on the page (one slim row); everything else lives in the sheet.
        if (tab == MarketTab.DISCOVER && activeFilters > 0) {
            androidx.compose.foundation.lazy.LazyRow(
                Modifier.fillMaxWidth().testTag("market_active_filters"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (category != "All") item("c") { OnlineChip("$category  ✕", true, { category = "All" }, Modifier.testTag("market_active_category")) }
                language?.let { l -> item("l") { OnlineChip("${languageName(l)}  ✕", true, { language = null }, Modifier.testTag("market_active_language")) } }
                if (sort != MarketSort.TOP) item("s") { OnlineChip("${sort.label}  ✕", true, { sort = MarketSort.TOP }) }
                originFilter?.let { o -> item("o") { OnlineChip("${dev.asfakul.yumeiro.online.MarketFacets.originLabel(o)}  ✕", true, { originFilter = null }, Modifier.testTag("market_active_source")) } }
                repoFilter?.let { rf ->
                    val name = repos.firstOrNull { it.url.equals(rf, true) }?.name ?: repoFacets.firstOrNull { it.key.equals(rf, true) }?.label ?: ExtensionFormats.repoNameFromUrl(rf)
                    item("r") { OnlineChip("$name  ✕", true, { repoFilter = null }, Modifier.testTag("market_repo_filter")) }
                }
            }
        }
        data?.warning?.takeIf { data?.items?.isNotEmpty() == true }?.let {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.CloudOff, null, tint = WarnColor, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(6.dp))
                Text(it, color = TextTertiary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        }) {
        when {
            data == null && error == null -> Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { repeat(6) { SkeletonRow(trailing = true) } }
            data == null || (data?.items?.isEmpty() == true && error != null && tab != MarketTab.REPOS) -> StateMessage(
                Icons.Default.CloudOff, tr(R.string.market_unavailable, "Market unavailable"), error ?: tr(R.string.check_your_connection_and_try_again, "Check your connection and try again."), tint = ErrorColor,
                primary = tr(R.string.retry, "Retry") to { scope.launch { error = null; data = null; load(true) } },
                secondary = tr(R.string.add_a_repository, "Add a repository") to { showRepoDialog = true }, testTag = "market_error",
                modifier = Modifier.padding(top = 32.dp),
            )
            tab == MarketTab.REPOS -> PullToRefreshBox(isRefreshing = refreshing, onRefresh = { scope.launch { load(true) } }, modifier = Modifier.fillMaxSize()) {
                LazyColumn(Modifier.fillMaxSize().testTag("market_repos"), state = dev.asfakul.yumeiro.ui.components.ScrollMemory.list("market_repos"), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 48.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item("repo_note") {
                        Text(stringResource(R.string.found_automatically_from_cloudstreams_community), color = TextTertiary, fontSize = 11.sp, lineHeight = 15.sp)
                    }
                    // CloudStream repositories from the market plus the script repositories (Vega, Nuvio, SkyStream) the user
                    // added, each with the type detected from its manifest.
                    val rows = repos.map { dev.asfakul.yumeiro.online.RepoBrowse.Row(it.url, it.name, "CloudStream", it.origin, it.description, it.github, it.count, it.stars ?: 0) } +
                        scripts.repos.map { dev.asfakul.yumeiro.online.RepoBrowse.Row(it.url, it.name, it.ecosystem.label, "user") }
                    val types = dev.asfakul.yumeiro.online.RepoBrowse.types(rows.map { it.type })
                    val originsHere = rows.map { it.origin }.distinct()
                    val shown = dev.asfakul.yumeiro.online.RepoBrowse.repos(rows, repoSearch, repoType, repoOrigin)
                    if (types.size > 1 || originsHere.size > 1) item("repo_filters") {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.testTag("market_repo_filters")) {
                            if (types.size > 1) androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                item { OnlineChip("All types", repoType == null, { repoType = null }, Modifier.testTag("market_repo_type_all")) }
                                items(types) { t -> OnlineChip(t, repoType == t, { repoType = if (repoType == t) null else t }, Modifier.testTag("market_repo_type_" + t.lowercase())) }
                            }
                            if (originsHere.size > 1) androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                item { OnlineChip("Anyone", repoOrigin == null, { repoOrigin = null }, Modifier.testTag("market_repo_origin_all")) }
                                items(originsHere) { o ->
                                    val label = if (o == "user") tr(R.string.added_by_you, "Added by you") else dev.asfakul.yumeiro.online.MarketFacets.originLabel(o)
                                    OnlineChip(label, repoOrigin == o, { repoOrigin = if (repoOrigin == o) null else o }, Modifier.testTag("market_repo_origin_$o"))
                                }
                            }
                        }
                    }
                    if (shown.isEmpty()) item("repo_none") {
                        Text(if (repoSearch.isNotBlank()) tr(R.string.no_repository_matches, "No repository matches \"%1\$s\".", repoSearch) else tr(R.string.no_repository_of_this_kind_yet, "No repository of this kind yet."),
                            color = TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(vertical = 12.dp).testTag("market_repo_none"))
                    }
                    items(shown, key = { "r_" + it.type + it.url }) { row ->
                        val r = repos.firstOrNull { it.url == row.url && row.type == "CloudStream" }
                        if (r != null) RepoCard(r) { repoFilter = r.url; category = "All"; language = null; tab = MarketTab.DISCOVER }
                        else ScriptRepoCard(row) { onOpenScriptRepos() }
                    }
                }
            }
            else -> PullToRefreshBox(isRefreshing = refreshing, onRefresh = { scope.launch { load(true) } }, modifier = Modifier.fillMaxSize()) {
                if (visible.isEmpty() && !(tab == MarketTab.DISCOVER && category == "Short drama")) StateMessage(
                    Icons.Default.SearchOff, tr(R.string.nx_all_none_title, "Nothing here"),
                    when { query.isNotBlank() -> tr(R.string.no_extension_matches, "No extension matches \"%1\$s\".", query); tab == MarketTab.INSTALLED -> tr(R.string.you_havent_installed_any_extension_yet, "You haven't installed any extension yet."); else -> tr(R.string.no_extensions_in_this_list_yet, "No extensions in this list yet.") },
                    tint = TextSecondary, testTag = "market_empty", modifier = Modifier.padding(top = 32.dp),
                )
                else LazyColumn(Modifier.fillMaxSize().testTag("market_list"), state = dev.asfakul.yumeiro.ui.components.ScrollMemory.list("market_list"), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 48.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (tab == MarketTab.INSTALLED && updates.isNotEmpty()) item("update_all") {
                        Button(onClick = { updateAll() }, colors = ButtonDefaults.buttonColors(containerColor = WarnColor, contentColor = OnAccent), shape = yuRound(20), modifier = Modifier.fillMaxWidth().testTag("market_update_all")) {
                            Text(stringResource(R.string.update_all, updates.size), fontWeight = FontWeight.Bold)
                        }
                    }
                    // OWN-13: with the hub on, one "Yumeiro" card (Discover: All, drama, Movies, TV; Installed) instead of two.
                    val hubCard = officialHub() && repoFilter == null &&
                        ((tab == MarketTab.DISCOVER && category in setOf("All", "Short drama", "Asian drama", "Movies", "TV", "Anime")) || (tab == MarketTab.INSTALLED && query.isBlank())) &&
                        (query.isBlank() || "yumeiro all in one official drama short dramabox reelshort shortmax classics movies films documentaries cartoons public domain archive film noir anime gundam muse ani-one viz retrocrush tezuka".contains(query.trim(), true))
                    if (hubCard) item("builtin_yumeiro") { YumeiroHubCard() }
                    if (!officialHub() && tab == MarketTab.DISCOVER && repoFilter == null && (category == "All" || category == "Short drama" || category == "Asian drama") &&
                        (query.isBlank() || "yumeiro drama short dramabox reelshort shortmax".contains(query.trim(), true))
                    ) item("builtin_drama") { DramaBuiltinCard() }
                    // OWN-9: the official Yumeiro Classics source, in Discover (All / Movies) and in Installed (with Drama).
                    if (!officialHub() && dev.asfakul.yumeiro.FeatureFlags.on(context, dev.asfakul.yumeiro.FeatureFlags.Flag.OFFICIAL_CLASSICS) && repoFilter == null &&
                        ((tab == MarketTab.DISCOVER && (category == "All" || category == "Movies")) || tab == MarketTab.INSTALLED) &&
                        (query.isBlank() || "yumeiro classics movies public domain archive film noir cartoons".contains(query.trim(), true))
                    ) item("builtin_classics") { ClassicsBuiltinCard() }
                    if (!officialHub() && tab == MarketTab.INSTALLED && repoFilter == null && query.isBlank()) item("builtin_drama_installed") { DramaBuiltinCard() }
                    items(visible, key = { it.key }, contentType = { "market_card" }) { ext ->
                        MarketCard(
                            ext = ext,
                            installedVersion = installedKeys[ext.key]?.version,
                            hasUpdate = ext.key in updates,
                            busy = ext.key in engine.busy,
                            showRank = tab == MarketTab.DISCOVER && sort == MarketSort.TOP && category == "All" && language == null && repoFilter == null && query.isBlank(),
                            onInstall = { install(ext) },
                            onManage = onOpenExtensions,
                            onInfo = { infoKey = ext.key },
                        )
                    }
                    if (tab == MarketTab.DISCOVER) item("legal") {
                        Text(
                            stringResource(R.string.extensions_are_third_party_code_found),
                            color = TextTertiary, fontSize = 11.sp, lineHeight = 15.sp, modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
            }
        }
        }
    }

    if (showFilters) dev.asfakul.yumeiro.ui.components.FilterSheet(
        onDismiss = { showFilters = false },
        onReset = if (activeFilters > 0) ({ category = "All"; language = null; sort = MarketSort.TOP; repoFilter = null; originFilter = null; repoQuery = "" }) else null,
        resultCount = visible.size, tag = "market_filter_sheet",
    ) {
        dev.asfakul.yumeiro.ui.components.FilterGroup(tr(R.string.sort_by, "Sort by")) {
            MarketSort.entries.forEach { s2 -> OnlineChip(s2.label, s2 == sort, { sort = s2 }, Modifier.testTag("market_sort_${s2.name.lowercase()}")) }
        }
        dev.asfakul.yumeiro.ui.components.FilterGroup(tr(R.string.category, "Category")) {
            categories.forEach { c -> OnlineChip(c, c == category, { category = c }, Modifier.testTag("market_cat_$c")) }
        }
        if (languages.isNotEmpty()) dev.asfakul.yumeiro.ui.components.FilterGroup(tr(R.string.l10n_language, "Language")) {
            OnlineChip("Any", language == null, { language = null }, Modifier.testTag("market_language"))
            languages.take(if (showLanguages) 60 else 11).forEach { l -> OnlineChip(languageName(l), l == language, { language = l }, Modifier.testTag("market_lang_$l")) }
            if (!showLanguages && languages.size > 11) OnlineChip("+${languages.size - 11} more", false, { showLanguages = true }, Modifier.testTag("market_lang_more"))
        }
        // MKT-FILTER-1 (owner list 9): Source and Repository come from the loaded listing, with counts.
        if (origins.isNotEmpty()) dev.asfakul.yumeiro.ui.components.FilterGroup(tr(R.string.source, "Source")) {
            OnlineChip("Any", originFilter == null, { originFilter = null }, Modifier.testTag("market_source_any"))
            origins.forEach { o ->
                OnlineChip("${o.label} · ${o.count}", o.key == originFilter, {
                    originFilter = if (o.key == originFilter) null else o.key
                    // A repository outside the new source would leave an empty list.
                    if (repoFilter != null && originFilter != null && safe.none { it.origin == originFilter && it.repoUrl.equals(repoFilter, true) }) repoFilter = null
                }, Modifier.testTag("market_source_${o.key}"))
            }
        }
        if (repoFacets.size > 1 || repoFilter != null) dev.asfakul.yumeiro.ui.components.FilterGroup(tr(R.string.repository, "Repository")) {
            val many = repoFacets.size > REPO_CHIPS
            val shown = if (repoQuery.isNotBlank()) dev.asfakul.yumeiro.online.MarketFacets.search(repoFacets, repoQuery) else if (showRepos || !many) repoFacets else repoFacets.take(REPO_CHIPS)
            OnlineChip("Any", repoFilter == null, { repoFilter = null }, Modifier.testTag("market_repo_any"))
            // The picked repository stays visible even when it is not among the first chips.
            val picked = repoFilter?.let { rf -> repoFacets.firstOrNull { it.key.equals(rf, true) } }
            (listOfNotNull(picked) + shown.filter { it != picked }).forEach { f ->
                OnlineChip("${f.label} · ${f.count}", f.key.equals(repoFilter, true), {
                    repoFilter = if (f.key.equals(repoFilter, true)) null else safe.firstOrNull { it.repoUrl.equals(f.key, true) }?.repoUrl ?: f.key
                }, Modifier.testTag("market_repo_${f.label}"))
            }
            if (many && !showRepos && repoQuery.isBlank()) OnlineChip("+${repoFacets.size - REPO_CHIPS} more", false, { showRepos = true }, Modifier.testTag("market_repo_more"))
        }
        if (repoFacets.size > REPO_CHIPS) dev.asfakul.yumeiro.ui.screens.watch.WatchSearchField(
            repoQuery, { repoQuery = it }, tr(R.string.search_repositories_2, "Search %1\$s repositories", repoFacets.size), "market_repo_search",
            Modifier.fillMaxWidth().padding(top = 4.dp),
        )
    }

    infoKey?.let { k -> visible.firstOrNull { it.key == k } }?.let { ext ->
        MarketInfoSheet(
            ext = ext, installedVersion = installedKeys[ext.key]?.version, hasUpdate = ext.key in updates,
            onInstall = { install(ext) }, onManage = onOpenExtensions, onDismiss = { infoKey = null },
        )
    }
    if (showRepoDialog) InputDialog(
        title = tr(R.string.add_repository, "Add repository"), label = tr(R.string.repository_link, "Repository link"), hint = "https://…/repo.json or a GitHub repo",
        confirm = tr(R.string.add, "Add"), onDismiss = { showRepoDialog = false },
    ) { text, done ->
        scope.launch {
            // OWN-4: a Vega, SkyStream, Stremio, Aniyomi/Mihon or single-extension link works here too.
            dev.asfakul.yumeiro.sources.UniversalAdd.addFromRepoDialog(context, text)
                .onSuccess { (repo, other) ->
                    done(null); showRepoDialog = false
                    if (repo != null) {
                        AppMessages.success(context, tr(R.string.added_2, "Added %1\$s", repo.name))
                        load(true); repoFilter = repo.url; tab = MarketTab.DISCOVER
                    } else { AppMessages.success(context, other?.message ?: tr(R.string.added, "Added")); load(true) }
                }
                .onFailure { if (it is dev.asfakul.yumeiro.online.ExtensionReview.Declined) { done(null); showRepoDialog = false } else done(OnlineErrors.friendly(it)) }
        }
    }
}

@Composable
private fun RepoCard(r: ExtensionSources.RepoListing, onOpen: () -> Unit) {
    Surface(shape = yuRound(18), color = GlassFill, modifier = Modifier.fillMaxWidth().clip(yuRound(18)).clickable(onClick = onOpen).testTag("market_repo")) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(r.name, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    Spacer(Modifier.width(6.dp))
                    OriginPill(r.origin, r.verified)
                }
                Text(
                    listOfNotNull("${r.count} extension${if (r.count == 1) "" else "s"}", r.updated.takeIf { it > 0 }?.let { "updated " + relativeAge(it) }, r.github).joinToString(" · "),
                    color = TextTertiary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                r.error?.let { Text(it, color = ErrorColor, fontSize = 11.sp) }
            }
            r.stars?.takeIf { it > 0 }?.let {
                Icon(Icons.Default.Star, null, tint = dev.asfakul.yumeiro.ui.theme.StarTone, modifier = Modifier.size(14.dp))
                Text(" $it", color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** A script repository (Vega, Nuvio, SkyStream) in the Repos list; its providers are managed in Sources. */
@Composable
private fun ScriptRepoCard(r: dev.asfakul.yumeiro.online.RepoBrowse.Row, onOpen: () -> Unit) {
    Surface(shape = yuRound(18), color = GlassFill, modifier = Modifier.fillMaxWidth().clip(yuRound(18)).clickable(onClick = onOpen).testTag("market_script_repo")) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(r.name, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    Spacer(Modifier.width(6.dp))
                    Pill(r.type, SpotifyGreen)
                }
                Text(r.url, color = TextTertiary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun OriginPill(origin: String, verified: Boolean) {
    when {
        origin == "curated" || (verified && origin != "user") -> Pill(tr(R.string.curated, "Curated"), SpotifyGreen)
        origin == "community" -> Pill(tr(R.string.community, "Community"), TextSecondary)
        origin == "discovered" -> Pill(tr(R.string.discovered, "Discovered"), WarnColor)
        else -> Pill(tr(R.string.added_by_you, "Added by you"), TextSecondary)
    }
}

@Composable
private fun MarketCard(
    ext: RemoteExtension, installedVersion: Int?, hasUpdate: Boolean, busy: Boolean, showRank: Boolean,
    onInstall: () -> Unit, onManage: () -> Unit, onInfo: () -> Unit = {},
) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val rich = remember { dev.asfakul.yumeiro.FeatureFlags.on(ctx, dev.asfakul.yumeiro.FeatureFlags.Flag.EXTENSION_LABELS) }
    Surface(
        onClick = onInfo, shape = yuRound(20), color = GlassFill,
        modifier = Modifier.fillMaxWidth().testTag("market_item_${ext.internalName}"),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (showRank && ext.rank in 1..999) {
                    Text("${ext.rank}", color = if (ext.rank <= 3) SpotifyGreen else TextTertiary, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, modifier = Modifier.width(30.dp))
                }
                ExtensionIcon(ext.iconUrl)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    // F-21: shared label. Source count is only known after install, so the market leaves it out.
                    val label = remember(rich, ext.name, ext.language, ext.repoName, ext.version, ext.fileSize) {
                        dev.asfakul.yumeiro.online.ExtensionLabels.build(
                            ext.name, ext.language.takeIf { rich }, null, "CloudStream".takeIf { rich }, dev.asfakul.yumeiro.online.ExtensionLabels.repoLabel(ext.repoName, ext.repoUrl),
                            listOfNotNull("v${ext.version}", ext.fileSize?.takeIf { it > 0 }?.let { formatSize(it) }),
                        )
                    }
                    ExtensionLabelText(label, titleColor = TextPrimary, lineColor = TextTertiary) {
                        if (ext.verified) { Spacer(Modifier.width(4.dp)); Icon(Icons.Default.Verified, stringResource(R.string.curated), tint = SpotifyGreen, modifier = Modifier.size(14.dp)) }
                    }
                    // FlowRow + single-line chunks: when the trailing button grows (e.g. "Installed"),
                    // whole chunks wrap to the next line instead of breaking text letter by letter.
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("market_stats_${ext.internalName}")) {
                        ext.stars?.takeIf { it > 0 }?.let {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Star, null, tint = dev.asfakul.yumeiro.ui.theme.StarTone, modifier = Modifier.size(12.dp))
                                Text(" $it", color = TextSecondary, fontSize = 11.sp, maxLines = 1, softWrap = false)
                            }
                        }
                        if (ext.updated > 0) Text(stringResource(R.string.updated, relativeAge(ext.updated)), color = TextSecondary, fontSize = 11.sp, maxLines = 1, softWrap = false)
                        if (ext.copies > 1) Text(stringResource(R.string.in_repos, ext.copies), color = TextTertiary, fontSize = 11.sp, maxLines = 1, softWrap = false)
                    }
                }
                Spacer(Modifier.width(8.dp))
                when {
                    busy -> CircularProgressIndicator(Modifier.size(24.dp), color = SpotifyGreen, strokeWidth = 2.dp)
                    hasUpdate -> Button(onClick = onInstall, colors = ButtonDefaults.buttonColors(containerColor = WarnColor, contentColor = OnAccent), shape = yuRound(20), modifier = Modifier.testTag("market_update_${ext.internalName}")) { Text(stringResource(R.string.update)) }
                    installedVersion != null -> OutlinedButton(onClick = onManage, shape = yuRound(20), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
                        Icon(Icons.Default.Check, null, tint = SpotifyGreen, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text(stringResource(R.string.installed), color = TextPrimary, maxLines = 1, softWrap = false)
                    }
                    else -> Button(
                        onClick = onInstall, enabled = !ext.isDown && ext.apiVersion <= OnlineRuntime.API_VERSION,
                        colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = OnAccent), shape = yuRound(20),
                        modifier = Modifier.testTag("market_install_${ext.internalName}"),
                    ) { Text(if (ext.isDown) tr(R.string.down, "Down") else tr(R.string.install, "Install")) }
                }
            }
            ext.description?.takeIf { it.isNotBlank() }?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, color = TextSecondary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 16.sp)
            }
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Pill(ext.statusLabel, when (ext.status) { 0 -> ErrorColor; 2, 3 -> WarnColor; else -> SpotifyGreen })
                // F-21: the language is the chip next to the name now; keep a pill only when it isn't a code.
                ext.language?.takeIf { it.isNotBlank() && (!rich || dev.asfakul.yumeiro.online.ExtensionLabels.langCode(it) == null) }?.let { Pill(it.uppercase(), TextSecondary) }
                ext.categories.take(3).forEach { Pill(it, TextSecondary) }
                if (ext.origin != "curated") OriginPill(ext.origin, ext.verified)
                if (ext.apiVersion > OnlineRuntime.API_VERSION) Pill(tr(R.string.needs_app_update, "Needs app update"), ErrorColor)
                if (ext.compatNote != null) Pill(tr(R.string.may_not_work, "May not work"), WarnColor)
            }
            ext.compatNote?.let {
                Spacer(Modifier.height(6.dp))
                Text(it, color = WarnColor, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 14.sp)
            }
        }
    }
}

private fun languageName(code: String): String =
    runCatching { java.util.Locale.forLanguageTag(code).getDisplayLanguage(java.util.Locale.ENGLISH).takeIf { it.isNotBlank() && !it.equals(code, true) } }.getOrNull()
        ?.let { "$it (${code.uppercase()})" } ?: code.uppercase()

internal fun formatSize(bytes: Long): String = when {
    bytes <= 0 -> "—"
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    else -> String.format(java.util.Locale.US, "%.1f MB", bytes / 1048576.0)
}

/** What the market derives from the listing (computed off the main thread). */
private data class MarketDerived(
    val safe: List<RemoteExtension> = emptyList(),
    val updates: Map<String, RemoteExtension> = emptyMap(),
    val categories: List<String> = listOf("All"),
    val languages: List<String> = emptyList(),
    val origins: List<dev.asfakul.yumeiro.online.MarketFacets.Facet> = emptyList(),
)

/** Repository chips shown before "+N more". */
private const val REPO_CHIPS = 8

/** The market cards for the current tab, filters, search and sort. Pure, runs on a background thread. */
private fun marketVisible(
    safe: List<RemoteExtension>, query: String, tab: MarketTab, category: String, language: String?, sort: MarketSort,
    repoFilter: String?, installedKeys: Set<String>, updates: Set<String>, originFilter: String? = null,
): List<RemoteExtension> {
    val q = query.trim()
    val base = safe.asSequence()
    return (if (tab == MarketTab.INSTALLED) base.filter { it.key in installedKeys }
        // One card per extension unless browsing a single repository or searching; a picked source shows its own copy.
        else dev.asfakul.yumeiro.online.MarketFacets.bySource(base, originFilter) { it.primary || repoFilter != null || q.isNotEmpty() || it.key in installedKeys })
        .filter { repoFilter == null || it.repoUrl.equals(repoFilter, true) }
        .filter { category == "All" || category in it.categories }
        .filter { language == null || it.language.equals(language, true) }
        .filter { q.isEmpty() || it.name.contains(q, true) || it.internalName.contains(q, true) || it.description.orEmpty().contains(q, true) || it.repoName.contains(q, true) || it.authors.any { a -> a.contains(q, true) } }
        .let { seq ->
            when (sort) {
                MarketSort.TOP -> seq.sortedWith(compareByDescending<RemoteExtension> { it.key in updates }.thenBy { it.isDown }.thenByDescending { it.score }.thenByDescending { it.stars ?: 0 }.thenBy { it.name.lowercase() })
                MarketSort.UPDATED -> seq.sortedByDescending { it.updated }
                MarketSort.NAME -> seq.sortedBy { it.name.lowercase() }
            }
        }
        .toList()
}
