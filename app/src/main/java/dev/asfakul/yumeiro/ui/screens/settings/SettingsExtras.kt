/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.settings

import dev.asfakul.yumeiro.l10n.tr
import androidx.compose.ui.res.stringResource
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import dev.asfakul.yumeiro.ui.theme.GlassFill
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Coffee
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Language
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.BuildConfig
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.player.PlayerSettings
import dev.asfakul.yumeiro.ui.theme.BrandCyan
import dev.asfakul.yumeiro.ui.theme.BrandViolet
import dev.asfakul.yumeiro.ui.theme.DarkOutline
import dev.asfakul.yumeiro.ui.theme.DarkSurfaceContainerHigh
import dev.asfakul.yumeiro.ui.theme.DayPart
import dev.asfakul.yumeiro.ui.theme.OnAccent
import dev.asfakul.yumeiro.ui.theme.SpotifyGreen
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary
import dev.asfakul.yumeiro.ui.theme.ThemeMode
import dev.asfakul.yumeiro.ui.theme.ThemeSettings
import dev.asfakul.yumeiro.ui.theme.currentDayPart
import dev.asfakul.yumeiro.ui.theme.palette
import dev.asfakul.yumeiro.ui.theme.yuRound

object DeveloperInfo {
    val NAME: String get() = tr(R.string.asfakul_siam, "Asfakul Siam")
    const val HANDLE = "siamform"
    const val WEBSITE = dev.asfakul.yumeiro.notify.Reminders.WEBSITE_URL
    const val GITHUB = "https://github.com/siamform"
    const val SOURCE = "https://github.com/siamform/yumeiro"
}

@Composable
internal fun SettingsCard(content: @Composable () -> Unit) {
    // Same glass + moon hairline as the Settings home groups, so every page reads as one system.
    val shape = dev.asfakul.yumeiro.ui.theme.Yume.shapeLg
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = GlassFill),
        border = androidx.compose.foundation.BorderStroke(1.dp, dev.asfakul.yumeiro.ui.components.rememberMoonHairline()),
    ) { Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) { content() } }
}

