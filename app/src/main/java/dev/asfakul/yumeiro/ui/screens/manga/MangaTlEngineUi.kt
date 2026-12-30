/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.manga

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.sources.manga.MangaTlEngineKind
import dev.asfakul.yumeiro.sources.manga.MangaTlKeys
import dev.asfakul.yumeiro.sources.manga.MangaTranslate
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextSecondary

internal fun engineLabel(e: MangaTlEngineKind): String = when (e) {
    MangaTlEngineKind.MLKIT -> tr(R.string.mtl_engine_mlkit, "On this phone (offline)")
    MangaTlEngineKind.GOOGLE -> tr(R.string.mtl_engine_google, "Google Translate (online)")
    MangaTlEngineKind.GEMINI -> tr(R.string.mtl_engine_gemini, "Gemini (your free key)")
    MangaTlEngineKind.GROQ -> tr(R.string.mtl_engine_groq, "Groq (your free key)")
    MangaTlEngineKind.AI -> tr(R.string.yumeiro_ai, "YumePlus AI")
}

private fun engineNote(e: MangaTlEngineKind): String = when (e) {
    MangaTlEngineKind.MLKIT -> tr(R.string.mtl_note_mlkit, "Read and translated on the phone. Needs a language pack of about 30 MB per language.")
    else -> tr(R.string.mtl_note_online, "Text is read on the phone; only the found sentences are sent to the engine.")
}

/** r62 item 10 (2): who translates, with the key field for Gemini / Groq. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TlEngineSection(s: MangaTranslate.Settings, onChange: (MangaTranslate.Settings) -> Unit) {
    val context = LocalContext.current
    var keyTry by remember { mutableIntStateOf(0) }
    TlLabel(tr(R.string.mtl_engine, "Translated by"))
    FlowRow { for (e in MangaTlEngineKind.entries) TlChip(engineLabel(e), s.engine == e, "tl_engine_${e.code}") { onChange(s.copy(engine = e)) } }
    TlNote(engineNote(s.engine))
    if (s.engine.needsKey) EngineKeyRow(s.engine, keyTry) { keyTry++ }
    if (s.engine == MangaTlEngineKind.AI && !MangaTlKeys.usable(context, s.engine)) TlNote(tr(R.string.mtl_key_needed, "Add your free key to use this engine."), "tl_ai_missing")
}

/** Gemini / Groq: the person's own key (hidden as typed, saved encrypted for this profile; never shown again). */
@Composable
private fun EngineKeyRow(e: MangaTlEngineKind, refresh: Int, onSaved: () -> Unit) {
    val context = LocalContext.current
    val has = remember(e, refresh) { MangaTlKeys.hasKey(context, e) }
    val own = remember(e, refresh) { MangaTlKeys.hasOwnKey(context, e) }
    var typed by remember(e) { mutableStateOf("") }
    Text(
        when { own -> tr(R.string.mtl_key_saved, "Key saved on this phone."); has -> tr(R.string.mtl_key_from_ai, "Uses your YumePlus AI key."); else -> tr(R.string.mtl_key_needed, "Add your free key to use this engine.") },
        color = if (has) SpotifyGreen else TextSecondary, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp).testTag("tl_key_state"),
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(typed, { typed = it }, Modifier.weight(1f).testTag("tl_key_field"), singleLine = true,
            visualTransformation = PasswordVisualTransformation(), label = { Text(tr(R.string.subdl_api_key_label, "API key")) })
        TextButton(onClick = { MangaTlKeys.setKey(context, e, typed); typed = ""; onSaved() }, enabled = typed.isNotBlank(), modifier = Modifier.testTag("tl_key_save")) {
            Text(tr(R.string.save, "Save"))
        }
        if (own) TextButton(onClick = { MangaTlKeys.setKey(context, e, null); onSaved() }, modifier = Modifier.testTag("tl_key_clear")) { Text(tr(R.string.remove_2, "Remove")) }
    }
}
