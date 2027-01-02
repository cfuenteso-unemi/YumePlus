/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.online

import dev.asfakul.yumeiro.online.download.DownloadPolicy

import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.statusBars
import dev.asfakul.yumeiro.ui.components.tabSwipe
import androidx.compose.foundation.verticalScroll
import dev.asfakul.yumeiro.l10n.tr
import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.ui.screens.watch.WatchBarSegment
import dev.asfakul.yumeiro.ui.screens.watch.WatchLightsOverlay
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import dev.asfakul.yumeiro.ui.components.GlassOutlinedButton as OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import kotlinx.coroutines.launch
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.OnlineHistory
import dev.asfakul.yumeiro.online.OnlineSession
import dev.asfakul.yumeiro.online.SourceTrace
import kotlinx.coroutines.flow.map
import dev.asfakul.yumeiro.ui.screens.watch.WatchScreenStatus
import androidx.compose.foundation.layout.heightIn
import dev.asfakul.yumeiro.ui.theme.OnAccent
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.yuRound

private enum class Panel { EPISODES, SOURCES, SUBTITLES }

private fun animePlayerLayout(state: OnlineSession.State): Boolean =
    state.detail.type.startsWith("Anime", ignoreCase = true) ||
        state.detail.type.equals("OVA", ignoreCase = true) ||
        ExtensionManager.provider(state.api)?.let(dev.asfakul.yumeiro.online.OtherSources::isAniyomi) == true

private fun animeSourceIndices(state: OnlineSession.State): List<Int> {
    val names = state.links.mapTo(HashSet()) { it.via ?: state.api }.filterTo(HashSet()) { name ->
        ExtensionManager.provider(name)?.let(dev.asfakul.yumeiro.online.OtherSources::isAniyomi) == true
    }
    return state.links.indices.filter { (state.links[it].via ?: state.api) in names }
}

private fun sourceCaption(api: String): String {
    if (api == OnlineSession.SAVED_VIA) return api
    val family = ExtensionManager.provider(api)?.let(dev.asfakul.yumeiro.online.SourceTrace::family)
        ?: "Streaming"
    return SourceTrace.caption(api, family)
}

@Composable
private fun OriginStatus(state: OnlineSession.State, onSearch: () -> Unit) {
    val api = state.api
    val trace = state.trace
    val row = if (trace == null) null else remember(trace, api) {
        trace.changes.map { trace.row(api) }
    }.collectAsState(initial = trace.row(api)).value
    val hasVideo = remember(state.links, state.held, api) {
        fun fromOrigin(link: dev.asfakul.yumeiro.online.OnlineLink) =
            (link.via ?: api) == api && !link.audioOnly
        state.links.any(::fromOrigin) || state.held.any(::fromOrigin)
    }
    if (hasVideo || (row?.count ?: 0) > 0 || state.data == null || ExtensionManager.provider(api) == null) return
    dev.asfakul.yumeiro.ui.screens.watch.OriginRetryCard(
        name = row?.caption ?: sourceCaption(api),
        pending = if (row != null) row.elapsed == null else !state.linksDone && !state.ownDone,
        searching = state.ownSearching,
        onSearch = onSearch,
    )
}

private val resolutionSuffix = Regex("""(?i)\b(?:\d{3,4}p|4k)\b""")
private val serverAudioTag = Regex("""(?i)\b(?:sub|dub)\b""")
private val serverSeparators = charArrayOf(' ', '·', '-', '[', ']', '(', ')', '|', ':')

private fun serverName(link: dev.asfakul.yumeiro.online.OnlineLink): String {
    fun clean(text: String) = serverAudioTag.replace(resolutionSuffix.replace(text, ""), "")
        .trim(*serverSeparators)
    return clean(link.name).ifBlank { clean(link.source) }
}

private fun serverOrder(state: OnlineSession.State, indices: List<Int>): List<Int> =
    indices.groupBy { index ->
        val link = state.links[index]
        (link.via ?: state.api) to serverName(link)
    }.values.flatMap { group -> group.sortedByDescending { state.links[it].quality } }

private fun serverTitle(link: dev.asfakul.yumeiro.online.OnlineLink, audio: String?): String =
    listOfNotNull(audio, serverName(link), link.qualityLabel).filter { it.isNotBlank() }.distinctBy { it.lowercase() }.joinToString(" · ")

/** Over-video panel fill: the dark theme surface (player runs in ForceDarkTheme). */
private val PanelColor: Color @Composable @androidx.compose.runtime.ReadOnlyComposable get() = dev.asfakul.yumeiro.ui.theme.PlayerPanelTone
private val ChipColor = Color.White.copy(alpha = 0.14f)

/**
 * Text colour of the Episodes / Sources / Subtitles lists. White over video; the theme's own
 * text colour when the same lists open as a sheet from the (themed) watch page.
 */
private val LocalPanelInk = androidx.compose.runtime.staticCompositionLocalOf { Color.White }

/** Online controls drawn over the video player: Episodes, Sources, Sub/Dub, Next. */
@Composable
fun BoxScope.OnlinePlayerOverlay(controlsVisible: Boolean, player: dev.asfakul.yumeiro.ui.screens.video.PlayerHandle, onClosePlayer: () -> Unit) {
    val context = LocalContext.current
    val s by OnlineSession.state.collectAsState()
    val state = s ?: return
    val positionMs = player.positionMs
    var panel by remember { mutableStateOf<Panel?>(null) }
    val savedDownload = currentSavedDownload(state)
    PlayerDownloadSheetHost(state)
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { PlayerDownload.open.value = false } }

    // The session is finding new links while this player is still mounted (next episode, Sub/Dub
    // switch, all links refused → fresh links or the site's own page). The old source is stopped
    // and the status is shown inside the player, so the user never stares at a dead black surface.
    if (state.phase != OnlineSession.Phase.PLAYING) {
        LaunchedEffect(state.phase, state.index, state.version) { player.pause() }
        androidx.compose.foundation.layout.BoxWithConstraints(
            Modifier.matchParentSize().background(Color.Black)
                .clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) {}
                .testTag("online_player_resolving"),
        ) {
            // r53 item 13 (owner: "switching episode in the player shows only the number and title, no banner"): the
            // episode's still (else the show's banner, else its poster) fills the layer behind the status, fetched with
            // the source's image headers — the same picture the up-next card uses.
            val ep = state.episode
            val art = remember(ep?.data, ep?.posterUrl, state.detail.url) { OnlineSession.upNextArt(ep?.posterUrl, state.detail.backgroundUrl, state.detail.posterUrl) }
            val model = remember(art, state.detail.posterHeaders) {
                val h = state.detail.posterHeaders
                if (art == null || h.isEmpty()) art else coil.request.ImageRequest.Builder(context).data(art).apply { h.forEach { (k, v) -> runCatching { addHeader(k, v) } } }.build()
            }
            if (model != null) {
                coil.compose.AsyncImage(
                    model = model, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.matchParentSize().testTag("online_switch_art"),
                )
                Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.62f)))
            }
            // The floating mini player is too small for the status card: a spinner is enough there.
            if (maxWidth >= 260.dp) CompactResolve(state, onClose = onClosePlayer)
            else dev.asfakul.yumeiro.ui.components.YuLoader(Modifier.align(Alignment.Center), size = 40.dp, color = SpotifyGreen)
        }
        return
    }
    BackHandler(enabled = panel != null) { panel = null }

    LaunchedEffect(state.phase, state.index, state.version, state.detail.url) {
        val next = state.index + 1
        if (state.phase == OnlineSession.Phase.PLAYING && state.index >= 0 && DownloadPolicy.enabled(context, "ahead") &&
            !dev.asfakul.yumeiro.security.Privacy.incognito.value) {
            val episode = state.episodes.getOrNull(next) ?: return@LaunchedEffect
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                dev.asfakul.yumeiro.online.download.OnlineDownloads.enqueueEpisodes(
                    context, state.detail, state.version, listOf(next to episode))
            }
        }
    }
    androidx.compose.runtime.DisposableEffect(state.detail.api, state.detail.url, state.episode?.data) {
        onDispose {
            val data = state.episode?.data ?: state.detail.playData
            if (data != null && DownloadPolicy.enabled(context, "finished") &&
                !dev.asfakul.yumeiro.security.Privacy.incognito.value &&
                dev.asfakul.yumeiro.online.OnlineHistory.progressOf(state.detail.api, data)?.finished == true) {
                dev.asfakul.yumeiro.online.download.OnlineDownloads.removeWatched(
                    context, state.detail.api, setOf(data), "finished", state.detail.url)
            }
        }
    }
    // Anime: AniSkip intro / outro button (or automatic skip).
    LaunchedEffect(state.videoId, state.phase) {
        if (state.phase == OnlineSession.Phase.PLAYING) dev.asfakul.yumeiro.online.anime.AnimeSync.load(context, state.detail, state.episode, state.index, player.durationMs())
    }
    SkipButton(player, controlsVisible)

    // r37 item 17: a link that plays without sound moves to the next source by itself (once per link).
    LaunchedEffect(state.videoId, state.linkIndex) {
        dev.asfakul.yumeiro.player.SilenceWatch.reset()
        if (state.detail.kind == dev.asfakul.yumeiro.online.OnlineKind.LIVE) return@LaunchedEffect
        val sw = dev.asfakul.yumeiro.player.SilenceWatch
        android.util.Log.i("SilenceWatch", "watching ${state.link?.name}")
        while (true) {
            kotlinx.coroutines.delay(1_000)
            if (sw.heardSound) break
            val d = dev.asfakul.yumeiro.player.PlaybackDiagnostics.state.value
            if (d.state != "READY" || d.live) continue
            val v = sw.decide(d.firstFrame, d.audioTracks, player.positionMs(), sw.heardMs, sw.heardSound) ?: continue
            android.util.Log.w("SilenceWatch", "$v on ${state.link?.name}")
            OnlineSession.silentSource(context, player.positionMs(), state.videoId)
            break
        }
    }

    // Docked on the watch page: the page below the player already has these actions.
    val docked = dev.asfakul.yumeiro.ui.screens.video.LocalPlayerDocked.current
    val animeLayout = animePlayerLayout(state)
    // r42: AnymeX keeps its top tools as compact icon tiles at the end of the top bar, not as a second row of labelled
    // pills under it. The tray sits level with Back and publishes its width so the title ends before it.
    val barShown = controlsVisible && panel == null && !docked
    val density = androidx.compose.ui.platform.LocalDensity.current
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose {
        dev.asfakul.yumeiro.ui.screens.video.PlayerTopReserve.width.value = 0.dp
        dev.asfakul.yumeiro.ui.screens.video.PlayerBottomExtras.items.value = emptyList()
    } }
    // r50 item 6 (owner: "the buttons beside the title collapse while the controls hide"): the reserved width used to
    // drop to 0 the moment the controls started hiding, so the title and its buttons jumped sideways while fading. It
    // is kept until the player closes.
    // r50 item 8: the shared Subtitles dialog's "Search online" opens this player's own subtitle search.
    // r73 item 54 (StreamLah #44): "Bookmark this moment" in the More menu; the title page lists the moments.
    val live = state.detail.kind == dev.asfakul.yumeiro.online.OnlineKind.LIVE
    androidx.compose.runtime.DisposableEffect(live) {
        dev.asfakul.yumeiro.ui.screens.video.PlayerMomentHook.bookmark.value = if (live) null else ({
            OnlineSession.state.value?.let { s ->
                val m = dev.asfakul.yumeiro.online.MomentBookmarks.add(context, s, player.positionMs())
                dev.asfakul.yumeiro.ui.components.AppMessages.success(context,
                    tr(R.string.bookmarked_moment, "Bookmarked %1\$s", dev.asfakul.yumeiro.online.MomentBookmarks.line(m)))
            }
            Unit
        })
        onDispose { dev.asfakul.yumeiro.ui.screens.video.PlayerMomentHook.bookmark.value = null }
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        dev.asfakul.yumeiro.ui.screens.video.PlayerSubtitleHooks.searchOnline.value = { panel = Panel.SUBTITLES }
        onDispose { dev.asfakul.yumeiro.ui.screens.video.PlayerSubtitleHooks.searchOnline.value = null }
    }
    AnimatedVisibility(visible = barShown, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.TopEnd)) {
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.statusBars.union(androidx.compose.foundation.layout.WindowInsets.displayCutout)).padding(top = 10.dp, end = 16.dp)) { // r48 items 6/13: clear of the notch
        dev.asfakul.yumeiro.ui.screens.video.PlayerTray(
            Modifier.widthIn(max = maxWidth * 0.5f).horizontalScroll(rememberScrollState()).testTag("online_player_bar")
                .onSizeChanged { dev.asfakul.yumeiro.ui.screens.video.PlayerTopReserve.width.value = with(density) { it.width.toDp() } },
        ) {
            val castOk by androidx.compose.runtime.remember { dev.asfakul.yumeiro.cast.CastSupport.ready(context) }.collectAsState()
            val other = if (state.detail.versions.size > 1) state.detail.versions.firstOrNull { it != state.version } else null
            val actions = buildList {
                if (state.episodes.size > 1) add(PlayerAction(PlayerActions.EPISODES, Icons.AutoMirrored.Filled.List, state.episode?.let { e -> listOfNotNull(e.season?.let { "S$it" }, e.episode?.let { "E$it" }).joinToString("").ifBlank { tr(R.string.episodes, "Episodes") } } ?: tr(R.string.episodes, "Episodes"), "online_player_episodes") { panel = Panel.EPISODES })
                if (state.hasNext) add(PlayerAction(PlayerActions.NEXT, Icons.Default.SkipNext, tr(R.string.next, "Next"), "online_player_next") { OnlineSession.next(context) })
                // r50 item 8 (owner: "quality and source share one icon; source doesn't tell dub from sub; subtitles have two CC
                // icons"): Sources has its own icon and names the Sub / Dub it plays; Sub / Dub switching has a voice icon (it
                // looked like translation); subtitles are the one Subtitles button of the player (tracks, search, translate).
                if (state.links.isNotEmpty()) add(PlayerAction(PlayerActions.SOURCES, Icons.Default.VideoLibrary,
                    PlayerActions.sourceLabel(tr(R.string.source_2, "Source %1\$s/%2\$s", state.linkIndex + 1, state.links.size), state.version, state.detail.versions.size),
                    "online_player_sources") { panel = Panel.SOURCES })
                if (other != null) add(PlayerAction(PlayerActions.VERSION, Icons.Default.RecordVoiceOver, "${state.version.ifBlank { "Default" }} → ${other.ifBlank { "Default" }}", "online_player_version") { OnlineSession.switchVersion(context, other) })
                if (castOk && state.link != null) add(PlayerAction(PlayerActions.CAST, Icons.Default.Cast, tr(R.string.cast, "Cast"), "online_player_cast") { castCurrent(context, state, player) })
                if (state.link != null && state.detail.kind != dev.asfakul.yumeiro.online.OnlineKind.LIVE) add(PlayerAction(PlayerActions.DOWNLOAD,
                    if (savedDownload != null) Icons.Default.DownloadDone else Icons.Default.Download,
                    if (savedDownload != null) tr(R.string.downloaded_2, "Downloaded") else tr(R.string.download, "Download"),
                    "online_player_download") {
                    if (savedDownload != null) PlayerDownload.open.value = true else askDownloadCurrent(context, state)
                })
            }
            if (dev.asfakul.yumeiro.FeatureFlags.isOn(dev.asfakul.yumeiro.FeatureFlags.Flag.PLAYER_ACTION_ROW)) {
                // r44 N14: Sources, Subtitles, Version, Cast and Download stay level with the title; Episodes and Next
                // open the row under the seek bar ([dev.asfakul.yumeiro.ui.screens.video.PlayerBottomExtras]).
                // r48 item 10: full screen already has the Next button beside play; the row's second Next went.
                val extrasOff by dev.asfakul.yumeiro.player.VideoPrefs.extrasOff.collectAsState()
                val (down, up) = PlayerActions.rowActions(actions, centreNextShown = dev.asfakul.yumeiro.player.VideoPrefs.Extra.PREV_NEXT !in extrasOff)
                    .partition { it.key in PlayerActions.ROW_BOTTOM }
                if (animeLayout && up.size > 1) PlayerMoreChip(up)
                else up.forEach { a -> PlayerBarTile(a.icon, a.label, a.tag, a.onClick) }
                val extras = down.map { dev.asfakul.yumeiro.ui.screens.video.PlayerExtra(it.icon, it.label, it.tag, it.onClick) }
                androidx.compose.runtime.SideEffect {
                    val cur = dev.asfakul.yumeiro.ui.screens.video.PlayerBottomExtras.items.value
                    if (cur.map { it.tag to it.label } != extras.map { it.tag to it.label }) dev.asfakul.yumeiro.ui.screens.video.PlayerBottomExtras.items.value = extras
                }
            } else if (dev.asfakul.yumeiro.FeatureFlags.isOn(dev.asfakul.yumeiro.FeatureFlags.Flag.PLAYER_ESSENTIALS)) {
                // OWN-19: Episodes and Next stay on screen; the rest is one tap away under More.
                val (shown, more) = PlayerActions.split(actions)
                shown.forEach { a -> PlayerBarTile(a.icon, a.label, a.tag, a.onClick) }
                if (more.isNotEmpty()) PlayerMoreChip(more)
            } else actions.sortedBy { PlayerActions.OLD_ORDER.indexOf(it.key) }.forEach { a -> PlayerBarTile(a.icon, a.label, a.tag, a.onClick) }
        }
        }
    }

    // Switching episode / version inside the player.
    if (state.phase != OnlineSession.Phase.PLAYING) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.72f)).clickable(remember { MutableInteractionSource() }, null) {}, contentAlignment = Alignment.Center) {
            if (docked) CompactResolve(state, onClose = onClosePlayer) else ResolveCard(state, onClose = onClosePlayer, inPlayer = true)
        }
    }

    AnimatedVisibility(
        visible = panel != null, enter = slideInHorizontally { it } + fadeIn(), exit = slideOutHorizontally { it } + fadeOut(),
        modifier = Modifier.align(Alignment.CenterEnd),
    ) {
        Surface(color = PanelColor, shape = RoundedCornerShape(topStart = 22.dp, bottomStart = 22.dp), modifier = Modifier.fillMaxHeight().widthIn(max = 380.dp).fillMaxWidth(0.86f).testTag("online_player_panel")) {
            Column(Modifier.statusBarsPadding().navigationBarsPadding().padding(top = 8.dp)) {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    listOf(Panel.EPISODES to tr(R.string.episodes, "Episodes"), Panel.SOURCES to "Sources", Panel.SUBTITLES to tr(R.string.subtitles, "Subtitles")).forEach { (p, label) ->
                        if (p == Panel.EPISODES && state.episodes.size <= 1) return@forEach
                        val sel = panel == p
                        Text(label, color = if (sel) Color.White else Color.White.copy(alpha = 0.55f), fontWeight = FontWeight.Bold, fontSize = 16.sp,
                            modifier = Modifier.clip(yuRound(10)).clickable { panel = p }.padding(horizontal = 8.dp, vertical = 8.dp))
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = { panel = null }) { Icon(Icons.Default.Close, stringResource(R.string.close), tint = Color.White) }
                }
                when (panel) {
                    Panel.EPISODES -> EpisodesPanel(state) { i -> panel = null; OnlineSession.playEpisode(context, i) }
                    Panel.SOURCES -> SourcesPanel(state, player.selectAudio) { i -> panel = null; OnlineSession.switchSource(context, i, positionMs()) }
                    Panel.SUBTITLES -> SubtitlesPanel(state, positionMs) { sub -> panel = null; OnlineSession.addSubtitle(context, sub, positionMs()) }
                    null -> {}
                }
            }
        }
    }
}

