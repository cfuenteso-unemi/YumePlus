/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.online.OnlineBookmarks
import dev.asfakul.yumeiro.online.download.OnlineDownloads
import dev.asfakul.yumeiro.sources.manga.MangaLibrary
import dev.asfakul.yumeiro.sources.novel.NovelLibrary
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import dev.asfakul.yumeiro.ui.theme.yuRound

/*
 * r31 §8 (group F1): the Library looks like a library. Saved shows and saved books stand as covers on a shelf
 * (a thin accent plank under them), each shelf with its count and "See all". Nothing saved, no shelf.
 */

/** What goes on the shelves, in order. Pure, so it is unit-tested. */
internal object LibraryShelves {
    const val MAX = 12

    enum class Kind { MANGA, NOVEL }

    /** One saved book (manga or novel) on the Reading shelf. */
    @Immutable
    data class Book(val kind: Kind, val owner: String, val url: String, val title: String, val cover: String?, val note: String?, val at: Long) {
        val key get() = kind.name + "|" + owner + "|" + url
    }

    /** My List shelf: listed or favourite titles, newest first. */
    fun myList(bookmarks: List<OnlineBookmarks.Bookmark>): List<OnlineBookmarks.Bookmark> =
        bookmarks.filter { it.listed || it.favorite }.sortedByDescending { it.addedAt }.take(MAX)

    /** r37 item 7: every saved title the category tabs show (a status, Favorite or an own category), newest first. */
    fun saved(bookmarks: List<OnlineBookmarks.Bookmark>, d: dev.asfakul.yumeiro.library.LibraryCategories.Data): List<OnlineBookmarks.Bookmark> =
        bookmarks.filter { it.listed || it.favorite || d.of(it.key).isNotEmpty() }.sortedByDescending { it.addedAt }

    /**
     * r39 item 37: one Library list. Saved titles and downloaded titles together (a downloaded title that is not saved
     * joins as a plain entry, newest download first among the rest); no separate Downloaded shelf. Pure.
     */
    fun unified(saved: List<OnlineBookmarks.Bookmark>, downloaded: List<Downloaded>): List<OnlineBookmarks.Bookmark> {
        val have = saved.mapTo(HashSet()) { it.key }
        val extra = downloaded.filter { it.key !in have }.map { d ->
            OnlineBookmarks.Bookmark(d.api, d.titleUrl, d.title, d.posterUrl, d.posterHeaders, null, OnlineBookmarks.Status.NONE, d.at)
        }
        return (saved + extra).sortedByDescending { it.addedAt }
    }

    /**
     * r39 item 37: the Reading library's manga. Saved titles plus every title with saved chapters (one entry per title,
     * an existing reading entry kept so progress shows), like online content. Pure.
     */
    fun mangaUnified(entries: List<MangaLibrary.Entry>, downloaded: List<dev.asfakul.yumeiro.sources.manga.MangaOffline.Saved>): List<MangaLibrary.Entry> {
        val byKey = entries.associateBy { it.providerId + "|" + it.url }
        val dl = downloaded.groupBy { it.providerId + "|" + it.mangaUrl }
        val extra = dl.filterKeys { byKey[it]?.saved != true }.map { (k, g) ->
            byKey[k] ?: MangaLibrary.Entry(g[0].providerId, g[0].mangaUrl, g[0].mangaTitle)
        }
        return entries.filter { it.saved } + extra
    }

    /** r39 item 37: the Reading library's novels, saved plus downloaded (see [mangaUnified]). Pure. */
    fun novelUnified(entries: Collection<NovelLibrary.Entry>, books: List<dev.asfakul.yumeiro.sources.novel.NovelOffline.Book>): List<NovelLibrary.Entry> {
        val byKey = entries.associateBy { it.pluginId + "|" + it.path }
        val extra = books.filter { byKey[it.pluginId + "|" + it.path]?.saved != true }.map { b ->
            byKey[b.pluginId + "|" + b.path] ?: NovelLibrary.Entry(b.pluginId, b.path, b.name, b.cover)
        }
        return entries.filter { it.saved } + extra
    }

