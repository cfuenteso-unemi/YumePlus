/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.library

import dev.asfakul.yumeiro.ui.components.tabSwipe
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.sources.manga.MangaItem
import dev.asfakul.yumeiro.sources.manga.MangaLibrary
import dev.asfakul.yumeiro.sources.novel.NovelItem
import dev.asfakul.yumeiro.sources.novel.NovelLibrary
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.OnAccent
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import dev.asfakul.yumeiro.ui.theme.yuRound

/*
 * r31 §8 (group F2): Reading = Manga + Novels tabs. One switch on top (the same tab look as Extensions), the
 * pick is kept; each tab is a shelf: Continue reading, then the saved covers, with Browse and Add sources.
 */

/** The Reading page's two tabs; [tag] is used in test tags. */
enum class ReadingTab(val tag: String) {
    MANGA("manga"), NOVELS("novels");

    companion object {
        fun from(tag: String?): ReadingTab = entries.firstOrNull { it.tag == tag } ?: MANGA
    }
}

@Composable
private fun ReadingTabs(tab: ReadingTab, onPick: (ReadingTab) -> Unit) {
    // r33 item 28: the one sliding-pill tab style.
    dev.asfakul.yumeiro.ui.components.SegmentedTabs(
        labels = ReadingTab.entries.map { if (it == ReadingTab.MANGA) tr(R.string.manga, "Manga") else tr(R.string.novels, "Novels") },
        selected = tab.ordinal, onSelect = { onPick((ReadingTab.entries.getOrNull(it) ?: ReadingTab.MANGA)) }, tagFor = { "reading_tab_${(ReadingTab.entries.getOrNull(it) ?: ReadingTab.MANGA).tag}" },
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp), containerTag = "reading_tabs",
    )
}

/** The Reading page body under its top bar: the tabs, then the Manga or the Novels shelf. */
@Composable
fun ReadingPage(
    onOpenManga: (MangaItem) -> Unit, onOpenMangaSources: () -> Unit, onResumeManga: ((MangaLibrary.Entry) -> Unit)?,
    onOpenNovel: (NovelItem) -> Unit, onOpenNovelSources: () -> Unit, onResumeNovel: ((NovelLibrary.Entry) -> Unit)?,
    modifier: Modifier = Modifier,
    fixedTab: ReadingTab? = null,
    onTabActive: (ReadingTab) -> Unit = {},
) {
    // r31c item 14: Reading opens on Manga every time; Novels shows only while it is picked (not stored).
    val profile by dev.asfakul.yumeiro.profiles.Profiles.currentFlow.collectAsState()
    var chosenTab by rememberSaveable(profile) { mutableStateOf(ReadingTab.MANGA) }
    val tab = fixedTab ?: chosenTab
    androidx.compose.runtime.LaunchedEffect(tab, profile) { onTabActive(tab) }
    // r36 B3 (#62-3): Continuing / History sits behind the clock icon at the top right; Back closes it.
    var history by rememberSaveable { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = history) { history = false }
    // Issue #79: saved manga / novels without a kept title page get it now (online, once per run).
    val ctx = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.runtime.LaunchedEffect(Unit) { dev.asfakul.yumeiro.sources.reading.ReadingBackfill.runOnce(ctx) }
    Column(modifier.fillMaxSize().testTag("reading_page")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                if (fixedTab == null) ReadingTabs(tab) { chosenTab = it }
            }
            // r36 B12: the same layout sheet as the Library's Video tab (hidden while History is open).
            androidx.compose.animation.AnimatedVisibility(!history) { ShelfLayoutButton(ShelfLayout.Page.READING) }
            val on = history
            androidx.compose.material3.IconButton(
                onClick = { history = !history },
                modifier = Modifier.padding(end = 8.dp).semantics { selected = on }.testTag("reading_history_open"),
            ) {
                dev.asfakul.yumeiro.ui.components.Icon(
                    androidx.compose.material.icons.Icons.Default.History, tr(R.string.history, "History"),
                    tint = if (on) SpotifyGreen else TextPrimary,
                )
            }
        }
        val swipe = if (fixedTab == null) {
            Modifier.tabSwipe(tab.ordinal, ReadingTab.entries.size, { chosenTab = (ReadingTab.entries.getOrNull(it) ?: ReadingTab.MANGA) })
        } else Modifier
        dev.asfakul.yumeiro.ui.components.TabSwap(history to tab, { (if (it.first) 2 else 0) + it.second.ordinal }, Modifier.fillMaxSize().then(swipe), label = "reading_tab_swap") { (h, t) ->
            when {
                h && t == ReadingTab.MANGA -> MangaHistoryList(onOpenTitle = onOpenManga, onResume = onResumeManga)
                h -> NovelHistoryList(onOpenNovel = onOpenNovel, onResume = onResumeNovel)
                t == ReadingTab.MANGA -> dev.asfakul.yumeiro.fork.PullToUpdate(novels = false) { ReadingLibraryContent(onOpenTitle = onOpenManga, onOpenSources = onOpenMangaSources, onResume = onResumeManga) }
                else -> dev.asfakul.yumeiro.fork.PullToUpdate(novels = true) { NovelShelfContent(onOpenNovel = onOpenNovel, onOpenSources = onOpenNovelSources, onResume = onResumeNovel) }
            }
        }
    }
}

