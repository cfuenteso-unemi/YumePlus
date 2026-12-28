/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.watch

import dev.asfakul.yumeiro.ui.theme.pageBackground
import androidx.compose.ui.draw.scale
import androidx.compose.foundation.selection.toggleable
import dev.asfakul.yumeiro.l10n.tr
import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.R
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.filled.Download

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.outlined.Info
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import dev.asfakul.yumeiro.ui.components.GlassOutlinedButton as OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.ui.components.SkeletonBlock
import dev.asfakul.yumeiro.ui.components.shimmer
import dev.asfakul.yumeiro.ui.screens.online.PosterImage
import dev.asfakul.yumeiro.ui.theme.AccentSecondary
import dev.asfakul.yumeiro.ui.theme.DarkBackground
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.OnAccent
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import dev.asfakul.yumeiro.ui.theme.DisplayFace
import dev.asfakul.yumeiro.youtube.YtItem
import dev.asfakul.yumeiro.youtube.YtWatch
import dev.asfakul.yumeiro.youtube.formatYtDuration
import dev.asfakul.yumeiro.youtube.formatYtViews
import dev.asfakul.yumeiro.ui.theme.yuRound

// region shared watch-page building blocks

/**
 * Page shown before the player is ready: a 16:9 "screen" (blurred artwork + status) on top and
 * the details below. Once the stream starts, the real player docks into the same spot, so the
 * page doesn't jump.
 */
@Composable
fun WatchScaffold(
    backdrop: String?,
    backdropHeaders: Map<String, String> = emptyMap(),
    onBack: () -> Unit,
    screen: @Composable BoxScope.() -> Unit,
    tag: String = "watch_scaffold",
    backEnabled: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    BackHandler(enabled = backEnabled, onBack = onBack)
    // This page is drawn inside the dark player layer; only the 16:9 video area stays dark. The
    // app bar and details use the user's theme (as the docked watch page does), so a light theme
    // no longer flashes a dark page while a stream is being found.
    val app = dev.asfakul.yumeiro.ui.theme.LocalAppPalette.current ?: dev.asfakul.yumeiro.ui.theme.LocalMtPalette.current
    // r72 (TV): on a wide screen (TV, landscape phone) a full-width 16:9 area is as tall as the screen, so the details
    // under it had no room and "Pick a source below" pointed at nothing. There the video area fills the page, as the
    // player itself does in landscape (no docked watch page), and [screen] shows its full form ([LocalWatchWide]).
    val config = androidx.compose.ui.platform.LocalConfiguration.current
    val wide = config.screenWidthDp > config.screenHeightDp
    Column(
        Modifier.fillMaxSize().background(app.background).statusBarsPadding()
            .clickable(remember { MutableInteractionSource() }, null) {}
            .testTag(tag)
    ) {
        // Same app bar as the docked player, so nothing jumps when the stream starts.
        dev.asfakul.yumeiro.ui.theme.AppThemeLayer { PlayerBrandBar(onMinimize = onBack, onClose = onBack, minimizeLabel = tr(R.string.back, "Back")) }
        Box(Modifier.fillMaxWidth().then(if (wide) Modifier.weight(1f) else Modifier.aspectRatio(16f / 9f)).background(Color.Black)) {
            if (backdrop != null) {
                dev.asfakul.yumeiro.ui.screens.online.SoftBackdrop(backdrop, backdropHeaders, Modifier.fillMaxSize(), landscape = true)
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)))
            } else {
                Box(Modifier.fillMaxSize().shimmer(yuRound(0)))
            }
            androidx.compose.runtime.CompositionLocalProvider(LocalWatchWide provides wide) { screen() }
        }
        if (!wide) Box(Modifier.fillMaxWidth().weight(1f)) {
            dev.asfakul.yumeiro.ui.theme.AppThemeLayer {
                Column(Modifier.fillMaxSize().pageBackground()) { content() }
            }
        }
    }
}

