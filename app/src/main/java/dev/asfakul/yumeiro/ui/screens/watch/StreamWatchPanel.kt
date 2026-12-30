/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.watch

import dev.asfakul.yumeiro.ui.screens.video.onSizeChangedDp
import dev.asfakul.yumeiro.l10n.tr
import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.R
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.filled.PlayArrow
import dev.asfakul.yumeiro.stream.toVideoItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import dev.asfakul.yumeiro.stream.IncomingMedia
import dev.asfakul.yumeiro.stream.StreamRepository
import dev.asfakul.yumeiro.stream.StreamRequest
import dev.asfakul.yumeiro.ui.screens.online.PosterImage
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import dev.asfakul.yumeiro.ui.theme.yuRound

// Precompiled once (R15 audit): these ran a regex compile on every call.
private val RX_STREAMWATCHPANEL_HOT_1 = Regex("""[\[(].*?[\])]""")
private val RX_STREAMWATCHPANEL_HOT_2 = Regex("""[^\p{L}\p{N}]+""")

/** Channel list helpers (pure, unit tested). */
object StreamWatch {
    /**
     * r31c item 16: a source whose played link is not the one to save (a signed-in Telegram video plays from a
     * stream link and saves from its own download link) leaves its Download action here, keyed by the played link.
     */
    private val saveActions = java.util.concurrent.ConcurrentHashMap<String, (android.content.Context) -> Unit>()
    fun setSave(url: String, action: (android.content.Context) -> Unit) { if (saveActions.size > 64) saveActions.clear(); saveActions[url] = action }
    fun save(context: android.content.Context, base: StreamRequest, currentUrl: String) {
        val own = saveActions[currentUrl]
        if (own != null) own(context)
        // OL-4: the same Offline / Permanent popup as every other download.
        else dev.asfakul.yumeiro.ui.screens.downloads.StreamDownloadAsk.ask(context, base, base.pageUrl ?: currentUrl)
    }
    /**
     * UP-NEXT-1: the list a video that is NOT on the open Live TV playlist was opened from (a Telegram channel's
     * videos, ...). The watch page used to list the last Live TV playlist under "Up next on this list" for every
     * stream, so a Telegram or Yumix video recommended unrelated TV channels.
     */
    data class Queue(val label: String, val items: List<StreamRequest>)
    private val _queue = MutableStateFlow<Queue?>(null)
    val queue: StateFlow<Queue?> = _queue.asStateFlow()

    /** The caller opening [items] (one of them now) sets where "Up next" comes from. */
    fun setQueue(label: String, items: List<StreamRequest>) { _queue.value = Queue(label, items.distinctBy { it.url }) }

    /** Up next for [currentUrl]: the open playlist only if the video is on it, else the list it came from, else none. */
    fun upNext(playlist: List<StreamRequest>, queue: Queue?, currentUrl: String): List<StreamRequest> = when {
        playlist.any { it.url == currentUrl } -> playlist
        queue != null && queue.items.any { it.url == currentUrl } -> queue.items
        else -> emptyList()
    }

    /** Channels of the open playlist with the current one's group first. */
    fun ordered(channels: List<StreamRequest>, currentUrl: String): List<StreamRequest> {
        val group = channels.firstOrNull { it.url == currentUrl }?.group
        return channels.sortedBy { if (group != null && it.group == group) 0 else 1 }
    }

    fun neighbour(channels: List<StreamRequest>, currentUrl: String, step: Int): StreamRequest? {
        val i = channels.indexOfFirst { it.url == currentUrl }
        if (i < 0 || channels.size < 2) return null
        return channels[(i + step).mod(channels.size)]
    }

    private val QUALITY = Regex("""\b(uhd|fhd|hd|sd|hevc|h265|4k|8k|\d{3,4}p|backup|alt|server ?\d+|link ?\d+)\b""")

    /** Channel name without quality / backup tags, so "Sony HD" and "Sony (Backup)" match. */
    fun nameKey(title: String): String = title.lowercase()
        .replace(RX_STREAMWATCHPANEL_HOT_1, " ")
        .replace(QUALITY, " ")
        .replace(RX_STREAMWATCHPANEL_HOT_2, " ")
        .trim()