/** OWN-19: one action of the online player's chip row. */
internal class PlayerAction(val key: String, val icon: androidx.compose.ui.graphics.vector.ImageVector, val label: String, val tag: String, val onClick: () -> Unit)

/** OWN-19: which online-player actions stay on the full-screen row and which go under More. Pure. */
internal object PlayerActions {
    const val EPISODES = "episodes"; const val NEXT = "next"; const val SOURCES = "sources"; const val SUBTITLES = "subtitles"
    const val VERSION = "version"; const val CAST = "cast"; const val DOWNLOAD = "download"
    /**
     * In the row under the seek bar: what people use while watching. r50 item 7 (owner: "bring 3/4 icons to the bottom
     * under the seek bar"): Sources and Sub / Dub joined Episodes and Next; Cast and Download stay by the title.
     */
    val ROW_BOTTOM = setOf(EPISODES, NEXT, SOURCES, VERSION)
    /** OWN-19 (row kill switch off): what stays on the bar; the rest is under More. */
    val ON_SCREEN = setOf(EPISODES, NEXT)
    /** r50 item 8: the Sources label names the Sub / Dub it plays when the title has both. Pure. */
    fun sourceLabel(base: String, version: String, versions: Int): String =
        if (versions > 1 && version.isNotBlank()) "$base · $version" else base
    /**
     * r48 item 10, r50 (owner: "remove the Next button under the seekbar in full screen"): the full-screen row never
     * draws Next. The centre Next (and the remote's Next key, and Episodes) still move on; with the centre buttons
     * switched off in Settings, Episodes is the way. [centreNextShown] stays for callers; it no longer matters. Pure.
     */
    @Suppress("UNUSED_PARAMETER")
    fun rowActions(actions: List<PlayerAction>, centreNextShown: Boolean): List<PlayerAction> =
        actions.filterNot { it.key == NEXT }
    /** The row before OWN-19 (kill switch off). */
    val OLD_ORDER = listOf(EPISODES, SOURCES, SUBTITLES, CAST, VERSION, NEXT, DOWNLOAD)

    fun split(actions: List<PlayerAction>): Pair<List<PlayerAction>, List<PlayerAction>> {
        val (shown, more) = actions.partition { it.key in ON_SCREEN }
        // A film has no Episodes / Next: keep its first action (Source) on screen so the row is not just "More".
        return if (shown.isEmpty() && more.size > 1) listOf(more.first()) to more.drop(1) else if (shown.isEmpty()) more to emptyList() else shown to more
    }
}

/** OWN-19: the "More" chip and its menu; items keep their old test tags. */
@Composable
private fun PlayerMoreChip(actions: List<PlayerAction>) {
    var open by remember { mutableStateOf(false) }
    Box {
        PlayerBarTile(Icons.Default.MoreVert, tr(R.string.more, "More"), "online_player_more") { open = true }
        dev.asfakul.yumeiro.ui.components.YuMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.testTag("online_player_more_menu")) {
            actions.forEach { a ->
                dev.asfakul.yumeiro.ui.components.YuMenuItem(
                    text = { Text(a.label, maxLines = 1) },
                    leadingIcon = { Icon(a.icon, null) },
                    onClick = { open = false; a.onClick() },
                    modifier = Modifier.testTag(a.tag),
                )
            }
        }
    }
}

/** r42: one of the online player's top tools: AnymeX's compact tile (36 dp, 20 dp icon); the label is its name. */
@Composable
private fun PlayerBarTile(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, tag: String, onClick: () -> Unit) {
    dev.asfakul.yumeiro.ui.screens.video.PlayerTile(icon, label, onClick, tag, slot = dev.asfakul.yumeiro.ui.screens.video.ActionRowSize.Width, slotHeight = dev.asfakul.yumeiro.ui.screens.video.ActionRowSize.Height)
}

