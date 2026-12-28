/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.settings

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.FilterChip
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import dev.asfakul.yumeiro.youtube.YtHistory
import dev.asfakul.yumeiro.youtube.music.SongCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One cached song in the manage list: id, size, when it was last played. */
private data class CachedSongRow(val id: String, val bytes: Long, val lastPlayed: Long)

/**
 * 22-Dec item 17 (owner: full control): Settings › Music & sound › Offline cache. The switch, how long songs are kept,
 * a size limit, the total, every cached song with its size and its own remove button, and clearing all of it.
 */
@Composable
internal fun SongCacheCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var on by remember { mutableStateOf(SongCache.isEnabled(context)) }
    var days by remember { mutableStateOf(SongCache.keepDays(context)) }
    var maxMb by remember { mutableStateOf(SongCache.maxMb(context)) }
    var open by remember { mutableStateOf(false) }
    val tick by SongCache.changed.collectAsState()
    val rows by produceState(emptyList<CachedSongRow>(), tick) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                SongCache.cachedIds(context).map { CachedSongRow(it, SongCache.sizeOf(context, it), SongCache.lastPlayed(context, it)) }
                    .sortedByDescending { it.lastPlayed }
            }.getOrDefault(emptyList())
        }
    }
    val total by produceState(0L, tick) { value = withContext(Dispatchers.IO) { runCatching { SongCache.sizeBytes(context) }.getOrDefault(0L) } }
    SettingsCard {
        SettingsToggleRow(
            tr(R.string.ym_cache_toggle, "Cache played songs for offline"),
            tr(R.string.ym_cache_toggle_sub, "Songs you play are kept and then play with no connection. Off: songs stream, only downloads stay."),
            on, { on = it; SongCache.setEnabled(context, it) }, "setting_ym_song_cache",
        )
        SettingsDivider()
        CacheChoiceTitle(tr(R.string.ym_cache_keep, "Keep songs after the last play"))
        CacheChoices(SongCache.KEEP_DAY_CHOICES, days, "setting_ym_cache_keep",
            { if (it == 0) tr(R.string.ym_cache_keep_forever, "Until I remove them") else tr(R.string.ym_cache_keep_days, "%1\$d days", it) },
        ) { d -> days = d; scope.launch(Dispatchers.IO) { runCatching { SongCache.setKeepDays(context, d) } } }
        SettingsDivider()
        CacheChoiceTitle(tr(R.string.ym_cache_limit, "Size limit"))
        CacheChoices(SongCache.MAX_MB_CHOICES, maxMb, "setting_ym_cache_limit",
            { if (it == 0) tr(R.string.ym_cache_limit_none, "No limit") else SongCache.label(it * 1024L * 1024L) },
        ) { mb -> maxMb = mb; scope.launch(Dispatchers.IO) { runCatching { SongCache.setMaxMb(context, mb) } } }
        SettingsDivider()
        SettingsActionRow(
            tr(R.string.ym_cache_manage, "Cached songs"),
            tr(R.string.ym_cache_size, "%1\$d songs · %2\$s", rows.size, SongCache.label(total)),
            "setting_ym_cache_manage",
        ) { open = !open }
        if (open) CachedSongList(rows) { id -> scope.launch(Dispatchers.IO) { runCatching { SongCache.remove(context, id) } } }
        SettingsDivider()
        SettingsActionRow(
            tr(R.string.ym_cache_clear, "Clear cached songs"),
            tr(R.string.ym_cache_size, "%1\$d songs · %2\$s", rows.size, SongCache.label(total)),
            "setting_ym_song_cache_clear", danger = true,
        ) {
            scope.launch(Dispatchers.IO) { runCatching { SongCache.clear(context) } }
        }
    }
}

@Composable
private fun CacheChoiceTitle(title: String) {
    Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp))
}

@Composable
private fun CacheChoices(choices: List<Int>, value: Int, tag: String, label: @Composable (Int) -> String, onPick: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp).testTag(tag),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        choices.forEach { c ->
            FilterChip(selected = value == c, onClick = { onPick(c) }, label = { Text(label(c)) }, modifier = Modifier.testTag("${tag}_$c"))
        }
    }
}

@Composable
private fun CachedSongList(rows: List<CachedSongRow>, onRemove: (String) -> Unit) {
    val history by YtHistory.items.collectAsState()
    val titles = remember(history) { history.associate { it.id to it.title } }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("setting_ym_cache_list")) {
        if (rows.isEmpty()) Text(tr(R.string.ym_cache_empty, "No cached songs yet."), color = TextTertiary, modifier = Modifier.padding(vertical = 8.dp))
        rows.forEach { r ->
            Row(Modifier.fillMaxWidth().testTag("setting_ym_cache_item_${r.id}"), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(titles[r.id]?.takeIf { it.isNotBlank() } ?: r.id, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(SongCache.label(r.bytes), color = TextTertiary, style = MaterialTheme.typography.bodySmall)
                }
                IconButton(onClick = { onRemove(r.id) }, modifier = Modifier.testTag("setting_ym_cache_del_${r.id}")) {
                    Icon(Icons.Outlined.Delete, contentDescription = tr(R.string.ym_cache_remove_one, "Remove from offline cache"))
                }
            }
        }
    }
}