    /** Reading shelf: saved manga and saved novels together, the one touched last first. */
    fun reading(manga: List<MangaLibrary.Entry>, novels: Collection<NovelLibrary.Entry>): List<Book> =
        (manga.filter { it.saved }.map { Book(Kind.MANGA, it.providerId, it.url, it.title, it.cover, it.lastChapterName, it.updatedAt) } +
            novels.filter { it.saved }.map { Book(Kind.NOVEL, it.pluginId, it.path, it.name, it.cover, it.chapterName, maxOf(it.readAt, it.addedAt)) })
            .sortedByDescending { it.at }.take(MAX)

    /**
     * #62: one downloaded title on the Downloaded shelf (its finished episodes grouped). Vault (private) items are
     * never passed in: the caller reads [dev.asfakul.yumeiro.online.download.PrivateDownloads.visibleState].
     */
    @Immutable
    data class Downloaded(
        val api: String, val titleUrl: String, val title: String, val posterUrl: String?, val posterHeaders: Map<String, String>,
        val episodes: Int, val at: Long,
    ) { val key get() = "$api|$titleUrl" }

    /** Downloaded shelf: finished episode / movie downloads grouped per title, newest first (pure; unit-tested). */
    fun downloaded(items: List<OnlineDownloads.Item>): List<Downloaded> = downloadedAll(items).take(MAX)

    fun downloadedAll(items: List<OnlineDownloads.Item>): List<Downloaded> =
        items.asSequence()
            .filter { !it.hidden && it.status == OnlineDownloads.Status.DONE && (it.kind == OnlineDownloads.Kind.EPISODE || it.kind == OnlineDownloads.Kind.LINK) && it.api.isNotBlank() && it.titleUrl.isNotBlank() }
            .groupBy { it.api + "|" + it.titleUrl }.values
            .map { g ->
                val poster = g.firstOrNull { !it.posterUrl.isNullOrBlank() }
                val named = g.firstOrNull { it.kind == OnlineDownloads.Kind.EPISODE } ?: g[0]
                Downloaded(g[0].api, g[0].titleUrl, named.title.ifBlank { named.folder }, poster?.posterUrl, poster?.posterHeaders.orEmpty(),
                    g.size, g.maxOf { maxOf(it.finishedAt, it.createdAt) })
            }
            .sortedByDescending { it.at }

    /** How many are saved in all (the shelf shows at most [MAX]). */
    fun readingCount(manga: List<MangaLibrary.Entry>, novels: Collection<NovelLibrary.Entry>): Int = manga.count { it.saved } + novels.count { it.saved }
}

/** A shelf: header (kanji · label, title, See all), the covers in a row and the plank under them. */
@Composable
internal fun LibraryShelf(
    title: String, count: Int, tag: String, onSeeAll: (() -> Unit)?,
    gap: androidx.compose.ui.unit.Dp = 12.dp,
    /** r41 item 55: false for a shelf right under its category tabs (the tab already names it and counts it). */
    header: Boolean = true,
    content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit,
) {
    val p = LocalMtPalette.current
    Column(Modifier.fillMaxWidth().testTag(tag)) {
        if (header) ShelfHeader(title, count, tag, onSeeAll)
        Box(Modifier.fillMaxWidth()) {
            // The plank: a soft accent board the covers stand on, with a shadow line under it.
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(12.dp).offset(y = 2.dp)
                    .shadow(6.dp, yuRound(6), clip = false)
                    .clip(yuRound(6))
                    .background(Brush.verticalGradient(listOf(p.accent.copy(alpha = 0.34f), p.accent.copy(alpha = 0.12f))))
                    .testTag(tag + "_plank"),
            )
            LazyRow(
                Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(gap),
                contentPadding = PaddingValues(horizontal = 6.dp), content = content,
            )
        }
    }
}

@Composable
private fun ShelfHeader(title: String, count: Int, tag: String, onSeeAll: (() -> Unit)?) {
    dev.asfakul.yumeiro.ui.components.YuSection(
        kana = "棚", label = tr(R.string.lib_shelf_count, "%1\$s saved", count), title = title,
        top = 6.dp, action = if (onSeeAll != null) tr(R.string.see_all, "See all") else null, onAction = onSeeAll, actionTag = tag + "_all",
    )
}

