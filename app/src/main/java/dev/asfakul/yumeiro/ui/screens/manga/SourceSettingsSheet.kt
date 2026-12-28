/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.manga

import android.annotation.SuppressLint
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.preference.EditTextPreference
import androidx.preference.ListPreference
import androidx.preference.MultiSelectListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceGroup
import androidx.preference.PreferenceManager
import androidx.preference.PreferenceScreen
import androidx.preference.TwoStatePreference
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.sources.manga.MangaProvider
import dev.asfakul.yumeiro.sources.tachiyomi.AniyomiProvider
import dev.asfakul.yumeiro.ui.components.AppMessages
import dev.asfakul.yumeiro.ui.components.TsukiDialog
import dev.asfakul.yumeiro.ui.components.YuSheet
import dev.asfakul.yumeiro.ui.theme.OnAccent
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import dev.asfakul.yumeiro.ui.theme.yuRound

/**
 * r44 (message 17, manga 2b): a Mihon source's own settings (ConfigurableSource.setupPreferenceScreen), drawn in the
 * app's sheet style. The extension builds a real androidx PreferenceScreen kept in its own "source_<id>" file, so
 * its defaults, change listeners and summaries all behave as the extension expects.
 */
object SourceSettings {
    /** The extension's screen, or null when it has no settings or fails to build them. */
    @SuppressLint("RestrictedApi")
    fun build(context: Context, provider: MangaProvider): PreferenceScreen? = build(context, provider.settingsKey(), provider::setupSettings)

    /** r72 item 44: the same screen for any source whose settings live in the [key] file (Seanime video extensions). */
    @SuppressLint("RestrictedApi")
    fun build(context: Context, provider: AniyomiProvider): PreferenceScreen? = build(context, provider.settingsKey(), provider::setupSettings)

    @SuppressLint("RestrictedApi")
    fun build(context: Context, key: String?, setup: (PreferenceScreen) -> Unit): PreferenceScreen? =
        if (key == null) null else runCatching {
            val manager = PreferenceManager(context).apply { sharedPreferencesName = key }
            manager.createPreferenceScreen(context).also(setup)
        }.getOrNull()

    /** The visible preferences in order, categories flattened (a category becomes a heading). */
    fun rows(group: PreferenceGroup): List<Preference> = buildList {
        for (i in 0 until group.preferenceCount) {
            val p = group.getPreference(i)
            if (!p.isVisible) continue
            add(p)
            if (p is PreferenceGroup) addAll(rows(p))
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun SourceSettingsSheet(provider: MangaProvider, onDismiss: () -> Unit) {
    PreferenceSettingsSheet(provider.name, provider.id, onDismiss) { context -> SourceSettings.build(context, provider) }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun AniyomiSourceSettingsSheet(provider: AniyomiProvider, onDismiss: () -> Unit) {
    PreferenceSettingsSheet(provider.name, provider.source.id, onDismiss) { context -> SourceSettings.build(context, provider) }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun PreferenceSettingsSheet(title: String, key: Any, onDismiss: () -> Unit, create: (Context) -> PreferenceScreen?) {
    val context = LocalContext.current
    SourceSettingsSheet(provider.name, provider.id, { SourceSettings.build(context, provider) }, onDismiss)
}

/** r72 item 44: the source-settings sheet for a source that is not a manga provider (same look and rows). */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun SourceSettingsSheet(name: String, id: String, build: () -> PreferenceScreen?, onDismiss: () -> Unit) {
    val screen = remember(id) { build() }
    var tick by remember { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf<Preference?>(null) }
    YuSheet(onDismissRequest = onDismiss, modifier = Modifier.testTag("source_settings_sheet")) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp)) {
            Text(tr(R.string.sst_title, "%1\$s settings", name), color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Text(tr(R.string.sst_sub, "The source's own settings. Some apply the next time the source is opened."), color = TextTertiary, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            if (screen == null) {
                Text(tr(R.string.sst_none, "This source has no settings."), color = TextSecondary, fontSize = 14.sp, modifier = Modifier.padding(vertical = 16.dp).testTag("source_settings_none"))
            } else {
                val rows = remember(screen, tick) { SourceSettings.rows(screen) }
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 480.dp)) {
                    items(rows, key = { it.key ?: "p_${System.identityHashCode(it)}" }) { p -> PrefRow(p, tick, { tick++ }, { editing = p }) }
                }
            }
        }
    }
    editing?.let { p -> PrefDialog(p, onDone = { editing = null; tick++ }) }
}

/** Runs the extension's change listener first (it may refuse the value), like the stock preference screen. */
private fun <T> Preference.offer(value: T, context: Context, save: (T) -> Unit) {
    val ok = runCatching { callChangeListener(value) }.getOrElse { false }
    if (ok) save(value) else AppMessages.error(context, tr(R.string.sst_refused, "The source didn't accept that value"))
}

@Composable
private fun PrefRow(p: Preference, tick: Int, bump: () -> Unit, edit: () -> Unit) {
    if (tick < 0) return
    val context = LocalContext.current
    val tag = "sst_" + (p.key ?: "")
    val title = p.title?.toString().orEmpty()
    val summary = runCatching { p.summary?.toString() }.getOrNull()
    if (p is PreferenceGroup) {
        if (title.isNotBlank()) Text(title, color = SpotifyGreen, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.padding(top = 12.dp, bottom = 2.dp))
        return
    }
    val enabled = p.isEnabled
    Row(Modifier.fillMaxWidth().clip(yuRound(12)).alpha(if (enabled) 1f else 0.45f).clickable(enabled = enabled) {
        when (p) {
            is TwoStatePreference -> p.offer(!p.isChecked, context) { p.isChecked = it }.also { bump() }
            is ListPreference, is MultiSelectListPreference, is EditTextPreference -> edit()
            else -> runCatching { p.onPreferenceClickListener?.onPreferenceClick(p) }.also { bump() }
        }
    }.padding(vertical = 10.dp, horizontal = 12.dp).testTag(tag), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = TextPrimary, fontSize = 14.sp)
            if (!summary.isNullOrBlank()) Text(summary, color = TextTertiary, fontSize = 12.sp, maxLines = 4, modifier = Modifier.testTag("${tag}_summary"))
        }
        if (p is TwoStatePreference) {
            Switch(p.isChecked, { v -> p.offer(v, context) { p.isChecked = it }; bump() }, enabled = enabled, modifier = Modifier.testTag("${tag}_switch"),
                colors = SwitchDefaults.colors(checkedThumbColor = OnAccent, checkedTrackColor = SpotifyGreen))
        }
    }
}

