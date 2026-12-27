/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.downloads

import dev.asfakul.yumeiro.l10n.tr
import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.ui.components.TsukiDialog
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VideoLibrary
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
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadForOffline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.PushPin
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.data.model.VideoItem
import dev.asfakul.yumeiro.online.download.DownloadGroups
import dev.asfakul.yumeiro.online.download.DownloadSettings
import dev.asfakul.yumeiro.online.download.DownloadWorker
import dev.asfakul.yumeiro.online.download.OnlineDownloads
import dev.asfakul.yumeiro.ui.components.AppMessages
import dev.asfakul.yumeiro.ui.components.SubPageHeader
import dev.asfakul.yumeiro.ui.screens.online.OnlineChip
import dev.asfakul.yumeiro.ui.screens.online.PosterImage
import dev.asfakul.yumeiro.ui.screens.settings.DownloadSettingsCard
import dev.asfakul.yumeiro.ui.theme.DarkSurfaceContainer
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import dev.asfakul.yumeiro.ui.theme.yuRound

enum class DownloadFilter(val label: String) { ALL("All"), OFFLINE(tr(R.string.offline, "Offline")), PERMANENT(tr(R.string.permanent, "Permanent")), ACTIVE(tr(R.string.in_progress, "In progress")) }

/**
 * Downloads page: in-progress queue, then Permanent and Offline copies grouped by series folder,
 * offline settings (auto-delete timer, quality, parallel) and tips. Opened from Home, Library,
 * the download notification and the "View" action after starting a download.
 */
@Composable
fun DownloadsScreen(
    onBack: () -> Unit,
    onPlayVideo: (VideoItem) -> Unit,
    onBrowse: () -> Unit,
    onOpenReading: ((SavedReading) -> Unit)? = null,
    gallery: OfflineGalleryActions? = null,
) {
    androidx.compose.runtime.CompositionLocalProvider(LocalPlaySong provides gallery?.playSong) {
        DownloadsPage(onBack, onPlayVideo, onBrowse, onOpenReading, gallery)
    }
}

/**
 * 22-Dec item 23: what turns Downloads into the Offline gallery — songs play in the music player, and the videos and
 * music already on this phone open from the same page.
 */
class OfflineGalleryActions(
    val playSong: (dev.asfakul.yumeiro.data.model.AudioTrack) -> Unit,
    val deviceVideos: () -> Unit,
    val deviceMusic: () -> Unit,
)

/** A downloaded song plays in the music player when the page gives this (else it opens in the video player). */
internal val LocalPlaySong = androidx.compose.runtime.staticCompositionLocalOf<((dev.asfakul.yumeiro.data.model.AudioTrack) -> Unit)?> { null }

