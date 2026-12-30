/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.sources

import dev.asfakul.yumeiro.l10n.tr
import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.ui.components.TsukiDialog
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.online.OnlineErrors
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.online.OnlineSettings
import dev.asfakul.yumeiro.sources.js.JsSources
import dev.asfakul.yumeiro.sources.servers.DlnaTree
import dev.asfakul.yumeiro.sources.servers.HomeServers
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.servers.PlexClient
import dev.asfakul.yumeiro.sources.stremio.StremioAddons
import dev.asfakul.yumeiro.sources.tachiyomi.AniyomiProvider
import dev.asfakul.yumeiro.sources.tachiyomi.TachiyomiExtensions
import dev.asfakul.yumeiro.ui.components.AppMessages
import dev.asfakul.yumeiro.ui.components.PillTabRow
import dev.asfakul.yumeiro.ui.components.SubPageHeader
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.OnAccent
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import dev.asfakul.yumeiro.ui.theme.yuRound

/**
 * One place for every source ecosystem besides CloudStream: Aniyomi (anime) and Mihon (manga)
 * extension repos, Stremio add-ons, Mangayomi-style JavaScript sources and home servers.
 * Everything runs on the device; nothing here needs a Yumeiro server.
 */
@Composable
fun SourcesHubScreen(onBack: () -> Unit, initialTab: Int = -1, onOpenCloudStream: (() -> Unit)? = null, onOpenNovels: (() -> Unit)? = null) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { dev.asfakul.yumeiro.sources.Bridges.start(context.applicationContext) }
    // GROUP D: a stack of pages (overview → ecosystem → Browse / Repositories) instead of tabs inside tabs.
    var keys by rememberSaveable { mutableStateOf(SourcesNav.save(SourcesNav.start(initialTab))) }
    var lastOpened by rememberSaveable { mutableStateOf<String?>(null) }
    val stack = SourcesNav.restore(keys)
    fun go(r: SourceRoute) {
        if (r.part == null && r.page != SourcePage.HOME) lastOpened = r.page.name
        keys = SourcesNav.save(SourcesNav.push(SourcesNav.restore(keys), r))
    }
    fun up() { val p = SourcesNav.pop(SourcesNav.restore(keys)); if (p == null) onBack() else keys = SourcesNav.save(p) }
    val depth: (SourceRoute) -> Int = { if (it.page == SourcePage.HOME) 0 else if (it.part == null) 1 else 2 }

    dev.asfakul.yumeiro.ui.components.TabSwap(stack.last(), depth, Modifier.fillMaxSize().testTag("sources_hub"), label = "sources_page") { r ->
        val nav = SourcesPageNav(r, ::up, ::go)
        Column(Modifier.fillMaxSize().testTag(r.tag)) {
            when (r.page) {
                SourcePage.HOME -> HomePage(nav, lastOpened?.let { n -> runCatching { SourcePage.valueOf(n) }.getOrNull() }, onOpenCloudStream, onOpenNovels)
                SourcePage.ANIYOMI -> TachiyomiTab(TachiyomiExtensions.Kind.ANIME, nav)
                SourcePage.MIHON -> TachiyomiTab(TachiyomiExtensions.Kind.MANGA, nav)
                SourcePage.STREMIO -> StremioTab(nav)
                SourcePage.JS -> JsTab(nav)
                SourcePage.SCRIPTS -> { nav.Header(tr(R.string.script_repos, "Script repos"), tr(R.string.vega_provider_repositories, "Vega provider repositories")); ScriptReposTab() }
                SourcePage.SERVERS -> ServersTab(nav)
                SourcePage.WEBSITES -> WebsitesTab(nav)
            }
        }
    }
}

/** What a page needs to move around the Source page flow. */
internal class SourcesPageNav(val route: SourceRoute, val up: () -> Unit, val go: (SourceRoute) -> Unit) {
    fun open(part: HubPart) = go(SourceRoute(route.page, part))
}

@Composable
internal fun SourcesPageNav.Header(title: String, subtitle: String? = null, actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {}) {
    SubPageHeader(title = title, onBack = up, subtitle = subtitle, actions = actions)
}

@Composable
private fun HomePage(nav: SourcesPageNav, lastOpened: SourcePage?, onOpenCloudStream: (() -> Unit)?, onOpenNovels: (() -> Unit)?) {
    val context = LocalContext.current
    var any by rememberSaveable { mutableStateOf(false) }
    nav.Header(tr(R.string.ext_providers, "Providers"), tr(R.string.extensions_add_ons_and_home_servers, "Extensions, add-ons and home servers")) {
        dev.asfakul.yumeiro.ui.components.AddIconButton(tr(R.string.add_anything, "Add anything"), "sources_add_any", { any = true })
        dev.asfakul.yumeiro.ui.components.HelpIconButton(tr(R.string.about_sources, "About sources"), SourcesNav.HOME_HELP, "sources_help")
    }
    if (any) UniversalAddDialog(onDismiss = { any = false }, onServer = { out -> AppMessages.show(context, out.message); any = false; nav.go(SourceRoute(SourcePage.SERVERS)) })
    androidx.compose.runtime.CompositionLocalProvider(LocalProvidersAdd provides { any = true }) {
        SourcesHome(lastOpened, onOpenCloudStream, onOpenNovels) { nav.go(SourceRoute(it)) }
    }
}

/** Last fetched repository listings, so going Installed → Browse → back does not refetch every index. */
internal object HubAvailable {
    val tachi = java.util.concurrent.ConcurrentHashMap<String, List<TachiyomiExtensions.Available>>()
    @Volatile var js: Pair<Int, List<JsSources.Entry>>? = null
}

// region shared bits

@Composable
internal fun HubCard(
    title: String,
    subtitle: String?,
    modifier: Modifier = Modifier,
    badge: String? = null,
    warning: String? = null,
    trailing: @Composable () -> Unit = {},
) {
    Surface(shape = yuRound(18), color = GlassFill, modifier = modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, color = TextPrimary, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (badge != null) {
                        Spacer(Modifier.width(8.dp))
                        Surface(shape = yuRound(8), color = SpotifyGreen.copy(alpha = 0.16f)) {
                            Text(badge, color = SpotifyGreen, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                        }
                    }
                }
                if (!subtitle.isNullOrBlank()) Text(subtitle, color = TextTertiary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (warning != null) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                    Icon(Icons.Default.Warning, null, tint = dev.asfakul.yumeiro.ui.theme.WarnTone, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(warning, color = dev.asfakul.yumeiro.ui.theme.WarnTone, fontSize = 11.sp, maxLines = 3)
                }
            }
            trailing()
        }
    }
}

