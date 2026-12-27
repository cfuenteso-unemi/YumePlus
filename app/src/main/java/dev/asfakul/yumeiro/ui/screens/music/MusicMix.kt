/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.music

import dev.asfakul.yumeiro.l10n.tr
import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.R
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.PlayArrow
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.asfakul.yumeiro.youtube.music.toYt
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import dev.asfakul.yumeiro.data.model.AudioTrack
import dev.asfakul.yumeiro.ui.components.TrackArtwork
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.youtube.YouTubePlayback
import dev.asfakul.yumeiro.youtube.YtHistory
import dev.asfakul.yumeiro.youtube.YtItem
import dev.asfakul.yumeiro.ui.theme.yuRound

// Precompiled once (R15 audit): these ran a regex compile on every call.
private val RX_MUSICMIX_HOT_1 = Regex("\\p{Mn}+")

/**
 * Music → Mix: your device library and YouTube Music woven into one endless listening list.
 *
 * Online picks are real YouTube Music data: Quick picks from its home and songs by the artists you
 * play most on this phone. They are interleaved with your own songs (one device song, one online,
 * and so on), so "Play your mix" really mixes both. Offline, the device half still plays and the
 * page says so instead of showing empty shelves.
 */
@Composable
fun MusicMixScreen(
    tracks: List<AudioTrack>,
    mostPlayed: List<AudioTrack>,
    recentlyPlayed: List<AudioTrack>,
    currentTrackId: String?,
    onPlayTrack: (AudioTrack, List<AudioTrack>) -> Unit,
    onPlayOnline: (YtItem, List<YtItem>) -> Unit,
    onOpenDevice: () -> Unit,
    onOpenOnline: () -> Unit,
    modifier: Modifier = Modifier,
    onRemoveRecent: ((Set<String>?) -> List<String>)? = null,
    onRestoreRecent: (List<String>) -> Unit = {},
) {
    val context = LocalContext.current
    // r36 B5 (#62-5): hold a song in Played recently / Played online to remove it; the shelf header clears it.
    var removeDevice by remember { mutableStateOf<AudioTrack?>(null) }
    var removeOnline by remember { mutableStateOf<YtItem?>(null) }
    var clearAsk by remember { mutableStateOf<String?>(null) } // "device" or "online"
    fun undo(text: String, action: () -> Unit) = dev.asfakul.yumeiro.ui.components.AppMessages.show(context, text, actionLabel = tr(R.string.hx_undo, "Undo"), action = action)
    dev.asfakul.yumeiro.ui.components.RemoveFromHistorySheet(removeDevice?.title ?: removeOnline?.title, {
        removeDevice?.let { t -> onRemoveRecent?.invoke(setOf(t.id))?.let { before -> undo(tr(R.string.rh_removed, "Removed %1\$s from history", t.title)) { onRestoreRecent(before) } } }
        removeOnline?.let { y -> val before = YtHistory.removeWhere(context) { it.id == y.id && it.music }; undo(tr(R.string.rh_removed, "Removed %1\$s from history", y.title)) { YtHistory.restore(context, before) } }
    }, { removeDevice = null; removeOnline = null }, onDontPlayAgain = {
        val i = dev.asfakul.yumeiro.intel.Interest
        val undoL = tr(R.string.hx_undo, "Undo")
        val before = removeDevice?.let { t -> i.setSong(context, t.id, t.title, t.artist, 0L) }
            ?: removeOnline?.let { y -> i.setSong(context, y.id, y.title, y.channel, 0L) }
        val name = removeDevice?.title ?: removeOnline?.title.orEmpty()
        if (before != null) dev.asfakul.yumeiro.ui.components.AppMessages.undo(context, tr(R.string.fb_wont_play, "%1\$s won't play again", name), undoL) { i.restore(context, before) }
    })
    dev.asfakul.yumeiro.ui.components.YuMenu(expanded = clearAsk != null, onDismissRequest = { clearAsk = null }, title = tr(R.string.music_history_clear_ask, "Clear this list? Your songs and playlists stay.")) {
        dev.asfakul.yumeiro.ui.components.YuMenuItem(
            text = { Text(tr(R.string.rh_clear, "Clear history"), color = LocalMtPalette.current.danger) },
            onClick = {
                val which = clearAsk; clearAsk = null
                if (which == "device") onRemoveRecent?.invoke(null)?.let { before -> undo(tr(R.string.music_history_cleared, "Listening history cleared")) { onRestoreRecent(before) } }
                else { val before = YtHistory.removeWhere(context) { it.music }; undo(tr(R.string.music_history_cleared, "Listening history cleared")) { YtHistory.restore(context, before) } }
            },
            modifier = Modifier.testTag("music_history_clear_confirm"),
        )
        dev.asfakul.yumeiro.ui.components.YuMenuItem(text = { Text(tr(R.string.cancel, "Cancel")) }, onClick = { clearAsk = null })
    }
    LaunchedEffect(Unit) { YtHistory.load(context) }
    val history by YtHistory.items.collectAsState()
    val onlineSongs = remember(history) { history.filter { it.music }.distinctBy { it.id } }
    val fresh = remember(tracks) { tracks.sortedByDescending { it.dateAdded }.take(12) }
    val online by dev.asfakul.yumeiro.network.Connectivity.online.collectAsState()
    val p = LocalMtPalette.current

    // Artists this phone plays most: the seeds for "Because you play…".
    // 22-Dec item 61: the on-device taste profile (full plays, repeats, early skips) and Recommend more / Don't
    // recommend choose the seeds first; the old most-played order fills the rest.
    val feedback by dev.asfakul.yumeiro.intel.Interest.state.collectAsState()
    val seeds = remember(mostPlayed, tracks, feedback) {
        val fallback = (mostPlayed + tracks).map { it.artist }.filter { it.isNotBlank() && !it.equals("<unknown>", true) && !it.equals("Unknown artist", true) }
            .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
        val creators = feedback.weights.values.filter { it.creator && it.kind == dev.asfakul.yumeiro.intel.Interest.Kind.MUSIC }
        dev.asfakul.yumeiro.intel.MusicTaste.seeds(
            dev.asfakul.yumeiro.intel.MusicTaste.profile(context), fallback,
            more = creators.filter { it.lean == dev.asfakul.yumeiro.intel.Interest.Lean.MORE }.map { it.name }.toSet(),
            less = creators.filter { it.lean == dev.asfakul.yumeiro.intel.Interest.Lean.LESS }.map { it.name }.toSet(), max = 2,
        )
    }
    fun keep(id: String, artist: String) = !feedback.blockedSong(id, artist, System.currentTimeMillis()) &&
        feedback.lean(dev.asfakul.yumeiro.intel.Interest.Kind.MUSIC, artist, creator = true) >= 0
    var quick by remember { mutableStateOf<List<YtItem>>(emptyList()) }
    var because by remember { mutableStateOf<List<Pair<String, List<YtItem>>>>(emptyList()) }
    var fans by remember { mutableStateOf<Pair<String, List<YtItem>>?>(null) } // 22-Dec item 61: similar-artist radio
    var loading by remember { mutableStateOf(true) }
    LaunchedEffect(online, seeds) {
        if (!online) { loading = false; return@LaunchedEffect }
        loading = true
        val home = runCatching { dev.asfakul.yumeiro.youtube.music.YtMusicApi.home(context) }.getOrNull()
        quick = home?.shelves.orEmpty().flatMap { it.items }.filterIsInstance<dev.asfakul.yumeiro.youtube.music.YmItem.Song>()
            .filter { !it.video }.distinctBy { it.videoId }.take(40).map { it.toYt() }.filter { keep(it.id, it.channel) }
        because = seeds.mapNotNull { artist ->
            val page = runCatching { dev.asfakul.yumeiro.youtube.music.YtMusicApi.search(context, artist, dev.asfakul.yumeiro.youtube.music.YtMusicApi.Filter.SONGS) }.getOrNull()
            val songs = page?.shelves.orEmpty().flatMap { it.items }.filterIsInstance<dev.asfakul.yumeiro.youtube.music.YmItem.Song>().take(15).map { it.toYt() }.filter { keep(it.id, it.channel) }
            if (songs.isEmpty()) null else artist to songs
        }
        // 22-Dec item 61: "Fans of X also play": two Last.fm similar artists of the top seed, Don't recommend honoured.
        fans = seeds.firstOrNull()?.let { seed ->
            val similar = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                dev.asfakul.yumeiro.intel.SimilarArtists.fetch(dev.asfakul.yumeiro.network.NetworkClient.get(context), seed, dev.asfakul.yumeiro.scrobble.LastFm.apiKey())
            }
            val picked = dev.asfakul.yumeiro.intel.SimilarArtists.pick(seed, similar, seeds, 2) { feedback.lean(dev.asfakul.yumeiro.intel.Interest.Kind.MUSIC, it, creator = true) >= 0 }
            val songs = picked.flatMap { a ->
                val page = runCatching { dev.asfakul.yumeiro.youtube.music.YtMusicApi.search(context, a, dev.asfakul.yumeiro.youtube.music.YtMusicApi.Filter.SONGS) }.getOrNull()
                page?.shelves.orEmpty().flatMap { it.items }.filterIsInstance<dev.asfakul.yumeiro.youtube.music.YmItem.Song>().take(8).map { it.toYt() }
            }.filter { keep(it.id, it.channel) }.distinctBy { it.id }
            if (songs.isEmpty()) null else seed to songs.shuffled(java.util.Random(java.time.LocalDate.now().toEpochDay()))
        }
        loading = false
    }
    val onlinePool = remember(quick, because, fans, onlineSongs, feedback) {
        (quick + because.flatMap { it.second } + fans?.second.orEmpty() + onlineSongs.take(20)).distinctBy { it.id }.filter { keep(it.id, it.channel) }
    }
    // One device song, one online song, repeated: a real mix rather than two lists glued together.
    val woven: List<MixEntry> = remember(tracks, onlinePool, feedback) {
        val dev = tracks.filter { keep(it.id, it.artist) }.shuffled(java.util.Random(java.time.LocalDate.now().toEpochDay())).take(40)
        val net = onlinePool.shuffled(java.util.Random(java.time.LocalDate.now().toEpochDay() + 7)).take(40)
        buildList {
            val n = maxOf(dev.size, net.size)
            for (i in 0 until n) {
                dev.getOrNull(i)?.let { add(MixEntry.Device(it)) }
                net.getOrNull(i)?.let { add(MixEntry.Online(it)) }
            }
        }
    }
    val queue = remember(woven) { woven.map { when (it) { is MixEntry.Device -> it.track; is MixEntry.Online -> YouTubePlayback.toTrack(it.item) } } }
    fun playAt(i: Int) { queue.getOrNull(i)?.let { onPlayTrack(it, queue) } }

    // Search (the magnifier in the top bar): device songs filter instantly, YouTube Music songs
    // arrive after a short pause in typing. Both play from the results.
    val asked by dev.asfakul.yumeiro.ui.components.TabSearch.open.collectAsState()
    val searchKey = dev.asfakul.yumeiro.ui.components.TabSearch.MUSIC_MIX
    var query by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    val searching = asked == searchKey || query.isNotBlank()
    // M9-1: the match folds (Unicode normalise + regex) every song's title, artist and album. It ran in
    // composition, on the main thread, on every keystroke: a few thousand songs on a low-RAM phone
    // dropped frames while typing. It now runs on Default; a newer keystroke cancels the older result.
    var deviceHits by remember { mutableStateOf<List<AudioTrack>>(emptyList()) }
    LaunchedEffect(query, tracks) {
        deviceHits = if (query.isBlank()) emptyList()
        else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { mixDeviceMatches(tracks, query) }
    }
    var onlineHits by remember { mutableStateOf<List<YtItem>>(emptyList()) }
    var onlineBusy by remember { mutableStateOf(false) }
    LaunchedEffect(query, online) {
        val q = query.trim()
        if (q.length < 2 || !online) { onlineHits = emptyList(); onlineBusy = false; return@LaunchedEffect }
        onlineBusy = true
        kotlinx.coroutines.delay(350)
        val page = runCatching { dev.asfakul.yumeiro.youtube.music.YtMusicApi.search(context, q, dev.asfakul.yumeiro.youtube.music.YtMusicApi.Filter.SONGS) }.getOrNull()
        onlineHits = page?.shelves.orEmpty().flatMap { it.items }.filterIsInstance<dev.asfakul.yumeiro.youtube.music.YmItem.Song>().distinctBy { it.videoId }.take(30).map { it.toYt() }
        onlineBusy = false
    }

    Box(modifier.fillMaxSize()) {
    if (query.isNotBlank()) LazyColumn(
        Modifier.fillMaxSize().testTag("music_mix_results"),
        contentPadding = dev.asfakul.yumeiro.ui.components.dockPadding(PaddingValues(top = dev.asfakul.yumeiro.ui.screens.youtube.YT_SEARCH_BAR_H, bottom = 170.dp)),
    ) {
        item("dev_head") { MixHeader(tr(R.string.on_this_phone, "On this phone"), if (deviceHits.isEmpty()) tr(R.string.no_matching_songs, "No matching songs") else "${deviceHits.size} song${if (deviceHits.size == 1) "" else "s"}") }
        itemsIndexed(deviceHits.take(50), key = { _, t -> "sd" + t.id }) { _, t -> MixRow(MixEntry.Device(t), t.id == currentTrackId) { onPlayTrack(t, deviceHits) } }
        item("net_head") {
            MixHeader(tr(R.string.youtube_music, "YouTube Music"), when {
                !online -> tr(R.string.offline_connect_to_search_online, "Offline: connect to search online")
                query.trim().length < 2 -> tr(R.string.type_a_little_more, "Type a little more")
                onlineBusy -> tr(R.string.searching_2, "Searching…")
                onlineHits.isEmpty() -> tr(R.string.no_songs_found, "No songs found")
                else -> "${onlineHits.size} songs"
            })
        }
        if (onlineBusy && onlineHits.isEmpty()) items(4, key = { "sk$it" }) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                dev.asfakul.yumeiro.ui.components.SkeletonBlock(48.dp, 48.dp, shape = yuRound(10))
                Spacer(Modifier.width(12.dp))
                Column { dev.asfakul.yumeiro.ui.components.SkeletonBlock(180.dp, 12.dp); Spacer(Modifier.height(6.dp)); dev.asfakul.yumeiro.ui.components.SkeletonBlock(110.dp, 10.dp) }
            }
        }
        itemsIndexed(onlineHits, key = { _, y -> "so" + y.id }) { _, y -> MixRow(MixEntry.Online(y), YouTubePlayback.toTrack(y).id == currentTrackId) { onPlayOnline(y, onlineHits) } }
    } else LazyColumn(
        Modifier.fillMaxSize().testTag("music_mix"), state = dev.asfakul.yumeiro.ui.components.ScrollMemory.list("music_mix"),
        contentPadding = dev.asfakul.yumeiro.ui.components.dockPadding(PaddingValues(top = if (searching) dev.asfakul.yumeiro.ui.screens.youtube.YT_SEARCH_BAR_H else 0.dp, bottom = 170.dp)),
    ) {
        item("hero") {
            val shape = yuRound(22)
            Row(
                Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().clip(shape)
                    .background(Brush.linearGradient(listOf(p.accent.copy(alpha = if (p.isDark) 0.24f else 0.16f), p.surfaceContainerHigh)))
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.your_mix), color = p.accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                    Text(stringResource(R.string.device_youtube_music), style = MaterialTheme.typography.titleMedium, color = p.textPrimary, fontWeight = FontWeight.Bold)
                    Text(
                        when {
                            !online -> tr(R.string.offline_your_songs_on_this_phone, "Offline: your %1\$s songs on this phone", tracks.size)
                            loading && onlinePool.isEmpty() -> tr(R.string.finding_online_picks, "Finding online picks…")
                            else -> "${woven.count { it is MixEntry.Device }} of yours, ${woven.count { it is MixEntry.Online }} from YouTube Music"
                        },
                        style = MaterialTheme.typography.bodySmall, color = p.textSecondary,
                    )
                }
                val canMix = queue.isNotEmpty()
                Box(
                    Modifier.size(52.dp).clip(androidx.compose.foundation.shape.CircleShape)
                        .background(if (canMix) p.accent else p.textPrimary.copy(alpha = 0.08f))
                        .clickable(enabled = canMix, role = Role.Button, onClickLabel = tr(R.string.play_your_mix, "Play your mix")) { playAt(0) }
                        .testTag("music_mix_play"),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Default.PlayArrow, stringResource(R.string.play_your_mix), tint = if (canMix) p.onAccent else p.textTertiary, modifier = Modifier.size(28.dp)) }
            }
        }
        // r31 §6: the one Music page always reaches the full device library and YouTube Music from here.
        item("links") {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MixLink(tr(R.string.device_music, "Device music"), Icons.Default.LibraryMusic, onOpenDevice, "music_mix_device")
                MixLink(tr(R.string.online_music, "Online music"), Icons.Default.Album, onOpenOnline, "music_mix_online")
            }
        }
        if (tracks.isEmpty() && onlinePool.isEmpty() && !loading) item("empty") {
            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.nothing_to_mix_yet), style = MaterialTheme.typography.titleMedium, color = p.textPrimary)
                Text(
                    if (online) tr(R.string.add_songs_to_this_phone_or, "Add songs to this phone or play something on YouTube Music.") else tr(R.string.connect_to_the_internet_for_online, "Connect to the internet for online picks, or add songs to this phone."),
                    style = MaterialTheme.typography.bodySmall, color = p.textSecondary,
                )
            }
        }
        if (woven.isNotEmpty()) {
            item("up_next_head") { MixHeader("Up next in your mix", tr(R.string.yours_and_online_woven_together, "Yours and online, woven together")) }
            itemsIndexed(woven.take(12), key = { i, e -> "w$i" + e.key }) { i, e -> MixRow(e, e.key == currentTrackId) { playAt(i) } }
        }
        if (quick.isNotEmpty()) item("quick") { OnlineShelf("Quick picks", tr(R.string.from_youtube_music_2, "From YouTube Music"), quick.take(16), onOpenOnline, onPlayOnline) }
        fans?.let { (seed, songs) -> item("fans_of") { OnlineShelf(tr(R.string.fans_also_play, "Fans of %1\$s also play", seed), tr(R.string.similar_artists_lastfm, "Similar artists from Last.fm"), songs, null, onPlayOnline) } }
        because.forEach { (artist, songs) -> item("because_$artist") { OnlineShelf(tr(R.string.because_you_play, "Because you play %1\$s", artist), tr(R.string.on_youtube_music, "On YouTube Music"), songs, null, onPlayOnline) } }
        if (loading && online && quick.isEmpty()) item("loading") {
            Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                repeat(3) { dev.asfakul.yumeiro.ui.components.SkeletonBlock(128.dp, 128.dp, shape = yuRound(14)) }
            }
        }
        if (mostPlayed.isNotEmpty()) item("most") { TrackShelf("Most played", tr(R.string.on_this_phone, "On this phone"), mostPlayed.take(12), currentTrackId, onPlayTrack) }
        if (onlineSongs.isNotEmpty()) item("online") { OnlineShelf("Played online", tr(R.string.your_youtube_music_history, "Your YouTube Music history"), onlineSongs.take(16), onOpenOnline, onPlayOnline, onLongPress = { removeOnline = it }, onClear = { clearAsk = "online" }) }
        if (recentlyPlayed.isNotEmpty()) item("recent") { TrackShelf("Played recently", tr(R.string.device_and_online, "Device and online"), recentlyPlayed.take(12), currentTrackId, onPlayTrack, onLongPress = if (onRemoveRecent != null) ({ removeDevice = it }) else null, onClear = if (onRemoveRecent != null) ({ clearAsk = "device" }) else null) }
        if (fresh.isNotEmpty()) item("fresh") { TrackShelf("New on this phone", tr(R.string.newest_files_first, "Newest files first"), fresh, currentTrackId, onPlayTrack) }
    }
    androidx.compose.animation.AnimatedVisibility(
        visible = searching,
        enter = androidx.compose.animation.slideInVertically(dev.asfakul.yumeiro.ui.components.YuMotion.enter(dev.asfakul.yumeiro.ui.components.reducedMotion(), 240)) { -it / 2 } + androidx.compose.animation.fadeIn(),
        exit = androidx.compose.animation.slideOutVertically(dev.asfakul.yumeiro.ui.components.YuMotion.exit(dev.asfakul.yumeiro.ui.components.reducedMotion(), 180)) { -it / 2 } + androidx.compose.animation.fadeOut(),
        modifier = Modifier.align(Alignment.TopCenter).testTag("music_mix_search_bar"),
    ) {
        dev.asfakul.yumeiro.ui.screens.youtube.YtSearchBar(
            query, tr(R.string.search_your_songs_and_youtube_music, "Search your songs and YouTube Music"), music = true, autoFocus = asked == searchKey, floating = true,
            onChange = { query = it }, onSearch = { },
            onClear = { query = ""; dev.asfakul.yumeiro.ui.components.TabSearch.close(searchKey) },
        )
    }
    }
}