/** r72 (TV): true inside [WatchScaffold]'s video area when the page is wide and shows no details under it. */
val LocalWatchWide = androidx.compose.runtime.staticCompositionLocalOf { false }

/** Height of [PlayerBrandBar]; the docked player and the loading watch page share it. */
val PlayerBrandBarHeight = 52.dp

/**
 * App bar above the docked player on every watch page: minimize (chevron), the Yumeiro logo and
 * wordmark, and close. Uses the current (app) theme, so it matches Settings → Appearance.
 */
@Composable
fun PlayerBrandBar(
    onMinimize: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    minimizeLabel: String = tr(R.string.minimize_player, "Minimize player"),
    /** forkbycarl PLAYER-1: opens the title page (the player goes to its small window); null hides the button. */
    onOpenTitle: (() -> Unit)? = null,
) {
    val p = dev.asfakul.yumeiro.ui.theme.LocalMtPalette.current
    val brush = remember(p.textPrimary, p.accentBright) { Brush.linearGradient(listOf(p.textPrimary, p.accentBright)) }
    Row(
        modifier.fillMaxWidth().height(PlayerBrandBarHeight).padding(horizontal = 4.dp).testTag("player_brand_bar"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onMinimize, modifier = Modifier.testTag("player_brand_minimize")) {
            Icon(Icons.Default.ExpandMore, minimizeLabel, tint = TextPrimary, modifier = Modifier.size(28.dp))
        }
        androidx.compose.foundation.Image(
            painter = androidx.compose.ui.res.painterResource(dev.asfakul.yumeiro.R.drawable.ic_app_logo),
            contentDescription = null,
            modifier = Modifier.size(24.dp).clip(yuRound(7)),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            stringResource(R.string.app_name),
            style = androidx.compose.ui.text.TextStyle(brush = brush, fontFamily = dev.asfakul.yumeiro.ui.theme.Manrope, fontWeight = FontWeight.Bold, fontSize = 17.sp),
            maxLines = 1,
            modifier = Modifier.testTag("player_brand_name"),
        )
        Spacer(Modifier.weight(1f))
        if (onOpenTitle != null) {
            IconButton(onClick = onOpenTitle, modifier = Modifier.testTag("watch_open_title")) {
                Icon(Icons.Outlined.Info, "Ver ficha", tint = TextPrimary)
            }
        }
        IconButton(onClick = onClose, modifier = Modifier.testTag("watch_close")) {
            Icon(Icons.Default.Close, stringResource(R.string.close_player), tint = TextPrimary)
        }
    }
}

/** Spinner + status line centred in the 16:9 screen. */
@Composable
fun BoxScope.WatchScreenStatus(text: String, onCancel: (() -> Unit)? = null, tag: String = "watch_status", overline: String? = null) {
    Column(Modifier.align(Alignment.Center).testTag(tag), horizontalAlignment = Alignment.CenterHorizontally) {
        dev.asfakul.yumeiro.ui.components.YuLoader(size = 48.dp, color = SpotifyGreen)
        Spacer(Modifier.height(10.dp))
        if (overline != null) {
            Text(overline, color = SpotifyGreen, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp, modifier = Modifier.testTag("watch_status_kind"))
            Spacer(Modifier.height(2.dp))
        }
        Text(text, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        if (onCancel != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.cancel), color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp,
                modifier = Modifier.clip(CircleShape).clickable(onClick = onCancel).padding(horizontal = 12.dp, vertical = 4.dp)
                    .testTag("watch_cancel"),
            )
        }
    }
}

