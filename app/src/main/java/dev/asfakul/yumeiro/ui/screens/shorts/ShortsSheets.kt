/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.asfakul.yumeiro.ui.screens.shorts

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import dev.asfakul.yumeiro.ui.components.GlassOutlinedButton as OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.shorts.RestShortsProviders
import dev.asfakul.yumeiro.shorts.ShortEpisode
import dev.asfakul.yumeiro.shorts.ShortTitle
import dev.asfakul.yumeiro.shorts.ShortsProviders
import dev.asfakul.yumeiro.shorts.ShortsSettings
import dev.asfakul.yumeiro.ui.components.Icon
import dev.asfakul.yumeiro.ui.components.YuSheet
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.yuRound
import kotlinx.coroutines.launch

@Composable
private fun Heading(text: String) {
    val p = LocalMtPalette.current
    Text(text, color = p.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 16.dp, bottom = 6.dp))
}

@Composable
private fun SwitchRow(label: String, on: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    val p = LocalMtPalette.current
    Row(
        Modifier.fillMaxWidth().clip(yuRound(12)).clickable(role = Role.Switch) { onChange(!on) }.padding(vertical = 6.dp, horizontal = 4.dp).testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = p.textPrimary, modifier = Modifier.weight(1f))
        Switch(checked = on, onCheckedChange = onChange)
    }
}

@Composable
private fun SpeedChips(speed: Float, onPick: (Float) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ShortsSettings.SPEEDS.forEach { s ->
            FilterChip(selected = s == speed, onClick = { onPick(s) }, label = { Text(speedLabel(s)) }, modifier = Modifier.testTag("shorts_speed_$s"))
        }
    }
}

/**
 * Item 84 E/F/G: the Shorts providers sheet. "Show Shorts from" (all or one), the Shorts list (on/off, order,
 * Shorts only or Videos and Shorts, remove), adding an installed extension to Shorts, and adding a short-drama REST
 * service with the person's own key. Every change is live (no restart).
 */
@Composable
fun ShortsProvidersSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val p = LocalMtPalette.current
    val s by ShortsProviders.state.collectAsState()
    val engine by ExtensionManager.state.collectAsState()
    val all = remember(engine.generation, s.version) { ExtensionManager.allProviders().map { it.name } }
    YuSheet(onDismissRequest = onDismiss, modifier = Modifier.testTag("shorts_providers_sheet")) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text(tr(R.string.shorts_providers, "Shorts providers"), color = p.textPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(tr(R.string.shorts_providers_sub, "Shorts use their own providers. A Shorts-only provider is left out of your video lists."), color = p.textSecondary, fontSize = 13.sp)

            val on = s.members.filter { it !in s.off }
            if (on.isNotEmpty()) {
                Heading(tr(R.string.shorts_show_from, "Show Shorts from"))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = s.pick == null, onClick = { ShortsProviders.setPick(context, null) }, label = { Text(tr(R.string.shorts_all_providers, "All providers")) }, modifier = Modifier.testTag("shorts_pick_all"))
                    on.forEach { id ->
                        FilterChip(selected = s.pick == id, onClick = { ShortsProviders.setPick(context, id) }, label = { Text(nameOf(id), maxLines = 1) }, modifier = Modifier.testTag("shorts_pick_$id"))
                    }
                }
            }

            // Item 84 B: search the list by name or repository once it is long.
            var query by remember { mutableStateOf("") }
            val addableAll = all.filterNot { it in s.members }
            if (s.members.size + addableAll.size > SEARCH_FROM) OutlinedTextField(value = query, onValueChange = { query = it }, singleLine = true,
                label = { Text(tr(R.string.search, "Search")) }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("shorts_search"))
            val label: (String) -> String = { id -> nameOf(id) + " " + (if (id.startsWith("rest:")) "" else dev.asfakul.yumeiro.online.ExtensionLabels.repoOfName(id).orEmpty()) }

            Heading(tr(R.string.shorts_in_shorts, "In Shorts"))
            if (s.members.isEmpty()) Text(tr(R.string.shorts_none_yet, "None yet. Add one below."), color = p.textSecondary, fontSize = 13.sp)
            val shown = ShortsProviders.matching(s.members, query, label)
            shown.forEach { id -> MemberRow(id, s.members.indexOf(id), s) }

            Heading(tr(R.string.shorts_add_extension, "Add from your extensions"))
            val addable = ShortsProviders.matching(addableAll, query, label)
            if (addableAll.isEmpty()) Text(tr(R.string.shorts_no_extensions, "Install an extension first (short-drama repositories install like any other)."), color = p.textSecondary, fontSize = 13.sp)
            addable.forEach { name ->
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp).testTag("shorts_addable_$name"), verticalAlignment = Alignment.CenterVertically) {
                    Text(name, color = p.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    TextButton(onClick = { ShortsProviders.place(context, name, ShortsProviders.Placement.SHORTS) }, modifier = Modifier.testTag("shorts_add_only_$name")) { Text(tr(R.string.shorts_only, "Shorts only")) }
                    TextButton(onClick = { ShortsProviders.place(context, name, ShortsProviders.Placement.BOTH) }, modifier = Modifier.testTag("shorts_add_both_$name")) { Text(tr(R.string.shorts_both, "Both")) }
                }
            }
            RestAdder()
        }
    }
}

