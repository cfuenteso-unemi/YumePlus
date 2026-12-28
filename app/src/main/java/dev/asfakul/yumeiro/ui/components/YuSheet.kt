/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MenuItemColors
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.only
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.MtPalette
import dev.asfakul.yumeiro.ui.theme.Yume

/** Test tag on every [YuSheet]; device and unit tests look for it to prove a popup is a sheet. */
const val YU_SHEET_TAG = "yu_sheet"
/** r42: present while a sheet draws the frosted (blurred) glass. */
const val YU_SHEET_FROST_TAG = "yu_sheet_frost"
const val YU_SHEET_BODY_TAG = "yu_sheet_body"

/**
 * r31 §2, the modal rule: every popup in Yumeiro is this one bottom sheet. It slides up over a scrim, has a
 * rounded top and the moon drag handle (none on TV, a remote can't drag), and closes by swipe, a tap outside
 * or Back, all with the same Material sheet motion. Full-screen pages and system dialogs are the only
 * exceptions (see SheetRuleTest's allowlist).
 *
 * The parameter list matches Material's `ModalBottomSheet` so a call site switches by changing the name.
 * Styling parameters ([shape], [containerColor], [scrimColor], [dragHandle]) are accepted for that drop-in
 * use and ignored on purpose: one modal style for the whole app. A caller that must keep the player's dark
 * look passes [palette] instead.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YuSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    @Suppress("UNUSED_PARAMETER") shape: Shape? = null,
    @Suppress("UNUSED_PARAMETER") containerColor: Color = Color.Unspecified,
    @Suppress("UNUSED_PARAMETER") scrimColor: Color = Color.Unspecified,
    @Suppress("UNUSED_PARAMETER") dragHandle: Any? = Unit,
    palette: MtPalette = LocalMtPalette.current,
    dismissOnBackPress: Boolean = true,
    dismissOnClickOutside: Boolean = true,
    /** r41 item 62: false for sheets that preview the picture behind them (picture and subtitle look). */
    frost: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    // r48: extension message cards wait while a sheet is open (they drew over "Show videos from" and took its taps).
    androidx.compose.runtime.DisposableEffect(Unit) {
        dev.asfakul.yumeiro.online.ExtensionPopups.sheetOpened()
        onDispose { dev.asfakul.yumeiro.online.ExtensionPopups.sheetClosed() }
    }
    CompositionLocalProvider(LocalMtPalette provides palette) {
        // r42: frosted glass for every modal, blurred in the app like the dock (see ModalGlass): the sheet draws a
        // blurred copy of the page under a dim and the glass fill. r41's window-manager blur is gone (many phones
        // reported it on and never drew it, leaving thin glass over a sharp page).
        val frostHere = dev.asfakul.yumeiro.ui.theme.LocalModalFrost.current
        val strength by dev.asfakul.yumeiro.ui.theme.GlassStyle.strength
        val testOff by dev.asfakul.yumeiro.ui.theme.LiquidGlass.testBlurOff
        val videoUp = dev.asfakul.yumeiro.ui.theme.ModalGlass.videoOnScreen.intValue > 0
        val frosted = dev.asfakul.yumeiro.ui.theme.ModalGlass.frosted(frost, true, frostHere, strength, videoUp, testOff)
        // The page's colour (a title's poster) tints the glass a little, so a sheet belongs to the page it opened on.
        val ambient = dev.asfakul.yumeiro.ui.theme.LocalAmbientColor.current?.value
        val fill = YuSheetDefaults.container(palette, frosted, ambient)
        val dim = YuSheetDefaults.scrim(palette.isDark, frosted)
        val radius = YuSheetDefaults.FrostRadius
        val handle = sheetDragHandle()
        // r42: the page under the sheet, copied once as it opens (the sheet's window cannot read the app's).
        val hostView = androidx.compose.ui.platform.LocalView.current
        val backdrop = remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
        val host = remember { mutableStateOf(androidx.compose.ui.unit.IntRect.Zero) }
        val bodyOnScreen = remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
        LaunchedEffect(frosted) {
            if (!frosted) android.util.Log.i("YuSheetFrost", "dense sheet (frost=$frost allowed=$frostHere strength=$strength video=$videoUp)")
            if (!frosted || backdrop.value != null) return@LaunchedEffect
            val window = hostView.context.hostActivity()?.window ?: return@LaunchedEffect
            val at = IntArray(2); window.decorView.getLocationOnScreen(at)
            host.value = androidx.compose.ui.unit.IntRect(at[0], at[1], at[0] + window.decorView.width, at[1] + window.decorView.height)
            backdrop.value = dev.asfakul.yumeiro.ui.theme.ModalGlass.snapshot(window)
            android.util.Log.i("YuSheetFrost", "copy of the page ${backdrop.value?.let { "${it.width}x${it.height}" } ?: "unavailable"} host=${host.value}")
        }
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        val closeLabel = androidx.compose.ui.res.stringResource(dev.asfakul.yumeiro.R.string.close)
        ModalBottomSheet(
            onDismissRequest = onDismissRequest,
            // r31c items 2 + 11: the one modal style, liquid glass (see-through sheet fill and the glass rim).
            // r32 item 19: no rim on this modifier. Material places the sheet (its drag offset) after it, so a
            // border here stayed at the top of the screen: two long vertical lines and a stray edge over the
            // page behind every sheet. The rim is drawn inside the sheet instead (sheetRim).
            modifier = modifier.testTag(YU_SHEET_TAG),
            sheetState = sheetState,
            shape = Yume.shapeSheet,
            // Frosted: the sheet's own surface is clear and the glass (blur + dim + fill) is drawn by the body below,
            // which covers the whole sheet (handle and the navigation bar strip included).
            containerColor = if (frosted) Color.Transparent else fill,
            contentColor = palette.textPrimary,
            tonalElevation = 0.dp,
            scrimColor = Color.Black.copy(alpha = dim),
            dragHandle = null,
            contentWindowInsets = { androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0) },
            properties = ModalBottomSheetProperties(
                shouldDismissOnBackPress = dismissOnBackPress,
                shouldDismissOnClickOutside = dismissOnClickOutside,
            ),
        ) {
            // r42: a long sheet stops [YuSheetDefaults.TopGap] under the status bar (or the cutout), so it never runs
            // up into the top bezel; its list scrolls inside instead. Before, with the sheet's own insets at zero,
            // a tall sheet (and a sheet opened from another sheet) grew to the very top edge of the screen.
            val density = androidx.compose.ui.platform.LocalDensity.current
            val windowH = with(density) { androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.height.toDp() }
            val topInset = with(density) {
                maxOf(
                    androidx.compose.foundation.layout.WindowInsets.statusBars.getTop(this),
                    androidx.compose.foundation.layout.WindowInsets.displayCutout.getTop(this),
                ).toDp()
            }
            val maxH = YuSheetDefaults.maxHeight(windowH, topInset)
            Column(
                Modifier.fillMaxWidth()
                    .then(if (maxH > 0.dp) Modifier.heightIn(max = maxH) else Modifier)
                    .testTag(YU_SHEET_BODY_TAG)
                    .then(if (frosted) Modifier.clip(Yume.shapeSheet)
                        .onGloballyPositioned { bodyOnScreen.value = it.positionOnScreen() }
                        .frostBackdrop(backdrop, bodyOnScreen, host, radius, YuSheetDefaults.glassWash(palette.isDark), fill,
                            YuSheetDefaults.container(palette, false, ambient))
                        .testTag(YU_SHEET_FROST_TAG) else Modifier)
                    .sheetRim({ 0 }, palette)
                    .windowInsetsPadding(
                        androidx.compose.foundation.layout.WindowInsets.safeDrawing.only(
                            androidx.compose.foundation.layout.WindowInsetsSides.Bottom + androidx.compose.foundation.layout.WindowInsetsSides.Horizontal,
                        ),
                    ),
            ) {
                if (handle != null) Box(
                    Modifier.fillMaxWidth().semantics {
                        contentDescription = closeLabel
                        if (dismissOnClickOutside) onClick { scope.launch { runCatching { sheetState.hide() } }.invokeOnCompletion { onDismissRequest() }; true }
                    },
                ) { handle() }
                Column(Modifier.fillMaxWidth().weight(1f, fill = false), content = content)
            }
        }
    }
}

