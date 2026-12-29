/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.library

import dev.asfakul.yumeiro.l10n.tr
import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.R
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import dev.asfakul.yumeiro.data.model.AudioTrack
import dev.asfakul.yumeiro.data.model.Playlist
import dev.asfakul.yumeiro.data.model.StorageStats
import dev.asfakul.yumeiro.sources.manga.MangaItem
import dev.asfakul.yumeiro.sources.manga.MangaLibrary
import dev.asfakul.yumeiro.ui.components.TrackArtwork
import dev.asfakul.yumeiro.ui.components.formatDuration
import dev.asfakul.yumeiro.ui.components.formatFileSize
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.OnAccent
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import dev.asfakul.yumeiro.ui.theme.rememberGlassBorder
import dev.asfakul.yumeiro.ui.theme.yuRound

/* Shared building blocks for the Library tabs: a soft accent hero, stat strip, tiles, shelves. */

@Composable
internal fun LibrarySectionHeader(title: String, subtitle: String? = null, action: String? = null, onAction: (() -> Unit)? = null, testTag: String? = null) {
    // Same editorial voice as Home: kanji · LABEL overline, then the title. The subtitle becomes the overline label.
    val kana = when (title) {
        "Jump back in" -> "続き"; "Playlists" -> "選曲"; "On repeat" -> "愛聴"; "Continue reading" -> "続読"; "Saved" -> "保存"
        else -> null
    }
    dev.asfakul.yumeiro.ui.components.YuSection(
        kana = kana, label = subtitle ?: when (title) { "Saved" -> tr(R.string.your_shelf, "Your shelf"); "Continue reading" -> tr(R.string.pick_up_again, "Pick up again"); else -> tr(R.string.library, "Library") },
        // The section ids above stay English; what is shown is in the app's language.
        title = when (title) {
            "Jump back in" -> tr(R.string.jump_back_in, "Jump back in"); "Playlists" -> tr(R.string.playlists, "Playlists")
            "On repeat" -> tr(R.string.on_repeat, "On repeat"); "Continue reading" -> tr(R.string.continue_reading, "Continue reading")
            "Saved" -> tr(R.string.saved, "Saved"); else -> title
        },
        top = 14.dp, action = action, onAction = onAction, actionTag = testTag,
    )
}

/** Big accent card: the hero of each tab. */
@Composable
internal fun LibraryHero(
    overline: String, title: String, subtitle: String, glyph: String,
    modifier: Modifier = Modifier, testTag: String = "", onClick: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null, bottom: @Composable (() -> Unit)? = null,
) {
    val accent = SpotifyGreen
    val shape = yuRound(26)
    val palette = LocalMtPalette.current
    Box(
        modifier.fillMaxWidth().clip(shape)
            .background(Brush.linearGradient(listOf(accent.copy(alpha = 0.30f), palette.surfaceContainerHigh.copy(alpha = 0.85f), palette.surfaceContainerHigh.copy(alpha = 0.6f))))
            .drawBehind {
                drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.28f), Color.Transparent), center = Offset(size.width * 0.95f, 0f), radius = size.width * 0.7f),
                    radius = size.width * 0.7f, center = Offset(size.width * 0.95f, 0f))
            }
            .border(1.dp, rememberGlassBorder(), shape)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .testTag(testTag),
    ) {
        Column(Modifier.fillMaxWidth().padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(overline, color = SpotifyGreen, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Text(title, color = TextPrimary, fontSize = 26.sp, fontWeight = FontWeight.Black, lineHeight = 30.sp, maxLines = 2)
                    Spacer(Modifier.height(4.dp))
                    Text(subtitle, color = TextSecondary, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                trailing?.invoke()
            }
            bottom?.let { Spacer(Modifier.height(16.dp)); it() }
        }
    }
}

/** UX-LIB-1: the library total of no files is 0, not "Unknown" (formatFileSize keeps "Unknown" for one item). */
internal fun librarySize(bytes: Long): String = if (bytes <= 0) "0 MB" else formatFileSize(bytes)

