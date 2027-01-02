/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.online

import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import dev.asfakul.yumeiro.l10n.tr
import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.ui.components.yuEntrance
import dev.asfakul.yumeiro.ui.components.yuPressScale
import dev.asfakul.yumeiro.ui.feed.feedCard
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.runtime.collectAsState
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import dev.asfakul.yumeiro.online.OnlineBookmarks
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.launch
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.ui.components.SkeletonBlock
import dev.asfakul.yumeiro.ui.components.shimmer
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.OnAccent
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import dev.asfakul.yumeiro.ui.theme.yuRound

/** Poster image with request headers (some sources need a Referer), shimmer while loading and a fallback icon. */
@Composable
internal fun PosterImage(
    url: String?,
    headers: Map<String, String>,
    modifier: Modifier = Modifier,
    fallbackIcon: androidx.compose.ui.graphics.vector.ImageVector = Icons.Default.Movie,
    contentScale: ContentScale = ContentScale.Crop,
    /** forkbycarl COVER-1: load through this manga source's own client (Mihon-like) instead of the app's. */
    sourceId: String? = null,
    titleKey: String? = null,
    onLoadError: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    // Issue #79: with no connection a web picture comes from the image cache or fails at once (its fallback), it
    // never waits on the network with the loading shimmer. Back online the request is made again.
    val online by dev.asfakul.yumeiro.network.Connectivity.online.collectAsState()
    val retry by dev.asfakul.yumeiro.ui.image.CoverRetry.gen.collectAsState()
    val latestLoadError by androidx.compose.runtime.rememberUpdatedState(onLoadError)
    val mirrorScope = if (titleKey != null) androidx.compose.runtime.rememberCoroutineScope() else null
    val preview = LocalFullCover.current
    val original = if (preview == null || url == null) url else when (android.net.Uri.parse(url).host) {
        "image.tmdb.org" -> url.replace(Regex("/t/p/[wh][0-9]+/"), "/t/p/original/")
        "uploads.mangadex.org" -> url.replace(Regex("""\.(256|512)\.jpg(?=$|[?#])"""), "")
        else -> url
    }
    val request = remember(url, headers, online, sourceId, retry, titleKey, preview) {
        val via = if (sourceId != null && !original.isNullOrBlank()) dev.asfakul.yumeiro.ui.image.SourceCover(sourceId, original) else null
        ImageRequest.Builder(context).data(via ?: original?.takeIf { it.isNotBlank() }).apply {
            if (via != null) {
                fetcherFactory(dev.asfakul.yumeiro.ui.image.SourceCoverFetcher.Factory)
                memoryCacheKey(via.url); diskCacheKey(via.url)
                // forkbycarl COVER-4: any failure (download or reading the picture, e.g. a format the phone can't
                // decode) goes to the manga log once per address, so it can be told apart.
            } else headers.forEach { (k, v) -> runCatching { addHeader(k, v) } }
            if (preview != null) {
                size(coil.size.Size.ORIGINAL)
                memoryCachePolicy(coil.request.CachePolicy.DISABLED)
            }
            if (titleKey != null || preview != null) allowHardware(false)
            listener(onSuccess = { _, result ->
                preview?.value = result.drawable
                if (titleKey != null) mirrorScope?.launch(kotlinx.coroutines.Dispatchers.IO) {
                    mirrorArtwork(context, if (titleKey.startsWith("thumb|")) "thumbnails" else "images", titleKey, result.drawable)
                }
            }, onError = { _, r ->
                if (via != null) dev.asfakul.yumeiro.ui.image.CoverRetry.report(context, via.url, r.throwable)
                latestLoadError?.invoke()
            })
            if (!online && url?.startsWith("http") == true) networkCachePolicy(coil.request.CachePolicy.DISABLED)
        }.crossfade(true).build()
    }
    if (!PosterImageMode.plain) {
        SubcomposeAsyncImage(
            model = request, contentDescription = null, contentScale = contentScale, modifier = modifier,
            loading = { Box(Modifier.fillMaxSize().shimmer(yuRound(0)).testTag(PosterImageMode.LOADING_TAG)) },
            error = { PosterFallback(fallbackIcon) },
        )
        return
    }
    // GATE-1-RENDER-4: one composition, no subcomposition per poster (Coil: "Subcomposition is slower than
    // regular composition so this composable may not be suitable for performance-critical parts of your UI
    // (e.g. LazyList)", https://coil-kt.github.io/coil/compose/). Loading shimmer sits under the image and
    // leaves once it loads; the fallback icon covers it on error. propagateMinConstraints keeps the old sizing.
    // GATE-1-RENDER-4b: no picture to fetch means the fallback at once, with no image request at all.
    var phase by remember(request) { mutableIntStateOf(if (request.data == coil.request.NullRequestData) PosterImageMode.FAILED else PosterImageMode.LOADING) }
    Box(modifier, propagateMinConstraints = true) {
        if (phase == PosterImageMode.LOADING) Box(Modifier.matchParentSize().shimmer(yuRound(0)).testTag(PosterImageMode.LOADING_TAG))
        if (request.data != coil.request.NullRequestData) coil.compose.AsyncImage(
            model = request, contentDescription = null, contentScale = contentScale,
            onState = { st -> phase = PosterImageMode.next(phase, st) },
        )
        if (phase == PosterImageMode.FAILED) Box(Modifier.matchParentSize()) { PosterFallback(fallbackIcon) }
    }
}

