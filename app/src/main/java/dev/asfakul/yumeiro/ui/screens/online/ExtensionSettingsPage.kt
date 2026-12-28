/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.online

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.ExtensionPopupRules
import dev.asfakul.yumeiro.online.RepoOrderRules
import dev.asfakul.yumeiro.online.SiteRules
import dev.asfakul.yumeiro.online.web.VerificationCenter
import dev.asfakul.yumeiro.ui.components.Icon
import dev.asfakul.yumeiro.ui.components.SpaceCard
import dev.asfakul.yumeiro.ui.components.SpaceGroup
import dev.asfakul.yumeiro.ui.components.SpaceGroupHeader
import dev.asfakul.yumeiro.ui.components.SpaceHero
import dev.asfakul.yumeiro.ui.components.SpaceLook
import dev.asfakul.yumeiro.ui.components.SpaceShortcut
import dev.asfakul.yumeiro.ui.components.SpaceStat
import dev.asfakul.yumeiro.ui.theme.DangerTone
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import kotlinx.coroutines.launch

/** What the Extension settings page can hand back to the Extensions screen. */
internal class ExtSettingsActions(
    val onBack: () -> Unit,
    val onAddRepo: () -> Unit,
    val onAddFile: () -> Unit,
    val onAddLink: () -> Unit,
    val onMarket: () -> Unit,
    val onChanged: () -> Unit,
)

/** Item 65: the four parts of the page, in order. */
internal enum class ExtSection(val tag: String) { REPOS("repos"), SECURITY("security"), POPUPS("popups"), TOOLS("tools") }

/**
 * 22-Dec item 65: Extensions → Extension settings, in the Yumeiro Space style. Repositories first (grouped Anime /
 * Manga / Novel / Other, each with its link, extension count, last update and status, reorder and remove), then
 * Security (auto-verify, every site's check state with Verify now, Clear and Block / Allow), the Popup Manager
 * (pop-up mode, held messages, and Never / Show again / Remove per extension with bulk), and Tools.
 */
@Composable
internal fun ExtensionSettingsPage(a: ExtSettingsActions) {
    androidx.activity.compose.BackHandler(onBack = a.onBack)
    val engine by ExtensionManager.state.collectAsState()
    val tachi by dev.asfakul.yumeiro.sources.tachiyomi.TachiyomiExtensions.state.collectAsState()
    val js by dev.asfakul.yumeiro.sources.js.JsSources.state.collectAsState()
    val eco by dev.asfakul.yumeiro.sources.ecosystem.EcosystemRegistry.state.collectAsState()
    val novel by dev.asfakul.yumeiro.sources.novel.NovelSources.state.collectAsState()
    val order by SiteRules.repoOrder.collectAsState()
    val sites by VerificationCenter.list.collectAsState()
    val seen by ExtensionPopupRules.seen.collectAsState()
    val repos = remember(engine.repos, tachi.repos, js.repos, eco.repos, novel.repos, order) {
        val all = ExtensionShelf.repos()
        val urls = RepoOrderRules.ordered(all.map { it.url }, order)
        all.sortedBy { urls.indexOf(it.url) }
    }
    var closed by rememberSaveable { mutableStateOf(listOf<String>()) }
    fun toggle(s: ExtSection) { closed = if (s.tag in closed) closed - s.tag else closed + s.tag }
    Column(Modifier.fillMaxSize().testTag("ext_settings_page")) {
        dev.asfakul.yumeiro.ui.components.SubPageHeader(title = tr(R.string.es_title, "Extension settings"), onBack = a.onBack)
        LazyColumn(Modifier.fillMaxSize().testTag("ext_settings_list"), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 48.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item("hero") {
                SpaceHero(
                    SpaceLook("拡張", tr(R.string.es_title, "Extension settings"), tr(R.string.es_summary, "Repositories, site checks and pop-ups for every extension, in one place."), Color(0xFF9B7BFF)),
                    listOf(
                        SpaceStat("${repos.size}", tr(R.string.es_stat_repos, "Repositories"), SpotifyGreen, "es_stat_repos"),
                        SpaceStat("${sites.size}", tr(R.string.es_stat_sites, "Sites checked"), TextSecondary, "es_stat_sites"),
                        SpaceStat("${seen.size}", tr(R.string.es_stat_popups, "Pop-up sources"), TextSecondary, "es_stat_popups"),
                    ),
                    tag = "es_hero",
                )
            }
            section(ExtSection.REPOS, tr(R.string.es_repos, "Repositories"), repos.size, "源", ExtSection.REPOS.tag !in closed, ::toggle) { reposPart(repos, engine, a) }
            section(ExtSection.SECURITY, tr(R.string.es_security, "Security"), sites.size, "守", ExtSection.SECURITY.tag !in closed, ::toggle) { securityPart(sites) }
            section(ExtSection.POPUPS, tr(R.string.es_popups, "Popup manager"), seen.size, "窓", ExtSection.POPUPS.tag !in closed, ::toggle) { popupsPart(seen.values.sortedByDescending { it.last }) }
            section(ExtSection.TOOLS, tr(R.string.es_tools, "Tools"), 4, "具", ExtSection.TOOLS.tag !in closed, ::toggle) {
                item("tools") { ToolsPart(a) }
            }
        }
    }
}

