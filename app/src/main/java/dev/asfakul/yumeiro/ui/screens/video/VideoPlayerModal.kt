/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.asfakul.yumeiro.ui.screens.video

import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.statusBars
import dev.asfakul.yumeiro.ui.theme.pageBackground
import dev.asfakul.yumeiro.l10n.trPlural
import dev.asfakul.yumeiro.l10n.tr
import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.R
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.ContentCopy
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material3.IconButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Pause
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.flow.first
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.layout.navigationBarsPadding
import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.util.Rational
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.produceState
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import dev.asfakul.yumeiro.online.OnlineDetail
import dev.asfakul.yumeiro.online.OnlineKind
import dev.asfakul.yumeiro.online.download.OfflineMeta
import dev.asfakul.yumeiro.online.download.OnlineDownloads
import dev.asfakul.yumeiro.online.meta.AgeRating
import dev.asfakul.yumeiro.online.meta.TitleFacts
import dev.asfakul.yumeiro.online.meta.TitlePagePrefs
import dev.asfakul.yumeiro.profiles.Profiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.PictureInPictureModeChangedInfo
import androidx.core.util.Consumer
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.IntentFilter
import android.provider.OpenableColumns
import androidx.compose.runtime.collectAsState
import androidx.compose.material.icons.filled.Movie
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import dev.asfakul.yumeiro.data.model.VideoItem
import dev.asfakul.yumeiro.player.PipController
import dev.asfakul.yumeiro.player.PlayerSettings
import dev.asfakul.yumeiro.service.VideoPlaybackService
import dev.asfakul.yumeiro.service.VideoSessionBridge
import dev.asfakul.yumeiro.network.DnsSource
import dev.asfakul.yumeiro.network.NetworkSettings
import dev.asfakul.yumeiro.network.SmartDns
import dev.asfakul.yumeiro.player.ErrorFacts
import dev.asfakul.yumeiro.player.PlaybackHealthMonitor
import dev.asfakul.yumeiro.player.PlaybackRecovery
import dev.asfakul.yumeiro.player.RecoveryAction
import dev.asfakul.yumeiro.stream.Resolution
import dev.asfakul.yumeiro.stream.StreamFormat
import dev.asfakul.yumeiro.stream.StreamMediaFactory
import dev.asfakul.yumeiro.stream.StreamRepository
import dev.asfakul.yumeiro.stream.StreamRequest
import dev.asfakul.yumeiro.stream.StreamResolver
import dev.asfakul.yumeiro.subtitles.mimeFor
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import dev.asfakul.yumeiro.ui.theme.yuRound

@OptIn(UnstableApi::class)
/**
 * The video player always renders on black, so its overlays use the dark Midnight palette (keeping
 * the user's accent) regardless of the app theme — light-theme text would be unreadable on video.
 */
@Composable
fun VideoPlayerModal(
    video: VideoItem,
    onClose: () -> Unit,
    onProgressUpdate: (String, Long, Long) -> Unit,
    modifier: Modifier = Modifier,
    nextVideo: VideoItem? = null,
    hasPreviousVideo: Boolean = false,
    onNextVideo: () -> Unit = {},
    onPreviousVideo: () -> Unit = {},
    /** Extra UI drawn over the video (online Episodes / Sources controls). */
    overlay: (@Composable BoxScope.(controlsVisible: Boolean, player: PlayerHandle) -> Unit)? = null,
    /** Called before an error card is shown; return true when another source takes over. */
    onFatalError: ((positionMs: Long) -> Boolean)? = null,
    /**
     * Watch-page content (HiAnime / YouTube style). When set, the portrait player is docked as a
     * 16:9 box at the top and this content (details, episodes, related) fills the rest. Fullscreen,
     * landscape and PiP still use the whole screen. Device videos pass null → classic full player.
     */
    watchPage: (@Composable ColumnScope.(player: PlayerHandle) -> Unit)? = null,
    /** In-app floating player (YouTube style): the video shrinks to a draggable window. */
    minimized: Boolean = false,
    onMinimize: (() -> Unit)? = null,
    onExpand: () -> Unit = {},
    /** Space kept free under the floating player (bottom dock + mini player). */
    minimizedBottomInset: androidx.compose.ui.unit.Dp = 96.dp,
    /** Streams: called instead of showing the final error card; true when another channel takes over. */
    onGiveUp: (() -> Boolean)? = null,
    onOpenTitle: (() -> Unit)? = null,
) {
    // r42: a video picture is on screen, so sheets keep the dense glass (a SurfaceView can't be blurred into the copy).
    dev.asfakul.yumeiro.ui.theme.VideoOnScreenEffect()
    // Controls over the video are dark but keep the accent of the user's theme; the watch page
    // below the docked player switches back to the full app theme (see AppThemeLayer).
    // r41 item 64: an online title plays in its poster's colours; other videos in their own thumbnail's.
    val onlineNow by dev.asfakul.yumeiro.online.OnlineSession.state.collectAsState()
    val posterForColours = onlineNow?.detail?.posterUrl ?: video.thumbnailUri
    dev.asfakul.yumeiro.ui.theme.ForceDarkTheme(posterUrl = posterForColours ?: "") {
        // In system picture-in-picture the activity window *is* the video, so a floating
        // (minimized) player must fill it instead of staying a small box in the corner.
        val inSystemPip by PipController.inPip.collectAsState()
        val floating = minimized && !inSystemPip
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
            val density = androidx.compose.ui.platform.LocalDensity.current
            val miniWidth = (maxWidth * 0.56f).coerceIn(180.dp, 300.dp)
            val miniHeight = miniWidth * 9f / 16f
            val maxDx = with(density) { (maxWidth - miniWidth - 24.dp).toPx() }.coerceAtLeast(0f)
            val maxDy = with(density) { (maxHeight - miniHeight - minimizedBottomInset - 64.dp).toPx() }.coerceAtLeast(0f)
            val miniWidthPx = with(density) { miniWidth.toPx() }
            // r72 item 45: the window settles in a corner (the one chosen last), and a throw off a side closes it.
            val drag = remember { androidx.compose.animation.core.Animatable(androidx.compose.ui.geometry.Offset.Zero, androidx.compose.ui.geometry.Offset.VectorConverter) }
            val snapScope = androidx.compose.runtime.rememberCoroutineScope()
            LaunchedEffect(floating, maxDx, maxDy) {
                if (floating) {
                    val (cx, cy) = dev.asfakul.yumeiro.player.FloatingSnap.offsetOf(dev.asfakul.yumeiro.player.FloatingSnap.last, maxDx, maxDy)
                    drag.snapTo(androidx.compose.ui.geometry.Offset(cx, cy))
                }
            }
            // ST-21: no floating window → nothing for the message host to avoid.
            androidx.compose.runtime.DisposableEffect(floating) {
                if (!floating) dev.asfakul.yumeiro.ui.components.FloatingPlayerArea.report(null)
                onDispose { dev.asfakul.yumeiro.ui.components.FloatingPlayerArea.report(null) }
            }
            val slot = if (floating) {
                Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 12.dp, bottom = minimizedBottomInset)
                    .offset { androidx.compose.ui.unit.IntOffset(drag.value.x.toInt(), drag.value.y.toInt()) }
                    .size(miniWidth, miniHeight)
                    .shadow(18.dp, yuRound(14))
                    .clip(yuRound(14))
                    .pointerInput(maxDx, maxDy, miniWidthPx) {
                        val tracker = androidx.compose.ui.input.pointer.util.VelocityTracker()
                        var moved = androidx.compose.ui.geometry.Offset.Zero
                        fun release() {
                            val v = tracker.calculateVelocity()
                            val r = dev.asfakul.yumeiro.player.FloatingSnap.settle(drag.value.x, drag.value.y, v.x, v.y, maxDx, maxDy, miniWidthPx)
                            snapScope.launch {
                                if (r.dismiss) {
                                    drag.animateTo(androidx.compose.ui.geometry.Offset(r.x, r.y), androidx.compose.animation.core.tween(160))
                                    onClose()
                                } else {
                                    r.corner?.let { dev.asfakul.yumeiro.player.FloatingSnap.last = it }
                                    drag.animateTo(androidx.compose.ui.geometry.Offset(r.x, r.y), androidx.compose.animation.core.spring(dampingRatio = 0.8f, stiffness = 500f))
                                }
                            }
                        }
                        detectDragGestures(
                            onDragStart = { tracker.resetTracking(); moved = androidx.compose.ui.geometry.Offset.Zero },
                            onDragEnd = { release() },
                            onDragCancel = { tracker.resetTracking(); release() },
                        ) { change, d ->
                            change.consume()
                            moved += d
                            tracker.addPosition(change.uptimeMillis, moved)
                            val next = androidx.compose.ui.geometry.Offset(
                                dev.asfakul.yumeiro.player.FloatingSnap.clampX(drag.value.x + d.x, maxDx, miniWidthPx),
                                dev.asfakul.yumeiro.player.FloatingSnap.clampY(drag.value.y + d.y, maxDy),
                            )
                            snapScope.launch { drag.snapTo(next) }
                        }
                    }
                    .onGloballyPositioned { c ->
                        // ST-21: tell the message host where the window is (dp from the window bottom).
                        val h = c.findRootCoordinates().size.height.toFloat()
                        val r = c.boundsInRoot()
                        dev.asfakul.yumeiro.ui.components.FloatingPlayerArea.report(
                            dev.asfakul.yumeiro.ui.components.FloatingPlayerArea.Edges(
                                bottomDp = ((h - r.bottom) / density.density).toInt(),
                                topDp = ((h - r.top) / density.density).toInt(),
                            ),
                        )
                    }
                    .testTag("video_floating_player")
            } else modifier
            VideoPlayerModalContent(video, onClose, onProgressUpdate, slot, nextVideo, hasPreviousVideo, onNextVideo, onPreviousVideo, overlay, onFatalError, watchPage, floating, onMinimize, onExpand, onGiveUp = onGiveUp, onOpenTitle = onOpenTitle)
        }
    }
}

