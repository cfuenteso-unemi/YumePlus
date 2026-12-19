/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.manga

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.sources.manga.MangaTlEngineKind
import dev.asfakul.yumeiro.sources.manga.MangaTlOrder
import dev.asfakul.yumeiro.sources.manga.MangaTlPlan
import dev.asfakul.yumeiro.sources.manga.MangaTlStyle
import dev.asfakul.yumeiro.sources.manga.MangaTranslate
import dev.asfakul.yumeiro.ui.theme.OnAccent
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import dev.asfakul.yumeiro.ui.theme.yuRound
import kotlinx.coroutines.launch

@Composable
internal fun TlChip(label: String, on: Boolean, tag: String, click: () -> Unit) {
    Text(label, color = if (on) OnAccent else TextPrimary, fontSize = 13.sp,
        modifier = Modifier.padding(end = 6.dp, bottom = 6.dp).background(if (on) SpotifyGreen else Color.White.copy(alpha = 0.08f), yuRound(16))
            .clickable(onClick = click).padding(horizontal = 12.dp, vertical = 7.dp).testTag(tag)
            .semantics { selected = on })
}

@Composable
internal fun TlLabel(text: String) = Text(text, color = TextSecondary, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))

@Composable
internal fun TlNote(text: String, tag: String? = null) =
    Text(text, color = TextTertiary, fontSize = 12.sp, modifier = if (tag != null) Modifier.testTag(tag) else Modifier)

/** What the Translate pages sheet can do, from the reader. */
internal class TlSheetActions(
    val onChange: (MangaTranslate.Settings) -> Unit,
    val onStyle: (MangaTlStyle.Style) -> Unit,
    val onShowOriginal: (Boolean) -> Unit,
    val onRetranslatePage: () -> Unit,
    val onRetranslateChapter: () -> Unit,
    val onDismiss: () -> Unit,
)

/**
 * F-11 / r62 item 10: the reader's Translate pages settings: on/off, engine, languages, OCR quality and reading order,
 * text style (with preview), retranslate, show original, and the offline models on the phone.
 */
@Composable
internal fun TranslateSheet(s: MangaTranslate.Settings, sourceLang: String?, style: MangaTlStyle.Style, showOriginal: Boolean, act: TlSheetActions) {
    var styleOpen by remember { mutableStateOf(false) }
    val onChange = act.onChange
    dev.asfakul.yumeiro.ui.components.TsukiDialog(
        onDismissRequest = act.onDismiss,
        confirmButton = { TextButton(onClick = act.onDismiss, modifier = Modifier.testTag("tl_done")) { Text(tr(R.string.done, "Done")) } },
        title = { Text(tr(R.string.translate_pages, "Translate pages")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).testTag("tl_sheet")) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr(R.string.translate_speech_bubbles, "Translate speech bubbles"), Modifier.weight(1f), color = TextPrimary)
                    Switch(s.on, { onChange(s.copy(on = it)) }, modifier = Modifier.testTag("tl_switch"))
                }
                if (s.on) Row(Modifier.clickable { act.onShowOriginal(!showOriginal) }, verticalAlignment = Alignment.CenterVertically) {
                    Text(tr(R.string.mtl_show_original, "Show the original page"), Modifier.weight(1f), color = TextPrimary, fontSize = 13.sp)
                    Switch(showOriginal, act.onShowOriginal, modifier = Modifier.testTag("tl_original"))
                }
                TlEngineSection(s, onChange)
                TlLanguageSection(s, sourceLang, onChange)
                TlOcrSection(s, onChange)
                // r62 item 10 (4) and (5).
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { styleOpen = true }, modifier = Modifier.testTag("tl_style_open")) { Text(tr(R.string.mtl_text_style, "Text style")) }
                    TextButton(onClick = act.onRetranslatePage, enabled = s.on, modifier = Modifier.testTag("tl_redo_page")) { Text(tr(R.string.mtl_redo_page, "Retranslate page")) }
                    TextButton(onClick = act.onRetranslateChapter, enabled = s.on, modifier = Modifier.testTag("tl_redo_chapter")) { Text(tr(R.string.mtl_redo_chapter, "Retranslate chapter")) }
                }
                TlNote(tr(R.string.long_press_a_translation_to_hide, "Long-press a translation to hide it."))
                TlPacksSection(s, onChange)
            }
        },
    )
    if (styleOpen) TlStyleDialog(style, s.dst, onApply = { act.onStyle(it); styleOpen = false }, onDismiss = { styleOpen = false })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TlLanguageSection(s: MangaTranslate.Settings, sourceLang: String?, onChange: (MangaTranslate.Settings) -> Unit) {
    TlLabel(tr(R.string.from, "From"))
    FlowRow {
        for ((code, label) in MangaTlPlan.FROM) {
            val shown = if (code == MangaTlPlan.AUTO) sourceLang?.let { "Auto · ${MangaTlPlan.FROM[it]}" } ?: tr(R.string.auto_from_the_page, "Auto · from the page") else label
            TlChip(shown, s.from == code, "tl_src_$code") { onChange(s.copy(from = code)) }
        }
    }
    TlLabel(tr(R.string.to_2, "To"))
    FlowRow { for ((code, label) in MangaTlPlan.TARGETS) TlChip(label, s.dst == code, "tl_dst_$code") { onChange(s.copy(dst = code)) } }
}

