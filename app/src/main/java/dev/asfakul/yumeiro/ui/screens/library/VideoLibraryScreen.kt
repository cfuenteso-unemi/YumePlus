/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.library

import dev.asfakul.yumeiro.l10n.tr
import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.R
import androidx.compose.material.icons.filled.ExpandMore

import androidx.compose.material.icons.filled.ExpandLess

import androidx.compose.material.icons.filled.Folder

import androidx.compose.material.icons.outlined.PushPin

import androidx.compose.material.icons.filled.PushPin

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.VideoLibrary
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import dev.asfakul.yumeiro.data.model.VideoItem
import dev.asfakul.yumeiro.online.OnlineBookmarks
import dev.asfakul.yumeiro.online.OnlineHistory
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.online.download.OnlineDownloads
import dev.asfakul.yumeiro.ui.screens.downloads.downloadSections
import dev.asfakul.yumeiro.ui.screens.online.ContinueRow
import dev.asfakul.yumeiro.ui.screens.online.OnlineChip
import dev.asfakul.yumeiro.ui.screens.online.PosterImage
import dev.asfakul.yumeiro.ui.screens.online.SectionHeader
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.DarkSurfaceContainer
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import dev.asfakul.yumeiro.ui.theme.yuRound
import kotlinx.coroutines.launch

/**
 * The video half of Library: continue watching (online and on this device), My List with
 * statuses, and offline downloads.
 */