private tailrec fun android.content.Context.hostActivity(): android.app.Activity? = when (this) {
    is android.app.Activity -> this
    is android.content.ContextWrapper -> baseContext.hostActivity()
    else -> null
}

/**
 * r42: the frosted glass. The copy of the page ([backdrop], window [host] on screen) is drawn blurred where the body
 * sits now ([bodyOnScreen]: it follows the slide and a drag), then the smoke and the thin glass over it. Until the
 * copy is in (a frame or two) the dense fill shows, never a see-through sheet over a sharp page.
 *
 * r75 (owner: sheets lag on 4 GB phones with a weak GPU): the copy is blurred once, at its own small size
 * ([dev.asfakul.yumeiro.ui.theme.ModalGlass.SNAPSHOT_SCALE]), and only moved while the sheet slides. Before, the layer
 * was recorded again on every frame of the slide (a new offset each frame), so the GPU blurred the whole sheet area
 * at full size on every frame; a recorded layer that does not change keeps its blurred pixels. The look is the same:
 * the blur radius is scaled with the copy.
 */
private fun Modifier.frostBackdrop(
    backdrop: androidx.compose.runtime.State<androidx.compose.ui.graphics.ImageBitmap?>,
    bodyOnScreen: androidx.compose.runtime.State<androidx.compose.ui.geometry.Offset>,
    host: androidx.compose.runtime.State<androidx.compose.ui.unit.IntRect>,
    radius: androidx.compose.ui.unit.Dp, wash: Color, fill: Color, dense: Color,
): Modifier = drawWithCache {
    val img = backdrop.value
    val h = host.value
    if (img == null || h.width <= 0 || h.height <= 0) return@drawWithCache onDrawBehind { drawRect(dense) }
    val sx = h.width.toFloat() / img.width
    val sy = h.height.toFloat() / img.height
    val px = (radius.toPx() / sx).coerceAtLeast(1f)
    val layer = obtainGraphicsLayer()
    layer.renderEffect = androidx.compose.ui.graphics.BlurEffect(px, px, androidx.compose.ui.graphics.TileMode.Clamp)
    layer.record(size = androidx.compose.ui.unit.IntSize(img.width, img.height)) {
        drawImage(img, filterQuality = androidx.compose.ui.graphics.FilterQuality.Low)
    }
    onDrawBehind {
        val at = bodyOnScreen.value
        clipRect {
            translate((h.left - at.x).roundToInt().toFloat(), (h.top - at.y).roundToInt().toFloat()) {
                scale(sx, sy, pivot = androidx.compose.ui.geometry.Offset.Zero) { drawLayer(layer) }
            }
        }
        drawRect(wash)
        drawRect(fill)
    }
}