@Composable
private fun VideoPlayerModalContent(
    videoIn: VideoItem,
    onClose: () -> Unit,
    onProgressUpdate: (String, Long, Long) -> Unit,
    modifier: Modifier = Modifier,
    nextVideo: VideoItem? = null,
    hasPreviousVideo: Boolean = false,
    onNextVideo: () -> Unit = {},
    onPreviousVideo: () -> Unit = {},
    /** Extra UI drawn over the video (online Episodes / Sources controls). */
    overlay: (@Composable BoxScope.(controlsVisible: Boolean, player: PlayerHandle) -> Unit)? = null,
    /** Called before an error card is shown; return true when another source takes over. */
    onFatalError: ((positionMs: Long) -> Boolean)? = null,
    watchPage: (@Composable ColumnScope.(player: PlayerHandle) -> Unit)? = null,
    minimized: Boolean = false,
    onMinimize: (() -> Unit)? = null,
    onExpand: () -> Unit = {},
    onGiveUp: (() -> Boolean)? = null,
    onOpenTitle: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    remember { dev.asfakul.yumeiro.player.VideoPrefs.init(context); true }
    // Round 13: Settings → Quality and audio → Resume playback (off = always start at 0:00).
    val video = remember(videoIn) { if (dev.asfakul.yumeiro.player.VideoPrefs.resume.value) videoIn else videoIn.copy(playbackPositionMs = 0L) }
    // FINAL-1: ExoPlayer must be used on the main thread. Recovery coroutines touch the player after a
    // suspension (link refresh); pinning Main.immediate keeps that true whatever dispatcher the
    // composition runs on (a test's Unconfined dispatcher resumed them on the IO thread: run 44593053433).
    val coroutineScope = rememberCoroutineScope { kotlinx.coroutines.Dispatchers.Main.immediate }
    remember { dev.asfakul.yumeiro.ui.screens.watch.WatchPrefs.init(context); true }
    val watchAutoNext by dev.asfakul.yumeiro.ui.screens.watch.WatchPrefs.autoNext.collectAsState()
    // r34 item 26: YouTube has its own Autoplay next switch (Settings → YouTube and the watch page).
    val isYtVideo = video.id.startsWith("yt:")
    val ytAutoNext by dev.asfakul.yumeiro.youtube.YtPrefs.autoNext.collectAsState()
    val autoNextOn = if (isYtVideo) ytAutoNext else watchAutoNext
    // Watch pages (Hues / YouTube / Stream) honour the Auto Play switch; device videos always start.
    val autoPlayStart = remember(video.id) { watchPage == null || dev.asfakul.yumeiro.ui.screens.watch.WatchPrefs.autoPlay.value }
    var startedOnce by remember(video.id) { mutableStateOf(false) }
    val activity = context as? Activity
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val maxVolume = remember { audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC) }
    // F-06: boost above 100 % (LoudnessEnhancer) when allowed in Settings and the device supports it; phones only.
    val boostSetting by dev.asfakul.yumeiro.player.PlayerSettings.volumeBoost.collectAsState()
    val boostSupported by dev.asfakul.yumeiro.player.VolumeBoost.supported.collectAsState()
    val boostAllowed = boostSetting && boostSupported && !dev.asfakul.yumeiro.Edition.isTv
    val volumeAccumulator = remember(maxVolume, boostAllowed) { VolumeAccumulator(maxVolume, boostAllowed) }
    var boostLevel by remember(video.id) { mutableFloatStateOf(0f) }

    // Playback state
    var isPlaying by remember { mutableStateOf(true) }
    var currentPositionMs by remember(video.id) { mutableLongStateOf(video.playbackPositionMs) }
    var durationMs by remember(video.id) { mutableLongStateOf(if (video.durationMs > 0) video.durationMs else 1L) }
    var isBuffering by remember(video.id) { mutableStateOf(false) }
    var isLiveStream by remember(video.id) { mutableStateOf(false) }
    // r76 DRP: "Watching — <title>" on Discord while this plays (no-op unless the person turned it on); clears on close.
    LaunchedEffect(video.id, isPlaying, isLiveStream) {
        dev.asfakul.yumeiro.discord.DiscordPresence.watching(video.title, isPlaying, currentPositionMs, if (durationMs > 1L) durationMs else 0L, isLiveStream)
    }
    DisposableEffect(video.id) { onDispose { dev.asfakul.yumeiro.discord.DiscordPresence.clear("video") } }
    var isControlsVisible by remember { mutableStateOf(true) }
    // Window y of the seek bar row's top; captions are lifted above it while the controls show.
    var seekBarTopPx by remember { mutableStateOf<Int?>(null) }
    var isUserSeeking by remember(video.id) { mutableStateOf(false) }
    var sliderProgress by remember(video.id) { mutableFloatStateOf(0f) }
    // Target of the last slider seek, held on screen until the player reports it (no snap back).
    var pendingSeekMs by remember(video.id) { mutableStateOf<Long?>(null) }
    var pendingSeekAt by remember(video.id) { mutableLongStateOf(0L) }
    var playerError by remember(video.id) { mutableStateOf<String?>(null) }

    // Audio & Video Formats
    var activeVideoFormat by remember(video.id) { mutableStateOf<Format?>(null) }
    var activeAudioFormat by remember(video.id) { mutableStateOf<Format?>(null) }

    // Screen adjustments
    // r48 item 42: the picture size the person chose last time (Fill screen stays Fill screen).
    var resizeMode by remember { PlayerSettings.init(context); mutableIntStateOf(PlayerSettings.resizeMode.value) }
    remember(context) { dev.asfakul.yumeiro.player.SubtitleStyleSettings.init(context); 0 }
    val subtitleStyle by dev.asfakul.yumeiro.player.SubtitleStyleSettings.style.collectAsState()
    // DEX-REG-1: the player's chrome and dialog flags live in one remembered holder, not 24 locals, so
    // VideoPlayerModalContent stays under the 224-register budget (FINAL-49; it reached 225 in CI 44997677870).
    val chrome = remember { PlayerChromeState() }
    // Pinch-to-zoom of the picture only (subtitles and controls stay put). Resets per video.
    var videoZoom by remember(video.id) { mutableStateOf(dev.asfakul.yumeiro.player.VideoZoom.State()) }
    var playerAreaSize by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    // Speed state belongs to the player lease, including temporary boosts.
    var isScreenLocked by remember { mutableStateOf(false) }
    // The player opens in the normal (portrait) layout with system bars visible. Only the
    // fullscreen button switches to landscape + immersive mode.
    // BUG-5 TV-5: TV layout always plays full screen (PlayerOrientationRule).
    val tvPlayer = dev.asfakul.yumeiro.ui.tv.LocalTvMode.current
    // Issue #91 (comment): "Start videos in full screen" opens phones straight in full screen (upright videos then
    // switch to vertical mode as before).
    // r73 item 51: the size of the player controls (100 / 115 / 130 %).
    val controlScale by dev.asfakul.yumeiro.player.VideoPrefs.controlScale.collectAsState()
    var isFullscreen by rememberSaveable {
        mutableStateOf(PlayerOrientationRule.startFullscreen(tvPlayer, minimized, PlayerSettings.startFullscreen.value))
    }
    var isInPipMode by remember { mutableStateOf(false) }
    // r72 item 49: "Match the video" — the first known picture size decides, once per video.
    var orientationMatched by rememberSaveable(video.id) { mutableStateOf(false) }
    // Floating (minimised) or system PiP: only the picture is shown, no controls or watch page.
    val hideChrome = isInPipMode || minimized
    var swipeDownPx by remember { mutableFloatStateOf(0f) }
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current

    // Audio tracks & Subtitles state
    var audioTracksList by remember(video.id) { mutableStateOf<List<AudioTrackInfo>>(emptyList()) }
    var subtitleTracksList by remember(video.id) { mutableStateOf<List<SubtitleTrackInfo>>(emptyList()) }
    // Must match the player: captions start off when the setting says so (the CC button used to
    // think they were on, so its first tap "turned them off" and nothing ever showed).
    // r37 item 22: a download saved with subtitles starts with them on (English first).
    val offlineSubs = remember(video.id) { video.id.startsWith("download:") && StreamRepository.requestFor(video.uri)?.subtitles?.isNotEmpty() == true }
    var isSubtitlesDisabled by remember(video.id) { mutableStateOf(!PlayerSettings.captionsDefault.value && !offlineSubs) }
    var autoPickedText by remember(video.id) { mutableStateOf(false) }
    var audioSwitchJob by remember(video.id) { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var audioSwitchRevert by remember(video.id) { mutableStateOf<(() -> Unit)?>(null) }
    var subtitleReloadJob by remember(video.id) { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    remember(video.id) { dev.asfakul.yumeiro.stream.SubtitleTiming.offsetUs = 0L; 0 }
    var externalSubtitleName by remember(video.id) { mutableStateOf<String?>(null) }
    // R28 item 20: the side-loaded track to select explicitly once the reloaded item exposes it.
    var pendingTextLabel by remember(video.id) { mutableStateOf<String?>(null) }
    var subtitleDelayMs by remember(video.id) { mutableLongStateOf(0L) }

    // HUD States
    var currentBrightness by remember {
        val initialWin = activity?.window?.attributes?.screenBrightness ?: -1.0f
        mutableFloatStateOf(if (initialWin > 0f) initialWin else 0.5f)
    }

    var currentVolumeLevel by remember {
        mutableIntStateOf(audioManager.getStreamVolume(AudioManager.STREAM_MUSIC))
    }




    // Playback finished: play button becomes Replay and the next video starts after a countdown.
    var isEnded by remember(video.id) { mutableStateOf(false) }
    var autoNextCountdown by remember(video.id) { mutableIntStateOf(-1) }
    var autoNextCancelled by remember(video.id) { mutableStateOf(false) }
    // r53 items 5 + 12: this open has already moved on to the next video (countdown, Play now or Next after the end).
    // Keyed on video.id: it resets only when the next video is really on screen (AutoNextGate).
    var autoNextAdvanced by remember(video.id) { mutableStateOf(false) }
    // R28 item 35: the resume notice is shown once per open at a resume point and leaves by itself after
    // ResumeNotice.SHOW_MS on screen. Its deadline lives outside the composition, so a recomposition, a new
    // player state or the window coming back from floating can't bring it back or keep it up.
    val resumeKey = remember(video.id, video.playbackPositionMs) { ResumeNotice.key(video.id.toString(), video.playbackPositionMs) }
    var showResumePill by remember(resumeKey) { mutableStateOf(video.playbackPositionMs > 5000L && ResumeNotice.mayShow(resumeKey)) }
    // Closing the player ends this open: the next open of the same video shows the notice again.
    DisposableEffect(resumeKey) { onDispose { ResumeNotice.forget(resumeKey) } }
    // r41 item 61: leaving the player gives the screen's refresh rate back to the app's own setting.
    DisposableEffect(Unit) { onDispose { dev.asfakul.yumeiro.ui.motion.FluidMotion.setVideoTarget(null) } }

    // Dialog sheets

    val isPipSupported = remember {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    }

    fun showToast(msg: String) {
        chrome.toastMessage = msg
        chrome.isToastVisible = true
        // One timer: an older toast's timer must not hide a newer message early.
        chrome.toastJob?.cancel()
        chrome.toastJob = coroutineScope.launch {
            delay(2200L)
            chrome.isToastVisible = false
        }
    }

    // Initialize ExoPlayer
    remember(context) { PlayerSettings.init(context); PlayerSettings }
    val playerBackground by PlayerSettings.backgroundPlay.collectAsState()
    // r34 item 27: Settings → YouTube → Background play keeps YouTube videos playing when the app is left.
    val ytBackground by dev.asfakul.yumeiro.youtube.YtPrefs.background.collectAsState()
    val backgroundPlayEnabled = playerBackground || (ytBackground && video.id.startsWith("yt:"))
    val autoPipEnabled by PlayerSettings.autoPip.collectAsState()
    // Subtitles that came with an online source are offered in the captions menu right away.
    var externalSubs by remember(video.id) {
        mutableStateOf(
            StreamRepository.requestFor(video.uri)?.subtitles.orEmpty().mapNotNull { sub ->
                runCatching {
                    MediaItem.SubtitleConfiguration.Builder(Uri.parse(sub.url))
                        .setMimeType(sub.mimeType ?: mimeFor(sub.url.substringBefore('?').substringAfterLast('/').substringAfterLast('.', "srt")))
                        .setLanguage(sub.language ?: "und")
                        .setLabel(sub.label)
                        .build()
                }.getOrNull()
            }
        )
    }
    // Extensions keep finding subtitles after the video starts; offer those in the captions menu.
    var lateSubs by remember(video.id) { mutableStateOf<List<dev.asfakul.yumeiro.online.OnlineSubtitle>>(emptyList()) }
    LaunchedEffect(video.id) {
        if (!video.id.startsWith("online:")) return@LaunchedEffect
        dev.asfakul.yumeiro.online.OnlineSession.state.collect { st ->
            if (st?.videoId != video.id) return@collect
            val have = externalSubs.map { it.uri.toString() }.toSet()
            lateSubs = st.subtitles.filter { it.url !in have && !it.auto }.distinctBy { it.url }.take(40)
        }
    }

    // Network links whose type can't be told from the URL (no extension, redirects, IPTV lists,
    // web pages) are inspected first; everything else starts immediately as before.
    val isNetworkStream = remember(video.id) { StreamMediaFactory.isNetworkUri(video.uri) }
    val originalRequest = remember(video.id) { StreamRepository.requestFor(video.uri) ?: StreamRequest(url = video.uri, title = video.title) }
    var refreshAttempts by remember(video.id) { mutableStateOf(0) }
    // SEEK-1: the last seek (any control: bar, double tap, keys, chapters) and how often it was reopened.
    var lastSeekTargetMs by remember(video.id) { mutableStateOf<Long?>(null) }
    var lastSeekAt by remember(video.id) { mutableLongStateOf(0L) }
    var seekReopens by remember(video.id) { mutableStateOf(0) }
    /** Header variant being tried after a refusal; learned for the host once playback starts. */
    var ladderStep by remember(video.id) { mutableStateOf<dev.asfakul.yumeiro.online.AccessLadder.Step?>(null) }
    // R15 (ADR-006): the player comes from the process-wide PlaybackSession (one player at a time;
    // the next video reuses it instead of building a second one next to it).
    // r65: a lease can be swapped once for the second engine (libmpv) when Media3 can't decode or read the video.
    var lease by remember(video.id) { mutableStateOf(dev.asfakul.yumeiro.player.PlaybackSession.acquire(context, video.id, video.uri)) }
    var currentSpeed by remember(lease) { mutableFloatStateOf(lease.player.playbackParameters.speed) }
    val holdSpeed = remember(lease) { dev.asfakul.yumeiro.player.HoldSpeed() }
    var holdBoost by remember(lease) { mutableStateOf(false) }
    /** r65: where the video was when it moved to mpv (the new player starts there); null = not switched. */
    var engineSwitchAtMs by remember(video.id) { mutableStateOf<Long?>(null) }
    // r72 item 40: a format guessed from the address is re-detected once per video.
    var formatReprobed by remember(video.id) { mutableStateOf(false) }
    val needsResolve = remember(video.id) { !lease.resumed && isNetworkStream && !StreamResolver.isConfident(originalRequest) }
    var resolving by remember(video.id) { mutableStateOf(needsResolve) }
    var errorTitle by remember(video.id) { mutableStateOf<String?>(null) }
    var errorDetail by remember(video.id) { mutableStateOf<String?>(null) }
    var errorAction by remember(video.id) { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    var pageFinder by remember(video.id) { mutableStateOf<Resolution.NeedsBrowser?>(null) }
    var waitingForNetwork by remember(video.id) { mutableStateOf(false) }
    var errorCanRetry by remember(video.id) { mutableStateOf(true) }
    var onlineQuickRetries by remember(video.id) { mutableStateOf(0) }
    var qualityList by remember(video.id) { mutableStateOf<List<QualityOption>>(emptyList()) }
    var selectedQuality by remember(video.id) { mutableStateOf<QualityOption?>(null) }
    // Round 13: qualities built by the engine when the stream itself has one rendition.
    var altQualities by remember(video.id) { mutableStateOf<List<QualityOption>>(emptyList()) }
    /** Round 2: engine-rendered level in use (null = the source's own picture). */
    var engineHeight by remember(video.id) { mutableStateOf<Int?>(null) }
    var engineUpscale by remember(video.id) { mutableStateOf(false) }
    val recovery = remember(video.id) {
        PlaybackRecovery(
            alternativeDns = { NetworkSettings.dns.value.usesAlternative },
            dnsLabel = { NetworkSettings.dns.value.provider.label },
            softwareDecoder = { dev.asfakul.yumeiro.player.VideoPrefs.decoder.value == dev.asfakul.yumeiro.player.VideoPrefs.Decoder.SOFTWARE },
            autoSoftware = { dev.asfakul.yumeiro.player.VideoPrefs.decoder.value == dev.asfakul.yumeiro.player.VideoPrefs.Decoder.AUTO && dev.asfakul.yumeiro.stream.DecoderAuto.switchToSoftware() },
        ).also { dev.asfakul.yumeiro.stream.DecoderAuto.reset() }
    }
    var qualitySwitchJob by remember(video.id) { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    val exoPlayer = remember(lease) {
        lease.player.apply {
          if (lease.resumed) {
            // Reopened before the grace ran out: same media, same place, same settings.
            playWhenReady = autoPlayStart
          } else {
            // Round 13: default speed and default quality from Settings → Quality and audio.
            // r76 Q3b: per content type (Movies & Dramas / Anime); live is put back to 1x once it is known to be live.
            val anime = dev.asfakul.yumeiro.online.OnlineSession.state.value?.takeIf { it.videoId == video.id }?.detail
                ?.let { dev.asfakul.yumeiro.online.anime.AnimeIds.isAnime(it) } == true
            dev.asfakul.yumeiro.player.VideoPrefs.startSpeed(dev.asfakul.yumeiro.player.VideoPrefs.speed.value, dev.asfakul.yumeiro.player.VideoPrefs.animeSpeed.value, anime, isLive = false)
                .let { currentSpeed = it; if (playbackParameters.speed != it) playbackParameters = PlaybackParameters(it) }
            // A4K-3: Anime4K (× iterations) and the picture preset / controls, in the defined order, for this title.
            dev.asfakul.yumeiro.player.PictureLook.setTitle(dev.asfakul.yumeiro.player.PictureLook.titleKey(video.title))
            val fx = dev.asfakul.yumeiro.player.PictureChain.effects(dev.asfakul.yumeiro.player.VideoPrefs.anime4k.value, hdr = false)
            if (fx.isNotEmpty()) (this as? ExoPlayer)?.let { e -> runCatching { dev.asfakul.yumeiro.stream.StreamMediaFactory.setEffects(e, fx) } }
            dev.asfakul.yumeiro.player.PictureChain.syncFrameRate(this)
            dev.asfakul.yumeiro.player.VideoPrefs.quality.value.height.takeIf { it > 0 }?.let { h ->
                trackSelectionParameters = trackSelectionParameters.buildUpon().setMaxVideoSize(Int.MAX_VALUE, h).build()
            }
            // #109 item 4: the preferred audio languages, in order; none of them in the video = its default track.
            trackSelectionParameters = dev.asfakul.yumeiro.player.AudioPriority.apply(trackSelectionParameters, dev.asfakul.yumeiro.player.VideoPrefs.audioLangs.value)
            if (!PlayerSettings.captionsDefault.value && !offlineSubs) {
                trackSelectionParameters = trackSelectionParameters.buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
            }
            val switchedAt = engineSwitchAtMs
            if (switchedAt != null) {
                // r65: the same media (as resolved for Media3) on mpv, from where Media3 stopped.
                StreamMediaFactory.setMedia(this, video.uri, externalSubs, video.title, startPositionMs = switchedAt.takeIf { it > 0L } ?: C.TIME_UNSET)
                prepare()
            } else if (!needsResolve) {
                // R29: a device file made skippable in an earlier session plays from its indexed copy.
                if (!isNetworkStream) dev.asfakul.yumeiro.player.SeekRepair.restore(context, video.uri)
                // Same media as every other path: the source's subtitles and separate audio come along.
                StreamMediaFactory.setMedia(this, video.uri, externalSubs, video.title,
                    startPositionMs = video.playbackPositionMs.takeIf { it > 0L } ?: C.TIME_UNSET)
                prepare()
            }
            playWhenReady = autoPlayStart
          }
        }
    }
    fun changeSpeed(speed: Float, permanent: Boolean = false) {
        if (lease.revoked) return
        val live = exoPlayer.isCurrentMediaItemLive
        val target = if (live) 1f else speed
        if (permanent || live) {
            holdSpeed.end()
            holdBoost = false
            currentSpeed = target
        }
        val defer = !live && exoPlayer is ExoPlayer && exoPlayer.playbackState == Player.STATE_BUFFERING
        holdSpeed.request(target, defer)?.let {
            if (exoPlayer.playbackParameters.speed != it) exoPlayer.playbackParameters = PlaybackParameters(it)
        }
    }
    // ROT-1: one entry point for the rotate button, the More menu item and the reset pill.
    fun rotateVideo(to: Int) {
        val d = dev.asfakul.yumeiro.player.VideoRotation.normalize(to)
        if (d == chrome.rotation) return
        chrome.rotation = d
        chrome.rotationFor = video.id
        if (usesSurfaceRenderer()) {
            dev.asfakul.yumeiro.player.VideoRotation.gpuDegrees = d
            applyEngineLevel(exoPlayer, engineHeight, engineUpscale)
        }
        showToast(if (d == 0) tr(R.string.rotation_reset, "Rotation reset") else "Rotated ${d}°")
    }
    // R17 (G3 proposal): video sleep timer, shared with the next episode (VideoSleepTimer).
    val sleepState by dev.asfakul.yumeiro.player.VideoSleepTimer.timer.state.collectAsState()
    val sleepLabel = dev.asfakul.yumeiro.ui.screens.player.rememberSleepRemaining(sleepState, tr(R.string.end_of_this_video, "End of this video"))
    val a4kOn by dev.asfakul.yumeiro.player.VideoPrefs.anime4k.collectAsState()
    val a4kEngine by dev.asfakul.yumeiro.player.Anime4kV2.engine.collectAsState()
    val a4kPreset by dev.asfakul.yumeiro.player.Anime4kV2.preset.collectAsState()
    val a4kStyle by dev.asfakul.yumeiro.player.Anime4kV2.style.collectAsState()
    val a4kTier by dev.asfakul.yumeiro.player.VideoPrefs.gpuTier.collectAsState()
    // r41 item 56: a picked mode (this title's or the main one) names the button.
    val a4kTitle by dev.asfakul.yumeiro.player.PictureLook.title.collectAsState()
    val a4kGlobal by dev.asfakul.yumeiro.player.PictureLook.global.collectAsState()
    val a4kOverrides by dev.asfakul.yumeiro.player.PictureLook.overrides.collectAsState()
    val a4kMode = (a4kTitle?.let { a4kOverrides[it] } ?: a4kGlobal).mode
    val enhanceLabel = a4kMode?.let { "Anime4K " + modeLabel(it) } ?: dev.asfakul.yumeiro.player.Anime4kV2.label(a4kEngine, a4kOn, a4kPreset, a4kStyle, a4kTier)
    // F-06: every video starts without boost, and closing the player frees the effect.
    DisposableEffect(exoPlayer, video.id) {
        dev.asfakul.yumeiro.player.VolumeBoost.reset()
        onDispose { dev.asfakul.yumeiro.player.VolumeBoost.reset() }
    }
    DisposableEffect(exoPlayer, video.id) {
        dev.asfakul.yumeiro.player.VideoSleepTimer.attach(exoPlayer, video.id)
        onDispose { dev.asfakul.yumeiro.player.VideoSleepTimer.detach(exoPlayer) }
    }
    /**
     * Every user seek goes through here.
     *
     * R29 (seek bug): the player used to refuse a jump whenever ExoPlayer called the media unseekable, also while the
     * stream was still opening (its first timeline is a placeholder that is never seekable) and also for files on
     * the device. Now, like the best players do it, a jump is never thrown away:
     * - while the timeline is a placeholder or not ready yet, the target is held and applied the moment it can land;
     * - a file on this device with no seek index is rewritten once with one ([SeekRepair], lossless, keeps playing)
     *   and the held target is applied when it is ready (downloads are fixed for good);
     * - a network server that can't seek at all hands over to another source at the target time (same flow as a
     *   failed source), and only when there is none does the hint appear.
     */
    var queuedSeekMs by remember(video.id) { mutableStateOf<Long?>(null) }
    var repairing by remember(video.id) { mutableStateOf(false) }
    var repairFailed by remember(video.id) { mutableStateOf(false) }
    fun seekReady(): Boolean? {
        // null = not known yet (hold), true = can land now, false = this media can't seek.
        val tl = exoPlayer.currentTimeline
        if (tl.isEmpty || exoPlayer.playbackState == Player.STATE_IDLE) return null
        val w = tl.getWindow(exoPlayer.currentMediaItemIndex.coerceIn(0, tl.windowCount - 1), androidx.media3.common.Timeline.Window())
        if (w.isSeekable || w.isLive()) return true
        if (w.isPlaceholder || exoPlayer.playbackState != Player.STATE_READY) return null
        return false
    }
    fun holdSeek(t: Long) {
        queuedSeekMs = t; currentPositionMs = t
        pendingSeekMs = t; pendingSeekAt = System.currentTimeMillis()
    }
    fun startSeekRepair() {
        if (repairing || repairFailed || isNetworkStream || !dev.asfakul.yumeiro.player.SeekRepair.isLocal(video.uri)) return
        repairing = true
        showToast(tr(R.string.seek_repair_started, "Making this video skippable — keeps playing meanwhile"))
        coroutineScope.launch {
            var shown = 0
            val result = runCatching {
                dev.asfakul.yumeiro.player.SeekRepair.repair(context, video.uri) { f ->
                    val pct = (f * 100).toInt()
                    if (pct >= shown + 25 && pct < 100) { shown = pct - pct % 25; coroutineScope.launch { showToast(tr(R.string.seek_repair_progress, "Making this video skippable… %1\$d%%", shown)) } }
                }
            }
            repairing = false
            result.onSuccess {
                val target = queuedSeekMs ?: exoPlayer.currentPosition
                queuedSeekMs = null
                val playing = exoPlayer.playWhenReady
                StreamMediaFactory.setMedia(exoPlayer, video.uri, externalSubs, video.title, startPositionMs = target)
                exoPlayer.prepare()
                exoPlayer.playWhenReady = playing
                currentPositionMs = target
                showToast(tr(R.string.seek_repair_done, "Ready — you can skip anywhere in this video now"))
            }.onFailure { e ->
                repairFailed = true
                queuedSeekMs = null
                currentPositionMs = exoPlayer.currentPosition
                android.util.Log.w("SeekRepair", "repair failed: ${e.message}")
                showToast(e.message?.takeIf { e is java.io.IOException && it.length < 90 } ?: tr(R.string.this_source_cant_skip_ahead_try, "This source can't skip ahead — try another source to jump"))
            }
        }
    }
    fun seekPlayer(target: Long, allowSwitch: Boolean = true) {
        val t = target.coerceAtLeast(0L)
        when (seekReady()) {
            null -> { holdSeek(t); return }
            true -> Unit
            false -> {
                if (!isNetworkStream) {
                    // A device file: hold the jump and give the file a seek index (lands when ready).
                    if (!repairFailed) { holdSeek(t); startSeekRepair(); return }
                } else if (allowSwitch && onFatalError != null) {
                    showToast(tr(R.string.seek_switching_server, "This server can't skip — moving to one that can, at %1\$s", dev.asfakul.yumeiro.ui.components.formatDuration(t)))
                    if (onFatalError.invoke(t)) return
                }
                showToast(tr(R.string.this_source_cant_skip_ahead_try, "This source can't skip ahead — try another source to jump"))
                currentPositionMs = exoPlayer.currentPosition
                return
            }
        }
        // Establish the new audio clock at normal speed, then restore the latest choice once ready.
        val restore = if (exoPlayer is ExoPlayer && !exoPlayer.isCurrentMediaItemLive)
            holdSpeed.pending ?: exoPlayer.playbackParameters.speed else 1f
        if (restore != 1f) exoPlayer.playbackParameters = PlaybackParameters.DEFAULT
        exoPlayer.seekTo(t)
        if (restore != 1f) changeSpeed(restore)
        currentPositionMs = t
        pendingSeekMs = t
        pendingSeekAt = System.currentTimeMillis()
    }
    // r34 item 4: a Telegram video leaves no copy on the phone once the player is done with it (TgAccounts.released).
    androidx.compose.runtime.DisposableEffect(video.uri) {
        onDispose {
            val playing = runCatching { StreamRepository.requestFor(video.uri)?.url }.getOrNull()
            dev.asfakul.yumeiro.online.telegram.td.TgAccounts.released(video.uri)
            if (playing != video.uri) dev.asfakul.yumeiro.online.telegram.td.TgAccounts.released(playing)
        }
    }
    androidx.compose.runtime.DisposableEffect(lease) {
        dev.asfakul.yumeiro.watch.WatchTogether.bind(exoPlayer)
        onDispose { dev.asfakul.yumeiro.watch.WatchTogether.bind(null) }
    }
    val healthMonitor = remember(lease) {
        PlaybackHealthMonitor(exoPlayer, onLowBandwidth = { action ->
            showToast(
                when (action) {
                    PlaybackHealthMonitor.LowBandwidthAction.REVERTED_TO_AUTO -> tr(R.string.slow_connection_quality_set_to_auto, "Slow connection — quality set to Auto")
                    PlaybackHealthMonitor.LowBandwidthAction.CAPPED_BITRATE -> tr(R.string.slow_connection_lowering_quality, "Slow connection — lowering quality")
                }
            )
        })
    }

    fun showErrorCard(title: String, detail: String, canRetry: Boolean = true, action: Pair<String, () -> Unit>? = null) {
        if (onFatalError != null && canRetry && onFatalError(exoPlayer.currentPosition.coerceAtLeast(video.playbackPositionMs))) return
        // Streams with Auto Next on: a channel that can't be opened hands over to the next one.
        if (onFatalError == null && onGiveUp?.invoke() == true) return
        // Online sources: the header hints are for hand-entered streams; give advice that fits.
        val shown = if (onFatalError != null && ("Headers & DRM" in detail)) onlineRefusedDetail(title) else detail
        errorTitle = title; errorDetail = shown; errorCanRetry = canRetry; errorAction = action
        playerError = shown
        isBuffering = false
        resolving = false
    }

    fun clearErrorCard() {
        playerError = null; errorTitle = null; errorDetail = null; errorAction = null; errorCanRetry = true
    }

    /** Plays [request] (the resolved form of the link the player was opened with). */
    fun startResolved(request: StreamRequest, positionMs: Long) {
        dev.asfakul.yumeiro.player.StartTimeline.mark("stream resolved", request.url.substringBefore('?').takeLast(40))
        StreamRepository.register(video.uri, request)
        resolving = false
        // R15: the start position goes in with the media (one load at the right place) instead
        // of prepare-then-seek, which loaded the start of the new stream first and then threw it away.
        StreamMediaFactory.setMedia(exoPlayer, video.uri, externalSubs, video.title, startPositionMs = if (positionMs > 0L && !exoPlayer.isCurrentMediaItemLive) positionMs else C.TIME_UNSET)
        exoPlayer.prepare()
        // First start follows Auto Play; recoveries keep playing.
        exoPlayer.playWhenReady = if (startedOnce) true else autoPlayStart
        startedOnce = true
    }

    /**
     * R15: one quality switch at a time (a second tap cancels the first); the old picture keeps
     * playing while the new stream is built off the main thread, the new one starts where playback
     * is *now*, and only a real failure says so (a Yumix source switch returns null on success).
     */
    fun switchToAlt(alt: dev.asfakul.yumeiro.player.QualityEngine.Alt, pos: Long) {
        showToast(tr(R.string.quality_2, "Quality: %1\$s", alt.label))
        qualitySwitchJob?.cancel()
        qualitySwitchJob = coroutineScope.launch {
            val r = runCatching { alt.open(context, pos) }
                .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
            val req = r.getOrNull()
            when {
                req != null -> startResolved(req, exoPlayer.currentPosition.takeIf { it > 0L } ?: pos)
                alt.selfSwitch && r.isSuccess -> Unit
                else -> showToast(tr(R.string.couldnt_switch_to_still_playing_the, "Couldn't switch to %1\$s — still playing the current quality", alt.label))
            }
        }
    }

    fun handleResolution(r: Resolution, positionMs: Long) {
        when (r) {
            is Resolution.Playable -> startResolved(r.request, positionMs)
            is Resolution.Playlist -> {
                StreamRepository.setPlaylist(r.name, r.channels)
                showErrorCard(
                    tr(R.string.channel_list_opened, "Channel list opened"),
                    trPlural(R.plurals.this_link_is_an_iptv_playlist, r.channels.size, "This link is an IPTV playlist with %1\$d channel, not a single stream. The channels are now listed in Videos → Live TV under Opened list — pick one there.", "This link is an IPTV playlist with %1\$d channels, not a single stream. The channels are now listed in Videos → Live TV under Opened list — pick one there.", r.channels.size),
                    canRetry = false,
                )
            }
            // Round 10: the link finder opens right here (it used to send the user to Live TV or out
            // to a browser). Known file hosts start straight away in auto mode.
            is Resolution.NeedsBrowser -> {
                if (r.auto) pageFinder = r
                showErrorCard(
                    r.title ?: tr(R.string.this_is_a_web_page, "This is a web page"),
                    r.reason,
                    canRetry = false,
                    action = tr(R.string.find_the_video, "Find the video") to { pageFinder = r },
                )
            }
            is Resolution.Handoff -> showErrorCard(
                tr(R.string.open_in, "Open in %1\$s", r.platform),
                r.reason,
                canRetry = false,
                action = tr(R.string.open_in_app, "Open in app") to {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(r.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        .onFailure { showToast(tr(R.string.no_app_can_open_this_link, "No app can open this link")) }
                    Unit
                },
            )
            is Resolution.Failed -> showErrorCard(r.title, r.message)
        }
    }

    fun resolveAndPlay(request: StreamRequest, positionMs: Long, thorough: Boolean) {
        resolving = true
        isBuffering = true
        // The player only accepts calls on the main thread, so the result is always handled there.
        coroutineScope.launch(kotlinx.coroutines.Dispatchers.Main.immediate) {
            val r = runCatching { StreamResolver.resolve(context, request, thorough) }
                .getOrElse { Resolution.Failed(tr(R.string.couldnt_open_the_link, "Couldn't open the link"), dev.asfakul.yumeiro.online.OnlineErrors.friendly(it, tr(R.string.check_the_link_and_try_again, "Check the link and try again."))) }
            handleResolution(r, positionMs)
        }
    }

    LaunchedEffect(video.id) {
        if (needsResolve) resolveAndPlay(originalRequest, video.playbackPositionMs, thorough = false)
    }

    // Round 13: when the stream has no quality ladder of its own, ask the engine for one
    // (YouTube resolutions, or other sources of this episode by resolution). Runs off the main thread.
    // BUG-4 (F2): every new source, the PLAYING phase and a source switch rebuild the list. It was
    // keyed on links.size / 5, so sources 2–4 arriving after the first frame never showed up.
    val onlineState = dev.asfakul.yumeiro.online.OnlineSession.state.collectAsState().value
    val onlineLinkCount = onlineState?.links?.size ?: 0
    val onlinePhase = onlineState?.phase
    val onlinePlayingUrl = onlineState?.link?.url
    val playingHeight = activeVideoFormat?.let { f -> minOf(f.width, f.height).takeIf { f.width > 0 && f.height > 0 } } ?: 0
    LaunchedEffect(video.id, onlineLinkCount, onlinePhase, onlinePlayingUrl, playingHeight, engineHeight) {
        // Round 2: local files too (engine levels), and YouTube / Yumix share the downloader's list.
        // BUG-4 (F1): YouTube plays a file:// manifest, so the registered request decides, not the URI scheme.
        val req = dev.asfakul.yumeiro.player.QualityEngine.requestForList(StreamRepository.requestFor(video.uri), originalRequest, isNetworkStream)
        val alts = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            runCatching { dev.asfakul.yumeiro.player.QualityEngine.alternatives(context, req, playingHeight, engineHeight) }.getOrDefault(emptyList())
        }
        altQualities = alts.map { a -> QualityOption(a.label, -1, -1, a.height, 0, alt = a, note = if (a.current) tr(R.string.playing_now, "Playing now") else a.note) }
    }

    // Online sources: a link that never shows a picture (stuck loading, or audio without video)
    // hands over to the next source instead of leaving a black screen.
    if (onFatalError != null) {
        LaunchedEffect(video.id) {
            // Gives up only on a source that is really stuck: no picture after 12 s *and* nothing
            // new downloaded for the last 10 s, or no picture after 45 s (paused time doesn't count).
            // ADR-006 step 3b: the clock itself is a tested state machine (SourceWatch.kt).
            val watch = dev.asfakul.yumeiro.player.StartWatch()
            while (true) {
                delay(1_000L)
                val v = watch.tick(
                    firstFrame = dev.asfakul.yumeiro.player.PlaybackDiagnostics.state.value.firstFrame,
                    failed = playerError != null,
                    counting = exoPlayer.playWhenReady && !resolving,
                    bufferedMs = exoPlayer.totalBufferedDuration,
                )
                if (v == dev.asfakul.yumeiro.player.StartWatch.Verdict.STARTED) return@LaunchedEffect
                if (v == dev.asfakul.yumeiro.player.StartWatch.Verdict.GIVE_UP) break
            }
            val d = dev.asfakul.yumeiro.player.PlaybackDiagnostics.state.value
            if (!d.firstFrame && playerError == null) {
                val tracks = exoPlayer.currentTracks
                val audioOnly = tracks.groups.any { it.type == androidx.media3.common.C.TRACK_TYPE_AUDIO } && tracks.groups.none { it.type == androidx.media3.common.C.TRACK_TYPE_VIDEO }
                showToast(if (audioOnly) tr(R.string.this_source_has_no_picture_trying, "This source has no picture — trying another") else tr(R.string.this_source_isnt_responding_trying_another, "This source isn't responding — trying another"))
                if (!onFatalError(exoPlayer.currentPosition.coerceAtLeast(video.playbackPositionMs))) {
                    if (audioOnly) showToast(tr(R.string.only_an_audio_version_is_available, "Only an audio version is available"))
                    else showErrorCard(tr(R.string.couldnt_start_this_video, "Couldn't start this video"), tr(R.string.the_source_didnt_send_any_picture, "The source didn't send any picture. Try another source or episode."), canRetry = false)
                }
            }
        }
        // Round 13: a source that started but then buffers forever (dead CDN, expired token
        // mid-file) also moves on to the next source, at the same position.
        // r46 Q3: a stall right after the first frame reopens the same source after 8 s (a new connection, what closing
        // and playing again did by hand), then the next source, then the error card; never a silent frozen frame.
        LaunchedEffect(video.id) {
            val watch = dev.asfakul.yumeiro.player.StallWatch()
            val L = dev.asfakul.yumeiro.player.StallLadder
            val done = mutableListOf<dev.asfakul.yumeiro.player.StallLadder.Step>()
            var playedMs = 0L
            var playingS = 0
            while (true) {
                delay(1_000L)
                if (exoPlayer.isPlaying) { playedMs += 1_000L; if (++playingS >= L.RECOVERED_AFTER_S) done.clear() } else playingS = 0
                val dead = watch.tick(
                    buffering = exoPlayer.playbackState == Player.STATE_BUFFERING && exoPlayer.playWhenReady && !resolving && !waitingForNetwork,
                    firstFrame = dev.asfakul.yumeiro.player.PlaybackDiagnostics.state.value.firstFrame,
                    online = dev.asfakul.yumeiro.network.Connectivity.online.value,
                    bufferedPositionMs = exoPlayer.bufferedPosition,
                    stuckNowMs = L.stuckMs(playedMs),
                )
                if (!dead) continue
                val pos = exoPlayer.currentPosition
                var step = L.next(done)
                android.util.Log.i("VideoPlayer", "r46-q3 stalled at $pos ms (played ${playedMs} ms): $step")
                if (step == dev.asfakul.yumeiro.player.StallLadder.Step.REOPEN) {
                    done += step
                    showToast(tr(R.string.still_loading_reopening_the_video, "Still loading — reopening the video"))
                    // prepare() alone does nothing on a prepared player: stop first so the loader opens a new connection.
                    exoPlayer.stop(); exoPlayer.seekTo(pos); exoPlayer.prepare(); exoPlayer.playWhenReady = true
                    continue
                }
                if (step == dev.asfakul.yumeiro.player.StallLadder.Step.NEXT_SOURCE) {
                    done += step
                    showToast(tr(R.string.this_source_stopped_sending_video_trying, "This source stopped sending video — trying another"))
                    if (onFatalError(pos)) return@LaunchedEffect
                    step = L.next(done, nextSourceFailed = true)
                    android.util.Log.i("VideoPlayer", "r46-q3 no other source: $step")
                }
                showErrorCard(
                    tr(R.string.couldnt_start_this_video, "Couldn't start this video"),
                    tr(R.string.the_picture_stopped_and_every_fix, "The picture stopped and nothing YumePlus tried brought it back. Try again or pick another source."),
                )
                return@LaunchedEffect
            }
        }
    }

    /** Applies error-specific, bounded recovery for network streams. */
    fun recoverFrom(error: PlaybackException) {
        ladderStep = null
        lease.cancel("stable")
        val facts = ErrorFacts.from(error)
        // SEEK-1: an error caused by a seek reopens the same link at the seek target before any source-level step.
        val seekStep = dev.asfakul.yumeiro.player.SeekRecovery.decide(
            errorCode = error.errorCode, networkStream = isNetworkStream, online = dev.asfakul.yumeiro.network.Connectivity.online.value,
            seekTargetMs = lastSeekTargetMs, msSinceSeek = System.currentTimeMillis() - lastSeekAt,
            attemptsForThisSeek = seekReopens, durationMs = exoPlayer.duration.takeIf { it > 0L } ?: durationMs,
        )
        if (seekStep is dev.asfakul.yumeiro.player.SeekRecovery.Decision.Reopen) {
            seekReopens = seekStep.attempt
            android.util.Log.w("VideoPlayer", "SEEK-1 ${error.errorCodeName} (HTTP ${facts.httpStatus}) after a seek → reopen at ${seekStep.positionMs} ms, attempt ${seekStep.attempt}")
            isBuffering = true
            val again = StreamRepository.requestFor(video.uri) ?: originalRequest
            lease.schedule("retry", seekStep.delayMs) { startResolved(again, seekStep.positionMs) }
            return
        }
        val current = StreamRepository.requestFor(video.uri) ?: originalRequest
        // Where the viewer actually is (they may have rewound before the resume point); the
        // resume point only stands in while the player hasn't reported a position yet.
        val pos0 = queuedSeekMs ?: exoPlayer.currentPosition.takeIf { it > 0L } ?: video.playbackPositionMs
        // ADR-006 step 3b: the order of the steps is RecoveryRouter (pure, unit-tested); this
        // function only performs the step it returns.
        val step = dev.asfakul.yumeiro.player.RecoveryRouter.route(
            dev.asfakul.yumeiro.player.RecoveryRouter.Input(
                facts = facts,
                gpuEffectFailed = error.errorCode == PlaybackException.ERROR_CODE_VIDEO_FRAME_PROCESSING_FAILED && (dev.asfakul.yumeiro.player.VideoPrefs.anime4k.value || dev.asfakul.yumeiro.player.PictureChain.lastHadLook),
                networkStream = isNetworkStream,
                online = dev.asfakul.yumeiro.network.Connectivity.online.value,
                canRefresh = dev.asfakul.yumeiro.stream.StreamRefreshers.find(originalRequest) != null,
                refreshAttempts = refreshAttempts,
                onlineSource = onFatalError != null,
                quickRetries = onlineQuickRetries,
                accessCodes = dev.asfakul.yumeiro.online.AccessLadder.ACCESS_CODES,
                hintCodes = dev.asfakul.yumeiro.online.AccessLadder.HINT_CODES,
                autoDecoderCanSwitch = dev.asfakul.yumeiro.player.VideoPrefs.decoder.value == dev.asfakul.yumeiro.player.VideoPrefs.Decoder.AUTO &&
                    !dev.asfakul.yumeiro.stream.DecoderAuto.softwareFirst,
                engineCanSwitch = dev.asfakul.yumeiro.player.mpv.MpvEngine.canSwitch(dev.asfakul.yumeiro.player.VideoPrefs.engine.value, lease.onMpv, current) &&
                    !dev.asfakul.yumeiro.player.mpv.MpvCrashGuard.blocked(context, video.uri, current.url, originalRequest.url),
                formatCanReprobe = !formatReprobed && isNetworkStream && dev.asfakul.yumeiro.player.RecoveryRouter.formatGuessed(current, originalRequest),
            ),
        ) {
            if (onFatalError == null) dev.asfakul.yumeiro.online.AccessLadder.hint(originalRequest.url, originalRequest.pageUrl)
            dev.asfakul.yumeiro.online.AccessLadder.next(originalRequest)
        }
        android.util.Log.i("VideoPlayer", "${error.errorCodeName} (HTTP ${facts.httpStatus}) → ${step::class.simpleName}")
        when (step) {
            dev.asfakul.yumeiro.player.RecoveryRouter.Step.DropGpuEffect -> {
                // The GPU enhancement can't run on this video (HDR, protected or a GPU that
                // refuses the shader): play without it instead of failing.
                (exoPlayer as? ExoPlayer)?.let { e -> runCatching { dev.asfakul.yumeiro.stream.StreamMediaFactory.setEffects(e, emptyList()) } }
                if (dev.asfakul.yumeiro.player.VideoRotation.gpuDegrees != 0) { dev.asfakul.yumeiro.player.VideoRotation.gpuDegrees = 0; chrome.rotation = 0 }
                showToast(
                    if (dev.asfakul.yumeiro.player.PictureChain.lastHadLook) tr(R.string.look_off_for_this_video, "The visual preset is off for this video (not supported here)")
                    else tr(R.string.anime4k_is_off_for_this_video, "Anime4K is off for this video (not supported here)")
                )
                dev.asfakul.yumeiro.player.PictureChain.lastHadLook = false
                exoPlayer.prepare(); exoPlayer.playWhenReady = true
                return
            }
            dev.asfakul.yumeiro.player.RecoveryRouter.Step.SwitchToSoftwareDecoder -> {
                // H-3: Auto: the phone's decoder refused this video; play it on the software decoder from here.
                dev.asfakul.yumeiro.stream.DecoderAuto.switchToSoftware()
                android.util.Log.i("VideoPlayer", "H-3 Auto decoder: ${error.errorCodeName} → software decoders at $pos0 ms")
                showToast(dev.asfakul.yumeiro.player.PlaybackRecovery.AUTO_SOFTWARE)
                isBuffering = true
                lease.schedule("retry", 300L) {
                    if (pos0 > 0L) exoPlayer.seekTo(pos0)
                    exoPlayer.prepare(); exoPlayer.playWhenReady = true
                }
                return
            }
            dev.asfakul.yumeiro.player.RecoveryRouter.Step.ReprobeFormat -> {
                // r72 item 40: the link was opened as a plain file only because its address names no format
                // (IPTV `/live/user/pass/1234`); detect what it really is (HLS, DASH, TS) and open it again.
                formatReprobed = true
                android.util.Log.i("VideoPlayer", "r72 format: ${error.errorCodeName} on a guessed format → re-detect at $pos0 ms")
                isBuffering = true
                resolveAndPlay(current.copy(format = StreamFormat.AUTO), pos0, thorough = true)
                return
            }
            dev.asfakul.yumeiro.player.RecoveryRouter.Step.SwitchEngine -> {
                // r65: Media3 can't decode or read this video: the same video on libmpv, from the same position.
                val next = dev.asfakul.yumeiro.player.PlaybackSession.switchToMpv(context, lease) ?: return
                android.util.Log.i("VideoPlayer", "r65 engine: ${error.errorCodeName} → mpv at $pos0 ms")
                showToast(tr(R.string.playing_this_video_with_mpv, "Playing this video with mpv"))
                isBuffering = true
                engineSwitchAtMs = pos0
                lease = next
                return
            }
            dev.asfakul.yumeiro.player.RecoveryRouter.Step.LocalFailure -> {
                if (onFatalError?.invoke(exoPlayer.currentPosition) == true) return
                playerError = when {
                    error.errorCodeName.contains("FILE_NOT_FOUND") -> tr(R.string.this_file_was_moved_or_deleted, "This file was moved or deleted.")
                    error.errorCodeName.contains("NO_PERMISSION") -> tr(R.string.yumeiro_cant_read_this_file_allow, "YumePlus can't read this file. Allow media access in Settings.")
                    error.errorCodeName.contains("DECOD") || error.errorCodeName.contains("FORMAT") -> tr(R.string.this_phone_cant_decode_this_videos, "This phone can't decode this video's format. It may play in another app or after converting to MP4.")
                    else -> tr(R.string.this_video_couldnt_play, "This video couldn't play (%1\$s).", error.errorCodeName.removePrefix("ERROR_CODE_").lowercase().replace('_', ' '))
                }
                isBuffering = false
                return
            }
            dev.asfakul.yumeiro.player.RecoveryRouter.Step.WaitForNetwork -> {
                // The connection is gone (not the source): wait for it instead of burning attempts.
                waitingForNetwork = true
                isBuffering = true
                showToast(tr(R.string.youre_offline_playback_resumes_when_the, "You're offline — playback resumes when the connection is back"))
                return
            }
            dev.asfakul.yumeiro.player.RecoveryRouter.Step.RefreshLink -> {
                // Signed URLs expire (YouTube): fetch a fresh one, keep the position.
                refreshAttempts++
                isBuffering = true
                showToast(tr(R.string.refreshing_the_stream_link, "Refreshing the stream link"))
                coroutineScope.launch {
                    val fresh = runCatching { dev.asfakul.yumeiro.stream.StreamRefreshers.refresh(context, originalRequest) }.getOrNull()
                    if (lease.revoked) return@launch
                    if (fresh != null) startResolved(fresh, pos0) else showErrorCard(tr(R.string.couldnt_refresh_the_stream, "Couldn't refresh the stream"), tr(R.string.the_videos_link_expired_and_a, "The video's link expired and a new one couldn't be fetched. Check your connection and retry."))
                }
                return
            }
            is dev.asfakul.yumeiro.player.RecoveryRouter.Step.HeaderVariant -> {
                // Header variants (browser fetch metadata, referer, player UA) before failing over.
                val attempt = step.attempt
                // r39 item 44: header variants are silent (logged); only the last failure shows.
                android.util.Log.i("VideoPlayer", "r39-44 header variant ${attempt.step} for HTTP ${facts.httpStatus}")
                ladderStep = attempt.step
                startResolved(attempt.request, pos0)
                return
            }
            dev.asfakul.yumeiro.player.RecoveryRouter.Step.QuickRetry -> {
                onlineQuickRetries++
                isBuffering = true
                lease.schedule("retry", 800L) { exoPlayer.prepare(); exoPlayer.playWhenReady = true }
                return
            }
            is dev.asfakul.yumeiro.player.RecoveryRouter.Step.NextSource -> {
                if (step.refused) {
                    if (onFatalError?.invoke(pos0) == true) return
                    showErrorCard(tr(R.string.access_denied_http, "Access denied (HTTP %1\$s)", facts.httpStatus), onlineRefusedDetail(tr(R.string.access_denied_http, "Access denied (HTTP %1\$s)", facts.httpStatus)), canRetry = false)
                    return
                }
                showToast(tr(R.string.this_source_failed_trying_the_next, "This source failed — trying the next one"))
                if (onFatalError?.invoke(pos0) == true) return
                // No other source: the generic recovery below gets its chance.
            }
            dev.asfakul.yumeiro.player.RecoveryRouter.Step.Generic -> Unit
        }
        val action = recovery.decide(facts, canRefresh = true, autoFormat = originalRequest.format == StreamFormat.AUTO || originalRequest.formatFromSource)
        val pos = exoPlayer.currentPosition
        when (action) {
            is RecoveryAction.Retry -> {
                isBuffering = true
                showToast("${action.reason} (attempt ${action.attempt} of ${action.maxAttempts})")
                lease.schedule("retry", action.delayMs) {
                    exoPlayer.prepare()
                    exoPlayer.playWhenReady = true
                }
            }
            is RecoveryAction.Refresh -> {
                showToast(action.reason)
                // A page-based stream is re-resolved from its page; otherwise the original link is re-opened.
                val source = current.pageUrl?.takeIf { originalRequest.pageUrl == null }?.let { current.copy(url = it, format = StreamFormat.AUTO) } ?: originalRequest
                resolveAndPlay(source, pos, thorough = true)
            }
            RecoveryAction.JumpToLive -> {
                showToast(tr(R.string.rejoining_the_live_stream, "Rejoining the live stream"))
                exoPlayer.seekToDefaultPosition()
                exoPlayer.prepare()
            }
            RecoveryAction.Reprobe -> resolveAndPlay(current.copy(format = StreamFormat.AUTO), pos, thorough = true)
            is RecoveryAction.Fail -> showErrorCard(action.title, action.message)
        }
    }

    LaunchedEffect(waitingForNetwork) {
        if (!waitingForNetwork) return@LaunchedEffect
        dev.asfakul.yumeiro.network.Connectivity.online.first { it }
        delay(800L) // let DNS / routes settle after a Wi-Fi ↔ mobile switch
        waitingForNetwork = false
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    /** Adds a side-loaded subtitle, keeps the current position and turns captions on. */
    fun addExternalSubtitle(uri: Uri, mimeType: String, language: String, label: String) {
        externalSubtitleName = label
        val config = MediaItem.SubtitleConfiguration.Builder(uri)
            .setMimeType(mimeType)
            .setLanguage(language)
            .setLabel(label)
            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT or C.SELECTION_FLAG_FORCED)
            .build()
        externalSubs = externalSubs + config
        val curPos = exoPlayer.currentPosition
        val curPlaying = exoPlayer.playWhenReady
        // R28 item 20: an earlier explicit pick (the source's English, chosen by pickBestTextTrack) is an override
        // that survives the reload and beat the new track, so the translation "never turned on". Drop it, and
        // select the new track by its label as soon as the reloaded item lists it.
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setPreferredTextLanguage(language.takeIf { it != "und" })
            .build()
        isSubtitlesDisabled = false
        pendingTextLabel = label
        StreamMediaFactory.setMedia(exoPlayer, video.uri, externalSubs, video.title, curPos)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = curPlaying
    }

    // R28 item 6: a translation made for this video only goes in while it is still the one playing.
    androidx.compose.runtime.DisposableEffect(video.id) {
        dev.asfakul.yumeiro.subtitles.translate.SubtitleTranslate.playerVideo = video.id
        onDispose { if (dev.asfakul.yumeiro.subtitles.translate.SubtitleTranslate.playerVideo == video.id) dev.asfakul.yumeiro.subtitles.translate.SubtitleTranslate.playerVideo = null }
    }

    // r54 item 8: "Speak subtitles" reads the subtitle file that is on, mixed into this player's sound.
    dev.asfakul.yumeiro.subtitles.dub.DubFollower(exoPlayer, externalSubs)

    // B20 S6: a translated track made for this episode goes in at the same position and is turned on.
    LaunchedEffect(video.id) {
        if (!video.id.startsWith("online:")) return@LaunchedEffect
        dev.asfakul.yumeiro.online.OnlineSession.subtitlePicks.collect { (id, sub) ->
            if (id != video.id || externalSubs.any { it.uri.toString() == sub.url }) return@collect
            addExternalSubtitle(Uri.parse(sub.url), dev.asfakul.yumeiro.online.OnlinePlayback.subtitleMime(sub.url),
                dev.asfakul.yumeiro.online.OnlinePlayback.languageTag(sub.language) ?: "und", sub.language)
            showToast("${sub.language} is on")
        }
    }

    /**
     * Turns on a caption track explicitly. Just re-enabling the text type wasn't enough: the track
     * selector only auto-picks tracks flagged default/forced or in the phone's language, so most
     * sources' subtitles never appeared.
     */
    fun pickBestTextTrack(tracks: Tracks = exoPlayer.currentTracks): Boolean {
        val candidates = buildList {
            tracks.groups.forEachIndexed { gi, g ->
                if (g.type != C.TRACK_TYPE_TEXT) return@forEachIndexed
                for (i in 0 until g.length) {
                    if (!g.isTrackSupported(i, /* allowExceedsCapabilities = */ true)) continue
                    val f = g.getTrackFormat(i)
                    add(dev.asfakul.yumeiro.player.TrackPicks.Text(gi, i, f.language, f.label,
                        forced = f.selectionFlags and C.SELECTION_FLAG_FORCED != 0, isDefault = f.selectionFlags and C.SELECTION_FLAG_DEFAULT != 0))
                }
            }
        }
        val prefs = listOfNotNull(
            "en".takeIf { video.id.startsWith("download:") },
            androidx.core.os.LocaleListCompat.getAdjustedDefault().takeIf { it.size() > 0 }?.get(0)?.toLanguageTag(),
            java.util.Locale.getDefault().toLanguageTag(),
        )
        val best = dev.asfakul.yumeiro.player.TrackPicks.bestText(candidates, prefs) ?: return false
        val group = tracks.groups[best.group]
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, best.index))
            .build()
        return true
    }

    fun setCaptionsEnabled(enabled: Boolean) {
        isSubtitlesDisabled = !enabled
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !enabled)
            .build()
        if (enabled) {
            val hasSelected = exoPlayer.currentTracks.groups.any { it.type == C.TRACK_TYPE_TEXT && it.isSelected }
            val picked = hasSelected || pickBestTextTrack()
            showToast(if (picked) tr(R.string.captions_on, "Captions on") else tr(R.string.no_captions_in_this_video_load, "No captions in this video — load a file or search online"))
        } else showToast(tr(R.string.captions_off, "Captions off"))
    }

    /**
     * Switches audio and keeps it in step with the picture: a seek to the current position flushes
     * the decoders so the new track starts aligned. If the track doesn't start within 10 s (or
     * fails), the previous one comes back instead of leaving a frozen black screen.
     */
    fun switchAudio(groupIndex: Int, trackIndex: Int) {
        val tracks = exoPlayer.currentTracks
        if (groupIndex !in 0 until tracks.groups.size) return
        val group = tracks.groups[groupIndex]
        val format = group.getTrackFormat(trackIndex)
        if (!group.isTrackSupported(trackIndex) && !dev.asfakul.yumeiro.stream.YumeiroRenderersFactory.ffmpegSupports(format.sampleMimeType)) {
            showToast(tr(R.string.this_audio_format_cant_play_on, "This audio format (%1\$s) can't play on this phone", format.sampleMimeType?.substringAfter('/') ?: "unknown"))
            return
        }
        val previous = exoPlayer.trackSelectionParameters
        exoPlayer.trackSelectionParameters = previous.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, trackIndex))
            .apply { format.language?.let { setPreferredAudioLanguage(it) } }
            .build()
        if (!exoPlayer.isCurrentMediaItemLive && exoPlayer.isCurrentMediaItemSeekable) exoPlayer.seekTo(exoPlayer.currentPosition)
        val revert = {
            exoPlayer.trackSelectionParameters = previous
            if (exoPlayer.playbackState == Player.STATE_IDLE) exoPlayer.prepare()
            if (!exoPlayer.isCurrentMediaItemLive && exoPlayer.isCurrentMediaItemSeekable) exoPlayer.seekTo(exoPlayer.currentPosition)
            showToast(tr(R.string.that_audio_track_didnt_load_switched, "That audio track didn't load — switched back"))
        }
        audioSwitchRevert = revert
        audioSwitchJob?.cancel()
        audioSwitchJob = coroutineScope.launch {
            delay(10_000)
            val stuck = exoPlayer.playbackState == Player.STATE_BUFFERING && exoPlayer.playWhenReady
            if (stuck && audioSwitchRevert === revert) revert()
            audioSwitchRevert = null
        }
        showToast(tr(R.string.switched_audio_track, "Switched audio track"))
    }

    /** Round 13: language picks from the source list land here (same video, other audio track). */
    fun selectAudioByKey(key: String): Boolean {
        val groups = exoPlayer.currentTracks.groups
        val audio = groups.withIndex().filter { it.value.type == C.TRACK_TYPE_AUDIO }
            .flatMap { (gi, g) -> (0 until g.length).map { ti -> Triple(gi, ti, g.getTrackFormat(ti).language) } }
        if (audio.size < 2) return false
        val hit = dev.asfakul.yumeiro.online.AudioLanguages.trackFor(key, audio.map { it.third }).takeIf { it >= 0 } ?: return false
        val (gi, ti) = audio[hit].let { it.first to it.second }
        if (groups[gi].isTrackSelected(ti)) return true
        switchAudio(gi, ti)
        return true
    }


    /** Re-reads subtitle files with the new delay (cues are timed when they're parsed). */
    fun applySubtitleDelay(ms: Long) {
        dev.asfakul.yumeiro.stream.SubtitleTiming.offsetUs = ms * 1000
        subtitleReloadJob?.cancel()
        subtitleReloadJob = coroutineScope.launch {
            delay(700)
            if (externalSubs.isEmpty() || resolving || playerError != null) return@launch
            val pos = exoPlayer.currentPosition
            val playing = exoPlayer.playWhenReady
            StreamMediaFactory.setMedia(exoPlayer, video.uri, externalSubs, video.title, pos)
            exoPlayer.prepare()
            exoPlayer.playWhenReady = playing
        }
    }

    // r52 Q16: "Time by speech" lines the selected subtitle file up with the speech around the current position.
    // r59 (FINAL-49): its state and action live in rememberTimeBySpeech, outside this function's register budget.
    val timeBySpeech = rememberTimeBySpeech(video.uri, exoPlayer, { externalSubs }, ::showToast) { shift ->
        subtitleDelayMs = shift
        applySubtitleDelay(shift)
    }

    // External Subtitle Picker
    val subtitlePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {
                // Normal for providers that grant only this session: the file still opens now.
            }

            val filename = queryDisplayName(context, uri) ?: uri.lastPathSegment ?: "subtitle"
            addExternalSubtitle(uri, mimeFor(filename.substringAfterLast('.', "srt")), "und", filename)
            showToast(tr(R.string.subtitle_loaded, "Subtitle loaded: %1\$s", filename))
        }
    }

    // Function to parse current tracks
    fun updateTracksList(tracks: Tracks) {
        val audios = mutableListOf<AudioTrackInfo>()
        val subs = mutableListOf<SubtitleTrackInfo>()
        // 22-Dec item 26: a separate audio file (often the dub) has no name inside; its source's name is used.
        val separate = StreamRepository.requestFor(video.uri)?.audioTracks.orEmpty()

        for (groupIndex in 0 until tracks.groups.size) {
            val group = tracks.groups[groupIndex]
            val trackType = group.type

            for (trackIndex in 0 until group.length) {
                val format = group.getTrackFormat(trackIndex)
                val isSelected = group.isTrackSelected(trackIndex)

                if (trackType == C.TRACK_TYPE_AUDIO) {
                    val named = dev.asfakul.yumeiro.online.AudioLabels.separateFor(group.mediaTrackGroup.id, separate)
                    audios.add(
                        AudioTrackInfo(
                            groupIndex = groupIndex,
                            trackIndex = trackIndex,
                            language = format.language ?: named?.language,
                            label = format.label ?: named?.label,
                            channels = format.channelCount,
                            sampleRate = format.sampleRate,
                            isSelected = isSelected,
                            supported = group.isTrackSupported(trackIndex) || dev.asfakul.yumeiro.stream.YumeiroRenderersFactory.ffmpegSupports(format.sampleMimeType),
                            codec = codecName(format.sampleMimeType ?: format.codecs),
                        )
                    )
                    if (isSelected) {
                        activeAudioFormat = format
                    }
                } else if (trackType == C.TRACK_TYPE_TEXT) {
                    subs.add(
                        SubtitleTrackInfo(
                            groupIndex = groupIndex,
                            trackIndex = trackIndex,
                            language = format.language,
                            label = format.label,
                            isSelected = isSelected
                        )
                    )
                } else if (trackType == C.TRACK_TYPE_VIDEO && isSelected) {
                    activeVideoFormat = format
                }
            }
        }
        val kept = dev.asfakul.yumeiro.player.TrackPicks.dedupeAudio(audios.map {
            dev.asfakul.yumeiro.player.TrackPicks.Audio(it.groupIndex, it.trackIndex, it.language, it.label, it.channels, it.codec, it.supported, it.isSelected)
        }).map { it.group to it.index }.toSet()
        audioTracksList = audios.filter { (it.groupIndex to it.trackIndex) in kept }
        subtitleTracksList = subs
    }

    // Activity window and orientation lifecycle
    DisposableEffect(Unit) {
        val originalOrientation = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        val originalBrightness = activity?.window?.attributes?.screenBrightness ?: -1.0f

        val originalLightStatusBars = activity?.window?.let { win ->
            WindowCompat.getInsetsController(win, win.decorView).isAppearanceLightStatusBars
        } ?: false
        activity?.window?.let { win ->
            // Player UI is always dark: use light status bar icons while it is open.
            WindowCompat.getInsetsController(win, win.decorView).isAppearanceLightStatusBars = false
        }

        // PiP Listener
        val compActivity = activity as? ComponentActivity
        val pipListener = Consumer<PictureInPictureModeChangedInfo> { info ->
            isInPipMode = info.isInPictureInPictureMode
            PipController.inPip.value = info.isInPictureInPictureMode
        }
        compActivity?.addOnPictureInPictureModeChangedListener(pipListener)

        onDispose {
            compActivity?.removeOnPictureInPictureModeChangedListener(pipListener)
            PipController.inPip.value = false
            activity?.requestedOrientation = originalOrientation
            activity?.window?.let { win ->
                val insetsController = WindowCompat.getInsetsController(win, win.decorView)
                insetsController.show(WindowInsetsCompat.Type.systemBars())
                insetsController.isAppearanceLightStatusBars = originalLightStatusBars
                PlayerCutout.apply(win, fullscreen = false)
                win.attributes = win.attributes.apply {
                    screenBrightness = originalBrightness
                }
            }
        }
    }

    LaunchedEffect(activeVideoFormat, video.id) {
        val f = activeVideoFormat ?: return@LaunchedEffect
        if (orientationMatched || f.width <= 0 || f.height <= 0) return@LaunchedEffect
        orientationMatched = true
        if (PlayerOrientationRule.matchVideo(PlayerSettings.startOrientation.value, tvPlayer, minimized, f.width, f.height)) isFullscreen = true
    }

    // Fullscreen: landscape (or immersive portrait for vertical videos) with hidden system bars.
    // Not fullscreen: portrait on phones (tablets keep their current orientation), bars visible.
    val isTablet = androidx.compose.ui.platform.LocalConfiguration.current.smallestScreenWidthDp >= 600
    LaunchedEffect(isFullscreen, isInPipMode) {
        if (isInPipMode) return@LaunchedEffect
        val act = activity ?: return@LaunchedEffect
        val win = act.window
        val insetsController = WindowCompat.getInsetsController(win, win.decorView)
        runCatching {
            if (isFullscreen) {
                val format = activeVideoFormat
                val isVerticalVideo = format != null && format.height > format.width && format.width > 0
                PlayerOrientationRule.request(tvPlayer, fullscreen = true, verticalVideo = isVerticalVideo, tablet = isTablet).let { o -> if (act.requestedOrientation != o) act.requestedOrientation = o }
                insetsController.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                insetsController.hide(WindowInsetsCompat.Type.systemBars())
                PlayerCutout.apply(win, fullscreen = true)
            } else {
                // BUG-7 run 43920651380 (api33-lowram): the same orientation set again is still a binder
                // call to system_server on the main thread; it took 1.5 s there. Only call on a change.
                PlayerOrientationRule.request(tvPlayer, fullscreen = false, verticalVideo = false, tablet = isTablet).let { o -> if (act.requestedOrientation != o) act.requestedOrientation = o }
                insetsController.show(WindowInsetsCompat.Type.systemBars())
                PlayerCutout.apply(win, fullscreen = false)
            }
        }
    }

    // r50 items 6/13 (owner: "the status bar shows inside the player"): a dialog, a sheet, the notification shade or a
    // trip to another app gives the window focus away and Android brings the bars back; the effect above only ran on a
    // full-screen change, so they stayed. Every time the player window gets focus back in full screen, hide them again.
    val windowFocused = androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(isFullscreen, isInPipMode, windowFocused) {
        if (!PlayerImmersive.rehide(isFullscreen, isInPipMode, windowFocused)) return@LaunchedEffect
        val win = activity?.window ?: return@LaunchedEffect
        runCatching {
            val c = WindowCompat.getInsetsController(win, win.decorView)
            c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            c.hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    // r34 item 2: auto-rotate (phones only, when Android's auto-rotate is on). Sideways opens full screen, upright
    // leaves it. A button press disarms it until the phone agrees with the new state (see PlayerOrientationRule).
    var rotateArmed by remember { mutableStateOf(true) }
    var lastAutoFullscreen by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(isFullscreen) { if (lastAutoFullscreen != isFullscreen) rotateArmed = false; lastAutoFullscreen = null }
    val currentFullscreen by rememberUpdatedState(isFullscreen)
    val currentVerticalFormat by rememberUpdatedState(activeVideoFormat?.let { it.height > it.width && it.width > 0 } == true)
    DisposableEffect(tvPlayer, isTablet, minimized, isInPipMode, isScreenLocked) {
        val act = activity
        val sysRotate = act != null && runCatching { android.provider.Settings.System.getInt(act.contentResolver, android.provider.Settings.System.ACCELEROMETER_ROTATION, 0) == 1 }.getOrDefault(false)
        if (act == null || tvPlayer || isTablet || minimized || isInPipMode || isScreenLocked || !sysRotate) return@DisposableEffect onDispose { }
        var since = 0L
        var want: Boolean? = null
        val listener = object : android.view.OrientationEventListener(act) {
            override fun onOrientationChanged(angle: Int) {
                if (angle == ORIENTATION_UNKNOWN) return
                val fs = currentFullscreen
                if (!rotateArmed) { if (PlayerOrientationRule.agrees(angle, fs)) rotateArmed = true; return }
                val next = PlayerOrientationRule.autoRotate(angle, fs, true, currentVerticalFormat)
                val now = android.os.SystemClock.uptimeMillis()
                if (next == null) { want = null; return }
                // Held for 350 ms, so a wobble while walking does not flip the player.
                if (want != next) { want = next; since = now; return }
                if (now - since < 350) return
                want = null
                lastAutoFullscreen = next
                isFullscreen = next
            }
        }
        if (listener.canDetectOrientation()) listener.enable()
        onDispose { listener.disable() }
    }

    // F-12 (ADR-056): vertical mode. A tall video on a phone goes full screen in portrait, cropped
    // to fill, with swipe up / down in the centre for the queue. Leaving it (Back or the fullscreen
    // button) returns to the normal layout, and the player stays out of it for this session.
    val verticalModeOn = remember(context) {
        dev.asfakul.yumeiro.FeatureFlags.on(context, dev.asfakul.yumeiro.FeatureFlags.Flag.SHORTS_VERTICAL) &&
            dev.asfakul.yumeiro.FeatureFlags.on(context, dev.asfakul.yumeiro.FeatureFlags.Flag.VERTICAL_MODE)
    }
    var verticalMode by remember { mutableStateOf(false) }
    val swipeEpisodes by dev.asfakul.yumeiro.player.PlayerSettings.swipeEpisodes.collectAsState()
    var verticalLeft by remember { mutableStateOf(false) }
    val portraitVideo = activeVideoFormat?.let { VerticalMode.isPortrait(it.width, it.height, it.rotationDegrees, it.pixelWidthHeightRatio) } == true
    LaunchedEffect(portraitVideo, minimized, isInPipMode, verticalModeOn) {
        if (VerticalMode.autoEnter(verticalModeOn, tvPlayer, isTablet, minimized, isInPipMode, portraitVideo, verticalLeft, verticalMode)) {
            verticalMode = true
            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            isFullscreen = true
            if (dev.asfakul.yumeiro.BuildConfig.DEBUG) android.util.Log.i("YuF12V", "vertical mode on ${activeVideoFormat?.width}x${activeVideoFormat?.height}")
        } else if (verticalMode && activeVideoFormat != null && !portraitVideo) {
            // The next item in the queue is a normal (landscape) video: back to the normal layout.
            verticalMode = false
            resizeMode = PlayerSettings.resizeMode.value
            isFullscreen = false
        }
    }
    LaunchedEffect(isFullscreen) {
        if (!isFullscreen && verticalMode) {
            verticalMode = false
            verticalLeft = true
            resizeMode = PlayerSettings.resizeMode.value
            if (dev.asfakul.yumeiro.BuildConfig.DEBUG) android.util.Log.i("YuF12V", "vertical mode off (left by the user)")
        }
    }

    // Behave like a real player: keep the screen awake while a video plays or is about to resume
    // after buffering, and let it sleep again once paused, ended or closed.
    val hostView = androidx.compose.ui.platform.LocalView.current
    var wantsPlay by remember(lease) { mutableStateOf(exoPlayer.playWhenReady) }
    val keepAwake = dev.asfakul.yumeiro.player.ScreenWake.shouldKeepOn(isPlaying, isBuffering, wantsPlay, isEnded)
    DisposableEffect(hostView, keepAwake) {
        hostView.keepScreenOn = keepAwake
        onDispose { hostView.keepScreenOn = false }
    }

    // Round 13: Settings → Quality and audio → Default player. "Another app" hands the stream to
    // an installed player (VLC, MX Player, mpv) once it is known to load; "Ask" offers both.
    var externalChecked by remember(video.id) { mutableStateOf(false) }
    var askPlayer by remember(video.id) { mutableStateOf(false) }
    val closeNow by rememberUpdatedState(onClose)
    val currentOnProgressUpdateForHandOff by rememberUpdatedState(onProgressUpdate)
    fun handOffExternal(pick: dev.asfakul.yumeiro.player.OpenIn.Pick? = null, appPkg: String? = null) {
        val cfg = exoPlayer.currentMediaItem?.localConfiguration ?: return
        val mime = cfg.mimeType?.takeIf { it.startsWith("video/") || it.startsWith("application/") } ?: "video/*"
        val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
        // F-07: the stream's own headers and subtitles go with it, in the chosen app's extras.
        // r34 item 2: the request is registered under the opened link (video.uri), not the resolved playing URL.
        val req = runCatching { dev.asfakul.yumeiro.player.OpenIn.request(video.uri, cfg.uri.toString(), dev.asfakul.yumeiro.stream.StreamRepository::requestFor) }.getOrNull()
        val headers = dev.asfakul.yumeiro.player.OpenIn.headers(req)
        val subs = (req?.subtitles?.map { dev.asfakul.yumeiro.player.ExternalPlayers.Sub(it.url, it.label) }.orEmpty() +
            cfg.subtitleConfigurations.map { dev.asfakul.yumeiro.player.ExternalPlayers.Sub(it.uri.toString(), it.label ?: it.language ?: tr(R.string.subtitle, "Subtitle")) })
            .distinctBy { it.url }.filter { it.url.startsWith("http") || it.url.startsWith("content:") }
        val selectedLang = exoPlayer.currentTracks.groups.firstOrNull { it.type == androidx.media3.common.C.TRACK_TYPE_TEXT && it.isSelected }?.mediaTrackGroup?.getFormat(0)?.label
        val selected = subs.indexOfFirst { it.name == selectedLang }.takeIf { it >= 0 }
        val pkg = appPkg ?: dev.asfakul.yumeiro.player.VideoPrefs.externalApp.value
        // r36 N3: the default external player may be any installed video app, not only the table ones.
        val savedPlayer = if (pick == null) dev.asfakul.yumeiro.player.ExternalPlayers.saved(context, pkg) else null
        val app = when (pick) {
            is dev.asfakul.yumeiro.player.OpenIn.Pick.App -> pick.app
            dev.asfakul.yumeiro.player.OpenIn.Pick.Chooser -> null
            null -> savedPlayer?.app
        }
        // r72 item 46: a player picked for Live TV is asked for by its package even when the list missed it; if it is
        // gone, the launch fails and Android's chooser opens instead (below).
        val otherPkg = savedPlayer?.takeIf { it.app == null }?.pkg ?: appPkg?.takeIf { savedPlayer == null && pick == null && it.isNotBlank() }
        val extras = dev.asfakul.yumeiro.player.ExternalPlayers.extras(app, video.title, pos, headers, subs, selected)
        // r34 item 2: a downloaded file goes out as a content:// link (file:// is refused by other apps since Android 7).
        val i = dev.asfakul.yumeiro.player.ExternalPlayers.toIntent(app, dev.asfakul.yumeiro.player.OpenIn.shareable(context, cfg.uri), mime, extras, otherPkg)
        val id = video.id
        val report = currentOnProgressUpdateForHandOff
        val onBack: (dev.asfakul.yumeiro.player.ExternalPlayers.Watched) -> Unit = { w -> if (w.durationMs > 0) report(id, w.positionMs, w.durationMs) }
        var ok = dev.asfakul.yumeiro.player.ExternalPlayerHost.launch(context, i, if (app == null && otherPkg == null) tr(R.string.play_with, "Play with") else null, onBack)
        if (!ok && otherPkg != null) ok = dev.asfakul.yumeiro.player.ExternalPlayerHost.launch(context, i.setPackage(null), tr(R.string.play_with, "Play with"), onBack)
        // VLC renamed its player activity once; fall back to the package without a component.
        if (!ok && app != null) ok = dev.asfakul.yumeiro.player.ExternalPlayerHost.launch(context, i.setComponent(null), null, onBack)
        if (!ok) { showToast(tr(R.string.no_other_video_player_is_installed, "No other video player is installed")); return }
        if (headers.isNotEmpty() && (otherPkg != null || !dev.asfakul.yumeiro.player.ExternalPlayers.passesHeaders(app))) showToast(tr(R.string.cant_receive_this_links_headers_it, "%1\$s can't receive this link's headers; it may not play there", app?.label ?: savedPlayer?.label ?: "That app"))
        exoPlayer.pause()
        closeNow()
    }

    // R28-05: a single network link (Telegram with an account, a shared link) has no other source to fail over to.
    // Before, it waited forever on "Reading video details…" while VLC played the same link. Now the player type
    // rotates: reopen, software decoder (Auto), then another installed player, then a clear error.
    // r59 (FINAL-49): the network-link start rotation effects sit in their own composable lambda, outside VideoPlayerModalContent's register budget.
    val networkStartEffects: @Composable () -> Unit = {
    if (onFatalError == null && isNetworkStream) LaunchedEffect(video.id) {
        val done = mutableListOf<dev.asfakul.yumeiro.player.StartRotation.Step>()
        while (true) {
            val loop = dev.asfakul.yumeiro.stream.isLoopbackUrl(StreamRepository.requestFor(video.uri)?.url ?: video.uri)
            val watch = dev.asfakul.yumeiro.player.StartWatch.forStream(loop)
            var started = false
            while (true) {
                delay(1_000L)
                val v = watch.tick(
                    firstFrame = dev.asfakul.yumeiro.player.PlaybackDiagnostics.state.value.firstFrame,
                    failed = playerError != null,
                    counting = exoPlayer.playWhenReady && !resolving,
                    bufferedMs = dev.asfakul.yumeiro.player.StartWatch.progress(exoPlayer.totalBufferedDuration, dev.asfakul.yumeiro.stream.local.LocalStreamServer.served.get(), loop),
                )
                if (v == dev.asfakul.yumeiro.player.StartWatch.Verdict.STARTED) { started = true; break }
                if (v == dev.asfakul.yumeiro.player.StartWatch.Verdict.GIVE_UP) break
            }
            if (started) return@LaunchedEffect
            val step = dev.asfakul.yumeiro.player.StartRotation.next(
                done,
                autoDecoder = dev.asfakul.yumeiro.player.VideoPrefs.decoder.value == dev.asfakul.yumeiro.player.VideoPrefs.Decoder.AUTO,
                softwareAlready = dev.asfakul.yumeiro.stream.DecoderAuto.softwareFirst,
                externalPlayerInstalled = dev.asfakul.yumeiro.player.ExternalPlayers.installed(context).isNotEmpty(),
            )
            done += step
            android.util.Log.i("VideoPlayer", "R28-05 no picture in ${watch.waitedMs} ms → $step")
            val pos = exoPlayer.currentPosition.coerceAtLeast(video.playbackPositionMs)
            when (step) {
                dev.asfakul.yumeiro.player.StartRotation.Step.REOPEN -> {
                    showToast(tr(R.string.still_loading_reopening_the_video, "Still loading — reopening the video"))
                    startResolved(StreamRepository.requestFor(video.uri) ?: originalRequest, pos)
                }
                dev.asfakul.yumeiro.player.StartRotation.Step.SOFTWARE_DECODER -> {
                    dev.asfakul.yumeiro.stream.DecoderAuto.switchToSoftware()
                    showToast(dev.asfakul.yumeiro.player.PlaybackRecovery.AUTO_SOFTWARE)
                    if (pos > 0L) exoPlayer.seekTo(pos)
                    exoPlayer.prepare(); exoPlayer.playWhenReady = true
                }
                dev.asfakul.yumeiro.player.StartRotation.Step.OTHER_PLAYER -> {
                    showErrorCard(
                        tr(R.string.this_video_is_slow_to_start, "This video is slow to start here"),
                        tr(R.string.yumeiros_player_got_no_picture_another, "YumePlus's player got no picture. Another player on this phone may open it."),
                        canRetry = true, action = tr(R.string.play_in_another_app, "Play in another app") to { handOffExternal() },
                    )
                    return@LaunchedEffect
                }
                dev.asfakul.yumeiro.player.StartRotation.Step.GIVE_UP -> {
                    showErrorCard(tr(R.string.couldnt_start_this_video, "Couldn't start this video"), tr(R.string.no_picture_arrived_check_your_connection, "No picture arrived. Check your connection and retry."), canRetry = true)
                    return@LaunchedEffect
                }
            }
        }
    }
    // r41 item 58: a single network link (a website's video, a pasted link) that played, then froze on one frame with
    // the buffer not growing. It had no watch after its first frame; now: other headers, a fresh link from its page,
    // a rebuilt player, then the error card. Each step is logged ("r41-58").
    if (onFatalError == null && isNetworkStream) LaunchedEffect(video.id) {
        val watch = dev.asfakul.yumeiro.player.StallWatch(stuckMs = dev.asfakul.yumeiro.player.SingleStallLadder.STUCK_MS)
        val done = mutableListOf<dev.asfakul.yumeiro.player.SingleStallLadder.Step>()
        var playedS = 0
        while (true) {
            delay(1_000L)
            if (exoPlayer.isPlaying) { if (++playedS >= dev.asfakul.yumeiro.player.SingleStallLadder.RECOVERED_AFTER_S) done.clear() } else playedS = 0
            val dead = watch.tick(
                buffering = exoPlayer.playbackState == Player.STATE_BUFFERING && exoPlayer.playWhenReady && !resolving && !waitingForNetwork && playerError == null,
                firstFrame = dev.asfakul.yumeiro.player.PlaybackDiagnostics.state.value.firstFrame,
                online = dev.asfakul.yumeiro.network.Connectivity.online.value,
                bufferedPositionMs = exoPlayer.bufferedPosition,
            )
            if (!dead) continue
            playedS = 0
            val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
            val current = StreamRepository.requestFor(video.uri) ?: originalRequest
            dev.asfakul.yumeiro.online.AccessLadder.hint(current.url, current.pageUrl ?: originalRequest.pageUrl)
            val variant = if (done.count { it == dev.asfakul.yumeiro.player.SingleStallLadder.Step.HEADERS } < dev.asfakul.yumeiro.player.SingleStallLadder.MAX_HEADER_TRIES)
                dev.asfakul.yumeiro.online.AccessLadder.next(current) else null
            val page = current.pageUrl ?: originalRequest.pageUrl
            val step = dev.asfakul.yumeiro.player.SingleStallLadder.next(done, headerVariant = variant != null, refreshable = page != null)
            done += step
            android.util.Log.w("VideoPlayer", "r41-58 single link stalled at $pos ms → $step${variant?.let { " (${it.step})" }.orEmpty()}")
            when (step) {
                dev.asfakul.yumeiro.player.SingleStallLadder.Step.HEADERS -> {
                    val v = variant ?: continue
                    ladderStep = v.step
                    startResolved(v.request, pos)
                }
                dev.asfakul.yumeiro.player.SingleStallLadder.Step.FRESH_LINK -> {
                    showToast(tr(R.string.the_video_stopped_getting_a_fresh, "The video stopped — getting a fresh link"))
                    resolveAndPlay(current.copy(url = page ?: current.url, format = StreamFormat.AUTO), pos, thorough = true)
                }
                dev.asfakul.yumeiro.player.SingleStallLadder.Step.REOPEN -> {
                    exoPlayer.stop(); exoPlayer.seekTo(pos); exoPlayer.prepare(); exoPlayer.playWhenReady = true
                }
                dev.asfakul.yumeiro.player.SingleStallLadder.Step.GIVE_UP -> {
                    showErrorCard(
                        tr(R.string.the_video_stopped_loading, "The video stopped loading"),
                        tr(R.string.the_site_stopped_sending_this_video, "The site stopped sending this video. Retry, or play it in another app."),
                        canRetry = true, action = tr(R.string.play_in_another_app, "Play in another app") to { handOffExternal() },
                    )
                    return@LaunchedEffect
                }
            }
        }
    }
    }
    networkStartEffects()
    // r34 item 2: Open in… (More menu). One sheet in the app's modal style; only installed players are listed.
    if (chrome.showTogether) dev.asfakul.yumeiro.ui.screens.watch.WatchTogetherSheet(onDismiss = { chrome.showTogether = false })
    if (chrome.showOpenIn) {
        val installedPlayers = remember { dev.asfakul.yumeiro.player.ExternalPlayers.installed(context) }
        val openReq = remember(video.uri) { dev.asfakul.yumeiro.player.OpenIn.request(video.uri, exoPlayer.currentMediaItem?.localConfiguration?.uri?.toString() ?: video.uri, dev.asfakul.yumeiro.stream.StreamRepository::requestFor) }
        val webUrl = remember(openReq) { dev.asfakul.yumeiro.player.OpenIn.browserUrl(video.uri, openReq) }
        dev.asfakul.yumeiro.ui.components.YuMenu(expanded = true, onDismissRequest = { chrome.showOpenIn = false }, title = tr(R.string.oi_open_in, "Open in…"), modifier = Modifier.testTag("open_in_sheet")) {
            installedPlayers.forEach { a ->
                dev.asfakul.yumeiro.ui.components.YuMenuItem(text = { Text(a.label) }, leadingIcon = { Icon(Icons.Default.PlayCircle, null) },
                    onClick = { chrome.showOpenIn = false; handOffExternal(dev.asfakul.yumeiro.player.OpenIn.Pick.App(a)) }, modifier = Modifier.testTag("open_in_${a.name.lowercase()}"))
            }
            dev.asfakul.yumeiro.ui.components.YuMenuItem(text = { Text(tr(R.string.another_app, "Another app")) }, leadingIcon = { Icon(Icons.Default.Apps, null) },
                onClick = { chrome.showOpenIn = false; handOffExternal(dev.asfakul.yumeiro.player.OpenIn.Pick.Chooser) }, modifier = Modifier.testTag("open_in_chooser"))
            if (webUrl != null) dev.asfakul.yumeiro.ui.components.YuMenuItem(text = { Text(tr(R.string.open_in_browser, "Open in browser")) }, leadingIcon = { Icon(Icons.Default.OpenInBrowser, null) },
                onClick = {
                    chrome.showOpenIn = false
                    val ok = runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(webUrl)).addCategory(Intent.CATEGORY_BROWSABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
                    if (ok) exoPlayer.pause() else showToast(tr(R.string.no_app_can_open_this_link, "No app can open this link"))
                }, modifier = Modifier.testTag("open_in_browser"))
            if (webUrl != null) dev.asfakul.yumeiro.ui.components.YuMenuItem(text = { Text(tr(R.string.copy_link, "Copy link")) }, leadingIcon = { Icon(Icons.Default.ContentCopy, null) },
                onClick = {
                    chrome.showOpenIn = false
                    runCatching { (context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText(video.title, webUrl)) }
                    showToast(tr(R.string.link_copied, "Link copied"))
                }, modifier = Modifier.testTag("open_in_copy"))
        }
    }

    if (askPlayer) dev.asfakul.yumeiro.ui.components.TsukiDialog(
        onDismissRequest = { askPlayer = false; exoPlayer.play() },
        title = { Text(stringResource(R.string.play_with)) },
        text = { Text(stringResource(R.string.watch_in_yumeiro_or_open_this)) },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { askPlayer = false; exoPlayer.play() }, modifier = Modifier.testTag("ask_player_yumeiro")) { Text(stringResource(R.string.app_name)) } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = { askPlayer = false; handOffExternal() }, modifier = Modifier.testTag("ask_player_external")) { Text(stringResource(R.string.another_app)) } },
    )

    val ageNoticeKey = when {
        video.id.startsWith("online:") -> video.id.substringBeforeLast(':')
        video.id.startsWith("download:") -> video.id
        else -> null
    }
    var subtitleInUpperArea by remember(lease) { mutableStateOf(false) }

    // ExoPlayer listener lifecycle
    val currentOnProgressUpdate by rememberUpdatedState(onProgressUpdate)
    DisposableEffect(lease) {
        // r65: this effect's own lease (after an engine switch `lease` already names the new one).
        val held = lease
        dev.asfakul.yumeiro.player.PlaybackDiagnostics.reset(video.uri, video.sizeBytes)
        dev.asfakul.yumeiro.player.StartTimeline.mark("player view")
        // BUG-1 (D3): the lease's numbers (frozen once the player moves on); ResumeRules skips a
        // player that has not loaded.
        fun saveResumePoint() {
            if (exoPlayer.currentTimeline.isEmpty) return
            currentOnProgressUpdate(video.id, held.positionMs, held.durationMs)
        }
        val listener = object : Player.Listener {
            override fun onCues(cueGroup: CueGroup) {
                if (ageNoticeKey != null) subtitleInUpperArea = cueGroup.cues.any(::cueInUpperArea)
            }

            override fun onRenderedFirstFrame() {
                dev.asfakul.yumeiro.player.StartTimeline.mark("first frame")
                // H-3: a frame after a recovered error (Auto switched decoder, a retry worked) means that error is over.
                dev.asfakul.yumeiro.player.PlaybackDiagnostics.update { it.copy(firstFrame = true, error = null) }
                if (isNetworkStream) dev.asfakul.yumeiro.online.OnlineSession.firstFrame(context, video.id) // R28-26
            }

            override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
                dev.asfakul.yumeiro.player.PlaybackDiagnostics.update { it.copy(width = videoSize.width, height = videoSize.height) }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    dev.asfakul.yumeiro.player.StartTimeline.mark("player ready")
                    holdSpeed.ready()?.let { changeSpeed(it) }
                }
                dev.asfakul.yumeiro.player.PlaybackDiagnostics.update {
                    it.copy(state = when (playbackState) { Player.STATE_BUFFERING -> "BUFFERING"; Player.STATE_READY -> "READY"; Player.STATE_ENDED -> "ENDED"; else -> "IDLE" },
                        positionMs = exoPlayer.currentPosition)
                }
                isBuffering = playbackState == Player.STATE_BUFFERING
                isEnded = playbackState == Player.STATE_ENDED
                if (isEnded) {
                    currentPositionMs = durationMs
                    currentOnProgressUpdate(video.id, durationMs, durationMs)
                }
                if (playbackState == Player.STATE_READY && !externalChecked) {
                    externalChecked = true
                    // r72 item 46: Live TV channels follow "Play Live TV in"; everything else the Default player.
                    val lp = dev.asfakul.yumeiro.player.LivePlayer
                    when (val c = lp.decide(lp.isLive(video.id), dev.asfakul.yumeiro.player.VideoPrefs.livePlayer.value, dev.asfakul.yumeiro.player.VideoPrefs.defaultPlayer.value)) {
                        is dev.asfakul.yumeiro.player.LivePlayer.Choice.Other -> handOffExternal(appPkg = c.pkg)
                        dev.asfakul.yumeiro.player.LivePlayer.Choice.Ask -> { exoPlayer.pause(); askPlayer = true }
                        dev.asfakul.yumeiro.player.LivePlayer.Choice.Yumeiro -> Unit
                    }
                }
                if (playbackState == Player.STATE_READY) {
                    // The header variant that got past the refusal is remembered for this host.
                    ladderStep?.let { dev.asfakul.yumeiro.online.AccessLadder.learn(video.uri, it) }
                    ladderStep = null
                    clearErrorCard()
                    // SEEK-1: the one quick retry and the link refreshes are per bad spell, not per video: a blip an
                    // hour later used to go straight to the next source.
                    held.schedule("stable", PlaybackRecovery.STABLE_RESET_MS) { recovery.onStablePlayback(); onlineQuickRetries = 0; refreshAttempts = 0 }
                    if (exoPlayer.duration > 0) {
                        durationMs = exoPlayer.duration
                    }
                    if (!repairing) queuedSeekMs?.let { q -> queuedSeekMs = null; seekPlayer(q) }
                    // R29: a device file the player can't seek in gets its index right away, before the first jump.
                    if (!isNetworkStream && seekReady() == false) startSeekRepair()
                }
            }

            // The duration is known as soon as the media is parsed, well before READY: the bar
            // shows the real length instead of a placeholder while the first frames buffer.
            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
                if (exoPlayer.duration > 0) durationMs = exoPlayer.duration
                // R29: a jump held while the timeline was a placeholder lands as soon as it turns seekable.
                if (!repairing && seekReady() == true) queuedSeekMs?.let { q -> queuedSeekMs = null; seekPlayer(q) }
                val nowLive = exoPlayer.isCurrentMediaItemLive
                if (nowLive && !isLiveStream) changeSpeed(1f, permanent = true)
                isLiveStream = nowLive
                dev.asfakul.yumeiro.player.PlaybackDiagnostics.update {
                    it.copy(durationMs = exoPlayer.duration.takeIf { d -> d > 0 && d != C.TIME_UNSET } ?: it.durationMs, live = exoPlayer.isCurrentMediaItemLive)
                }
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                if (playing && isNetworkStream && exoPlayer.playbackState == androidx.media3.common.Player.STATE_READY) {
                    dev.asfakul.yumeiro.online.OnlineSession.firstFrame(context, video.id)
                }
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                wantsPlay = playWhenReady
                // BUG-1 (D3): save on pause, not only every 5 s while playing.
                if (!playWhenReady) saveResumePoint()
            }

            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
                // BUG-1 (D3): a seek is saved at once; "seek, then the process dies" kept the old spot.
                if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                    saveResumePoint()
                    // SEEK-1: a seek to a new spot gets its own recovery count; a reopen at the same spot keeps it.
                    val now = System.currentTimeMillis()
                    val same = lastSeekTargetMs?.let { kotlin.math.abs(newPosition.positionMs - it) <= 1_500L } == true &&
                        now - lastSeekAt <= dev.asfakul.yumeiro.player.SeekRecovery.WINDOW_MS
                    if (!same) seekReopens = 0
                    lastSeekTargetMs = newPosition.positionMs; lastSeekAt = now
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                updateTracksList(tracks)
                pendingTextLabel?.let { want ->
                    val gi = tracks.groups.indexOfFirst { g -> g.type == C.TRACK_TYPE_TEXT && (0 until g.length).any { g.getTrackFormat(it).label == want } }
                    if (gi >= 0) {
                        pendingTextLabel = null
                        val g = tracks.groups[gi]
                        val ti = (0 until g.length).first { g.getTrackFormat(it).label == want }
                        if (!g.isTrackSelected(ti)) exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters.buildUpon()
                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                            .setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, ti))
                            .build()
                        autoPickedText = true
                    }
                }
                dev.asfakul.yumeiro.player.PlaybackDiagnostics.update { dev.asfakul.yumeiro.player.PlaybackFacts.fromTracks(it, tracks) }
                // Captions on by default: make sure one is actually shown.
                if (!isSubtitlesDisabled && !autoPickedText && tracks.groups.any { it.type == C.TRACK_TYPE_TEXT }) {
                    autoPickedText = true
                    if (offlineSubs || tracks.groups.none { it.type == C.TRACK_TYPE_TEXT && it.isSelected }) pickBestTextTrack(tracks)
                }
                // The new audio track is playing: no need to switch back.
                if (audioSwitchRevert != null && exoPlayer.playbackState == Player.STATE_READY) { audioSwitchRevert = null; audioSwitchJob?.cancel() }
                qualityList = qualityOptions(tracks)
                // Override removed (new stream, or the health monitor went back to Auto).
                if (exoPlayer.trackSelectionParameters.overrides.values.none { it.type == C.TRACK_TYPE_VIDEO }) selectedQuality = null
            }

            override fun onPlayerError(error: PlaybackException) {
                dev.asfakul.yumeiro.player.PlaybackDiagnostics.update { it.copy(error = "${error.errorCodeName}: ${error.cause?.message ?: error.message}") }
                // The audio track the user just picked broke playback: go back to the one that worked.
                audioSwitchRevert?.let { revert -> audioSwitchRevert = null; audioSwitchJob?.cancel(); revert(); return }
                recoverFrom(error)
            }
        }
        held.addListener(listener)
        healthMonitor.attach(held)

        VideoSessionBridge.player = exoPlayer
        onDispose {
            held.removeListener(listener)
            if (!held.revoked && (holdSpeed.active || holdSpeed.pending != null)) {
                holdSpeed.end()
                holdSpeed.ready()
                exoPlayer.playbackParameters = PlaybackParameters(if (exoPlayer.isCurrentMediaItemLive) 1f else currentSpeed)
            }
            healthMonitor.detach(held)
            held.cancel("retry")
            held.cancel("stable")
            if (VideoSessionBridge.player === exoPlayer) VideoSessionBridge.player = null
            context.stopService(Intent(context, VideoPlaybackService::class.java))
            // The lease's own numbers: if the player already moved on to the next video, these
            // are this video's last position and length (frozen at the handover).
            val finalPos = held.positionMs
            val finalDur = held.durationMs
            currentOnProgressUpdate(video.id, finalPos, finalDur)
            dev.asfakul.yumeiro.player.PlaybackSession.detach(held)
        }
    }

    // Background play (media notification) and picture-in-picture
    // r59 (FINAL-49): background play, picture-in-picture, heat and black-frame effects sit in their own composable lambda, outside VideoPlayerModalContent's register budget.
    val lifecycleEffects: @Composable () -> Unit = {
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentBackgroundPlay by rememberUpdatedState(backgroundPlayEnabled)
    // Media session + notification for background play. Android 12+ forbids promoting a
    // service to foreground once the app is already in the background, so the session is
    // connected while the player is visible (as soon as playback starts) and kept until the
    // player closes or background play is turned off in Settings.
    DisposableEffect(lease, backgroundPlayEnabled) {
        // r65: this effect's own lease (after an engine switch `lease` already names the new one).
        val held = lease
        var controllerFuture: ListenableFuture<MediaController>? = null
        val connect = {
            if (controllerFuture == null && android.os.Build.FINGERPRINT != "robolectric") {
                controllerFuture = runCatching {
                    val token = SessionToken(context, ComponentName(context, VideoPlaybackService::class.java))
                    MediaController.Builder(context, token).buildAsync()
                }.getOrNull()
            }
        }
        val sessionListener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying && backgroundPlayEnabled) connect()
            }
        }
        if (backgroundPlayEnabled) {
            if (exoPlayer.isPlaying || exoPlayer.playWhenReady) connect()
            held.addListener(sessionListener)
        }
        onDispose {
            held.removeListener(sessionListener)
            controllerFuture?.let { runCatching { MediaController.releaseFuture(it) } }
            controllerFuture = null
            runCatching { context.stopService(Intent(context, VideoPlaybackService::class.java)) }
        }
    }

    DisposableEffect(lifecycleOwner, lease) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                // Save the position now: after ON_STOP the system may kill the process at any time
                // (low memory, force-stop, battery saver) and the 5 s tick would lose the last seconds.
                val pos = exoPlayer.currentPosition
                if (pos > 0L && !exoPlayer.currentTimeline.isEmpty) currentOnProgressUpdate(video.id, pos, exoPlayer.duration.takeIf { it > 0L } ?: durationMs)
                // r52 PIP-CLOSE-1: read PiP from Android and the listener's own flag, not the composed state, which is not
                // updated while the app is off screen.
                val inPip = (activity?.let { Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && it.isInPictureInPictureMode } == true) ||
                    PipController.inPip.value
                // Background play disabled: pause when the app leaves the screen (unless in PiP).
                if (!inPip && exoPlayer.isPlaying && !currentBackgroundPlay) {
                    exoPlayer.pause()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    // r52 PIP-CLOSE-1 (owner report): closing the PiP window (its X, or dragging it away) stops the activity while it is
    // still in PiP, so the ON_STOP check above lets it play, and leaving PiP afterwards never paused it: the video went
    // on playing in the background with Background play off until Yumeiro was swiped from Recents. Leaving PiP while
    // the activity is no longer started means the window was closed, not expanded; with Background play off, pause.
    DisposableEffect(activity, lease) {
        val compActivity = activity as? ComponentActivity
        val closedPip = Consumer<PictureInPictureModeChangedInfo> { info ->
            if (info.isInPictureInPictureMode) return@Consumer
            val shown = compActivity?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.STARTED) == true
            if (!shown && exoPlayer.isPlaying && !currentBackgroundPlay) {
                val pos = exoPlayer.currentPosition
                if (pos > 0L && !exoPlayer.currentTimeline.isEmpty) currentOnProgressUpdate(video.id, pos, exoPlayer.duration.takeIf { it > 0L } ?: durationMs)
                exoPlayer.pause()
                android.util.Log.i("YuPip", "PiP closed while off screen: paused (background play off)")
            }
        }
        compActivity?.addOnPictureInPictureModeChangedListener(closedPip)
        onDispose { compActivity?.removeOnPictureInPictureModeChangedListener(closedPip) }
    }

    // PiP: auto-enter on Home (Android 12+ natively, older via onUserLeaveHint) + remote actions
    val pipSupported = remember { PipController.isSupported(context) }
    LaunchedEffect(isPlaying, autoPipEnabled, activeVideoFormat, pipSupported) {
        val act = activity ?: return@LaunchedEffect
        if (!pipSupported || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return@LaunchedEffect
        val w = activeVideoFormat?.width?.takeIf { it > 0 } ?: video.width
        val h = activeVideoFormat?.height?.takeIf { it > 0 } ?: video.height
        runCatching { act.setPictureInPictureParams(PipController.params(context, w, h, isPlaying, autoPipEnabled && isPlaying)) }
        PipController.onUserLeaveHint = if (autoPipEnabled && isPlaying && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            { isControlsVisible = false; PipController.enter(act, w, h, true) }
        } else null
    }
    DisposableEffect(lease) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                when (intent?.getIntExtra(PipController.EXTRA_CONTROL, 0)) {
                    PipController.CONTROL_PLAY_PAUSE -> if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                    PipController.CONTROL_REWIND -> seekPlayer((exoPlayer.currentPosition - SEEK_STEP_MS).coerceAtLeast(0L))
                    PipController.CONTROL_FORWARD -> seekPlayer(
                        dev.asfakul.yumeiro.player.SeekMath.forward(exoPlayer.currentPosition, SEEK_STEP_MS, dev.asfakul.yumeiro.player.SeekMath.known(exoPlayer.duration, durationMs)),
                    )
                }
            }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(PipController.ACTION_PIP_CONTROL), ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
            PipController.onUserLeaveHint = null
            if (pipSupported && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatching { activity?.setPictureInPictureParams(PipController.params(context, 16, 9, false, false)) }
            }
        }
    }

    // Round 2 (heat): the phone got hot during playback, so drop the Anime4K GPU pass (the
    // picture stays at its engine level); it comes back when the phone cools down.
    val heat by dev.asfakul.yumeiro.player.HeatGuard.level.collectAsState()
    var heatTouched by remember(lease) { mutableStateOf(false) }
    LaunchedEffect(lease, heat) {
        val gpuWanted = dev.asfakul.yumeiro.player.VideoPrefs.anime4k.value || engineHeight != null
        if (!gpuWanted) return@LaunchedEffect
        if (heat == dev.asfakul.yumeiro.player.HeatGuard.Level.HOT || heatTouched) {
            heatTouched = true
            applyEngineLevel(exoPlayer, engineHeight, upscale = false)
        }
    }

    // Black-screen guard: audio playing but no new video frames → flush the decoder, then fail over.
    val blackWatch = remember(lease) { dev.asfakul.yumeiro.player.BlackFrameWatchdog() }
    LaunchedEffect(lease, isPlaying) {
        if (!isPlaying) return@LaunchedEffect
        while (true) {
            delay(1_000L)
            val counters = (exoPlayer as? ExoPlayer)?.videoDecoderCounters
            counters?.ensureUpdated()
            val action = blackWatch.observe(
                positionMs = exoPlayer.currentPosition,
                renderedFrames = counters?.renderedOutputBufferCount?.toLong() ?: -1L,
                hasVideo = (exoPlayer as? ExoPlayer)?.videoFormat != null && counters != null,
                playing = exoPlayer.isPlaying,
            )
            when (action) {
                dev.asfakul.yumeiro.player.BlackFrameWatchdog.Action.NUDGE -> {
                    android.util.Log.i("VideoPlayer", "No video frames while playing: flushing decoder")
                    // r39 item 44: a seek to the very same position can be skipped without a flush; move a little.
                    exoPlayer.seekTo(dev.asfakul.yumeiro.player.FrozenClockWatch.nudgeTarget(exoPlayer.currentPosition))
                }
                dev.asfakul.yumeiro.player.BlackFrameWatchdog.Action.FAIL -> {
                    android.util.Log.w("VideoPlayer", "Video stayed black: trying another source")
                    val pos = exoPlayer.currentPosition
                    if (onFatalError?.invoke(pos) != true) {
                        recoverFrom(PlaybackException("The picture stopped (black screen)", null, PlaybackException.ERROR_CODE_DECODING_FAILED))
                    }
                }
                dev.asfakul.yumeiro.player.BlackFrameWatchdog.Action.NONE -> Unit
            }
        }
    }
    }
    lifecycleEffects()

    // r39 item 44: the frozen frame with no error (clock stopped while the player wants to play and has data):
    // nudge, then reopen this source (a plain link with its next header variant), then the next source. Silent
    // until every step failed; each step is logged.
    LaunchedEffect(video.id) {
        val watch = dev.asfakul.yumeiro.player.FrozenClockWatch()
        while (true) {
            delay(1_000L)
            val state = exoPlayer.playbackState
            val action = watch.tick(
                wantsToPlay = exoPlayer.playWhenReady && !resolving && !waitingForNetwork && playerError == null && !isUserSeeking,
                ready = state == Player.STATE_READY,
                buffering = state == Player.STATE_BUFFERING,
                positionMs = exoPlayer.currentPosition,
                bufferedAheadMs = exoPlayer.bufferedPosition - exoPlayer.currentPosition,
            )
            val pos = exoPlayer.currentPosition
            when (action) {
                dev.asfakul.yumeiro.player.FrozenClockWatch.Action.NONE -> Unit
                dev.asfakul.yumeiro.player.FrozenClockWatch.Action.NUDGE -> {
                    android.util.Log.i("VideoPlayer", "r39-44 frozen clock at $pos ms: nudge seek")
                    exoPlayer.seekTo(dev.asfakul.yumeiro.player.FrozenClockWatch.nudgeTarget(pos))
                }
                dev.asfakul.yumeiro.player.FrozenClockWatch.Action.RETRY -> {
                    val variant = if (isNetworkStream && onFatalError == null) {
                        dev.asfakul.yumeiro.online.AccessLadder.hint(originalRequest.url, originalRequest.pageUrl)
                        dev.asfakul.yumeiro.online.AccessLadder.next(originalRequest)
                    } else null
                    android.util.Log.i("VideoPlayer", "r39-44 frozen clock at $pos ms: reopen${variant?.let { " with ${it.step}" }.orEmpty()}")
                    if (variant != null) { ladderStep = variant.step; startResolved(variant.request, pos) }
                    // prepare() alone does nothing on a prepared player: stop first so the renderers are rebuilt.
                    else { exoPlayer.stop(); exoPlayer.seekTo(pos); exoPlayer.prepare(); exoPlayer.playWhenReady = true }
                }
                dev.asfakul.yumeiro.player.FrozenClockWatch.Action.ROTATE -> {
                    android.util.Log.w("VideoPlayer", "r39-44 frozen clock at $pos ms: next source")
                    if (onFatalError?.invoke(pos) == true) return@LaunchedEffect
                    showErrorCard(
                        tr(R.string.couldnt_start_this_video, "Couldn't start this video"),
                        tr(R.string.the_picture_stopped_and_every_fix, "The picture stopped and nothing YumePlus tried brought it back. Try again or pick another source."),
                    )
                    return@LaunchedEffect
                }
            }
        }
    }

    // 22-Dec item 10: a new video starts with nothing loaded (not the last one's bar).
    LaunchedEffect(video.id) { dev.asfakul.yumeiro.player.SeekBuffer.clear() }
    // Progress updates ticker. r53 item 11: keyed on the lease too, so it reads the player that plays now (another
    // video can get a new ExoPlayer from PlaybackSession; the old block kept reading the released one).
    // r74 (GroupV api36: "Player is accessed on the wrong thread" from this ticker): ExoPlayer is main-thread only, so the
    // ticker pins itself to the main thread whatever dispatcher runs the effect.
    LaunchedEffect(isPlaying, isUserSeeking, lease) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) {
        var ticks = 0
        while (true) {
            // Duration also while paused/buffering (it used to wait for the first playing tick).
            if (exoPlayer.duration > 0 && exoPlayer.duration != durationMs) durationMs = exoPlayer.duration
            // 22-Dec item 10: the loaded part of the video for the seek bar's light bar (it also grows while paused).
            dev.asfakul.yumeiro.player.SeekBuffer.set(
                dev.asfakul.yumeiro.player.SeekBuffer.fraction(exoPlayer.bufferedPosition, exoPlayer.duration, !isNetworkStream && dev.asfakul.yumeiro.player.SeekRepair.isLocal(video.uri)),
            )
            if (isPlaying && !isUserSeeking) {
                val now = System.currentTimeMillis()
                val pos = exoPlayer.currentPosition
                currentPositionMs = dev.asfakul.yumeiro.player.SeekMath.displayed(pos, pendingSeekMs, pendingSeekAt, now)
                if (dev.asfakul.yumeiro.player.SeekMath.settled(pos, pendingSeekMs, pendingSeekAt, now)) pendingSeekMs = null
                if (exoPlayer.duration > 0) {
                    durationMs = exoPlayer.duration
                }
                // Persist resume position every ~5 s instead of every tick: saving on every
                // tick recomposed the whole app (video lists) four times a second.
                if (++ticks % 20 == 0) {
                    currentOnProgressUpdate(video.id, currentPositionMs, durationMs)
                }
            }
            // 250 ms (was 500 ms): the thumb moved in visible half-second steps. Round 2: only
            // while the seek bar is on screen; 1 s when hidden, slower again when the phone is warm.
            delay(dev.asfakul.yumeiro.player.HeatGuard.interval(if (isControlsVisible) 250L else 1_000L))
        }
    } }

    // Auto-hide controls timer (3.5 seconds)
    val isAnyDialogOpen = chrome.showSleepSheet || chrome.showOpenIn || chrome.showTogether || chrome.showEnhanceSheet || chrome.showQualityDialog || chrome.showSpeedDialog || chrome.showAspectRatioDialog || chrome.showAudioTrackDialog || chrome.showSubtitleDialog || chrome.showSubtitleStyleDialog || chrome.showVideoInfoDialog || playerError != null
    // Remote / keyboard (TV, Fire TV, Bluetooth keyboards): every key press keeps the controls up
    // a little longer, so walking along the buttons never races the auto-hide.
    val tvLayout = dev.asfakul.yumeiro.ui.tv.LocalTvMode.current
    val inputModeManager = androidx.compose.ui.platform.LocalInputModeManager.current
    val keyDriven = tvLayout || inputModeManager.inputMode == androidx.compose.ui.input.InputMode.Keyboard
    var keyTick by remember { mutableIntStateOf(0) }
    // r53 item 11: never hide the controls under a finger that is dragging the seek bar. Hiding them removed the
    // slider mid-drag, its onValueChangeFinished never ran, isUserSeeking stayed true and the progress ticker stopped
    // for the rest of the video (owner: "timer stuck at 00:03 while the video is at 18:24").
    LaunchedEffect(isControlsVisible, isPlaying, isAnyDialogOpen, isScreenLocked, keyTick, isUserSeeking) {
        if (dev.asfakul.yumeiro.player.SeekBarSync.mayAutoHide(isControlsVisible, isPlaying, isAnyDialogOpen, isScreenLocked, isUserSeeking)) {
            delay(if (keyDriven) 5000L else 3500L)
            isControlsVisible = false
        }
    }
    // r53 item 11: if the seek bar leaves the screen anyway during a drag (lock, PiP, docked ↔ full screen, a dialog),
    // the drag is over: release it so the bar follows the video again.
    LaunchedEffect(isControlsVisible, isScreenLocked, hideChrome) {
        if (dev.asfakul.yumeiro.player.SeekBarSync.dragLost(isUserSeeking, isControlsVisible && !hideChrome, isScreenLocked)) isUserSeeking = false
    }

    // Video finished: keep the controls visible and count down to the next video of the queue.
    val currentOnNextVideo by rememberUpdatedState(onNextVideo)
    LaunchedEffect(isEnded) { if (isEnded) { isControlsVisible = true; showResumePill = false; ResumeNotice.dismiss(resumeKey) } }
    val marks by dev.asfakul.yumeiro.player.SeekMarks.marks.collectAsState()
    val plus = remember(context) { context.getSharedPreferences("plus_media", 0) }
    val preview = video.id.startsWith("online:") && plus.getBoolean("next", true)
    val seconds = plus.getInt("seconds", 10).coerceIn(5, 60)
    val remaining = durationMs - currentPositionMs
    val nearEnd = preview && !hideChrome && !isScreenLocked && !isUserSeeking && durationMs > 1000L && (remaining in 0L..seconds * 1000L ||
        marks.any { it.kind == dev.asfakul.yumeiro.player.SeekMarks.Kind.OUTRO &&
            currentPositionMs in it.startMs until it.endMs })
    val counting = (isEnded && (!video.id.startsWith("online:") || preview)) || nearEnd
    LaunchedEffect(video.id, counting, nextVideo?.id, autoNextCancelled, autoNextOn, autoNextAdvanced) {
        if (dev.asfakul.yumeiro.player.AutoNextGate.mayCount(counting, nextVideo != null, autoNextCancelled, autoNextOn, autoNextAdvanced)) {
            val initial = if (preview && !isEnded) minOf(seconds, ((remaining + 999) / 1000).toInt().coerceAtLeast(1)) else 3
            for (sec in initial downTo 1) {
                while (!isEnded && !isPlaying) delay(150)
                autoNextCountdown = sec
                delay(1000L)
            }
            while (!isEnded && !isPlaying) delay(150)
            autoNextCountdown = -1
            if (dev.asfakul.yumeiro.player.AutoNextGate.tryAdvance(autoNextAdvanced)) {
                autoNextAdvanced = true
                currentOnNextVideo()
            }
        } else {
            autoNextCountdown = -1
        }
    }

    fun replayFromStart() {
        autoNextCancelled = true
        exoPlayer.seekTo(0L)
        currentPositionMs = 0L
        isEnded = false
        exoPlayer.play()
    }

    // Dismiss the resume notice ResumeNotice.SHOW_MS after it first showed (checked against the clock, not a
    // single delay that a restarted effect would push back).
    LaunchedEffect(resumeKey, showResumePill) {
        while (showResumePill) {
            if (ResumeNotice.expired(resumeKey)) { showResumePill = false; break }
            delay(250L)
        }
    }

    val backAction by PlayerSettings.backAction.collectAsState()
    // Back never just kills the video. Default (Floating player): it shrinks into an in-app
    // window over the pages so the app stays usable (browse, search, scroll). Leaving the app
    // (Home / recents) then turns that window into Android's picture-in-picture over everything.
    val leavePlayer: () -> Unit = {
        val w = activeVideoFormat?.width?.takeIf { it > 0 } ?: video.width
        val h = activeVideoFormat?.height?.takeIf { it > 0 } ?: video.height
        when (PlayerBackRule.leave(error = playerError != null, backAction = backAction, pipReady = isPipSupported && activity != null && isPlaying, canMinimize = onMinimize != null)) {
            PlayerBackRule.Leave.PIP -> {
                isControlsVisible = false
                if (!PipController.enter(activity!!, w, h, true)) { if (onMinimize != null) onMinimize() else onClose() }
            }
            PlayerBackRule.Leave.MINIMIZE -> { isControlsVisible = false; onMinimize?.invoke() }
            PlayerBackRule.Leave.CLOSE -> onClose()
        }
    }
    BackHandler(enabled = !minimized) {
        // F-12 (ADR-056): Back in vertical mode returns to the normal player, which keeps playing.
        if (verticalMode && !isScreenLocked) {
            // ST-17-BACK: one Back always leaves vertical mode, also when full screen was already off.
            val next = VerticalMode.afterBack(
                VerticalMode.State(verticalMode, isFullscreen, verticalLeft),
                holdBack = dev.asfakul.yumeiro.FeatureFlags.on(context, dev.asfakul.yumeiro.FeatureFlags.Flag.VERTICAL_BACK_LEAVES),
            )
            if (dev.asfakul.yumeiro.BuildConfig.DEBUG) android.util.Log.i("YuBack", "vertical back fullscreen=$isFullscreen -> vertical=${next.vertical}")
            if (!next.vertical) resizeMode = PlayerSettings.resizeMode.value
            verticalMode = next.vertical; verticalLeft = next.userLeft; isFullscreen = next.fullscreen
            return@BackHandler
        }
        // R17: one Back leaves on touch screens; a remote steps (controls → fullscreen → leave).
        val backStep = PlayerBackRule.step(
            keyDriven = keyDriven, controlsVisible = isControlsVisible, locked = isScreenLocked, ended = isEnded,
            error = playerError != null, chromeHidden = hideChrome, fullscreen = isFullscreen && !tvPlayer, onWatchPage = watchPage != null,
        )
        if (dev.asfakul.yumeiro.BuildConfig.DEBUG) android.util.Log.i("YuBack", "player back step=$backStep keyDriven=$keyDriven fullscreen=$isFullscreen")
        when (backStep) {
            PlayerBackRule.Step.HIDE_CONTROLS -> isControlsVisible = false
            PlayerBackRule.Step.EXIT_FULLSCREEN -> isFullscreen = false
            PlayerBackRule.Step.SHOW_UNLOCK -> {
                chrome.isLockedUnlockPillVisible = true
                coroutineScope.launch {
                    delay(3000L)
                    chrome.isLockedUnlockPillVisible = false
                }
            }
            PlayerBackRule.Step.LEAVE -> leavePlayer()
        }
    }
    pageFinder?.let { pf ->
        dev.asfakul.yumeiro.ui.screens.stream.PageStreamFinderDialog(
            pageUrl = pf.pageUrl,
            reason = pf.reason,
            base = pf.base,
            // The found stream replaces this item in the same player (one player, never two).
            onPlay = { req -> pageFinder = null; dev.asfakul.yumeiro.stream.IncomingMedia.open(context, req) },
            onDismiss = { pageFinder = null },
            auto = pf.auto,
        )
    }
    // D-pad / remote: the player surface holds focus while the controls are hidden.
    //  OK / Enter → play-pause and show the controls (focus on play-pause) · Left / Right → −/+10 s
    //  Up / Down → show the controls · media keys work at any time · Back closes the controls first.
    val rootFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    val playFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    var rootFocused by remember { mutableStateOf(false) }
    // With a remote, the player opens with focus on play-pause (nothing focused = keys go nowhere).
    var focusPlayPending by remember { mutableStateOf(keyDriven) }
    LaunchedEffect(isControlsVisible, focusPlayPending, minimized) {
        if (minimized || !keyDriven) return@LaunchedEffect
        androidx.compose.runtime.withFrameNanos { }
        if (isControlsVisible && focusPlayPending) {
            // The controls may still be composing (first frame, loading spinner): retry.
            // r46 (TV sweep 48168057695): 12 × 80 ms was too short while the clip was still loading, so focus stayed
            // on the page behind the player and D-pad Down moved there. Retry for up to 5 s, then the player surface.
            var got = false
            for (i in 0 until 50) {
                if (runCatching { playFocus.requestFocus() }.isSuccess) { got = true; break }
                delay(100)
            }
            if (!got) runCatching { rootFocus.requestFocus() }
            focusPlayPending = false
        }
        else if (!isControlsVisible) runCatching { rootFocus.requestFocus() }
    }
    // r46: the app root holds back a remote key pressed while focus is outside the open player (PlayerFocusGuard).
    DisposableEffect(minimized, keyDriven) {
        PlayerFocusGuard.open.value = !minimized && keyDriven
        onDispose { PlayerFocusGuard.open.value = false; PlayerFocusGuard.inside.value = false }
    }
    val focusAsk = PlayerFocusGuard.ask.intValue
    LaunchedEffect(focusAsk) {
        if (focusAsk == 0 || minimized || !keyDriven) return@LaunchedEffect
        if (!isControlsVisible) isControlsVisible = true
        androidx.compose.runtime.withFrameNanos { }
        if (runCatching { playFocus.requestFocus() }.isFailure) runCatching { rootFocus.requestFocus() }
    }
    fun keyRewind() {
        seekPlayer(dev.asfakul.yumeiro.player.SeekMath.rewind(exoPlayer.currentPosition, SEEK_STEP_MS))
        chrome.isDoubleTapForwardVisible = false; chrome.isDoubleTapRewindVisible = true
        chrome.doubleTapHideJob?.cancel(); chrome.doubleTapHideJob = coroutineScope.launch { delay(700L); chrome.isDoubleTapRewindVisible = false }
    }
    fun keyForward() {
        seekPlayer(dev.asfakul.yumeiro.player.SeekMath.forward(exoPlayer.currentPosition, SEEK_STEP_MS,
            dev.asfakul.yumeiro.player.SeekMath.known(exoPlayer.duration, durationMs)))
        chrome.isDoubleTapRewindVisible = false; chrome.isDoubleTapForwardVisible = true
        chrome.doubleTapHideJob?.cancel(); chrome.doubleTapHideJob = coroutineScope.launch { delay(700L); chrome.isDoubleTapForwardVisible = false }
    }
    fun keyPlayPause() { if (isEnded) replayFromStart() else if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play() }
    val onPlayerKey: (androidx.compose.ui.input.key.KeyEvent) -> Boolean = handler@{ e ->
        if (e.type != androidx.compose.ui.input.key.KeyEventType.KeyDown || minimized || hideChrome) return@handler false
        val k = e.key
        val K = androidx.compose.ui.input.key.Key
        // Media keys (remote transport buttons, headset) whatever has focus.
        when (k) {
            K.MediaPlayPause, K.HeadsetHook -> { keyPlayPause(); return@handler true }
            K.MediaPlay -> { if (isEnded) replayFromStart() else exoPlayer.play(); return@handler true }
            K.MediaPause -> { exoPlayer.pause(); return@handler true }
            K.MediaFastForward -> { keyForward(); return@handler true }
            K.MediaRewind -> { keyRewind(); return@handler true }
            K.MediaNext -> { if (nextVideo != null) { autoNextAdvanced = true; onNextVideo() } else showToast(tr(R.string.no_next_video, "No next video")); return@handler true }
            K.MediaPrevious -> { if (hasPreviousVideo) onPreviousVideo() else { exoPlayer.seekTo(0L); currentPositionMs = 0L }; return@handler true }
        }
        if (isAnyDialogOpen) return@handler false
        val dpad = k == K.DirectionCenter || k == K.Enter || k == K.NumPadEnter || k == K.DirectionLeft ||
            k == K.DirectionRight || k == K.DirectionUp || k == K.DirectionDown
        if (!dpad) return@handler false
        if (isScreenLocked) {
            chrome.isLockedUnlockPillVisible = true
            coroutineScope.launch { delay(3000L); chrome.isLockedUnlockPillVisible = false }
            return@handler false // let focus reach the unlock button
        }
        keyTick++
        if (!rootFocused) return@handler false // focus is on a control: normal D-pad navigation
        when (k) {
            K.DirectionLeft -> keyRewind()
            K.DirectionRight -> keyForward()
            K.DirectionUp, K.DirectionDown -> { isControlsVisible = true; focusPlayPending = true }
            else -> { keyPlayPause(); isControlsVisible = true; focusPlayPending = true }
        }
        true
    }
    // An error while floating opens the full player so the suggestions are readable.
    LaunchedEffect(playerError, minimized) { if (minimized && playerError != null) onExpand() }
    // R15: the app can move the video to the floating player by itself ("View downloads"). Leave
    // full screen / landscape / screen lock first, or the floating window would keep the rotated,
    // bar-less screen of the full-screen player.
    LaunchedEffect(minimized) {
        if (minimized) { isFullscreen = false; isScreenLocked = false; isControlsVisible = false }
        // TV: back from the floating window is full screen again (no watch-page layout on a TV).
        else if (PlayerOrientationRule.pinnedFullscreen(tvPlayer, minimized)) isFullscreen = true
    }

    val isLandscapeNow = androidx.compose.ui.platform.LocalConfiguration.current.orientation ==
        android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val docked = watchPage != null && !isFullscreen && !hideChrome && !isLandscapeNow
    // 22-Dec item 9: paused and untouched for a while, the controls give way to the "You're watching" card.
    val firstFrameNow by dev.asfakul.yumeiro.player.PlaybackDiagnostics.state.collectAsState()
    val pauseCardWaits = dev.asfakul.yumeiro.player.PauseInfo.mayWait(
        playing = isPlaying, firstFrame = firstFrameNow.firstFrame, ended = isEnded, buffering = isBuffering, dialogOpen = isAnyDialogOpen,
        locked = isScreenLocked, seeking = isUserSeeking, small = hideChrome || docked, error = playerError != null,
    )
    LaunchedEffect(pauseCardWaits, isControlsVisible, keyTick) {
        if (pauseCardWaits && isControlsVisible) {
            delay(if (keyDriven) dev.asfakul.yumeiro.player.PauseInfo.WAIT_KEYS_MS else dev.asfakul.yumeiro.player.PauseInfo.WAIT_MS)
            isControlsVisible = false
        }
    }
    // The user's own theme (Settings → Appearance) for everything that is not drawn over video.
    val appPalette = dev.asfakul.yumeiro.ui.theme.LocalAppPalette.current ?: dev.asfakul.yumeiro.ui.theme.LocalMtPalette.current
    // Docked on a light theme the status bar sits on the light page: use dark icons there.
    LaunchedEffect(docked, appPalette.isDark) {
        activity?.window?.let { win ->
            val c = WindowCompat.getInsetsController(win, win.decorView)
            c.isAppearanceLightStatusBars = docked && !appPalette.isDark
            c.isAppearanceLightNavigationBars = docked && !appPalette.isDark
        }
    }
    Column(
        modifier = modifier
            // BUG-5 TV-2 (run 43908926085, tv-api34): the open player sits over the tab pages in the
            // same window, so D-pad Down from its top row moved focus to home_setup_card behind the
            // video and the remote seemed dead. The open player is a closed focus group; the
            // floating window is not (the page under it stays usable).
            .then(if (!minimized) Modifier
                .onFocusChanged { PlayerFocusGuard.inside.value = it.hasFocus }
                .focusProperties { onExit = { cancelFocusChange() } }
                .focusGroup() else Modifier)
            .fillMaxSize()
            .background(if (docked) appPalette.background else Color.Black)
            .then(if (!isFullscreen && !hideChrome) Modifier.systemBarsPadding() else Modifier)
    ) {
    if (docked) {
        // Watch page order: app bar (Yumeiro) → player → details / episodes.
        dev.asfakul.yumeiro.ui.theme.AppThemeLayer {
            // r44 N1: the app bar sits on the same poster-coloured page as the watch page under the player.
            Box(Modifier.fillMaxWidth().pageBackground()) {
            dev.asfakul.yumeiro.ui.screens.watch.PlayerBrandBar(
                onMinimize = leavePlayer,
                onClose = onClose,
                minimizeLabel = if (backAction == PlayerSettings.BackAction.CLOSE || onMinimize == null) tr(R.string.close_player, "Close player") else tr(R.string.minimize_player, "Minimize player"),
                        onOpenTitle = onOpenTitle,
            )
            }
        }
    }
    // FINAL-49: the player surface and its controls are a separate composable lambda, not inline in
    // VideoPlayerModalContent. Inline, that one dex method needed 262 registers and R8 (AGP 9.5.1)
    // gave it invalid register types: ART rejected the class and the 1.9.0 player crashed on open
    // (upgrade check 44700731576). scripts/dex_register_budget.py now holds every method under 224.
    val playerSurface: @Composable () -> Unit = {
    val surfaceTransform = remember { dev.asfakul.yumeiro.player.VideoRotation.SurfaceTransform() }
    var topControlsHeight by remember { mutableIntStateOf(0) }
    val surfaceHolder = remember { PlayerScreenshot.Holder() } // r55 item 21: the video surface the Screenshot button copies
    LaunchedEffect(video.id) {
        // ROT-1: each video starts upright; drop a GPU turn left from the one before.
        if (chrome.rotationFor != null && chrome.rotationFor != video.id) {
            chrome.rotationFor = null
            val hadGpu = dev.asfakul.yumeiro.player.VideoRotation.gpuDegrees != 0
            chrome.rotation = 0
            dev.asfakul.yumeiro.player.VideoRotation.gpuDegrees = 0
            if (hadGpu) applyEngineLevel(exoPlayer, engineHeight, engineUpscale)
        }
    }
    Box(
        modifier = (if (docked) Modifier.fillMaxWidth().aspectRatio(16f / 9f) else Modifier.fillMaxSize())
            .graphicsLayer {
                if (swipeDownPx > 0f) {
                    translationY = swipeDownPx * 0.55f
                    val k = (1f - swipeDownPx / (size.height * 1.6f)).coerceIn(0.82f, 1f)
                    scaleX = k; scaleY = k
                }
            }
            .background(Color.Black)
            .onSizeChanged { playerAreaSize = it }
            .onPreviewKeyEvent(onPlayerKey)
            .onFocusChanged { rootFocused = it.isFocused }
            .focusRequester(rootFocus)
            .focusable()
            .testTag("video_player_root")
    ) {
        if (verticalMode) Box(Modifier.size(1.dp).testTag("video_vertical_mode"))
        if (isFullscreen) Box(Modifier.size(1.dp).testTag("video_fullscreen_on"))
        // Video Surface via Media3 PlayerView
        AndroidView(
            factory = { ctx ->
                // Inflated so the surface type can be a TextureView (only settable from XML).
                // Round 13: Settings → Quality and audio → Video renderer (Auto = TextureView on
                // phones for the floating / docked players, SurfaceView on TV).
                val surface = usesSurfaceRenderer()
                val layout = if (surface) dev.asfakul.yumeiro.R.layout.yumeiro_player_view_surface else dev.asfakul.yumeiro.R.layout.yumeiro_player_view
                (android.view.LayoutInflater.from(ctx).inflate(layout, null) as PlayerView).apply {
                    player = exoPlayer
                    useController = false
                    this.resizeMode = dev.asfakul.yumeiro.player.VideoRotation.layoutMode(resizeMode, !surface)
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    // ROT-1: the fit scale depends on the laid-out sizes, so re-apply after every layout.
                    val box = this
                    videoSurfaceView?.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ -> surfaceTransform.apply(v, box) }
                    addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> videoSurfaceView?.let { surfaceTransform.apply(it, box) } }
                    surfaceTransform.player = exoPlayer
                    surfaceTransform.watch(exoPlayer, box)
                    surfaceHolder.view = videoSurfaceView
                }
            },
            update = { playerView ->
                if (playerView.player !== exoPlayer) playerView.player = exoPlayer
                playerView.resizeMode = dev.asfakul.yumeiro.player.VideoRotation.layoutMode(resizeMode, playerView.videoSurfaceView !is android.view.SurfaceView)
                surfaceTransform.stretch = resizeMode == AspectRatioFrameLayout.RESIZE_MODE_FILL
                // R28-46: 100% Original is drawn at the stream's own pixel size (see SurfaceTransform.native).
                surfaceTransform.native = resizeMode == AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH
                surfaceTransform.player = exoPlayer
                // Zoom only applies to the full player; docked, floating and PiP always show 100 %.
                val z = if (docked || hideChrome) dev.asfakul.yumeiro.player.VideoZoom.State() else videoZoom
                // Pan limits use the picture's own size (letterboxed video is smaller than the screen).
                // ROT-1: a SurfaceView can't be turned as a view; there the GPU effect turns the frame.
                surfaceTransform.degrees = if (playerView.videoSurfaceView is android.view.SurfaceView) 0 else chrome.rotation
                surfaceTransform.zoom = z
                surfaceTransform.cover = resizeMode == AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                playerView.videoSurfaceView?.let { surfaceTransform.apply(it, playerView) }
                val controlsUp = isControlsVisible && !isScreenLocked && !hideChrome
                dev.asfakul.yumeiro.player.SubtitleStyleSettings.applyTo(playerView, subtitleStyle, if (controlsUp) seekBarTopPx else null)
            },
            onRelease = { playerView -> playerView.player = null; surfaceHolder.view = null },
            // R28-46: the surface may reach past its frame (Crop, Stretch, zoom); the player box clips it.
            modifier = Modifier.fillMaxSize().clipToBounds()
        )

        if (ageNoticeKey != null) {
            val title = onlineState?.takeIf { it.videoId == video.id }?.detail
            val controlsUp = isControlsVisible && !isScreenLocked && !hideChrome
            val top = with(LocalDensity.current) { if (controlsUp) topControlsHeight.toDp() else 0.dp }
            PlaybackAgeNotice(
                video = video,
                episodeKey = ageNoticeKey,
                sessionNoticeStarted = onlineState?.takeIf { it.videoId == video.id }?.ageNoticeStarted,
                detail = title,
                playbackReady = (firstFrameNow.firstFrame || exoPlayer.isPlaying) && isPlaying && !isBuffering && !resolving,
                visible = !hideChrome && !subtitleInUpperArea && playerError == null &&
                    !isAnyDialogOpen && !(isScreenLocked && chrome.isLockedUnlockPillVisible),
                modifier = Modifier.align(Alignment.TopStart).zIndex(1f)
                    .windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.displayCutout.union(androidx.compose.foundation.layout.WindowInsets.statusBars)
                        .only(WindowInsetsSides.Top))
                    .padding(top = top),
            )
        }

        // Gesture Overlay Layer (handles Taps, Double Taps, Horizontal Scrub, Vertical Brightness & Volume)
        if (!hideChrome) {
            VideoGestureOverlay(
                // Swipe down from the centre: leave fullscreen, or shrink to the floating player.
                onSwipeDown = when {
                    isScreenLocked -> null
                    verticalMode -> when (VerticalMode.swipeDown(hasPreviousVideo, isScreenLocked, swipeEpisodes)) {
                        VerticalMode.Swipe.PREVIOUS -> ({ onPreviousVideo() })
                        VerticalMode.Swipe.LEAVE -> ({ isFullscreen = false })
                        else -> null
                    }
                    isFullscreen -> ({ isFullscreen = false })
                    onMinimize != null -> ({ isControlsVisible = false; onMinimize() })
                    else -> null
                },
                onSwipeDownProgress = { if (!verticalMode) swipeDownPx = it },
                onSwipeUp = if (verticalMode && VerticalMode.swipeUp(nextVideo != null, isScreenLocked, swipeEpisodes) == VerticalMode.Swipe.NEXT) ({ onNextVideo() }) else null,
                // YouTube style: touch and hold the video, then slide down → picture-in-picture
                // (the in-app floating player where system PiP isn't available).
                onHoldSwipeDown = when {
                    isScreenLocked -> null
                    isPipSupported && activity != null -> ({
                        val w = activeVideoFormat?.width?.takeIf { it > 0 } ?: video.width
                        val h = activeVideoFormat?.height?.takeIf { it > 0 } ?: video.height
                        isControlsVisible = false
                        if (!PipController.enter(activity, w, h, true)) onMinimize?.invoke()
                    })
                    onMinimize != null -> ({ isControlsVisible = false; onMinimize() })
                    else -> null
                },
                onHoldStart = {
                    haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                    // P-2X: play at 2x while the finger stays down (not for live streams).
                    val base = holdSpeed.pending ?: exoPlayer.playbackParameters.speed
                    val boost = holdSpeed.start(base, exoPlayer.isCurrentMediaItemLive)
                    if (dev.asfakul.yumeiro.BuildConfig.DEBUG) android.util.Log.d("YuGesture", "hold start speed=$currentSpeed live=${exoPlayer.isCurrentMediaItemLive} -> $boost")
                    boost?.let { currentSpeed = base; changeSpeed(it); holdBoost = true }
                },
                onHoldEnd = { holdSpeed.end()?.let { changeSpeed(it) }; holdBoost = false },
                holdEnabled = !isScreenLocked,
                onPinch = if (isScreenLocked || docked) null else ({ zoomBy, pan ->
                    videoZoom = dev.asfakul.yumeiro.player.VideoZoom.step(videoZoom, zoomBy, pan.x, pan.y,
                        playerAreaSize.width.toFloat(), playerAreaSize.height.toFloat())
                    chrome.zoomHintJob?.cancel()
                    chrome.zoomHintVisible = true
                }),
                onPinchEnd = {
                    val before = videoZoom.zoomed
                    videoZoom = dev.asfakul.yumeiro.player.VideoZoom.settle(videoZoom)
                    if (before && !videoZoom.zoomed) haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                    chrome.zoomHintJob?.cancel()
                    chrome.zoomHintJob = coroutineScope.launch { delay(900L); chrome.zoomHintVisible = false }
                },
                isScreenLocked = isScreenLocked,
                onSingleTap = {
                    isControlsVisible = !isControlsVisible
                },
                onDoubleTapLeft = {
                    seekPlayer((exoPlayer.currentPosition - SEEK_STEP_MS).coerceAtLeast(0L))
                    chrome.isDoubleTapForwardVisible = false
                    chrome.isDoubleTapRewindVisible = true
                    chrome.doubleTapHideJob?.cancel()
                    chrome.doubleTapHideJob = coroutineScope.launch {
                        delay(700L)
                        chrome.isDoubleTapRewindVisible = false
                    }
                },
                onDoubleTapRight = {
                    val target = dev.asfakul.yumeiro.player.SeekMath.forward(exoPlayer.currentPosition, SEEK_STEP_MS,
                        dev.asfakul.yumeiro.player.SeekMath.known(exoPlayer.duration, durationMs))
                    seekPlayer(target)
                    chrome.isDoubleTapRewindVisible = false
                    chrome.isDoubleTapForwardVisible = true
                    chrome.doubleTapHideJob?.cancel()
                    chrome.doubleTapHideJob = coroutineScope.launch {
                        delay(700L)
                        chrome.isDoubleTapForwardVisible = false
                    }
                },
                onDoubleTapCenter = {
                    if (isPlaying) exoPlayer.pause() else exoPlayer.play()
                },
                onScrubStart = {
                    chrome.scrubStartTimeMs = exoPlayer.currentPosition
                    chrome.scrubTargetTimeMs = chrome.scrubStartTimeMs
                    chrome.scrubDeltaMs = 0L
                    chrome.isScrubHUDVisible = true
                },
                onScrubDelta = { deltaX ->
                    // 1 pixel = ~120ms of scrub
                    val deltaMs = (deltaX * 120f).toLong()
                    val newDelta = chrome.scrubDeltaMs + deltaMs
                    val newTarget = dev.asfakul.yumeiro.player.SeekMath.clamp(chrome.scrubStartTimeMs + newDelta,
                        dev.asfakul.yumeiro.player.SeekMath.known(exoPlayer.duration, durationMs))
                    chrome.scrubDeltaMs = newTarget - chrome.scrubStartTimeMs
                    chrome.scrubTargetTimeMs = newTarget
                },
                onScrubCommit = {
                    seekPlayer(chrome.scrubTargetTimeMs)
                },
                onBrightnessDelta = { delta ->
                    val newBrightness = (currentBrightness + delta).coerceIn(0.02f, 1.0f)
                    currentBrightness = newBrightness
                    activity?.window?.attributes = activity?.window?.attributes?.apply {
                        screenBrightness = newBrightness
                    }
                    chrome.isBrightnessHUDVisible = true
                },
                onVolumeDelta = { delta ->
                    if (!volumeAccumulator.active) {
                        // Sync with hardware-button changes made since the last swipe.
                        currentVolumeLevel = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                        volumeAccumulator.begin(currentVolumeLevel, boostLevel)
                    }
                    val newVol = volumeAccumulator.add(delta, currentVolumeLevel)
                    if (newVol != currentVolumeLevel) {
                        currentVolumeLevel = newVol
                        runCatching { audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, newVol, 0) }
                    }
                    val b = volumeAccumulator.boost
                    if (b != boostLevel) {
                        boostLevel = b
                        dev.asfakul.yumeiro.player.VolumeBoost.set(exoPlayer.audioSessionId, b)
                    }
                    chrome.isVolumeHUDVisible = true
                },
                onGestureEnd = {
                    volumeAccumulator.end()
                    coroutineScope.launch {
                        delay(900L)
                        chrome.isBrightnessHUDVisible = false
                        chrome.isVolumeHUDVisible = false
                        chrome.isScrubHUDVisible = false
                    }
                },
                onLockedTap = {
                    chrome.isLockedUnlockPillVisible = true
                    coroutineScope.launch {
                        delay(3000L)
                        chrome.isLockedUnlockPillVisible = false
                    }
                }
            )
        }

        // P-2X: a small "2x" pill while the hold boost is on (fast-forward look, no layout shift).
        androidx.compose.animation.AnimatedVisibility(
            visible = holdBoost && !hideChrome,
            enter = fadeIn(), exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter).padding(top = if (docked) 12.dp else 56.dp),
        ) {
            Row(
                Modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.6f))
                    .padding(horizontal = 14.dp, vertical = 6.dp).testTag("video_hold_2x"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.t_2x), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                androidx.compose.foundation.layout.Spacer(Modifier.padding(start = 4.dp))
                Icon(androidx.compose.material.icons.Icons.Default.FastForward, null, tint = Color.White, modifier = Modifier.size(16.dp))
            }
        }

        // Pinch-to-zoom: live percentage while pinching, and a reset pill while zoomed.
        if (!hideChrome && !docked) {
            androidx.compose.animation.AnimatedVisibility(
                visible = chrome.zoomHintVisible,
                enter = fadeIn(), exit = fadeOut(),
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 56.dp),
            ) {
                Text(
                    dev.asfakul.yumeiro.player.VideoZoom.label(videoZoom.scale),
                    color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.6f))
                        .padding(horizontal = 16.dp, vertical = 8.dp).testTag("video_zoom_hint"),
                )
            }
            // ROT-1f: an online player puts its action chips (Source, More, ...) at statusBars + 60 dp in full screen
            // (OnlinePlayerOverlay). The reset pills went at 56 dp, under those chips, so a tap on "Reset rotation"
            // hit "Source" / "More" (device-check 45477633204, shot rot_fs_reset_pill). Below the chips there.
            // Same top inset as that chip row (it uses statusBarsPadding too); elsewhere the pills stay at 56 dp.
            val belowChips = overlay != null && !LocalPlayerDocked.current
            val pillTop = if (belowChips) 104.dp else 56.dp
            val pillInset = if (belowChips) Modifier.statusBarsPadding() else Modifier
            androidx.compose.animation.AnimatedVisibility(
                visible = videoZoom.zoomed && isControlsVisible && !isScreenLocked && !chrome.zoomHintVisible,
                enter = fadeIn(), exit = fadeOut(),
                modifier = Modifier.align(Alignment.TopCenter).then(pillInset).padding(top = pillTop),
            ) {
                Text(
                    stringResource(R.string.reset_zoom, dev.asfakul.yumeiro.player.VideoZoom.label(videoZoom.scale)),
                    color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.6f))
                        .clickable(role = androidx.compose.ui.semantics.Role.Button) { videoZoom = dev.asfakul.yumeiro.player.VideoZoom.State() }
                        .heightIn(min = 40.dp).padding(horizontal = 16.dp, vertical = 10.dp).testTag("video_zoom_reset"),
                )
            }
            androidx.compose.animation.AnimatedVisibility(
                visible = chrome.rotation != 0 && !videoZoom.zoomed && isControlsVisible && !isScreenLocked,
                enter = fadeIn(), exit = fadeOut(),
                modifier = Modifier.align(Alignment.TopCenter).then(pillInset).padding(top = pillTop),
            ) {
                Text(
                    stringResource(R.string.reset_rotation, dev.asfakul.yumeiro.player.VideoRotation.label(chrome.rotation)),
                    color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.6f))
                        .clickable(role = androidx.compose.ui.semantics.Role.Button) { rotateVideo(0) }
                        .heightIn(min = 40.dp).padding(horizontal = 16.dp, vertical = 10.dp).testTag("video_rotate_reset"),
                )
            }
        }

        // Buffering Indicator
        // r62 item 28a: a saved file's circle waits (SpinnerRule), timed for PlaybackTimings.
        BufferingCircle(isBuffering && playerError == null, isNetworkStream, video.id, Modifier.align(Alignment.Center))

        // On-screen HUD Overlays
        BrightnessHUD(
            brightness = currentBrightness,
            isVisible = chrome.isBrightnessHUDVisible,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 20.dp, top = 28.dp, bottom = 28.dp)
                .fillMaxHeight(0.62f)
                .heightIn(max = 220.dp)
        )

        VolumeHUD(
            volumeLevel = currentVolumeLevel,
            maxVolume = maxVolume,
            isVisible = chrome.isVolumeHUDVisible,
            boost = if (currentVolumeLevel >= maxVolume) boostLevel else 0f,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 20.dp, top = 28.dp, bottom = 28.dp)
                .fillMaxHeight(0.62f)
                .heightIn(max = 220.dp)
        )

        ScrubSeekHUD(
            targetTimeMs = chrome.scrubTargetTimeMs,
            durationMs = durationMs,
            deltaMs = chrome.scrubDeltaMs,
            isVisible = chrome.isScrubHUDVisible,
            modifier = Modifier.align(Alignment.Center)
        )

        DoubleTapFeedback(
            isForward = false,
            isVisible = chrome.isDoubleTapRewindVisible,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 64.dp)
        )

        DoubleTapFeedback(
            isForward = true,
            isVisible = chrome.isDoubleTapForwardVisible,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 64.dp)
        )

        // App-wide rule: messages sit at the bottom, never the top. Lifted above the seek bar.
        ToastHUD(
            message = chrome.toastMessage,
            isVisible = chrome.isToastVisible,
            onDismiss = { chrome.toastJob?.cancel(); chrome.isToastVisible = false },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(start = 24.dp, end = 24.dp, bottom = if (isControlsVisible) 132.dp else 40.dp)
        )

        // Locked Unlock Button
        LockedFloatingUnlockButton(
            isVisible = isScreenLocked && chrome.isLockedUnlockPillVisible,
            onUnlock = {
                isScreenLocked = false
                chrome.isLockedUnlockPillVisible = false
                isControlsVisible = true
                showToast(tr(R.string.screen_unlocked, "Screen unlocked"))
            },
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 24.dp, top = 24.dp)
        )

        // Overlay Playback Controls (fades in/out)
        androidx.compose.animation.AnimatedVisibility(
            visible = isControlsVisible && !isScreenLocked && !hideChrome,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // r55 item 21 (owner: "a clean overlay that blends with the video"): dark only behind the top and
                    // bottom controls, the middle of the picture stays clear (the glass circles carry their own wash).
                    .background(PlayerScrim.brush)
                    // r48 items 6/13: in full screen the picture reaches into the notch; the controls stay clear of it.
                    .windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.displayCutout.union(androidx.compose.foundation.layout.WindowInsets.statusBars))
            ) {
                // r73 item 51 (StreamLah #36): Settings › Player controls › Size of the controls (100/115/130 %). Every
                // button, label and gap of the overlay grows together; the picture and the gestures are not scaled.
                androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides dev.asfakul.yumeiro.player.ControlScale.density(androidx.compose.ui.platform.LocalDensity.current, controlScale)) {
                // r37 item 21: the same actions feed the top bar (docked) and the row under the seek bar (full screen).
                val speedLongAction: () -> Unit = {
                        val next = if (exoPlayer.isCurrentMediaItemLive) 1f else dev.asfakul.yumeiro.player.HoldSpeed.toggle(currentSpeed)
                        changeSpeed(next, permanent = true)
                        haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                        showToast(tr(R.string.speed_x, "Speed: %1\$sx", next))
                    }
                val pipAction: () -> Unit = {
                        isControlsVisible = false
                        val w = activeVideoFormat?.width?.takeIf { it > 0 } ?: video.width
                        val h = activeVideoFormat?.height?.takeIf { it > 0 } ?: video.height
                        // A refused request used to do nothing at all; say so instead.
                        val ok = activity?.let { PipController.enter(it, w, h, isPlaying) } == true
                        if (!ok) dev.asfakul.yumeiro.ui.components.AppMessages.error(context, "Picture-in-picture isn't available right now")
                    }
                val qualityNow: String? = run {
                        val h = activeVideoFormat?.let { f -> minOf(f.width, f.height).takeIf { f.width > 0 && f.height > 0 } }
                        when {
                            qualityList.size > 1 -> selectedQuality?.label ?: h?.let { tr(R.string.auto_p, "Auto · %1\$sp", it) } ?: tr(R.string.auto, "Auto")
                            altQualities.isNotEmpty() -> altQualities.firstOrNull { it.alt?.current == true }?.label ?: tr(R.string.quality, "Quality")
                            h != null -> dev.asfakul.yumeiro.player.QualityEngine.label(dev.asfakul.yumeiro.player.QualityEngine.snap(h))
                            else -> null
                        }
                    }
                val lockAction: () -> Unit = {
                        isScreenLocked = true
                        isControlsVisible = false
                        chrome.isLockedUnlockPillVisible = true
                        coroutineScope.launch {
                            delay(3000L)
                            chrome.isLockedUnlockPillVisible = false
                        }
                    }
                // Top App Bar
                VideoPlayerTopBar(
                    video = video,
                    currentSpeed = currentSpeed,
                    isPipSupported = isPipSupported && autoPipEnabled,
                    onBackClick = onClose,
                    onAudioTrackClick = { chrome.showAudioTrackDialog = true },
                    onSubtitleClick = { chrome.showSubtitleDialog = true },
                    onSpeedClick = { chrome.showSpeedDialog = true },
                    onSpeedLongClick = speedLongAction,
                    captionsOn = !isSubtitlesDisabled,
                    onCaptionsToggle = { setCaptionsEnabled(isSubtitlesDisabled) },
                    onAspectRatioClick = { chrome.showAspectRatioDialog = true },
                    onPipClick = pipAction,
                    onInfoClick = if (watchPage == null && onOpenTitle != null) onOpenTitle else ({ chrome.showVideoInfoDialog = true }),
                    // Round 13: every video has a quality button (tracks, engine-built or the one it has).
                    qualityLabel = qualityNow,
                    onQualityClick = { chrome.showQualityDialog = true },
                    onLockClick = lockAction,
                    modifier = Modifier.align(Alignment.TopCenter).onSizeChanged { topControlsHeight = it.height },
                    compact = docked,
                    sleepLabel = sleepLabel,
                    onSleepTimerClick = { chrome.showSleepSheet = true },
                    onOpenInClick = if (tvPlayer) null else ({ chrome.showOpenIn = true }),
                    enhanceLabel = enhanceLabel,
                    onEnhanceClick = { chrome.showEnhanceSheet = true },
                    rotationDegrees = chrome.rotation,
                    onRotateClick = { rotateVideo(dev.asfakul.yumeiro.player.VideoRotation.next(chrome.rotation)) },
                    onRotateReset = { rotateVideo(0) },
                    actionsBelow = true,
                    onTogetherClick = { chrome.showTogether = true },
                    badges = remember(activeVideoFormat, activeAudioFormat) { dev.asfakul.yumeiro.player.MediaBadges.of(activeVideoFormat, activeAudioFormat) },
                )

                // Round 13: Settings → Player → Player info overlay ("Stats for nerds").
                val infoOverlay by dev.asfakul.yumeiro.player.VideoPrefs.infoOverlay.collectAsState()
                if (infoOverlay && !docked) (exoPlayer as? ExoPlayer)?.let { e -> PlayerInfoOverlay(e, video.title, Modifier.align(Alignment.TopStart).padding(start = 16.dp, top = 76.dp)) }

                // Center playback controls (Rewind, Play/Pause, Forward). Not under an error card:
                // the dimmed buttons showed through it and could take D-pad focus.
                if (playerError == null) VideoPlayerCenterControls(
                    isPlaying = isPlaying,
                    isEnded = isEnded,
                    hasPrevious = hasPreviousVideo,
                    hasNext = nextVideo != null,
                    onPrevious = {
                        if (hasPreviousVideo) onPreviousVideo()
                        else { exoPlayer.seekTo(0L); currentPositionMs = 0L; showToast(tr(R.string.start_of_the_list, "Start of the list")) }
                    },
                    onNext = {
                        when {
                            nextVideo == null -> showToast(tr(R.string.no_next_video, "No next video"))
                            // r53 items 5 + 12: after the end, Next is the same single move as Play now / the countdown.
                            counting -> if (dev.asfakul.yumeiro.player.AutoNextGate.tryAdvance(autoNextAdvanced)) { autoNextAdvanced = true; autoNextCountdown = -1; onNextVideo() }
                            else -> onNextVideo()
                        }
                    },
                    onRewind10s = {
                        seekPlayer(dev.asfakul.yumeiro.player.SeekMath.rewind(exoPlayer.currentPosition, SEEK_STEP_MS))
                    },
                    onPlayPause = {
                        if (isEnded) {
                            replayFromStart()
                        } else if (isPlaying) {
                            exoPlayer.pause()
                        } else {
                            exoPlayer.play()
                        }
                    },
                    onForward10s = {
                        // Was coerceAtMost(durationMs): with the 1L "unknown" placeholder that sent
                        // fast forward back to 0:00. SeekMath only caps at a real duration.
                        val target = dev.asfakul.yumeiro.player.SeekMath.forward(exoPlayer.currentPosition, SEEK_STEP_MS,
                            dev.asfakul.yumeiro.player.SeekMath.known(exoPlayer.duration, durationMs))
                        seekPlayer(target)
                    },
                    modifier = Modifier.align(Alignment.Center),
                    compact = docked,
                    playFocus = playFocus,
                )

                // Bottom Scrubber Bar
                VideoPlayerBottomBar(
                    currentPositionMs = currentPositionMs,
                    durationMs = durationMs,
                    sliderProgress = sliderProgress,
                    isLive = isLiveStream,
                    isLoading = isBuffering || resolving,
                    isUserSeeking = isUserSeeking,
                    onSeekProgressChange = { newProgress ->
                        isUserSeeking = true
                        sliderProgress = newProgress
                    },
                    isFullscreen = isFullscreen,
                    onToggleFullscreen = { isFullscreen = !isFullscreen },
                    showFullscreenButton = !tvPlayer,
                    onSeekProgressFinish = {
                        val seekPos = dev.asfakul.yumeiro.player.SeekMath.positionFor(sliderProgress,
                            dev.asfakul.yumeiro.player.SeekMath.known(exoPlayer.duration, durationMs))
                        if (seekPos != null) seekPlayer(seekPos)
                        isUserSeeking = false
                    },
                    modifier = Modifier.align(Alignment.BottomCenter),
                    onSeekTrackTop = { seekBarTopPx = it },
                                previewRequest = if (isUserSeeking && !isLiveStream)
                                    StreamRepository.requestFor(video.uri) ?: originalRequest else null,
                    compact = docked,
                    actionRow = if (!PlayerActionRowPlan.active(docked)) null else ({ fullscreen ->
                        VideoPlayerActionRow(
                            currentSpeed = currentSpeed,
                            isPipSupported = isPipSupported && autoPipEnabled,
                            qualityLabel = qualityNow,
                            captionsOn = !isSubtitlesDisabled,
                            sleepLabel = sleepLabel,
                            enhanceLabel = enhanceLabel,
                            rotationDegrees = chrome.rotation,
                            onQualityClick = { chrome.showQualityDialog = true },
                            onAudioTrackClick = { chrome.showAudioTrackDialog = true },
                            onCaptionsToggle = { setCaptionsEnabled(isSubtitlesDisabled) },
                            onSubtitleClick = { chrome.showSubtitleDialog = true },
                            onSpeedClick = { chrome.showSpeedDialog = true },
                            onSpeedLongClick = speedLongAction,
                            onAspectRatioClick = { chrome.showAspectRatioDialog = true },
                            onPipClick = pipAction,
                            onInfoClick = { chrome.showVideoInfoDialog = true },
                            onRotateClick = { rotateVideo(dev.asfakul.yumeiro.player.VideoRotation.next(chrome.rotation)) },
                            onRotateReset = { rotateVideo(0) },
                            onLockClick = lockAction,
                            onSleepTimerClick = { chrome.showSleepSheet = true },
                            onEnhanceClick = { chrome.showEnhanceSheet = true },
                            onOpenInClick = if (tvPlayer) null else ({ chrome.showOpenIn = true }),
                            onTogetherClick = { chrome.showTogether = true },
                            trailing = {
                                // r55 item 21: Screenshot (phone; a TV has no gallery to save to), then Full screen.
                                if (!tvPlayer) PlayerTile(Icons.Rounded.PhotoCamera, tr(R.string.player_screenshot, "Screenshot"), {
                                    PlayerScreenshot.take(context, surfaceHolder.view, video.title)
                                }, "video_screenshot_btn", slot = ActionRowSize.Width, slotHeight = ActionRowSize.Height)
                                fullscreen()
                            },
                        )
                    }),
                )
                }
            }
        }

        val handle = remember(lease) {
            PlayerHandle(positionMs = { exoPlayer.currentPosition }, durationMs = { exoPlayer.duration.takeIf { it > 0 } ?: 0L }, seekTo = { seekPlayer(it, allowSwitch = false) }, pause = { exoPlayer.pause() }, selectAudio = { k -> selectAudioByKey(k) })
        }
        val onlineForCard by dev.asfakul.yumeiro.online.OnlineSession.state.collectAsState()
        val pauseCard = remember(video.title, onlineForCard?.detail, onlineForCard?.index) { dev.asfakul.yumeiro.player.PauseInfo.card(video.title, onlineForCard) }
        PauseInfoOverlay(visible = pauseCardWaits && !isControlsVisible, card = pauseCard)
        androidx.compose.runtime.CompositionLocalProvider(LocalPlayerDocked provides docked) {
            overlay?.invoke(this, isControlsVisible && !isScreenLocked && !hideChrome, handle)
        }

        // r42: the resume notice is small and sits in the middle of the picture, drawn after every other layer (the
        // controls, the online / stream tools) so nothing covers it. With the controls showing it moves just under the
        // play button so it never hides it.
        if (showResumePill && !isScreenLocked && !hideChrome && !minimized) {
            SideEffect { ResumeNotice.markShown(resumeKey) }
            val pillDrop by androidx.compose.animation.core.animateDpAsState(
                if (isControlsVisible) (if (docked) ResumePillPlace.DropDocked else ResumePillPlace.Drop) else 0.dp, label = "resumePillDrop"
            )
            ResumePill(
                playbackPositionMs = video.playbackPositionMs,
                onRestart = {
                    exoPlayer.seekTo(0L)
                    currentPositionMs = 0L
                    showResumePill = false; ResumeNotice.dismiss(resumeKey)
                    showToast(tr(R.string.restarted_from_beginning, "Restarted from beginning"))
                },
                onDismiss = { showResumePill = false; ResumeNotice.dismiss(resumeKey) },
                compact = docked,
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset(y = pillDrop)
                    .padding(horizontal = 16.dp)
            )
        }

        if (minimized) {
            FloatingPlayerChrome(
                isPlaying = isPlaying,
                progress = if (durationMs > 1L) (currentPositionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f,
                onExpand = onExpand,
                onPlayPause = { if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play() },
                onClose = onClose,
            )
        }

        // Keep the preview above the transport controls.
        if (counting && nextVideo != null && autoNextCountdown > 0 && !isScreenLocked && !hideChrome) {
            UpNextCard(
                next = nextVideo,
                secondsLeft = autoNextCountdown,
                onPlayNow = {
                    autoNextCountdown = -1
                    if (dev.asfakul.yumeiro.player.AutoNextGate.tryAdvance(autoNextAdvanced)) { autoNextAdvanced = true; onNextVideo() }
                },
                onCancel = { autoNextCancelled = true },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(bottom = if (isControlsVisible) 132.dp else 16.dp, start = 16.dp, end = 16.dp)
            )
        }

        // Unsupported Format / Playback Error Banner
        playerError?.let { err ->
            PlaybackErrorOverlay(
                errorMessage = err,
                onRetry = {
                    clearErrorCard()
                    recovery.onStablePlayback() // a manual retry gets a fresh retry budget
                    val pos = exoPlayer.currentPosition
                    if (exoPlayer.mediaItemCount == 0) {
                        resolveAndPlay(originalRequest, video.playbackPositionMs, thorough = true)
                    } else {
                        exoPlayer.prepare()
                        exoPlayer.seekTo(pos)
                        exoPlayer.play()
                    }
                },
                onClose = onClose,
                onNextVideo = if (nextVideo != null) onNextVideo else null,
                modifier = Modifier.align(Alignment.Center),
                title = errorTitle ?: tr(R.string.cant_play_this_video, "Can't play this video"),
                detail = errorDetail,
                actionLabel = errorAction?.first,
                onAction = errorAction?.second,
                showRetry = errorCanRetry,
            )
        }

        // Round 9: the pickers follow the user's theme (light or dark) instead of a fixed dark
        // sheet, so the player's popups match the rest of the app.
        dev.asfakul.yumeiro.ui.theme.AppThemeLayer {
        if (chrome.showQualityDialog && qualityList.size <= 1) {
            val h = activeVideoFormat?.let { f -> minOf(f.width, f.height).takeIf { f.width > 0 && f.height > 0 } }
            val only = h?.let { listOf(QualityOption(dev.asfakul.yumeiro.player.QualityEngine.label(dev.asfakul.yumeiro.player.QualityEngine.snap(it)), -1, -1, it, activeVideoFormat?.bitrate ?: 0, note = tr(R.string.the_quality_this_stream_has, "The quality this stream has"))) }.orEmpty()
            QualityDialog(
                options = altQualities.ifEmpty { only },
                selected = null,
                autoLabel = null,
                footer = when {
                    altQualities.any { it.alt?.engineHeight != null } -> tr(R.string.this_source_sends_one_quality_yumeiro, "This source sends one quality. YumePlus renders the other levels from it on your GPU.")
                    altQualities.isEmpty() -> tr(R.string.quality_options_appear_when_the_first, "Quality options appear when the first frame is shown.")
                    else -> null
                },
                onSelect = { option ->
                    val alt = option?.alt ?: return@QualityDialog
                    if (alt.current) return@QualityDialog
                    val pos = exoPlayer.currentPosition
                    if (alt.engineHeight != null || (engineHeight != null && alt.note == "Original from the source")) {
                        applyEngineLevel(exoPlayer, alt.engineHeight, alt.upscale)
                        engineHeight = alt.engineHeight
                        engineUpscale = alt.upscale
                        showToast(tr(R.string.quality_2, "Quality: %1\$s", alt.label))
                        return@QualityDialog
                    }
                    switchToAlt(alt, pos)
                },
                onDismiss = { chrome.showQualityDialog = false },
            )
        }
        if (chrome.showQualityDialog && qualityList.size > 1) {
            // R15: the stream's ladder + the downloader's / other sources' heights it lacks, so the
            // list matches the download sheet (Video, YouTube and Yumix alike).
            val extras = dev.asfakul.yumeiro.player.QualityEngine.extraHeights(qualityList.filter { it.playable }.map { it.height }, altQualities.mapNotNull { it.alt })
                .map { a -> QualityOption(a.label, -1, -1, a.height, 0, alt = a, note = a.note ?: tr(R.string.another_stream_of_this_video, "Another stream of this video")) }
            QualityDialog(
                // An unplayable track (F4) gives way to another stream of the same height.
                options = (qualityList.filterNot { q -> !q.playable && extras.any { it.label == q.label } } + extras).sortedByDescending { it.height },
                selected = selectedQuality,
                autoLabel = tr(R.string.auto, "Auto"),
                onSelect = { option ->
                    option?.alt?.let { alt -> if (!alt.current) switchToAlt(alt, exoPlayer.currentPosition); return@QualityDialog }
                    if (option != null && !option.playable) return@QualityDialog
                    val builder = exoPlayer.trackSelectionParameters.buildUpon()
                        .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                        .setMaxVideoBitrate(Int.MAX_VALUE)
                    val group = option?.let { exoPlayer.currentTracks.groups.getOrNull(it.groupIndex) }
                    if (option != null && group != null) {
                        builder.setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, option.trackIndex))
                    }
                    exoPlayer.trackSelectionParameters = builder.build()
                    selectedQuality = if (group != null) option else null
                    showToast(tr(R.string.quality_2, "Quality: %1\$s", selectedQuality?.label ?: tr(R.string.auto, "Auto")))
                },
                onDismiss = { chrome.showQualityDialog = false },
            )
        }

        // Dialogs & Modals
        if (chrome.showEnhanceSheet) {
            val chain = dev.asfakul.yumeiro.player.PictureChain
            // A4K-3: with a live graph, keep the grade pass in while the sheet is open so the first drag shows at once.
            LaunchedEffect(Unit) {
                if (dev.asfakul.yumeiro.stream.StreamMediaFactory.usedEffects(exoPlayer) && !chain.lastHadGrade)
                    applyEngineLevel(exoPlayer, engineHeight, upscale = engineUpscale, previewing = true)
            }
            Anime4kSheet(
                titleKey = dev.asfakul.yumeiro.player.PictureLook.titleKey(video.title),
                onChanged = { on ->
                    // Live: the same path the engine levels use (keeps Presentation, respects HeatGuard).
                    if (on && !dev.asfakul.yumeiro.player.HeatGuard.allowGpuUpscale()) showToast(tr(R.string.anime4k_waits_until_the_phone_cools, "Anime4K waits until the phone cools down"))
                    applyEngineLevel(exoPlayer, engineHeight, upscale = engineUpscale, previewing = true)
                },
                onPreview = {
                    if (!chain.lastHadGrade && !dev.asfakul.yumeiro.player.PictureLook.live.grade.neutral)
                        applyEngineLevel(exoPlayer, engineHeight, upscale = engineUpscale, previewing = true)
                    // Paused: redraw the frame so the change is visible without pressing play.
                    if (!exoPlayer.isPlaying && exoPlayer.playbackState == androidx.media3.common.Player.STATE_READY)
                        exoPlayer.seekTo(exoPlayer.currentPosition)
                },
                onDismiss = {
                    chrome.showEnhanceSheet = false
                    // Drop the preview-only pass so a neutral picture costs nothing.
                    if (chain.lastHadGrade && dev.asfakul.yumeiro.player.PictureLook.live.grade.neutral)
                        applyEngineLevel(exoPlayer, engineHeight, upscale = engineUpscale)
                },
            )
        }
        // A4K-3: next episode / another title in the same player → that title's picture settings; HDR track → no effects.
        LaunchedEffect(video.id) {
            val key = dev.asfakul.yumeiro.player.PictureLook.titleKey(video.title)
            if (dev.asfakul.yumeiro.player.PictureLook.title.value != key) {
                dev.asfakul.yumeiro.player.PictureLook.setTitle(key)
                applyEngineLevel(exoPlayer, engineHeight, upscale = engineUpscale)
            }
        }
        DisposableEffect(exoPlayer) {
            var lastHdr = false
            val l = object : androidx.media3.common.Player.Listener {
                override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
                    val h = dev.asfakul.yumeiro.player.PictureChain.isHdr(exoPlayer)
                    if (h != lastHdr) {
                        lastHdr = h
                        if (dev.asfakul.yumeiro.stream.StreamMediaFactory.usedEffects(exoPlayer)) applyEngineLevel(exoPlayer, engineHeight, upscale = engineUpscale)
                    }
                }
            }
            exoPlayer.addListener(l)
            onDispose { exoPlayer.removeListener(l) }
        }
        if (chrome.showSleepSheet) {
            val t = dev.asfakul.yumeiro.player.VideoSleepTimer.timer
            dev.asfakul.yumeiro.ui.screens.player.SleepTimerSheet(
                state = sleepState,
                onStart = t::start,
                onEndOfTrack = t::endOfTrack,
                onExtend = t::extend,
                onCancel = t::cancel,
                onDismiss = { chrome.showSleepSheet = false },
                subject = tr(R.string.video, "Video"),
                endLabel = tr(R.string.end_of_this_video, "End of this video"),
                endIcon = androidx.compose.material.icons.Icons.Default.Movie,
            )
        }
        if (chrome.showSpeedDialog) {
            PlaybackSpeedDialog(
                currentSpeed = currentSpeed,
                onSpeedSelect = { speed ->
                    changeSpeed(speed, permanent = true)
                    showToast(tr(R.string.speed_x, "Speed: %1\$sx", currentSpeed))
                },
                onDismiss = { chrome.showSpeedDialog = false }
            )
        }

        if (chrome.showAspectRatioDialog) {
            AspectRatioDialog(
                currentResizeMode = resizeMode,
                onResizeModeSelect = { mode, label ->
                    resizeMode = mode
                    PlayerSettings.setResizeMode(context, mode)
                    videoZoom = dev.asfakul.yumeiro.player.VideoZoom.State()
                    showToast(tr(R.string.aspect, "Aspect: %1\$s", label))
                },
                onDismiss = { chrome.showAspectRatioDialog = false },
                zoomScale = videoZoom.scale,
                onZoom = if (docked) null else ({ dir ->
                    videoZoom = dev.asfakul.yumeiro.player.VideoZoom.button(videoZoom, dir, playerAreaSize.width.toFloat(), playerAreaSize.height.toFloat())
                    if (dev.asfakul.yumeiro.BuildConfig.DEBUG) android.util.Log.i("YuAspect", "zoom $dir -> ${videoZoom.scale}")
                }),
            )
        }

        if (chrome.showAudioTrackDialog) {
            AudioTrackDialog(
                audioTracks = audioTracksList,
                onSelectTrack = { groupIndex, trackIndex -> switchAudio(groupIndex, trackIndex) },
                onDismiss = { chrome.showAudioTrackDialog = false },
                // 22-Dec #1: AI dub is found where people look for a dub, next to the audio tracks.
                onAiDub = {
                    chrome.showAudioTrackDialog = false
                    chrome.autoSubsDub = true
                    chrome.showAutoSubsDialog = true
                },
                // 22-Dec #22: a made / loaded subtitle is on → the AI dub track plays at once.
                dubReady = exoPlayer is androidx.media3.exoplayer.ExoPlayer &&
                    dev.asfakul.yumeiro.subtitles.dub.DubFollow.sourceOf(exoPlayer.currentTracks, externalSubs) != null,
            )
        }

        if (chrome.showSubtitleDialog) androidx.compose.runtime.CompositionLocalProvider(
            LocalTimeBySpeech provides timeBySpeech,
        ) {
            SubtitleOptionsDialog(
                subtitleTracks = subtitleTracksList,
                isSubtitlesDisabled = isSubtitlesDisabled,
                externalSubtitleName = externalSubtitleName,
                subtitleDelayMs = subtitleDelayMs,
                onPickExternalFile = {
                    subtitlePickerLauncher.launch(
                        arrayOf("*/*", "text/plain", "application/x-subrip", "text/vtt")
                    )
                },
                onSearchOnline = {
                    chrome.showSubtitleDialog = false
                    // r50 item 8: a stream's own subtitle search (every site, language and country filters) when there is one.
                    PlayerSubtitleHooks.searchOnline.value?.invoke() ?: run { chrome.showOnlineSubtitleDialog = true }
                },
                onTranslate = {
                    chrome.showSubtitleDialog = false
                    chrome.showTranslateDialog = true
                },
                onAutoSubs = {
                    chrome.showSubtitleDialog = false
                    chrome.autoSubsDub = false
                    chrome.showAutoSubsDialog = true
                },
                onSelectInternalTrack = { groupIndex, trackIndex ->
                    isSubtitlesDisabled = false
                    val tracks = exoPlayer.currentTracks
                    if (groupIndex in 0 until tracks.groups.size) {
                        val group = tracks.groups[groupIndex]
                        val override = TrackSelectionOverride(group.mediaTrackGroup, trackIndex)
                        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                            .buildUpon()
                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                            .setOverrideForType(override)
                            .build()
                        showToast(tr(R.string.selected_subtitle_track, "Selected subtitle track"))
                    }
                },
                onDisableSubtitles = {
                    isSubtitlesDisabled = true
                    exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                        .buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                        .build()
                    showToast(tr(R.string.subtitles_turned_off, "Subtitles turned off"))
                },
                moreFromSource = lateSubs.map { sub ->
                    sub.language to {
                        lateSubs = lateSubs - sub
                        addExternalSubtitle(Uri.parse(sub.url), dev.asfakul.yumeiro.online.OnlinePlayback.subtitleMime(sub.url),
                            dev.asfakul.yumeiro.online.OnlinePlayback.languageTag(sub.language) ?: "und", sub.language)
                    }
                },
                onAdjustDelay = { newDelayMs ->
                    subtitleDelayMs = newDelayMs
                    applySubtitleDelay(newDelayMs)
                    showToast(tr(R.string.subtitle_delay_ms, "Subtitle delay: %1\$s ms", if (newDelayMs >= 0) "+$newDelayMs" else "$newDelayMs"))
                },
                onOpenStyle = { chrome.showSubtitleDialog = false; chrome.showSubtitleStyleDialog = true },
                onDismiss = { chrome.showSubtitleDialog = false }
            )
        }

        if (chrome.showSubtitleStyleDialog) {
            SubtitleStyleDialog(onDismiss = { chrome.showSubtitleStyleDialog = false })
        }

        if (chrome.showOnlineSubtitleDialog) {
            OnlineSubtitleDialog(
                videoTitle = video.title,
                videoUri = video.uri,
                onLoaded = { sub ->
                    chrome.showOnlineSubtitleDialog = false
                    addExternalSubtitle(sub.uri, sub.mimeType, sub.language, sub.label)
                    showToast(tr(R.string.subtitle_loaded, "Subtitle loaded: %1\$s", sub.label))
                    if (chrome.translateAfterSearch) { chrome.translateAfterSearch = false; chrome.showTranslateDialog = true }
                },
                onDismiss = {
                    chrome.showOnlineSubtitleDialog = false
                    if (chrome.translateAfterSearch) { chrome.translateAfterSearch = false; chrome.showTranslateDialog = true }
                }
            )
        }

        if (chrome.showTranslateDialog) {
            // r53 item 24: "Search subtitles online" inside the translation: the subtitle picked there is loaded and
            // becomes the translation's source, and the translation comes back.
            TranslateSearchHook(chrome) // r59 (FINAL-49): own function, outside this one's register budget
            // R28 item 6: any video can be translated, not only online episodes. Online ones keep their session
            // (its tracks and episode); everything else is searched by its file / post name, and a subtitle the
            // person loaded (file or "Search online") is the English source when it is English.
            val deliverSub = androidx.compose.runtime.rememberUpdatedState { sub: dev.asfakul.yumeiro.online.OnlineSubtitle ->
                if (externalSubs.none { it.uri.toString() == sub.url }) {
                    addExternalSubtitle(Uri.parse(sub.url), dev.asfakul.yumeiro.online.OnlinePlayback.subtitleMime(sub.url),
                        dev.asfakul.yumeiro.online.OnlinePlayback.languageTag(sub.language) ?: "und", sub.language)
                }
            }
            dev.asfakul.yumeiro.ui.screens.online.TranslateSubtitlesDialog(
                positionMs = { exoPlayer.currentPosition },
                subject = {
                    if (video.id.startsWith("online:")) dev.asfakul.yumeiro.subtitles.translate.SubtitleTranslate.subjectOf(dev.asfakul.yumeiro.online.OnlineSession.state.value)
                    else {
                        val id = video.id
                        val loaded = externalSubs.map { c ->
                            val en = c.language == "en" || c.language == "eng" || c.language?.startsWith("en-") == true
                            dev.asfakul.yumeiro.online.OnlineSubtitle(if (en) "English" else c.label?.toString() ?: c.language ?: "", c.uri.toString(), emptyMap(),
                                auto = c.label?.toString()?.contains("(translated)") == true || c.label?.toString()?.contains("romanised") == true)
                        }
                        dev.asfakul.yumeiro.subtitles.translate.SubtitleTranslate.subjectForVideo(id, video.title, loaded,
                            deliver = { deliverSub.value(it) },
                            isCurrent = { dev.asfakul.yumeiro.subtitles.translate.SubtitleTranslate.playerVideo == id })
                    }
                },
                onDismiss = { chrome.showTranslateDialog = false },
            )
        }

        // #109 item 5: subtitles made from the video's speech; kept ones come back when the video has none.
        val deliverAuto = androidx.compose.runtime.rememberUpdatedState { sub: dev.asfakul.yumeiro.online.OnlineSubtitle ->
            if (externalSubs.none { it.uri.toString() == sub.url }) {
                addExternalSubtitle(Uri.parse(sub.url), dev.asfakul.yumeiro.online.OnlinePlayback.subtitleMime(sub.url),
                    dev.asfakul.yumeiro.online.OnlinePlayback.languageTag(sub.language) ?: "und", sub.language)
            }
        }
        val autoKey = remember(video.id) { autoSubsKey(video.id) }
        AutoSubsRestore(exoPlayer, autoKey, hasExternal = { externalSubs.isNotEmpty() }) { deliverAuto.value(it) }
        if (chrome.showAutoSubsDialog) {
            AutoSubsDialog(autoKey, video.uri, deliver = { deliverAuto.value(it) }, onDismiss = { chrome.showAutoSubsDialog = false },
                dubMode = if (chrome.autoSubsDub) DubMode(hasSubtitle = externalSubs.isNotEmpty()) else null)
        }

        if (chrome.showVideoInfoDialog) {
            VideoInfoDialog(
                video = video,
                videoFormat = activeVideoFormat,
                audioFormat = activeAudioFormat,
                onDismiss = { chrome.showVideoInfoDialog = false },
                health = if (isNetworkStream) ({ healthMonitor.snapshot() }) else null,
                dnsSource = { host ->
                    when (SmartDns.lastSourceFor(host)) {
                        DnsSource.SYSTEM -> tr(R.string.system_dns, "System DNS")
                        DnsSource.ALTERNATIVE -> NetworkSettings.dns.value.let { "${it.provider.label} · ${it.transport.label}" }
                        null -> null
                    }
                },
            )
        }
        }
    }
    }
    playerSurface()
    if (docked) {
        val dockHandle = remember(lease) {
            PlayerHandle(positionMs = { exoPlayer.currentPosition }, durationMs = { exoPlayer.duration.takeIf { it > 0 } ?: 0L }, seekTo = { seekPlayer(it, allowSwitch = false) }, pause = { exoPlayer.pause() }, selectAudio = { k -> selectAudioByKey(k) })
        }
        Column(Modifier.fillMaxWidth().weight(1f).testTag("watch_page")) {
            dev.asfakul.yumeiro.ui.theme.AppThemeLayer {
                // r44 N1: the watch page under the player wears the title's poster colours (wash + glow), as its details page does.
                Column(Modifier.fillMaxSize().pageBackground()) { watchPage?.invoke(this, dockHandle) }
            }
        }
    }
    }
}