/**
 * r36 B6/B12: one titled section in the chosen layout. Horizontal: a shelf of posters sized so [ShelfLayout.Spec.columns]
 * fit (plus a peek). Vertical: the header, then a grid with that many posters per row.
 */
internal fun <T> androidx.compose.foundation.lazy.LazyListScope.shelfSection(
    title: String, count: Int, tag: String, onSeeAll: (() -> Unit)?, list: List<T>, spec: ShelfLayout.Spec,
    available: androidx.compose.ui.unit.Dp, key: (T) -> String,
    header: Boolean = true,
    card: @Composable (item: T, width: androidx.compose.ui.unit.Dp?) -> Unit,
) {
    if (list.isEmpty()) return
    val cols = ShelfLayout.effectiveColumns(spec.columns, available)
    val gap = shelfGap(spec.card)
    if (spec.scroll == ShelfLayout.Scroll.HORIZONTAL) item(key = tag, contentType = "shelf_section") {
        val w = ShelfLayout.shelfPosterWidth(available - 12.dp, cols, gap)
        LibraryShelf(title, count, tag, onSeeAll, gap, header) {
            items(list, key = { "$tag:" + key(it) }, contentType = { "shelf_card" }) { e -> card(e, w) }
        }
    } else {
        // r41 item 55: without a header there is no header item at all (an empty item still took the list's spacing,
        // 32 dp between the tabs and the posters); the section tag moves to the first row.
        if (header) item(key = tag, contentType = "shelf_header") { Box(Modifier.testTag(tag)) { ShelfHeader(title, count, tag, onSeeAll) } }
        shelfGrid(list, cols, gap, "$tag:", key, firstRowTag = if (header) null else tag) { e -> card(e, null) }
    }
}

/** One cover on a shelf or in a grid: the cover, the title and a small note (chapter, status). */
@Composable
internal fun ShelfBook(title: String, note: String?, tag: String, onClick: () -> Unit, card: ShelfLayout.Card = ShelfLayout.Card.STANDARD, width: androidx.compose.ui.unit.Dp? = 104.dp, cover: @Composable () -> Unit) {
    ShelfCard(title, note, card, tag, width = width, onClick = onClick, cover = cover)
}

/**
 * The Library shelves as list items. r37 items 5 / 7: only Downloaded here; the saved titles show under the category
 * tabs ([videoCategorySection]) and manga / novels stay on Reading.
 */
internal fun androidx.compose.foundation.lazy.LazyListScope.libraryShelves(
    downloaded: List<LibraryShelves.Downloaded> = emptyList(), downloadedCount: Int = 0,
    onOpenDownloaded: (LibraryShelves.Downloaded) -> Unit = {}, onSeeDownloads: () -> Unit = {},
    spec: ShelfLayout.Spec = ShelfLayout.defaults(ShelfLayout.Page.LIBRARY), available: androidx.compose.ui.unit.Dp = 360.dp,
) {
    // #62: downloads live in the Library too; a tap opens the title's offline page.
    shelfSection(tr(R.string.lib_shelf_downloaded, "Downloaded"), downloadedCount, "lib_shelf_downloaded", onSeeDownloads, downloaded, spec, available, { it.key }) { d, w ->
        val ctx = androidx.compose.ui.platform.LocalContext.current
        val poster = androidx.compose.runtime.produceState(d.posterUrl, d.key) {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                dev.asfakul.yumeiro.online.download.OfflineMeta.imageOrUrl(ctx, d.api, d.titleUrl, d.posterUrl)
            }
        }.value
        ShelfBook(d.title, tr(R.string.lib_downloaded_eps, "%1\$s downloaded", d.episodes), "lib_shelf_dl", { onOpenDownloaded(d) }, spec.card, w) {
            dev.asfakul.yumeiro.ui.screens.online.PosterImage(poster, d.posterHeaders, Modifier.fillMaxSize())
        }
    }
}

/**
 * r37 item 7: the Library's saved titles under category tabs (All, Favorites, Watching, ... and the person's own).
 * A tap opens the title, a long-press sets its categories.
 */