@Composable
fun AppearanceSettingsCard() {
    val context = LocalContext.current
    remember(context) { ThemeSettings.init(context); ThemeSettings }
    val mode by ThemeSettings.mode.collectAsState()
    val amoled by ThemeSettings.amoled.collectAsState()
    val ambient by ThemeSettings.ambient.collectAsState()
    SettingsCard {
        ThemeMode.entries.forEach { m ->
            // r37 item 1: the Yumekage set gets its own heading, in the owner's order, after the core themes.
            if (m == ThemeMode.entries.first { it.yumekage }) {
                SettingsDivider()
                Text(tr(R.string.yk_set_title, "Yumekage themes"), color = TextPrimary, style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(top = 4.dp, bottom = 2.dp).testTag("theme_yumekage_head"))
            }
            Row(
                Modifier.fillMaxWidth().clip(yuRound(10))
                    .clickable { ThemeSettings.setMode(context, m) }
                    .padding(vertical = 4.dp)
                    .testTag("theme_${m.name.lowercase()}"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = mode == m, onClick = { ThemeSettings.setMode(context, m) },
                    colors = RadioButtonDefaults.colors(selectedColor = SpotifyGreen))
                Column(Modifier.weight(1f)) {
                    Text(m.label, color = TextPrimary, style = MaterialTheme.typography.titleMedium)
                    Text(m.description, color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                }
                // Each theme's own 夢色 scene, so the vibe is visible before choosing it.
                val preview = dev.asfakul.yumeiro.ui.theme.previewPaletteFor(m, androidx.compose.foundation.isSystemInDarkTheme(), dev.asfakul.yumeiro.ui.theme.LocalMtPalette.current)
                Box(
                    Modifier.padding(start = 8.dp).size(width = 36.dp, height = 48.dp).clip(yuRound(10))
                        .dreamScenePreview(preview)
                        .border(if (mode == m) 2.dp else 1.dp, if (mode == m) SpotifyGreen else TextPrimary.copy(alpha = 0.14f), yuRound(10)),
                )
            }
        }
        if (mode == ThemeMode.TIME) {
            Spacer(Modifier.height(8.dp))
            val now = currentDayPart()
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                DayPart.entries.forEach { part ->
                    val p = part.palette()
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier.size(34.dp).clip(CircleShape)
                                .background(Brush.linearGradient(listOf(p.background, p.accent)))
                                .then(if (part == now) Modifier.border(2.dp, SpotifyGreen, CircleShape) else Modifier),
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(part.label, color = if (part == now) SpotifyGreen else TextTertiary, fontSize = 10.sp, maxLines = 1)
                    }
                }
            }
        }
        SettingsDivider()
        AccentToneSection(mode)
        SettingsDivider()
        BackdropSettingsSection()
        SettingsDivider()
        // r73 item 53 (StreamLah #41): the opening animation, or straight to Home.
        val opening by dev.asfakul.yumeiro.ui.screens.splash.StartupAnimation.on.collectAsState()
        SettingsToggleRow(
            title = tr(R.string.opening_animation, "Opening animation"),
            subtitle = tr(R.string.opening_animation_desc, "Play YumePlus's logo animation when the app starts. Off opens straight on Home"),
            checked = opening,
            onCheckedChange = { dev.asfakul.yumeiro.ui.screens.splash.StartupAnimation.set(context, it) },
            testTag = "toggle_opening_animation",
        )
        SettingsDivider()
        SettingsToggleRow(
            title = tr(R.string.pure_black_amoled, "Pure black (AMOLED)"),
            subtitle = tr(R.string.use_true_black_backgrounds_in_dark, "Use true black backgrounds in dark themes"),
            checked = amoled,
            onCheckedChange = { ThemeSettings.setAmoled(context, it) },
            testTag = "toggle_amoled",
        )
        SettingsDivider()
        SettingsToggleRow(
            title = tr(R.string.ambient_colour_from_artwork, "Ambient colour from artwork"),
            subtitle = tr(R.string.tint_the_background_glow_with_the, "Tint the background glow with the colour of what's playing"),
            checked = ambient,
            onCheckedChange = { ThemeSettings.setAmbient(context, it) },
            testTag = "toggle_ambient",
        )
        SettingsDivider()
        // r41 item 64: a title's page, sheets and player take the poster's colours (contrast-solved).
        val posterOn by dev.asfakul.yumeiro.ui.theme.PosterTheme.enabled
        SettingsToggleRow(
            title = tr(R.string.r41_poster_colours, "Poster colours"),
            subtitle = tr(R.string.r41_poster_colours_desc, "A title's page, its sheets and the player take the colours of its poster. Text always stays readable"),
            checked = posterOn,
            onCheckedChange = {
                dev.asfakul.yumeiro.ui.components.FeatureNovelties.markSeen(context, dev.asfakul.yumeiro.ui.components.FeatureNovelty.POSTER_THEME)
                dev.asfakul.yumeiro.ui.theme.PosterTheme.set(context, it)
            },
            testTag = "toggle_poster_colours",
            showNew = dev.asfakul.yumeiro.ui.components.FeatureNovelties.hasUnseen(listOf(dev.asfakul.yumeiro.ui.components.FeatureNovelty.POSTER_THEME)),
        )
        SettingsDivider()
        // r72 item 43 A: title pages keep a source's full name as the site writes it (RawTitles).
        val profileId by dev.asfakul.yumeiro.profiles.Profiles.currentFlow.collectAsState()
        LaunchedEffect(profileId) { dev.asfakul.yumeiro.online.meta.TitlePagePrefs.init(context) }
        val titlePrefs by dev.asfakul.yumeiro.online.meta.TitlePagePrefs.state.collectAsState()
        SettingsToggleRow(
            title = tr(R.string.r72_raw_titles, "Show raw title names as given"),
            subtitle = tr(R.string.r72_raw_titles_desc, "Title pages keep the source's full name, with its season, part and audio notes, instead of the short TMDB name. Posters always show the source's name"),
            checked = titlePrefs.rawTitles,
            onCheckedChange = { v -> dev.asfakul.yumeiro.online.meta.TitlePagePrefs.update(context) { it.copy(rawTitles = v) } },
            testTag = "toggle_raw_titles",
        )
        SettingsDivider()
        SettingsToggleRow(
            title = tr(R.string.compact_text_and_corners, "Compact text and corners"),
            subtitle = tr(R.string.slightly_smaller_text_and_softer_tighter, "Slightly smaller text and softer, tighter corners across YumePlus. Off: the larger standard size. If you chose large text in Android settings, your size is kept"),
            checked = dev.asfakul.yumeiro.ui.theme.UiScale.compact,
            onCheckedChange = { on ->
                dev.asfakul.yumeiro.ui.theme.UiScale.set(context, on)
                // Text size lives in the window's configuration: redraw the screen once so every page, dialog and sheet follows.
                var c: android.content.Context? = context
                while (c is android.content.ContextWrapper && c !is android.app.Activity) c = c.baseContext
                (c as? android.app.Activity)?.takeIf { it is dev.asfakul.yumeiro.MainActivity }?.recreate()
            },
            testTag = "toggle_compact_ui",
        )
        SettingsDivider()
        GlassSection()
        SettingsDivider()
        SmoothnessSection()
        // r33 item 36: no Japanese + English paired labels anywhere, so the "Japanese accents" switch is gone.
    }
}

