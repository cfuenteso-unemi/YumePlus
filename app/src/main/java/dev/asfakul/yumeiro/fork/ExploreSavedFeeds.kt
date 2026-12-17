/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.fork

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/** A source-scoped search the user follows in Explore's feed. */
data class ExploreSavedQuery(
    val sourceKind: String,
    val sourceId: String,
    val sourceName: String,
    val query: String,
) {
    val key: String get() = "$sourceKind|$sourceId|${query.trim().lowercase(Locale.ROOT)}"
}

/** Saved source searches, separate from the library's new-chapter notifications. */
object ExploreSavedFeeds {
    private const val FILE = "explore_saved_feeds"
    private const val KEY = "queries"
    private const val MAX_QUERIES = 60
    private val _queries = MutableStateFlow<List<ExploreSavedQuery>>(emptyList())
    val queries: StateFlow<List<ExploreSavedQuery>> = _queries.asStateFlow()
    @Volatile private var loaded = false

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    @Synchronized
    fun ensureLoaded(context: Context) {
        if (loaded) return
        val raw = prefs(context).getString(KEY, null)
        _queries.value = if (raw.isNullOrBlank()) emptyList() else try {
            val json = JSONArray(raw)
            (0 until json.length()).mapNotNull { i ->
                val item = json.optJSONObject(i) ?: return@mapNotNull null
                val kind = item.optString("kind")
                val id = item.optString("id")
                val name = item.optString("name")
                val query = item.optString("query")
                if (kind !in KINDS || id.isBlank() || query.isBlank()) null
                else ExploreSavedQuery(kind, id, name.ifBlank { id }, query)
            }.distinctBy { it.key }.take(MAX_QUERIES)
        } catch (e: Exception) {
            Log.w("ExploreSavedFeeds", "Couldn't read saved searches", e)
            emptyList()
        }
        loaded = true
    }

    fun add(context: Context, additions: List<ExploreSavedQuery>): Int {
        ensureLoaded(context)
        val before = _queries.value
        val known = before.mapTo(HashSet()) { it.key }
        val added = additions.distinctBy { it.key }.count { it.key !in known }
        val after = merge(before, additions)
        _queries.value = after
        persist(context, after)
        return added
    }

    fun remove(context: Context, key: String) {
        ensureLoaded(context)
        val after = _queries.value.filterNot { it.key == key }
        _queries.value = after
        persist(context, after)
    }

    fun matching(queries: List<ExploreSavedQuery>, kind: String, sourceKind: String?, sourceId: String?): List<ExploreSavedQuery> =
        queries.filter { (kind == "ALL" || it.sourceKind == kind) && (sourceKind == null || it.sourceKind == sourceKind) && (sourceId == null || it.sourceId == sourceId) }

    fun merge(existing: List<ExploreSavedQuery>, additions: List<ExploreSavedQuery>): List<ExploreSavedQuery> =
        (additions.asReversed() + existing).distinctBy { it.key }.take(MAX_QUERIES)

    private fun persist(context: Context, queries: List<ExploreSavedQuery>) {
        val json = JSONArray()
        queries.forEach { query ->
            json.put(JSONObject().put("kind", query.sourceKind).put("id", query.sourceId).put("name", query.sourceName).put("query", query.query))
        }
        prefs(context).edit { putString(KEY, json.toString()) }
    }

    private val KINDS = setOf("VIDEO", "MANGA", "NOVELS")
}
