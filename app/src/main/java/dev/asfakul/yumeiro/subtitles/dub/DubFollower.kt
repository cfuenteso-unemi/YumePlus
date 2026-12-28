/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.subtitles.dub

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import kotlinx.coroutines.delay

/**
 * r54 item 8 (D54-dub): tells [SubtitleDub] what the player is doing: the subtitle file that is on, the subtitle
 * delay, and whether it plays. Read on the main thread (the player's own), twice a second while the dub is on.
 */
@Composable
fun DubFollower(player: androidx.media3.common.Player, subs: List<MediaItem.SubtitleConfiguration>) {
    val context = LocalContext.current
    val on by SubtitleDub.on.collectAsState()
    val files by rememberUpdatedState(subs)
    LaunchedEffect(Unit) { SubtitleDub.load(context) }
    DisposableEffect(player) { onDispose { SubtitleDub.stop() } }
    LaunchedEffect(on, player) {
        do {
            // The dub's voice is mixed in Media3's audio sink; on the mpv engine it can't be heard, so say so plainly
            // instead of the passthrough message (22-Dec #1).
            if (on && player !is androidx.media3.exoplayer.ExoPlayer) {
                SubtitleDub.stop()
                SubtitleDub.fail(context.applicationContext,
                    tr(R.string.dub_needs_media3, "AI dub plays on the Media3 engine. Pick it in Settings › Quality and audio › Player engine"))
                break
            }
            SubtitleDub.playing = player.isPlaying
            SubtitleDub.setOffset(dev.asfakul.yumeiro.stream.SubtitleTiming.offsetUs / 1000)
            SubtitleDub.follow(context, if (on) DubFollow.sourceOf(player.currentTracks, files) else null)
            if (on) delay(500)
        } while (on)
    }
}

object DubFollow {
    /**
     * The subtitle file behind the text track that is on: matched by its label (how the player names loaded and
     * translated files), else the only file of that language. Null when no text track is on or it is inside the video.
     */
    fun sourceOf(tracks: Tracks, subs: List<MediaItem.SubtitleConfiguration>): SubtitleDub.Source? {
        val group = tracks.groups.firstOrNull { it.type == C.TRACK_TYPE_TEXT && it.isSelected }
        val format = group?.let { g -> (0 until g.length).firstOrNull { g.isTrackSelected(it) }?.let { g.getTrackFormat(it) } }
        return format?.let { f -> pick(f.label, f.language, subs.map { Triple(it.uri.toString(), it.label?.toString(), it.language) }) }
            ?.let { (uri, lang) -> SubtitleDub.Source(uri, lang?.takeIf { it != "und" }) }
    }

    /** Pure: (uri, language) of the file with [label], else the only one in [language]. [files] = (uri, label, language). */
    fun pick(label: String?, language: String?, files: List<Triple<String, String?, String?>>): Pair<String, String?>? {
        val byLabel = label?.let { l -> files.lastOrNull { it.second == l } }
        val byLang = files.filter { language != null && it.third == language }.singleOrNull()
        return (byLabel ?: byLang)?.let { it.first to it.third }
    }
}
