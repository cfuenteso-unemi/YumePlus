/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.audiostory

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.vector.ImageVector
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.audiostory.AudioStoryRepository
import dev.asfakul.yumeiro.audiostory.Chapter
import dev.asfakul.yumeiro.audiostory.Engine
import dev.asfakul.yumeiro.audiostory.Story
import dev.asfakul.yumeiro.audiostory.StoryProvider
import dev.asfakul.yumeiro.data.model.AudioTrack
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.ui.components.DialogConfirmButton
import dev.asfakul.yumeiro.ui.components.DialogTone
import dev.asfakul.yumeiro.ui.components.Icon
import dev.asfakul.yumeiro.ui.components.LogoGlyph
import dev.asfakul.yumeiro.ui.components.LogoUrls
import dev.asfakul.yumeiro.ui.components.SkeletonList
import dev.asfakul.yumeiro.ui.components.TsukiDialog
import dev.asfakul.yumeiro.ui.components.YuSheet
import dev.asfakul.yumeiro.ui.theme.yuRound
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette

/** The language's own name for the filter ("বাংলা", "English"). */
internal fun languageName(code: String): String =
    java.util.Locale.forLanguageTag(code).let { it.getDisplayLanguage(it) }.replaceFirstChar { it.uppercase() }.ifBlank { code }

/** Archive and feed providers wear their bundled marks (Simple Icons, CC0); a website its own site icon. */
private fun bundledMark(p: StoryProvider): Pair<Int, Color>? = when (p.engine) {
    Engine.ARCHIVE -> R.drawable.ic_brand_archive to Color(0xFF2C2C2C)
    Engine.FEED -> R.drawable.ic_brand_rss to Color(0xFFF58220)
    else -> null
}

/** A provider's real logo: its bundled mark, else the site's icon (Google's favicon service, then /favicon.ico). */
@Composable
internal fun ProviderLogo(p: StoryProvider, size: Dp) {
    val pal = LocalMtPalette.current
    val mark = bundledMark(p)
    Box(
        Modifier.size(size).clip(CircleShape).background(mark?.second ?: Color.White).testTag("story_logo_${p.id}"),
        contentAlignment = Alignment.Center,
    ) {
        if (mark != null) {
            Icon(ImageVector.vectorResource(mark.first), p.name, tint = Color.White, modifier = Modifier.size(size * 0.6f))
            return@Box
        }
        val candidates = remember(p.site) { LogoUrls.candidates(null, p.site) }
        var attempt by remember(p.site) { mutableIntStateOf(0) }
        val url = candidates.getOrNull(attempt)
        if (url == null) { LogoGlyph(Icons.Default.Headphones, pal.accent, size); return@Box }
        coil.compose.AsyncImage(
            model = url, contentDescription = p.name, contentScale = ContentScale.Fit,
            modifier = Modifier.size(size * 0.72f),
            onSuccess = { st -> if (st.result.drawable.intrinsicWidth in 1..MIN_LOGO_PX) attempt++ },
            onError = { attempt++ },
        )
    }
}

private const val MIN_LOGO_PX = 15