/** r50 item 12: the user's seek step (Settings → Quality and audio → Seek step), 10 s by default. */
private val SEEK_STEP_MS: Long get() = dev.asfakul.yumeiro.player.VideoPrefs.seekStepMs()

/** r53 item 24: while the translation dialog is open, its "Search subtitles online" opens the subtitle search. */
@Composable
private fun TranslateSearchHook(chrome: PlayerChromeState) {
    androidx.compose.runtime.DisposableEffect(Unit) {
        PlayerSubtitleHooks.translateSearch.value = {
            chrome.showTranslateDialog = false
            PlayerSubtitleHooks.searchOnline.value?.invoke() ?: run { chrome.translateAfterSearch = true; chrome.showOnlineSubtitleDialog = true }
        }
        onDispose { PlayerSubtitleHooks.translateSearch.value = null }
    }
}

/**
 * r52 Q16 "Time by speech": lines the selected subtitle file up with the speech around the current position and hands
 * the found shift to [onShift]. r59 (FINAL-49): moved out of VideoPlayerModalContent (226 registers > 224).
 */
@Composable
private fun rememberTimeBySpeech(
    videoUri: String,
    exoPlayer: Player,
    subs: () -> List<MediaItem.SubtitleConfiguration>,
    toast: (String) -> Unit,
    onShift: (Long) -> Unit,
): TimeBySpeech {
    val context = LocalContext.current
    val scope = rememberCoroutineScope { kotlinx.coroutines.Dispatchers.Main.immediate }
    var busy by remember(videoUri) { mutableStateOf(false) }
    val currentOnShift by rememberUpdatedState(onShift)
    val currentToast by rememberUpdatedState(toast)
    return TimeBySpeech(busy) {
        val selected = exoPlayer.currentTracks.groups.firstOrNull { it.type == C.TRACK_TYPE_TEXT && it.isSelected }
            ?.let { g -> (0 until g.length).firstOrNull { g.isTrackSelected(it) }?.let { g.getTrackFormat(it).label } }
        val all = subs()
        val sub = all.firstOrNull { it.label != null && it.label == selected } ?: all.lastOrNull()
        if (sub == null || busy) {
            if (sub == null) currentToast(tr(R.string.time_by_speech_needs_file, "Time by speech works with subtitle files. Load one first"))
        } else {
            busy = true
            val pos = exoPlayer.currentPosition
            scope.launch {
                val shift = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    dev.asfakul.yumeiro.stream.SpeechAudio.findShift(context, videoUri, sub.uri, sub.language, pos)
                }
                busy = false
                if (shift == null) currentToast(tr(R.string.time_by_speech_failed, "Couldn't match the subtitles to the speech here"))
                else {
                    currentOnShift(shift)
                    currentToast(tr(R.string.subtitle_delay_ms, "Subtitle delay: %1\$s ms", if (shift >= 0) "+$shift" else "$shift"))
                }
            }
        }
    }
}

private fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    }
}.getOrNull()

/** Error text when every link of an online title was refused (401/403). */
internal fun onlineRefusedDetail(title: String): String =
    tr(R.string.every_source_for_this_video_refused, "Every source for this video refused playback (%1\$s). YumePlus already retried each link with browser, site and player ", title) +
        "headers, re-extracted fresh links and tried the site's own page. The host is blocking this title right now: retry later, " +
        "pick another episode, or update the extension under Online → Extensions."

/** True while the player is docked at the top of a watch page (not fullscreen / landscape / PiP). */
val LocalPlayerDocked = androidx.compose.runtime.staticCompositionLocalOf { false }

private const val AGE_NOTICE_FADE_MS = 250

@OptIn(UnstableApi::class)
private fun cueInUpperArea(cue: Cue): Boolean = when {
    cue.line == Cue.DIMEN_UNSET -> cue.bitmap != null
    cue.lineType == Cue.LINE_TYPE_NUMBER -> cue.line >= 0f
    else -> cue.line < 0.65f
}

@Composable
private fun PlaybackAgeNotice(
    video: VideoItem,
    episodeKey: String,
    sessionNoticeStarted: java.util.concurrent.atomic.AtomicLong?,
    detail: OnlineDetail?,
    playbackReady: Boolean,
    visible: Boolean,
    modifier: Modifier,
) {
    val context = LocalContext.current
    val profileId by Profiles.currentFlow.collectAsState()
    val page by TitlePagePrefs.state.collectAsState()
    var prefsReady by remember(profileId) { mutableStateOf(false) }
    LaunchedEffect(profileId) {
        TitlePagePrefs.init(context)
        prefsReady = true
    }
    if (!prefsReady || !page.ageRating) return

    val title = detail?.takeIf { it.kind in listOf(OnlineKind.ANIME, OnlineKind.SERIES, OnlineKind.MOVIE) }
    val advisory = rememberEpisodeAdvisory(title)
    val downloaded by produceState<AgeRating?>(null, video.id) {
        value = if (video.id.startsWith("download:")) withContext(Dispatchers.IO) {
            OnlineDownloads.ensureLoaded(context)
            val saved = OnlineDownloads.items.value.firstOrNull { it.id == video.id.removePrefix("download:") }
            AgeRating.from(saved?.let { OfflineMeta.get(context, it.api, it.titleUrl)?.contentRating })
        } else null
    }
    val rating = advisory.rating ?: downloaded ?: return

    val opacity = remember(episodeKey) { Animatable(0f) }
    var active by remember(episodeKey) { mutableStateOf(false) }
    var started by rememberSaveable(episodeKey) { mutableLongStateOf(0L) }
    LaunchedEffect(episodeKey, sessionNoticeStarted, playbackReady, visible) {
        active = false
        if (!visible || !playbackReady) return@LaunchedEffect
        val now = android.os.SystemClock.elapsedRealtime()
        if (sessionNoticeStarted != null) sessionNoticeStarted.compareAndSet(0L, now)
        else if (started == 0L) started = now
        val end = (sessionNoticeStarted?.get() ?: started) +
            dev.asfakul.yumeiro.cache.DataCache.Settings.duration(dev.asfakul.yumeiro.cache.DataCache.Settings.Notice.ANIME) * 1000L
        if (end - android.os.SystemClock.elapsedRealtime() <= 2 * AGE_NOTICE_FADE_MS) return@LaunchedEffect
        active = true
        opacity.animateTo(1f, tween(AGE_NOTICE_FADE_MS))
        delay((end - android.os.SystemClock.elapsedRealtime() - AGE_NOTICE_FADE_MS).coerceAtLeast(0))
        opacity.animateTo(0f, tween(AGE_NOTICE_FADE_MS))
        active = false
    }

    if (active && visible) {
        ViewerAdvisory(rating, advisory.descriptors,
            modifier.graphicsLayer { alpha = opacity.value }.testTag("video_age_notice"), overlay = true)
    }
}

