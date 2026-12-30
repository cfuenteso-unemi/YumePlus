/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.online

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.sources.tachiyomi.TachiyomiExtensions
import dev.asfakul.yumeiro.ui.screens.online.ExtensionShelf.Media
import dev.asfakul.yumeiro.ui.screens.online.ExtensionShelf.Provider
import dev.asfakul.yumeiro.ui.screens.settings.SetupGuide
import dev.asfakul.yumeiro.ui.screens.settings.SetupGuides
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.yuRound
import kotlinx.coroutines.launch

/** One help topic of the Extensions tools sheet; together they cover every [Provider]. */
data class ProviderHelp(val id: String, val title: String, val text: String, val providers: List<Provider>, val guide: SetupGuide? = null)

object ProviderHelps {
    fun all(): List<ProviderHelp> = listOf(
        ProviderHelp("cloudstream", "CloudStream", tr(R.string.cloudstream_extensions_cs3_come_from_community, "CloudStream extensions (.cs3) come from community repositories. YumePlus doesn't ship or recommend any."),
            listOf(Provider.CLOUDSTREAM), SetupGuides.cloudstream),
        ProviderHelp("aniyomi", "Aniyomi", tr(R.string.aniyomi_anime_extensions_lib_12_16, "Aniyomi anime extensions (lib 12–16) run inside YumePlus. Their titles appear in Videos → Online like any other source."),
            listOf(Provider.ANIYOMI), SetupGuides.aniyomi),
        ProviderHelp("mihon", "Mihon", tr(R.string.mihon_tachiyomi_manga_extensions_lib_1, "Mihon / Tachiyomi manga extensions (lib 1.2–1.5). Their titles appear in the Manga section."),
            listOf(Provider.MIHON), SetupGuides.mihon),
        ProviderHelp("stremio", "Stremio", tr(R.string.stremio_add_ons_give_catalogs_movies, "Stremio add-ons give catalogs (movies, series, channels, sports, anime) and streams. Pick one from Get add-ons or add any add-on's manifest link with +. HTTP streams and subtitles are supported; torrent-only streams are skipped."),
            listOf(Provider.STREMIO), SetupGuides.stremio),
        ProviderHelp("mangayomi", "Mangayomi", tr(R.string.javascript_sources_in_the_mangayomi_format, "JavaScript sources in the Mangayomi format run in a sandboxed QuickJS engine (no file or app access). Manga sources show in the Manga section; anime and video sources in Videos → Online."),
            listOf(Provider.MANGAYOMI), SetupGuides.javascript),
        ProviderHelp("scripts", "Sora, Vega, Nuvio, SkyStream, Zangetsu, Hikari",
            tr(R.string.script_repos_help_all, "Script sources (Vega, Nuvio, SkyStream, Zangetsu, Hikari and Sora) run in a sandboxed JavaScript engine: no access to your files, your apps or your home network, and each call is time-limited. Video sources join Home, search and Yumix; Sora manga modules open in the Manga reader and Sora novel modules in Novels."),
            listOf(Provider.SORA, Provider.VEGA, Provider.NUVIO, Provider.SKYSTREAM, Provider.ZANGETSU, Provider.HIKARI)),
        ProviderHelp("mirutime", "MiruTime", tr(R.string.mirutime_help, "MiruTime plugins are Lua files listed in an index.yaml (or shared as one .lua link). They run in a sandboxed Lua engine: no access to your files, your apps or your home network, and each call is time-limited. Novel plugins open in Novels, manga plugins in the Manga reader and video plugins in Home, search and the player. Plugin filters and plugin settings are not offered yet."),
            listOf(Provider.MIRUTIME)),
        ProviderHelp("seanime", "Seanime", tr(R.string.seanime_help, "Seanime extensions come from a marketplace list (a raw JSON link) or one extension's manifest link. Streaming extensions join Home, search and Show Videos From, manga extensions open in the Manga reader, torrent extensions add torrents to a title's sources (played through TorrServer) and custom sources add their own catalogue. They run in a sandboxed JavaScript engine: no access to your files, your apps or your home network, and each call is time-limited. Seanime plugins change Seanime's own desktop screens, so YumePlus lists them but does not install them."),
            listOf(Provider.SEANIME)),
        ProviderHelp("novels", "LNReader, Legado", tr(R.string.novel_sources_help_formats, "Novel sources come from an LNReader plugin list (plugins.min.json), Legado book sources (JSON) or a Tsundoku novel extension repository (NovelSourcery). Add a list with +, then install the sources you want. Sora and Mangayomi novel sources installed in Sources show here too. Sources are made by others; YumePlus only runs them."),
            listOf(Provider.LNREADER, Provider.LEGADO)),
        ProviderHelp("websites", tr(R.string.ws_title, "Website sources"), tr(R.string.ws_help_any, "Add a movie, show, manga or novel website by its address. YumePlus reads its pages (titles, search, episodes or chapters) and opens them in its own player and readers. Sites behind a browser check, a sign-in, scripts YumePlus can't run or copy protection (DRM) may not work."), listOf(Provider.WEBSITE)),
    )
}

