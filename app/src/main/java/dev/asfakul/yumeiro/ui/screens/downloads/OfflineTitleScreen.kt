/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.downloads

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.DownloadDone
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.data.model.VideoItem
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.online.download.DownloadSettings
import dev.asfakul.yumeiro.online.download.OfflineMeta
import dev.asfakul.yumeiro.online.download.OnlineDownloads
import dev.asfakul.yumeiro.ui.screens.online.PosterImage
import dev.asfakul.yumeiro.ui.theme.DarkBackground
import dev.asfakul.yumeiro.ui.theme.GlassFill
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import dev.asfakul.yumeiro.ui.theme.yuRound
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Issue #62: a downloaded title's own page, from the Library's Downloaded shelf. It shows the title page's details
 * (saved on the phone, so it works offline) and the title's downloads; tapping one plays the saved file. When the
 * phone is online and an older download has no saved details yet, they are loaded once from the source.
 * The private vault's downloads never show here.
 */
@Composable
fun OfflineTitleScreen(
    api: String, titleUrl: String, title: String,
    onBack: () -> Unit, onPlayVideo: (VideoItem) -> Unit, onOpenOnline: (OnlineItem) -> Unit,
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { dev.asfakul.yumeiro.player.PlayerWarmup.start(context) } // r62 item 28a
    BackHandler(onBack = onBack)
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { OnlineDownloads.ensureLoaded(context); DownloadSettings.init(context) } }
    val all by dev.asfakul.yumeiro.online.download.PrivateDownloads.visibleState()
    val days by DownloadSettings.autoDeleteDays.collectAsState()
    val episodes = remember(all, api, titleUrl) { offlineEpisodes(all, api, titleUrl) }
    val online by dev.asfakul.yumeiro.network.Connectivity.online.collectAsState()
    val meta by produceState<OfflineMeta.Meta?>(null, api, titleUrl, online) {
        value = withContext(Dispatchers.IO) { OfflineMeta.get(context, api, titleUrl) ?: if (online) OfflineMeta.ensure(context, api, titleUrl) else null }
    }
    val images by produceState<Pair<String?, String?>>(null to null, api, titleUrl, meta) {
        val fallback = episodes.firstOrNull { !it.posterUrl.isNullOrBlank() }?.posterUrl
        value = withContext(Dispatchers.IO) {
            OfflineMeta.imageOrUrl(context, api, titleUrl, meta?.posterUrl ?: fallback) to
                OfflineMeta.imageOrUrl(context, api, titleUrl, meta?.backgroundUrl, backdrop = true)
        }
    }
    val headers = remember(episodes) { episodes.firstOrNull { it.posterHeaders.isNotEmpty() }?.posterHeaders.orEmpty() }
    // The last download deleted here: nothing left to show.
    var seen by remember { mutableStateOf(false) }
    LaunchedEffect(episodes.isEmpty(), all.isEmpty()) { if (episodes.isNotEmpty()) seen = true else if (seen) onBack() }
    val name = meta?.name ?: title
    val p = LocalMtPalette.current
    var plotOpen by rememberSaveable { mutableStateOf(false) }

    LazyColumn(Modifier.fillMaxSize().testTag("offline_title"), contentPadding = PaddingValues(bottom = 32.dp)) {
        item(key = "head") {
            Box(Modifier.fillMaxWidth().height(260.dp)) {
                PosterImage(images.second ?: images.first, headers, Modifier.fillMaxSize().testTag("offline_backdrop"))
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(listOf(DarkBackground.copy(alpha = 0.35f), DarkBackground.copy(alpha = 0.55f), DarkBackground)),
                    ),
                )
                IconButton(onClick = onBack, modifier = Modifier.padding(4.dp).testTag("offline_back")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), tint = TextPrimary)
                }
                Row(Modifier.align(Alignment.BottomStart).padding(horizontal = 16.dp), verticalAlignment = Alignment.Bottom) {
                    Box(Modifier.width(108.dp).aspectRatio(0.68f).clip(yuRound(12)).background(GlassFill)) {
                        PosterImage(images.first, headers, Modifier.fillMaxSize().testTag("offline_poster"))
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f).padding(bottom = 4.dp)) {
                        Text(name, color = TextPrimary, fontSize = 21.sp, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("offline_name"))
                        val facts = listOfNotNull(
                            meta?.year?.toString(), meta?.type, meta?.durationMin?.let { "$it min" }, meta?.contentRating,
                            meta?.score?.let { "★ " + String.format(java.util.Locale.US, "%.1f", it) },
                        )
                        if (facts.isNotEmpty()) Text(facts.joinToString("  ·  "), color = TextSecondary, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp).testTag("offline_facts"))
                        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.DownloadDone, null, tint = p.accent, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(tr(R.string.lib_downloaded_eps, "%1\$s downloaded", episodes.count { it.status == OnlineDownloads.Status.DONE }),
                                color = p.accent, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        }
        item(key = "about") {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                val tags = meta?.tags.orEmpty()
                if (tags.isNotEmpty()) Text(tags.take(6).joinToString("  ·  "), color = TextTertiary, fontSize = 12.sp, maxLines = 2,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(bottom = 8.dp).testTag("offline_tags"))
                val plot = meta?.plot
                if (plot != null) Text(
                    plot, color = TextSecondary, fontSize = 13.sp, lineHeight = 19.sp, maxLines = if (plotOpen) Int.MAX_VALUE else 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clip(yuRound(8)).clickable(role = Role.Button) { plotOpen = !plotOpen }.testTag("offline_plot"),
                ) else if (meta == null) Text(
                    tr(R.string.offline_details_later, "Details show here the next time you're online."),
                    color = TextTertiary, fontSize = 12.sp, modifier = Modifier.testTag("offline_no_meta"),
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        Modifier.clip(yuRound(20)).background(GlassFill)
                            .clickable(role = Role.Button) {
                                onOpenOnline(OnlineItem(name, titleUrl, api, meta?.posterUrl ?: episodes.firstOrNull()?.posterUrl, headers, meta?.type, year = meta?.year))
                            }
                            .padding(horizontal = 14.dp, vertical = 8.dp).testTag("offline_open_online"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, null, tint = TextPrimary, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(tr(R.string.offline_open_online, "Open online page"), color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                    Text(api, color = TextTertiary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        item(key = "eps_head") {
            Text(tr(R.string.episodes, "Episodes"), color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp))
        }
        items(episodes, key = { "oe_" + it.id }) { d ->
            Box(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) { DownloadRow(d, days, onPlayVideo) }
        }
    }
}

/** A title's downloads for its offline page, in episode order (pure; unit-tested). Vault items never show. */
internal fun offlineEpisodes(items: List<OnlineDownloads.Item>, api: String, titleUrl: String): List<OnlineDownloads.Item> =
    items.filter { !it.hidden && it.api == api && it.titleUrl == titleUrl }.sortedWith(compareBy({ it.order }, { it.createdAt }))
