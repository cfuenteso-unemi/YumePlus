/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.space

import android.content.Context
import dev.asfakul.yumeiro.ui.navigation.NavPrefs.Shortcut
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * r31 §5: the tools in Yumeiro Space, in the person's order. The catalogue is [Shortcut] (the same pages the bar
 * can link to, with the same icons and open action), so Space and the bar never disagree about what a tool is.
 */
object SpacePrefs {
    private const val PREFS = "yumeiro_space"
    private const val KEY = "tools"

    /** §5 defaults, in this order. */
    val DEFAULTS: List<Shortcut> = listOf(
        Shortcut.YUMIX, Shortcut.SHORTS, Shortcut.YTMUSIC, Shortcut.YOUTUBE, Shortcut.LIVE,
        Shortcut.ASSISTANT, Shortcut.TELEGRAM, Shortcut.CLOUD, Shortcut.REDDIT, Shortcut.WEBSITES, Shortcut.MANGA,
        Shortcut.NOVELS, Shortcut.EXTENSIONS, Shortcut.SETTINGS, Shortcut.DEVICE_VIDEOS, Shortcut.OFFLINE, Shortcut.AUDIO, Shortcut.AUDIO_STORIES,
    )

    private val _tools = MutableStateFlow<List<Shortcut>?>(null)

    fun tools(context: Context): StateFlow<List<Shortcut>?> {
        if (_tools.value == null) _tools.value = load(context)
        return _tools.asStateFlow()
    }

    fun current(context: Context): List<Shortcut> = _tools.value ?: load(context).also { _tools.value = it }

    /** Tools that can still be added (every catalogue entry not in Space yet). */
    fun addable(context: Context): List<Shortcut> = current(context).let { now -> Shortcut.entries.filter { it !in now } }

    fun add(context: Context, s: Shortcut) { val now = current(context); if (s !in now) save(context, now + s) }

    fun remove(context: Context, s: Shortcut) = save(context, current(context) - s)

    /** Moves [s] by [delta] places (negative = earlier); out of range moves are ignored. */
    fun move(context: Context, s: Shortcut, delta: Int) {
        val now = current(context).toMutableList()
        val from = now.indexOf(s); val to = from + delta
        if (from < 0 || to !in now.indices) return
        now.removeAt(from); now.add(to, s)
        save(context, now)
    }

    fun reset(context: Context) = save(context, DEFAULTS)

    /** Tests only: forget the in-memory copy so the next read comes from storage (a fresh process). */
    internal fun forgetCache() { _tools.value = null }

    /** Stored ids to tools: unknown ids are dropped, repeats keep the first, nothing stored = defaults. */
    internal fun parse(raw: String?): List<Shortcut> {
        if (raw == null) return DEFAULTS
        return raw.split(',').mapNotNull { Shortcut.of(it.trim()) }.distinct()
    }

    /**
     * r53: tools that joined the defaults after people had arranged their Space. Each goes in once, next to its
     * neighbour from [DEFAULTS]; a later removal sticks because it is remembered as seen.
     */
    private val ADDED_LATER: List<Shortcut> = listOf(Shortcut.CLOUD, Shortcut.AUDIO_STORIES, Shortcut.OFFLINE, Shortcut.SHORTS)
    private const val SEEN = "seen_new"

    /** [list] with each not-yet-seen later tool put after the default tool before it. Pure. */
    internal fun withNewTools(list: List<Shortcut>, seen: Set<String>): List<Shortcut> {
        val out = list.toMutableList()
        ADDED_LATER.filter { it.id !in seen && it !in out }.forEach { s ->
            val before = DEFAULTS.getOrNull(DEFAULTS.indexOf(s) - 1)
            val at = out.indexOf(before)
            if (at >= 0) out.add(at + 1, s) else out.add(s)
        }
        return out
    }

    private fun load(context: Context): List<Shortcut> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY, null)
        val seen = prefs.getStringSet(SEEN, emptySet()).orEmpty()
        if (raw == null || ADDED_LATER.all { it.id in seen }) return parse(raw)
        val list = withNewTools(parse(raw), seen)
        prefs.edit().putString(KEY, list.joinToString(",") { it.id }).putStringSet(SEEN, ADDED_LATER.mapTo(HashSet()) { it.id }).apply()
        return list
    }

    private fun save(context: Context, list: List<Shortcut>) {
        val clean = list.distinct()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, clean.joinToString(",") { it.id })
            .putStringSet(SEEN, ADDED_LATER.mapTo(HashSet()) { it.id }).apply()
        _tools.value = clean
    }
}