@Composable
private fun MemberRow(id: String, index: Int, s: ShortsProviders.State) {
    val context = LocalContext.current
    val p = LocalMtPalette.current
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(yuRound(14)).border(1.dp, p.outlineVariant, yuRound(14)).padding(10.dp).testTag("shorts_member_$id")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(nameOf(id), color = p.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                MemberDetails(id)
            }
            Switch(checked = id !in s.off, onCheckedChange = { ShortsProviders.setEnabled(context, id, it) }, modifier = Modifier.testTag("shorts_enable_$id"))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            val rest = id.startsWith("rest:")
            if (!rest) {
                val only = id in s.only
                FilterChip(selected = only, onClick = { ShortsProviders.place(context, id, ShortsProviders.Placement.SHORTS) }, label = { Text(tr(R.string.shorts_only, "Shorts only")) }, modifier = Modifier.testTag("shorts_place_only_$id"))
                Spacer(Modifier.padding(horizontal = 3.dp))
                FilterChip(selected = !only, onClick = { ShortsProviders.place(context, id, ShortsProviders.Placement.BOTH) }, label = { Text(tr(R.string.shorts_both, "Both")) }, modifier = Modifier.testTag("shorts_place_both_$id"))
            }
            Spacer(Modifier.weight(1f))
            IconButton(enabled = index > 0, onClick = { ShortsProviders.setOrder(context, dev.asfakul.yumeiro.online.ExtensionOrder.moved(s.members, index, index - 1)) }, modifier = Modifier.testTag("shorts_up_$id")) {
                Icon(Icons.Default.KeyboardArrowUp, tr(R.string.move_up, "Move up"))
            }
            IconButton(enabled = index < s.members.size - 1, onClick = { ShortsProviders.setOrder(context, dev.asfakul.yumeiro.online.ExtensionOrder.moved(s.members, index, index + 1)) }, modifier = Modifier.testTag("shorts_down_$id")) {
                Icon(Icons.Default.KeyboardArrowDown, tr(R.string.move_down, "Move down"))
            }
            IconButton(onClick = { if (rest) RestShortsProviders.removeEntry(context, id) else ShortsProviders.remove(context, id) }, modifier = Modifier.testTag("shorts_remove_$id")) {
                Icon(Icons.Default.Delete, tr(R.string.shorts_remove, "Remove from Shorts"))
            }
        }
    }
}

private const val SEARCH_FROM = 6

