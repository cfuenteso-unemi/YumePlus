/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package dev.asfakul.yumeiro.ui.screens.library

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import dev.asfakul.yumeiro.library.LocalTitleShelf
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.data.model.VideoItem
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.library.LocalDetails
import dev.asfakul.yumeiro.library.LocalLibrary
import dev.asfakul.yumeiro.ui.components.AppMessages
import dev.asfakul.yumeiro.ui.components.Icon
import dev.asfakul.yumeiro.ui.screens.online.PosterImage
import dev.asfakul.yumeiro.ui.theme.DarkBackground
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import dev.asfakul.yumeiro.ui.theme.yuRound
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A title id made safe for a file name (poster copies). */
private val UNSAFE_NAME = Regex("[^A-Za-z0-9_]")

/** Issue #91: a title with its folder's details.json / cover merged in, read off the main thread. */
@Composable
private fun rememberMerged(t: LocalLibrary.Title): LocalLibrary.Title {
    val merged by produceState(t, t) {
        value = withContext(Dispatchers.IO) { LocalLibrary.folderExtras(t.folder).let { (d, c) -> LocalLibrary.merged(t, d, c) } }
    }
    return merged
}

/** The poster to draw: the title's own, else its first episode's thumbnail. */
private fun posterOf(t: LocalLibrary.Title, eps: List<LocalLibrary.Episode>): String? = t.cover ?: eps.firstOrNull { !it.video.thumbnailUri.isNullOrBlank() }?.video?.thumbnailUri ?: eps.firstOrNull()?.video?.uri

/** Issue #91: "My titles" — the local library's titles as a poster grid, plus "New title". */
@Composable
fun LocalTitlesGrid(videos: List<VideoItem>, onOpen: (String) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { dev.asfakul.yumeiro.player.PlayerWarmup.start(context) } // r62 item 28a
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { LocalLibrary.init(context) } }
    val stored by LocalLibrary.titles.collectAsState()
    // r62 item 28: the same category tabs as saved titles (All, Favorites, Watching, ..., own categories; Edit).
    val videoDomain = dev.asfakul.yumeiro.library.LibraryCategories.Domain.VIDEO
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { dev.asfakul.yumeiro.library.LibraryCategories.Store.ensureLoaded(context, videoDomain) } }
    val cats by dev.asfakul.yumeiro.library.LibraryCategories.Store.state(videoDomain).collectAsState()
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    val sel = cats.tabFor(picked)
    val allTitles = remember(stored, videos) { LocalLibrary.withAuto(stored, videos) }
    val titles = remember(allTitles, videos, cats, sel) { LocalTitleShelf.inCategory(cats, allTitles, videos, sel) }
    val counts = remember(allTitles, videos, cats) { LocalTitleShelf.counts(cats, allTitles, videos) }
    var catEditing by remember { mutableStateOf(false) }
    var catPicking by remember { mutableStateOf<LocalLibrary.Title?>(null) }
    var creating by remember { mutableStateOf(false) }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(118.dp),
        modifier = modifier.fillMaxSize().testTag("local_titles_grid"),
        contentPadding = dev.asfakul.yumeiro.ui.components.dockPadding(PaddingValues(horizontal = 16.dp, vertical = 10.dp)),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "lt_intro", span = { GridItemSpan(maxLineSpan) }) {
            Text(
                tr(R.string.local_titles_intro, "Group your own videos into titles with a poster and episodes. Any folder in Movies/Yumeiro/Library shows up here by itself."),
                color = TextTertiary, fontSize = 12.sp, lineHeight = 17.sp,
            )
        }
        item(key = "lt_shelves", span = { GridItemSpan(maxLineSpan) }) {
            CategoryTabsRow(videoDomain, cats, counts, allTitles.size, sel, { picked = it }, { catEditing = true })
        }
        if (titles.isEmpty() && sel != null) item(key = "lt_shelf_empty", span = { GridItemSpan(maxLineSpan) }) { CategoryEmpty() }
        if (sel == null) item(key = "lt_new") { NewTitleCard { creating = true } }
        items(titles, key = { "lt_" + it.id }) { t -> LocalTitleCard(t, videos, onLongPress = { catPicking = t }) { onOpen(t.id) } }
    }
    if (catEditing) CategoryEditSheet(videoDomain) { catEditing = false }
    catPicking?.let { t -> LocalTitleCategorySheet(t, videos, cats) { catPicking = null } }
    if (creating) NameSheet(
        title = tr(R.string.new_title, "New title"), initial = "", tag = "local_title_name",
        onDismiss = { creating = false },
    ) { name -> val id = LocalLibrary.create(context, name); creating = false; onOpen(id) }
}

