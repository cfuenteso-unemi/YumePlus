/*
 * Yumeiro — Copyright (C) 2026 siamform
 * forkbycarl changes (2026-12-12): "Novedades" page.
 * Licensed under the GNU General Public License v3.0 or later.
 */
package dev.asfakul.yumeiro.fork

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.asfakul.yumeiro.ui.components.SegmentedTabs
import dev.asfakul.yumeiro.ui.components.StateMessage

/** Stage 1: tabs and empty state. The list arrives with the per-profile history. */
@Composable
fun NewsPage() {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().testTag("fork_news")) {
        SegmentedTabs(
            labels = listOf("Manga", "Anime"),
            selected = tab, onSelect = { tab = it }, tagFor = { "fork_news_tab_$it" },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        )
        StateMessage(
            icon = Icons.Default.Notifications,
            title = "Sin novedades todavía",
            message = if (tab == 0) "Aquí aparecerán los capítulos nuevos de tu manga guardado."
                else "Aquí aparecerán los episodios nuevos de tus series guardadas.",
            modifier = Modifier.fillMaxSize(),
        )
    }
}