@Composable
internal fun ViewerAdvisory(
    rating: AgeRating,
    descriptors: List<String>,
    modifier: Modifier = Modifier,
    overlay: Boolean = false,
    workType: String? = null,
) {
    val audience = listOfNotNull(workType, stringResource(rating.audience)).joinToString(" · ")
    val fallback = stringResource(rating.guidance)
    val guidance = remember(rating, descriptors, fallback) { rating.descriptionText(descriptors, fallback) }
    var expanded by remember(rating, guidance) { mutableStateOf(false) }
    val textStyle = androidx.compose.ui.text.TextStyle(
        shadow = if (overlay) androidx.compose.ui.graphics.Shadow(Color.Black, blurRadius = 5f) else null,
    )
    Row(
        modifier = modifier.then(
            if (overlay) Modifier.fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.75f))
                .windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                .padding(horizontal = 16.dp, vertical = 10.dp)
            else Modifier.clickable { expanded = true }.padding(vertical = 6.dp)
        ),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = if (overlay) Alignment.CenterVertically else Alignment.Top,
    ) {
        EpisodeAgeBadge(rating)
        Column {
            Text(audience, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                style = textStyle, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(guidance, color = Color.White.copy(alpha = 0.92f), fontSize = 12.sp, style = textStyle,
                maxLines = if (overlay) 2 else 1, overflow = TextOverflow.Ellipsis)
        }
    }
    if (expanded) androidx.compose.material3.AlertDialog(
        onDismissRequest = { expanded = false },
        title = { Text(rating.label + " · " + audience) },
        text = { Text(guidance) },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = { expanded = false }) {
                Text(stringResource(android.R.string.ok))
            }
        },
    )
}