@Composable
private fun NewTitleCard(onClick: () -> Unit) {
    Column(
        Modifier.clip(yuRound(12)).clickable(role = Role.Button, onClick = onClick).testTag("local_title_new"),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(0.68f).clip(yuRound(12)).background(GlassFill), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Add, null, tint = LocalMtPalette.current.accent, modifier = Modifier.size(34.dp))
        }
        Text(tr(R.string.new_title, "New title"), color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun LocalTitleCard(t: LocalLibrary.Title, videos: List<VideoItem>, onLongPress: () -> Unit, onOpen: () -> Unit) {
    val eps = remember(t, videos) { LocalLibrary.episodes(t, videos) }
    val shown = rememberMerged(t)
    Column(Modifier.clip(yuRound(12)).combinedClickable(role = Role.Button, onLongClick = onLongPress, onClick = onOpen).testTag("local_title_card")) {
        Box(Modifier.fillMaxWidth().aspectRatio(0.68f).clip(yuRound(12)).background(GlassFill)) {
            PosterImage(posterOf(shown, eps), emptyMap(), Modifier.fillMaxSize(), fallbackIcon = Icons.Default.VideoLibrary)
        }
        Text(shown.name, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp))
        Text(episodesText(eps.size), color = TextTertiary, fontSize = 11.sp)
    }
}

/** r62 item 28: long-press on one of My titles sets its categories (Favorites = the title's heart). */
@Composable
private fun LocalTitleCategorySheet(t: LocalLibrary.Title, videos: List<VideoItem>, cats: dev.asfakul.yumeiro.library.LibraryCategories.Data, onDone: () -> Unit) {
    val context = LocalContext.current
    val videoDomain = dev.asfakul.yumeiro.library.LibraryCategories.Domain.VIDEO
    CategoryPickSheet(
        videoDomain, t.name, LocalTitleShelf.categoryIds(cats, t, LocalTitleShelf.lastWatched(t, videos)),
        onDismiss = onDone, onRemove = null, allowEmpty = true,
    ) { ids ->
        val (fav, kept) = LocalTitleShelf.pick(ids)
        if (fav != t.favorite) LocalLibrary.update(context, t.id, videos) { it.copy(favorite = fav) }
        dev.asfakul.yumeiro.library.LibraryCategories.Store.update(context, videoDomain) { it.assign(LocalTitleShelf.categoryKey(t), kept) }
    }
}

private fun episodesText(n: Int) = if (n == 1) tr(R.string.one_video, "1 video") else tr(R.string.n_videos, "%1\$s videos", n)

