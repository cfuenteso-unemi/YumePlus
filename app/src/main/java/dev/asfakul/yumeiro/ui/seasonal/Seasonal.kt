/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.seasonal

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalDate

/** 22-Dec item 83 A/E: Settings > Look & feel > Seasonal theme. Auto follows the date; On any day; Off all season. */
enum class SeasonMode(val code: String) {
    AUTO("auto"), ON("on"), OFF("off");

    companion object {
        fun of(code: String?): SeasonMode = entries.firstOrNull { it.code == code } ?: AUTO
    }
}

enum class SeasonGreeting { CHRISTMAS, NEW_YEAR, HOLIDAYS }

/** What decides how much snow falls (item 83 D). */
data class SnowEnv(
    val tv: Boolean,
    val lowEnd: Boolean,
    val powerSave: Boolean,
    val reducedMotion: Boolean,
    val snowOn: Boolean,
)

/**
 * Item 83: the pure rules. The winter season runs 1 December – 6 January (Epiphany, when decorations come down), so
 * in Auto the theme goes away by itself on 7 January. Studied (behaviour only): StreamLah shows a few faint flakes in
 * December, never on a TV, never over a video or a reader; YouTube Music / Spotify / Netflix keep seasonal touches to
 * light overlays, a greeting and a row, never a different layout.
 */
object SeasonRules {
    const val FLAKES_PHONE = 36
    const val FLAKES_LOW_END = 18
    private const val FLAKES_MIN = 6
    const val MAX_SLOW_STEPS = 3
    private const val SEASON_LAST_JAN_DAY = 6

    fun inSeason(d: LocalDate): Boolean = d.monthValue == 12 || (d.monthValue == 1 && d.dayOfMonth <= SEASON_LAST_JAN_DAY)

    fun active(mode: SeasonMode, d: LocalDate): Boolean = when (mode) {
        SeasonMode.ON -> true
        SeasonMode.OFF -> false
        SeasonMode.AUTO -> inSeason(d)
    }

    fun greeting(d: LocalDate): SeasonGreeting = when {
        d.monthValue == 12 && d.dayOfMonth in 24..26 -> SeasonGreeting.CHRISTMAS
        (d.monthValue == 12 && d.dayOfMonth == 31) || (d.monthValue == 1 && d.dayOfMonth <= 2) -> SeasonGreeting.NEW_YEAR
        else -> SeasonGreeting.HOLIDAYS
    }

    /**
     * How many flakes: none on a TV, with Battery saver, with animations off or when the user turned snow off; half on
     * a low-end phone; halved again for every time the frame guard saw slow frames, none after [MAX_SLOW_STEPS].
     */
    fun flakes(env: SnowEnv, slowSteps: Int): Int {
        if (!env.snowOn || !animates(env, slowSteps)) return 0
        val n = (if (env.lowEnd) FLAKES_LOW_END else FLAKES_PHONE) shr slowSteps.coerceAtLeast(0)
        return if (n < FLAKES_MIN) 0 else n
    }

    /**
     * Whether the winter scene moves (aurora drift, twinkling lights, snow) or is drawn once as a still picture: still on
     * a TV, with Battery saver, with animations off, or once the frame guard stepped down [MAX_SLOW_STEPS] times.
     */
    fun animates(env: SnowEnv, slowSteps: Int): Boolean =
        !env.tv && !env.powerSave && !env.reducedMotion && slowSteps < MAX_SLOW_STEPS

    /** The greeting shows at most once a day, only while the theme is active and the message is on. */
    fun showGreeting(messageOn: Boolean, active: Boolean, lastShownDay: Long, today: Long): Boolean =
        messageOn && active && lastShownDay != today
}

/** Item 83 E: the three switches, kept per profile (`seasonal` is in Profiles.SCOPED_PREFS, so in backups too). */
object SeasonalSettings {
    private const val PREFS = "seasonal"
    private val _mode = MutableStateFlow(SeasonMode.AUTO)
    val mode: StateFlow<SeasonMode> = _mode.asStateFlow()
    private val _snow = MutableStateFlow(true)
    val snow: StateFlow<Boolean> = _snow.asStateFlow()
    private val _message = MutableStateFlow(true)
    val message: StateFlow<Boolean> = _message.asStateFlow()
    private val _slowSteps = MutableStateFlow(0)

    /**
     * The frame guard's step-downs on this phone, kept across starts. It used to live in the composition, so every cold
     * start and every return to Home ran the full scene again for 3 x 90 slow frames while the app was starting (gate
     * 51963103459, api36: a 4 s render stall and an ANR in R77's cold-start loop). Changing the mode or the Snowfall
     * switch starts it fresh.
     */
    val slowSteps: StateFlow<Int> = _slowSteps.asStateFlow()

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(
        dev.asfakul.yumeiro.profiles.Profiles.prefsName(c, PREFS), Context.MODE_PRIVATE,
    )

    fun load(c: Context) {
        val p = runCatching { prefs(c) }.getOrNull() ?: return
        _mode.value = SeasonMode.of(p.getString("mode", null))
        _snow.value = p.getBoolean("snow", true)
        _message.value = p.getBoolean("message", true)
        _slowSteps.value = p.getInt("slow_steps", 0).coerceIn(0, SeasonRules.MAX_SLOW_STEPS)
    }

    fun setMode(c: Context, m: SeasonMode) { _mode.value = m; _slowSteps.value = 0; prefs(c).edit().putString("mode", m.code).putInt("slow_steps", 0).apply() }
    fun setSnow(c: Context, on: Boolean) { _snow.value = on; _slowSteps.value = 0; prefs(c).edit().putBoolean("snow", on).putInt("slow_steps", 0).apply() }

    /** The frame guard saw slow frames: one step calmer, now and on the next starts. */
    fun noteSlow(c: Context) {
        val n = (_slowSteps.value + 1).coerceAtMost(SeasonRules.MAX_SLOW_STEPS)
        _slowSteps.value = n
        runCatching { prefs(c).edit().putInt("slow_steps", n).apply() }
    }
    fun setMessage(c: Context, on: Boolean) { _message.value = on; prefs(c).edit().putBoolean("message", on).apply() }

    fun lastGreetingDay(c: Context): Long = runCatching { prefs(c).getLong("greeted", -1L) }.getOrDefault(-1L)
    fun markGreeted(c: Context, day: Long) { prefs(c).edit().putLong("greeted", day).apply() }
}

/**
 * Today from the platform calendar. On the Android 7 TV build java.time is the desugared copy, and its first
 * `LocalDate.now()` loads the whole time-zone database on the caller's thread: 1,986 ms on the main thread in gate
 * run 51912159298 (tv-api24). `LocalDate.of` needs no zone rules, so composition never pays that cost.
 */
internal fun platformToday(): LocalDate {
    val c = java.util.Calendar.getInstance()
    return LocalDate.of(c.get(java.util.Calendar.YEAR), c.get(java.util.Calendar.MONTH) + 1, c.get(java.util.Calendar.DAY_OF_MONTH))
}
