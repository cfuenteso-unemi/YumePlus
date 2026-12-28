/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.sites

import dev.asfakul.yumeiro.ui.theme.pageBackground
import dev.asfakul.yumeiro.ui.theme.glass
import android.content.Context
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.FilterChip
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import dev.asfakul.yumeiro.ui.components.GlassOutlinedButton as OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.online.telegram.td.TgAccounts
import dev.asfakul.yumeiro.online.telegram.td.TgCache
import dev.asfakul.yumeiro.online.telegram.td.TgChat
import dev.asfakul.yumeiro.online.telegram.td.TgCounts
import dev.asfakul.yumeiro.online.telegram.td.TgLibrary
import dev.asfakul.yumeiro.online.telegram.td.TgSession
import dev.asfakul.yumeiro.online.telegram.td.TgShelf
import dev.asfakul.yumeiro.online.telegram.td.TgHomeFeed
import dev.asfakul.yumeiro.online.telegram.td.TgVideo
import dev.asfakul.yumeiro.stream.IncomingMedia
import dev.asfakul.yumeiro.stream.StreamFormat
import dev.asfakul.yumeiro.stream.StreamRequest
import dev.asfakul.yumeiro.ui.components.AppMessages
import dev.asfakul.yumeiro.ui.components.TsukiDialog
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.components.shimmer
import dev.asfakul.yumeiro.ui.theme.yuRound
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Telegram's brand blue, used only on its logo (the page itself stays in Yumeiro's palette). */
internal val TelegramBlue = Color(0xFF2AABEE)

/** The real Telegram mark (Simple Icons, CC0) on a soft tile: the page's identity in the header and the hero. */
@Composable
internal fun TelegramMark(size: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).clip(yuRound(size.value.toInt() / 2)).background(Color.White), contentAlignment = Alignment.Center) {
        Icon(painterResource(R.drawable.ic_brand_telegram), null, tint = TelegramBlue, modifier = Modifier.fillMaxSize())
    }
}

/** r31 §11: what a Telegram video shows and how it plays. Pure parts are unit-tested (TelegramGalleryTest, GroupR31). */
internal object TgPlay {
    fun title(v: TgVideo, chatTitle: String): String =
        v.caption.lineSequence().firstOrNull()?.trim()?.take(120)?.ifBlank { null }
            ?: v.name.substringBeforeLast('.', v.name).replace('_', ' ').trim().ifBlank { null }
            ?: chatTitle.ifBlank { if (v.audio) tr(R.string.audio, "Audio") else tr(R.string.video, "Video") }

    /** Fraction watched (0 = not started), from the player's own position store. */
    fun progress(positionMs: Long, durationSec: Int): Float =
        if (positionMs <= 0 || durationSec <= 0) 0f else (positionMs / (durationSec * 1000f)).coerceIn(0f, 1f)

    fun positionMs(context: Context, id: String): Long =
        context.getSharedPreferences("mt_player_video_prefs", Context.MODE_PRIVATE).getLong("pos_$id", 0L)

    /** Plays [v] with a stable id (resume, Continue watching) and keeps it on the shelf. */
    fun play(context: Context, s: TgSession, v: TgVideo, chatTitle: String) {
        val title = title(v, chatTitle)
        TgShelf.Watched.record(
            context,
            TgShelf.Entry(v.chatId, v.messageId, title, chatTitle, v.thumbFileId, v.durationSec, qualityHeight(v.width, v.height), v.audio, System.currentTimeMillis()),
        )
        val req = StreamRequest(url = TgAccounts.streamUrl(s, v), title = title, format = StreamFormat.PROGRESSIVE)
        val id = TgShelf.playId(v.chatId, v.messageId)
        // r31c item 16: the stream player's Download saves this video from its own download link.
        dev.asfakul.yumeiro.ui.screens.watch.StreamWatch.setSave(req.url) { c -> download(c, s, v, chatTitle) }
        IncomingMedia.open(context, req, id = id, positionMs = positionMs(context, id), folder = chatTitle.ifBlank { null })
    }

    fun download(context: Context, s: TgSession, v: TgVideo, chatTitle: String) {
        val req = StreamRequest(url = TgAccounts.downloadUrl(s, v), title = title(v, chatTitle), format = StreamFormat.PROGRESSIVE)
        // OL-4: the same Offline / Permanent popup as every other download.
        dev.asfakul.yumeiro.ui.screens.downloads.StreamDownloadAsk.ask(context, req, sourceUrl = "https://t.me/c/${v.chatId}/${v.messageId}") { AppMessages.info(context, it) }
    }
}