@Composable
internal fun SectionTitle(text: String, hint: String? = null, action: Pair<String, () -> Unit>? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(text, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            if (hint != null) Text(hint, color = TextTertiary, fontSize = 11.sp)
        }
        if (action != null) TextButton(onClick = action.second) { Text(action.first, color = SpotifyGreen) }
    }
}

/** GROUP C: "Your repositories" with + (add sheet) and ? (what this tab is) instead of a link box and a paragraph. */
@Composable
internal fun RepoHeader(hint: String, tagPrefix: String, addLabel: String, helpTitle: String, helpText: String, onAdd: () -> Unit) {
    dev.asfakul.yumeiro.ui.components.YuSectionHeader(tr(R.string.your_repositories, "Your repositories"), hint) {
        dev.asfakul.yumeiro.ui.components.AddIconButton(addLabel, tagPrefix + "_add_plus", onAdd)
        dev.asfakul.yumeiro.ui.components.HelpIconButton(helpTitle, helpText, tagPrefix + "_help")
    }
}

/** GROUP C: a list heading with a search icon (slim field only while open) and a refresh icon. */
@Composable
internal fun BrowseHeader(
    title: String, hint: String, searchOpen: Boolean, query: String,
    onSearch: (Boolean) -> Unit, onQuery: (String) -> Unit, placeholder: String, onRefresh: () -> Unit,
) {
    Column {
        dev.asfakul.yumeiro.ui.components.YuSectionHeader(title, hint) {
            dev.asfakul.yumeiro.ui.components.SearchIconButton(searchOpen || query.isNotEmpty(), { onSearch(!(searchOpen || query.isNotEmpty())) }, "hub_filter_open", tr(R.string.search_2, "Search %1\$s", title).lowercase().replaceFirstChar { it.uppercase() })
            IconButton(onClick = onRefresh, modifier = Modifier.testTag("hub_refresh")) { Icon(Icons.Default.Refresh, stringResource(R.string.refresh), tint = TextSecondary) }
        }
        dev.asfakul.yumeiro.ui.components.HeaderSearchField(searchOpen || query.isNotEmpty(), query, onQuery, placeholder, "hub_filter", horizontalPadding = 0.dp)
    }
}

