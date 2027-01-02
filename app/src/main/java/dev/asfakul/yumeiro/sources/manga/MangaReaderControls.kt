/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.manga

import android.content.Context
import android.view.KeyEvent

/**
 * R29 item 3: how the manga reader is driven: reading mode, tap zones, keys (remote, keyboard, volume) and how far
 * ahead pages are fetched. Pure rules (no UI) so every combination is tested on the JVM; [MangaReaderPrefs] keeps
 * the choices.
 */
object MangaReaderControls {
    enum class Mode(val key: String) {
        /** One long strip, top to bottom (webtoons, manhwa). */
        WEBTOON("webtoon"),
        /** One page at a time, next page to the right. */
        PAGED_LTR("ltr"),
        /** One page at a time, next page to the left (Japanese manga). */
        PAGED_RTL("rtl");

        val paged: Boolean get() = this != WEBTOON

        companion object {
            fun of(key: String?): Mode? = entries.firstOrNull { it.key == key }
        }
    }

    enum class Action { PREV, NEXT, MENU }

    /** Share of the width (paged) or height (webtoon) each side zone takes. */
    const val ZONE = 0.3f

    /**
     * What a single tap at ([x], [y]) in a [w] x [h] reader does. With [zones] off every tap shows / hides the menu.
     * Paged: left and right thirds turn the page (swapped in right-to-left); the middle opens the menu.
     * Webtoon: the top part goes back a screen, the bottom part forward; the middle opens the menu. The side strips
     * of the middle band also go forward, so one thumb at the screen's edge keeps reading.
     */
    fun tap(x: Float, y: Float, w: Float, h: Float, mode: Mode, zones: Boolean): Action {
        if (!zones || w <= 0f || h <= 0f) return Action.MENU
        val fx = (x / w).coerceIn(0f, 1f)
        val fy = (y / h).coerceIn(0f, 1f)
        return when (mode) {
            Mode.WEBTOON -> when {
                fy < ZONE -> Action.PREV
                fy > 1f - ZONE -> Action.NEXT
                fx < 0.15f || fx > 0.85f -> Action.NEXT
                else -> Action.MENU
            }
            Mode.PAGED_LTR -> when {
                fx < ZONE -> Action.PREV
                fx > 1f - ZONE -> Action.NEXT
                else -> Action.MENU
            }
            Mode.PAGED_RTL -> when {
                fx < ZONE -> Action.NEXT
                fx > 1f - ZONE -> Action.PREV
                else -> Action.MENU
            }
        }
    }

    /**
     * What a key does while the page (not a button) has focus; null leaves the key to the system (so a remote still
     * moves between buttons when the menu is open, and volume still changes the volume when [volumeKeys] is off).
     */
    fun key(keyCode: Int, mode: Mode, volumeKeys: Boolean): Action? = when (keyCode) {
        KeyEvent.KEYCODE_DPAD_RIGHT -> if (mode == Mode.PAGED_RTL) Action.PREV else Action.NEXT
        KeyEvent.KEYCODE_DPAD_LEFT -> if (mode == Mode.PAGED_RTL) Action.NEXT else Action.PREV
        KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_PAGE_DOWN, KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
        KeyEvent.KEYCODE_MEDIA_NEXT -> Action.NEXT
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_MEDIA_REWIND, KeyEvent.KEYCODE_MEDIA_PREVIOUS -> Action.PREV
        KeyEvent.KEYCODE_VOLUME_DOWN -> if (volumeKeys) Action.NEXT else null
        KeyEvent.KEYCODE_VOLUME_UP -> if (volumeKeys) Action.PREV else null
        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_MENU -> Action.MENU
        else -> null
    }

    /** Pages to fetch ahead of [current] (and one behind), nearest first, inside [0, total). */
    fun preload(current: Int, total: Int, lowRam: Boolean): List<Int> {
        if (total <= 0) return emptyList()
        val ahead = if (lowRam) 2 else 4
        val out = ArrayList<Int>(ahead + 1)
        for (d in 1..ahead) { val i = current + d; if (i in 0 until total) out += i }
        if (current - 1 in 0 until total) out += current - 1
        return out
    }

    /** The first pages of an adjacent chapter to warm before the reader reaches it. */
    fun chapterStartPages(total: Int, lowRam: Boolean): List<Int> =
        (0 until total.coerceAtMost(if (lowRam) 1 else 2).coerceAtLeast(0)).toList()