@Composable
internal fun PlayerChip(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, tag: String, onClick: () -> Unit) {
    Surface(shape = CircleShape, color = ChipColor, modifier = Modifier.clip(CircleShape).clickable(onClick = onClick).testTag(tag)) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EpisodesPanel(state: OnlineSession.State, onPick: (Int) -> Unit) {
    val ink = LocalPanelInk.current
    val errInk = ErrorColor
    val seasons = remember(state.episodes) { state.episodes.map { it.season }.distinct() }
    var season by remember(state.index) { mutableStateOf(state.episode?.season) }
    val historyVersion by OnlineHistory.version.collectAsState()
    if (seasons.size > 1) {
        FlowRow(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            seasons.forEach { n -> OnlineChip(state.detail.seasonNames[n ?: -1] ?: n?.let { tr(R.string.season, "Season %1\$s", it) } ?: tr(R.string.other, "Other"), n == season, { season = n }) }
        }
    }
    val shown = state.episodes.withIndex().filter { seasons.size <= 1 || it.value.season == season }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = shown.indexOfFirst { it.index == state.index }.coerceAtLeast(0))
    LazyColumn(state = list, contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        itemsIndexed(shown, key = { _, e -> "pe_" + e.index }) { _, (i, e) ->
            val current = i == state.index
            val p = remember(historyVersion, e.data) { OnlineHistory.progressOf(state.api, e.data) }
            Row(
                Modifier.fillMaxWidth().clip(yuRound(12)).background(if (current) SpotifyGreen.copy(alpha = 0.22f) else ink.copy(alpha = 0.06f))
                    .clickable { onPick(i) }.padding(10.dp).testTag("online_player_episode"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(36.dp).clip(yuRound(10)).background(ink.copy(alpha = 0.1f)), contentAlignment = Alignment.Center) {
                    if (current) Icon(Icons.Default.PlayArrow, null, tint = SpotifyGreen)
                    else Text("${e.episode ?: i + 1}", color = ink, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(e.label, color = ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (p != null && p.fraction > 0.01f) {
                        Spacer(Modifier.height(4.dp))
                        LinearProgressIndicator(progress = { p.fraction }, color = SpotifyGreen, trackColor = ink.copy(alpha = 0.15f), modifier = Modifier.fillMaxWidth().height(3.dp))
                    }
                }
                if (p?.finished == true) Icon(Icons.Default.CheckCircle, stringResource(R.string.watched), tint = SpotifyGreen.copy(alpha = 0.8f), modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun PendingAniyomiHosters(state: OnlineSession.State, ink: Color) {
    state.pendingHosters.toSortedMap().values.forEach { label ->
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(label, Modifier.weight(1f), color = ink, fontSize = 13.sp)
            CircularProgressIndicator(color = SpotifyGreen, strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
        }
    }
}

@Composable
private fun SourcesPanel(state: OnlineSession.State, selectAudio: (String) -> Boolean = { false }, onPick: (Int) -> Unit) {
    val ink = LocalPanelInk.current
    val errInk = ErrorColor
    val badges by dev.asfakul.yumeiro.online.StreamPrefs.streamBadges.collectAsState()
    if (!state.linksDone && state.trace == null) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(color = SpotifyGreen, strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.still_finding_sources), color = ink.copy(alpha = 0.6f), fontSize = 12.sp)
        }
    }
    // Round 9: same per-language Sub / Dub groups and audio chips as the watch page.
    val context = LocalContext.current
    val split = dev.asfakul.yumeiro.ui.screens.watch.AudioSplit
    val audioPref by dev.asfakul.yumeiro.online.AudioLanguages.preferred.collectAsState()
    val otherMode by dev.asfakul.yumeiro.online.OtherSources.mode.collectAsState()
    // Round 13: never render every source at once. The first 10 (plus the playing one) are
    // shown; "Load more" adds 10 each time. Indices still point at state.links.
    val animeIndices = remember(state.links, state.api) { animeSourceIndices(state) }
    var animeOnly by remember(state.data) { mutableStateOf(false) }
    val showingAnime = animeOnly && animeIndices.isNotEmpty()
    val indices = if (showingAnime) animeIndices.take(state.shownLinks) else (0 until state.shownLinks).toList()
    val visibleLinks = remember(state.links, indices) { indices.map(state.links::get) }
    val audioOptions = remember(visibleLinks, state.version) { audioOptionsFor(visibleLinks, state.version) }
    val allGroups = remember(visibleLinks, state.version, audioPref) {
        split.groups(visibleLinks.map { it.audioText }, state.version, audioPref,
            audioVersions = visibleLinks.map { it.audioVersion(state.version) })
    }
    val activeAudio = audioPref?.takeIf { sel -> audioOptions.any { it.key == sel } }
    val groups = allGroups.filter { activeAudio == null || allGroups.size == 1 || it.key == activeAudio }
    val ordered = remember(state.links, state.api, indices, allGroups) {
        allGroups.associate { it.key to serverOrder(state, it.indices.map(indices::get)) }
    }
    val folded = androidx.compose.runtime.saveable.rememberSaveable(saver = androidx.compose.runtime.saveable.listSaver(save = { it.toList() }, restore = { androidx.compose.runtime.mutableStateListOf<String>().apply { addAll(it) } })) { androidx.compose.runtime.mutableStateListOf<String>() }
    // Round 12: only the group that's playing starts open; long groups show a page at a time.
    val defaultOpen = (groups.firstOrNull { indices.indexOf(state.linkIndex) in it.indices } ?: groups.firstOrNull())?.key?.ifBlank { "all" }
    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item(key = "source_trace", contentType = "trace") { SourceTracePanel(state.trace, !state.linksDone || state.ownSearching, ink) }
        if (state.pendingHosters.isNotEmpty()) item(key = "pending_hosters") { PendingAniyomiHosters(state, ink) }
        if (animeIndices.isNotEmpty() && animeIndices.size < state.links.size) item(key = "source_families") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                dev.asfakul.yumeiro.ui.components.FilterPill("Todas", !showingAnime, { animeOnly = false })
                dev.asfakul.yumeiro.ui.components.FilterPill("Aniyomi · ${animeIndices.size}", showingAnime, { animeOnly = true })
            }
        }
        if (audioOptions.size > 1) item(key = "audio_filter") {
            dev.asfakul.yumeiro.ui.screens.watch.AudioFilterRow(audioOptions, audioPref, { k -> pickAudio(context, state, k, selectAudio) }, onDark = ink.luminance() > 0.5f)
        }
        groups.forEach { g ->
        val kind = g.kind
            val idx = ordered.getValue(g.key)
        val gk = g.key.ifBlank { "all" }
        // r50 item 11: sources not tied to Sub or Dub ("More sources", kind null) get their own header when other
        // groups are shown; without one they looked like part of the Dub (or Sub) group above them.
        val header = kind != null || groups.size > 1
        val isFolded = header && groups.size > 1 && ((gk == defaultOpen) == (gk in folded))
        if (header) item(key = "hdr_$gk") {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(yuRound(12))
                    .clickable(onClickLabel = if (isFolded) tr(R.string.show_sources, "Show %1\$s sources", g.label) else tr(R.string.hide_sources, "Hide %1\$s sources", g.label)) { if (gk in folded) folded.remove(gk) else folded.add(gk) }
                    .padding(horizontal = 8.dp, vertical = 6.dp).testTag("online_player_source_group"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(when (kind) { dev.asfakul.yumeiro.ui.screens.watch.AudioSplit.Kind.DUB -> Icons.Default.Mic; null -> Icons.Default.Language; else -> Icons.Default.ClosedCaption }, null, tint = SpotifyGreen, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text("${g.label} · ${idx.size}", color = ink, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Icon(if (isFolded) Icons.Default.ExpandMore else Icons.Default.ExpandLess, null, tint = ink.copy(alpha = 0.7f), modifier = Modifier.size(20.dp))
            }
        }
            if (!isFolded) items(idx, contentType = { "source" }, key = { i ->
                val link = state.links[i]
                "${link.via ?: state.api}\u0000${link.url}"
            }) { i ->
            val l = state.links[i]
            val current = i == state.linkIndex
            val failed = l.url in state.failed
            val sd = remember(l, state.version) { dev.asfakul.yumeiro.online.SourceDetails.of(l, state.version) }
            Row(
                Modifier.fillMaxWidth().clip(yuRound(12)).background(if (current) SpotifyGreen.copy(alpha = 0.22f) else ink.copy(alpha = 0.06f))
                    .clickable { onPick(i) }.padding(12.dp).testTag("online_player_source"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(serverTitle(l, kind?.name), color = ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val facts = remember(l, state.version) { dev.asfakul.yumeiro.online.SourceFacts.of(l, l.audioVersion(state.version)) }
                    val line = if (badges) facts.line else facts.copy(quality = null).line
                    Text(listOf(sourceCaption(l.via ?: state.api), line, if (failed) "Falló" else "").filter { it.isNotBlank() }.joinToString(" · "),
                        color = when { failed -> errInk; facts.low -> dev.asfakul.yumeiro.ui.theme.WarnTone; else -> ink.copy(alpha = 0.55f) }, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("online_player_source_detail"))
                    SourceBadgeRow(sd, ink.copy(alpha = 0.75f), SpotifyGreen, showQuality = badges)
                }
                if (current) Icon(Icons.Default.CheckCircle, stringResource(R.string.playing), tint = SpotifyGreen, modifier = Modifier.size(18.dp))
                var info by remember { mutableStateOf(false) }
                SourceInfoButton(ink.copy(alpha = 0.6f)) { info = true }
                if (info) SourceDetailsSheet(sd, onDismiss = { info = false }, onPlay = if (current) null else ({ onPick(i) }))
            }
        }
        }
        val remaining = if (showingAnime) animeIndices.size - indices.size else state.hiddenLinks
        if (remaining > 0) item(key = "load_more") {
            dev.asfakul.yumeiro.ui.screens.watch.LoadMoreSources(remaining, SpotifyGreen, ink, { OnlineSession.loadMore() })
        }
        // r37 item 24: a title opened from one extension: the other extensions' sources on request.
        if (state.canShowSimilar) item(key = "show_similar") {
            dev.asfakul.yumeiro.ui.screens.watch.ShowSimilarSources(state.held.count { !it.audioOnly }, SpotifyGreen, ink, { OnlineSession.showSimilar() })
        }
        if (state.linksDone && state.phase == OnlineSession.Phase.PLAYING && !state.canShowSimilar &&
            otherMode != dev.asfakul.yumeiro.online.OtherSources.Mode.OFF
        ) item(key = "search_other_sources") {
            androidx.compose.material3.TextButton(onClick = { OnlineSession.searchOtherSources(context) }) {
                Text("Buscar en otras fuentes", color = SpotifyGreen)
            }
        }
        if (state.subtitles.isNotEmpty()) item { Text("${state.subtitles.size} subtitle track${if (state.subtitles.size == 1) "" else "s"} available in Captions", color = ink.copy(alpha = 0.5f), fontSize = 11.sp, modifier = Modifier.padding(6.dp)) }
    }
}

/**
 * 22-Dec item 30: Streaming → "Let me pick" (or a failed source with "Switch to the next source" off). Compact (the
 * watch page lists the sources under it): a line. Full (in the player): the line and the first playable sources.
 */
@Composable
private fun PickSourcePrompt(state: OnlineSession.State, compact: Boolean) {
    val context = LocalContext.current
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.testTag("online_pick_source")) {
        Icon(Icons.Default.TouchApp, null, tint = SpotifyGreen, modifier = Modifier.size(if (compact) 28.dp else 34.dp))
        Spacer(Modifier.height(6.dp))
        Text(state.message ?: if (compact) tr(R.string.r71_pick_source_below, "Pick a source below to play") else tr(R.string.r71_pick_source, "Pick a source to play"),
            color = Color.White.copy(alpha = 0.85f), fontSize = if (compact) 12.sp else 13.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
        if (!compact) {
            val badges by dev.asfakul.yumeiro.online.StreamPrefs.streamBadges.collectAsState()
            val pickable = state.links.indices.filter { !state.links[it].audioOnly && state.links[it].url !in state.failed }.take(PICK_SHOWN)
            Spacer(Modifier.height(10.dp))
            pickable.forEach { i ->
                val l = state.links[i]
                val facts = remember(l) { dev.asfakul.yumeiro.online.SourceFacts.of(l, l.audioVersion(state.version)) }
                val line = if (badges) facts.line else facts.copy(quality = null).line
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(yuRound(12)).background(Color.White.copy(alpha = 0.08f))
                    .clickable { OnlineSession.pick(context, i) }.padding(horizontal = 12.dp, vertical = 10.dp).testTag("online_pick_source_item"),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(l.name.ifBlank { l.source }, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (line.isNotBlank()) Text(line, color = Color.White.copy(alpha = 0.55f), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        // 22-Dec item 34: the same badges as the watch page's source rows.
                        val sd = remember(l, state.version) { dev.asfakul.yumeiro.online.SourceDetails.of(l, state.version) }
                        SourceBadgeRow(sd, Color.White.copy(alpha = 0.75f), SpotifyGreen, showQuality = badges)
                    }
                    var info by remember { mutableStateOf(false) }
                    SourceInfoButton(Color.White.copy(alpha = 0.6f)) { info = true }
                    if (info) SourceDetailsSheet(dev.asfakul.yumeiro.online.SourceDetails.of(l, state.version), onDismiss = { info = false }, onPlay = { OnlineSession.pick(context, i) })
                    Icon(Icons.Default.PlayArrow, null, tint = SpotifyGreen, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

private const val PICK_SHOWN = 6

/** "Finding the best source…" card, also used for the error state. */
@Composable
internal fun ResolveCard(state: OnlineSession.State, onClose: () -> Unit, inPlayer: Boolean, onRetry: (() -> Unit)? = null) {
    val context = LocalContext.current
    Surface(shape = yuRound(22), color = PanelColor, modifier = Modifier.padding(24.dp).widthIn(max = 420.dp).fillMaxWidth().testTag("online_resolving")) {
        Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(state.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Text(state.api, color = Color.White.copy(alpha = 0.5f), fontSize = 12.sp)
            Spacer(Modifier.height(16.dp))
            val offer = state.offer
            if (state.fallback) {
                ExtensionFallbackCard(state, compact = false)
            } else if (offer != null) {
                AlternativeOfferCard(state, offer, compact = false)
            } else if (state.picking && state.phase != OnlineSession.Phase.FAILED) {
                PickSourcePrompt(state, compact = false)
            } else if (state.phase == OnlineSession.Phase.FAILED) {
                Icon(Icons.Default.ErrorOutline, null, tint = WarnColor, modifier = Modifier.size(34.dp))
                Spacer(Modifier.height(8.dp))
                Text(
                    listOfNotNull(state.message ?: tr(R.string.couldnt_play_this, "Couldn't play this."), dev.asfakul.yumeiro.online.SkipReport.summary(state.skips, state.skipped)).joinToString("\n"),
                    color = Color.White.copy(alpha = 0.75f), fontSize = 13.sp, modifier = Modifier.testTag("online_resolve_error"),
                )
                Spacer(Modifier.height(12.dp))
                dev.asfakul.yumeiro.ui.components.ErrorSuggestions(
                    remember(state.message) { dev.asfakul.yumeiro.ui.components.ErrorHelp.forExtension(state.message ?: "") }
                )
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = onClose) { Text(if (inPlayer) tr(R.string.back, "Back") else tr(R.string.close, "Close"), color = Color.White) }
                    Button(onClick = { onRetry?.invoke() ?: OnlineSession.retry(context) }, colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = OnAccent)) { Text(stringResource(R.string.retry)) }
                }
            } else {
                dev.asfakul.yumeiro.ui.components.YuLoader(size = 52.dp, color = SpotifyGreen)
                Spacer(Modifier.height(12.dp))
                Text(
                    if (state.refreshed) stringResource(R.string.refresh_source_now) else if (state.links.isEmpty()) tr(R.string.finding_the_best_source, "Finding the best source…") else "Found ${state.links.size} source${if (state.links.size == 1) "" else "s"} — starting…",
                    color = Color.White.copy(alpha = 0.75f), fontSize = 13.sp,
                )
                if (!inPlayer) {
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(onClick = onClose, modifier = Modifier.testTag("online_resolve_cancel")) { Text(stringResource(R.string.cancel), color = Color.White) }
                }
            }
        }
    }
}

/**
 * Full-screen "getting it ready" layer shown between tapping a title and the player opening
 * (and when nothing could be played).
 */
@Composable
fun OnlineResolveLayer(playerOpen: Boolean, onOpenTitle: (api: String, url: String) -> Unit, onOpenItem: (dev.asfakul.yumeiro.online.OnlineItem) -> Unit = {}) {
    val s by OnlineSession.state.collectAsState()
    val opening by OnlineSession.opening.collectAsState()
    val handoff by OnlineSession.handoff.collectAsState()
    opening?.let { item ->
        val ctx = LocalContext.current
        // Round 13: the skeleton follows what's coming (direct video, film, series, or a title page).
        val kind = remember(item.key, item.type) { dev.asfakul.yumeiro.ui.screens.watch.WatchKind.forOpening(item.type, item.url, dev.asfakul.yumeiro.online.OpeningKinds.opensPage(ctx, item)) }
        // r31c S (item 10): unless the title is known to play straight away, the loader is the title page's own
        // skeleton (the same hero from the tapped card, then placeholders), not the player: almost every stream
        // opens its details page, which then slides in under this layer showing the same picture.
        if (kind != dev.asfakul.yumeiro.ui.screens.watch.WatchKind.DIRECT) {
            androidx.activity.compose.BackHandler(enabled = !handoff) { OnlineSession.cancelOpening() }
            val app = dev.asfakul.yumeiro.ui.theme.LocalAppPalette.current ?: dev.asfakul.yumeiro.ui.theme.LocalMtPalette.current
            Box(
                Modifier.fillMaxSize().background(app.background)
                    .clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null) {}
                    .testTag("online_opening"),
            ) { DetailSkeleton(item, onBack = { if (!handoff) OnlineSession.cancelOpening() }) }
            return
        }
        // Plays straight away (a media link, a live channel, or a source that played directly before): the watch page.
        dev.asfakul.yumeiro.ui.screens.watch.WatchScaffold(
            backdrop = item.posterUrl, backdropHeaders = item.posterHeaders,
            onBack = { OnlineSession.cancelOpening() }, tag = "online_opening",
            // OWN-1: during the hand-off the title page is already pushed; a Back must close that page (it used
            // to only hide this layer, leaving the page open: HomeNavigationDeviceTest h2, device run 45032861815).
            backEnabled = !handoff,
            screen = { WatchScreenStatus(tr(R.string.starting_the_video, "Starting the video…"), onCancel = { OnlineSession.cancelOpening() }, overline = tr(R.string.play_2, "PLAY")) },
        ) {
            dev.asfakul.yumeiro.ui.screens.watch.WatchTitle(item.name, overline = item.api, meta = listOfNotNull(item.type, item.quality).joinToString(" · "))
            dev.asfakul.yumeiro.ui.screens.watch.WatchDetailsSkeleton(kind)
        }
        return
    }
    val state = s ?: return
    // One owner at a time: this layer stays up until the player has actually mounted, so the
    // hand-over never leaves a frame with neither of them (which showed the page underneath).
    val handingOver by dev.asfakul.yumeiro.stream.IncomingMedia.pending.collectAsState()
    if (playerOpen) return
    if (state.phase == OnlineSession.Phase.PLAYING && handingOver == null) return
    val close = {
        val d = state.detail
        OnlineSession.end()
        // When nothing played, offer the title page (episodes, other versions).
        if (state.phase == OnlineSession.Phase.FAILED && d.episodes.isEmpty().not()) onOpenTitle(d.api, d.url)
    }
    dev.asfakul.yumeiro.ui.screens.watch.WatchScaffold(
        backdrop = state.detail.backgroundUrl ?: state.detail.posterUrl, backdropHeaders = state.detail.posterHeaders,
        onBack = { OnlineSession.end() }, tag = "online_watch_loading",
        screen = { CompactResolve(state, onClose = close) },
    ) {
        OnlineWatchPanel(player = null, onOpenItem = onOpenItem)
    }
}

/** Small "finding a source" / error status that fits inside the 16:9 player area. */
@Composable
private fun BoxScope.CompactResolve(state: OnlineSession.State, onClose: () -> Unit) {
    val context = LocalContext.current
    // B23: an alternative prepared for an episode whose own extension has nothing; the person decides.
    // r37 item 24: the picked extension had nothing; Yumeiro found sources elsewhere and goes on.
    if (state.fallback) { Column(Modifier.align(Alignment.Center)) { ExtensionFallbackCard(state, compact = true) }; return }
    state.offer?.let { o -> Column(Modifier.align(Alignment.Center)) { AlternativeOfferCard(state, o, compact = true) }; return }
    val wide = dev.asfakul.yumeiro.ui.screens.watch.LocalWatchWide.current
    Column(
        Modifier.align(Alignment.Center).then(if (wide) Modifier.widthIn(max = 480.dp).verticalScroll(rememberScrollState()) else Modifier)
            .padding(horizontal = 24.dp).testTag("online_resolving"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (state.picking && state.phase != OnlineSession.Phase.FAILED) {
            // r72 (TV): no source rows under a wide page, so the prompt lists them itself.
            PickSourcePrompt(state, compact = !dev.asfakul.yumeiro.ui.screens.watch.LocalWatchWide.current)
        } else if (state.phase == OnlineSession.Phase.FAILED) {
            Icon(Icons.Default.ErrorOutline, null, tint = WarnColor, modifier = Modifier.size(28.dp))
            Spacer(Modifier.height(6.dp))
            Text(
                listOfNotNull(state.message ?: tr(R.string.couldnt_play_this, "Couldn't play this."), dev.asfakul.yumeiro.online.SkipReport.summary(state.skips, state.skipped)).joinToString(" "),
                color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, maxLines = 4, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("online_resolve_error"),
            )
            val tip = remember(state.message) { dev.asfakul.yumeiro.ui.components.ErrorHelp.forExtension(state.message ?: "").firstOrNull() }
            if (tip != null) Text(stringResource(R.string.tip, tip), color = dev.asfakul.yumeiro.ui.theme.LocalMtPalette.current.accent, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = onClose) { Text(stringResource(R.string.close), color = Color.White) }
                Button(onClick = { OnlineSession.retry(context) }, colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = OnAccent)) { Text(stringResource(R.string.retry)) }
            }
        } else {
            dev.asfakul.yumeiro.ui.components.YuLoader(size = 48.dp, color = SpotifyGreen)
            Spacer(Modifier.height(10.dp))
            // Film vs episode: the status says what is being opened.
            Text(
                if (state.episodes.size > 1) "EPISODE ${state.index + 1} OF ${state.episodes.size}" else tr(R.string.movie, "MOVIE"),
                color = SpotifyGreen, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp,
                modifier = Modifier.testTag("online_resolving_kind"),
            )
            Spacer(Modifier.height(2.dp))
            Text(
                if (state.refreshed) stringResource(R.string.refresh_source_now) else if (state.links.isEmpty()) tr(R.string.finding_the_best_source, "Finding the best source…") else "Found ${state.links.size} source${if (state.links.size == 1) "" else "s"} — starting…",
                color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            )
            Text(state.title, color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
            Text(stringResource(R.string.cancel), color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp,
                modifier = Modifier.clip(CircleShape).clickable(onClick = onClose).padding(horizontal = 12.dp, vertical = 4.dp).testTag("online_resolve_cancel"))
        }
    }
}

private enum class Sheet { SOURCES, SUBTITLES }


/**
 * r60 (owner): My List on the watch page's bar, beside Download, like the title page's corner button. Not in the
 * list: a tap adds it (Planning) and asks for its categories. In the list: the segment is lit with a check and its
 * status is the TalkBack state; a tap opens the statuses (Watching, Completed …) and Remove from My List.
 */
@Composable
private fun androidx.compose.foundation.layout.RowScope.WatchMyListSegment(d: dev.asfakul.yumeiro.online.OnlineDetail) {
    val context = LocalContext.current
    val saved by dev.asfakul.yumeiro.online.OnlineBookmarks.items.collectAsState()
    val b = saved.firstOrNull { it.api == d.api && it.url == d.url }?.takeIf { it.listed }
    var menu by remember { mutableStateOf(false) }
    var askCategories by remember { mutableStateOf(false) }
    val toggle = {
        val item = dev.asfakul.yumeiro.online.OnlineItem(d.name, d.url, d.api, d.posterUrl, d.posterHeaders, d.type)
        val now = dev.asfakul.yumeiro.online.OnlineBookmarks.toggle(context, item, dev.asfakul.yumeiro.online.NewEpisodesWorker.episodeCount(d))
        dev.asfakul.yumeiro.ui.components.AppMessages.show(context, if (now) tr(R.string.added_to_my_list, "Added to My List") else tr(R.string.removed_from_my_list, "Removed from My List"))
        askCategories = now
    }
    if (askCategories) dev.asfakul.yumeiro.ui.screens.library.SaveCategoryPrompt(
        dev.asfakul.yumeiro.library.LibraryCategories.Domain.VIDEO, d.name, d.api + "|" + d.url,
    ) { askCategories = false }
    WatchBarSegment(
        Icons.Default.Add, if (b != null) tr(R.string.in_my_list, "In My List") else tr(R.string.my_list, "My List"), "online_watch_mylist",
        active = b != null, activeIcon = Icons.Default.Check, stateText = b?.status?.label,
    ) { if (b == null) toggle() else menu = true }
    dev.asfakul.yumeiro.ui.components.YuMenu(menu, onDismissRequest = { menu = false }) {
        dev.asfakul.yumeiro.online.OnlineBookmarks.Status.picks.forEach { st ->
            dev.asfakul.yumeiro.ui.components.YuMenuItem(
                text = { Text(st.label, fontWeight = if (b?.status == st) FontWeight.Bold else FontWeight.Normal) },
                onClick = { dev.asfakul.yumeiro.online.OnlineBookmarks.setStatus(context, d.api, d.url, st); menu = false },
                modifier = Modifier.testTag("online_watch_mylist_status"),
            )
        }
        dev.asfakul.yumeiro.ui.components.YuMenuItem(
            text = { Text(tr(R.string.remove_from_my_list, "Remove from My List")) },
            onClick = { menu = false; toggle() }, modifier = Modifier.testTag("online_watch_mylist_remove"),
        )
    }
}

/**
 * Yumeiro watch details under the player: title, meta, Sub/Dub, sources & subtitles, synopsis,
 * genres, season tabs + episode list (current one highlighted), and "More like this".
 * A single movie / video shows its details and recommendations only.
 */
@OptIn(ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun OnlineWatchPanel(player: dev.asfakul.yumeiro.ui.screens.video.PlayerHandle?, onOpenItem: (dev.asfakul.yumeiro.online.OnlineItem) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val s by OnlineSession.state.collectAsState()
    val state = s ?: return
    val d = state.detail
    val advisory = dev.asfakul.yumeiro.ui.screens.video.rememberEpisodeAdvisory(d)
    val agePrefs by dev.asfakul.yumeiro.online.meta.TitlePagePrefs.state.collectAsState()
    var sheet by remember { mutableStateOf<Sheet?>(null) }
    val seasons = remember(state.episodes) { state.episodes.map { it.season }.distinct() }
    var season by remember(state.version, state.index) { mutableStateOf(state.episode?.season) }
    val shown = remember(state.episodes, season, seasons) { state.episodes.withIndex().filter { seasons.size <= 1 || it.value.season == season } }
    val historyVersion by OnlineHistory.version.collectAsState()
    // Round 13: catalogue thumbnails fill in for extensions that send none.
    LaunchedEffect(d.api, d.url) { dev.asfakul.yumeiro.online.EpisodeStills.ensure(context, d) }
    val stillsMap by dev.asfakul.yumeiro.online.EpisodeStills.stills.collectAsState()
    val stills = stillsMap[dev.asfakul.yumeiro.online.EpisodeStills.keyOf(d)]
    val hasThumbs = remember(state.episodes, stills) { state.episodes.count { dev.asfakul.yumeiro.online.EpisodeStills.imageFor(d, it, stills) != null } > state.episodes.size / 2 }
    val listState = rememberLazyListState()
    // r72 item 47: a live channel whose source has its own guide (Jellyfin / Emby Live TV).
    val liveSource = remember(d.api, d.kind) {
        if (d.kind == dev.asfakul.yumeiro.online.OnlineKind.LIVE) dev.asfakul.yumeiro.online.ExtensionManager.provider(d.api) as? dev.asfakul.yumeiro.online.LiveGuideSource else null
    }
    val liveProgrammes by androidx.compose.runtime.produceState(emptyList<dev.asfakul.yumeiro.stream.EpgGuide.Programme>(), liveSource, d.url) {
        val src = liveSource ?: return@produceState
        while (true) {
            value = runCatching { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { src.liveGuide(d.url) } }.getOrDefault(value)
            kotlinx.coroutines.delay(5 * 60_000L)
        }
    }
    val liveMinute by androidx.compose.runtime.produceState(System.currentTimeMillis() / 60_000L, liveSource) {
        if (liveSource == null) return@produceState
        while (true) { kotlinx.coroutines.delay(60_000L - System.currentTimeMillis() % 60_000L); value = System.currentTimeMillis() / 60_000L }
    }

    val autoSkipOn by dev.asfakul.yumeiro.online.OnlineSettings.autoSkip.collectAsState()
    val skipTimes by dev.asfakul.yumeiro.online.OnlineSettings.skipIntro.collectAsState()
    // R28 item 1: the switch reads on only when intros really are skipped (times loaded and skipped by themselves).
    val autoSkip = autoSkipOn && skipTimes
    // Long series get the numbered episode board; short ones (or ones with stills) keep the list.
    val useGrid = state.episodes.size > 24 && !hasThumbs
    val rateRef = remember(d) { if (d.kind == dev.asfakul.yumeiro.online.OnlineKind.LIVE) null else dev.asfakul.yumeiro.intel.TasteRefs.online(d)?.takeIf { !it.adult } }
    var tabId by androidx.compose.runtime.saveable.rememberSaveable(d.api, d.url) { mutableStateOf(WatchTab.DETAILS.id) }
    val tab = WatchTab.pick(tabId, rateRef != null)
    // r32 item 21: the rating this profile gave the title (the Like segment is filled while there is one).
    var liked by remember(rateRef?.key) { mutableStateOf<dev.asfakul.yumeiro.intel.TasteSignals.Feedback?>(null) }
    LaunchedEffect(rateRef?.key) {
        val key = rateRef?.key ?: return@LaunchedEffect
        liked = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { dev.asfakul.yumeiro.intel.TasteSignals.get(context, key)?.feedback }
    }
    // r31 §10: 12 episodes, "Load more" adds 12; the playing one is always inside the window.
    val playingAt = shown.indexOfFirst { it.index == state.index }
    var epLimit by remember(d.api, d.url, season, state.version) { mutableStateOf(WatchEpisodeWindow.STEP) }
    val limit = maxOf(epLimit, WatchEpisodeWindow.first(playingAt.coerceAtLeast(0)))
    val visibleCount = WatchEpisodeWindow.shown(limit, shown.size)
    Box(modifier.fillMaxSize()) {
    // r34 item 13: swipe left / right on the watch page to change its tab (Details, Subtitles, Rate).
    val swipeTabs = WatchTab.available(rateRef != null)
    LazyColumn(Modifier.fillMaxSize().testTag("online_watch_panel").tabSwipe(swipeTabs.indexOf(tab).coerceAtLeast(0), swipeTabs.size, { tabId = swipeTabs[it].id }), state = listState, contentPadding = PaddingValues(bottom = 32.dp)) {
        // r31 §10: tabs under the player (Details first), the three-dot More at the end of the row holds the
        // Dim / Autoplay / Auto-advance / Skip intros switches, Previous / Next, Cast and Download.
        item(key = "tabs") {
            val castOk by androidx.compose.runtime.remember { dev.asfakul.yumeiro.cast.CastSupport.ready(context) }.collectAsState()
            val canCast = castOk && state.link != null && player != null
            val savedOnDevice = currentSavedDownload(state)
            val canDownload = state.link != null && d.kind != dev.asfakul.yumeiro.online.OnlineKind.LIVE
            // r32 item 20: one full-width segmented bar: Details, Subtitles, Download (out of the menu, after
            // Subtitles), Like, then More. Every segment takes an even share, so nothing leaves a hole at the end.
            dev.asfakul.yumeiro.ui.screens.watch.WatchActionBar(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp).testTag("online_watch_tabs")) {
                val tabs = WatchTab.available(rateRef != null)
                if (WatchTab.DETAILS in tabs) WatchBarSegment(
                    androidx.compose.material.icons.Icons.Outlined.Info, tr(R.string.details, "Details"), "online_watch_tab_details",
                    selected = tab == WatchTab.DETAILS, role = androidx.compose.ui.semantics.Role.Tab,
                ) { tabId = WatchTab.DETAILS.id }
                // The subtitle tab keeps the old button's tag so older checks still find it.
                if (WatchTab.SUBTITLES in tabs) WatchBarSegment(
                    Icons.Default.ClosedCaption, tr(R.string.subtitles, "Subtitles"), "online_watch_subtitles",
                    selected = tab == WatchTab.SUBTITLES, role = androidx.compose.ui.semantics.Role.Tab,
                ) { tabId = WatchTab.SUBTITLES.id }
                if (canDownload) WatchBarSegment(
                    if (savedOnDevice != null) Icons.Default.DownloadDone else Icons.Default.Download,
                    if (savedOnDevice != null) tr(R.string.downloaded_2, "Downloaded") else tr(R.string.download, "Download"),
                    "online_watch_download",
                    showNew = savedOnDevice != null && dev.asfakul.yumeiro.ui.components.FeatureNovelties.hasUnseen(
                        listOf(dev.asfakul.yumeiro.ui.components.FeatureNovelty.SAVED_VIDEO),
                    ),
                ) { if (savedOnDevice != null) PlayerDownload.open.value = true else askDownloadCurrent(context, state) }
                // r60 (owner): add the title to My List from the watch page; a title already there shows its status.
                WatchMyListSegment(d)
                // r32 item 21: once a rating is picked the Like segment stays filled (the picked rating's icon).
                if (WatchTab.RATE in tabs) WatchBarSegment(
                    dev.asfakul.yumeiro.ui.icons.HugeIcons.ThumbsUp, tr(R.string.watch_like, "Like"), "online_watch_tab_rate",
                    selected = tab == WatchTab.RATE, active = liked != null, activeIcon = liked?.let { dev.asfakul.yumeiro.ui.screens.intel.ratingIcon(it) },
                    stateText = liked?.label, role = androidx.compose.ui.semantics.Role.Tab,
                ) { tabId = WatchTab.RATE.id }
                dev.asfakul.yumeiro.ui.screens.watch.WatchMoreMenu(
                    onPrevious = if (state.hasPrevious) ({ OnlineSession.previous(context) }) else null,
                    onNext = if (state.hasNext) ({ OnlineSession.next(context) }) else null,
                    modifier = Modifier.weight(1f),
                    tag = "online_watch_more", menuTag = "online_watch_more_menu",
                    autoSkip = autoSkip,
                    onAutoSkip = { dev.asfakul.yumeiro.online.OnlineSettings.setAutoSkip(context, it) },
                    button = { openMenu ->
                        Row(Modifier.fillMaxWidth()) { WatchBarSegment(Icons.Default.MoreHoriz, tr(R.string.more, "More"), "online_watch_more", onClick = openMenu) }
                    },
                ) { close ->
                    if (canCast) dev.asfakul.yumeiro.ui.components.YuMenuItem(
                        text = { Text(stringResource(R.string.cast)) }, leadingIcon = { Icon(Icons.Default.Cast, null) },
                        onClick = { close(); player?.let { castCurrent(context, state, it) } }, modifier = Modifier.testTag("online_watch_cast"),
                    )
                }
            }
        }
        if (tab == WatchTab.SUBTITLES) item(key = "tab_subtitles") {
            androidx.compose.runtime.CompositionLocalProvider(LocalPanelInk provides dev.asfakul.yumeiro.ui.theme.PageInk) {
                Box(Modifier.fillMaxWidth().heightIn(max = 560.dp)) {
                    SubtitlesPanel(state, { player?.positionMs?.invoke() ?: 0L }) { sub -> OnlineSession.addSubtitle(context, sub, player?.positionMs?.invoke() ?: 0L) }
                }
            }
        }
        if (tab == WatchTab.RATE && rateRef != null) item(key = "tab_rate") {
            dev.asfakul.yumeiro.ui.screens.intel.TasteFeedbackBody(rateRef, title = null, Modifier.padding(horizontal = 16.dp, vertical = 12.dp).testTag("online_watch_rate"), onChange = { liked = it })
        }
        if (tab == WatchTab.DETAILS) {
        // r31c Q (item 7): the extension, S/E and the title's name are part of Details, under the tabs.
        item(key = "title") {
            val ep = state.episode
            dev.asfakul.yumeiro.ui.screens.watch.WatchTitle(
                title = d.name,
                overline = listOfNotNull(d.api, ep?.let { e -> listOfNotNull(e.season?.let { "S$it" }, e.episode?.let { "E$it" }).joinToString(" ").ifBlank { null } }).joinToString(" · "),
                meta = ep?.name?.takeIf { it.isNotBlank() && !it.equals("Episode ${ep.episode}", true) },
            )
            // r72 item 47: what is on now and next on a server's Live TV channel (Jellyfin / Emby guide), in the same
            // words and style as the M3U playlist guide line (stream_watch_guide).
            val (on, next) = remember(liveProgrammes, liveMinute) { dev.asfakul.yumeiro.online.LiveGuide.nowNext(liveProgrammes, liveMinute * 60_000L) }
            if (on != null || next != null) {
                val fmt = remember { java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT) }
                Text(
                    listOfNotNull(on?.let { tr(R.string.now_until, "Now: %1\$s (until %2\$s)", it.title, fmt.format(java.util.Date(it.stop))) }, next?.let { tr(R.string.next_3, "Next %1\$s: %2\$s", fmt.format(java.util.Date(it.start)), it.title) }).joinToString("  ·  "),
                    color = dev.asfakul.yumeiro.ui.theme.TextTertiary, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).testTag("online_watch_guide"),
                )
            }
        }
        item(key = "meta") {
            val chips = listOfNotNull(
                d.type.takeIf { it.isNotBlank() }, d.year?.toString(), d.score?.let { "★ " + String.format(java.util.Locale.US, "%.1f", it) },
                d.durationMin?.let { "${it}m" }, if (state.episodes.size > 1) "${state.episodes.size} episodes" else null,
            )
            if (chips.isNotEmpty()) FlowRow(Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                chips.forEach { c ->
                    Surface(shape = yuRound(8), color = dev.asfakul.yumeiro.ui.theme.PageInk.copy(alpha = 0.08f)) {
                        Text(c, color = dev.asfakul.yumeiro.ui.theme.PageInk.copy(alpha = 0.85f), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                    }
                }
            }
        }
        item(key = "facts") {
            val al = dev.asfakul.yumeiro.online.AudioLanguages
            val srcAudio = state.link?.let { l -> al.filterKey(al.ofLink(l, state.version)).takeIf { it.isNotEmpty() }?.let { al.keyLabel(it) } }
            Column {
                if (agePrefs.ageRating) advisory.rating?.let {
                    dev.asfakul.yumeiro.ui.screens.video.ViewerAdvisory(
                        it, advisory.descriptors, Modifier.padding(horizontal = 16.dp),
                    )
                }
                dev.asfakul.yumeiro.ui.screens.watch.PlaybackFactsRow(sourceAudio = srcAudio, failed = state.phase == OnlineSession.Phase.FAILED)
            }
        }
        item(key = "servers") {
            val versions = d.versions.filter { it.isNotBlank() }.ifEmpty { listOf(state.version.ifBlank { tr(R.string.as_sources, "Sources") }) }
            fun iconFor(v: String) = when {
                v.contains("dub", true) -> Icons.Default.Mic
                v.contains("sub", true) -> Icons.Default.ClosedCaption
                else -> Icons.Default.HighQuality
            }
            val pos = { player?.positionMs?.invoke() ?: 0L }
            // Round 8: a version called "Sub" often carries dubbed links too. The current version's
            // links are split by what each link says about itself into Sub and Dub groups (only
            // when both kinds are really there); every group folds (tap the header) so long lists
            // of sources stay tidy. Indices still point at state.links, so switching is unchanged.
            val split = dev.asfakul.yumeiro.ui.screens.watch.AudioSplit
            val audioPref by dev.asfakul.yumeiro.online.AudioLanguages.preferred.collectAsState()
            val animeIndices = remember(state.links, state.api) { animeSourceIndices(state) }
            var animeOnly by remember(state.data) { mutableStateOf(false) }
            val showingAnime = animeOnly && animeIndices.isNotEmpty()
            val indices = if (showingAnime) animeIndices.take(state.shownLinks) else (0 until state.shownLinks).toList()
            val visibleLinks = remember(state.links, indices) { indices.map(state.links::get) }
            val audioOptions = remember(visibleLinks, state.version) { audioOptionsFor(visibleLinks, state.version) }
            val rows = remember(state.api, state.links, context, visibleLinks, indices, state.linkIndex, state.version, state.episode, versions, audioPref) { versions.flatMap { v ->
                val isCurrent = v == state.version || versions.size == 1
                if (isCurrent) {
                    if (state.links.isEmpty()) return@flatMap emptyList()
                    // Round 9: grouped per audio language ("Sub · original audio", "Dub · English",
                    // "Dub · Hindi"…), so dubs in different languages no longer pile into one row.
                    val groups = split.groups(visibleLinks.map { it.audioText }, v, audioPref,
                        onlyVersion = versions.size == 1, audioVersions = visibleLinks.map { it.audioVersion(state.version) })
                    groups.map { g ->
                        dev.asfakul.yumeiro.ui.screens.watch.WatchServerRow(
                            g.label,
                            when (g.kind) { dev.asfakul.yumeiro.ui.screens.watch.AudioSplit.Kind.DUB -> Icons.Default.Mic; dev.asfakul.yumeiro.ui.screens.watch.AudioSplit.Kind.SUB -> Icons.Default.ClosedCaption; else -> iconFor(v) },
                            serverOrder(state, g.indices.map(indices::get)).map { i ->
                                val l = state.links[i]
                                val name = serverTitle(l, g.kind?.name)
                                // Round 12: quality, release, format, size and audio under every source.
                                val facts = dev.asfakul.yumeiro.online.SourceFacts.of(l, l.audioVersion(v))
                                dev.asfakul.yumeiro.ui.screens.watch.WatchServer(
                                    name, i == state.linkIndex, "online_server",
                                    detail = dev.asfakul.yumeiro.online.StreamPrefs.factsLine(facts).ifBlank { null },
                                    low = facts.low, extension = l.via?.let(::sourceCaption),
                                    details = dev.asfakul.yumeiro.online.SourceDetails.of(l, v),
                                ) { OnlineSession.switchSource(context, i, pos()) }
                            },
                            filterKey = if (groups.size > 1) g.key else null,
                            // r44 N6: inside the group, one dropdown per extension, the title's own (d.api) first.
                            origin = sourceCaption(state.api),
                        )
                    }
                } else {
                    val has = OnlineSession.hasEpisodeIn(v)
                    listOf(dev.asfakul.yumeiro.ui.screens.watch.WatchServerRow(v, iconFor(v),
                        listOf(dev.asfakul.yumeiro.ui.screens.watch.WatchServer(if (has) tr(R.string.switch_to, "Switch to %1\$s", v) else tr(R.string.not_for_this_episode, "Not for this episode"), false, "online_watch_version") { OnlineSession.switchVersion(context, v) })))
                }
            } }
            if (animeIndices.isNotEmpty() && animeIndices.size < state.links.size) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    dev.asfakul.yumeiro.ui.components.FilterPill("Todas", !showingAnime, { animeOnly = false })
                    dev.asfakul.yumeiro.ui.components.FilterPill("Aniyomi · ${animeIndices.size}", showingAnime, { animeOnly = true })
                }
            }
            val ep = state.episode
            dev.asfakul.yumeiro.ui.screens.watch.WatchServerBox(
                watching = if (ep != null) "Episode ${ep.episode ?: state.index + 1}" + (ep.name?.takeIf { it.isNotBlank() && !it.equals("Episode ${ep.episode}", true) }?.let { " · $it" } ?: "") else d.name,
                hint = tr(R.string.stuck_on_black_tap_another_source, "Stuck on black? Tap another source. YumePlus already retries refused ones with fresh links and headers."),
                rows = rows,
                sourceStatus = {
                    SourceTracePanel(state.trace, !state.linksDone || state.ownSearching, dev.asfakul.yumeiro.ui.theme.TextSecondary)
                    if (state.pendingHosters.isNotEmpty()) {
                        PendingAniyomiHosters(state, dev.asfakul.yumeiro.ui.theme.TextSecondary)
                    } else if (state.trace == null && (!state.linksDone || state.ownSearching)) {
                        Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(color = SpotifyGreen, strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(tr(R.string.finding_sources, "Finding sources…"), color = dev.asfakul.yumeiro.ui.theme.TextSecondary, fontSize = 12.sp)
                        }
                    }
                    OriginStatus(state) { OnlineSession.searchOwnAgain(context, pos()) }
                },
                audioOptions = audioOptions, audioSelected = audioPref,
                onAudioSelect = { k -> pickAudio(context, state, k) { key -> player?.selectAudio?.invoke(key) == true } },
                moreSources = if (showingAnime) animeIndices.size - indices.size else state.hiddenLinks,
                onLoadMore = { OnlineSession.loadMore() },
                similarSources = if (state.canShowSimilar) state.held.count { !it.audioOnly } else 0, onShowSimilar = { OnlineSession.showSimilar() },
            )
        }
        val episodeSynopsis = state.episode?.description?.takeIf { it.isNotBlank() } ?: d.plot
        if (!animePlayerLayout(state)) item(key = "plot") {
            dev.asfakul.yumeiro.ui.screens.watch.WatchDescription(episodeSynopsis.orEmpty(), header = d.tags.takeIf { it.isNotEmpty() }?.take(8)?.joinToString(" · "))
        }
        // Group Y (B7): the page under the player is for watching: controls, sources, synopsis, episodes, more like this.
        // Cast, the About rows (release, director, writers, companies) and trailers live on the title page only, and the
        // watch page no longer fetches them (no extra network work while a video starts).

        if (state.episodes.size > 1) {
            item(key = "ep_header") {
                val pos = state.index + 1
                dev.asfakul.yumeiro.ui.screens.watch.WatchSectionLabel(tr(R.string.episodes, "Episodes"), "Watching $pos of ${state.episodes.size}")
            }
            if (seasons.size > 1) {
                item(key = "seasons") {
                    val names = seasons.map { n -> d.seasonNames[n ?: -1] ?: n?.let { tr(R.string.season, "Season %1\$s", it) } ?: tr(R.string.other, "Other") }
                    DetailDropdown(
                        tr(R.string.season_label, "Season"), names.getOrElse(seasons.indexOf(season)) { names.first() }, names, seasons.indexOf(season),
                        "online_watch_season", Modifier.padding(horizontal = 16.dp, vertical = 4.dp), optionTag = { "online_watch_season_option" },
                        icon = dev.asfakul.yumeiro.ui.icons.HugeIcons.Calendar03,
                    ) { k -> season = seasons[k] }
                }
            }
            if (useGrid) item(key = "ep_grid") {
                dev.asfakul.yumeiro.ui.screens.watch.WatchNumberGrid(
                    title = tr(R.string.list_of_episodes, "List of episodes"),
                    count = visibleCount,
                    current = playingAt,
                    numberOf = { k -> shown[k].value.episode ?: (shown[k].index + 1) },
                    onPick = { k -> OnlineSession.playEpisode(context, shown[k].index) },
                    watched = { k -> OnlineHistory.progressOf(state.api, shown[k].value.data)?.finished == true },
                )
            }
            if (!useGrid) items(visibleCount, key = { "we_" + shown[it].index }) { k ->
                val (i, e) = shown[k]
                val current = i == state.index
                val p = remember(historyVersion, e.data) { OnlineHistory.progressOf(state.api, e.data) }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp).clip(yuRound(14))
                        .background(if (current) SpotifyGreen.copy(alpha = 0.18f) else Color.Transparent)
                        .clickable(enabled = !current) { OnlineSession.playEpisode(context, i) }
                        .padding(horizontal = 4.dp, vertical = 6.dp).testTag("online_watch_episode"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (hasThumbs) {
                        Box(Modifier.width(128.dp).aspectRatio(16f / 9f).clip(yuRound(10)).background(dev.asfakul.yumeiro.ui.theme.PageInk.copy(alpha = 0.06f))) {
                            EpisodeThumb(d, e, stills, Modifier.fillMaxSize())
                            if (current) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) { Icon(Icons.Default.PlayArrow, stringResource(R.string.now_playing), tint = Color.White) }
                            if (p != null && p.fraction > 0.01f) LinearProgressIndicator(progress = { p.fraction }, color = SpotifyGreen, trackColor = Color.Black.copy(alpha = 0.4f), modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp))
                        }
                    } else {
                        Box(Modifier.size(44.dp).clip(yuRound(12)).background(if (current) SpotifyGreen else dev.asfakul.yumeiro.ui.theme.PageInk.copy(alpha = 0.08f)), contentAlignment = Alignment.Center) {
                            if (current) Icon(Icons.Default.PlayArrow, stringResource(R.string.now_playing), tint = OnAccent)
                            else Text("${e.episode ?: i + 1}", color = dev.asfakul.yumeiro.ui.theme.PageInk, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(e.label, color = if (current) SpotifyGreen else dev.asfakul.yumeiro.ui.theme.PageInk, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val sub = listOfNotNull(if (current) tr(R.string.now_playing, "Now playing") else null, e.runtimeMin?.let { "${it}m" }, if (p?.finished == true) tr(R.string.watched, "Watched") else null).joinToString(" · ")
                        if (sub.isNotBlank()) Text(sub, color = dev.asfakul.yumeiro.ui.theme.PageInk.copy(alpha = 0.55f), fontSize = 11.sp, maxLines = 1)
                        e.description?.takeIf { it.isNotBlank() && hasThumbs }?.let { Text(it, color = dev.asfakul.yumeiro.ui.theme.PageInk.copy(alpha = 0.45f), fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                        if (!hasThumbs && p != null && p.fraction > 0.01f) {
                            Spacer(Modifier.height(4.dp))
                            LinearProgressIndicator(progress = { p.fraction }, color = SpotifyGreen, trackColor = dev.asfakul.yumeiro.ui.theme.PageInk.copy(alpha = 0.15f), modifier = Modifier.fillMaxWidth().height(3.dp))
                        }
                    }
                    if (p?.finished == true) Icon(Icons.Default.CheckCircle, stringResource(R.string.watched), tint = SpotifyGreen.copy(alpha = 0.8f), modifier = Modifier.padding(start = 6.dp).size(18.dp))
                }
            }

            if (WatchEpisodeWindow.hasMore(visibleCount, shown.size)) item(key = "ep_more") {
                dev.asfakul.yumeiro.ui.components.GlassOutlinedButton(
                    onClick = { epLimit = WatchEpisodeWindow.more(limit, shown.size) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).heightIn(min = 48.dp).testTag("online_watch_more_episodes"),
                ) { Text(tr(R.string.load_more_n, "Load more (%1\$s)", shown.size - visibleCount), color = dev.asfakul.yumeiro.ui.theme.PageInk) }
            }
        }

        if (animePlayerLayout(state) && !episodeSynopsis.isNullOrBlank()) item(key = "anime_watch_plot") {
            dev.asfakul.yumeiro.fork.TitleSynopsis("${d.api}|${d.url}|" + state.index, episodeSynopsis, Modifier.padding(horizontal = 16.dp))
        }
        if (agePrefs.ageRating && advisory.descriptors.isNotEmpty()) item(key = "episode_content_advisory") {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(tr(R.string.episode_content_advisory, "Content advisory"), fontWeight = FontWeight.SemiBold)
                Text(remember(advisory.descriptors) { advisory.descriptors.joinToString(", ") },
                    color = dev.asfakul.yumeiro.ui.theme.PageInk.copy(alpha = 0.8f))
            }
        }
        if (d.recommendations.isNotEmpty()) {
            item(key = "recs_header") { dev.asfakul.yumeiro.ui.screens.watch.WatchSectionLabel(tr(R.string.more_like_this, "More like this")) }
            item(key = "recs") {
                androidx.compose.foundation.lazy.LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(d.recommendations.size, key = { "rec_" + d.recommendations[it].key }) { k ->
                        val r = d.recommendations[k]
                        PosterCard(r, onClick = { onOpenItem(r) })
                    }
                }
            }
        }
        }
    }
    WatchLightsOverlay()
    }
    // Scroll so the playing episode is visible when the page opens / the episode changes.
    LaunchedEffect(state.index, season) {
        if (useGrid || tab != WatchTab.DETAILS) return@LaunchedEffect
        val k = shown.indexOfFirst { it.index == state.index }
        // tabs, title, meta, facts, servers, plot, episode label, [season], then the episodes.
        if (k > 0) listState.scrollToItem((4 + (if (seasons.size > 1) 1 else 0) + k).coerceAtLeast(0))
    }

    if (sheet != null) {
        val sheetPal = dev.asfakul.yumeiro.ui.theme.LocalMtPalette.current
        dev.asfakul.yumeiro.ui.components.YuSheet(onDismissRequest = { sheet = null }, containerColor = sheetPal.surfaceContainer, shape = dev.asfakul.yumeiro.ui.theme.Yume.shapeSheet, dragHandle = dev.asfakul.yumeiro.ui.components.sheetDragHandle()) {
          androidx.compose.runtime.CompositionLocalProvider(LocalPanelInk provides sheetPal.textPrimary) {
            Text(if (sheet == Sheet.SOURCES) "Sources" else tr(R.string.subtitles, "Subtitles"), color = sheetPal.textPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            Box(Modifier.fillMaxWidth().heightIn(max = 460.dp)) {
                Column {
                    when (sheet) {
                        Sheet.SOURCES -> SourcesPanel(state, { key -> player?.selectAudio?.invoke(key) == true }) { i -> sheet = null; OnlineSession.switchSource(context, i, player?.positionMs?.invoke() ?: 0L) }
                        Sheet.SUBTITLES -> SubtitlesPanel(state, { player?.positionMs?.invoke() ?: 0L }) { sub -> sheet = null; OnlineSession.addSubtitle(context, sub, player?.positionMs?.invoke() ?: 0L) }
                        null -> {}
                    }
                }
            }
        }
          }
    }
}

/** r37 item 14: how long the "Skipped intro · Undo" note stays. */
internal const val UNDO_SKIP_MS = 6_000L
/** r41 item 54: how long the position must stay inside a segment before it is skipped by itself. */
internal const val AUTO_SKIP_SETTLE_MS = 450L

/** r37 item 13: AniSkip / IntroDB times as seek bar marks. Pure. */
internal fun seekMarksOf(segments: List<dev.asfakul.yumeiro.online.anime.AniSkip.Segment>): List<dev.asfakul.yumeiro.player.SeekMarks.Mark> = segments.map { seg ->
    val k = when (seg.kind) {
        dev.asfakul.yumeiro.online.anime.AniSkip.Kind.RECAP -> dev.asfakul.yumeiro.player.SeekMarks.Kind.RECAP
        dev.asfakul.yumeiro.online.anime.AniSkip.Kind.OUTRO, dev.asfakul.yumeiro.online.anime.AniSkip.Kind.MIXED_OUTRO -> dev.asfakul.yumeiro.player.SeekMarks.Kind.OUTRO
        else -> dev.asfakul.yumeiro.player.SeekMarks.Kind.INTRO
    }
    dev.asfakul.yumeiro.player.SeekMarks.Mark(k, seg.startMs, seg.endMs)
}

/**
 * r37 item 22: Skip intro / outro for a downloaded file: the times saved with the download (see
 * dev.asfakul.yumeiro.online.download.OfflineSkips) drive the same button, auto-skip and seek-bar marks as online.
 */
@Composable
fun BoxScope.OfflineSkipOverlay(player: dev.asfakul.yumeiro.ui.screens.video.PlayerHandle, videoId: String, controlsVisible: Boolean = false) {
    val context = androidx.compose.ui.platform.LocalContext.current
    remember { dev.asfakul.yumeiro.online.OnlineSettings.init(context); true }
    val key = dev.asfakul.yumeiro.online.download.OfflineSkips.keyOf(videoId)
    androidx.compose.runtime.DisposableEffect(key) { onDispose { dev.asfakul.yumeiro.online.anime.AnimeSync.clearOffline(key) } }
    SkipButton(player, controlsVisible)
}

@Composable
/** `internal` for OnlineSwitchesEffectDeviceTest (G9 auto_skip effect). */
internal fun BoxScope.SkipButton(player: dev.asfakul.yumeiro.ui.screens.video.PlayerHandle, controlsVisible: Boolean = false) {
    val skips by dev.asfakul.yumeiro.online.anime.AnimeSync.skips.collectAsState()
    val auto by dev.asfakul.yumeiro.online.OnlineSettings.autoSkip.collectAsState()
    val all = skips?.segments.orEmpty()
    // r48 item 12: with no community times for this title, the controls offer the user's quick skip (+85 s by default).
    QuickSkip(player, visible = controlsVisible && all.isEmpty())
    // r37 item 13: the seek bar shows these times; they go when this player (or its times) go.
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { dev.asfakul.yumeiro.player.SeekMarks.clear() } }
    if (all.isEmpty()) { LaunchedEffect(skips?.key) { dev.asfakul.yumeiro.player.SeekMarks.clear() }; return }
    var pos by remember { mutableStateOf(0L) }
    var duration by remember(skips?.key) { mutableStateOf(0L) }
    val autoDone = remember(skips?.key) { HashSet<Long>() }
    LaunchedEffect(skips?.key) {
        while (true) {
            pos = player.positionMs()
            player.durationMs().takeIf { it > 0 }?.let { duration = it }
            kotlinx.coroutines.delay(400)
        }
    }
    // SKIP-1: the submission that fits this video's length, once the player knows it.
    val segments = remember(all, duration) { dev.asfakul.yumeiro.online.anime.AniSkip.pick(all, duration) }
    LaunchedEffect(segments) { dev.asfakul.yumeiro.player.SeekMarks.set(seekMarksOf(segments)) }
    val current = segments.firstOrNull { it.contains(pos) }
    // r37 item 14: one switch for every title. With it on, every known intro / recap / outro is skipped by
    // itself; times submitted for another cut of the episode (may be a little off) leave a short Undo note.
    var undo by remember(skips?.key) { mutableStateOf<dev.asfakul.yumeiro.online.anime.AniSkip.Segment?>(null) }
    // 22-Dec item 30: Streaming → "Skip recaps too" off keeps recaps on the Skip button.
    val recaps by dev.asfakul.yumeiro.online.StreamPrefs.skipRecap.collectAsState()
    val autoFor = { seg: dev.asfakul.yumeiro.online.anime.AniSkip.Segment -> auto && (recaps || dev.asfakul.yumeiro.online.StreamPrefs.autoSkips(seg.kind)) }
    LaunchedEffect(current, auto, recaps) {
        val seg = current ?: return@LaunchedEffect
        if (!autoFor(seg) || seg.startMs in autoDone) return@LaunchedEffect
        // r41 item 54: the skip was marked done before the jump was known to land, so a jump the player dropped
        // (made while a resume seek or the first buffering was still going on) left the intro playing for good.
        // Now: the position must still be inside the segment a moment later, then jump and check it landed; up to
        // three tries. Leaving the segment cancels this effect (= landed).
        kotlinx.coroutines.delay(AUTO_SKIP_SETTLE_MS)
        if (!seg.contains(player.positionMs())) return@LaunchedEffect
        autoDone.add(seg.startMs)
        if (!seg.fits) undo = seg
        repeat(3) { attempt ->
            player.seekTo(seg.endMs)
            android.util.Log.i("YuSkip", "r41-54 auto-skip ${seg.kind} ${seg.startMs}-${seg.endMs} try=${attempt + 1}")
            kotlinx.coroutines.delay(900)
            if (player.positionMs() >= seg.endMs - 1_500) return@LaunchedEffect
        }
    }
    LaunchedEffect(undo) { if (undo != null) { kotlinx.coroutines.delay(UNDO_SKIP_MS); undo = null } }
    val ask = current != null && !autoFor(current)
    // SKIP-1: on TV the button takes D-pad focus when it shows, so OK skips (the remote can't tap it).
    val tv = dev.asfakul.yumeiro.ui.tv.LocalTvMode.current
    val skipFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(current?.startMs, ask, tv) { if (tv && ask) { kotlinx.coroutines.delay(150); runCatching { skipFocus.requestFocus() } } }
    val undoFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(undo, tv) { if (tv && undo != null) { kotlinx.coroutines.delay(150); runCatching { undoFocus.requestFocus() } } }
    AnimatedVisibility(visible = undo != null, enter = dev.asfakul.yumeiro.ui.components.AppMessageEnter, exit = dev.asfakul.yumeiro.ui.components.AppMessageExit,
        modifier = Modifier.align(Alignment.BottomCenter)) {
        val seg = undo ?: return@AnimatedVisibility
        val text = when (seg.kind) {
            dev.asfakul.yumeiro.online.anime.AniSkip.Kind.RECAP -> tr(R.string.sk_skipped_recap, "Skipped recap")
            dev.asfakul.yumeiro.online.anime.AniSkip.Kind.OUTRO, dev.asfakul.yumeiro.online.anime.AniSkip.Kind.MIXED_OUTRO -> tr(R.string.sk_skipped_outro, "Skipped outro")
            else -> tr(R.string.sk_skipped_intro, "Skipped intro")
        }
        val msg = dev.asfakul.yumeiro.ui.components.AppMessages.Message(0L, text, dev.asfakul.yumeiro.ui.components.AppMessages.Kind.INFO,
            tr(R.string.hx_undo, "Undo"), { player.seekTo(seg.startMs); undo = null }, UNDO_SKIP_MS)
        // TV: the remote's OK lands on the note itself, so there the whole note is Undo.
        dev.asfakul.yumeiro.ui.components.AppMessagePill(msg, onDismiss = { if (tv) player.seekTo(seg.startMs); undo = null },
            modifier = Modifier.navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 120.dp).focusRequester(undoFocus),
            tag = "online_skip_undo")
    }
    AnimatedVisibility(visible = ask, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.BottomEnd)) {
        val seg = current ?: return@AnimatedVisibility
        Surface(
            shape = yuRound(12), color = SpotifyGreen,
            modifier = Modifier.navigationBarsPadding().padding(end = 20.dp, bottom = 120.dp).clip(yuRound(12))
                .focusRequester(skipFocus)
                .clickable(onClickLabel = seg.kind.label) { player.seekTo(seg.endMs) }.testTag(if (seg.kind == dev.asfakul.yumeiro.online.anime.AniSkip.Kind.OUTRO || seg.kind == dev.asfakul.yumeiro.online.anime.AniSkip.Kind.MIXED_OUTRO) "online_skip_outro" else "online_skip"),
        ) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.SkipNext, null, tint = OnAccent, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text(seg.kind.label, color = OnAccent, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        }
    }
}

/**
 * Searches every subtitle site for the playing title / episode: the keyless ones (OpenSubtitles v3, SubtitleCat)
 * always, OpenSubtitles.com / SubDL / SubSource when a key is set. R28 item 51: filters by language (every
 * language, or all at once), country (all its languages), site, hearing-impaired and machine-translated files.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SubtitlesPanel(state: OnlineSession.State, positionMs: () -> Long, onPick: (dev.asfakul.yumeiro.online.OnlineSubtitle) -> Unit) {
    val ink = LocalPanelInk.current
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val osKey by dev.asfakul.yumeiro.online.OnlineSettings.openSubtitlesKey.collectAsState()
    val subdlKey by dev.asfakul.yumeiro.online.OnlineSettings.subdlKey.collectAsState()
    val subsourceKey by dev.asfakul.yumeiro.online.OnlineSettings.subsourceKey.collectAsState()
    val lang by dev.asfakul.yumeiro.online.OnlineSettings.subtitleLang.collectAsState()
    val hub = dev.asfakul.yumeiro.online.subtitles.SubtitleHub
    val wl = dev.asfakul.yumeiro.l10n.WorldLanguages
    var searchLang by remember(lang) { mutableStateOf(lang) }
    var country by remember { mutableStateOf<String?>(null) }
    var site by remember { mutableStateOf<String?>(null) }
    var hideHi by remember { mutableStateOf(false) }
    var hideMachine by remember { mutableStateOf(false) }
    var pickLang by remember { mutableStateOf(false) }
    var pickCountry by remember { mutableStateOf(false) }
    var outcome by remember(state.videoId) { mutableStateOf<dev.asfakul.yumeiro.online.subtitles.SubtitleHub.Outcome?>(null) }
    var busy by remember { mutableStateOf(false) }
    var fetching by remember { mutableStateOf<String?>(null) }
    // A country searches every language and keeps that country's; one language searches just that one.
    val asked = if (country != null) hub.ALL_LANGUAGES else searchLang
    LaunchedEffect(state.videoId, osKey, subdlKey, subsourceKey, asked) {
        busy = true
        outcome = runCatching {
            hub.search(
                dev.asfakul.yumeiro.network.NetworkClient.get(context), dev.asfakul.yumeiro.online.anime.AnimeIds.cleanTitle(state.detail.name),
                state.detail.imdbId, state.episode?.season, state.episode?.episode, asked, fallbackLanguage = lang,
            )
        }.getOrElse { dev.asfakul.yumeiro.online.subtitles.SubtitleHub.Outcome(emptyList(), mapOf("Search" to (it.message ?: "failed")), emptyList()) }
        busy = false
    }
    if (pickLang) dev.asfakul.yumeiro.ui.components.LanguagePickerDialog(
        title = tr(R.string.sf_language, "Subtitle language"), selected = searchLang, onDismiss = { pickLang = false },
        allLabel = tr(R.string.lp_all_languages, "All languages"),
    ) { code -> pickLang = false; searchLang = code; country = null }
    if (pickCountry) dev.asfakul.yumeiro.ui.components.CountryPickerDialog(
        title = tr(R.string.sf_country, "Country"), selected = country, anyLabel = tr(R.string.sf_any_country, "Any country"),
        onDismiss = { pickCountry = false },
    ) { cc -> pickCountry = false; country = cc }
    val countryLangs = remember(country) { country?.let { wl.languagesOf(it).toSet() } }
    val all = outcome?.hits.orEmpty()
    val hits = remember(all, countryLangs, site, hideHi, hideMachine) {
        hub.filter(all, countryLangs, site, hideHi, hideMachine)
    }
    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.testTag("online_subtitle_panel")) {
        // r50 item 8 (owner: "the subtitle button shows the translation feature, an advanced feature, first"): the
        // translation is one folded row at the end of the panel; picking a subtitle comes first.
        item {
            Text(
                if (state.subtitles.isEmpty()) tr(R.string.no_subtitles_came_with_this_source, "No subtitles came with this source.") else "${state.subtitles.size} subtitle track${if (state.subtitles.size == 1) "" else "s"} from the source — pick them in Captions.",
                color = ink.copy(alpha = 0.55f), fontSize = 11.sp, modifier = Modifier.padding(4.dp),
            )
        }
        item(key = "filters") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.testTag("subtitle_filters")) {
                PanelPickerRow(tr(R.string.sf_language_short, "Language"),
                    if (country != null) tr(R.string.sf_country_languages, "Languages of %1\$s", java.util.Locale("", country!!).displayCountry)
                    else if (searchLang == hub.ALL_LANGUAGES) tr(R.string.lp_all_languages, "All languages") else wl.name(searchLang),
                    "subtitle_filter_lang", enabled = !busy) { pickLang = true }
                PanelPickerRow(tr(R.string.sf_country, "Country"), country?.let { java.util.Locale("", it).displayCountry } ?: tr(R.string.sf_any_country, "Any country"),
                    "subtitle_filter_country", enabled = !busy) { pickCountry = true }
                val sites = outcome?.providers ?: hub.all()
                PanelDropdown(tr(R.string.sf_site, "Site"), site ?: tr(R.string.sf_all_sites, "All sites"),
                    listOf("" to tr(R.string.sf_all_sites, "All sites")) + sites.map { it to it }, site ?: "", "subtitle_filter_site") { site = it.ifBlank { null } }
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.FilterChip(hideHi, { hideHi = !hideHi }, { Text(tr(R.string.sf_hide_hi, "Hide hearing-impaired"), fontSize = 12.sp) },
                        modifier = Modifier.testTag("subtitle_filter_hi"))
                    androidx.compose.material3.FilterChip(hideMachine, { hideMachine = !hideMachine }, { Text(tr(R.string.sf_hide_machine, "Hide machine-translated"), fontSize = 12.sp) },
                        modifier = Modifier.testTag("subtitle_filter_machine"))
                }
                if (outcome != null && !busy) Text(tr(R.string.sf_shown, "%1\$d of %2\$d subtitles", hits.size, all.size), color = ink.copy(alpha = 0.55f), fontSize = 11.sp,
                    modifier = Modifier.testTag("subtitle_filter_count"))
            }
        }
        val sitesLabel = outcome?.providers?.joinToString(", ") ?: hub.all().joinToString(", ")
        if (busy) item { Row(Modifier.padding(6.dp), verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(color = SpotifyGreen, strokeWidth = 2.dp, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.searching, sitesLabel, if (asked == hub.ALL_LANGUAGES) tr(R.string.lp_all_languages, "All languages") else wl.name(asked)), color = ink.copy(alpha = 0.6f), fontSize = 12.sp) } }
        outcome?.errors?.forEach { (s, e) -> item(key = "err_$s") { Text("$s: $e", color = ink.copy(alpha = 0.5f), fontSize = 11.sp, modifier = Modifier.padding(horizontal = 6.dp)) } }
        if (outcome != null && hits.isEmpty() && !busy) item { Text(stringResource(R.string.nothing_found_in_this_language), color = ink.copy(alpha = 0.6f), fontSize = 12.sp, modifier = Modifier.padding(6.dp)) }
        itemsIndexed(hits, key = { _, r -> r.key }) { _, r ->
            Row(
                Modifier.fillMaxWidth().clip(yuRound(12)).background(ink.copy(alpha = 0.06f)).clickable(enabled = fetching == null) {
                    fetching = r.key
                    scope.launch {
                        val link = runCatching {
                            hub.resolve(context, dev.asfakul.yumeiro.network.NetworkClient.get(context), r, state.episode?.season, state.episode?.episode)
                        }
                        fetching = null
                        link.onSuccess { onPick(dev.asfakul.yumeiro.online.OnlineSubtitle("${wl.name(r.language)} · ${r.provider}", it, emptyMap())) }
                            .onFailure { dev.asfakul.yumeiro.ui.components.AppMessages.error(context, dev.asfakul.yumeiro.online.OnlineErrors.friendly(it, "Couldn't get the subtitle.")) }
                    }
                }.padding(12.dp).testTag("online_subtitle_result"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(r.release, color = ink, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(listOfNotNull(r.provider, wl.name(r.language), "${r.downloads} downloads".takeIf { r.downloads > 0 }, "HI".takeIf { r.hearingImpaired },
                        tr(R.string.sf_machine, "machine-translated").takeIf { r.machine }, "season pack".takeIf { r.seasonPack }, r.uploader).joinToString(" · "),
                        color = ink.copy(alpha = 0.55f), fontSize = 11.sp, modifier = Modifier.testTag("online_subtitle_meta"))
                }
                if (fetching == r.key) CircularProgressIndicator(color = SpotifyGreen, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
            }
        }
        item(key = "translate") {
            var open by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
            if (open) TranslateSubtitlesCard(positionMs)
            else Row(
                Modifier.fillMaxWidth().clip(yuRound(12)).background(ink.copy(alpha = 0.06f)).clickable { open = true }
                    .padding(12.dp).testTag("online_subtitle_translate_open"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.Translate, null, tint = ink.copy(alpha = 0.7f), modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.st_title), color = ink, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Icon(Icons.Default.ExpandMore, null, tint = ink.copy(alpha = 0.7f), modifier = Modifier.size(20.dp))
            }
        }
    }
}

/**
 * B20 S6: the subtitle translation controls: language, Translated / Romanised / Both, the engine when there is a
 * choice, and progress. Work runs in [dev.asfakul.yumeiro.subtitles.translate.SubtitleTranslate] (it outlives the panel).
 */
@Composable
internal fun TranslateSubtitlesCard(positionMs: () -> Long, subject: (() -> dev.asfakul.yumeiro.subtitles.translate.SubtitleTranslate.Subject?)? = null) {
    val ink = LocalPanelInk.current
    val context = LocalContext.current
    val tl = dev.asfakul.yumeiro.subtitles.translate.SubtitleTranslate
    val status by tl.status.collectAsState()
    var settings by remember { mutableStateOf(tl.settings(context)) }
    val engines = remember { tl.engines(context) }
    val engine = tl.engineFor(context, settings)
    val latin = dev.asfakul.yumeiro.subtitles.translate.Romanize.supports(settings.target)
    val busy = status is dev.asfakul.yumeiro.subtitles.translate.SubtitleTranslate.Status.Finding || status is dev.asfakul.yumeiro.subtitles.translate.SubtitleTranslate.Status.Translating
    val aiCfg by dev.asfakul.yumeiro.intel.ai.AiSettings.config.collectAsState()
    val personal by dev.asfakul.yumeiro.intel.ai.AiPersonal.prefs.collectAsState()
    LaunchedEffect(Unit) { dev.asfakul.yumeiro.intel.ai.AiPersonal.get(context); dev.asfakul.yumeiro.intel.ai.AiSettings.get(context) }
    // R28 item 25: the models this key can use, best first; unavailable ones (last probe failed) are left out.
    val models = remember(aiCfg.preset, aiCfg.model, engine) {
        if (engine != dev.asfakul.yumeiro.subtitles.translate.SubtitleTranslate.Engine.AI) emptyList()
        else {
            val st = dev.asfakul.yumeiro.intel.ai.AiSettings.status.value
            dev.asfakul.yumeiro.intel.ai.AiCatalog.rank(aiCfg.preset, dev.asfakul.yumeiro.intel.ai.AiSettings.cachedModels(context))
                .filter { dev.asfakul.yumeiro.intel.ai.AiCatalog.kindOf(it) == dev.asfakul.yumeiro.intel.ai.AiModelKind.CHAT && st[it.id]?.ok != false }
                .take(30)
        }
    }
    Column(
        Modifier.fillMaxWidth().clip(yuRound(14)).background(ink.copy(alpha = 0.06f)).padding(12.dp).testTag("subtitle_translate_card"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(R.string.st_title), color = ink, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Text(
            when (engine) {
                dev.asfakul.yumeiro.subtitles.translate.SubtitleTranslate.Engine.DEVICE -> stringResource(R.string.st_device)
                dev.asfakul.yumeiro.subtitles.translate.SubtitleTranslate.Engine.AI -> stringResource(R.string.st_ai)
                dev.asfakul.yumeiro.subtitles.translate.SubtitleTranslate.Engine.GOOGLE -> stringResource(R.string.st_google)
                null -> stringResource(R.string.st_tv_needs_key)
            },
            color = ink.copy(alpha = 0.6f), fontSize = 11.sp,
        )
        // R28 item 25: one labelled dropdown per choice instead of rows of chips.
        // R28 item 51: every language the engine can write (all of them with Yumeiro AI), searchable and by country.
        var pickLang by remember { mutableStateOf(false) }
        PanelPickerRow(tr(R.string.l10n_language, "Language"), tl.nameOf(settings.target), "subtitle_translate_lang", enabled = !busy) { pickLang = true }
        if (pickLang) dev.asfakul.yumeiro.ui.components.LanguagePickerDialog(
            title = tr(R.string.st_translate_into, "Translate into"), selected = settings.target, onDismiss = { pickLang = false },
            allowed = tl.targets(if (engines.contains(dev.asfakul.yumeiro.subtitles.translate.SubtitleTranslate.Engine.AI)) dev.asfakul.yumeiro.subtitles.translate.SubtitleTranslate.Engine.AI else engine),
        ) { code -> pickLang = false; settings = settings.copy(target = code, everyday = tl.everydayFor(context, code)); tl.save(context, settings) }
        if (latin) PanelDropdown(tr(R.string.style, "Style"), settings.mode.label,
            dev.asfakul.yumeiro.subtitles.translate.SubtitleTranslate.Mode.entries.map { it.code to it.label }, settings.mode.code,
            "subtitle_translate_mode", enabled = !busy) { c -> settings = settings.copy(mode = dev.asfakul.yumeiro.subtitles.translate.SubtitleTranslate.Mode.of(c)) }
        if (engines.size > 1) PanelDropdown(tr(R.string.engine, "Engine"), engine?.label ?: "", engines.map { it.code to it.label }, engine?.code,
            "subtitle_translate_engine", enabled = !busy) { c -> settings = settings.copy(engine = dev.asfakul.yumeiro.subtitles.translate.SubtitleTranslate.Engine.of(c)) }
        if (models.size > 1) PanelDropdown(tr(R.string.ai_model, "AI model"), models.firstOrNull { it.id == aiCfg.model }?.name ?: aiCfg.model,
            models.map { it.id to it.name }, aiCfg.model, "subtitle_translate_model", enabled = !busy) { id ->
            dev.asfakul.yumeiro.intel.ai.AiSettings.setModel(context, id)
        }
        // Owner 2026-11-29: Banglish / Hinglish style (everyday English words kept, in the language's own script).
        Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).clip(yuRound(10))
            .clickable(enabled = !busy, role = androidx.compose.ui.semantics.Role.Switch) {
                settings = settings.copy(everyday = !settings.everyday); tl.save(context, settings)
            }
            .padding(horizontal = 4.dp).testTag("subtitle_translate_everyday"), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(tl.everydayName(settings.target), color = ink, fontSize = 12.sp)
                if (settings.everyday && engine != dev.asfakul.yumeiro.subtitles.translate.SubtitleTranslate.Engine.AI)
                    Text(stringResource(R.string.st_everyday_needs_ai), color = ink.copy(alpha = 0.6f), fontSize = 11.sp,
                        modifier = Modifier.testTag("subtitle_translate_everyday_note"))
            }
            androidx.compose.material3.Switch(settings.everyday, null, enabled = !busy,
                colors = androidx.compose.material3.SwitchDefaults.colors(checkedTrackColor = SpotifyGreen))
        }
        if (engine == dev.asfakul.yumeiro.subtitles.translate.SubtitleTranslate.Engine.AI) {
            Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).clip(yuRound(10))
                .clickable(enabled = !busy, role = androidx.compose.ui.semantics.Role.Switch) { dev.asfakul.yumeiro.intel.ai.AiPersonal.setKeepHonorifics(context, !personal.keepHonorifics) }
                .padding(horizontal = 4.dp).testTag("subtitle_translate_honorifics"), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.keep_honorifics_san_senpai), color = ink, fontSize = 12.sp, modifier = Modifier.weight(1f))
                androidx.compose.material3.Switch(personal.keepHonorifics, null, enabled = !busy,
                    colors = androidx.compose.material3.SwitchDefaults.colors(checkedTrackColor = SpotifyGreen))
            }
        }
        SpeakSubtitlesRow()
        when (val st = status) {
            is dev.asfakul.yumeiro.subtitles.translate.SubtitleTranslate.Status.Finding -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(color = SpotifyGreen, strokeWidth = 2.dp, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(8.dp))
                Text(st.what, color = ink.copy(alpha = 0.7f), fontSize = 12.sp)
            }
            is dev.asfakul.yumeiro.subtitles.translate.SubtitleTranslate.Status.Translating -> Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                androidx.compose.material3.LinearProgressIndicator(
                    progress = { if (st.total == 0) 0f else st.done.toFloat() / st.total }, color = SpotifyGreen, trackColor = ink.copy(alpha = 0.12f),
                    modifier = Modifier.fillMaxWidth().testTag("subtitle_translate_progress"),
                )
                Text(stringResource(R.string.st_progress, st.done, st.total, st.source), color = ink.copy(alpha = 0.6f), fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
            }
            is dev.asfakul.yumeiro.subtitles.translate.SubtitleTranslate.Status.Ready ->
                Text(stringResource(R.string.st_ready, st.label, st.source), color = SpotifyGreen, fontSize = 12.sp, modifier = Modifier.testTag("subtitle_translate_ready"))
            is dev.asfakul.yumeiro.subtitles.translate.SubtitleTranslate.Status.Failed ->
                Text(st.message, color = ErrorColor, fontSize = 12.sp, modifier = Modifier.testTag("subtitle_translate_error"))
            else -> {}
        }
        TranslateSearchButton(enabled = !busy)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (busy) dev.asfakul.yumeiro.ui.components.GlassOutlinedButton(onClick = { tl.cancel() }, modifier = Modifier.testTag("subtitle_translate_stop")) { Text(stringResource(R.string.stop), color = ink) }
            else androidx.compose.material3.Button(
                onClick = { tl.start(context, positionMs(), settings, subject?.invoke()) }, enabled = engine != null,
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = Color.Black),
                modifier = Modifier.testTag("subtitle_translate_start"),
            ) { Text(if (status is dev.asfakul.yumeiro.subtitles.translate.SubtitleTranslate.Status.Ready) tr(R.string.make_another, "Make another") else tr(R.string.translate, "Translate")) }
        }
    }
}