@Composable
internal fun ProviderChip(p: StoryProvider, selected: Boolean, onClick: () -> Unit) {
    val pal = LocalMtPalette.current
    val shape = yuRound(18)
    Row(
        Modifier.height(34.dp).clip(shape)
            .background(if (selected) pal.accent.copy(alpha = 0.22f) else pal.glass, shape)
            .border(1.dp, if (selected) pal.accent else pal.textPrimary.copy(alpha = 0.07f), shape)
            .clickable(onClick = onClick).padding(start = 4.dp, end = 12.dp).testTag("story_provider_${p.id}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ProviderLogo(p, 26.dp)
        Spacer(Modifier.width(8.dp))
        Text(p.name, style = MaterialTheme.typography.labelLarge, color = pal.textPrimary, maxLines = 1)
    }
}

@Composable
internal fun StoryCard(s: Story, index: Int, onClick: () -> Unit) {
    val pal = LocalMtPalette.current
    Column(Modifier.clip(yuRound(12)).clickable(onClick = onClick).testTag("story_card_$index")) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(yuRound(12)).background(pal.surfaceContainerHigh), contentAlignment = Alignment.Center) {
            LogoGlyph(Icons.Default.Headphones, pal.textTertiary, 48.dp, fraction = 1f)
            coil.compose.AsyncImage(model = s.cover, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().aspectRatio(1f))
            if (s.durationSec > 0) {
                Text(
                    duration(s.durationSec), color = Color.White, style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).clip(yuRound(6)).background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 5.dp, vertical = 1.dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(s.title, color = pal.textPrimary, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (s.author.isNotBlank()) Text(s.author, color = pal.textSecondary, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** "1:02:03" / "8:52". */
internal fun duration(sec: Long): String {
    val h = sec / 3600; val m = (sec % 3600) / 60; val s = sec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/** A story's page: cover, who reads or wrote it, what it is about, and its chapters; Play starts the first. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun StorySheet(p: StoryProvider, s: Story, onPlay: (AudioTrack, List<AudioTrack>) -> Unit, onDismiss: () -> Unit) {
    val chapters by produceState<List<Chapter>?>(null, p.id, s.id) { value = AudioStoryRepository.chapters(p, s) }
    YuSheet(onDismissRequest = onDismiss, modifier = Modifier.testTag("story_sheet")) {
        StoryHead(p, s)
        val list = chapters
        when {
            list == null -> SkeletonList(rows = 4)
            list.isEmpty() -> Text(
                tr(R.string.r71_no_chapters, "This story has no playable audio right now."), color = LocalMtPalette.current.textSecondary,
                modifier = Modifier.padding(24.dp).testTag("story_no_chapters"),
            )
            else -> {
                val tracks = remember(list) { AudioStoryRepository.tracks(p, s, list) }
                DialogConfirmButton(
                    tr(R.string.r71_play_story, "Play"), onClick = { onPlay(tracks.first(), tracks); onDismiss() },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp).testTag("story_play"),
                )
                ChapterList(list) { i -> onPlay(tracks[i], tracks); onDismiss() }
            }
        }
    }
}

@Composable
private fun StoryHead(p: StoryProvider, s: Story) {
    val pal = LocalMtPalette.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        coil.compose.AsyncImage(
            model = s.cover, contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.size(96.dp).clip(yuRound(10)).background(pal.surfaceContainerHigh),
        )
        Column(Modifier.weight(1f)) {
            Text(s.title, color = pal.textPrimary, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (s.author.isNotBlank()) Text(s.author, color = pal.textSecondary, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                ProviderLogo(p, 18.dp)
                Spacer(Modifier.width(6.dp))
                Text(p.name, color = pal.textTertiary, style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
        }
    }
    if (s.description.isNotBlank()) {
        Text(
            s.description, color = pal.textSecondary, style = MaterialTheme.typography.bodySmall, maxLines = 4, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
    }
}

@Composable
private fun ChapterList(list: List<Chapter>, onPick: (Int) -> Unit) {
    val pal = LocalMtPalette.current
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp).testTag("story_chapters")) {
        itemsIndexed(list) { i, c ->
            Row(
                Modifier.fillMaxWidth().clickable { onPick(i) }.padding(horizontal = 20.dp, vertical = 10.dp).testTag("story_chapter_$i"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.PlayArrow, null, tint = pal.accent, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(12.dp))
                Text(c.title, color = pal.textPrimary, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (c.durationSec > 0) Text(duration(c.durationSec), color = pal.textTertiary, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

/** The age check before the 18+ section opens (Yumeiro's one dialog style, the 18+ "Heads up" tone). */
@Composable
internal fun AgeDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    TsukiDialog(
        onDismissRequest = onDismiss, tone = DialogTone.WARNING, modifier = Modifier.testTag("story_age_dialog"),
        title = { Text(tr(R.string.r71_age_title, "Are you 18 or older?")) },
        text = { Text(tr(R.string.r71_age_text, "The 18+ section has audio stories for adults only. Confirm only if you are 18 or older; you can turn adult stories off again in Story providers.")) },
        confirmButton = { DialogConfirmButton(tr(R.string.r71_age_yes, "I'm 18 or older"), onConfirm, Modifier.testTag("story_age_confirm")) },
        dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.testTag("story_age_cancel")) { Text(tr(R.string.r71_age_no, "Not now")) } },
    )
}