@Composable
internal fun ArtworkPreviewDialog(
    open: Boolean,
    onDismiss: () -> Unit,
    onEdit: (() -> Unit)? = null,
    content: @Composable (Modifier) -> Unit,
) {
    if (!open) return
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            Modifier.fillMaxSize().background(Color.Black).clickable(onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            val image = remember { androidx.compose.runtime.mutableStateOf<android.graphics.drawable.Drawable?>(null) }
            val context = LocalContext.current
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            androidx.compose.runtime.CompositionLocalProvider(LocalFullCover provides image) {
                content(Modifier.fillMaxSize().padding(bottom = 80.dp))
            }
            fun export(share: Boolean) {
                val drawable = image.value ?: return
                scope.launch {
                    val message = try {
                        val uri = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            exportCover(context, drawable, share)
                        }
                        if (share) {
                            val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                type = "image/png"
                                putExtra(android.content.Intent.EXTRA_STREAM, uri)
                                clipData = android.content.ClipData.newUri(context.contentResolver, "Portada", uri)
                                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(android.content.Intent.createChooser(send, "Compartir portada"))
                            return@launch
                        }
                        "Portada guardada"
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (_: Exception) { "No se pudo exportar la portada" }
                    android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
                }
            }
            Row(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(8.dp)
                .background(Color.DarkGray.copy(alpha = 0.9f), yuRound(28))) {
                androidx.compose.material3.IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, "Cerrar", tint = Color.White)
                }
                androidx.compose.material3.IconButton(enabled = image.value != null, onClick = { export(true) }) {
                    Icon(Icons.Default.Share, "Compartir imagen", tint = Color.White)
                }
                androidx.compose.material3.IconButton(enabled = image.value != null, onClick = { export(false) }) {
                    Icon(Icons.Default.Download, "Guardar portada", tint = Color.White)
                }
                if (onEdit != null) androidx.compose.material3.IconButton(onClick = { onDismiss(); onEdit() }) {
                    Icon(Icons.Default.Edit, "Cambiar portada", tint = Color.White)
                }
            }
        }
    }
}

/** GATE-1-RENDER-4: how posters are drawn (flag POSTER_PLAIN_IMAGE); tags for tests. */
internal object PosterImageMode {
    const val LOADING = 0
    const val LOADED = 1
    const val FAILED = 2
    const val LOADING_TAG = "poster_loading"
    const val FALLBACK_TAG = "poster_fallback"
    /**
     * GATE-1-RENDER-4b: State.Empty (painter reset) keeps the phase, and a Loading after an Error for the same
     * request does not bring the shimmer back over the fallback (CI 44956359334 found both nodes at once).
     */
    fun next(phase: Int, st: coil.compose.AsyncImagePainter.State): Int = when (st) {
        is coil.compose.AsyncImagePainter.State.Success -> LOADED
        is coil.compose.AsyncImagePainter.State.Error -> FAILED
        is coil.compose.AsyncImagePainter.State.Loading -> if (phase == FAILED) FAILED else LOADING
        else -> phase
    }
    val plain: Boolean get() = dev.asfakul.yumeiro.FeatureFlags.isOn(dev.asfakul.yumeiro.FeatureFlags.Flag.POSTER_PLAIN_IMAGE)
}