/** Error in the 16:9 screen. */
@Composable
fun BoxScope.WatchScreenError(message: String, onRetry: () -> Unit, onClose: () -> Unit, tag: String = "watch_error") {
    Column(Modifier.align(Alignment.Center).padding(horizontal = 24.dp).testTag(tag), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Default.ErrorOutline, null, tint = dev.asfakul.yumeiro.ui.theme.WarnTone, modifier = Modifier.size(28.dp))
        Spacer(Modifier.height(6.dp))
        Text(message, color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(4.dp))
        val tip = remember(message) { dev.asfakul.yumeiro.ui.components.ErrorHelp.suggestionsFor(message).firstOrNull() }
        if (tip != null) Text(stringResource(R.string.tip, tip), color = dev.asfakul.yumeiro.ui.theme.LocalMtPalette.current.accent, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("error_tip"))
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = onClose) { Text(stringResource(R.string.close), color = Color.White) }
            Button(onClick = onRetry, colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = OnAccent)) { Text(stringResource(R.string.try_again)) }
        }
    }
}

/** What is opening — the watch page skeleton is shaped after the page that will appear. */
enum class WatchKind {
    MOVIE, SERIES, GENERIC,
    /** Round 13: a direct video (a file or stream link): only the player is coming. */
    DIRECT,
    /** Round 13: a title that opens its own page (poster, info, episodes) before playback. */
    PAGE,
    /** Round 2: not known yet whether a page or the player comes next: one neutral loader. */
    NEUTRAL;

    companion object {
        private val MEDIA_URL = Regex("""\.(m3u8|mpd|mp4|mkv|webm|mov|avi|ts|flv)(\?|#|$)""", RegexOption.IGNORE_CASE)

        /**
         * Round 13: the skeleton for a tap, from the link itself, the content type and what this
         * source did the last time ([opensPage] = the same source and type opened a title page).
         */
        fun forOpening(type: String?, url: String, opensPage: Boolean?): WatchKind {
            // Round 2, order 3: the type-based guess showed a film or player skeleton before a page
            // (and the reverse) on a source's first taps. Only certain facts pick a shape now: a
            // media link or live channel plays directly; otherwise [opensPage] must come from the
            // same source + type behaving the same way twice in a row (OpeningKinds). Anything
            // else gets the neutral loader.
            val t = type?.lowercase().orEmpty()
            if (MEDIA_URL.containsMatchIn(url) || "live" in t || t == "direct") return DIRECT
            return when (opensPage) {
                true -> if (of(type) == SERIES) SERIES else PAGE
                false -> DIRECT
                null -> NEUTRAL
            }
        }

        /** From an extension's content type ("Movie", "AnimeMovie", "TvSeries", "Anime", "OVA"…). */
        fun of(type: String?): WatchKind {
            val t = type?.lowercase()?.replace(" ", "")?.replace("_", "") ?: return GENERIC
            return when {
                "movie" in t || t == "film" || t == "documentary" || t == "torrent" -> MOVIE
                "series" in t || "anime" in t || t == "ova" || "drama" in t || "cartoon" in t || t == "tv" || "show" in t -> SERIES
                else -> GENERIC
            }
        }
    }
}

/**
 * Skeleton for the watch page, shaped after what loads: a film gets synopsis, cast and
 * "More like this" posters; a series / anime gets season tabs and episode rows (the old single
 * skeleton showed episode rows under a movie).
 */
