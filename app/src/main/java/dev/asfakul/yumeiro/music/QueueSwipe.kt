/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.music

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 22-Dec item 60-A: what a swipe on a song in the music queue does. Default: left = Remove from queue,
 * right = Play next. Settings > Music & sound > Queue changes them (per profile).
 */
object QueueSwipe {
    enum class Action(val code: String) {
        REMOVE("remove"), PLAY_NEXT("next"), MOVE_TO_END("end"), NONE("none");
        companion object { fun of(c: String?, d: Action) = entries.firstOrNull { it.code == c } ?: d }
    }

    private const val PREFS = "music_queue_swipe"
    private val _left = MutableStateFlow(Action.REMOVE)
    private val _right = MutableStateFlow(Action.PLAY_NEXT)
    val left: StateFlow<Action> = _left.asStateFlow()
    val right: StateFlow<Action> = _right.asStateFlow()

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(dev.asfakul.yumeiro.profiles.Profiles.prefsName(c, PREFS), Context.MODE_PRIVATE)

    fun load(c: Context) {
        val p = prefs(c)
        _left.value = Action.of(p.getString("left", null), Action.REMOVE)
        _right.value = Action.of(p.getString("right", null), Action.PLAY_NEXT)
    }

    fun set(c: Context, leftSide: Boolean, a: Action) {
        if (leftSide) _left.value = a else _right.value = a
        prefs(c).edit().putString(if (leftSide) "left" else "right", a.code).apply()
    }

    /** Pure: the queue after moving [from] to [to] (indices into the old list); out of range = unchanged. */
    fun <T> moved(queue: List<T>, from: Int, to: Int): List<T> {
        if (from !in queue.indices || to !in queue.indices || from == to) return queue
        return queue.toMutableList().apply { add(to, removeAt(from)) }
    }

    /** Pure: where Play next puts the song at [from] when [current] is playing. */
    fun playNextTarget(from: Int, current: Int): Int = if (from > current) current + 1 else current
}
