/*
 * Copyright (C) 2026 Yumeiro contributors.
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 */
package dev.asfakul.yumeiro.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.online.meta.TitlePagePrefs
import dev.asfakul.yumeiro.online.meta.TitlePagePrefs.Service
import dev.asfakul.yumeiro.player.VideoPrefs
import dev.asfakul.yumeiro.ui.components.BrandMark
import dev.asfakul.yumeiro.ui.components.BrandMarks
import dev.asfakul.yumeiro.ui.theme.TextPrimary
import dev.asfakul.yumeiro.ui.theme.TextSecondary
import dev.asfakul.yumeiro.ui.theme.TextTertiary

/** 22-Dec items 29 and 31: Settings → Title pages & ratings. */
@Composable
internal fun TitlePageSettings() {
    val context = LocalContext.current
    val profile by dev.asfakul.yumeiro.profiles.Profiles.currentFlow.collectAsState()
    LaunchedEffect(profile) { TitlePagePrefs.init(context) }
    val s by TitlePagePrefs.state.collectAsState()
    GroupLabel(tr(R.string.r71_tp_ratings, "Ratings"))
    SettingsCard {
        Text(tr(R.string.r71_tp_ratings_hint, "Turn a service off to hide its score; use the arrows to change the order"),
            color = TextTertiary, fontSize = 12.5.sp, lineHeight = 17.sp, modifier = Modifier.padding(vertical = 6.dp))
        s.order.forEachIndexed { i, svc ->
            if (i > 0) SettingsDivider()
            RatingServiceRow(svc, shown = svc !in s.off, first = i == 0, last = i == s.order.lastIndex)
        }
        SettingsDivider()
        SettingsToggleRow(tr(R.string.r71_tp_poster_scores, "Scores on posters"), tr(R.string.r71_tp_poster_scores_sub, "The small score badge on poster cards"),
            s.posterScores, { v -> TitlePagePrefs.update(context) { it.copy(posterScores = v) } }, "tp_poster_scores")
    }
    GroupLabel(tr(R.string.r71_tp_page, "Title page"))
    SettingsCard {
        SettingsToggleRow(tr(R.string.r71_tp_poster, "Show the poster"), tr(R.string.r71_tp_poster_sub, "The poster beside the title at the top of the page"),
            s.poster, { v -> TitlePagePrefs.update(context) { it.copy(poster = v) } }, "tp_poster")
        if (s.poster) {
            SettingsDivider()
            ChoiceRow(tr(R.string.r71_tp_poster_size, "Poster size"), "tp_poster_size", TitlePagePrefs.PosterSize.entries, s.posterSize, { sizeLabel(it) }) { v ->
                TitlePagePrefs.update(context) { it.copy(posterSize = v) }
            }
        }
        SettingsDivider()
        val heroTrailer by VideoPrefs.heroTrailer.collectAsState()
        ChoiceRow(tr(R.string.r70_hero_trailer, "Trailers on title pages"), "tp_hero_trailer", VideoPrefs.HeroTrailer.entries, heroTrailer, { it.label }, { it.detail }) {
            VideoPrefs.setHeroTrailer(context, it)
        }
        SettingsDivider()
        SettingsToggleRow(tr(R.string.r71_tp_age, "Age rating"), tr(R.string.plus_age_rating_hint, "The certificate on title pages and a brief notice when playback starts"),
            s.ageRating, { v -> TitlePagePrefs.update(context) { it.copy(ageRating = v) } }, "tp_age")
        SettingsDivider()
        SettingsToggleRow(tr(R.string.r71_tp_people, "Cast, characters and staff"), tr(R.string.r71_tp_people_sub, "The Cast, Characters and Staff tabs"),
            s.people, { v -> TitlePagePrefs.update(context) { it.copy(people = v) } }, "tp_people")
        SettingsDivider()
        SettingsToggleRow(tr(R.string.r71_tp_related, "Related titles"), tr(R.string.r71_tp_related_sub, "Sequels, prequels and side stories"),
            s.related, { v -> TitlePagePrefs.update(context) { it.copy(related = v) } }, "tp_related")
        SettingsDivider()
        SettingsToggleRow(tr(R.string.r71_tp_similar, "More like this"), tr(R.string.r71_tp_similar_sub, "Recommendations at the bottom of the page and the Similar tab"),
            s.similar, { v -> TitlePagePrefs.update(context) { it.copy(similar = v) } }, "tp_similar")
        SettingsDivider()
        SettingsToggleRow(tr(R.string.r71_tp_progress, "Watch progress"), tr(R.string.r71_tp_progress_sub, "Progress bars on episodes and how far you are in the series"),
            s.progress, { v -> TitlePagePrefs.update(context) { it.copy(progress = v) } }, "tp_progress")
    }
    // r75 (owner, 25 Dec): an optional TMDB key of the person's own; Yumeiro Cloud's shared one otherwise.
    GroupLabel(tr(R.string.tmdb_group, "Movie and series data"))
    OnlineSettingsCard(OnlinePart.TMDB)
}

private fun sizeLabel(p: TitlePagePrefs.PosterSize): String = when (p) {
    TitlePagePrefs.PosterSize.SMALL -> tr(R.string.r71_tp_size_small, "Small")
    TitlePagePrefs.PosterSize.MEDIUM -> tr(R.string.r71_tp_size_medium, "Medium")
    TitlePagePrefs.PosterSize.LARGE -> tr(R.string.r71_tp_size_large, "Large")
}

private fun serviceName(svc: Service): String = when (svc) {
    Service.SOURCE -> tr(R.string.r71_tp_source_score, "This source's score")
    Service.REFRACT -> tr(R.string.rating_refract_own, "Your Refract")
    else -> svc.label
}

/** One service: its real mark, its name, up / down and a switch. */
@Composable
private fun RatingServiceRow(svc: Service, shown: Boolean, first: Boolean, last: Boolean) {
    val context = LocalContext.current
    val name = serviceName(svc)
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).settingFocus(name).testTag("tp_service_${svc.key}"), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
            if (svc == Service.SOURCE) Icon(Icons.Default.Extension, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(22.dp))
            else BrandMark(svc.key, "", BrandMarks.ratingTint(svc.key), size = 22.dp)
        }
        Spacer(Modifier.width(12.dp))
        Text(name, color = if (shown) TextPrimary else TextSecondary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(0.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { TitlePagePrefs.move(context, svc, -1) }, enabled = !first,
                modifier = Modifier.testTag("tp_up_${svc.key}").semantics { contentDescription = tr(R.string.r71_tp_move_up, "Move up") + " " + name }) {
                Icon(Icons.Default.KeyboardArrowUp, contentDescription = null, tint = if (first) TextTertiary else TextPrimary)
            }
            IconButton(onClick = { TitlePagePrefs.move(context, svc, 1) }, enabled = !last,
                modifier = Modifier.testTag("tp_down_${svc.key}").semantics { contentDescription = tr(R.string.r71_tp_move_down, "Move down") + " " + name }) {
                Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, tint = if (last) TextTertiary else TextPrimary)
            }
        }
        Switch(checked = shown, onCheckedChange = { TitlePagePrefs.setShown(context, svc, it) }, colors = dev.asfakul.yumeiro.ui.theme.yumeSwitchColors(),
            modifier = Modifier.testTag("tp_switch_${svc.key}"))
    }
}