internal fun androidx.compose.foundation.lazy.LazyListScope.videoCategorySection(
    data: dev.asfakul.yumeiro.library.LibraryCategories.Data, saved: List<OnlineBookmarks.Bookmark>, selected: String?,
    onSelect: (String?) -> Unit, onEdit: () -> Unit, onOpenTitle: (OnlineBookmarks.Bookmark) -> Unit,
    onSetCategories: (OnlineBookmarks.Bookmark) -> Unit,
    spec: ShelfLayout.Spec, available: androidx.compose.ui.unit.Dp,
    /** r39 item 37: downloaded episodes per title key; those titles carry a download mark and open offline too. */
    downloadedBy: Map<String, Int> = emptyMap(),
    pending: Map<String, Int> = emptyMap(),
) {
    if (saved.isEmpty()) return
    val cats = dev.asfakul.yumeiro.library.LibraryCategories
    val counts = HashMap<String, Int>()
    saved.forEach { b -> cats.videoIds(data, b).forEach { counts[it] = (counts[it] ?: 0) + 1 } }
    val sel = data.tabFor(selected) // r44 #85: a removed tab (or a removed All) falls back to one still shown
    val list = cats.videoIn(data, saved, sel)
    item(key = "lib_cat_tabs") {
        CategoryTabsRow(dev.asfakul.yumeiro.library.LibraryCategories.Domain.VIDEO, data, counts, saved.size, sel, onSelect, onEdit)
    }
    val title = sel?.let { id -> data.categories.firstOrNull { it.id == id } }?.let { categoryLabel(dev.asfakul.yumeiro.library.LibraryCategories.Domain.VIDEO, it) } ?: tr(R.string.all, "All")
    if (list.isEmpty()) item(key = "lib_cat_empty") { CategoryEmpty() }
    // r41 item 55: no "棚 · N saved / All / See all" header under the tabs: the selected tab already names the shelf
    // and counts it, and See all only opened the same titles again. The posters sit right under the tabs.
    else shelfSection(title, list.size, "lib_shelf_cat", null, list, spec, available, { it.key }, header = false) { b, w ->
        val dl = downloadedBy[b.key] ?: 0
        val note = if (dl > 0) tr(R.string.lib_downloaded_eps, "%1\$s downloaded", dl)
            else b.status.takeIf { it != OnlineBookmarks.Status.NONE }?.label ?: b.api
        ShelfCard(
            b.name, note, spec.card, if (dl > 0) "lib_shelf_title_dl" else "lib_shelf_title", width = w,
            onLongClick = { onSetCategories(b) }, onClick = { onOpenTitle(b) },
        ) {
            Box {
                dev.asfakul.yumeiro.ui.components.ScoredCover(b.score) { TitlePoster(b.api, b.url, b.posterUrl, b.posterHeaders, local = dl > 0) }
            SourceMark(b.api)
                val count = pending[b.key] ?: b.newEpisodes
                if (count > 0) Text(count.toString(), color = dev.asfakul.yumeiro.ui.theme.OnAccent,
                    modifier = Modifier.align(Alignment.TopStart).padding(4.dp)
                        .background(dev.asfakul.yumeiro.ui.theme.SpotifyGreen, androidx.compose.foundation.shape.RoundedCornerShape(6.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp))
            }
        }
    }
}

/**
 * r39 items 37 / 40: a Library poster. The person's own picture for the title first (kept on the phone), then for a
 * downloaded title the copy saved with its downloads (shows with no connection), else the source's picture.
 */
@Composable
internal fun TitlePoster(api: String, url: String, posterUrl: String?, headers: Map<String, String>, local: Boolean) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val custom = dev.asfakul.yumeiro.library.TitleArt.changes.collectAsState().value
    // Issue #79: the first frame is already the right picture (own one; for a download the copy on the phone).
    val first = androidx.compose.runtime.remember(api, url, local, custom) {
        val key = dev.asfakul.yumeiro.library.TitleArt.videoKey(api, url)
        when (val own = dev.asfakul.yumeiro.library.TitleArt.peek(ctx, key, banner = false)) {
            null -> null
            "" -> if (local) dev.asfakul.yumeiro.online.download.OfflineMeta.peekImage(api, url) ?: posterUrl.takeIf { dev.asfakul.yumeiro.network.Connectivity.online.value } else posterUrl
            else -> own
        }
    }
    val shown = androidx.compose.runtime.produceState(first, api, url, local, custom) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            dev.asfakul.yumeiro.library.TitleArt.uri(ctx, dev.asfakul.yumeiro.library.TitleArt.videoKey(api, url), banner = false)
                ?: if (local) dev.asfakul.yumeiro.online.download.OfflineMeta.imageOrUrl(ctx, api, url, posterUrl) else posterUrl
        }
    }.value
    dev.asfakul.yumeiro.ui.screens.online.PosterImage(shown, headers, Modifier.fillMaxSize())
}

