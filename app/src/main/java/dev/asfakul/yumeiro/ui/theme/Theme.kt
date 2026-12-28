/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay

val MTPlayerShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/** F12: the same scale with compact corners (8 / 9 / 14 / 19 / 22 dp), see [UiScale]. */
val MTPlayerCompactShapes = Shapes(
    extraSmall = RoundedCornerShape(UiScale.corner(10f, true).dp),
    small = RoundedCornerShape(UiScale.corner(12f, true).dp),
    medium = RoundedCornerShape(UiScale.corner(18f, true).dp),
    large = RoundedCornerShape(UiScale.corner(24f, true).dp),
    extraLarge = RoundedCornerShape(UiScale.corner(28f, true).dp),
)

private fun MtPalette.toColorScheme(): ColorScheme {
    val base = if (isDark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = accent, onPrimary = onAccent, primaryContainer = surfaceContainerHigh, onPrimaryContainer = accentBright,
        secondary = accent2, onSecondary = onAccent, tertiary = accentBright,
        background = background, onBackground = textPrimary,
        surface = surface, onSurface = textPrimary, surfaceVariant = surfaceVariant, onSurfaceVariant = textSecondary,
        surfaceContainerLowest = background, surfaceContainerLow = surfaceContainer, surfaceContainer = surfaceContainer,
        surfaceContainerHigh = surfaceContainerHigh, surfaceContainerHighest = surfaceVariant,
        outline = outline, outlineVariant = outlineVariant,
        // P4: one error red per theme (was Material's default, a sixth red next to DangerTone).
        error = danger, onError = onDanger, errorContainer = dangerContainer, onErrorContainer = onDangerContainer,
    )
}

private fun ColorScheme.toPalette(isDark: Boolean) = MtPalette(
    isDark = isDark, accent = primary, accentBright = if (isDark) primary.copy(alpha = 1f) else primary, accent2 = tertiary,
    onAccent = onPrimary, background = background, surface = surfaceContainerLow, surfaceContainer = surfaceContainer,
    surfaceContainerHigh = surfaceContainerHigh, surfaceVariant = surfaceContainerHighest, outline = outline,
    outlineVariant = outlineVariant, textPrimary = onSurface, textSecondary = onSurfaceVariant,
    textTertiary = onSurfaceVariant.copy(alpha = 0.78f),
    scene = DreamScene.YOU,
    // Material You: status colours come from the wallpaper scheme where it has them.
    danger = error, onDanger = onError, dangerContainer = errorContainer, onDangerContainer = onErrorContainer,
).withAutoGradient()

private fun MtPalette.amoled(): MtPalette = if (!isDark) this else copy(
    background = Color.Black, surfaceContainer = Color(0xFF050507), surface = Color(0xFF0D0D11),
    bgTop = Color.Black, bgMid = Color.Black, bgBottom = Color.Black, navBar = Color.Black,
)

/** Resolves the palette for the current appearance settings (re-evaluated every minute for TIME). */
@Composable
fun rememberMtPalette(): MtPalette {
    val context = LocalContext.current
    remember(context) { ThemeSettings.init(context); dev.asfakul.yumeiro.ui.components.ProviderLogoSettings.load(context); ThemeSettings }
    val mode by ThemeSettings.mode.collectAsStateWithLifecycle()
    val amoled by ThemeSettings.amoled.collectAsStateWithLifecycle()
    val accent by ThemeSettings.accent.collectAsStateWithLifecycle()
    val systemDark = isSystemInDarkTheme()
    val dayPart by produceState(currentDayPart(), mode) {
        while (mode == ThemeMode.TIME) { value = currentDayPart(); delay(60_000) }
    }
    val palette = when (mode) {
        ThemeMode.LIGHT -> Palettes.Light
        ThemeMode.DARK -> Palettes.Dark
        ThemeMode.SYSTEM -> if (systemDark) Palettes.Dark else Palettes.Light
        ThemeMode.TIME -> dayPart.palette()
        ThemeMode.AFTERGLOW -> Palettes.Afterglow
        ThemeMode.DYNAMIC -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (if (systemDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)).toPalette(systemDark)
        } else if (systemDark) Palettes.Dark else Palettes.Light
        else -> Yumekage.of(mode) ?: Palettes.Dark
    }
    // TH-1: the chosen accent over every Yumeiro theme; Material You keeps the system's own colours.
    val toned = if (mode == ThemeMode.DYNAMIC && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) palette else palette.withAccent(accent)
    return (if (amoled) toned.amoled() else toned).liquidSurfaces()
}

/**
 * r31c item 2 (owner, r31 corrections chapter): liquid glass everywhere. Reverses R19 THEME-1 "solid surfaces":
 * card / pill / round-button fills stay the palette's see-through [MtPalette.glass], and the dock / music bar
 * fills come from [LiquidGlass] (translucent, the no-blur level so text keeps 4.5:1 without a backdrop blur).
 * Page backgrounds stay solid (one constant backdrop, see pageBackground) so pages never show through each other.
 */
fun MtPalette.liquidSurfaces(): MtPalette = copy(
    navBar = LiquidGlass.fill(this, LiquidGlass.Level.CHROME),
    miniPlayer = LiquidGlass.fill(this, LiquidGlass.Level.CHROME),
)

