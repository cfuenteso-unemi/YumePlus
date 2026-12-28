/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.shorts

import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.diagnostics.Breakers
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.online.ExtensionLabels
import dev.asfakul.yumeiro.online.ExtensionLanguages
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.shorts.ShortsProviders
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette

/** Item 84 B/G: repository (item 79), language (item 80) and status (items 67/71) with a reset when it is not healthy. */
@Composable
internal fun MemberDetails(id: String) {
    val p = LocalMtPalette.current
    val changes by Breakers.sources.changes.collectAsState()
    val engine by ExtensionManager.state.collectAsState()
    val rest = id.startsWith("rest:")
    val line = remember(id, engine.generation) {
        if (rest) null else {
            val api = runCatching { ExtensionManager.allProviders().firstOrNull { it.name == id } }.getOrNull()
            val repo = api?.let { ExtensionLabels.repoOf(it) }
            val lang = api?.let { a -> runCatching { ExtensionManager.extensionOf(a)?.language }.getOrNull() }
                ?.let { ExtensionLanguages.displayName(ExtensionLanguages.codeOf(it)) }
            listOfNotNull(repo, lang).joinToString(" · ").ifBlank { null }
        }
    }
    val health = remember(id, changes) { ShortsProviders.health(Breakers.sources.snapshot(id)) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        val (word, color) = when (health) {
            ShortsProviders.Health.HEALTHY -> tr(R.string.ss_healthy, "Healthy") to p.textSecondary
            ShortsProviders.Health.DEGRADED -> tr(R.string.ss_degraded, "Degraded") to Color(0xFFE0A030)
            ShortsProviders.Health.DOWN -> tr(R.string.ss_down, "Down") to Color(0xFFE05555)
        }
        Text(word, color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.testTag("shorts_health_${id}_${health.name.lowercase()}"))
        if (line != null) Text(listOf("", line).joinToString(" · "), color = p.textSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("shorts_repo_$id"))
        if (health != ShortsProviders.Health.HEALTHY) TextButton(onClick = { Breakers.sources.reset(id) }, modifier = Modifier.testTag("shorts_reset_$id")) {
            Text(tr(R.string.reset, "Reset"), fontSize = 12.sp)
        }
    }
}

/** "1.5x": a speed is a number and a sign, nothing to translate. */
internal fun speedLabel(s: Float): String = s.toString() + "x"