@Composable
internal fun EpisodeAgeBadge(rating: AgeRating) {
    Text(rating.label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
        fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
        modifier = Modifier.background(Color(0xB04C4F55), androidx.compose.foundation.shape.RoundedCornerShape(4.dp))
            .padding(horizontal = 7.dp, vertical = 3.dp))
}

@Composable
internal fun rememberEpisodeAdvisory(title: OnlineDetail?): TitleFacts.Advisory {
    val context = LocalContext.current
    val initial = remember(title) {
        title?.let(TitleFacts::memoryAdvisory) ?: TitleFacts.Advisory(null)
    }
    val advisory by produceState(initial, title) {
        value = initial
        if (title != null && (title.kind in listOf(OnlineKind.ANIME, OnlineKind.SERIES, OnlineKind.MOVIE) || title.type.contains("anime", true))) {
            launch {
                TitleFacts.observeAge(title.api, title.url).collect { code ->
                    if (initial.rating == null) AgeRating.from(code)?.let { value = value.copy(rating = it) }
                }
            }
            val resolved = TitleFacts.loadAdvisory(context, title)
            value = TitleFacts.Advisory(resolved.rating ?: initial.rating, initial.descriptors.ifEmpty { resolved.descriptors })
        }
    }
    return advisory
}

/** What overlays (online controls, skip buttons) may read from / do to the player. */
class PlayerHandle(
    val positionMs: () -> Long,
    val durationMs: () -> Long,
    val seekTo: (Long) -> Unit,
    val pause: () -> Unit = {},
    /** Round 13: switches the audio track of the playing video to filter key / language; false when it has none. */
    val selectAudio: (String) -> Boolean = { false },
)