/** Length and quality shown on the picture: "12:04 · 720p"; audio shows only its length. */
internal fun tileBadges(v: TgVideo): String = buildList {
    if (v.durationSec > 0) add(durationText(v.durationSec))
    val q = qualityHeight(v.width, v.height)
    if (!v.audio && q > 0) add("${q}p")
}.joinToString(" · ")

private val QUALITY_LADDER = intArrayOf(144, 240, 360, 480, 540, 720, 1080, 1440, 2160, 4320)

/**
 * r37 item 27: the quality name of a [width] x [height] video. The raw height named a 1920x764 widescreen film
 * "764p" while its title said 1080p. Like video sites, the frame counts as the 16:9 picture it fills: the short
 * side, or the long side x 9/16 when the frame is wider (or taller) than 16:9, then the nearest common step.
 * Pure → unit tested.
 */
internal fun qualityHeight(width: Int, height: Int): Int {
    if (height <= 0 && width <= 0) return 0
    val short = minOf(width, height).takeIf { it > 0 } ?: maxOf(width, height)
    val long = maxOf(width, height)
    val p = maxOf(short, long * 9 / 16)
    return QUALITY_LADDER.minByOrNull { kotlin.math.abs(it - p) } ?: p
}

internal fun durationText(sec: Int): String =
    if (sec >= 3600) "%d:%02d:%02d".format(sec / 3600, sec / 60 % 60, sec % 60) else "%d:%02d".format(sec / 60, sec % 60)

internal fun sizeText(size: Long): String? = when {
    size <= 0 -> null
    size >= 1_000_000_000 -> "%.1f GB".format(size / 1e9)
    else -> "${maxOf(1, size / 1_000_000)} MB"
}

/**
 * r31 §11: one poster tile. The 16:9 preview frame (Telegram's small thumbnail, no autoplay) carries the episode
 * (S01E02) at the top and length · quality at the bottom; a thin bar shows how much was watched.
 */