    /** Other links of the same channel in the playlist (the "servers" of a channel), current included. */
    fun alternatives(channels: List<StreamRequest>, currentUrl: String): List<StreamRequest> {
        val cur = channels.firstOrNull { it.url == currentUrl } ?: return emptyList()
        val key = nameKey(cur.displayTitle).ifBlank { return listOf(cur) }
        return channels.filter { nameKey(it.displayTitle) == key }.distinctBy { it.url }
    }

    /** Group + text filter for the channel list. */
    fun filter(channels: List<StreamRequest>, group: String?, query: String): List<IndexedValue<StreamRequest>> {
        val q = query.trim().lowercase()
        return channels.withIndex().filter { (_, c) ->
            (group == null || c.group == group) && (q.isEmpty() || q in c.displayTitle.lowercase() || q in (c.group ?: "").lowercase())
        }
    }

    fun play(context: android.content.Context, r: StreamRequest) {
        // UP-NEXT-1: a video from a non-playlist list (Telegram channel ...) opens as it did from its own page, not as
        // a Live TV channel (no Live recent entry, no channel folder).
        if (StreamRepository.playlist.value.none { it.url == r.url }) { IncomingMedia.open(context, r); return }
        IncomingMedia.open(context, r, recent = IncomingMedia.Recent.LIVE, folder = r.group)
    }

    // ---- Auto-zap for live channels: a channel that can't be opened hands over to the next. ----
    private val switches = ArrayDeque<Long>()
    const val MAX_AUTO_SWITCHES = 5
    const val AUTO_SWITCH_WINDOW_MS = 60_000L

    /** Whether another automatic switch is allowed (at most 5 a minute, so a dead list can't loop). */
    @Synchronized
    fun allowAutoSwitch(now: Long): Boolean {
        while (switches.isNotEmpty() && now - switches.first() > AUTO_SWITCH_WINDOW_MS) switches.removeFirst()
        if (switches.size >= MAX_AUTO_SWITCHES) return false
        switches.addLast(now)
        return true
    }

    @Synchronized
    internal fun resetAutoSwitch() { switches.clear(); failKey = null; failTried.clear() }

    /** F-14: how long the links already tried for one channel are remembered. */
    const val FAILOVER_WINDOW_MS = 2L * 60 * 1000
    private var failKey: String? = null
    private var failAt = 0L
    private val failTried = HashSet<String>()

    /**
     * F-14 (ADR-040): the next link of the same channel after [failedUrl] dies, each link once per round
     * (Kodi PVR and TiviMate-style players fail over to backup URLs the same way). Null when every link of
     * the channel has failed in the last [FAILOVER_WINDOW_MS], or the channel has only one link.
     */
    @Synchronized
    fun failoverSource(channels: List<StreamRequest>, failedUrl: String, now: Long): StreamRequest? {
        val alts = alternatives(channels, failedUrl)
        if (alts.size < 2) return null
        val key = nameKey(alts.first { it.url == failedUrl }.displayTitle)
        if (key != failKey || now - failAt > FAILOVER_WINDOW_MS) { failKey = key; failTried.clear() }
        failAt = now
        failTried += failedUrl
        val from = alts.indexOfFirst { it.url == failedUrl }
        val next = (1 until alts.size).map { alts[(from + it) % alts.size] }.firstOrNull { it.url !in failTried } ?: return null
        failTried += next.url
        return next
    }

    /** F-14: plays the channel's next link; false when there is none (then Auto-zap or the error card). */
    fun failover(context: android.content.Context, failedUrl: String): Boolean {
        if (!dev.asfakul.yumeiro.FeatureFlags.on(context, dev.asfakul.yumeiro.FeatureFlags.Flag.LIVE_FAILOVER)) return false
        val list = StreamRepository.playlist.value
        val next = failoverSource(list, failedUrl, System.currentTimeMillis()) ?: return false
        val n = alternatives(list, failedUrl).indexOfFirst { it.url == next.url } + 1
        dev.asfakul.yumeiro.ui.components.AppMessages.error(context, "This source isn't working — trying source $n")
        play(context, next)
        return true
    }

