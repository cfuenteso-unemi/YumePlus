/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.theme

import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext

/**
 * r41 item 64: poster colours. A title's page, its sheets and the player while it plays take their colours from
 * the poster: the accent (buttons, selected tabs, seek bar, progress), a second accent, the ink on them and a
 * light wash at the top of the page, while the page glow eases to the poster colour. Every colour is solved for
 * contrast first (accent text >= 4.5:1 on the page and its surfaces, ink on the accent >= 4.5:1, body text >= 4.5:1
 * on the washed page), so no poster can make the page hard to read. Grey or rainbow posters keep the theme.
 * Settings > Appearance > Poster colours (per profile, `mt_appearance` "poster_colours", on by default).
 */
object PosterTheme {
    private const val KEY = "poster_colours"
    val enabled = mutableStateOf(true)

    fun load(c: Context) { enabled.value = c.getSharedPreferences("mt_appearance", Context.MODE_PRIVATE).getBoolean(KEY, true) }

    fun set(c: Context, on: Boolean) {
        enabled.value = on
        c.getSharedPreferences("mt_appearance", Context.MODE_PRIVATE).edit().putBoolean(KEY, on).apply()
    }

    private fun hsv(c: Color): FloatArray = FloatArray(3).also {
        android.graphics.Color.RGBToHSV((c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt(), it)
    }

    private fun ok(fg: Color, bg: List<Color>, min: Double = 4.5) = bg.all { InkOn.contrast(fg, it) >= min }

    /**
     * The poster's hue as an accent that reads on [p]: on dark themes the brightness goes up, on light themes down,
     * until it passes 4.5:1 on the page and its surfaces; then saturation gives way if needed. Null if none passes.
     */
    fun solveAccent(p: MtPalette, poster: Color, hueShift: Float = 0f, satScale: Float = 1f): Color? {
        val hsv = hsv(poster)
        val h = (hsv[0] + hueShift + 360f) % 360f
        val s0 = (hsv[1] * satScale).coerceIn(0.40f, 0.78f)
        val bgs = listOf(p.background, p.surface, p.surfaceContainer, p.surfaceContainerHigh, p.surfaceVariant, p.bgTop, p.bgMid, p.bgBottom)
        var s = s0
        while (s >= 0.20f) {
            if (p.isDark) {
                var v = 0.70f
                while (v <= 1.0001f) { val c = Color.hsv(h, s, v.coerceAtMost(1f)); if (ok(c, bgs)) return c; v += 0.02f }
            } else {
                var v = 0.62f
                while (v >= 0.18f) { val c = Color.hsv(h, s, v); if (ok(c, bgs)) return c; v -= 0.02f }
            }
            s -= 0.06f
        }
        return null
    }

    /** [p] recoloured from [poster]; [p] itself when the poster has no usable colour. Pure. */
    fun apply(p: MtPalette, poster: Color?, tintSurfaces: Boolean = false): MtPalette {
        if (poster == null) return p
        // The wash: the top of the page leans toward the poster; kept only while body text still reads on it, and
        // the accent is solved on the washed top (not the plain one), so accent text passes 4.5:1 where it is drawn.
        val hue = hsv(poster)[0]
        val wash = lerp(p.bgTop, Color.hsv(hue, 0.55f, if (p.isDark) 0.55f else 0.92f), if (p.isDark) 0.16f else 0.10f)
        val washOk = ok(p.textPrimary, listOf(wash)) && ok(p.textSecondary, listOf(wash))
        val washed = if (washOk) p.copy(bgTop = wash) else p
        val colour = Color.hsv(hue, 0.58f, if (p.isDark) 0.35f else 0.98f)
        val inks = listOf(p.textPrimary, p.textSecondary, p.textTertiary)
        fun tint(fill: Color, amount: Float): Color {
            // Try a softer tint on palettes with little contrast to spare.
            var strength = amount
            repeat(3) {
                val candidate = lerp(fill, colour, strength)
                if (inks.all { InkOn.contrast(it, candidate) >= minOf(4.5, InkOn.contrast(it, fill)) }) {
                    return candidate
                }
                strength *= 0.5f
            }
            return fill
        }
        val tinted = if (tintSurfaces) washed.copy(
            background = tint(p.background, 0.22f),
            bgMid = tint(p.bgMid, 0.26f),
            bgBottom = tint(p.bgBottom, 0.22f),
            surface = tint(p.surface, 0.30f),
            surfaceContainer = tint(p.surfaceContainer, 0.35f),
            surfaceContainerHigh = tint(p.surfaceContainerHigh, 0.38f),
            surfaceVariant = tint(p.surfaceVariant, 0.32f),
        ) else washed
        var base = tinted
        val accent = solveAccent(base, poster)
            ?: (if (tinted !== washed) solveAccent(washed, poster)?.also { base = washed } else null)
            ?: (if (washed !== p) solveAccent(p, poster)?.also { base = p } else null)
            ?: return p
        val bright = (if (p.isDark) solveAccent(base, poster, satScale = 0.78f)?.let { lerp(it, Color.White, 0.18f) } else accent)
            ?.takeIf { ok(it, listOf(base.background, base.surface, base.surfaceContainerHigh, base.bgTop)) } ?: accent
        val second = solveAccent(base, poster, hueShift = 28f, satScale = 0.85f) ?: accent
        val on = InkOn.readable(accent, listOf(if (p.isDark) Color(0xFF15110C) else Color.White, Color.Black, Color.White))
        val chipIsAccent = p.chipSelected == p.accent
        return base.copy(
            accent = accent, accentBright = bright, accent2 = second, onAccent = on,
            chipSelected = if (chipIsAccent) accent else p.chipSelected,
            onChipSelected = if (chipIsAccent) on else p.onChipSelected,
        )
    }

    /** Lets a page report its poster once it has loaded (a title opened from a link has no preview poster). */
    val LocalPosterReport = staticCompositionLocalOf<MutableState<String?>?> { null }

    /** Called by a title page with its loaded poster. */
    @Composable
    fun Report(posterUrl: String?) {
        val sink = LocalPosterReport.current ?: return
        androidx.compose.runtime.SideEffect { if (!posterUrl.isNullOrBlank() && sink.value != posterUrl) sink.value = posterUrl }
    }
}

/**
 * Wraps a title page (or the player) in its poster's colours. The palette switches as soon as the colour is known
 * (one recomposition, normally during the page's entry, from the poster Coil already holds); the page glow eases to
 * the colour in 450 ms in the draw phase only, so nothing re-lays out while it moves.
 */
@Composable
fun PosterThemed(posterUrl: String?, tintSurfaces: Boolean = false, content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val on by PosterTheme.enabled
    val reported = remember { mutableStateOf<String?>(null) }
    val url = reported.value ?: posterUrl?.takeIf { it.isNotBlank() }
    val colour by androidx.compose.runtime.key(url, on) {
        produceState<Color?>(null) { value = if (on && url != null) AmbientColor.extract(ctx, url) else null }
    }
    dev.asfakul.yumeiro.ui.components.MarkFeatureSeen(
        dev.asfakul.yumeiro.ui.components.FeatureNovelty.POSTER_THEME.takeIf { tintSurfaces && colour != null },
    )
    val base = LocalMtPalette.current
    val palette = remember(base, colour, tintSurfaces) { PosterTheme.apply(base, colour, tintSurfaces) }
    val glow = animateColorAsState(colour ?: base.accent, tween(450), label = "poster_glow")
    val ambientBefore = LocalAmbientColor.current
    // One tree shape whether or not a colour is known: switching shape would rebuild the page (and the player).
    CompositionLocalProvider(PosterTheme.LocalPosterReport provides reported) {
        MTPlayerTheme(palette = palette) {
            CompositionLocalProvider(LocalAmbientColor provides (if (colour != null) glow else ambientBefore), content = content)
        }
    }
}