@Composable
private fun DownloadsPage(
    onBack: () -> Unit,
    onPlayVideo: (VideoItem) -> Unit,
    onBrowse: () -> Unit,
    onOpenReading: ((SavedReading) -> Unit)?,
    gallery: OfflineGalleryActions?,
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { dev.asfakul.yumeiro.player.PlayerWarmup.start(context) } // r62 item 28a
    // r39 item 31: saved manga and novel chapters have their own section here.
    val reading by rememberSavedReading()
    var removeReading by remember { mutableStateOf<SavedReading?>(null) }
    // r55 item 27: "ask every time" encryption asks the passphrase before packing.
    var cloudAsk by remember { mutableStateOf<SavedReading?>(null) }
    val cloudReading: (SavedReading) -> Unit = { r ->
        dev.asfakul.yumeiro.cloud.CloudSettings.init(context)
        if (dev.asfakul.yumeiro.cloud.CloudSettings.state.value.encrypt == dev.asfakul.yumeiro.cloud.CloudSettings.Encrypt.ASK && dev.asfakul.yumeiro.cloud.XChaCha.available()) cloudAsk = r
        else saveReadingToCloud(context, r, null)
    }
    cloudAsk?.let { r -> dev.asfakul.yumeiro.ui.screens.cloud.CloudPassphraseAsk(onDismiss = { cloudAsk = null }) { pass -> cloudAsk = null; saveReadingToCloud(context, r, pass) } }
    val readingScope = androidx.compose.runtime.rememberCoroutineScope()
    removeReading?.let { r -> RemoveReadingDialog(r, onDismiss = { removeReading = null }) { removeReading = null; readingScope.launch { removeSavedReading(context, r) } } }
    // G8 D8 (R17): the list file and the settings were read on the main thread when the page opened.
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { OnlineDownloads.ensureLoaded(context); DownloadSettings.init(context) } }
    val all by dev.asfakul.yumeiro.online.download.PrivateDownloads.visibleState()
    val days by DownloadSettings.autoDeleteDays.collectAsState()
    val quality by DownloadSettings.quality.collectAsState()
    val parallel by DownloadSettings.parallel.collectAsState()
    val showTips by DownloadSettings.showTips.collectAsState()
    // 22-Dec item 23: Movies / Series / Videos / Songs, shown when the downloads hold more than one kind.
    var kind by rememberSaveable { mutableStateOf<dev.asfakul.yumeiro.online.download.OfflineKinds.Kind?>(null) }
    val kinds = remember(all) { dev.asfakul.yumeiro.online.download.OfflineKinds.counts(all) }
    val split = remember(all, kind) { DownloadGroups.split(dev.asfakul.yumeiro.online.download.OfflineKinds.filter(all, kind)) }
    var filter by rememberSaveable { mutableStateOf(DownloadFilter.ALL) }
    var filterSheet by remember { mutableStateOf(false) }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    val open = remember { mutableStateListOf<String>() }
    val used = remember(all) { all.filter { it.status == OnlineDownloads.Status.DONE }.sumOf { it.bytes } }
    val free by rememberFreeBytes(context, all)
    // DL-H: the Private vault. Not saved: leaving the page (or the app) locks it again.
    val vaultOn = remember { dev.asfakul.yumeiro.FeatureFlags.on(context, dev.asfakul.yumeiro.FeatureFlags.Flag.PRIVATE_DOWNLOADS) }
    var vaultOpen by remember { mutableStateOf(false) }
    var askVault by remember { mutableStateOf(false) }
    val stealth by dev.asfakul.yumeiro.online.download.PrivateDownloads.stealth.collectAsState()
    LaunchedEffect(Unit) { if (vaultOn) withContext(Dispatchers.IO) { dev.asfakul.yumeiro.online.download.PrivateDownloads.loadStealth(context) } }
    if (askVault) VaultUnlock(onDismiss = { askVault = false }, onOpen = { askVault = false; vaultOpen = true })
    if (vaultOpen) { PrivateVault(days, onBack = { vaultOpen = false }, onPlayVideo = onPlayVideo); return }

    if (filterSheet) DownloadFilterSheet(filter, all.size, split, onPick = { filter = it }) { filterSheet = false }
    Column(Modifier.fillMaxSize().testTag("downloads_screen")) {
        SubPageHeader(
            if (gallery != null) tr(R.string.r71_offline_gallery, "Offline gallery") else tr(R.string.downloads, "Downloads"), onBack,
            subtitle = listOfNotNull(
                "${split.permanentCount} permanent", "${split.offlineCount} offline",
                if (split.active.isNotEmpty()) "${split.active.size} in progress" else null,
            ).joinToString(" · "),
        ) {
            // DL-H: a lock in the header, not a row in the list, so the page looks the same for everyone
            // and nothing moves down (DownloadUiScreenshotTest, CI 44514234313). Hidden in stealth mode.
            if (vaultOn && !stealth) IconButton(onClick = { askVault = true }, modifier = Modifier.testTag("downloads_private")) {
                Icon(Icons.Default.Lock, stringResource(R.string.private_locked), tint = TextPrimary)
            }
            // GROUP C catch-all: the All/Offline/Permanent/Active chips moved behind a filter icon.
            if (!split.isEmpty) dev.asfakul.yumeiro.ui.components.FilterIconButton(if (filter != DownloadFilter.ALL) 1 else 0, { filterSheet = true }, "downloads_filter", tr(R.string.filter_downloads, "Filter downloads"))
            // r53 item 27: YTG Cloud, the files saved to the person's Telegram.
            IconButton(onClick = { dev.asfakul.yumeiro.cloud.CloudNav.open() }, modifier = Modifier.testTag("downloads_cloud")) {
                Icon(Icons.Default.Cloud, tr(R.string.ytg_cloud, "YTG Cloud"), tint = TextPrimary)
            }
            IconButton(onClick = { settingsOpen = !settingsOpen }, modifier = Modifier.testTag("downloads_settings")) {
                Icon(Icons.Default.Settings, stringResource(R.string.offline_settings), tint = if (settingsOpen) SpotifyGreen else TextPrimary)
            }
        }
        LazyVerticalGrid(
            GridCells.Fixed(1), Modifier.fillMaxSize().testTag("downloads_list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp), state = dev.asfakul.yumeiro.ui.components.ScrollMemory.grid("downloads")) {
            item("storage") {
                StorageCard(used, free, days, quality, parallel, onSettings = { settingsOpen = !settingsOpen },
                    onLongPress = if (vaultOn) ({ askVault = true }) else null)
            }
            if (settingsOpen) item("settings") {
                Column {
                    Text(stringResource(R.string.offline_settings), color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(vertical = 6.dp))
                    DownloadSettingsCard()
                    androidx.compose.foundation.layout.Spacer(Modifier.padding(top = 10.dp))
                    AutoDownloadSection()
                }
            }
            if (showTips) item("tips") { TipsCard(onClose = { DownloadSettings.setShowTips(context, false) }) }
            if (kinds.size > 1 || kind != null) item("kinds") { KindPills(kinds, all.size, kind) { kind = it } }
            if (split.isEmpty && reading.isEmpty()) item("empty") { EmptyDownloads(onBrowse) }
            downloadSections(split, filter, days, open, onPlayVideo)
            if ((filter == DownloadFilter.ALL || filter == DownloadFilter.PERMANENT) && kind == null) readingDownloadSection(reading, onOpenReading, onCloud = { cloudReading(it) }) { removeReading = it }
            if (gallery != null) item("on_phone") { OnThisPhone(gallery) }
        }
    }
}