@Suppress("LongParameterList") // A section header is its look plus its open state; grouping them would only rename.
private fun LazyListScope.section(s: ExtSection, title: String, count: Int, kana: String, open: Boolean, toggle: (ExtSection) -> Unit, body: LazyListScope.() -> Unit) {
    item("h_" + s.tag) { SpaceGroupHeader(SpaceGroup(title, count, null, kana), open, "es_group_" + s.tag) { toggle(s) } }
    if (open) body()
}

private fun LazyListScope.reposPart(repos: List<ExtensionShelf.Repo>, engine: ExtensionManager.Snapshot, a: ExtSettingsActions) {
    item("repo_add") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SpaceShortcut(Icons.Filled.Add, tr(R.string.add_repository, "Add repository"), "es_repo_add", onClick = a.onAddRepo)
        }
    }
    if (repos.isEmpty()) item("repo_empty") { Text(tr(R.string.no_repositories_added_the_market_already, "No repositories added. The market already includes verified ones."), color = TextTertiary, fontSize = 13.sp, modifier = Modifier.padding(8.dp).testTag("es_repo_empty")) }
    val groups = repos.groupBy { it.media }
    val keys = listOf(ExtensionShelf.Media.ANIME, ExtensionShelf.Media.MANGA, ExtensionShelf.Media.NOVEL, null).filter { it in groups } + groups.keys.filter { it !in listOf(ExtensionShelf.Media.ANIME, ExtensionShelf.Media.MANGA, ExtensionShelf.Media.NOVEL, null) }
    val urls = repos.map { it.url }
    keys.forEach { m ->
        val list = groups[m].orEmpty()
        item("repo_h_" + (m?.name ?: "other")) {
            Text((m?.let { ExtensionShelf.mediaLabel(it) } ?: tr(R.string.es_other, "Other")) + " · " + list.size, color = TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp).testTag("es_repo_group_" + (m?.name?.lowercase() ?: "other")))
        }
        list.forEach { r -> item("repo_" + r.provider.name + "|" + r.url) { RepoRow(r, engine, urls, a) } }
    }
}

/** Item 65 C (pure): what a repository row says about itself: extensions from it, newest update, a problem. */
internal class RepoFacts(val count: Int?, val updated: Long?, val broken: Int)

internal fun repoFacts(r: ExtensionShelf.Repo, engine: ExtensionManager.Snapshot): RepoFacts {
    if (r.provider != ExtensionShelf.Provider.CLOUDSTREAM) return RepoFacts(null, null, 0)
    val from = engine.installed.filter { it.repoUrl == r.url }
    return RepoFacts(from.size, from.maxOfOrNull { it.updatedAt }, from.count { engine.info(it.key).error != null })
}

