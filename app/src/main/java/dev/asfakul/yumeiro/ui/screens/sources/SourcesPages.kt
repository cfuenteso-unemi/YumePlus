/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.sources

import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.R
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Terminal
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.sources.ecosystem.EcosystemRegistry
import dev.asfakul.yumeiro.sources.servers.HomeServers
import dev.asfakul.yumeiro.sources.stremio.StremioAddons
import dev.asfakul.yumeiro.sources.tachiyomi.TachiyomiExtensions
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import dev.asfakul.yumeiro.ui.theme.yuRound

/**
 * GROUP D: the Source page is a flow of pages instead of a pill tab row with a second tab row inside.
 *
 *  Sources (overview: one row per ecosystem, live counts)
 *   └ Aniyomi / Mihon / JavaScript  (Installed)  ─┬ Browse        (search, install)
 *                                                  └ Repositories  (+ add, Discover)
 *   └ Stremio (Your add-ons) ─ Get add-ons (Discover)
 *   └ Script repos, Home servers (one page each)
 *   └ CloudStream → the existing Extensions page (when the host passes it)
 *
 * Back walks up one page; only the overview leaves the Source page. Old `initialTab` shortcuts
 * (0 Aniyomi … 5 Script repos) open that page with the overview underneath.
 */
enum class SourcePage(val tag: String, val title: String) {
    HOME("home", tr(R.string.ext_providers, "Providers")),
    ANIYOMI("aniyomi", tr(R.string.aniyomi, "Aniyomi")),
    MIHON("mihon", tr(R.string.mihon, "Mihon")),
    STREMIO("stremio", tr(R.string.stremio, "Stremio")),
    JS("js", "JavaScript"),
    SERVERS("servers", tr(R.string.home_servers, "Home servers")),
    SCRIPTS("scripts", tr(R.string.script_repos, "Script repos")),
    WEBSITES("websites", tr(R.string.ws_title, "Website sources")),
}

data class SourceRoute(val page: SourcePage, val part: HubPart? = null) {
    /** Test tag of the page body: `src_route_aniyomi`, `src_route_aniyomi_browse`… */
    val tag: String get() = "src_route_" + page.tag + (part?.let { "_" + it.tag } ?: "")
    val key: String get() = page.name + "/" + (part?.name ?: "")

    companion object {
        fun parse(key: String): SourceRoute? {
            val page = runCatching { SourcePage.valueOf(key.substringBefore('/')) }.getOrNull() ?: return null
            val part = key.substringAfter('/', "").takeIf { it.isNotEmpty() }?.let { p -> runCatching { HubPart.valueOf(p) }.getOrNull() }
            return SourceRoute(page, part)
        }
    }
}

object SourcesNav {
    /** Old tab order kept for shortcuts and deep links (`sources?tab=1` = Mihon). */
    private val legacy = listOf(SourcePage.ANIYOMI, SourcePage.MIHON, SourcePage.STREMIO, SourcePage.JS, SourcePage.SERVERS, SourcePage.SCRIPTS, SourcePage.WEBSITES)
    val home = SourceRoute(SourcePage.HOME)

    fun start(tab: Int): List<SourceRoute> = legacy.getOrNull(tab)?.let { listOf(home, SourceRoute(it)) } ?: listOf(home)

    fun push(stack: List<SourceRoute>, to: SourceRoute): List<SourceRoute> = when {
        to.page == SourcePage.HOME -> listOf(home)
        stack.lastOrNull() == to -> stack
        // A page of another ecosystem replaces everything above the overview (no endless chains).
        to.part == null -> listOf(home, to)
        stack.lastOrNull()?.page == to.page && stack.last().part != null -> stack.dropLast(1) + to
        else -> stack + to
    }

    /** Null when the overview is on top: the caller leaves the Source page. */
    fun pop(stack: List<SourceRoute>): List<SourceRoute>? = if (stack.size <= 1) null else stack.dropLast(1)

    fun save(stack: List<SourceRoute>): List<String> = stack.map { it.key }
    fun restore(keys: List<String>): List<SourceRoute> = keys.mapNotNull { SourceRoute.parse(it) }.ifEmpty { listOf(home) }