/** Device songs whose title, artist or album contain every word of [query] (case/accents folded). Pure; unit-tested. */
/** Test seam (M9-1): told, on each device search, whether it ran on the main thread. */
@androidx.annotation.VisibleForTesting
internal var mixMatchProbe: ((onMain: Boolean) -> Unit)? = null

internal fun mixDeviceMatches(tracks: List<AudioTrack>, query: String): List<AudioTrack> {
    mixMatchProbe?.let { it(android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) }
    val words = fold(query).split(' ').filter { it.isNotBlank() }
    if (words.isEmpty()) return emptyList()
    return tracks.asSequence().filter { t ->
        val hay = fold(t.title + " " + t.artist + " " + t.album)
        words.all { hay.contains(it) }
    }.distinctBy { it.id }.sortedBy { if (fold(it.title).startsWith(words.first())) 0 else 1 }.toList()
}

private fun fold(s: String): String =
    java.text.Normalizer.normalize(s.lowercase(java.util.Locale.ROOT), java.text.Normalizer.Form.NFD).replace(RX_MUSICMIX_HOT_1, "").trim()

private sealed interface MixEntry {
    val key: String
    data class Device(val track: AudioTrack) : MixEntry { override val key get() = track.id }
    data class Online(val item: YtItem) : MixEntry { override val key get() = YouTubePlayback.toTrack(item).id }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun MixRow(e: MixEntry, current: Boolean, onClick: () -> Unit) {
    val p = LocalMtPalette.current
    Row(
        Modifier.fillMaxWidth().combinedClickable(
            onClick = onClick,
            onLongClickLabel = if (e is MixEntry.Online) tr(R.string.download_song, "Download song") else null,
            onLongClick = if (e is MixEntry.Online) ({ dev.asfakul.yumeiro.online.download.SongDownloads.ask(e.item) }) else null,
        ).padding(horizontal = 16.dp, vertical = 6.dp).testTag("music_mix_row"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(48.dp).clip(yuRound(10)).background(p.textPrimary.copy(alpha = 0.06f))) {
            when (e) {
                is MixEntry.Device -> TrackArtwork(artUri = e.track.albumArtUri, key = e.track.id, size = 48.dp, cornerRadius = 10.dp)
                is MixEntry.Online -> AsyncImage(model = e.item.thumbnail, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            val title = when (e) { is MixEntry.Device -> e.track.title; is MixEntry.Online -> e.item.title }
            val artist = when (e) { is MixEntry.Device -> e.track.artist; is MixEntry.Online -> e.item.channel.removeSuffix(" - Topic") }
            Text(title, color = if (current) p.accent else p.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(artist, color = p.textSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val online = e is MixEntry.Online
        Text(
            if (online) tr(R.string.online, "Online") else tr(R.string.device, "Device"),
            color = if (online) p.accent else p.textSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.clip(RoundedCornerShape(50)).background((if (online) p.accent else p.textPrimary).copy(alpha = 0.10f)).padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun OnlineShelf(title: String, subtitle: String, songs: List<YtItem>, onMore: (() -> Unit)?, onPlay: (YtItem, List<YtItem>) -> Unit, onLongPress: ((YtItem) -> Unit)? = null, onClear: (() -> Unit)? = null) {
    val p = LocalMtPalette.current
    MixHeader(title, subtitle, onMore, onClear)
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(songs, key = { title + it.id }) { yt ->
            Column(Modifier.width(128.dp).clip(yuRound(14)).combinedClickable(onLongClick = onLongPress?.let { { it(yt) } }) { onPlay(yt, songs) }.testTag("music_mix_online_${yt.id}").padding(bottom = 10.dp)) {
                Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(yuRound(14)).background(p.textPrimary.copy(alpha = 0.06f))) {
                    TrackArtwork(artUri = null, key = yt.id, size = 128.dp, cornerRadius = 14.dp, modifier = Modifier.fillMaxSize())
                    AsyncImage(model = yt.thumbnail, contentDescription = yt.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
                Spacer(Modifier.height(6.dp))
                Text(yt.title, style = MaterialTheme.typography.titleSmall, color = p.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(yt.channel.removeSuffix(" - Topic"), style = MaterialTheme.typography.bodySmall, color = p.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun MixLink(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit, tag: String) {
    val p = LocalMtPalette.current
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(p.textPrimary.copy(alpha = 0.07f)).clickable(onClick = onClick).testTag(tag).padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = p.accent, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun MixHeader(title: String, subtitle: String, onMore: (() -> Unit)? = null, onClear: (() -> Unit)? = null) {
    val kana = when (title) {
        "Most played" -> "愛聴"; "Played recently" -> "最近"; "New on this phone" -> "新着"; "Played online" -> "配信"; "Quick picks" -> "選曲"; "Up next in your mix" -> "次"
        else -> null
    }
    dev.asfakul.yumeiro.ui.components.YuSection(
        kana = kana, label = subtitle, title = title,
        modifier = Modifier.padding(start = 16.dp, end = 8.dp), top = 20.dp,
        action = if (onMore != null) tr(R.string.widget_open, "Open") else null, onAction = onMore,
    )
    if (onClear != null) Row(Modifier.fillMaxWidth().padding(end = 8.dp), horizontalArrangement = Arrangement.End) {
        androidx.compose.material3.TextButton(onClick = onClear, modifier = Modifier.testTag("music_history_clear")) {
            Text(tr(R.string.rh_clear, "Clear history"), color = LocalMtPalette.current.textSecondary, fontSize = 12.sp)
        }
    }
}

@Composable
private fun TrackShelf(title: String, subtitle: String, shelfTracks: List<AudioTrack>, currentId: String?, onPlay: (AudioTrack, List<AudioTrack>) -> Unit, onLongPress: ((AudioTrack) -> Unit)? = null, onClear: (() -> Unit)? = null) {
    val p = LocalMtPalette.current
    val tracks = remember(shelfTracks) { shelfTracks.distinctBy { it.id } }
    MixHeader(title, subtitle, onClear = onClear)
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(tracks, key = { title + it.id }) { t ->
            Column(Modifier.width(128.dp).clip(yuRound(14)).combinedClickable(onLongClick = onLongPress?.let { { it(t) } }) { onPlay(t, tracks) }.padding(bottom = 10.dp)) {
                TrackArtwork(artUri = t.albumArtUri, key = t.id, size = 128.dp, cornerRadius = 14.dp, contentDescription = t.album)
                Spacer(Modifier.height(6.dp))
                Text(t.title, style = MaterialTheme.typography.titleSmall, color = if (t.id == currentId) p.accent else p.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(t.artist, style = MaterialTheme.typography.bodySmall, color = p.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

