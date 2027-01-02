/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.library

import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.ui.components.tabSwipe
import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.ui.components.TsukiDialog
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.OnAccent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.data.model.AudioTrack
import dev.asfakul.yumeiro.data.model.Playlist
import dev.asfakul.yumeiro.data.model.StorageStats
import dev.asfakul.yumeiro.ui.components.EmptyMediaView
import dev.asfakul.yumeiro.ui.components.TrackItemRow
import dev.asfakul.yumeiro.ui.components.formatDuration
import dev.asfakul.yumeiro.ui.components.formatFileSize
import dev.asfakul.yumeiro.ui.theme.DarkOutline
import dev.asfakul.yumeiro.ui.theme.DarkOutlineVariant
import dev.asfakul.yumeiro.ui.theme.DarkSurface
import dev.asfakul.yumeiro.ui.theme.DarkSurfaceContainerHigh
import dev.asfakul.yumeiro.ui.theme.DarkSurfaceVariant
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.SpotifyGreenBright
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import dev.asfakul.yumeiro.ui.theme.yuRound

@Composable
fun LibraryScreen(
    stats: StorageStats,
    playlists: List<Playlist>,
    allTracks: List<AudioTrack>,
    recentlyPlayed: List<AudioTrack>,
    mostPlayed: List<AudioTrack>,
    currentPlayingTrack: AudioTrack?,
    onCreatePlaylist: (String) -> Unit,
    onRenamePlaylist: (String, String) -> Unit,
    onDeletePlaylist: (String) -> Unit,
    onRemoveTrackFromPlaylist: (String, String) -> Unit,
    onReorderPlaylist: (String, Int, Int) -> Unit,
    onTrackClick: (AudioTrack, List<AudioTrack>) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onNavigateToMusic: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToEqualizer: () -> Unit = {},
    onTrackOptionsClick: (AudioTrack) -> Unit,
    huesCount: Int = 0,
    onRescanClick: () -> Unit = {},
    modifier: Modifier = Modifier,
    onOpenVideos: () -> Unit = {},
    onOpenReading: () -> Unit = {},
    onOpenHistory: () -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    onOpenDownloadedTitle: (api: String, titleUrl: String, title: String) -> Unit = { _, _, _ -> },
    onOpenTogether: () -> Unit = {},
    onOpenLocalTitles: (() -> Unit)? = null,
    onOpenLocalTitle: ((String) -> Unit)? = null, // Q7 (issue #97): a title from the My titles row
    onOpenTracking: () -> Unit = {},
    onOpenTrackedTitle: ((dev.asfakul.yumeiro.tracking.TrackerLists.Entry) -> Unit)? = null,
    onConnectTracker: () -> Unit = {},
    onOpenStats: (() -> Unit)? = null,
    onOpenOnlineTitle: (dev.asfakul.yumeiro.online.OnlineItem) -> Unit = {},
    onReadShelf: (dev.asfakul.yumeiro.sources.manga.MangaLibrary.Entry) -> Unit = {},
    onOpenManga: (dev.asfakul.yumeiro.sources.manga.MangaItem) -> Unit = {},
    onOpenNovel: (dev.asfakul.yumeiro.sources.novel.NovelItem) -> Unit = {},
    outsideFavorites: List<AudioTrack> = emptyList(),
    /** r50 item 25: playlist songs outside the library (YouTube Music, Telegram), so playlists list and play them. */
    playlistOutside: List<AudioTrack> = emptyList(),
    /** r50 item 48: liked device videos, shown with the favourite titles in the Video tab's Liked row. */
    likedVideos: List<dev.asfakul.yumeiro.data.model.VideoItem> = emptyList(),
    onPlayVideo: (dev.asfakul.yumeiro.data.model.VideoItem, List<dev.asfakul.yumeiro.data.model.VideoItem>) -> Unit = { _, _ -> },
) {
    var selectedPlaylistId by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) } // kept across rotation
    var songDetails by remember { mutableStateOf<Pair<AudioTrack, List<AudioTrack>>?>(null) }
    songDetails?.let { (track, queue) ->
        dev.asfakul.yumeiro.ui.components.SongDetailsDialog(
            track = track,
            onPlay = { songDetails = null; onTrackClick(track, queue) },
            onDismiss = { songDetails = null },
        )
    }
    var showCreateDialog by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }

    var playlistToRename by remember { mutableStateOf<Playlist?>(null) }
    var renameText by remember { mutableStateOf("") }

    var playlistToDelete by remember { mutableStateOf<Playlist?>(null) }

    val trackMap = remember(allTracks, outsideFavorites, playlistOutside) { libraryTrackMap(allTracks, outsideFavorites, playlistOutside) }
    // r50 item 25: playlists downloaded from YouTube Music (kept by DownloadedPlaylists), with their songs on the device.
    val libCtx = androidx.compose.ui.platform.LocalContext.current
    val savedSongs by remember {
        dev.asfakul.yumeiro.online.download.OnlineDownloads.items
            .map { dev.asfakul.yumeiro.online.download.OnlineDownloads.savedSongs(it) }
            .distinctUntilChanged()
    }.collectAsState(initial = emptyList())
    val dlPlaylistEntries by dev.asfakul.yumeiro.youtube.music.DownloadedPlaylists.all.collectAsState()
    androidx.compose.runtime.LaunchedEffect(Unit) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            dev.asfakul.yumeiro.online.download.OnlineDownloads.ensureLoaded(libCtx)
            dev.asfakul.yumeiro.youtube.music.DownloadedPlaylists.load(libCtx)
        }
    }
    val downloadedPlaylists = remember(savedSongs, dlPlaylistEntries) {
        val byId = savedSongs
            .mapNotNull { d -> d.ytId?.let { it to dev.asfakul.yumeiro.youtube.YouTubePlayback.toTrack(dev.asfakul.yumeiro.ui.screens.youtube.ymSavedSong(d)) } }.toMap()
        libraryDownloadedPlaylists(dlPlaylistEntries, byId)
    }
    val selectedPlaylist = playlists.firstOrNull { it.id == selectedPlaylistId }
    val listenedMs by dev.asfakul.yumeiro.player.ListeningTime.total.collectAsState()
    // r31 §8 (F1): the shelves read the saved shows and books (loaded off the main thread).
    val shelfContext = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.runtime.LaunchedEffect(Unit) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { dev.asfakul.yumeiro.online.OnlineBookmarks.ensureLoaded(shelfContext) }
            runCatching { dev.asfakul.yumeiro.sources.manga.MangaLibrary.load(shelfContext) }
            runCatching { dev.asfakul.yumeiro.sources.novel.NovelLibrary.ensureLoaded(shelfContext) }
        }
    }
    val shelfBookmarks by dev.asfakul.yumeiro.online.OnlineBookmarks.items.collectAsState()
    val shelfManga by dev.asfakul.yumeiro.sources.manga.MangaLibrary.entries.collectAsState()
    val shelfNovels by dev.asfakul.yumeiro.sources.novel.NovelLibrary.entries.collectAsState()
    // r37 item 7: Library categories (per profile); item 5: manga / novels live on Reading, not here.
    val catProfile by dev.asfakul.yumeiro.profiles.Profiles.currentFlow.collectAsState()
    androidx.compose.runtime.LaunchedEffect(catProfile) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { dev.asfakul.yumeiro.library.LibraryCategories.Store.ensureLoaded(shelfContext, dev.asfakul.yumeiro.library.LibraryCategories.Domain.VIDEO) } }
    }
    val catData by dev.asfakul.yumeiro.library.LibraryCategories.Store.state(dev.asfakul.yumeiro.library.LibraryCategories.Domain.VIDEO).collectAsState()
    val shelfSavedAll = remember(shelfBookmarks, catData) { LibraryShelves.saved(shelfBookmarks, catData) }
    var catSelected by androidx.compose.runtime.saveable.rememberSaveable(catProfile) { mutableStateOf<String?>(null) }
    androidx.compose.runtime.LaunchedEffect(catData, catSelected) {
        if (catSelected != null && catData.tabFor(catSelected) != catSelected) catSelected = null
    }
    var catEditing by remember { mutableStateOf(false) }
    var catPicking by remember { mutableStateOf<dev.asfakul.yumeiro.online.OnlineBookmarks.Bookmark?>(null) }
    // #62: finished downloads (never the private vault) as a Downloaded shelf.
    androidx.compose.runtime.LaunchedEffect(Unit) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { dev.asfakul.yumeiro.online.download.OnlineDownloads.ensureLoaded(shelfContext) } }
    }
    val shelfDownloads by dev.asfakul.yumeiro.online.download.PrivateDownloads.visibleState()
    val shelfDownloadedAll = remember(shelfDownloads) { LibraryShelves.downloadedAll(shelfDownloads) }
    val shelfUnified = remember(shelfSavedAll, shelfDownloadedAll) { LibraryShelves.unified(shelfSavedAll, shelfDownloadedAll) }
    val shelfDownloadedBy = remember(shelfDownloadedAll) { shelfDownloadedAll.associate { it.key to it.episodes } }

    // Dialog: Create Playlist
    if (showCreateDialog) {
        TsukiDialog(
            onDismissRequest = {
                showCreateDialog = false
                newPlaylistName = ""
            },
            title = {
                Text(
                    text = stringResource(R.string.new_playlist),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
            },
            text = {
                Column {
                    Text(
                        text = stringResource(R.string.name_your_playlist),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = newPlaylistName,
                        onValueChange = { newPlaylistName = it },
                        singleLine = true,
                        placeholder = { Text(stringResource(R.string.e_g_focus_chill), color = TextTertiary) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = SpotifyGreen,
                            unfocusedBorderColor = DarkOutline,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("create_playlist_input")
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (newPlaylistName.isNotBlank()) {
                            onCreatePlaylist(newPlaylistName.trim())
                            showCreateDialog = false
                            newPlaylistName = ""
                        }
                    },
                    modifier = Modifier.testTag("create_playlist_confirm")
                ) {
                    Text(stringResource(R.string.create), color = SpotifyGreen, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showCreateDialog = false
                    newPlaylistName = ""
                }) {
                    Text(stringResource(R.string.cancel), color = TextSecondary)
                }
            },
            containerColor = DarkSurfaceContainerHigh
        )
    }

    // Dialog: Rename Playlist
    playlistToRename?.let { pl ->
        TsukiDialog(
            onDismissRequest = { playlistToRename = null },
            title = {
                Text(
                    text = stringResource(R.string.rename_playlist),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
            },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = SpotifyGreen,
                        unfocusedBorderColor = DarkOutline,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (renameText.isNotBlank()) {
                            onRenamePlaylist(pl.id, renameText.trim())
                            playlistToRename = null
                        }
                    }
                ) {
                    Text(stringResource(R.string.save), color = SpotifyGreen, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { playlistToRename = null }) {
                    Text(stringResource(R.string.cancel), color = TextSecondary)
                }
            },
            containerColor = DarkSurfaceContainerHigh
        )
    }

    // Dialog: Delete Playlist
    playlistToDelete?.let { pl ->
        TsukiDialog(
            tone = dev.asfakul.yumeiro.ui.components.DialogTone.DANGER,
            onDismissRequest = { playlistToDelete = null },
            title = {
                Text(
                    text = stringResource(R.string.delete_playlist),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.are_you_sure_you_want_to, pl.name),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeletePlaylist(pl.id)
                        if (selectedPlaylistId == pl.id) {
                            selectedPlaylistId = null
                        }
                        playlistToDelete = null
                    }
                ) {
                    Text(stringResource(R.string.delete), color = dev.asfakul.yumeiro.ui.theme.DangerTone, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { playlistToDelete = null }) {
                    Text(stringResource(R.string.cancel), color = TextSecondary)
                }
            },
            containerColor = DarkSurfaceContainerHigh
        )
    }

    // r31 corrections item 4: the tools moved from the page into the Tools sheet (top-bar Tools icon).
    var toolsOpen by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        val seen = LibraryTools.asks.value
        LibraryTools.asks.collect { n -> if (n != seen) toolsOpen = true }
    }
    if (catEditing) CategoryEditSheet(dev.asfakul.yumeiro.library.LibraryCategories.Domain.VIDEO) { catEditing = false }
    catPicking?.let { b ->
        CategoryPickSheet(
            dev.asfakul.yumeiro.library.LibraryCategories.Domain.VIDEO, b.name, dev.asfakul.yumeiro.library.LibraryCategories.videoIds(catData, b),
            onDismiss = { catPicking = null },
            onRemove = {
                dev.asfakul.yumeiro.online.OnlineBookmarks.remove(shelfContext, b.api, b.url)
                dev.asfakul.yumeiro.library.LibraryCategories.Store.update(shelfContext, dev.asfakul.yumeiro.library.LibraryCategories.Domain.VIDEO) { it.assign(b.key, emptySet()) }
            },
        ) { picked -> dev.asfakul.yumeiro.library.LibraryCategories.Store.applyVideo(shelfContext, b, picked) }
    }
    if (toolsOpen) LibraryToolsSheet(
        libraryShortcuts(
            scanning = stats.isScanning, onVideos = onOpenVideos, onReading = onOpenReading, onEqualizer = onNavigateToEqualizer,
            onNewPlaylist = { showCreateDialog = true }, onRescan = onRescanClick, onHistory = onOpenHistory,
            onDownloads = onOpenDownloads, onTogether = onOpenTogether, onTracking = onOpenTracking, onActivity = onOpenStats, onLocalTitles = onOpenLocalTitles,
        ),
        onDismiss = { toolsOpen = false },
    )
    if (selectedPlaylist != null) {
        // Detailed Playlist View
        BackHandler { selectedPlaylistId = null }

        val playlistTracks = remember(selectedPlaylist.trackIds, trackMap) { selectedPlaylist.trackIds.mapNotNull { trackMap[it] } }
        // 22-Dec item 60-D: "Hide in this playlist" keeps a song listed (dimmed) but out of this playlist's play queue.
        val hideCtx = androidx.compose.ui.platform.LocalContext.current
        val feedback by dev.asfakul.yumeiro.intel.Interest.state.collectAsState()
        val plKey = "pl#" + selectedPlaylist.id
        val playable = remember(playlistTracks, feedback) { playlistTracks.filterNot { feedback.hiddenInPlaylist(plKey, it.id) } }

        LazyColumn(state = dev.asfakul.yumeiro.ui.components.ScrollMemory.list("library_main"), 
            modifier = modifier
                .fillMaxSize()
                .testTag("playlist_detail_view"),
            contentPadding = dev.asfakul.yumeiro.ui.components.dockPadding(PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp)),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { selectedPlaylistId = null },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.back_to_library),
                            tint = TextPrimary
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = selectedPlaylist.name,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                        Text(
                            text = stringResource(R.string.songs, playlistTracks.size),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }

                    // Rename
                    IconButton(
                        onClick = {
                            playlistToRename = selectedPlaylist
                            renameText = selectedPlaylist.name
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = stringResource(R.string.rename_playlist),
                            tint = TextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    // Delete
                    IconButton(
                        onClick = { playlistToDelete = selectedPlaylist },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = stringResource(R.string.delete_playlist_2),
                            tint = dev.asfakul.yumeiro.ui.theme.DangerTone,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Play & Shuffle buttons
            if (playlistTracks.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                playable.firstOrNull()?.let { onTrackClick(it, playable) }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen),
                            shape = yuRound(20),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(imageVector = Icons.Default.PlayArrow, contentDescription = null, tint = OnAccent)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.play_all), color = OnAccent, fontWeight = FontWeight.Bold)
                        }

                        Button(
                            onClick = {
                                if (playable.isNotEmpty()) {
                                    val shuffled = playable.shuffled()
                                    onTrackClick(shuffled.first(), shuffled)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = DarkSurfaceVariant),
                            shape = yuRound(20),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(imageVector = Icons.Default.Shuffle, contentDescription = null, tint = SpotifyGreen)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.shuffle), color = TextPrimary, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Playlist track items with reorder (Move Up / Down) & Remove buttons
            if (playlistTracks.isEmpty()) {
                item {
                    EmptyMediaView(
                        title = tr(R.string.playlist_is_empty, "Playlist is empty"),
                        subtitle = tr(R.string.in_music_tap_on_any_song, "In Music, tap ⋮ on any song and choose Add to playlist."),
                        buttonText = tr(R.string.browse_music, "Browse music"),
                        onButtonClick = onNavigateToMusic
                    )
                }
            } else {
                itemsIndexed(playlistTracks, key = { i, t -> "${t.id}_$i" }) { index, track ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(yuRound(10)),
                        color = if (currentPlayingTrack?.id == track.id) SpotifyGreen.copy(alpha = 0.15f) else GlassFill
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onTrackClick(track, if (track in playable) playable else listOf(track) + playable) }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${index + 1}",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextTertiary,
                                modifier = Modifier.width(22.dp)
                            )

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = track.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (currentPlayingTrack?.id == track.id) SpotifyGreenBright else TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = track.artist,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            val hidden = feedback.hiddenInPlaylist(plKey, track.id)
                            IconButton(
                                onClick = {
                                    val before = dev.asfakul.yumeiro.intel.Interest.setPlaylistHidden(hideCtx, plKey, track.id, !hidden)
                                    if (!hidden) dev.asfakul.yumeiro.ui.components.AppMessages.undo(hideCtx, tr(R.string.fb_hidden_in_playlist, "Hidden in this playlist"), tr(R.string.hx_undo, "Undo")) {
                                        dev.asfakul.yumeiro.intel.Interest.restore(hideCtx, before)
                                    }
                                },
                                modifier = Modifier.size(30.dp).testTag("playlist_hide_$index"),
                            ) {
                                Icon(
                                    imageVector = if (hidden) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = if (hidden) tr(R.string.fb_show_in_playlist, "Show in this playlist") else tr(R.string.fb_hide_in_playlist, "Hide in this playlist"),
                                    tint = if (hidden) TextTertiary else TextSecondary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            // Move Up
                            if (index > 0) {
                                IconButton(
                                    onClick = { onReorderPlaylist(selectedPlaylist.id, index, index - 1) },
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.KeyboardArrowUp,
                                        contentDescription = stringResource(R.string.move_up),
                                        tint = TextSecondary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }

                            // Move Down
                            if (index < playlistTracks.size - 1) {
                                IconButton(
                                    onClick = { onReorderPlaylist(selectedPlaylist.id, index, index + 1) },
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.KeyboardArrowDown,
                                        contentDescription = stringResource(R.string.move_down),
                                        tint = TextSecondary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }

                            // Remove from playlist
                            IconButton(
                                onClick = { onRemoveTrackFromPlaylist(selectedPlaylist.id, track.id) },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.RemoveCircleOutline,
                                    contentDescription = stringResource(R.string.remove_from_playlist),
                                    tint = TextTertiary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    } else {
        // r36 B4 (#62): the Library splits into Video and Music, the same sliding tabs as Reading's Manga / Novels.
        var libTab by androidx.compose.runtime.saveable.rememberSaveable(catProfile) { mutableStateOf(LibraryTab.VIDEO) }
        // r53 item 22: the Video tab's search over the saved / downloaded titles (same rule as Reading's shelves).
        val videoQuery = androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
        val history = dev.asfakul.yumeiro.online.OnlineHistory
        val progressVersion by history.version.collectAsState()
        val recent by history.entries.collectAsState()
        val pending by androidx.compose.runtime.produceState(emptyMap<String, Int>(), shelfUnified, progressVersion) {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { history.pendingByTitle(shelfUnified) }
        }
        remember(catProfile) { MyListOrderPrefs.init(shelfContext); true }
        val order by MyListOrderPrefs.choice.collectAsState()
        val ordered by androidx.compose.runtime.produceState(shelfUnified, shelfUnified, recent, pending, order) {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                val watched = recent.groupBy { it.key }.mapValues { it.value.maxOf { row -> row.updatedAt } }
                if (order.sort == MyListOrder.Sort.NEW_EPISODES) {
                    val sorted = shelfUnified.sortedBy { pending[it.key] ?: 0 }
                    if (order.descending) sorted.reversed() else sorted
                } else MyListOrder.apply(shelfUnified, "", null, false, order.sort, order.descending, watched, emptyMap())
            }
        }
        val shelfShown = remember(ordered, videoQuery.value) { LibrarySearch.filter(ordered, videoQuery.value) { it.name } }
        val layoutSpec = rememberShelfLayout(ShelfLayout.Page.LIBRARY)
        Column(modifier.fillMaxSize().testTag("library_screen_root")) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    dev.asfakul.yumeiro.ui.components.SegmentedTabs(
                        labels = LibraryTab.entries.map { if (it == LibraryTab.VIDEO) tr(R.string.video, "Video") else tr(R.string.music, "Music") },
                        selected = libTab.ordinal, onSelect = { libTab = (LibraryTab.entries.getOrNull(it) ?: LibraryTab.VIDEO) }, tagFor = { "library_tab_${(LibraryTab.entries.getOrNull(it) ?: LibraryTab.VIDEO).tag}" },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp), containerTag = "library_tabs",
                    )
                }
                // The layout sheet is for the poster shelves (Video tab), the same sheet as Reading's.
                androidx.compose.animation.AnimatedVisibility(libTab == LibraryTab.VIDEO) {
                    ShelfLayoutButton(ShelfLayout.Page.LIBRARY, Modifier.padding(end = 8.dp))
                }
            }
            dev.asfakul.yumeiro.ui.components.TabSwap(
                libTab, { it.ordinal },
                Modifier.fillMaxSize().tabSwipe(libTab.ordinal, LibraryTab.entries.size, { libTab = (LibraryTab.entries.getOrNull(it) ?: LibraryTab.VIDEO) }),
                label = "library_tab_swap",
            ) { t ->
                androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
                    val available = maxWidth - 32.dp
                    if (t == LibraryTab.VIDEO) LazyColumn(
                        state = dev.asfakul.yumeiro.ui.components.ScrollMemory.list("library_video"),
                        modifier = Modifier.fillMaxSize().categorySwipe(catData, catSelected) { catSelected = it }.testTag("library_video"),
                        contentPadding = dev.asfakul.yumeiro.ui.components.dockPadding(PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 140.dp)),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        shelfSearch(shelfUnified.size, shelfUnified.size, shelfShown.size, videoQuery, "library_video")
                        item("video_sort") {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                MyListOrder.Sort.entries.forEach { sort ->
                                    item(key = sort.tag) {
                                        val label = when (sort) {
                                            MyListOrder.Sort.ADDED -> R.string.lib_sort_added
                                            MyListOrder.Sort.TITLE -> R.string.lib_sort_title
                                            MyListOrder.Sort.WATCHED -> R.string.lib_sort_watched
                                            MyListOrder.Sort.NEW_EPISODES -> R.string.plus_pending
                                        }
                                        androidx.compose.material3.FilterChip(selected = order.sort == sort, onClick = {
                                            MyListOrderPrefs.set(shelfContext, if (sort == order.sort) order.copy(descending = !order.descending)
                                                else MyListOrderPrefs.Choice(sort, MyListOrder.defaultDescending(sort)))
                                        }, label = { Text(stringResource(label) + if (sort != order.sort) "" else if (order.descending) " ↓" else " ↑") })
                                    }
                                }
                            }
                        }
                        // While searching only the matching titles show (no liked videos / own titles rows).
                        val extras = LibrarySearch.words(videoQuery.value).isEmpty() && catData.tabFor(catSelected) == null
                        // r50 item 48 (owner: "Library must show all liked items"): favourite titles and liked videos.
                        // It belongs to the All tab: a picked category (Dropped, Planning…) shows only that category.
                        // 22-Dec item 13: the tracking lists first, right on the Library (no trip through Tools).
                        if (extras) item("unified_shelf") {
                            if (shelfContext.getSharedPreferences("plus_media", 0).getBoolean("shelf", true))
                                UnifiedShelf(recent, onReadShelf, onOpenOnlineTitle)
                        }
                        if (extras && onOpenTrackedTitle != null) trackingSection(onOpenTrackedTitle, onOpenTracking, onConnectTracker)
                        if (extras) likedVideoSection(likedVideos, onPlayVideo, onOpenTitle = { onOpenOnlineTitle(it) })
                        // Q7 (issue #97): the person's own titles sit in the Library itself (All tab), not only in Tools.
                        if (extras && onOpenLocalTitle != null && onOpenLocalTitles != null) myTitlesSection(onOpenLocalTitle, onOpenLocalTitles)
                        // r39 item 37: one list. Downloaded titles sit with the saved ones (marked, and they open their
                        // normal page, offline too); the Downloaded shelf is gone.
                        videoCategorySection(
                            catData, shelfShown, catSelected, { catSelected = it }, { catEditing = true },
                            onOpenTitle = { onOpenOnlineTitle(it.toItem()) }, onSetCategories = { catPicking = it },
                            spec = layoutSpec, available = available, downloadedBy = shelfDownloadedBy, pending = pending,
                        )
                        if (shelfSavedAll.isEmpty() && shelfDownloadedAll.isEmpty()) item(key = "video_empty") {
                            Column(Modifier.fillMaxWidth().clip(yuRound(20)).background(GlassFill).padding(18.dp).testTag("library_video_empty")) {
                                Text(tr(R.string.nothing_on_your_shelf_yet, "Nothing on your shelf yet"), color = TextPrimary, fontWeight = FontWeight.Bold)
                                Text(tr(R.string.library_video_empty_hint2, "Save a title or download an episode, and it shows here."), color = TextSecondary, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                            }
                        }
                    } else LazyColumn(
                        state = dev.asfakul.yumeiro.ui.components.ScrollMemory.list("library"),
                        modifier = Modifier.fillMaxSize().testTag("library_music"),
                        contentPadding = dev.asfakul.yumeiro.ui.components.dockPadding(PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 140.dp)),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        musicOverview(
                            stats = stats, playlists = playlists, allTracks = allTracks, trackMap = trackMap,
                            recentlyPlayed = recentlyPlayed, mostPlayed = mostPlayed, currentPlayingTrack = currentPlayingTrack,
                            onPlay = onTrackClick, onDetails = { track, queue -> songDetails = track to queue },
                            onOpenMusic = onNavigateToMusic, onOpenEqualizer = onNavigateToEqualizer,
                            onRescan = onRescanClick, onCreatePlaylist = { showCreateDialog = true }, onOpenPlaylist = { selectedPlaylistId = it },
                            listenedMs = listenedMs, outsideFavorites = outsideFavorites, downloadedPlaylists = downloadedPlaylists,
                        )
                    }
                }
            }
        }
    }
}