@Composable
fun VideoLibraryContent(
    deviceContinue: List<VideoItem>,
    onOpenTitle: (OnlineItem) -> Unit,
    onPlayVideo: (VideoItem) -> Unit,
    onBrowseOnline: () -> Unit,
    onOpenHistory: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenDownloads: (() -> Unit)? = null,
    header: (@Composable () -> Unit)? = null,
) {
    val context = LocalContext.current
    // R16 (G5): the three file reads ran on the main thread when the tab opened.
    LaunchedEffect(Unit) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            OnlineBookmarks.ensureLoaded(context); OnlineDownloads.ensureLoaded(context); OnlineHistory.ensureLoaded(context)
        }
    }
    val bookmarks by OnlineBookmarks.items.collectAsState()
    val downloads by dev.asfakul.yumeiro.online.download.PrivateDownloads.visibleState()
    remember { dev.asfakul.yumeiro.online.download.DownloadSettings.init(context); true }
    val dlDays by dev.asfakul.yumeiro.online.download.DownloadSettings.autoDeleteDays.collectAsState()
    val historyAll by OnlineHistory.entries.collectAsState()
    val adultOn by dev.asfakul.yumeiro.online.OnlineSettings.adult.collectAsState()
    val adultPrivate by dev.asfakul.yumeiro.online.OnlineSettings.adultPrivate.collectAsState()
    val history = androidx.compose.runtime.remember(historyAll, adultOn, adultPrivate) { OnlineHistory.forFeed(historyAll, adultOn, adultPrivate) }
    var status by rememberSaveable { mutableStateOf<String?>(null) }
    var statusSheet by remember { mutableStateOf(false) }
    // r36 N1: search, sort and a Downloaded filter (AnymeX / Aniyomi library); the sort is kept per profile.
    var query by rememberSaveable { mutableStateOf("") }
    var downloadedOnly by rememberSaveable { mutableStateOf(false) }
    val profileId by dev.asfakul.yumeiro.profiles.Profiles.currentFlow.collectAsState()
    remember(profileId) { MyListOrderPrefs.init(context); dev.asfakul.yumeiro.cloud.CloudIndex.init(context); true }
    val order by MyListOrderPrefs.choice.collectAsState()
    val downloadedBy = remember(downloads) { LibraryShelves.downloadedAll(downloads).associate { it.key to it.episodes } }
    val watchedAt = remember(historyAll) { historyAll.groupBy { it.key }.mapValues { (_, e) -> e.maxOf { it.updatedAt } } }
    // F-09: "FAV" = Favorites chip; "All" = everything saved (Favorite-only titles included).
    // r39 item 37: downloaded titles that are not saved belong to this list too (one list, no download silo).
    val everything = remember(bookmarks, downloads) { LibraryShelves.unified(bookmarks, LibraryShelves.downloadedAll(downloads)) }
    val shown = remember(everything, status, query, downloadedOnly, order, downloadedBy, watchedAt) {
        MyListOrder.apply(everything, query, status, downloadedOnly, order.sort, order.descending, watchedAt, downloadedBy)
    }
    val filtersOn = (if (status != null) 1 else 0) + (if (downloadedOnly) 1 else 0) + (if (order != MyListOrderPrefs.Choice()) 1 else 0)
    val openFolders = remember { androidx.compose.runtime.mutableStateListOf<String>() }

    if (statusSheet) dev.asfakul.yumeiro.ui.components.FilterSheet(
        onDismiss = { statusSheet = false },
        onReset = if (filtersOn > 0) ({ status = null; downloadedOnly = false; MyListOrderPrefs.set(context, MyListOrderPrefs.Choice()) }) else null,
        resultCount = shown.size, tag = "library_mylist_sheet",
    ) {
        dev.asfakul.yumeiro.ui.components.FilterGroup(tr(R.string.sort_by, "Sort by"), "library_mylist_sort") {
            MyListOrder.Sort.entries.forEach { s ->
                val label = when (s) {
                    MyListOrder.Sort.ADDED -> tr(R.string.lib_sort_added, "Date added")
                    MyListOrder.Sort.TITLE -> tr(R.string.lib_sort_title, "Title")
                    MyListOrder.Sort.WATCHED -> tr(R.string.lib_sort_watched, "Last watched")
                    MyListOrder.Sort.NEW_EPISODES -> tr(R.string.lib_sort_new_eps, "New episodes")
                }
                dev.asfakul.yumeiro.ui.components.FilterPill(label, order.sort == s, {
                    MyListOrderPrefs.set(context, if (order.sort == s) order.copy(descending = !order.descending) else MyListOrderPrefs.Choice(s, MyListOrder.defaultDescending(s)))
                }, testTag = "library_mylist_sort_" + s.tag)
            }
            dev.asfakul.yumeiro.ui.components.FilterPill(
                if (order.descending) "↓ " + tr(R.string.lib_sort_descending, "Descending") else "↑ " + tr(R.string.lib_sort_ascending, "Ascending"), true,
                { MyListOrderPrefs.set(context, order.copy(descending = !order.descending)) }, testTag = "library_mylist_sort_dir",
            )
        }
        if (downloadedBy.isNotEmpty()) dev.asfakul.yumeiro.ui.components.FilterGroup(tr(R.string.downloads, "Downloads"), "library_mylist_dl_group") {
            dev.asfakul.yumeiro.ui.components.FilterPill(tr(R.string.lib_shelf_downloaded, "Downloaded"), downloadedOnly, { downloadedOnly = !downloadedOnly },
                testTag = "library_mylist_downloaded")
        }
        dev.asfakul.yumeiro.ui.components.FilterGroup(tr(R.string.bs9_status, "Status"), "library_mylist_status") {
            dev.asfakul.yumeiro.ui.components.FilterPill(tr(R.string.all, "All"), status == null, { status = null })
            if (bookmarks.any { it.favorite }) dev.asfakul.yumeiro.ui.components.FilterPill("Favorites", status == "FAV", { status = if (status == "FAV") null else "FAV" })
            OnlineBookmarks.Status.picks.filter { s -> bookmarks.any { it.status == s } }.forEach { s ->
                dev.asfakul.yumeiro.ui.components.FilterPill(s.label, status == s.name, { status = if (status == s.name) null else s.name })
            }
        }
    }
    LazyVerticalGrid(
        GridCells.Adaptive(108.dp), modifier.fillMaxSize().testTag("video_library"),
        state = dev.asfakul.yumeiro.ui.components.ScrollMemory.grid("video_library:" + (status ?: "")),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 160.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (header != null) item("hdr", span = { GridItemSpan(maxLineSpan) }) { header() }
        if (history.isNotEmpty()) item("cont", span = { GridItemSpan(maxLineSpan) }) {
            ContinueRow(history, onClick = onOpenTitle, onSeeAll = onOpenHistory, edgePadding = 0.dp)
        }
        if (deviceContinue.isNotEmpty()) item("devcont", span = { GridItemSpan(maxLineSpan) }) {
            Column {
                LibHeader(tr(R.string.on_this_device, "On this device"))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(deviceContinue.take(15), key = { it.id }) { v -> DeviceCard(v) { onPlayVideo(v) } }
                }
            }
        }
        // Downloads: grouped into Permanent / Offline by series folder; full page with settings via "Manage".
        item("dlh", span = { GridItemSpan(maxLineSpan) }) {
            val split = remember(downloads) { dev.asfakul.yumeiro.online.download.DownloadGroups.split(downloads) }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    LibHeader(tr(R.string.downloads, "Downloads"), subtitle = if (downloads.isEmpty()) tr(R.string.watch_and_listen_without_internet, "Watch and listen without internet")
                        else listOfNotNull("${split.permanentCount} permanent", "${split.offlineCount} offline", if (split.active.isNotEmpty()) "${split.active.size} in progress" else null).joinToString(" · "))
                }
                if (onOpenDownloads != null) androidx.compose.material3.TextButton(onClick = onOpenDownloads, modifier = Modifier.testTag("library_downloads_manage")) {
                    Text(if (downloads.isEmpty()) tr(R.string.how_it_works, "How it works") else tr(R.string.manage, "Manage"), color = SpotifyGreen, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        if (downloads.isEmpty()) item("dlempty", span = { GridItemSpan(maxLineSpan) }) {
            Text(
                stringResource(R.string.tip_open_any_anime_or_movie),
                color = TextTertiary, fontSize = 12.sp, lineHeight = 16.sp,
            )
        } else {
            val split = dev.asfakul.yumeiro.online.download.DownloadGroups.split(downloads)
            downloadSections(split, dev.asfakul.yumeiro.ui.screens.downloads.DownloadFilter.ALL, dlDays, openFolders, onPlayVideo)
        }
        item("mlh", span = { GridItemSpan(maxLineSpan) }) {
            // GROUP C catch-all: the status chips moved behind a filter icon on the My List header.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    val label = when (status) { null -> null; "FAV" -> tr(R.string.favorites, "Favorites"); else -> OnlineBookmarks.Status.picks.firstOrNull { it.name == status }?.label }
                    LibHeader(tr(R.string.my_list, "My List"), subtitle = if (bookmarks.isEmpty()) null else "${bookmarks.size} saved" + (label?.let { " · showing $it" } ?: ""))
                }
                if (bookmarks.isNotEmpty()) dev.asfakul.yumeiro.ui.components.FilterIconButton(filtersOn, { statusSheet = true }, "library_mylist_filter", tr(R.string.filter_my_list, "Filter My List"))
            }
        }
        if (bookmarks.isEmpty()) item("mlempty", span = { GridItemSpan(maxLineSpan) }) {
            EmptyCard(Icons.Outlined.BookmarkBorder, tr(R.string.nothing_saved_yet, "Nothing saved yet"), tr(R.string.tap_my_list_on_any_movie, "Tap My List on any movie or show to keep it here — new episodes of saved shows are announced."), tr(R.string.browse_online, "Browse online"), onBrowseOnline)
        }
        if (everything.size >= LibrarySearch.FROM) item("mlsearch", span = { GridItemSpan(maxLineSpan) }) {
            dev.asfakul.yumeiro.ui.components.YuSearchField(query, { query = it }, tr(R.string.lib_search_my_list, "Search My List"), "library_mylist_search",
                Modifier.padding(bottom = 4.dp))
        }
        if (everything.isNotEmpty() && shown.isEmpty()) item("mlnone", span = { GridItemSpan(maxLineSpan) }) {
            Text(tr(R.string.lib_no_match, "Nothing in My List matches"), color = TextTertiary, fontSize = 13.sp,
                modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp).testTag("library_mylist_none"), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
        items(shown, key = { "bm_" + it.key }) { b -> BookmarkCard(b, downloadedBy[b.key] ?: 0) { onOpenTitle(b.toItem()) } }
        if (bookmarks.isEmpty() && downloads.isEmpty() && history.isEmpty() && deviceContinue.isEmpty()) item("allempty", span = { GridItemSpan(maxLineSpan) }) {
            EmptyCard(Icons.Outlined.VideoLibrary, tr(R.string.your_videos_show_up_here, "Your videos show up here"), tr(R.string.watch_something_on_this_device_or, "Watch something on this device or online and it will be ready to continue."), null, null)
        }
    }
}


