/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.components

import dev.asfakul.yumeiro.l10n.tr
import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.R
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.ui.draw.clipToBounds
import dev.asfakul.yumeiro.ui.theme.rememberArtBrush
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.OverlineStyle
import dev.asfakul.yumeiro.ui.theme.glass

import dev.asfakul.yumeiro.ui.theme.OnAccent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import dev.asfakul.yumeiro.data.model.AudioTrack
import dev.asfakul.yumeiro.data.model.Playlist
import dev.asfakul.yumeiro.data.model.StorageStats
import dev.asfakul.yumeiro.data.model.VideoFolder
import dev.asfakul.yumeiro.data.model.VideoItem
import dev.asfakul.yumeiro.ui.theme.DarkOutline
import dev.asfakul.yumeiro.ui.theme.DarkOutlineVariant
import dev.asfakul.yumeiro.ui.theme.DarkSurface
import dev.asfakul.yumeiro.ui.theme.DarkSurfaceContainer
import dev.asfakul.yumeiro.ui.theme.DarkSurfaceContainerHigh
import dev.asfakul.yumeiro.ui.theme.DarkSurfaceVariant
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.SpotifyGreenBright
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import java.util.Locale
import dev.asfakul.yumeiro.ui.theme.yuRound

fun formatDuration(ms: Long): String {
    if (ms <= 0) return "00:00"
    val totalSeconds = ms / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    val hours = minutes / 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes % 60, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}

fun formatFileSize(bytes: Long): String {
    // Round 12: 0 means "not known" (streams, some content providers), never a real empty file.
    if (bytes <= 0) return tr(R.string.unknown, "Unknown")
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024) {
        String.format(Locale.US, "%.1f GB", mb / 1024.0)
    } else {
        String.format(Locale.US, "%.1f MB", mb)
    }
}

@Composable
fun StorageStatBanner(
    stats: StorageStats,
    onRescanClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .glass(yuRound(24))
            .padding(horizontal = 18.dp, vertical = 16.dp)
            .testTag("storage_stat_banner")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(text = stringResource(R.string.offline_vault), style = OverlineStyle, color = SpotifyGreen)
                Spacer(modifier = Modifier.height(4.dp))
                Text(text = stringResource(R.string.on_device_media), style = MaterialTheme.typography.titleLarge, color = TextPrimary)
            }
            if (stats.isScanning) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp), color = SpotifyGreen, strokeWidth = 2.5.dp)
            } else {
                IconButton(
                    onClick = onRescanClick,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(40.dp)
                        .glass(CircleShape)
                        .testTag("banner_rescan_button")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.rescan_media), tint = TextPrimary, modifier = Modifier.size(20.dp))
                }
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatPill(label = tr(R.string.tracks, "Tracks"), value = "${stats.audioCount}", icon = Icons.Default.MusicNote, modifier = Modifier.weight(1f))
            StatPill(label = tr(R.string.videos, "Videos"), value = "${stats.videoCount}", icon = Icons.Default.Videocam, modifier = Modifier.weight(1f))
            StatPill(label = tr(R.string.storage, "Storage"), value = formatFileSize(stats.totalStorageUsedBytes), icon = Icons.Default.Folder, modifier = Modifier.weight(1.2f))
        }
    }
}