/** A sheet state that refuses to hide by swipe or tap outside (used when a dialog asked not to be dismissed). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun rememberLockedSheetState(locked: Boolean): SheetState {
    // The state is created once; read the latest lock through an updated state so a sheet can unlock later.
    val lock = androidx.compose.runtime.rememberUpdatedState(locked)
    return rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = { !lock.value || it != SheetValue.Hidden })
}

/**
 * Drop-in for Material's `DropdownMenu` (same main parameters): the menu opens as a [YuSheet] instead of a
 * floating popup, so every menu follows the modal rule. When [expanded] turns false the sheet slides out
 * before it leaves the screen. Anchor-only parameters are accepted and ignored. Pair it with [YuMenuItem]
 * (DropdownMenuItem caps its width at 280dp, which looks cut off in a full-width sheet).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YuMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    @Suppress("UNUSED_PARAMETER") offset: DpOffset = DpOffset(0.dp, 0.dp),
    @Suppress("UNUSED_PARAMETER") containerColor: Color = Color.Unspecified,
    @Suppress("UNUSED_PARAMETER") shape: Shape? = null,
    title: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    var shown by remember { mutableStateOf(expanded) }
    // r52 (TV API 24, run 49031279610, GroupR48 b_): a menu opened again shortly after it (or another sheet) closed
    // reused the sheet state its last hide() left behind and stopped partway up, its lower items under the screen
    // edge and no scrim. Each opening now gets a fresh sheet state, so it always slides fully into view.
    var opening by remember { mutableIntStateOf(0) }
    val state = androidx.compose.runtime.key(opening) { rememberModalBottomSheetState(skipPartiallyExpanded = true) }
    var hiding by remember { mutableStateOf(false) }
    LaunchedEffect(expanded) {
        // Also when it is opened again while still sliding away (that hide was cancelled half way).
        when {
            expanded -> {
                if (!shown || hiding) opening++
                hiding = false
                shown = true
            }
            shown -> {
                hiding = true
                // A cancelled hide (opened again meanwhile) must not go on to remove the sheet it no longer owns.
                val hidden = runCatching { state.hide() }
                hidden.exceptionOrNull()?.let { if (it is kotlinx.coroutines.CancellationException) throw it }
                hiding = false
                shown = false
            }
        }
    }
    if (!shown) return
    YuSheet(onDismissRequest = onDismissRequest, sheetState = state) {
        Column(
            modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 8.dp),
        ) {
            if (title != null) {
                val p = LocalMtPalette.current
                androidx.compose.material3.Text(
                    title, color = p.textSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                )
            }
            content()
        }
    }
}

/**
 * Drop-in for Material's `DropdownMenuItem` inside a [YuMenu]: a full-width 56dp row (thumb-sized, TV focusable)
 * with the same slots. [colors] is honoured when a caller tints an item (e.g. a red "Delete").
 */