/**
 * r54 item 8 (D54-dub): "Speak subtitles", the same switch row as the style above. The line under it says what the
 * dub does now (getting the voice ready, speaking in a language, or why it can't).
 */
@Composable
private fun SpeakSubtitlesRow() {
    val ink = LocalPanelInk.current
    val context = LocalContext.current
    val dub = dev.asfakul.yumeiro.subtitles.dub.SubtitleDub
    val on by dub.on.collectAsState()
    val st by dub.status.collectAsState()
    LaunchedEffect(Unit) { dub.load(context) }
    Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).clip(yuRound(10))
        .clickable(role = androidx.compose.ui.semantics.Role.Switch) { dub.setEnabled(context, !on) }
        .padding(horizontal = 4.dp).testTag("subtitle_dub"), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.dub_speak_subtitles), color = ink, fontSize = 12.sp)
            val line = when (val s = st) {
                is dev.asfakul.yumeiro.subtitles.dub.SubtitleDub.Status.Preparing -> stringResource(R.string.dub_preparing)
                is dev.asfakul.yumeiro.subtitles.dub.SubtitleDub.Status.Speaking -> stringResource(R.string.dub_speaking, s.language)
                is dev.asfakul.yumeiro.subtitles.dub.SubtitleDub.Status.Unavailable -> s.message
                else -> if (on) "" else stringResource(R.string.dub_summary)
            }
            if (line.isNotEmpty()) Text(line, color = if (st is dev.asfakul.yumeiro.subtitles.dub.SubtitleDub.Status.Unavailable) ErrorColor else ink.copy(alpha = 0.6f),
                fontSize = 11.sp, modifier = Modifier.testTag("subtitle_dub_status"))
        }
        androidx.compose.material3.Switch(on, null, colors = androidx.compose.material3.SwitchDefaults.colors(checkedTrackColor = SpotifyGreen),
            modifier = Modifier.testTag("subtitle_dub_switch"))
    }
}

