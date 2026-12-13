/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.online

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.data.model.AudioTrack
import dev.asfakul.yumeiro.data.model.VideoItem
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.ui.components.PillTabRow
import dev.asfakul.yumeiro.ui.components.StateMessage
import dev.asfakul.yumeiro.ui.components.SubPageHeader
import dev.asfakul.yumeiro.ui.components.TrackItemRow
import dev.asfakul.yumeiro.ui.components.VideoRowCard
import dev.asfakul.yumeiro.ui.components.tabSwipe
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary

/**
 * Q3 (r52, owner: "Library video History not showing; same for music"). The History page listed only titles streamed
 * from extensions. Videos played from the phone and songs were recorded (last watched / recently played) but shown
 * only on their own screens. These are the History page's "On this phone" and "Music" tabs, newest first.
 */
internal enum class HistoryTab { STREAMS, DEVICE, MUSIC }

/** Pure: which tabs the History page offers. Streams always; the others only when they have something. */
internal fun historyTabs(deviceCount: Int, musicCount: Int): List<HistoryTab> =
    listOfNotNull(HistoryTab.STREAMS, HistoryTab.DEVICE.takeIf { deviceCount > 0 }, HistoryTab.MUSIC.takeIf { musicCount > 0 })

@Composable
internal fun historyTabLabel(t: HistoryTab): String = when (t) {
    HistoryTab.STREAMS -> tr(R.string.history_tab_streams, "Streams")
    HistoryTab.DEVICE -> tr(R.string.on_this_phone, "On this phone")
    HistoryTab.MUSIC -> tr(R.string.music, "Music")
}

@Composable
internal fun DeviceVideoHistory(videos: List<VideoItem>, onPlay: (VideoItem) -> Unit, onFavorite: (VideoItem) -> Unit, onOptions: (VideoItem) -> Unit) {
    if (videos.isEmpty()) {
        StateMessage(Icons.Default.History, tr(R.string.nothing_yet, "Nothing yet"), "", tint = TextSecondary, testTag = "history_device_empty")
        return
    }
    LazyColumn(
        Modifier.fillMaxSize().testTag("history_device_list"), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        itemsIndexed(videos, key = { _, v -> "v_" + v.id }) { _, v ->
            VideoRowCard(v, onVideoClick = { onPlay(v) }, onToggleFavorite = { onFavorite(v) }, onOptionsClick = { onOptions(v) })
            Text(
                dev.asfakul.yumeiro.ui.screens.stream.relativeTime(v.lastWatchedTimestamp), color = TextTertiary, fontSize = 11.sp,
                modifier = Modifier.padding(start = 8.dp, top = 2.dp),
            )
        }
    }
}

@Composable
internal fun MusicHistory(tracks: List<AudioTrack>, currentId: String?, onPlay: (AudioTrack, List<AudioTrack>) -> Unit, onFavorite: (AudioTrack) -> Unit) {
    if (tracks.isEmpty()) {
        StateMessage(Icons.Default.History, tr(R.string.nothing_yet, "Nothing yet"), "", tint = TextSecondary, testTag = "history_music_empty")
        return
    }
    LazyColumn(
        Modifier.fillMaxSize().testTag("history_music_list"), contentPadding = PaddingValues(12.dp, 4.dp, 12.dp, 96.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        itemsIndexed(tracks, key = { _, t -> "t_" + t.id }) { _, t ->
            TrackItemRow(t, isSelected = t.id == currentId, onTrackClick = { onPlay(t, tracks) }, onToggleFavorite = { onFavorite(t) }, modifier = Modifier.testTag("history_track_${t.id}"))
        }
    }
}

/** Q3 (r52): videos played from the phone, for the "On this phone" tab. */
internal class DeviceHistory(
    val videos: List<VideoItem> = emptyList(),
    val onPlay: (VideoItem) -> Unit = {},
    val onFavorite: (VideoItem) -> Unit = {},
    val onOptions: (VideoItem) -> Unit = {},
)

/** Q3 (r52): songs played, for the "Music" tab. */
internal class MusicHistoryData(
    val tracks: List<AudioTrack> = emptyList(),
    val currentId: String? = null,
    val onPlay: (AudioTrack, List<AudioTrack>) -> Unit = { _, _ -> },
    val onFavorite: (AudioTrack) -> Unit = {},
)

/**
 * Q3 (r52): the History page. Streams is the stream history ([OnlineHistoryScreen], unchanged); "On this phone" and
 * "Music" are offered only when they have something, under the same header.
 */
@Composable
internal fun HistoryPage(onBack: () -> Unit, onOpenTitle: (OnlineItem) -> Unit, device: DeviceHistory, music: MusicHistoryData) {
    val tabs = remember(device.videos.size, music.tracks.size) { historyTabs(device.videos.size, music.tracks.size) }
    var tabIndex by rememberSaveable { mutableIntStateOf(0) }
    val index = tabIndex.coerceIn(0, tabs.size - 1)
    val row: (@Composable () -> Unit)? = if (tabs.size < 2) null else {
        { PillTabRow(tabs.map { historyTabLabel(it) }, index, { tabIndex = it }, "history_tab", Modifier.padding(horizontal = 8.dp)) }
    }
    // Like every tabbed page (r34 item 13), the tabs also switch with a left / right swipe.
    Box(Modifier.fillMaxSize().tabSwipe(index, tabs.size, { tabIndex = it }, enabled = tabs.size > 1)) {
        when (tabs[index]) {
            HistoryTab.STREAMS -> OnlineHistoryScreen(onBack, onOpenTitle, row)
            HistoryTab.DEVICE -> OtherHistory(device.videos.size, onBack, row) { DeviceVideoHistory(device.videos, device.onPlay, device.onFavorite, device.onOptions) }
            HistoryTab.MUSIC -> OtherHistory(music.tracks.size, onBack, row) { MusicHistory(music.tracks, music.currentId, music.onPlay, music.onFavorite) }
        }
    }
}

@Composable
private fun OtherHistory(count: Int, onBack: () -> Unit, row: (@Composable () -> Unit)?, list: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().testTag("online_history_screen")) {
        SubPageHeader(title = tr(R.string.history, "History"), subtitle = tr(R.string.history_count, "%1\$d played", count), onBack = onBack)
        row?.invoke()
        list()
    }
}
