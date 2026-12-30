/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.sources

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ToggleOn
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.ui.components.HeaderSearchField
import dev.asfakul.yumeiro.ui.components.SpaceGroup
import dev.asfakul.yumeiro.ui.components.SpaceGroupHeader
import dev.asfakul.yumeiro.ui.components.SpaceHero
import dev.asfakul.yumeiro.ui.components.SpaceLook
import dev.asfakul.yumeiro.ui.components.SpaceShortcut
import dev.asfakul.yumeiro.ui.components.SpaceStat
import dev.asfakul.yumeiro.ui.components.TsukiDialog
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import kotlinx.coroutines.launch

/** Item 69: opens Source status from the Providers page (the host provides it; null hides the shortcut). */
val LocalOpenSourceStatus = compositionLocalOf<(() -> Unit)?> { null }

/** Item 69: the Add shortcut of the Providers page opens the same "Add anything" sheet as the header +. */
internal val LocalProvidersAdd = compositionLocalOf<(() -> Unit)?> { null }

private val KANA = mapOf(ProvidersPage.Section.VIDEO to "映", ProvidersPage.Section.MANGA to "漫", ProvidersPage.Section.NOVEL to "書")

/**
 * 22-Dec item 69: the Providers page in the Yumeiro Space style. A hero with three numbers, one row of shortcuts
 * (Add, Search, Sort, Status, Turn on/off), then the Video / Manga / Novel groups, each collapsible (open by default),
 * with the same provider rows and test tags as before. Every row still opens its own page.
 */
@Composable
internal fun ProvidersBody(rows: List<ProvidersPage.Row>, focus: Map<SourcePage, FocusRequester>, onOpen: (ProvidersPage.Entry) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var sortName by rememberSaveable { mutableStateOf(ProvidersPage.Sort.TYPE.name) }
    var closed by rememberSaveable { mutableStateOf(listOf<String>()) }
    var sortMenu by rememberSaveable { mutableStateOf(false) }
    var bulk by rememberSaveable { mutableStateOf(false) }
    val sort = runCatching { ProvidersPage.Sort.valueOf(sortName) }.getOrDefault(ProvidersPage.Sort.TYPE)
    val (setUp, attention, total) = ProvidersPage.counts(rows)
    LazyColumn(
        Modifier.fillMaxSize().testTag("src_home"), state = dev.asfakul.yumeiro.ui.components.ScrollMemory.list("src_home"),
        contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 48.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item("prov_hero") {
            SpaceHero(
                SpaceLook("源", tr(R.string.ext_providers, "Providers"), tr(R.string.prov_space_summary, "Every kind of source YumePlus plays from, grouped by what it plays."), SpotifyGreen),
                listOf(
                    SpaceStat("$setUp", tr(R.string.prov_stat_set_up, "Set up"), SpotifyGreen, "prov_stat_setup"),
                    SpaceStat("$attention", tr(R.string.prov_stat_attention, "To check"), dev.asfakul.yumeiro.ui.theme.WarnTone, "prov_stat_attention"),
                    SpaceStat("$total", tr(R.string.prov_stat_kinds, "Kinds"), TextSecondary, "prov_stat_total"),
                ),
                tag = "prov_hero",
            )
        }
        item("prov_shortcuts") {
            Shortcuts(searching || query.isNotEmpty(), sort, onSearch = { searching = !(searching || query.isNotEmpty()); if (!searching) query = "" },
                onSort = { sortMenu = true }, onBulk = { bulk = true })
        }
        item("prov_search") {
            HeaderSearchField(searching || query.isNotEmpty(), query, { query = it }, tr(R.string.prov_search_hint, "Search providers"), "prov_search_field", horizontalPadding = 0.dp)
        }
        for (section in ProvidersPage.Section.entries) {
            val inSection = ProvidersPage.arrange(rows.filter { it.entry.section == section }, sort, query)
            if (inSection.isEmpty()) continue
            group(section, inSection, open = query.isNotBlank() || section.tag !in closed, RowNav(focus, onOpen)) {
                closed = if (section.tag in closed) closed - section.tag else closed + section.tag
            }
        }
        if (query.isNotBlank() && ProvidersPage.Section.entries.all { s -> ProvidersPage.arrange(rows.filter { it.entry.section == s }, sort, query).isEmpty() }) {
            item("prov_no_match") { Text(tr(R.string.prov_no_match, "No provider matches \"%1\$s\"", query), color = TextTertiary, fontSize = 13.sp, modifier = Modifier.padding(8.dp).testTag("prov_no_match")) }
        }
    }
    if (sortMenu) SortDialog(sort, { sortName = it.name; sortMenu = false }, { sortMenu = false })
    if (bulk) BulkDialog { bulk = false }
}

/** Where a provider row goes, and the focus it gets back. */
private class RowNav(val focus: Map<SourcePage, FocusRequester>, val onOpen: (ProvidersPage.Entry) -> Unit)