/** Novels tab: the same shelf as Manga, for saved novels and the ones being read. */
@Composable
fun NovelShelfContent(onOpenNovel: (NovelItem) -> Unit, onOpenSources: () -> Unit, onResume: ((NovelLibrary.Entry) -> Unit)?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val coverRepairScope = androidx.compose.runtime.rememberCoroutineScope()
    LaunchedEffect(Unit) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { NovelLibrary.ensureLoaded(context) } }
    val library by NovelLibrary.entries.collectAsState()
    // r39 item 37: novels with saved chapters stand here too, like any saved novel.
    val dlGen by dev.asfakul.yumeiro.sources.novel.NovelOffline.changes.collectAsState()
    val dl by androidx.compose.runtime.produceState(emptyList<dev.asfakul.yumeiro.sources.novel.NovelOffline.Book>(), dlGen) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { dev.asfakul.yumeiro.sources.novel.NovelOffline.books(context) }
    }
    val savedAll = androidx.compose.runtime.produceState<List<NovelLibrary.Entry>?>(null, library, dl) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            LibraryShelves.novelUnified(library.values, dl).sortedBy { it.name.lowercase() }
        }
    }.value ?: return
    val downloadedTitles = remember(dl) { dl.mapTo(hashSetOf()) { it.pluginId to it.path } }
    fun item(e: NovelLibrary.Entry) = NovelItem(e.pluginId, e.name, e.path, e.cover)
    // r37 item 7: novel categories are independent from Manga.
    val cats = readingCategories(dev.asfakul.yumeiro.library.LibraryCategories.Domain.NOVEL)
    val categoryProfile by dev.asfakul.yumeiro.profiles.Profiles.currentFlow.collectAsState()
    var catPick by rememberSaveable(categoryProfile) { mutableStateOf<String?>(null) }
    val catSel = validCategory(cats, catPick)
    androidx.compose.runtime.LaunchedEffect(cats, catPick) {
        if (catPick != null && catSel != catPick) catPick = null
    }
    var catEditing by remember { mutableStateOf(false) }
    var catFor by remember { mutableStateOf<NovelLibrary.Entry?>(null) }
    val saved = remember(savedAll, cats, catSel) { dev.asfakul.yumeiro.library.LibraryCategories.readingIn(cats, savedAll, ::novelCategoryKey, catSel) }
    val tools = dev.asfakul.yumeiro.fork.rememberShelfTools("novel")
    val data = dev.asfakul.yumeiro.fork.rememberShelfData()
    val listed = rememberReadingList(tools, saved, savedAll) { e ->
        val news = data.news[e.pluginId + "|" + e.path].orEmpty()
        val seen = data.novelSeen[e.key]
        val total = seen?.optJSONArray("paths")?.length() ?: 0
        dev.asfakul.yumeiro.fork.ShelfRow(
            title = e.name, lastRead = e.readAt, latest = seen?.optLong("latest") ?: 0L,
            fetchedAt = news.maxOfOrNull { it.at } ?: 0L, addedAt = e.addedAt,
            checked = seen?.optLong("at") ?: 0L, total = total,
            remaining = (total - e.readChapters.size).coerceAtLeast(0),
            started = e.chapterPath != null, hasNew = news.any { it.chapterUrl !in e.readChapters },
            downloaded = (e.pluginId to e.path) in downloadedTitles,
        )
    }
    if (catEditing) CategoryEditSheet(dev.asfakul.yumeiro.library.LibraryCategories.Domain.NOVEL) { catEditing = false }
    catFor?.let { e ->
        CategoryPickSheet(
            dev.asfakul.yumeiro.library.LibraryCategories.Domain.NOVEL, e.name, cats.of(novelCategoryKey(e)), onDismiss = { catFor = null },
            onRemove = {
                NovelLibrary.setSaved(context, item(e), false)
                dev.asfakul.yumeiro.library.LibraryCategories.Store.update(context, dev.asfakul.yumeiro.library.LibraryCategories.Domain.NOVEL) { it.assign(novelCategoryKey(e), emptySet()) }
            },
        ) { picked -> dev.asfakul.yumeiro.library.LibraryCategories.Store.update(context, dev.asfakul.yumeiro.library.LibraryCategories.Domain.NOVEL) { it.assign(novelCategoryKey(e), picked.toSet()) } }
    }
    val spec = rememberShelfLayout(ShelfLayout.Page.READING)
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.fillMaxSize()) {
    val available = maxWidth - 32.dp
    LazyColumn(
        Modifier.fillMaxSize().categorySwipe(cats, catSel, tools.query.isBlank()) { catPick = it }.testTag("reading_novels"), state = dev.asfakul.yumeiro.ui.components.ScrollMemory.list("reading_novels"),
        contentPadding = dev.asfakul.yumeiro.ui.components.dockPadding(PaddingValues(16.dp, 8.dp, 16.dp, 140.dp)), verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // r31c item 14: no "Your shelf · Browse" card; the page is the shelf itself.
        if (savedAll.isNotEmpty()) readingCategoryTabs(dev.asfakul.yumeiro.library.LibraryCategories.Domain.NOVEL, cats, savedAll, ::novelCategoryKey, catSel, { catPick = it }, { catEditing = true })
        if (savedAll.isNotEmpty() && saved.isEmpty()) item("lib_cat_empty") { CategoryEmpty() }
        else if (saved.isEmpty()) {
            item("sv_empty") {
                Column(Modifier.fillMaxWidth().clip(yuRound(20)).background(GlassFill).padding(18.dp).testTag("reading_novels_empty")) {
                    Text(tr(R.string.nothing_on_your_shelf_yet, "Nothing on your shelf yet"), color = TextPrimary, fontWeight = FontWeight.Bold)
                    Text(tr(R.string.tap_the_bookmark_on_a_novel, "Tap the bookmark on a novel to keep it here."), color = TextSecondary, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                    Spacer(Modifier.height(12.dp))
                    Text(
                        tr(R.string.open_novel_sources, "Open novel sources"), color = OnAccent, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                        modifier = Modifier.clip(yuRound(20)).background(SpotifyGreen).clickable(role = Role.Button, onClick = onOpenSources)
                            .padding(horizontal = 16.dp, vertical = 8.dp).testTag("reading_novels_sources"),
                    )
                }
            }
        }
        if (savedAll.isNotEmpty()) item("fork_tools") {
            dev.asfakul.yumeiro.fork.ShelfToolsBar(tools, listed.size, listOf(dev.asfakul.yumeiro.fork.ShelfSort.TITLE, dev.asfakul.yumeiro.fork.ShelfSort.TOTAL, dev.asfakul.yumeiro.fork.ShelfSort.LAST_READ, dev.asfakul.yumeiro.fork.ShelfSort.CHECKED, dev.asfakul.yumeiro.fork.ShelfSort.REMAINING, dev.asfakul.yumeiro.fork.ShelfSort.LATEST, dev.asfakul.yumeiro.fork.ShelfSort.FETCH_DATE, dev.asfakul.yumeiro.fork.ShelfSort.DATE_ADDED, dev.asfakul.yumeiro.fork.ShelfSort.RANDOM),
                onRandom = { saved.randomOrNull()?.let { e -> onOpenNovel(item(e)) } },
                onEditCategories = { catEditing = true },
            ) {
                dev.asfakul.yumeiro.fork.NovelUpdateWorker.runNow(context)
                android.widget.Toast.makeText(context, "Buscando capítulos…", android.widget.Toast.LENGTH_SHORT).show()
            }
        }
        if (saved.isNotEmpty() || tools.query.isNotBlank()) readingSections(listed, spec, available, "nsv", { it.key }, { it.chapterPath != null }) { e, w ->
            ShelfCard(e.name, e.chapterName, spec.card, "reading_novel_cover", width = w, onLongClick = { catFor = e }, onClick = { onOpenNovel(item(e)) }) {
                dev.asfakul.yumeiro.ui.screens.online.PosterImage(
                    e.cover, dev.asfakul.yumeiro.sources.novel.NovelImageHeaders.of(e.pluginId), Modifier.fillMaxSize(), fallbackIcon = Icons.AutoMirrored.Filled.MenuBook,
                    onLoadError = {
                        coverRepairScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                            dev.asfakul.yumeiro.fork.LibraryHealer.repairFailedNovelCover(context, e.pluginId, e.path, e.cover)
                        }
                    },
                )
            }
        }
    }
    }
}

/** The Novels shelf when nothing is saved: a hint and the way to novel sources. */
@Composable
private fun NovelShelfEmpty(onOpenSources: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(yuRound(20)).background(GlassFill).padding(18.dp).testTag("reading_novels_empty")) {
        Text(tr(R.string.nothing_on_your_shelf_yet, "Nothing on your shelf yet"), color = TextPrimary, fontWeight = FontWeight.Bold)
        Text(tr(R.string.tap_the_bookmark_on_a_novel, "Tap the bookmark on a novel to keep it here."), color = TextSecondary, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
        Spacer(Modifier.height(12.dp))
        Text(
            tr(R.string.open_novel_sources, "Open novel sources"), color = OnAccent, fontWeight = FontWeight.Bold, fontSize = 13.sp,
            modifier = Modifier.clip(yuRound(20)).background(SpotifyGreen).clickable(role = Role.Button, onClick = onOpenSources)
                .padding(horizontal = 16.dp, vertical = 8.dp).testTag("reading_novels_sources"),
        )
    }
}