/** Tap-to-expand layer, play/pause + close and a thin progress line for the floating player. */
@Composable
private fun BoxScope.FloatingPlayerChrome(
    isPlaying: Boolean,
    progress: Float,
    onExpand: () -> Unit,
    onPlayPause: () -> Unit,
    onClose: () -> Unit,
) {
    Box(
        Modifier.matchParentSize()
            .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.45f), Color.Transparent, Color.Black.copy(alpha = 0.35f))))
            .clickable(onClick = onExpand)
            .testTag("floating_expand")
    )
    Row(Modifier.align(Alignment.TopEnd).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        IconButton(onClick = onPlayPause, modifier = Modifier.size(34.dp).testTag("floating_play_pause")) {
            Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, if (isPlaying) tr(R.string.pause, "Pause") else tr(R.string.play, "Play"), tint = Color.White)
        }
        IconButton(onClick = onClose, modifier = Modifier.size(34.dp).testTag("floating_close")) {
            Icon(Icons.Default.Close, stringResource(R.string.close), tint = Color.White)
        }
    }
    Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = 0.25f))) {
        Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(dev.asfakul.yumeiro.ui.theme.LocalMtPalette.current.accent))
    }
}

/** Short codec name for the audio menu. */
internal fun codecName(mime: String?): String? {
    val m = mime?.lowercase() ?: return null
    return when {
        "mp4a" in m || "aac" in m -> "AAC"
        "eac3-joc" in m -> tr(R.string.dolby_atmos, "Dolby Atmos")
        "eac3" in m || "ec-3" in m -> "E-AC-3"
        "ac3" in m || "ac-3" in m -> "AC-3"
        "true-hd" in m || "truehd" in m -> "TrueHD"
        "dts" in m -> "DTS"
        "opus" in m -> tr(R.string.opus, "Opus")
        "vorbis" in m -> tr(R.string.vorbis, "Vorbis")
        "flac" in m -> "FLAC"
        "mpeg" in m -> "MP3"
        else -> m.substringAfter('/').uppercase().take(10)
    }
}