/** Item 84 C: a short-drama REST service (DramaAPI-style) with the person's own key; its providers are picked from its list. */
@Composable
private fun RestAdder() {
    val context = LocalContext.current
    val p = LocalMtPalette.current
    val scope = rememberCoroutineScope()
    var base by remember { mutableStateOf("") }
    var key by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val found = remember { mutableStateListOf<Pair<String, String>>() }
    val picked = remember { mutableStateListOf<String>() }
    Heading(tr(R.string.shorts_add_service, "Add a short-drama service"))
    Text(tr(R.string.shorts_service_sub, "The address of a short-drama API and your own key for it. The key stays on this phone, sealed, and is never in a backup."), color = p.textSecondary, fontSize = 13.sp)
    OutlinedTextField(value = base, onValueChange = { base = it; error = null }, singleLine = true, label = { Text(tr(R.string.shorts_service_address, "Service address (https)")) }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp).testTag("shorts_rest_base"))
    OutlinedTextField(value = key, onValueChange = { key = it }, singleLine = true, visualTransformation = PasswordVisualTransformation(), label = { Text(tr(R.string.shorts_service_key, "Your API key")) }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp).testTag("shorts_rest_key"))
    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(enabled = !busy && base.isNotBlank(), onClick = {
            val clean = RestShortsProviders.cleanBase(base)
            if (clean == null) { error = tr(R.string.shorts_service_bad, "Use an https address."); return@OutlinedButton }
            busy = true; error = null
            scope.launch {
                runCatching { RestShortsProviders.discover(context, clean) }
                    .onSuccess { found.clear(); found += it; picked.clear(); if (it.isEmpty()) error = tr(R.string.shorts_service_empty, "The service lists no providers.") }
                    .onFailure { error = dev.asfakul.yumeiro.online.OnlineErrors.friendly(it) }
                busy = false
            }
        }, modifier = Modifier.testTag("shorts_rest_find")) { Text(tr(R.string.shorts_service_find, "Find providers")) }
        if (busy) CircularProgressIndicator(Modifier.padding(start = 10.dp).height(20.dp))
    }
    error?.let { Text(it, color = p.accent, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp).testTag("shorts_rest_error")) }
    found.forEach { (slug, name) ->
        Row(Modifier.fillMaxWidth().clickable { if (slug in picked) picked -= slug else picked += slug }.testTag("shorts_rest_pick_$slug"), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = slug in picked, onCheckedChange = { if (it) picked += slug else picked -= slug })
            Text(name, color = p.textPrimary)
        }
    }
    if (found.isNotEmpty()) TextButton(enabled = picked.isNotEmpty(), onClick = {
        val clean = RestShortsProviders.cleanBase(base) ?: return@TextButton
        RestShortsProviders.add(context, clean, key, found.filter { it.first in picked })
        found.clear(); picked.clear(); key = ""
    }, modifier = Modifier.testTag("shorts_rest_add")) { Text(tr(R.string.shorts_service_add, "Add to Shorts")) }
}

/** Q3b: the Shorts-only control button's glass sheet. */
@Suppress("LongParameterList")
@Composable
fun ShortsControlsSheet(
    title: ShortTitle,
    episodes: List<ShortEpisode>,
    episodeAt: Int,
    muted: Boolean,
    onMute: (Boolean) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onEpisode: (Int) -> Unit,
    onNotInterested: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val p = LocalMtPalette.current
    val st by ShortsSettings.state.collectAsState()
    YuSheet(onDismissRequest = onDismiss, modifier = Modifier.testTag("shorts_controls_sheet"), frost = false) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text(title.name, color = p.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Heading(tr(R.string.shorts_speed, "Speed"))
            SpeedChips(st.speed) { v -> ShortsSettings.update(context) { it.copy(speed = v) } }
            SwitchRow(tr(R.string.shorts_auto_advance, "Go to the next Short at the end"), st.autoAdvance, "shorts_ctl_auto") { v -> ShortsSettings.update(context) { it.copy(autoAdvance = v) } }
            SwitchRow(tr(R.string.shorts_mute, "Mute"), muted, "shorts_ctl_mute", onMute)
            SwitchRow(tr(R.string.shorts_swipe, "Swipe to change Shorts"), st.swipe, "shorts_ctl_swipe") { v -> ShortsSettings.update(context) { it.copy(swipe = v) } }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                OutlinedButton(onClick = { onPrevious(); onDismiss() }, modifier = Modifier.testTag("shorts_ctl_prev")) { Text(tr(R.string.previous, "Previous")) }
                OutlinedButton(onClick = { onNext(); onDismiss() }, modifier = Modifier.testTag("shorts_ctl_next")) { Text(tr(R.string.next, "Next")) }
                OutlinedButton(onClick = { onNotInterested(); onDismiss() }, modifier = Modifier.testTag("shorts_ctl_not_interested")) { Text(tr(R.string.not_interested, "Not interested")) }
            }
            if (episodes.isNotEmpty()) {
                Heading(tr(R.string.episodes, "Episodes"))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    episodes.forEachIndexed { i, _ ->
                        FilterChip(selected = i == episodeAt, onClick = { onEpisode(i); onDismiss() }, label = { Text((i + 1).toString()) }, modifier = Modifier.testTag("shorts_ep_$i"))
                    }
                }
            }
        }
    }
}