/** r62 item 10 (3): OCR speed / accuracy and reading order. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TlOcrSection(s: MangaTranslate.Settings, onChange: (MangaTranslate.Settings) -> Unit) {
    TlLabel(tr(R.string.mtl_ocr, "Finding text"))
    FlowRow {
        TlChip(tr(R.string.mtl_q_fast, "Fast"), s.quality == MangaTranslate.Quality.FAST, "tl_q_fast") { onChange(s.copy(quality = MangaTranslate.Quality.FAST)) }
        TlChip(tr(R.string.balanced, "Balanced"), s.quality == MangaTranslate.Quality.BALANCED, "tl_q_balanced") { onChange(s.copy(quality = MangaTranslate.Quality.BALANCED)) }
        TlChip(tr(R.string.mtl_q_accurate, "Accurate (small text)"), s.quality == MangaTranslate.Quality.ACCURATE, "tl_q_accurate") { onChange(s.copy(quality = MangaTranslate.Quality.ACCURATE)) }
    }
    TlLabel(tr(R.string.mtl_order, "Reading order"))
    FlowRow {
        TlChip(tr(R.string.auto, "Auto"), s.order == MangaTlOrder.Dir.AUTO, "tl_order_auto") { onChange(s.copy(order = MangaTlOrder.Dir.AUTO)) }
        TlChip(tr(R.string.mtl_order_rtl, "Right to left"), s.order == MangaTlOrder.Dir.RTL, "tl_order_rtl") { onChange(s.copy(order = MangaTlOrder.Dir.RTL)) }
        TlChip(tr(R.string.mtl_order_ltr, "Left to right"), s.order == MangaTlOrder.Dir.LTR, "tl_order_ltr") { onChange(s.copy(order = MangaTlOrder.Dir.LTR)) }
        TlChip(tr(R.string.mtl_order_ttb, "Top to bottom"), s.order == MangaTlOrder.Dir.TTB, "tl_order_ttb") { onChange(s.copy(order = MangaTlOrder.Dir.TTB)) }
    }
}

/** r62 item 10 (1, 7): the offline models on this phone (size, language, delete, download the pair in use). */
@Composable
private fun TlPacksSection(s: MangaTranslate.Settings, onChange: (MangaTranslate.Settings) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var packs by remember { mutableStateOf<List<String>?>(null) }
    var packsTry by remember { mutableIntStateOf(0) }
    var packNote by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(packsTry) { packs = MangaTranslate.packs(context) }
    TlLabel(tr(R.string.language_packs_on_this_phone, "Language packs on this phone"))
    TlNote(tr(R.string.mtl_models_ocr, "Text reading for Japanese, Chinese, Korean and Latin scripts is built into the app."))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(tr(R.string.download_language_packs_on_wi_fi, "Download language packs on Wi-Fi only"), Modifier.weight(1f), color = TextPrimary, fontSize = 13.sp)
        Switch(s.wifiOnly, { onChange(s.copy(wifiOnly = it)) }, modifier = Modifier.testTag("tl_wifi"))
    }
    val list = packs
    when {
        list == null -> TlNote(tr(R.string.checking, "Checking…"))
        list.isEmpty() -> TlNote(tr(R.string.none_yet_english_is_built_in, "None yet. English is built in; others download the first time you use them."), "tl_packs_none")
        else -> for (code in list) TlPackRow(code) { scope.launch { MangaTranslate.deletePack(context, code); packsTry++ } }
    }
    val pair = s.from.takeIf { it != MangaTlPlan.AUTO && it != s.dst }
    if (pair != null) TextButton(onClick = {
        packNote = tr(R.string.checking, "Checking…")
        scope.launch {
            val r = MangaTranslate.prepare(context, s.copy(engine = MangaTlEngineKind.MLKIT))
            packNote = if (r.isSuccess) null else tr(R.string.mtl_pack_failed, "Couldn't download the language pack.")
            packsTry++
        }
    }, modifier = Modifier.testTag("tl_pack_get")) {
        Text(tr(R.string.mtl_pack_get, "Download %1\$s → %2\$s for offline use", MangaTlPlan.FROM[pair] ?: pair, MangaTlPlan.TARGETS[s.dst] ?: s.dst))
    }
    packNote?.let { TlNote(it, "tl_pack_note") }
    TlNote(tr(R.string.mtl_models_more, "Larger offline models (NLLB, Opus-MT) are not included: they need 300 MB to 1.2 GB and too much memory."))
}

@Composable
private fun TlPackRow(code: String, onDelete: () -> Unit) {
    Row(Modifier.fillMaxWidth().testTag("tl_pack_$code"), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(MangaTlPlan.TARGETS[code] ?: MangaTlPlan.FROM[code] ?: java.util.Locale.forLanguageTag(code).displayLanguage, color = TextPrimary, fontSize = 13.sp)
            Text("ML Kit · ≈ 30 MB", color = TextTertiary, fontSize = 11.sp)
        }
        TextButton(onClick = onDelete, modifier = Modifier.testTag("tl_pack_delete_$code")) { Text(tr(R.string.remove_2, "Remove")) }
    }
}