@Composable
private fun PrefDialog(p: Preference, onDone: () -> Unit) {
    val context = LocalContext.current
    val title = p.title?.toString().orEmpty()
    when (p) {
        is ListPreference -> {
            val labels = p.entries.orEmpty().map { it.toString() }
            val values = p.entryValues.orEmpty().map { it.toString() }
            TsukiDialog(onDismissRequest = onDone, title = { Text(title) }, modifier = Modifier.testTag("sst_dialog"),
                text = {
                    Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                        labels.forEachIndexed { i, label ->
                            val v = values.getOrNull(i) ?: return@forEachIndexed
                            Row(Modifier.fillMaxWidth().clip(yuRound(12)).clickable { p.offer(v, context) { p.value = it }; onDone() }.testTag("sst_opt_$i"),
                                verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(p.value == v, { p.offer(v, context) { p.value = it }; onDone() }, colors = RadioButtonDefaults.colors(selectedColor = SpotifyGreen))
                                Text(label, color = TextPrimary, fontSize = 14.sp)
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = onDone) { Text(tr(R.string.cancel, "Cancel")) } })
        }
        is MultiSelectListPreference -> {
            val labels = p.entries.orEmpty().map { it.toString() }
            val values = p.entryValues.orEmpty().map { it.toString() }
            var picked by remember { mutableStateOf(p.values.orEmpty().toSet()) }
            TsukiDialog(onDismissRequest = onDone, title = { Text(title) }, modifier = Modifier.testTag("sst_dialog"),
                text = {
                    Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                        labels.forEachIndexed { i, label ->
                            val v = values.getOrNull(i) ?: return@forEachIndexed
                            Row(Modifier.fillMaxWidth().clip(yuRound(12)).clickable { picked = if (v in picked) picked - v else picked + v }.testTag("sst_opt_$i"),
                                verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(v in picked, { picked = if (it) picked + v else picked - v }, colors = CheckboxDefaults.colors(checkedColor = SpotifyGreen, checkmarkColor = OnAccent))
                                Text(label, color = TextPrimary, fontSize = 14.sp)
                            }
                        }
                    }
                },
                dismissButton = { TextButton(onClick = onDone) { Text(tr(R.string.cancel, "Cancel")) } },
                confirmButton = { TextButton(onClick = { p.offer(picked, context) { p.values = it }; onDone() }, modifier = Modifier.testTag("sst_ok")) { Text(tr(R.string.save, "Save")) } })
        }
        is EditTextPreference -> {
            var text by remember { mutableStateOf(p.text.orEmpty()) }
            TsukiDialog(onDismissRequest = onDone, title = { Text(title) }, modifier = Modifier.testTag("sst_dialog"),
                text = {
                    Column {
                        p.dialogMessage?.toString()?.takeIf { it.isNotBlank() }?.let { Text(it, color = TextSecondary, fontSize = 13.sp) ; Spacer(Modifier.height(8.dp)) }
                        OutlinedTextField(text, { text = it.take(2000) }, singleLine = false, maxLines = 4, modifier = Modifier.fillMaxWidth().testTag("sst_text"))
                    }
                },
                dismissButton = { TextButton(onClick = onDone) { Text(tr(R.string.cancel, "Cancel")) } },
                confirmButton = { TextButton(onClick = { p.offer(text, context) { p.text = it }; onDone() }, modifier = Modifier.testTag("sst_ok")) { Text(tr(R.string.save, "Save")) } })
        }
        else -> androidx.compose.runtime.LaunchedEffect(p) { onDone() }
    }
}