private fun LazyListScope.group(
    section: ProvidersPage.Section,
    inSection: List<ProvidersPage.Row>,
    open: Boolean,
    nav: RowNav,
    onToggle: () -> Unit,
) {
    val focus = nav.focus
    val onOpen = nav.onOpen
    item("h_" + section.tag) {
        val bad = inSection.count { it.attention != null }
        val hint = if (bad > 0) tr(R.string.prov_group_attention, "%1\$d to check", bad) else tr(R.string.prov_group_set_up, "%1\$d set up", inSection.count { it.setUp })
        Column(Modifier.testTag("src_section_" + section.tag)) {
            SpaceGroupHeader(SpaceGroup(ProvidersPage.sectionTitle(section), inSection.size, hint, KANA[section]), open, "prov_group_" + section.tag, onToggle)
        }
    }
    if (!open) return
    items(inSection.size, key = { inSection[it].entry.name }) { i ->
        val r = inSection[i]
        val e = r.entry
        // Focus returns to the first row of the page the user came back from.
        val f = e.page?.takeIf { p -> inSection.firstOrNull { it.entry.page == p } == r }?.let { focus[it] }
        val novelOrCs = e == ProvidersPage.Entry.CLOUDSTREAM || e.page == null
        SourcePageRow(e.tag, providerIcon(e), r.title, r.about, r.status, r.attention, if (novelOrCs) null else f) { onOpen(e) }
    }
}

@Composable
private fun Shortcuts(searching: Boolean, sort: ProvidersPage.Sort, onSearch: () -> Unit, onSort: () -> Unit, onBulk: () -> Unit) {
    val add = LocalProvidersAdd.current
    val status = LocalOpenSourceStatus.current
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).testTag("prov_shortcuts"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (add != null) SpaceShortcut(Icons.Filled.Add, tr(R.string.prov_add_repo, "Add repo"), "prov_sc_add", onClick = add)
        SpaceShortcut(Icons.Filled.Search, tr(R.string.prov_search, "Search"), "prov_sc_search", selected = searching, onClick = onSearch)
        SpaceShortcut(Icons.AutoMirrored.Filled.Sort, sortLabel(sort), "prov_sc_sort", selected = sort != ProvidersPage.Sort.TYPE, onClick = onSort)
        if (status != null) SpaceShortcut(Icons.Filled.MonitorHeart, tr(R.string.source_status, "Source status"), "prov_sc_status", onClick = status)
        SpaceShortcut(Icons.Filled.ToggleOn, tr(R.string.prov_bulk, "Turn on / off"), "prov_sc_bulk", onClick = onBulk)
    }
}

private fun sortLabel(s: ProvidersPage.Sort): String = when (s) {
    ProvidersPage.Sort.TYPE -> tr(R.string.prov_sort_type, "Sort: type")
    ProvidersPage.Sort.NAME -> tr(R.string.prov_sort_name, "Sort: A–Z")
    ProvidersPage.Sort.SET_UP -> tr(R.string.prov_sort_setup, "Sort: set up first")
}

@Composable
private fun SortDialog(current: ProvidersPage.Sort, onPick: (ProvidersPage.Sort) -> Unit, onDismiss: () -> Unit) {
    TsukiDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(R.string.prov_sort_title, "Sort providers")) },
        text = {
            Column {
                ProvidersPage.Sort.entries.forEach { s ->
                    TextButton(onClick = { onPick(s) }, modifier = Modifier.fillMaxWidth().testTag("prov_sort_" + s.tag)) {
                        Text((if (s == current) "✓ " else "") + sortLabel(s), color = if (s == current) SpotifyGreen else Color.Unspecified, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr(R.string.close, "Close")) } },
    )
}

/**
 * Item 69 D: bulk enable / disable. CloudStream extensions are the providers with an on/off of their own (the
 * others are added or removed per repository on their pages), so this turns every installed one on or off.
 */
@Composable
private fun BulkDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snap by ExtensionManager.state.collectAsState()
    val on = snap.installed.count { it.enabled }
    val all = snap.installed.size
    fun setAll(enabled: Boolean) {
        val keys = snap.installed.filter { it.enabled != enabled }.map { it.key }
        scope.launch {
            keys.forEach { k -> runCatching { ExtensionManager.setEnabled(context.applicationContext, k, enabled) } }
            dev.asfakul.yumeiro.online.OnlineRepository.clearCaches()
            dev.asfakul.yumeiro.ui.components.AppMessages.show(context, if (enabled) tr(R.string.prov_bulk_done_on, "%1\$d extensions turned on", keys.size) else tr(R.string.prov_bulk_done_off, "%1\$d extensions turned off", keys.size))
        }
        onDismiss()
    }
    TsukiDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(R.string.prov_bulk_title, "Turn extensions on or off")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(tr(R.string.prov_bulk_state, "%1\$d of %2\$d CloudStream extensions are on.", on, all), color = TextSecondary, fontSize = 13.sp, modifier = Modifier.testTag("prov_bulk_state"))
                Text(tr(R.string.prov_bulk_hint, "Other providers are added and removed on their own pages."), color = TextTertiary, fontSize = 12.sp)
                TextButton(onClick = { setAll(true) }, enabled = on < all, modifier = Modifier.fillMaxWidth().testTag("prov_bulk_on")) { Text(tr(R.string.prov_bulk_all_on, "Turn all on")) }
                TextButton(onClick = { setAll(false) }, enabled = on > 0, modifier = Modifier.fillMaxWidth().testTag("prov_bulk_off")) { Text(tr(R.string.prov_bulk_all_off, "Turn all off")) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr(R.string.close, "Close")) } },
    )
}