@Composable
fun StatPill(
    label: String,
    value: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .glass(yuRound(16))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = SpotifyGreen, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Column {
            Text(text = value, style = MaterialTheme.typography.titleSmall, color = TextPrimary, maxLines = 1)
            Text(text = label, style = MaterialTheme.typography.bodySmall, color = TextSecondary, maxLines = 1)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TrackItemRow(
    track: AudioTrack,
    isSelected: Boolean,
    onTrackClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    onMoreOptionsClick: (() -> Unit)? = null,
    isSelectionMode: Boolean = false,
    isChecked: Boolean = false,
    onCheckedChange: ((Boolean) -> Unit)? = null,
    isPlaying: Boolean = LocalIsPlaying.current,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(dev.asfakul.yumeiro.ui.theme.Yume.radiusMd))
            .background(
                if (isChecked) SpotifyGreen.copy(alpha = 0.20f)
                else if (isSelected) SpotifyGreen.copy(alpha = 0.07f)
                else Color.Transparent
            )
            .then(if (isSelected) Modifier.moonPathMark() else Modifier)
            .combinedClickable(
                onClick = {
                    if (isSelectionMode && onCheckedChange != null) onCheckedChange(!isChecked) else onTrackClick()
                },
                onLongClick = onLongClick
            )
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .testTag("track_item_${track.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isSelectionMode) {
            Checkbox(
                checked = isChecked,
                onCheckedChange = onCheckedChange,
                colors = CheckboxDefaults.colors(
                    checkedColor = SpotifyGreen,
                    uncheckedColor = TextTertiary,
                    checkmarkColor = OnAccent
                ),
                modifier = Modifier.testTag("track_select_checkbox_${track.id}")
            )
            Spacer(modifier = Modifier.width(4.dp))
        }

        TrackArtwork(
            artUri = track.albumArtUri,
            key = track.id,
            size = 48.dp,
            cornerRadius = 12.dp,
            contentDescription = track.album
        )

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.titleMedium,
                color = if (isSelected) SpotifyGreen else TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "${track.artist} \u00B7 ${track.album}",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        if (isSelected) {
            EqualizerBars(color = SpotifyGreen, playing = isPlaying)
        } else {
            Text(
                text = formatDuration(track.durationMs),
                style = MaterialTheme.typography.labelMedium,
                color = TextTertiary
            )
        }

        if (!isSelectionMode) {
            IconButton(
                onClick = onToggleFavorite,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(36.dp)
                    .testTag("track_favorite_${track.id}")
            ) {
                Icon(
                    imageVector = if (track.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = if (track.isFavorite) tr(R.string.unfavorite, "Unfavorite") else tr(R.string.favorite, "Favorite"),
                    tint = if (track.isFavorite) SpotifyGreen else TextTertiary,
                    modifier = Modifier.size(20.dp)
                )
            }
            if (onMoreOptionsClick != null) {
                IconButton(
                    onClick = onMoreOptionsClick,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(36.dp)
                        .testTag("track_more_${track.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = stringResource(R.string.song_options),
                        tint = TextTertiary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun VideoGridCard(
    video: VideoItem,
    onVideoClick: () -> Unit,
    onToggleFavorite: () -> Unit = {},
    onOptionsClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clip(yuRound(20))
            .clickable { onVideoClick() }
            .testTag("video_item_${video.id}"),
        shape = yuRound(20),
        colors = CardDefaults.cardColors(containerColor = GlassFill),
        border = null
    ) {
        Column {
            // Thumbnail container
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clipToBounds()
                    .background(rememberArtBrush(video.id)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Movie,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.6f),
                    modifier = Modifier.size(32.dp)
                )
                AsyncImage(
                    model = dev.asfakul.yumeiro.ui.image.VideoThumb(video.uri),
                    contentDescription = video.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )

                // Background gradient
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Black.copy(alpha = 0.32f),
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.55f)
                                )
                            )
                        )
                )

                // Resolution badge
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp),
                    shape = yuRound(4),
                    color = Color.Black.copy(alpha = 0.75f)
                ) {
                    Text(
                        text = video.resolution,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }

                // Favorite button top-right
                IconButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(36.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("video_fav_btn_${video.id}")
                ) {
                    Icon(
                        imageVector = if (video.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = if (video.isFavorite) tr(R.string.remove_from_favorites_2, "Remove from favorites") else tr(R.string.add_to_favorites_2, "Add to favorites"),
                        tint = if (video.isFavorite) SpotifyGreen else Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }

                // Duration badge
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp),
                    shape = yuRound(4),
                    color = Color.Black.copy(alpha = 0.8f)
                ) {
                    Text(
                        text = formatDuration(video.durationMs),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }

                // Progress bar overlay
                if (video.playbackPositionMs > 0 && video.durationMs > 0) {
                    val progress = (video.playbackPositionMs.toFloat() / video.durationMs.toFloat()).coerceIn(0f, 1f)
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.5.dp)
                            .align(Alignment.BottomCenter),
                        color = SpotifyGreen,
                        trackColor = Color.White.copy(alpha = 0.25f)
                    )
                }
            }

            // Info
            Column(
                modifier = Modifier.padding(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Text(
                        text = video.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = TextPrimary,
                        // Always two lines tall so every card in the grid has the same size.
                        minLines = 2,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    IconButton(
                        onClick = onOptionsClick,
                        modifier = Modifier
                            .size(28.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("video_options_btn_${video.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = stringResource(R.string.video_options),
                            tint = TextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val inProgress = video.playbackPositionMs > 0 && video.durationMs > 0
                    Text(
                        text = if (inProgress) tr(R.string.resume, "Resume ") + ((video.playbackPositionMs * 100 / video.durationMs).coerceIn(0, 100)) + "%" else video.folderName,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (inProgress) SpotifyGreen else TextTertiary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    if (video.sizeBytes > 0) Text(
                        text = formatFileSize(video.sizeBytes),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextTertiary,
                        fontSize = 11.sp
                    )
                }

            }
        }
    }
}

@Composable
fun VideoRowCard(
    video: VideoItem,
    onVideoClick: () -> Unit,
    onToggleFavorite: () -> Unit = {},
    onOptionsClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clip(yuRound(20))
            .clickable { onVideoClick() }
            .testTag("video_row_${video.id}"),
        shape = yuRound(20),
        colors = CardDefaults.cardColors(containerColor = GlassFill),
        border = null
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Thumbnail container
            Box(
                modifier = Modifier
                    .width(115.dp)
                    .aspectRatio(16f / 9f)
                    .clip(yuRound(8))
                    .background(rememberArtBrush(video.id)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Movie,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.6f),
                    modifier = Modifier.size(32.dp)
                )
                AsyncImage(
                    model = dev.asfakul.yumeiro.ui.image.VideoThumb(video.uri),
                    contentDescription = video.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )

                // Resolution badge
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(4.dp),
                    shape = yuRound(3),
                    color = Color.Black.copy(alpha = 0.75f)
                ) {
                    Text(
                        text = video.resolution,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 9.sp,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }

                // Duration badge
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp),
                    shape = yuRound(3),
                    color = Color.Black.copy(alpha = 0.8f)
                ) {
                    Text(
                        text = formatDuration(video.durationMs),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White,
                        fontSize = 9.sp,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }

                // Progress bar overlay
                if (video.playbackPositionMs > 0 && video.durationMs > 0) {
                    val progress = (video.playbackPositionMs.toFloat() / video.durationMs.toFloat()).coerceIn(0f, 1f)
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .align(Alignment.BottomCenter),
                        color = SpotifyGreen,
                        trackColor = Color.White.copy(alpha = 0.25f)
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            // Details
            Column(
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = video.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (video.sizeBytes > 0) "${video.folderName} · ${formatFileSize(video.sizeBytes)}" else video.folderName,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextTertiary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (video.playbackPositionMs > 0 && video.durationMs > 0) {
                    val pct = ((video.playbackPositionMs.toDouble() / video.durationMs.toDouble()) * 100).toInt()
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.resume_at, formatDuration(video.playbackPositionMs), pct),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelSmall,
                        color = SpotifyGreen,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            // Actions
            IconButton(
                onClick = onToggleFavorite,
                modifier = Modifier
                    .size(36.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("video_row_fav_${video.id}")
            ) {
                Icon(
                    imageVector = if (video.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = if (video.isFavorite) tr(R.string.remove_from_favorites_2, "Remove from favorites") else tr(R.string.add_to_favorites_2, "Add to favorites"),
                    tint = if (video.isFavorite) SpotifyGreen else TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }

            IconButton(
                onClick = onOptionsClick,
                modifier = Modifier
                    .size(36.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("video_row_options_${video.id}")
            ) {
                Icon(
                    imageVector = Icons.Default.MoreVert,
                    contentDescription = stringResource(R.string.options),
                    tint = TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
fun ContinueWatchingCard(
    video: VideoItem,
    onResumeClick: () -> Unit,
    onToggleFavorite: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .width(220.dp)
            .clip(yuRound(20))
            .clickable { onResumeClick() }
            .testTag("continue_card_${video.id}"),
        shape = yuRound(20),
        colors = CardDefaults.cardColors(containerColor = GlassFill),
        border = null
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(110.dp)
                    .background(rememberArtBrush(video.id)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Movie,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.6f),
                    modifier = Modifier.size(32.dp)
                )
                AsyncImage(
                    model = dev.asfakul.yumeiro.ui.image.VideoThumb(video.uri),
                    contentDescription = video.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )

                // Dark gradient
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.4f))
                )

                // Play icon button circle
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(SpotifyGreen),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = stringResource(R.string.resume_video),
                        tint = OnAccent,
                        modifier = Modifier.size(24.dp)
                    )
                }

                // Resolution badge
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp),
                    shape = yuRound(4),
                    color = Color.Black.copy(alpha = 0.75f)
                ) {
                    Text(
                        text = video.resolution,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 9.sp,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }

                // Progress bar overlay at bottom
                if (video.playbackPositionMs > 0 && video.durationMs > 0) {
                    val progress = (video.playbackPositionMs.toFloat() / video.durationMs.toFloat()).coerceIn(0f, 1f)
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .align(Alignment.BottomCenter),
                        color = SpotifyGreen,
                        trackColor = Color.White.copy(alpha = 0.3f)
                    )
                }
            }

            Column(
                modifier = Modifier.padding(10.dp)
            ) {
                Text(
                    text = video.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                val pct = if (video.durationMs > 0) ((video.playbackPositionMs.toDouble() / video.durationMs.toDouble()) * 100).toInt() else 0
                Text(
                    text = stringResource(R.string.left_off_at, formatDuration(video.playbackPositionMs), pct),
                    style = MaterialTheme.typography.bodySmall,
                    color = SpotifyGreen,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp
                )
            }
        }
    }
}

