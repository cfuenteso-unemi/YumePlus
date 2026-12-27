/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.components

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.vector.ImageVector
import dev.asfakul.yumeiro.R

/**
 * 22-Dec item 14: the integrations' real marks (Simple Icons, CC0) instead of letter boxes. A service without a
 * published mark keeps its letters.
 */
object BrandMarks {
    private val MARKS: Map<String, Int> = mapOf(
        "anilist" to R.drawable.ic_brand_anilist,
        "mal" to R.drawable.ic_brand_myanimelist,
        "myanimelist" to R.drawable.ic_brand_myanimelist,
        "kitsu" to R.drawable.ic_brand_kitsu,
        "trakt" to R.drawable.ic_brand_trakt,
        "simkl" to R.drawable.ic_brand_simkl,
        "lastfm" to R.drawable.ic_brand_lastfm,
        "last.fm" to R.drawable.ic_brand_lastfm,
        "tmdb" to R.drawable.ic_brand_tmdb,
        "imdb" to R.drawable.ic_brand_imdb,
        "telegram" to R.drawable.ic_brand_telegram,
        "youtube" to R.drawable.ic_brand_youtube,
        "reddit" to R.drawable.ic_brand_reddit,
        "github" to R.drawable.ic_brand_github,
        "discord" to R.drawable.ic_brand_discord,
    )

    fun of(key: String): Int? = MARKS[key.lowercase()]

    /**
     * Owner 2026-12-23 (logos come from Google): services without a vector mark show their own full-colour logo, the
     * site icon Google's favicon service serves for the official site (subdl.com, getrefract.app). Drawn untinted.
     *
     * 22-Dec item 12: the rating chip's mark for a score's source ("IMDb", "MyAnimeList", ...); null for an extension's
     * own score (the chip shows that extension's logo).
     */
    fun ratingKey(source: String): String? = when (source.lowercase()) {
        "imdb" -> "imdb"
        "tmdb" -> "tmdb"
        "myanimelist", "mal" -> "mal"
        "anilist" -> "anilist"
        "trakt" -> "trakt"
        "simkl" -> "simkl"
        "kitsu" -> "kitsu"
        "refract", "refract (you)" -> "refract"
        else -> null
    }

    /** The service's own colour for its mark on a rating chip (brand guides / Simple Icons hex). */
    fun ratingTint(key: String): Color = when (key) {
        "imdb" -> Color(0xFFF5C518)
        "tmdb" -> Color(0xFF01B4E4)
        "mal" -> Color(0xFF4A6FD0) // MAL blue, lifted for 3:1 on the dark chip
        "anilist" -> Color(0xFF02A9FF)
        "trakt" -> Color(0xFFED1C24)
        "kitsu" -> Color(0xFFFF5B38)
        else -> Color.White
    }

    fun logo(key: String): Int? = when (key.lowercase()) {
        "subdl" -> R.drawable.brand_subdl
        "refract" -> R.drawable.brand_refract
        "mangabaka" -> R.drawable.brand_mangabaka
        else -> null
    }
}

/**
 * The service's mark in [color] (tag "brand_mark_<key>"), its own logo (tag "brand_logo_<key>"), or [letters] when it has
 * neither (tag "brand_letters_<key>").
 */
@Suppress("LongParameterList") // Compose style: optional size, font size and modifier.
@Composable
fun BrandMark(key: String, letters: String, color: Color, size: Dp = 22.dp, fontSize: TextUnit = 11.sp, modifier: Modifier = Modifier) {
    val res = BrandMarks.of(key)
    val logo = BrandMarks.logo(key)
    if (res == null && logo != null) androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(logo), contentDescription = null,
        modifier = modifier.size(size).clip(androidx.compose.foundation.shape.CircleShape).testTag("brand_logo_${key.lowercase()}"))
    else if (res != null) Icon(ImageVector.vectorResource(res), contentDescription = null, tint = color,
        modifier = modifier.size(size).testTag("brand_mark_${key.lowercase()}"))
    else Text(letters, color = color, fontSize = fontSize, fontWeight = FontWeight.Black, modifier = modifier.testTag("brand_letters_${key.lowercase()}"))
}