@Composable
fun WatchDetailsSkeleton(kind: WatchKind, modifier: Modifier = Modifier) {
    when (kind) {
        WatchKind.GENERIC -> WatchDetailsSkeleton(modifier = modifier)
        // Neither a page layout nor player controls: two soft lines, fits both flows.
        WatchKind.NEUTRAL -> Column(modifier.fillMaxWidth().padding(16.dp).testTag("watch_skeleton_neutral"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SkeletonBlock(width = 200.dp, height = 12.dp)
            SkeletonBlock(width = 140.dp, height = 12.dp)
        }
        WatchKind.DIRECT -> Column(modifier.fillMaxWidth().padding(16.dp).testTag("watch_skeleton_direct"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                repeat(4) { SkeletonBlock(width = 40.dp, height = 40.dp, shape = CircleShape) }
            }
            SkeletonBlock(width = 180.dp, height = 12.dp)
            SkeletonBlock(width = 120.dp, height = 12.dp)
        }
        WatchKind.PAGE -> Column(modifier.fillMaxWidth().padding(16.dp).testTag("watch_skeleton_page"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                SkeletonBlock(width = 104.dp, height = 152.dp, shape = yuRound(12))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SkeletonBlock(width = 170.dp, height = 18.dp)
                    SkeletonBlock(width = 120.dp, height = 12.dp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { repeat(3) { SkeletonBlock(width = 48.dp, height = 20.dp, shape = yuRound(6)) } }
                    Spacer(Modifier.height(6.dp))
                    SkeletonBlock(width = 132.dp, height = 40.dp, shape = CircleShape)
                }
            }
            repeat(3) { SkeletonBlock(width = null, height = 12.dp) }
            Spacer(Modifier.height(4.dp))
            repeat(3) { WatchRowSkeleton() }
        }
        WatchKind.MOVIE -> Column(modifier.fillMaxWidth().padding(16.dp).testTag("watch_skeleton_movie"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(3) { SkeletonBlock(width = 56.dp, height = 22.dp, shape = yuRound(6)) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SkeletonBlock(width = 132.dp, height = 40.dp, shape = CircleShape)
                repeat(3) { SkeletonBlock(width = 40.dp, height = 40.dp, shape = CircleShape) }
            }
            Spacer(Modifier.height(2.dp))
            repeat(3) { SkeletonBlock(width = null, height = 12.dp) }
            SkeletonBlock(width = 210.dp, height = 12.dp)
            Spacer(Modifier.height(6.dp))
            SkeletonBlock(width = 90.dp, height = 14.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                repeat(5) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SkeletonBlock(width = 52.dp, height = 52.dp, shape = CircleShape)
                        SkeletonBlock(width = 44.dp, height = 9.dp)
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            SkeletonBlock(width = 120.dp, height = 14.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                repeat(4) { SkeletonBlock(width = 96.dp, height = 144.dp, shape = yuRound(12)) }
            }
        }
        WatchKind.SERIES -> Column(modifier.fillMaxWidth().padding(16.dp).testTag("watch_skeleton_series"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(2) { SkeletonBlock(width = 64.dp, height = 28.dp, shape = CircleShape) }
                Spacer(Modifier.weight(1f))
                SkeletonBlock(width = 92.dp, height = 28.dp, shape = CircleShape)
            }
            SkeletonBlock(width = null, height = 12.dp)
            SkeletonBlock(width = 230.dp, height = 12.dp)
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(4) { SkeletonBlock(width = 78.dp, height = 32.dp, shape = yuRound(10)) }
            }
            Spacer(Modifier.height(2.dp))
            repeat(5) { WatchRowSkeleton() }
        }
    }
}

/** Skeleton of the details area (title, meta, actions, text, list). */
@Composable
fun WatchDetailsSkeleton(rows: Int = 5, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(16.dp).testTag("watch_skeleton"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SkeletonBlock(width = null, height = 22.dp)
        SkeletonBlock(width = 200.dp, height = 14.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(4) { SkeletonBlock(width = 74.dp, height = 30.dp, shape = CircleShape) }
        }
        Spacer(Modifier.height(2.dp))
        SkeletonBlock(width = null, height = 12.dp)
        SkeletonBlock(width = null, height = 12.dp)
        SkeletonBlock(width = 240.dp, height = 12.dp)
        Spacer(Modifier.height(6.dp))
        repeat(rows) { WatchRowSkeleton() }
    }
}

@Composable
fun WatchRowSkeleton() {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        SkeletonBlock(width = 148.dp, height = 84.dp, shape = yuRound(12))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SkeletonBlock(width = null, height = 14.dp)
            SkeletonBlock(width = 120.dp, height = 12.dp)
            SkeletonBlock(width = 80.dp, height = 10.dp)
        }
    }
}