@Composable
internal fun HeroStat(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier.clip(yuRound(16)).background(TextPrimary.copy(alpha = 0.07f)).padding(horizontal = 12.dp, vertical = 10.dp)) {
        // UX-LIB-1: a quarter-width pill fits ~4 bold characters at 17 sp, so "153.4 MB" / "Unknown" showed as "Unkn…";
        // the value now shrinks (down to 11 sp) to fit, and only then ellipsizes
        androidx.compose.foundation.text.BasicText(
            value,
            style = androidx.compose.material3.LocalTextStyle.current.copy(color = TextPrimary, fontWeight = FontWeight.Bold),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = 17.sp, stepSize = 0.5.sp),
        )
        Text(label, color = TextSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun RoundAction(icon: ImageVector, description: String, filled: Boolean, testTag: String, onClick: () -> Unit) {
    Box(Modifier.size(48.dp).clip(CircleShape).background(if (filled) SpotifyGreen else Color.Black.copy(alpha = 0.22f))
        .clickable(role = Role.Button, onClick = onClick).testTag(testTag), contentAlignment = Alignment.Center) {
        Icon(icon, description, tint = if (filled) OnAccent else TextPrimary, modifier = Modifier.size(24.dp))
    }
}

/** Compact square-ish tile with an icon chip, title and a one-line count. */
@Composable
internal fun LibraryTile(title: String, subtitle: String, icon: ImageVector, modifier: Modifier = Modifier, testTag: String = "", onClick: () -> Unit) {
    Column(modifier.clip(yuRound(20)).background(GlassFill).clickable(onClick = onClick).padding(14.dp).testTag(testTag)) {
        Box(Modifier.size(36.dp).clip(yuRound(11)).background(SpotifyGreen.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = SpotifyGreen, modifier = Modifier.size(19.dp))
        }
        Spacer(Modifier.height(12.dp))
        Text(title, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(subtitle, color = TextTertiary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** 2×2 artwork mosaic for a playlist (falls back to the gradient tile). */
@Composable
internal fun PlaylistMosaic(tracks: List<AudioTrack>, key: String, size: Dp) {
    val arts = tracks.mapNotNull { it.albumArtUri }.distinct().take(4)
    if (arts.size < 4) {
        TrackArtwork(arts.firstOrNull(), key, size, 16.dp, icon = Icons.AutoMirrored.Filled.QueueMusic)
    } else Column(Modifier.size(size).clip(yuRound(16))) {
        for (r in 0..1) Row(Modifier.weight(1f)) {
            for (c in 0..1) AsyncImage(arts[r * 2 + c], null, contentScale = ContentScale.Crop, modifier = Modifier.weight(1f).fillMaxSize().background(GlassFill))
        }
    }
}

/** Real listening time: "0m", "42m", "3h 05m". Pure. */
internal fun listenedLabel(ms: Long): String {
    val m = (ms / 60_000L).coerceAtLeast(0L)
    return if (m < 60) "${m}m" else "${m / 60}h ${"%02d".format(m % 60)}m"
}

internal fun songsLabel(n: Int, ms: Long): String =
    (if (n == 1) "1 song" else "$n songs") + if (ms > 0) " · " + formatDuration(ms) else ""

/** Music tab overview (playlist detail stays in [LibraryScreen]). */
/** r48 item 25: liked songs on the device, then liked songs outside it (online), each once. */
internal fun likedSongs(allTracks: List<AudioTrack>, outside: List<AudioTrack>): List<AudioTrack> {
    val local = allTracks.filter { it.isFavorite }
    val ids = local.mapTo(HashSet()) { it.id }
    return local + outside.filter { ids.add(it.id) }
}

/** r50 items 25 / 48: liked songs listed in Library before "See all". */
internal const val LIKED_SHOWN = 5

/** r50 item 25: a playlist downloaded from YouTube Music, with the songs that are on the device (in order). */
data class LibraryDownloadedPlaylist(val id: String, val title: String, val thumbnail: String?, val tracks: List<AudioTrack>, val total: Int)

internal fun LazyListScope.musicOverview(
    stats: StorageStats,
    playlists: List<Playlist>,
    allTracks: List<AudioTrack>,
    trackMap: Map<String, AudioTrack>,
    recentlyPlayed: List<AudioTrack>,
    mostPlayed: List<AudioTrack>,
    currentPlayingTrack: AudioTrack?,
    onPlay: (AudioTrack, List<AudioTrack>) -> Unit,
    onDetails: (AudioTrack, List<AudioTrack>) -> Unit,
    onOpenMusic: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onRescan: () -> Unit,
    onCreatePlaylist: () -> Unit,
    onOpenPlaylist: (String) -> Unit,
    shortcuts: List<LibraryShortcut> = emptyList(),
    listenedMs: Long = 0L,
    allPlaylists: List<Playlist> = playlists,
    statsEntry: (@Composable () -> Unit)? = null,
    shelves: (LazyListScope.() -> Unit)? = null,
    outsideFavorites: List<AudioTrack> = emptyList(),
    downloadedPlaylists: List<LibraryDownloadedPlaylist> = emptyList(),
) {
    // Round 2: only what the user did. Liked = songs they hearted; playlists = ones they made
    // (the internal liked list is shown as the hero, not counted twice); play time = measured.
    // r48 item 25: the same list as Music > Favorites (liked YouTube Music / Telegram songs too).
    val favorites = likedSongs(allTracks, outsideFavorites)
    @Suppress("NAME_SHADOWING") val playlists = allPlaylists.filter { it.id != "favorites_default" }.distinctBy { it.id } // r33: older saves may hold a duplicate id
    if (shortcuts.isNotEmpty()) item(key = "shortcuts") { LibraryShortcutGrid(shortcuts, Modifier.padding(top = 4.dp)) }
    // F-17: profile statistics entry.
    if (statsEntry != null) item(key = "stats_entry") { statsEntry() }
    // r31 §8 (F1): the cover shelves (My List, Reading) stand right under the shortcuts.
    shelves?.invoke(this)
    // r50 items 25 / 48 (owner: "remove the redundant Liked songs section; all liked items must show in Library"):
    // the "Liked songs" hero is gone. A plain overview card keeps the counts, and the liked songs themselves are
    // listed in a "Liked" section below (device, YouTube Music and Telegram songs, the same list as Music > Favorites).
    item(key = "hero") {
        LibraryHero(
            overline = tr(R.string.library, "Library"), title = tr(R.string.your_music, "Your music"),
            subtitle = songsLabel(stats.audioCount + favorites.count { f -> allTracks.none { it.id == f.id } }, allTracks.sumOf { it.durationMs }),
            glyph = "夢", testTag = "lib_music_card", onClick = onOpenMusic,
            bottom = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag("storage_stat_banner")) {
                    HeroStat("${stats.audioCount}", "songs", Modifier.weight(1f))
                    HeroStat("${playlists.size}", "playlists", Modifier.weight(1f))
                    HeroStat(listenedLabel(listenedMs), "listened", Modifier.weight(1.2f))
                    HeroStat(librarySize(stats.totalStorageUsedBytes), "on device", Modifier.weight(1.2f))
                }
            },
        )
    }
    item(key = "liked_h") {
        LibrarySectionHeader(tr(R.string.liked, "Liked"),
            if (favorites.isEmpty()) tr(R.string.tap_the_heart_on_any_song, "Tap the heart on any song to keep it here") else songsLabel(favorites.size, favorites.sumOf { it.durationMs }),
            if (favorites.isEmpty()) null else tr(R.string.play_all, "Play all"),
            if (favorites.isEmpty()) null else ({ onPlay(favorites.first(), favorites) }), testTag = "lib_play_liked")
    }
    if (favorites.isNotEmpty()) {
        itemsIndexed(favorites.take(LIKED_SHOWN), key = { _, t -> "lk_" + t.id }) { _, t ->
            Row(Modifier.fillMaxWidth().clip(yuRound(16)).clickable { onPlay(t, favorites) }.testTag("lib_liked_song_${t.id}").padding(vertical = 6.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                TrackArtwork(t.albumArtUri, t.albumId, 48.dp, 12.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(t.title, color = if (currentPlayingTrack?.id == t.id) SpotifyGreen else TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(t.artist, color = TextTertiary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                SongDetailsButton(t) { onDetails(t, favorites) }
            }
        }
        if (favorites.size > LIKED_SHOWN) item(key = "liked_more") {
            Text(tr(R.string.see_all_n, "See all %1\$d", favorites.size), color = SpotifyGreen, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                modifier = Modifier.clip(yuRound(12)).clickable(onClick = onOpenMusic).testTag("lib_liked_more").padding(horizontal = 8.dp, vertical = 6.dp))
        }
    }
    // r50 item 25: playlists downloaded from YouTube Music stand in Library too (they play offline, in order).
    if (downloadedPlaylists.isNotEmpty()) {
        item(key = "dlpl_h") { LibrarySectionHeader(tr(R.string.ym_downloaded_playlists, "Downloaded playlists"), tr(R.string.ym_plays_offline, "Plays offline")) }
        item(key = "dlpl") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.testTag("lib_downloaded_playlists")) {
                items(downloadedPlaylists, key = { "dp_" + it.id }) { pl ->
                    Column(Modifier.width(132.dp).clip(yuRound(16)).clickable { pl.tracks.firstOrNull()?.let { onPlay(it, pl.tracks) } }.testTag("lib_dl_playlist_${pl.id}").padding(bottom = 10.dp)) {
                        TrackArtwork(pl.thumbnail ?: pl.tracks.firstOrNull()?.albumArtUri, pl.id, 132.dp, 16.dp)
                        Spacer(Modifier.height(8.dp))
                        Text(pl.title, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(tr(R.string.ym_saved_of, "%1\$d of %2\$d saved", pl.tracks.size, pl.total), color = TextTertiary, fontSize = 11.sp, maxLines = 1)
                    }
                }
            }
        }
    }
    if (recentlyPlayed.isNotEmpty()) {
        item(key = "recent_h") { LibrarySectionHeader("Jump back in", tr(R.string.recently_played, "Recently played")) }
        item(key = "recent") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(recentlyPlayed.take(15), key = { "r_" + it.id }) { t ->
                    Column(Modifier.width(132.dp).clip(yuRound(16)).clickable { onPlay(t, recentlyPlayed) }.testTag("lib_recent_${t.id}").padding(bottom = 10.dp)) {
                        TrackArtwork(t.albumArtUri, t.albumId, 132.dp, 16.dp)
                        Spacer(Modifier.height(8.dp))
                        Text(t.title, color = if (currentPlayingTrack?.id == t.id) SpotifyGreen else TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(t.artist, color = TextTertiary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
    item(key = "pl_h") {
        LibrarySectionHeader("Playlists", if (playlists.isEmpty()) tr(R.string.your_mixes_live_here, "Your mixes live here") else "${playlists.size} playlists", tr(R.string.label_new_2, "+ New"), onCreatePlaylist)
    }
    if (playlists.isEmpty()) item(key = "pl_empty") {
        Row(Modifier.fillMaxWidth().clip(yuRound(20)).background(GlassFill).clickable(onClick = onCreatePlaylist).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            TrackArtwork(null, "new", 56.dp, 14.dp, icon = Icons.Default.Add)
            Spacer(Modifier.width(14.dp))
            Column { Text(stringResource(R.string.create_your_first_playlist), color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp); Text(stringResource(R.string.add_songs_from_any_list_with), color = TextTertiary, fontSize = 12.sp) }
        }
    } else items(playlists.chunked(2), key = { row -> "pl_" + row.joinToString { it.id } }) { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            row.forEach { pl ->
                val tracks = remember(pl.trackIds, trackMap) { pl.trackIds.mapNotNull { trackMap[it] } }
                Column(Modifier.weight(1f).clip(yuRound(18)).clickable { onOpenPlaylist(pl.id) }.testTag("playlist_item_${pl.id}").padding(bottom = 10.dp)) {
                    Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
                        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) { PlaylistMosaic(tracks, pl.id, maxWidth) }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(pl.name, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(songsLabel(tracks.size, tracks.sumOf { it.durationMs }), color = TextTertiary, fontSize = 11.sp, maxLines = 1)
                }
            }
            if (row.size == 1) Spacer(Modifier.weight(1f))
        }
    }
    if (mostPlayed.isNotEmpty()) {
        item(key = "top_h") { LibrarySectionHeader("On repeat", tr(R.string.your_most_played, "Your most played")) }
        itemsIndexed(mostPlayed.take(5), key = { _, t -> "m_" + t.id }) { i, t ->
            Row(Modifier.fillMaxWidth().clip(yuRound(16)).clickable { onPlay(t, mostPlayed) }.padding(vertical = 6.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${i + 1}", color = if (i == 0) SpotifyGreen else TextTertiary, fontSize = 20.sp, fontWeight = FontWeight.Black, modifier = Modifier.width(30.dp))
                TrackArtwork(t.albumArtUri, t.albumId, 48.dp, 12.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(t.title, color = if (currentPlayingTrack?.id == t.id) SpotifyGreen else TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(t.artist, color = TextTertiary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(stringResource(R.string.plays, t.playCount), color = TextTertiary, fontSize = 11.sp)
                SongDetailsButton(t) { onDetails(t, mostPlayed) }
            }
        }
    }
    if (allTracks.isNotEmpty()) {
        item(key = "songs_h") { LibrarySectionHeader("Canciones", songsLabel(allTracks.size, allTracks.sumOf { it.durationMs })) }
        items(allTracks.distinctBy { it.id }, key = { "song_" + it.id }) { track ->
            Row(
                Modifier.fillMaxWidth().clip(yuRound(16)).clickable { onDetails(track, allTracks) }.padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TrackArtwork(track.albumArtUri, track.albumId, 48.dp, 12.dp)
                Column(Modifier.weight(1f)) {
                    Text(track.title, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(track.artist, color = TextTertiary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = { onPlay(track, allTracks) }) {
                    Icon(Icons.Default.PlayArrow, tr(R.string.play, "Play"), tint = SpotifyGreen)
                }
            }
        }
    }
}

@Composable
private fun SongDetailsButton(track: AudioTrack, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.testTag("library_song_details_${track.id}")) {
        Icon(Icons.Default.Info, stringResource(R.string.song_info), tint = TextSecondary)
    }
}

/** Quick tiles shown above the Videos tab. */
@Composable
internal fun VideoLibraryHero(historyCount: Int, savedCount: Int, downloadCount: Int, onHistory: () -> Unit, onDownloads: () -> Unit, onTogether: () -> Unit, onSources: () -> Unit) {
    Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        LibraryHero(overline = tr(R.string.your_videos, "Your videos"), title = tr(R.string.watch_list, "Watch list"), subtitle = tr(R.string.movies_series_anime_sports_and_everything, "Movies, series, anime, sports and everything on this phone"), glyph = "映", testTag = "lib_video_hero",
            bottom = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HeroStat("$historyCount", "watched", Modifier.weight(1f))
                    HeroStat("$savedCount", "in My List", Modifier.weight(1f))
                    HeroStat("$downloadCount", "downloads", Modifier.weight(1f))
                }
            })
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            LibraryTile(tr(R.string.history, "History"), tr(R.string.everything_you_watched, "Everything you watched"), Icons.Default.History, Modifier.weight(1f), "lib_tile_history", onHistory)
            LibraryTile(tr(R.string.downloads, "Downloads"), tr(R.string.offline_permanent, "Offline & permanent"), Icons.Default.CloudDownload, Modifier.weight(1f), "lib_tile_downloads", onDownloads)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            LibraryTile(tr(R.string.watch_together, "Watch together"), tr(R.string.same_wi_fi_room, "Same Wi-Fi room"), Icons.Default.Groups, Modifier.weight(1f), "lib_tile_together", onTogether)
            LibraryTile("Sources", tr(R.string.add_ons_servers, "Add-ons & servers"), Icons.Default.Extension, Modifier.weight(1f), "lib_tile_sources", onSources)
        }
    }
}

// The unified list and its category subsets are already alphabetical.
// Observe the tool state (including the private shuffle seed) only when it affects the result.
@Composable
internal fun <T> rememberReadingList(
    tools: dev.asfakul.yumeiro.fork.ShelfTools,
    saved: List<T>,
    savedAll: List<T>,
    row: (T) -> dev.asfakul.yumeiro.fork.ShelfRow,
): List<T> {
    val listed by remember(tools, saved, savedAll, row) {
        androidx.compose.runtime.derivedStateOf {
            val searching = tools.query.isNotBlank()
            if (!searching && tools.sort == dev.asfakul.yumeiro.fork.ShelfSort.TITLE &&
                tools.filter == dev.asfakul.yumeiro.fork.ShelfFilter.ALL
            ) {
                if (tools.reversed) saved.asReversed() else saved
            } else {
                tools.apply(if (searching) savedAll else saved, row)
            }
        }
    }
    return listed
}

/** Reading tab: saved manga and continue reading. */
@Composable
fun ReadingLibraryContent(onOpenTitle: (MangaItem) -> Unit, onOpenSources: () -> Unit, modifier: Modifier = Modifier, onResume: ((MangaLibrary.Entry) -> Unit)? = null) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { MangaLibrary.load(context) } }
    val entries by MangaLibrary.entries.collectAsState()
    // r39 item 37: titles with saved chapters stand here too, like any saved title (no separate Downloads tab).
    val dlGen by dev.asfakul.yumeiro.sources.manga.MangaOffline.changes.collectAsState()
    val dl by androidx.compose.runtime.produceState(emptyList<dev.asfakul.yumeiro.sources.manga.MangaOffline.Saved>(), dlGen) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { dev.asfakul.yumeiro.sources.manga.MangaOffline.list(context) }
    }
    val savedAll = androidx.compose.runtime.produceState<List<MangaLibrary.Entry>?>(null, entries, dl) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            LibraryShelves.mangaUnified(entries, dl).sortedBy { it.title.lowercase() }
        }
    }.value ?: return
    val downloadedTitles = remember(dl) { dl.mapTo(hashSetOf()) { it.providerId to it.mangaUrl } }
    // r37 item 7: Reading categories over the saved manga; a long-press sets a title's categories.
    val cats = readingCategories(dev.asfakul.yumeiro.library.LibraryCategories.Domain.MANGA)
    val categoryProfile by dev.asfakul.yumeiro.profiles.Profiles.currentFlow.collectAsState()
    var catPick by androidx.compose.runtime.saveable.rememberSaveable(categoryProfile) { mutableStateOf<String?>(null) }
    val catSel = validCategory(cats, catPick)
    androidx.compose.runtime.LaunchedEffect(cats, catPick) {
        if (catPick != null && catSel != catPick) catPick = null
    }
    var catEditing by remember { mutableStateOf(false) }
    var catFor by remember { mutableStateOf<MangaLibrary.Entry?>(null) }
    val saved = remember(savedAll, cats, catSel) { dev.asfakul.yumeiro.library.LibraryCategories.readingIn(cats, savedAll, ::mangaCategoryKey, catSel) }
    val tools = dev.asfakul.yumeiro.fork.rememberShelfTools("manga")
    val data = dev.asfakul.yumeiro.fork.rememberShelfData()
    val sel = dev.asfakul.yumeiro.fork.rememberShelfSelection()
    var calendar by remember { mutableStateOf(false) }
    // Count exact unread URLs once per library/checkpoint update, outside card composition.
    val unreadCounts = androidx.compose.runtime.produceState(emptyMap<String, Int>(), savedAll, data.seen) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            buildMap {
                for (entry in savedAll) {
                    val urls = data.seen[entry.key]?.optJSONArray("urls") ?: continue
                    val read = entry.readChapters.toHashSet()
                    val count = (0 until urls.length()).count { urls.optString(it) !in read }
                    if (count > 0) put(entry.key, count)
                }
            }
        }
    }
    val listed = rememberReadingList(tools, saved, savedAll) { e ->
        val seen = data.seen[e.key]
        val news = data.news[e.key].orEmpty()
        val total = seen?.optJSONArray("urls")?.length() ?: 0
        dev.asfakul.yumeiro.fork.ShelfRow(
            title = e.title,
            lastRead = e.readAt.takeIf { it > 0L } ?: e.updatedAt.takeIf { e.lastChapterUrl != null } ?: 0L,
            latest = seen?.optLong("latest")?.takeIf { it > 0 } ?: 0L,
            fetchedAt = news.maxOfOrNull { it.at } ?: 0L,
            trackerScore = data.trackerScores[e.key],
            addedAt = e.addedAt.takeIf { it > 0L } ?: e.updatedAt.takeIf { e.saved } ?: 0L,
            checked = seen?.optLong("at") ?: 0L, total = total,
            remaining = (total - e.readChapters.size).coerceAtLeast(0),
            started = e.lastChapterUrl != null || e.readChapters.isNotEmpty(),
            hasNew = news.any { it.chapterUrl !in e.readChapters },
            downloaded = (e.providerId to e.url) in downloadedTitles,
        )
    }
    if (catEditing) CategoryEditSheet(dev.asfakul.yumeiro.library.LibraryCategories.Domain.MANGA) { catEditing = false }
    if (calendar) dev.asfakul.yumeiro.fork.ChapterCalendarSheet(
        savedAll, data.seen, onOpen = { e -> calendar = false; onOpenTitle(MangaItem(e.providerId, e.url, e.title, e.cover)) }, onDismiss = { calendar = false },
    )
    catFor?.let { e ->
        CategoryPickSheet(
            dev.asfakul.yumeiro.library.LibraryCategories.Domain.MANGA, e.title, cats.of(mangaCategoryKey(e)), onDismiss = { catFor = null },
            onRemove = {
                MangaLibrary.toggleSaved(context, MangaItem(e.providerId, e.url, e.title, e.cover))
                dev.asfakul.yumeiro.library.LibraryCategories.Store.update(context, dev.asfakul.yumeiro.library.LibraryCategories.Domain.MANGA) { it.assign(mangaCategoryKey(e), emptySet()) }
            },
        ) { picked -> dev.asfakul.yumeiro.library.LibraryCategories.Store.update(context, dev.asfakul.yumeiro.library.LibraryCategories.Domain.MANGA) { it.assign(mangaCategoryKey(e), picked.toSet()) } }
    }
    // r36 B3: Continue reading (with remove / clear) moved to the History list behind the top-right icon.
    val spec = rememberShelfLayout(ShelfLayout.Page.READING)
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.fillMaxSize()) {
    val available = maxWidth - 32.dp
    LazyColumn(Modifier.fillMaxSize().categorySwipe(cats, catSel, tools.query.isBlank()) { catPick = it }.testTag("reading_library"), state = dev.asfakul.yumeiro.ui.components.ScrollMemory.list("reading_library"), contentPadding = dev.asfakul.yumeiro.ui.components.dockPadding(PaddingValues(16.dp, 8.dp, 16.dp, 140.dp)), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (savedAll.isNotEmpty()) readingCategoryTabs(dev.asfakul.yumeiro.library.LibraryCategories.Domain.MANGA, cats, savedAll, ::mangaCategoryKey, catSel, { catPick = it }, { catEditing = true })
        if (savedAll.isNotEmpty() && saved.isEmpty()) item("lib_cat_empty") { CategoryEmpty() }
        else if (saved.isEmpty()) {
            item("sv_empty") {
                Column(Modifier.fillMaxWidth().clip(yuRound(20)).background(GlassFill).padding(18.dp)) {
                    Text(stringResource(R.string.nothing_on_your_shelf_yet), color = TextPrimary, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.install_a_manga_source_open_a), color = TextSecondary, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                    Spacer(Modifier.height(12.dp))
                    Text(stringResource(R.string.add_manga_sources), color = OnAccent, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                        modifier = Modifier.clip(yuRound(20)).background(SpotifyGreen).clickable(onClick = onOpenSources).padding(horizontal = 16.dp, vertical = 8.dp))
                }
            }
        }
        if (sel.active) item("fork_selection") { dev.asfakul.yumeiro.fork.ShelfSelectionBar(sel, listed, savedAll, data.seen, cats) }
        if (savedAll.isNotEmpty()) item("fork_tools") {
            dev.asfakul.yumeiro.fork.ShelfToolsBar(
                tools, listed.size, dev.asfakul.yumeiro.fork.ShelfSort.entries.filter { it != dev.asfakul.yumeiro.fork.ShelfSort.TRACKER_SCORE || data.trackerScores.isNotEmpty() },
                onSelect = { sel.start() }, onCalendar = { calendar = true },
                updateLabel = if (catSel == null) "Actualizar biblioteca" else "Actualizar categoría",
                onRandom = { saved.randomOrNull()?.let { e -> onOpenTitle(MangaItem(e.providerId, e.url, e.title, e.cover)) } },
                onEditCategories = { catEditing = true },
            ) {
                if (catSel == null) dev.asfakul.yumeiro.fork.MangaUpdateWorker.runNow(context)
                else dev.asfakul.yumeiro.fork.MangaUpdateWorker.runOnly(context, saved.map { it.key }.toSet())
                android.widget.Toast.makeText(context, "Buscando capítulos…", android.widget.Toast.LENGTH_SHORT).show()
            }
        }
        if (saved.isNotEmpty() || tools.query.isNotBlank()) readingSections(listed, spec, available, "sv", { it.key }, { it.lastChapterName != null }) { e, w ->
            ShelfCard(e.title, e.lastChapterName, spec.card, "reading_manga_cover", width = w,
                onLongClick = { if (sel.active) { sel.toggle(e.key) } else { catFor = e } },
                onClick = { if (sel.active) { sel.toggle(e.key) } else { onOpenTitle(MangaItem(e.providerId, e.url, e.title, e.cover)) } }) {
                dev.asfakul.yumeiro.ui.components.ScoredCover(e.score) {
                    dev.asfakul.yumeiro.ui.screens.manga.MangaCoverImage(e.providerId, e.cover, Modifier.fillMaxSize(), mangaUrl = e.url)
                }
                if (sel.active) dev.asfakul.yumeiro.fork.SelectionMark(e.key in sel.keys)
                // forkbycarl: unread chapters, known after the first library update.
                val unread = unreadCounts.value[e.key] ?: 0
                if (unread > 0) Text(
                    unread.toString(), color = OnAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(6.dp).clip(yuRound(8)).background(SpotifyGreen).padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
    }
    }
}

/**
 * r36 B12: Reading's saved titles in the chosen layout. Vertical: one "Saved" grid (as before). Horizontal: two
 * shelves, In progress (a chapter opened) and Not started, so the row layout reads like the Library's.
 */
internal fun <T> androidx.compose.foundation.lazy.LazyListScope.readingSections(
    saved: List<T>, spec: ShelfLayout.Spec, available: androidx.compose.ui.unit.Dp, tag: String, key: (T) -> String, started: (T) -> Boolean,
    card: @Composable (T, androidx.compose.ui.unit.Dp?) -> Unit,
) {
    if (spec.scroll == ShelfLayout.Scroll.VERTICAL) {
        // r41 item 55: no "Saved · N titles" header; the category tabs above already name and count the list.
        shelfGrid(saved, ShelfLayout.effectiveColumns(spec.columns, available), shelfGap(spec.card), tag + "_", key, firstRowTag = tag) { card(it, null) }
    } else {
        val (going, fresh) = saved.partition(started)
        shelfSection(tr(R.string.in_progress, "In progress"), going.size, tag + "_going", null, going, spec, available, key, card = card)
        shelfSection(tr(R.string.shelf_not_started, "Not started"), fresh.size, tag + "_fresh", null, fresh, spec, available, key, card = card)
    }
}
