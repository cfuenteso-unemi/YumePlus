/*
 * Yumeiro — Copyright (C) 2026 siamform
 * forkbycarl changes (2026-12-12): titles whose source failed during the last library updates.
 * Licensed under the GNU General Public License v3.0 or later.
 */
package dev.asfakul.yumeiro.fork

import android.content.Context
import android.util.Log
import dev.asfakul.yumeiro.data.SafeJsonFile
import dev.asfakul.yumeiro.profiles.Profiles
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Like Mihon's "Update errors": a title that could not be checked stays in this list (per profile) until a later
 * update checks it well. [kind] is "manga", "anime" or "novel"; [id] is the title's key in that library.
 */
object UpdateFailures {
    private const val MAX = 200

    data class Failure(val kind: String, val id: String, val title: String, val source: String, val message: String, val at: Long)

    internal fun byKind(failures: List<Failure>): List<Pair<String, List<Failure>>> =
        listOf("manga", "anime", "novel").mapNotNull { kind ->
            failures.filter { it.kind == kind }.takeIf { it.isNotEmpty() }?.let { kind to it }
        }

    private val _changes = MutableStateFlow(0)
    /** Goes up after every write, so the page reads again. */
    val changes: StateFlow<Int> = _changes.asStateFlow()

    private fun file(c: Context): File = Profiles.file(c, "fork/failures.json").also { it.parentFile?.mkdirs() }

    @Synchronized
    fun read(c: Context): List<Failure> = SafeJsonFile.read(file(c)) { text ->
        val a = JSONArray(text)
        (0 until a.length()).map {
            val o = a.getJSONObject(it)
            Failure(o.optString("kind"), o.optString("id"), o.optString("title"), o.optString("source"), o.optString("message"), o.optLong("at"))
        }
    }.value.orEmpty()

    private fun write(c: Context, list: List<Failure>) {
        val a = JSONArray()
        list.forEach {
            a.put(JSONObject().put("kind", it.kind).put("id", it.id).put("title", it.title).put("source", it.source).put("message", it.message).put("at", it.at))
        }
        runCatching { SafeJsonFile.write(file(c), a.toString()) }.onFailure { Log.w("UpdateFailures", "save", it) }
        _changes.value++
    }

    @Synchronized
    fun add(c: Context, kind: String, id: String, title: String, source: String, message: String) {
        val rest = read(c).filterNot { it.kind == kind && it.id == id }
        write(c, (listOf(Failure(kind, id, title, source, message, System.currentTimeMillis())) + rest).take(MAX))
        UpdateProgress.recordFailure(kind, id)
    }

    /** The title was checked well: it leaves the list. */
    @Synchronized
    fun clear(c: Context, kind: String, id: String) {
        val all = read(c)
        if (all.none { it.kind == kind && it.id == id }) return
        write(c, retained(all, cleared = setOf(kind to id)))
    }

    internal fun retained(all: List<Failure>, library: Map<String, Set<String>>? = null, cleared: Set<Pair<String, String>> = emptySet()) =
        all.filter { (library == null || it.id in library[it.kind].orEmpty()) && (it.kind to it.id) !in cleared }

    @Synchronized
    fun prune(c: Context, library: Map<String, Set<String>>): List<Failure> {
        val all = read(c)
        return retained(all, library).also { if (it.size != all.size) write(c, it) }
    }

    @Synchronized
    fun clearIds(c: Context, kind: String, ids: Set<String>) {
        val all = read(c)
        val keep = retained(all, cleared = ids.map { kind to it }.toSet())
        if (keep.size != all.size) write(c, keep)
    }

    @Synchronized
    fun clearAll(c: Context, kind: String) {
        val all = read(c)
        if (all.none { it.kind == kind }) return
        write(c, all.filterNot { it.kind == kind })
    }
}