@Composable
internal fun TgVideoTile(
    v: TgVideo, title: String, thumb: suspend () -> String?, progress: Float,
    onPlay: () -> Unit, onDownload: (() -> Unit)?, modifier: Modifier = Modifier,
    /** r42: a long press (or the remote's held OK) opens the video's details. */
    onDetails: (() -> Unit)? = null,
) {
    val p = LocalMtPalette.current
    val path by produceState<String?>(null, v.thumbFileId) { if (v.thumbFileId != 0) value = thumb() }
    val ep = remember(v.name, v.caption) { TgShelf.Episode.parse(v.name) ?: TgShelf.Episode.parse(v.caption.take(200)) }
    Column(modifier.fillMaxWidth().testTag("tg_video_${v.messageId}")) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(16f / 9f).glass(yuRound(14))
                .combinedClickable(
                    onClickLabel = tr(R.string.play_3, "Play %1\$s", title), onClick = onPlay,
                    onLongClickLabel = onDetails?.let { tr(R.string.details, "Details") }, onLongClick = onDetails,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (v.audio) Icon(Icons.Default.MusicNote, null, tint = p.accentBright, modifier = Modifier.size(34.dp))
            else Icon(Icons.Default.PlayArrow, null, tint = p.textTertiary, modifier = Modifier.size(34.dp))
            path?.let { AsyncImage(model = java.io.File(it), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
            ep?.let { e ->
                Text(
                    e.label, color = p.onAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp).clip(yuRound(6)).background(p.accent)
                        .padding(horizontal = 6.dp, vertical = 2.dp).testTag("tg_video_ep_${v.messageId}"),
                )
            }
            tileBadges(v).takeIf { it.isNotBlank() }?.let { b ->
                Text(
                    b, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).clip(yuRound(6))
                        .background(Color.Black.copy(alpha = 0.68f)).padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            if (progress > 0f) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color.Black.copy(alpha = 0.45f))) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(progress).background(p.accent).testTag("tg_video_progress_${v.messageId}"))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(title, color = p.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                sizeText(v.size)?.let { Text(it, color = p.textSecondary, fontSize = 11.sp) }
            }
            if (onDownload != null) IconButton(onClick = onDownload, modifier = Modifier.size(40.dp).testTag("tg_download_${v.messageId}")) {
                Icon(Icons.Default.Download, tr(R.string.download_2, "Download %1\$s", title), tint = p.textSecondary, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/**
 * r31 §11: the signed-in chats, without any TDLib (state in, events out) so it can be checked with plain data.
 * Kind chips plus "Starred"; each row has a star (starred chats feed Home) and, as it scrolls in, how many videos
 * the chat holds, so the user sees at a glance which chats have something to watch.
 */
@Composable
fun TelegramChatsList(
    chats: List<TgChat>, starred: List<Long>, loading: Boolean, error: String?, query: String,
    photo: suspend (Int) -> String?, counts: suspend (Long) -> TgCounts?,
    onOpen: (TgChat) -> Unit, onStar: (TgChat) -> Unit, onRetry: () -> Unit, modifier: Modifier = Modifier,
) {
    val p = LocalMtPalette.current
    var kindName by rememberSaveable { mutableStateOf(TelegramChatFilter.Kind.ALL.name) }
    var starredOnly by rememberSaveable { mutableStateOf(false) }
    val kinds = remember(chats) { TelegramChatFilter.kinds(chats) }
    val kind = TelegramChatFilter.Kind.valueOf(kindName).takeIf { it in kinds } ?: TelegramChatFilter.Kind.ALL
    val shown = remember(chats, query, kind, starredOnly, starred) {
        TelegramChatFilter.apply(chats, "", kind).filter { TgShelf.Match.matches(query, it.title) && (!starredOnly || it.id in starred) }
    }
    LazyColumn(
        modifier.fillMaxSize().testTag("tg_chats"),
        contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 140.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item("kinds") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().testTag("tg_kinds")) {
                if (starred.isNotEmpty()) item("starred") {
                    FilterChip(
                        selected = starredOnly, onClick = { starredOnly = !starredOnly },
                        label = { Text(tr(R.string.starred, "Starred")) },
                        leadingIcon = { Icon(Icons.Default.Star, null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("tg_kind_starred"),
                    )
                }
                if (kinds.size > 2) items(kinds, key = { it.name }) { k ->
                    FilterChip(selected = k == kind, onClick = { kindName = k.name }, label = { Text(k.label) }, modifier = Modifier.testTag("tg_kind_${k.name.lowercase()}"))
                }
            }
        }
        items(shown, key = { it.id }) { chat ->
            TgChatRow(chat, chat.id in starred, photo, counts, onOpen = { onOpen(chat) }, onStar = { onStar(chat) }, modifier = Modifier.animateItem())
        }
        if (!loading && shown.isEmpty()) item("empty") {
            Column(Modifier.padding(16.dp)) {
                Text(
                    error ?: when {
                        query.isNotBlank() -> tr(R.string.no_chat_matches_try_part_of, "No chat matches \"%1\$s\". Try part of the name.", query.trim())
                        starredOnly -> tr(R.string.no_starred_chats_here, "No starred chats here.")
                        kind != TelegramChatFilter.Kind.ALL -> tr(R.string.no_here, "No %1\$s here.", kind.label.lowercase())
                        else -> tr(R.string.no_chats_yet, "No chats yet.")
                    },
                    color = p.textSecondary, modifier = Modifier.testTag("tg_chats_empty"),
                )
                if (error != null) TextButton(onClick = onRetry, modifier = Modifier.testTag("tg_chats_retry")) { Text(tr(R.string.try_again, "Try again")) }
            }
        }
        if (loading) item("loading") {
            dev.asfakul.yumeiro.ui.components.SkeletonList(rows = if (shown.isEmpty()) 7 else 1, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).testTag("tg_chats_loading"))
        }
    }
}

@Composable
private fun TgChatRow(
    chat: TgChat, starred: Boolean, photo: suspend (Int) -> String?, counts: suspend (Long) -> TgCounts?,
    onOpen: () -> Unit, onStar: () -> Unit, modifier: Modifier = Modifier,
) {
    val p = LocalMtPalette.current
    val pic by produceState<String?>(null, chat.photoFileId) { value = photo(chat.photoFileId) }
    val count by produceState<TgCounts?>(null, chat.id) { value = runCatching { counts(chat.id) }.getOrNull() }
    val kind = when (chat.kind) { TgChat.Kind.CHANNEL -> tr(R.string.channel, "Channel"); TgChat.Kind.GROUP -> tr(R.string.group, "Group"); TgChat.Kind.PRIVATE -> tr(R.string.chat, "Chat") }
    Row(
        modifier.fillMaxWidth().glass(yuRound(16))
            .clickable(onClick = onOpen).heightIn(min = 64.dp).padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp)
            .testTag("tg_chat_${chat.id}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TelegramAvatar(pic, chat.title, size = 44.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(chat.title.ifBlank { tr(R.string.untitled_chat, "Untitled chat") }, color = p.textPrimary, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(kind, count?.label()?.ifBlank { null }).joinToString(" · "), color = p.textSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconButton(
            onClick = onStar,
            modifier = Modifier.size(48.dp).testTag("tg_star_${chat.id}").semantics {
                stateDescription = if (starred) "Starred" else "Not starred"
            },
        ) {
            Icon(
                if (starred) Icons.Default.Star else Icons.Default.StarBorder,
                if (starred) tr(R.string.unstar_chat, "Remove the star") else tr(R.string.star_chat, "Star this chat"),
                tint = if (starred) p.accentBright else p.textTertiary,
            )
        }
    }
}

/** A chat's videos, newest first, searched by Telegram; Back returns to the chats. */
@Composable
internal fun TelegramChatVideos(s: TgSession, library: TgLibrary, chat: TgChat, onBack: () -> Unit) {
    val p = LocalMtPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val videos = remember(chat.id) { mutableStateListOf<TgVideo>() }
    var next by remember(chat.id) { mutableStateOf(0L) }
    var loading by remember(chat.id) { mutableStateOf(true) }
    var error by remember(chat.id) { mutableStateOf<String?>(null) }
    var input by rememberSaveable(chat.id) { mutableStateOf("") }
    var query by remember(chat.id) { mutableStateOf("") }
    var job by remember(chat.id) { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var pages by remember(chat.id) { mutableStateOf(0) }
    val list = rememberLazyGridState()
    val starred by TgShelf.Favorites.ids.collectAsStateValue()
    val watched by TgShelf.Watched.entries.collectAsStateValue()

    fun load(from: Long) {
        loading = true; error = null
        val q = query
        job?.cancel()
        job = scope.launch {
            runCatching { library.videos(chat.id, q, from) }
                .onSuccess { page ->
                    val known = videos.map { it.messageId }.toHashSet()
                    videos.addAll(page.videos.filter { it.messageId !in known })
                    next = page.next
                    if (videos.isEmpty() && page.next == 0L) error = if (q.isNotBlank()) tr(R.string.no_videos_or_audio_match_in, "No videos or audio match \"%1\$s\" in this chat.", q) else tr(R.string.no_videos_or_audio_in_this, "No videos or audio in this chat.")
                }
                .onFailure { if (it !is kotlinx.coroutines.CancellationException) error = dev.asfakul.yumeiro.online.telegram.td.TgAuth.errorText(it) }
            loading = false
        }
    }
    fun search(text: String) {
        if (text.trim() == query) return
        query = text.trim(); videos.clear(); next = 0; pages = 0
        load(0)
    }
    LaunchedEffect(chat.id) { load(0) }
    LaunchedEffect(list, chat.id) {
        snapshotFlow { list.layoutInfo.visibleItemsInfo.lastOrNull()?.index to list.layoutInfo.totalItemsCount }
            .collect { (last, total) ->
                if (!loading && next != 0L && pages < 5 && last != null && last >= total - 2) { pages++; load(next) }
            }
    }
    var searchOpen by rememberSaveable(chat.id) { mutableStateOf(false) }
    val counts by produceState<TgCounts?>(null, chat.id) { value = runCatching { library.counts(chat.id) }.getOrNull() }
    val isStarred = chat.id in starred
    Column(Modifier.fillMaxSize().pageBackground().testTag("tg_chat_videos")) {
        TgSearchHeader(
            title = chat.title.ifBlank { tr(R.string.chat, "Chat") }, subtitle = counts?.label()?.ifBlank { null } ?: tr(R.string.videos_and_audio, "Videos and audio"),
            searching = searchOpen, onSearching = { searchOpen = it },
            query = input, onQuery = { input = it }, placeholder = tr(R.string.search_this_chat, "Search this chat"),
            onBack = onBack, onSubmit = { search(it) },
        ) {
            IconButton(onClick = { TgShelf.Favorites.toggle(context, chat.id) }, modifier = Modifier.testTag("tg_chat_star").semantics { stateDescription = if (isStarred) "Starred" else "Not starred" }) {
                Icon(if (isStarred) Icons.Default.Star else Icons.Default.StarBorder, if (isStarred) tr(R.string.unstar_chat, "Remove the star") else tr(R.string.star_chat, "Star this chat"), tint = if (isStarred) p.accentBright else p.textSecondary)
            }
        }
        LazyVerticalGrid(
            columns = dev.asfakul.yumeiro.ui.components.AtLeastColumns(TG_TILE_MIN), state = list, modifier = Modifier.fillMaxSize().testTag("tg_video_grid"),
            contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 140.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            gridItems(videos, key = { it.messageId }) { v ->
                val id = TgShelf.playId(v.chatId, v.messageId)
                val pos = remember(id, watched) { TgPlay.positionMs(context, id) }
                TgVideoTile(
                    v, title = TgPlay.title(v, chat.title), thumb = { library.smallFile(v.thumbFileId) },
                    progress = TgPlay.progress(pos, v.durationSec),
                    onPlay = { TgPlay.play(context, s, v, chat.title) },
                    onDownload = { TgPlay.download(context, s, v, chat.title) },
                    onDetails = { TgDetailsHost.open(v, chat.title) },
                )
            }
            error?.let { e -> item("error", span = { GridItemSpan(maxLineSpan) }) {
                Text(e, color = p.textSecondary, modifier = Modifier.padding(16.dp).testTag("tg_videos_error"))
            } }
            if (loading) items(dev.asfakul.yumeiro.ui.components.skeletonCells(videos.isNotEmpty()), key = { "sk_$it" }, contentType = { "skeleton" }) {
                dev.asfakul.yumeiro.ui.components.CoverSkeleton(aspect = 16f / 9f)
            } else if (next != 0L) item("more", span = { GridItemSpan(maxLineSpan) }) {
                TextButton(onClick = { pages = 0; load(next) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("tg_videos_more")) { Text(tr(R.string.older, "Older")) }
            }
        }
    }
}

/**
 * r31 §11: Home when signed in. r37 item 19 (owner): 1) three playing cards (the Yumix top cards) from every channel
 * and group with videos; 2) the channels and groups with videos, in the same card style (a card opens the chat);
 * 3) Continue watching; 4+) one row per channel / group: its name, See all, and its newest videos sideways.
 */
internal fun LazyListScope.telegramHomeSignedIn(
    context: Context, s: TgSession, library: TgLibrary, watched: List<TgShelf.Entry>, newest: List<TgVideo>?,
    starredCount: Int, chatTitle: (Long) -> String, onChats: () -> Unit,
    featured: List<TgVideo> = emptyList(), chatRows: List<TgHomeFeed.ChatRow> = emptyList(), onOpenChat: (Long) -> Unit = {},
    chatCards: List<TgHomeFeed.ChatCard> = emptyList(),
) {
    // r44 N10: the home shows only starred chats; with none starred it says how to add some.
    if (starredCount == 0) item("tg_star_hint") {
        Column(Modifier.fillMaxWidth().padding(vertical = 24.dp).testTag("tg_home_star_hint"), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(tr(R.string.r44_tg_star_hint, "Star channels and groups in Chats to see their videos here."), color = LocalMtPalette.current.textSecondary, fontSize = 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            TextButton(onClick = onChats, modifier = Modifier.heightIn(min = 48.dp).testTag("tg_home_star_open_chats")) { Text(tr(R.string.chats, "Chats")) }
        }
    }
    // 1. r41 item 52: the spotlight, a 3D fan cover-flow of videos from every channel and group, with Watch now.
    if (featured.isNotEmpty()) item("tg_featured") {
        TgSpotlight(
            featured, { library.smallFile(it) }, chatTitle, onPlay = { v -> TgPlay.play(context, s, v, chatTitle(v.chatId)) },
            onDetails = { v -> TgDetailsHost.open(v, chatTitle(v.chatId)) }, modifier = Modifier.padding(vertical = 4.dp),
        )
    }
    // 2. Channels and groups with videos.
    if (chatCards.isNotEmpty()) {
        item("tg_chats_head") { dev.asfakul.yumeiro.ui.components.YuSectionHeader(tr(R.string.tg_chats_with_videos, "Channels and groups with videos"), modifier = Modifier.padding(top = 4.dp)) }
        item("tg_chats") { TgChatDeck(chatCards, library, onOpenChat) }
    }
    // 3. Continue watching.
    val going = watched.filter { TgPlay.positionMs(context, it.id) > 0 }.take(12)
    if (going.isNotEmpty()) {
        item("cw_head") { dev.asfakul.yumeiro.ui.components.YuSectionHeader(tr(R.string.continue_watching, "Continue watching"), modifier = Modifier.padding(top = 4.dp)) }
        item("cw_row") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth().testTag("tg_continue")) {
                items(going, key = { it.id }) { e ->
                    val v = TgVideo(e.chatId, e.messageId, 0, e.title, "", 0, e.durationSec, 0, e.height, 0, "", e.thumbFileId, e.audio)
                    TgVideoTile(
                        v, title = e.title, thumb = { library.smallFile(e.thumbFileId) },
                        progress = TgPlay.progress(TgPlay.positionMs(context, e.id), e.durationSec),
                        onPlay = { resume(context, s, library, e) }, onDownload = null,
                        modifier = Modifier.width(220.dp).testTag("tg_continue_${e.id}"),
                    )
                }
            }
        }
    }
    // 4+. One row per channel / group.
    when {
        newest == null -> item("new_loading") { dev.asfakul.yumeiro.ui.components.CoverRowSkeleton(count = 3, coverWidth = 200.dp) }
        starredCount == 0 -> Unit
        newest.isEmpty() && chatRows.isEmpty() -> item("new_empty") {
            Text(tr(R.string.tg_no_videos_in_chats, "No videos in your chats yet."), color = LocalMtPalette.current.textSecondary, fontSize = 13.sp, modifier = Modifier.padding(vertical = 8.dp).testTag("tg_new_empty"))
        }
        else -> chatRows.forEach { row ->
            item("chat_head_${row.chatId}") {
                dev.asfakul.yumeiro.ui.components.YuSectionHeader(chatTitle(row.chatId).ifBlank { tr(R.string.telegram, "Telegram") }, modifier = Modifier.padding(top = 8.dp)) {
                    TextButton(onClick = { onOpenChat(row.chatId) }, modifier = Modifier.heightIn(min = 48.dp).testTag("tg_chat_row_all_${row.chatId}")) { Text(tr(R.string.see_all, "See all")) }
                }
            }
            item("chat_row_${row.chatId}") { TgVideoRow(context, s, library, row.videos, chatTitle, Modifier.testTag("tg_chat_row_${row.chatId}")) }
        }
    }
}

/** r37 item 19: the channels and groups with videos as playing cards (the chat's picture, else its newest video's). */
@Composable
private fun TgChatDeck(cards: List<TgHomeFeed.ChatCard>, library: TgLibrary, onOpen: (Long) -> Unit) {
    val reduced = dev.asfakul.yumeiro.ui.components.reducedMotion()
    LazyRow(Modifier.fillMaxWidth().padding(vertical = 6.dp).testTag("tg_chat_cards"), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        itemsIndexed(cards, key = { _, c -> "c_${c.chatId}" }) { i, c ->
            val path by produceState<String?>(null, c.photoFileId, c.newest.thumbFileId) {
                value = (if (c.photoFileId != 0) library.smallFile(c.photoFileId) else null) ?: library.smallFile(c.newest.thumbFileId)
            }
            dev.asfakul.yumeiro.ui.screens.online.PlayingCard(
                label = c.title, pip = "映", image = path?.let { "file://$it" },
                index = i, reduced = reduced, tag = "tg_chat_card_${c.chatId}", onClick = { onOpen(c.chatId) },
            )
        }
    }
}

/** r36 N4: a sideways row of Telegram videos, the same tiles and widths as Continue watching. */
@Composable
private fun TgVideoRow(context: Context, s: TgSession, library: TgLibrary, videos: List<TgVideo>, chatTitle: (Long) -> String, modifier: Modifier) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = modifier.fillMaxWidth()) {
        items(videos, key = { "${it.chatId}_${it.messageId}" }) { v ->
            val title = chatTitle(v.chatId)
            TgVideoTile(
                v, title = TgPlay.title(v, title), thumb = { library.smallFile(v.thumbFileId) },
                progress = TgPlay.progress(TgPlay.positionMs(context, TgShelf.playId(v.chatId, v.messageId)), v.durationSec),
                onPlay = { TgPlay.play(context, s, v, title) }, onDownload = { TgPlay.download(context, s, v, title) },
                onDetails = { TgDetailsHost.open(v, title) },
                modifier = Modifier.width(220.dp),
            )
        }
    }
}


