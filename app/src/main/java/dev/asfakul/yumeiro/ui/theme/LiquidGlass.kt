/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.theme

import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

/**
 * r31 corrections item 2: one liquid-glass material for the whole app (replaces R19 THEME-1 "solid
 * surfaces"). Every glass surface is the same recipe, from the one palette, on every theme:
 *
 * - fill: cards use the palette's see-through [MtPalette.glass]; chrome and sheets use [fill], the theme
 *   surface made see-through so the feed under the dock and the floating header shows through;
 * - rim: a 1 dp light edge (white on dark themes, a soft dark line on light ones);
 * - blur: a backdrop blur ([BlurRadius]) behind navigation chrome only (dock, music bar, floating header,
 *   TV rail), never behind reading surfaces. Blur runs on Android 12+ and not on low-RAM devices; without it
 *   the fill turns denser ([fill] with blur = false) so text keeps 4.5:1 over posters.
 *
 * Text never sits on glass with less than 4.5:1 (see [alpha]); card glass is the palette's own [MtPalette.glass]
 * over the one solid page backdrop.
 */
object LiquidGlass {
    enum class Level { CHROME, SHEET }

    /** r41 item 62: follows Settings > Appearance > Glass ([GlassStyle]); 18 dp at the default strength. */
    val BlurRadius: Dp get() = GlassStyle.chromeBlur(GlassStyle.strength.value).coerceAtLeast(1.dp)

    /**
     * r34 item 11: the backdrop is blurred from a third-size copy. With an 18 dp radius the picture is the same, but
     * the GPU blurs a ninth of the pixels on every frame the page under the glass moves (page moves profiled at
     * 46-72 % of main-thread time waiting on the render thread, GroupR34NavLagDeviceTest).
     */
    const val INPUT_SCALE = 1f / 3f
    private val FullScale: dev.chrisbanes.haze.HazeInputScale = dev.chrisbanes.haze.HazeInputScale.Fixed(INPUT_SCALE)

    /**
     * r75 (owner, 25 Dec: keep the blur, make it smooth on 4 GB phones with a weak CPU / GPU). Two tiers, as Telegram
     * keeps its blur for its middle class and up and Android drops window blur on weak GPUs and in battery saver:
     *  - FULL: as tuned in r34.
     *  - LITE: a quarter-size copy (a sixteenth of the pixels, against a ninth), and the first blur waits until the
     *    app has drawn its first screens (Haze measured its only frozen frames on a 2 GB phone at the first blur
     *    after a cold start). The look is the same glass: the blur hides the smaller copy.
     */
    enum class Tier { FULL, LITE }

    const val LITE_INPUT_SCALE = 1f / 4f
    private val LiteScale: dev.chrisbanes.haze.HazeInputScale = dev.chrisbanes.haze.HazeInputScale.Fixed(LITE_INPUT_SCALE)

    /** A "4 GB" phone reports 3.5 to 3.9 GB to apps; 4.5 GB keeps every one of them in [Tier.LITE]. */
    const val LITE_RAM_BYTES = 4_831_838_208L

    /** How long a [Tier.LITE] phone shows the solid glass before the first blur (the opening and first page draw). */
    const val LITE_FIRST_BLUR_MS = 1_500L

    /**
     * Pure: [Tier.LITE] on a low-end phone ([dev.asfakul.yumeiro.DeviceClass]), 4 GB of RAM or less, a phone whose
     * maker turned window blur off (its GPU is weak for it: [android.view.WindowManager.isCrossWindowBlurEnabled]) or
     * battery saver.
     */
    fun tier(lowEnd: Boolean, totalMemBytes: Long, osBlur: Boolean, powerSave: Boolean): Tier =
        if (listOf(lowEnd, totalMemBytes in 1..LITE_RAM_BYTES, !osBlur, powerSave).any { it }) Tier.LITE else Tier.FULL

    /** This phone's tier, set once at start ([init]). */
    @Volatile var deviceTier: Tier = Tier.FULL
        private set