@Composable
fun YuMenuItem(
    text: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    enabled: Boolean = true,
    colors: MenuItemColors? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 24.dp),
) {
    val p = LocalMtPalette.current
    val textColor = colors?.let { if (enabled) it.textColor else it.disabledTextColor } ?: if (enabled) p.textPrimary else p.textTertiary
    val iconColor = colors?.let { if (enabled) it.leadingIconColor else it.disabledLeadingIconColor } ?: if (enabled) p.textSecondary else p.textTertiary
    val trailColor = colors?.let { if (enabled) it.trailingIconColor else it.disabledTrailingIconColor } ?: iconColor
    Row(
        modifier = modifier.fillMaxWidth().heightIn(min = SheetItemMinHeight)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(contentPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
    ) {
        if (leadingIcon != null) {
            CompositionLocalProvider(LocalContentColor provides iconColor) { Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) { leadingIcon() } }
            Spacer(Modifier.size(16.dp))
        }
        Box(Modifier.weight(1f)) {
            CompositionLocalProvider(LocalContentColor provides textColor) {
                ProvideTextStyle(TextStyle(color = textColor, fontSize = 16.sp, fontWeight = FontWeight.Medium)) { text() }
            }
        }
        if (trailingIcon != null) {
            Spacer(Modifier.size(12.dp))
            CompositionLocalProvider(LocalContentColor provides trailColor) { trailingIcon() }
        }
    }
}

/** Menu rows are thumb-sized (Material touch target 48dp, plus breathing room). */
private val SheetItemMinHeight: Dp = 56.dp