/**
 * r53 item 24: searches the subtitle sites from inside the translation (regular player). The English file picked there
 * is loaded and becomes the translation's source ([dev.asfakul.yumeiro.subtitles.translate.SubtitleTranslate.reuseSaved]).
 */
@Composable
private fun TranslateSearchButton(enabled: Boolean) {
    val search = dev.asfakul.yumeiro.ui.screens.video.PlayerSubtitleHooks.translateSearch.value ?: return
    val ink = LocalPanelInk.current
    dev.asfakul.yumeiro.ui.components.GlassOutlinedButton(onClick = { search() }, enabled = enabled, modifier = Modifier.fillMaxWidth().testTag("subtitle_translate_search")) {
        Icon(Icons.Default.Search, null, tint = ink, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(stringResource(R.string.search_subtitles_online), color = ink, fontSize = 13.sp)
    }
}

/**
 * R28 item 6: the same translation card in the regular player (Telegram posts, links, files, network shares), on its
 * own sheet-like dialog. [subject] is read when Translate is pressed, so subtitles loaded a moment ago count.
 */
@Composable
internal fun TranslateSubtitlesDialog(positionMs: () -> Long, subject: () -> dev.asfakul.yumeiro.subtitles.translate.SubtitleTranslate.Subject?, onDismiss: () -> Unit) {
    dev.asfakul.yumeiro.ui.components.TsukiDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.st_title), color = dev.asfakul.yumeiro.ui.theme.TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            androidx.compose.runtime.CompositionLocalProvider(LocalPanelInk provides dev.asfakul.yumeiro.ui.theme.TextPrimary) {
                Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()).testTag("player_translate_dialog")) {
                    TranslateSubtitlesCard(positionMs, subject)
                }
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = onDismiss, modifier = Modifier.testTag("player_translate_close")) { Text(stringResource(R.string.close), color = SpotifyGreen) } },
    )
}