@Composable
private fun PosterFallback(icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Box(Modifier.fillMaxSize().background(GlassFill).testTag(PosterImageMode.FALLBACK_TAG), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = TextTertiary, modifier = Modifier.size(28.dp))
    }
}

/**
 * R16: a soft, blurred-looking copy of a poster for card and page backdrops, without a live blur.
 * `Modifier.blur` re-runs a GPU blur on every frame the card is drawn (every scroll frame in the
 * Yumix feed), which is what kept the render thread busy on low-end phones and the CI emulator
 * (main thread waiting in `HardwareRenderer.syncAndDrawFrame` / `setStopped` for 2–4.9 s, run
 * 43664248997). Decoding the poster at a few dozen pixels and letting the GPU scale it up with
 * bilinear filtering gives the same soft wash once, at decode time, and costs a tiny bitmap.
 */
@Composable
internal fun SoftBackdrop(url: String?, headers: Map<String, String>, modifier: Modifier = Modifier, landscape: Boolean = false) {
    val context = LocalContext.current
    val request = remember(url, headers, landscape) {
        ImageRequest.Builder(context).data(url?.takeIf { it.isNotBlank() }).apply {
            headers.forEach { (k, v) -> runCatching { addHeader(k, v) } }
        }.size(if (landscape) 40 else 24, if (landscape) 24 else 36)
            .memoryCacheKey("soft:" + url + ":" + landscape)
            .crossfade(true).build()
    }
    coil.compose.AsyncImage(
        model = request, contentDescription = null, contentScale = ContentScale.Crop,
        filterQuality = androidx.compose.ui.graphics.FilterQuality.Low, modifier = modifier,
    )
}

/**
 * Release tags over a poster: kind (Movie / Series / Anime) and release source top-left, audio
 * (Bengali, Hindi, Dual, Multi, Dub) bottom-left. Small translucent glass chips so the art stays
 * the hero; theatre recordings (CAM / TS) get an amber tint as a quality hint.
 */
@Composable
internal fun androidx.compose.foundation.layout.BoxScope.PosterTags(item: OnlineItem, compact: Boolean = false, max: Int = 3, onVersion: ((String) -> Unit)? = null) {
    val tags = item.tags
    if (tags.isEmpty()) return
    val type = tags.firstOrNull { it.kind == dev.asfakul.yumeiro.online.ReleaseTags.Kind.TYPE }
    // 22-Dec item 30: Settings → Streaming → "Quality on posters" (HD, 1080p, CAM…).
    val qualities by dev.asfakul.yumeiro.online.StreamPrefs.posterBadges.collectAsState()
    val release = if (!qualities) emptyList() else tags.filter { it.kind == dev.asfakul.yumeiro.online.ReleaseTags.Kind.SOURCE || it.kind == dev.asfakul.yumeiro.online.ReleaseTags.Kind.RESOLUTION }
        .take(if (compact) 1 else 2)
    val audio = tags.firstOrNull { it.kind == dev.asfakul.yumeiro.online.ReleaseTags.Kind.LANGUAGE }
    val top = (listOfNotNull(type) + release).take(max)
    val pad = if (compact) 5.dp else 8.dp
    // Round 8: the chips share the width that's left next to the score badge and ellipsize, so
    // long release labels never run under the score or off the poster.
    val scoreRoom = if ((item.score ?: 0.0) > 0) 34.dp else 0.dp
    if (top.isNotEmpty()) Row(Modifier.align(Alignment.TopStart).fillMaxWidth().padding(start = pad, top = pad, end = pad + scoreRoom).testTag("poster_tags"), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        top.forEach { Box(Modifier.weight(1f, fill = false)) { TagChip(it, compact, strong = it.kind == dev.asfakul.yumeiro.online.ReleaseTags.Kind.TYPE) } }
    }
    if (audio != null) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(pad), contentAlignment = Alignment.BottomStart) {
        // F-01: on phones the Dub / Sub chip opens the title on that version (TV keeps one focus stop per card).
        val want = remember(audio.label) { dev.asfakul.yumeiro.online.VersionHint.wantFor(audio.label) }
        val tap = if (onVersion != null && want != null && !dev.asfakul.yumeiro.Edition.isTv)
            Modifier.testTag("poster_version_tag").clickable(onClickLabel = "Open ${audio.label}") { onVersion(want) } else Modifier
        Box(tap) { TagChip(audio, compact, strong = false) }
    }
}