@Composable
private fun DeviceCard(v: VideoItem, onClick: () -> Unit) {
    Column(Modifier.width(180.dp).clip(yuRound(12)).clickable(onClick = onClick).padding(bottom = 10.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(yuRound(12)).background(DarkSurfaceContainer)) {
            PosterImage(v.thumbnailUri ?: v.uri, emptyMap(), Modifier.fillMaxSize())
            if (v.durationMs > 0) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = 0.25f))) {
                Box(Modifier.fillMaxWidth((v.playbackPositionMs.toFloat() / v.durationMs).coerceIn(0f, 1f)).height(3.dp).background(SpotifyGreen))
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(v.title, color = TextPrimary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun BookmarkCard(b: OnlineBookmarks.Bookmark, downloaded: Int, onClick: () -> Unit) {
    val context = LocalContext.current
    val coverRepairScope = androidx.compose.runtime.rememberCoroutineScope()
    var menu by remember { mutableStateOf(false) }
    Column(Modifier.clip(yuRound(12)).clickable(onClick = onClick).testTag("library_bookmark").padding(bottom = 10.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(yuRound(12)).background(DarkSurfaceContainer)) {
            PosterImage(b.posterUrl, b.posterHeaders, Modifier.fillMaxSize(), onLoadError = {
                coverRepairScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                    dev.asfakul.yumeiro.fork.LibraryHealer.repairFailedAnimePoster(context, b.api, b.url, b.posterUrl)
                }
            })
            if (b.newEpisodes > 0) Text(
                if (b.newEpisodes == 1) tr(R.string.new_ep, "NEW EP") else "+${b.newEpisodes} EPS", color = dev.asfakul.yumeiro.ui.theme.OnAccent, fontSize = 9.sp, fontWeight = FontWeight.Black,
                modifier = Modifier.align(Alignment.TopStart).padding(6.dp).clip(yuRound(6)).background(SpotifyGreen).padding(horizontal = 6.dp, vertical = 2.dp),
            )
            // r53 item 27 (10): saved in YTG Cloud (plays from Telegram, needs internet).
            val cloud = dev.asfakul.yumeiro.cloud.CloudIndex.data.collectAsState().value.entries.count { it.titleKey == b.key }
            if (cloud > 0) Text(
                "☁ $cloud", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Black,
                modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).clip(yuRound(6)).background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 6.dp, vertical = 2.dp).testTag("library_bookmark_cloud"),
            )
            // r36 N1: Aniyomi-style downloaded badge.
            if (downloaded > 0) Text(
                "↓ $downloaded", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Black,
                modifier = Modifier.align(Alignment.BottomStart).padding(6.dp).clip(yuRound(6)).background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 6.dp, vertical = 2.dp).testTag("library_bookmark_dl"),
            )
            Box(Modifier.align(Alignment.TopEnd)) {
                IconButton(onClick = { menu = true }, modifier = Modifier.size(32.dp)) {
                    Box(Modifier.size(24.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                        Text("⋮", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
                dev.asfakul.yumeiro.ui.components.YuMenu(menu, onDismissRequest = { menu = false }) {
                    if (cloud > 0) {
                        val online = dev.asfakul.yumeiro.network.Connectivity.isOnline(context)
                        dev.asfakul.yumeiro.ui.components.YuMenuItem(
                            text = { Text(if (online) tr(R.string.cloud_play_from, "Play from cloud") else tr(R.string.cloud_play_from, "Play from cloud") + " · " + tr(R.string.cloud_needs_internet, "Needs internet")) },
                            onClick = { menu = false; dev.asfakul.yumeiro.cloud.CloudNav.openTitle(b.key, b.name) },
                        )
                    }
                    OnlineBookmarks.Status.picks.forEach { s ->
                        dev.asfakul.yumeiro.ui.components.YuMenuItem(text = { Text((if (s == b.status) "✓ " else "") + s.label) }, onClick = { OnlineBookmarks.setStatus(context, b.api, b.url, s); menu = false })
                    }
                    dev.asfakul.yumeiro.ui.components.YuMenuItem(text = { Text(if (b.favorite) tr(R.string.remove_from_favorites_3, "♥ Remove from Favorites") else tr(R.string.add_to_favorites_3, "♡ Add to Favorites")) }, onClick = { OnlineBookmarks.toggleFavorite(context, b.toItem()); menu = false })
                    dev.asfakul.yumeiro.ui.components.YuMenuItem(text = { Text(if (b.notify) tr(R.string.turn_off_new_episode_alerts, "Turn off new-episode alerts") else tr(R.string.alert_me_about_new_episodes, "Alert me about new episodes")) }, onClick = { OnlineBookmarks.setNotify(context, b.api, b.url, !b.notify); menu = false })
                    dev.asfakul.yumeiro.ui.components.YuMenuItem(text = { Text(stringResource(R.string.remove_from_my_list)) }, onClick = { OnlineBookmarks.remove(context, b.api, b.url); menu = false })
                }
            }
        }
        Spacer(Modifier.height(5.dp))
        Text(b.name, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 15.sp)
        Text(listOfNotNull(if (b.favorite) "♥" else null, b.status.takeIf { it != OnlineBookmarks.Status.NONE }?.label).joinToString(" ").ifBlank { tr(R.string.favorite, "Favorite") } + " · " + b.api, color = TextTertiary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun EmptyCard(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, body: String, action: String?, onAction: (() -> Unit)?) {
    Column(Modifier.fillMaxWidth().clip(yuRound(16)).background(DarkSurfaceContainer).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, tint = SpotifyGreen, modifier = Modifier.size(34.dp))
        Spacer(Modifier.height(8.dp))
        Text(title, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Spacer(Modifier.height(4.dp))
        Text(body, color = TextSecondary, fontSize = 12.sp, lineHeight = 16.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (action != null && onAction != null) {
            Spacer(Modifier.height(12.dp))
            Text(action, color = dev.asfakul.yumeiro.ui.theme.OnAccent, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                modifier = Modifier.clip(yuRound(20)).background(SpotifyGreen).clickable(onClick = onAction).padding(horizontal = 18.dp, vertical = 8.dp))
        }
    }
}

@Composable
private fun LibHeader(title: String, subtitle: String? = null) {
    Column(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 8.dp)) {
        Text(title, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        subtitle?.let { Text(it, color = TextTertiary, fontSize = 11.sp, maxLines = 1) }
    }
}

@Composable
fun LibraryTopBar(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), tint = TextPrimary) }
        Text(title, color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
    }
}