/** Continue watching opens the message again (file ids are per run), then plays it from where it stopped. */
private fun resume(context: Context, s: TgSession, library: TgLibrary, e: TgShelf.Entry) {
    kotlinx.coroutines.CoroutineScope(Dispatchers.Main).launch {
        val v = runCatching { library.video(e.chatId, e.messageId) }.getOrNull()
        if (v == null) {
            AppMessages.error(context, tr(R.string.that_telegram_video_is_gone, "That video isn't in the chat any more."))
            TgShelf.Watched.forget(context, e.id)
        } else TgPlay.play(context, s, v, e.chatTitle)
    }
}

/**
 * r31 §11: the Storage card. Streaming keeps only the video that is playing; this shows what Telegram holds on the
 * phone right now (videos being watched, pictures, the small thumbnails) and clears it on request. Downloads saved
 * to Yumeiro's Downloads are separate and never touched.
 */
@Composable
internal fun TelegramStorageCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val p = LocalMtPalette.current
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableStateOf(0) }
    var clearing by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    val size by produceState<Long?>(null, refresh) { value = TgCache.sizeBytes(context) }
    if (confirm) TsukiDialog(
        onDismissRequest = { confirm = false },
        title = { Text(tr(R.string.clear_telegram_storage, "Clear Telegram storage?")) },
        text = { Text(tr(R.string.clear_telegram_storage_body, "Watched video data and pictures are removed from this phone. You stay signed in, and your downloads are kept.")) },
        confirmButton = {
            TextButton(onClick = {
                confirm = false; clearing = true
                scope.launch {
                    val freed = withContext(Dispatchers.IO) { runCatching { TgCache.clear(context, TgAccounts.openClient(), TgAccounts.inUse()) }.getOrDefault(0L) }
                    clearing = false; refresh++
                    AppMessages.info(context, tr(R.string.freed_space, "Freed %1\$s", TgCache.Rules.label(freed)))
                }
            }, modifier = Modifier.testTag("tg_storage_clear_confirm")) { Text(tr(R.string.clear, "Clear")) }
        },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(tr(R.string.cancel, "Cancel")) } },
    )
    Row(
        modifier.fillMaxWidth().glass(yuRound(18)).padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 8.dp)
            .semantics(mergeDescendants = true) {}.testTag("tg_storage"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(yuRound(12)).background(p.accent.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Storage, null, tint = p.accentBright, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(tr(R.string.telegram_storage, "Telegram storage"), color = p.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text(
                size?.let { tr(R.string.used_on_this_phone, "%1\$s on this phone · cleaned after you watch", TgCache.Rules.label(it)) } ?: tr(R.string.measuring, "Measuring…"),
                color = p.textSecondary, fontSize = 12.sp, modifier = Modifier.testTag("tg_storage_size"),
            )
        }
        TextButton(
            onClick = { confirm = true }, enabled = !clearing && (size ?: 0L) > 0L,
            modifier = Modifier.heightIn(min = 48.dp).testTag("tg_storage_clear"),
        ) { Text(if (clearing) tr(R.string.clearing, "Clearing…") else tr(R.string.clear, "Clear")) }
    }
}

/** collectAsState without a lifecycle owner (works in previews and Robolectric too). */
@Composable
private fun <T> kotlinx.coroutines.flow.StateFlow<T>.collectAsStateValue() = this.collectAsState()

/**
 * 22-Dec item 33: the Telegram home's own shape while it connects: the spotlight, the chat cards and two video rows.
 * Fades in only after [dev.asfakul.yumeiro.ui.components.Skeletons.APPEAR_DELAY_MS], so a fast start shows no loader.
 */
@Composable
internal fun TelegramHomeSkeleton(modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).shimmer(yuRound(20)))
        dev.asfakul.yumeiro.ui.components.SkeletonBlock(180.dp, 14.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            repeat(3) { Box(Modifier.width(150.dp).height(86.dp).shimmer(yuRound(16))) }
        }
        repeat(2) {
            dev.asfakul.yumeiro.ui.components.SkeletonBlock(140.dp, 14.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                repeat(2) { dev.asfakul.yumeiro.ui.components.CoverSkeleton(Modifier.width(200.dp), aspect = 16f / 9f) }
            }
        }
    }
}