@Composable
private fun TagChip(tag: dev.asfakul.yumeiro.online.ReleaseTags.Tag, compact: Boolean, strong: Boolean) {
    val fill = when {
        tag.low -> Color(0xFFB4690E).copy(alpha = 0.88f)
        strong -> SpotifyGreen.copy(alpha = 0.92f)
        else -> Color(0xFF0E0B14).copy(alpha = 0.62f)
    }
    val fg = if (strong && !tag.low) OnAccent else Color.White
    Text(
        tag.label, color = fg, fontSize = if (compact) 8.5.sp else 10.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
        letterSpacing = 0.2.sp, lineHeight = if (compact) 10.sp else 12.sp,
        modifier = Modifier.clip(yuRound(5)).background(fill)
            .border(0.5.dp, Color.White.copy(alpha = if (strong) 0f else 0.16f), yuRound(5))
            .padding(horizontal = if (compact) 4.dp else 6.dp, vertical = if (compact) 1.dp else 2.dp),
    )
}

@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
internal fun PosterCard(item: OnlineItem, onClick: () -> Unit, width: Dp = 116.dp, horizontal: Boolean = false, showSource: Boolean = false, modifier: Modifier? = null, progress: Float? = null, actions: Boolean = true) {
    val w = if (horizontal) width * 1.6f else width
    val ctx = LocalContext.current
    @Suppress("NAME_SHADOWING") val actions = actions && androidx.compose.runtime.remember { dev.asfakul.yumeiro.FeatureFlags.on(ctx, dev.asfakul.yumeiro.FeatureFlags.Flag.POSTER_ACTIONS) }
    // F-09 (ADR-033): long press (phone, or hold OK on TV) or the remote's Menu key opens Watch later / Favorite.
    var sheet by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    val marks by OnlineBookmarks.marks.collectAsState()
    val mark = if (actions) marks[posterMarkKey(item)] else null
    val pressSource = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val press = if (actions) Modifier
        .onPreviewKeyEvent { e ->
            if (e.key == Key.Menu && e.type == KeyEventType.KeyUp) { sheet = true; true } else e.key == Key.Menu
        }
        .combinedClickable(interactionSource = pressSource, indication = androidx.compose.material3.ripple(), onClick = { tappedImpression(ctx, item); onClick() }, onLongClick = { sheet = true }, onLongClickLabel = tr(R.string.watch_later_or_favorite, "Watch later or Favorite"))
    else Modifier.clickable(interactionSource = pressSource, indication = androidx.compose.material3.ripple(), onClick = onClick)
    if (sheet) PosterActionsSheet(item) { sheet = false }
    if (actions && progress == null && LocalHomeImpressions.current) HomeImpression(item)
    Column((modifier ?: Modifier.width(w)).yuEntrance("poster_" + item.key).yuPressScale(pressSource).clip(yuRound(14)).then(press).testTag("online_poster").feedCard("poster", item.key).padding(bottom = 10.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(if (horizontal) 16f / 9f else 2f / 3f).clip(yuRound(14))) {
            PosterImage(item.posterUrl, item.posterHeaders, Modifier.fillMaxSize())
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(28.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.35f)))))
            PosterTags(item, compact = true, onVersion = { want -> dev.asfakul.yumeiro.online.VersionHint.set(item.url, want); onClick() })
            dev.asfakul.yumeiro.ui.screens.library.SourceMark(item.api)
            dev.asfakul.yumeiro.ui.components.ScoreBadge(item.score, Modifier.align(Alignment.TopEnd).padding(top = 24.dp))
            val ageFlow = remember(item.api, item.url) { dev.asfakul.yumeiro.online.meta.TitleFacts.observeAge(item.api, item.url) }
            val age by ageFlow.collectAsState(initial = null)
            val titlePrefs by dev.asfakul.yumeiro.online.meta.TitlePagePrefs.state.collectAsState()
            if (titlePrefs.ageRating) age?.let {
                Box(Modifier.align(Alignment.BottomStart).padding(4.dp)) { AgeBadge(it) }
            }
            PosterMark(mark, Modifier.align(Alignment.BottomEnd).padding(bottom = if (progress != null && progress > 0f) 3.dp else 0.dp), interested = actions && item.isInterested())
            if (actions && LocalQuickHide.current && !dev.asfakul.yumeiro.ui.tv.LocalTvMode.current) QuickHideX(item, Modifier.align(Alignment.BottomStart))
            if (progress != null && progress > 0f) {
                Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = 0.25f))) {
                    Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(3.dp).background(SpotifyGreen))
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        // Round 8: the title always takes exactly two lines (minLines = maxLines = 2) and the meta
        // line is always there, so every card in a shelf / grid row has the same height. Before, a
        // long title made its card taller than its neighbours and the whole shelf jumped while
        // scrolling sideways.
        Text(item.name.replace('\n', ' '), color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 15.sp)
        // GROUP G1: the type already sits on the poster as a chip; the line under the name no longer repeats it.
        val sub = posterSubline(item, showSource)
        // Group W (B12): the line is always laid out (blank when there is nothing to say), so a card without one is
        // not 13 dp shorter than its neighbours and the skeleton below matches every card exactly.
        if (showSource && item.api.isNotBlank()) Row(verticalAlignment = Alignment.CenterVertically) {
            // R28 item 22: where the title is from, with that source's logo (same line height as before).
            ExtensionLogo(item.api, 12.dp)
            Spacer(Modifier.width(4.dp))
            Text(sub.ifEmpty { " " }, color = TextTertiary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("online_poster_sub"))
        } else Text(sub.ifEmpty { " " }, color = TextTertiary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = if (sub.isNotEmpty()) Modifier.testTag("online_poster_sub") else Modifier)
    }
}

