/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.stream

import dev.asfakul.yumeiro.l10n.trPlural
import dev.asfakul.yumeiro.l10n.tr
import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.ui.components.TsukiDialog
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.stream.PlaylistMarket
import dev.asfakul.yumeiro.stream.PlaylistStore
import dev.asfakul.yumeiro.stream.StreamPlaylist
import dev.asfakul.yumeiro.ui.components.AppMessages
import dev.asfakul.yumeiro.ui.components.SkeletonBlock
import dev.asfakul.yumeiro.ui.components.SkeletonRow
import dev.asfakul.yumeiro.ui.components.StateMessage
import dev.asfakul.yumeiro.ui.components.SubPageHeader
import dev.asfakul.yumeiro.ui.theme.DarkSurface
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.OnAccent
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import dev.asfakul.yumeiro.ui.theme.yuRound

private const val FILTER_INSTALLED = "__installed__"
private const val FILTER_UPDATES = "__updates__"

/**
 * Playlist Market (`stream/market`): IPTV playlists collected from GitHub, repaired and checked by
 * the `Playlist market` workflow. Install adds a playlist to the user's Stream playlists; installed
 * ones are compared with the catalog (sha256) and updated automatically or with Update / Update all.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistMarketScreen(
    onBack: () -> Unit,
    onOpenPlaylist: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val app = context.applicationContext
    val scope = rememberCoroutineScope()
    val state by PlaylistMarket.state.collectAsState()
    val playlists by PlaylistStore.playlists.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    var filterSheet by remember { mutableStateOf(false) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var details by remember { mutableStateOf<PlaylistMarket.Entry?>(null) }
    var updatingAll by remember { mutableStateOf(false) }
    val busy = remember { mutableStateMapOf<String, Boolean>() }
    val listState = dev.asfakul.yumeiro.ui.components.ScrollMemory.list("playlist_market")

    LaunchedEffect(Unit) { runCatching { PlaylistStore.init(app) }; PlaylistMarket.load(app) }

    fun reload() = scope.launch { PlaylistMarket.load(app, force = true) }

    val ready = state as? PlaylistMarket.State.Ready
    val catalog = ready?.catalog
    // The pre-installed default (Mrgify BDIX) is also listed in the market: show it as installed.
    val installedBy = remember(playlists) {
        playlists.filter { it.isDefault }.associateBy { it.id } + playlists.filter { it.isMarket }.associateBy { it.marketId!! }
    }
    val updates = remember(playlists, catalog) { catalog?.let { PlaylistMarket.updatesFor(playlists, it) }.orEmpty() }
    val updateIds = remember(updates) { updates.map { it.second.id }.toSet() }

    fun install(e: PlaylistMarket.Entry) {
        if (busy[e.id] == true) return
        busy[e.id] = true
        scope.launch {
            try {
                val p = PlaylistStore.installFromMarket(app, e)
                AppMessages.show(context, "Installed ${p.name} · ${p.channelCount} streams", AppMessages.Kind.SUCCESS, tr(R.string.widget_open, "Open")) { onOpenPlaylist(p.id) }
            } catch (ex: CancellationException) { throw ex } catch (ex: Exception) {
                AppMessages.error(context, "Couldn't install ${e.name}: ${PlaylistMarket.friendlyError(ex)}", "Retry") { install(e) }
            } finally { busy.remove(e.id) }
        }
    }

    fun update(ids: Set<String>?) {
        val cat = catalog ?: return
        if (ids == null) updatingAll = true
        ids?.forEach { busy[it.removePrefix(PlaylistMarket.ID_PREFIX)] = true }
        scope.launch {
            try {
                val r = PlaylistStore.applyMarketUpdates(app, cat, onlyAuto = false, ids = ids)
                when {
                    r.updated.isEmpty() && r.failed.isEmpty() -> AppMessages.show(context, tr(R.string.everything_is_up_to_date, "Everything is up to date"))
                    r.failed.isEmpty() -> AppMessages.success(context, trPlural(R.plurals.updated_playlists, r.updated.size, "Updated %1\$d playlist", "Updated %1\$d playlists", r.updated.size))
                    else -> AppMessages.error(context, "Updated ${r.updated.size}, failed: ${r.failed.joinToString()}", "Retry") { update(ids) }
                }
            } catch (ex: CancellationException) { throw ex } catch (ex: Exception) {
                AppMessages.error(context, PlaylistMarket.friendlyError(ex))
            } finally {
                updatingAll = false
                ids?.forEach { busy.remove(it.removePrefix(PlaylistMarket.ID_PREFIX)) }
            }
        }
    }

    val visible = remember(catalog, query, filter, installedBy, updateIds) {
        val q = query.trim()
        catalog?.entries.orEmpty().filter { e ->
            when (filter) {
                null -> true
                FILTER_INSTALLED -> e.id in installedBy
                FILTER_UPDATES -> e.id in updateIds
                else -> e.category == filter
            } && (q.isEmpty() || e.name.contains(q, true) || e.category.contains(q, true) ||
                e.repo?.contains(q, true) == true || e.description?.contains(q, true) == true || e.country?.equals(q, true) == true)
        }
    }

    if (filterSheet && catalog != null) dev.asfakul.yumeiro.ui.components.FilterSheet(
        onDismiss = { filterSheet = false }, onReset = if (filter != null) ({ filter = null }) else null, resultCount = visible.size, tag = "market_filter_sheet",
    ) {
        dev.asfakul.yumeiro.ui.components.FilterGroup(tr(R.string.show, "Show"), "market_filter_show") {
            dev.asfakul.yumeiro.ui.components.FilterPill(tr(R.string.all, "All"), filter == null, { filter = null })
            if (installedBy.isNotEmpty()) dev.asfakul.yumeiro.ui.components.FilterPill(tr(R.string.installed_2, "Installed (%1\$s)", installedBy.size), filter == FILTER_INSTALLED, { filter = FILTER_INSTALLED })
            if (updates.isNotEmpty()) dev.asfakul.yumeiro.ui.components.FilterPill(tr(R.string.updates_2, "Updates (%1\$s)", updates.size), filter == FILTER_UPDATES, { filter = FILTER_UPDATES })
        }
        if (catalog.categories.isNotEmpty()) dev.asfakul.yumeiro.ui.components.FilterGroup(tr(R.string.category, "Category"), "market_filter_category") {
            catalog.categories.forEach { c -> dev.asfakul.yumeiro.ui.components.FilterPill(c, filter == c, { filter = if (filter == c) null else c }) }
        }
    }
    Column(modifier.fillMaxSize().testTag("market_screen")) {
        SubPageHeader(
            title = tr(R.string.playlist_market, "Playlist market"),
            subtitle = catalog?.let { c -> "${c.entries.size} playlists · catalog ${relativeTime(c.generated.takeIf { it > 0 } ?: c.fetchedAt)}" }
                ?: if (state is PlaylistMarket.State.Error) tr(R.string.offline, "Offline") else tr(R.string.loading_2, "Loading…"),
            onBack = onBack,
        ) {
            if (ready != null) dev.asfakul.yumeiro.ui.components.SearchIconButton(open = searching || query.isNotEmpty(), onToggle = { searching = !(searching || query.isNotEmpty()); if (!searching) query = "" }, tag = "market_search_toggle", description = tr(R.string.search_playlists, "Search playlists"))
            // GROUP C catch-all: category / Installed / Updates chips moved into a filter sheet.
            if (ready != null) dev.asfakul.yumeiro.ui.components.FilterIconButton(if (filter != null) 1 else 0, { filterSheet = true }, "market_filter", tr(R.string.filter_playlists, "Filter playlists"))
            val refreshing = ready?.refreshing == true || state is PlaylistMarket.State.Loading
            IconButton(onClick = { reload() }, enabled = !refreshing, modifier = Modifier.testTag("market_reload")) {
                if (refreshing) CircularProgressIndicator(color = SpotifyGreen, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                else Icon(Icons.Default.Refresh, stringResource(R.string.check_for_updates), tint = TextSecondary)
            }
        }
        if (ready != null) dev.asfakul.yumeiro.ui.components.HeaderSearchField(open = searching || query.isNotEmpty(), query = query, onQuery = { query = it }, placeholder = tr(R.string.search_playlists_countries_repos, "Search playlists, countries, repos"), tag = "market_search")
        when (val s = state) {
            PlaylistMarket.State.Idle, PlaylistMarket.State.Loading -> Column(
                Modifier.padding(horizontal = 16.dp, vertical = 8.dp).testTag("market_loading"),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SkeletonBlock(null, 52.dp, shape = yuRound(16))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { repeat(4) { SkeletonBlock(72.dp, 30.dp, shape = RoundedCornerShape(50)) } }
                repeat(6) { SkeletonRow(trailing = true) }
            }
            is PlaylistMarket.State.Error -> StateMessage(
                icon = Icons.Default.CloudOff, tint = MaterialTheme.colorScheme.error,
                title = tr(R.string.market_unavailable, "Market unavailable"), message = s.message,
                primary = tr(R.string.retry, "Retry") to { reload() }, secondary = tr(R.string.back, "Back") to onBack, testTag = "market_error",
            )
            is PlaylistMarket.State.Ready -> PullToRefreshBox(isRefreshing = s.refreshing, onRefresh = { reload() }, modifier = Modifier.fillMaxSize()) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().testTag("market_list"),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 120.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    s.warning?.let { w ->
                        item(key = "warning") {
                            Text(w, color = dev.asfakul.yumeiro.ui.theme.WarnTone, fontSize = 12.sp, modifier = Modifier.fillMaxWidth().clip(yuRound(12)).background(GlassFill).padding(10.dp).testTag("market_warning"))
                        }
                    }
                    if (updates.isNotEmpty()) item(key = "updates") {
                        Row(
                            Modifier.fillMaxWidth().clip(yuRound(18)).background(SpotifyGreen.copy(alpha = 0.14f)).padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Default.SystemUpdate, null, tint = SpotifyGreen, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(10.dp))
                            Text("${updates.size} update${if (updates.size == 1) "" else "s"} available", color = TextPrimary, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            PillButton(if (updatingAll) tr(R.string.updating, "Updating…") else tr(R.string.update_all_2, "Update all"), enabled = !updatingAll, tag = "market_update_all") { update(null) }
                        }
                    }
                    if (visible.isEmpty()) item(key = "none") {
                        StateMessage(
                            icon = Icons.Default.SearchOff, title = tr(R.string.no_playlists_found, "No playlists found"),
                            message = if (query.isNotBlank()) "Nothing matches “${query.trim()}”." else tr(R.string.nothing_in_this_section_yet, "Nothing in this section yet."),
                            primary = tr(R.string.dw_clear_filters, "Clear filters") to { query = ""; filter = null }, testTag = "market_empty",
                        )
                    } else items(visible, key = { "m_${it.id}" }, contentType = { "entry" }) { e ->
                        val installed = installedBy[e.id]
                        MarketCard(
                            entry = e, installed = installed, hasUpdate = e.id in updateIds, busy = busy[e.id] == true,
                            onClick = { details = e },
                            onInstall = { install(e) },
                            onOpen = { installed?.let { onOpenPlaylist(it.id) } },
                            onUpdate = { installed?.let { update(setOf(it.id)) } },
                        )
                    }
                    item(key = "note") {
                        Text(
                            tr(R.string.playlists_are_collected_from_public_github, "Playlists are collected from public GitHub repositories, repaired and checked every 3 days. ") +
                                tr(R.string.responding_is_measured_from_githubs_servers, "\"Responding\" is measured from GitHub's servers, so region-locked lists (e.g. BDIX) may work only in their country. ") +
                                tr(R.string.yumeiro_does_not_host_or_bypass, "YumePlus does not host or bypass protection of any stream."),
                            color = TextTertiary, fontSize = 11.sp, lineHeight = 15.sp, modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
            }
        }
    }

    details?.let { e ->
        val installed = installedBy[e.id]
        TsukiDialog(
            onDismissRequest = { details = null },
            containerColor = DarkSurface,
            title = { Text(e.name, color = TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    e.description?.let { Text(it, color = TextSecondary, fontSize = 13.sp) }
                    DetailLine(tr(R.string.category, "Category"), e.category + (e.country?.let { " · $it" } ?: ""))
                    DetailLine(tr(R.string.streams, "Streams"), "${e.channels} in ${e.groups} groups")
                    e.health?.let { DetailLine(tr(R.string.responding, "Responding"), "${e.alive} of ${e.sampled} sampled streams") }
                    e.repo?.let { DetailLine(tr(R.string.repository, "Repository"), it + (e.stars?.let { s -> " · ★ $s" } ?: "")) }
                    if (e.updated > 0) DetailLine(tr(R.string.changed, "Changed"), relativeTime(e.updated))
                    if (e.topGroups.isNotEmpty()) DetailLine(tr(R.string.groups, "Groups"), e.topGroups.joinToString(", "))
                    if (!e.ok) Text(stringResource(R.string.the_source_could_not_be_reached), color = dev.asfakul.yumeiro.ui.theme.WarnTone, fontSize = 12.sp)
                    e.repo?.let { r ->
                        TextButton(onClick = {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/$r")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                                .onFailure { AppMessages.error(context, "No browser available") }
                        }) { Text(stringResource(R.string.view_on_github), color = SpotifyGreen) }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    details = null
                    if (installed != null) onOpenPlaylist(installed.id) else install(e)
                }, modifier = Modifier.testTag("market_details_action")) { Text(if (installed != null) "Open" else "Install", color = SpotifyGreen, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { details = null }) { Text(stringResource(R.string.close), color = TextSecondary) } },
        )
    }
}

@Composable
private fun DetailLine(k: String, v: String) {
    Row {
        Text(k, color = TextSecondary, fontSize = 12.sp, modifier = Modifier.width(86.dp))
        Text(v, color = TextPrimary, fontSize = 12.sp)
    }
}

@Composable
private fun PillButton(label: String, enabled: Boolean = true, filled: Boolean = true, tag: String? = null, onClick: () -> Unit) {
    Text(
        label, color = if (filled) OnAccent else SpotifyGreen, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(50))
            .background(if (filled) SpotifyGreen.copy(alpha = if (enabled) 1f else 0.5f) else SpotifyGreen.copy(alpha = 0.14f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp)
            .let { if (tag != null) it.testTag(tag) else it },
    )
}

@Composable
private fun MarketCard(
    entry: PlaylistMarket.Entry,
    installed: StreamPlaylist?,
    hasUpdate: Boolean,
    busy: Boolean,
    onClick: () -> Unit,
    onInstall: () -> Unit,
    onOpen: () -> Unit,
    onUpdate: () -> Unit,
) {
    Surface(shape = yuRound(20), color = GlassFill, modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).testTag("market_${entry.id}")) {
        Row(Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(yuRound(12)).background(SpotifyGreen.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                // R70 item 6: the playlist's country flag, else a TV glyph; never a name's letters.
                val flag = dev.asfakul.yumeiro.stream.LiveFind.flag(entry.country)
                if (flag != null) Text(flag, fontSize = 22.sp, maxLines = 1, modifier = Modifier.testTag("market_flag"))
                else dev.asfakul.yumeiro.ui.components.LogoGlyph(dev.asfakul.yumeiro.ui.icons.HugeIcons.Tv01, SpotifyGreen, 44.dp)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(entry.name, color = TextPrimary, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(entry.category, "${entry.channels} streams", entry.updated.takeIf { it > 0 }?.let { relativeTime(it) }).joinToString(" · "),
                    color = TextTertiary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    entry.stars?.let {
                        Icon(Icons.Default.Star, null, tint = TextTertiary, modifier = Modifier.size(12.dp))
                        Spacer(Modifier.width(2.dp))
                        Text("$it", color = TextTertiary, fontSize = 11.sp)
                        Spacer(Modifier.width(6.dp))
                    }
                    entry.repo?.let { Text(it, color = TextTertiary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)) }
                    entry.health?.let { h ->
                        Spacer(Modifier.width(6.dp))
                        val c = when { h >= 0.6f -> SpotifyGreen; h >= 0.25f -> dev.asfakul.yumeiro.ui.theme.WarnTone; else -> TextTertiary }
                        Box(Modifier.size(6.dp).clip(RoundedCornerShape(50)).background(c))
                        Spacer(Modifier.width(3.dp))
                        Text("${(h * 100).toInt()}%", color = TextTertiary, fontSize = 11.sp)
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            when {
                busy -> CircularProgressIndicator(color = SpotifyGreen, strokeWidth = 2.dp, modifier = Modifier.size(24.dp).testTag("market_busy_${entry.id}"))
                installed != null && hasUpdate -> PillButton(tr(R.string.update, "Update"), tag = "market_update_${entry.id}", onClick = onUpdate)
                installed != null -> PillButton(tr(R.string.widget_open, "Open"), filled = false, tag = "market_open_${entry.id}", onClick = onOpen)
                else -> Row(
                    Modifier.clip(RoundedCornerShape(50)).background(SpotifyGreen).clickable(onClick = onInstall)
                        .padding(horizontal = 12.dp, vertical = 7.dp).testTag("market_install_${entry.id}"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Default.Download, null, tint = OnAccent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.install), color = OnAccent, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }
        }
    }
}
