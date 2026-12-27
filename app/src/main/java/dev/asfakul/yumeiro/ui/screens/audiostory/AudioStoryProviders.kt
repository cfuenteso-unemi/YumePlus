/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.audiostory

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.audiostory.Audience
import dev.asfakul.yumeiro.audiostory.AudioStoryPrefs
import dev.asfakul.yumeiro.audiostory.AudioStoryRepository
import dev.asfakul.yumeiro.audiostory.SourceKind
import dev.asfakul.yumeiro.audiostory.StoryProvider
import dev.asfakul.yumeiro.audiostory.StoryType
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.ui.components.AppMessages
import dev.asfakul.yumeiro.ui.components.DialogConfirmButton
import dev.asfakul.yumeiro.ui.components.FilterPill
import dev.asfakul.yumeiro.ui.components.Icon
import dev.asfakul.yumeiro.ui.components.YuSheet
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import kotlinx.coroutines.launch

/**
 * 22-Dec item 19: the providers, managed like extensions. Each card shows the name, the languages, the General
 * or 18+ tag, how it is reached (API, website, feed) and what it offers, with its own on/off switch; added feeds
 * can be removed. The adult switch (default off) lives here too, and turning it on asks for the age first.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun ProvidersSheet(prefs: AudioStoryPrefs.State, onAskAge: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    YuSheet(onDismissRequest = onDismiss, modifier = Modifier.testTag("story_providers_sheet")) {
        Column(Modifier.fillMaxWidth().heightIn(max = 640.dp).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Text(tr(R.string.r71_story_providers, "Story providers"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = LocalMtPalette.current.textPrimary)
            SwitchRow(
                tr(R.string.r71_adult_switch, "Adult audio stories"), tr(R.string.r71_adult_switch_detail, "Off by default. Shows the 18+ section after an age check."),
                prefs.adultOn, "story_adult_switch",
            ) { on -> if (on) onAskAge() else AudioStoryPrefs.setAdult(context, false) }
            Group(tr(R.string.r71_section_general, "General"), prefs.providers.filter { it.audience == Audience.GENERAL }, prefs)
            if (prefs.adultOpen) Group(tr(R.string.r71_section_adult, "18+"), prefs.providers.filter { it.audience == Audience.ADULT }, prefs)
            AddFeed(adultAllowed = prefs.adultOpen)
            Spacer(Modifier.padding(12.dp))
        }
    }
}

@Composable
private fun Group(title: String, list: List<StoryProvider>, prefs: AudioStoryPrefs.State) {
    Text(title, style = MaterialTheme.typography.titleSmall, color = LocalMtPalette.current.textSecondary, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
    list.forEach { ProviderCard(it, prefs.enabled(it)) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProviderCard(p: StoryProvider, enabled: Boolean) {
    val context = LocalContext.current
    val pal = LocalMtPalette.current
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp).testTag("story_card_provider_${p.id}"), verticalAlignment = Alignment.CenterVertically) {
        ProviderLogo(p, 40.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(p.name, color = pal.textPrimary, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 2.dp)) {
                Tag(if (p.adult) tr(R.string.r71_section_adult, "18+") else tr(R.string.r71_section_general, "General"), "story_tag_audience_${p.id}")
                Tag(kindLabel(p.kind), "story_tag_kind_${p.id}")
                Tag(p.languages.joinToString(" · ") { if (it == "mul") tr(R.string.r71_many_languages, "Many languages") else languageName(it) }, "story_tag_lang_${p.id}")
                p.types.forEach { Tag(typeLabel(it), null) }
            }
        }
        if (!p.builtIn) {
            IconButton(onClick = { AudioStoryPrefs.remove(context, p.id) }, modifier = Modifier.testTag("story_remove_${p.id}")) {
                Icon(dev.asfakul.yumeiro.ui.icons.HugeIcons.Delete02, tr(R.string.r71_remove_provider, "Remove provider"), tint = pal.textSecondary)
            }
        }
        Switch(checked = enabled, onCheckedChange = { AudioStoryPrefs.setEnabled(context, p.id, it) }, modifier = Modifier.testTag("story_toggle_${p.id}"))
    }
}

@Composable
private fun Tag(text: String, tag: String?) {
    val pal = LocalMtPalette.current
    Text(
        text, color = pal.textSecondary, style = MaterialTheme.typography.labelSmall,
        modifier = Modifier.then(if (tag != null) Modifier.testTag(tag) else Modifier),
    )
}

private fun kindLabel(k: SourceKind) = when (k) {
    SourceKind.API -> tr(R.string.r71_kind_api, "Public API")
    SourceKind.WEBSITE -> tr(R.string.r71_kind_website, "Website")
    SourceKind.FEED -> tr(R.string.r71_kind_feed, "RSS feed")
}

private fun typeLabel(t: StoryType) = when (t) {
    StoryType.AUDIOBOOK -> tr(R.string.r71_type_audiobook, "Audiobooks")
    StoryType.NARRATED_STORY -> tr(R.string.r71_type_story, "Narrated stories")
    StoryType.RADIO_DRAMA -> tr(R.string.r71_type_radio, "Radio dramas")
    StoryType.PODCAST -> tr(R.string.r71_type_podcast, "Podcasts")
}

@Composable
private fun SwitchRow(title: String, detail: String, checked: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    val pal = LocalMtPalette.current
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = pal.textPrimary, style = MaterialTheme.typography.bodyLarge)
            Text(detail, color = pal.textSecondary, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = checked, onCheckedChange = onChange, modifier = Modifier.testTag(tag))
    }
}

/** Add a podcast or RSS feed as a provider: its address, a language and (with adult stories open) the 18+ tag. */
@Composable
private fun AddFeed(adultAllowed: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var url by rememberSaveable { mutableStateOf("") }
    var lang by rememberSaveable { mutableStateOf<String?>(null) }
    var adult by rememberSaveable { mutableStateOf(false) }
    var busy by rememberSaveable { mutableStateOf(false) }
    Text(tr(R.string.r71_add_feed, "Add a feed"), style = MaterialTheme.typography.titleSmall, color = LocalMtPalette.current.textSecondary, modifier = Modifier.padding(top = 20.dp, bottom = 4.dp))
    OutlinedTextField(
        value = url, onValueChange = { url = it.trim() }, singleLine = true, label = { Text(tr(R.string.r71_feed_url, "Podcast or RSS address")) },
        modifier = Modifier.fillMaxWidth().testTag("story_feed_url"),
    )
    Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("bn", "en").forEach { c -> FilterPill(languageName(c), lang == c, { lang = if (lang == c) null else c }, testTag = "story_feed_lang_$c") }
    }
    if (adultAllowed) Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = adult, onCheckedChange = { adult = it }, modifier = Modifier.testTag("story_feed_adult"))
        Text(tr(R.string.r71_feed_is_adult, "This feed is for adults (18+)"), color = LocalMtPalette.current.textPrimary)
    }
    DialogConfirmButton(
        tr(R.string.r71_add_provider, "Add provider"), enabled = !busy && (url.startsWith("https://") || url.startsWith("http://")),
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp).testTag("story_feed_add"),
        onClick = {
            busy = true
            scope.launch {
                val title = AudioStoryRepository.probeFeed(url)
                busy = false
                if (title == null) {
                    AppMessages.error(context, tr(R.string.r71_feed_bad, "That address has no playable audio items"))
                } else {
                    AudioStoryPrefs.add(context, dev.asfakul.yumeiro.audiostory.StoryFeeds.feed("", title, url, listOfNotNull(lang), adult && adultAllowed))
                    AppMessages.success(context, tr(R.string.r71_feed_added, "Provider added"))
                    url = ""
                }
            }
        },
    )
}