/**
 * r50 item 25: every song a playlist can hold, by id: the library's, then liked ones outside it, then other playlist
 * songs outside it (YouTube Music, Telegram). Before, only library songs were found, so an online song added to a
 * playlist never showed. Pure.
 */
internal fun libraryTrackMap(library: List<AudioTrack>, likedOutside: List<AudioTrack>, playlistOutside: List<AudioTrack>): Map<String, AudioTrack> {
    val m = LinkedHashMap<String, AudioTrack>(library.size + likedOutside.size + playlistOutside.size)
    library.forEach { m[it.id] = it }
    likedOutside.forEach { m.putIfAbsent(it.id, it) }
    playlistOutside.forEach { m.putIfAbsent(it.id, it) }
    return m
}

/** r50 item 25: the downloaded playlists that have songs on the device, newest first, songs in the playlist's order. Pure. */
internal fun libraryDownloadedPlaylists(entries: List<dev.asfakul.yumeiro.youtube.music.DownloadedPlaylists.Entry>, saved: Map<String, AudioTrack>): List<LibraryDownloadedPlaylist> =
    entries.mapNotNull { e ->
        val tracks = dev.asfakul.yumeiro.youtube.music.DownloadedPlaylists.onDevice(e, saved)
        if (tracks.isEmpty()) null else LibraryDownloadedPlaylist(e.browseId, e.title, e.thumbnail, tracks, e.ids.size)
    }

