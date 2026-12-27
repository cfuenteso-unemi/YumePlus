/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.asfakul.yumeiro.ui.screens.shorts

import android.view.KeyEvent
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.shorts.MainApiShortsSource
import dev.asfakul.yumeiro.shorts.RestShortsProviders
import dev.asfakul.yumeiro.shorts.ShortEpisode
import dev.asfakul.yumeiro.shorts.ShortTitle
import dev.asfakul.yumeiro.shorts.ShortsFeed
import dev.asfakul.yumeiro.shorts.ShortsProviders
import dev.asfakul.yumeiro.shorts.ShortsSettings
import dev.asfakul.yumeiro.shorts.ShortsSource
import dev.asfakul.yumeiro.stream.StreamRequest
import dev.asfakul.yumeiro.ui.components.Icon
import dev.asfakul.yumeiro.ui.screens.youtube.ShortsWindow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** Device tests only: the sources the page uses instead of the installed ones. Null in the app. */
object ShortsTestHooks {
    @Volatile internal var sources: List<ShortsSource>? = null
}

/**
 * r76 Q3b / item 84: the Shorts page (Yumeiro Space › Shorts, or the bar's Shorts shortcut). A vertical pager over the
 * titles of the person's Shorts providers ([ShortsFeed]); each page plays the title's first episode at once in the
 * one shared player (no second decoder, one video view, as the YouTube Shorts player); the poster covers it while it
 * loads. A title or provider that fails is skipped. "Continue" on the bar watches that title on, episode by episode.
 */
@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class]) // PlayerView.resizeMode (Media3 pinned)
@Composable
fun ShortsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    remember { ShortsProviders.init(context); ShortsSettings.init(context); RestShortsProviders.init(context); true }
    dev.asfakul.yumeiro.ui.theme.VideoOnScreenEffect()
    val prefs by ShortsProviders.state.collectAsState()
    val settings by ShortsSettings.state.collectAsState()
    val engine by ExtensionManager.state.collectAsState()
    val rest by RestShortsProviders.entries.collectAsState()
    var showProviders by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showControls by remember { mutableStateOf(false) }

    // "Do NOT require a restart after adding a Shorts provider": the list is rebuilt whenever the Shorts list, the
    // REST entries or the loaded extensions change.
    val sources = remember(prefs.version, engine.generation, rest) { buildSources(context, prefs) }
    val scope = rememberCoroutineScope()
    val feed = remember(sources) { ShortsFeed(scope, sources).also { it.start() } }
    DisposableEffect(feed) { onDispose { feed.stop() } }
    // Read inside key(feed): collectAsState keeps its last value when the flow changes, so without the key a new feed
    // was first drawn with the old feed's list, and its pager asked the old provider (item 84 E: after a pick change
    // the first provider in the order was not asked; R76ShortsDeviceTest on api36 and api33-lowram, run 51990785207).
    val items = androidx.compose.runtime.key(feed) { feed.items.collectAsState().value }
    val status = androidx.compose.runtime.key(feed) { feed.status.collectAsState().value }

    Box(Modifier.fillMaxSize().background(Color.Black).testTag("shorts_screen")) {
        when {
            !settings.enabled -> Message(
                tr(R.string.shorts_off, "Shorts are turned off"), tr(R.string.shorts_turn_on, "Turn on"), "shorts_turn_on",
            ) { ShortsSettings.update(context) { it.copy(enabled = true) } }
            sources.isEmpty() -> Message(
                tr(R.string.shorts_no_providers, "Add a Shorts provider to start. Shorts providers are kept apart from your video extensions."),
                tr(R.string.shorts_add_providers, "Add Shorts providers"), "shorts_add_first",
            ) { showProviders = true }
            items.isEmpty() && feed.settled -> Column(Modifier.align(Alignment.Center).padding(24.dp).testTag("shorts_empty"), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(tr(R.string.shorts_nothing, "No Shorts right now"), color = Color.White)
                status.values.filter { it.error != null }.forEach { s ->
                    Text(listOf(s.name, s.error).joinToString(": "), color = Color.White.copy(alpha = 0.7f), modifier = Modifier.padding(top = 4.dp).testTag("shorts_status_${s.id}"))
                }
                TextButton(onClick = { showProviders = true }) { Text(tr(R.string.shorts_providers, "Shorts providers")) }
            }
            items.isEmpty() -> CircularProgressIndicator(Modifier.align(Alignment.Center).size(40.dp).testTag("shorts_loading"), color = Color.White)
            // A new feed (pick, order, switches or providers changed) starts a new pager: its effects, links and
            // page belong to that feed, so nothing from the old list is reused by index or asked of the old feed.
            else -> androidx.compose.runtime.key(feed) {
                ShortsPagerView(feed, items, settings, onBack, onControls = { showControls = true }, onProviders = { showProviders = true }, onSettings = { showSettings = true }, controlsOpen = showControls, onControlsClosed = { showControls = false })
            }
        }
        if (items.isEmpty()) Row(Modifier.fillMaxWidth().safeDrawingPadding().padding(4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("shorts_back")) { Icon(Icons.Default.ArrowBack, tr(R.string.close_shorts, "Close Shorts"), tint = Color.White) }
            Row {
                TextButton(onClick = { showProviders = true }, modifier = Modifier.testTag("shorts_providers_button")) { Text(tr(R.string.shorts_providers, "Shorts providers"), color = Color.White) }
                IconButton(onClick = { showSettings = true }, modifier = Modifier.testTag("shorts_settings_button")) { Icon(Icons.Default.Settings, tr(R.string.shorts_settings, "Shorts settings"), tint = Color.White) }
            }
        }
    }
    if (showProviders) ShortsProvidersSheet(onDismiss = { showProviders = false })
    if (showSettings) ShortsSettingsSheet(onDismiss = { showSettings = false }, onProviders = { showSettings = false; showProviders = true })
}