/** The grouped download list (In progress, Permanent, Offline), shared by the Downloads page and Library. */
fun LazyGridScope.downloadSections(
    split: DownloadGroups.Split,
    filter: DownloadFilter,
    days: Int,
    open: SnapshotStateList<String>,
    onPlayVideo: (VideoItem) -> Unit,
    limitFolders: Int = Int.MAX_VALUE,
) {
    if (split.active.isNotEmpty() && (filter == DownloadFilter.ALL || filter == DownloadFilter.ACTIVE)) {
        item("dl_sec_active", span = { GridItemSpan(maxLineSpan) }) {
            val context = LocalContext.current
            val failed = split.active.count { it.status == OnlineDownloads.Status.FAILED }
            val paused = split.active.count { it.status == OnlineDownloads.Status.PAUSED }
            SectionHead(Icons.Default.Download, tr(R.string.in_progress, "In progress"), "${split.active.size} · newest first",
                action = when {
                    failed + paused > 0 -> tr(R.string.resume_all, "Resume all") to { split.active.filter { !it.active }.forEach { OnlineDownloads.start(context, it.id) } }
                    else -> tr(R.string.pause_all, "Pause all") to { split.active.forEach { OnlineDownloads.pause(context, it.id) } }
                })
        }
        items(split.active.take(if (limitFolders == Int.MAX_VALUE) Int.MAX_VALUE else 4), key = { "dl_a_" + it.id }, span = { GridItemSpan(maxLineSpan) }) { d -> DownloadRow(d, days, onPlayVideo) }
    }
    if (split.permanent.isNotEmpty() && (filter == DownloadFilter.ALL || filter == DownloadFilter.PERMANENT)) {
        item("dl_sec_perm", span = { GridItemSpan(maxLineSpan) }) {
            SectionHead(Icons.Default.PushPin, tr(R.string.permanent, "Permanent"), "${split.permanentCount} · kept forever, never auto-deleted")
        }
        folderItems("p", split.permanent.take(limitFolders), days, open, onPlayVideo)
    }
    if (split.offline.isNotEmpty() && (filter == DownloadFilter.ALL || filter == DownloadFilter.OFFLINE)) {
        item("dl_sec_off", span = { GridItemSpan(maxLineSpan) }) {
            SectionHead(Icons.Default.Schedule, tr(R.string.offline, "Offline"), "${split.offlineCount} · " +
                if (days > 0) "auto-deletes ${DownloadSettings.autoDeleteLabel(days)} after finishing" else "auto-delete is off (set a timer in settings)")
        }
        folderItems("o", split.offline.take(limitFolders), days, open, onPlayVideo)
    }
}

private fun LazyGridScope.folderItems(part: String, folders: List<DownloadGroups.Folder>, days: Int, open: SnapshotStateList<String>, onPlayVideo: (VideoItem) -> Unit) {
    folders.forEach { f ->
        val key = part + "|" + f.name
        item("dl_f_$key", span = { GridItemSpan(maxLineSpan) }) {
            DownloadFolderRow(f, days, expanded = key in open, onToggle = { if (key in open) open.remove(key) else open.add(key) })
        }
        if (key in open) items(f.items, key = { "dl_${part}_" + it.id }, span = { GridItemSpan(maxLineSpan) }) { d ->
            Box(Modifier.padding(start = 14.dp)) { DownloadRow(d, days, onPlayVideo) }
        }
    }
}

@Composable
private fun SectionHead(icon: ImageVector, title: String, subtitle: String, action: Pair<String, () -> Unit>? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = SpotifyGreen, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, color = TextTertiary, fontSize = 11.sp, maxLines = 2)
        }
        action?.let { (label, run) -> TextButton(onClick = run) { Text(label) } }
    }
}