/** Anime / Manga / Novel switch under the header (one tab per shelf, D-pad reachable). */
@Composable
internal fun ShelfTabs(media: Media, onPick: (Media) -> Unit, modifier: Modifier = Modifier) {
    // r33 item 28: the one sliding-pill tab style.
    dev.asfakul.yumeiro.ui.components.SegmentedTabs(
        labels = Media.entries.map { ExtensionShelf.mediaLabel(it) }, selected = media.ordinal,
        onSelect = { onPick(Media.entries[it]) }, tagFor = { "ext_shelf_${Media.entries[it].tag}" },
        modifier = modifier.padding(horizontal = 16.dp, vertical = 6.dp), containerTag = "ext_shelf_tabs",
    )
}

/** Provider tag on a row: the provider's name in its own tint. */
@Composable
internal fun ProviderTag(provider: Provider, modifier: Modifier = Modifier) {
    val tint = Color(provider.tint)
    Box(modifier.clip(yuRound(8)).background(tint.copy(alpha = 0.16f)).padding(horizontal = 7.dp, vertical = 2.dp).testTag("ext_tag_${provider.name.lowercase()}")) {
        Text(provider.label, color = tint, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/**
 * The extension's own icon, else its ecosystem's real logo ([ExtensionShelf.Provider.logo]), else a glyph on the
 * provider's tint (globe for a website, book for a novel source, puzzle otherwise). Never a monogram (R70 item 6).
 */
@Composable
internal fun ShelfIcon(row: ExtensionShelf.Row, size: androidx.compose.ui.unit.Dp = 44.dp) {
    val context = LocalContext.current
    val pkg = row.androidPackage
    val installedIcon by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, pkg, row.version) {
        value = pkg?.let { packageName ->
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { context.packageManager.getApplicationIcon(packageName).toBitmap(96, 96).asImageBitmap() }.getOrNull()
            }
        }
    }
    if (installedIcon != null) {
        Box(Modifier.size(size).clip(yuRound(12)).background(LocalMtPalette.current.glass), contentAlignment = Alignment.Center) {
            installedIcon?.let { Image(it, null, Modifier.size(size * 0.82f).clip(yuRound(8))) }
        }
        return
    }
    if (!row.iconUrl.isNullOrBlank()) { ExtensionIcon(row.iconUrl, size); return }
    val tint = Color(row.provider.tint)
    val glyph = when {
        row.provider == ExtensionShelf.Provider.WEBSITE -> dev.asfakul.yumeiro.ui.icons.HugeIcons.Globe02
        row.media == ExtensionShelf.Media.NOVEL -> dev.asfakul.yumeiro.ui.icons.HugeIcons.BookOpen01
        else -> dev.asfakul.yumeiro.ui.icons.HugeIcons.Puzzle
    }
    Box(Modifier.size(size).clip(yuRound(12)).background(tint.copy(alpha = 0.18f)).testTag("ext_badge_${row.provider.name.lowercase()}"), contentAlignment = Alignment.Center) {
        var loaded by remember(row.provider) { mutableStateOf(false) }
        if (!loaded) dev.asfakul.yumeiro.ui.components.LogoGlyph(glyph, tint, size)
        row.provider.logo?.let { logo ->
            coil.compose.AsyncImage(
                model = logo, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(yuRound(12)), onSuccess = { loaded = true }, onError = { loaded = false },
            )
        }
    }
}

/** A non-CloudStream extension: icon, name, version, settings when supported, and provider tag. */
@Composable
internal fun ShelfRowCard(
    row: ExtensionShelf.Row,
    onOpen: () -> Unit,
    onSettings: (() -> Unit)? = null,
    updateVersion: String? = null,
    onUpdate: (() -> Unit)? = null,
    updateEnabled: Boolean = true,
    compact: Boolean = false,
    onInstall: (() -> Unit)? = null,
    onRepository: (() -> Unit)? = null,
    installProgress: TachiyomiExtensions.InstallProgress? = null,
    onCancelQueued: (() -> Unit)? = null,
) {
    val p = LocalMtPalette.current
    Surface(shape = yuRound(16), color = p.glass, onClick = onInstall ?: onOpen,
        enabled = onInstall == null || updateEnabled, modifier = Modifier.fillMaxWidth().testTag("ext_row")) {
        Row(Modifier.padding(if (compact) 8.dp else 12.dp), verticalAlignment = Alignment.CenterVertically) {
            ShelfIcon(row, if (compact) 36.dp else 44.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(row.name, color = p.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ProviderTag(row.provider)
                    val version = updateVersion?.takeIf { it.isNotBlank() }?.let { "${row.version} → $it" } ?: row.version
                    val meta = listOfNotNull(row.lang?.takeIf(String::isNotBlank)?.let { dev.asfakul.yumeiro.ui.screens.sources.extensionLanguageLabel(it) },
                        version.takeIf(String::isNotBlank)).joinToString(" · ")
                    if (meta.isNotEmpty()) Text(meta, modifier = Modifier.padding(start = 6.dp), color = p.textSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(ExtensionShelf.originLabel(row.repoName, row.repoUrl, row.author),
                    color = p.textSecondary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (installProgress != null) {
                    val status = when {
                        !installProgress.active -> "En cola"
                        installProgress.percent == 100 -> "Instalando…"
                        installProgress.percent != null -> "Descargando · ${installProgress.percent}%"
                        else -> "Descargando…"
                    }
                    Text(status, color = p.accent, fontSize = 12.sp)
                }
            }
            if (onSettings != null) IconButton(onClick = onSettings, modifier = Modifier.testTag("ext_settings_${row.key.replace(':', '_')}")) {
                Icon(Icons.Default.Settings, tr(R.string.settings, "Settings"), tint = p.textSecondary)
            }
            if (onRepository != null) IconButton(onClick = onRepository) {
                Icon(Icons.Default.Language, tr(R.string.extension_market, "Extension market"), tint = p.textSecondary)
            }
            if (onCancelQueued != null) {
                TextButton(onClick = onCancelQueued, modifier = Modifier.testTag("ext_cancel_queued_${row.key}")) {
                    Text(androidx.compose.ui.res.stringResource(R.string.cancel))
                }
            } else if (installProgress == null && onInstall != null) {
                TextButton(onClick = onInstall, enabled = updateEnabled, modifier = Modifier.testTag("ext_install_${row.key}")) {
                    Text(androidx.compose.ui.res.stringResource(R.string.install))
                }
            } else if (installProgress == null && onUpdate != null && updateVersion != null) {
                IconButton(onClick = onUpdate, enabled = updateEnabled) {
                    Icon(Icons.Default.SystemUpdate, tr(R.string.update_to_v, "Update to v%1\$s", updateVersion), tint = if (updateEnabled) p.accent else p.textTertiary)
                }
            } else if (installProgress == null) {
                Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = p.textTertiary, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun ToolRow(title: String, icon: ImageVector, tag: String, trailing: String? = null, onClick: () -> Unit) {
    val p = LocalMtPalette.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(yuRound(12)).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 10.dp).testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // r33 item 26: the Space seal with its kanji behind the glyph, like every other tools list.
        dev.asfakul.yumeiro.ui.components.SpaceSeal(icon, p.accent, remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, size = 34.dp,
            kanji = dev.asfakul.yumeiro.ui.screens.library.ToolKanji.of(tag), modifier = Modifier.testTag("${tag}_seal"))
        Spacer(Modifier.width(14.dp))
        Text(title, color = p.textPrimary, fontSize = 15.sp, modifier = Modifier.weight(1f))
        if (trailing != null) Text(trailing, color = p.textTertiary, fontSize = 13.sp)
    }
}

/**
 * R31 §7: search, filter, sources (providers), add and help in one tools sheet instead of a row of header icons.
 * Add and Help open in place (help lists every provider).
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun ExtensionToolsSheet(
    onDismiss: () -> Unit,
    filterCount: Int,
    onSearch: () -> Unit, onFilter: () -> Unit, onProviders: () -> Unit, onAllRepos: () -> Unit,
    onAddAny: () -> Unit, onAddRepo: () -> Unit, onAddFile: () -> Unit, onAddLink: () -> Unit,
    onAddWebsite: () -> Unit = {},
) {
    val p = LocalMtPalette.current
    var addOpen by rememberSaveable { mutableStateOf(false) }
    var helpOpen by rememberSaveable { mutableStateOf(false) }
    var topic by rememberSaveable { mutableStateOf<String?>(null) }
    fun then(a: () -> Unit) { onDismiss(); a() }
    dev.asfakul.yumeiro.ui.components.YuSheet(onDismissRequest = onDismiss, modifier = Modifier.testTag("ext_tools_sheet")) {
        Column(Modifier.fillMaxWidth().heightIn(max = 620.dp).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Text(tr(R.string.ext_tools, "Tools"), color = p.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 8.dp, bottom = 6.dp))
            ToolRow(tr(R.string.search, "Search"), Icons.Default.Search, "ext_tool_search") { then(onSearch) }
            ToolRow(tr(R.string.filter, "Filter"), Icons.Default.FilterList, "ext_tool_filter", if (filterCount > 0) "$filterCount" else null) { then(onFilter) }
            ToolRow(tr(R.string.ext_providers, "Providers"), Icons.Default.Language, "ext_tool_providers") { then(onProviders) }
            ToolRow(tr(R.string.ext_all_repos, "All repos"), Icons.Default.Storefront, "ext_tool_repos") { then(onAllRepos) }
            ToolRow(tr(R.string.add, "Add"), Icons.Default.Add, "ext_tool_add", null) { addOpen = !addOpen }
            AnimatedVisibility(addOpen, enter = expandVertically(), exit = shrinkVertically()) {
                Column(Modifier.padding(start = 28.dp)) {
                    ToolRow(tr(R.string.add_anything_auto_detect, "Add anything (auto-detect)"), Icons.Default.Add, "extensions_add_any") { then(onAddAny) }
                    ToolRow(tr(R.string.add_repository, "Add repository"), Icons.Default.Storefront, "extensions_add_repo") { then(onAddRepo) }
                    ToolRow(tr(R.string.ws_add, "Add a website"), Icons.Default.Language, "extensions_add_website") { then(onAddWebsite) }
                    ToolRow(tr(R.string.install_from_file_cs3_or_apk, "Install from file (.cs3 or .apk)"), Icons.Default.FolderOpen, "extensions_add_file") { then(onAddFile) }
                    ToolRow(tr(R.string.install_from_link, "Install from link"), Icons.Default.Link, "extensions_add_link") { then(onAddLink) }
                }
            }
            ToolRow(tr(R.string.ext_help, "Help"), Icons.AutoMirrored.Filled.HelpOutline, "ext_tool_help") { helpOpen = !helpOpen }
            AnimatedVisibility(helpOpen, enter = expandVertically(), exit = shrinkVertically()) {
                Column(Modifier.padding(start = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ProviderHelps.all().forEach { h ->
                        val open = topic == h.id
                        Column(Modifier.fillMaxWidth().clip(yuRound(14)).background(p.glass)) {
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { topic = if (open) null else h.id }.padding(horizontal = 12.dp, vertical = 10.dp).testTag("ext_help_${h.id}"),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(h.title, color = p.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.weight(1f))
                                Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null, tint = p.textTertiary)
                            }
                            AnimatedVisibility(open, enter = expandVertically(), exit = shrinkVertically()) {
                                Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp).testTag("ext_help_${h.id}_text")) {
                                    Text(h.text, color = p.textSecondary, fontSize = 13.sp, lineHeight = 18.sp)
                                    h.guide?.let { Spacer(Modifier.size(10.dp)); dev.asfakul.yumeiro.ui.screens.settings.GuideBody(it) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** "All repos": every repository the user added, across providers, with its tag; remove asks first. */
@Composable
internal fun AllReposPage(onBack: () -> Unit, onChanged: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val p = LocalMtPalette.current
    val engine by dev.asfakul.yumeiro.online.ExtensionManager.state.collectAsState()
    val tachi by dev.asfakul.yumeiro.sources.tachiyomi.TachiyomiExtensions.state.collectAsState()
    val js by dev.asfakul.yumeiro.sources.js.JsSources.state.collectAsState()
    val eco by dev.asfakul.yumeiro.sources.ecosystem.EcosystemRegistry.state.collectAsState()
    val novel by dev.asfakul.yumeiro.sources.novel.NovelSources.state.collectAsState()
    val repos = remember(engine.repos, tachi.repos, js.repos, eco.repos, novel.repos) { ExtensionShelf.repos() }
    var confirm by remember { mutableStateOf<ExtensionShelf.Repo?>(null) }
    androidx.activity.compose.BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize().testTag("ext_all_repos")) {
        dev.asfakul.yumeiro.ui.components.SubPageHeader(title = tr(R.string.ext_all_repos, "All repos"), onBack = onBack, subtitle = tr(R.string.ext_repos_count, "%1\$d repositories", repos.size))
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 48.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (repos.isEmpty()) item("empty") {
                Text(tr(R.string.no_repositories_added_the_market_already, "No repositories added. The market already includes verified ones."), color = p.textTertiary, fontSize = 13.sp, modifier = Modifier.padding(8.dp).testTag("ext_all_repos_empty"))
            }
            items(repos, key = { it.provider.name + "|" + it.url }) { r ->
                Surface(shape = yuRound(16), color = p.glass, modifier = Modifier.fillMaxWidth().testTag("ext_repo_row")) {
                    Row(Modifier.padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(r.name, color = p.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                ProviderTag(r.provider)
                                r.media?.let { Text("  " + ExtensionShelf.mediaLabel(it), color = p.textTertiary, fontSize = 11.sp) }
                            }
                            Text(r.url, color = p.textTertiary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = { confirm = r }, modifier = Modifier.testTag("ext_repo_remove")) { Icon(Icons.Default.Delete, tr(R.string.remove_repository_2, "Remove repository"), tint = p.textSecondary) }
                    }
                }
            }
        }
    }
    confirm?.let { r ->
        dev.asfakul.yumeiro.ui.components.TsukiDialog(
            tone = dev.asfakul.yumeiro.ui.components.DialogTone.DANGER,
            onDismissRequest = { confirm = null },
            title = { Text(tr(R.string.remove_repository, "Remove repository?")) },
            text = { Text(tr(R.string.wont_appear_in_the_market_anymore, "%1\$s won't appear in the market anymore. Extensions you installed from it stay installed.", r.name)) },
            confirmButton = {
                TextButton(onClick = { confirm = null; scope.launch { runCatching { ExtensionShelf.removeRepo(context, r) }; onChanged() } }, modifier = Modifier.testTag("ext_repo_confirm_remove")) {
                    Text(tr(R.string.remove_2, "Remove"), color = ErrorColor)
                }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(tr(R.string.cancel, "Cancel")) } },
        )
    }
}

