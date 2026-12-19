package dev.asfakul.yumeiro.ui.screens.video

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import androidx.compose.runtime.ReadOnlyComposable

/**
 * r42: one button language for the full-screen player (sizes first measured from AnymeX, MIT, studied, not copied).
 * r55 item 21 (owner: "too boxy, double boxes; individual circular controls, rounded translucent glass"): every control
 * is a circle of the same glass (D53-11): a dark wash, a light frost and a thin rim. No tray is drawn behind a group of
 * buttons any more, so there is never a box in a box. Compact (tools, action row) is a 40 dp circle with a 20 dp icon
 * in a 48 dp touch slot; Normal / Primary (Back) 44 / 24; Round (centre) 52 / 26. On TV every circle is 1.2x (10 ft).
 * Press: a short spring to 0.92. Focus (TV, keyboard): a 2 dp white ring and a spring to 1.08.
 */
object PlayerKit {
    enum class Kind(val tile: Dp, val icon: Dp, val radius: Dp) {
        COMPACT(40.dp, 20.dp, 20.dp),
        NORMAL(44.dp, 24.dp, 22.dp),
        PRIMARY(44.dp, 24.dp, 22.dp),
        /** r53 item 21: the centre buttons (previous, rewind, forward, next) are round glass: corner = half the tile. */
        ROUND(52.dp, 26.dp, 26.dp),
    }

    /** r55 item 21: the TV edition draws the player's circles and labels this much bigger (read from the sofa). */
    const val TV_SCALE = 1.2f
    fun scale(tv: Boolean): Float = if (tv) TV_SCALE else 1f

    /** Every control is a circle. */
    val Shape = androidx.compose.foundation.shape.CircleShape

    /**
     * r53 item 21: the round glass (D53-11). A dark wash under a light frost keeps the button readable on bright and dark
     * frames alike; the rim catches the light. r55: shared by every control.
     */
    val GlassScrim = Color.Black.copy(alpha = 0.28f)
    val GlassFill = Color.White.copy(alpha = 0.14f)
    val GlassRim = Color.White.copy(alpha = 0.24f)
    val FocusFill = Color.White.copy(alpha = 0.26f)

    val Rim = 0.5.dp
    val ActiveFill: Color @Composable @ReadOnlyComposable get() = SpotifyGreen.copy(alpha = 0.22f)
    val ActiveRim: Color @Composable @ReadOnlyComposable get() = SpotifyGreen.copy(alpha = 0.45f)
    const val PRESS_SCALE = 0.92f
    const val FOCUS_SCALE = 1.08f

    /**
     * Yumeiro's info chips under the title (r42): 12 sp w600 in the accent on 15 % of it, 8 dp corners, 8 / 2 padding.
     * r55 item 21 keeps this look for the media chips (1080p, HEVC, 10-bit, HDR10, AAC 5.1): Yumeiro text chips, no logos.
     */
    val ChipShape = RoundedCornerShape(8.dp)
    val ChipFill: Color @Composable @ReadOnlyComposable get() = SpotifyGreen.copy(alpha = 0.15f)
    val ChipText: TextUnit = 12.sp
    /** r56: a dark wash under the chip's accent tint, so the accent text keeps its contrast on a bright frame too. */
    val ChipWash = Color.Black.copy(alpha = 0.45f)

    /** The title pill: 44 dp high, fully round; the title 14 sp w600. */
    val TitleText: TextUnit = 14.sp
    val TitlePillHeight = 44.dp

    /** The play / pause button: an 80 dp target with a 42 dp icon; 32 dp between the centre buttons. */
    val PlaySize = 80.dp
    val PlayIcon = 42.dp
    val CenterGap = 32.dp
    val CenterGapWithSeek = 20.dp

    /** r55 item 21: the gap between two separate circles (no tray behind them). */
    val ToolGap = 4.dp
}

/** r55 item 21: the glass every player control and the title pill are drawn with (no blur: alpha layers, cheap). */
internal fun Modifier.playerGlass(shape: androidx.compose.ui.graphics.Shape, focused: Boolean = false, fill: Color = PlayerKit.GlassFill, rim: Color = PlayerKit.GlassRim): Modifier =
    this.clip(shape)
        .background(PlayerKit.GlassScrim)
        .background(if (focused) PlayerKit.FocusFill else fill)
        .border(BorderStroke(if (focused) 2.dp else PlayerKit.Rim, if (focused) Color.White else rim), shape)