/** R28 item 51: a labelled row that opens a picker dialog (same look as [PanelDropdown]). */
@Composable
private fun PanelPickerRow(label: String, value: String, tag: String, enabled: Boolean = true, onClick: () -> Unit) {
    val ink = LocalPanelInk.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(yuRound(10)).background(ink.copy(alpha = 0.08f))
            .clickable(enabled = enabled, onClickLabel = tr(R.string.choose, "Choose %1\$s", label)) { onClick() }
            .padding(horizontal = 12.dp, vertical = 6.dp).testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = ink.copy(alpha = 0.65f), fontSize = 12.sp, modifier = Modifier.width(88.dp), maxLines = 1)
        Text(value, color = ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Icon(Icons.Default.ArrowDropDown, null, tint = ink.copy(alpha = 0.7f))
    }
}

/** R28 item 25: a labelled dropdown row for the player panels (works with touch and the TV D-pad). */
@Composable
private fun PanelDropdown(label: String, value: String, options: List<Pair<String, String>>, selected: String?, tag: String, enabled: Boolean = true, onPick: (String) -> Unit) {
    val ink = LocalPanelInk.current
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(yuRound(10)).background(ink.copy(alpha = 0.08f))
                .clickable(enabled = enabled, onClickLabel = tr(R.string.choose, "Choose %1\$s", label)) { open = true }
                .padding(horizontal = 12.dp, vertical = 6.dp).testTag(tag),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, color = ink.copy(alpha = 0.65f), fontSize = 12.sp, modifier = Modifier.width(88.dp), maxLines = 1)
            Text(value, color = ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Icon(Icons.Default.ArrowDropDown, null, tint = ink.copy(alpha = 0.7f))
        }
        dev.asfakul.yumeiro.ui.components.YuMenu(open, { open = false }, modifier = Modifier.heightIn(max = 320.dp).testTag("${tag}_menu")) {
            options.forEach { (code, name) ->
                dev.asfakul.yumeiro.ui.components.YuMenuItem(
                    text = { Text(name, fontWeight = if (code == selected) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1) },
                    onClick = { open = false; onPick(code) },
                    trailingIcon = { if (code == selected) Icon(Icons.Default.Check, stringResource(R.string.selected), tint = SpotifyGreen) },
                    modifier = Modifier.testTag("${tag}_$code"),
                )
            }
        }
    }
}