/**
 * Group W (B12): a [PosterCard] stand-in with the card's exact size (same poster ratio, the same two title lines
 * and meta line laid out with the same text styles), so a shelf keeps its height from first frame to loaded.
 */
@Composable
internal fun PosterCardSkeleton(width: Dp? = 116.dp, modifier: Modifier = Modifier, still: Boolean = false) {
    // [width] null = the cell's width (grids); [still] = no shimmer (an error card drawn over the reserved space).
    val block: Modifier.(Int) -> Modifier = { r -> if (still) this else this.shimmer(yuRound(r)) }
    Column((if (width == null) modifier.fillMaxWidth() else modifier.width(width)).padding(bottom = 10.dp).testTag("poster_skeleton")) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).block(14))
        Spacer(Modifier.height(6.dp))
        Box {
            Text(SpacerLine, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, minLines = 2, maxLines = 2, lineHeight = 15.sp, color = Color.Transparent)
            Column(Modifier.matchParentSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.fillMaxWidth(0.9f).height(11.dp).block(6))
                Box(Modifier.fillMaxWidth(0.6f).height(11.dp).block(6))
            }
        }
        Text(SpacerLine, fontSize = 10.sp, maxLines = 1, color = Color.Transparent)
    }
}

/** Group W (B12): a shelf's poster row while it loads: [count] skeleton cards, the loaded row's exact height. */
@Composable
internal fun ShelfPostersSkeleton(width: Dp = 112.dp, count: Int = 6, still: Boolean = false) {
    // A still lazy row (like the loaded one) so the last cards keep their full size instead of being squeezed.
    LazyRow(
        Modifier.fillMaxWidth().testTag("poster_row_skeleton"), contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), userScrollEnabled = false,
    ) { items(count) { PosterCardSkeleton(width, still = still) } }
}

/**
 * GROUP G1: the small line under a card's name. The type is left out when the poster already shows it as a chip
 * (a TYPE release tag), so "Anime" is not written twice; the source name stays when asked for. Pure.
 */
internal fun posterSubline(item: OnlineItem, showSource: Boolean): String {
    val chip = item.tags.any { it.kind == dev.asfakul.yumeiro.online.ReleaseTags.Kind.TYPE }
    return listOfNotNull(item.type?.takeIf { it.isNotBlank() && !chip }, if (showSource) item.api.takeIf { it.isNotBlank() } else null).joinToString(" · ")
}

@Composable
internal fun PosterRow(items: List<OnlineItem>, onClick: (OnlineItem) -> Unit, horizontal: Boolean = false, showSource: Boolean = false) {
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.testTag("online_row")) {
        itemsIndexed(items, key = { i, it -> "${i}_${it.key}" }) { _, it -> dev.asfakul.yumeiro.ui.feed.FeedSlot("row:${items.firstOrNull()?.key}") { PosterCard(it, onClick = { onClick(it) }, horizontal = horizontal, showSource = showSource) } }
    }
}

