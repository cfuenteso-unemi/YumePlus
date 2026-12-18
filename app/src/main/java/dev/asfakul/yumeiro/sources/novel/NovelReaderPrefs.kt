/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.novel

import android.content.Context
import android.view.KeyEvent

/**
 * R29 item 3: the novel reader's look and controls, kept on the phone. Pure rules (keys, taps, auto-scroll speed,
 * next-chapter cache) are here so they are tested on the JVM.
 */
object NovelReaderPrefs {
    /** Page colours: background and text (ARGB). [APP] follows the app's dark theme. */
    enum class Theme(val key: String, val bg: Long, val fg: Long) {
        APP("app", 0xFF121212, 0xFFE8E8E8),
        BLACK("black", 0xFF000000, 0xFFCFCFCF),
        SEPIA("sepia", 0xFFF3E9D2, 0xFF4A3B2A),
        PAPER("paper", 0xFFFAFAF7, 0xFF1E1E1E),
        NIGHT("night", 0xFF1B2330, 0xFFC9D3E0),
    }

    enum class Font(val key: String) { SANS("sans"), SERIF("serif"), MONO("mono") }

    data class Settings(
        val size: Int = 18,
        val lineHeight: Float = 1.6f,
        val margin: Int = 20,
        val font: Font = Font.SANS,
        val theme: Theme = Theme.APP,
        val justify: Boolean = false,
        val keepScreenOn: Boolean = true,
        val volumeKeys: Boolean = false,
        val tapToScroll: Boolean = false,
        val bilingual: Boolean = false,
        val autoSpeed: Int = 3,
        val ttsRate: Float = 1.0f,
        val ttsContinue: Boolean = true,
        /** r53 item 16: follow the phone, or hold portrait / landscape while reading. */
        val rotation: dev.asfakul.yumeiro.ui.components.ReaderRotation = dev.asfakul.yumeiro.ui.components.ReaderRotation.FOLLOW,
    )

    const val MIN_SIZE = 14
    const val MAX_SIZE = 28
    val LINE_HEIGHTS = listOf(1.3f, 1.6f, 1.9f, 2.2f)
    val MARGINS = listOf(8, 20, 32, 44)
    val TTS_RATES = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
    const val MIN_AUTO = 1
    const val MAX_AUTO = 10

    private fun prefs(c: Context) = c.getSharedPreferences("novel_reader", Context.MODE_PRIVATE)

    fun load(c: Context): Settings {
        val p = prefs(c)
        return Settings(
            size = p.getInt("size", 18).coerceIn(MIN_SIZE, MAX_SIZE),
            lineHeight = p.getFloat("line_height", 1.6f).coerceIn(1.0f, 3.0f),
            margin = p.getInt("margin", 20).coerceIn(0, 64),
            font = Font.entries.firstOrNull { it.key == p.getString("font", null) } ?: Font.SANS,
            theme = Theme.entries.firstOrNull { it.key == p.getString("theme", null) } ?: Theme.APP,
            justify = p.getBoolean("justify", false),
            keepScreenOn = p.getBoolean("keep_on", true),
            volumeKeys = p.getBoolean("volume_keys", false),
            tapToScroll = p.getBoolean("tap_scroll", false),
            bilingual = p.getBoolean("bilingual", false),
            autoSpeed = p.getInt("auto_speed", 3).coerceIn(MIN_AUTO, MAX_AUTO),
            ttsRate = p.getFloat("tts_rate", 1.0f).coerceIn(0.5f, 3f),
            ttsContinue = p.getBoolean("tts_continue", true),
            rotation = dev.asfakul.yumeiro.ui.components.ReaderRotation.of(p.getString("rotation", null)),
        )
    }

    fun save(c: Context, s: Settings) {
        prefs(c).edit().putInt("size", s.size).putFloat("line_height", s.lineHeight).putInt("margin", s.margin)
            .putString("font", s.font.key).putString("theme", s.theme.key).putBoolean("justify", s.justify)
            .putBoolean("keep_on", s.keepScreenOn).putBoolean("volume_keys", s.volumeKeys).putBoolean("tap_scroll", s.tapToScroll)
            .putBoolean("bilingual", s.bilingual).putInt("auto_speed", s.autoSpeed).putFloat("tts_rate", s.ttsRate)
            .putBoolean("tts_continue", s.ttsContinue).putString("rotation", s.rotation.key).apply()
    }

    /** Auto-scroll speed in dp per second for level [level] (1 slow … 10 fast). */
    fun autoDpPerSecond(level: Int): Float = 12f + (level.coerceIn(MIN_AUTO, MAX_AUTO) - 1) * 10f

    /** +1 a screen forward, -1 back, null not a reading key (left to the system or to button focus). */
    fun key(keyCode: Int, volumeKeys: Boolean): Int? = when (keyCode) {
        KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_PAGE_DOWN, KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> 1
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_MEDIA_REWIND -> -1
        KeyEvent.KEYCODE_VOLUME_DOWN -> if (volumeKeys) 1 else null
        KeyEvent.KEYCODE_VOLUME_UP -> if (volumeKeys) -1 else null
        else -> null
    }

    /** A tap at [y] of [h] with tap-to-scroll on: top third back a screen (-1), bottom third forward (+1), else 0. */
    fun tap(y: Float, h: Float, on: Boolean): Int {
        if (!on || h <= 0f) return 0
        val f = y / h
        return when { f < 0.3f -> -1; f > 0.7f -> 1; else -> 0 }
    }

    /** Share of the chapter read, 0–100, from the reading spot (0..1). */
    fun percent(spot: Float): Int = (spot.coerceIn(0f, 1f) * 100f + 0.5f).toInt().coerceIn(0, 100)
}

/**
 * R29 item 3: the next chapter's text, fetched while the current one is read so Next opens at once. Holds only
 * a few chapters (text only, small) and is keyed by plugin and chapter path.
 */
object NovelChapterCache {
    private const val MAX = 4
    private val map = object : LinkedHashMap<String, String>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?) = size > MAX
    }

    private fun key(pluginId: String, path: String) = "$pluginId|$path"
    @Synchronized fun get(pluginId: String, path: String): String? = map[key(pluginId, path)]
    @Synchronized fun put(pluginId: String, path: String, html: String) { map[key(pluginId, path)] = html }
    @Synchronized fun clear() = map.clear()
}