    fun init(context: android.content.Context) {
        val app = context.applicationContext
        val am = app.getSystemService(android.content.Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
        val mem = android.app.ActivityManager.MemoryInfo().also { am?.getMemoryInfo(it) }.totalMem
        val osBlur = android.os.Build.VERSION.SDK_INT < 31 || runCatching {
            (app.getSystemService(android.content.Context.WINDOW_SERVICE) as android.view.WindowManager).isCrossWindowBlurEnabled
        }.getOrDefault(true)
        val saver = (app.getSystemService(android.content.Context.POWER_SERVICE) as? android.os.PowerManager)?.isPowerSaveMode == true
        deviceTier = tier(dev.asfakul.yumeiro.DeviceClass.lowEnd, mem, osBlur, saver)
        android.util.Log.i("LiquidGlass", "glass tier $deviceTier (lowEnd=${dev.asfakul.yumeiro.DeviceClass.lowEnd} mem=${mem shr 20} MB osBlur=$osBlur saver=$saver)")
    }

    /** The blur input scale for [tier]. */
    fun inputScale(tier: Tier): dev.chrisbanes.haze.HazeInputScale = if (tier == Tier.LITE) LiteScale else FullScale
    val InputScale: dev.chrisbanes.haze.HazeInputScale get() = inputScale(deviceTier)

    /** Test hook (device A/B only): true turns the chrome's backdrop blur off for the whole app. */
    val testBlurOff = androidx.compose.runtime.mutableStateOf(false)
    val Rim: Dp = 1.dp

    /** Base tone each glass level starts from (the theme surface family). */
    private fun base(p: MtPalette, level: Level): Color = when (level) {
        Level.CHROME -> if (p.isDark) androidx.compose.ui.graphics.lerp(p.surfaceContainerHigh, Color.Black, 0.45f) else p.surface
        Level.SHEET -> p.surfaceContainerHigh
    }

    /**
     * Fill alpha, picked so text keeps 4.5:1 in the worst case (checked in GroupR31cGlassTest):
     * - chrome without blur over any poster (pure white under a dark bar, pure black under a light one);
     * - sheets over the scrimmed page or a black video. Light themes' secondary / hint inks only just reach 4.5:1
     *   on their opaque sheet, so light sheets stay opaque (glass there is the rim and the top sheen).
     * With a backdrop blur behind, chrome is thinner (the blur averages the posters out).
     */
    fun alpha(level: Level, blur: Boolean, dark: Boolean, strength: GlassStyle.Strength = GlassStyle.Strength.FROSTED): Float {
        val crystal = blur && strength == GlassStyle.Strength.CRYSTAL
        return when (level) {
            Level.CHROME -> if (blur) (if (crystal) (if (dark) 0.66f else 0.72f) else (if (dark) 0.78f else 0.82f)) else (if (dark) 0.90f else 0.92f)
            // r41 item 62 + r42: over the blurred copy under its smoke (YuSheetDefaults.glassDim) sheets are thin glass;
            // these are floors, [fill] raises them until every ink keeps 4.5:1 over a white page. Light
            // sheets start see-through too; [fill] raises them back to what their inks need (often opaque).
            Level.SHEET -> if (blur) (if (crystal) (if (dark) 0.22f else 0.60f) else (if (dark) 0.30f else 0.70f)) else (if (dark) 0.95f else 1f)
        }
    }

    /**
     * The glass colour. r41 item 62: [ambient] tints it toward the page's colour (a title's poster) and the opacity
     * is raised until every ink keeps 4.5:1 over the worst backdrop ([GlassStyle.guard]): for a sheet, a white page
     * under the dim (dark themes) or a black video (light themes); for chrome without blur, a white / black poster.
     * Blurred chrome is left as tuned (the blur averages the posters out).
     */
    fun fill(
        p: MtPalette, level: Level, blur: Boolean = false,
        strength: GlassStyle.Strength = GlassStyle.strength.value, ambient: Color? = null, dim: Float = 0.56f,
    ): Color {
        // r42: a light frosted sheet is white glass over a white wash (iOS-like light material); see [LIGHT_SHEET_WASH].
        val lightFrost = level == Level.SHEET && blur && !p.isDark && GlassStyle.blurs(strength)
        val base = GlassStyle.tinted(if (lightFrost) p.surface else base(p, level), ambient, p.isDark)
        val a = alpha(level, blur, p.isDark, strength)
        val worst = when {
            level == Level.CHROME && blur -> return base.copy(alpha = a)
            level == Level.CHROME -> if (p.isDark) Color.White else Color.Black
            p.isDark -> Color.Black.copy(alpha = dim).compositeOver(Color.White)
            // r42: light frosted sheets lay a white wash over the blurred copy, so the worst backdrop is that wash over
            // a black page, not black itself (guarding against black made the sheet opaque and the frost never
            // showed, device run 47999683099). Every ink still keeps 4.5:1 over it.
            lightFrost -> Color.White.copy(alpha = LIGHT_SHEET_WASH).compositeOver(Color.Black)
            else -> Color.Black
        }
        return base.copy(alpha = GlassStyle.guard(p, base, a, worst))
    }

    /** r42: the white wash a light frosted sheet lays over the blurred page (dark sheets use a black smoke). */
    const val LIGHT_SHEET_WASH = 0.5f

    fun rim(p: MtPalette): Color = if (p.isDark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.08f)

    /** Backdrop blur is used on Android 12+ (RenderEffect) and never on a low-RAM device. Pure. */
    fun blurAllowed(sdk: Int, lowRam: Boolean): Boolean = sdk >= 31 && !lowRam

    fun blurAllowed(context: android.content.Context): Boolean = blurAllowed(
        android.os.Build.VERSION.SDK_INT,
        (context.getSystemService(android.content.Context.ACTIVITY_SERVICE) as? android.app.ActivityManager)?.isLowRamDevice == true,
    )
}

/** The backdrop the app's chrome blurs (the tab pages / sub-page under the dock and header); null = no blur. */
val LocalGlassHaze = staticCompositionLocalOf<HazeState?> { null }

/**
 * Liquid glass behind navigation chrome: backdrop blur of [LocalGlassHaze] when there is one (and blur is
 * allowed), else a denser fill. Callers clip to their shape before this.
 */
@Composable
fun Modifier.liquidChrome(): Modifier {
    val p = LocalMtPalette.current
    val haze = LocalGlassHaze.current
    val blur = haze != null && haze.blurEnabled
    val fill = LiquidGlass.fill(p, LiquidGlass.Level.CHROME, blur)
    return if (haze != null && blur) hazeEffect(haze) {
        blurRadius = LiquidGlass.BlurRadius
        inputScale = LiquidGlass.InputScale
        noiseFactor = 0f
        backgroundColor = p.background
        tints = listOf(HazeTint(fill))
        fallbackTint = HazeTint(LiquidGlass.fill(p, LiquidGlass.Level.CHROME, blur = false))
    } else background(fill)
}

/**
 * r33 item 27: the one glass for buttons and tabs — the dynamic theme colour (the palette's accent, so it follows
 * the theme, the accent picker and Material You) laid as see-through glass with an accent rim. Text on it is the
 * theme's primary ink (>= 4.5:1 on every theme x accent, checked in GroupR33GlassTest).
 */
object AccentGlass {
    fun alpha(dark: Boolean): Float = if (dark) 0.18f else 0.12f
    fun fill(p: MtPalette): Color = p.accent.copy(alpha = alpha(p.isDark))

    fun rim(p: MtPalette): Color = p.accent.copy(alpha = if (p.isDark) 0.55f else 0.45f)
    /** The fill as drawn over the page backdrop (for contrast checks). */
    fun over(p: MtPalette, under: Color = p.background): Color = fill(p).compositeOver(under)
}
