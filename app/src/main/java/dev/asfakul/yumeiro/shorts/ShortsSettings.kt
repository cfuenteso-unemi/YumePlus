/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.shorts

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * r76 Q3b / item 84 H: Settings › Shorts, per profile. Live: the Shorts page reads [state] while it plays.
 */
object ShortsSettings {
    enum class Axis { VERTICAL, HORIZONTAL }

    data class State(
        val enabled: Boolean = true,
        /** Playback speed in Shorts (Shorts only; the regular player keeps its own). */
        val speed: Float = 1f,
        /** At the end of a title's first episode, go to the next title. Off = the episode plays again. */
        val autoAdvance: Boolean = true,
        /** While watching a title on ("Continue"), its next episode starts by itself. */
        val autoNextEpisode: Boolean = true,
        val swipe: Boolean = true,
        val axis: Axis = Axis.VERTICAL,
        /** A tap shows the controls (off: a tap pauses / plays). */
        val controlsOnTap: Boolean = true,
        val muteOnOpen: Boolean = false,
        /** Item 84 H: a Short that cannot play moves on by itself (off: it waits with Retry). */
        val autoSkip: Boolean = true,
    )

    const val FILE = "shorts_settings"
    val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    @Volatile private var loaded = false

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(dev.asfakul.yumeiro.profiles.Profiles.prefsName(c, FILE), Context.MODE_PRIVATE)

    @Synchronized fun init(c: Context) {
        if (loaded) return
        loaded = true
        val p = prefs(c)
        _state.value = State(
            enabled = p.getBoolean("enabled", true),
            speed = clampSpeed(p.getFloat("speed", 1f)),
            autoAdvance = p.getBoolean("auto_advance", true),
            autoSkip = p.getBoolean("auto_skip", true),
            autoNextEpisode = p.getBoolean("auto_next_episode", true),
            swipe = p.getBoolean("swipe", true),
            axis = runCatching { Axis.valueOf(p.getString("axis", null) ?: "VERTICAL") }.getOrDefault(Axis.VERTICAL),
            controlsOnTap = p.getBoolean("controls_on_tap", true),
            muteOnOpen = p.getBoolean("mute_on_open", false),
        )
    }

    fun update(c: Context, change: (State) -> State) {
        init(c)
        val s = change(_state.value).let { it.copy(speed = clampSpeed(it.speed)) }
        _state.value = s
        prefs(c).edit()
            .putBoolean("enabled", s.enabled).putFloat("speed", s.speed).putBoolean("auto_advance", s.autoAdvance).putBoolean("auto_skip", s.autoSkip)
            .putBoolean("auto_next_episode", s.autoNextEpisode).putBoolean("swipe", s.swipe).putString("axis", s.axis.name)
            .putBoolean("controls_on_tap", s.controlsOnTap).putBoolean("mute_on_open", s.muteOnOpen)
            .apply()
    }

    /** Pure: the nearest offered speed. */
    fun clampSpeed(v: Float): Float = SPEEDS.minByOrNull { kotlin.math.abs(it - v) } ?: 1f

    /** Pure: what happens when an episode ends. */
    enum class End { REPEAT, NEXT_TITLE, NEXT_EPISODE, STOP }

    fun onEnd(s: State, continuing: Boolean, hasNextEpisode: Boolean, hasNextTitle: Boolean): End = when {
        continuing && hasNextEpisode -> if (s.autoNextEpisode) End.NEXT_EPISODE else End.STOP
        continuing -> if (s.autoAdvance && hasNextTitle) End.NEXT_TITLE else End.STOP
        s.autoAdvance && hasNextTitle -> End.NEXT_TITLE
        else -> End.REPEAT
    }

    internal fun resetForTest() { loaded = false; _state.value = State() }
}