/** Q3b / item 84 H: Settings › Shorts (also the gear on the Shorts page). */
@Composable
fun ShortsSettingsSheet(onDismiss: () -> Unit, onProviders: () -> Unit) {
    val context = LocalContext.current
    YuSheet(onDismissRequest = onDismiss, modifier = Modifier.testTag("shorts_settings_sheet")) {
        ShortsSettingsContent(onProviders)
    }
    remember { ShortsSettings.init(context); true }
}

/** Settings › Shorts page: the same rows, and the providers sheet on top when asked. */
@Composable
fun ShortsSettingsPage() {
    var providers by remember { mutableStateOf(false) }
    ShortsSettingsContent(onProviders = { providers = true }, scroll = false)
    if (providers) ShortsProvidersSheet(onDismiss = { providers = false })
}

/** The Settings › Shorts rows (in the sheet and on the Settings page). */
@Composable
fun ShortsSettingsContent(onProviders: () -> Unit, scroll: Boolean = true) {
    val context = LocalContext.current
    val p = LocalMtPalette.current
    val st by ShortsSettings.state.collectAsState()
    fun set(change: (ShortsSettings.State) -> ShortsSettings.State) = ShortsSettings.update(context, change)
    // On the Settings page the list scrolls; a second vertical scroll inside it would crash (unbounded height).
    Column(Modifier.fillMaxWidth().then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier).padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
        Text(tr(R.string.shorts_settings, "Shorts settings"), color = p.textPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        SwitchRow(tr(R.string.shorts_enable, "Shorts"), st.enabled, "shorts_set_enabled") { v -> set { it.copy(enabled = v) } }
        OutlinedButton(onClick = onProviders, modifier = Modifier.padding(vertical = 6.dp).testTag("shorts_set_providers")) { Text(tr(R.string.shorts_providers, "Shorts providers")) }
        Heading(tr(R.string.shorts_speed, "Speed"))
        SpeedChips(st.speed) { v -> set { it.copy(speed = v) } }
        SwitchRow(tr(R.string.shorts_auto_advance, "Go to the next Short at the end"), st.autoAdvance, "shorts_set_auto") { v -> set { it.copy(autoAdvance = v) } }
        SwitchRow(tr(R.string.shorts_auto_skip, "Skip a Short that can't play"), st.autoSkip, "shorts_set_skip") { v -> set { it.copy(autoSkip = v) } }
        SwitchRow(tr(R.string.shorts_auto_next_ep, "Play the next episode by itself"), st.autoNextEpisode, "shorts_set_next_ep") { v -> set { it.copy(autoNextEpisode = v) } }
        SwitchRow(tr(R.string.shorts_swipe, "Swipe to change Shorts"), st.swipe, "shorts_set_swipe") { v -> set { it.copy(swipe = v) } }
        SwitchRow(tr(R.string.shorts_sideways, "Swipe sideways instead of up and down"), st.axis == ShortsSettings.Axis.HORIZONTAL, "shorts_set_axis") { v ->
            set { it.copy(axis = if (v) ShortsSettings.Axis.HORIZONTAL else ShortsSettings.Axis.VERTICAL) }
        }
        SwitchRow(tr(R.string.shorts_controls_on_tap, "A tap shows the controls"), st.controlsOnTap, "shorts_set_tap") { v -> set { it.copy(controlsOnTap = v) } }
        SwitchRow(tr(R.string.shorts_mute_on_open, "Start muted"), st.muteOnOpen, "shorts_set_mute") { v -> set { it.copy(muteOnOpen = v) } }
    }
}
