package dev.asfakul.yumeiro.fork

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.online.OnlineBookmarks
import dev.asfakul.yumeiro.online.OnlineDetail
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.online.NewEpisodesWorker
import dev.asfakul.yumeiro.online.meta.DetailFacts
import dev.asfakul.yumeiro.ui.components.Icon
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary

@Composable
private fun RowScope.Action(icon: ImageVector, label: String, active: Boolean = false, onClick: () -> Unit) {
    Column(Modifier.weight(1f).clickable(onClick = onClick).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(icon, null, tint = if (active) SpotifyGreen else TextPrimary)
        Text(label, color = TextSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The manga page's action row, for anime and series: library · next episode · website. */
@Composable
fun VideoActionRow(d: OnlineDetail) {
    val context = LocalContext.current
    val uri = LocalUriHandler.current
    val items by OnlineBookmarks.items.collectAsState()
    val saved = items.any { it.api == d.api && it.url == d.url && it.listed }
    val next = DetailFacts.nextAiringText(d.nextAiring, System.currentTimeMillis())
    // 2.6.4: saving a title asks which categories it goes in.
    var ask by remember { mutableStateOf(false) }
    if (ask) dev.asfakul.yumeiro.ui.screens.library.SaveCategoryPrompt(
        dev.asfakul.yumeiro.library.LibraryCategories.Domain.VIDEO, d.name, d.api + "|" + d.url,
    ) { ask = false }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Action(if (saved) Icons.Default.Favorite else Icons.Default.FavoriteBorder, if (saved) "En biblioteca" else "Añadir", saved) {
            ask = OnlineBookmarks.toggle(context, OnlineItem(d.name, d.url, d.api, d.posterUrl, d.posterHeaders, d.type), NewEpisodesWorker.episodeCount(d))
        }
        Action(Icons.Default.HourglassEmpty, next ?: "Sin datos") {}
        Action(Icons.Default.Share, "Compartir") { shareTitle(context, d.name, d.url.takeIf { it.startsWith("http") }) }
        if (d.url.startsWith("http")) Action(Icons.Default.Public, "Web") { runCatching { uri.openUri(d.url) } }
    }
}