/** The providers Shorts asks now, through the one interface (extensions by name, REST providers by id). */
private fun buildSources(context: android.content.Context, s: ShortsProviders.State): List<ShortsSource> {
    // Tests put their own providers in the pool; the person's list, order, switches and pick apply the same way.
    val pool: Map<String, ShortsSource> = ShortsTestHooks.sources?.associateBy { it.id }
        ?: (ExtensionManager.allProviders().associate { it.name to MainApiShortsSource(it) as ShortsSource } + RestShortsProviders.sources(context).associateBy { it.id })
    return ShortsProviders.active(s, pool.keys).mapNotNull { pool[it] }
}

@Composable
private fun Message(text: String, action: String, tag: String, onAction: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(Modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text, color = Color.White)
            Spacer(Modifier.size(12.dp))
            Button(onClick = onAction, modifier = Modifier.testTag(tag)) { Text(action) }
        }
    }
}

@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class]) // PlayerView.resizeMode (Media3 pinned)
@Suppress("LongParameterList", "LongMethod", "CyclomaticComplexMethod") // One pager owns one shared player; its states stay together.
@Composable
private fun ShortsPagerView(
    feed: ShortsFeed,
    items: List<ShortTitle>,
    settings: ShortsSettings.State,
    onBack: () -> Unit,
    onControls: () -> Unit,
    onProviders: () -> Unit,
    onSettings: () -> Unit,
    controlsOpen: Boolean,
    onControlsClosed: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lowEnd = dev.asfakul.yumeiro.DeviceClass.lowEnd
    val height = remember(lowEnd) { ShortsWindow.maxQuality(lowEnd, 1080) }
    val pager = rememberPagerState { items.size }
    val episodes = remember { mutableStateMapOf<String, List<ShortEpisode>>() }
    val epIndex = remember { mutableStateMapOf<String, Int>() }
    val continuing = remember { mutableStateMapOf<String, Boolean>() }
    val resolved = remember { mutableStateMapOf<String, StreamRequest>() }
    val failed = remember { mutableStateMapOf<String, String>() }
    val inFlight = remember { HashSet<String>() }
    val framed = remember { mutableStateMapOf<String, Boolean>() }
    var lease by remember { mutableStateOf<dev.asfakul.yumeiro.player.PlaybackSession.Lease?>(null) }
    var playing by remember { mutableStateOf(true) }
    var buffering by remember { mutableStateOf(true) }
    var muted by remember { mutableStateOf(settings.muteOnOpen) }
    var chrome by remember { mutableStateOf(true) }
    var fast by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    var pageFocused by remember { mutableStateOf(false) }

    fun epKey(t: ShortTitle) = "${t.key}#${epIndex[t.key] ?: 0}"

    fun go(delta: Int) { scope.launch { val to = (pager.settledPage + delta).coerceIn(0, (items.size - 1).coerceAtLeast(0)); pager.animateScrollToPage(to) } }

    fun resolve(i: Int) {
        val t = items.getOrNull(i) ?: return
        val k = epKey(t)
        if (k in resolved || k in inFlight || k in failed) return
        inFlight += k
        scope.launch {
            runCatching {
                val eps = episodes[t.key] ?: feed.episodes(t).also { episodes[t.key] = it }
                val ep = eps.getOrNull(epIndex[t.key] ?: 0) ?: error(tr(R.string.shorts_no_episodes, "No episodes to play"))
                feed.stream(ep, height)
            }.onSuccess { resolved[k] = it; failed.remove(k) }
                .onFailure { e -> if (e !is kotlinx.coroutines.CancellationException) failed[k] = dev.asfakul.yumeiro.online.OnlineErrors.friendly(e) }
            inFlight -= k
        }
    }

    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.distinctUntilChanged().collect { page ->
            feed.reveal(page)
            items.getOrNull(page)?.let { framed.remove(epKey(it)) }
            resolve(page)
            ShortsWindow.prefetch(page, items.size, lowEnd).forEach { resolve(it) }
            val keep = ShortsWindow.keep(page, items.size, lowEnd).mapNotNull { items.getOrNull(it)?.let(::epKey) }.toSet()
            resolved.keys.filterNot { it in keep }.forEach { resolved.remove(it) }
        }
    }
    // New titles from slower providers join at the end; the ones ahead get their links.
    LaunchedEffect(items.size) { ShortsWindow.prefetch(pager.settledPage, items.size, lowEnd).forEach { resolve(it) } }

    val current = items.getOrNull(pager.settledPage)
    val currentKey = current?.let { epKey(it) }
    val currentReq = currentKey?.let { resolved[it] }
    val currentErr = currentKey?.let { failed[it] }
    // "Do NOT crash if a provider is down — skip it": a title that cannot play moves on by itself (Auto-skip on).
    LaunchedEffect(currentKey, currentErr) {
        val canSkip = settings.autoSkip && pager.settledPage < items.size - 1
        if (currentErr != null && canSkip && current?.let { continuing[it.key] } != true) {
            kotlinx.coroutines.delay(SKIP_AFTER_MS)
            go(1)
        }
    }
    LaunchedEffect(currentKey, currentReq) {
        val t = current ?: return@LaunchedEffect
        val req = currentReq ?: return@LaunchedEffect
        val l = dev.asfakul.yumeiro.player.PlaybackSession.acquire(context, "shorts:${t.key}", req.url)
        lease = l
        buffering = true
        dev.asfakul.yumeiro.stream.StreamRepository.register(req)
        dev.asfakul.yumeiro.stream.StreamMediaFactory.setMedia(l.player, req.url, title = t.name)
        dev.asfakul.yumeiro.player.PictureLook.setTitle(null)
        l.player.repeatMode = Player.REPEAT_MODE_OFF
        l.player.setPlaybackSpeed(settings.speed)
        l.player.volume = if (muted) 0f else 1f
        l.player.prepare()
        l.player.playWhenReady = true
        playing = true
    }
    LaunchedEffect(settings.speed, lease) { lease?.player?.setPlaybackSpeed(settings.speed) }
    LaunchedEffect(muted, lease) { lease?.player?.volume = if (muted) 0f else 1f }
    LaunchedEffect(current?.key, playing) { current?.let { dev.asfakul.yumeiro.discord.DiscordPresence.shorts(it.name, playing) } }
    DisposableEffect(Unit) { onDispose { dev.asfakul.yumeiro.discord.DiscordPresence.clear("shorts") } }

    val now = rememberUpdatedState(current)
    val settingsNow = rememberUpdatedState(settings)
    DisposableEffect(lease) {
        val l = lease ?: return@DisposableEffect onDispose { }
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING || state == Player.STATE_IDLE
                if (state != Player.STATE_ENDED) return
                val t = now.value ?: return
                val eps = episodes[t.key].orEmpty()
                val at = epIndex[t.key] ?: 0
                when (ShortsSettings.onEnd(settingsNow.value, continuing[t.key] == true, at + 1 < eps.size, pager.settledPage < items.size - 1)) {
                    ShortsSettings.End.REPEAT -> { l.player.seekTo(0); l.player.play() }
                    ShortsSettings.End.NEXT_TITLE -> go(1)
                    ShortsSettings.End.NEXT_EPISODE -> epIndex[t.key] = at + 1
                    ShortsSettings.End.STOP -> playing = false
                }
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) { if (isPlaying) buffering = false }
            override fun onRenderedFirstFrame() { now.value?.let { framed[epKey(it)] = true } }
            override fun onPlayerError(error: PlaybackException) {
                now.value?.let { failed[epKey(it)] = tr(R.string.this_short_couldnt_play, "This Short couldn't play.") }
            }
        }
        l.addListener(listener)
        // The same Short again (the list was rebuilt): the player may already show it, so no new first-frame event comes.
        if (l.player.playbackState == Player.STATE_READY && l.player.videoSize.width > 0) now.value?.let { framed[epKey(it)] = true }
        onDispose { l.removeListener(listener) }
    }
    // The next episode of a title watched on ("Continue").
    LaunchedEffect(current?.key, current?.let { epIndex[it.key] }) { if (current != null) resolve(pager.settledPage) }
    DisposableEffect(Unit) { onDispose { lease?.let { dev.asfakul.yumeiro.player.PlaybackSession.detach(it) } } }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_STOP) { lease?.player?.pause(); playing = false } }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    LaunchedEffect(chrome, playing, buffering, currentErr) {
        if (chrome && ShortsWindow.chromeMayHide(true, playing, buffering, currentErr != null)) {
            kotlinx.coroutines.delay(ShortsWindow.CHROME_IDLE_MS)
            chrome = false
        }
    }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    fun togglePlay() {
        val p = lease?.player ?: return
        if (p.isPlaying) { p.pause(); playing = false } else { p.play(); playing = true }
    }

    val vertical = settings.axis == ShortsSettings.Axis.VERTICAL
    Box(
        Modifier.fillMaxSize().testTag("shorts_pager_screen").focusRequester(focus).onFocusChanged { pageFocused = it.isFocused }.focusable().onPreviewKeyEvent { ev ->
            // TV remote: up / down (left / right with the side-ways axis) change Shorts, OK pauses or plays.
            if (ev.nativeKeyEvent.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
            when (ShortsKeys.action(ev.nativeKeyEvent.keyCode, vertical, pageFocused)) {
                ShortsKeys.Action.NEXT -> { go(1); true }
                ShortsKeys.Action.PREVIOUS -> { go(-1); true }
                ShortsKeys.Action.TOGGLE -> { chrome = true; togglePlay(); true }
                ShortsKeys.Action.SHOW_CHROME -> { chrome = true; false }
                ShortsKeys.Action.NONE -> false
            }
        },
    ) {
        @Composable
        fun VideoView(modifier: Modifier) {
            AndroidView(
                factory = { ctx ->
                    (android.view.LayoutInflater.from(ctx).inflate(R.layout.yumeiro_player_view, null) as PlayerView).apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    }
                },
                update = { v -> if (v.player !== lease?.player) v.player = lease?.player },
                onRelease = { v -> v.player = null },
                modifier = modifier.testTag(if (currentKey != null && framed[currentKey] == true) "shorts_frame_${pager.settledPage}" else "shorts_video_${pager.settledPage}"),
            )
        }
        if (lease != null && currentReq != null) {
            VideoView(Modifier.fillMaxSize().graphicsLayer {
                val shift = pager.settledPage - (pager.currentPage + pager.currentPageOffsetFraction)
                if (vertical) translationY = shift * size.height else translationX = shift * size.width
            })
        }
        val page: @Composable (Int) -> Unit = { i ->
            val t = items[i]
            val k = epKey(t)
            Box(Modifier.fillMaxSize().testTag("shorts_page_$i")) {
                val onScreen = i == pager.settledPage && framed[k] == true && resolved[k] != null
                if (!onScreen) dev.asfakul.yumeiro.ui.screens.online.PosterImage(t.poster, t.headers, Modifier.fillMaxSize(), Icons.Default.SmartDisplay)
                Box(
                    Modifier.fillMaxSize().testTag("shorts_touch").pointerInput(t.key, settings.controlsOnTap) {
                        detectTapGestures(
                            onTap = {
                                if (settings.controlsOnTap && !chrome) chrome = true else togglePlay()
                            },
                            onPress = {
                                val p = lease?.player
                                val held = kotlinx.coroutines.withTimeoutOrNull(HOLD_MS) { tryAwaitRelease() }
                                if (held == null && p != null && p.isPlaying) {
                                    p.setPlaybackSpeed(2f); fast = true
                                    tryAwaitRelease()
                                    p.setPlaybackSpeed(settingsNow.value.speed); fast = false
                                }
                            },
                        )
                    },
                )
                val err = failed[k]
                when {
                    err != null -> Column(Modifier.align(Alignment.Center).padding(24.dp).testTag("shorts_error"), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(err, color = Color.White)
                        TextButton(onClick = { failed.remove(k); resolve(i) }, modifier = Modifier.testTag("shorts_retry")) { Text(tr(R.string.retry, "Retry")) }
                    }
                    i == pager.settledPage && (resolved[k] == null || buffering) ->
                        CircularProgressIndicator(Modifier.align(Alignment.Center).size(40.dp), color = Color.White)
                    i == pager.settledPage && !playing ->
                        Icon(Icons.Default.PlayArrow, null, tint = Color.White, modifier = Modifier.align(Alignment.Center).size(64.dp).testTag("shorts_paused"))
                }
                if (fast && i == pager.settledPage) Text(
                    "2x", color = Color.White,
                    modifier = Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(top = 56.dp).background(Color.Black.copy(alpha = 0.5f)).padding(horizontal = 10.dp, vertical = 4.dp),
                )
                if (chrome) TitleBar(t, epIndex[t.key] ?: 0, episodes[t.key]?.size, continuing[t.key] == true, muted, Modifier.align(Alignment.BottomStart)) {
                    // StreamLah-style: the bar continues this title episode by episode.
                    continuing[t.key] = true
                }
            }
        }
        if (vertical) VerticalPager(state = pager, modifier = Modifier.fillMaxSize(), userScrollEnabled = settings.swipe, beyondViewportPageCount = 0, key = { items[it].key }) { page(it) }
        else HorizontalPager(state = pager, modifier = Modifier.fillMaxSize(), userScrollEnabled = settings.swipe, beyondViewportPageCount = 0, key = { items[it].key }) { page(it) }

        if (chrome) Row(Modifier.fillMaxWidth().safeDrawingPadding().padding(4.dp).testTag("shorts_chrome"), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("shorts_close")) { Icon(Icons.Default.ArrowBack, tr(R.string.close_shorts, "Close Shorts"), tint = Color.White) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onProviders, modifier = Modifier.testTag("shorts_providers_button")) {
                    Text(ShortsProviders.state.value.pick?.let { nameOf(it) } ?: tr(R.string.shorts_all_providers, "All providers"), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                // Shorts-only control button (Q3b): the glass sheet with this page's controls.
                IconButton(onClick = onControls, modifier = Modifier.testTag("shorts_controls_button")) { Icon(Icons.Default.Tune, tr(R.string.shorts_controls, "Shorts controls"), tint = Color.White) }
                IconButton(onClick = onSettings, modifier = Modifier.testTag("shorts_settings_button")) { Icon(Icons.Default.Settings, tr(R.string.shorts_settings, "Shorts settings"), tint = Color.White) }
            }
        }
    }
    if (controlsOpen && current != null) ShortsControlsSheet(
        title = current,
        episodes = episodes[current.key].orEmpty(),
        episodeAt = epIndex[current.key] ?: 0,
        muted = muted,
        onMute = { muted = it },
        onPrevious = { go(-1) },
        onNext = { go(1) },
        onEpisode = { i -> continuing[current.key] = true; epIndex[current.key] = i },
        onNotInterested = {
            dev.asfakul.yumeiro.intel.Interest.setMark(context, dev.asfakul.yumeiro.intel.Interest.Kind.VIDEO, current.key, current.name, dev.asfakul.yumeiro.intel.Interest.State.NOT_INTERESTED)
            go(1)
        },
        onDismiss = onControlsClosed,
    )
}

