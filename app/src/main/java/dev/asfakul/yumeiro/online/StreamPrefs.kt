/*
 * Copyright (C) 2026 Yumeiro contributors.
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 */
package dev.asfakul.yumeiro.online

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 22-Dec item 30: Settings → Video quality & playback → Streaming. How a source is chosen (the best one plays at once,
 * or the person picks), whether a source that fails is replaced by the next one by itself, recap skipping and the
 * quality badges. Per profile: the file is in [dev.asfakul.yumeiro.profiles.ProfilePrefs.SETTINGS]. StateFlows, so a
 * change applies to the next source list / episode without a restart.
 */
object StreamPrefs {
    enum class Pick(val label: String, val detail: String) {
        BEST("Play the best source", "Starts at once on the best match for your quality and audio"),
        ASK("Let me pick", "Lists the sources and waits for you to choose one"),
        ;
        val title: String get() = if (this == BEST) dev.asfakul.yumeiro.l10n.tr(dev.asfakul.yumeiro.R.string.r71_st_pick_best, label)
            else dev.asfakul.yumeiro.l10n.tr(dev.asfakul.yumeiro.R.string.r71_st_pick_ask, label)
        val subtitle: String get() = if (this == BEST) dev.asfakul.yumeiro.l10n.tr(dev.asfakul.yumeiro.R.string.r71_st_pick_best_sub, detail)
            else dev.asfakul.yumeiro.l10n.tr(dev.asfakul.yumeiro.R.string.r71_st_pick_ask_sub, detail)
    }

    internal const val FILE = "yu_streaming"
    private val _pick = MutableStateFlow(Pick.BEST)
    val pick: StateFlow<Pick> = _pick.asStateFlow()
    private val _autoSwitch = MutableStateFlow(true)
    /** A source that fails is replaced by the next one by itself (off: the player says so and the person picks). */
    val autoSwitch: StateFlow<Boolean> = _autoSwitch.asStateFlow()
    private val _skipRecap = MutableStateFlow(true)
    /** With "Skip automatically" on, recaps are skipped too (off: recaps get the Skip button only). */
    val skipRecap: StateFlow<Boolean> = _skipRecap.asStateFlow()
    private val _streamBadges = MutableStateFlow(true)
    val streamBadges: StateFlow<Boolean> = _streamBadges.asStateFlow()
    private val _posterBadges = MutableStateFlow(true)
    val posterBadges: StateFlow<Boolean> = _posterBadges.asStateFlow()
    @Volatile private var loaded = false

    fun init(context: Context) {
        if (loaded) return
        val p = prefs(context)
        _pick.value = Pick.entries.firstOrNull { it.name == p.getString("pick", null) } ?: Pick.BEST
        _autoSwitch.value = p.getBoolean("auto_switch", true)
        _skipRecap.value = p.getBoolean("skip_recap", true)
        _streamBadges.value = p.getBoolean("stream_badges", true)
        _posterBadges.value = p.getBoolean("poster_badges", true)
        loaded = true
    }

    fun setPick(c: Context, v: Pick) { _pick.value = v; prefs(c).edit().putString("pick", v.name).apply() }
    fun setAutoSwitch(c: Context, v: Boolean) { _autoSwitch.value = v; prefs(c).edit().putBoolean("auto_switch", v).apply() }
    fun setSkipRecap(c: Context, v: Boolean) { _skipRecap.value = v; prefs(c).edit().putBoolean("skip_recap", v).apply() }
    fun setStreamBadges(c: Context, v: Boolean) { _streamBadges.value = v; prefs(c).edit().putBoolean("stream_badges", v).apply() }
    fun setPosterBadges(c: Context, v: Boolean) { _posterBadges.value = v; prefs(c).edit().putBoolean("poster_badges", v).apply() }

    /** Whether an automatic skip of a segment of [kind] happens (the switch "Skip automatically" is checked by the caller). */
    fun autoSkips(kind: dev.asfakul.yumeiro.online.anime.AniSkip.Kind): Boolean =
        kind != dev.asfakul.yumeiro.online.anime.AniSkip.Kind.RECAP || _skipRecap.value

    /** A source's facts line, without its quality when the badges are off. */
    fun factsLine(f: SourceFacts.Facts): String = (if (_streamBadges.value) f else f.copy(quality = null)).line

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    internal fun resetForTest() {
        loaded = false; _pick.value = Pick.BEST; _autoSwitch.value = true; _skipRecap.value = true; _streamBadges.value = true; _posterBadges.value = true
    }
}
