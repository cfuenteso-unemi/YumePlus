/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.ui.theme.StarOnImage
import dev.asfakul.yumeiro.ui.theme.yuRound

/**
 * The one score badge on a poster (top end): a star and the score out of 10 with one decimal. The online poster's
 * badge, shared since 22-Dec item 5 so library, reading and tracker lists show ratings the same way.
 * Nothing is drawn for a missing or zero score.
 */
@Composable
fun ScoreBadge(score: Double?, modifier: Modifier = Modifier) {
    // 22-Dec item 29: Settings → Title pages & ratings → Scores on posters.
    val shown by dev.asfakul.yumeiro.online.meta.TitlePagePrefs.state.collectAsState()
    if (!shown.posterScores) return
    val s = score?.takeIf { it > 0 } ?: return
    val text = scoreText(s)
    Row(
        modifier.padding(6.dp).clip(yuRound(6)).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 4.dp, vertical = 1.dp)
            .semantics { contentDescription = "★ $text" }.testTag("poster_score"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Default.Star, null, tint = StarOnImage, modifier = Modifier.size(10.dp))
        Text(text, color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
    }
}

/** A cover with its [ScoreBadge] on top (for cards whose cover slot is not a box). */
@Composable
fun ScoredCover(score: Double?, cover: @Composable () -> Unit) {
    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
        cover()
        ScoreBadge(score, Modifier.align(Alignment.TopEnd))
    }
}

/** "7.8" (always one decimal, dot, like the badge has shown since Round 8). Pure. */
fun scoreText(s: Double): String = String.format(java.util.Locale.US, "%.1f", s)