/** The provider's name for an id in the Shorts list (REST ids carry their own name). */
internal fun nameOf(id: String): String =
    RestShortsProviders.entries.value.firstOrNull { it.id == id }?.name ?: id.takeUnless { it.startsWith("rest:") } ?: id.substringAfter('#')

@Suppress("LongParameterList")
@Composable
private fun TitleBar(t: ShortTitle, ep: Int, count: Int?, continuing: Boolean, muted: Boolean, modifier: Modifier, onContinue: () -> Unit) {
    Column(
        modifier.fillMaxWidth().testTag("shorts_title")
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f))))
            .safeDrawingPadding().padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(t.name, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            if (muted) { Spacer(Modifier.width(8.dp)); Icon(Icons.Default.VolumeOff, tr(R.string.shorts_muted, "Muted"), tint = Color.White) }
        }
        Text(nameOf(t.source), color = Color.White.copy(alpha = 0.75f), maxLines = 1)
        Spacer(Modifier.size(8.dp))
        val label = if (continuing) tr(R.string.shorts_episode_of, "Episode %1\$d of %2\$s", ep + 1, count?.toString() ?: "…")
        else tr(R.string.shorts_continue, "Watch this title on, episode by episode")
        Text(
            label, color = Color.White,
            modifier = Modifier.fillMaxWidth().background(Color.White.copy(alpha = 0.18f), RoundedCornerShape(12.dp))
                .pointerInput(t.key) { detectTapGestures(onTap = { onContinue() }) }.padding(horizontal = 12.dp, vertical = 10.dp).testTag("shorts_continue"),
        )
    }
}