@Composable
fun VideoFolderCard(
    folder: VideoFolder,
    onFolderClick: () -> Unit,
    onHideFolder: () -> Unit,
    modifier: Modifier = Modifier,
    /** Issue #91: "Make this folder a title" (null hides the button). */
    onMakeTitle: (() -> Unit)? = null,
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clip(yuRound(20))
            .clickable { onFolderClick() }
            .testTag("video_folder_${folder.id}"),
        shape = yuRound(20),
        colors = CardDefaults.cardColors(containerColor = GlassFill),
        border = null
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(yuRound(10))
                    .background(GlassFill),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Folder,
                    contentDescription = null,
                    tint = SpotifyGreen,
                    modifier = Modifier.size(26.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = folder.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${if (folder.videoCount == 1) "1 video" else "${folder.videoCount} videos"} · ${formatFileSize(folder.totalSizeBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    fontSize = 11.sp
                )
                val shortPath = dev.asfakul.yumeiro.ui.screens.music.shortFolderPath(folder.path)
                if (shortPath != null && shortPath != folder.name) {
                    Text(
                        text = shortPath,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextTertiary,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (onMakeTitle != null) IconButton(
                onClick = onMakeTitle,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("folder_to_title_btn_${folder.id}")
            ) {
                Icon(
                    imageVector = Icons.Default.VideoLibrary,
                    contentDescription = tr(R.string.make_folder_a_title, "Make this folder a title"),
                    tint = TextTertiary,
                    modifier = Modifier.size(20.dp)
                )
            }
            IconButton(
                onClick = onHideFolder,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("hide_folder_btn_${folder.id}")
            ) {
                Icon(
                    imageVector = Icons.Default.VisibilityOff,
                    contentDescription = stringResource(R.string.hide_folder),
                    tint = TextTertiary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
fun VideoDetailsDialog(
    video: VideoItem,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onToggleFavorite: () -> Unit,
    onHideFolder: () -> Unit,
    /** Issue #91: "Add to a title…" (null hides it). */
    onAddToTitle: (() -> Unit)? = null,
) {
    TsukiDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.video_details),
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DetailItem(label = tr(R.string.title, "Title"), value = video.title)
                DetailItem(label = tr(R.string.duration, "Duration"), value = formatDuration(video.durationMs))
                DetailItem(label = tr(R.string.resolution, "Resolution"), value = "${video.resolution} (${if (video.width > 0 && video.height > 0) "${video.width}x${video.height}" else "Auto"})")
                DetailItem(label = tr(R.string.file_size, "File size"), value = formatFileSize(video.sizeBytes))
                DetailItem(label = tr(R.string.folder, "Folder"), value = video.folderName)
                if (video.folderPath.isNotBlank()) {
                    DetailItem(label = tr(R.string.location, "Location"), value = video.folderPath)
                }
                if (video.playbackPositionMs > 0) {
                    val pct = if (video.durationMs > 0) ((video.playbackPositionMs.toDouble() / video.durationMs.toDouble()) * 100).toInt() else 0
                    DetailItem(
                        label = tr(R.string.watch_progress, "Watch Progress"),
                        value = "${formatDuration(video.playbackPositionMs)} / ${formatDuration(video.durationMs)} ($pct%)"
                    )
                }
                DetailItem(label = tr(R.string.favorite, "Favorite"), value = if (video.isFavorite) tr(R.string.yes, "Yes ★") else "No")
                if (onAddToTitle != null) TextButton(
                    onClick = { onDismiss(); onAddToTitle() },
                    modifier = Modifier.testTag("dialog_add_to_title_btn")
                ) {
                    Icon(Icons.Default.VideoLibrary, null, tint = SpotifyGreen, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(tr(R.string.add_to_a_title_dots, "Add to a title…"), color = SpotifyGreen)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onDismiss()
                    onPlay()
                },
                colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen),
                modifier = Modifier.testTag("dialog_play_video_btn")
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = null,
                    tint = OnAccent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (video.playbackPositionMs > 0) tr(R.string.widget_resume, "Resume") else tr(R.string.play, "Play"),
                    color = OnAccent,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    onClick = {
                        onToggleFavorite()
                        onDismiss()
                    },
                    modifier = Modifier.testTag("dialog_favorite_btn")
                ) {
                    Text(
                        text = if (video.isFavorite) tr(R.string.unfavorite, "Unfavorite") else tr(R.string.favorite, "Favorite"),
                        color = SpotifyGreen
                    )
                }
                TextButton(
                    onClick = {
                        onHideFolder()
                        onDismiss()
                    },
                    modifier = Modifier.testTag("dialog_hide_folder_btn")
                ) {
                    Text(stringResource(R.string.hide_folder), color = TextSecondary)
                }
            }
        },
        containerColor = DarkSurfaceContainerHigh,
        modifier = Modifier.testTag("video_details_dialog")
    )
}

@Composable
fun ManageHiddenFoldersDialog(
    hiddenFolderPaths: Set<String>,
    folders: List<VideoFolder>,
    onDismiss: () -> Unit,
    onUnhideFolder: (String) -> Unit,
    onUnhideAll: () -> Unit
) {
    TsukiDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.hidden_video_folders),
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
            ) {
                if (hiddenFolderPaths.isEmpty()) {
                    Text(
                        text = stringResource(R.string.no_folders_are_currently_hidden_you),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                } else {
                    Text(
                        text = stringResource(R.string.videos_in_these_folders_are_hidden),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(200.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(hiddenFolderPaths.toList(), key = { it }) { path ->
                            val folderName = folders.firstOrNull { it.path == path || it.name == path }?.name
                                ?: path.trim('/').split('/').lastOrNull() ?: path

                            Surface(
                                shape = yuRound(8),
                                color = DarkSurfaceVariant,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = folderName,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = TextPrimary,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = path,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = TextTertiary,
                                            fontSize = 10.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    TextButton(
                                        onClick = { onUnhideFolder(path) },
                                        modifier = Modifier.testTag("unhide_folder_$folderName")
                                    ) {
                                        Text(stringResource(R.string.unhide), color = SpotifyGreen, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (hiddenFolderPaths.isNotEmpty()) {
                Button(
                    onClick = {
                        onUnhideAll()
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen),
                    modifier = Modifier.testTag("unhide_all_folders_btn")
                ) {
                    Text(stringResource(R.string.unhide_all), color = OnAccent, fontWeight = FontWeight.Bold)
                }
            } else {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.close), color = SpotifyGreen)
                }
            }
        },
        dismissButton = {
            if (hiddenFolderPaths.isNotEmpty()) {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.close), color = TextSecondary)
                }
            }
        },
        containerColor = DarkSurfaceContainerHigh,
        modifier = Modifier.testTag("manage_hidden_folders_dialog")
    )
}

@Composable
fun EmptyMediaView(
    title: String,
    subtitle: String,
    buttonText: String,
    onButtonClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
) {
    // The icon follows what is empty, so a video page never shows a music note.
    val t = title.lowercase()
    val shown = icon ?: when {
        "favorite" in t || "favourite" in t -> Icons.Default.FavoriteBorder
        "folder" in t -> Icons.Default.Folder
        "playlist" in t -> Icons.AutoMirrored.Filled.QueueMusic
        "history" in t || "progress" in t -> Icons.Default.History
        "video" in t -> Icons.Default.Movie
        "album" in t -> Icons.Default.Album
        "artist" in t -> Icons.Default.Person
        else -> Icons.Default.MusicNote
    }
    val scan = "scan" in buttonText.lowercase()
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        StateMessage(icon = shown, title = title, message = subtitle, primary = null, testTag = "empty_state", suggestions = false)
        Button(
            onClick = onButtonClick,
            shape = yuRound(24),
            colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = OnAccent),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 22.dp),
            modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("empty_state_action_button"),
        ) {
            if (scan) {
                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(text = buttonText, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun PermissionPromptCard(
    onRequestPermission: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(16.dp)
            .testTag("permission_prompt_card"),
        shape = yuRound(16),
        colors = CardDefaults.cardColors(containerColor = GlassFill),
        border = androidx.compose.foundation.BorderStroke(1.dp, SpotifyGreen.copy(alpha = 0.5f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            horizontalAlignment = Alignment.Start
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Security,
                    contentDescription = null,
                    tint = SpotifyGreen,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.music_access_is_off),
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = stringResource(R.string.allow_access_to_music_and_audio),
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )

            Spacer(modifier = Modifier.height(14.dp))

            Button(
                onClick = onRequestPermission,
                shape = yuRound(20),
                colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen),
                modifier = Modifier.testTag("grant_permission_button")
            ) {
                Text(
                    text = stringResource(R.string.allow_access),
                    color = OnAccent,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

// -------------------------------------------------------------
// Phase 4: Long-Press Options, Playlists Modal & Batch Actions
// -------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongActionBottomSheet(
    track: AudioTrack,
    onDismiss: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onToggleFavorite: () -> Unit,
    onShowDetails: () -> Unit,
    modifier: Modifier = Modifier,
    /** YouTube Music songs: save the audio to the phone. Null hides the row (device songs). */
    onDownload: (() -> Unit)? = null,
    /** r44 music: YouTube Music songs: pin to / unpin from the speed dial on Music Home. Null hides the row. */
    onPin: (() -> Unit)? = null,
    pinned: Boolean = false,
    /** r44 music: new title, artist and album for the song (kept by Yumeiro). Null hides the row. */
    onEdit: (() -> Unit)? = null,
    /** r44 music: songs with a file on the phone (device or downloaded) become the ringtone. Null hides the row. */
    onRingtone: (() -> Unit)? = null,
    /** 22-Dec item 17: a cached YouTube Music song: its row label (with the size) and the remove action. */
    removeCached: Pair<String, () -> Unit>? = null,
) {
    dev.asfakul.yumeiro.ui.components.YuSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = DarkSurfaceContainerHigh,
        shape = dev.asfakul.yumeiro.ui.theme.Yume.shapeSheet,
        dragHandle = dev.asfakul.yumeiro.ui.components.sheetDragHandle(),
        modifier = modifier.testTag("song_action_bottom_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("song_action_sheet_content")
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            // Track Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(yuRound(8))
                        .background(SpotifyGreen.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.MusicNote,
                        contentDescription = null,
                        tint = SpotifyGreen,
                        modifier = Modifier.size(28.dp)
                    )
                    // Artwork is drawn on top of the fallback icon; if it fails to load the icon stays visible.
                    if (!track.albumArtUri.isNullOrBlank()) {
                        AsyncImage(
                            model = track.albumArtUri,
                            contentDescription = track.album,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                Spacer(modifier = Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${track.artist} · ${track.album}",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Action Items
            SheetActionRow(
                title = tr(R.string.play_next, "Play next"),
                icon = Icons.Default.PlayArrow,
                onClick = {
                    onPlayNext()
                    onDismiss()
                },
                testTag = "sheet_action_play_next"
            )

            SheetActionRow(
                title = tr(R.string.add_to_queue, "Add to queue"),
                icon = Icons.AutoMirrored.Filled.PlaylistAdd,
                onClick = {
                    onAddToQueue()
                    onDismiss()
                },
                testTag = "sheet_action_add_queue"
            )

            SheetActionRow(
                title = tr(R.string.add_to_playlist_2, "Add to playlist…"),
                icon = Icons.AutoMirrored.Filled.QueueMusic,
                onClick = {
                    onDismiss()
                    onAddToPlaylist()
                },
                testTag = "sheet_action_add_playlist"
            )

            SheetActionRow(
                title = if (track.isFavorite) tr(R.string.remove_from_favorites_2, "Remove from favorites") else tr(R.string.add_to_favorites_2, "Add to favorites"),
                icon = if (track.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                iconTint = if (track.isFavorite) SpotifyGreen else TextPrimary,
                onClick = {
                    onToggleFavorite()
                    onDismiss()
                },
                testTag = "sheet_action_toggle_fav"
            )

            if (onPin != null) SheetActionRow(
                title = if (pinned) tr(R.string.sd_unpin, "Unpin from speed dial") else tr(R.string.sd_pin, "Pin to speed dial"),
                icon = if (pinned) Icons.Outlined.PushPin else Icons.Default.PushPin,
                iconTint = if (pinned) SpotifyGreen else TextPrimary,
                onClick = {
                    onPin()
                    onDismiss()
                },
                testTag = "sheet_action_pin"
            )

            if (onDownload != null) SheetActionRow(
                title = tr(R.string.download_song, "Download song"),
                icon = Icons.Default.Download,
                onClick = {
                    onDismiss()
                    onDownload()
                },
                testTag = "sheet_action_download"
            )

            if (onEdit != null) SheetActionRow(
                title = tr(R.string.se_edit, "Edit song"),
                icon = Icons.Default.Edit,
                onClick = {
                    onDismiss()
                    onEdit()
                },
                testTag = "sheet_action_edit"
            )

            if (onRingtone != null) SheetActionRow(
                title = tr(R.string.rt_set, "Set as ringtone"),
                icon = Icons.Default.NotificationsActive,
                onClick = {
                    onDismiss()
                    onRingtone()
                },
                testTag = "sheet_action_ringtone"
            )

            if (removeCached != null) SheetActionRow(
                title = removeCached.first,
                icon = Icons.Default.Delete,
                onClick = {
                    onDismiss()
                    removeCached.second()
                },
                testTag = "sheet_action_remove_cached"
            )

            SheetActionRow(
                title = tr(R.string.song_details, "Song details"),
                icon = androidx.compose.material.icons.Icons.Outlined.LibraryMusic,
                onClick = {
                    onDismiss()
                    onShowDetails()
                },
                testTag = "sheet_action_details"
            )

            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}

@Composable
fun SheetActionRow(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    testTag: String,
    iconTint: Color = TextPrimary
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(yuRound(8))
            .clickable { onClick() }
            .padding(vertical = 12.dp, horizontal = 8.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = TextPrimary
        )
    }
}

/** r48 item 25: playlists the user can add songs to (not the internal liked list), each once. */
fun pickablePlaylists(playlists: List<Playlist>): List<Playlist> = playlists.filter { it.id != "favorites_default" }.distinctBy { it.id }

@Composable
fun AddToPlaylistDialog(
    playlists: List<Playlist>,
    onSelectPlaylist: (String) -> Unit,
    onCreateNewPlaylist: (String) -> Unit,
    onDismiss: () -> Unit
) {
    // r48 item 25: the liked list is a heart, not a playlist; adding to it here was lost on the next like.
    @Suppress("NAME_SHADOWING") val playlists = pickablePlaylists(playlists)
    var isCreatingNew by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }

    TsukiDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (isCreatingNew) tr(R.string.create_new_playlist, "Create new playlist") else tr(R.string.add_to_playlist, "Add to playlist"),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
        },
        text = {
            if (isCreatingNew) {
                Column {
                    Text(
                        text = stringResource(R.string.enter_a_name_for_your_new),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = newPlaylistName,
                        onValueChange = { newPlaylistName = it },
                        singleLine = true,
                        placeholder = { Text(stringResource(R.string.e_g_road_trip), color = TextTertiary) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = SpotifyGreen,
                            unfocusedBorderColor = DarkOutline,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    item {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(yuRound(8))
                                .clickable { isCreatingNew = true }
                                .padding(vertical = 8.dp),
                            color = SpotifyGreen.copy(alpha = 0.15f)
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = null,
                                    tint = SpotifyGreen,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = stringResource(R.string.new_playlist_2),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = SpotifyGreen
                                )
                            }
                        }
                    }

                    items(playlists, key = { it.id }) { playlist ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(yuRound(8))
                                .clickable { onSelectPlaylist(playlist.id) }
                                .padding(vertical = 4.dp),
                            color = DarkSurfaceVariant
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                                    contentDescription = null,
                                    tint = TextSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = playlist.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = TextPrimary
                                    )
                                    Text(
                                        text = stringResource(R.string.songs, playlist.trackIds.size),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextTertiary,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (isCreatingNew) {
                TextButton(
                    onClick = {
                        if (newPlaylistName.isNotBlank()) {
                            onCreateNewPlaylist(newPlaylistName.trim())
                        }
                    }
                ) {
                    Text(stringResource(R.string.create_add_2), color = SpotifyGreen, fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    if (isCreatingNew) isCreatingNew = false else onDismiss()
                }
            ) {
                Text(stringResource(R.string.cancel), color = TextSecondary)
            }
        },
        containerColor = DarkSurfaceContainerHigh
    )
}

@Composable
fun SongDetailsDialog(
    track: AudioTrack,
    onPlay: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    // H-8: duration and size from the file itself when the library row has 0.
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val details by androidx.compose.runtime.produceState<dev.asfakul.yumeiro.lyrics.TrackDetails?>(null, track.uri) {
        value = runCatching { dev.asfakul.yumeiro.lyrics.TrackDetailsRepository.loadDetails(ctx, track.uri) }.getOrNull()
    }
    // H-8: size and duration come first and fast; the slower metadata read above only fills in the rest.
    val quick by androidx.compose.runtime.produceState<Pair<Long?, Long?>?>(null, track.uri) {
        value = runCatching { dev.asfakul.yumeiro.lyrics.TrackDetailsRepository.quickFacts(ctx, track.uri) }.getOrNull() ?: (null to null)
    }
    // B13: a streamed song waits for its stream facts (quick), not for the file read (nothing to read).
    val reading = quick == null && (details == null || dev.asfakul.yumeiro.player.SongFacts.streamed(track.uri))
    val durationMs = dev.asfakul.yumeiro.player.SongFacts.durationMs(track.durationMs, quick?.first ?: details?.durationMs, 0L)
    val sizeBytes = dev.asfakul.yumeiro.player.SongFacts.sizeBytes(track.sizeBytes, quick?.second ?: details?.sizeBytes)
    TsukiDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.song_info),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
        },
        text = {
            Column(
                Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (onPlay != null) {
                    TrackArtwork(track.albumArtUri, track.albumId, 104.dp, 16.dp)
                }
                DetailItem(label = tr(R.string.title, "Title"), value = track.title)
                DetailItem(label = tr(R.string.artist, "Artist"), value = track.artist)
                DetailItem(label = tr(R.string.album, "Album"), value = track.album)
                if (onPlay != null) {
                    details?.genre?.let { DetailItem(tr(R.string.genre, "Genre"), it) }
                    details?.year?.let { DetailItem(tr(R.string.year, "Year"), it) }
                    details?.format?.let { DetailItem(tr(R.string.bs9_format, "Format"), it) }
                    details?.bitrateKbps?.let { DetailItem(tr(R.string.bitrate, "Bitrate"), "$it kbps") }
                    details?.sampleRateHz?.let { DetailItem(tr(R.string.sample_rate, "Sample rate"), "$it Hz") }
                }
                DetailItem(label = tr(R.string.duration, "Duration"), value = durationMs?.let(::formatDuration) ?: if (reading && durationMs == null) tr(R.string.reading_2, "Reading…") else "Unknown")
                DetailItem(label = tr(R.string.file_size, "File size"), value = if (reading && sizeBytes == null) tr(R.string.reading_2, "Reading…") else dev.asfakul.yumeiro.player.SongFacts.sizeLabel(sizeBytes, track.uri, ::formatFileSize))
                DetailItem(label = tr(R.string.folder, "Folder"), value = track.folderName)
                if (track.folderPath.isNotBlank()) {
                    DetailItem(label = tr(R.string.path, "Path"), value = track.folderPath)
                }
                DetailItem(label = tr(R.string.plays_2, "Plays"), value = "${track.playCount} times")
            }
        },
        confirmButton = {
            TextButton(onClick = onPlay ?: onDismiss) {
                Text(if (onPlay == null) stringResource(R.string.close) else tr(R.string.play, "Play"), color = SpotifyGreen, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = if (onPlay == null) null else {
            { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } }
        },
        containerColor = DarkSurfaceContainerHigh
    )
}

@Composable
fun DetailItem(label: String, value: String) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = SpotifyGreen,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = TextPrimary
        )
    }
}

@Composable
fun BatchActionBar(
    selectedCount: Int,
    onPlayAll: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToFavorites: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(yuRound(12))
            .testTag("batch_action_bar"),
        color = GlassFill,
        border = androidx.compose.foundation.BorderStroke(1.dp, SpotifyGreen.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onCancel, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.cancel_selection),
                        tint = TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.selected_2, selectedCount),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                // Play Selected
                IconButton(onClick = onPlayAll, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = stringResource(R.string.play_selected),
                        tint = SpotifyGreen,
                        modifier = Modifier.size(22.dp)
                    )
                }
                // Add Queue
                IconButton(onClick = onAddToQueue, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
                        contentDescription = stringResource(R.string.queue_selected),
                        tint = TextPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                // Add to Playlist
                IconButton(onClick = onAddToPlaylist, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                        contentDescription = stringResource(R.string.add_to_playlist),
                        tint = TextPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                // Favorite
                IconButton(onClick = onAddToFavorites, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = Icons.Default.Favorite,
                        contentDescription = stringResource(R.string.favorite_selected),
                        tint = SpotifyGreen,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}


/**
 * The moon-path selection mark: a short gold stroke on the leading edge of the row that is
 * playing (or selected). Same motif as the dock indicator, section headers and dialogs.
 */
fun Modifier.moonPathMark(): Modifier = composed {
    val p = dev.asfakul.yumeiro.ui.theme.LocalMtPalette.current
    val a = p.accent
    val b = p.accent2
    this.then(Modifier.drawBehind {
        val w = 3.dp.toPx()
        val h = size.height * 0.46f
        drawRoundRect(
            androidx.compose.ui.graphics.Brush.verticalGradient(listOf(a, b), startY = (size.height - h) / 2f, endY = (size.height + h) / 2f),
            topLeft = androidx.compose.ui.geometry.Offset(0f, (size.height - h) / 2f),
            size = androidx.compose.ui.geometry.Size(w, h),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(w),
        )
    })
}