@Composable
private fun RepoRow(r: ExtensionShelf.Repo, engine: ExtensionManager.Snapshot, urls: List<String>, a: ExtSettingsActions) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf(false) }
    val f = remember(r, engine) { repoFacts(r, engine) }
    SpaceCard("es_repo_row") {
        Row(Modifier.padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(r.name, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) { ProviderTag(r.provider) }
                Text(r.url, color = TextTertiary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val bits = listOfNotNull(
                    f.count?.let { tr(R.string.es_repo_count, "%1\$d installed", it) },
                    f.updated?.let { tr(R.string.es_repo_updated, "updated %1\$s", android.text.format.DateUtils.getRelativeTimeSpanString(it).toString()) },
                    if (f.broken > 0) tr(R.string.es_repo_broken, "%1\$d not loading", f.broken) else tr(R.string.es_repo_active, "active"),
                )
                Text(bits.joinToString(" · "), color = if (f.broken > 0) dev.asfakul.yumeiro.ui.theme.WarnTone else TextSecondary, fontSize = 11.sp, modifier = Modifier.testTag("es_repo_status"))
            }
            IconButton(onClick = { SiteRules.move(urls, r.url, -1) }, modifier = Modifier.testTag("es_repo_up")) { Icon(Icons.Filled.KeyboardArrowUp, tr(R.string.es_move_up, "Move up"), tint = TextSecondary) }
            IconButton(onClick = { SiteRules.move(urls, r.url, 1) }, modifier = Modifier.testTag("es_repo_down")) { Icon(Icons.Filled.KeyboardArrowDown, tr(R.string.es_move_down, "Move down"), tint = TextSecondary) }
            TextButton(onClick = { confirm = true }, modifier = Modifier.testTag("es_repo_remove")) { Text(tr(R.string.remove_2, "Remove"), color = DangerTone, fontSize = 12.sp) }
        }
    }
    if (confirm) dev.asfakul.yumeiro.ui.components.TsukiDialog(
        tone = dev.asfakul.yumeiro.ui.components.DialogTone.DANGER,
        onDismissRequest = { confirm = false },
        title = { Text(tr(R.string.remove_repository, "Remove repository?")) },
        text = { Text(tr(R.string.wont_appear_in_the_market_anymore, "%1\$s won't appear in the market anymore. Extensions you installed from it stay installed.", r.name)) },
        confirmButton = {
            TextButton(onClick = { confirm = false; scope.launch { runCatching { ExtensionShelf.removeRepo(context, r) }; a.onChanged() } }, modifier = Modifier.testTag("es_repo_confirm_remove")) {
                Text(tr(R.string.remove_2, "Remove"), color = DangerTone)
            }
        },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(tr(R.string.cancel, "Cancel")) } },
    )
}

/** Item 65 A: the words for a site's check state: Verified, Pending (needs you / paused / failed) or Blocked. */
internal fun siteWord(s: VerificationCenter.Site, rule: SiteRules.Rule): String = when {
    rule == SiteRules.Rule.BLOCK || s.state == VerificationCenter.State.BLOCKED -> tr(R.string.es_site_blocked, "Blocked")
    s.state == VerificationCenter.State.CLEAR -> tr(R.string.es_site_verified, "Verified")
    else -> tr(R.string.es_site_pending, "Pending")
}

private fun LazyListScope.securityPart(sites: List<VerificationCenter.Site>) {
    item("auto") {
        val auto by SiteRules.autoVerify.collectAsState()
        SpaceCard("es_auto_verify_card") {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(tr(R.string.es_auto_verify, "Auto-verify"), color = TextPrimary, fontWeight = FontWeight.SemiBold)
                    Text(tr(R.string.es_auto_verify_hint, "Pass a site again in the background when its check runs out, reusing the last pass until the site asks again"), color = TextTertiary, fontSize = 12.sp)
                }
                Switch(checked = auto, onCheckedChange = { SiteRules.setAutoVerify(it) }, modifier = Modifier.testTag("es_auto_verify"))
            }
        }
    }
    if (sites.isEmpty()) item("sites_empty") { Text(tr(R.string.es_no_sites, "No site has asked for a check yet."), color = TextTertiary, fontSize = 13.sp, modifier = Modifier.padding(8.dp).testTag("es_sites_empty")) }
    sites.forEach { s -> item("site_" + s.host) { SiteRow(s) } }
}

