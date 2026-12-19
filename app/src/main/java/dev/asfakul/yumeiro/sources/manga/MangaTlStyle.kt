/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.manga

import android.content.Context

/**
 * r62 item 10 (4): how translated text is drawn over a page. The reader's translation sheet shows a live preview
 * bubble with these settings before they are applied to the pages ([MangaTlStyle.Style] is saved only on Apply).
 *
 * Fonts: the phone's own families (sans, serif, mono, condensed) need nothing extra. The others are free Google
 * Fonts, fetched by the system's font provider on first use (Play services) and drawn in the system font until they
 * arrive, or when the phone has no provider. Arabic has its own choices (Naskh is the plain book style, Kufi is
 * angular, Cairo / Tajawal are modern sans); Bengali and Devanagari get Noto families too.
 */
object MangaTlStyle {
    enum class Font(val key: String, val label: String, val google: String? = null, val system: String? = null, val script: String? = null) {
        DEFAULT("default", "System"),
        SERIF("serif", "Serif", system = "serif"),
        MONO("mono", "Monospace", system = "monospace"),
        CONDENSED("condensed", "Condensed", system = "sans-serif-condensed"),
        COMIC("comic", "Comic Neue", google = "Comic Neue"),
        HAND("hand", "Patrick Hand", google = "Patrick Hand"),
        BANGERS("bangers", "Bangers", google = "Bangers"),
        NOTO_NASKH("naskh", "Noto Naskh Arabic", google = "Noto Naskh Arabic", script = "ar"),
        NOTO_KUFI("kufi", "Noto Kufi Arabic", google = "Noto Kufi Arabic", script = "ar"),
        CAIRO("cairo", "Cairo", google = "Cairo", script = "ar"),
        TAJAWAL("tajawal", "Tajawal", google = "Tajawal", script = "ar"),
        AMIRI("amiri", "Amiri", google = "Amiri", script = "ar"),
        HIND_SILIGURI("hind_siliguri", "Hind Siliguri", google = "Hind Siliguri", script = "bn"),
        NOTO_BENGALI("noto_bengali", "Noto Sans Bengali", google = "Noto Sans Bengali", script = "bn"),
        NOTO_DEVANAGARI("noto_devanagari", "Noto Sans Devanagari", google = "Noto Sans Devanagari", script = "hi");
        companion object { fun of(k: String?) = entries.firstOrNull { it.key == k } ?: DEFAULT }
    }

    /** The fonts worth offering for target language [dst]: the general ones, plus that script's own. */
    fun fontsFor(dst: String): List<Font> = Font.entries.filter { it.script == null || it.script == dst }

    enum class Weight(val key: String, val value: Int) {
        NORMAL("normal", 400), MEDIUM("medium", 500), BOLD("bold", 700), BLACK("black", 900);
        companion object { fun of(k: String?) = entries.firstOrNull { it.key == k } ?: MEDIUM }
    }

    enum class Align(val key: String) {
        START("start"), CENTER("center"), END("end");
        companion object { fun of(k: String?) = entries.firstOrNull { it.key == k } ?: CENTER }
    }

    /** Text colours offered (ARGB); the bubble's fill has its own list. */
    val TEXT_COLORS = listOf(0xFF000000, 0xFF1A1A1A, 0xFFFFFFFF, 0xFF0D47A1, 0xFFB71C1C, 0xFF1B5E20)
    val FILL_COLORS = listOf(0xFFFFFFFF, 0xFFFFF8E1, 0xFF000000, 0xFF263238)

    /**
     * [sizeSp] 0 = fit each bubble (shrinks long text, grows short text up to [maxSp]); else a fixed size that still
     * shrinks when it would overflow the bubble. [fillAlpha] 0–100 % (0 = text straight on the art, with an outline).
     */
    data class Style(
        val font: Font = Font.DEFAULT,
        val sizeSp: Int = 0,
        val maxSp: Int = 20,
        val color: Long = 0xFF000000,
        val fill: Long = 0xFFFFFFFF,
        val fillAlpha: Int = 94,
        val weight: Weight = Weight.MEDIUM,
        val align: Align = Align.CENTER,
    ) {
        /** Short text for tests and the preview's semantics: every visible choice. */
        fun describe(): String = "font=${font.key} size=$sizeSp max=$maxSp color=%08X fill=%08X alpha=$fillAlpha weight=${weight.key} align=${align.key}".format(color, fill)
    }

    const val MIN_SP = 6
    val SIZE_CHOICES = listOf(0, 10, 12, 14, 16, 18, 20, 24, 28)

    private fun prefs(c: Context) = c.getSharedPreferences("manga_reader", Context.MODE_PRIVATE)

    fun get(c: Context): Style {
        val p = prefs(c)
        return Style(
            font = Font.of(p.getString("tl_font", null)),
            sizeSp = p.getInt("tl_size", 0).let { if (it in SIZE_CHOICES) it else 0 },
            maxSp = p.getInt("tl_max", 20).coerceIn(10, 32),
            color = p.getLong("tl_color", 0xFF000000),
            fill = p.getLong("tl_fill", 0xFFFFFFFF),
            fillAlpha = p.getInt("tl_fill_alpha", 94).coerceIn(0, 100),
            weight = Weight.of(p.getString("tl_weight", null)),
            align = Align.of(p.getString("tl_align", null)),
        )
    }

    fun save(c: Context, s: Style) {
        prefs(c).edit().putString("tl_font", s.font.key).putInt("tl_size", s.sizeSp).putInt("tl_max", s.maxSp).putLong("tl_color", s.color)
            .putLong("tl_fill", s.fill).putInt("tl_fill_alpha", s.fillAlpha).putString("tl_weight", s.weight.key).putString("tl_align", s.align.key).apply()
    }

    /** Pure: the largest and smallest size the bubble's text may take. */
    fun sizeRange(s: Style): Pair<Int, Int> = if (s.sizeSp == 0) MIN_SP to s.maxSp else MIN_SP to s.sizeSp

    /** Pure: text colour that stays readable on [fill] when the person picked the same colour for both. */
    fun readable(s: Style): Long {
        if (s.fillAlpha < 30 || s.color != s.fill) return s.color
        return if (luma(s.fill) > 0.5f) 0xFF000000 else 0xFFFFFFFF
    }

    fun luma(argb: Long): Float {
        val r = (argb shr 16 and 0xFF) / 255f; val g = (argb shr 8 and 0xFF) / 255f; val b = (argb and 0xFF) / 255f
        return 0.2126f * r + 0.7152f * g + 0.0722f * b
    }
}