@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun StorageCard(used: Long, free: Long, days: Int, quality: Int, parallel: Int, onSettings: () -> Unit, onLongPress: (() -> Unit)? = null) {
    Surface(shape = yuRound(16), color = DarkSurfaceContainer, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
        .then(if (onLongPress != null) Modifier.clip(yuRound(16)).combinedClickable(onClickLabel = null, onLongClickLabel = null, onLongClick = onLongPress, onClick = {}) else Modifier)) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.DownloadForOffline, null, tint = SpotifyGreen)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(listOfNotNull((DownloadPrompt.sizeText(used).takeIf { it.isNotBlank() && used > 0 }?.let { "$it used" } ?: tr(R.string.no_space_used_yet, "No space used yet")), if (free > 0) DownloadPrompt.sizeText(free) + " free" else null).joinToString(" · "),
                        color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text(stringResource(R.string.auto_delete_quality_at_once, DownloadSettings.autoDeleteLabel(days), DownloadSettings.qualityLabel(quality), parallel),
                        color = TextTertiary, fontSize = 12.sp)
                }
                TextButton(onClick = onSettings) { Text(stringResource(R.string.change)) }
            }
            if (used > 0 && free > 0) {
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(progress = { (used.toFloat() / (used + free)).coerceIn(0.01f, 1f) }, modifier = Modifier.fillMaxWidth().height(4.dp), color = SpotifyGreen)
            }
        }
    }
}

@Composable
private fun TipsCard(onClose: () -> Unit) {
    Surface(shape = yuRound(16), color = GlassFill, modifier = Modifier.fillMaxWidth().testTag("downloads_tips")) {
        Column(Modifier.padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Lightbulb, null, tint = SpotifyGreen, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.how_downloads_work), color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.weight(1f))
                IconButton(onClick = onClose) { Icon(Icons.Default.Close, stringResource(R.string.hide_tips), tint = TextTertiary) }
            }
            listOf(
                tr(R.string.anime_and_movies_open_a_title, "Anime and movies: open a title and tap Download (this season, all, next 5), or the arrow next to one episode."),
                tr(R.string.youtube_and_youtube_music_tap_download, "YouTube and YouTube Music: tap Download under the video, then pick a quality or Audio only."),
                tr(R.string.each_series_gets_its_own_folder, "Each series gets its own folder, like Solo Leveling-(HiAnime-(Sub))."),
                tr(R.string.permanent_copies_stay_until_you_delete, "Permanent copies stay until you delete them. Offline copies are deleted by the auto-delete timer."),
                tr(R.string.tap_the_pin_on_a_folder, "Tap the pin on a folder or episode to switch between Permanent and Offline."),
                tr(R.string.everything_plays_without_internet_from_here, "Everything plays without internet from here or Library → Videos."),
            ).forEach { Text("• $it", color = TextSecondary, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 4.dp, end = 10.dp)) }
        }
    }
}

/** 22-Dec item 23: the kinds of downloads as pills (All · Movies · Series · Videos · Songs, with counts). */
@Composable
private fun KindPills(counts: Map<dev.asfakul.yumeiro.online.download.OfflineKinds.Kind, Int>, total: Int, kind: dev.asfakul.yumeiro.online.download.OfflineKinds.Kind?, onPick: (dev.asfakul.yumeiro.online.download.OfflineKinds.Kind?) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).testTag("downloads_kinds"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        dev.asfakul.yumeiro.ui.components.FilterPill("${tr(R.string.all, "All")} $total", kind == null, { onPick(null) }, testTag = "downloads_kind_all")
        dev.asfakul.yumeiro.online.download.OfflineKinds.Kind.entries.filter { (counts[it] ?: 0) > 0 }.forEach { k ->
            dev.asfakul.yumeiro.ui.components.FilterPill("${kindLabel(k)} ${counts[k] ?: 0}", kind == k, { onPick(k) }, testTag = "downloads_kind_${k.name.lowercase()}")
        }
    }
}

@Composable
private fun kindLabel(k: dev.asfakul.yumeiro.online.download.OfflineKinds.Kind): String = when (k) {
    dev.asfakul.yumeiro.online.download.OfflineKinds.Kind.MOVIE -> tr(R.string.r71_kind_movies, "Movies")
    dev.asfakul.yumeiro.online.download.OfflineKinds.Kind.SERIES -> tr(R.string.r71_kind_series, "Series")
    dev.asfakul.yumeiro.online.download.OfflineKinds.Kind.VIDEO -> tr(R.string.r71_kind_videos, "Videos")
    dev.asfakul.yumeiro.online.download.OfflineKinds.Kind.SONG -> tr(R.string.r71_kind_songs, "Songs")
}

