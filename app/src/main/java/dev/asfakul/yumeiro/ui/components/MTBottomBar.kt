/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.components

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import dev.asfakul.yumeiro.ui.theme.liquidChrome
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import dev.asfakul.yumeiro.ui.screens.extras.tourTarget
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.horizontalScroll
import dev.asfakul.yumeiro.ui.navigation.bottomNavItems
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.Yume
import dev.asfakul.yumeiro.ui.theme.yuRound

// ---- Floating bottom dock metrics -----------------------------------------------------------
val DockHorizontalPadding = 14.dp
val DockBottomPadding = 12.dp
val DockMaxWidth = 480.dp
/*
 * Round 10 made the nav pill 68 dp. F11 (Beta chapter, owner: "too tall"): SkyStream's floating
 * pill is 64 dp icon-only; Yumeiro keeps labels and is now 60 dp, with the icon and label sharing
 * one capsule (B6). The music mini player keeps its 68 dp and the junction corners when docked
 * above. Pages measure the dock, so content padding follows automatically.
 */
val DockNavHeight = 56.dp // r41 item 53 (was 60)
val DockMiniHeight = 68.dp
val DockGap = 2.dp
/** Space between the floating mini-player pill and the nav pill. */
val DockPillGap = 10.dp
val DockStandaloneCorner = 24.dp
val DockOuterCorner = 22.dp
val DockJunctionCorner = 6.dp

/**
 * r31 §4 (owner): the Yumeiro navigation bar, a compact floating capsule (AnymeX-style idea, own
 * code). Built-in links include Yumix, Music, Reading, Library, Explore and Settings, followed by
 * custom links; with more than five the row scrolls sideways and keeps the lit link in view.
 *
 * - Active link: a wide pill holding its filled icon and its label; inactive links: icon only
 *   (the label stays the TalkBack name). The pill grows and fades in with one spring; with
 *   reduced motion it jumps.
 * - Liquid glass (r31c item 2, [dev.asfakul.yumeiro.ui.theme.LiquidGlass]): see-through, blurred where the
 *   device allows, a soft top sheen and a gold hairline; the music bar above uses the same look.
 * Routes, test tags and TalkBack labels follow the items.
 */
@Composable
fun MTBottomBar(
    currentRoute: String,
    onNavigateToRoute: (String) -> Unit,
    modifier: Modifier = Modifier,
    /** True while the mini player is docked right above this bar. */
    joinedWithMiniPlayer: Boolean = false,
    /** What the bar shows (fixed links, then custom links). */
    items: List<dev.asfakul.yumeiro.ui.navigation.BottomNavItem> = bottomNavItems,
    /**
     * R28 item 28: true under a sub-page. The link it was opened from still looks selected there,
     * and a tap on it goes back to that page instead of being ignored.
     */
    onSubPage: Boolean = false,
    /** r31 corrections item 15: a tap on the link already shown (e.g. Yumix goes back to its top). */
    onReselect: (String) -> Unit = {},
) {
    val palette = LocalMtPalette.current
    val reduced = reducedMotion()
    val glass = DockGlass.colors(palette)
    val shape = if (joinedWithMiniPlayer) {
        RoundedCornerShape(topStart = DockJunctionCorner, topEnd = DockJunctionCorner, bottomStart = DockOuterCorner, bottomEnd = DockOuterCorner)
    } else RoundedCornerShape(percent = 50)
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = DockHorizontalPadding, end = DockHorizontalPadding, bottom = DockBottomPadding)
            .testTag("mt_bottom_navigation_bar")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(DockNavHeight)
                // r31c item 2: liquid glass, the feed shows (blurred) through the bar; no solid parent, no
                // drop shadow (a shadow under a see-through bar reads as a dark slab).
                .clip(shape)
                .liquidChrome()
                .background(glass.sheen, shape)
                .border(1.dp, glass.rim, shape)
        ) {
            val scroll = items.size > NavCapsule.FitCount
            val rowState = androidx.compose.foundation.rememberScrollState()
            Row(
                modifier = Modifier.fillMaxSize()
                    // r31 §4: a scrolling bar fades its cut edges instead of slicing a link in half.
                    .then(if (scroll) Modifier.navEdgeFade(rowState) else Modifier)
                    .then(if (scroll) Modifier.horizontalScroll(rowState) else Modifier)
                    .padding(horizontal = NavCapsule.RowPad),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (scroll) Arrangement.spacedBy(2.dp) else Arrangement.SpaceBetween,
            ) {
                items.forEach { item ->
                    val isSelected = currentRoute == item.route
                    // One value per link drives its width (weight), pill alpha and label reveal.
                    val on by animateFloatAsState(
                        if (isSelected) 1f else 0f,
                        if (reduced) androidx.compose.animation.core.snap() else NavCapsule.spec(),
                        label = "navLinkOn",
                    )
                    NavLink(
                        item = item, selected = isSelected, on = { on }, reduced = reduced, glass = glass,
                        modifier = if (scroll) Modifier else Modifier.weight(NavCapsule.weight(on), fill = true),
                        scrolling = scroll,
                    ) {
                        if (!isSelected || onSubPage) {
                            haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.SegmentTick)
                            onNavigateToRoute(item.route)
                        } else onReselect(item.route)
                    }
                }
            }
        }
    }
}

