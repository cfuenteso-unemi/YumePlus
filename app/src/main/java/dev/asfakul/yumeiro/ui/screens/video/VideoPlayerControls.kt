/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.video

import kotlinx.coroutines.ensureActive

import kotlinx.coroutines.flow.collectLatest

import androidx.compose.ui.graphics.asImageBitmap

import dev.asfakul.yumeiro.stream.StreamRequest

import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import dev.asfakul.yumeiro.l10n.tr
import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.R
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import dev.asfakul.yumeiro.ui.theme.OnAccent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowBackIos
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Rotate90DegreesCw
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.ClosedCaptionDisabled
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPicture
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.SubtitlesOff
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.animation.core.animateFloat
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.data.model.VideoItem
import dev.asfakul.yumeiro.ui.components.formatDuration
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.yuRound

enum class ScreenOrientationOption {
    SENSOR,
    LANDSCAPE,
    PORTRAIT
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun VideoPlayerTopBar(
    video: VideoItem,
    currentSpeed: Float,
    isPipSupported: Boolean,
    onBackClick: () -> Unit,
    onAudioTrackClick: () -> Unit,
    onSubtitleClick: () -> Unit,
    onSpeedClick: () -> Unit,
    onSpeedLongClick: () -> Unit = {},
    captionsOn: Boolean = true,
    onCaptionsToggle: () -> Unit = {},
    onAspectRatioClick: () -> Unit,
    onPipClick: () -> Unit,
    onInfoClick: () -> Unit,
    onLockClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Current quality ("Auto · 720p", "1080p"); the quality button shows only when set. */
    qualityLabel: String? = null,
    onQualityClick: () -> Unit = {},
    /** Docked watch-page player (small 16:9 box): slimmer bar, no subtitle line. */
    compact: Boolean = false,
    /** R17: time left on the video sleep timer ("12:30", "End of this video"), or null when off. */
    sleepLabel: String? = null,
    onSleepTimerClick: () -> Unit = {},
    /** r34 item 2: "Open in" (VLC, mpv, MX, a browser, another app, copy link); null hides it. */
    onOpenInClick: (() -> Unit)? = null,
    /** A4K-2: the active Anime4K profile ("Off", "Balanced · Sharpen", ...) and the sheet that switches it. */
    enhanceLabel: String? = null,
    onEnhanceClick: () -> Unit = {},
    /** ROT-1: clockwise turn of the picture (0, 90, 180, 270) and the button that adds 90°. */
    rotationDegrees: Int = 0,
    onRotateClick: () -> Unit = {},
    onRotateReset: () -> Unit = {},
    /** r37 item 21: the actions sit in [VideoPlayerActionRow] under the seek bar; the top bar keeps Back and the title. */
    actionsBelow: Boolean = false,
    /** r48 item 41: "Watch together" in the More menu (null = not offered). */
    onTogetherClick: (() -> Unit)? = null,
    /** r55 item 21: the playing stream's media badges (1080p, HEVC, 10-bit, HDR, AAC 5.1); see MediaBadges. */
    badges: List<String> = emptyList(),
) {
    // OL-7: the buttons get exactly the room they use, at the trailing edge; the title takes the rest.
    val aligned = dev.asfakul.yumeiro.FeatureFlags.isOn(dev.asfakul.yumeiro.FeatureFlags.Flag.PLAYER_TOPBAR_ALIGN)
    // OL-7-EDGE: icon buttons already carry a 4 dp inset (40 dp inside their 48 dp touch target), so the bar
    // uses Material 3's 4 dp app-bar side padding; with 12 dp the More icon sat 16 dp (icon 25 dp) from the edge.
    val edgeDp = if (compact || (aligned && dev.asfakul.yumeiro.FeatureFlags.isOn(dev.asfakul.yumeiro.FeatureFlags.Flag.PLAYER_TOPBAR_EDGE))) 4f else 12f
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
    val buttonsMaxDp = TopBarFit.buttonsWidth(maxWidth.value, compact, edgeDp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = if (actionsBelow && !compact) 16.dp else edgeDp.dp, vertical = if (compact) 0.dp else 10.dp),
        // r55 item 21: Back, the title pill and the tools line up on their centres; the badges hang under the pill.
        verticalAlignment = if (compact) Alignment.CenterVertically else Alignment.Top
    ) {
        // r42: the full-screen bar follows AnymeX's top controls: a 48 dp primary Back tile (26 dp rounded arrow,
        // 18 dp corners), the title at 14 sp w600, and accent info chips under it (12 sp, 8 dp corners).
        val anymex = !compact
        if (anymex) {
            PlayerTile(
                icon = Icons.AutoMirrored.Rounded.ArrowBackIos,
                description = stringResource(R.string.close_player),
                onClick = onBackClick,
                tag = "video_player_back_btn",
                kind = PlayerKit.Kind.PRIMARY,
                slot = ActionRowSize.Width,
            )
        } else IconButton(
            onClick = onBackClick,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(40.dp)
                .testTag("video_player_back_btn")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.close_player),
                tint = Color.White,
                modifier = Modifier.size(24.dp)
            )
        }

        Spacer(modifier = Modifier.width(if (anymex) 8.dp else 6.dp))

        if (anymex) {
            // r55 item 21: the title is one glass pill with an info mark (tap: video details), the media badges under it.
            Column(modifier = Modifier.weight(1f)) {
                Box(Modifier.height(ActionRowSize.Height * PlayerKit.scale(dev.asfakul.yumeiro.Edition.isTv)), contentAlignment = Alignment.CenterStart) {
                    PlayerTitlePill(video.title, onInfoClick)
                }
                Row(
                    Modifier.padding(top = 6.dp, start = 4.dp).testTag("video_player_badges"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    val shown = badges.ifEmpty { listOfNotNull(video.resolution.takeIf { it.isNotBlank() }) }
                    shown.forEachIndexed { i, b -> PlayerInfoChip(b, if (i == 0) "video_player_chip_quality" else "video_player_badge_$i") }
                    if (video.folderName.isNotBlank()) PlayerInfoChip(video.folderName, "video_player_chip_folder", Modifier.weight(1f, fill = false))
                    PlayerStatusChips()
                }
            }
        } else Column(modifier = Modifier.weight(1f)) {
            Text(
                text = video.title,
                style = MaterialTheme.typography.labelLarge,
                color = TextPrimary,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("video_player_title")
            )
        }
        // r52 Q14: the slim docked bar has no chip line; the clock and battery sit after the title.
        if (!anymex) Row(Modifier.padding(start = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) { PlayerStatusChips() }

        if (actionsBelow && PlayerActionRowPlan.active(compact)) {
            // A running sleep timer stays visible at the top while its button is down in the row.
            if (sleepLabel != null) Text(sleepLabel, color = SpotifyGreen, style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 14.dp).testTag("video_sleep_dot"))
            // r42: the online player's tools tray sits at the end of this row; keep the title clear of it.
            val reserve by PlayerTopReserve.width
            // r44 N14: subtitles, PiP and lock sit level with the title (AnymeX's top bar), next to the online
            // player's Sources, Subtitles, Cast and Download. The online tray has its own Subtitles, so only CC here.
            val order by dev.asfakul.yumeiro.player.VideoPrefs.controls.collectAsState()
            val hidden by dev.asfakul.yumeiro.player.VideoPrefs.hidden.collectAsState()
            val top = remember(order, hidden, isPipSupported, reserve > 0.dp) {
                PlayerActionRowPlan.at(PlayerActionRowPlan.items(order, hidden, false, isPipSupported, false, false, false), PlayerActionRowPlan.Place.TOP)
            }
            val topRoom = PlayerActionRowPlan.topRoom(androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp)
            if (top.isNotEmpty() && topRoom) {
                Spacer(Modifier.width(8.dp))
                PlayerTray(Modifier.testTag("video_top_tools")) {
                    top.forEach { i ->
                        when (i) {
                            PlayerActionRowPlan.Item.SUBTITLES -> PlayerTile(if (captionsOn) Icons.Rounded.Subtitles else Icons.Rounded.SubtitlesOff, stringResource(R.string.subtitles), onSubtitleClick, PlayerActionRowPlan.tag(i),
                                active = captionsOn, slot = ActionRowSize.Width, slotHeight = ActionRowSize.Height, onLongClick = onCaptionsToggle,
                                longLabel = if (captionsOn) tr(R.string.turn_captions_off, "Turn captions off") else tr(R.string.turn_captions_on, "Turn captions on"))
                            PlayerActionRowPlan.Item.CAPTIONS -> PlayerTile(if (captionsOn) Icons.Rounded.ClosedCaption else Icons.Rounded.ClosedCaptionDisabled,
                                if (captionsOn) tr(R.string.turn_captions_off, "Turn captions off") else tr(R.string.turn_captions_on, "Turn captions on"),
                                onCaptionsToggle, PlayerActionRowPlan.tag(i), active = captionsOn, slot = ActionRowSize.Width, slotHeight = ActionRowSize.Height)
                            PlayerActionRowPlan.Item.PIP -> PlayerTile(Icons.Rounded.PictureInPicture, tr(R.string.picture_in_picture_2, "Picture-in-picture"), onPipClick, PlayerActionRowPlan.tag(i), slot = ActionRowSize.Width, slotHeight = ActionRowSize.Height)
                            PlayerActionRowPlan.Item.LOCK -> PlayerTile(Icons.Rounded.LockOpen, tr(R.string.lock_controls, "Lock controls"), onLockClick, PlayerActionRowPlan.tag(i), slot = ActionRowSize.Width, slotHeight = ActionRowSize.Height)
                            else -> {}
                        }
                    }
                }
            }
            if (reserve > 0.dp) Spacer(Modifier.width(reserve + 8.dp))
            return@Row
        }

        Spacer(modifier = Modifier.width(6.dp))

        // R17: the buttons that fit, in the user's order, then More (the rest + sleep timer).
        // Before, this row scrolled sideways with no hint, so on a portrait phone Speed, PiP, Info
        // and Lock were off-screen (Group 3 proposal). See TopBarFit.
        val order by dev.asfakul.yumeiro.player.VideoPrefs.controls.collectAsState()
        val hidden by dev.asfakul.yumeiro.player.VideoPrefs.hidden.collectAsState()
        val visible = remember(order, hidden, qualityLabel != null, isPipSupported) {
            order.filter { c ->
                c !in hidden &&
                    (c != dev.asfakul.yumeiro.player.VideoPrefs.Control.QUALITY || qualityLabel != null) &&
                    (c != dev.asfakul.yumeiro.player.VideoPrefs.Control.PIP || isPipSupported)
            }
        }
        BoxWithConstraints(
            modifier = if (aligned) Modifier.widthIn(max = buttonsMaxDp.dp).testTag("video_top_buttons")
            else Modifier.weight(1.4f, fill = false)
        ) {
            val fit = TopBarFit.split(visible, maxWidth.value, qualityLabel)
            // OWN-19: the full-screen bar keeps only the main buttons; the docked bar is already small.
            // PC-1: how many stay on the bar is the user's (Settings > Video player > Player controls), default 3.
            val barCount by dev.asfakul.yumeiro.player.VideoPrefs.barCount.collectAsState()
            val split = if (!compact && dev.asfakul.yumeiro.FeatureFlags.isOn(dev.asfakul.yumeiro.FeatureFlags.Flag.PLAYER_ESSENTIALS)) TopBarFit.essentials(fit, barCount) else fit
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(TopBarFit.GAP_DP.dp)
            ) {
                split.inline.forEach { control ->
                when (control) {
                    dev.asfakul.yumeiro.player.VideoPrefs.Control.QUALITY -> {
                        // Video quality (adaptive streams with several variants)
                        if (qualityLabel != null) {
                            Surface(
                                shape = yuRound(6),
                                color = Color.White.copy(alpha = 0.14f),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(yuRound(6))
                                    .clickable(onClick = onQualityClick)
                                    .testTag("video_quality_btn")
                            ) {
                                Text(
                                    text = qualityLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                    dev.asfakul.yumeiro.player.VideoPrefs.Control.AUDIO -> {
                        // Audio track
                        IconButton(
                            onClick = onAudioTrackClick,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("video_audio_track_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Audiotrack,
                                contentDescription = stringResource(R.string.audio_tracks),
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    dev.asfakul.yumeiro.player.VideoPrefs.Control.SUBTITLES -> {
                        // r50 item 8: one Subtitles button (tap: tracks, Off, search; long press: captions on / off).
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(androidx.compose.foundation.shape.CircleShape)
                                .combinedClickable(
                                    onClick = onSubtitleClick,
                                    onLongClick = onCaptionsToggle,
                                    onLongClickLabel = if (captionsOn) tr(R.string.turn_captions_off, "Turn captions off") else tr(R.string.turn_captions_on, "Turn captions on"),
                                )
                                .testTag("video_subtitle_btn"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (captionsOn) Icons.Rounded.Subtitles else Icons.Rounded.SubtitlesOff,
                                contentDescription = stringResource(R.string.subtitles) + ", " + (if (captionsOn) tr(R.string.captions_on, "Captions on") else tr(R.string.captions_off, "Captions off")),
                                tint = if (captionsOn) Color.White else Color.White.copy(alpha = 0.55f),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    dev.asfakul.yumeiro.player.VideoPrefs.Control.SPEED -> {
                        // Speed
                        // P-2X: tap opens the speed list; long press (touch or a held OK key) switches 1x / 2x.
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(androidx.compose.foundation.shape.CircleShape)
                                .combinedClickable(
                                    onClick = onSpeedClick,
                                    onLongClick = onSpeedLongClick,
                                    onLongClickLabel = tr(R.string.switch_between_1x_and_2x, "Switch between 1x and 2x"),
                                    role = androidx.compose.ui.semantics.Role.Button,
                                )
                                .padding(horizontal = 8.dp, vertical = 8.dp)
                                .testTag("video_speed_btn"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.Speed,
                                    contentDescription = stringResource(R.string.speed),
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(2.dp))
                                Text(
                                    text = "${currentSpeed}x",
                                    color = SpotifyGreen,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }
                    dev.asfakul.yumeiro.player.VideoPrefs.Control.ASPECT -> {
                        // Aspect ratio
                        IconButton(
                            onClick = onAspectRatioClick,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("video_aspect_ratio_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AspectRatio,
                                contentDescription = stringResource(R.string.aspect_ratio),
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    dev.asfakul.yumeiro.player.VideoPrefs.Control.PIP -> {
                        // PiP mode
                        if (isPipSupported) {
                            IconButton(
                                onClick = onPipClick,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("video_pip_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PictureInPicture,
                                    contentDescription = stringResource(R.string.picture_in_picture),
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                    dev.asfakul.yumeiro.player.VideoPrefs.Control.INFO -> {
                        // Video details
                        IconButton(
                            onClick = onInfoClick,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("video_info_btn")
                        ) {
                            Icon(
                                imageVector = androidx.compose.material.icons.Icons.Outlined.Movie,
                                contentDescription = stringResource(R.string.video_details),
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    dev.asfakul.yumeiro.player.VideoPrefs.Control.ROTATE -> {
                        IconButton(
                            onClick = onRotateClick,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("video_rotate_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Rotate90DegreesCw,
                                contentDescription = if (rotationDegrees == 0) tr(R.string.rotate_video, "Rotate video") else "Rotate video, now ${rotationDegrees} degrees",
                                tint = if (rotationDegrees == 0) Color.White else SpotifyGreen,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    dev.asfakul.yumeiro.player.VideoPrefs.Control.MUTE -> {
                        // r73 item 51: Mute / Unmute (hidden until added in Settings › Player controls).
                        val muted by dev.asfakul.yumeiro.player.PlayerMute.on.collectAsState()
                        IconButton(
                            onClick = { dev.asfakul.yumeiro.player.PlayerMute.toggle(dev.asfakul.yumeiro.player.VideoSleepTimer.currentPlayer()) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("video_mute_btn")
                        ) {
                            Icon(
                                imageVector = if (muted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                                contentDescription = if (muted) tr(R.string.unmute, "Unmute") else tr(R.string.mute, "Mute"),
                                tint = if (muted) SpotifyGreen else Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    dev.asfakul.yumeiro.player.VideoPrefs.Control.LOCK -> {
                        // Lock screen
                        IconButton(
                            onClick = onLockClick,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("video_screen_lock_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LockOpen,
                                contentDescription = stringResource(R.string.lock_controls),
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
                }
                VideoPlayerMoreMenu(
                    overflow = split.overflow,
                    qualityLabel = qualityLabel,
                    currentSpeed = currentSpeed,
                    captionsOn = captionsOn,
                    sleepLabel = sleepLabel,
                    onQualityClick = onQualityClick,
                    onAudioTrackClick = onAudioTrackClick,
                    onCaptionsToggle = onCaptionsToggle,
                    onSubtitleClick = onSubtitleClick,
                    onSpeedClick = onSpeedClick,
                    onAspectRatioClick = onAspectRatioClick,
                    onPipClick = onPipClick,
                    onInfoClick = onInfoClick,
                    onLockClick = onLockClick,
                    onSleepTimerClick = onSleepTimerClick,
                    onOpenInClick = onOpenInClick,
                    enhanceLabel = enhanceLabel,
                    onEnhanceClick = onEnhanceClick,
                    rotationDegrees = rotationDegrees,
                    onRotateClick = onRotateClick,
                    onRotateReset = onRotateReset,
                    onTogetherClick = onTogetherClick,
                )
            }
        }
    }
    }
}

/**
 * r55 item 21: the title in one glass pill: an info mark, then the title on one line. On a phone a tap opens the same
 * video details as More > Details; on TV it is not a focus stop (D-pad order unchanged). 44 dp high (53 dp on TV).
 */
@Composable
internal fun PlayerTitlePill(title: String, onInfoClick: () -> Unit) {
    val k = PlayerKit.scale(dev.asfakul.yumeiro.Edition.isTv)
    val source = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(50)
    // TV: the pill is not a focus stop, so the D-pad walks the top row exactly as before (Details stays in More).
    val tv = dev.asfakul.yumeiro.Edition.isTv
    Row(
        Modifier.height(PlayerKit.TitlePillHeight * k)
            .playerGlass(shape, focused)
            .then(if (tv) Modifier else Modifier.clickable(interactionSource = source, indication = null, role = androidx.compose.ui.semantics.Role.Button, onClick = onInfoClick))
            .padding(start = if (tv) 18.dp else 12.dp, end = 18.dp)
            .testTag("video_player_title_pill"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!tv) {
            Icon(Icons.Rounded.Info, contentDescription = stringResource(R.string.video_details), tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(20.dp * k))
            Spacer(Modifier.width(10.dp))
        }
        Text(
            text = title,
            color = Color.White,
            fontWeight = FontWeight.SemiBold,
            fontSize = playerSp(PlayerKit.TitleText) * k,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.testTag("video_player_title"),
        )
    }
}

/** R17: the More button at the end of the top row and its labelled menu (see [TopBarFit]). */
@Composable
private fun VideoPlayerMoreMenu(
    overflow: List<dev.asfakul.yumeiro.player.VideoPrefs.Control>,
    qualityLabel: String?,
    currentSpeed: Float,
    captionsOn: Boolean,
    sleepLabel: String?,
    onQualityClick: () -> Unit,
    onAudioTrackClick: () -> Unit,
    onCaptionsToggle: () -> Unit,
    onSubtitleClick: () -> Unit,
    onSpeedClick: () -> Unit,
    onAspectRatioClick: () -> Unit,
    onPipClick: () -> Unit,
    onInfoClick: () -> Unit,
    onLockClick: () -> Unit,
    onSleepTimerClick: () -> Unit,
    onOpenInClick: (() -> Unit)? = null,
    enhanceLabel: String? = null,
    onEnhanceClick: () -> Unit = {},
    rotationDegrees: Int = 0,
    onRotateClick: () -> Unit = {},
    onRotateReset: () -> Unit = {},
    onTogetherClick: (() -> Unit)? = null,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(
            onClick = { open = true },
            modifier = Modifier.minimumInteractiveComponentSize().testTag("video_more_btn")
        ) {
            Box {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = if (sleepLabel != null) tr(R.string.more_options_sleep_timer_on, "More options, sleep timer on") else tr(R.string.more_options, "More options"),
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
                // A running sleep timer is visible without opening the menu.
                if (sleepLabel != null) Box(
                    Modifier.align(Alignment.TopEnd).size(7.dp).clip(CircleShape).background(SpotifyGreen).testTag("video_sleep_dot")
                )
            }
        }
        dev.asfakul.yumeiro.ui.components.YuMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.testTag("video_more_menu")) {
            @Composable
            fun item(label: String, tag: String, icon: androidx.compose.ui.graphics.vector.ImageVector, trailing: String? = null, onClick: () -> Unit) {
                dev.asfakul.yumeiro.ui.components.YuMenuItem(
                    text = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp)) },
                    trailingIcon = trailing?.let { t -> { Text(t, color = SpotifyGreen, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold) } },
                    onClick = { open = false; onClick() },
                    modifier = Modifier.testTag(tag),
                )
            }
            overflow.forEach { c ->
                when (c) {
                    dev.asfakul.yumeiro.player.VideoPrefs.Control.QUALITY ->
                        item(tr(R.string.quality, "Quality"), "video_quality_btn_menu", Icons.Rounded.HighQuality, qualityLabel, onQualityClick)
                    dev.asfakul.yumeiro.player.VideoPrefs.Control.AUDIO ->
                        item(tr(R.string.audio_tracks, "Audio tracks"), "video_audio_track_btn_menu", Icons.Rounded.Audiotrack, onClick = onAudioTrackClick)
                    dev.asfakul.yumeiro.player.VideoPrefs.Control.SUBTITLES -> {
                        item(if (captionsOn) tr(R.string.turn_captions_off, "Turn captions off") else tr(R.string.turn_captions_on, "Turn captions on"), "video_cc_btn_menu",
                            if (captionsOn) Icons.Rounded.ClosedCaptionDisabled else Icons.Rounded.ClosedCaption, onClick = onCaptionsToggle)
                        item(tr(R.string.subtitles, "Subtitles"), "video_subtitle_btn_menu", Icons.Rounded.Subtitles, onClick = onSubtitleClick)
                    }
                    dev.asfakul.yumeiro.player.VideoPrefs.Control.SPEED ->
                        item(tr(R.string.speed, "Speed"), "video_speed_btn_menu", Icons.Rounded.Speed, "${currentSpeed}x", onSpeedClick)
                    dev.asfakul.yumeiro.player.VideoPrefs.Control.ASPECT ->
                        item(tr(R.string.aspect_ratio, "Aspect ratio"), "video_aspect_ratio_btn_menu", Icons.Rounded.AspectRatio, onClick = onAspectRatioClick)
                    dev.asfakul.yumeiro.player.VideoPrefs.Control.PIP ->
                        item(tr(R.string.picture_in_picture_2, "Picture-in-picture"), "video_pip_btn_menu", Icons.Rounded.PictureInPicture, onClick = onPipClick)
                    dev.asfakul.yumeiro.player.VideoPrefs.Control.INFO ->
                        item(tr(R.string.video_details, "Video details"), "video_info_btn_menu", androidx.compose.material.icons.Icons.Outlined.Movie, onClick = onInfoClick)
                    dev.asfakul.yumeiro.player.VideoPrefs.Control.LOCK ->
                        item(tr(R.string.lock_controls, "Lock controls"), "video_screen_lock_btn_menu", Icons.Rounded.LockOpen, onClick = onLockClick)
                    dev.asfakul.yumeiro.player.VideoPrefs.Control.ROTATE ->
                        item(tr(R.string.rotate_video, "Rotate video"), "video_rotate_btn_menu", Icons.Rounded.Rotate90DegreesCw,
                            if (rotationDegrees == 0) null else "${rotationDegrees}°", onRotateClick)
                    dev.asfakul.yumeiro.player.VideoPrefs.Control.MUTE -> {
                        val muted = dev.asfakul.yumeiro.player.PlayerMute.on.collectAsState().value
                        item(if (muted) tr(R.string.unmute, "Unmute") else tr(R.string.mute, "Mute"), "video_mute_btn_menu",
                            if (muted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                            onClick = { dev.asfakul.yumeiro.player.PlayerMute.toggle(dev.asfakul.yumeiro.player.VideoSleepTimer.currentPlayer()) })
                    }
                }
            }
            // ROT-1d: a turned picture can be set upright from the menu in every player size (the reset pill
            // only fits the full-screen player), wherever Settings put the Rotate button.
            if (rotationDegrees != 0) item(tr(R.string.reset_rotation_2, "Reset rotation"), "video_rotate_reset_menu", Icons.Rounded.Rotate90DegreesCw, "${rotationDegrees}°", onRotateReset)
            if (overflow.isNotEmpty() || rotationDegrees != 0) HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
            item(tr(R.string.sleep_timer, "Sleep timer"), "video_sleep_timer_menu", Icons.Rounded.Bedtime, sleepLabel, onSleepTimerClick)
            if (enhanceLabel != null) item(tr(R.string.anime4k, "Anime4K"), "video_anime4k_menu", androidx.compose.material.icons.Icons.Rounded.AutoFixHigh, enhanceLabel, onEnhanceClick)
            if (onOpenInClick != null) item(tr(R.string.oi_open_in, "Open in…"), "video_open_in_menu", Icons.AutoMirrored.Rounded.OpenInNew, onClick = onOpenInClick)
            if (onTogetherClick != null) item(tr(R.string.watch_together, "Watch together"), "video_together_menu", Icons.Rounded.Groups, onClick = onTogetherClick)
            // r73 item 54: bookmarks of moments (online episodes and films).
            dev.asfakul.yumeiro.ui.screens.video.PlayerMomentHook.bookmark.value?.let { b ->
                item(tr(R.string.bookmark_this_moment, "Bookmark this moment"), "video_bookmark_menu", androidx.compose.material.icons.Icons.Rounded.BookmarkAdd, onClick = b)
            }
        }
    }
}

@Composable
fun VideoPlayerCenterControls(
    isPlaying: Boolean,
    onRewind10s: () -> Unit,
    onPlayPause: () -> Unit,
    onForward10s: () -> Unit,
    modifier: Modifier = Modifier,
    isEnded: Boolean = false,
    hasPrevious: Boolean = false,
    hasNext: Boolean = false,
    onPrevious: () -> Unit = {},
    onNext: () -> Unit = {},
    /** Docked watch-page player: smaller buttons, prev / next live in the strip under the player. */
    compact: Boolean = false,
    /** Lets a remote / keyboard land on play-pause when the controls open (TV). */
    playFocus: androidx.compose.ui.focus.FocusRequester? = null,
) {
    // PC-1 (owner list 11): each of these can be switched off in Settings > Video player.
    val off by dev.asfakul.yumeiro.player.VideoPrefs.extrasOff.collectAsState()
    val skips = !compact && dev.asfakul.yumeiro.player.VideoPrefs.Extra.PREV_NEXT !in off
    val seeks = dev.asfakul.yumeiro.player.VideoPrefs.Extra.SEEK !in off
    val seekStep by dev.asfakul.yumeiro.player.VideoPrefs.seekStepSec.collectAsState() // r50 item 12
    // r42: play / pause an 80 dp target with a 42 dp icon, 32 dp between the centre buttons (20 dp with the seek buttons).
    // r53 item 21: previous / rewind / forward / next are 52 dp round glass buttons (26 dp icons), like play / pause.
    Row(
        modifier = modifier.padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(
            when { compact -> 22.dp; seeks && skips -> PlayerKit.CenterGapWithSeek; else -> PlayerKit.CenterGap }
        ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        @Composable
        fun side(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit, tag: String, enabledLook: Boolean = true) {
            if (compact) CenterRoundButton(icon, label, onClick, tag, 38, 20, enabledLook = enabledLook)
            else PlayerTile(icon, label, onClick, tag, kind = PlayerKit.Kind.ROUND, enabledLook = enabledLook, slot = 56.dp)
        }
        if (skips) side(Icons.Rounded.SkipPrevious, tr(R.string.previous_video, "Previous video"), onPrevious, "video_previous_btn", hasPrevious)
        if (seeks) side(Icons.Rounded.FastRewind, tr(R.string.rewind_n_s, "Rewind %1\$d s", seekStep), onRewind10s, "video_rewind_10s_btn")

        // Play / Pause / Replay
        val playSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
        val playPressed by playSource.collectIsPressedAsState()
        val playFocused by playSource.collectIsFocusedAsState()
        val playScale by androidx.compose.animation.core.animateFloatAsState(
            if (playPressed) PlayerKit.PRESS_SCALE else 1f,
            androidx.compose.animation.core.spring(dampingRatio = 0.6f, stiffness = 700f), label = "play",
        )
        Box(
            modifier = Modifier
                .size(if (compact) 50.dp else PlayerKit.PlaySize)
                .graphicsLayer { scaleX = playScale; scaleY = playScale }
                .clip(CircleShape)
                // r53 item 21: the same round glass as the side buttons (D53-11); the docked player keeps its solid disc.
                .then(if (compact) Modifier else Modifier.background(PlayerKit.GlassScrim))
                .background(if (compact) Color.White else PlayerKit.GlassFill.copy(alpha = if (playPressed) 0.24f else PlayerKit.GlassFill.alpha))
                .then(if (compact) Modifier else Modifier.border(
                    if (playFocused) 2.dp else PlayerKit.Rim,
                    if (playFocused) Color.White else PlayerKit.GlassRim, CircleShape,
                ))
                .then(if (playFocus != null) Modifier.focusRequester(playFocus) else Modifier)
                .clickable(interactionSource = playSource, indication = if (compact) androidx.compose.material3.ripple() else null) { onPlayPause() }
                .testTag("video_play_pause_btn"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = when {
                    isEnded -> Icons.Rounded.Replay
                    isPlaying -> Icons.Rounded.Pause
                    else -> Icons.Rounded.PlayArrow
                },
                contentDescription = when {
                    isEnded -> tr(R.string.replay, "Replay")
                    isPlaying -> tr(R.string.pause, "Pause")
                    else -> tr(R.string.play, "Play")
                },
                tint = if (compact) dev.asfakul.yumeiro.ui.theme.LocalMtPalette.current.background else Color.White,
                modifier = Modifier.size(if (compact) 28.dp else PlayerKit.PlayIcon).testTag("video_play_pause_icon")
            )
        }

        if (seeks) side(Icons.Rounded.FastForward, tr(R.string.forward_n_s, "Forward %1\$d s", seekStep), onForward10s, "video_forward_10s_btn")
        if (skips) side(Icons.Rounded.SkipNext, tr(R.string.next_video, "Next video"), onNext, "video_next_btn", hasNext)
    }
}

@Composable
private fun CenterRoundButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    onClick: () -> Unit,
    tag: String,
    size: Int,
    iconSize: Int,
    enabledLook: Boolean = true,
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(size.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.55f))
            .minimumInteractiveComponentSize()
            .testTag(tag)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = Color.White.copy(alpha = if (enabledLook) 1f else 0.4f),
            modifier = Modifier.size(iconSize.dp)
        )
    }
}

/** r48 item 9: what the Up next card shows as artwork for [next]; null when there is none. Pure. */
internal fun upNextArtwork(next: dev.asfakul.yumeiro.data.model.VideoItem): Any? {
    next.thumbnailUri?.takeIf { it.isNotBlank() }?.let { return it }
    val u = next.uri
    return if (u.startsWith("content:") || u.startsWith("file:") || u.startsWith("/")) dev.asfakul.yumeiro.ui.image.VideoThumb(u) else null
}

/** Shown when a video ends and the queue has a next video: counts down 3 s, then plays it. */
@Composable
fun UpNextCard(
    next: dev.asfakul.yumeiro.data.model.VideoItem,
    secondsLeft: Int,
    onPlayNow: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    androidx.compose.material3.Surface(
        shape = dev.asfakul.yumeiro.ui.theme.yuRound(24),
        color = androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.86f),
        shadowElevation = 10.dp,
        modifier = modifier.widthIn(max = 350.dp).fillMaxWidth().testTag("video_up_next_card")
    ) {
        Column {
            Row(
                modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // r48 item 9: the next episode's artwork (episode still, else the show's poster; local files their frame),
                // with the countdown on top. Without artwork the plain countdown circle stays.
                val art: Any? = upNextArtwork(next)
                Box(contentAlignment = Alignment.Center) {
                    if (art != null) {
                        // r50 item 9: a source's artwork often needs its Referer / cookies (the same headers its posters use).
                        val ctx = androidx.compose.ui.platform.LocalContext.current
                        val model = remember(art, next.id) {
                            val h = if (next.id.startsWith("online-next:")) dev.asfakul.yumeiro.online.OnlineSession.upNextHeaders() else emptyMap()
                            if (h.isEmpty()) art else coil.request.ImageRequest.Builder(ctx).data(art).apply { h.forEach { (k, v) -> runCatching { addHeader(k, v) } } }.build()
                        }
                        coil.compose.AsyncImage(
                            model = model, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            modifier = Modifier.width(96.dp).height(54.dp).clip(dev.asfakul.yumeiro.ui.theme.yuRound(12))
                                .background(androidx.compose.ui.graphics.Color.White.copy(alpha = 0.12f)).testTag("video_up_next_art"),
                        )
                    }
                    Box(
                        Modifier.size(if (art != null) 34.dp else 44.dp).clip(CircleShape)
                            .background(androidx.compose.ui.graphics.Color.White.copy(alpha = if (art != null) 0.85f else 1f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${secondsLeft}s",
                            // Theme ink on the theme's ink circle (the card follows the theme; r31c item 7).
                            color = androidx.compose.ui.graphics.Color.Black,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = if (art != null) 13.sp else 20.sp,
                            modifier = Modifier.testTag("video_up_next_countdown")
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.up_next), color = androidx.compose.ui.graphics.Color.LightGray, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (next.id.startsWith("online-next:")) next.title.substringAfter(" · ") else next.title, color = androidx.compose.ui.graphics.Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                        maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                }
            }
            Row(Modifier.align(Alignment.End)) {
                androidx.compose.material3.TextButton(onClick = onCancel, modifier = Modifier.testTag("video_up_next_cancel")) {
                    Text(stringResource(R.string.cancel), color = androidx.compose.ui.graphics.Color.LightGray, fontWeight = FontWeight.SemiBold)
                }
                androidx.compose.material3.TextButton(onClick = onPlayNow, modifier = Modifier.testTag("video_up_next_play_now")) {
                    Text(stringResource(R.string.play_now), color = dev.asfakul.yumeiro.ui.theme.LocalMtPalette.current.let { if (it.isDark) it.accentBright else it.accent }, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun VideoPlayerBottomBar(
    currentPositionMs: Long,
    durationMs: Long,
    sliderProgress: Float,
    isUserSeeking: Boolean,
    onSeekProgressChange: (Float) -> Unit,
    onSeekProgressFinish: () -> Unit,
    isFullscreen: Boolean = false,
    onToggleFullscreen: () -> Unit = {},
    modifier: Modifier = Modifier,
    /** Docked watch-page player: one slim row (time · seek bar · fullscreen). */
    compact: Boolean = false,
    /** Live stream: a LIVE badge instead of a length. */
    isLive: Boolean = false,
    /** Still opening / buffering (the length shows 00:00 until it is known). */
    isLoading: Boolean = false,
    /** BUG-5 TV-5: TV layout is always full screen, so it has no full-screen toggle. */
    showFullscreenButton: Boolean = true,
    /**
     * r37 item 21: the full-screen action row, drawn under the seek bar. r55 item 21: it is handed the Full screen
     * button so it can end its right-hand cluster with it.
     */
    actionRow: (@Composable (fullscreen: @Composable () -> Unit) -> Unit)? = null,
    /** Window y of the seek track's top: captions rise just above it while the controls show (the time labels sit
     *  at the sides, so centred captions don't need to clear them). */
    onSeekTrackTop: (Int) -> Unit = {},
    previewRequest: StreamRequest? = null,
) {
    // PC-1 (owner list 11): the full-screen player's button can be switched off; the docked player keeps it,
    // it is the only way up to full screen there.
    val extrasOff by dev.asfakul.yumeiro.player.VideoPrefs.extrasOff.collectAsState()
    @Suppress("NAME_SHADOWING")
    val showFullscreenButton = showFullscreenButton && (compact || dev.asfakul.yumeiro.player.VideoPrefs.Extra.FULLSCREEN !in extrasOff)
    if (compact) {
        val known = durationMs.takeIf { it > dev.asfakul.yumeiro.player.SeekMath.UNKNOWN }
        val pos = if (isUserSeeking) dev.asfakul.yumeiro.player.SeekMath.positionFor(sliderProgress, known) ?: currentPositionMs else currentPositionMs
        Row(
            modifier = modifier.fillMaxWidth().padding(start = 12.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(formatDuration(pos), color = TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            MarkedSeekSlider(
                value = if (isUserSeeking) sliderProgress else dev.asfakul.yumeiro.player.SeekMath.fraction(currentPositionMs, known),
                previewRequest = previewRequest,
                onValueChange = onSeekProgressChange,
                onValueChangeFinished = onSeekProgressFinish,
                enabled = known != null,
                durationMs = known ?: 0L,
                modifier = Modifier.weight(1f).height(28.dp).padding(horizontal = 8.dp).testTag("video_seekbar")
                    .onGloballyPositioned { onSeekTrackTop(it.positionInWindow().y.toInt()) }
            )
            if (known != null) Text(formatDuration(durationMs), color = TextSecondary, fontSize = 11.sp)
            else DurationPending(isLive = isLive, isLoading = isLoading)
            if (showFullscreenButton) IconButton(onClick = onToggleFullscreen, modifier = Modifier.testTag("video_fullscreen_btn")) {
                Icon(if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen, if (isFullscreen) tr(R.string.exit_fullscreen, "Exit fullscreen") else tr(R.string.enter_fullscreen, "Enter fullscreen"), tint = Color.White, modifier = Modifier.size(22.dp))
            }
        }
        return
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        val known = durationMs.takeIf { it > dev.asfakul.yumeiro.player.SeekMath.UNKNOWN }
        val displayPos = if (isUserSeeking) {
            dev.asfakul.yumeiro.player.SeekMath.positionFor(sliderProgress, known) ?: currentPositionMs
        } else currentPositionMs
        // r55 item 21: elapsed on the left of the bar, the same "-left  /  length" label as before on the right (owner:
        // visual redesign only, so the label keeps its text and has no new tap). Plain text with a soft shadow, no chip.
        val fullscreenTile: @Composable () -> Unit = {
            if (showFullscreenButton) PlayerTile(
                icon = if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                description = if (isFullscreen) tr(R.string.exit_fullscreen, "Exit fullscreen") else tr(R.string.enter_fullscreen, "Enter fullscreen"),
                onClick = onToggleFullscreen,
                tag = "video_fullscreen_btn",
                kind = PlayerKit.Kind.COMPACT,
                slot = ActionRowSize.Width,
            )
        }
        Row(Modifier.fillMaxWidth().testTag("video_seek_row"), verticalAlignment = Alignment.CenterVertically) {
            PlayerTimeChip(PlayerTimeLabels.elapsed(displayPos), TextPrimary, "video_time_position")
            Spacer(Modifier.width(12.dp))
            MarkedSeekSlider(
                value = if (isUserSeeking) sliderProgress else dev.asfakul.yumeiro.player.SeekMath.fraction(currentPositionMs, known),
                previewRequest = previewRequest,
                onValueChange = onSeekProgressChange,
                onValueChangeFinished = onSeekProgressFinish,
                enabled = known != null,
                durationMs = known ?: 0L,
                modifier = Modifier
                    .weight(1f)
                    .testTag("video_seekbar")
                    .onGloballyPositioned { onSeekTrackTop(it.positionInWindow().y.toInt()) }
            )
            Spacer(Modifier.width(12.dp))
            if (known != null) {
                PlayerTimeChip(PlayerTimeLabels.right(displayPos, known), TextPrimary, "video_time_duration")
            } else DurationPending(isLive = isLive, isLoading = isLoading)
        }
        if (actionRow != null) {
            actionRow(fullscreenTile)
        } else if (showFullscreenButton) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { fullscreenTile() }
        }
    }
}

/** r55 item 21: the seek row's two labels. Pure. */
internal object PlayerTimeLabels {
    fun elapsed(posMs: Long): String = formatDuration(posMs.coerceAtLeast(0L))
    /** Right of the bar, unchanged from r42: "-12:34  /  24:00" (time left, then the length). */
    fun right(posMs: Long, durationMs: Long): String =
        "-${formatDuration((durationMs - posMs).coerceAtLeast(0L))}  /  ${formatDuration(durationMs)}"
}

/**
 * r42 + r55 item 21: the full-screen player's time: 14 sp semibold with even-width digits (tnum), white with a soft
 * shadow so it reads on bright frames. No chip around it (owner: no boxes); 18 sp on TV. The app's compact text
 * scale ([dev.asfakul.yumeiro.ui.theme.UiScale]) is undone here so the time doesn't shrink to 12 sp.
 */
@Composable
internal fun PlayerTimeChip(text: String, color: Color, tag: String) {
    val sys = androidx.compose.ui.platform.LocalConfiguration.current.fontScale
    val f = dev.asfakul.yumeiro.ui.theme.UiScale.textFactor(sys / dev.asfakul.yumeiro.ui.theme.UiScale.TEXT_FACTOR, dev.asfakul.yumeiro.ui.theme.UiScale.compact)
    Text(
        text = text,
        color = color,
        fontSize = (PlayerTimeSize.SP * PlayerKit.scale(dev.asfakul.yumeiro.Edition.isTv) / f).sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.3.sp,
        maxLines = 1,
        style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum", shadow = PlayerTimeSize.Shadow),
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp).testTag(tag),
    )
}

/** r42 + r55: the player time's measures (see [PlayerTimeChip]). */
object PlayerTimeSize {
    const val SP = 14f
    val Shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.6f), androidx.compose.ui.geometry.Offset(0f, 1f), 4f)
}

@Composable
fun LockedFloatingUnlockButton(
    isVisible: Boolean,
    onUnlock: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = isVisible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
    ) {
        Surface(
            shape = yuRound(24),
            color = Color.Black.copy(alpha = 0.78f),
            tonalElevation = 8.dp,
            modifier = Modifier
                .clickable { onUnlock() }
                .testTag("video_screen_unlock_btn")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = stringResource(R.string.unlock_controls),
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.controls_locked_tap_to_unlock),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
            }
        }
    }
}

/**
 * What the time label shows while the length isn't known: a LIVE badge for live streams, and
 * otherwise "00:00" (master prompt, phase 2: show 00:00 instead of "--:--" when a video starts).
 * The old "--:--" read as broken; the later pulsing pill was an endless animation that kept the
 * frame clock busy for as long as a stream had no length.
 */
@Composable
private fun DurationPending(isLive: Boolean, @Suppress("UNUSED_PARAMETER") isLoading: Boolean) {
    if (isLive) Text(
        stringResource(R.string.live),
        color = dev.asfakul.yumeiro.ui.theme.OnLiveTone,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.sp,
        modifier = Modifier
            .background(dev.asfakul.yumeiro.ui.theme.LiveTone, dev.asfakul.yumeiro.ui.theme.yuRound(6))
            .padding(horizontal = 7.dp, vertical = 2.dp)
            .testTag("video_live_badge"),
    ) else Text(
        formatDuration(0L),
        color = TextSecondary,
        fontSize = 11.sp,
        modifier = Modifier.testTag("video_duration_pending"),
    )
}

/**
 * r37 item 13: the video seek bar with the playing episode's intro / recap / outro stretches drawn on its track
 * ([dev.asfakul.yumeiro.player.SeekMarks], set by the online player). Without marks it is the plain bar.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun MarkedSeekSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    enabled: Boolean,
    durationMs: Long,
    modifier: Modifier = Modifier,
    previewRequest: StreamRequest? = null,
) {
    val colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = SpotifyGreen, inactiveTrackColor = Color.White.copy(alpha = 0.25f))
    val marks by dev.asfakul.yumeiro.player.SeekMarks.marks.collectAsState()
    val loaded by dev.asfakul.yumeiro.player.SeekBuffer.fraction.collectAsState()
    val spans = remember(marks, durationMs) { marks.mapNotNull { m -> dev.asfakul.yumeiro.player.SeekMarks.span(m, durationMs)?.let { m.kind to it } } }
    // r37 item 21: the Material slider takes D-pad Up/Down as value steps, which kept the remote on the bar.
    // Up and Down move focus (to the action row under it, the controls above); Left/Right still seek.
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val keys = Modifier.onPreviewKeyEvent { e: androidx.compose.ui.input.key.KeyEvent ->
        val dir = when (e.key) {
            androidx.compose.ui.input.key.Key.DirectionDown -> androidx.compose.ui.focus.FocusDirection.Down
            androidx.compose.ui.input.key.Key.DirectionUp -> androidx.compose.ui.focus.FocusDirection.Up
            else -> null
        } ?: return@onPreviewKeyEvent false
        if (e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown) focusManager.moveFocus(dir)
        true
    }
    // r44 N13 (owner: "the seekbar is fat"): Material's 16 dp track and 44 dp bar thumb were replaced by a thin bar
    // like AnymeX's and Zangetsu's (about 5 dp): a 4 dp track and a 12 dp round thumb that grows while dragged.
    // The touch area stays the slider's full height.
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val dragged by interaction.collectIsDraggedAsState()
    val pressed by interaction.collectIsPressedAsState()
    val thumbSize by androidx.compose.animation.core.animateDpAsState(
        if (dragged || pressed) SeekBarLook.THUMB_DRAGGED else SeekBarLook.THUMB, label = "seekThumb",
    )
    Slider(
        value = value,
        onValueChange = onValueChange,
        onValueChangeFinished = onValueChangeFinished,
        enabled = enabled,
        colors = colors,
        interactionSource = interaction,
        thumb = {
            Box(Modifier.size(SeekBarLook.THUMB_DRAGGED), contentAlignment = Alignment.Center) {
                if (previewRequest != null && (pressed || dragged)) {
                    SeekPreview(previewRequest, (value.coerceIn(0f, 1f) * durationMs).toLong())
                }
                Box(
                    Modifier.size(thumbSize).testTag("video_seek_thumb")
                        .background(if (enabled) Color.White else Color.White.copy(alpha = 0.4f), androidx.compose.foundation.shape.CircleShape),
                )
            }
        },
        track = { state ->
            Box(contentAlignment = Alignment.Center) {
                SliderDefaults.Track(
                    sliderState = state, enabled = enabled, colors = colors,
                    modifier = Modifier.height(SeekBarLook.TRACK).testTag("video_seek_track"),
                    drawStopIndicator = null, thumbTrackGapSize = 0.dp,
                )
                if (enabled) LoadedPart(state.value, state.valueRange, loaded)
                if (spans.isNotEmpty()) {
                    val label = spans.joinToString(", ") { it.first.name.lowercase() }
                    // The player sits on black: the palette's on-image gold reads on every theme.
                    val tone = dev.asfakul.yumeiro.ui.theme.StarOnImage
                    androidx.compose.foundation.Canvas(
                        Modifier.matchParentSize().testTag("video_seek_marks")
                            .semantics { stateDescription = label },
                    ) {
                        val h = minOf(size.height, 4.dp.toPx())
                        val top = (size.height - h) / 2f
                        for ((_, span) in spans) {
                            val x0 = span.first * size.width
                            val x1 = span.second * size.width
                            drawRoundRect(
                                color = tone,
                                topLeft = androidx.compose.ui.geometry.Offset(x0, top),
                                size = androidx.compose.ui.geometry.Size((x1 - x0).coerceAtLeast(2.dp.toPx()), h),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(h / 2f),
                            )
                        }
                    }
                }
            }
        },
        modifier = modifier.then(keys),
    )
}

/** 22-Dec item 10: what is already loaded, a light white bar from the played part on (like YouTube's). */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.LoadedPart(value: Float, range: ClosedFloatingPointRange<Float>, loaded: Float) {
    val span = range.endInclusive - range.start
    val played = if (span > 0f) ((value - range.start) / span).coerceIn(0f, 1f) else 0f
    if (loaded <= played) return
    androidx.compose.foundation.Canvas(
        Modifier.matchParentSize().testTag("video_seek_loaded")
            .semantics { stateDescription = "loaded ${(loaded * 100).toInt()}%" },
    ) {
        val h = minOf(size.height, SeekBarLook.TRACK.toPx())
        val top = (size.height - h) / 2f
        drawRoundRect(
            color = SeekBarLook.LOADED,
            topLeft = androidx.compose.ui.geometry.Offset(played * size.width, top),
            size = androidx.compose.ui.geometry.Size((loaded - played) * size.width, h),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(h / 2f),
        )
    }
}

/** r44 N13: the player's seek bar sizes (thin, like AnymeX's and Zangetsu's). */
internal object SeekBarLook {
    val TRACK = 4.dp
    val THUMB = 12.dp
    val THUMB_DRAGGED = 16.dp
    /** 22-Dec item 10: the loaded part, light white over the 25 % white of the empty track. */
    val LOADED = Color.White.copy(alpha = 0.45f)
}

private object AboveSeekThumb : androidx.compose.ui.window.PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: androidx.compose.ui.unit.IntRect,
        windowSize: androidx.compose.ui.unit.IntSize,
        layoutDirection: androidx.compose.ui.unit.LayoutDirection,
        popupContentSize: androidx.compose.ui.unit.IntSize,
    ) = androidx.compose.ui.unit.IntOffset(
        (anchorBounds.center.x - popupContentSize.width / 2)
            .coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0)),
        (anchorBounds.top - popupContentSize.height).coerceAtLeast(0),
    )
}

@Composable
private fun SeekPreview(request: StreamRequest, targetMs: Long) {
    val context = androidx.compose.ui.platform.LocalContext.current
    if (!remember(context) { dev.asfakul.yumeiro.online.download.DownloadPolicy.enabled(context, "preview") }) return
    val block = androidx.compose.runtime.rememberUpdatedState((targetMs + 1250L) / 2500L)
    var image by remember(request) { mutableStateOf<android.graphics.Bitmap?>(null) }
    androidx.compose.runtime.LaunchedEffect(request) {
        val uri = android.net.Uri.parse(request.url)
        val remote = uri.scheme == "https" || uri.scheme == "http"
        if (android.os.Build.VERSION.SDK_INT < 27 || request.drmScheme.name != "NONE" ||
            request.format.name !in setOf("AUTO", "PROGRESSIVE") ||
            (remote && uri.path?.substringAfterLast('.')?.lowercase() !in setOf("mp4", "mkv", "m4v")) ||
            (!remote && uri.scheme !in listOf(null, "content", "file"))) return@LaunchedEffect
        // Compose can still draw the previous bitmap. Drop references instead of recycling a displayed frame.
        val cache = android.util.LruCache<Long, android.graphics.Bitmap>(12)
        var retriever: android.media.MediaMetadataRetriever? = null
        try {
            androidx.compose.runtime.snapshotFlow { block.value }.collectLatest { bucket ->
                val hit = cache.get(bucket)
                if (hit != null) {
                    image = hit
                    return@collectLatest
                }
                kotlinx.coroutines.delay(110)
                val frame = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val source = retriever ?: android.media.MediaMetadataRetriever().also {
                        retriever = it
                        when {
                            remote -> it.setDataSource(request.url, request.requestHeaders())
                            uri.scheme == null -> it.setDataSource(request.url)
                            else -> it.setDataSource(context, uri)
                        }
                    }
                    ensureActive()
                    source.getScaledFrameAtTime(bucket * 2500000L,
                        android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 320, 180)
                }
                if (frame != null) cache.put(bucket, frame)
                image = frame
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            image = null
        } finally {
            cache.evictAll()
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable + kotlinx.coroutines.Dispatchers.IO) {
                runCatching { retriever?.release() }
            }
        }
    }
    androidx.compose.ui.window.Popup(popupPositionProvider = AboveSeekThumb) {
        val shape = RoundedCornerShape(12.dp)
        Column(Modifier.padding(bottom = 10.dp).background(Color.Black.copy(alpha = 0.82f), shape)
            .border(1.dp, Color.White.copy(alpha = 0.25f), shape).padding(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            image?.let {
                androidx.compose.foundation.Image(it.asImageBitmap(), null,
                    Modifier.size(160.dp, 90.dp).clip(RoundedCornerShape(8.dp)))
            }
            Text(formatDuration(targetMs), color = Color.White, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
        }
    }
}
