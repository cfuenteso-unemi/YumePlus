/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.components

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Panorama
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.library.TitleArt
import dev.asfakul.yumeiro.library.TitleNotes
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.OnAccent
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import dev.asfakul.yumeiro.ui.theme.yuRound
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * r39 items 40 / 41: the person's own picture for a title when there is one, else [fallback] (the source's).
 * Read off the main thread; follows every change.
 */
@Composable
fun rememberTitleArt(key: String, banner: Boolean, fallback: String?): String? {
    val ctx = LocalContext.current
    val gen by TitleArt.changes.collectAsState()
    // Issue #79: starts with the picture already known (own one, else the source's), never the source's first.
    val known = TitleArt.peek(ctx, key, banner)
    return produceState(known?.ifEmpty { fallback }, key, banner, fallback, gen) {
        value = withContext(Dispatchers.IO) { TitleArt.uri(ctx, key, banner) } ?: fallback
    }.value
}

/** The round "Poster & banner" button for a title page's banner corner. */
@Composable
fun TitleArtButton(onClick: () -> Unit) {
    val label = tr(R.string.title_art_edit, "Poster & banner")
    androidx.compose.material3.IconButton(
        onClick = onClick,
        modifier = Modifier.size(44.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.40f)).testTag("title_art_button"),
    ) { Icon(Icons.Default.Wallpaper, label, tint = Color.White, modifier = Modifier.size(20.dp)) }
}

/**
 * r39 items 40 / 41: change or reset a title's poster and banner (pictures from the phone's gallery, kept on the
 * phone, shown online and offline). One sheet in the app's sheet style.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun TitleArtSheet(key: String, open: Boolean, onDismiss: () -> Unit) {
    if (!open) return
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val gen by TitleArt.changes.collectAsState()
    var pickingBanner by remember { mutableStateOf(false) }
    val has = produceState(false to false, key, gen) {
        value = withContext(Dispatchers.IO) { TitleArt.has(ctx, key, false) to TitleArt.has(ctx, key, true) }
    }.value
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val ok = TitleArt.set(ctx, key, pickingBanner, uri)
            if (ok) AppMessages.success(ctx, if (pickingBanner) tr(R.string.title_banner_saved, "Banner changed") else tr(R.string.title_poster_saved, "Poster changed"))
            else AppMessages.error(ctx, tr(R.string.title_art_failed, "Couldn't use that picture"))
        }
    }
    fun pick(banner: Boolean) { pickingBanner = banner; picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    YuSheet(onDismissRequest = onDismiss, modifier = Modifier.testTag("title_art_sheet")) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
            Text(tr(R.string.title_art_edit, "Poster & banner"), color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(tr(R.string.title_art_sub, "Your own pictures for this title. Kept on this device; they show offline too."),
                color = TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp, bottom = 10.dp))
            ArtRow(Icons.Default.Image, tr(R.string.title_poster_change, "Change poster"), "title_art_poster") { pick(false) }
            if (has.first) ArtRow(Icons.Default.Restore, tr(R.string.title_poster_reset, "Use the source's poster"), "title_art_poster_reset") { TitleArt.clear(ctx, key, false) }
            ArtRow(Icons.Default.Panorama, tr(R.string.title_banner_change, "Change banner"), "title_art_banner") { pick(true) }
            if (has.second) ArtRow(Icons.Default.Restore, tr(R.string.title_banner_reset, "Use the source's banner"), "title_art_banner_reset") { TitleArt.clear(ctx, key, true) }
            Spacer(Modifier.size(12.dp))
        }
    }
}

@Composable
private fun ArtRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, tag: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(yuRound(14)).clickable(onClick = onClick).padding(horizontal = 8.dp).testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = SpotifyGreen, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(14.dp))
        Text(label, color = TextPrimary, fontSize = 15.sp)
    }
}

/**
 * r39 item 42: the person's note on a title, on its page (online and offline). Empty: a small "Add a note" row.
 * A tap opens the note in a sheet; blank and Save removes it.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun TitleNoteCard(key: String, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    // r57 verify3: the notes file is read off the main thread (StrictMode DiskRead on every title page, TV34 run 50094003312).
    androidx.compose.runtime.LaunchedEffect(key) { withContext(Dispatchers.IO) { TitleNotes.ensureLoaded(ctx) } }
    val all by TitleNotes.notes.collectAsState()
    val note = all[key]
    var editing by remember { mutableStateOf(false) }
    Row(
        modifier.fillMaxWidth().clip(yuRound(16)).background(GlassFill).clickable { editing = true }
            .padding(horizontal = 14.dp, vertical = 12.dp).testTag("title_note"),
        verticalAlignment = if (note == null) Alignment.CenterVertically else Alignment.Top,
    ) {
        Icon(Icons.AutoMirrored.Filled.Notes, null, tint = if (note == null) TextTertiary else SpotifyGreen, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        if (note == null) Text(tr(R.string.title_note_add, "Add a note"), color = TextSecondary, fontSize = 13.sp)
        else Column {
            Text(tr(R.string.title_note, "Your note"), color = TextTertiary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            Text(note, color = TextPrimary, fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.padding(top = 2.dp).testTag("title_note_text"))
        }
    }
    if (editing) {
        var text by remember(key) { mutableStateOf(note.orEmpty()) }
        YuSheet(onDismissRequest = { editing = false }, modifier = Modifier.testTag("title_note_sheet")) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text(tr(R.string.title_note, "Your note"), color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(tr(R.string.title_note_sub, "Only on this device. Shows on this title's page, online and offline."),
                    color = TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp, bottom = 10.dp))
                OutlinedTextField(
                    value = text, onValueChange = { text = it.take(TitleNotes.MAX_CHARS) }, minLines = 4, maxLines = 10,
                    modifier = Modifier.fillMaxWidth().testTag("title_note_field"),
                )
                Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                    if (note != null) TextButton(onClick = { TitleNotes.set(ctx, key, ""); editing = false }, modifier = Modifier.testTag("title_note_delete")) {
                        Text(tr(R.string.delete, "Delete"))
                    }
                    Button(
                        onClick = { TitleNotes.set(ctx, key, text); editing = false },
                        colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = OnAccent), shape = yuRound(20),
                        modifier = Modifier.testTag("title_note_save"),
                    ) { Text(tr(R.string.save, "Save")) }
                }
            }
        }
    }
}