/**
 * r41 item 61: Fluid Motion. The screen this phone has (rates, adaptive), the refresh choice, why it is capped now,
 * and the jank detector (share of frames that took longer than 1.5 refresh periods since it was last reset).
 */
/** r41 item 62: how much liquid glass the app wears; text keeps 4.5:1 at every strength (GlassStyle.guard). */
@Composable
private fun GlassSection() {
    val context = LocalContext.current
    val g = dev.asfakul.yumeiro.ui.theme.GlassStyle
    val current by g.strength
    val canBlur = remember { dev.asfakul.yumeiro.ui.theme.LiquidGlass.blurAllowed(context) }
    Text(tr(R.string.r41_glass, "Glass"), color = TextPrimary, style = MaterialTheme.typography.titleMedium)
    Text(
        if (canBlur) tr(R.string.r41_glass_note, "Liquid glass on the dock, header, sheets and dialogs. Text stays readable at every strength.")
        else tr(R.string.r41_glass_note_noblur, "This device draws glass without blur (Android 11 or older, or low memory). Text stays readable at every strength."),
        color = TextSecondary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("glass_note"),
    )
    Spacer(Modifier.height(6.dp))
    dev.asfakul.yumeiro.ui.theme.GlassStyle.Strength.entries.forEach { s ->
        Row(
            Modifier.fillMaxWidth().clip(yuRound(10)).clickable { g.set(context, s) }.padding(vertical = 2.dp).testTag("glass_${s.name}")
                .semantics { selected = current == s },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(selected = current == s, onClick = { g.set(context, s) }, colors = RadioButtonDefaults.colors(selectedColor = SpotifyGreen))
            Column(Modifier.weight(1f)) {
                Text(glassLabel(s), color = TextPrimary, style = MaterialTheme.typography.bodyLarge)
                Text(glassDetail(s), color = TextSecondary, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

private fun glassLabel(s: dev.asfakul.yumeiro.ui.theme.GlassStyle.Strength): String = when (s) {
    dev.asfakul.yumeiro.ui.theme.GlassStyle.Strength.SOLID -> tr(R.string.r41_glass_solid, s.label)
    dev.asfakul.yumeiro.ui.theme.GlassStyle.Strength.FROSTED -> tr(R.string.r41_glass_frosted, s.label)
    dev.asfakul.yumeiro.ui.theme.GlassStyle.Strength.CRYSTAL -> tr(R.string.r41_glass_crystal, s.label)
}

private fun glassDetail(s: dev.asfakul.yumeiro.ui.theme.GlassStyle.Strength): String = when (s) {
    dev.asfakul.yumeiro.ui.theme.GlassStyle.Strength.SOLID -> tr(R.string.r41_glass_solid_desc, s.detail)
    dev.asfakul.yumeiro.ui.theme.GlassStyle.Strength.FROSTED -> tr(R.string.r41_glass_frosted_desc, s.detail)
    dev.asfakul.yumeiro.ui.theme.GlassStyle.Strength.CRYSTAL -> tr(R.string.r41_glass_crystal_desc, s.detail)
}

private fun refreshLabel(r: dev.asfakul.yumeiro.ui.motion.FluidMotion.Refresh): String = when (r) {
    dev.asfakul.yumeiro.ui.motion.FluidMotion.Refresh.AUTO -> tr(R.string.auto, r.label)
    dev.asfakul.yumeiro.ui.motion.FluidMotion.Refresh.MAX -> tr(R.string.r41_refresh_highest, r.label)
    dev.asfakul.yumeiro.ui.motion.FluidMotion.Refresh.CAP_60 -> r.label
}

private fun refreshDetail(r: dev.asfakul.yumeiro.ui.motion.FluidMotion.Refresh): String = when (r) {
    dev.asfakul.yumeiro.ui.motion.FluidMotion.Refresh.AUTO -> tr(R.string.r41_refresh_auto_desc, r.detail)
    dev.asfakul.yumeiro.ui.motion.FluidMotion.Refresh.MAX -> tr(R.string.r41_refresh_highest_desc, r.detail)
    dev.asfakul.yumeiro.ui.motion.FluidMotion.Refresh.CAP_60 -> tr(R.string.r41_refresh_60_desc, r.detail)
}

@Composable
private fun SmoothnessSection() {
    val context = LocalContext.current
    val m = dev.asfakul.yumeiro.ui.motion.FluidMotion
    val pref by m.pref.collectAsState()
    val screen by m.screen.collectAsState()
    val decision by m.decision.collectAsState()
    val jank by m.jank.collectAsState()
    Text(tr(R.string.r41_smoothness, "Smoothness"), color = TextPrimary, style = MaterialTheme.typography.titleMedium)
    Text(tr(R.string.r41_this_screen, "This screen: %1\$s", screen.label), color = TextSecondary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("fluid_screen"))
    Spacer(Modifier.height(6.dp))
    dev.asfakul.yumeiro.ui.motion.FluidMotion.Refresh.entries.forEach { r ->
        Row(
            Modifier.fillMaxWidth().clip(yuRound(10)).clickable { m.setPref(context, r) }.padding(vertical = 2.dp).testTag("fluid_refresh_${r.name}"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(selected = pref == r, onClick = { m.setPref(context, r) }, colors = RadioButtonDefaults.colors(selectedColor = SpotifyGreen))
            Column(Modifier.weight(1f)) {
                Text(refreshLabel(r), color = TextPrimary, style = MaterialTheme.typography.bodyLarge)
                Text(refreshDetail(r), color = TextSecondary, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    val capText = when (decision.cap) {
        dev.asfakul.yumeiro.ui.motion.FluidMotion.Cap.NONE -> null
        dev.asfakul.yumeiro.ui.motion.FluidMotion.Cap.BATTERY_OR_HEAT -> tr(R.string.r41_cap_battery, "Held at 60 Hz now: battery saver is on or the phone is warm.")
        dev.asfakul.yumeiro.ui.motion.FluidMotion.Cap.LOW_END -> tr(R.string.r41_cap_lowend, "Held at 60 Hz: this device has little memory.")
        dev.asfakul.yumeiro.ui.motion.FluidMotion.Cap.REDUCED_MOTION -> tr(R.string.r41_cap_reduced, "Held at 60 Hz: animations are turned off in Android settings.")
    }
    if (capText != null) Text(capText, color = TextSecondary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp).testTag("fluid_cap"))
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(tr(R.string.r41_jank_detector, "Jank detector"), color = TextPrimary, style = MaterialTheme.typography.bodyLarge)
            Text(
                if (jank.frames < 30) tr(R.string.r41_jank_measuring, "Measuring…") else tr(R.string.r41_jank_result, "%1\$s of %2\$s frames were slow · slowest %3\$s ms", "%.1f%%".format(jank.percent), jank.frames.toString(), "%.0f".format(jank.worstMs)),
                color = TextSecondary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("fluid_jank"),
            )
        }
        androidx.compose.material3.TextButton(onClick = { m.resetJank() }, modifier = Modifier.testTag("fluid_jank_reset")) { Text(tr(R.string.reset, "Reset"), color = SpotifyGreen) }
    }
    if (dev.asfakul.yumeiro.BuildConfig.DEBUG) PerfModeRow()
}

/** 22-Dec item 73 J: debug builds only, so the text is not translated (developers read it). */
@Composable
private fun PerfModeRow() {
    val perf by dev.asfakul.yumeiro.ui.motion.PerfMode.on.collectAsState()
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Perf mode (debug build)", color = TextPrimary, style = MaterialTheme.typography.bodyLarge)
            Text("FPS, slow frames and memory in a corner of every screen", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
        }
        androidx.compose.material3.Switch(checked = perf, onCheckedChange = { dev.asfakul.yumeiro.ui.motion.PerfMode.set(it) }, modifier = Modifier.testTag("perf_mode_switch"))
    }
}

/** TH-1: accent colour over the theme. Round moon swatches (48 dp targets); r33 item 36: a check, no kana. */
@Composable
private fun AccentToneSection(mode: ThemeMode) {
    val context = LocalContext.current
    val accent by ThemeSettings.accent.collectAsState()
    Text(stringResource(R.string.accent_colour), color = TextPrimary, style = MaterialTheme.typography.titleMedium)
    Text(
        if (mode == ThemeMode.DYNAMIC) tr(R.string.material_you_uses_your_wallpaper_colours, "Material You uses your wallpaper colours; the accent applies to the other themes")
        else tr(R.string.buttons_highlights_and_the_selected_tab, "Buttons, highlights and the selected tab"),
        color = TextSecondary, style = MaterialTheme.typography.bodySmall,
    )
    Spacer(Modifier.height(10.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        dev.asfakul.yumeiro.ui.theme.AccentTone.entries.forEach { t ->
            val selected = accent == t
            Column(
                Modifier.weight(1f).clip(yuRound(12))
                    .clickable(onClickLabel = t.label) { ThemeSettings.setAccent(context, t) }
                    .padding(vertical = 4.dp).testTag("accent_${t.name.lowercase()}")
                    .semantics { this.selected = selected },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier.size(48.dp).clip(CircleShape)
                        .background(Brush.radialGradient(listOf(t.swatch, t.swatch.copy(alpha = 0.55f))))
                        .border(if (selected) 3.dp else 1.dp, if (selected) TextPrimary else TextPrimary.copy(alpha = 0.18f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) { if (selected) dev.asfakul.yumeiro.ui.components.Icon(androidx.compose.material.icons.Icons.Default.Check, null, tint = Color(0xFF101014), modifier = Modifier.size(22.dp)) }
                Spacer(Modifier.height(4.dp))
                Text(t.label.substringBefore(' '), color = if (selected) TextPrimary else TextTertiary, fontSize = 11.sp, maxLines = 1)
            }
        }
    }
}

/** Settings → Subtitles & intros: captions on by default and the subtitle look (FINAL-47: was on the Player page). */
@Composable
fun SubtitleDisplayCard() {
    val context = LocalContext.current
    remember(context) { PlayerSettings.init(context); PlayerSettings }
    val cc by PlayerSettings.captionsDefault.collectAsState()
    SettingsCard {
        SettingsToggleRow(tr(R.string.captions_on_by_default, "Captions on by default"), tr(R.string.show_embedded_or_loaded_subtitles_automatically, "Show embedded or loaded subtitles automatically (CC)"), cc,
            { PlayerSettings.setCaptionsDefault(context, it) }, "toggle_cc_default")
        SettingsDivider()
        var subStyleOpen by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
        Column(
            Modifier.fillMaxWidth().clip(yuRound(10))
                .clickable { subStyleOpen = true }
                .padding(vertical = 8.dp)
                .testTag("settings_subtitle_style"),
        ) {
            Text(stringResource(R.string.subtitle_style), color = TextPrimary, style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.size_colour_outline_or_box_and), color = TextSecondary, style = MaterialTheme.typography.bodySmall)
        }
        if (subStyleOpen) dev.asfakul.yumeiro.ui.screens.video.SubtitleStyleDialog(onDismiss = { subStyleOpen = false })
    }
}

@Composable
fun VideoPlayerSettingsCard() {
    val context = LocalContext.current
    remember(context) { PlayerSettings.init(context); PlayerSettings }
    val bg by PlayerSettings.backgroundPlay.collectAsState()
    val pip by PlayerSettings.autoPip.collectAsState()
    SettingsCard {
        SettingsToggleRow(tr(R.string.background_play, "Background play"), tr(R.string.keep_videos_playing_with_the_screen, "Keep videos playing with the screen off or in other apps, with controls in the notification. Off: the video pauses when you leave the app"), bg,
            { PlayerSettings.setBackgroundPlay(context, it) }, "toggle_bg_play")
        SettingsDivider()
        SettingsToggleRow(tr(R.string.picture_in_picture_2, "Picture-in-picture"), tr(R.string.show_the_pip_button_and_shrink, "Show the PiP button and shrink the video into a floating window when you leave the app. Off: PiP is disabled"), pip,
            { PlayerSettings.setAutoPip(context, it) }, "toggle_auto_pip")
        SettingsDivider()
        // r73 item 55 (StreamLah #47): swipe up / down between episodes (vertical mode), or brightness / volume only.
        if (!dev.asfakul.yumeiro.Edition.isTv) {
            val swipeEps by PlayerSettings.swipeEpisodes.collectAsState()
            SettingsToggleRow(tr(R.string.swipe_between_episodes, "Swipe between episodes"),
                tr(R.string.swipe_between_episodes_desc, "In the full-screen vertical player, swipe up in the middle for the next episode and down for the previous one. Off: up and down swipes only change brightness and volume"),
                swipeEps, { PlayerSettings.setSwipeEpisodes(context, it) }, "toggle_swipe_episodes")
            SettingsDivider()
        }
        // Issue #91 (comments): start videos in full screen, and hide the device's own videos.
        if (!dev.asfakul.yumeiro.Edition.isTv) {
            StartOrientationChoice()
            SettingsDivider()
        }
        val deviceOn by PlayerSettings.showDeviceVideos.collectAsState()
        SettingsToggleRow(tr(R.string.show_device_videos, "Show device videos"), tr(R.string.show_device_videos_desc, "Off hides the videos on this device from Videos and Continue watching. Your titles in My titles stay"), deviceOn,
            { PlayerSettings.setShowDeviceVideos(context, it) }, "toggle_show_device_videos")
        SettingsDivider()
        if (deviceOn) {
            val hideTitled by PlayerSettings.hideTitledVideos.collectAsState()
            SettingsToggleRow(tr(R.string.hide_titled_videos, "Hide videos that are in My titles"),
                tr(R.string.hide_titled_videos_desc, "Videos you grouped into a title stay out of All videos. Open them from the title"), hideTitled,
                { PlayerSettings.setHideTitledVideos(context, it) }, "toggle_hide_titled_videos")
            SettingsDivider()
        }
        if (!dev.asfakul.yumeiro.Edition.isTv) {
            val boostOn by PlayerSettings.volumeBoost.collectAsState()
            SettingsToggleRow(tr(R.string.volume_boost_up_to_200, "Volume boost up to 200 %"), tr(R.string.swipe_up_past_full_volume_to, "Swipe up past full volume to make quiet videos louder. It resets for every video. Loud sound can damage your hearing and small speakers"), boostOn,
                { PlayerSettings.setVolumeBoost(context, it) }, "toggle_volume_boost")
            SettingsDivider()
        }
        PlayerStatusSettings()
        // H-1: dynamic range compressor, every video player path (also the TV, for decoded sound).
        dev.asfakul.yumeiro.ui.screens.video.DrcPresetRow(Modifier.padding(top = 6.dp))
        dev.asfakul.yumeiro.ui.screens.video.DrcCustomSliders()
        SettingsDivider()
        BackActionChoice()
    }
}

/** r72 item 49: how the player opens on a phone (the old "Start videos in full screen" switch is Landscape). */
@Composable
private fun StartOrientationChoice() {
    val context = LocalContext.current
    val now by PlayerSettings.startOrientation.collectAsState()
    Text(tr(R.string.r72_player_opens_in, "Player opens in"), color = TextPrimary, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 6.dp))
    Text(tr(R.string.r72_player_opens_in_desc, "Every video, online or on the phone. Turning the phone still switches when auto-rotate is on"), color = TextSecondary, style = MaterialTheme.typography.bodySmall)
    PlayerSettings.StartOrientation.entries.forEach { o ->
        val (label, detail) = when (o) {
            PlayerSettings.StartOrientation.PORTRAIT -> tr(R.string.r72_orient_portrait, "Portrait") to tr(R.string.r72_orient_portrait_desc, "The normal layout, with the details below the video")
            PlayerSettings.StartOrientation.LANDSCAPE -> tr(R.string.r72_orient_landscape, "Landscape, full screen") to tr(R.string.start_videos_full_screen_desc, "Every video, online or on the phone, opens in full screen landscape. Upright videos stay upright")
            PlayerSettings.StartOrientation.VIDEO -> tr(R.string.r72_orient_video, "Match the video") to tr(R.string.r72_orient_video_desc, "Wide videos open in full screen landscape, upright ones in portrait")
        }
        Row(
            Modifier.fillMaxWidth().clip(yuRound(10))
                .clickable { PlayerSettings.setStartOrientation(context, o) }
                .padding(vertical = 2.dp)
                .testTag("start_orientation_${o.name.lowercase()}"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(selected = now == o, onClick = { PlayerSettings.setStartOrientation(context, o) },
                colors = RadioButtonDefaults.colors(selectedColor = SpotifyGreen))
            Column(Modifier.weight(1f)) {
                Text(label, color = TextPrimary, style = MaterialTheme.typography.bodyLarge)
                Text(detail, color = TextSecondary, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** What the back button does while a video plays. */
@Composable
private fun BackActionChoice() {
    val context = LocalContext.current
    val back by PlayerSettings.backAction.collectAsState()
    Text(stringResource(R.string.back_button_while_a_video_plays), color = TextPrimary, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 6.dp))
    Text(stringResource(R.string.you_can_also_swipe_down_on), color = TextSecondary, style = MaterialTheme.typography.bodySmall)
    PlayerSettings.BackAction.entries.forEach { a ->
        Row(
            Modifier.fillMaxWidth().clip(yuRound(10))
                .clickable { PlayerSettings.setBackAction(context, a) }
                .padding(vertical = 2.dp)
                .testTag("back_action_${a.name.lowercase()}"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(selected = back == a, onClick = { PlayerSettings.setBackAction(context, a) },
                colors = RadioButtonDefaults.colors(selectedColor = SpotifyGreen))
            Column(Modifier.weight(1f)) {
                Text(a.label, color = TextPrimary, style = MaterialTheme.typography.bodyLarge)
                Text(a.detail, color = TextSecondary, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun DeveloperCard() {
    val context = LocalContext.current
    fun open(url: String) = runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    SettingsCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(
                painter = painterResource(R.drawable.ic_app_logo),
                contentDescription = null,
                modifier = Modifier.size(48.dp).clip(yuRound(14)),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.app_name), color = TextPrimary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.version_build, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE), color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                val integrity = remember { dev.asfakul.yumeiro.security.IntegrityGuard.status(context) }
                if (integrity == dev.asfakul.yumeiro.security.IntegrityGuard.Status.UNOFFICIAL) {
                    Text(
                        stringResource(R.string.unofficial_build_not_signed_by_the),
                        color = dev.asfakul.yumeiro.ui.theme.DangerTone, style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.testTag("unofficial_build_notice"),
                    )
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Box(
            Modifier.fillMaxWidth().clip(yuRound(14))
                .background(Brush.linearGradient(listOf(BrandViolet.copy(alpha = 0.16f), BrandCyan.copy(alpha = 0.06f))))
                .padding(12.dp),
        ) {
            Column {
                Text(stringResource(R.string.developer), color = TextTertiary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                Text(DeveloperInfo.NAME, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text(stringResource(R.string.designer_full_stack_developer), color = TextSecondary, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(12.dp))
        // Developer links only. Support and the Telegram community each have one card below,
        // so nothing on the About page is shown twice.
        val more = remember(context) { dev.asfakul.yumeiro.FeatureFlags.on(context, dev.asfakul.yumeiro.FeatureFlags.Flag.SOCIAL_LINKS) }
        // Wraps on narrow phones (5 links with OL-13).
        androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            DevLink(Icons.Default.Language, null, tr(R.string.website, "Website"), "dev_website") { open(DeveloperInfo.WEBSITE) }
            DevLink(null, R.drawable.ic_brand_github, "GitHub", "dev_github") { open(DeveloperInfo.GITHUB) }
            // OL-13: the developer's own Facebook, Instagram and Telegram.
            if (more) dev.asfakul.yumeiro.notify.SocialLinks.developer.forEach { l -> DevLink(null, l.icon, l.label + " " + l.handle, "dev_" + l.id) { open(l.url) } }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            tr(R.string.about_engine_privacy, "Engine: AndroidX Media3 (ExoPlayer) · Jetpack Compose\nPrivacy: no ads, no tracking, no analytics"),
            color = TextTertiary, fontSize = 11.sp, lineHeight = 16.sp,
        )
        Spacer(Modifier.height(10.dp))
        MadeInBangladesh()
    }
}

/** "Made with love in Bangladesh" tagline with a small drawn flag (green field, red disc). */
@Composable
fun MadeInBangladesh(modifier: Modifier = Modifier) {
    Row(modifier.testTag("made_in_bangladesh"), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(width = 20.dp, height = 12.dp).clip(yuRound(2)).background(Color(0xFF006A4E)),
        ) {
            Box(
                Modifier.align(Alignment.CenterStart).padding(start = 5.dp).size(7.dp).clip(CircleShape).background(Color(0xFFF42A41)),
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.made_with_love_in_bangladesh), color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Round icon link in the developer card (portfolio, GitHub, social profiles). */
@Composable
private fun DevLink(vector: androidx.compose.ui.graphics.vector.ImageVector?, drawable: Int?, label: String, tag: String, onClick: () -> Unit) {
    Box(
        Modifier.minimumInteractiveComponentSize().size(44.dp).clip(androidx.compose.foundation.shape.CircleShape).background(GlassFill)
            .clickable(onClickLabel = label, onClick = onClick).testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        if (vector != null) Icon(vector, label, tint = TextPrimary, modifier = Modifier.size(20.dp))
        else if (drawable != null) Icon(painterResource(drawable), label, tint = TextPrimary, modifier = Modifier.size(20.dp))
    }
}

/**
 * F2 / R28-24: Settings › Appearance › Language. Follow the device, or pick a language and, where it has them, its
 * regional variant (English US/UK/Australia/Canada, Bangla Bangladesh/West Bengal, Arabic MSA/Egypt/Gulf/
 * Maghreb, French France/Canada, Spanish Spain/Latin America, Portuguese Brazil/Portugal, Chinese Simplified/Taiwan/
 * Hong Kong, Hindi, Urdu Pakistan/India). Independent of the device language, kept across
 * restarts, synced with Android 13+'s per-app language page. Only languages translated in full are offered.
 */
@Composable
internal fun LanguageRow() {
    val context = androidx.compose.ui.platform.LocalContext.current
    var open by remember { mutableStateOf(false) }
    val saved = remember { dev.asfakul.yumeiro.l10n.AppLanguage.saved(context) }
    val device = androidx.compose.ui.res.stringResource(dev.asfakul.yumeiro.R.string.l10n_device_language)
    val now = dev.asfakul.yumeiro.l10n.AppLanguage.SHIPPED.firstOrNull { it.tag == saved }?.native ?: device
    SettingsActionRow(
        title = androidx.compose.ui.res.stringResource(dev.asfakul.yumeiro.R.string.l10n_language),
        subtitle = now, testTag = "settings_language", onClick = { open = true },
    )
    if (open) {
        var query by remember { mutableStateOf("") }
        val all = remember { dev.asfakul.yumeiro.l10n.AppLanguage.available() }
        val shown = remember(query) {
            val q = query.trim()
            if (q.isEmpty()) all else all.filter {
                it.native.contains(q, true) || it.english.contains(q, true) || it.tag.startsWith(q, true)
            }
        }
        val pick: (String) -> Unit = { t -> open = false; dev.asfakul.yumeiro.l10n.AppLanguage.set(context, t) }
        dev.asfakul.yumeiro.ui.components.TsukiDialog(
            onDismissRequest = { open = false },
            modifier = Modifier.testTag("language_dialog"),
            title = { Text(androidx.compose.ui.res.stringResource(dev.asfakul.yumeiro.R.string.l10n_language)) },
            text = {
                Column {
                    androidx.compose.material3.OutlinedTextField(
                        value = query, onValueChange = { query = it }, singleLine = true,
                        placeholder = { Text(dev.asfakul.yumeiro.l10n.tr(dev.asfakul.yumeiro.R.string.l10n_search_languages, tr(R.string.l10n_search_languages, "Search languages"))) },
                        modifier = Modifier.fillMaxWidth().testTag("language_search"),
                    )
                    Spacer(Modifier.height(8.dp))
                    androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 420.dp).testTag("language_list")) {
                        if (query.isBlank()) item(key = "device") {
                            LanguageOption(device, null, saved.isEmpty(), "language_device") { pick("") }
                        }
                        val families = shown.groupBy { it.family }
                        for ((family, members) in families) {
                            // A language with variants gets its own heading (in its own script), then one row per variant.
                            if (members.size > 1) item(key = "h_$family") {
                                Text(
                                    dev.asfakul.yumeiro.l10n.AppLanguage.SHIPPED.first { it.family == family }.native.substringBefore(" ("),
                                    color = TextTertiary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(start = 8.dp, top = 12.dp, bottom = 2.dp).semantics { heading() },
                                )
                            }
                            items(members.size, key = { members[it].tag }) { i ->
                                val l = members[i]
                                val pct = dev.asfakul.yumeiro.l10n.Coverage.percent(l.tag)
                                val note = if (pct < 100) androidx.compose.ui.res.stringResource(dev.asfakul.yumeiro.R.string.l10n_preview, l.english)
                                    else l.english.takeIf { it != l.native }
                                LanguageOption(l.native, note, saved == l.tag, "language_${l.tag}") { pick(l.tag) }
                            }
                        }
                    }
                }
            },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { open = false }) { Text(androidx.compose.ui.res.stringResource(dev.asfakul.yumeiro.R.string.close)) } },
        )
    }
}

@Composable
private fun LanguageOption(name: String, note: String?, selected: Boolean, tag: String, onPick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(yuRound(10))
            .selectable(selected = selected, role = androidx.compose.ui.semantics.Role.RadioButton, onClick = onPick)
            .padding(horizontal = 4.dp, vertical = 6.dp).testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.material3.RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(name, color = TextPrimary, fontSize = 15.sp)
            if (note != null) Text(note, color = TextTertiary, fontSize = 12.sp)
        }
    }
}

