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
import dev.asfakul.yumeiro.ui.components.TsukiDialog
import android.content.pm.PackageInstaller
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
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
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import dev.asfakul.yumeiro.online.ProviderOverrides
import dev.asfakul.yumeiro.online.ExtensionSources
import dev.asfakul.yumeiro.online.InstalledExtension
import dev.asfakul.yumeiro.online.OnlineErrors
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.online.RemoteExtension
import dev.asfakul.yumeiro.sources.tachiyomi.TachiyomiExtensions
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
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import dev.asfakul.yumeiro.ui.theme.yuRound

private sealed interface ShelfUpdate {
    val version: String

    data class Apk(val offer: TachiyomiExtensions.Available) : ShelfUpdate {
        override val version get() = offer.entry.version
    }

    data class Other(override val version: String, val install: suspend () -> Result<Unit>) : ShelfUpdate
}

private sealed interface ShelfSourceSettings {
    val title: String
    data class Anime(val provider: dev.asfakul.yumeiro.sources.tachiyomi.AniyomiProvider) : ShelfSourceSettings {
        override val title: String get() = provider.name
    }
    data class Manga(val provider: dev.asfakul.yumeiro.sources.manga.MangaProvider) : ShelfSourceSettings {
        override val title: String get() = provider.name
    }
}

/**
 * Settings → Extensions. R31 §7: Anime / Streaming / Manga / Novel shelves with every provider's installed extensions (provider
 * tag, filter, logo), built-in ones on top, search/filter/providers/add/help in one tools sheet, and an All repos page.
 */