    /** Page help ("?") text, also shown on TV where long paragraphs would push the list off screen. */
    val HOME_HELP: String get() = tr(R.string.yumeiro_plays_from_many_kinds_of, "YumePlus plays from many kinds of sources. Each row opens its own page:\n\n") +
        tr(R.string.cloudstream_extensions_for_movies_series_anime, "• CloudStream: extensions for movies, series, anime and live TV.\n") +
        tr(R.string.aniyomi_and_mihon_anime_and_manga, "• Aniyomi and Mihon: anime and manga extensions from repositories you add.\n") +
        tr(R.string.stremio_add_ons_with_catalogs_and, "• Stremio: add-ons with catalogs and streams.\n") +
        tr(R.string.javascript_mangayomi_format_sources_in_a, "• JavaScript: Mangayomi-format sources in a sandbox.\n") +
        tr(R.string.script_repos_vega_provider_repositories, "• Script repos: Vega provider repositories.\n") +
        tr(R.string.home_servers_jellyfin_emby_plex_dlna, "• Home servers: Jellyfin, Emby, Plex, DLNA, WebDAV and SMB.\n\n") +
        "+ adds anything: paste a repository, add-on or server link and YumePlus works out what it is."
}

/** One overview row (whole row is the button; 72 dp tall, focusable on TV). */
@Composable
internal fun SourcePageRow(
    tag: String, icon: ImageVector, title: String, about: String, status: String, attention: String? = null,
    focus: FocusRequester? = null, onOpen: () -> Unit,
) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    Surface(
        onClick = onOpen,
        shape = yuRound(18),
        color = GlassFill,
        border = if (focused) BorderStroke(2.dp, SpotifyGreen) else null,
        interactionSource = src,
        modifier = Modifier.fillMaxWidth().then(if (focus != null) Modifier.focusRequester(focus) else Modifier).testTag(tag),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                Surface(shape = yuRound(12), color = SpotifyGreen.copy(alpha = 0.14f), modifier = Modifier.size(40.dp)) {}
                Icon(icon, null, tint = SpotifyGreen, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(about, color = TextTertiary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                    Text(status, color = TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (attention != null) {
                        Spacer(Modifier.width(8.dp))
                        Surface(shape = yuRound(8), color = dev.asfakul.yumeiro.ui.theme.WarnTone.copy(alpha = 0.16f)) {
                            Text(attention, color = dev.asfakul.yumeiro.ui.theme.WarnTone, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                        }
                    }
                }
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = TextTertiary)
        }
    }
}

/** A row that opens a sub-page (Browse, Repositories, Get add-ons) from an ecosystem page. */
@Composable
internal fun SubPageLink(tag: String, title: String, hint: String, onOpen: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    Surface(onClick = onOpen, shape = yuRound(16), color = GlassFill, border = if (focused) BorderStroke(2.dp, SpotifyGreen) else null,
        interactionSource = src, modifier = Modifier.fillMaxWidth().testTag(tag)) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(hint, color = TextTertiary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = TextTertiary)
        }
    }
}

private fun count(n: Int, one: String, many: String = one + "s") = "$n ${if (n == 1) one else many}"

/**
 * R31 §7 (E3): the Providers page. One row per provider Yumeiro runs, grouped by what it plays. Rows lead to the
 * page that manages that provider (several providers share the Script repos and JavaScript pages).
 */
object ProvidersPage {
    enum class Section(val tag: String) { VIDEO("video"), MANGA("manga"), NOVEL("novel") }

