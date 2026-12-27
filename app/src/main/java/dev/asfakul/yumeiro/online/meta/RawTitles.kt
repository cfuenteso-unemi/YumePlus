/*
 * Copyright (C) 2026 Yumeiro contributors.
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 */
package dev.asfakul.yumeiro.online.meta

import android.content.Context

/**
 * r72 item 43 A: "Show raw title names as given". A source's home rows and search give a title as the site writes it
 * ("Tantara (2026) Season 1 (P.1 & P.2) NetFlix : Dual-Audio (Hindi-Korean)"); many sources then fill the title page
 * from TMDB and give the short TMDB name ("Tantara"). Yumeiro never renames a title itself: poster cards always show
 * the source's own name. With the switch on, the title page (and what My List / Favorites save) keeps the name from
 * the card that was tapped, also when the page is opened later from the library or history (the last 600 raw names
 * are kept per profile).
 */
object RawTitles {
    private const val FILE = "raw_titles"
    private const val KEEP = 600

    /** The card's name, kept for the title at [key] ("api|url"). Blank names are ignored. */
    fun remember(context: Context, key: String, raw: String?) {
        val name = tidy(raw) ?: return
        val p = prefs(context)
        if (p.getString(key, null) == name) return
        val e = p.edit().putString(key, name).putLong("t|$key", System.currentTimeMillis())
        val keys = p.all.keys.filter { !it.startsWith("t|") }
        if (keys.size >= KEEP) keys.sortedBy { p.getLong("t|$it", 0L) }.take(keys.size - KEEP + 1).forEach { e.remove(it).remove("t|$it") }
        e.apply()
    }

    fun get(context: Context, key: String): String? = prefs(context).getString(key, null)

    private fun prefs(context: Context) =
        context.getSharedPreferences(dev.asfakul.yumeiro.profiles.Profiles.prefsName(context, FILE), Context.MODE_PRIVATE)

    // region pure (unit tested)

    /** A name as shown on one line: line breaks become spaces, runs of spaces collapse; null when blank. */
    internal fun tidy(raw: String?): String? {
        if (raw == null) return null
        // Same result as a "\\s+" regex replace without compiling a regex (it runs while a title page is drawn;
        // weekly run 51632555911 caught that on the main thread). \s is these six characters in Java's regex.
        val one = buildString(raw.length) {
            var inRun = false
            for (ch in raw) {
                val ws = ch == ' ' || ch == '\t' || ch == '\n' || ch == '\u000B' || ch == '\u000C' || ch == '\r'
                if (!ws) append(ch) else if (!inRun) append(' ')
                inRun = ws
            }
        }
        return one.trim().takeIf { it.isNotEmpty() }
    }

    /** The name a title page shows: the source's raw name when the switch is on and one is known, else [loaded]. */
    internal fun shown(rawOn: Boolean, raw: String?, loaded: String): String =
        if (rawOn) tidy(raw) ?: loaded else loaded

    // endregion
}