/** Outlives the screen so a cast that is being prepared still starts if the user navigates away. */
private val castScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate)

/** Sends the playing source to a Chromecast / Google TV (picks a device first if needed). */
private fun castCurrent(context: android.content.Context, state: OnlineSession.State, player: dev.asfakul.yumeiro.ui.screens.video.PlayerHandle) {
    val link = state.link ?: return
    val activity = com.lagradost.cloudstream3.CommonActivity.activity ?: (context as? android.app.Activity) ?: return
    if (link.headers.isNotEmpty() || link.referer != null) {
        dev.asfakul.yumeiro.ui.components.AppMessages.show(context, tr(R.string.this_source_needs_special_request_headers, "This source needs special request headers; if the TV can't play it, pick another source and cast again"))
    }
    // R17: SRT subtitles are converted to WebVTT on the phone first (CastSupport.prepareSubtitles),
    // off the main thread; the cast starts once that is done.
    val start: () -> Unit = { castScope.launch {
        val subs = dev.asfakul.yumeiro.cast.CastSupport.prepareSubtitles(
            context, state.subtitles.map { dev.asfakul.yumeiro.cast.CastSupport.Sub(it.language, it.url, it.headers) },
        )
        val ok = dev.asfakul.yumeiro.cast.CastSupport.play(
            context, dev.asfakul.yumeiro.cast.CastSupport.Media(
                url = link.url, title = state.detail.name, subtitle = state.episode?.let { e -> listOfNotNull(e.season?.let { "S$it" }, e.episode?.let { "E$it" }, e.name).joinToString(" ") },
                posterUrl = state.detail.posterUrl, isHls = link.isHls, isDash = link.isDash, positionMs = player.positionMs(),
                subtitles = subs,
            ),
        )
        val am = dev.asfakul.yumeiro.ui.components.AppMessages
        when (ok) {
            dev.asfakul.yumeiro.cast.CastSupport.Outcome.OK -> { player.pause(); am.success(context, tr(R.string.casting, "Casting %1\$s", state.detail.name)) }
            dev.asfakul.yumeiro.cast.CastSupport.Outcome.UNREACHABLE -> am.error(context, tr(R.string.cast_unreachable, "This source only plays on this device, so the TV can't open it. Pick another source and cast again"))
            dev.asfakul.yumeiro.cast.CastSupport.Outcome.TV_REFUSED -> am.error(context, tr(R.string.cast_tv_refused, "The TV couldn't play this source. Pick another source and cast again"))
            dev.asfakul.yumeiro.cast.CastSupport.Outcome.NOT_CONNECTED -> am.error(context, tr(R.string.cast_not_connected, "Couldn't connect to the TV. Make sure it is on the same Wi-Fi and try again"))
        }
    } }
    if (!dev.asfakul.yumeiro.cast.CastSupport.reachableByTv(link.url)) {
        dev.asfakul.yumeiro.ui.components.AppMessages.error(context, tr(R.string.cast_unreachable, "This source only plays on this device, so the TV can't open it. Pick another source and cast again"))
        return
    }
    if (dev.asfakul.yumeiro.cast.CastSupport.connected(context)) start()
    else {
        val failed = { activity.runOnUiThread { dev.asfakul.yumeiro.ui.components.AppMessages.error(context, tr(R.string.cast_not_connected, "Couldn't connect to the TV. Make sure it is on the same Wi-Fi and try again")) } }
        dev.asfakul.yumeiro.cast.CastSupport.whenConnected(context, onFailed = failed) { activity.runOnUiThread { start() } }
        if (!dev.asfakul.yumeiro.cast.CastSupport.pickDevice(activity)) failed()
    }
}

