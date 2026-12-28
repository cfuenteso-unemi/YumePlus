/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette

/** One number in a [SpaceHero]: "44 healthy". */
class SpaceStat(val value: String, val label: String, val tint: Color, val tag: String)

/** What a [SpaceHero] says: its kanji watermark, title, one line and tint. */
class SpaceLook(val kana: String, val title: String, val summary: String, val tint: Color)

/**
 * 22-Dec items 65 / 67 / 69: the Yumeiro Space look for a settings tool page. A quiet tinted banner with the page's
 * kanji as a watermark, the title and one line, and a row of stats underneath.
 */
@Composable
fun SpaceHero(look: SpaceLook, stats: List<SpaceStat> = emptyList(), tag: String = "space_hero") {
    val kana = look.kana
    val title = look.title
    val summary = look.summary
    val tint = look.tint
    val p = LocalMtPalette.current
    val shape = dev.asfakul.yumeiro.ui.theme.Yume.shapeLg
    Box(
        Modifier.fillMaxWidth().clip(shape)
            .background(Brush.horizontalGradient(listOf(tint.copy(alpha = if (p.isDark) 0.22f else 0.16f), tint.copy(alpha = 0.05f), Color.Transparent)))
            .border(1.dp, rememberMoonHairline(), shape).testTag(tag),
    ) {
        Text(kana, color = tint.copy(alpha = if (p.isDark) 0.16f else 0.2f), fontSize = 64.sp, fontWeight = FontWeight.Black, maxLines = 1,
            modifier = Modifier.align(Alignment.TopEnd).padding(end = 14.dp, top = 4.dp))
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text(title, color = p.textPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 56.dp))
            Text(summary, color = p.textSecondary, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 3.dp, end = 56.dp))
            if (stats.isNotEmpty()) {
                Row(Modifier.padding(top = 12.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    stats.forEach { s ->
                        Column(
                            Modifier.clip(dev.asfakul.yumeiro.ui.theme.yuRound(12)).background(s.tint.copy(alpha = 0.14f))
                                .padding(horizontal = 12.dp, vertical = 6.dp).testTag(s.tag),
                        ) {
                            Text(s.value, color = s.tint, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Text(s.label, color = p.textSecondary, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
}

/** A group header's words: [title], a [count], an optional [hint] line and a [kana] tile. */
class SpaceGroup(val title: String, val count: Int, val hint: String? = null, val kana: String? = null)

/** A collapsible group header: kanji tile, title, a count and a hint; tap or OK on TV opens and closes it. */
@Composable
fun SpaceGroupHeader(g: SpaceGroup, expanded: Boolean, tag: String, onToggle: () -> Unit) {
    val title = g.title
    val count = g.count
    val hint = g.hint
    val kana = g.kana
    val p = LocalMtPalette.current
    Row(
        Modifier.fillMaxWidth().clip(dev.asfakul.yumeiro.ui.theme.yuRound(14))
            .clickable(role = Role.Button, onClick = onToggle).padding(horizontal = 6.dp, vertical = 10.dp).testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (kana != null) {
            Box(Modifier.size(30.dp).clip(dev.asfakul.yumeiro.ui.theme.yuRound(9)).background(p.accent.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                Text(kana, color = p.accent, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(10.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = p.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (hint != null) Text(hint, color = p.textTertiary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(count.toString(), color = p.textSecondary, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 8.dp))
        Icon(if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, tint = p.textSecondary)
    }
}

/** A top shortcut on a tool page (Add repo, Search, Bulk, Sort…). */
@Composable
fun SpaceShortcut(icon: ImageVector, label: String, tag: String, selected: Boolean = false, onClick: () -> Unit) {
    val p = LocalMtPalette.current
    Row(
        Modifier.clip(dev.asfakul.yumeiro.ui.theme.yuRound(14))
            .background(if (selected) p.accent.copy(alpha = 0.22f) else dev.asfakul.yumeiro.ui.theme.LiquidGlass.fill(p, dev.asfakul.yumeiro.ui.theme.LiquidGlass.Level.CHROME))
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp, vertical = 9.dp).testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = if (selected) p.accent else p.textSecondary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

/** A small status dot. */
@Composable
fun StatusDot(color: Color, modifier: Modifier = Modifier) {
    Box(modifier.size(10.dp).background(color, CircleShape))
}

/** A card that grows smoothly when its detail opens. */
@Composable
fun SpaceCard(tag: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val p = LocalMtPalette.current
    Column(
        modifier.fillMaxWidth().clip(dev.asfakul.yumeiro.ui.theme.yuRound(18))
            .background(dev.asfakul.yumeiro.ui.theme.LiquidGlass.fill(p, dev.asfakul.yumeiro.ui.theme.LiquidGlass.Level.CHROME))
            .animateContentSize().testTag(tag),
    ) { content() }
}