/** Issue #91: a local title's page — poster, details, episodes; Play / Continue, Find details, poster, rename, remove. */
@Composable
fun LocalTitleScreen(id: String, videos: List<VideoItem>, onBack: () -> Unit, onPlay: (VideoItem, List<VideoItem>) -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { dev.asfakul.yumeiro.player.PlayerWarmup.start(context) } // r62 item 28a
    val scope = rememberCoroutineScope()
    BackHandler(onBack = onBack)
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { LocalLibrary.init(context) } }
    val stored by LocalLibrary.titles.collectAsState()
    // An auto folder title gets a stored id the first time it is edited: follow it by folder.
    var currentId by rememberSaveable { mutableStateOf(id) }
    val all = remember(stored, videos) { LocalLibrary.withAuto(stored, videos) }
    val folderOfStart = remember { id.removePrefix("auto:").takeIf { id.startsWith("auto:") } }
    val title = all.firstOrNull { it.id == currentId } ?: folderOfStart?.let { f -> all.firstOrNull { it.folder == f } }
    LaunchedEffect(title?.id) { title?.id?.let { currentId = it } }
    if (title == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    val shown = rememberMerged(title)
    val eps = remember(title, videos) { LocalLibrary.episodes(title, videos) }
    // r62 item 28: the episodes hidden in this title, shown (to unhide) from the Hidden pill under Episodes.
    val hiddenEps = remember(title, videos) { LocalLibrary.hiddenEpisodes(title, videos) }
    var showHidden by rememberSaveable { mutableStateOf(false) }
    if (hiddenEps.isEmpty() && showHidden) showHidden = false
    val queue = remember(eps) { eps.map { it.video.copy(title = it.label) } }
    val positions = remember(eps, videos) { videos.associate { it.id to it.playbackPositionMs } }
    val resumeAt = eps.indexOfFirst { (positions[it.video.id] ?: 0L) > 0L }.takeIf { it >= 0 }
    var plotOpen by rememberSaveable { mutableStateOf(false) }
    var finding by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val p = LocalMtPalette.current
    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val saved = withContext(Dispatchers.IO) { saveCover(context, title.id, uri) }
            if (saved != null) LocalLibrary.update(context, title.id, videos) { it.copy(cover = saved) }
            else AppMessages.error(context, tr(R.string.couldnt_use_that_picture, "Couldn't use that picture"))
        }
    }

    LazyColumn(Modifier.fillMaxSize().testTag("local_title"), contentPadding = PaddingValues(bottom = 32.dp)) {
        item(key = "head") {
            Box(Modifier.fillMaxWidth().height(260.dp)) {
                PosterImage(shown.banner ?: posterOf(shown, eps), emptyMap(), Modifier.fillMaxSize(), fallbackIcon = Icons.Default.VideoLibrary)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(DarkBackground.copy(alpha = 0.35f), DarkBackground.copy(alpha = 0.6f), DarkBackground))))
                IconButton(onClick = onBack, modifier = Modifier.padding(4.dp).testTag("local_title_back")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, tr(R.string.back, "Back"), tint = TextPrimary)
                }
                // Q7 (issue #97): the title's own actions sit in a top-right menu, like an online title's My List menu.
                // r53 item 28: a favourite title shows under My titles → Favourites.
                IconButton(onClick = { LocalLibrary.update(context, title.id, videos) { it.copy(favorite = !it.favorite) } },
                    modifier = Modifier.align(Alignment.TopEnd).padding(top = 4.dp, end = 52.dp).testTag("local_title_fav")
                        .semantics { selected = title.favorite }) {
                    Icon(if (title.favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        if (title.favorite) tr(R.string.remove_from_favorites, "Remove from Favorites") else tr(R.string.add_to_favorites, "Add to Favorites"),
                        tint = if (title.favorite) p.accent else TextPrimary)
                }
                Box(Modifier.align(Alignment.TopEnd).padding(4.dp)) {
                    IconButton(onClick = { menu = true }, modifier = Modifier.testTag("local_title_menu")) {
                        Icon(Icons.Default.MoreVert, tr(R.string.more_options, "More options"), tint = TextPrimary)
                    }
                    dev.asfakul.yumeiro.ui.components.YuMenu(menu, onDismissRequest = { menu = false }) {
                        MenuAction(tr(R.string.find_details, "Find details"), Icons.Default.Search, "local_title_find") { menu = false; finding = true }
                        MenuAction(tr(R.string.poster, "Poster"), Icons.Default.Image, "local_title_cover") {
                            menu = false; coverPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }
                        MenuAction(tr(R.string.rename, "Rename"), Icons.Default.Edit, "local_title_rename") { menu = false; renaming = true }
                        if (!title.auto) MenuAction(tr(R.string.remove_title, "Remove title"), Icons.Default.Delete, "local_title_remove") { menu = false; confirmRemove = true }
                    }
                }
                Row(Modifier.align(Alignment.BottomStart).padding(horizontal = 16.dp), verticalAlignment = Alignment.Bottom) {
                    Box(Modifier.width(108.dp).aspectRatio(0.68f).clip(yuRound(12)).background(GlassFill)) {
                        PosterImage(posterOf(shown, eps), emptyMap(), Modifier.fillMaxSize().testTag("local_title_poster"), fallbackIcon = Icons.Default.VideoLibrary)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f).padding(bottom = 4.dp)) {
                        Text(shown.name, color = TextPrimary, fontSize = 21.sp, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("local_title_name_text"))
                        val facts = listOfNotNull(shown.year?.toString(), shown.status, episodesText(eps.size))
                        Text(facts.joinToString("  ·  "), color = TextSecondary, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
        }
        item(key = "about") {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (shown.genres.isNotEmpty()) Text(shown.genres.take(6).joinToString("  ·  "), color = TextTertiary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("local_title_genres"))
                shown.description?.let { d ->
                    Text(d, color = TextSecondary, fontSize = 13.sp, lineHeight = 19.sp, maxLines = if (plotOpen) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clip(yuRound(8)).clickable(role = Role.Button) { plotOpen = !plotOpen }.testTag("local_title_plot"))
                }
                if (eps.isNotEmpty()) {
                    val start = resumeAt ?: 0
                    Pill(
                        if (resumeAt != null) tr(R.string.continue_episode, "Continue · %1\$s", eps[start].label) else tr(R.string.play, "Play"),
                        Icons.Default.PlayArrow, "local_title_play", accent = true,
                    ) { onPlay(queue[start], queue) }
                }
            }
        }
        item(key = "eps_head") {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(tr(R.string.episodes, "Episodes"), color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (hiddenEps.isNotEmpty()) dev.asfakul.yumeiro.ui.components.FilterPill(
                    "${tr(R.string.hidden, "Hidden")} · ${hiddenEps.size}", showHidden, { showHidden = !showHidden }, testTag = "local_title_hidden",
                )
            }
        }
        if (showHidden) {
            items(hiddenEps, key = { "lh_" + it.video.uri }) { e ->
                Row(
                    Modifier.padding(horizontal = 12.dp, vertical = 4.dp).fillMaxWidth().clip(yuRound(14)).background(GlassFill).padding(10.dp)
                        .testTag("local_hidden_episode"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.width(96.dp).aspectRatio(16f / 9f).clip(yuRound(8))) {
                        PosterImage(e.video.thumbnailUri ?: e.video.uri, emptyMap(), Modifier.fillMaxSize(), fallbackIcon = Icons.Default.VideoLibrary)
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(e.label, color = TextSecondary, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    IconButton(onClick = { LocalLibrary.setHidden(context, title.id, e.video.uri, false, videos) }, modifier = Modifier.testTag("local_episode_unhide")) {
                        Icon(Icons.Default.Visibility, tr(R.string.unhide, "Unhide"), tint = p.accent)
                    }
                }
            }
        }
        if (eps.isEmpty()) item(key = "eps_empty") {
            Text(tr(R.string.local_title_empty, "No videos yet. Use \"Add to a title\" on a video or a download, or put videos in this title's folder."),
                color = TextTertiary, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp).testTag("local_title_empty"))
        }
        items(eps.indices.toList(), key = { "le_" + eps[it].video.uri }) { i ->
            val e = eps[i]
            val pos = positions[e.video.id] ?: 0L
            val linked = title.files.any { it.uri == e.video.uri }
            Row(
                Modifier.padding(horizontal = 12.dp, vertical = 4.dp).fillMaxWidth().clip(yuRound(14)).background(GlassFill)
                    .clickable(role = Role.Button) { onPlay(queue[i], queue) }.padding(10.dp).testTag("local_episode"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.width(96.dp).aspectRatio(16f / 9f).clip(yuRound(8))) {
                    PosterImage(e.video.thumbnailUri ?: e.video.uri, emptyMap(), Modifier.fillMaxSize(), fallbackIcon = Icons.Default.VideoLibrary)
                    if (pos > 0 && e.video.durationMs > 0) LinearProgressIndicator(
                        progress = { (pos.toFloat() / e.video.durationMs).coerceIn(0f, 1f) },
                        modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp), color = p.accent,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(e.label, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (e.label != e.video.title) Text(e.video.title, color = TextTertiary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                // r62 item 28: hide this video in the title (the file stays; Hidden under Episodes brings it back).
                IconButton(onClick = { LocalLibrary.setHidden(context, title.id, e.video.uri, true, videos) }, modifier = Modifier.testTag("local_episode_hide")) {
                    Icon(Icons.Default.VisibilityOff, tr(R.string.hide, "Hide"), tint = TextTertiary)
                }
                if (linked) IconButton(onClick = { LocalLibrary.unlink(context, title.id, e.video.uri) }, modifier = Modifier.testTag("local_episode_unlink")) {
                    Icon(Icons.Default.LinkOff, tr(R.string.remove_from_title, "Remove from this title (the file stays)"), tint = TextTertiary)
                }
            }
        }
    }
    if (finding) FindDetailsSheet(shown.name, onDismiss = { finding = false }) { m ->
        LocalLibrary.update(context, title.id, videos) { LocalDetails.apply(it, m) }
        finding = false
        AppMessages.success(context, tr(R.string.details_saved, "Details saved"))
    }
    if (renaming) NameSheet(tr(R.string.rename, "Rename"), shown.name, "local_title_rename_sheet", onDismiss = { renaming = false }) { n ->
        LocalLibrary.update(context, title.id, videos) { it.copy(name = n) }; renaming = false
    }
    if (confirmRemove) dev.asfakul.yumeiro.ui.components.YuSheet(onDismissRequest = { confirmRemove = false }, modifier = Modifier.testTag("local_title_remove_sheet")) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(tr(R.string.remove_title_q, "Remove \"%1\$s\"?", shown.name), style = dev.asfakul.yumeiro.ui.theme.SectionTitleStyle, color = p.textPrimary)
            Text(tr(R.string.remove_title_hint, "Only the title goes. Your video files stay where they are."), color = p.textTertiary, fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill(tr(R.string.cancel, "Cancel"), null, "local_title_remove_cancel") { confirmRemove = false }
                Pill(tr(R.string.remove_title, "Remove title"), Icons.Default.Delete, "local_title_remove_ok", accent = true) {
                    LocalLibrary.remove(context, title.id); confirmRemove = false; onBack()
                }
            }
        }
    }
}

/** Q7 (issue #97): one entry of the title's top-right menu. */
@Composable
private fun MenuAction(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, tag: String, onClick: () -> Unit) {
    dev.asfakul.yumeiro.ui.components.YuMenuItem(
        text = { Text(text) }, onClick = onClick, modifier = Modifier.testTag(tag),
        leadingIcon = { Icon(icon, null, modifier = Modifier.size(20.dp)) },
    )
}

/** Copies a picked picture into the app (the picker's permission ends with the app process). Off the main thread. */
private fun saveCover(context: android.content.Context, id: String, uri: android.net.Uri): String? = runCatching {
    val dir = java.io.File(context.filesDir, "local_covers").apply { mkdirs() }
    val out = java.io.File(dir, id.replace(UNSAFE_NAME, "_") + "_" + System.currentTimeMillis().toString(36) + ".img")
    context.contentResolver.openInputStream(uri)?.use { i -> out.outputStream().use { o -> i.copyTo(o) } } ?: return null
    dir.listFiles()?.filter { it.name.startsWith(out.name.substringBeforeLast('_')) && it != out }?.forEach { it.delete() }
    android.net.Uri.fromFile(out).toString()
}.getOrNull()

@Composable
private fun Pill(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector?, tag: String, accent: Boolean = false, onClick: () -> Unit) {
    val p = LocalMtPalette.current
    Row(
        Modifier.heightIn(min = 40.dp).clip(yuRound(20)).background(if (accent) p.accent else GlassFill)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp, vertical = 9.dp).testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val fg = if (accent) p.onAccent else TextPrimary
        icon?.let { Icon(it, null, tint = fg, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)) }
        Text(text, color = fg, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** One text field sheet (new title, rename). */
@Composable
internal fun NameSheet(title: String, initial: String, tag: String, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    val p = LocalMtPalette.current
    var text by rememberSaveable(tag) { mutableStateOf(initial) }
    fun submit() { text.trim().takeIf { it.isNotEmpty() }?.let(onDone) }
    dev.asfakul.yumeiro.ui.components.YuSheet(onDismissRequest = onDismiss, modifier = Modifier.testTag(tag)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = dev.asfakul.yumeiro.ui.theme.SectionTitleStyle, color = p.textPrimary)
            dev.asfakul.yumeiro.ui.screens.watch.WatchSearchField(
                query = text, onQuery = { text = it.take(120) }, hint = tr(R.string.title_name, "Title name"), tag = tag + "_field",
                modifier = Modifier.fillMaxWidth(), leadingIcon = Icons.Default.Edit, onDone = { submit() },
            )
            Pill(tr(R.string.save, "Save"), null, tag + "_save", accent = true) { submit() }
        }
    }
}

