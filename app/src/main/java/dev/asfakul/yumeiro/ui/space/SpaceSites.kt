/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.space

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.ui.components.SpaceSeal
import dev.asfakul.yumeiro.ui.components.TOOL_SEAL
import dev.asfakul.yumeiro.ui.components.ToolLooks
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Language
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.sources.websites.SiteProbe
import dev.asfakul.yumeiro.sources.websites.SiteTraits
import dev.asfakul.yumeiro.sources.websites.WebsiteSources
import dev.asfakul.yumeiro.ui.components.Icon
import dev.asfakul.yumeiro.ui.navigation.Screen
import dev.asfakul.yumeiro.ui.theme.yuRound

/**
 * r55 item 33: a website pinned to Yumeiro Space opens as its own source: a video site's latest titles, a manga or
 * novel site as the chosen source of the Manga or Novels page. Null when the site isn't published yet.
 */
internal fun siteRoute(context: Context, site: SiteProbe.Profile): String? = when (site.media) {
    SiteProbe.Media.VIDEO -> WebsiteSources.apiName(site.base)?.let { api ->
        Screen.OnlineRow.route(api, site.shown, tr(R.string.ws_latest, "Latest"), site.base + "/")
    }
    SiteProbe.Media.MANGA -> {
        context.getSharedPreferences("manga_home", 0).edit().putString("source", SiteTraits.idOf(site)).apply()
        Screen.Manga.route
    }
    SiteProbe.Media.NOVEL -> {
        context.getSharedPreferences("novel_reader", Context.MODE_PRIVATE).edit().putString("source", SiteTraits.idOf(site)).apply()
        Screen.Novels.route
    }
}

/** The site's own icon on a white tile inside the seal; the globe when it has none or it fails to load. */
@Composable
internal fun SiteGlyph(icon: String?) {
    if (icon.isNullOrBlank()) { Icon(Icons.Default.Language, null, tint = Color.White, modifier = Modifier.fillMaxSize()); return }
    Box(Modifier.fillMaxSize().clip(yuRound(8)).background(Color.White).padding(3.dp), contentAlignment = Alignment.Center) {
        SubcomposeAsyncImage(
            model = icon, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize(),
            error = { Icon(Icons.Default.Language, null, tint = Color(0xFF3A6EA5), modifier = Modifier.fillMaxSize()) },
        )
    }
}

/** A pinned site in the Space grid: the same tile as the tools, with the site's own icon on the seal. */
@Composable
internal fun SiteTile(site: SiteProbe.Profile, host: String, width: Dp, onClick: () -> Unit) {
    val p = LocalMtPalette.current
    val look = ToolLooks.of("websites")
    val source = remember(host) { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    Column(
        Modifier.width(width).clip(yuRound(16))
            .clickable(interactionSource = source, indication = ripple(), role = Role.Button, onClickLabel = site.shown, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = site.shown }
            .padding(vertical = 4.dp).testTag("space_site_$host"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val sealMod = if (focused) Modifier.border(2.dp, p.accent, yuRound(18)) else Modifier
        Box(contentAlignment = Alignment.Center) {
            SpaceSeal(Icons.Default.Language, Color(look.hue), source, modifier = sealMod, size = TOOL_SEAL, kanji = look.kanji)
            Box(Modifier.size(TOOL_SEAL * 0.5f)) { SiteGlyph(site.icon) }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            site.shown, color = p.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, lineHeight = 14.sp,
            maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
        )
    }
}