    /** [page] null: CloudStream opens the Extensions page; novel rows open the Novel sources page. */
    enum class Entry(val tag: String, val section: Section, val page: SourcePage?) {
        CLOUDSTREAM("src_page_cloudstream", Section.VIDEO, null),
        ANIYOMI("src_page_aniyomi", Section.VIDEO, SourcePage.ANIYOMI),
        SORA("src_page_sora", Section.VIDEO, SourcePage.SCRIPTS),
        // #109 item 6: MiruTime Lua plugins (video, manga and novel rows, as Sora).
        MIRUTIME("src_page_mirutime", Section.VIDEO, SourcePage.SCRIPTS),
        // r72 item 44: Seanime extensions (streaming, torrents and custom sources here; manga in the Manga section).
        SEANIME("src_page_seanime", Section.VIDEO, SourcePage.SCRIPTS),
        MANGAYOMI("src_page_js", Section.VIDEO, SourcePage.JS),
        STREMIO("src_page_stremio", Section.VIDEO, SourcePage.STREMIO),
        NUVIO("src_page_nuvio", Section.VIDEO, SourcePage.SCRIPTS),
        VEGA("src_page_vega", Section.VIDEO, SourcePage.SCRIPTS),
        LEGACY("src_page_scripts", Section.VIDEO, SourcePage.SCRIPTS),
        SERVERS("src_page_servers", Section.VIDEO, SourcePage.SERVERS),
        WEBSITES("src_page_websites", Section.VIDEO, SourcePage.WEBSITES),
        MIHON("src_page_mihon", Section.MANGA, SourcePage.MIHON),
        MANGAYOMI_MANGA("src_page_js_manga", Section.MANGA, SourcePage.JS),
        SORA_MANGA("src_page_sora_manga", Section.MANGA, SourcePage.SCRIPTS),
        MIRUTIME_MANGA("src_page_mirutime_manga", Section.MANGA, SourcePage.SCRIPTS),
        SEANIME_MANGA("src_page_seanime_manga", Section.MANGA, SourcePage.SCRIPTS),
        LNREADER("src_page_novel_lnreader", Section.NOVEL, null),
        LEGADO("src_page_novel_legado", Section.NOVEL, null),
        MANGAYOMI_NOVEL("src_page_novel_mangayomi", Section.NOVEL, null),
        SORA_NOVEL("src_page_novel_sora", Section.NOVEL, null),
        MIRUTIME_NOVEL("src_page_novel_mirutime", Section.NOVEL, null),
    }

    fun sectionTitle(s: Section): String = when (s) {
        Section.VIDEO -> tr(R.string.prov_video, "Video")
        Section.MANGA -> tr(R.string.ext_shelf_manga, "Manga")
        Section.NOVEL -> tr(R.string.ext_shelf_novel, "Novel")
    }

    /** The rows shown: CloudStream only when the host can open it, novels only when it can open Novel sources. */
    fun shown(hasCloudStream: Boolean, hasNovels: Boolean): List<Entry> = Entry.entries.filter {
        (it != Entry.CLOUDSTREAM || hasCloudStream) && (it.section != Section.NOVEL || hasNovels)
    }

    /** Script-ecosystem rows: which ecosystems each one counts. */
    fun ecosystems(e: Entry): Set<dev.asfakul.yumeiro.sources.SourceHub.Ecosystem> = when (e) {
        Entry.SORA, Entry.SORA_MANGA -> setOf(dev.asfakul.yumeiro.sources.SourceHub.Ecosystem.SORA)
        Entry.MIRUTIME, Entry.MIRUTIME_MANGA -> setOf(dev.asfakul.yumeiro.sources.SourceHub.Ecosystem.MIRUTIME)
        Entry.SEANIME, Entry.SEANIME_MANGA -> setOf(dev.asfakul.yumeiro.sources.SourceHub.Ecosystem.SEANIME)
        Entry.NUVIO -> setOf(dev.asfakul.yumeiro.sources.SourceHub.Ecosystem.NUVIO)
        Entry.VEGA -> setOf(dev.asfakul.yumeiro.sources.SourceHub.Ecosystem.VEGA)
        Entry.LEGACY -> setOf(dev.asfakul.yumeiro.sources.SourceHub.Ecosystem.SKYSTREAM, dev.asfakul.yumeiro.sources.SourceHub.Ecosystem.ZANGETSU, dev.asfakul.yumeiro.sources.SourceHub.Ecosystem.HIKARI)
        else -> emptySet()
    }

    /** 22-Dec item 69: how the rows inside each group are ordered. */
    enum class Sort(val tag: String) { TYPE("type"), NAME("name"), SET_UP("setup") }

    /** One provider row as data: what it plays, its name, one line, its status and whether it is set up. */
    class Row(val entry: Entry, val title: String, val about: String, val status: String, val attention: String?, val setUp: Boolean)

