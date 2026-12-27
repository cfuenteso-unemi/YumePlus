/*
 * Copyright (C) 2026 Yumeiro contributors.
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 */
package dev.asfakul.yumeiro.ui.screens.online

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.online.AudioLanguages
import dev.asfakul.yumeiro.online.SourceDetails
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import dev.asfakul.yumeiro.ui.theme.yuRound

/** 22-Dec item 34 C: the source row's key facts as small pills (quality, language, Dub / Sub, size). */
@OptIn(ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun SourceBadgeRow(d: SourceDetails.Details, ink: Color, accent: Color, modifier: Modifier = Modifier, showQuality: Boolean = true) {
    val badges = SourceDetails.badges(if (showQuality) d else d.copy(quality = null))
    if (badges.isEmpty()) return
    FlowRow(modifier.padding(top = 4.dp).testTag("source_badges"), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        badges.forEachIndexed { i, b -> SourcePill(b, if (i == 0 && d.quality != null && showQuality) accent else ink) }
    }
}

@Composable
private fun SourcePill(text: String, tone: Color) {
    Text(
        text, color = tone, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
        modifier = Modifier.clip(yuRound(6)).background(tone.copy(alpha = 0.14f)).padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

/** 22-Dec item 34 B: the "i" at the edge of a source row (tapping the row itself plays it). */
@Composable
internal fun SourceInfoButton(tint: Color, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(40.dp).testTag("source_info")) {
        Icon(Icons.Outlined.Info, tr(R.string.r72_source_details, "Source details"), tint = tint, modifier = Modifier.size(20.dp))
    }
}

/**
 * 22-Dec item 34 B/D: Source details. The app's one modal (YuSheet), so playback goes on behind it. The name at the top,
 * the facts in a grid, then the link and Play. Fields a source doesn't give are left out.
 */
@OptIn(ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun SourceDetailsSheet(d: SourceDetails.Details, onDismiss: () -> Unit, onPlay: (() -> Unit)?) {
    val p = LocalMtPalette.current
    val context = LocalContext.current
    dev.asfakul.yumeiro.ui.components.YuSheet(onDismissRequest = onDismiss, modifier = Modifier.testTag("source_details_sheet")) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text(d.provider, color = p.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (d.rawName.isNotBlank() && d.rawName != d.provider) {
                Spacer(Modifier.padding(top = 4.dp))
                Text(d.rawName, color = p.textSecondary, fontSize = 12.sp, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("source_details_raw"))
            }
            Spacer(Modifier.padding(top = 14.dp))
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                facts(d).forEach { (label, value) -> FactCell(label, value) }
            }
            Spacer(Modifier.padding(top = 14.dp))
            Row(
                Modifier.fillMaxWidth().clip(yuRound(12)).background(p.textPrimary.copy(alpha = 0.06f)).padding(start = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(d.url, color = p.textSecondary, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).testTag("source_details_url"))
                IconButton(onClick = {
                    val cm = context.getSystemService(android.content.ClipboardManager::class.java)
                    cm?.setPrimaryClip(android.content.ClipData.newPlainText("link", d.url))
                    dev.asfakul.yumeiro.ui.components.AppMessages.success(context, tr(R.string.r72_link_copied, "Link copied"))
                }, modifier = Modifier.testTag("source_details_copy")) { Icon(Icons.Default.ContentCopy, tr(R.string.copy_2, "Copy"), tint = p.textSecondary, modifier = Modifier.size(18.dp)) }
            }
            if (onPlay != null) {
                Spacer(Modifier.padding(top = 16.dp))
                Button(
                    onClick = { onDismiss(); onPlay() }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("source_details_play"),
                    colors = ButtonDefaults.buttonColors(containerColor = p.accent), shape = yuRound(14),
                ) {
                    Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(6.dp))
                    Text(tr(R.string.r72_play_this_source, "Play this source"), fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun FactCell(label: String, value: String) {
    val p = LocalMtPalette.current
    Column(Modifier.clip(yuRound(12)).background(p.textPrimary.copy(alpha = 0.06f)).padding(horizontal = 12.dp, vertical = 8.dp).testTag("source_fact")) {
        Text(label, color = p.textSecondary, fontSize = 10.sp)
        Text(value, color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Label → value pairs for the grid, only those the source gave. */
internal fun facts(d: SourceDetails.Details): List<Pair<String, String>> = mediaFacts(d) + releaseFacts(d)

private fun mediaFacts(d: SourceDetails.Details): List<Pair<String, String>> = buildList {
    d.quality?.let { add(tr(R.string.r72_sd_quality, "Quality") to it) }
    d.size?.let { add(tr(R.string.r72_sd_size, "Size") to it) }
    if (d.languages.isNotEmpty()) add(tr(R.string.r72_sd_languages, "Languages") to d.languages.joinToString("  ") { c -> listOfNotNull(SourceDetails.flag(c), AudioLanguages.displayName(c)).joinToString(" ") })
    if (d.multiAudio) add(tr(R.string.r72_sd_audio_tracks, "Audio tracks") to tr(R.string.multi_audio, "Multi audio"))
    d.kind?.let { add(tr(R.string.r72_sd_version, "Version") to if (it == AudioLanguages.Kind.DUB) tr(R.string.r72_sd_dubbed, "Dubbed") else tr(R.string.r72_sd_subbed, "Subbed")) }
    d.videoCodec?.let { add(tr(R.string.r72_sd_codec, "Codec") to it) }
    d.sound?.let { add(tr(R.string.r72_sd_sound, "Sound") to it) }
    d.hdr?.let { add(tr(R.string.r72_sd_hdr, "HDR") to it) }
}

private fun releaseFacts(d: SourceDetails.Details): List<Pair<String, String>> = buildList {
    d.release?.let { add(tr(R.string.r72_sd_release, "Release") to it) }
    d.group?.let { add(tr(R.string.r72_sd_group, "Release group") to it) }
    d.seeders?.let { add(tr(R.string.r72_sd_seeders, "Seeders") to it.toString()) }
    d.format?.let { add(tr(R.string.r72_sd_format, "Format") to it) }
    d.via?.let { add(tr(R.string.r72_sd_from, "From extension") to it) }
    if (d.drm) add(tr(R.string.r72_sd_protection, "Protection") to "DRM")
}
