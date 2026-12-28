package dev.asfakul.yumeiro.ui.screens.video

import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.ClosedCaptionDisabled
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PictureInPicture
import androidx.compose.material.icons.rounded.Rotate90DegreesCcw
import androidx.compose.material.icons.rounded.Rotate90DegreesCw
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.SubtitlesOff
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.outlined.Movie
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.player.VideoPrefs
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen

/**
 * r37 item 21: the full-screen player's actions, one row of icons under the seek bar (the way AnymeX,
 * Zangetsu and SkyStream place them) instead of a few on the top bar and the rest behind the 3-dot menu.
 * Settings > Video player > Player controls still decides the order and which ones are hidden.
 * r41 item 53: icons only (no labels under them), smaller, so the row is one slim line under the seek bar.
 */
object PlayerActionRowPlan {
    enum class Item { QUALITY, AUDIO, CAPTIONS, SUBTITLES, SPEED, ASPECT, PIP, INFO, ROTATE, LOCK, ROTATE_RESET, SLEEP, ANIME4K, OPEN_IN, MUTE }

    /** What the row shows, in order. Pure. */
    fun items(
        order: List<VideoPrefs.Control>,
        hidden: Set<VideoPrefs.Control>,
        hasQuality: Boolean,
        pipSupported: Boolean,
        rotated: Boolean,
        hasEnhance: Boolean,
        hasOpenIn: Boolean,
    ): List<Item> = buildList {
        order.forEach { c ->
            if (c in hidden) return@forEach
            when (c) {
                VideoPrefs.Control.QUALITY -> if (hasQuality) add(Item.QUALITY)
                VideoPrefs.Control.AUDIO -> add(Item.AUDIO)
                // r50 item 8 (owner: "two CC icons, one for on/off and one for translation, is totally wrong"): one
                // Subtitles button. Tap: tracks, Off, search, translate. Long press: captions on / off.
                VideoPrefs.Control.SUBTITLES -> add(Item.SUBTITLES)
                VideoPrefs.Control.SPEED -> add(Item.SPEED)
                VideoPrefs.Control.ASPECT -> add(Item.ASPECT)
                VideoPrefs.Control.PIP -> if (pipSupported) add(Item.PIP)
                VideoPrefs.Control.INFO -> add(Item.INFO)
                VideoPrefs.Control.ROTATE -> add(Item.ROTATE)
                VideoPrefs.Control.LOCK -> add(Item.LOCK)
                VideoPrefs.Control.MUTE -> add(Item.MUTE)
            }
        }
        if (rotated) add(Item.ROTATE_RESET)
        add(Item.SLEEP)
        if (hasEnhance) add(Item.ANIME4K)
        if (hasOpenIn) add(Item.OPEN_IN)
    }

    /** Test tag of each item; the buttons keep the tags they had on the top bar. */
    fun tag(i: Item): String = when (i) {
        Item.QUALITY -> "video_quality_btn"
        Item.AUDIO -> "video_audio_track_btn"
        Item.CAPTIONS -> "video_cc_btn"
        Item.SUBTITLES -> "video_subtitle_btn"
        Item.SPEED -> "video_speed_btn"
        Item.ASPECT -> "video_aspect_ratio_btn"
        Item.PIP -> "video_pip_btn"
        Item.INFO -> "video_info_btn"
        Item.ROTATE -> "video_rotate_btn"
        Item.LOCK -> "video_screen_lock_btn"
        Item.ROTATE_RESET -> "video_rotate_reset_btn"
        Item.SLEEP -> "video_sleep_timer_btn"
        Item.ANIME4K -> "video_anime4k_btn"
        Item.OPEN_IN -> "video_open_in_btn"
        Item.MUTE -> "video_mute_btn"
    }

    /**
     * r44 N14 (owner: "lots of buttons under the seek bar; AnymeX and Zangetsu organise them well"): where each item sits.
     * TOP: level with the title (AnymeX keeps lock and PiP up there; subtitles join Sources, Cast and Download).
     * ROW: the short row under the seek bar (what you change while watching). MORE: one settings button in that row.
     */
    enum class Place { TOP, ROW, MORE }
    fun place(i: Item): Place = when (i) {
        // r50 item 7 (owner: "bring 3/4 icons to the bottom, under the seek bar"): subtitles join the row.
        Item.PIP, Item.LOCK -> Place.TOP
        Item.SUBTITLES, Item.CAPTIONS, Item.QUALITY, Item.AUDIO, Item.SPEED, Item.ASPECT, Item.MUTE -> Place.ROW
        Item.INFO, Item.ROTATE, Item.ROTATE_RESET, Item.SLEEP, Item.ANIME4K, Item.OPEN_IN -> Place.MORE
    }
    fun at(items: List<Item>, where: Place): List<Item> = items.filter { place(it) == where }