    /** Item 69: the rows of a group after the search box and the sort. A search matches the name, line or status. */
    fun arrange(rows: List<Row>, sort: Sort, query: String): List<Row> {
        val q = query.trim()
        val hit = if (q.isEmpty()) rows else rows.filter { r -> listOf(r.title, r.about, r.status).any { it.contains(q, ignoreCase = true) } }
        return when (sort) {
            Sort.TYPE -> hit
            Sort.NAME -> hit.sortedBy { it.title.lowercase() }
            Sort.SET_UP -> hit.sortedWith(compareBy<Row>({ it.attention == null }, { !it.setUp }))
        }
    }

    /** Item 69: the header numbers: providers set up, ones needing attention, rows shown. */
    fun counts(rows: List<Row>): Triple<Int, Int, Int> = Triple(rows.count { it.setUp }, rows.count { it.attention != null }, rows.size)

    fun novelFormat(e: Entry): String? = when (e) {
        Entry.LNREADER -> dev.asfakul.yumeiro.sources.novel.NovelBackends.LNREADER
        Entry.LEGADO -> dev.asfakul.yumeiro.sources.novel.NovelBackends.LEGADO
        Entry.MANGAYOMI_NOVEL -> dev.asfakul.yumeiro.sources.novel.NovelBackends.MANGAYOMI
        Entry.SORA_NOVEL -> dev.asfakul.yumeiro.sources.novel.NovelBackends.SORA
        Entry.MIRUTIME_NOVEL -> dev.asfakul.yumeiro.sources.novel.NovelBackends.MIRUTIME
        else -> null
    }
}