/**
 * Round 2: renders an engine quality level from the playing stream. Lower levels are scaled down
 * on the GPU (media3 Presentation), the upper level is scaled up and sharpened with Anime4K.
 * [height] null = back to the source picture (keeping Anime4K if the user turned it on).
 * Video is briefly disabled and re-enabled so the renderer rebuilds its pipeline with the effects.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal fun applyEngineLevel(target: Player, height: Int?, upscale: Boolean, previewing: Boolean = false) {
    // r65: GPU effects (Anime4K, engine-made qualities, the picture grade) are Media3's; mpv plays without them.
    val player = target as? androidx.media3.exoplayer.ExoPlayer ?: return
    val prefs = dev.asfakul.yumeiro.player.VideoPrefs
    val fx = buildList<androidx.media3.common.Effect> {
        if (height != null) add(androidx.media3.effect.Presentation.createForHeight(height))
        // A4K-3: Anime4K × iterations, then the picture grade (nothing on HDR video).
        addAll(dev.asfakul.yumeiro.player.PictureChain.effects(upscale || prefs.anime4k.value, dev.asfakul.yumeiro.player.PictureChain.isHdr(player), previewing))
        // ROT-1: SurfaceView renderer only (TextureView turns the view). Media3 turns counter-clockwise.
        val turn = dev.asfakul.yumeiro.player.VideoRotation.gpuDegrees
        if (turn != 0) add(androidx.media3.effect.ScaleAndRotateTransformation.Builder().setRotationDegrees((360 - turn).toFloat()).build())
    }
    runCatching {
        // R15 (device run 43622442191: second level switch → picture froze, then ERROR_CODE_TIMEOUT on
        // both emulators). Media3 builds the effect graph only when the video renderer is enabled, so
        // the first time effects are attached the video track is re-selected to enable it again. Once
        // the graph exists, setVideoEffects re-registers the stream live; re-selecting the track on top
        // of a live graph stalled the playback thread until the surface detach timed out.
        val graphLive = dev.asfakul.yumeiro.stream.StreamMediaFactory.usedEffects(player)
        dev.asfakul.yumeiro.stream.StreamMediaFactory.setEffects(player, fx)
        dev.asfakul.yumeiro.player.PictureChain.syncFrameRate(player)
        if (!graphLive && fx.isNotEmpty()) {
            val p = player.trackSelectionParameters
            player.trackSelectionParameters = p.buildUpon().setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_VIDEO, true).build()
            player.trackSelectionParameters = p
        }
    }
}

/** DEX-REG-1: chrome / HUD / dialog flags of the video player, one remembered object (same snapshot state as before). */
internal class PlayerChromeState {
    var showSpeedDialog by mutableStateOf(false)
    var showAspectRatioDialog by mutableStateOf(false)
    var showAudioTrackDialog by mutableStateOf(false)
    var showSubtitleDialog by mutableStateOf(false)
    var showVideoInfoDialog by mutableStateOf(false)
    var showSubtitleStyleDialog by mutableStateOf(false)
    var showOnlineSubtitleDialog by mutableStateOf(false)
    /** R28 item 6: the subtitle translation card for this video. */
    var showTranslateDialog by mutableStateOf(false)
    /** #109 item 5: "Subtitles from speech". */
    var showAutoSubsDialog by mutableStateOf(false)
    /** 22-Dec #1: the same dialog opened as "AI dub" from the Audio menu (speech → subtitles → translation → voice). */
    var autoSubsDub by mutableStateOf(false)
    /** r53 item 24: the online search was opened from the translation; go back to it afterwards. */
    var translateAfterSearch by mutableStateOf(false)
    var showQualityDialog by mutableStateOf(false)
    var showSleepSheet by mutableStateOf(false)
    /** r34 item 2: the "Open in…" sheet. */
    var showOpenIn by mutableStateOf(false)
    /** r48 item 41. */
    var showTogether by mutableStateOf(false)
    var showEnhanceSheet by mutableStateOf(false)
    var isScrubHUDVisible by mutableStateOf(false)
    var scrubTargetTimeMs by mutableLongStateOf(0L)
    var scrubDeltaMs by mutableLongStateOf(0L)
    var scrubStartTimeMs by mutableLongStateOf(0L)
    var isDoubleTapRewindVisible by mutableStateOf(false)
    var isDoubleTapForwardVisible by mutableStateOf(false)
    var doubleTapHideJob by mutableStateOf<kotlinx.coroutines.Job?>(null)
    var toastMessage by mutableStateOf("")
    var isToastVisible by mutableStateOf(false)
    var toastJob by mutableStateOf<kotlinx.coroutines.Job?>(null)
    var isBrightnessHUDVisible by mutableStateOf(false)
    var isVolumeHUDVisible by mutableStateOf(false)
    var zoomHintVisible by mutableStateOf(false)
    var zoomHintJob by mutableStateOf<kotlinx.coroutines.Job?>(null)
    var isLockedUnlockPillVisible by mutableStateOf(false)
    /** ROT-1: clockwise turn of the picture, 0 / 90 / 180 / 270. */
    var rotation by mutableIntStateOf(0)
    /** The video [rotation] was set for; another video starts upright. */
    var rotationFor: String? = null
}

/** True when the player draws on a SurfaceView (Settings › Video renderer; Auto = SurfaceView on TV only). */
internal fun usesSurfaceRenderer(): Boolean = when (dev.asfakul.yumeiro.player.VideoPrefs.renderer.value) {
    dev.asfakul.yumeiro.player.VideoPrefs.Renderer.SURFACE -> true
    dev.asfakul.yumeiro.player.VideoPrefs.Renderer.TEXTURE -> false
    dev.asfakul.yumeiro.player.VideoPrefs.Renderer.AUTO -> dev.asfakul.yumeiro.Edition.isTv
}


/**
 * R28 item 35: when the resume notice ("Resumed at … · Start over") first showed for a video at a resume point,
 * so it leaves [SHOW_MS] later whatever recomposes, and once gone it does not come back for that open.
 * Pure timing → unit-tested ([now] is injectable).
 */
internal object ResumeNotice {
    const val SHOW_MS = 6_000L
    private val shownAt = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val done = java.util.concurrent.ConcurrentHashMap<String, Long>()
    @Volatile var now: () -> Long = { android.os.SystemClock.uptimeMillis() }

    fun key(videoId: String, positionMs: Long) = "$videoId@${positionMs / 1000}"
    fun mayShow(key: String): Boolean = !done.containsKey(key)
    /** The player for this open is gone. */
    fun forget(key: String) { shownAt.remove(key); done.remove(key) }
    fun markShown(key: String) { shownAt.putIfAbsent(key, now()) }
    /** True once the notice has been up for [SHOW_MS]; it is then recorded as done. */
    fun expired(key: String): Boolean {
        val at = shownAt[key] ?: return false
        if (now() - at < SHOW_MS) return false
        dismiss(key); return true
    }
    fun dismiss(key: String) { shownAt.remove(key); done[key] = now() }
    @androidx.annotation.VisibleForTesting internal fun resetForTests() { shownAt.clear(); done.clear(); now = { android.os.SystemClock.uptimeMillis() } }
}

/**
 * r48 items 6/13: below Android 15 a full-screen landscape video left a black band where the notch is (the default
 * cutout mode keeps content out of it while the bars are hidden). Full screen asks for the short edges; leaving it
 * puts back what the window had.
 */
internal object PlayerCutout {
    private var saved: Int? = null

    /** The cutout mode for [fullscreen], given the window's own [current] mode. Pure. */
    fun modeFor(fullscreen: Boolean, current: Int, saved: Int?): Int =
        if (fullscreen) android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES else saved ?: current

    fun apply(win: android.view.Window, fullscreen: Boolean) {
        if (android.os.Build.VERSION.SDK_INT < 28) return
        val cur = win.attributes.layoutInDisplayCutoutMode
        if (fullscreen && saved == null) saved = cur
        val want = modeFor(fullscreen, cur, saved)
        if (!fullscreen) saved = null
        if (cur != want) win.attributes = win.attributes.apply { layoutInDisplayCutoutMode = want }
    }
}

/** r50 items 6/13: when the full-screen player hides the system bars again. Pure, unit-tested (r50/PlayerR50Test). */
object PlayerImmersive {
    fun rehide(fullscreen: Boolean, inPip: Boolean, windowFocused: Boolean): Boolean = fullscreen && !inPip && windowFocused
}

/** r50 item 8: the online player's hooks into the shared subtitle dialog. */
object PlayerSubtitleHooks {
    /** Set by the online player while it is open: opens its own subtitle search panel. */
    val searchOnline = androidx.compose.runtime.mutableStateOf<(() -> Unit)?>(null)
    /** r53 item 24: set while the translation dialog is open: searches subtitle sites for its source, then comes back. */
    val translateSearch = androidx.compose.runtime.mutableStateOf<(() -> Unit)?>(null)
}
