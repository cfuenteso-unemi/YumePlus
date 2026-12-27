/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.sites

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.online.telegram.td.TgBotSearch
import dev.asfakul.yumeiro.online.telegram.td.TgLibrary
import dev.asfakul.yumeiro.online.telegram.td.TgSession
import dev.asfakul.yumeiro.online.telegram.td.TgVideo
import dev.asfakul.yumeiro.ui.components.AddLinkSheet
import dev.asfakul.yumeiro.ui.components.GlassOutlinedButton
import dev.asfakul.yumeiro.ui.components.Icon
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.pageBackground
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** 22-Dec item 3: the signed-in account's bots, searched from Yumeiro. The real engine is [TgBotSearch]. */
@Composable
internal fun TelegramBotSearch(s: TgSession, library: TgLibrary, onBack: () -> Unit) {
    val context = LocalContext.current
    val engine = remember(s) { TgBotSearch(s.client) }
    // Loaded after the first frame (a prefs read), not during composition.
    androidx.compose.runtime.LaunchedEffect(s) { TgBotSearch.Bots.load(context) }
    val bots by TgBotSearch.Bots.list.collectAsState()
    val actions = remember(s) {
        BotActions(
            add = { TgBotSearch.Bots.add(context, it) },
            remove = { TgBotSearch.Bots.remove(context, it) },
            search = { b, q -> engine.search(b, q) },
            press = { h -> h.button?.let { engine.press(h.bot, it) }.orEmpty() },
            thumb = { id -> library.smallFile(id) },
            open = { v, bot, save -> if (save) TgPlay.download(context, s, v, "@$bot") else TgPlay.play(context, s, v, "@$bot") },
        )
    }
    TgBotSearchPage(bots, actions, onBack)
}

/** What the page does, passed in (the device test gives it the engine on a scripted TDLib). */
internal class BotActions(
    val add: (String) -> Boolean,
    val remove: (String) -> Unit,
    val search: suspend (List<String>, String) -> List<TgBotSearch.Hit>,
    val press: suspend (TgBotSearch.Hit) -> List<TgBotSearch.Hit>,
    val thumb: suspend (Int) -> String?,
    /** Plays a bot's video, or downloads it when the third argument is true. */
    val open: (TgVideo, String, Boolean) -> Unit,
)

/** The page's results and whether a search is running. */
private class BotResults(private val scope: kotlinx.coroutines.CoroutineScope) {
    val hits = mutableStateListOf<TgBotSearch.Hit>()
    var busy by mutableStateOf(false)
    var note by mutableStateOf<String?>(null)
    private var job: Job? = null

    fun run(replace: Boolean, work: suspend () -> List<TgBotSearch.Hit>) {
        job?.cancel()
        busy = true; note = null
        if (replace) hits.clear()
        job = scope.launch {
            // The bot engine polls the chat (delays of a second or more): it runs off the UI thread, not in its frame clock.
            runCatching { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { work() } }
                .onSuccess { found -> hits.addAll(found); if (hits.isEmpty()) note = BotWords.nothing() }
                .onFailure { if (it !is CancellationException) note = dev.asfakul.yumeiro.online.telegram.td.TgAuth.errorText(it) }
            busy = false
        }
    }
}

@Composable
internal fun TgBotSearchPage(bots: List<String>, actions: BotActions, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val results = remember { BotResults(scope) }
    var input by rememberSaveable { mutableStateOf("") }
    var adding by rememberSaveable { mutableStateOf(false) }
    fun submit(q: String) {
        when {
            q.isBlank() -> Unit
            bots.isEmpty() -> adding = true
            else -> results.run(replace = true) { actions.search(bots, q) }
        }
    }
    if (adding) BotAddSheet(actions.add) { adding = false }
    Column(Modifier.fillMaxSize().pageBackground().testTag("tg_bots_page")) {
        TgSearchHeader(
            title = tr(R.string.tg_bot_search, "Search with bots"),
            subtitle = if (bots.isEmpty()) tr(R.string.tg_bot_none, "Add a bot to search with it") else bots.joinToString(" · ") { "@$it" },
            searching = true, onSearching = { if (!it) onBack() },
            query = input, onQuery = { input = it }, placeholder = tr(R.string.tg_bot_query, "Movie or video name"),
            onBack = onBack, onSubmit = { submit(it) },
        )
        // The header hides its action buttons while it searches (this page always does), so "add" sits with the chips.
        BotChips(bots, actions.remove) { adding = true }
        BotResultGrid(results, actions)
    }
}

