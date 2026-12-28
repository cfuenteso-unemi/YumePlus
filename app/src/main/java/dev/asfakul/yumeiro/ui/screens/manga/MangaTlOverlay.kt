/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.manga

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.sources.manga.MangaTlPlan
import dev.asfakul.yumeiro.sources.manga.MangaTlStyle
import dev.asfakul.yumeiro.ui.theme.yuRound

/** r62 item 10 (4): the style a translated box is drawn with, readable by device tests (preview and page boxes). */
val TlStyleKey = SemanticsPropertyKey<String>("TlStyle")
var SemanticsPropertyReceiver.tlStyle by TlStyleKey

/** r62: Google Fonts through the system's font provider (Play services); missing provider = the system font. */
private val fontProvider by lazy {
    androidx.compose.ui.text.googlefonts.GoogleFont.Provider("com.google.android.gms.fonts", "com.google.android.gms", R.array.yu_gms_font_certs)
}

/** The family for [f]: the phone's own, or a downloadable Google Font (falls back to the system font until loaded). */
fun tlFontFamily(f: MangaTlStyle.Font, weight: MangaTlStyle.Weight): FontFamily = when {
    f.system != null -> when (f.system) {
        "serif" -> FontFamily.Serif
        "monospace" -> FontFamily.Monospace
        else -> runCatching { FontFamily(android.graphics.Typeface.create(f.system, android.graphics.Typeface.NORMAL)) }.getOrDefault(FontFamily.SansSerif)
    }
    f.google != null -> runCatching {
        FontFamily(androidx.compose.ui.text.googlefonts.Font(androidx.compose.ui.text.googlefonts.GoogleFont(f.google), fontProvider, FontWeight(weight.value)))
    }.getOrDefault(FontFamily.Default)
    else -> FontFamily.Default
}

/** The text style of a translated box for [s] (colour kept readable on the fill). */
@Composable
internal fun tlTextStyle(s: MangaTlStyle.Style): TextStyle {
    val family = remember(s.font, s.weight) { tlFontFamily(s.font, s.weight) }
    val color = Color(MangaTlStyle.readable(s).toInt())
    val onArt = s.fillAlpha < 30
    return TextStyle(
        color = color, fontFamily = family, fontWeight = FontWeight(s.weight.value),
        textAlign = when (s.align) { MangaTlStyle.Align.START -> TextAlign.Start; MangaTlStyle.Align.END -> TextAlign.End; else -> TextAlign.Center },
        // Text straight on the art gets an outline-like shadow in the opposite tone, so it stays readable.
        shadow = if (onArt) Shadow(if (MangaTlStyle.luma(MangaTlStyle.readable(s)) > 0.5f) Color.Black else Color.White, blurRadius = 4f) else null,
    )
}

/** One translated box: fill, text fitted inside (auto size between the style's limits). */
@Composable
internal fun TlBubbleText(text: String, s: MangaTlStyle.Style, modifier: Modifier) {
    val (min, max) = MangaTlStyle.sizeRange(s)
    val fill = Color(s.fill.toInt()).copy(alpha = s.fillAlpha / 100f)
    // 22-Dec item 37: Arabic (and any right-to-left translation) is laid out right to left; text that still does not
    // fit at the smallest size ends in "…" and is clipped to the box, so nothing is ever drawn outside the bubble.
    val rtl = remember(text) { dev.asfakul.yumeiro.sources.manga.MangaTlBubble.isRtl(text) }
    val style = tlTextStyle(s).let { if (rtl) it.copy(textDirection = TextDirection.Rtl) else it }
    Box(modifier.clipToBounds().background(fill, yuRound(6)).semantics { tlStyle = s.describe() }, contentAlignment = Alignment.Center) {
        BasicText(text, Modifier.padding(2.dp).fillMaxWidth(), style = style, overflow = TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(minFontSize = min.sp, maxFontSize = max.coerceAtLeast(min + 1).sp, stepSize = 0.5.sp))
    }
}

/** One page's translations and the page's size in pixels (what [TlOverlay] places them on). */
internal data class TlPageBoxes(val bubbles: List<MangaTlPlan.Bubble>, val index: Int, val w: Int, val h: Int)

/**
 * F-11 / r62: translated bubbles drawn over one page, placed with the same scaling as the page image, in the
 * person's style. Box numbers (test tags) follow reading order. Long-press hides one box.
 */
@Composable
internal fun TlOverlay(page: TlPageBoxes, fillWidth: Boolean, style: MangaTlStyle.Style, modifier: Modifier) {
    val bubbles = page.bubbles; val pageIndex = page.index; val w = page.w; val h = page.h
    BoxWithConstraints(modifier) {
        val (k, dx, dy) = MangaTlPlan.fit(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat(), w, h, fillWidth)
        val density = LocalDensity.current
        var hidden by remember(bubbles) { mutableStateOf(emptySet<Int>()) }
        bubbles.forEachIndexed { i, b ->
            if (i in hidden) return@forEachIndexed
            val box = dev.asfakul.yumeiro.sources.manga.MangaTlBubble.place(b, w); val l = box[0]; val t = box[1]; val r = box[2]; val bt = box[3]
            TlBubbleText(b.text, style,
                Modifier.offset { IntOffset((dx + l * k).toInt(), (dy + t * k).toInt()) }
                    .size(with(density) { ((r - l) * k).toDp() }, with(density) { ((bt - t) * k).toDp() })
                    .pointerInput(b) { detectTapGestures(onLongPress = { hidden = hidden + i }) }
                    .semantics { contentDescription = b.text }
                    .testTag("tl_box_${pageIndex}_$i"))
        }
    }
}