/** "Download" in the player: asks where/how first ([dev.asfakul.yumeiro.ui.screens.downloads.DownloadPrompt]). */
/** Round 9: audio-language chips for the current links (only when they really differ). */
internal fun audioOptionsFor(links: List<dev.asfakul.yumeiro.online.OnlineLink>, version: String): List<dev.asfakul.yumeiro.ui.screens.watch.AudioFilterOption> {
    val al = dev.asfakul.yumeiro.online.AudioLanguages
    val keys = links.map { al.filterKey(al.ofLink(it, version)) }
    val counts = keys.groupingBy { it }.eachCount()
    if (counts.size <= 1) return emptyList()
    return counts.entries.sortedWith(compareBy<Map.Entry<String, Int>> { when (it.key) { al.ORIG -> 0; "" -> 3; al.DUB_OTHER -> 2; else -> 1 } }.thenByDescending { it.value })
        .map { dev.asfakul.yumeiro.ui.screens.watch.AudioFilterOption(it.key, al.keyLabel(it.key), it.value) }
}

/**
 * Remembers [key] as the preferred audio and switches the audio track of the video that is
 * playing. Round 13: it never changes the source any more (picking a language used to jump to
 * another source and start it from scratch); the source list just puts matching sources first.
 */
internal fun pickAudio(context: android.content.Context, state: OnlineSession.State, key: String?, selectAudio: (String) -> Boolean) {
    val al = dev.asfakul.yumeiro.online.AudioLanguages
    al.setPreferred(context, key)
    if (key == null) return
    if (selectAudio(key)) {
        dev.asfakul.yumeiro.ui.components.AppMessages.show(context, tr(R.string.audio_3, "Audio: %1\$s", al.keyLabel(key)), dev.asfakul.yumeiro.ui.components.AppMessages.Kind.INFO)
        return
    }
    val current = state.links.getOrNull(state.linkIndex)
    if (current != null && al.prefers(al.ofLink(current, state.version), key)) return
    dev.asfakul.yumeiro.ui.components.AppMessages.show(context, tr(R.string.this_video_has_no_audio_track, "This video has no %1\$s audio track. Sources with it are listed first.", al.keyLabel(key)), dev.asfakul.yumeiro.ui.components.AppMessages.Kind.INFO)
}

internal fun askDownloadCurrent(context: android.content.Context, state: OnlineSession.State) {
    val s = dev.asfakul.yumeiro.online.download.DownloadSettings.also { it.init(context) }
    val choice = s.downloader.value
    // r34 item 18: a series asks which episodes (Yumeiro's downloader; an external app only takes what is playing).
    if (choice == dev.asfakul.yumeiro.online.download.ExternalDownloader.IN_APP && PlayerDownload.wantsSheet(state.episodes)) {
        PlayerDownload.open.value = true; return
    }
    // r53 D53-19: with YTG Cloud ready the popup asks first; Offline / Permanent still go to the picked app.
    val external = choice != dev.asfakul.yumeiro.online.download.ExternalDownloader.IN_APP
    val cloudReady = external && dev.asfakul.yumeiro.online.telegram.td.TgAccounts.signedInHint(context)
    if (external && !cloudReady) {
        val err = dev.asfakul.yumeiro.online.download.OnlineDownloads.sendCurrentToExternal(context)
        if (err == null) { dev.asfakul.yumeiro.ui.components.AppMessages.success(context, tr(R.string.sent_to, "Sent to %1\$s", dev.asfakul.yumeiro.online.download.ExternalDownloader.label(choice))); return }
        dev.asfakul.yumeiro.ui.components.AppMessages.show(context, tr(R.string.using_yumeiros_downloader_instead, "%1\$s. Using YumePlus's downloader instead", err))
    }
    dev.asfakul.yumeiro.ui.screens.downloads.DownloadPrompt.ask(context, dev.asfakul.yumeiro.ui.screens.downloads.DownloadPrompt.Request(
        type = dev.asfakul.yumeiro.ui.screens.downloads.DownloadPrompt.Type.CURRENT,
        title = state.detail.name, what = state.episode?.label ?: "this video", count = 1,
        folder = if (state.episode != null) dev.asfakul.yumeiro.online.download.DownloadNaming.seriesFolder(state.detail.name, state.api, state.version) else dev.asfakul.yumeiro.online.download.DownloadGroups.LOOSE,
        quality = state.link?.qualityLabel?.ifBlank { null } ?: tr(R.string.current_source, "Current source"),
        defaultKeep = s.keepByDefault.value,
        alwaysAsk = cloudReady,
        handOff = if (cloudReady) { { dev.asfakul.yumeiro.online.download.OnlineDownloads.sendCurrentToExternal(context) } } else null,
        // OWN-18: size, sub / dub, format and source of what is playing.
        facts = downloadFacts(state.version, state.link),
        sizeFor = state.link?.let { link -> { h -> dev.asfakul.yumeiro.online.download.DownloadSize.probe(
            dev.asfakul.yumeiro.network.NetworkClient.get(context), link.url, dev.asfakul.yumeiro.online.download.OnlineDownloads.headersFor(link), link.isHls, link.isDash, h) } },
    ) { keep -> dev.asfakul.yumeiro.online.download.OnlineDownloads.downloadCurrent(context, keep) })
}

/** OWN-18: the chips the download popup shows for an online title: Sub / Dub, format, source. Pure. */
internal fun downloadFacts(version: String?, link: dev.asfakul.yumeiro.online.OnlineLink?): List<String> = listOfNotNull(
    version?.trim()?.takeIf { it.isNotEmpty() && !it.equals("default", true) },
    link?.let { if (it.isHls) tr(R.string.hls_stream, "HLS stream") else if (it.isDash) tr(R.string.dash_stream, "DASH stream") else tr(R.string.video_file, "Video file") },
    link?.audioTracks?.size?.takeIf { it > 0 }?.let { "+ $it audio ${if (it == 1) "track" else "tracks"}" },
    link?.source?.trim()?.takeIf { it.isNotEmpty() }?.let { tr(R.string.source_4, "Source: %1\$s", it) },
)

/** r48 item 12: where a quick skip of [lengthMs] from [posMs] lands; null when it would pass the end. Pure. */
internal fun quickSkipTarget(posMs: Long, durationMs: Long, lengthMs: Long): Long? {
    if (lengthMs <= 0) return null
    val to = posMs + lengthMs
    return if (durationMs > 0 && to >= durationMs - 1_000) null else to
}

/** r48 item 12: "+85 s" (the user's length) beside the controls while they show and no intro times are known. */
@Composable
internal fun BoxScope.QuickSkip(player: dev.asfakul.yumeiro.ui.screens.video.PlayerHandle, visible: Boolean) {
    val sec by dev.asfakul.yumeiro.online.OnlineSettings.quickSkipSec.collectAsState()
    AnimatedVisibility(visible = visible && sec > 0, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.align(Alignment.BottomEnd)) {
        Surface(
            shape = yuRound(12), color = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.55f),
            modifier = Modifier.navigationBarsPadding().padding(end = 20.dp, bottom = 120.dp).clip(yuRound(12))
                .clickable(onClickLabel = tr(R.string.quick_skip_label, "Skip ahead %1\$d seconds", sec)) {
                    quickSkipTarget(player.positionMs(), player.durationMs(), sec * 1_000L)?.let(player.seekTo)
                }.testTag("online_quick_skip"),
        ) {
            Text(tr(R.string.quick_skip_seconds, "+%1\$d s", sec), color = androidx.compose.ui.graphics.Color.White,
                style = androidx.compose.material3.MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp))
        }
    }
}