/** The palette a theme mode would use, for previews in Settings (Material You shows the current one). */
fun previewPaletteFor(mode: ThemeMode, systemDark: Boolean, current: MtPalette): MtPalette = when (mode) {
    ThemeMode.LIGHT -> Palettes.Light
    ThemeMode.DARK -> Palettes.Dark
    ThemeMode.SYSTEM -> if (systemDark) Palettes.Dark else Palettes.Light
    ThemeMode.TIME -> currentDayPart().palette()
    ThemeMode.AFTERGLOW -> Palettes.Afterglow
    ThemeMode.DYNAMIC -> if (current.scene == DreamScene.YOU) current else (if (systemDark) Palettes.Dark else Palettes.Light).copy(scene = DreamScene.YOU)
    else -> Yumekage.of(mode) ?: Palettes.Dark
}

@Composable
fun MTPlayerTheme(palette: MtPalette = rememberMtPalette(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalMtPalette provides palette) {
        MaterialTheme(
            colorScheme = palette.toColorScheme(),
            typography = Typography,
            shapes = if (UiScale.compact) MTPlayerCompactShapes else MTPlayerShapes,
        ) {
            val pressTint = (if (palette.isDark) Color.White else Color.Black).copy(alpha = 0.07f)
            // D-pad / keyboard focus ring in the accent colour; the TV layout also lifts the focused item.
            val tv = dev.asfakul.yumeiro.ui.tv.LocalTvMode.current
            val focusRing = if (palette.isDark) palette.accentBright else palette.accent
            val indication = remember(pressTint, focusRing, tv) { SoftPressIndication(pressTint, focusRing, if (tv) 1.04f else 1f) }
            // Material components that still draw ripples get a soft accent-tinted one.
            val rippleConfig = remember(palette.accent) {
                androidx.compose.material3.RippleConfiguration(
                    color = palette.accent,
                    rippleAlpha = androidx.compose.material.ripple.RippleAlpha(0.10f, 0.08f, 0.06f, 0.12f),
                )
            }
            CompositionLocalProvider(
                androidx.compose.foundation.LocalIndication provides indication,
                androidx.compose.material3.LocalRippleConfiguration provides rippleConfig,
                content = content,
            )
        }
    }
}

/**
 * The palette picked in Settings → Appearance, even inside dark-only layers (video controls).
 * Watch pages, the player top bar and sheets read it so they always follow the user's theme.
 */
val LocalAppPalette = androidx.compose.runtime.staticCompositionLocalOf<MtPalette?> { null }

/**
 * Palette for controls drawn over video: dark surfaces (video is always on black) but the accent
 * of the user's theme, so Washi Day / Material You / Time of day keep their colour in the player.
 */
fun playerPaletteFor(app: MtPalette): MtPalette {
    if (app.isDark) return app
    val accent = app.accentBright
    // r34 item 17: the light theme's accent keeps its colour over video, so the ink on it must be chosen for
    // that colour (Dark's near-black ink on a deep blue / brown accent was unreadable, e.g. Load from file).
    val on = InkOn.readable(accent, listOf(Palettes.Dark.onAccent, Color.White, Color.Black))
    return Palettes.Dark.copy(
        accent = accent, accentBright = accent, accent2 = app.accent2, onAccent = on,
        chipSelected = accent, onChipSelected = on,
    )
}

/** WCAG 2 contrast helpers for picking the text colour drawn on an accent fill. */
object InkOn {
    private fun channel(c: Float): Double = if (c <= 0.03928f) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
    fun luminance(c: Color): Double = 0.2126 * channel(c.red) + 0.7152 * channel(c.green) + 0.0722 * channel(c.blue)
    fun contrast(a: Color, b: Color): Double {
        val la = luminance(a); val lb = luminance(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }
    /** The first ink that reaches WCAG AA on [fill], else the one with the most contrast. */
    fun readable(fill: Color, inks: List<Color>): Color =
        inks.firstOrNull { contrast(fill, it) >= 4.5 } ?: inks.maxBy { contrast(fill, it) }
}

/** Dark palette for layers over video, tinted with the user's accent (see [playerPaletteFor]). */
@Composable
fun ForceDarkTheme(posterUrl: String? = null, content: @Composable () -> Unit) {
    val current = LocalMtPalette.current
    val app = LocalAppPalette.current ?: current
    CompositionLocalProvider(LocalAppPalette provides app) {
        // r41 item 64: the player takes the playing title's poster colours (seek bar, buttons, selected chips).
        MTPlayerTheme(palette = playerPaletteFor(current)) {
            CompositionLocalProvider(LocalPlayerPoster provides posterUrl?.takeIf { it.isNotBlank() }) {
                if (posterUrl != null) PosterThemed(posterUrl, content = content) else content()
            }
        }
    }
}

/** r44 N1: the poster the player is coloured from, so the watch page under it takes the same colours. */
val LocalPlayerPoster = androidx.compose.runtime.staticCompositionLocalOf<String?> { null }

/**
 * Re-applies the user's own theme inside a dark layer (watch page under the docked player). r44 N1 (owner): the
 * whole player page follows the playing title's poster colours, as its details page does, not only the controls
 * over the video; with Poster colours off (or a grey poster) it is the user's theme.
 */
@Composable
fun AppThemeLayer(content: @Composable () -> Unit) {
    val app = LocalAppPalette.current ?: LocalMtPalette.current
    val poster = LocalPlayerPoster.current
    // One tree shape with or without a poster, so the page isn't rebuilt when the colour arrives.
    MTPlayerTheme(palette = app) { PosterThemed(poster.orEmpty(), content = content) }
}