/** The one modal fill (r31c items 2 + 11), shared by every sheet, menu and dialog. */
object YuSheetDefaults {
    /** r42: the room a full-height sheet leaves under the status bar (Material's own sheets keep about 56 dp; 40 dp
     *  keeps a long list long while the page's top still shows, so it reads as a sheet, not a page). */
    val TopGap = 40.dp

    /** The tallest a sheet may be: the window less the status bar / cutout and [TopGap]. Pure. */
    fun maxHeight(windowH: androidx.compose.ui.unit.Dp, topInset: androidx.compose.ui.unit.Dp): androidx.compose.ui.unit.Dp =
        if (windowH <= 0.dp) 0.dp else (windowH - topInset - TopGap).coerceAtLeast(windowH * 0.5f)

    fun container(
        p: MtPalette, frosted: Boolean = false, ambient: Color? = null,
        strength: dev.asfakul.yumeiro.ui.theme.GlassStyle.Strength = dev.asfakul.yumeiro.ui.theme.GlassStyle.strength.value,
    ): Color = dev.asfakul.yumeiro.ui.theme.LiquidGlass.fill(
        p, dev.asfakul.yumeiro.ui.theme.LiquidGlass.Level.SHEET, blur = frosted, strength = strength, ambient = ambient,
        dim = glassDim(p.isDark, frosted),
    )

    /**
     * r42: the dim laid on the page under the sheet's glass. Dense: the scrim (the page dimmed, then the sheet).
     * Frosted (dark themes): a deeper smoke over the blurred copy, so the glass itself can be thin (about a fifth of
     * the page shows through, as through the dock) and every ink still keeps 4.5:1 over a pure white page.
     */
    fun glassDim(dark: Boolean, frosted: Boolean): Float = if (frosted && dark) 0.70f else scrim(dark, frosted)

    /** r42: what the frosted sheet lays over the blurred page: a black smoke (dark themes) or a white wash (light). */
    fun glassWash(dark: Boolean): Color =
        if (dark) Color.Black.copy(alpha = glassDim(true, true)) else Color.White.copy(alpha = dev.asfakul.yumeiro.ui.theme.LiquidGlass.LIGHT_SHEET_WASH)

    /** The dim behind a sheet; with the backdrop frosted a lighter dim is enough to set the sheet apart. */
    fun scrim(dark: Boolean, frosted: Boolean): Float = if (frosted) (if (dark) 0.50f else 0.30f) else (if (dark) 0.56f else 0.40f)

    /** r41 item 62: how far the page behind a modal is blurred (Settings > Appearance > Glass). */
    val FrostRadius get() = dev.asfakul.yumeiro.ui.theme.GlassStyle.sheetBlur(dev.asfakul.yumeiro.ui.theme.GlassStyle.strength.value)
}


/**
 * r32 item 19: the sheet's glass rim, drawn from the content (it moves with the sheet). It runs past the bottom, so
 * the sheet's own clip leaves one clean outline: the rounded top and the two sides, no bottom edge.
 */
internal fun Modifier.sheetRim(handleHeight: () -> Int, palette: MtPalette): Modifier = drawBehind {
    val w = dev.asfakul.yumeiro.ui.theme.LiquidGlass.Rim.toPx()
    val top = -handleHeight().toFloat()
    val outline = Yume.shapeSheet.createOutline(
        androidx.compose.ui.geometry.Size(size.width - w, size.height - top + w * 8), layoutDirection, this)
    // r41 item 62: a specular liquid edge (bright where the light catches the rounded top, fading down the sides).
    val brush = dev.asfakul.yumeiro.ui.theme.GlassStyle.rimBrush(palette, 0f, minOf(size.height - top, 220.dp.toPx()))
    translate(left = w / 2, top = top + w / 2) {
        drawOutline(outline, brush, style = androidx.compose.ui.graphics.drawscope.Stroke(w))
    }
}