    /** Called when [failedUrl] couldn't be played: opens the next channel when Auto-zap is on. */
    fun autoSwitch(context: android.content.Context, failedUrl: String): Boolean {
        WatchPrefs.init(context)
        if (!WatchPrefs.autoNext.value) return false
        val list = StreamRepository.playlist.value
        val next = neighbour(list, failedUrl, 1) ?: return false
        if (!allowAutoSwitch(System.currentTimeMillis())) return false
        dev.asfakul.yumeiro.ui.components.AppMessages.error(context, "This channel isn't available — playing ${next.displayTitle}")
        play(context, next)
        return true
    }
}

/**
 * G8-TV7A: Download for a link / website video when the watch page is not docked (TV, landscape phone,
 * fullscreen). Same action and checks as the watch page's Download; shown with the player controls.
 */
@Composable
fun androidx.compose.foundation.layout.BoxScope.StreamPlayerOverlay(controlsVisible: Boolean, currentUrl: String) {
    val context = LocalContext.current
    val channels by StreamRepository.playlist.collectAsState()
    val base = remember(currentUrl, channels) { channels.firstOrNull { it.url == currentUrl } ?: StreamRepository.requestFor(currentUrl) }
    if (base == null || !dev.asfakul.yumeiro.stream.StreamDownload.canSave(base)) return
    val docked = dev.asfakul.yumeiro.ui.screens.video.LocalPlayerDocked.current
    androidx.compose.animation.AnimatedVisibility(
        visible = controlsVisible && !docked, enter = androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut(),
        modifier = Modifier.align(Alignment.TopEnd),
    ) {
        // r42: an AnymeX compact tile at the end of the top bar (see OnlinePlayerOverlay).
        val density = androidx.compose.ui.platform.LocalDensity.current
        androidx.compose.runtime.DisposableEffect(Unit) { onDispose { dev.asfakul.yumeiro.ui.screens.video.PlayerTopReserve.width.value = 0.dp } }
        dev.asfakul.yumeiro.ui.screens.video.PlayerTray(
            Modifier.statusBarsPadding().padding(top = 10.dp, end = 16.dp).testTag("stream_player_bar")
                .then(Modifier.onSizeChangedDp(density) { dev.asfakul.yumeiro.ui.screens.video.PlayerTopReserve.width.value = it }),
        ) {
            dev.asfakul.yumeiro.ui.screens.video.PlayerTile(Icons.Default.Download, tr(R.string.download, "Download"), {
                StreamWatch.save(context, base, currentUrl)
            }, "stream_watch_download", slot = dev.asfakul.yumeiro.ui.screens.video.ActionRowSize.Width, slotHeight = dev.asfakul.yumeiro.ui.screens.video.ActionRowSize.Height)
        }
    }
}

/**
 * Yumeiro watch page for the Stream tab: moon-dial toggles (Dim, Autoplay, Auto-zap, previous /
 * next), the source card (other links of the same channel + open-as modes), quick actions, then
 * the channel list with search, group capsules and numbered rows.
 */