/**
 * Undoes the app-wide text scale (UiScale.TEXT_FACTOR) inside the player so its labels read at AnymeX's sizes.
 * The player sits on video, not in a list, so it keeps its own type scale.
 */
@Composable
internal fun playerSp(sp: TextUnit): TextUnit {
    val sys = androidx.compose.ui.platform.LocalConfiguration.current.fontScale
    val f = dev.asfakul.yumeiro.ui.theme.UiScale.textFactor(sys / dev.asfakul.yumeiro.ui.theme.UiScale.TEXT_FACTOR, dev.asfakul.yumeiro.ui.theme.UiScale.compact)
    return (sp.value / f).sp
}

@Composable
internal fun PlayerTile(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    tag: String,
    modifier: Modifier = Modifier,
    kind: PlayerKit.Kind = PlayerKit.Kind.COMPACT,
    active: Boolean = false,
    enabledLook: Boolean = true,
    /** Outer slot (touch target); the tile sits in its centre. Defaults to the tile itself. */
    slot: Dp = kind.tile,
    slotHeight: Dp = slot,
    onLongClick: (() -> Unit)? = null,
    longLabel: String? = null,
    iconTint: Color? = null,
) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        when { pressed -> PlayerKit.PRESS_SCALE; focused -> PlayerKit.FOCUS_SCALE; else -> 1f },
        spring(dampingRatio = 0.6f, stiffness = 700f), label = "tile",
    )
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val k = PlayerKit.scale(dev.asfakul.yumeiro.Edition.isTv)
    val tile = kind.tile * k
    val fill = if (active) PlayerKit.ActiveFill else PlayerKit.GlassFill
    val rim = if (active) PlayerKit.ActiveRim else PlayerKit.GlassRim
    val tint = iconTint ?: when {
        active -> SpotifyGreen
        !enabledLook -> Color.White.copy(alpha = 0.4f)
        else -> Color.White.copy(alpha = 0.95f)
    }
    Box(
        modifier
            .size(width = maxOf(slot * k, tile), height = maxOf(slotHeight * k, tile))
            .combinedClickable(
                interactionSource = source,
                indication = null,
                role = Role.Button,
                onClick = onClick,
                onLongClick = onLongClick ?: { dev.asfakul.yumeiro.ui.components.AppMessages.show(ctx, description) },
                onLongClickLabel = longLabel,
            )
            .semantics { contentDescription = description }
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(tile)
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .playerGlass(PlayerKit.Shape, focused, if (pressed) fill.copy(alpha = (fill.alpha + 0.10f).coerceAtMost(1f)) else fill, rim)
                .testTag("${tag}_tile"),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(kind.icon * k))
        }
    }
}

/** Yumeiro's info chip (r42) under the player title: media facts, clock, battery. Same look on every theme's accent. */
@Composable
internal fun PlayerInfoChip(text: String, tag: String, modifier: Modifier = Modifier) {
    Text(
        text,
        color = SpotifyGreen,
        fontSize = playerSp(PlayerKit.ChipText) * PlayerKit.scale(dev.asfakul.yumeiro.Edition.isTv),
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        modifier = modifier.clip(PlayerKit.ChipShape).background(PlayerKit.ChipWash).background(PlayerKit.ChipFill)
            .padding(horizontal = 8.dp, vertical = 2.dp).testTag(tag),
    )
}

/**
 * r55 item 21: a group of player circles. It used to be a glass tray around the tiles (a box in a box); now it only
 * spaces the separate circles.
 */
@Composable
internal fun PlayerTray(modifier: Modifier = Modifier, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    androidx.compose.foundation.layout.Row(
        modifier,
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(PlayerKit.ToolGap),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/**
 * r42: the online player's tools (Episodes, Sources, Skip...) sit at the trailing end of the top bar, the way AnymeX
 * places its top buttons. The tray publishes its width here so the title ends before it.
 */
object PlayerTopReserve {
    val width = androidx.compose.runtime.mutableStateOf(0.dp)
}

/** Reports the node's width in dp (the top tray's reserve). */
internal fun Modifier.onSizeChangedDp(density: androidx.compose.ui.unit.Density, onWidth: (Dp) -> Unit): Modifier =
    this.onSizeChanged { onWidth(with(density) { it.width.toDp() }) }