@Composable
private fun NavLink(
    item: dev.asfakul.yumeiro.ui.navigation.BottomNavItem,
    selected: Boolean,
    on: () -> Float,
    reduced: Boolean,
    glass: DockGlass.Colors,
    modifier: Modifier,
    scrolling: Boolean,
    onClick: () -> Unit,
) {
    val hasNewFeature = FeatureNovelties.hasUnseen(FeatureNovelty.forShortcut(item.route))
    val tint by animateColorAsState(if (selected) glass.active else glass.inactive, label = "navTint")
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val bring = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    // Scrolling bar: bring the lit link into view once it has been laid out.
    androidx.compose.runtime.LaunchedEffect(selected, scrolling) {
        if (scrolling && selected) {
            androidx.compose.runtime.withFrameNanos { }
            runCatching { bring.bringIntoView() }
        }
    }
    Box(
        modifier = modifier
            .height(NavCapsule.Height)
            .then(if (scrolling) Modifier.widthIn(min = NavCapsule.MinWidth) else Modifier)
            .androidxBringIntoView(bring)
            .clip(CircleShape)
            .clickable(
                interactionSource = source,
                indication = androidx.compose.material3.ripple(bounded = true, color = glass.active),
                role = Role.Tab,
                onClickLabel = item.label,
                onClick = onClick,
            )
            .then(if (focused) Modifier.border(2.dp, glass.active, CircleShape) else Modifier)
            .semantics { this.selected = selected; contentDescription = item.label }
            .testTag(item.testTag)
            .tourTarget(item.testTag),
        contentAlignment = Alignment.Center,
    ) {
        // The pill: drawn behind, its alpha read in the draw phase only.
        Box(
            Modifier.matchParentSize()
                .drawBehind { drawRoundRect(glass.pill, alpha = on(), cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2f)) }
                .testTag(if (selected) "nav_capsule" else "nav_capsule_off")
        )
        Row(
            Modifier.padding(horizontal = NavCapsule.PillPad),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            // r34 item 22: the icon dips under the finger and gives one soft pop when its page becomes the lit one
            // (both drawn in graphicsLayer, so no extra composition; off with reduced motion).
            val pop = remember { androidx.compose.animation.core.Animatable(1f) }
            val wasSelected = remember { booleanArrayOf(selected) }
            androidx.compose.runtime.LaunchedEffect(selected) {
                if (selected && !wasSelected[0] && !reduced) {
                    pop.snapTo(NavCapsule.POP_FROM)
                    pop.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.45f, stiffness = 520f))
                }
                wasSelected[0] = selected
            }
            Box(
                Modifier.size(NavCapsule.IconBox).yuPressScale(source, NavCapsule.PRESS)
                    .graphicsLayer { val v = pop.value; scaleX = v; scaleY = v }
                    .testTag(if (selected) "nav_active_pill" else "nav_pill_off"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(NavCapsule.Icon).testTag(if (selected) "nav_icon_filled" else "nav_icon_outline"),
                )
                if (hasNewFeature) NewFeatureDot(Modifier.align(Alignment.TopStart))
                if (item.route.endsWith(":news")) {
                    val unseen = dev.asfakul.yumeiro.fork.NewsBadge.count()
                    if (unseen > 0) androidx.compose.material3.Badge(Modifier.align(Alignment.TopEnd)) {
                        androidx.compose.material3.Text(if (unseen > 99) "99+" else unseen.toString())
                    }
                }
            }
            androidx.compose.animation.AnimatedVisibility(
                visible = selected,
                enter = if (reduced) androidx.compose.animation.EnterTransition.None else
                    androidx.compose.animation.expandHorizontally(NavCapsule.sizeSpec()) + androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(160, 60)),
                exit = if (reduced) androidx.compose.animation.ExitTransition.None else
                    androidx.compose.animation.shrinkHorizontally(NavCapsule.sizeSpec()) + androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(90)),
                label = "navLabel",
            ) {
                Text(
                    item.label,
                    color = tint,
                    style = MaterialTheme.typography.labelLarge,
                    fontSize = NavCapsule.LabelSize,
                    lineHeight = NavCapsule.LabelLine,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 6.dp).testTag("nav_label_${item.testTag}").clearAndSetSemantics { },
                )
            }
        }
    }
}