/** Issue #91: "Find details" — search AniList or MyAnimeList, pick the match. */
@Composable
private fun FindDetailsSheet(name: String, onDismiss: () -> Unit, onPick: (LocalDetails.Match) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val p = LocalMtPalette.current
    var query by rememberSaveable { mutableStateOf(name) }
    var source by rememberSaveable { mutableStateOf(LocalDetails.Source.ANILIST) }
    var busy by remember { mutableStateOf(false) }
    var hits by remember { mutableStateOf<List<LocalDetails.Match>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    fun run() {
        if (busy) return
        busy = true; error = null
        scope.launch {
            val r = runCatching { LocalDetails.search(context, source, query) }
            busy = false
            r.onSuccess { hits = it }.onFailure { e ->
                hits = null
                error = if (e is LocalDetails.NoAccess) tr(R.string.mal_sign_in_first, "MyAnimeList needs you to sign in first (Settings → Tracking).")
                else tr(R.string.couldnt_search_now, "Couldn't search right now. Check the connection and try again.")
            }
        }
    }
    dev.asfakul.yumeiro.ui.components.YuSheet(onDismissRequest = onDismiss, modifier = Modifier.testTag("local_find_sheet")) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(tr(R.string.find_details, "Find details"), style = dev.asfakul.yumeiro.ui.theme.SectionTitleStyle, color = p.textPrimary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(LocalDetails.Source.ANILIST to "AniList", LocalDetails.Source.MAL to "MyAnimeList").forEach { (s, label) ->
                    Pill(label, null, "local_find_src_${s.name.lowercase()}", accent = source == s) { if (source != s) { source = s; hits = null; error = null } }
                }
            }
            dev.asfakul.yumeiro.ui.screens.watch.WatchSearchField(
                query = query, onQuery = { query = it.take(80) }, hint = tr(R.string.title_name, "Title name"), tag = "local_find_field",
                modifier = Modifier.fillMaxWidth(), onDone = { run() },
            )
            Pill(tr(R.string.search, "Search"), Icons.Default.Search, "local_find_go", accent = true) { run() }
            if (busy) LinearProgressIndicator(color = p.accent, modifier = Modifier.fillMaxWidth())
            error?.let { Text(it, color = dev.asfakul.yumeiro.ui.theme.WarnTone, fontSize = 12.sp, modifier = Modifier.testTag("local_find_error")) }
            hits?.let { list ->
                if (list.isEmpty()) Text(tr(R.string.nothing_found, "Nothing found"), color = p.textTertiary, fontSize = 12.sp, modifier = Modifier.testTag("local_find_none"))
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 380.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(list, key = { "${it.source}_${it.id}" }) { m ->
                        Row(
                            Modifier.fillMaxWidth().clip(yuRound(12)).background(GlassFill).clickable(role = Role.Button) { onPick(m) }.padding(8.dp).testTag("local_find_hit"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.width(46.dp).aspectRatio(0.68f).clip(yuRound(6))) { PosterImage(m.cover, emptyMap(), Modifier.fillMaxSize()) }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(m.title, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(listOfNotNull(m.year?.toString(), m.episodes?.let { episodesText(it) }, m.status).joinToString(" · "), color = TextTertiary, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Issue #91: "Add to a title…" for one or more files (a device video, a download). Lists the titles and offers a new
 * one named [suggestedName]. Files are linked: nothing is moved or deleted (D36).
 */
@Composable
fun AddToTitleSheet(files: List<LocalLibrary.Linked>, suggestedName: String, videos: List<VideoItem> = LocalLibrary.deviceVideos.value, onDismiss: () -> Unit, onAdded: (String) -> Unit = {}) {
    val context = LocalContext.current
    val p = LocalMtPalette.current
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { LocalLibrary.init(context) } }
    val stored by LocalLibrary.titles.collectAsState()
    val titles = remember(stored, videos) { LocalLibrary.withAuto(stored, videos).sortedBy { it.name.lowercase() } }
    var naming by remember { mutableStateOf(false) }
    fun done(id: String, name: String) {
        AppMessages.success(context, tr(R.string.added_to_title, "Added to %1\$s", name))
        onAdded(id); onDismiss()
    }
    if (naming) {
        NameSheet(tr(R.string.new_title, "New title"), suggestedName, "local_add_new_name", onDismiss = { naming = false }) { n ->
            val id = LocalLibrary.create(context, n, files = files); naming = false; done(id, n)
        }
        return
    }
    dev.asfakul.yumeiro.ui.components.YuSheet(onDismissRequest = onDismiss, modifier = Modifier.testTag("local_add_sheet")) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(tr(R.string.add_to_a_title, "Add to a title"), style = dev.asfakul.yumeiro.ui.theme.SectionTitleStyle, color = p.textPrimary)
            Text(tr(R.string.add_to_title_hint, "The file stays where it is; the title only points to it."), color = p.textTertiary, fontSize = 12.sp)
            Pill(tr(R.string.new_title, "New title"), Icons.Default.Add, "local_add_new", accent = true) { naming = true }
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(titles, key = { "la_" + it.id }) { t ->
                    Row(
                        Modifier.fillMaxWidth().clip(yuRound(12)).background(GlassFill).clickable(role = Role.Button) {
                            LocalLibrary.link(context, t.id, files, videos); done(t.id, t.name)
                        }.padding(horizontal = 14.dp, vertical = 12.dp).testTag("local_add_pick"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Default.VideoLibrary, null, tint = p.textSecondary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(t.name, color = TextPrimary, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** Issue #91 (comment): Settings → Video → "Show device videos". */
@Composable
fun rememberShowDeviceVideos(): Boolean {
    val context = LocalContext.current
    remember(context) { dev.asfakul.yumeiro.player.PlayerSettings.init(context); true }
    return dev.asfakul.yumeiro.player.PlayerSettings.showDeviceVideos.collectAsState().value
}

/**
 * Q7 (issue #97, owner: "show my titles in Library, not only under Additional"): the person's own titles as a poster
 * row on the Library's Video tab, A–Z, with See all (the full grid and New title). Hidden while there are none.
 */
internal fun androidx.compose.foundation.lazy.LazyListScope.myTitlesSection(onOpen: (String) -> Unit, onSeeAll: () -> Unit) {
    item(key = "my_titles") {
        val context = LocalContext.current
        LaunchedEffect(Unit) { withContext(Dispatchers.IO) { LocalLibrary.init(context) } }
        val stored by LocalLibrary.titles.collectAsState()
        val videos by LocalLibrary.deviceVideos.collectAsState()
        val titles = remember(stored, videos) { LocalLibrary.withAuto(stored, videos).sortedBy { it.name.lowercase() } }
        if (titles.isEmpty()) return@item
        Column(Modifier.fillMaxWidth().testTag("lib_my_titles")) {
            LibrarySectionHeader(
                tr(R.string.my_titles, "My titles"), episodesCount(titles.size),
                action = tr(R.string.see_all, "See all"), onAction = onSeeAll, testTag = "lib_my_titles_all",
            )
            androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(top = 4.dp)) {
                items(titles, key = { "mt_" + it.id }) { t ->
                    val eps = remember(t, videos) { LocalLibrary.episodes(t, videos) }
                    val shown = rememberMerged(t)
                    Column(Modifier.width(112.dp).clip(yuRound(14)).clickable(role = Role.Button) { onOpen(t.id) }.testTag("lib_my_title_card")) {
                        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(yuRound(14)).background(GlassFill)) {
                            PosterImage(posterOf(shown, eps), emptyMap(), Modifier.fillMaxSize(), fallbackIcon = Icons.Default.VideoLibrary)
                        }
                        Text(shown.name, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 6.dp))
                        Text(episodesText(eps.size), color = TextTertiary, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

private fun episodesCount(n: Int) = tr(R.string.n_titles, "%1\$d titles", n)
