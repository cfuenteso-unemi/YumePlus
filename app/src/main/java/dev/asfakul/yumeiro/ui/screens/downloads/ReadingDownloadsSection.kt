/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.downloads

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.PhotoLibrary
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.sources.manga.MangaOffline
import dev.asfakul.yumeiro.sources.novel.NovelOffline
import dev.asfakul.yumeiro.sources.reading.ReadingDownloads
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import dev.asfakul.yumeiro.ui.theme.yuRound
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** r39 item 31: one saved manga or novel on the Downloads page. */
data class SavedReading(val manga: Boolean, val source: String, val url: String, val title: String, val cover: String?, val chapters: Int, val bytes: Long)

/** Every saved manga and novel, newest first. Re-read whenever either store changes. */
@Composable
fun rememberSavedReading(): State<List<SavedReading>> {
    val context = LocalContext.current
    val m by MangaOffline.changes.collectAsState()
    val n by NovelOffline.changes.collectAsState()
    return produceState(emptyList(), m, n) {
        value = withContext(Dispatchers.IO) {
            val manga = MangaOffline.list(context).groupBy { it.providerId to it.mangaUrl }.map { (k, v) ->
                SavedReading(true, k.first, k.second, v.first().mangaTitle, null, v.size, v.sumOf { it.bytes }) to v.maxOf { it.savedAt }
            }
            val novels = NovelOffline.books(context).mapIndexed { i, b -> SavedReading(false, b.pluginId, b.path, b.name, b.cover, b.saved.size, b.bytes) to -i.toLong() }
            // Manga by save time first, then novels (their folder time order is already newest first).
            manga.sortedByDescending { it.second }.map { it.first } + novels.map { it.first }
        }
    }
}

fun LazyGridScope.readingDownloadSection(
    items: List<SavedReading>, onOpen: ((SavedReading) -> Unit)?, onCloud: ((SavedReading) -> Unit)? = null, onRemove: (SavedReading) -> Unit,
) {
    if (items.isEmpty()) return
    item("dl_sec_reading", span = { GridItemSpan(maxLineSpan) }) {
        Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.AutoMirrored.Filled.MenuBook, null, tint = SpotifyGreen, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(tr(R.string.rd_section, "Manga & novels"), color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text(tr(R.string.rd_section_sub, "%1\$d titles · kept until you remove them, read with no connection", items.size), color = TextTertiary, fontSize = 11.sp, maxLines = 2)
            }
        }
    }
    items(items, key = { "dl_r_" + (if (it.manga) "m" else "n") + it.source + "|" + it.url }, span = { GridItemSpan(maxLineSpan) }) { r ->
        Surface(shape = yuRound(14), color = GlassFill, modifier = Modifier.fillMaxWidth().testTag("dl_reading_row")
            .let { if (onOpen != null) it.clickable { onOpen(r) } else it }) {
            Row(Modifier.padding(start = 14.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(if (r.manga) Icons.Default.PhotoLibrary else Icons.AutoMirrored.Filled.MenuBook, null, tint = TextSecondary, modifier = Modifier.size(22.dp))
                Column(Modifier.weight(1f)) {
                    Text(r.title.ifBlank { r.url }, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text((if (r.manga) tr(R.string.rd_kind_manga, "Manga") else tr(R.string.rd_kind_novel, "Novel")) + " · " +
                        tr(R.string.rd_chapters_saved, "%1\$d chapters", r.chapters) + " · " + ReadingDownloads.size(r.bytes),
                        color = TextTertiary, fontSize = 12.sp, maxLines = 1)
                }
                // r55 item 27: the whole title as one .cbz / .zip in YTG Cloud.
                if (onCloud != null) IconButton(onClick = { onCloud(r) }, modifier = Modifier.testTag("dl_reading_cloud")) {
                    Icon(Icons.Default.CloudUpload, tr(R.string.save_to_ytg_cloud_short, "Save to YTG Cloud"), tint = TextSecondary)
                }
                IconButton(onClick = { onRemove(r) }, modifier = Modifier.testTag("dl_reading_remove")) {
                    Icon(Icons.Default.DeleteOutline, tr(R.string.removed_from_this_device, "Removed from this device"), tint = TextSecondary)
                }
            }
        }
    }
}

/**
 * r55 item 27: packs [r] and uploads it to YTG Cloud, with toasts for start, end and failure. Runs in the
 * cloud actions scope so leaving the Downloads page does not cancel it.
 */
fun saveReadingToCloud(context: android.content.Context, r: SavedReading, passphrase: String?) {
    val app = context.applicationContext
    dev.asfakul.yumeiro.ui.components.AppMessages.info(app, tr(R.string.cloud_reading_packing, "Packing %1\$s for YTG Cloud…", r.title.ifBlank { r.url }))
    dev.asfakul.yumeiro.ui.screens.cloud.CloudActions.scope.launch {
        runCatching { dev.asfakul.yumeiro.cloud.CloudArchive.upload(app, dev.asfakul.yumeiro.cloud.CloudArchive.Title(r.manga, r.source, r.url, r.title), passphrase) { _, _ -> } }
            .onSuccess { dev.asfakul.yumeiro.ui.components.AppMessages.success(app, tr(R.string.saved_to_ytg_cloud, "Saved to YTG Cloud")) }
            .onFailure { if (it !is kotlinx.coroutines.CancellationException) dev.asfakul.yumeiro.ui.components.AppMessages.error(app, dev.asfakul.yumeiro.ui.screens.cloud.CloudActions.failText(it)) }
    }
}

/** Removes every saved chapter of [r] (off the main thread). */
suspend fun removeSavedReading(context: android.content.Context, r: SavedReading) = withContext(Dispatchers.IO) {
    if (r.manga) MangaOffline.list(context).filter { it.providerId == r.source && it.mangaUrl == r.url }.forEach { MangaOffline.delete(context, it.providerId, it.chapterUrl) }
    else NovelOffline.deleteBook(context, r.source, r.url)
}