/** Soft fades on the sides that have more links beyond them (read in the draw phase only). */
private fun Modifier.navEdgeFade(state: androidx.compose.foundation.ScrollState): Modifier = this
    .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val w = NavCapsule.EdgeFade.toPx()
        if (state.canScrollBackward) drawRect(
            androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), startX = 0f, endX = w),
            size = androidx.compose.ui.geometry.Size(w, size.height), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
        )
        if (state.canScrollForward) drawRect(
            androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = size.width - w, endX = size.width),
            topLeft = androidx.compose.ui.geometry.Offset(size.width - w, 0f), size = androidx.compose.ui.geometry.Size(w, size.height),
            blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
        )
    }

private fun Modifier.androidxBringIntoView(r: androidx.compose.foundation.relocation.BringIntoViewRequester): Modifier =
    this.bringIntoViewRequester(r)

/**
 * r31 §4 + r31c item 2: the glass look shared by the navigation bar and the music bar, from the one
 * palette: the liquid-glass fill ([fill], used where no blur runs), a soft top sheen, a gold hairline,
 * a gold-tinted pill and gold active content.
 */
object DockGlass {
    class Colors(
        val fill: Color,
        val sheen: androidx.compose.ui.graphics.Brush,
        val rim: Color,
        val pill: Color,
        val active: Color,
        val inactive: Color,
    )

    fun colors(p: dev.asfakul.yumeiro.ui.theme.MtPalette): Colors {
        val gold = if (p.isDark) p.accentBright else p.accent
        return Colors(
            fill = dev.asfakul.yumeiro.ui.theme.LiquidGlass.fill(p, dev.asfakul.yumeiro.ui.theme.LiquidGlass.Level.CHROME),
            sheen = androidx.compose.ui.graphics.Brush.verticalGradient(
                listOf(Color.White.copy(alpha = if (p.isDark) 0.06f else 0.20f), Color.Transparent),
            ),
            rim = gold.copy(alpha = if (p.isDark) 0.26f else 0.32f),
            pill = gold.copy(alpha = if (p.isDark) 0.20f else 0.16f),
            active = gold,
            inactive = p.textSecondary,
        )
    }
}

/**
 * Capsule geometry and motion. B6 (Beta chapter): the one capsule encloses the selected tab's icon
 * AND its label (it used to sit behind the icon only, with the label floating under it). Tabs are
 * centred in the [DockNavHeight] bar: icon box [IconBox], [Gap], one label line [LabelLine] = 36 dp
 * of content inside a [Height] capsule (6 dp air above and below).
 */
object NavCapsule {
    val Height = 40.dp // r41 item 53 (was 44)
    val Icon = 20.dp // r41 item 53 (was 22); r33 item 25: one step under AnymeX 24 / Zangetsu 23
    val IconBox = 22.dp
    /** r34 item 22: icon press dip and the pop a newly lit icon springs back from. */
    const val PRESS = 0.86f
    const val POP_FROM = 0.82f
    val LabelSize = 10.5.sp // r41 item 53 (was 11); r33 item 25: Zangetsu 10-11, a step under Material / AnymeX 12
    val LabelLine = 16.sp
    val PillPad = 14.dp
    val RowPad = 8.dp
    /** Links that fit the bar's width before it scrolls sideways. */
    const val FitCount = 5
    /** Width of one link while the row scrolls (icon-only links stay a comfortable target). */
    val MinWidth = 52.dp
    /** The lit link is wider: its pill holds the label. */
    fun weight(selected: Boolean): Float = if (selected) 2.3f else 1f
    /** Width of the fade at a scrolling bar's cut edge. */
    val EdgeFade = 22.dp
    /** The animated width share: 1 (icon only) to 2.3 (pill with label). */
    fun weight(on: Float): Float = 1f + 1.3f * on.coerceIn(-0.1f, 1.2f)
    /** One small overshoot, settles in about 300 ms. */
    fun spec(): androidx.compose.animation.core.AnimationSpec<Float> =
        androidx.compose.animation.core.spring(dampingRatio = 0.82f, stiffness = 480f)
    fun sizeSpec(): androidx.compose.animation.core.FiniteAnimationSpec<androidx.compose.ui.unit.IntSize> =
        androidx.compose.animation.core.spring(dampingRatio = 0.9f, stiffness = 520f)
}
