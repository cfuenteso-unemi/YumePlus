/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.reddit

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** R28 item 23 / r31 §12: the person's saved subreddits (quick links to reddit.com). Stored on the device only. */
object RedditPrefs {
    private const val FILE = "reddit_prefs"
    val DEFAULT_SUBS = listOf("anime", "AnimeClips", "manga", "movies")

    private val _subs = MutableStateFlow(DEFAULT_SUBS)
    val subs: StateFlow<List<String>> = _subs.asStateFlow()
    @Volatile private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        val sp = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        _subs.value = sp.getString("subs", null)?.split(',')?.mapNotNull { RedditWeb.nameOf(it) }?.distinctBy { it.lowercase() } ?: DEFAULT_SUBS
        loaded = true
    }

    /** Adds a subreddit (any form [RedditWeb.nameOf] reads); returns its name, or null when it isn't one. */
    fun add(context: Context, input: String): String? {
        val n = RedditWeb.nameOf(input) ?: return null
        if (_subs.value.none { it.equals(n, true) }) saveSubs(context, _subs.value + n)
        return _subs.value.first { it.equals(n, true) }
    }

    fun remove(context: Context, name: String) = saveSubs(context, _subs.value.filterNot { it.equals(name, true) })

    private fun saveSubs(context: Context, list: List<String>) {
        _subs.value = list
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString("subs", list.joinToString(",")).apply()
    }

    /** Tests start clean. */
    fun reset(context: Context) {
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().clear().apply()
        loaded = false; load(context)
    }
}
