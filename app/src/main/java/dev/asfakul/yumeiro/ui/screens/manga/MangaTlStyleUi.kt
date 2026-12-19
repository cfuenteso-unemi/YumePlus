/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.manga

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.sources.manga.MangaTlStyle
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.yuRound

/** A short line in the target language for the preview (so the font is judged on the script it will draw). */
internal fun previewText(dst: String): String = when (dst) {
    "ar" -> "انتظر! لن أدعك تذهب وحدك."
    "bn" -> "দাঁড়াও! তোমাকে একা যেতে দেব না।"
    "hi" -> "रुको! मैं तुम्हें अकेले नहीं जाने दूँगा।"
    "ru" -> "Подожди! Я не отпущу тебя одного."
    "th" -> "เดี๋ยวก่อน! ฉันจะไม่ปล่อยให้เธอไปคนเดียว"
    "es" -> "¡Espera! No dejaré que vayas solo."
    else -> "Wait! I won't let you go alone."
}

/**
 * r62 item 10 (4): text style with a live preview. Changes show on the sample bubble at once; the pages change only
 * on Apply (Cancel keeps the old style).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TlStyleDialog(start: MangaTlStyle.Style, dst: String, onApply: (MangaTlStyle.Style) -> Unit, onDismiss: () -> Unit) {
    var st by remember { mutableStateOf(start) }
    dev.asfakul.yumeiro.ui.components.TsukiDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = { onApply(st) }, modifier = Modifier.testTag("tl_style_apply")) { Text(tr(R.string.sfx_apply, "Apply")) } },
        dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.testTag("tl_style_cancel")) { Text(tr(R.string.cancel, "Cancel")) } },
        title = { Text(tr(R.string.mtl_text_style, "Text style")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).testTag("tl_style_sheet")) {
                // The preview: a grey "page" with one bubble, drawn exactly as the reader draws a translation.
                Box(Modifier.fillMaxWidth().height(120.dp).background(Color(0xFF8A8A8A), yuRound(8)).padding(16.dp), contentAlignment = Alignment.Center) {
                    TlBubbleText(previewText(dst), st, Modifier.size(220.dp, 80.dp).border(1.dp, Color.Black.copy(alpha = 0.4f), yuRound(6)).testTag("tl_preview"))
                }
                TlLabel(tr(R.string.novel_font, "Font"))
                FlowRow { for (f in MangaTlStyle.fontsFor(dst)) TlChip(f.label, st.font == f, "tl_font_${f.key}") { st = st.copy(font = f) } }
                TlLabel(tr(R.string.size, "Size"))
                FlowRow { for (n in MangaTlStyle.SIZE_CHOICES) TlChip(if (n == 0) tr(R.string.mtl_size_fit, "Fit bubble") else "$n", st.sizeSp == n, "tl_size_$n") { st = st.copy(sizeSp = n) } }
                if (st.sizeSp == 0) {
                    Text("≤ ${st.maxSp} sp", color = TextPrimary, fontSize = 13.sp)
                    Slider(st.maxSp.toFloat(), { st = st.copy(maxSp = it.toInt().coerceIn(10, 32)) }, valueRange = 10f..32f, modifier = Modifier.testTag("tl_size_max"))
                }
                TlLabel(tr(R.string.mtl_weight, "Weight"))
                FlowRow {
                    for (w in MangaTlStyle.Weight.entries) TlChip(when (w) {
                        MangaTlStyle.Weight.NORMAL -> tr(R.string.mtl_w_normal, "Regular"); MangaTlStyle.Weight.MEDIUM -> tr(R.string.r41_medium, "Medium")
                        MangaTlStyle.Weight.BOLD -> tr(R.string.mtl_w_bold, "Bold"); MangaTlStyle.Weight.BLACK -> tr(R.string.mtl_w_black, "Heavy")
                    }, st.weight == w, "tl_weight_${w.key}") { st = st.copy(weight = w) }
                }
                TlLabel(tr(R.string.mtl_align, "Alignment"))
                FlowRow {
                    TlChip(tr(R.string.mtl_a_start, "Start"), st.align == MangaTlStyle.Align.START, "tl_align_start") { st = st.copy(align = MangaTlStyle.Align.START) }
                    TlChip(tr(R.string.mtl_a_center, "Centre"), st.align == MangaTlStyle.Align.CENTER, "tl_align_center") { st = st.copy(align = MangaTlStyle.Align.CENTER) }
                    TlChip(tr(R.string.mtl_a_end, "End"), st.align == MangaTlStyle.Align.END, "tl_align_end") { st = st.copy(align = MangaTlStyle.Align.END) }
                }
                TlLabel(tr(R.string.mtl_color, "Text colour"))
                FlowRow { for (c in MangaTlStyle.TEXT_COLORS) Swatch(c, st.color == c, "tl_color_%08X".format(c)) { st = st.copy(color = c) } }
                TlLabel(tr(R.string.mtl_fill, "Bubble fill"))
                FlowRow { for (c in MangaTlStyle.FILL_COLORS) Swatch(c, st.fill == c, "tl_fill_%08X".format(c)) { st = st.copy(fill = c) } }
                Text("${st.fillAlpha} %", color = TextPrimary, fontSize = 13.sp)
                Slider(st.fillAlpha.toFloat(), { st = st.copy(fillAlpha = (it.toInt() / 5 * 5).coerceIn(0, 100)) }, valueRange = 0f..100f, modifier = Modifier.testTag("tl_fill_alpha"))
                Spacer(Modifier.height(4.dp))
                TlNote(tr(R.string.mtl_font_note, "Extra fonts are free Google Fonts, downloaded by the system on first use."))
            }
        },
    )
}

@Composable
private fun Swatch(argb: Long, on: Boolean, tag: String, click: () -> Unit) {
    Box(Modifier.padding(end = 8.dp, bottom = 6.dp).size(32.dp).background(Color(argb.toInt()), yuRound(16))
        .border(if (on) 3.dp else 1.dp, if (on) SpotifyGreen else Color.White.copy(alpha = 0.4f), yuRound(16))
        .clickable(onClick = click).testTag(tag).semantics { selected = on })
}
