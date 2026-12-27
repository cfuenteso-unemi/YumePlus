/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.tracking

import dev.asfakul.yumeiro.tracking.TrackerLists.Status
import org.json.JSONObject

/**
 * r75 Q1: MangaBaka's sync rules, pure (no network; unit tested in MangaBakaTest). [MangaBakaApi] applies them.
 *
 * MangaBaka's sync guide, the same rules Ito, Mihon and Kototoro keep:
 *  - Only [WRITE_STATES] are sent (never `on_hold` / `planned`); a state Yumeiro does not know is refused.
 *  - Reading never creates an entry ([autoPatch]): only a series being read / reread moves forward, and a planned or
 *    considered one becomes "reading". Completed, paused, dropped and volume-only entries are left alone, and nothing
 *    is completed from a chapter count (MangaBaka's totals are not dependable).
 *  - Ratings and dates are sent only when the person changes them in the tracking sheet ([Extra]).
 */
object MangaBakaRules {
    val WRITE_STATES = setOf("considering", "plan_to_read", "reading", "completed", "paused", "dropped", "rereading")
    private val ID_QUERY = Regex("^(?:id|mb|mangabaka)\\s*:\\s*(\\d{1,10})$", RegexOption.IGNORE_CASE)
    private val ID_LINK = Regex("mangabaka\\.(?:org|dev)/(?:manga|series|novel)?/?(\\d{1,10})", RegexOption.IGNORE_CASE)

    /** What the library holds for one series. */
    data class Entry(val state: String?, val chapter: Double?, val volume: Double?, val rating: Int?, val start: String?, val finish: String?)

    /** The fields only the sheet sends (null = leave as it is; a blank date clears it). */
    data class Extra(val volume: Int? = null, val rating: Int? = null, val start: String? = null, val finish: String? = null)

    /** Yumeiro's status for a MangaBaka state; null for a state Yumeiro does not know (refused). */
    fun statusOf(state: String?): Status? = when (state) {
        "reading" -> Status.CURRENT
        "rereading" -> Status.REPEATING
        "plan_to_read", "considering" -> Status.PLANNING
        "completed" -> Status.COMPLETED
        "paused" -> Status.PAUSED
        "dropped" -> Status.DROPPED
        else -> null
    }

    /**
     * The state to write for [s]. [current] is kept when it already means [s] ("considering" stays considering), and
     * a reread stays a reread (the sheet shows it as "Reading").
     */
    fun stateFor(s: Status, current: String? = null): String = when {
        current != null && current in WRITE_STATES && statusOf(current) == s -> current
        s == Status.CURRENT && current == "rereading" -> current
        else -> when (s) {
            Status.CURRENT -> "reading"; Status.REPEATING -> "rereading"; Status.PLANNING -> "plan_to_read"
            Status.COMPLETED -> "completed"; Status.PAUSED -> "paused"; Status.DROPPED -> "dropped"
        }
    }

    /** The series id in a typed `id:123`, `mb:123` or a mangabaka.org link; null for a title search. */
    fun idQuery(q: String): Long? = (ID_QUERY.find(q.trim()) ?: ID_LINK.find(q.trim()))?.groupValues?.get(1)?.toLongOrNull()

    /** The `type` filters: novels only for a novel, every comic type for manga. */
    fun typesFor(novel: Boolean): List<String> = if (novel) listOf("novel") else listOf("manga", "manhwa", "manhua", "oel", "other")

    /** A score the account accepts: 0 (none) or a multiple of [steps] in steps..100. */
    fun snapScore(v: Int, steps: Int): Int {
        val s = MangaBaka.stepsOf(steps)
        return if (v <= 0) 0 else ((Math.round(v.toDouble() / s) * s).toInt()).coerceIn(s, 100)
    }

    /** A date typed in the sheet: `YYYY-MM-DD` in 1679..2262, or blank (= none). Null = not a date. */
    fun dateOrBlank(s: String): String? {
        val t = s.trim()
        val year = runCatching { java.time.LocalDate.parse(t).year }.getOrNull()
        return when {
            t.isEmpty() -> ""
            year != null && year in 1679..2262 -> t
            else -> null
        }
    }

    /**
     * The automatic write for chapter [unit] read to its end, or null for none: forward only, never a new entry,
     * never over a completed / paused / dropped / unknown / volume-only entry.
     */
    fun autoPatch(e: Entry?, unit: Int): JSONObject? {
        val volumeOnly = e != null && e.chapter == null && (e.volume ?: 0.0) > 0
        if (e == null || unit <= 0 || volumeOnly) return null
        val have = e.chapter ?: 0.0
        return when (e.state) {
            "reading", "rereading" -> JSONObject().put("progress_chapter", unit).takeIf { unit > have }
            "plan_to_read", "considering" -> JSONObject().put("state", "reading").put("progress_chapter", maxOf(unit.toDouble(), have).toInt())
            else -> null
        }
    }
}
