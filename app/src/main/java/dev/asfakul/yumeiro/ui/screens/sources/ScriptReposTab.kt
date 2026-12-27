/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.sources

import dev.asfakul.yumeiro.l10n.tr
import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.online.OnlineErrors
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.sources.ecosystem.EcosystemRegistry
import dev.asfakul.yumeiro.sources.ecosystem.PluginEntry
import dev.asfakul.yumeiro.ui.components.AppMessages
import dev.asfakul.yumeiro.ui.components.TsukiDialog
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * ADR-047: Sources → Script repos. One list for every script ecosystem the registry runs (Vega in
 * this version); each source carries its ecosystem as a text badge. Nothing is suggested or built
 * in: the user pastes a repository they trust. Rows are the hub's [HubCard]s, so D-pad focus works
 * the same as in the other tabs; removal asks first, with Cancel focused on TV by the dialog.
 */
@Composable
internal fun ScriptReposTab() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by EcosystemRegistry.state.collectAsState()
    val problems by EcosystemRegistry.problems.collectAsState()
    var available by remember { mutableStateOf<List<Pair<EcosystemRegistry.Repo, PluginEntry>>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var add by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf<EcosystemRegistry.Repo?>(null) }
    var settingsFor by remember { mutableStateOf<EcosystemRegistry.Installed?>(null) }
    // R28 item 18: search and filters (provider type, category) over the providers the repositories offer.
    var q by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var typeF by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    var catF by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    suspend fun refresh() { loading = true; available = runCatching { EcosystemRegistry.available(context) }.getOrDefault(available); loading = false }
    LaunchedEffect(state.repos.size) { if (state.repos.isNotEmpty()) refresh() }
    fun addRepo(url: String): kotlinx.coroutines.Job = scope.launch {
        loading = true
        EcosystemRegistry.addRepo(context, url)
            .onSuccess { AppMessages.success(context, "${it.name} added · ${it.plugins.size} providers"); refresh() }
            .onFailure { AppMessages.error(context, OnlineErrors.friendly(it), "Retry") { addRepo(url) } }
        loading = false
    }
    val installed = state.installed.associateBy { it.repoUrl to it.id }

    val rows = remember(available) {
        available.map { (r, e) ->
            dev.asfakul.yumeiro.online.RepoBrowse.Provider(r.url + "|" + e.id, e.name, r.ecosystem.label,
                e.types.map(dev.asfakul.yumeiro.online.RepoBrowse::categoryOf).distinct(), r.name, e.lang)
        }
    }
    val shown = remember(available, rows, q, typeF, catF) {
        val keep = dev.asfakul.yumeiro.online.RepoBrowse.providers(rows, q, typeF, catF).map { it.id }.toHashSet()
        available.filter { (r, e) -> (r.url + "|" + e.id) in keep }
    }
    val types = remember(rows) { dev.asfakul.yumeiro.online.RepoBrowse.types(rows.map { it.type }) }
    val cats = remember(rows) { dev.asfakul.yumeiro.online.RepoBrowse.types(rows.flatMap { it.categories }) }

    Column(Modifier.fillMaxSize()) {
        if (loading) LinearProgressIndicator(color = SpotifyGreen, trackColor = GlassFill, modifier = Modifier.fillMaxWidth())
        // R28 item 18 (TV runs 46179771875 / 46179774290): the search field sat inside the list; typing in it on a TV
        // re-laid the list without end. It now stays above the list, so it is always at hand while scrolling too.
        if (state.repos.isNotEmpty() && available.isNotEmpty()) Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 2.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.testTag("script_filters")) {
                androidx.compose.material3.OutlinedTextField(q, { q = it }, singleLine = true,
                    placeholder = { Text(stringResource(R.string.search_providers), fontSize = 13.sp) },
                    leadingIcon = { Icon(Icons.Default.Search, null, tint = TextSecondary) },
                    modifier = Modifier.fillMaxWidth().testTag("script_search"))
                if (types.size > 1) androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item { dev.asfakul.yumeiro.ui.screens.online.OnlineChip(tr(R.string.all_types, "All types"), typeF == null, { typeF = null }) }
                    items(types) { t -> dev.asfakul.yumeiro.ui.screens.online.OnlineChip(t, typeF == t, { typeF = if (typeF == t) null else t }, Modifier.testTag("script_type_" + t.lowercase())) }
                }
                if (cats.size > 1) androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item { dev.asfakul.yumeiro.ui.screens.online.OnlineChip(tr(R.string.all, "All"), catF == null, { catF = null }) }
                    items(cats) { c -> dev.asfakul.yumeiro.ui.screens.online.OnlineChip(c, catF == c, { catF = if (catF == c) null else c }, Modifier.testTag("script_cat_" + c.lowercase())) }
                }
            }
        }
        LazyColumn(Modifier.fillMaxSize().testTag("hub_scripts"), state = dev.asfakul.yumeiro.ui.components.ScrollMemory.list("hub_scripts"),
            contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 48.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item("repos") {
                RepoHeader(tr(R.string.script_repos_subtitle, "Vega, Nuvio, SkyStream, Zangetsu, Hikari and Sora links you trust"), "hub_scripts", tr(R.string.add_a_script_repository, "Add a script repository"), tr(R.string.about_script_repositories, "About script repositories"),
                    tr(R.string.script_repos_help_all, "Script sources (Vega, Nuvio, SkyStream, Zangetsu, Hikari and Sora) run in a sandboxed JavaScript engine: no access to your files, your apps or your home network, and each call is time-limited. Video sources join Home, search and Yumix; Sora manga modules open in the Manga reader and Sora novel modules in Novels.") + " " +
                        tr(R.string.streams_that_need_drm_keys_from, "Streams that need DRM keys from a provider are not played.")) { add = true }
            }
            if (state.repos.isEmpty()) item("norepo") {
                Text(stringResource(R.string.no_repositories_yet), color = TextTertiary, fontSize = 12.sp, modifier = Modifier.padding(vertical = 4.dp))
            }
            items(state.repos, key = { "r" + it.url }) { r ->
                HubCard(r.name, r.url, badge = r.ecosystem.label, modifier = Modifier.testTag("script_repo")) {
                    IconButton(onClick = { confirmRemove = r }) { Icon(Icons.Default.Delete, stringResource(R.string.remove_3, r.name), tint = TextSecondary) }
                }
            }
            // r37 item 2: Discover lists every SkyStream / Nuvio / Vega / Zangetsu / Hikari / Sora repository found on GitHub.
            item("market") {
                val have = state.repos.map { it.url.trimEnd('/') }.toSet()
                RepoMarket(
                    kind = dev.asfakul.yumeiro.sources.SourceMarket.Kind.SCRIPTS, label = tr(R.string.script_sources_label, "Script"),
                    isAdded = { it.trimEnd('/') in have }, startExpanded = state.repos.isEmpty(), onAdd = { addRepo(it) },
                )
            }
            item("inst") { SectionTitle(tr(R.string.installed, "Installed"), tr(R.string.sources, "%1\$s sources", state.installed.size.toString())) }
            items(state.installed, key = { "i" + it.key }) { p ->
                // R28 item 39: a Sora module says where it opens (video in Sources, manga in the reader, novel in Novels).
                val where = if (p.ecosystem == dev.asfakul.yumeiro.sources.SourceHub.Ecosystem.SORA || p.ecosystem == dev.asfakul.yumeiro.sources.SourceHub.Ecosystem.MIRUTIME) when (dev.asfakul.yumeiro.sources.ecosystem.MiruTimeAdapter.kindOf(p)) {
                    dev.asfakul.yumeiro.sources.ecosystem.SoraAdapter.Kind.MANGA -> " · " + tr(R.string.manga, "Manga")
                    dev.asfakul.yumeiro.sources.ecosystem.SoraAdapter.Kind.NOVEL -> " · " + tr(R.string.novel, "Novel")
                    else -> ""
                } else if (p.ecosystem == dev.asfakul.yumeiro.sources.SourceHub.Ecosystem.SEANIME) " · " + seanimeKindLabel(dev.asfakul.yumeiro.sources.ecosystem.SeanimeAdapter.kind(p)) else ""
                val problem = problems[p.key] ?: dev.asfakul.yumeiro.sources.ecosystem.SeanimeAdapter.problem(p).takeIf { p.ecosystem == dev.asfakul.yumeiro.sources.SourceHub.Ecosystem.SEANIME }
                HubCard(p.name, "v${p.version}$where", badge = p.ecosystem.label, warning = problem?.let { tr(R.string.not_loaded_2, "Not loaded: %1\$s", it) },
                    modifier = Modifier.testTag("script_installed")) {
                    // r72 item 44: a Seanime extension's own settings (its userConfig), the Manga reader's settings sheet.
                    if (p.ecosystem == dev.asfakul.yumeiro.sources.SourceHub.Ecosystem.SEANIME && dev.asfakul.yumeiro.sources.ecosystem.SeanimeAdapter.fieldsOf(p.extra[dev.asfakul.yumeiro.sources.ecosystem.SeanimeAdapter.CONFIG]).isNotEmpty()) {
                        IconButton(onClick = { settingsFor = p }, modifier = Modifier.testTag("script_settings")) { Icon(Icons.Default.Settings, tr(R.string.sst_title, "%1\$s settings", p.name), tint = TextSecondary) }
                    }
                    IconButton(onClick = {
                        scope.launch { withContext(Dispatchers.IO) { EcosystemRegistry.uninstall(context, p.key) }; OnlineRepository.clearCaches() }
                    }) { Icon(Icons.Default.Delete, stringResource(R.string.uninstall_2, p.name), tint = TextSecondary) }
                }
            }
            if (state.repos.isNotEmpty()) {
                item("avail") { SectionTitle(tr(R.string.available, "Available"), if (shown.size == available.size) tr(R.string.script_n_providers, "%1\$s providers", available.size.toString()) else tr(R.string.script_n_of_m, "%1\$s of %2\$s", shown.size.toString(), available.size.toString()), tr(R.string.refresh, "Refresh") to { scope.launch { refresh() } }) }
                items(shown.take(400), key = { (r, e) -> "a" + r.url + "|" + e.id }) { (r, e) ->
                    val have = installed[r.url to e.id]
                    // A Seanime marketplace often gives no version (it is read from the manifest at install), so only a
                    // version it does give can mean an update.
                    val upd = have != null && e.version.isNotBlank() && have.version != e.version
                    // r72 item 44: Seanime plugins are listed, marked as not supported, and offer no install.
                    val plugin = r.ecosystem == dev.asfakul.yumeiro.sources.SourceHub.Ecosystem.SEANIME && e.types.firstOrNull() == dev.asfakul.yumeiro.sources.ecosystem.SeanimeParser.PLUGIN
                    val kindText = if (r.ecosystem == dev.asfakul.yumeiro.sources.SourceHub.Ecosystem.SEANIME) e.types.firstOrNull()?.let { " · " + seanimeKindLabel(dev.asfakul.yumeiro.sources.ecosystem.SeanimeAdapter.kindOf(it)) } ?: ""
                        else e.types.firstOrNull()?.let { " · $it" } ?: ""
                    HubCard(e.name, "${r.ecosystem.label}" + (if (e.version.isNotBlank()) " · v${e.version}" else "") + kindText,
                        badge = if (have != null && !upd) tr(R.string.installed, "Installed") else null,
                        warning = if (plugin) tr(R.string.seanime_plugin_unsupported, "Not supported: Seanime plugins change Seanime's own desktop screens") else null,
                        modifier = Modifier.testTag("script_available")) {
                        if (!plugin && (have == null || upd)) IconButton(onClick = {
                            dev.asfakul.yumeiro.online.ExtensionJobs.launch {
                                loading = true
                                EcosystemRegistry.install(context, r, e)
                                    .onSuccess { AppMessages.success(context, tr(R.string.ua_installed, "%1\$s installed", e.name)); OnlineRepository.clearCaches() }
                                    .onFailure { if (!dev.asfakul.yumeiro.online.ExtensionJobs.isCancel(it)) AppMessages.error(context, OnlineErrors.friendly(it)) }
                                loading = false
                            }
                        }) { Icon(if (upd) Icons.Default.Refresh else Icons.Default.Download, if (upd) tr(R.string.update_3, "Update %1\$s", e.name) else tr(R.string.install_3, "Install %1\$s", e.name), tint = SpotifyGreen) }
                    }
                }
            }
        }
    }
    if (add) UrlDialog(tr(R.string.add_script_repository, "Add script repository"), tr(R.string.script_repo_link, "Repository or module link"), tr(R.string.script_repo_dialog_desc, "Vega, Nuvio, SkyStream, Zangetsu or Hikari repositories and Sora modules. Only add links you trust."), { add = false }) { url ->
        add = false
        addRepo(url)
    }
    settingsFor?.let { p ->
        dev.asfakul.yumeiro.ui.screens.manga.SourceSettingsSheet(p.name, p.key,
            { dev.asfakul.yumeiro.ui.screens.manga.SourceSettings.build(context, dev.asfakul.yumeiro.sources.ecosystem.SeanimeAdapter.prefsName(p)) { dev.asfakul.yumeiro.sources.ecosystem.SeanimeSettings.fill(it, p) } },
            onDismiss = { settingsFor = null; OnlineRepository.clearCaches() })
    }
    confirmRemove?.let { r ->
        TsukiDialog(
            onDismissRequest = { confirmRemove = null },
            title = { Text(stringResource(R.string.remove, r.name)) },
            text = { Text(stringResource(R.string.installed_sources_from_it_stay_until)) },
            confirmButton = { TextButton(onClick = { confirmRemove = null; scope.launch(Dispatchers.IO) { EcosystemRegistry.removeRepo(context, r.url) } }) { Text(stringResource(R.string.remove_2)) } },
            dismissButton = { TextButton(onClick = { confirmRemove = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** r72 item 44: what a Seanime extension gives, in words. */
@Composable
private fun seanimeKindLabel(k: dev.asfakul.yumeiro.sources.ecosystem.SeanimeAdapter.Kind): String = when (k) {
    dev.asfakul.yumeiro.sources.ecosystem.SeanimeAdapter.Kind.VIDEO -> tr(R.string.seanime_kind_video, "Streaming")
    dev.asfakul.yumeiro.sources.ecosystem.SeanimeAdapter.Kind.TORRENT -> tr(R.string.seanime_kind_torrent, "Torrents")
    dev.asfakul.yumeiro.sources.ecosystem.SeanimeAdapter.Kind.MANGA -> tr(R.string.manga, "Manga")
    dev.asfakul.yumeiro.sources.ecosystem.SeanimeAdapter.Kind.CUSTOM -> tr(R.string.seanime_kind_custom, "Custom source")
    dev.asfakul.yumeiro.sources.ecosystem.SeanimeAdapter.Kind.PLUGIN -> tr(R.string.seanime_kind_plugin, "Plugin")
}
