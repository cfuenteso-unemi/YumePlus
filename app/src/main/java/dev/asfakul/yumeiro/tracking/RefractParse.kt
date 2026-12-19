/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.tracking

import dev.asfakul.yumeiro.tracking.RefractLists.UserList
import dev.asfakul.yumeiro.tracking.TrackerLists.Entry
import dev.asfakul.yumeiro.tracking.TrackerLists.Kind
import dev.asfakul.yumeiro.tracking.TrackerLists.Service
import dev.asfakul.yumeiro.tracking.TrackerLists.Status
import org.json.JSONArray

/** r61 (message 16): Refract's answers (OpenAPI `LibraryItem`, `ListItem`, `List`) in the app's tracker vocabulary. Pure → unit tested. */
object RefractParse {
    private val IMDB_ID = Regex("tt\\d{5,10}")

    /** Pure → unit tested: Refract's library status in the app's one vocabulary. */
    fun status(s: String?): Status? = when (s) {
        "in_progress", "up_to_date" -> Status.CURRENT
        "planned" -> Status.PLANNING
        "completed" -> Status.COMPLETED
        "on_hold" -> Status.PAUSED
        "dropped" -> Status.DROPPED
        else -> null
    }

    /** Pure → unit tested: the app's status as Refract's. */
    fun refractStatus(s: Status): String = when (s) {
        Status.CURRENT, Status.REPEATING -> "in_progress"
        Status.PLANNING -> "planned"
        Status.COMPLETED -> "completed"
        Status.PAUSED -> "on_hold"
        Status.DROPPED -> "dropped"
    }

    /** Pure → unit tested: a key-free poster for an IMDb id. */
    fun poster(imdb: String?): String? = imdb?.takeIf { it.matches(IMDB_ID) }?.let { "https://images.metahub.space/poster/medium/$it/img" }

    /** Pure → unit tested: `LibraryItem` / `ListItem` rows (a missing status, as on the watchlist and lists, is [fallback]). */
    fun parseItems(a: JSONArray, fallback: Status = Status.PLANNING): List<Entry> = (0 until a.length()).mapNotNull { i ->
        val o = a.optJSONObject(i) ?: return@mapNotNull null
        val ids = o.optJSONObject("ids") ?: return@mapNotNull null
        val id = ids.optString("refract").takeIf { it.isNotBlank() && it != "null" } ?: return@mapNotNull null
        val title = listOf(o.optString("title"), o.optString("original_title")).firstOrNull { it.isNotBlank() && it != "null" } ?: return@mapNotNull null
        val imdb = ids.optString("imdb").takeIf { it.isNotBlank() && it != "null" }
        val rewatch = !o.isNull("revisit") && o.optJSONObject("revisit") != null
        val st = status(o.optString("status").takeIf { it.isNotBlank() && it != "null" }) ?: fallback
        Entry(
            Service.REFRACT, id, title, poster(imdb), if (rewatch && st == Status.CURRENT) Status.REPEATING else st,
            o.optJSONObject("progress")?.optInt("watched_episodes") ?: 0, null, Kind.VIDEO,
            o.optInt("year").takeIf { it > 0 },
        )
    }

    /** Pure → unit tested: `List` rows. */
    fun parseLists(a: JSONArray): List<UserList> = (0 until a.length()).mapNotNull { i ->
        val o = a.optJSONObject(i) ?: return@mapNotNull null
        val id = o.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
        UserList(id, o.optString("name").ifBlank { "List" }, o.optInt("item_count"), o.optBoolean("is_smart"))
    }
}