/**
 * r50 item 48 (owner: "the Library must show all liked items: songs, videos, titles; all are missing"): the Video
 * tab opens with one Liked row: favourite titles (any extension; Favorite-only ones too, which My List leaves out)
 * and liked videos on the device. Nothing liked: no row.
 */
internal sealed interface LikedEntry {
    val key: String
    data class Title(val b: OnlineBookmarks.Bookmark) : LikedEntry { override val key get() = "t_" + b.key }
    data class Video(val v: dev.asfakul.yumeiro.data.model.VideoItem) : LikedEntry { override val key get() = "v_" + v.id }
}

/** Favourite titles (newest first), then liked device videos. Pure. */
internal fun likedEntries(bookmarks: List<OnlineBookmarks.Bookmark>, videos: List<dev.asfakul.yumeiro.data.model.VideoItem>): List<LikedEntry> =
    bookmarks.filter { it.favorite }.sortedByDescending { it.addedAt }.map { LikedEntry.Title(it) } +
        videos.distinctBy { it.id }.map { LikedEntry.Video(it) }

internal fun androidx.compose.foundation.lazy.LazyListScope.likedVideoSection(
    videos: List<dev.asfakul.yumeiro.data.model.VideoItem>,
    onPlayVideo: (dev.asfakul.yumeiro.data.model.VideoItem, List<dev.asfakul.yumeiro.data.model.VideoItem>) -> Unit,
    onOpenTitle: (dev.asfakul.yumeiro.online.OnlineItem) -> Unit,
) {
    item(key = "liked_video") {
        val ctx = androidx.compose.ui.platform.LocalContext.current
        androidx.compose.runtime.LaunchedEffect(Unit) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { OnlineBookmarks.ensureLoaded(ctx) } }
        val marks = OnlineBookmarks.items.collectAsState().value
        val entries = androidx.compose.runtime.remember(marks, videos) { likedEntries(marks, videos) }
        if (entries.isEmpty()) return@item
        Column(Modifier.fillMaxWidth().testTag("lib_liked_videos")) {
            LibrarySectionHeader(tr(R.string.liked, "Liked"), tr(R.string.liked_count_n, "%1\$d liked", entries.size))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(top = 4.dp)) {
                items(entries, key = { it.key }, contentType = { it is LikedEntry.Title }) { e ->
                    when (e) {
                        is LikedEntry.Title -> Column(Modifier.width(112.dp).clip(yuRound(14)).clickable(role = Role.Button) { onOpenTitle(e.b.toItem()) }.testTag("lib_liked_title")) {
                            Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(yuRound(14)).background(GlassFill)) {
                                dev.asfakul.yumeiro.ui.components.ScoredCover(e.b.score) {
                                    TitlePoster(e.b.api, e.b.url, e.b.posterUrl, e.b.posterHeaders, local = false)
                                }
                            }
                            Text(e.b.name, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                        }
                        is LikedEntry.Video -> Column(Modifier.width(168.dp).clip(yuRound(14)).clickable(role = Role.Button) { onPlayVideo(e.v, videos) }.testTag("lib_liked_video")) {
                            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(yuRound(14)).background(GlassFill)) {
                                coil.compose.AsyncImage(
                                    model = e.v.thumbnailUri?.takeIf { it.isNotBlank() } ?: dev.asfakul.yumeiro.ui.image.VideoThumb(e.v.uri),
                                    contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                                )
                            }
                            Text(e.v.title, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                        }
                    }
                }
            }
        }
    }
}
