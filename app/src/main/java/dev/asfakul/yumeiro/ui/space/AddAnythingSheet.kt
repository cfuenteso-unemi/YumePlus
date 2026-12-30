/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
@file:Suppress("MatchingDeclarationName")

package dev.asfakul.yumeiro.ui.space

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.online.OnlineErrors
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.sources.UniversalAdd
import dev.asfakul.yumeiro.ui.components.AppMessages
import dev.asfakul.yumeiro.ui.components.Icon
import dev.asfakul.yumeiro.ui.components.YuSheet
import dev.asfakul.yumeiro.ui.icons.HugeIcons
import dev.asfakul.yumeiro.ui.screens.sources.UniversalAddInbox
import dev.asfakul.yumeiro.ui.screens.sources.runUniversalAdd
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.yuRound
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 22-Dec item 32: what the sheet knows about the pasted text. */
internal sealed interface AddState {
    data object Empty : AddState
    data object Checking : AddState
    class Found(val detection: UniversalAdd.Detection) : AddState
    class Failed(val message: String) : AddState
    /** Item 84 F: an extension went in; where its providers show (Videos / Shorts / Both). */
    class Place(val outcome: UniversalAdd.Outcome) : AddState
}

/** Typing pause before Yumeiro looks at the link (a paste is checked at once). */
private const val DETECT_DEBOUNCE_MS = 650L

/** The ecosystems "Add anything" understands, shown under the field so the person knows what they can paste. */
internal val ADD_ANYTHING_FORMATS = listOf(
    "CloudStream", "Stremio", "Nuvio", "Aniyomi", "Mihon", "Mangayomi", "Sora", "Vega", "SkyStream", "Zangetsu",
    "Hikari", "MiruTime", "Seanime", "Legado", "LNReader", "Jellyfin", "Emby", "Plex",
)

internal fun addIcon(kind: UniversalAdd.Kind): ImageVector = when (kind) {
    UniversalAdd.Kind.CS_PLUGIN, UniversalAdd.Kind.TACHI_APK, UniversalAdd.Kind.SKY_PLUGIN -> HugeIcons.Puzzle
    UniversalAdd.Kind.STREMIO, UniversalAdd.Kind.SORA_MODULE -> HugeIcons.Link01
    UniversalAdd.Kind.WEBSITE -> HugeIcons.Globe02
    UniversalAdd.Kind.JELLYFIN, UniversalAdd.Kind.EMBY, UniversalAdd.Kind.PLEX -> Icons.Default.Dns
    else -> HugeIcons.Folder01
}

/**
 * 22-Dec item 32: Yumeiro Space › Add anything. One field for any extension, repository, add-on, home server or
 * website link. Yumeiro checks it as soon as it is pasted, says what it found and adds it with one tap. Nobody has to
 * know which app a link was made for or where its add screen is. A file (.cs3, extension .apk, saved index) works too.
 */
