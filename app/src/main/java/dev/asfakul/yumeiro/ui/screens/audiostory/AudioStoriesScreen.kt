/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.audiostory

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.audiostory.Audience
import dev.asfakul.yumeiro.audiostory.AudioStoryCatalog
import dev.asfakul.yumeiro.audiostory.AudioStoryPrefs
import dev.asfakul.yumeiro.audiostory.AudioStoryRepository
import dev.asfakul.yumeiro.audiostory.Story
import dev.asfakul.yumeiro.audiostory.StoryProvider
import dev.asfakul.yumeiro.data.model.AudioTrack
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.ui.components.FilterPill
import dev.asfakul.yumeiro.ui.components.Icon
import dev.asfakul.yumeiro.ui.components.SegmentedTabs
import dev.asfakul.yumeiro.ui.components.tabSwipe
import dev.asfakul.yumeiro.ui.components.SkeletonList
import dev.asfakul.yumeiro.ui.components.StateMessage
import dev.asfakul.yumeiro.ui.components.SubPageHeader
import dev.asfakul.yumeiro.ui.components.YuSearchField
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * 22-Dec item 19: Audio Stories, opened from Yumeiro Space. Two sections (General and 18+), a language filter,
 * the person's providers as chips with their real logos, search, and a grid of stories; a story opens its
 * chapters and plays in Yumeiro's audio player. The 18+ section stays locked until adult stories are turned on
 * and the age is confirmed.
 */
@Composable
fun AudioStoriesScreen(onBack: () -> Unit, onPlay: (AudioTrack, List<AudioTrack>) -> Unit) {
    val context = LocalContext.current
    remember(context) { AudioStoryPrefs.load(context) }
    val prefs by AudioStoryPrefs.state.collectAsState()
    var section by rememberSaveable { mutableIntStateOf(0) }
    var showProviders by rememberSaveable { mutableStateOf(false) }
    var askAge by rememberSaveable { mutableStateOf(false) }
    val audience = if (section == 0) Audience.GENERAL else Audience.ADULT
    Column(Modifier.fillMaxSize().testTag("audio_stories")) {
        SubPageHeader(
            title = tr(R.string.r71_audio_stories, "Audio stories"), onBack = onBack,
            subtitle = tr(R.string.r71_audio_stories_detail, "Audiobooks, narrated stories and radio dramas"),
        ) {
            IconButton(onClick = { showProviders = true }, modifier = Modifier.testTag("story_providers")) {
                Icon(dev.asfakul.yumeiro.ui.icons.HugeIcons.Puzzle, tr(R.string.r71_story_providers, "Story providers"))
            }
        }
        SegmentedTabs(
            labels = listOf(tr(R.string.r71_section_general, "General"), tr(R.string.r71_section_adult, "18+")),
            selected = section, onSelect = { section = it }, tagFor = { if (it == 0) "story_tab_general" else "story_tab_adult" },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        )
        Box(Modifier.weight(1f).fillMaxWidth().tabSwipe(section, 2, { section = it })) {
            if (audience == Audience.ADULT && !prefs.adultOpen) {
                AdultGate(adultOn = prefs.adultOn, onUnlock = { askAge = true })
            } else {
                StoryBrowser(prefs, audience, onPlay, onManage = { showProviders = true })
            }
        }
    }
    if (askAge) AgeDialog(onConfirm = { AudioStoryPrefs.confirmAge(context); askAge = false }, onDismiss = { askAge = false })
    if (showProviders) ProvidersSheet(prefs, onAskAge = { askAge = true }, onDismiss = { showProviders = false })
}

@Composable
private fun AdultGate(adultOn: Boolean, onUnlock: () -> Unit) {
    StateMessage(
        icon = Icons.Default.Lock, title = tr(R.string.r71_adult_locked, "Adult stories are locked"),
        message = if (adultOn) tr(R.string.r71_adult_confirm_age, "Confirm that you are 18 or older to open this section.")
        else tr(R.string.r71_adult_off, "Adult audio stories are off. Turn them on to see 18+ providers; you'll be asked to confirm your age."),
        primary = tr(R.string.r71_adult_unlock, "I'm 18 or older") to onUnlock, testTag = "story_age_gate", suggestions = false,
    )
}

