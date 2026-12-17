/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.fork.UpdateProgress
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.yuRound

@Composable
fun LibraryUpdateProgressBanner(modifier: Modifier = Modifier) {
    val progress by UpdateProgress.state.collectAsState()
    AnimatedVisibility(
        visible = progress != null,
        modifier = modifier,
        enter = fadeIn(),
        exit = fadeOut(),
    ) {
        progress?.let { current ->
            Column(
                Modifier.fillMaxWidth().background(GlassFill, yuRound(16)).padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                val categories = current.categories.joinToString(" · ") { kind ->
                    when (kind) {
                        "manga" -> "Manga"
                        "anime" -> "Anime"
                        "novel" -> "Novelas"
                        else -> kind
                    }
                }
                Text(
                    "Actualizando biblioteca${categories.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()} · ${current.percent}%",
                    color = TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
                LinearProgressIndicator(
                    progress = { current.percent / 100f },
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    color = SpotifyGreen,
                )
                current.currentTitle.takeIf { it.isNotBlank() }?.let { title ->
                    Text(title, color = TextSecondary, fontSize = 11.sp, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
    }
}