/** 22-Dec item 23: the phone's own videos and music, next to the downloads (the same rows as a download folder). */
@Composable
private fun OnThisPhone(gallery: OfflineGalleryActions) {
    Column(Modifier.fillMaxWidth().testTag("downloads_on_phone"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHead(Icons.Default.PhoneAndroid, tr(R.string.r71_on_this_phone, "On this phone"), tr(R.string.r71_on_this_phone_sub, "Videos and music saved on this device, played offline"))
        PhoneRow(Icons.Default.VideoLibrary, tr(R.string.r71_phone_videos, "Videos on this phone"), "downloads_phone_videos", gallery.deviceVideos)
        PhoneRow(Icons.Default.LibraryMusic, tr(R.string.r71_phone_music, "Music on this phone"), "downloads_phone_music", gallery.deviceMusic)
    }
}

@Composable
private fun PhoneRow(icon: ImageVector, label: String, tag: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(yuRound(14)).background(DarkSurfaceContainer).clickable(onClick = onClick).padding(14.dp).testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = SpotifyGreen, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Text(label, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Icon(Icons.Default.ChevronRight, null, tint = TextSecondary)
    }
}

@Composable
private fun EmptyDownloads(onBrowse: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(yuRound(16)).background(DarkSurfaceContainer).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Default.DownloadForOffline, null, tint = SpotifyGreen, modifier = Modifier.size(36.dp))
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.no_downloads_yet), color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Spacer(Modifier.height(4.dp))
        Text(stringResource(R.string.save_episodes_movies_youtube_videos_and), color = TextSecondary, fontSize = 12.sp, lineHeight = 16.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.find_something_to_save), color = dev.asfakul.yumeiro.ui.theme.OnAccent, fontWeight = FontWeight.Bold, fontSize = 13.sp,
            modifier = Modifier.clip(yuRound(20)).background(SpotifyGreen).clickable(onClick = onBrowse).padding(horizontal = 18.dp, vertical = 8.dp))
    }
}

