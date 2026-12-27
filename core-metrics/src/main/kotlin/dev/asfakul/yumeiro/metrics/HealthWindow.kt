/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.metrics

/**
 * 22-Dec item 74 (core-metrics) / item 72: the pure counting rules behind feature health. No Android, no app code.
 * An event list is a list of times in ms; only times inside the window count.
 */
object HealthWindow {
    enum class Level { HEALTHY, DEGRADED, FAILING }

    /** Events in the last [windowMs] at [now]; future times and older times do not count. */
    fun count(at: List<Long>, now: Long, windowMs: Long): Int = at.count { now - it in 0 until windowMs }

    /** None = Healthy, under [failingAt] = Degraded, [failingAt] or more = Failing. */
    fun level(at: List<Long>, now: Long, windowMs: Long, failingAt: Int): Level {
        val n = count(at, now, windowMs)
        return when {
            n == 0 -> Level.HEALTHY
            n < failingAt -> Level.DEGRADED
            else -> Level.FAILING
        }
    }
}

/** 22-Dec item 72 C: starts that crashed before the app was ready; Safe Mode turns on at [safeAfter]. */
object CrashStreak {
    fun next(crashedStarts: Int, safeAfter: Int): Pair<Int, Boolean> = (crashedStarts + 1).let { it to (it >= safeAfter) }
}