@Composable
private fun BotAddSheet(add: (String) -> Boolean, onDismiss: () -> Unit) = AddLinkSheet(
    title = tr(R.string.tg_bot_add_title, "Add a Telegram bot"),
    placeholder = "@MovieSearchBot",
    hint = tr(R.string.tg_bot_add_hint, "A bot that finds movies or videos: inline bots and file search bots both work."),
    tag = "tg_bot_add",
    onDismiss = onDismiss,
    showRetry = false,
    onAdd = { false },
    reasonOf = { typed -> if (add(typed)) null else tr(R.string.tg_bot_bad_name, "That isn't a bot name. Type @name or a t.me link.") },
)

@Composable
private fun BotChips(bots: List<String>, remove: (String) -> Unit, add: () -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().testTag("tg_bot_chips"),
    ) {
        item(key = "+add") {
            FilterChip(
                selected = false, onClick = add, label = { Text(tr(R.string.tg_bot_add_title, "Add a Telegram bot")) },
                leadingIcon = { Icon(Icons.Default.Add, null) },
                modifier = Modifier.testTag("tg_bot_add_open"),
            )
        }
        items(bots, key = { it }) { b ->
            FilterChip(
                selected = true, onClick = { remove(b) }, label = { Text(b.let { "@$it" }) },
                trailingIcon = { Icon(Icons.Default.Close, tr(R.string.tg_bot_remove, "Remove @%1\$s", b)) },
                modifier = Modifier.testTag("tg_bot_chip_$b"),
            )
        }
    }
}

@Composable
private fun BotResultGrid(results: BotResults, actions: BotActions) {
    val p = LocalMtPalette.current
    LazyVerticalGrid(
        columns = dev.asfakul.yumeiro.ui.components.AtLeastColumns(TG_TILE_MIN), modifier = Modifier.fillMaxSize().testTag("tg_bot_results"),
        contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 140.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        itemsIndexed(results.hits, key = { i, _ -> i }, span = { _, h -> GridItemSpan(if (h.video != null) 1 else maxLineSpan) }) { i, h ->
            BotHitRow(i, h, results.busy, actions) { results.run(replace = false) { actions.press(h) } }
        }
        if (results.busy) items(dev.asfakul.yumeiro.ui.components.skeletonCells(results.hits.isNotEmpty()), key = { "sk_$it" }, contentType = { "skeleton" }) {
            dev.asfakul.yumeiro.ui.components.CoverSkeleton(aspect = 16f / 9f)
        }
        val line = results.note ?: BotWords.hint().takeIf { !results.busy && results.hits.isEmpty() }
        line?.let { n -> item("note", span = { GridItemSpan(maxLineSpan) }) {
            Text(n, color = p.textSecondary, fontSize = 13.sp, modifier = Modifier.padding(16.dp).testTag(if (results.note != null) "tg_bot_note" else "tg_bot_hint"))
        } }
    }
}

/** One result: a video tile (plays), a bot button (pressed for the user) or the bot's text. */
@Composable
private fun BotHitRow(i: Int, h: TgBotSearch.Hit, busy: Boolean, actions: BotActions, onPress: () -> Unit) {
    val p = LocalMtPalette.current
    val v = h.video
    when {
        v != null -> TgVideoTile(
            v, title = h.title, thumb = { if (v.thumbFileId != 0) actions.thumb(v.thumbFileId) else null }, progress = 0f,
            onPlay = { actions.open(v, h.bot, false) }, onDownload = { actions.open(v, h.bot, true) }, modifier = Modifier.testTag("tg_bot_video_$i"),
        )
        h.button != null -> GlassOutlinedButton(
            onClick = onPress, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("tg_bot_button_$i"),
        ) { Text(h.title, maxLines = 2) }
        else -> Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag("tg_bot_text_$i")) {
            Text(h.title, color = p.textPrimary, fontSize = 14.sp)
            if (h.detail.isNotBlank()) Text(h.detail, color = p.textSecondary, fontSize = 12.sp, maxLines = 3)
        }
    }
}

internal object BotWords {
    fun nothing() = tr(R.string.tg_bot_nothing, "The bots found nothing for that.")
    fun hint() = tr(R.string.tg_bot_hint, "Type a name and press search. Every bot you added is asked; videos play here, and the bot's buttons (quality, next page) work too.")
}
