/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.components

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.HistoryToggleOff
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.sources.manga.MangaLibrary
import dev.asfakul.yumeiro.sources.novel.NovelLibrary
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.l10n.tr

/**
 * r34 item 1: deleting Manga and Novel reading history. One look for both kinds and every place history shows
 * (Manga and Novel homes, Library › Reading): long-press a title → "Remove from history"; the History list has
 * "Clear history" (asked first). Both use the app's one modal (a [YuMenu] sheet) and one toast with Undo.
 */
object ReadingHistory {
    fun removeManga(context: Context, e: MangaLibrary.Entry) {
        val before = MangaLibrary.forgetHistory(context, setOf(e.key))
        undoToast(context, tr(R.string.rh_removed, "Removed %1\$s from history", e.title)) { MangaLibrary.restore(context, before) }
    }

    fun clearManga(context: Context) {
        val before = MangaLibrary.forgetHistory(context, null)
        undoToast(context, tr(R.string.rh_cleared, "Reading history cleared")) { MangaLibrary.restore(context, before) }
    }

    fun removeNovel(context: Context, e: NovelLibrary.Entry) {
        val before = NovelLibrary.forgetHistory(context, setOf(e.key))
        undoToast(context, tr(R.string.rh_removed, "Removed %1\$s from history", e.name)) { NovelLibrary.restore(context, before) }
    }

    fun clearNovels(context: Context) {
        val before = NovelLibrary.forgetHistory(context, null)
        undoToast(context, tr(R.string.rh_cleared, "Reading history cleared")) { NovelLibrary.restore(context, before) }
    }

    private fun undoToast(context: Context, text: String, undo: () -> Unit) =
        AppMessages.show(context, text, actionLabel = tr(R.string.hx_undo, "Undo"), action = undo)
}

/** The long-press sheet of one title in a reading history. */
@Composable
fun RemoveFromHistorySheet(title: String?, onRemove: () -> Unit, onDismiss: () -> Unit, onDontPlayAgain: (() -> Unit)? = null) {
    YuMenu(expanded = title != null, onDismissRequest = onDismiss, title = title) {
        YuMenuItem(
            text = { Text(tr(R.string.rh_remove, "Remove from history")) },
            leadingIcon = { Icon(Icons.Default.HistoryToggleOff, null) },
            onClick = { onRemove(); onDismiss() },
            modifier = Modifier.testTag("history_remove"),
        )
        // 22-Dec item 62-C: a song in Music history can also be marked Don't play again (same as the queue, 60-B).
        if (onDontPlayAgain != null) YuMenuItem(
            text = { Text(tr(R.string.fb_dont_play_again, "Don't play again")) },
            leadingIcon = { Icon(Icons.Default.Block, null) },
            onClick = { onDontPlayAgain(); onDismiss() },
            modifier = Modifier.testTag("history_dont_play"),
        )
    }
}

/** "N titles · Clear history" above a History list; the clear asks first in the same sheet style. */
@Composable
fun ClearHistoryBar(count: Int, onClear: () -> Unit, tag: String) {
    if (count == 0) return
    val p = LocalMtPalette.current
    var asking by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(LocalContext.current.resources.getQuantityString(R.plurals.rh_titles, count, count), color = p.textSecondary, fontSize = 12.sp)
        GlassOutlinedButton(onClick = { asking = true }, modifier = Modifier.testTag(tag)) {
            Icon(Icons.Default.DeleteSweep, null, Modifier.padding(end = 6.dp))
            Text(tr(R.string.rh_clear, "Clear history"), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
    }
    YuMenu(expanded = asking, onDismissRequest = { asking = false }, title = tr(R.string.rh_clear_ask, "Clear your reading history? Saved titles stay saved.")) {
        YuMenuItem(
            text = { Text(tr(R.string.rh_clear, "Clear history"), color = p.danger) },
            leadingIcon = { Icon(Icons.Default.DeleteSweep, null, tint = p.danger) },
            onClick = { asking = false; onClear() },
            modifier = Modifier.testTag("${tag}_confirm"),
        )
        YuMenuItem(text = { Text(tr(R.string.cancel, "Cancel")) }, onClick = { asking = false })
    }
}