@Composable
private fun SiteRow(s: VerificationCenter.Site) {
    val rules by SiteRules.rules.collectAsState()
    val rule = rules[s.host] ?: SiteRules.ruleOf(s.host)
    SpaceCard("es_site_" + s.host) {
        Column(Modifier.padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (s.label == s.host) s.host else "${s.label} · ${s.host}", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                Text(siteWord(s, rule), color = if (s.state == VerificationCenter.State.CLEAR && rule != SiteRules.Rule.BLOCK) SpotifyGreen else dev.asfakul.yumeiro.ui.theme.WarnTone, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.testTag("es_site_state_" + s.host))
            }
            Text(dev.asfakul.yumeiro.online.web.VerificationPolicy.describe(s, System.currentTimeMillis(), true), color = TextTertiary, fontSize = 11.sp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (s.state != VerificationCenter.State.CLEAR) TextButton(onClick = { VerificationCenter.checkNow(s.host) }, modifier = Modifier.testTag("es_site_verify_" + s.host)) { Text(tr(R.string.es_verify_now, "Verify now"), color = SpotifyGreen, fontSize = 12.sp) }
                TextButton(onClick = { VerificationCenter.forget(s.host) }, modifier = Modifier.testTag("es_site_clear_" + s.host)) { Text(tr(R.string.es_clear_pass, "Clear"), color = TextSecondary, fontSize = 12.sp) }
                TextButton(onClick = { SiteRules.setRule(s.host, if (rule == SiteRules.Rule.ALLOW) SiteRules.Rule.NONE else SiteRules.Rule.ALLOW) }, modifier = Modifier.testTag("es_site_allow_" + s.host)) {
                    Text(if (rule == SiteRules.Rule.ALLOW) "✓ " + tr(R.string.es_allow, "Allow") else tr(R.string.es_allow, "Allow"), color = TextSecondary, fontSize = 12.sp)
                }
                TextButton(onClick = { SiteRules.setRule(s.host, if (rule == SiteRules.Rule.BLOCK) SiteRules.Rule.NONE else SiteRules.Rule.BLOCK) }, modifier = Modifier.testTag("es_site_block_" + s.host)) {
                    Text(if (rule == SiteRules.Rule.BLOCK) tr(R.string.es_unblock, "Unblock") else tr(R.string.es_block, "Block"), color = DangerTone, fontSize = 12.sp)
                }
            }
        }
    }
}

private fun LazyListScope.popupsPart(seen: List<ExtensionPopupRules.Seen>) {
    item("popup_mode") { ExtensionPopupsCard() }
    if (seen.isEmpty()) {
        item("popup_empty") { Text(tr(R.string.es_no_popups, "No extension has opened a pop-up yet."), color = TextTertiary, fontSize = 13.sp, modifier = Modifier.padding(8.dp).testTag("es_popups_empty")) }
        return
    }
    item("popup_bulk") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { ExtensionPopupRules.setAll(true) }, modifier = Modifier.testTag("es_popup_never_all")) { Text(tr(R.string.es_never_all, "Never show for all"), color = TextSecondary) }
            TextButton(onClick = { ExtensionPopupRules.setAll(false) }, modifier = Modifier.testTag("es_popup_show_all")) { Text(tr(R.string.es_show_all, "Show all again"), color = SpotifyGreen) }
        }
    }
    seen.forEach { s ->
        item("popup_" + s.key) {
            SpaceCard("es_popup_" + s.key) {
                Row(Modifier.padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(s.name.ifBlank { s.key }, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            tr(R.string.es_popup_line, "%1\$d pop-ups · last %2\$s", s.count, android.text.format.DateUtils.getRelativeTimeSpanString(s.last).toString()) +
                                if (s.never) " · " + tr(R.string.es_popup_never_on, "never shown") else "",
                            color = TextTertiary, fontSize = 11.sp,
                        )
                    }
                    TextButton(onClick = { ExtensionPopupRules.setNever(s.key, !s.never) }, modifier = Modifier.testTag("es_popup_toggle_" + s.key)) {
                        Text(if (s.never) tr(R.string.es_show_again, "Show again") else tr(R.string.es_never, "Never show again"), color = if (s.never) SpotifyGreen else TextSecondary, fontSize = 12.sp)
                    }
                    TextButton(onClick = { ExtensionPopupRules.remove(s.key) }, modifier = Modifier.testTag("es_popup_remove_" + s.key)) { Text(tr(R.string.remove_2, "Remove"), color = DangerTone, fontSize = 12.sp) }
                }
            }
        }
    }
}

@Composable
private fun ToolsPart(a: ExtSettingsActions) {
    Row(Modifier.fillMaxWidth().testTag("es_tools"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SpaceShortcut(Icons.Filled.Add, tr(R.string.add_repository, "Add repository"), "es_tool_repo", onClick = a.onAddRepo)
            SpaceShortcut(Icons.Filled.FolderOpen, tr(R.string.install_from_file_cs3_or_apk, "Install from file (.cs3 or .apk)"), "es_tool_file", onClick = a.onAddFile)
            SpaceShortcut(Icons.Filled.Link, tr(R.string.install_from_link, "Install from link"), "es_tool_link", onClick = a.onAddLink)
            SpaceShortcut(Icons.Filled.Storefront, tr(R.string.market, "Market"), "es_tool_market", onClick = a.onMarket)
        }
    }
}
