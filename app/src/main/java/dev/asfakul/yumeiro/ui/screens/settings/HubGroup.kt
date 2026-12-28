/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.ui.components.Icon
import dev.asfakul.yumeiro.ui.components.SpaceCard
import dev.asfakul.yumeiro.ui.components.SpaceGroup
import dev.asfakul.yumeiro.ui.components.SpaceGroupHeader
import dev.asfakul.yumeiro.ui.screens.settings.SettingsCatalog.Category
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextTertiary

/** 22-Dec item 66: one group of related settings pages on the Add-ons or Library page. */
internal class HubGroup(val id: String, val title: String, val hint: String, val kana: String, val pages: List<Category>)

/**
 * 22-Dec item 66 B (pure): what the Add-ons page gathers. Extensions (repositories, security and pop-ups live in
 * Extension settings), other source types, accounts and trackers, subtitles and network. Each page keeps its own
 * settings; nothing moves out of it, so every old setting is still where search finds it.
 */
internal fun addonGroups(): List<HubGroup> = listOf(
    HubGroup("ext", tr(R.string.hub_ext, "Extensions and repositories"), tr(R.string.hub_ext_hint, "CloudStream, Aniyomi, Mihon, Mangayomi, Stremio, Nuvio, Vega and novel repositories; Extension settings holds repositories, site checks and pop-ups"), "拡",
        listOf(Category.EXTENSIONS, Category.EXTENSION_MARKET, Category.SOURCES, Category.SOURCE_STATUS)),
    HubGroup("more", tr(R.string.hub_more_sources, "More sources"), tr(R.string.hub_more_sources_hint, "Websites, Telegram channels and your YTG Cloud"), "源",
        listOf(Category.WEBSITES, Category.TELEGRAM, Category.YTG_CLOUD)),
    HubGroup("accounts", tr(R.string.hub_accounts, "Trackers and accounts"), tr(R.string.hub_accounts_hint, "AniList, MyAnimeList, Simkl, Trakt, Last.fm and sync"), "記",
        listOf(Category.TRACKING, Category.SYNC, Category.YOUTUBE)),
    HubGroup("integrations", tr(R.string.hub_integrations, "Subtitles and network"), tr(R.string.hub_integrations_hint, "Subtitle sources, proxy, WireGuard and secure connections"), "網",
        listOf(Category.SUBTITLES, Category.NETWORK)),
)

/** 22-Dec item 66 C (pure): what the Library page gathers around the device scan. */
internal fun libraryGroups(): List<HubGroup> = listOf(
    HubGroup("watch", tr(R.string.hub_watch, "Watching and reading"), tr(R.string.hub_watch_hint, "Title pages, ratings, Continue Watching, history and auto-tracking"), "観",
        listOf(Category.TITLE_PAGES, Category.TRACKING, Category.PRIVACY)),
    HubGroup("music", tr(R.string.hub_music, "Music library"), tr(R.string.hub_music_hint, "Offline song cache, queue, lyrics and scrobbling"), "音", listOf(Category.MUSIC)),
    HubGroup("storage", tr(R.string.hub_storage, "Downloads and storage"), tr(R.string.hub_storage_hint, "Download folder, auto-download, private downloads and the cloud"), "保",
        listOf(Category.DOWNLOADS, Category.YTG_CLOUD)),
    HubGroup("backup", tr(R.string.hub_backup, "Backup and sync"), tr(R.string.hub_backup_hint, "What a backup keeps and restores, and sync across devices"), "守",
        listOf(Category.BACKUP, Category.SYNC)),
)

/**
 * 22-Dec item 66 D: the groups as collapsible Yumeiro Space sections (header, kanji, count, short description),
 * the first one open and the rest folded (progressive disclosure). Each row: the page's icon, name and summary.
 */
@Composable
internal fun SettingsHub(id: String, groups: List<HubGroup>, onOpenCategory: (Category) -> Unit) {
    var open by rememberSaveable(id) { mutableStateOf(listOf(groups.firstOrNull()?.id.orEmpty())) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("hub_$id")) {
        groups.forEach { g ->
            val expanded = g.id in open
            SpaceGroupHeader(SpaceGroup(g.title, g.pages.size, g.hint, g.kana), expanded, "hub_${id}_${g.id}") {
                open = if (expanded) open - g.id else open + g.id
            }
            if (expanded) g.pages.forEach { c -> HubRow(c) { onOpenCategory(c) } }
        }
    }
}

@Composable
private fun HubRow(c: Category, onClick: () -> Unit) {
    val look = c.look()
    SpaceCard("hub_row_${c.name.lowercase()}") {
        Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(look.icon, null, tint = look.tint, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(c.title, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(c.summary, color = TextTertiary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Text(CHEVRON, color = TextTertiary, fontSize = 18.sp)
        }
    }
}

/** The row's "go in" mark: a sign, nothing to translate. */
private const val CHEVRON = "\u203A"