@Composable
private fun StoryBrowser(
    prefs: AudioStoryPrefs.State,
    audience: Audience,
    onPlay: (AudioTrack, List<AudioTrack>) -> Unit,
    onManage: () -> Unit,
) {
    val context = LocalContext.current
    val providers = prefs.providers.filter { it.audience == audience && prefs.enabled(it) && AudioStoryCatalog.speaks(it, prefs.language) }
    var pickedId by rememberSaveable(audience) { mutableStateOf<String?>(null) }
    val picked = providers.firstOrNull { it.id == pickedId } ?: providers.firstOrNull()
    var query by rememberSaveable(audience) { mutableStateOf("") }
    LanguageRow(prefs.language) { AudioStoryPrefs.setLanguage(context, it) }
    ProviderRow(providers, picked?.id) { pickedId = it }
    YuSearchField(
        query = query, onQuery = { query = it }, placeholder = tr(R.string.r71_search_stories, "Search stories, authors"),
        tag = "story_search", modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
    )
    if (picked == null) {
        StateMessage(
            icon = Icons.Default.SearchOff, title = tr(R.string.r71_no_providers, "No providers for this choice"),
            message = tr(R.string.r71_no_providers_detail, "Turn a provider on, add a feed, or pick another language."),
            primary = tr(R.string.r71_story_providers, "Story providers") to onManage, testTag = "story_no_providers", suggestions = false,
        )
        return
    }
    StoryGrid(picked, query, prefs.language, onPlay)
}

@Composable
private fun LanguageRow(selected: String?, onPick: (String?) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilterPill(tr(R.string.r71_all_languages, "All languages"), selected == null, { onPick(null) }, testTag = "story_lang_all")
        AudioStoryCatalog.FILTER_LANGS.forEach { code ->
            FilterPill(languageName(code), selected == code, { onPick(code) }, testTag = "story_lang_$code")
        }
    }
}

@Composable
private fun ProviderRow(providers: List<StoryProvider>, selected: String?, onPick: (String) -> Unit) {
    if (providers.size < 2) return
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        providers.forEach { p -> ProviderChip(p, p.id == selected) { onPick(p.id) } }
    }
}

/** A provider's page of stories, the next page loading as the grid nears its end. */
@Composable
private fun StoryGrid(provider: StoryProvider, query: String, language: String?, onPlay: (AudioTrack, List<AudioTrack>) -> Unit) {
    val stories = remember(provider.id, language) { mutableStateListOf<Story>() }
    var page by remember(provider.id, language) { mutableIntStateOf(0) }
    var loading by remember(provider.id, language) { mutableStateOf(true) }
    var end by remember(provider.id, language) { mutableStateOf(false) }
    var settled by remember(provider.id, language) { mutableStateOf(query) }
    var opened by remember { mutableStateOf<Story?>(null) }
    LaunchedEffect(provider.id, language) {
        snapshotFlow { query }.debounce(SEARCH_DEBOUNCE_MS).distinctUntilChanged().collect { settled = it; page = 0 }
    }
    LaunchedEffect(provider.id, language, settled, page) {
        loading = true
        val got = AudioStoryRepository.page(provider, settled, page, language)
        if (page == 0) stories.clear()
        val fresh = got.filter { g -> stories.none { it.id == g.id } }
        stories.addAll(fresh)
        end = fresh.isEmpty()
        loading = false
    }
    val grid = rememberLazyGridState()
    val nearEnd by remember { derivedStateOf { grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 } }
    LaunchedEffect(nearEnd, stories.size, loading, end) {
        val idle = !loading && !end
        if (idle && stories.isNotEmpty() && nearEnd >= stories.size - 4) page++
    }
    when {
        stories.isEmpty() && loading -> SkeletonList(rows = 6, modifier = Modifier.padding(top = 8.dp))
        stories.isEmpty() -> StateMessage(
            icon = Icons.Default.SearchOff, title = tr(R.string.r71_no_stories, "No stories here"),
            message = tr(R.string.r71_no_stories_detail, "This provider had nothing for this search or language. Try another word or provider."),
            testTag = "story_empty", suggestions = false,
        )
        else -> LazyVerticalGrid(
            columns = GridCells.Adaptive(STORY_CELL.dp), state = grid, contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize().testTag("story_grid").semantics { contentDescription = "${stories.size} stories" },
        ) {
            itemsIndexed(stories, key = { _, s -> s.providerId + s.id }) { i, s -> StoryCard(s, i) { opened = s } }
            if (loading) item(span = { GridItemSpan(maxLineSpan) }) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    dev.asfakul.yumeiro.ui.components.YuLoader(size = 28.dp, color = LocalMtPalette.current.accent)
                }
            }
        }
    }
    opened?.let { s -> StorySheet(provider, s, onPlay, onDismiss = { opened = null }) }
}

private const val SEARCH_DEBOUNCE_MS = 450L
private const val STORY_CELL = 140