/** r36 B4: the Library's two tabs; [tag] is used in test tags. */
enum class LibraryTab(val tag: String) { VIDEO("video"), MUSIC("music") }

@Composable
fun LibraryCategoryCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    iconTint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String = ""
) {
    Surface(
        modifier = modifier
            .clip(yuRound(20))
            .clickable { onClick() }
            .testTag(testTag),
        color = GlassFill,
        border = null
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(yuRound(12))
                    .background(iconTint.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    fontSize = 11.sp
                )
            }
        }
    }
}

@Composable
fun MetricRow(
    label: String,
    value: String,
    icon: ImageVector
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = SpotifyGreen,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
        }
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = TextPrimary
        )
    }
}

private data class ResumeCard(
    val id: String, val title: String, val cover: String?, val age: String?,
    val progress: Float?, val caption: String, val time: Long, val action: String, val open: () -> Unit,
)

@Composable
internal fun UnifiedShelf(
    videos: List<dev.asfakul.yumeiro.online.OnlineHistory.Entry>,
    read: (dev.asfakul.yumeiro.sources.manga.MangaLibrary.Entry) -> Unit,
    show: (dev.asfakul.yumeiro.online.OnlineItem) -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val library = dev.asfakul.yumeiro.sources.manga.MangaLibrary
    val books by library.entries.collectAsState()
    val news = dev.asfakul.yumeiro.fork.NewsHistory
    val version by news.changes.collectAsState()
    val profile by dev.asfakul.yumeiro.profiles.Profiles.currentFlow.collectAsState()
    val adult by dev.asfakul.yumeiro.online.OnlineSettings.adult.collectAsState()
    val privateMode by dev.asfakul.yumeiro.online.OnlineSettings.adultPrivate.collectAsState()
    val today by androidx.compose.runtime.produceState(0L) {
        while (true) {
            val midnight = java.util.Calendar.getInstance().apply {
                set(java.util.Calendar.HOUR_OF_DAY, 0)
                set(java.util.Calendar.MINUTE, 0)
                set(java.util.Calendar.SECOND, 0)
                set(java.util.Calendar.MILLISECOND, 0)
            }
            value = midnight.timeInMillis
            midnight.add(java.util.Calendar.DATE, 1)
            kotlinx.coroutines.delay((midnight.timeInMillis - System.currentTimeMillis()).coerceAtLeast(1000L))
        }
    }
    val fresh by androidx.compose.runtime.produceState(emptySet<String>(), version, profile, today) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            library.load(context)
            dev.asfakul.yumeiro.online.OnlineHistory.ensureLoaded(context)
            news.read(context).entries.filter { !it.novel && android.text.format.DateUtils.isToday(it.at) }
                .mapTo(mutableSetOf()) { (if (it.anime) "v:" else "m:") + it.sourceId + "|" + it.url }
        }
    }
    val cards = remember(videos, books, fresh, adult, privateMode, read, show) {
        val watch = dev.asfakul.yumeiro.online.OnlineHistory.forFeed(videos, adult, privateMode).map { e ->
            val left = (e.durationMs - e.positionMs).coerceAtLeast(0L)
            val caption = if (e.durationMs > 0L) "Quedan ${(left + 59999) / 60000} min" else e.episodeLabel.orEmpty()
            ResumeCard("v:" + e.key, e.name, e.posterUrl, e.ageLabel, e.fraction, caption, e.updatedAt, "▶ Reanudar") {
                dev.asfakul.yumeiro.online.OnlineSession.resume(context, e, show)
            }
        }
        val reading = books.filter { !it.lastChapterUrl.isNullOrBlank() &&
            ((adult && !privateMode) || (it.ageLabel != "18+" && dev.asfakul.yumeiro.sources.SourceHub.manga(it.providerId)?.nsfw != true))
        }.map { e ->
            val count = e.pageCount.takeIf { it > 0 }
            val caption = "Pág. ${e.lastPage + 1}" + (count?.let { "/$it" } ?: "")
            ResumeCard("m:" + e.key, e.title, e.cover, e.ageLabel, count?.let { (e.lastPage + 1f) / it },
                caption, e.readAt, "Leer") { read(e) }
        }
        (watch + reading).distinctBy { it.id }.sortedWith(compareByDescending<ResumeCard> { it.id in fresh }
            .thenByDescending { it.time }).take(24)
    }
    if (cards.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Seguir viendo y leyendo", color = TextPrimary, fontWeight = FontWeight.Bold)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(cards, key = { it.id }) { card ->
                val palette = dev.asfakul.yumeiro.ui.theme.LocalMtPalette.current
                val tint by androidx.compose.runtime.produceState(palette.accent, card.cover, palette.accent) {
                    value = dev.asfakul.yumeiro.ui.theme.AmbientColor.extract(context, card.cover) ?: palette.accent
                }
                Column(Modifier.width(164.dp).clip(yuRound(16)).background(tint.copy(alpha = 0.16f)).clickable(onClick = card.open)) {
                    Box {
                        coil.compose.AsyncImage(card.cover, null, Modifier.fillMaxWidth().height(128.dp),
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                        card.age?.let {
                            Text(it, color = androidx.compose.ui.graphics.Color.White, fontSize = 12.sp,
                                modifier = Modifier.padding(8.dp).background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.76f), CircleShape)
                                    .padding(horizontal = 8.dp, vertical = 3.dp))
                        }
                        if (card.id in fresh) Box(Modifier.align(Alignment.TopEnd).padding(10.dp).size(10.dp).background(palette.accentBright, CircleShape))
                    }
                    Box(Modifier.fillMaxWidth().height(3.dp).background(GlassFill)) {
                        card.progress?.let { Box(Modifier.fillMaxWidth(it.coerceIn(0f, 1f)).height(3.dp).background(tint)) }
                    }
                    Text(card.title, Modifier.padding(10.dp, 6.dp), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, color = TextPrimary)
                    Text(card.caption, Modifier.padding(horizontal = 10.dp), maxLines = 1, fontSize = 12.sp, color = TextSecondary)
                    TextButton(onClick = card.open) { Text(card.action) }
                }
            }
        }
    }
}