    /** Clamps a pan of a page scaled by [scale] so its edges never come inside the [w] x [h] box. */
    fun clampPan(x: Float, y: Float, scale: Float, w: Float, h: Float): Pair<Float, Float> {
        val mx = (w * (scale - 1f) / 2f).coerceAtLeast(0f)
        val my = (h * (scale - 1f) / 2f).coerceAtLeast(0f)
        // + 0f turns -0f into 0f, so a page at rest is exactly (0, 0).
        return (x.coerceIn(-mx, mx) + 0f) to (y.coerceIn(-my, my) + 0f)
    }

    /** Pan that keeps the point under a double-tap ([px], [py]) in place when zooming from 1 to [scale]. */
    fun zoomAt(px: Float, py: Float, scale: Float, w: Float, h: Float): Pair<Float, Float> =
        clampPan((w / 2f - px) * (scale - 1f), (h / 2f - py) * (scale - 1f), scale, w, h)
}

/** R29 item 3: the reader's choices, kept on the phone. Per-title reading mode overrides the default. */
object MangaReaderPrefs {
    enum class Background(val key: String, val argb: Long) { BLACK("black", 0xFF000000), GRAY("gray", 0xFF202124), WHITE("white", 0xFFFFFFFF) }

    data class Settings(
        val tapZones: Boolean = true,
        val volumeKeys: Boolean = false,
        val keepScreenOn: Boolean = true,
        /** r48 item 26: pages use the notch / punch-hole area in full screen (off: they stay below it). */
        val cutout: Boolean = true,
        val pageNumber: Boolean = true,
        val background: Background = Background.BLACK,
        val webtoonGap: Boolean = false,
        val webtoonFitWidth: Boolean = true,
        /** r44 (message 17, manga 3): auto scroll speed, 1 (slow) to 10 (fast). */
        val autoSpeed: Int = 3,
        /** r44 (message 17, DeepSync study): page colour: dim 0-80 %, greyscale, inverted (night reading). */
        val dim: Int = 0,
        val grayscale: Boolean = false,
        val invert: Boolean = false,
        /** r53 item 16: follow the phone, or hold portrait / landscape while reading. */
        val rotation: dev.asfakul.yumeiro.ui.components.ReaderRotation = dev.asfakul.yumeiro.ui.components.ReaderRotation.FOLLOW,
        /** r53 item 28: download every page of the chapter when it opens (not only the next few). */
        val loadAll: Boolean = false,
        /** r53 item 28: pages at their full width (not narrowed to [MangaPagePlan.MAX_WIDTH]); still under the draw limit. */
        val originalQuality: Boolean = false,
        /** r53 item 28: chapters after this one downloaded in the background while reading: 0 (off) or 5–10. */
        val preloadChapters: Int = 0,
        /** r62 item 28: preload only on Wi-Fi / unmetered connections (on by default: it can be a lot of data). */
        val preloadWifiOnly: Boolean = true,
        /** r62 item 28: most data one preload run downloads, in MB (one of [PRELOAD_LIMITS_MB]). */
        val preloadLimitMb: Int = 100,
    )

    /** r44: the 4x5 colour matrix for [grayscale] / [invert], or null when the page keeps its own colours. Pure. */
    fun colorMatrix(grayscale: Boolean, invert: Boolean): FloatArray? {
        if (!grayscale && !invert) return null
        // Rec. 709 luma weights for greyscale; inversion maps each channel c to 255 - c.
        val g = if (grayscale) floatArrayOf(0.2126f, 0.7152f, 0.0722f) else null
        val rows = (0 until 3).map { ch -> FloatArray(3) { i -> g?.get(i) ?: if (i == ch) 1f else 0f } }
        val k = if (invert) -1f else 1f
        val off = if (invert) 255f else 0f
        return floatArrayOf(
            k * rows[0][0], k * rows[0][1], k * rows[0][2], 0f, off,
            k * rows[1][0], k * rows[1][1], k * rows[1][2], 0f, off,
            k * rows[2][0], k * rows[2][1], k * rows[2][2], 0f, off,
            0f, 0f, 0f, 1f, 0f,
        )
    }

    /** r44: how far the strip moves each second at [speed] (in dp). Pure. */
    fun autoDpPerSecond(speed: Int): Float = 20f * speed.coerceIn(1, 10)
    /** r44: how long a page stays before the paged reader turns it at [speed]: 12 s (1) down to 3 s (10). Pure. */
    fun autoPageMillis(speed: Int): Long = (13 - speed.coerceIn(1, 10)) * 1_000L

    private fun prefs(c: Context) = c.getSharedPreferences("manga_reader", Context.MODE_PRIVATE)
    private fun titleKey(providerId: String, mangaUrl: String) = "mode|$providerId|$mangaUrl"

