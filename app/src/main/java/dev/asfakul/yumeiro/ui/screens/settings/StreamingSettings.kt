/*
 * Copyright (C) 2026 Yumeiro contributors.
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 */
package dev.asfakul.yumeiro.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.online.StreamPrefs
import dev.asfakul.yumeiro.ui.screens.watch.WatchPrefs

/**
 * 22-Dec item 30: Settings → Video quality & playback → Streaming. Default quality, Sub / Dub, audio languages and
 * the other-extensions mode are in the card above; read-ahead (buffer) is in Video player; intro / outro skipping in
 * Subtitles & intros. This card holds how a source is chosen and replaced, autoplay, recaps and quality badges.
 */
@Composable
internal fun StreamingCard() {
    val context = LocalContext.current
    remember(context) { StreamPrefs.init(context); WatchPrefs.init(context); 0 }
    val pick by StreamPrefs.pick.collectAsState()
    val autoSwitch by StreamPrefs.autoSwitch.collectAsState()
    val recaps by StreamPrefs.skipRecap.collectAsState()
    val streamBadges by StreamPrefs.streamBadges.collectAsState()
    val posterBadges by StreamPrefs.posterBadges.collectAsState()
    val autoPlay by WatchPrefs.autoPlay.collectAsState()
    val autoNext by WatchPrefs.autoNext.collectAsState()
    GroupLabel(tr(R.string.r71_st_streaming, "Streaming"))
    SettingsCard {
        ChoiceRow(tr(R.string.r71_st_pick, "Starting a video"), "st_pick", StreamPrefs.Pick.entries, pick, { it.title }, { it.subtitle }) { StreamPrefs.setPick(context, it) }
        SettingsDivider()
        SettingsToggleRow(tr(R.string.r71_st_auto_switch, "Switch to the next source"),
            tr(R.string.r71_st_auto_switch_sub, "When a source fails, the next one plays by itself. Off: you pick the next one"),
            autoSwitch, { StreamPrefs.setAutoSwitch(context, it) }, "st_auto_switch")
        SettingsDivider()
        SettingsToggleRow(tr(R.string.r71_st_autoplay, "Autoplay"), tr(R.string.r71_st_autoplay_sub, "The video starts as soon as its page opens"),
            autoPlay, { WatchPrefs.setAutoPlay(context, it) }, "st_autoplay")
        SettingsDivider()
        SettingsToggleRow(tr(R.string.r71_st_auto_next, "Play the next episode"), tr(R.string.r71_st_auto_next_sub, "When an episode ends, the next one starts by itself"),
            autoNext, { WatchPrefs.setAutoNext(context, it) }, "st_auto_next")
        SettingsDivider()
        SettingsToggleRow(tr(R.string.r71_st_skip_recap, "Skip recaps too"), tr(R.string.r71_st_skip_recap_sub, "With Skip automatically on, “Previously on” recaps are skipped as well"),
            recaps, { StreamPrefs.setSkipRecap(context, it) }, "st_skip_recap")
        SettingsDivider()
        SettingsToggleRow(tr(R.string.r71_st_stream_badges, "Quality on sources"), tr(R.string.r71_st_stream_badges_sub, "1080p, 720p… on each source in the list"),
            streamBadges, { StreamPrefs.setStreamBadges(context, it) }, "st_stream_badges")
        SettingsDivider()
        SettingsToggleRow(tr(R.string.r71_st_poster_badges, "Quality on posters"), tr(R.string.r71_st_poster_badges_sub, "HD, CAM… on poster cards where the source gives it"),
            posterBadges, { StreamPrefs.setPosterBadges(context, it) }, "st_poster_badges")
    }
}