/**
 * Fixed grid of posters (no horizontal scrolling) for use inside a LazyColumn item.
 * Shows at most [rows] rows; the rest is reached through "See all".
 */
@Composable
internal fun PosterGrid(
    items: List<OnlineItem>,
    onClick: (OnlineItem) -> Unit,
    columns: Int = gridColumns(),
    rows: Int = 2,
    horizontal: Boolean = false,
    showSource: Boolean = false,
    progress: (OnlineItem) -> Float? = { null },
    padding: Dp = 16.dp,
) {
    val cols = if (horizontal) (columns - 1).coerceAtLeast(2) else columns
    val shown = if (rows > 0) items.take(cols * rows) else items
    Column(Modifier.fillMaxWidth().padding(horizontal = padding).testTag("online_grid"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        shown.chunked(cols).forEach { line ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                line.forEach { item ->
                    Box(Modifier.weight(1f)) {
                        PosterCard(item, onClick = { onClick(item) }, horizontal = horizontal, showSource = showSource, modifier = Modifier.fillMaxWidth(), progress = progress(item))
                    }
                }
                repeat(cols - line.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** 3 columns on phones, more on wide screens. */
@Composable
internal fun gridColumns(): Int {
    val w = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp
    return (w / 128).coerceIn(3, 8)
}

@Composable
internal fun PosterGridSkeleton(rows: Int = 2) {
    val cols = gridColumns()
    Column(Modifier.fillMaxWidth().testTag("online_row_skeleton")) {
        SkeletonBlock(140.dp, 14.dp, Modifier.padding(start = 16.dp, top = 14.dp, bottom = 10.dp))
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            repeat(rows) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    repeat(cols) {
                        Column(Modifier.weight(1f)) {
                            Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).shimmer(yuRound(14)))
                            Spacer(Modifier.height(6.dp))
                            SkeletonBlock(60.dp, 10.dp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SeeAllButton(onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.testTag("online_see_all")) {
        Text(stringResource(R.string.see_all), color = SpotifyGreen, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = SpotifyGreen, modifier = Modifier.size(18.dp))
    }
}

@Composable
internal fun PosterRowSkeleton(count: Int = 6) {
    // Group W (B12): the same card-sized placeholders as every shelf (the old ones were squeezed on narrow phones).
    Column(Modifier.fillMaxWidth().testTag("online_row_skeleton")) {
        SkeletonBlock(140.dp, 14.dp, Modifier.padding(start = 16.dp, bottom = 10.dp))
        ShelfPostersSkeleton(116.dp, count)
    }
}

@Composable
internal fun SectionHeader(title: String, subtitle: String? = null, modifier: Modifier = Modifier, trailing: @Composable () -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        // R28 item 21: a section title is a heading (TalkBack jumps by headings; same as YuSection on Home).
        Column(Modifier.weight(1f).semantics { heading() }) {
            Text(title, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            subtitle?.let { Text(it, color = TextTertiary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        trailing()
    }
}

@Composable
internal fun OnlineChip(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    FilterChip(
        selected = selected, onClick = onClick, modifier = modifier,
        label = { Text(label, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        colors = FilterChipDefaults.filterChipColors(
            containerColor = GlassFill, labelColor = TextSecondary,
            selectedContainerColor = SpotifyGreen, selectedLabelColor = OnAccent,
        ),
        border = null,
    )
}

/** Extension icon (from its repository) or a puzzle-piece fallback. */
@Composable
internal fun ExtensionIcon(icon: String?, size: Dp = 44.dp) {
    // Item 68 D: "Show provider logos" off shows the glyph.
    val showLogos by dev.asfakul.yumeiro.ui.components.ProviderLogoSettings.show.collectAsState()
    val url = icon.takeIf { showLogos }
    Box(Modifier.size(size).clip(yuRound(12)).background(GlassFill), contentAlignment = Alignment.Center) {
        if (url.isNullOrBlank()) Icon(Icons.Default.Extension, null, tint = SpotifyGreen, modifier = Modifier.size(size * 0.5f))
        else PosterImage(dev.asfakul.yumeiro.ui.components.LogoUrls.sized(url, 128), emptyMap(), Modifier.size(size * 0.7f).clip(yuRound(8)), Icons.Default.Extension)
    }
}

@Composable
internal fun Pill(text: String, color: Color = SpotifyGreen) {
    Surface(shape = CircleShape, color = color.copy(alpha = 0.16f)) {
        Text(text, color = color, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp), maxLines = 1)
    }
}

internal val WarnColor: Color @Composable @ReadOnlyComposable get() = dev.asfakul.yumeiro.ui.theme.WarnTone
internal val ErrorColor: Color @androidx.compose.runtime.Composable @androidx.compose.runtime.ReadOnlyComposable get() = dev.asfakul.yumeiro.ui.theme.DangerTone


/**
 * Round 13: an episode's thumbnail. The extension's picture, else one from the public catalogues
 * ([dev.asfakul.yumeiro.online.EpisodeStills]), else the series artwork dimmed with the episode
 * number on top, so a row never shows an empty box.
 */
@androidx.compose.runtime.Composable
internal fun EpisodeThumb(d: dev.asfakul.yumeiro.online.OnlineDetail, e: dev.asfakul.yumeiro.online.OnlineEpisode, stills: Map<String, String>?, modifier: Modifier = Modifier) {
    val own = dev.asfakul.yumeiro.online.EpisodeStills.imageFor(d, e, stills)
    androidx.compose.foundation.layout.Box(modifier) {
        if (own != null) {
            val context = LocalContext.current
            val key = "thumb|${d.api}|${d.url}|${e.season}|${e.episode}|$own"
            val cached by androidx.compose.runtime.produceState<Pair<Boolean, android.graphics.Bitmap?>>(false to null, key) {
                value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val bytes = dev.asfakul.yumeiro.storage.StorageRoot.readMirror(context, "thumbnails", key, image = true)
                    true to bytes?.let { android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size) }
                }
            }
            val bitmap = cached.second
            if (bitmap != null) androidx.compose.foundation.Image(bitmap.asImageBitmap(), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
            else if (cached.first) PosterImage(own, emptyMap(), Modifier.matchParentSize(), titleKey = key)
        }
        else {
            PosterImage(d.backgroundUrl ?: d.posterUrl, d.posterHeaders, Modifier.matchParentSize())
            androidx.compose.foundation.layout.Box(
                Modifier.matchParentSize().background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.45f)),
                contentAlignment = androidx.compose.ui.Alignment.BottomStart,
            ) {
                androidx.compose.material3.Text(
                    e.episode?.let { "E$it" } ?: "",
                    color = androidx.compose.ui.graphics.Color.White, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    fontSize = androidx.compose.ui.unit.TextUnit(13f, androidx.compose.ui.unit.TextUnitType.Sp),
                    modifier = Modifier.padding(6.dp),
                )
            }
        }
    }
}

/** A blank line that keeps a placeholder's text height (not shown, nothing to translate). */
private const val SpacerLine = " "

/** Item 58-F: on (Settings > Privacy > Quick hide on cards, off by default) where Home provides it. */
internal val LocalQuickHide = androidx.compose.runtime.staticCompositionLocalOf { false }

/**
 * Item 64: true only on Home's discovery rows. With Settings > Privacy > Auto-detect on (off by default), a card shown
 * there 5 times without a tap is marked "Non-interacted, low signal". Library, Downloads, History and Continue
 * watching never count (no provider there; a card with progress is skipped).
 */
internal val LocalHomeImpressions = androidx.compose.runtime.staticCompositionLocalOf { false }

/** Item 58-F: the small x on a Home card: Not interested in one tap, with Undo. */
@Composable
private fun QuickHideX(item: OnlineItem, modifier: Modifier) {
    val context = LocalContext.current
    val label = tr(R.string.fb_not_interested, "Not interested")
    Box(
        modifier.minimumInteractiveComponentSize().padding(4.dp).size(28.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color.Black.copy(alpha = 0.6f))
            .clickable(onClickLabel = label) {
                val before = dev.asfakul.yumeiro.intel.Interest.setMark(context, item.interestKind(), dev.asfakul.yumeiro.intel.TasteRefs.onlineKey(item.api, item.url), item.name, dev.asfakul.yumeiro.intel.Interest.State.NOT_INTERESTED)
                dev.asfakul.yumeiro.ui.components.AppMessages.undo(context, tr(R.string.fb_hidden, "Hidden from your feeds"), tr(R.string.hx_undo, "Undo")) {
                    dev.asfakul.yumeiro.intel.Interest.restore(context, before)
                }
            }
            .testTag("poster_quick_hide").semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(androidx.compose.material.icons.Icons.Default.Close, null, tint = Color.White, modifier = Modifier.size(16.dp)) }
}

/** Item 64: counts one Home impression of this card (off unless Auto-detect is on; never under Incognito). */
@Composable
private fun HomeImpression(item: OnlineItem) {
    val ctx = LocalContext.current
    androidx.compose.runtime.LaunchedEffect(item.api, item.url) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            if (dev.asfakul.yumeiro.intel.Interest.snapshot(ctx).autoDetect) {
                val t = item.interestTarget()
                dev.asfakul.yumeiro.intel.Interest.impression(ctx, t.kind, t.key, t.title)
            }
        }
    }
}

/** Item 64: a tap clears the card's impression count (only kept while Auto-detect is on). */
private fun tappedImpression(ctx: android.content.Context, item: OnlineItem) {
    if (!dev.asfakul.yumeiro.intel.Interest.state.value.autoDetect) return
    val t = item.interestTarget()
    runCatching { dev.asfakul.yumeiro.intel.Interest.impression(ctx, t.kind, t.key, t.title, tapped = true) }
}

internal fun mirrorArtwork(
    context: android.content.Context, folder: String, key: String, drawable: android.graphics.drawable.Drawable,
) {
    runCatching {
        if (dev.asfakul.yumeiro.storage.StorageRoot.rootUri(context) == null) return
        val image = (drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap ?: return
        if (image.width.toLong() * image.height > 2_000_000L) return
        val out = java.io.ByteArrayOutputStream()
        if (image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)) {
            dev.asfakul.yumeiro.storage.StorageRoot.mirrorTitle(context, folder, key, "image/png", out.toByteArray())
        }
    }.onFailure { android.util.Log.w("TitleArt", folder, it) }
}

@Composable
internal fun OfficialTitleLogo(logo: String, revision: Int, titleKey: String?) {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val request = androidx.compose.runtime.remember(context, logo, revision) {
        coil.request.ImageRequest.Builder(context).data(logo).allowHardware(false).apply {
            if (revision > 0) {
                memoryCachePolicy(coil.request.CachePolicy.WRITE_ONLY)
                diskCachePolicy(coil.request.CachePolicy.WRITE_ONLY)
            }
        }.build()
    }
    coil.compose.AsyncImage(
        model = request, onSuccess = { state ->
            scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                mirrorArtwork(context, "logos", titleKey ?: logo, state.result.drawable)
            }
        }, contentDescription = null, contentScale = androidx.compose.ui.layout.ContentScale.Fit,
        modifier = Modifier.fillMaxWidth().padding(top = 60.dp, start = 64.dp, end = 64.dp).height(64.dp).testTag("online_detail_logo"),
    )
}

private val LocalFullCover = androidx.compose.runtime.staticCompositionLocalOf<
    androidx.compose.runtime.MutableState<android.graphics.drawable.Drawable?>?> { null }

private fun exportCover(context: android.content.Context, image: android.graphics.drawable.Drawable, share: Boolean): android.net.Uri {
    val name = "YumePlus-${System.currentTimeMillis()}.png"
    fun write(stream: java.io.OutputStream) = stream.use {
        check(image.toBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
    }
    if (share) {
        val dir = java.io.File(context.cacheDir, "reader-pages/covers").apply { mkdirs() }
        dir.listFiles()?.filter { it.lastModified() < System.currentTimeMillis() - 86400000L }?.forEach { it.delete() }
        val file = java.io.File(dir, name)
        write(file.outputStream())
        return androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".files", file)
    }
    val resolver = context.contentResolver
    val values = android.content.ContentValues().apply {
        put("_display_name", name)
        put("mime_type", "image/png")
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            put("relative_path", "Pictures/YumePlus/")
            put("is_pending", 1)
        } else {
            @Suppress("DEPRECATION")
            val dir = java.io.File(android.os.Environment.getExternalStoragePublicDirectory("Pictures"), "YumePlus")
            dir.mkdirs()
            put("_data", java.io.File(dir, name).absolutePath)
        }
    }
    val uri = checkNotNull(resolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values))
    try {
        write(checkNotNull(resolver.openOutputStream(uri)))
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            values.clear()
            values.put("is_pending", 0)
            check(resolver.update(uri, values, null, null) > 0)
        }
        return uri
    } catch (failure: Throwable) {
        resolver.delete(uri, null, null)
        throw failure
    }
}