private const val HOLD_MS = 450L
private const val SKIP_AFTER_MS = 1_200L

/**
 * Pure: what a remote key does on the Shorts page. Along the swipe axis the keys always change Shorts; OK pauses or
 * plays while the page itself has focus (on a button, OK presses the button); the cross keys bring the controls up
 * and move focus to them.
 */
@Suppress("CyclomaticComplexMethod") // a flat key table
object ShortsKeys {
    enum class Action { NEXT, PREVIOUS, TOGGLE, SHOW_CHROME, NONE }

    fun action(code: Int, vertical: Boolean, pageFocused: Boolean): Action = when (code) {
        KeyEvent.KEYCODE_DPAD_DOWN -> if (vertical) Action.NEXT else Action.SHOW_CHROME
        KeyEvent.KEYCODE_DPAD_UP -> if (vertical) Action.PREVIOUS else Action.SHOW_CHROME
        KeyEvent.KEYCODE_DPAD_RIGHT -> if (!vertical) Action.NEXT else Action.SHOW_CHROME
        KeyEvent.KEYCODE_DPAD_LEFT -> if (!vertical) Action.PREVIOUS else Action.SHOW_CHROME
        KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_MEDIA_NEXT -> Action.NEXT
        KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_MEDIA_PREVIOUS -> Action.PREVIOUS
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> Action.TOGGLE
        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> if (pageFocused) Action.TOGGLE else Action.NONE
        else -> Action.NONE
    }
}