@Composable
fun WatchTitle(title: String, overline: String? = null, meta: String? = null) {
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp)) {
        if (overline != null) {
            Text(overline.uppercase(), color = SpotifyGreen, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp, maxLines = 1)
            Spacer(Modifier.height(4.dp))
        }
        // R28 item 29: one line with an ellipsis, so the actions and sources below never move with the title's
        // length; a tap shows the whole title (and folds it again). The full text stays in the semantics for TalkBack.
        var expanded by remember(title) { mutableStateOf(false) }
        Text(
            title, color = TextPrimary, fontFamily = dev.asfakul.yumeiro.ui.theme.Manrope, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, lineHeight = 24.sp,
            maxLines = if (expanded) 6 else 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth()
                .clickable(onClickLabel = if (expanded) tr(R.string.show_less, "Show less") else tr(R.string.show_the_whole_title, "Show the whole title")) { expanded = !expanded }
                .animateContentSize(dev.asfakul.yumeiro.ui.components.YuMotion.move(dev.asfakul.yumeiro.ui.components.reducedMotion()))
                .testTag("watch_title"),
        )
        if (!meta.isNullOrBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(meta, color = TextTertiary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** r32 item 20: one segment of the player's full-width action bar (see WatchActionBar). */
@Composable
fun androidx.compose.foundation.layout.RowScope.WatchAction(icon: ImageVector, label: String, tag: String, highlighted: Boolean = false, onClick: () -> Unit) =
    WatchBarSegment(icon, label, tag, active = highlighted, onClick = onClick)

/** r32 item 20: the actions under a player share the one full-width segmented bar. */
@Composable
fun WatchActionsRow(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) =
    WatchActionBar(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), content)

/** Collapsible description card ("…more"). */
@Composable
fun WatchDescription(text: String, header: String? = null) {
    if (text.isBlank() && header.isNullOrBlank()) return
    var open by rememberSaveable(text) { mutableStateOf(false) }
    Surface(
        shape = yuRound(18), color = GlassFill,
        modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(yuRound(18))
            .clickable { open = !open }.animateContentSize().testTag("watch_description"),
    ) {
        Column(Modifier.padding(14.dp)) {
            if (!header.isNullOrBlank()) {
                Text(header, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                if (text.isNotBlank()) Spacer(Modifier.height(4.dp))
            }
            if (text.isNotBlank()) {
                Text(text, color = TextSecondary, fontSize = 13.sp, lineHeight = 19.sp, maxLines = if (open) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis)
            }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End) {
                Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore, if (open) tr(R.string.less, "Less") else tr(R.string.more, "More"), tint = TextTertiary, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
fun WatchSectionLabel(title: String, trailing: String? = null) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 8.dp), verticalAlignment = Alignment.Bottom) {
        Text(title, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            Text(trailing, color = TextTertiary, fontSize = 12.sp, modifier = Modifier.padding(bottom = 1.dp))
        }
    }
}

// endregion

// region YouTube

/** YouTube-style details under the docked player: title, channel, actions, description, Up next. */
@Composable
fun YouTubeWatchPanel(onPlay: (YtItem) -> Unit, modifier: Modifier = Modifier, onOpenChannel: ((url: String, name: String) -> Unit)? = null) {
    val st by YtWatch.state.collectAsState()
    val state = st ?: return
    val context = LocalContext.current
    val item = state.item
    val info = state.info
    var ytDownload by remember(item.id) { mutableStateOf(false) }
    var ytSave by remember(item.id) { mutableStateOf(false) }
    if (!item.music) dev.asfakul.yumeiro.ui.screens.youtube.YtSaveToPlaylistSheet(item, ytSave) { ytSave = false }
    if (ytDownload) dev.asfakul.yumeiro.ui.screens.online.YouTubeDownloadSheet(item) { ytDownload = false }
    LazyColumn(modifier.fillMaxSize().testTag("yt_watch_panel"), contentPadding = PaddingValues(bottom = 32.dp)) {
        item(key = "title") {
            val views = (info?.views ?: item.views).takeIf { it >= 0 }?.let { formatYtViews(it) }
            WatchTitle(
                title = info?.title ?: item.title,
                overline = if (item.music) tr(R.string.youtube_music, "YouTube Music") else if (item.live) tr(R.string.sports_live, "Live") else "YouTube",
                meta = listOfNotNull(views, info?.uploaded ?: item.uploaded, item.durationSec.takeIf { it > 0 }?.let { formatYtDuration(it) }, info?.category).joinToString(" · "),
            )
            PlaybackFactsRow()
        }
        item(key = "channel") {
            // BUG-2 (E1): the channel row opens the channel (it had no click).
            val chUrl = info?.channelUrl ?: item.channelUrl
            val chName = info?.channel ?: item.channel
            val open = if (chUrl != null && onOpenChannel != null) Modifier.clickable(onClickLabel = tr(R.string.open_channel, "Open channel")) { onOpenChannel(chUrl, chName) } else Modifier
            Row(Modifier.fillMaxWidth().then(open).testTag("yt_watch_channel").padding(start = 16.dp, end = 16.dp, top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                val avatar = info?.channelAvatar ?: item.channelAvatar
                Box(
                    Modifier.size(40.dp).clip(CircleShape).background(Brush.linearGradient(listOf(SpotifyGreen, AccentSecondary))),
                    contentAlignment = Alignment.Center,
                ) {
                    dev.asfakul.yumeiro.ui.components.LogoGlyph(dev.asfakul.yumeiro.ui.icons.HugeIcons.UserCircle, Color.White, 40.dp, fraction = 0.6f)
                    if (avatar != null) PosterImage(avatar, emptyMap(), Modifier.fillMaxSize())
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(info?.channel ?: item.channel, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val subs = info?.subscribers?.takeIf { it >= 0 }
                    if (subs != null) Text("${formatYtViews(subs).removeSuffix(" views")} subscribers", color = TextTertiary, fontSize = 12.sp, maxLines = 1)
                    else if (state.loading) SkeletonBlock(width = 90.dp, height = 10.dp)
                }
                // r36 B7 (#74-7): follow the channel without leaving the video.
                if (!item.music) dev.asfakul.yumeiro.ui.screens.youtube.YtSubscribeButton(chUrl, chName, avatar, Modifier.padding(start = 8.dp).testTag("yt_watch_subscribe"))
            }
        }
        item(key = "actions") {
            WatchActionsRow {
                val likes = info?.likes?.takeIf { it >= 0 }
                if (likes != null) WatchAction(Icons.Default.ThumbUp, formatYtViews(likes).removeSuffix(" views"), "yt_watch_likes") {}
                if (!item.music) WatchAction(Icons.AutoMirrored.Filled.PlaylistAdd, tr(R.string.save, "Save"), "yt_watch_save") { ytSave = true }
                if (!item.live) WatchAction(Icons.Default.Download, tr(R.string.download, "Download"), "yt_watch_download") { ytDownload = true }
                WatchAction(Icons.Default.Share, tr(R.string.share, "Share"), "yt_watch_share") {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "${item.title}\n${item.url}")
                    runCatching { context.startActivity(Intent.createChooser(send, tr(R.string.share_video, "Share video")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }
                WatchAction(Icons.Default.ContentCopy, tr(R.string.copy_link, "Copy link"), "yt_watch_copy") {
                    val cm = context.getSystemService(android.content.ClipboardManager::class.java)
                    cm?.setPrimaryClip(android.content.ClipData.newPlainText(tr(R.string.youtube_link, "YouTube link"), item.url))
                    dev.asfakul.yumeiro.ui.components.AppMessages.success(context, tr(R.string.link_copied, "Link copied"))
                }
                WatchAction(Icons.AutoMirrored.Filled.OpenInNew, tr(R.string.open_in_browser, "Open in browser"), "yt_watch_open") {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(item.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }
            }
        }
        item(key = "desc") {
            if (info == null && state.loading) {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SkeletonBlock(width = null, height = 12.dp); SkeletonBlock(width = null, height = 12.dp); SkeletonBlock(width = 200.dp, height = 12.dp)
                }
            } else if (info != null) {
                val watchTags = dev.asfakul.yumeiro.ui.components.rememberCleanGenres(info.tags)
                WatchDescription(info.description, header = watchTags.takeIf { it.isNotEmpty() }?.joinToString("  ") { "#" + it.replace(" ", "") })
            }
        }
        item(key = "upnext") {
            // r34 item 26: Autoplay next, beside Up next (same switch as Settings → YouTube).
            val autoNext by dev.asfakul.yumeiro.youtube.YtPrefs.autoNext.collectAsState()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { WatchSectionLabel(tr(R.string.up_next, "Up next"), if (state.related.isNotEmpty()) "${state.related.size} videos" else null) }
                Row(
                    Modifier.padding(end = 8.dp, top = 10.dp).clip(yuRound(20))
                        .toggleable(value = autoNext, role = androidx.compose.ui.semantics.Role.Switch) { dev.asfakul.yumeiro.youtube.YtPrefs.setAutoNext(context, it) }
                        .padding(start = 10.dp, end = 4.dp).testTag("yt_watch_autonext"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(tr(R.string.yt_set_autonext, "Autoplay next"), color = TextSecondary, fontSize = 12.sp)
                    Spacer(Modifier.width(6.dp))
                    androidx.compose.material3.Switch(checked = autoNext, onCheckedChange = null, colors = dev.asfakul.yumeiro.ui.theme.yumeSwitchColors(), modifier = Modifier.scale(0.8f))
                }
            }
        }
        // r36 B7: started from one of your playlists: its videos first, in order (Autoplay follows them).
        if (state.queue.isNotEmpty()) {
            val at = state.queue.indexOfFirst { it.id == item.id }
            item(key = "queue_head") { WatchSectionLabel(state.queueName, "${at + 1} / ${state.queue.size}") }
            items(state.queue.drop(at + 1), key = { "q_" + it.id }) { r -> RelatedRow(r) { onPlay(r) } }
        }
        if (state.loading) {
            items(6, key = { "yt_sk_$it" }) { Box(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) { WatchRowSkeleton() } }
        } else if (state.related.isEmpty()) {
            item(key = "norelated") { Text(stringResource(R.string.nothing_related_found_for_this_video), color = TextTertiary, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp)) }
        } else {
            items(state.related, key = { "rel_" + it.id }) { r -> RelatedRow(r) { onPlay(r) } }
        }
    }
}

@Composable
private fun RelatedRow(item: YtItem, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 6.dp).testTag("yt_watch_related"),
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.width(156.dp).aspectRatio(16f / 9f).clip(yuRound(12)).border(1.dp, dev.asfakul.yumeiro.ui.theme.PageInk.copy(alpha = 0.06f), yuRound(12))) {
            PosterImage(item.thumbnail, emptyMap(), Modifier.fillMaxSize(), Icons.Default.SmartDisplay)
            val badge = when { item.live -> "LIVE"; item.durationSec > 0 -> formatYtDuration(item.durationSec); else -> null }
            if (badge != null) Surface(
                shape = yuRound(6), color = if (item.live) dev.asfakul.yumeiro.ui.theme.LiveTone else Color.Black.copy(alpha = 0.75f),
                modifier = Modifier.align(Alignment.BottomEnd).padding(5.dp),
            ) { Text(badge, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)) }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(item.title, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(3.dp))
            Text(item.channel, color = TextTertiary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(item.views.takeIf { it >= 0 }?.let { formatYtViews(it) }, item.uploaded).joinToString(" · "), color = TextTertiary, fontSize = 11.sp, maxLines = 1)
        }
    }
}

/**
 * The YouTube watch page while the stream is still resolving (or failed). Hidden as soon as the
 * player opens; the docked player then reuses [YouTubeWatchPanel].
 */
@Composable
fun YouTubeWatchLayer(playerOpen: Boolean, onPlay: (YtItem) -> Unit, onOpenChannel: ((url: String, name: String) -> Unit)? = null) {
    val st by YtWatch.state.collectAsState()
    val state = st ?: return
    if (playerOpen) return
    val close = { dev.asfakul.yumeiro.youtube.YouTubePlayback.cancel(); YtWatch.end() }
    WatchScaffold(
        backdrop = state.item.thumbnail,
        onBack = close,
        tag = "yt_watch_loading",
        screen = {
            val err = state.error
            if (err != null) WatchScreenError(tr(R.string.youtube_couldnt_play_this_video, "YouTube couldn't play this video: %1\$s", err), onRetry = { onPlay(state.item) }, onClose = close)
            else WatchScreenStatus(if (state.item.live) tr(R.string.joining_the_live_stream, "Joining the live stream…") else tr(R.string.loading_video, "Loading video…"), onCancel = close)
        },
    ) {
        // BUG-2 (E6): the channel row works here too (loading or failed page), not only once the player opened.
        YouTubeWatchPanel(onPlay = onPlay, onOpenChannel = onOpenChannel?.let { open -> { url: String, name: String -> close(); open(url, name) } })
    }
}

// endregion

/**
 * Round 10: video size, length, audio language and file size of what is playing, read from the
 * player (extensions rarely send them). Whatever the stream doesn't carry gets a one-line notice
 * instead of silently missing.
 */
@Composable
fun PlaybackFactsRow(modifier: Modifier = Modifier, sourceAudio: String? = null, failed: Boolean = false) {
    val snap by dev.asfakul.yumeiro.player.PlaybackDiagnostics.state.collectAsState()
    // The stream's own audio tag wins; else what the source link's name says ("Dub · English").
    val f = remember(snap, sourceAudio) { dev.asfakul.yumeiro.player.PlaybackFacts.of(snap, sourceAudio) }
    Column(modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp).animateContentSize().testTag("watch_playback_facts")) {
        // META-1b: nothing is playing because no source worked; the facts will never come, so no placeholder.
        if (f.pending && (failed || snap.error != null)) return@Column
        if (f.pending) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                repeat(3) { SkeletonBlock(width = 64.dp, height = 22.dp) }
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.reading_video_details), color = TextTertiary, fontSize = 11.sp, maxLines = 1)
            }
            return@Column
        }
        val chips = listOfNotNull(
            f.resolution?.let { Icons.Default.HighQuality to it },
            f.duration?.let { Icons.Default.Schedule to it },
            f.audio?.let { Icons.Default.RecordVoiceOver to it },
            f.size?.let { Icons.Default.SdStorage to it },
        )
        if (chips.isNotEmpty()) androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            chips.forEach { (icon, label) ->
                Surface(shape = yuRound(8), color = dev.asfakul.yumeiro.ui.theme.PageInk.copy(alpha = 0.07f)) {
                    Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(icon, null, tint = SpotifyGreen, modifier = Modifier.size(13.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(label, color = dev.asfakul.yumeiro.ui.theme.PageInk.copy(alpha = 0.85f), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
            }
        }
        if (f.missing.isNotEmpty()) {
            if (chips.isNotEmpty()) Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.testTag("watch_facts_missing")) {
                Icon(androidx.compose.material.icons.Icons.Outlined.VisibilityOff, null, tint = TextTertiary, modifier = Modifier.size(13.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    tr(R.string.this_source_doesnt_share_its_x, "This source doesn't share its %1\$s.", joinNatural(f.missing)),
                    color = TextTertiary, fontSize = 11.sp, lineHeight = 14.sp,
                )
            }
        } else if (f.sizeEstimated) {
            Spacer(Modifier.height(4.dp))
            Text(stringResource(R.string.size_estimated_from_the_streams_bitrate), color = TextTertiary, fontSize = 10.sp)
        }
    }
}

internal fun joinNatural(parts: List<String>): String = when (parts.size) {
    0 -> ""
    1 -> parts[0]
    else -> parts.dropLast(1).joinToString(", ") + " or " + parts.last()
}