@Composable
internal fun DownloadRow(d: OnlineDownloads.Item, days: Int, onPlayVideo: (VideoItem) -> Unit) {
    val active by dev.asfakul.yumeiro.online.download.DownloadGate.slots.active.collectAsState()
    val parallel by DownloadSettings.parallel.collectAsState()
    val online by dev.asfakul.yumeiro.network.Connectivity.online.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val done = d.status == OnlineDownloads.Status.DONE
    val hideOn = remember { dev.asfakul.yumeiro.FeatureFlags.on(context, dev.asfakul.yumeiro.FeatureFlags.Flag.PRIVATE_DOWNLOADS) }
    val canHide = done && hideOn
    var adding by remember { mutableStateOf(false) }
    val playSong = LocalPlaySong.current
    Row(
        Modifier.fillMaxWidth().clip(yuRound(14)).background(DarkSurfaceContainer)
            .clickable(enabled = done) { scope.launch { playDownload(context, d, onPlayVideo, playSong) } }.padding(10.dp).testTag("library_download"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(54.dp).aspectRatio(2f / 3f).clip(yuRound(8))) {
            PosterImage(d.posterUrl, d.posterHeaders, Modifier.fillMaxSize())
            // DL-H: the play mark sits on the poster, so a finished row has room for Hide.
            if (done) Icon(Icons.Default.PlayArrow, stringResource(R.string.play), tint = Color.White, modifier = Modifier.align(Alignment.Center).size(26.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color(0x66000000)).padding(3.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(d.episodeLabel?.takeIf { d.kind == OnlineDownloads.Kind.EPISODE } ?: d.title, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (d.kind == OnlineDownloads.Kind.EPISODE) d.title else d.episodeLabel ?: d.api, color = TextSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val line = when (d.status) {
                OnlineDownloads.Status.DONE -> listOfNotNull(
                    if (d.keep) tr(R.string.permanent, "Permanent") else tr(R.string.offline, "Offline"), d.quality, DownloadPrompt.sizeText(d.bytes).ifBlank { null },
                    if (d.publicUri != null) "on phone" else null, if (d.fileName.endsWith(".ts", true)) tr(R.string.ts_file, "TS file") else null, deleteLine(d, days),
                ).joinToString(" · ")
                OnlineDownloads.Status.RUNNING -> if (d.stage == "convert") tr(R.string.converting_to_mp4, "Converting to MP4…") else if (d.stage == "cloud") tr(R.string.uploading_to_ytg_cloud_pct, "Uploading to YTG Cloud · %1\$s%%", (d.fraction * 100).toInt().toString()) else if (d.total > 0) "${(d.fraction * 100).toInt()}% · ${DownloadPrompt.sizeText(d.bytes)} of ~${DownloadPrompt.sizeText(d.total)}" else "Downloading · ${DownloadPrompt.sizeText(d.bytes).ifBlank { "starting" }}"
                // Item 85: "Waiting for a free slot" only while every place is really taken; a run that lost its
                // connection says so (it shows the bytes kept), and one that waits for the network says that.
                OnlineDownloads.Status.QUEUED -> queuedLine(d, active, parallel, online)
                OnlineDownloads.Status.PAUSED -> tr(R.string.paused_tap_to_resume, "Paused · %1\$s · tap ↓ to resume", DownloadPrompt.sizeText(d.bytes).ifBlank { "0 MB" })
                OnlineDownloads.Status.FAILED -> d.error ?: tr(R.string.failed_2, "Failed")
            }
            Text(line, color = if (d.status == OnlineDownloads.Status.FAILED) dev.asfakul.yumeiro.ui.theme.DangerTone else TextTertiary, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (d.status == OnlineDownloads.Status.RUNNING) {
                Spacer(Modifier.height(5.dp))
                if (d.total > 0) LinearProgressIndicator(progress = { d.fraction }, modifier = Modifier.fillMaxWidth().height(3.dp), color = SpotifyGreen)
                else LinearProgressIndicator(Modifier.fillMaxWidth().height(3.dp), color = SpotifyGreen)
            }
        }
        when (d.status) {
            OnlineDownloads.Status.DONE -> if (canHide) IconButton(onClick = {
                scope.launch {
                    val ok = withContext(Dispatchers.IO) {
                        if (d.hidden) dev.asfakul.yumeiro.online.download.PrivateDownloads.unhide(context, d.id)
                        else dev.asfakul.yumeiro.online.download.PrivateDownloads.hide(context, d.id)
                    }
                    if (!ok) AppMessages.error(context, if (d.hidden) "Couldn't move it back (not enough space?)" else "Couldn't hide it (not enough space?)")
                    else AppMessages.success(context, if (d.hidden) tr(R.string.back_in_downloads, "Back in Downloads") else tr(R.string.moved_to_private, "Moved to Private"))
                }
            }, modifier = Modifier.testTag(if (d.hidden) "download_unhide" else "download_hide")) {
                Icon(if (d.hidden) Icons.Default.Visibility else Icons.Default.VisibilityOff, if (d.hidden) tr(R.string.unhide_back_to_downloads, "Unhide (back to Downloads)") else tr(R.string.hide_in_private, "Hide in Private"), tint = TextTertiary)
            }
            OnlineDownloads.Status.RUNNING, OnlineDownloads.Status.QUEUED -> IconButton(onClick = { OnlineDownloads.pause(context, d.id) }) { Icon(Icons.Default.Pause, stringResource(R.string.pause), tint = TextPrimary) }
            OnlineDownloads.Status.PAUSED -> IconButton(onClick = { OnlineDownloads.start(context, d.id) }) { Icon(Icons.Default.Download, stringResource(R.string.widget_resume), tint = TextPrimary) }
            OnlineDownloads.Status.FAILED -> IconButton(onClick = { OnlineDownloads.start(context, d.id) }) { Icon(Icons.Default.Refresh, stringResource(R.string.retry), tint = TextPrimary) }
        }
        // Issue #91: a file saved from a website has no title page; "Add to a title" makes it an episode of one.
        if (done && d.titleUrl.isBlank()) IconButton(onClick = { adding = true }, modifier = Modifier.testTag("download_add_to_title")) {
            Icon(Icons.Default.VideoLibrary, tr(R.string.add_to_a_title_dots, "Add to a title…"), tint = TextTertiary)
        }
        IconButton(onClick = {
            OnlineDownloads.setKeep(context, d.id, !d.keep)
            AppMessages.success(context, if (!d.keep) tr(R.string.permanent_kept_forever, "Permanent: kept forever") else tr(R.string.offline_the_auto_delete_timer_applies, "Offline: the auto-delete timer applies"))
        }, modifier = Modifier.testTag("library_download_keep")) {
            Icon(if (d.keep) Icons.Default.PushPin else Icons.Outlined.PushPin, if (d.keep) tr(R.string.permanent_tap_to_make_offline, "Permanent (tap to make offline)") else tr(R.string.offline_tap_to_keep_forever, "Offline (tap to keep forever)"), tint = if (d.keep) SpotifyGreen else TextTertiary)
        }
        IconButton(onClick = { OnlineDownloads.delete(context, d.id) }) { Icon(Icons.Default.Delete, stringResource(R.string.delete), tint = TextTertiary) }
    }
    if (adding) {
        // Linked by its file (D36: nothing moves). A download in a title is kept: the auto-delete timer would break it.
        val file = remember(d.id) { if (d.fileName.isNotBlank()) android.net.Uri.fromFile(OnlineDownloads.fileOf(context, d)).toString() else d.publicUri }
        if (file == null) LaunchedEffect(Unit) { adding = false; AppMessages.error(context, tr(R.string.this_file_was_moved_or_deleted, "This file was moved or deleted.")) }
        else dev.asfakul.yumeiro.ui.screens.library.AddToTitleSheet(
            files = listOf(dev.asfakul.yumeiro.library.LocalLibrary.Linked("download:${d.id}", file, listOfNotNull(d.title, d.episodeLabel).joinToString(" · "))),
            suggestedName = d.folder.ifBlank { d.title },
            onDismiss = { adding = false },
            onAdded = { if (!d.keep) OnlineDownloads.setKeep(context, d.id, true) },
        )
    }
}

@Composable
private fun RemoveReadingDialog(r: SavedReading, onDismiss: () -> Unit, onRemove: () -> Unit) {
    dev.asfakul.yumeiro.ui.components.TsukiDialog(
        tone = dev.asfakul.yumeiro.ui.components.DialogTone.DANGER,
        onDismissRequest = onDismiss,
        title = { Text(r.title, color = TextPrimary) },
        text = { Text(tr(R.string.rd_remove_ask, "Remove the %1\$d saved chapters from this device?", r.chapters), color = TextSecondary) },
        confirmButton = { TextButton(onClick = onRemove, modifier = Modifier.testTag("confirm_delete")) {
            Text(stringResource(R.string.remove), color = androidx.compose.material3.MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel), color = TextSecondary) } },
    )
}

@Composable
private fun DownloadFilterSheet(filter: DownloadFilter, total: Int, split: DownloadGroups.Split, onPick: (DownloadFilter) -> Unit, onDismiss: () -> Unit) {
    dev.asfakul.yumeiro.ui.components.FilterSheet(
        onDismiss = onDismiss, onReset = if (filter != DownloadFilter.ALL) ({ onPick(DownloadFilter.ALL) }) else null, resultCount = null, tag = "downloads_filter_sheet",
    ) {
        dev.asfakul.yumeiro.ui.components.FilterGroup(tr(R.string.show, "Show"), "downloads_filter_group") {
            DownloadFilter.entries.forEach { f ->
                val n = when (f) { DownloadFilter.ALL -> total; DownloadFilter.OFFLINE -> split.offlineCount; DownloadFilter.PERMANENT -> split.permanentCount; DownloadFilter.ACTIVE -> split.active.size }
                dev.asfakul.yumeiro.ui.components.FilterPill("${f.label} $n", filter == f, { onPick(f) }, testTag = "downloads_filter_${f.name.lowercase()}")
            }
        }
    }
}

/** A found file: a song to the music player (Offline gallery), anything else to the video player. */
private fun openDownload(d: OnlineDownloads.Item, uri: String, onPlayVideo: (VideoItem) -> Unit, playSong: ((dev.asfakul.yumeiro.data.model.AudioTrack) -> Unit)?) {
    val song = dev.asfakul.yumeiro.online.download.OfflineKinds.of(d) == dev.asfakul.yumeiro.online.download.OfflineKinds.Kind.SONG
    if (playSong != null && song) playSong(dev.asfakul.yumeiro.online.download.OfflineKinds.track(d, uri))
    else onPlayVideo(VideoItem(id = "download:${d.id}", title = listOfNotNull(d.title, d.episodeLabel).joinToString(" · "), durationMs = 0L, uri = uri, resolution = d.quality.orEmpty(), folderName = d.folder.ifBlank { tr(R.string.downloads, "Downloads") }, sizeBytes = d.bytes))
}

/** G8 D8 (R17): finding the file (mkdirs + exists) ran on the main thread on every tap. */
internal suspend fun playDownload(
    context: android.content.Context,
    d: OnlineDownloads.Item,
    onPlayVideo: (VideoItem) -> Unit,
    playSong: ((dev.asfakul.yumeiro.data.model.AudioTrack) -> Unit)? = null,
) {
    var sidecars = emptyList<dev.asfakul.yumeiro.stream.StreamSubtitle>()
    var skips = emptyList<dev.asfakul.yumeiro.online.anime.AniSkip.Segment>()
    val uri = withContext(Dispatchers.IO) {
        val f = if (d.fileName.isNotBlank()) OnlineDownloads.fileOf(context, d) else null
        when {
            f != null && f.exists() -> android.net.Uri.fromFile(f).toString().also {
                // OL-5: subtitles saved with the download play with it, offline.
                // r37 item 22: always (every download keeps its subtitles), and its intro / outro times.
                sidecars = subtitleSidecars(f)
                skips = dev.asfakul.yumeiro.online.download.OfflineSkips.read(f).orEmpty()
            }
            // r46 Q2: a Permanent copy in the gallery keeps the subtitles and skip times left in the app folder.
            d.publicUri != null -> d.publicUri.also {
                if (f != null) { sidecars = subtitleSidecars(f); skips = dev.asfakul.yumeiro.online.download.OfflineSkips.read(f).orEmpty() }
            }
            else -> null
        }
    }
    if (uri != null && sidecars.isNotEmpty()) dev.asfakul.yumeiro.stream.StreamRepository.register(
        dev.asfakul.yumeiro.stream.StreamRequest(url = uri, title = listOfNotNull(d.title, d.episodeLabel).joinToString(" · "), subtitles = sidecars))
    if (uri != null) dev.asfakul.yumeiro.online.anime.AnimeSync.useOffline(dev.asfakul.yumeiro.online.download.OfflineSkips.keyOf("download:${d.id}"), skips)
    if (uri != null) openDownload(d, uri, onPlayVideo, playSong)
    else AppMessages.error(context, tr(R.string.this_file_was_moved_or_deleted, "This file was moved or deleted."))
}

/** OL-5: subtitle files saved next to [video] ("Ep 1.English.vtt"), for the player. Call off the main thread. */
internal fun subtitleSidecars(video: java.io.File): List<dev.asfakul.yumeiro.stream.StreamSubtitle> {
    val T = dev.asfakul.yumeiro.online.download.DownloadTracks
    val names = video.parentFile?.list()?.toList().orEmpty()
    return T.sidecarsOf(video.name, names).map { (name, label) ->
        val f = java.io.File(video.parentFile, name)
        // r37 item 22: the label's language, so the player names it and picks English first.
        dev.asfakul.yumeiro.stream.StreamSubtitle(url = android.net.Uri.fromFile(f).toString(), label = label, language = T.languageOf(label), mimeType = T.subtitleMime(name))
    }
}

private fun deleteLine(d: OnlineDownloads.Item, days: Int): String? {
    val left = DownloadGroups.daysLeft(d, days, System.currentTimeMillis()) ?: return null
    return if (left <= 1) "deletes within a day" else "deletes in $left days"
}

@Composable
internal fun DownloadFolderRow(f: DownloadGroups.Folder, days: Int, expanded: Boolean, onToggle: () -> Unit) {
    val context = LocalContext.current
    val list = f.items
    val allKept = list.isNotEmpty() && list.all { it.keep }
    val soonest = list.mapNotNull { DownloadGroups.daysLeft(it, days, System.currentTimeMillis()) }.minOrNull()
    var confirm by remember { mutableStateOf(false) }
    val realFolder = list.firstOrNull()?.folder.orEmpty()
    Row(
        Modifier.fillMaxWidth().clip(yuRound(14)).background(DarkSurfaceContainer).clickable(onClick = onToggle).padding(10.dp).testTag("library_download_folder"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(54.dp).aspectRatio(2f / 3f).clip(yuRound(8))) {
            PosterImage(list.firstOrNull { it.posterUrl != null }?.posterUrl, list.firstOrNull()?.posterHeaders.orEmpty(), Modifier.fillMaxSize())
            Icon(Icons.Default.Folder, null, tint = Color.White, modifier = Modifier.align(Alignment.BottomEnd).padding(3.dp).size(16.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(f.name, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val line = listOfNotNull(
                "${list.size} ${if (list.size == 1) "item" else "items"}", DownloadPrompt.sizeText(f.bytes).ifBlank { null },
                soonest?.let { if (it <= 1) "next deletes within a day" else "next deletes in $it days" },
            ).joinToString(" · ")
            Text(line, color = TextTertiary, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (realFolder.isNotBlank()) IconButton(onClick = {
            OnlineDownloads.setKeepFolder(context, realFolder, !allKept)
            AppMessages.success(context, if (!allKept) "${f.name}: moved to Permanent" else "${f.name}: moved to Offline")
        }, modifier = Modifier.testTag("library_folder_keep")) {
            Icon(if (allKept) Icons.Default.PushPin else Icons.Outlined.PushPin, if (allKept) tr(R.string.permanent_tap_to_make_offline, "Permanent (tap to make offline)") else tr(R.string.keep_whole_folder_forever, "Keep whole folder forever"), tint = if (allKept) SpotifyGreen else TextTertiary)
        }
        IconButton(onClick = { confirm = true }) { Icon(Icons.Default.Delete, stringResource(R.string.delete_folder), tint = TextTertiary) }
        Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, if (expanded) tr(R.string.collapse, "Collapse") else tr(R.string.expand, "Expand"), tint = TextSecondary)
    }
    if (confirm) TsukiDialog(
        tone = dev.asfakul.yumeiro.ui.components.DialogTone.DANGER,
        onDismissRequest = { confirm = false },
        title = { Text(if (list.size == 1) tr(R.string.l_delete_one_download, "Delete 1 download?") else tr(R.string.l_delete_downloads, "Delete %1\$d downloads?", list.size)) },
        text = { Text(stringResource(R.string.these_files_will_be_removed_from, f.name)) },
        confirmButton = { TextButton(onClick = { confirm = false; list.forEach { OnlineDownloads.delete(context, it.id) } }) { Text(stringResource(R.string.delete)) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Item 85: what a waiting download is waiting for (pure; R85DownloaderTest). */
internal fun queuedLine(d: OnlineDownloads.Item, active: Int, parallel: Int, online: Boolean): String {
    val saved = DownloadPrompt.sizeText(d.bytes).ifBlank { "0 MB" }
    return when {
        d.stage == DownloadWorker.STAGE_RETRY -> tr(R.string.download_retrying_r85, "Connection lost · trying again · %1\$s saved", saved)
        !online -> tr(R.string.download_waiting_network_r85, "Waiting for the network · %1\$s saved", saved)
        active >= parallel -> tr(R.string.waiting_for_a_free_slot, "Waiting for a free slot…")
        else -> tr(R.string.download_starting_r85, "Starting…")
    }
}