// The sheet is one state machine (input, checking, found, place, done); r76 item 84 added the Shorts placement step.
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Suppress("LongMethod", "CyclomaticComplexMethod")
@Composable
fun AddAnythingSheet(onDismiss: () -> Unit, onOpenRoute: (String) -> Unit = {}) {
    val ctx = LocalContext.current
    val p = LocalMtPalette.current
    val scope = rememberCoroutineScope()
    var text by rememberSaveable { mutableStateOf("") }
    var state by remember { mutableStateOf<AddState>(AddState.Empty) }
    var adding by remember { mutableStateOf(false) }
    var pasted by remember { mutableStateOf(false) }
    fun finish(out: UniversalAdd.Outcome) {
        OnlineRepository.clearCaches()
        if (out.needsSignIn != null) onOpenRoute(dev.asfakul.yumeiro.ui.navigation.Screen.SourcesHub.route())
        onDismiss()
    }
    fun done(out: UniversalAdd.Outcome) {
        AppMessages.success(ctx, out.message)
        if (out.extensionKey != null) { state = AddState.Place(out); return }
        OnlineRepository.clearCaches()
        if (out.needsSignIn != null) onOpenRoute(dev.asfakul.yumeiro.ui.navigation.Screen.SourcesHub.route())
        onDismiss()
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            adding = true
            var placeFor: UniversalAdd.Outcome? = null
            val err = runUniversalAdd(ctx, UniversalAddInbox.Item.File(uri), onAdded = { if (it.extensionKey != null) placeFor = it }) { done(it) }
            adding = false
            when {
                err != null -> state = AddState.Failed(err)
                placeFor != null -> state = AddState.Place(placeFor!!)
                else -> onDismiss()
            }
        }
    }
    LaunchedEffect(text) {
        val t = text.trim()
        if (t.length < 2) { state = AddState.Empty; return@LaunchedEffect }
        if (!pasted) delay(DETECT_DEBOUNCE_MS)
        pasted = false
        state = AddState.Checking
        state = UniversalAdd.detect(ctx, t).fold({ AddState.Found(it) }, { AddState.Failed(OnlineErrors.friendly(it)) })
    }
    YuSheet(onDismissRequest = { if (!adding) onDismiss() }, modifier = Modifier.testTag("add_anything_sheet")) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text(tr(R.string.add_anything, "Add anything"), color = p.textPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            Text(tr(R.string.r71_aa_sub, "Paste a link to an extension, repository, add-on, home server or website. YumePlus works out what it is."),
                color = p.textSecondary, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 14.dp))
            OutlinedTextField(
                value = text, onValueChange = { text = it }, singleLine = true, enabled = !adding,
                label = { Text(tr(R.string.link_or_short_code, "Link or short code")) },
                placeholder = { Text("https://…/repo.json · stremio://… · github.com/…", fontSize = 12.sp, maxLines = 1) },
                trailingIcon = {
                    IconButton(onClick = {
                        clipText(ctx)?.let { pasted = true; text = it }
                    }, modifier = Modifier.testTag("add_anything_paste")) {
                        Icon(Icons.Default.ContentPaste, tr(R.string.r71_aa_paste, "Paste"), tint = p.accent)
                    }
                },
                modifier = Modifier.fillMaxWidth().testTag("add_anything_field"),
            )
            Spacer(Modifier.height(12.dp))
            (state as? AddState.Place)?.let { pl ->
                PlaceCard { placement ->
                    val key = pl.outcome.extensionKey.orEmpty()
                    val names = dev.asfakul.yumeiro.online.ExtensionManager.allProviders()
                        .filter { dev.asfakul.yumeiro.online.ExtensionManager.extensionOf(it)?.key == key }.map { it.name }
                    dev.asfakul.yumeiro.shorts.ShortsProviders.placeExtension(ctx, key, placement, names)
                    finish(pl.outcome)
                }
            }
            DetectedCard(state, adding) { d ->
                scope.launch {
                    adding = true
                    UniversalAdd.addDetected(ctx, d).fold({ done(it) }, { e ->
                        if (e !is dev.asfakul.yumeiro.online.ExtensionReview.Declined) state = AddState.Failed(OnlineErrors.friendly(e))
                    })
                    adding = false
                }
            }
            Spacer(Modifier.height(10.dp))
            FileRow(adding) { picker.launch(arrayOf("*/*")) }
            FormatChips()
        }
    }
}