@Composable
fun ExtensionsScreen(
    onBack: () -> Unit, onOpenMarket: () -> Unit, onOpenSources: () -> Unit = {}, onOpenScriptRepos: () -> Unit = onOpenSources,
    onOpenHubTab: (Int) -> Unit = { onOpenSources() }, onOpenNovels: () -> Unit = onOpenSources,
    mediaFilter: ExtensionShelf.Media? = null,
    embedded: Boolean = false,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val engine by ExtensionManager.state.collectAsState()
    LaunchedEffect(Unit) { ExtensionManager.start(context) }
    // OWN-5: Vega / Nuvio / SkyStream script sources were only visible under Sources → Script repos.
    val scripts by dev.asfakul.yumeiro.sources.ecosystem.EcosystemRegistry.state.collectAsState()
    LaunchedEffect(Unit) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { dev.asfakul.yumeiro.sources.ecosystem.EcosystemRegistry.start(context.applicationContext) } }

    var available by remember { mutableStateOf<List<RemoteExtension>>(emptyList()) }
    var checking by remember { mutableStateOf(false) }
    var showRepoDialog by remember { mutableStateOf(false) }
    var showLinkDialog by remember { mutableStateOf(false) }
    var showWebsiteDialog by remember { mutableStateOf(false) }
    var showAnyDialog by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<InstalledExtension?>(null) }
    var sourceSettingsTarget by remember { mutableStateOf<ShelfSourceSettings?>(null) }
    var sourceSettingsChoices by remember { mutableStateOf<List<ShelfSourceSettings>>(emptyList()) }
    var working by remember { mutableStateOf(false) }
    var query by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var searchOpen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var status by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("all") }
    var showFilters by remember { mutableStateOf(false) }
    // R31 §7 (E2): shelf, provider filter, tools sheet and the All repos page.
    var mediaKey by androidx.compose.runtime.saveable.rememberSaveable {
        mutableStateOf((mediaFilter ?: ExtensionShelf.Media.ANIME).name)
    }
    val media = ExtensionShelf.Media.valueOf(mediaKey)
    var providerKeys by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(emptyList<String>()) }
    val providers = remember(providerKeys) { providerKeys.mapNotNull { k -> ExtensionShelf.Provider.entries.firstOrNull { it.name == k } }.toSet() }
    var toolsOpen by remember { mutableStateOf(false) }
    var reposOpen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var settingsOpen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) } // 22-Dec item 65
    // The other managers start with the extension engine (ExtensionManager.start → Bridges); novels load on demand.
    LaunchedEffect(Unit) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { dev.asfakul.yumeiro.sources.novel.NovelSources.ensureLoaded(context.applicationContext) } } }
    val tachi by TachiyomiExtensions.state.collectAsState()
    val installQueue by TachiyomiExtensions.installQueue.collectAsState()
    val sourceHub by dev.asfakul.yumeiro.sources.SourceHub.state.collectAsState()
    val localSources by dev.asfakul.yumeiro.sources.local.LocalSources.state.collectAsState()
    val storageRoot by dev.asfakul.yumeiro.storage.StorageRoot.state.collectAsState()
    LaunchedEffect(Unit) { dev.asfakul.yumeiro.storage.StorageRoot.refresh(context) }
    val jsState by dev.asfakul.yumeiro.sources.js.JsSources.state.collectAsState()
    val novelState by dev.asfakul.yumeiro.sources.novel.NovelSources.state.collectAsState()
    val stremio by dev.asfakul.yumeiro.sources.stremio.StremioAddons.addons.collectAsState()
    // r56 item 33: added websites are shelf rows too, so the shelf follows them (an added site shows at once).
    val websites by dev.asfakul.yumeiro.sources.websites.WebsiteSources.sites.collectAsState()
    val shelfRows = remember(engine.installed, tachi.installed, tachi.repos, tachi.origins, jsState.installed,
        scripts.installed, novelState.installed, stremio, websites) { ExtensionShelf.rows(tachi) }
    // 22-Dec item 80: the shelf's extensions by manifest language; the languages turned off are saved per profile and shelf.
    remember { dev.asfakul.yumeiro.online.ExtensionLanguages.init(context); true }
    val langOffAll by dev.asfakul.yumeiro.online.ExtensionLanguages.off.collectAsState()
    val langList = media.name.lowercase()
    val langOff = langOffAll[langList].orEmpty()
    val langCounts = remember(shelfRows, media) {
        val rows = shelfRows.filter { it.media == media }
        dev.asfakul.yumeiro.online.ExtensionLanguages.counts(rows.map { it.key }) { k -> rows.firstOrNull { it.key == k }?.lang }
    }
    val otherRows = remember(shelfRows, media, providers, query, langOff) {
        ExtensionShelf.page(shelfRows, media, providers, query).filter { it.provider != ExtensionShelf.Provider.CLOUDSTREAM }
            .filter { langOff.isEmpty() || dev.asfakul.yumeiro.online.ExtensionLanguages.codeOf(it.lang) !in langOff }
    }
    val showCs = media == ExtensionShelf.Media.STREAMING && (providers.isEmpty() || ExtensionShelf.Provider.CLOUDSTREAM in providers)
    val shelfEmpty = shelfRows.none { it.media == media }
    fun openRow(r: ExtensionShelf.Row) = when (val o = r.provider.opens) {
        is ExtensionShelf.Opens.HubTab -> onOpenHubTab(o.tab)
        ExtensionShelf.Opens.Novels -> onOpenNovels()
        ExtensionShelf.Opens.Here -> Unit
    }
    val apkKind = dev.asfakul.yumeiro.sources.tachiyomi.TachiyomiExtensions.Kind.entries.firstOrNull { it.name == media.name }
    val apkOffers = apkKind?.let { tachi.offers[it] }.orEmpty()
    var novelOffers by remember { mutableStateOf(emptyList<dev.asfakul.yumeiro.sources.novel.NovelPlugin>()) }
    var streamOffers by remember { mutableStateOf(emptyList<dev.asfakul.yumeiro.online.RemoteExtension>()) }
    var scriptOffers by remember { mutableStateOf(emptyList<Pair<dev.asfakul.yumeiro.sources.ecosystem.EcosystemRegistry.Repo, dev.asfakul.yumeiro.sources.ecosystem.PluginEntry>>()) }
    val adult by dev.asfakul.yumeiro.online.OnlineSettings.adult.collectAsState()
    val otherRows = remember(shelfRows, novelState.installed, novelOffers, media, providers, query) {
        val novelsById = novelOffers.groupBy { it.id }
        val novelsInstalled = novelState.installed.associateBy { it.id }
        val enriched = shelfRows.map { row ->
            when {
                row.key.startsWith("nv:") -> {
                    val installed = novelsInstalled[row.key.removePrefix("nv:")] ?: return@map row
                    val offer = novelsById[installed.id].orEmpty().firstOrNull { it.url == installed.url && it.version == installed.version }
                    val repoUrl = installed.repoUrl ?: offer?.repoUrl
                    row.copy(
                        iconUrl = row.iconUrl ?: offer?.iconUrl,
                        repoName = repoUrl?.let(ExtensionShelf::repoLabel) ?: row.repoName,
                        repoUrl = repoUrl ?: row.repoUrl,
                        author = row.author ?: offer?.author,
                    )
                }
                else -> row
            }
        }
        ExtensionShelf.page(enriched, media, providers, query).filter { it.provider != ExtensionShelf.Provider.CLOUDSTREAM }
    }
    fun openRepository(url: String) {
        val uri = android.net.Uri.parse(url)
        if (uri.scheme != "https" && uri.scheme != "http") return
        runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, uri)) }
            .onFailure { AppMessages.error(context, OnlineErrors.friendly(it)) }
    }
    var shelfUpdateJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var updatingRow by remember { mutableStateOf<ExtensionShelf.Row?>(null) }
    val shelfUpdateBusy = shelfUpdateJob != null
    var shelfRefresh by remember { mutableStateOf(0) }
    var checkingShelf by remember { mutableStateOf(false) }
    var handledRefresh by remember { mutableStateOf(0) }
    LaunchedEffect(media, tachi.ready, tachi.repos, novelState.repos, novelState.installed.isNotEmpty(), engine.repos, scripts.repos, adult, shelfRefresh) {
        if (apkKind != null && !tachi.ready) return@LaunchedEffect
        val force = handledRefresh != shelfRefresh
        handledRefresh = shelfRefresh
        checkingShelf = apkKind == null || force || apkOffers.isEmpty()
        try {
        when (media) {
            ExtensionShelf.Media.ANIME, ExtensionShelf.Media.MANGA -> if (apkKind != null) {
                dev.asfakul.yumeiro.sources.tachiyomi.TachiyomiExtensions.refresh(context, apkKind, force)
            }
            ExtensionShelf.Media.NOVEL -> {
                novelOffers = dev.asfakul.yumeiro.sources.novel.NovelSources.available(context, perRepository = true)
            }
            ExtensionShelf.Media.STREAMING -> {
                streamOffers = kotlinx.coroutines.coroutineScope {
                    engine.repos.map { repo ->
                        async {
                            try {
                                kotlinx.coroutines.withTimeoutOrNull(25_000) {
                                    dev.asfakul.yumeiro.online.ExtensionSources.repoPlugins(repo.url).second
                                }.orEmpty()
                            } catch (error: kotlinx.coroutines.CancellationException) {
                                throw error
                            } catch (_: Exception) {
                                emptyList()
                            }
                        }
                    }.flatMap { it.await() }
                }.distinctBy { it.key }
                scriptOffers = dev.asfakul.yumeiro.sources.ecosystem.EcosystemRegistry.available(context)
            }
        }
        } finally {
            checkingShelf = false
        }
    }
    val shelfUpdates = remember(tachi.installed, tachi.pending, novelState.installed, novelOffers) {
        buildMap {
            TachiyomiExtensions.updatesFrom(tachi.installed, tachi.pending).forEach { (installed, offer) ->
                put("ty:${installed.pkg}", ShelfUpdate.Apk(offer))
            }
            novelState.installed.filter { it.owner == null }.mapNotNull { installed ->
                novelOffers.filter {
                    it.id == installed.id && (if (installed.repoUrl != null) it.repoUrl == installed.repoUrl else it.url == installed.url) &&
                        dev.asfakul.yumeiro.addons.AddonVersions.newer(it.version, installed.version)
                }.maxWithOrNull { a, b -> dev.asfakul.yumeiro.addons.AddonVersions.compare(a.version, b.version) }
                    ?.let { installed to it }
            }.forEach { (installed, offer) ->
                    put("nv:${installed.id}", ShelfUpdate.Other(offer.version) {
                        dev.asfakul.yumeiro.sources.novel.NovelSources.install(context, offer)
                    })
                }
        }
    }
    val pendingRows = otherRows.filter { it.key in shelfUpdates }
    fun showShelfResult(row: ExtensionShelf.Row, offer: ShelfUpdate, result: Result<Unit>) {
        val error = result.exceptionOrNull()
        if (error == null) {
            AppMessages.success(context, "${row.name} · ${offer.version}")
            OnlineRepository.clearCaches()
        } else if (error is TachiyomiExtensions.InstallPermissionRequiredException) {
            AppMessages.error(context, OnlineErrors.friendly(error), tr(R.string.settings, "Settings")) {
                runCatching { context.startActivity(dev.asfakul.yumeiro.update.ApkInstaller.unknownSourcesSettingsIntent(context)) }
            }
        } else if ((error !is TachiyomiExtensions.PackageFailure || error.status != PackageInstaller.STATUS_FAILURE_ABORTED) &&
            !dev.asfakul.yumeiro.online.ExtensionJobs.isCancel(error)) {
            AppMessages.error(context, OnlineErrors.friendly(error))
        }
    }

    fun applyShelfUpdates(rows: List<ExtensionShelf.Row>, offers: Map<String, ShelfUpdate> = shelfUpdates) {
        val other = mutableListOf<Pair<ExtensionShelf.Row, ShelfUpdate.Other>>()
        for (row in rows) {
            when (val offer = offers[row.key]) {
                is ShelfUpdate.Apk -> {
                    val pkg = offer.offer.entry.pkg
                    if (pkg in TachiyomiExtensions.installQueue.value) continue
                    val request = TachiyomiExtensions.enqueueInstall(context, offer.offer)
                    scope.launch { showShelfResult(row, offer, request.await()) }
                }
                is ShelfUpdate.Other -> other += row to offer
                null -> Unit
            }
        }
        if (shelfUpdateJob != null || other.isEmpty()) return
        val job = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            try {
                for ((row, offer) in other) {
                    updatingRow = row
                    showShelfResult(row, offer, offer.install())
                }
            } finally {
                updatingRow = null
                shelfUpdateJob = null
            }
        }
        shelfUpdateJob = job
        job.start()
    }
    val availableRows = remember(
        media, engine.installed, scripts.installed, streamOffers, scriptOffers, adult, tachi.installed,
        tachi.pending, apkOffers, novelState.installed, novelOffers, status, providers, query, context,
    ) {
        buildList<Pair<ExtensionShelf.Row, ShelfUpdate>> {
            if (media == ExtensionShelf.Media.STREAMING) {
                val installed = engine.installed.mapTo(HashSet()) { it.key }
                for (offer in streamOffers) {
                    if (offer.key in installed || (!adult && offer.isNsfw)) continue
                    val row = ExtensionShelf.Row(
                        "available:cs:${offer.key}", offer.name, "v${offer.version}", ExtensionShelf.Provider.CLOUDSTREAM,
                        media, offer.iconUrl, offer.language, offer.repoName, offer.repoUrl,
                        offer.authors.takeIf { it.isNotEmpty() }?.joinToString(", "),
                    )
                    add(row to ShelfUpdate.Other(row.version) {
                        runCatching { ExtensionManager.install(context, offer); Unit }
                            .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
                    })
                }
                val installedScripts = scripts.installed.mapTo(HashSet()) { Triple(it.ecosystem, it.repoUrl, it.id) }
                for ((repo, offer) in scriptOffers) {
                    val provider = ExtensionShelf.providerOf(repo.ecosystem) ?: continue
                    if ((!adult && offer.adult) || Triple(repo.ecosystem, repo.url, offer.id) in installedScripts) continue
                    if (provider == ExtensionShelf.Provider.SORA && offer.types.any { it.equals("manga", true) || it.equals("novel", true) }) continue
                    val row = ExtensionShelf.Row(
                        "available:script:${repo.ecosystem}:${repo.url}:${offer.id}", offer.name, offer.version,
                        provider, media, offer.icon, offer.lang, repo.name.ifBlank { ExtensionShelf.repoLabel(repo.url) }, repo.url,
                    )
                    add(row to ShelfUpdate.Other(row.version) {
                        dev.asfakul.yumeiro.sources.ecosystem.EcosystemRegistry.install(context, repo, offer).map { Unit }
                    })
                }
            }
            val installedPackages = tachi.installed.associateBy { it.pkg }
            val apkProvider = when (media) {
                ExtensionShelf.Media.ANIME -> ExtensionShelf.Provider.ANIYOMI
                ExtensionShelf.Media.MANGA -> ExtensionShelf.Provider.MIHON
                else -> null
            }
            if (apkProvider != null) {
                for (offer in apkOffers) {
                    if (offer.repo.kind.name != media.name) continue
                    val current = installedPackages[offer.entry.pkg]
                    if (current != null && (offer.entry.code <= current.versionCode || offer.repo.url == current.repoUrl ||
                            tachi.pending[current.pkg] == offer)) continue
                    val row = ExtensionShelf.Row(
                        "available:${offer.repo.url}:${offer.entry.pkg}:${offer.entry.code}", offer.displayName,
                        offer.entry.version, apkProvider, media, offer.iconUrl, offer.entry.lang,
                        repoName = offer.repo.name.ifBlank { ExtensionShelf.repoLabel(offer.repo.url) },
                        repoUrl = offer.repo.url,
                    )
                    add(row to ShelfUpdate.Apk(offer))
                }
            }
            if (media == ExtensionShelf.Media.NOVEL) {
                val installedIds = novelState.installed.associateBy { it.id }
                for (offer in novelOffers) {
                    val current = installedIds[offer.id]
                    if (current != null && (current.url == offer.url || (current.repoUrl != null && current.repoUrl == offer.repoUrl))) continue
                    val provider = if (offer.formatLabel == "Legado") ExtensionShelf.Provider.LEGADO else ExtensionShelf.Provider.LNREADER
                    val row = ExtensionShelf.Row("available:novel:${offer.repoUrl}:${offer.id}:${offer.version}", offer.name, offer.version, provider, media,
                        offer.iconUrl, offer.languageCode ?: offer.language, ExtensionShelf.repoLabel(offer.repoUrl ?: offer.url), offer.repoUrl, offer.author)
                    add(row to ShelfUpdate.Other(row.version) { dev.asfakul.yumeiro.sources.novel.NovelSources.install(context, offer) })
                }
            }
        }.filter { (row, _) ->
            status == "all" && (providers.isEmpty() || row.provider in providers) &&
                listOfNotNull(row.name, row.lang, row.repoName, row.author).any { it.contains(query.trim(), ignoreCase = true) }
        }
    }
    val sourceSettingsByExtension = remember(tachi.installed, sourceHub.generation) {
        val animeSettings = sourceHub.video.values.flatten()
            .filterIsInstance<dev.asfakul.yumeiro.sources.tachiyomi.AniyomiProvider>()
            .filter { it.hasSettings }
            .associateBy { it.source.id }
        val mangaSettings = sourceHub.manga.values.flatten().mapNotNull { provider ->
            val id = provider.id.removePrefix("mihon:").toLongOrNull()
            if (id != null && provider.settingsKey() != null) id to provider else null
        }.toMap()
        tachi.installed.associate { ext ->
            val targets = when (ext.kind) {
                dev.asfakul.yumeiro.sources.tachiyomi.TachiyomiExtensions.Kind.ANIME -> ext.sourceIds.mapNotNull(animeSettings::get).map { ShelfSourceSettings.Anime(it) }
                dev.asfakul.yumeiro.sources.tachiyomi.TachiyomiExtensions.Kind.MANGA -> ext.sourceIds.mapNotNull(mangaSettings::get).map { ShelfSourceSettings.Manga(it) }
            }
            "ty:${ext.pkg}" to targets
        }
    }
    // R16 Group 2: select all / individual selection and bulk actions.
    var selecting by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var confirmBulkRemove by remember { mutableStateOf(false) }
    var bulkBusy by remember { mutableStateOf(false) }
    fun endSelection() { selecting = false; selected = emptySet() }
    LaunchedEffect(mediaFilter) {
        val forcedMedia = mediaFilter ?: return@LaunchedEffect
        if (mediaKey != forcedMedia.name) {
            mediaKey = forcedMedia.name
            providerKeys = emptyList()
            endSelection()
        }
    }
    // Back while selecting ends selection. Routed through the header's own BackHandler: a separate
    // handler declared here lost to it (composed later, so it wins) and Back left the screen (device run 43701058752).
    LaunchedEffect(engine.installed) { selected = dev.asfakul.yumeiro.online.ExtensionBulk.prune(selected, engine.installed.map { it.key }) }

    suspend fun check(force: Boolean) {
        checking = true
        available = runCatching { ExtensionSources.all(context, force).items }.getOrDefault(available)
        checking = false
    }
    LaunchedEffect(showCs, engine.ready, engine.repos.size) { if (showCs && engine.ready) check(false) }
    val updates = remember(available, engine.installed) { ExtensionManager.updatesFrom(available) }
    // r44 N17 (owner: "extensions don't update automatically, they wait for the user"): updates found here go in
    // right away, silently, for every extension with automatic updates on, the same way the background check does.
    LaunchedEffect(updates) {
        if (updates.isEmpty()) return@LaunchedEffect
        // Run outside the page: this effect restarts whenever an update lands (the list changes), which cancelled
        // the run in the middle of the next install. applyAuto lets only one run go at a time.
        val app = context.applicationContext
        dev.asfakul.yumeiro.online.ExtensionJobs.launch { val r = ExtensionManager.applyAuto(app, updates) ?: return@launch; if (r.updated.isNotEmpty()) OnlineRepository.clearCaches() }
    }

    fun afterChange() { OnlineRepository.clearCaches() }

    fun update(ext: InstalledExtension, remote: RemoteExtension, mode: dev.asfakul.yumeiro.online.ExtensionReview.Mode = dev.asfakul.yumeiro.online.ExtensionReview.Mode.ALWAYS): kotlinx.coroutines.Job = dev.asfakul.yumeiro.online.ExtensionJobs.launch {
        runCatching { if (ext.manual) ExtensionManager.applyUpdate(context, ext, remote) else ExtensionManager.install(context, remote, mode) }
            .onSuccess { AppMessages.success(context, "${it.name} updated to v${it.version}"); afterChange() }
            .onFailure { if (it !is dev.asfakul.yumeiro.online.ExtensionReview.Declined && !dev.asfakul.yumeiro.online.ExtensionJobs.isCancel(it)) AppMessages.error(context, OnlineErrors.friendly(it), "Retry") { update(ext, remote) } }
    }
    /** One at a time, one summary message (R16 Group 2: was one parallel job and one toast per extension). */
    suspend fun bulkUpdate(list: List<Pair<InstalledExtension, RemoteExtension>>) {
        if (list.isEmpty()) return
        bulkBusy = true
        val o = dev.asfakul.yumeiro.online.ExtensionBulk.runEach(list, { it.first.name }) { (e, r) ->
            if (e.manual) ExtensionManager.applyUpdate(context, e, r) else ExtensionManager.install(context, r, dev.asfakul.yumeiro.online.ExtensionReview.Mode.IF_RISKY)
        }
        bulkBusy = false
        afterChange()
        val msg = dev.asfakul.yumeiro.online.ExtensionBulk.summary(tr(R.string.updated_2, "Updated"), o)
        if (o.failed.isEmpty()) AppMessages.success(context, msg) else AppMessages.error(context, msg)
    }
    suspend fun bulkSet(keys: Set<String>, on: Boolean) {
        val list = engine.installed.filter { it.key in keys && it.enabled != on }
        bulkBusy = true
        val o = dev.asfakul.yumeiro.online.ExtensionBulk.runEach(list, { it.name }) { ExtensionManager.setEnabled(context, it.key, on) }
        bulkBusy = false
        afterChange()
        val broken = if (on) list.filter { ExtensionManager.state.value.info(it.key).error != null }.map { it.name } else emptyList()
        val msg = dev.asfakul.yumeiro.online.ExtensionBulk.summary(if (on) tr(R.string.turned_on, "Turned on") else tr(R.string.turned_off_2, "Turned off"), o.copy(ok = o.ok - broken.size, failed = o.failed + broken))
        if (o.failed.isEmpty() && broken.isEmpty()) AppMessages.success(context, if (list.isEmpty()) "Already ${if (on) "on" else "off"}" else msg) else AppMessages.error(context, msg)
        endSelection()
    }
    suspend fun bulkRemove(keys: Set<String>) {
        val list = engine.installed.filter { it.key in keys }
        bulkBusy = true
        val o = dev.asfakul.yumeiro.online.ExtensionBulk.runEach(list, { it.name }) { ExtensionManager.uninstall(context, it.key) }
        bulkBusy = false
        afterChange()
        AppMessages.show(context, dev.asfakul.yumeiro.online.ExtensionBulk.summary(tr(R.string.removed, "Removed"), o))
        endSelection()
    }
    var checkingKey by remember { mutableStateOf<String?>(null) }
    var localPickerMedia by remember { mutableStateOf<dev.asfakul.yumeiro.sources.local.LocalSources.Media?>(null) }
    val localFolderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        val target = localPickerMedia
        localPickerMedia = null
        if (uri != null && target != null) {
            runCatching { dev.asfakul.yumeiro.sources.local.LocalSources.setFolder(context, target, uri) }
                .onFailure { AppMessages.error(context, OnlineErrors.friendly(it)) }
        }
    }
    fun chooseLocalFolder(target: dev.asfakul.yumeiro.sources.local.LocalSources.Media) {
        localPickerMedia = target
        localFolderPicker.launch(null)
    }
    /** Fresh check against the extension's own repository (or its download link). */
    fun checkOne(ext: InstalledExtension) = dev.asfakul.yumeiro.online.ExtensionJobs.launch {
        checkingKey = ext.key
        val result = ExtensionManager.checkUpdate(context, ext)
        checkingKey = null
        when (result) {
            is ExtensionManager.UpdateCheck.UpToDate -> AppMessages.success(context, "${ext.name} is up to date (v${ext.version})")
            is ExtensionManager.UpdateCheck.Available -> update(ext, result.remote)
            is ExtensionManager.UpdateCheck.Unavailable -> AppMessages.error(context, "${ext.name}: ${result.reason}")
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            working = true
            val name = runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
            }.getOrNull()
            dev.asfakul.yumeiro.sources.UniversalAdd.addFile(context, uri, name)
                .onSuccess { AppMessages.success(context, it.message); afterChange() }
                .onFailure { if (it !is dev.asfakul.yumeiro.online.ExtensionReview.Declined) AppMessages.error(context, OnlineErrors.friendly(it)) }
            working = false
        }
    }

    // Rows on screen (after search and filter); "Select all" acts on these.
    val shown = remember(engine.installed, engine.runtime, query, status, updates, langOff) {
        engine.installed.sortedBy { it.name.lowercase() }.filter { ext -> langOff.isEmpty() || dev.asfakul.yumeiro.online.ExtensionLanguages.codeOf(ext.language) !in langOff }.filter { ext ->
                val q = query.trim()
                (q.isEmpty() || ext.name.contains(q, true) || ext.internalName.contains(q, true) || ext.repoName.orEmpty().contains(q, true)) &&
                    when (status) {
                        "on" -> ext.enabled
                        "off" -> !ext.enabled
                        "problems" -> engine.info(ext.key).error != null
                        "updates" -> updates.any { it.first.key == ext.key }
                        else -> true
                    }
            }
    }
    val shownKeys = remember(shown) { shown.map { it.key } }
    if (reposOpen) { AllReposPage(onBack = { reposOpen = false }, onChanged = { afterChange(); scope.launch { check(false) } }); return }
    if (settingsOpen) {
        ExtensionSettingsPage(
            ExtSettingsActions(
                onBack = { settingsOpen = false },
                onAddRepo = { settingsOpen = false; showRepoDialog = true },
                onAddFile = { picker.launch(arrayOf("*/*")) },
                onAddLink = { settingsOpen = false; showLinkDialog = true },
                onMarket = onOpenMarket,
                onChanged = { afterChange(); scope.launch { check(false) } },
            ),
        )
        return
    }
    Column(Modifier.fillMaxSize().testTag("extensions_screen")) {
        val actions: @Composable () -> Unit = {
            if (engine.installed.isNotEmpty() && showCs) IconButton(onClick = { if (selecting) endSelection() else selecting = true }, modifier = Modifier.testTag("extensions_select")) {
                Icon(Icons.Default.Checklist, if (selecting) tr(R.string.stop_selecting, "Stop selecting") else tr(R.string.select_extensions, "Select extensions"), tint = if (selecting) SpotifyGreen else TextPrimary)
            }
            if (media != ExtensionShelf.Media.STREAMING) {
                IconButton(onClick = { shelfRefresh++ }, enabled = !shelfUpdateBusy) {
                    Icon(Icons.Default.Refresh, stringResource(R.string.check_for_update), tint = TextPrimary)
                }
            }
            dev.asfakul.yumeiro.ui.components.SearchIconButton(searchOpen || query.isNotEmpty(), {
                searchOpen = !searchOpen
                if (!searchOpen) query = ""
            }, "extensions_search_toggle")
            IconButton(onClick = onOpenMarket, modifier = Modifier.testTag("extensions_market")) { Icon(Icons.Default.Storefront, tr(R.string.browse_market, "Browse market"), tint = TextPrimary) }
            IconButton(onClick = { toolsOpen = true }, modifier = Modifier.testTag("extensions_tools")) {
                Icon(dev.asfakul.yumeiro.ui.icons.HugeIcons.SlidersHorizontal, tr(R.string.ext_tools, "Tools"), tint = if (status != "all" || providers.isNotEmpty()) SpotifyGreen else TextPrimary)
            }
        }
        if (embedded) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${shelfRows.count { it.media == media }} instaladas", Modifier.weight(1f), color = TextSecondary, fontSize = 13.sp)
                actions()
            }
        } else {
            SubPageHeader(
                title = tr(R.string.extensions, "Extensions"),
                onBack = { if (selecting) endSelection() else onBack() },
                subtitle = if (engine.ready) "${shelfRows.count { it.media == media }} installed" else tr(R.string.loading_2, "Loading…"),
            ) { actions() }
        }
        dev.asfakul.yumeiro.ui.components.HeaderSearchField(searchOpen || query.isNotEmpty(), query, { query = it }, tr(R.string.search_installed_extensions, "Search installed extensions"), "extensions_search")
        if (mediaFilter == null) {
            ShelfTabs(media, { if (it != media) { mediaKey = it.name; providerKeys = emptyList(); if (selecting) endSelection() } })
        }
        if (selecting) SelectionBar(
            count = selected.size,
            allShownSelected = shownKeys.isNotEmpty() && selected.containsAll(shownKeys),
            canUpdate = updates.any { it.first.key in selected },
            busy = bulkBusy,
            onSelectAll = { selected = dev.asfakul.yumeiro.online.ExtensionBulk.toggleAll(selected, shownKeys) },
            onOn = { scope.launch { bulkSet(selected, true) } },
            onOff = { scope.launch { bulkSet(selected, false) } },
            onUpdate = { val keys = selected; dev.asfakul.yumeiro.online.ExtensionJobs.launch { bulkUpdate(updates.filter { it.first.key in keys }); endSelection() } },
            onRemove = { confirmBulkRemove = true },
            onCancel = { endSelection() },
        )
        updatingRow?.let { row ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Instalando ${row.name}…", modifier = Modifier.weight(1f), color = TextPrimary, fontSize = 13.sp)
                TextButton(onClick = { shelfUpdateJob?.cancel() }) { Text(stringResource(R.string.cancel)) }
            }
            androidx.compose.material3.LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth(), color = SpotifyGreen, trackColor = GlassFill,
            )
        }
        if (working || bulkBusy) androidx.compose.material3.LinearProgressIndicator(color = SpotifyGreen, trackColor = GlassFill, modifier = Modifier.fillMaxWidth())

        val mediaReady = when (media) {
            ExtensionShelf.Media.ANIME, ExtensionShelf.Media.MANGA -> tachi.ready
            ExtensionShelf.Media.STREAMING -> engine.ready
            ExtensionShelf.Media.NOVEL -> true
        }
        if (!mediaReady) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { repeat(4) { SkeletonRow(trailing = true) } }
            return@Column
        }
        PullToRefreshBox(
            isRefreshing = if (media == ExtensionShelf.Media.STREAMING) checking else checkingShelf,
            onRefresh = {
                if (media == ExtensionShelf.Media.STREAMING) scope.launch { check(true) }
                else shelfRefresh++
            },
            modifier = Modifier.fillMaxSize()
                // r33 item 28: swipe left / right moves between the Anime / Manga / Novel shelves.
                .tabSwipe(
                    media.ordinal,
                    ExtensionShelf.Media.entries.size,
                    { i ->
                        val m = ExtensionShelf.Media.entries[i]
                        if (mediaFilter == null && m != media) {
                            mediaKey = m.name
                            providerKeys = emptyList()
                            if (selecting) endSelection()
                        }
                    },
                ),
        ) {
            LazyColumn(Modifier.fillMaxSize().testTag("extensions_list"), state = dev.asfakul.yumeiro.ui.components.ScrollMemory.list(if (embedded) "explore_extensions_${media.tag}" else "extensions"), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 48.dp), verticalArrangement = Arrangement.spacedBy(if (embedded) 5.dp else 10.dp)) {
                // The built-in video catalog belongs with the other streaming sources.
                if (media == ExtensionShelf.Media.STREAMING) {
                    item("official_header") {
                        Text(stringResource(R.string.official_built_in), color = TextSecondary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp).testTag("extensions_official"))
                    }
                    if (!officialHub() && dev.asfakul.yumeiro.FeatureFlags.on(context, dev.asfakul.yumeiro.FeatureFlags.Flag.OFFICIAL_CLASSICS)) item("builtin_classics") { ClassicsBuiltinCard() }
                    item("builtin_drama_installed") { DramaBuiltinCard() }
                }
                if (showCs && updates.isNotEmpty()) item("updates") {
                    Surface(shape = yuRound(18), color = SpotifyGreen.copy(alpha = 0.14f), modifier = Modifier.fillMaxWidth().testTag("extensions_updates")) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.SystemUpdate, null, tint = SpotifyGreen)
                            Spacer(Modifier.width(12.dp))
                            Text("${updates.size} update${if (updates.size == 1) "" else "s"} available", color = TextPrimary, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            Button(onClick = { dev.asfakul.yumeiro.online.ExtensionJobs.launch { bulkUpdate(updates) } }, enabled = !bulkBusy, colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = OnAccent), shape = yuRound(20), modifier = Modifier.testTag("extensions_update_all")) {
                                Text(stringResource(R.string.update_all_2))
                            }
                        }
                    }
                }
                if (!shelfEmpty && langCounts.size >= 2) item("languages") {
                    LanguageSection(langCounts, langOff, "extensions") { codes ->
                        dev.asfakul.yumeiro.online.ExtensionLanguages.set(context, langList, codes)
                    }
                }
                if (shelfEmpty) item("empty") {
                    if (media != ExtensionShelf.Media.STREAMING) StateMessage(Icons.Default.Extension, tr(R.string.ext_shelf_empty, "No %1\$s extensions yet", ExtensionShelf.mediaLabel(media)),
                        tr(R.string.ext_shelf_empty_hint, "Add a repository from a provider you trust, then install what you want."),
                        primary = stringResource(R.string.more_sources) to {
                            when (media) {
                                ExtensionShelf.Media.MANGA -> onOpenHubTab(1)
                                ExtensionShelf.Media.NOVEL -> onOpenNovels()
                                ExtensionShelf.Media.ANIME -> onOpenHubTab(0)
                                ExtensionShelf.Media.STREAMING -> onOpenSources()
                            }
                        },
                        secondary = tr(R.string.add_a_repository, "Add a repository") to { showAnyDialog = true }, testTag = "extensions_empty")
                    else StateMessage(Icons.Default.Extension, tr(R.string.no_extensions_installed, "No extensions installed"), tr(R.string.extensions_add_more_online_sources_home, "Extensions add more online sources: home rows, search, details and streams. Yumeiro's own built-in sources are above."),
                        primary = tr(R.string.browse_market, "Browse market") to onOpenMarket, secondary = tr(R.string.add_a_repository, "Add a repository") to { showRepoDialog = true }, testTag = "extensions_empty")
                }
                if (!shelfEmpty && (!showCs || shown.isEmpty()) && otherRows.isEmpty() && availableRows.isEmpty() && (query.isNotBlank() || status != "all" || providers.isNotEmpty())) item("no_match") {
                    StateMessage(Icons.Default.Extension, tr(R.string.no_extension_matches_2, "No extension matches"), if (query.isNotBlank()) tr(R.string.ext_nothing_installed_matches, "Nothing installed matches \"%1\$s\".", query.trim()) else tr(R.string.no_extension_is_in_this_state, "No extension is in this state."),
                        primary = tr(R.string.dw_clear_filters, "Clear filters") to { query = ""; status = "all"; providerKeys = emptyList(); searchOpen = false }, testTag = "extensions_no_match")
                }
                if (showCs) items(shown, key = { it.key }) { ext ->
                    val info = engine.info(ext.key)
                    val upd = updates.firstOrNull { it.first.key == ext.key }?.second
                    InstalledCard(
                        ext = ext, info = info, busy = ext.key in engine.busy || checkingKey == ext.key, update = upd,
                        onCheckUpdate = { checkOne(ext) },
                        onToggle = { on -> scope.launch { ExtensionManager.setEnabled(context, ext.key, on); afterChange()
                            ExtensionManager.state.value.info(ext.key).error?.let { AppMessages.error(context, "${ext.name}: $it") } } },
                        onAuto = { on -> scope.launch { ExtensionManager.setAutoUpdate(context, ext.key, on) } },
                        onUpdate = { upd?.let { update(ext, it) } },
                        onDelete = { confirmDelete = ext },
                        selecting = selecting, isSelected = ext.key in selected,
                        onSelect = { selected = dev.asfakul.yumeiro.online.ExtensionBulk.toggle(selected, ext.key) },
                        onLongPress = { if (!selecting) { selecting = true; selected = setOf(ext.key) } },
                    )
                }
                if (pendingRows.isNotEmpty()) item("shelf_pending_updates", contentType = "section_header") {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Actualizaciones pendientes · ${pendingRows.size}", Modifier.weight(1f),
                            color = TextPrimary, fontWeight = FontWeight.SemiBold)
                        val canUpdate = pendingRows.any { row ->
                            when (val offer = shelfUpdates[row.key]) {
                                is ShelfUpdate.Apk -> offer.offer.entry.pkg !in installQueue
                                is ShelfUpdate.Other -> !shelfUpdateBusy
                                null -> false
                            }
                        }
                        TextButton(onClick = { applyShelfUpdates(pendingRows) }, enabled = canUpdate) {
                            Text(stringResource(R.string.update_all_2))
                        }
                    }
                }
                val installedRows = if (status == "updates") emptyList() else otherRows.filter { it.provider != ExtensionShelf.Provider.WEBSITE }.filterNot { it.key in shelfUpdates }
                items(pendingRows + installedRows, key = { it.key }, contentType = { "installed_extension" }) { r ->
                    val offer = shelfUpdates[r.key]
                    val pkg = r.key.removePrefix("ty:").takeIf { r.key.startsWith("ty:") }
                    val progress = pkg?.let(installQueue::get)
                    if (r == installedRows.firstOrNull() && pendingRows.isNotEmpty()) {
                        Text(tr(R.string.installed, "Installed"), color = TextSecondary,
                            modifier = Modifier.padding(vertical = 8.dp))
                    }
                    val settings = sourceSettingsByExtension[r.key].orEmpty()
                    ShelfRowCard(
                        row = r,
                        onOpen = { openRow(r) },
                        updateVersion = offer?.version,
                        onUpdate = offer?.let { { applyShelfUpdates(listOf(r)) } },
                        updateEnabled = progress == null && (offer is ShelfUpdate.Apk || !shelfUpdateBusy),
                        installProgress = progress,
                        onCancelQueued = pkg?.takeIf { progress?.active == false }?.let { { TachiyomiExtensions.cancelQueuedInstall(it) } },
                        compact = embedded,
                        onRepository = r.repoUrl?.let { url -> { openRepository(url) } },
                        onSettings = settings.takeIf { it.isNotEmpty() }?.let { targets ->
                            {
                                if (targets.size == 1) sourceSettingsTarget = targets.single()
                                else sourceSettingsChoices = targets
                            }
                        },
                    )
                }
                // r57 item 33b (original 2.7.x): added websites have their own "Websites" section, managed like an extension.
                val siteRows = otherRows.filter { it.provider == ExtensionShelf.Provider.WEBSITE }
                if (siteRows.isNotEmpty()) item("websites_header") {
                    Text(stringResource(R.string.websites), color = TextSecondary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp).testTag("extensions_websites"))
                }
                items(siteRows, key = { it.key }, contentType = { "installed_extension" }) { r -> ShelfRowCard(row = r, onOpen = { openRow(r) }, compact = embedded) }
                if (availableRows.isNotEmpty()) item("available_extensions") {
                    Text(stringResource(R.string.available), color = TextSecondary, fontWeight = FontWeight.SemiBold)
                }
                items(availableRows, key = { (row, _) -> row.key }, contentType = { "offer" }) { (row, offer) ->
                    val pkg = (offer as? ShelfUpdate.Apk)?.offer?.entry?.pkg
                    val progress = pkg?.let(installQueue::get)
                    ShelfRowCard(
                        row = row,
                        onOpen = {},
                        compact = embedded,
                        updateEnabled = progress == null && (offer is ShelfUpdate.Apk || !shelfUpdateBusy),
                        onInstall = { applyShelfUpdates(listOf(row), mapOf(row.key to offer)) },
                        installProgress = progress,
                        onCancelQueued = pkg?.takeIf { progress?.active == false }?.let { { TachiyomiExtensions.cancelQueuedInstall(it) } },
                        onRepository = row.repoUrl?.let { url -> { openRepository(url) } },
                    )
                }
                if (!embedded) item("custom_storage_root") {
                    Surface(shape = yuRound(18), color = GlassFill, modifier = Modifier.fillMaxWidth().testTag("extensions_storage_root")) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.FolderOpen, null, tint = SpotifyGreen)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Carpeta de archivos", color = TextPrimary, fontWeight = FontWeight.SemiBold)
                                Text(
                                    if (storageRoot.treeUri != null) {
                                        dev.asfakul.yumeiro.storage.StorageRoot.displayPath(context)
                                            ?: "Carpeta seleccionada"
                                    } else {
                                        "Elige dónde guardar descargas y archivos locales"
                                    },
                                    color = TextTertiary,
                                    fontSize = 12.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            TextButton(
                                onClick = { dev.asfakul.yumeiro.storage.StorageRoot.requestConfiguration() },
                                modifier = Modifier.testTag("extensions_storage_root_choose"),
                            ) { Text(if (storageRoot.treeUri == null) "Elegir" else "Cambiar", color = SpotifyGreen) }
                        }
                    }
                }
                if (!embedded && (media == ExtensionShelf.Media.ANIME || media == ExtensionShelf.Media.MANGA)) item("local_source_folder") {
                    val target = if (media == ExtensionShelf.Media.MANGA) {
                        dev.asfakul.yumeiro.sources.local.LocalSources.Media.MANGA
                    } else {
                        dev.asfakul.yumeiro.sources.local.LocalSources.Media.ANIME
                    }
                    val configured = if (target == dev.asfakul.yumeiro.sources.local.LocalSources.Media.MANGA) {
                        localSources.mangaTree != null
                    } else {
                        localSources.animeTree != null
                    }
                    Surface(shape = yuRound(18), color = GlassFill, modifier = Modifier.fillMaxWidth().testTag("extensions_local_source")) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.FolderOpen, null, tint = SpotifyGreen)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(if (target == dev.asfakul.yumeiro.sources.local.LocalSources.Media.MANGA) "Manga local" else "Anime local", color = TextPrimary, fontWeight = FontWeight.SemiBold)
                                Text(if (configured) "Carpeta local configurada" else "Elige una carpeta del dispositivo", color = TextTertiary, fontSize = 12.sp)
                            }
                            TextButton(onClick = { chooseLocalFolder(target) }, modifier = Modifier.testTag("extensions_local_source_choose")) {
                                Text(if (configured) "Cambiar" else "Elegir", color = SpotifyGreen)
                            }
                            if (configured) {
                                IconButton(onClick = { dev.asfakul.yumeiro.sources.local.LocalSources.clearFolder(context, target) }, modifier = Modifier.testTag("extensions_local_source_remove")) {
                                    Icon(Icons.Default.Close, "Quitar carpeta local", tint = TextSecondary)
                                }
                            }
                        }
                    }
                }
                if (!embedded) item("all_repos") {
                    Surface(shape = yuRound(18), color = GlassFill, onClick = { reposOpen = true }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp).testTag("extensions_all_repos")) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Storefront, null, tint = SpotifyGreen)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(tr(R.string.ext_all_repos, "All repos"), color = TextPrimary, fontWeight = FontWeight.SemiBold)
                                Text(tr(R.string.ext_all_repos_hint, "Every repository you added, for every provider"), color = TextTertiary, fontSize = 12.sp)
                            }
                        }
                    }
                }
                // 22-Dec item 65: pop-ups and site checks moved into Extension settings (repositories, security, popup manager, tools).
                item("ext_settings") {
                    Surface(shape = yuRound(18), color = GlassFill, onClick = { settingsOpen = true }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("extensions_settings_entry")) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Settings, null, tint = SpotifyGreen)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(tr(R.string.es_title, "Extension settings"), color = TextPrimary, fontWeight = FontWeight.SemiBold)
                                Text(tr(R.string.es_entry_hint, "Repositories, security checks, pop-ups and tools"), color = TextTertiary, fontSize = 12.sp)
                            }
                        }
                    }
                }
                item("note") {
                    Text(
                        stringResource(R.string.extensions_run_code_from_their_authors),
                        color = TextTertiary, fontSize = 11.sp, lineHeight = 15.sp, modifier = Modifier.padding(top = 12.dp),
                    )
                }
            }
        }
    }

    if (showFilters) dev.asfakul.yumeiro.ui.components.FilterSheet(
        onDismiss = { showFilters = false }, onReset = if (status != "all" || providers.isNotEmpty()) ({ status = "all"; providerKeys = emptyList() }) else null, resultCount = null, tag = "extensions_filter_sheet",
    ) {
        dev.asfakul.yumeiro.ui.components.FilterGroup(tr(R.string.show, "Show")) {
            listOf("all" to "All", "on" to "On", "off" to tr(R.string.off, "Off"), "problems" to tr(R.string.needs_attention, "Needs attention"), "updates" to tr(R.string.has_update, "Has update")).forEach { (k, l) ->
                OnlineChip(l, status == k, { status = k }, Modifier.testTag("extensions_status_$k"))
            }
        }
        val offered = ExtensionShelf.providersOn(shelfRows, media)
        if (offered.size > 1) dev.asfakul.yumeiro.ui.components.FilterGroup(tr(R.string.ext_providers, "Providers")) {
            offered.forEach { pv ->
                OnlineChip(pv.label, pv in providers, { providerKeys = if (pv in providers) providerKeys - pv.name else providerKeys + pv.name }, Modifier.testTag("ext_provider_${pv.name.lowercase()}"))
            }
        }
    }
    if (toolsOpen) ExtensionToolsSheet(
        onDismiss = { toolsOpen = false }, filterCount = (if (status != "all") 1 else 0) + providers.size,
        onSearch = { searchOpen = true }, onFilter = { showFilters = true }, onProviders = onOpenSources, onAllRepos = { reposOpen = true },
        onAddAny = { showAnyDialog = true }, onAddRepo = { showRepoDialog = true }, onAddFile = { picker.launch(arrayOf("*/*")) }, onAddLink = { showLinkDialog = true },
        onAddWebsite = { showWebsiteDialog = true },
    )
    if (showAnyDialog) dev.asfakul.yumeiro.ui.screens.sources.UniversalAddDialog(onDismiss = { showAnyDialog = false; afterChange() },
        onServer = { AppMessages.show(context, it.message); onOpenSources() })
    if (showRepoDialog) InputDialog(
        title = tr(R.string.add_repository, "Add repository"), label = tr(R.string.repository_link, "Repository link"), hint = "https://…/repo.json or a GitHub repo",
        confirm = tr(R.string.add, "Add"), onDismiss = { showRepoDialog = false },
    ) { text, done ->
        scope.launch {
            // OWN-4: a Vega, SkyStream, Stremio, Aniyomi/Mihon or single-extension link works here too.
            dev.asfakul.yumeiro.sources.UniversalAdd.addFromRepoDialog(context, text)
                .onSuccess { (repo, other) ->
                    done(null); showRepoDialog = false
                    if (repo != null) { AppMessages.success(context, "Added ${repo.name}"); check(true); onOpenMarket() }
                    else { AppMessages.success(context, other?.message ?: tr(R.string.added, "Added")); afterChange() }
                }
                .onFailure { if (it is dev.asfakul.yumeiro.online.ExtensionReview.Declined) { done(null); showRepoDialog = false } else done(OnlineErrors.friendly(it)) }
        }
    }
    // r55 item 33: a website (movies, shows, manga or novels) added by its address, next to Add repository.
    if (showWebsiteDialog) InputDialog(
        title = tr(R.string.ws_add, "Add a website"), label = tr(R.string.ws_add_hint, "The website's address, for example example.com"), hint = "https://…",
        confirm = tr(R.string.add, "Add"), onDismiss = { showWebsiteDialog = false },
    ) { text, done ->
        scope.launch {
            dev.asfakul.yumeiro.sources.websites.WebsiteSources.add(context, text)
                .onSuccess {
                    // r62 item 2A: a site added with warnings (no search, a per-play human check) says them.
                    val notes = dev.asfakul.yumeiro.sources.websites.WebsiteSources.verdictOf[it.base]?.reason.orEmpty()
                    AppMessages.success(context, tr(R.string.ua_website_added, "%1\$s added as a source. Its titles are in Browse and Search", it.shown) + if (notes.isBlank()) "" else ". $notes")
                    OnlineRepository.clearCaches(); done(null); showWebsiteDialog = false; afterChange()
                }
                .onFailure { done(OnlineErrors.friendly(it)) }
        }
    }
    if (showLinkDialog) InputDialog(
        title = tr(R.string.install_from_link, "Install from link"), label = tr(R.string.extension_link, "Extension link"), hint = "https://…/Extension.cs3 (any format is detected)",
        confirm = tr(R.string.install, "Install"), onDismiss = { showLinkDialog = false },
    ) { text, done ->
        scope.launch {
            dev.asfakul.yumeiro.sources.UniversalAdd.add(context, text)
                .onSuccess { AppMessages.success(context, it.message); done(null); showLinkDialog = false; afterChange() }
                .onFailure { if (it is dev.asfakul.yumeiro.online.ExtensionReview.Declined) { done(null); showLinkDialog = false } else done(OnlineErrors.friendly(it)) }
        }
    }
    if (sourceSettingsChoices.isNotEmpty()) TsukiDialog(
        onDismissRequest = { sourceSettingsChoices = emptyList() },
        title = { Text(tr(R.string.settings, "Settings")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                sourceSettingsChoices.forEach { target ->
                    TextButton(onClick = { sourceSettingsChoices = emptyList(); sourceSettingsTarget = target }) {
                        Text(target.title, color = SpotifyGreen)
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = { sourceSettingsChoices = emptyList() }) { Text(stringResource(R.string.cancel)) } },
        confirmButton = { TextButton(onClick = { sourceSettingsChoices = emptyList() }) { Text(stringResource(R.string.done)) } },
    )
    sourceSettingsTarget?.let { target ->
        when (target) {
            is ShelfSourceSettings.Anime -> dev.asfakul.yumeiro.ui.screens.manga.AniyomiSourceSettingsSheet(target.provider) { sourceSettingsTarget = null }
            is ShelfSourceSettings.Manga -> dev.asfakul.yumeiro.ui.screens.manga.SourceSettingsSheet(target.provider) { sourceSettingsTarget = null }
        }
    }
    confirmDelete?.let { ext ->
        TsukiDialog(
            tone = dev.asfakul.yumeiro.ui.components.DialogTone.DANGER,
            onDismissRequest = { confirmDelete = null },
            title = { Text(stringResource(R.string.remove, ext.name)) },
            text = { Text(stringResource(R.string.its_sources_disappear_from_online_you)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = null
                    scope.launch {
                        ExtensionManager.uninstall(context, ext.key); afterChange()
                        AppMessages.show(context, "${ext.name} removed")
                    }
                }, modifier = Modifier.testTag("extensions_confirm_delete")) { Text(stringResource(R.string.remove_2), color = ErrorColor) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (confirmBulkRemove) TsukiDialog(
        tone = dev.asfakul.yumeiro.ui.components.DialogTone.DANGER,
        onDismissRequest = { confirmBulkRemove = false },
        title = { Text(if (selected.size == 1) tr(R.string.l_remove_one_ext, "Remove 1 extension?") else tr(R.string.l_remove_exts, "Remove %1\$d extensions?", selected.size)) },
        text = { Text(stringResource(R.string.their_sources_disappear_from_online_you)) },
        confirmButton = {
            TextButton(onClick = { confirmBulkRemove = false; val keys = selected; scope.launch { bulkRemove(keys) } },
                modifier = Modifier.testTag("extensions_bulk_confirm_remove")) { Text(stringResource(R.string.remove_2), color = ErrorColor) }
        },
        dismissButton = { TextButton(onClick = { confirmBulkRemove = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun InstalledCard(
    ext: InstalledExtension, info: ExtensionManager.LoadInfo, busy: Boolean, update: RemoteExtension?,
    onToggle: (Boolean) -> Unit, onAuto: (Boolean) -> Unit, onUpdate: () -> Unit, onDelete: () -> Unit,
    onCheckUpdate: () -> Unit = {},
    selecting: Boolean = false, isSelected: Boolean = false, onSelect: () -> Unit = {}, onLongPress: () -> Unit = {},
) {
    var menu by remember { mutableStateOf(false) }
    var showReport by remember { mutableStateOf(false) }
    var report by remember(ext.fileName) { mutableStateOf<dev.asfakul.yumeiro.online.ExtensionScanner.Report?>(null) }

    var editUrl by remember { mutableStateOf<com.lagradost.cloudstream3.MainAPI?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val plugin = remember(info.loaded, ext.key) { ExtensionManager.pluginOf(ext.key) as? com.lagradost.cloudstream3.plugins.Plugin }
    // F7: the extension's clone sites are listed with it (they share its file).
    val cloneTick by dev.asfakul.yumeiro.online.SiteClones.versionFlow.collectAsState()
    val apis = remember(info.loaded, info.providers, cloneTick) {
        ExtensionManager.allProviders().filter { it.name in info.providers || dev.asfakul.yumeiro.online.SiteClones.originOf(it.name) in info.providers }
    }
    var cloneOf by remember { mutableStateOf<com.lagradost.cloudstream3.MainAPI?>(null) }
    LaunchedEffect(ext.fileName) { report = ExtensionManager.reportFor(context, ext) }
    var signedIn by remember(ext.key) { mutableStateOf(apis.any { a -> siteHost(a.mainUrl)?.let { dev.asfakul.yumeiro.online.web.SiteLogins.has(context, it) } == true }) }
    fun signIn(api: com.lagradost.cloudstream3.MainAPI) {
        dev.asfakul.yumeiro.online.web.BrowserCheck.openSite(api.mainUrl.trimEnd('/') + "/", dev.asfakul.yumeiro.online.web.BrowserCheck.Purpose.LOGIN) { ok ->
            if (ok) { signedIn = true; OnlineRepository.clearCaches(); AppMessages.success(context, "${api.name} will use your sign-in") }
        }
    }
    fun openSiteInApp(api: com.lagradost.cloudstream3.MainAPI, site: String) {
        dev.asfakul.yumeiro.online.web.BrowserCheck.openSite(site) { ok ->
            if (ok) { OnlineRepository.clearCaches(); AppMessages.success(context, tr(R.string.site_opened_reload, "%1\$s will reload with this visit", api.name)) }
        }
    }
    fun signOut() {
        apis.forEach { a -> siteHost(a.mainUrl)?.let { dev.asfakul.yumeiro.online.web.SiteLogins.remove(context, it) } }
        signedIn = false; OnlineRepository.clearCaches(); AppMessages.show(context, tr(R.string.signed_out_of_s_site, "Signed out of %1\$s's site", ext.name))
    }
    report?.takeIf { showReport }?.let { rep ->
        TsukiDialog(
            tone = dev.asfakul.yumeiro.ui.components.DialogTone.WARNING,
            onDismissRequest = { showReport = false },
            title = { Text(stringResource(R.string.safety_check, ext.name)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(rep.summary, color = levelColor(rep.level), fontWeight = FontWeight.SemiBold)
                    rep.findings.forEach { f -> Text("• ${f.title} — ${f.detail}", color = TextSecondary, fontSize = 12.sp, lineHeight = 16.sp) }
                    Text(stringResource(R.string.static_check_of_the_installed_file, rep.classes, rep.methods), color = TextTertiary, fontSize = 11.sp)
                }
            },
            confirmButton = { TextButton(onClick = { showReport = false }) { Text(stringResource(R.string.ok)) } },
        )
    }
    fun openSettings() {
        val open = plugin?.openSettings ?: return
        dev.asfakul.yumeiro.online.ExtensionSetup.openSettings(context, ext.key, open).onFailure { AppMessages.error(context, "${ext.name} settings couldn't open. ${dev.asfakul.yumeiro.online.OnlineErrors.friendly(it, "Try updating the extension.")}") }
    }
    editUrl?.let { api ->
        InputDialog(
            title = tr(R.string.website_address, "Website address"), label = api.name, hint = ProviderOverrides.mainUrl(api.name) ?: api.mainUrl, confirm = tr(R.string.save, "Save"),
            onDismiss = { editUrl = null },
        ) { text, done ->
            if (text.isNotBlank() && ProviderOverrides.normalize(text) == null) done(tr(R.string.that_isnt_a_web_address, "That isn't a web address"))
            else { ProviderOverrides.setMainUrl(api, text); done(null); editUrl = null
                AppMessages.success(context, if (text.isBlank()) "${api.name} uses its default address" else "${api.name} now uses ${api.mainUrl}") }
        }
    }
    cloneOf?.let { api ->
        InputDialog(
            title = tr(R.string.clone_site, "Clone site"), label = "Address of a site like ${api.name}", hint = "https://another-site.example", confirm = tr(R.string.add_clone, "Add clone"),
            onDismiss = { cloneOf = null },
        ) { text, done ->
            dev.asfakul.yumeiro.online.SiteClones.add(context, api, text)
                .onSuccess { name -> done(null); cloneOf = null; AppMessages.success(context, tr(R.string.added_it_searches_and_opens_like, "Added %1\$s. It searches and opens like any source", name)) }
                .onFailure { done(it.message ?: tr(R.string.couldnt_add_that_clone, "Couldn't add that clone")) }
        }
    }
    Surface(
        shape = yuRound(20), color = if (isSelected) SpotifyGreen.copy(alpha = 0.16f) else GlassFill,
        modifier = Modifier.fillMaxWidth().testTag("extension_${ext.internalName}")
            .semantics { if (selecting) selected = isSelected }
            .combinedClickable(onClick = { if (selecting) onSelect() }, onLongClick = onLongPress, onLongClickLabel = tr(R.string.hx_select, "Select")),
    ) {
        Column(Modifier.padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (selecting) androidx.compose.material3.Checkbox(
                    checked = isSelected, onCheckedChange = { onSelect() },
                    colors = androidx.compose.material3.CheckboxDefaults.colors(checkedColor = SpotifyGreen, checkmarkColor = OnAccent),
                    modifier = Modifier.testTag("extension_select_${ext.internalName}"),
                )
                ExtensionIcon(ext.iconUrl)
                Spacer(Modifier.width(12.dp))
                // F-21: shared label — name + language chip, then "3 sources • CloudStream • Repo • v12".
                val rich = remember { dev.asfakul.yumeiro.FeatureFlags.on(context, dev.asfakul.yumeiro.FeatureFlags.Flag.EXTENSION_LABELS) }
                val label = remember(rich, ext.name, ext.language, ext.version, info.loaded, info.providers.size) {
                    if (!rich) dev.asfakul.yumeiro.online.ExtensionLabels.Label(ext.name, null, "v${ext.version}")
                    else dev.asfakul.yumeiro.online.ExtensionLabels.build(
                        ext.name, ext.language, info.providers.size.takeIf { info.loaded }, "CloudStream", "", listOf("v${ext.version}"),
                    )
                }
                Column(Modifier.weight(1f)) {
                    ExtensionLabelText(label, titleColor = TextPrimary, lineColor = TextTertiary)
                    val author = ext.authors.takeIf { it.isNotEmpty() }?.joinToString(" · @")
                    Text(ExtensionShelf.originLabel(ext.repoName, ext.repoUrl, author), color = TextSecondary, fontSize = 12.sp,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    ProviderTag(ExtensionShelf.Provider.CLOUDSTREAM, Modifier.padding(top = 3.dp))
                }
                if (busy) CircularProgressIndicator(Modifier.size(22.dp), color = SpotifyGreen, strokeWidth = 2.dp)
                else if (!selecting) Switch(
                    checked = ext.enabled, onCheckedChange = onToggle,
                    colors = dev.asfakul.yumeiro.ui.theme.yumeSwitchColors(),
                    modifier = Modifier.testTag("extension_toggle_${ext.internalName}"),
                )
                if (!selecting && plugin?.openSettings != null && ext.enabled) IconButton(onClick = { openSettings() }, modifier = Modifier.testTag("extension_settings_${ext.internalName}")) {
                    Icon(Icons.Default.Settings, stringResource(R.string.settings), tint = TextSecondary)
                }
                if (!selecting) IconButton(onClick = { menu = true }, modifier = Modifier.testTag("extension_more_${ext.internalName}")) {
                    Icon(Icons.Default.MoreVert, stringResource(R.string.more), tint = TextSecondary)
                    dev.asfakul.yumeiro.ui.components.YuMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        if (plugin?.openSettings != null && ext.enabled) dev.asfakul.yumeiro.ui.components.YuMenuItem(text = { Text(stringResource(R.string.settings)) }, leadingIcon = { Icon(Icons.Default.Settings, null) }, onClick = { menu = false; openSettings() })
                        apis.forEach { api ->
                            dev.asfakul.yumeiro.ui.components.YuMenuItem(text = { Text(if (apis.size > 1) "Website address · ${api.name}" else tr(R.string.website_address, "Website address")) }, leadingIcon = { Icon(Icons.Default.Language, null) }, onClick = { menu = false; editUrl = api })
                        }
                        // F7: a copy of a source that reads a clone site; clones themselves can be removed here.
                        if (ext.enabled) apis.filter { api -> !dev.asfakul.yumeiro.online.SiteClones.isClone(api.name) }.forEach { api ->
                            dev.asfakul.yumeiro.ui.components.YuMenuItem(text = { Text(if (apis.size > 1) "Clone site · ${api.name}" else tr(R.string.clone_site, "Clone site")) }, leadingIcon = { Icon(Icons.Default.ContentCopy, null) },
                                onClick = { menu = false; cloneOf = api }, modifier = Modifier.testTag("extension_clone_${api.name}"))
                        }
                        apis.filter { api -> dev.asfakul.yumeiro.online.SiteClones.isClone(api.name) }.forEach { api ->
                            dev.asfakul.yumeiro.ui.components.YuMenuItem(text = { Text(stringResource(R.string.remove_clone, api.name)) }, leadingIcon = { Icon(Icons.Default.Delete, null) },
                                onClick = { menu = false; dev.asfakul.yumeiro.online.SiteClones.remove(context, api.name); AppMessages.info(context, tr(R.string.removed_2, "Removed %1\$s", api.name)) },
                                modifier = Modifier.testTag("extension_clone_remove_${api.name}"))
                        }
                        if (update != null) dev.asfakul.yumeiro.ui.components.YuMenuItem(text = { Text(stringResource(R.string.update_to_v, update.version)) }, leadingIcon = { Icon(Icons.Default.SystemUpdate, null) }, onClick = { menu = false; onUpdate() })
                        dev.asfakul.yumeiro.ui.components.YuMenuItem(text = { Text(stringResource(R.string.check_for_update)) }, leadingIcon = { Icon(Icons.Default.Refresh, null) }, onClick = { menu = false; onCheckUpdate() })
                        // r73 item 50: open the source's site in Yumeiro's browser (pass Cloudflare or whatever the site wants).
                        if (ext.enabled) apis.forEach { api ->
                            val site = dev.asfakul.yumeiro.online.web.OpenSite.urlOf(api.mainUrl)
                            if (site != null) dev.asfakul.yumeiro.ui.components.YuMenuItem(
                                text = { Text(if (apis.size > 1) tr(R.string.open_site_in_app, "Open site in the app") + " · ${api.name}" else tr(R.string.open_site_in_app, "Open site in the app")) },
                                leadingIcon = { Icon(Icons.Default.Language, null) },
                                onClick = { menu = false; openSiteInApp(api, site) }, modifier = Modifier.testTag("extension_open_site_${api.name}"))
                        }
                        if (ext.enabled) apis.forEach { api ->
                            dev.asfakul.yumeiro.ui.components.YuMenuItem(text = { Text(if (apis.size > 1) "Sign in to site · ${api.name}" else tr(R.string.sign_in_to_site, "Sign in to site")) }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.Login, null) }, onClick = { menu = false; signIn(api) })
                        }
                        if (signedIn) dev.asfakul.yumeiro.ui.components.YuMenuItem(text = { Text(stringResource(R.string.sign_out_of_site)) }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.Logout, null) }, onClick = { menu = false; signOut() })
                        if (report != null) dev.asfakul.yumeiro.ui.components.YuMenuItem(text = { Text(stringResource(R.string.safety_check_2)) }, leadingIcon = { Icon(Icons.Default.Shield, null) }, onClick = { menu = false; showReport = true })
                        if (!ext.manual) dev.asfakul.yumeiro.ui.components.YuMenuItem(
                            text = { Text(if (ext.autoUpdate) tr(R.string.turn_off_auto_update, "Turn off auto-update") else tr(R.string.turn_on_auto_update, "Turn on auto-update")) },
                            leadingIcon = { Icon(Icons.Default.Refresh, null) }, onClick = { menu = false; onAuto(!ext.autoUpdate) },
                        )
                        dev.asfakul.yumeiro.ui.components.YuMenuItem(text = { Text(stringResource(R.string.remove_2), color = ErrorColor) }, leadingIcon = { Icon(Icons.Default.Delete, null, tint = ErrorColor) },
                            onClick = { menu = false; onDelete() }, modifier = Modifier.testTag("extension_delete_${ext.internalName}"))
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                when {
                    !ext.enabled -> Pill(tr(R.string.off, "Off"), TextTertiary)
                    info.error != null -> Pill(tr(R.string.error, "Error"), ErrorColor)
                    info.loaded -> Pill(if (dev.asfakul.yumeiro.FeatureFlags.on(context, dev.asfakul.yumeiro.FeatureFlags.Flag.EXTENSION_LABELS)) "On" else "${info.providers.size} source${if (info.providers.size == 1) "" else "s"}")
                }
                if (!ext.manual) Pill(if (ext.autoUpdate) tr(R.string.auto_update, "Auto-update") else tr(R.string.manual_updates, "Manual updates"), TextSecondary)
                if (update != null) Pill(tr(R.string.update_v, "Update v%1\$s", update.version), WarnColor)
                report?.let { r -> androidx.compose.foundation.layout.Box(Modifier.clickable { showReport = true }) { Pill(levelLabel(r.level), levelColor(r.level)) } }
                if (signedIn) Pill(tr(R.string.signed_in, "Signed in"), SpotifyGreen)
            }
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (update != null) Button(
                    onClick = onUpdate, enabled = !busy, colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = OnAccent),
                    shape = yuRound(18), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                    modifier = Modifier.height(32.dp).testTag("extension_update_${ext.internalName}"),
                ) { Icon(Icons.Default.SystemUpdate, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.update_to_v, update.version), fontSize = 12.sp) }
                else dev.asfakul.yumeiro.ui.components.GlassOutlinedButton(
                    onClick = onCheckUpdate, enabled = !busy && !(ext.manual && !ext.sourceUrl.startsWith("http")),
                    shape = yuRound(18), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                    modifier = Modifier.height(32.dp).testTag("extension_check_${ext.internalName}"),
                ) { Icon(Icons.Default.Refresh, null, tint = TextSecondary, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.check_for_update), color = TextSecondary, fontSize = 12.sp) }
                if (ext.enabled && apis.isNotEmpty() && !signedIn) TextButton(onClick = { signIn(apis.first()) }, contentPadding = PaddingValues(horizontal = 8.dp), modifier = Modifier.height(32.dp)) {
                    Text(stringResource(R.string.sign_in_to_site), color = SpotifyGreen, fontSize = 12.sp)
                }
            }
            info.error?.takeIf { ext.enabled }?.let { err ->
                // 22-Dec item 76 A/B: a plain "Extension unavailable" (the reason only when it is written for people)
                // and one-tap Reload, instead of the raw error text.
                val scope = androidx.compose.runtime.rememberCoroutineScope()
                var reloading by remember(ext.key) { mutableStateOf(false) }
                val reason = err.takeUnless { dev.asfakul.yumeiro.online.OnlineErrors.looksTechnical(it) }?.take(160)
                Row(Modifier.padding(top = 8.dp, end = 8.dp).testTag("extension_unavailable_${ext.internalName}"), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Warning, null, tint = ErrorColor, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (reason != null) tr(R.string.extension_unavailable_reason, "Extension unavailable: %1\$s", reason) else tr(R.string.extension_unavailable, "Extension unavailable"),
                        color = TextSecondary, fontSize = 12.sp, modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        enabled = !reloading && !busy,
                        onClick = {
                            reloading = true
                            scope.launch {
                                val ok = runCatching { ExtensionManager.reload(context, ext.key) }.getOrDefault(false)
                                reloading = false
                                if (ok) AppMessages.success(context, tr(R.string.extension_reloaded, "%1\$s is working again", ext.name))
                                else AppMessages.error(context, tr(R.string.extension_still_unavailable, "%1\$s is still unavailable. Try updating it", ext.name))
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp), modifier = Modifier.height(32.dp).testTag("extension_reload_${ext.internalName}"),
                    ) { Text(tr(R.string.reload, "Reload"), color = SpotifyGreen, fontSize = 12.sp) }
                }
            }
            if (info.loaded && info.providers.isNotEmpty()) Text(info.providers.joinToString(", "), color = TextTertiary, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp, end = 8.dp))
        }
    }
}

/** Bar shown while selecting: count, select all (of what is shown) and the bulk actions. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun SelectionBar(
    count: Int, allShownSelected: Boolean, canUpdate: Boolean, busy: Boolean,
    onSelectAll: () -> Unit, onOn: () -> Unit, onOff: () -> Unit, onUpdate: () -> Unit, onRemove: () -> Unit, onCancel: () -> Unit,
) {
    Surface(shape = yuRound(18), color = GlassFill, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).testTag("extensions_selection_bar")) {
        Column(Modifier.padding(horizontal = 6.dp, vertical = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.Checkbox(
                    checked = allShownSelected, onCheckedChange = { onSelectAll() }, enabled = !busy,
                    colors = androidx.compose.material3.CheckboxDefaults.colors(checkedColor = SpotifyGreen, checkmarkColor = OnAccent),
                    modifier = Modifier.testTag("extensions_select_all"),
                )
                Text(if (count == 0) tr(R.string.hx_select_all, "Select all") else "$count selected", color = TextPrimary, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f).testTag("extensions_selected_count"))
                TextButton(onClick = onCancel, modifier = Modifier.testTag("extensions_bulk_cancel")) { Text(stringResource(R.string.done), color = TextSecondary) }
            }
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(start = 6.dp, bottom = 2.dp)) {
                val on = count > 0 && !busy
                TextButton(onClick = onOn, enabled = on, modifier = Modifier.testTag("extensions_bulk_on")) { Text(stringResource(R.string.turn_on), color = if (on) SpotifyGreen else TextTertiary) }
                TextButton(onClick = onOff, enabled = on, modifier = Modifier.testTag("extensions_bulk_off")) { Text(stringResource(R.string.turn_off), color = if (on) TextPrimary else TextTertiary) }
                if (canUpdate) TextButton(onClick = onUpdate, enabled = on, modifier = Modifier.testTag("extensions_bulk_update")) { Text(stringResource(R.string.update), color = if (on) WarnColor else TextTertiary) }
                TextButton(onClick = onRemove, enabled = on, modifier = Modifier.testTag("extensions_bulk_remove")) { Text(stringResource(R.string.remove_2), color = if (on) ErrorColor else TextTertiary) }
            }
        }
    }
}

/** Text input dialog that stays open and shows the error until the action succeeds. */
@Composable
internal fun InputDialog(
    title: String, label: String, hint: String, confirm: String, onDismiss: () -> Unit,
    onConfirm: (text: String, done: (error: String?) -> Unit) -> Unit,
) {
    var text by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    TsukiDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = text, onValueChange = { text = it; error = null }, label = { Text(label) },
                    placeholder = { Text(hint, fontSize = 12.sp) }, singleLine = true, isError = error != null, enabled = !busy,
                    modifier = Modifier.fillMaxWidth().testTag("input_dialog_field"),
                )
                error?.let { Text(it, color = ErrorColor, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp).testTag("input_dialog_error")) }
                if (busy) androidx.compose.material3.LinearProgressIndicator(color = SpotifyGreen, modifier = Modifier.fillMaxWidth().padding(top = 10.dp))
            }
        },
        confirmButton = {
            TextButton(enabled = text.isNotBlank() && !busy, onClick = {
                busy = true
                onConfirm(text.trim()) { err -> busy = false; error = err }
            }, modifier = Modifier.testTag("input_dialog_confirm")) { Text(confirm) }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss, modifier = Modifier.testTag("input_dialog_cancel")) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Host of an extension's site, for its sign-in. */
internal fun siteHost(url: String): String? = runCatching { java.net.URI(url.trim()).host }.getOrNull()?.lowercase()?.removePrefix("www.")