@Composable
internal fun UrlDialog(title: String, hint: String, examples: String?, onDismiss: () -> Unit, onSubmit: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    TsukiDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(text, { text = it }, singleLine = true, label = { Text(hint) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), modifier = Modifier.fillMaxWidth().testTag("hub_url_field"))
                if (examples != null) Text(examples, color = TextTertiary, fontSize = 12.sp)
            }
        },
        confirmButton = { TextButton(onClick = { if (text.isNotBlank()) onSubmit(text.trim()) }, enabled = text.isNotBlank()) { Text(stringResource(R.string.add)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

private fun LazyListScope.note(key: String, text: String) = item(key) {
    Text(text, color = TextTertiary, fontSize = 12.sp, modifier = Modifier.padding(vertical = 4.dp))
}

private fun afterChange() = OnlineRepository.refreshAfterExtensionChange()

// endregion

// region Aniyomi / Mihon

/** r73 item 50: the "Open site in the app" button of an installed Aniyomi/Mihon/Tsundoku extension (a menu when its sources use several sites). */
@Composable
internal fun TachiOpenSite(e: TachiyomiExtensions.Installed) {
    val context = LocalContext.current
    var pick by remember { mutableStateOf(false) }
    fun open(site: String) {
        dev.asfakul.yumeiro.online.web.BrowserCheck.openSite(site) { ok ->
            if (ok) {
                dev.asfakul.yumeiro.online.OnlineRepository.clearCaches()
                dev.asfakul.yumeiro.ui.components.AppMessages.success(context, tr(R.string.site_opened_reload, "%1\$s will reload with this visit", e.name))
            }
        }
    }
    androidx.compose.foundation.layout.Box {
        IconButton(onClick = { if (e.sites.size == 1) open(e.sites[0]) else pick = true }, modifier = Modifier.testTag("tachi_open_site_${e.pkg}")) {
            Icon(Icons.Default.Language, tr(R.string.open_site_in_app, "Open site in the app"), tint = TextSecondary)
        }
        dev.asfakul.yumeiro.ui.components.YuMenu(expanded = pick, onDismissRequest = { pick = false }) {
            e.sites.forEach { site ->
                dev.asfakul.yumeiro.ui.components.YuMenuItem(text = { Text(runCatching { java.net.URI(site).host }.getOrNull() ?: site) },
                    leadingIcon = { Icon(Icons.Default.Language, null) }, onClick = { pick = false; open(site) })
            }
        }
    }
}

@Composable
private fun TachiyomiTab(kind: TachiyomiExtensions.Kind, nav: SourcesPageNav) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by TachiyomiExtensions.state.collectAsState()
    val adult by OnlineSettings.adult.collectAsState()
    val repos = state.repos.filter { it.kind == kind }
    val installed = remember(state.installed, kind) { state.installed.filter { it.kind == kind } }
    val pendingTrust = remember(installed, kind, adult) {
        TachiyomiExtensions.pendingTrust(installed, kind, adult)
    }
    var review by remember(kind) { mutableStateOf<List<TachiyomiExtensions.Installed>?>(null) }
    var trusting by remember(kind) { mutableStateOf(false) }
    var installMode by remember(kind) { mutableStateOf(TachiyomiExtensions.installMode(context)) }
    val cacheKey = kind.name + "/" + repos.size
    var available by remember(kind) { mutableStateOf(HubAvailable.tachi[cacheKey] ?: emptyList()) }
    var loading by remember { mutableStateOf(false) }
    val installQueue by TachiyomiExtensions.installQueue.collectAsState()
    var trustingPackages by remember(kind) { mutableStateOf(emptySet<String>()) }
    val availableToTrust = pendingTrust.filter { it.pkg !in installQueue && it.pkg !in trustingPackages }
    var query by remember { mutableStateOf("") }
    var trustAsk by remember { mutableStateOf<TachiyomiExtensions.Installed?>(null) }
    var settingsSource by remember { mutableStateOf<AniyomiProvider?>(null) }
    var settingsChoices by remember { mutableStateOf<List<AniyomiProvider>>(emptyList()) }
    val sourceHub by SourceHub.state.collectAsState()
    var installModeDialog by rememberSaveable(kind) { mutableStateOf(false) }
    var addOpen by rememberSaveable(kind) { mutableStateOf(false) }
    var searchOpen by rememberSaveable(kind) { mutableStateOf(false) }
    val kTag = "hub_tachiyomi_${kind.name.lowercase()}"

    suspend fun refresh() {
        loading = true
        available = runCatching { TachiyomiExtensions.available(context, kind) }.getOrDefault(available)
        HubAvailable.tachi[kind.name + "/" + TachiyomiExtensions.state.value.repos.count { it.kind == kind }] = available
        loading = false
    }
    LaunchedEffect(kind, repos.size) { if (repos.isNotEmpty() && HubAvailable.tachi[cacheKey] == null) refresh() }
    suspend fun addRepo(url: String): Boolean {
        loading = true
        val r = TachiyomiExtensions.addRepo(context, url, kind)
        r.onSuccess { AppMessages.success(context, tr(R.string.repository_added_extensions, "Repository added · %1\$s extensions", it)); refresh() }
            .onFailure { AppMessages.error(context, OnlineErrors.friendly(it), "Retry") { scope.launch { addRepo(url) } } }
        loading = false
        return r.isSuccess
    }
    fun addRepoUrl(url: String) { scope.launch { addRepo(url) } }

    val installedPkgs = installed.associateBy { it.pkg }
    val animeProviders = if (kind == TachiyomiExtensions.Kind.ANIME) {
        sourceHub.video["aniyomi"].orEmpty().filterIsInstance<AniyomiProvider>()
    } else emptyList()
    val shown = available
        .filter { adult || it.entry.nsfw == 0 }
        .filter { query.isBlank() || it.displayName.contains(query, true) || it.entry.lang.equals(query, true) }
        .sortedBy { it.displayName.lowercase() }
    // GROUP D: Installed is the page; Browse and Repositories open as their own pages (no inner tab row).
    val part = nav.route.part ?: HubPart.INSTALLED
    val updates = TachiyomiExtensions.updatesFrom(installed, available.associateBy { it.entry.pkg }).size
    val help = (if (kind == TachiyomiExtensions.Kind.ANIME) "Compatible Aniyomi anime extensions can be installed privately or through Android. Their trusted sources appear in Videos → Online."
        else "Compatible Mihon / Tachiyomi manga extensions can be installed privately or through Android. Their trusted sources appear in Manga.") +
        "\n\nAdd a repository with +: GitHub repo links, raw links or the index.min.json URL. Only add repositories you trust."
    val page = if (kind == TachiyomiExtensions.Kind.ANIME) tr(R.string.aniyomi, "Aniyomi") else tr(R.string.mihon, "Mihon")

    Column(Modifier.fillMaxSize()) {
        nav.Header(
            when (part) { HubPart.BROWSE -> tr(R.string.browse, "Browse"); HubPart.REPOS -> tr(R.string.repositories, "Repositories"); else -> page },
            when (part) { HubPart.INSTALLED -> "${kind.label.replaceFirstChar { it.uppercase() }} extensions"; else -> page },
        ) {
            dev.asfakul.yumeiro.ui.components.AddIconButton(tr(R.string.add_a_repository_2, "Add a %1\$s repository", kind.label), kTag + "_add_plus", { addOpen = true })
            dev.asfakul.yumeiro.ui.components.HelpIconButton(tr(R.string.about_extensions, "About %1\$s extensions", kind.label), help, kTag + "_help", guide = if (kind == TachiyomiExtensions.Kind.ANIME) dev.asfakul.yumeiro.ui.screens.settings.SetupGuides.aniyomi else dev.asfakul.yumeiro.ui.screens.settings.SetupGuides.mihon)
        }
        if (loading || trusting || installQueue.isNotEmpty() || trustingPackages.isNotEmpty()) LinearProgressIndicator(color = SpotifyGreen, trackColor = GlassFill, modifier = Modifier.fillMaxWidth())
        LazyColumn(Modifier.fillMaxSize().testTag("hub_tachiyomi_${kind.name.lowercase()}"), state = dev.asfakul.yumeiro.ui.components.ScrollMemory.list("hub_tachiyomi_" + kind.name + part.tag), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 48.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (part) {
                HubPart.INSTALLED -> {
                    item("go") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SubPageLink(
                                "src_install_mode",
                                "Extension install mode",
                                "${installMode.label} · updates keep their current mode",
                            ) { installModeDialog = true }
                            SubPageLink("src_go_browse", tr(R.string.browse_extensions, "Browse extensions"),
                                if (repos.isEmpty()) tr(R.string.add_a_repository_first, "Add a repository first") else "${available.size} available" + if (updates > 0) " · $updates updates" else "") { nav.open(HubPart.BROWSE) }
                            SubPageLink("src_go_repos", tr(R.string.repositories, "Repositories"), "${repos.size} added · Discover more") { nav.open(HubPart.REPOS) }
                        }
                    }
                    item(key = "installed", contentType = "header") {
                        SectionTitle(tr(R.string.installed, "Installed"), "${installed.size}")
                        if (pendingTrust.isNotEmpty() || trusting) {
                            TextButton(
                                onClick = { review = availableToTrust },
                                enabled = !trusting && availableToTrust.isNotEmpty() && state.ready,
                                modifier = Modifier.testTag(kTag + "_trust_all"),
                            ) {
                                Icon(Icons.Default.Verified, null, tint = SpotifyGreen)
                                Spacer(Modifier.width(8.dp))
                                Text(if (trusting) stringResource(R.string.plus_trusting)
                                    else stringResource(R.string.plus_trust_all, availableToTrust.size), color = SpotifyGreen)
                            }
                        }
                    }
                    if (installed.isEmpty()) item("noinst") {
                        HubEmpty(tr(R.string.nothing_installed_yet, "Nothing installed yet."), if (repos.isEmpty()) tr(R.string.add_a_repository, "Add a repository") to { nav.open(HubPart.REPOS) } else tr(R.string.browse_extensions, "Browse extensions") to { nav.open(HubPart.BROWSE) })
                    }
                    items(installed, key = { "i" + it.pkg }, contentType = { "installed_apk" }) { e ->
                        val lang = (e.languages + available.firstOrNull { it.entry.pkg == e.pkg }?.entry?.lang.orEmpty())
                            .filter { it.isNotBlank() }.distinct().joinToString(" / ") { extensionLanguageLabel(it) }
                        val configurable = animeProviders.filter { it.source.id in e.sourceIds && it.hasSettings }
                        HubCard(
                            title = e.name,
                            subtitle = listOfNotNull(
                                lang.takeIf { it.isNotBlank() },
                                "v${e.versionName}",
                                "${e.sources} source${if (e.sources == 1) "" else "s"}",
                                "18+".takeIf { e.nsfw },
                                if (e.installedInAndroid) "Android APK" else "YumePlus",
                            ).joinToString(" · "),
                            badge = if (e.trusted) tr(R.string.trusted, "Trusted") else null,
                            warning = e.error ?: if (!e.trusted) tr(R.string.not_trusted_yet_its_code_wont, "Not trusted yet. Its code won't run until you trust it.") else null,
                        ) {
                            if (configurable.isNotEmpty()) IconButton(onClick = {
                                if (configurable.size == 1) settingsSource = configurable.single() else settingsChoices = configurable
                            }) { Icon(Icons.Default.Settings, "Source settings", tint = TextSecondary) }
                            if (!e.trusted && e.signature != null) TextButton(onClick = { trustAsk = e }, enabled = !trusting && e.pkg !in installQueue && e.pkg !in trustingPackages) { Text(stringResource(R.string.trust), color = SpotifyGreen) }
                            if (e.trusted && e.sites.isNotEmpty()) TachiOpenSite(e)
                            IconButton(onClick = { scope.launch {
                                try {
                                    TachiyomiExtensions.uninstall(context, e.pkg)
                                    afterChange()
                                } catch (error: Exception) {
                                    if (error !is kotlinx.coroutines.CancellationException) AppMessages.error(context, OnlineErrors.friendly(error))
                                }
                            } }) { Icon(Icons.Default.Delete, stringResource(R.string.uninstall), tint = TextSecondary) }
                        }
                    }
                }
                HubPart.BROWSE -> {
                    if (repos.isEmpty()) item("nobrowse") { HubEmpty(tr(R.string.add_a_repository_first_its_extensions, "Add a repository first; its extensions are listed here."), tr(R.string.add_a_repository, "Add a repository") to { nav.open(HubPart.REPOS) }) }
                    else {
                        item("available") {
                            BrowseHeader(tr(R.string.available, "Available"), "${shown.size} in your ${repos.size} repositor${if (repos.size == 1) "y" else "ies"}", searchOpen, query,
                                onSearch = { searchOpen = it; if (!it) query = "" }, onQuery = { query = it }, placeholder = tr(R.string.name_or_language_en_ja, "Name or language (en, ja…)")) { scope.launch { refresh() } }
                        }
                        if (shown.isEmpty() && !loading) note("noavail", if (query.isBlank()) tr(R.string.your_repositories_list_nothing_for_this, "Your repositories list nothing for this app yet. Pull Refresh or add another repository.") else tr(R.string.nothing_matches_2, "Nothing matches \"%1\$s\".", query))
                        items(shown.take(400), key = { "a" + it.repo.url + it.entry.pkg }) { a ->
                            val have = installedPkgs[a.entry.pkg]
                            val upd = have != null && TachiyomiExtensions.isUpdate(have, a)
                            HubCard(a.displayName, "${extensionLanguageLabel(a.entry.lang)} · v${a.entry.version}" + (if (a.entry.nsfw == 1) " · 18+" else ""), badge = if (have != null && !upd) tr(R.string.installed, "Installed") else null) {
                                if (have == null || upd) Button(
                                    onClick = {
                                            if (a.entry.pkg in installQueue || a.entry.pkg in trustingPackages) return@Button
                                            scope.launch {
                                            try {
                                                TachiyomiExtensions.install(context, a)
                                                    .onSuccess {
                                                        AppMessages.success(context, if (upd) "${a.displayName} updated" else "${a.displayName} installed")
                                                    }
                                                    .onFailure { error ->
                                                        if (!dev.asfakul.yumeiro.online.ExtensionJobs.isCancel(error)) {
                                                            if (error is TachiyomiExtensions.InstallPermissionRequiredException) {
                                                                AppMessages.error(context, OnlineErrors.friendly(error), "Open settings") {
                                                                    runCatching { context.startActivity(dev.asfakul.yumeiro.update.ApkInstaller.unknownSourcesSettingsIntent(context)) }
                                                                }
                                                            } else AppMessages.error(context, OnlineErrors.friendly(error))
                                                        }
                                                    }
                                            } catch (error: Throwable) {
                                                if (error is kotlinx.coroutines.CancellationException || error is OutOfMemoryError) throw error
                                                AppMessages.error(context, OnlineErrors.friendly(error))
                                            }
                                        }
                                    },
                                    enabled = a.entry.pkg !in installQueue && a.entry.pkg !in trustingPackages,
                                    colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = OnAccent), shape = yuRound(20),
                                ) {
                                    val state = installQueue[a.entry.pkg]
                                    val label = when {
                                        state?.percent == 100 -> "Instalando…"
                                        state?.percent == 99 -> "Preparado"
                                        state?.percent != null -> "${state.percent}%"
                                        state?.active == true -> "Descargando…"
                                        state != null -> "En cola"
                                        upd -> tr(R.string.update, "Update")
                                        else -> tr(R.string.install, "Install")
                                    }
                                    Text(label)
                                }
                            }
                        }
                    }
                }
                HubPart.REPOS -> {
                    item("repos") { SectionTitle(tr(R.string.your_repositories, "Your repositories"), "${repos.size} added") }
                    if (repos.isEmpty()) note("norepo", tr(R.string.no_repositories_yet_tap_to_add_2, "No repositories yet. Tap + to add a link, or pick one from Discover below."))
                    items(repos, key = { "r" + it.url }) { r ->
                        HubCard(r.name.ifBlank { r.url }, r.url) {
                            IconButton(onClick = { scope.launch { TachiyomiExtensions.removeRepo(context, r.url); available = available.filterNot { it.repo.url == r.url } } }) {
                                Icon(Icons.Default.Delete, stringResource(R.string.remove_2), tint = TextSecondary)
                            }
                        }
                    }
                    item("market") {
                        val repoUrls = repos.map { it.url }.toSet()
                        RepoMarket(
                            kind = if (kind == TachiyomiExtensions.Kind.ANIME) dev.asfakul.yumeiro.sources.SourceMarket.Kind.ANIYOMI else dev.asfakul.yumeiro.sources.SourceMarket.Kind.MIHON,
                            label = kind.label,
                            isAdded = { runCatching { TachiyomiExtensions.normalizeRepo(it) in repoUrls }.getOrDefault(false) },
                            startExpanded = repos.isEmpty(),
                            onAdd = { addRepoUrl(it) },
                        )
                    }
                }
            }
        }
    }
    if (addOpen) dev.asfakul.yumeiro.ui.components.AddLinkSheet(
        "Add a ${kind.label} repository", "https://…/index.min.json", "GitHub repo links, raw links or the index.min.json URL. Only add repositories you trust.",
        kTag + "_add", onDismiss = { addOpen = false }, onAdd = { addRepo(it) },
    )
    if (installModeDialog) TsukiDialog(
        onDismissRequest = { installModeDialog = false },
        title = { Text("Extension install mode") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Choose how new Mihon/Aniyomi APKs are installed. Existing extensions and their updates keep their current mode.")
                TextButton(onClick = {
                    installMode = TachiyomiExtensions.InstallMode.PRIVATE
                    TachiyomiExtensions.setInstallMode(context, installMode)
                    installModeDialog = false
                }) { Text(stringResource(R.string.plus_inside)) }
                TextButton(onClick = {
                    installMode = TachiyomiExtensions.InstallMode.ANDROID
                    TachiyomiExtensions.setInstallMode(context, installMode)
                    installModeDialog = false
                }) { Text("Install APK with Android") }
            }
        },
        confirmButton = { TextButton(onClick = { installModeDialog = false }) { Text(stringResource(R.string.done)) } },
    )
    review?.let { reviewed ->
        val batch = reviewed.filter { it.pkg !in installQueue && it.pkg !in trustingPackages }
        val resultFormat = stringResource(R.string.plus_trust_done)
        TsukiDialog(
            tone = dev.asfakul.yumeiro.ui.components.DialogTone.WARNING,
            onDismissRequest = { review = null },
            icon = { Icon(Icons.Default.Verified, null) },
            title = { Text(stringResource(R.string.plus_trust_title, batch.size)) },
            text = {
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 300.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item(key = "warning", contentType = "warning") { Text(stringResource(R.string.plus_trust_info)) }
                    items(batch, key = { it.pkg }, contentType = { "signer" }) { item ->
                        Column {
                            Text(item.name, fontWeight = FontWeight.Bold)
                            Text(item.pkg, color = TextSecondary, fontSize = 12.sp)
                            Text("SHA-256 · " + item.signature.orEmpty().chunked(2).joinToString(":").uppercase(),
                                color = TextTertiary, fontSize = 11.sp)
                        }
                    }
                }
            },
            confirmButton = { TextButton(enabled = batch.isNotEmpty(), onClick = {
                review = null
                trusting = true
                dev.asfakul.yumeiro.online.ExtensionJobs.launch {
                    try {
                        val loaded = TachiyomiExtensions.trustBatch(context.applicationContext, batch)
                        if (loaded > 0) afterChange()
                        val message = resultFormat.format(loaded, batch.size - loaded)
                        if (loaded == batch.size) AppMessages.success(context, message) else AppMessages.error(context, message)
                    } finally { trusting = false }
                }
            }) { Text(stringResource(R.string.plus_trust_all, batch.size)) } },
            dismissButton = { TextButton(onClick = { review = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    trustAsk?.let { e ->
        TsukiDialog(
            tone = dev.asfakul.yumeiro.ui.components.DialogTone.WARNING,
            onDismissRequest = { trustAsk = null },
            icon = { Icon(Icons.Default.Verified, null) },
            title = { Text(stringResource(R.string.trust_2, e.name)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.extensions_are_code_from_other_people))
                    Text(stringResource(R.string.signing_key_sha_256), color = TextTertiary, fontSize = 12.sp)
                    Text(e.signature.orEmpty().chunked(2).joinToString(":").uppercase(), fontSize = 11.sp, color = TextSecondary)
                }
            },
            confirmButton = { TextButton(onClick = {
                val sig = e.signature ?: return@TextButton
                trustAsk = null
                if (e.pkg in TachiyomiExtensions.installQueue.value || e.pkg in trustingPackages) return@TextButton
                trustingPackages = trustingPackages + e.pkg
                dev.asfakul.yumeiro.online.ExtensionJobs.launch {
                    try {
                        TachiyomiExtensions.trust(context, e.pkg, sig)
                        afterChange()
                        AppMessages.success(context, "${e.name} trusted")
                    } catch (error: Throwable) {
                        if (error is kotlinx.coroutines.CancellationException || error is OutOfMemoryError) throw error
                        AppMessages.error(context, OnlineErrors.friendly(error))
                    } finally { trustingPackages = trustingPackages - e.pkg }
                }
            }) { Text(stringResource(R.string.trust)) } },
            dismissButton = { TextButton(onClick = { trustAsk = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (settingsChoices.isNotEmpty()) TsukiDialog(
        onDismissRequest = { settingsChoices = emptyList() },
        title = { Text("Source settings") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                settingsChoices.forEach { provider ->
                    TextButton(onClick = { settingsChoices = emptyList(); settingsSource = provider }) {
                        Text(provider.name, color = SpotifyGreen)
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = { settingsChoices = emptyList() }) { Text(stringResource(R.string.cancel)) } },
        confirmButton = { TextButton(onClick = { settingsChoices = emptyList() }) { Text(stringResource(R.string.done)) } },
    )
    settingsSource?.let { provider ->
        dev.asfakul.yumeiro.ui.screens.manga.AniyomiSourceSettingsSheet(provider) { settingsSource = null }
    }
}

internal fun extensionLanguageLabel(raw: String): String {
    val key = dev.asfakul.yumeiro.fork.ExploreSourceSections.languageKey(raw)
    return listOfNotNull(
        dev.asfakul.yumeiro.fork.ExploreSourceSections.flag(key).takeIf { it.isNotBlank() },
        dev.asfakul.yumeiro.fork.ExploreSourceSections.languageName(key),
    ).joinToString(" ")
}

// endregion

// region Stremio

@Composable
private fun StremioTab(nav: SourcesPageNav) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val addons by StremioAddons.addons.collectAsState()
    var busy by remember { mutableStateOf(false) }
    suspend fun addAddon(url: String): Boolean {
        busy = true
        val r = StremioAddons.add(context, url)
        r.onSuccess { AppMessages.success(context, "${it.name} added"); afterChange() }
            .onFailure { AppMessages.error(context, OnlineErrors.friendly(it), "Retry") { scope.launch { addAddon(url) } } }
        busy = false
        return r.isSuccess
    }
    fun addUrl(url: String) { scope.launch { addAddon(url) } }
    // GROUP D: add-ons have no repositories: the page is "Your add-ons", "Get add-ons" opens as a page.
    var addOpen by rememberSaveable { mutableStateOf(false) }
    val part = nav.route.part ?: HubPart.INSTALLED
    Column(Modifier.fillMaxSize()) {
        nav.Header(if (part == HubPart.BROWSE) tr(R.string.get_add_ons, "Get add-ons") else tr(R.string.stremio, "Stremio"), if (part == HubPart.BROWSE) tr(R.string.stremio, "Stremio") else tr(R.string.catalogs_and_streams, "Catalogs and streams")) {
            dev.asfakul.yumeiro.ui.components.AddIconButton(tr(R.string.add_a_stremio_add_on, "Add a Stremio add-on"), "hub_stremio_add_plus", { addOpen = true })
            dev.asfakul.yumeiro.ui.components.HelpIconButton(tr(R.string.about_stremio_add_ons, "About Stremio add-ons"),
                tr(R.string.stremio_add_ons_give_catalogs_movies, "Stremio add-ons give catalogs (movies, series, channels, sports, anime) and streams. Pick one from Get add-ons or add any add-on's manifest link with +. HTTP streams and subtitles are supported; torrent-only streams are skipped."),
                "hub_stremio_help", guide = dev.asfakul.yumeiro.ui.screens.settings.SetupGuides.stremio)
        }
        if (busy) LinearProgressIndicator(color = SpotifyGreen, trackColor = GlassFill, modifier = Modifier.fillMaxWidth())
        LazyColumn(Modifier.fillMaxSize().testTag("hub_stremio"), state = dev.asfakul.yumeiro.ui.components.ScrollMemory.list("hub_stremio" + part.tag), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 48.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (part == HubPart.INSTALLED) {
                item("go") { SubPageLink("src_go_browse", tr(R.string.get_add_ons, "Get add-ons"), tr(R.string.suggested_add_ons_and_discover, "Suggested add-ons and Discover")) { nav.open(HubPart.BROWSE) } }
                item("head") { SectionTitle(tr(R.string.your_add_ons, "Your add-ons"), "${addons.size} added") }
                if (addons.isEmpty()) item("none") { HubEmpty(tr(R.string.no_add_ons_yet, "No add-ons yet."), "Get add-ons" to { nav.open(HubPart.BROWSE) }) }
                items(addons, key = { it.manifestUrl }) { a ->
                    val res = a.resources.joinToString(" · ") { it.name }
                    HubCard(a.name, "v${a.version} · ${a.types.joinToString()} · $res", badge = if (a.catalogs.isNotEmpty()) "${a.catalogs.size} catalogs" else null) {
                        IconButton(onClick = { scope.launch { withContext(Dispatchers.IO) { StremioAddons.remove(context, a.manifestUrl) }; afterChange() } }) { Icon(Icons.Default.Delete, stringResource(R.string.remove_2), tint = TextSecondary) }
                    }
                }
            } else {
                if (addons.none { it.manifestUrl == StremioAddons.CINEMETA }) item("cinemeta") {
                    HubCard(tr(R.string.cinemeta, "Cinemeta"), tr(R.string.official_stremio_catalog_of_movies_and, "Official Stremio catalog of movies and series (metadata only). Good base for other stream add-ons."), badge = tr(R.string.suggested, "Suggested")) {
                        TextButton(onClick = { addUrl(StremioAddons.CINEMETA) }) { Text(stringResource(R.string.add), color = SpotifyGreen) }
                    }
                }
                item("market") {
                    val have = addons.map { it.manifestUrl }.toSet()
                    AddonMarket(isAdded = { StremioAddons.normalize(it) in have }, startExpanded = addons.isEmpty(), onAdd = { addUrl(it) })
                }
            }
        }
    }
    if (addOpen) dev.asfakul.yumeiro.ui.components.AddLinkSheet(
        tr(R.string.add_a_stremio_add_on, "Add a Stremio add-on"), "https://…/manifest.json", "stremio:// links work too.", "hub_stremio_add",
        onDismiss = { addOpen = false }, onAdd = { addAddon(it) },
    )
}

// endregion

// region JavaScript

@Composable
private fun JsTab(nav: SourcesPageNav) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by JsSources.state.collectAsState()
    val adult by OnlineSettings.adult.collectAsState()
    var available by remember { mutableStateOf(HubAvailable.js?.takeIf { it.first == state.repos.size }?.second ?: emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var addOpen by rememberSaveable { mutableStateOf(false) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    suspend fun refresh() {
        loading = true
        available = runCatching { JsSources.available(context) }.getOrDefault(available)
        HubAvailable.js = JsSources.state.value.repos.size to available
        loading = false
    }
    LaunchedEffect(state.repos.size) { if (state.repos.isNotEmpty() && HubAvailable.js?.first != state.repos.size) refresh() }
    suspend fun addRepo(url: String): Boolean {
        loading = true
        val r = JsSources.addRepo(context, url)
        r.onSuccess { AppMessages.success(context, tr(R.string.repository_added_sources, "Repository added · %1\$s sources", it)); refresh() }
            .onFailure { AppMessages.error(context, OnlineErrors.friendly(it), "Retry") { scope.launch { addRepo(url) } } }
        loading = false
        return r.isSuccess
    }
    fun addRepoUrl(url: String) { scope.launch { addRepo(url) } }
    val installedIds = state.installed.associateBy { it.id }
    val shown = available.filter { it.isJs && (adult || !it.nsfw) && (query.isBlank() || it.name.contains(query, true) || it.lang.equals(query, true)) }.sortedBy { it.name.lowercase() }
    // GROUP D: Installed is the page; Browse and Repositories open as their own pages.
    val part = nav.route.part ?: HubPart.INSTALLED
    Column(Modifier.fillMaxSize()) {
        nav.Header(when (part) { HubPart.BROWSE -> tr(R.string.browse, "Browse"); HubPart.REPOS -> tr(R.string.repositories, "Repositories"); else -> "JavaScript" },
            if (part == HubPart.INSTALLED) tr(R.string.mangayomi_format_sources, "Mangayomi-format sources") else "JavaScript") {
            dev.asfakul.yumeiro.ui.components.AddIconButton(tr(R.string.add_a_javascript_repository, "Add a JavaScript repository"), "hub_js_add_plus", { addOpen = true })
            dev.asfakul.yumeiro.ui.components.HelpIconButton(tr(R.string.about_javascript_sources, "About JavaScript sources"),
                tr(R.string.javascript_sources_in_the_mangayomi_format, "JavaScript sources in the Mangayomi format run in a sandboxed QuickJS engine (no file or app access). Manga sources show in the Manga section; anime and video sources in Videos → Online.") +
                    "\n\nAdd a Mangayomi-format repository with +. Only JavaScript sources are used.", "hub_js_help", guide = dev.asfakul.yumeiro.ui.screens.settings.SetupGuides.javascript)
        }
        if (loading) LinearProgressIndicator(color = SpotifyGreen, trackColor = GlassFill, modifier = Modifier.fillMaxWidth())
        LazyColumn(Modifier.fillMaxSize().testTag("hub_js"), state = dev.asfakul.yumeiro.ui.components.ScrollMemory.list("hub_js" + part.tag), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 48.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (part) {
                HubPart.INSTALLED -> {
                    item("go") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SubPageLink("src_go_browse", tr(R.string.browse_sources, "Browse sources"), if (state.repos.isEmpty()) tr(R.string.add_a_repository_first, "Add a repository first") else tr(R.string.hub_n_available, "%1\$s available", available.count { it.isJs }.toString())) { nav.open(HubPart.BROWSE) }
                            SubPageLink("src_go_repos", tr(R.string.repositories, "Repositories"), "${state.repos.size} added · Discover more") { nav.open(HubPart.REPOS) }
                        }
                    }
                    item("inst") { SectionTitle(tr(R.string.installed, "Installed"), tr(R.string.sources, "%1\$s sources", state.installed.size.toString())) }
                    if (state.installed.isEmpty()) item("noinst") {
                        HubEmpty(tr(R.string.nothing_installed_yet, "Nothing installed yet."), if (state.repos.isEmpty()) tr(R.string.add_a_repository, "Add a repository") to { nav.open(HubPart.REPOS) } else tr(R.string.browse_sources, "Browse sources") to { nav.open(HubPart.BROWSE) })
                    }
                    items(state.installed, key = { "i" + it.id }) { e ->
                        HubCard(e.name, "${jsKind(e.itemType)} · ${e.lang.uppercase()} · v${e.version}") {
                            IconButton(onClick = { scope.launch { withContext(Dispatchers.IO) { JsSources.uninstall(context, e.id) }; afterChange() } }) { Icon(Icons.Default.Delete, stringResource(R.string.uninstall), tint = TextSecondary) }
                        }
                    }
                }
                HubPart.BROWSE -> {
                    if (state.repos.isEmpty()) item("nobrowse") { HubEmpty(tr(R.string.add_a_repository_first_its_sources, "Add a repository first; its sources are listed here."), tr(R.string.add_a_repository, "Add a repository") to { nav.open(HubPart.REPOS) }) }
                    else {
                        item("avail") {
                            BrowseHeader(tr(R.string.available, "Available"), tr(R.string.hub_n_javascript_sources, "%1\$s JavaScript sources", shown.size.toString()), searchOpen, query,
                                onSearch = { searchOpen = it; if (!it) query = "" }, onQuery = { query = it }, placeholder = tr(R.string.name_or_language, "Name or language")) { scope.launch { refresh() } }
                        }
                        if (shown.isEmpty() && !loading) note("noavail", if (query.isBlank()) tr(R.string.your_repositories_list_no_javascript_sources, "Your repositories list no JavaScript sources yet.") else tr(R.string.nothing_matches_2, "Nothing matches \"%1\$s\".", query))
                        items(shown.take(400), key = { "a" + it.id }) { e ->
                            val have = installedIds[e.id]
                            val upd = have != null && have.version != e.version
                            HubCard(e.name, "${jsKind(e.itemType)} · ${e.lang.uppercase()} · v${e.version}" + if (e.nsfw) " · 18+" else "", badge = if (have != null && !upd) tr(R.string.installed, "Installed") else null) {
                                if (have == null || upd) IconButton(onClick = {
                                    dev.asfakul.yumeiro.online.ExtensionJobs.launch {
                                        JsSources.install(context, e)
                                            .onSuccess { AppMessages.success(context, "${e.name} installed"); afterChange() }
                                            .onFailure { if (!dev.asfakul.yumeiro.online.ExtensionJobs.isCancel(it)) AppMessages.error(context, OnlineErrors.friendly(it)) }
                                    }
                                }) { Icon(if (upd) Icons.Default.Refresh else Icons.Default.Download, if (upd) tr(R.string.update, "Update") else tr(R.string.install, "Install"), tint = SpotifyGreen) }
                            }
                        }
                    }
                }
                HubPart.REPOS -> {
                    item("repos") { SectionTitle(tr(R.string.your_repositories, "Your repositories"), "${state.repos.size} added") }
                    if (state.repos.isEmpty()) note("norepo", tr(R.string.no_repositories_yet_tap_to_add_2, "No repositories yet. Tap + to add a link, or pick one from Discover below."))
                    items(state.repos, key = { "r$it" }) { r ->
                        HubCard(r.substringAfter("://").substringBefore("/"), r) {
                            IconButton(onClick = { scope.launch(Dispatchers.IO) { JsSources.removeRepo(context, r) } }) { Icon(Icons.Default.Delete, stringResource(R.string.remove_2), tint = TextSecondary) }
                        }
                    }
                    item("market") {
                        val have = state.repos.toSet()
                        RepoMarket(
                            kind = dev.asfakul.yumeiro.sources.SourceMarket.Kind.MANGAYOMI, label = tr(R.string.mangayomi, "Mangayomi"),
                            isAdded = { runCatching { JsSources.normalizeRepo(it) in have }.getOrDefault(false) },
                            startExpanded = state.repos.isEmpty(),
                            onAdd = { addRepoUrl(it) },
                        )
                    }
                }
            }
        }
    }
    if (addOpen) dev.asfakul.yumeiro.ui.components.AddLinkSheet(
        tr(R.string.add_a_javascript_repository, "Add a JavaScript repository"), "https://…/index.json", tr(R.string.mangayomi_format_repositories_only_javascript_so, "Mangayomi-format repositories. Only JavaScript sources are used."), "hub_js_add",
        onDismiss = { addOpen = false }, onAdd = { addRepo(it) },
    )
}

// endregion

// region Home servers

@Composable
private fun ServersTab(nav: SourcesPageNav) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val servers by HomeServers.servers.collectAsState()
    var form by remember { mutableStateOf<HomeServers.Kind?>(null) }
    var found by remember { mutableStateOf<List<DlnaTree.Companion.Found>?>(null) }
    var scanning by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        nav.Header(tr(R.string.home_servers, "Home servers"), tr(R.string.play_your_own_media, "Play your own media")) {
            dev.asfakul.yumeiro.ui.components.HelpIconButton(tr(R.string.about_home_servers, "About home servers"),
                tr(R.string.play_your_own_media_from_jellyfin, "Play your own media from Jellyfin, Emby, Plex, DLNA/UPnP, WebDAV or SMB shares. YumePlus talks to your server directly; passwords and tokens are encrypted with the Android Keystore.") +
                    tr(R.string.servers_with_self_signed_https_certificates, "\n\nServers with self-signed HTTPS certificates aren't supported yet; use plain HTTP on your home network or a real certificate."), "hub_servers_help", guide = dev.asfakul.yumeiro.ui.screens.settings.SetupGuides.servers)
        }
        if (scanning) LinearProgressIndicator(color = SpotifyGreen, trackColor = GlassFill, modifier = Modifier.fillMaxWidth())
        LazyColumn(Modifier.fillMaxSize().testTag("hub_servers"), state = dev.asfakul.yumeiro.ui.components.ScrollMemory.list("hub_servers"), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 48.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item("add") {
                SectionTitle(tr(R.string.add_a_server, "Add a server"))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf(HomeServers.Kind.JELLYFIN, HomeServers.Kind.EMBY, HomeServers.Kind.PLEX).forEach { k ->
                        Button(onClick = { form = k }, modifier = Modifier.weight(1f), shape = yuRound(14),
                            colors = ButtonDefaults.buttonColors(containerColor = GlassFill, contentColor = TextPrimary)) { Text(k.label, maxLines = 1, fontSize = 13.sp) }
                    }
                }
                Spacer(Modifier.size(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(onClick = {
                        scope.launch {
                            scanning = true
                            found = runCatching { DlnaTree.discover(context) }.getOrElse { AppMessages.error(context, OnlineErrors.friendly(it)); null }
                            scanning = false
                        }
                    }, modifier = Modifier.weight(1f), shape = yuRound(14),
                        colors = ButtonDefaults.buttonColors(containerColor = GlassFill, contentColor = TextPrimary)) { Text(stringResource(R.string.dlna), maxLines = 1, fontSize = 13.sp) }
                    listOf(HomeServers.Kind.WEBDAV, HomeServers.Kind.SMB).forEach { k ->
                        Button(onClick = { form = k }, modifier = Modifier.weight(1f), shape = yuRound(14),
                            colors = ButtonDefaults.buttonColors(containerColor = GlassFill, contentColor = TextPrimary)) { Text(k.label, maxLines = 1, fontSize = 13.sp) }
                    }
                }
            }
            item("saved") { SectionTitle(tr(R.string.your_servers, "Your servers"), "${servers.size} saved") }
            if (servers.isEmpty()) note("none", tr(R.string.no_servers_yet, "No servers yet."))
            items(servers, key = { it.id }) { s ->
                HubCard(s.name, s.url, badge = s.kind.label) {
                    IconButton(onClick = { scope.launch { withContext(Dispatchers.IO) { HomeServers.remove(context, s.id) }; afterChange() } }) { Icon(Icons.Default.Delete, stringResource(R.string.remove_2), tint = TextSecondary) }
                }
            }
        }
    }
    form?.let { k -> ServerForm(k, onDismiss = { form = null }) { form = null; afterChange() } }
    found?.let { list ->
        TsukiDialog(
            onDismissRequest = { found = null },
            title = { Text(stringResource(R.string.dlna_servers_nearby)) },
            text = {
                if (list.isEmpty()) Text(stringResource(R.string.nothing_answered_make_sure_youre_on))
                else Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    list.forEach { f ->
                        TextButton(onClick = {
                            found = null
                            scope.launch {
                                HomeServers.add(context, HomeServers.Kind.DLNA, f.name, f.location, "", "")
                                    .onSuccess { AppMessages.success(context, "${it.name} added"); afterChange() }
                                    .onFailure { AppMessages.error(context, OnlineErrors.friendly(it)) }
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Text(f.name, color = TextPrimary, modifier = Modifier.fillMaxWidth()) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { found = null }) { Text(stringResource(R.string.close)) } },
        )
    }
}

@Composable
private fun ServerForm(kind: HomeServers.Kind, onDismiss: () -> Unit, onSaved: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf(if (kind == HomeServers.Kind.SMB) "smb://" else "") }
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var plexCode by remember { mutableStateOf<String?>(null) }
    val needsUser = kind != HomeServers.Kind.PLEX

    // ER-19 (run 43985787392, both phones): this dialog stays open on failure, so a bottom message sat
    // behind it and the keyboard: the reason was never seen and its Retry could not be tapped. The
    // reason now shows inside the form and the confirm button becomes Retry.
    var error by remember { mutableStateOf<String?>(null) }

    fun save(secret: String): kotlinx.coroutines.Job = scope.launch {
        busy = true
        error = null
        HomeServers.add(context, kind, name, url, user, secret)
            .onSuccess { AppMessages.success(context, "${it.name} connected"); onSaved() }
            .onFailure { error = OnlineErrors.friendly(it) }
        busy = false
    }

    TsukiDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(R.string.add_2, kind.label)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(url, { url = it }, singleLine = true, label = { Text(if (kind == HomeServers.Kind.SMB) "smb://host/share/folder" else tr(R.string.server_address, "Server address")) },
                    placeholder = { Text(when (kind) { HomeServers.Kind.PLEX -> "http://192.168.1.10:32400"; HomeServers.Kind.WEBDAV -> "https://cloud.example/remote.php/dav/files/me"; else -> "http://192.168.1.10:8096" }) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), modifier = Modifier.fillMaxWidth().testTag("server_url"))
                OutlinedTextField(name, { name = it }, singleLine = true, label = { Text(stringResource(R.string.name_optional)) }, modifier = Modifier.fillMaxWidth())
                if (needsUser) {
                    OutlinedTextField(user, { user = it }, singleLine = true, label = { Text(stringResource(R.string.user_name)) }, modifier = Modifier.fillMaxWidth().testTag("server_user"))
                    OutlinedTextField(pass, { pass = it }, singleLine = true, label = { Text(stringResource(R.string.password)) }, visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth().testTag("server_pass"))
                } else {
                    Text(plexCode?.let { tr(R.string.waiting_for_you_to_approve_code, "Waiting for you to approve code %1\$s in the browser…", it) } ?: tr(R.string.sign_in_with_your_plex_account, "Sign in with your Plex account in the browser. YumePlus only stores the token Plex gives back."),
                        color = TextSecondary, fontSize = 13.sp)
                }
                error?.let { e ->
                    Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth().testTag("server_error")
                        .semantics(mergeDescendants = true) { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite }) {
                        Icon(Icons.Default.Warning, null, tint = dev.asfakul.yumeiro.ui.theme.WarnTone, modifier = Modifier.padding(top = 2.dp).size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(e, color = dev.asfakul.yumeiro.ui.theme.WarnTone, fontSize = 13.sp)
                    }
                }
                if (busy) LinearProgressIndicator(color = SpotifyGreen, trackColor = GlassFill, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && url.isNotBlank(), modifier = Modifier.testTag("server_connect"), onClick = {
                if (kind != HomeServers.Kind.PLEX) save(pass)
                else scope.launch {
                    busy = true
                    runCatching {
                        val pin = PlexClient.createPin(context)
                        plexCode = pin.code
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(pin.authUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        PlexClient.awaitToken(context, pin)
                    }.onSuccess { token -> busy = false; save(token) }
                        .onFailure { busy = false; plexCode = null; error = OnlineErrors.friendly(it) }
                }
            }) { Text(if (error != null) tr(R.string.retry, "Retry") else if (kind == HomeServers.Kind.PLEX) tr(R.string.sign_in_with_plex, "Sign in with Plex") else tr(R.string.connect, "Connect")) }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

// endregion

/** R28 item 39: a Mangayomi entry's kind in the app language (Manga, Anime / video, Novel). */
private fun jsKind(itemType: Int): String = when (itemType) {
    0 -> tr(R.string.manga, "Manga"); 1 -> tr(R.string.kind_anime_video, "Anime / video"); else -> tr(R.string.novel, "Novel")
}