    /** Room for the TOP items next to the title (landscape phone, tablet, TV); a narrow portrait screen keeps them in the row. */
    fun topRoom(screenWidthDp: Int): Boolean = screenWidthDp >= 600

    /** r44 N14: tag of an item inside the row's More menu (the names the old 3-dot menu used). */
    fun menuTag(i: Item): String = when (i) {
        Item.SLEEP -> "video_sleep_timer_menu"; Item.ANIME4K -> "video_anime4k_menu"; Item.OPEN_IN -> "video_open_in_menu"
        Item.ROTATE_RESET -> "video_rotate_reset_menu"; else -> tag(i) + "_menu"
    }

    /** True when the row replaces the top-bar buttons and the 3-dot menu (full screen, kill switch on). */
    fun active(compact: Boolean): Boolean =
        !compact && dev.asfakul.yumeiro.FeatureFlags.isOn(dev.asfakul.yumeiro.FeatureFlags.Flag.PLAYER_ACTION_ROW)
}

@Composable
fun VideoPlayerActionRow(
    currentSpeed: Float,
    isPipSupported: Boolean,
    qualityLabel: String?,
    captionsOn: Boolean,
    sleepLabel: String?,
    enhanceLabel: String?,
    rotationDegrees: Int,
    onQualityClick: () -> Unit,
    onAudioTrackClick: () -> Unit,
    onCaptionsToggle: () -> Unit,
    onSubtitleClick: () -> Unit,
    onSpeedClick: () -> Unit,
    onSpeedLongClick: () -> Unit,
    onAspectRatioClick: () -> Unit,
    onPipClick: () -> Unit,
    onInfoClick: () -> Unit,
    onRotateClick: () -> Unit,
    onRotateReset: () -> Unit,
    onLockClick: () -> Unit,
    onSleepTimerClick: () -> Unit,
    onEnhanceClick: () -> Unit,
    onOpenInClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    /** r48 item 41: "Watch together" at the end of the More menu (null = not offered). */
    onTogetherClick: (() -> Unit)? = null,
    /** r55 item 21: the right-hand cluster after More (Screenshot, Full screen), the way the reference splits the row. */
    trailing: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {},
) {
    val order by VideoPrefs.controls.collectAsState()
    val hidden by VideoPrefs.hidden.collectAsState()
    val muted by dev.asfakul.yumeiro.player.PlayerMute.on.collectAsState()
    val items = remember(order, hidden, qualityLabel != null, isPipSupported, rotationDegrees != 0, enhanceLabel != null, onOpenInClick != null) {
        PlayerActionRowPlan.items(order, hidden, qualityLabel != null, isPipSupported, rotationDegrees != 0, enhanceLabel != null, onOpenInClick != null)
    }
    Box(modifier.fillMaxWidth().testTag("video_action_row")) {
            // r55 item 21 (owner: "no double containers"): separate glass circles, no tray behind them. The row is two
            // clusters: what you change while watching on the left, More / Screenshot / Full screen on the right.
            // r56: only the left cluster scrolls sideways when a narrow portrait phone can't fit it; the right one
            // stays put, so More and Full screen are always on screen (they used to scroll out of sight).
            Row(
                Modifier.fillMaxWidth().testTag("video_action_tray"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
            val leftScroll = rememberScrollState()
            Row(
                Modifier.weight(1f).scrollFade(leftScroll).horizontalScroll(leftScroll).testTag("video_action_left"),
                horizontalArrangement = Arrangement.spacedBy(PlayerKit.ToolGap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // r44 N14: Episodes and Next (online player) open the row, the way AnymeX starts its bottom bar with the playlist.
                val extras by PlayerBottomExtras.items
                extras.forEach { e -> PlayerTile(e.icon, e.label, e.onClick, e.tag, kind = PlayerKit.Kind.COMPACT, slot = ActionRowSize.Width, slotHeight = ActionRowSize.Height) }
                val topRoom = PlayerActionRowPlan.topRoom(androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp)
                items.filter { val p = PlayerActionRowPlan.place(it); p == PlayerActionRowPlan.Place.ROW || (p == PlayerActionRowPlan.Place.TOP && !topRoom) }.forEach { i ->
                    when (i) {
                        PlayerActionRowPlan.Item.QUALITY -> ActionButton(i, Icons.Rounded.HighQuality, qualityLabel ?: tr(R.string.quality, "Quality"), tr(R.string.quality, "Quality"), onClick = onQualityClick)
                        PlayerActionRowPlan.Item.AUDIO -> ActionButton(i, Icons.Rounded.Audiotrack, tr(R.string.pa_audio, "Audio"), tr(R.string.audio_tracks, "Audio tracks"), onClick = onAudioTrackClick)
                        PlayerActionRowPlan.Item.SUBTITLES -> ActionButton(i, if (captionsOn) Icons.Rounded.Subtitles else Icons.Rounded.SubtitlesOff, tr(R.string.subtitles, "Subtitles"),
                            tr(R.string.subtitles, "Subtitles"), active = captionsOn, onClick = onSubtitleClick, onLongClick = onCaptionsToggle,
                            longLabel = if (captionsOn) tr(R.string.turn_captions_off, "Turn captions off") else tr(R.string.turn_captions_on, "Turn captions on"))
                        PlayerActionRowPlan.Item.CAPTIONS -> ActionButton(i, if (captionsOn) Icons.Rounded.ClosedCaption else Icons.Rounded.ClosedCaptionDisabled,
                            if (captionsOn) tr(R.string.pa_captions_on, "CC on") else tr(R.string.pa_captions_off, "CC off"),
                            if (captionsOn) tr(R.string.turn_captions_off, "Turn captions off") else tr(R.string.turn_captions_on, "Turn captions on"),
                            active = captionsOn, onClick = onCaptionsToggle)
                        PlayerActionRowPlan.Item.SPEED -> ActionButton(i, Icons.Rounded.Speed, "${currentSpeed}x", tr(R.string.speed, "Speed"),
                            active = currentSpeed != 1f, onClick = onSpeedClick, onLongClick = onSpeedLongClick,
                            longLabel = tr(R.string.switch_between_1x_and_2x, "Switch between 1x and 2x"))
                        PlayerActionRowPlan.Item.ASPECT -> ActionButton(i, Icons.Rounded.AspectRatio, tr(R.string.pa_fit, "Fit"), tr(R.string.aspect_ratio, "Aspect ratio"), onClick = onAspectRatioClick)
                        PlayerActionRowPlan.Item.PIP -> ActionButton(i, Icons.Rounded.PictureInPicture, tr(R.string.pa_pip, "PiP"), tr(R.string.picture_in_picture_2, "Picture-in-picture"), onClick = onPipClick)
                        PlayerActionRowPlan.Item.INFO -> ActionButton(i, Icons.Outlined.Movie, tr(R.string.pa_details, "Details"), tr(R.string.video_details, "Video details"), onClick = onInfoClick)
                        PlayerActionRowPlan.Item.ROTATE -> ActionButton(i, Icons.Rounded.Rotate90DegreesCw,
                            if (rotationDegrees == 0) tr(R.string.pa_rotate, "Rotate") else "${rotationDegrees}°", tr(R.string.rotate_video, "Rotate video"),
                            active = rotationDegrees != 0, onClick = onRotateClick)
                        PlayerActionRowPlan.Item.ROTATE_RESET -> ActionButton(i, Icons.Rounded.Rotate90DegreesCcw, tr(R.string.pa_upright, "Upright"), tr(R.string.reset_rotation_2, "Reset rotation"), onClick = onRotateReset)
                        PlayerActionRowPlan.Item.LOCK -> ActionButton(i, Icons.Rounded.LockOpen, tr(R.string.pa_lock, "Lock"), tr(R.string.lock_controls, "Lock controls"), onClick = onLockClick)
                        PlayerActionRowPlan.Item.SLEEP -> ActionButton(i, Icons.Rounded.Bedtime, sleepLabel ?: tr(R.string.pa_sleep, "Sleep"), tr(R.string.sleep_timer, "Sleep timer"),
                            active = sleepLabel != null, onClick = onSleepTimerClick)
                        PlayerActionRowPlan.Item.ANIME4K -> ActionButton(i, Icons.Rounded.AutoFixHigh, tr(R.string.anime4k, "Anime4K"), tr(R.string.anime4k, "Anime4K") + (enhanceLabel?.let { ", $it" } ?: ""),
                            active = enhanceLabel != null && enhanceLabel != tr(R.string.off, "Off"), onClick = onEnhanceClick)
                        PlayerActionRowPlan.Item.OPEN_IN -> ActionButton(i, Icons.AutoMirrored.Rounded.OpenInNew, tr(R.string.oi_open_in, "Open in…"), tr(R.string.oi_open_in, "Open in…"), onClick = { onOpenInClick?.invoke() })
                        // r73 item 51 (StreamLah #36): lit while muted; the mute stays on through the next episode or channel.
                        PlayerActionRowPlan.Item.MUTE -> ActionButton(i, if (muted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                            if (muted) tr(R.string.unmute, "Unmute") else tr(R.string.mute, "Mute"), if (muted) tr(R.string.unmute, "Unmute") else tr(R.string.mute, "Mute"),
                            active = muted, onClick = { dev.asfakul.yumeiro.player.PlayerMute.toggle(dev.asfakul.yumeiro.player.VideoSleepTimer.currentPlayer()) })
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            Row(
                Modifier.testTag("video_action_right"),
                horizontalArrangement = Arrangement.spacedBy(PlayerKit.ToolGap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val more = PlayerActionRowPlan.at(items, PlayerActionRowPlan.Place.MORE)
                if (more.isNotEmpty() || onTogetherClick != null) ActionMore(more, sleepLabel, enhanceLabel, rotationDegrees, onTogetherClick, mapOf(
                    PlayerActionRowPlan.Item.INFO to onInfoClick, PlayerActionRowPlan.Item.ROTATE to onRotateClick,
                    PlayerActionRowPlan.Item.ROTATE_RESET to onRotateReset, PlayerActionRowPlan.Item.SLEEP to onSleepTimerClick,
                    PlayerActionRowPlan.Item.ANIME4K to onEnhanceClick, PlayerActionRowPlan.Item.OPEN_IN to { onOpenInClick?.invoke(); Unit },
                ))
                trailing()
            }
            }
    }
}

/** r44 N14: one action the online player adds at the start of the row (Episodes, Next). */
class PlayerExtra(val icon: ImageVector, val label: String, val tag: String, val onClick: () -> Unit)

/** r44 N14: what the online player puts at the start of the row; cleared when it leaves. */
object PlayerBottomExtras { val items = androidx.compose.runtime.mutableStateOf<List<PlayerExtra>>(emptyList()) }

/**
 * r73 item 54 (StreamLah #44): "Bookmark this moment" in the player's More menu (full-screen row and docked menu).
 * The online player sets it while an episode or film plays (not live TV); null = not offered.
 */
object PlayerMomentHook { val bookmark = androidx.compose.runtime.mutableStateOf<(() -> Unit)?>(null) }

/** r44 N14: the settings button at the end of the row and its menu (each entry keeps its old test tag). */
@Composable
private fun ActionMore(
    items: List<PlayerActionRowPlan.Item>, sleepLabel: String?, enhanceLabel: String?, rotationDegrees: Int,
    onTogetherClick: (() -> Unit)?,
    actions: Map<PlayerActionRowPlan.Item, () -> Unit>,
) {
    var open by remember { mutableStateOf(false) }
    val on = sleepLabel != null || rotationDegrees != 0 || (enhanceLabel != null && enhanceLabel != tr(R.string.off, "Off"))
    Box {
        PlayerTile(Icons.Rounded.Tune, tr(R.string.more, "More"), { open = true }, "video_more_btn",
            kind = PlayerKit.Kind.COMPACT, active = on, slot = ActionRowSize.Width, slotHeight = ActionRowSize.Height)
        dev.asfakul.yumeiro.ui.components.YuMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.testTag("video_more_menu")) {
            items.forEach { i ->
                val (icon, label) = when (i) {
                    PlayerActionRowPlan.Item.INFO -> Icons.Outlined.Movie to tr(R.string.video_details, "Video details")
                    PlayerActionRowPlan.Item.ROTATE -> Icons.Rounded.Rotate90DegreesCw to (tr(R.string.rotate_video, "Rotate video") + if (rotationDegrees != 0) " · ${rotationDegrees}°" else "")
                    PlayerActionRowPlan.Item.ROTATE_RESET -> Icons.Rounded.Rotate90DegreesCcw to tr(R.string.reset_rotation_2, "Reset rotation")
                    PlayerActionRowPlan.Item.SLEEP -> Icons.Rounded.Bedtime to (tr(R.string.sleep_timer, "Sleep timer") + (sleepLabel?.let { " · $it" } ?: ""))
                    PlayerActionRowPlan.Item.ANIME4K -> Icons.Rounded.AutoFixHigh to (tr(R.string.anime4k, "Anime4K") + (enhanceLabel?.let { " · $it" } ?: ""))
                    else -> Icons.AutoMirrored.Rounded.OpenInNew to tr(R.string.oi_open_in, "Open in…")
                }
                dev.asfakul.yumeiro.ui.components.YuMenuItem(
                    text = { Text(label, maxLines = 1) }, leadingIcon = { Icon(icon, null) },
                    onClick = { open = false; actions[i]?.invoke() }, modifier = Modifier.testTag(PlayerActionRowPlan.menuTag(i)),
                )
            }
            if (onTogetherClick != null) dev.asfakul.yumeiro.ui.components.YuMenuItem(
                text = { Text(tr(R.string.watch_together, "Watch together"), maxLines = 1) }, leadingIcon = { Icon(Icons.Rounded.Groups, null) },
                onClick = { open = false; onTogetherClick() }, modifier = Modifier.testTag("video_together_menu"),
            )
            val bookmark by PlayerMomentHook.bookmark
            bookmark?.let { b -> dev.asfakul.yumeiro.ui.components.YuMenuItem(
                text = { Text(tr(R.string.bookmark_this_moment, "Bookmark this moment"), maxLines = 1) },
                leadingIcon = { Icon(androidx.compose.material.icons.Icons.Rounded.BookmarkAdd, null) },
                onClick = { open = false; b() }, modifier = Modifier.testTag("video_bookmark_menu"),
            ) }
        }
    }
}

/**
 * One action. r41 item 53 + r42: icon only, AnymeX's measures (a 36 dp tile, a 20 dp icon in a 42 x 44 dp slot), no label; the
 * name is read out (content description) and shown as the app's one message on long-press. An active setting is drawn in
 * the accent with a dot under the icon; a focused button (TV, keyboard) gets a white ring.
 */
@Composable
private fun ActionButton(
    item: PlayerActionRowPlan.Item,
    icon: ImageVector,
    @Suppress("UNUSED_PARAMETER") label: String,
    description: String,
    active: Boolean = false,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    longLabel: String? = null,
) {
    // r42: no dot under an active button; its tint (accent icon, accent tile) already says it is on.
    PlayerTile(
        icon = icon, description = description, onClick = onClick, tag = PlayerActionRowPlan.tag(item),
        kind = PlayerKit.Kind.COMPACT, active = active,
        slot = ActionRowSize.Width, slotHeight = ActionRowSize.Height,
        onLongClick = onLongClick, longLabel = longLabel,
    )
}

/**
 * r41 item 53 + r42 + r55 item 21: the action row's sizes. Each action is its own 40 dp glass circle with a 20 dp icon
 * in a 48 x 48 touch slot (r52 A11Y-PLAYER-1: 48 dp minimum); there is no tray behind them.
 */
object ActionRowSize {
    val Width = 48.dp
    val Height = 48.dp
    val Tile = PlayerKit.Kind.COMPACT.tile
    val Icon = PlayerKit.Kind.COMPACT.icon
}

/**
 * r56 item 21: when the left cluster scrolls, its cut edge fades out (32 dp) instead of slicing a circle in half, so it
 * reads as "more this way". Draw phase only (no recomposition while scrolling); off when everything fits.
 */
private fun Modifier.scrollFade(state: androidx.compose.foundation.ScrollState): Modifier = this
    .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val w = 32.dp.toPx().coerceAtMost(size.width / 2f)
        val rtl = layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl
        val opaque = androidx.compose.ui.graphics.Color.Black
        val clear = androidx.compose.ui.graphics.Color.Transparent
        // In RTL the scroll's "forward" end is on the left.
        val fadeRight = if (rtl) state.canScrollBackward else state.canScrollForward
        val fadeLeft = if (rtl) state.canScrollForward else state.canScrollBackward
        if (fadeRight) drawRect(
            androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(opaque, clear), startX = size.width - w, endX = size.width),
            topLeft = androidx.compose.ui.geometry.Offset(size.width - w, 0f), size = androidx.compose.ui.geometry.Size(w, size.height),
            blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
        )
        if (fadeLeft) drawRect(
            androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(clear, opaque), startX = 0f, endX = w),
            size = androidx.compose.ui.geometry.Size(w, size.height),
            blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
        )
    }