@Composable
private fun FileRow(adding: Boolean, onPick: () -> Unit) {
    val p = LocalMtPalette.current
    Row(
        Modifier.fillMaxWidth().clip(yuRound(14)).border(1.dp, p.outlineVariant, yuRound(14))
            .clickable(enabled = !adding, role = Role.Button, onClick = onPick)
            .padding(horizontal = 14.dp, vertical = 12.dp).testTag("add_anything_file"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(HugeIcons.Folder01, null, tint = p.textSecondary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(tr(R.string.r71_aa_file, "Choose a file (.cs3, extension .apk, index)"), color = p.textPrimary, fontSize = 14.sp)
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun FormatChips() {
    val p = LocalMtPalette.current
    Spacer(Modifier.height(16.dp))
    Text(tr(R.string.r71_aa_works_with, "Works with"), color = p.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(6.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        (ADD_ANYTHING_FORMATS + tr(R.string.r71_aa_websites, "Websites")).forEach {
            Text(it, color = p.textSecondary, fontSize = 11.sp, modifier = Modifier.clip(yuRound(10)).background(p.surfaceContainer).padding(horizontal = 9.dp, vertical = 4.dp))
        }
    }
}

/** Item 84 F: "Add to Videos / Shorts / Both". Videos is the usual place; Shorts keeps it out of video lists. */
@Composable
private fun PlaceCard(onPick: (dev.asfakul.yumeiro.shorts.ShortsProviders.Placement) -> Unit) {
    val p = LocalMtPalette.current
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp).testTag("add_anything_place")) {
        Text(tr(R.string.shorts_place_ask, "Where should it show?"), color = p.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            listOf(
                dev.asfakul.yumeiro.shorts.ShortsProviders.Placement.VIDEOS to tr(R.string.shorts_place_videos, "Videos"),
                dev.asfakul.yumeiro.shorts.ShortsProviders.Placement.SHORTS to tr(R.string.shorts_place_shorts, "Shorts"),
                dev.asfakul.yumeiro.shorts.ShortsProviders.Placement.BOTH to tr(R.string.shorts_place_both, "Both"),
            ).forEach { (pl, label) ->
                Box(
                    Modifier.weight(1f).clip(yuRound(14)).background(if (pl == dev.asfakul.yumeiro.shorts.ShortsProviders.Placement.VIDEOS) p.accent else p.accent.copy(alpha = 0.14f))
                        .clickable(role = Role.Button) { onPick(pl) }.padding(vertical = 12.dp).testTag("add_anything_place_" + pl.name.lowercase()),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(label, color = if (pl == dev.asfakul.yumeiro.shorts.ShortsProviders.Placement.VIDEOS) p.onAccent else p.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun DetectedCard(state: AddState, adding: Boolean, onAdd: (UniversalAdd.Detection) -> Unit) {
    val p = LocalMtPalette.current
    when (state) {
        AddState.Empty -> Unit
        AddState.Checking -> Row(Modifier.fillMaxWidth().padding(vertical = 8.dp).testTag("add_anything_checking"), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(strokeWidth = 2.dp, color = p.accent, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Text(tr(R.string.r71_aa_checking, "Checking the link…"), color = p.textSecondary, fontSize = 13.sp)
        }
        is AddState.Place -> Unit
        is AddState.Failed -> Text(state.message, color = dev.asfakul.yumeiro.ui.theme.DangerTone, fontSize = 13.sp, modifier = Modifier.testTag("add_anything_error"))
        is AddState.Found -> {
            val d = state.detection
            Column(Modifier.fillMaxWidth().clip(yuRound(18)).background(p.accent.copy(alpha = 0.10f)).border(1.dp, p.accent.copy(alpha = 0.35f), yuRound(18))
                .padding(14.dp).testTag("add_anything_found")) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(40.dp).clip(yuRound(12)).background(p.accent.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                        Icon(addIcon(d.kind), null, tint = p.accent, modifier = Modifier.size(22.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(d.kind.label, color = p.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.testTag("add_anything_kind"))
                        Text(d.url, color = p.textSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (d.kind.notYet) {
                    Text(UniversalAdd.notYetMessage(d.kind), color = p.textSecondary, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
                } else {
                    Spacer(Modifier.height(12.dp))
                    Box(
                        Modifier.fillMaxWidth().clip(yuRound(14)).background(p.accent)
                            .clickable(enabled = !adding, role = Role.Button) { onAdd(d) }.padding(vertical = 12.dp).testTag("add_anything_add"),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (adding) CircularProgressIndicator(strokeWidth = 2.dp, color = p.onAccent, modifier = Modifier.size(18.dp))
                        else Text(tr(R.string.r71_aa_add_kind, "Add %1\$s", d.kind.label), color = p.onAccent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

/** The clipboard's text when it looks like something to add (a link or an add scheme), else null. */
private fun clipText(ctx: android.content.Context): String? = runCatching {
    val cm = ctx.getSystemService(android.content.ClipboardManager::class.java)
    cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString()?.trim()?.takeIf { it.isNotBlank() }
}.getOrNull()
