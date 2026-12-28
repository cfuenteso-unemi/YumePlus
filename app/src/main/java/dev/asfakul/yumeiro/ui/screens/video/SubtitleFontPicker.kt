/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.video

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.player.SubtitleFonts
import dev.asfakul.yumeiro.player.SubtitleStyle
import dev.asfakul.yumeiro.player.SubtitleStyleSettings
import dev.asfakul.yumeiro.ui.components.AppMessages
import dev.asfakul.yumeiro.ui.theme.DarkSurfaceContainerHigh
import dev.asfakul.yumeiro.ui.theme.OnAccent
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.yuRound
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The Compose family for subtitle font [id] (the preview and the chips draw in the font itself). */
@Composable
internal fun subtitleFontFamily(id: String): FontFamily {
    val context = LocalContext.current
    return remember(id) { if (id == SubtitleFonts.DEFAULT) FontFamily.Default else FontFamily(SubtitleFonts.typeface(context, id, false)) }
}

/**
 * 22-Dec item 18: FONT in the subtitle style editor: the built-in families and added fonts as chips, each drawn in
 * its own font; "Add font" picks a .ttf / .otf file; an added font that is chosen can be removed.
 */
@Composable
internal fun SubtitleFontPicker(s: SubtitleStyle) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tick by remember { mutableIntStateOf(0) }
    val fonts by produceState(SubtitleFonts.BUILT_IN, tick) { value = withContext(Dispatchers.IO) { SubtitleFonts.all(context) } }
    val current = if (s.followSystem) null else s.font
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val r = withContext(Dispatchers.IO) { SubtitleFonts.import(context, uri) }
            r.onSuccess { f ->
                tick++
                SubtitleStyleSettings.customise(context) { it.copy(font = f.id) }
                AppMessages.success(context, tr(R.string.sub_font_added, "Font added: %1\$s", f.label))
            }.onFailure { e -> AppMessages.error(context, e.message?.takeUnless { dev.asfakul.yumeiro.online.OnlineErrors.looksTechnical(it) } ?: tr(R.string.sub_font_bad, "This font can't be used")) }
        }
    }
    Column {
        Row(Modifier.horizontalScroll(rememberScrollState()).testTag("sub_font_row"), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            fonts.forEach { f ->
                val sel = f.id == current
                Text(
                    fontLabel(f), color = if (sel) OnAccent else TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    fontFamily = subtitleFontFamily(f.id),
                    modifier = Modifier.clip(yuRound(10)).background(if (sel) SpotifyGreen else DarkSurfaceContainerHigh)
                        .clickable(role = Role.RadioButton) { SubtitleStyleSettings.customise(context) { it.copy(font = f.id) } }
                        .semantics { selected = sel }
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                        .testTag("sub_font_" + f.id.lowercase()),
                )
            }
            Text(
                tr(R.string.sub_font_add, "+ Add font"), color = SpotifyGreen, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(yuRound(10)).background(DarkSurfaceContainerHigh)
                    .clickable {
                        runCatching { pick.launch(FONT_TYPES) }
                            .onFailure { AppMessages.error(context, tr(R.string.sub_font_no_picker, "No file picker on this device")) }
                    }
                    .padding(horizontal = 10.dp, vertical = 8.dp).testTag("sub_font_add"),
            )
        }
        val chosen = fonts.firstOrNull { it.id == current && it.custom }
        if (chosen != null) TextButton(onClick = {
            scope.launch { withContext(Dispatchers.IO) { SubtitleFonts.remove(context, chosen.id) }; tick++ }
        }, modifier = Modifier.testTag("sub_font_remove")) {
            Text(tr(R.string.sub_font_remove, "Remove %1\$s", chosen.label), color = SpotifyGreen)
        }
    }
}

/** Built-in families in the app's language; added fonts keep their own name. */
private fun fontLabel(f: SubtitleFonts.Font): String = when (f.id) {
    SubtitleFonts.DEFAULT -> tr(R.string.sub_font_default, "Default")
    "sans-serif" -> tr(R.string.sub_font_sans, "Sans")
    "serif" -> tr(R.string.sub_font_serif, "Serif")
    "monospace" -> tr(R.string.sub_font_mono, "Mono")
    "sans-serif-condensed" -> tr(R.string.sub_font_condensed, "Condensed")
    "casual" -> tr(R.string.sub_font_casual, "Casual")
    "cursive" -> tr(R.string.sub_font_cursive, "Handwriting")
    else -> f.label
}

private val FONT_TYPES = arrayOf(
    "font/ttf", "font/otf", "font/sfnt", "font/collection", "application/x-font-ttf", "application/x-font-otf",
    "application/x-font-truetype", "application/vnd.ms-opentype", "application/font-sfnt", "application/octet-stream",
)