/** The Providers page body. [lastOpened] gets focus back when the user returns (remote / keyboard). */
@Composable
internal fun SourcesHome(lastOpened: SourcePage?, onOpenCloudStream: (() -> Unit)?, onOpenNovels: (() -> Unit)? = null, onOpen: (SourcePage) -> Unit) {
    val tachi by TachiyomiExtensions.state.collectAsState()
    val js by dev.asfakul.yumeiro.sources.js.JsSources.state.collectAsState()
    val addons by StremioAddons.addons.collectAsState()
    val servers by HomeServers.servers.collectAsState()
    val scripts by EcosystemRegistry.state.collectAsState()
    val scriptProblems by EcosystemRegistry.problems.collectAsState()
    val novels by dev.asfakul.yumeiro.sources.novel.NovelSources.state.collectAsState()
    val websites by dev.asfakul.yumeiro.sources.websites.WebsiteSources.sites.collectAsState()
    val focus = remember { SourcePage.entries.associateWith { FocusRequester() } }
    LaunchedEffect(lastOpened) { if (lastOpened != null) runCatching { focus.getValue(lastOpened).requestFocus() } }
    val notSet = tr(R.string.not_set_up, "Not set up")

    fun tachiStatus(kind: TachiyomiExtensions.Kind): Pair<String, String?> {
        val inst = tachi.installed.filter { it.kind == kind }
        val repos = tachi.repos.count { it.kind == kind }
        if (inst.isEmpty() && repos == 0) return notSet to null
        val untrusted = inst.count { !it.trusted || it.error != null }
        return "${count(inst.size, "extension")} · ${count(repos, "repository", "repositories")}" to (if (untrusted > 0) tr(R.string.to_check, "%1\$s to check", untrusted) else null)
    }
    fun jsStatus(type: Int?): String {
        val inst = if (type == null) js.installed.filter { it.itemType != 0 && it.itemType != 2 } else js.installed.filter { it.itemType == type }
        return if (inst.isEmpty() && js.repos.isEmpty()) notSet else "${count(inst.size, "source")} · ${count(js.repos.size, "repository", "repositories")}"
    }
    // r72 item 44: Seanime manga extensions count on the Manga row, every other Seanime extension on the Video row.
    fun kindOfRow(p: EcosystemRegistry.Installed): dev.asfakul.yumeiro.sources.ecosystem.SoraAdapter.Kind =
        if (p.ecosystem == dev.asfakul.yumeiro.sources.SourceHub.Ecosystem.SEANIME) {
            if (dev.asfakul.yumeiro.sources.ecosystem.SeanimeAdapter.kind(p) == dev.asfakul.yumeiro.sources.ecosystem.SeanimeAdapter.Kind.MANGA) dev.asfakul.yumeiro.sources.ecosystem.SoraAdapter.Kind.MANGA
            else dev.asfakul.yumeiro.sources.ecosystem.SoraAdapter.Kind.VIDEO
        } else dev.asfakul.yumeiro.sources.ecosystem.MiruTimeAdapter.kindOf(p)
    fun scriptStatus(e: ProvidersPage.Entry, kind: dev.asfakul.yumeiro.sources.ecosystem.SoraAdapter.Kind? = null): Pair<String, String?> {
        val eco = ProvidersPage.ecosystems(e)
        val repos = scripts.repos.count { it.ecosystem in eco }
        val inst = scripts.installed.filter { it.ecosystem in eco && (kind == null || kindOfRow(it) == kind) }
        if (inst.isEmpty() && repos == 0) return notSet to null
        val bad = inst.count { scriptProblems[it.key] != null }
        return "${count(inst.size, "source")} · ${count(repos, "repository", "repositories")}" to (if (bad > 0) tr(R.string.not_loaded, "%1\$s not loaded", bad) else null)
    }
    fun novelStatus(e: ProvidersPage.Entry): String {
        val n = novels.installed.count { it.owner == null && it.format == ProvidersPage.novelFormat(e) }
        return if (n == 0) notSet else count(n, "plugin")
    }

    val noneAdded = tr(R.string.none_added, "None added")
    fun row(e: ProvidersPage.Entry, title: String, about: String, status: String, attention: String?) =
        ProvidersPage.Row(e, title, about, status, attention, setUp = status != notSet && status != noneAdded)
    fun model(e: ProvidersPage.Entry): ProvidersPage.Row = when (e) {
            ProvidersPage.Entry.CLOUDSTREAM -> row(e, "CloudStream", tr(R.string.movies_series_anime_and_live_tv, "Movies, series, anime and live TV"), tr(R.string.extensions_and_repositories, "Extensions and repositories"), null)
            ProvidersPage.Entry.ANIYOMI -> { val (s, a) = tachiStatus(TachiyomiExtensions.Kind.ANIME); row(e, tr(R.string.aniyomi, "Aniyomi"), tr(R.string.anime_extensions, "Anime extensions"), s, a) }
            ProvidersPage.Entry.SORA -> { val (s, a) = scriptStatus(e, dev.asfakul.yumeiro.sources.ecosystem.SoraAdapter.Kind.VIDEO); row(e, "Sora", tr(R.string.prov_sora_about, "Sora modules"), s, a) }
            ProvidersPage.Entry.MIRUTIME -> { val (s, a) = scriptStatus(e, dev.asfakul.yumeiro.sources.ecosystem.SoraAdapter.Kind.VIDEO); row(e, "MiruTime", tr(R.string.prov_mirutime_about, "MiruTime Lua plugins"), s, a) }
            ProvidersPage.Entry.SEANIME -> { val (s, a) = scriptStatus(e, dev.asfakul.yumeiro.sources.ecosystem.SoraAdapter.Kind.VIDEO); row(e, "Seanime", tr(R.string.prov_seanime_about, "Seanime extensions"), s, a) }
            ProvidersPage.Entry.MANGAYOMI -> row(e, "Mangayomi", tr(R.string.mangayomi_format_sources, "Mangayomi-format sources"), jsStatus(null), null)
            ProvidersPage.Entry.STREMIO -> row(e, tr(R.string.stremio, "Stremio"), tr(R.string.catalogs_and_streams, "Catalogs and streams"), if (addons.isEmpty()) notSet else count(addons.size, "add-on"), null)
            ProvidersPage.Entry.NUVIO -> { val (s, a) = scriptStatus(e); row(e, "Nuvio", tr(R.string.prov_nuvio_about, "Nuvio providers"), s, a) }
            ProvidersPage.Entry.VEGA -> { val (s, a) = scriptStatus(e); row(e, "Vega", tr(R.string.vega_provider_repositories, "Vega provider repositories"), s, a) }
            ProvidersPage.Entry.LEGACY -> { val (s, a) = scriptStatus(e); row(e, tr(R.string.prov_legacy, "Legacy script repos"), tr(R.string.prov_legacy_about, "SkyStream, Zangetsu and Hikari repositories"), s, a) }
            ProvidersPage.Entry.SERVERS -> row(e, tr(R.string.prov_home_server, "Home server"), tr(R.string.jellyfin_emby_plex_dlna_webdav_smb, "Jellyfin, Emby, Plex, DLNA, WebDAV, SMB"), if (servers.isEmpty()) noneAdded else count(servers.size, "server"), null)
            ProvidersPage.Entry.WEBSITES -> row(e, tr(R.string.ws_title, "Website sources"), tr(R.string.ws_about, "Movie, show, manga and novel websites added as sources"), if (websites.isEmpty()) noneAdded else count(websites.size, "website"), null)
            ProvidersPage.Entry.MIHON -> { val (s, a) = tachiStatus(TachiyomiExtensions.Kind.MANGA); row(e, tr(R.string.mihon, "Mihon") + " / " + tr(R.string.aniyomi, "Aniyomi"), tr(R.string.manga_extensions, "Manga extensions"), s, a) }
            ProvidersPage.Entry.MANGAYOMI_MANGA -> row(e, "Mangayomi", tr(R.string.mangayomi_format_sources, "Mangayomi-format sources"), jsStatus(0), null)
            ProvidersPage.Entry.SORA_MANGA -> { val (s, a) = scriptStatus(e, dev.asfakul.yumeiro.sources.ecosystem.SoraAdapter.Kind.MANGA); row(e, "Sora", tr(R.string.prov_sora_about, "Sora modules"), s, a) }
            ProvidersPage.Entry.MIRUTIME_MANGA -> { val (s, a) = scriptStatus(e, dev.asfakul.yumeiro.sources.ecosystem.SoraAdapter.Kind.MANGA); row(e, "MiruTime", tr(R.string.prov_mirutime_about, "MiruTime Lua plugins"), s, a) }
            ProvidersPage.Entry.SEANIME_MANGA -> { val (s, a) = scriptStatus(e, dev.asfakul.yumeiro.sources.ecosystem.SoraAdapter.Kind.MANGA); row(e, "Seanime", tr(R.string.prov_seanime_about, "Seanime extensions"), s, a) }
            ProvidersPage.Entry.LNREADER -> row(e, "LNReader", tr(R.string.prov_novel_about, "Novel plugins"), novelStatus(e), null)
            ProvidersPage.Entry.LEGADO -> row(e, "Legado", tr(R.string.prov_novel_about, "Novel plugins"), novelStatus(e), null)
            ProvidersPage.Entry.MANGAYOMI_NOVEL -> row(e, "Mangayomi", tr(R.string.prov_novel_about, "Novel plugins"), novelStatus(e), null)
            ProvidersPage.Entry.SORA_NOVEL -> row(e, "Sora", tr(R.string.prov_novel_about, "Novel plugins"), novelStatus(e), null)
            ProvidersPage.Entry.MIRUTIME_NOVEL -> row(e, "MiruTime", tr(R.string.prov_novel_about, "Novel plugins"), novelStatus(e), null)
        }

    val rows = remember(tachi, js, addons, servers, scripts, scriptProblems, novels, websites, onOpenCloudStream != null, onOpenNovels != null) {
        ProvidersPage.shown(onOpenCloudStream != null, onOpenNovels != null).map { model(it) }
    }
    ProvidersBody(rows, focus, onOpen = { e ->
        when {
            e == ProvidersPage.Entry.CLOUDSTREAM -> onOpenCloudStream?.invoke()
            e.page == null -> onOpenNovels?.invoke()
            else -> onOpen(e.page)
        }
    })
}

/** Item 69: the icon of a provider row (script ecosystems share the terminal icon). */
internal fun providerIcon(e: ProvidersPage.Entry): ImageVector = when (e) {
    ProvidersPage.Entry.CLOUDSTREAM -> Icons.Filled.Movie
    ProvidersPage.Entry.ANIYOMI -> Icons.Filled.Extension
    ProvidersPage.Entry.MANGAYOMI, ProvidersPage.Entry.MANGAYOMI_MANGA, ProvidersPage.Entry.MANGAYOMI_NOVEL -> Icons.Filled.Code
    ProvidersPage.Entry.STREMIO -> Icons.Filled.Hub
    ProvidersPage.Entry.SERVERS -> Icons.Filled.Dns
    ProvidersPage.Entry.WEBSITES -> Icons.Filled.Language
    ProvidersPage.Entry.MIHON, ProvidersPage.Entry.LNREADER, ProvidersPage.Entry.LEGADO -> Icons.Filled.MenuBook
    else -> Icons.Filled.Terminal
}