@Composable
fun StreamWatchPanel(currentUrl: String, title: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val playlistAll by StreamRepository.playlist.collectAsState()
    val queue by StreamWatch.queue.collectAsState()
    // UP-NEXT-1: only the list this video belongs to (Live TV playlist, or the list it was opened from).
    val channels = remember(playlistAll, queue, currentUrl) { StreamWatch.upNext(playlistAll, queue, currentUrl) }
    val inPlaylist = playlistAll.any { it.url == currentUrl }
    val playlistName by StreamRepository.playlistName.collectAsState()
    val base = remember(currentUrl, channels) { channels.firstOrNull { it.url == currentUrl } ?: StreamRepository.requestFor(currentUrl) }
    val groups = remember(channels) { channels.mapNotNull { it.group?.takeIf(String::isNotBlank) }.distinct() }
    var group by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var groupSheet by remember { mutableStateOf(false) }
    val list = remember(channels, group, query) { StreamWatch.filter(channels, group, query).take(600) }
    val alternatives = remember(channels, currentUrl) { StreamWatch.alternatives(channels, currentUrl) }
    val p = LocalMtPalette.current
    val listState = rememberLazyListState()
    val playlistId by StreamRepository.playlistId.collectAsState()
    val guide by androidx.compose.runtime.produceState<dev.asfakul.yumeiro.stream.EpgGuide.Guide?>(null, playlistId, inPlaylist) {
        if (!inPlaylist || !dev.asfakul.yumeiro.FeatureFlags.on(context, dev.asfakul.yumeiro.FeatureFlags.Flag.LIVE_GUIDE)) return@produceState
        val id = playlistId ?: return@produceState
        val url = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { dev.asfakul.yumeiro.stream.PlaylistStore.epgUrl(context, id) } ?: return@produceState
        value = dev.asfakul.yumeiro.stream.EpgGuide.guide(context, url)
    }
    val minute by androidx.compose.runtime.produceState(System.currentTimeMillis() / 60_000L) {
        while (true) { kotlinx.coroutines.delay(60_000L - System.currentTimeMillis() % 60_000L); value = System.currentTimeMillis() / 60_000L }
    }

    if (groupSheet) dev.asfakul.yumeiro.ui.components.FilterSheet(
        onDismiss = { groupSheet = false }, onReset = if (group != null) ({ group = null }) else null, resultCount = list.size, tag = "stream_watch_filter_sheet",
    ) {
        dev.asfakul.yumeiro.ui.components.FilterGroup(tr(R.string.group, "Group"), "stream_watch_groups") {
            dev.asfakul.yumeiro.ui.components.FilterPill(tr(R.string.all, "All"), group == null, { group = null })
            groups.take(80).forEach { g -> dev.asfakul.yumeiro.ui.components.FilterPill(g, group == g, { group = g }) }
        }
    }
    Box(modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().testTag("stream_watch_panel"), state = listState, contentPadding = PaddingValues(bottom = 32.dp)) {
            item(key = "title") {
                val format = base?.resolvedFormat()?.label
                WatchTitle(
                    title = title,
                    overline = listOfNotNull(tr(R.string.sports_live, "Live").takeIf { inPlaylist }, base?.group).joinToString(" · "),
                    meta = listOfNotNull(format, playlistName?.takeIf { inPlaylist }?.let { "from $it" }).joinToString(" · ").ifBlank { null },
                )
                PlaybackFactsRow()
                // F-15: what is on now and next, from the playlist's TV guide (url-tvg).
                val (on, next) = remember(guide, base, minute) { base?.let { guide?.nowNext(it, minute * 60_000L) } ?: (null to null) }
                if (on != null || next != null) {
                    val fmt = remember { java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT) }
                    Text(
                        listOfNotNull(on?.let { tr(R.string.now_until, "Now: %1\$s (until %2\$s)", it.title, fmt.format(java.util.Date(it.stop))) }, next?.let { tr(R.string.next_3, "Next %1\$s: %2\$s", fmt.format(java.util.Date(it.start)), it.title) }).joinToString("  ·  "),
                        color = TextTertiary, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).testTag("stream_watch_guide"),
                    )
                }
            }
            // R28 item 7: Share, Copy link and Download sit right under the title, not after the source box.
            item(key = "actions") {
                WatchActionsRow {
                    WatchAction(Icons.Default.Share, tr(R.string.share, "Share"), "stream_watch_share") {
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "$title\n$currentUrl")
                        runCatching { context.startActivity(Intent.createChooser(send, tr(R.string.share_stream, "Share stream")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }
                    WatchAction(Icons.Default.ContentCopy, tr(R.string.copy_link, "Copy link"), "stream_watch_copy") {
                        context.getSystemService(android.content.ClipboardManager::class.java)
                            ?.setPrimaryClip(android.content.ClipData.newPlainText(tr(R.string.stream_link, "Stream link"), currentUrl))
                        dev.asfakul.yumeiro.ui.components.AppMessages.success(context, tr(R.string.link_copied, "Link copied"))
                    }
                    // BUG-7 7a: links and website videos can be saved from the player, as on the Play link page.
                    if (base != null && dev.asfakul.yumeiro.stream.StreamDownload.canSave(base)) {
                        WatchAction(Icons.Default.Download, tr(R.string.download, "Download"), "stream_watch_download") {
                            StreamWatch.save(context, base, currentUrl)
                        }
                    }
                    WatchAction(Icons.AutoMirrored.Filled.OpenInNew, tr(R.string.other_player, "Other player"), "stream_watch_external") {
                        val i = Intent(Intent.ACTION_VIEW).setDataAndType(android.net.Uri.parse(currentUrl), "video/*").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        runCatching { context.startActivity(Intent.createChooser(i, tr(R.string.open_with, "Open with")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }
                    // r31 §10: Dim, Autoplay, Auto-zap and previous / next channel sit in the three-dot menu.
                    WatchMoreMenu(
                        onPrevious = if (channels.size > 1) ({ StreamWatch.neighbour(channels, currentUrl, -1)?.let { StreamWatch.play(context, it) } }) else null,
                        onNext = if (channels.size > 1) ({ StreamWatch.neighbour(channels, currentUrl, 1)?.let { StreamWatch.play(context, it) } }) else null,
                        autoNextLabel = tr(R.string.watch_auto_zap, "Auto-zap"),
                        modifier = Modifier.weight(1f),
                        button = { openMenu -> androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth()) { WatchBarSegment(Icons.Default.MoreHoriz, tr(R.string.more, "More"), "watch_more", onClick = openMenu) } },
                    )
                }
            }
            if (base != null && alternatives.size > 1) item(key = "servers") {
                val rows = buildList {
                    if (alternatives.size > 1) add(
                        WatchServerRow(tr(R.string.sources_for_this_channel, "Sources for this channel"), Icons.Default.LiveTv, alternatives.mapIndexed { i, alt ->
                            WatchServer(tr(R.string.source_3, "Source %1\$s", i + 1), alt.url == currentUrl, "stream_server_link",
                                detail = listOfNotNull(alt.resolvedFormat().label, runCatching { android.net.Uri.parse(alt.url).host }.getOrNull()?.removePrefix("www.")).joinToString(" · ")) { StreamWatch.play(context, alt) }
                        })
                    )
                    // r39 item 44: no "Open it as" profiles; the player picks headers, decoder and recovery on its own.
                }
                WatchServerBox(
                    watching = title,
                    hint = tr(R.string.stuck_on_black_tap_another_source_3, "Stuck on black? Tap another source. YumePlus already retries each one on its own and remembers what works."),
                    rows = rows,
                )
            }
            if (channels.isNotEmpty()) {
                item(key = "label") {
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(if (inPlaylist) tr(R.string.channels_2, "Channels") else tr(R.string.videos, "Videos"), color = p.accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                            Text(if (inPlaylist) tr(R.string.up_next_on_this_list, "Up next on this list") else "Up next from ${queue?.label.orEmpty()}", color = dev.asfakul.yumeiro.ui.theme.PageInk, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        }
                        Text("${channels.size}", color = p.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        // GROUP C catch-all: search and the group filter are icons; the field and the group list open on demand.
                        dev.asfakul.yumeiro.ui.components.SearchIconButton(searchOpen || query.isNotEmpty(), {
                            if (searchOpen || query.isNotEmpty()) { searchOpen = false; query = "" } else searchOpen = true
                        }, "stream_watch_search_open", if (inPlaylist) tr(R.string.find_a_channel, "Find a channel") else tr(R.string.find_a_video, "Find a video"))
                        if (groups.size > 1) dev.asfakul.yumeiro.ui.components.FilterIconButton(if (group != null) 1 else 0, { groupSheet = true }, "stream_watch_filter", tr(R.string.filter_by_group, "Filter by group"))
                    }
                }
                if (searchOpen || query.isNotEmpty()) item(key = "search") {
                    dev.asfakul.yumeiro.ui.components.HeaderSearchField(true, query, { query = it }, if (inPlaylist) tr(R.string.find_a_channel, "Find a channel") else tr(R.string.find_a_video, "Find a video"), "stream_watch_search", horizontalPadding = 12.dp)
                }
                if (list.isEmpty()) item(key = "none") {
                    Text(tr(R.string.no_channel_matches, "No channel matches \"%1\$s\".", query), color = TextTertiary, fontSize = 13.sp, modifier = Modifier.padding(16.dp))
                }
                items(list.size, key = { "ch_" + list[it].index + list[it].value.url }) { k ->
                    val (i, ch) = list[k]
                    ChannelRow(i + 1, ch, playing = ch.url == currentUrl, striped = k % 2 == 1) { StreamWatch.play(context, ch) }
                }
            } else if (playlistAll.isEmpty() && queue == null) {
                item(key = "empty") {
                    Text(
                        stringResource(R.string.open_an_m3u_playlist_in_videos),
                        color = TextTertiary, fontSize = 13.sp, modifier = Modifier.padding(16.dp),
                    )
                }
            }
        }
        WatchLightsOverlay()
    }
    // GROUP C: the opened search field is a list item below the player controls; on a phone it could sit under
    // the fold, so opening search brings the "Channels" label and the field to the top (run 45761412243).
    val reduce = dev.asfakul.yumeiro.ui.components.reducedMotion()
    androidx.compose.runtime.LaunchedEffect(searchOpen) {
        if (!searchOpen || channels.isEmpty()) return@LaunchedEffect
        val label = 2 + (if (base != null) 1 else 0) // title, actions, [servers], then the label (r31: no control bar item)
        if (reduce) listState.scrollToItem(label) else listState.animateScrollToItem(label)
    }
    // Bring the playing channel into view when the page opens.
    androidx.compose.runtime.LaunchedEffect(currentUrl) {
        val k = list.indexOfFirst { it.value.url == currentUrl }
        val fixed = 2 + (if (base != null) 1 else 0) + (if (searchOpen || query.isNotEmpty()) 1 else 0)
        if (k > 3) listState.scrollToItem(fixed + k - 2)
    }
}

/** Channel row: number, logo, name; the playing one gets an accent bar and play icon. */
@Composable
private fun ChannelRow(number: Int, ch: StreamRequest, playing: Boolean, striped: Boolean, onClick: () -> Unit) {
    val p = LocalMtPalette.current
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (playing) p.accent.copy(alpha = 0.14f) else if (striped) dev.asfakul.yumeiro.ui.theme.PageInk.copy(alpha = 0.025f) else Color.Transparent)
            .clickable(enabled = !playing, onClick = onClick)
            .height(androidx.compose.foundation.layout.IntrinsicSize.Min)
            .testTag("stream_watch_channel"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(3.dp).fillMaxHeight().background(if (playing) p.accent else Color.Transparent))
        Text(
            "$number", color = if (playing) p.accent else dev.asfakul.yumeiro.ui.theme.PageInk.copy(alpha = 0.45f), fontSize = 13.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.width(48.dp).padding(start = 10.dp),
        )
        Box(
            Modifier.padding(vertical = 7.dp).size(width = 56.dp, height = 36.dp).clip(yuRound(8)).background(dev.asfakul.yumeiro.ui.theme.PageInk.copy(alpha = 0.06f)),
            contentAlignment = Alignment.Center,
        ) {
            if (ch.logoUrl != null) PosterImage(ch.logoUrl, emptyMap(), Modifier.fillMaxSize().padding(4.dp), Icons.Default.LiveTv)
            else Icon(Icons.Default.LiveTv, null, tint = TextTertiary, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text(ch.displayTitle, color = if (playing) p.accent else TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val sub = listOfNotNull(if (playing) tr(R.string.now_playing, "Now playing") else null, ch.group).joinToString(" · ")
            if (sub.isNotBlank()) Text(sub, color = TextTertiary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (playing) Icon(Icons.Default.PlayArrow, stringResource(R.string.now_playing), tint = p.accent, modifier = Modifier.padding(end = 14.dp).size(20.dp))
        else Spacer(Modifier.width(14.dp))
    }
}