    /**
     * The default mode for titles without their own. The old vertical / paged switch ("vertical") still decides strip
     * or pages; "paged" keeps which direction pages turn.
     */
    fun defaultMode(c: Context): MangaReaderControls.Mode {
        val p = prefs(c)
        if (p.getBoolean("vertical", true)) return MangaReaderControls.Mode.WEBTOON
        return MangaReaderControls.Mode.of(p.getString("paged", null))?.takeIf { it.paged } ?: MangaReaderControls.Mode.PAGED_LTR
    }

    fun mode(c: Context, providerId: String, mangaUrl: String): MangaReaderControls.Mode =
        MangaReaderControls.Mode.of(prefs(c).getString(titleKey(providerId, mangaUrl), null)) ?: defaultMode(c)

    /** True when this title has its own mode (picked in the reader's settings). */
    fun hasOwnMode(c: Context, providerId: String, mangaUrl: String): Boolean = prefs(c).contains(titleKey(providerId, mangaUrl))

    /** A title override never changes the default used by other works. */
    fun setMode(c: Context, mode: MangaReaderControls.Mode, providerId: String? = null, mangaUrl: String? = null) {
        val editor = prefs(c).edit()
        if (providerId != null && mangaUrl != null) {
            editor.putString(titleKey(providerId, mangaUrl), mode.key)
        } else {
            editor.putBoolean("vertical", mode == MangaReaderControls.Mode.WEBTOON)
            if (mode.paged) editor.putString("paged", mode.key)
        }
        editor.apply()
    }

    /** Forgets this title's own mode (it follows the default again). */
    fun clearMode(c: Context, providerId: String, mangaUrl: String) { prefs(c).edit().remove(titleKey(providerId, mangaUrl)).apply() }

    /** r53 item 28: the chapter preload choices (0 = off). */
    val PRELOAD_CHOICES = listOf(0, 5, 6, 7, 8, 9, 10)

    /** r62 item 28: data limits for one preload run (all under the 200 MB disk copy, so the open chapter stays on disk). */
    val PRELOAD_LIMITS_MB = listOf(50, 100, 150)
    fun preloadLimit(mb: Int): Int = if (mb in PRELOAD_LIMITS_MB) mb else 100

    /** Pure: a saved or picked count as one of [PRELOAD_CHOICES] (anything else is off). */
    fun preloadCount(n: Int): Int = if (n in PRELOAD_CHOICES) n else 0

    fun settings(c: Context): Settings {
        val p = prefs(c)
        return Settings(
            tapZones = p.getBoolean("tap_zones", true),
            volumeKeys = p.getBoolean("volume_keys", false),
            keepScreenOn = p.getBoolean("keep_on", true),
            cutout = p.getBoolean("cutout", true),
            pageNumber = p.getBoolean("page_number", true),
            background = Background.entries.firstOrNull { it.key == p.getString("background", null) } ?: Background.BLACK,
            webtoonGap = p.getBoolean("webtoon_gap", false),
            webtoonFitWidth = p.getBoolean("webtoon_fit_width", true),
            autoSpeed = p.getInt("auto_speed", 3).coerceIn(1, 10),
            dim = p.getInt("dim", 0).coerceIn(0, 80),
            grayscale = p.getBoolean("grayscale", false),
            invert = p.getBoolean("invert", false),
            rotation = dev.asfakul.yumeiro.ui.components.ReaderRotation.of(p.getString("rotation", null)),
            loadAll = p.getBoolean("load_all", false), originalQuality = p.getBoolean("original_quality", false),
            preloadChapters = preloadCount(p.getInt("preload_chapters", 0)),
            preloadWifiOnly = p.getBoolean("preload_wifi_only", true), preloadLimitMb = preloadLimit(p.getInt("preload_limit_mb", 100)),
        )
    }

    fun save(c: Context, s: Settings) {
        prefs(c).edit().putBoolean("tap_zones", s.tapZones).putBoolean("volume_keys", s.volumeKeys).putBoolean("keep_on", s.keepScreenOn).putBoolean("cutout", s.cutout)
            .putBoolean("page_number", s.pageNumber).putString("background", s.background.key).putBoolean("webtoon_gap", s.webtoonGap).putBoolean("webtoon_fit_width", s.webtoonFitWidth)
            .putInt("auto_speed", s.autoSpeed.coerceIn(1, 10)).putInt("dim", s.dim.coerceIn(0, 80))
            .putBoolean("grayscale", s.grayscale).putBoolean("invert", s.invert).putString("rotation", s.rotation.key)
            .putBoolean("load_all", s.loadAll).putBoolean("original_quality", s.originalQuality).putInt("preload_chapters", preloadCount(s.preloadChapters))
            .putBoolean("preload_wifi_only", s.preloadWifiOnly).putInt("preload_limit_mb", preloadLimit(s.preloadLimitMb)).apply()
    }
}
