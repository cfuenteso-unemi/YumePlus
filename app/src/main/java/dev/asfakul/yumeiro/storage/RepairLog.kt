/*
 * Yumeiro — Copyright (C) 2026 siamform
 * forkbycarl changes (2026-12-20): one log for every repairer (folders, downloads, covers, updates), by category.
 * Licensed under the GNU General Public License v3.0 or later.
 */
package dev.asfakul.yumeiro.storage

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.json.JSONObject

/**
 * forkbycarl REPAIR-LOG: what each repairer found and did, one JSON line per action in `files/repair-log.jsonl`
 * (newest kept, at most [MAX] lines). Categories: [DOWNLOADS], [FOLDERS], [COVERS], [UPDATES].
 */
object RepairLog {
    const val DOWNLOADS = "Descargas"
    const val FOLDERS = "Carpetas"
    const val COVERS = "Portadas"
    const val UPDATES = "Actualizaciones"
    val categories = listOf(FOLDERS, DOWNLOADS, COVERS, UPDATES)

    private const val MAX = 600
    private val lock = Any()
    private val shown = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)

    data class Entry(val at: Long, val category: String, val action: String, val problem: String, val result: String) {
        fun time(): String = shown.format(Date(at))
    }

    private fun file(c: Context) = File(c.applicationContext.filesDir, "repair-log.jsonl")

    fun add(c: Context, category: String, action: String, problem: String, result: String) {
        synchronized(lock) {
            runCatching {
                val f = file(c)
                val line = JSONObject().put("at", System.currentTimeMillis()).put("c", category)
                    .put("a", action).put("p", problem.take(300)).put("r", result.take(300)).toString()
                val old = if (f.isFile) f.readLines().filter { it.isNotBlank() } else emptyList()
                f.writeText((old + line).takeLast(MAX).joinToString("\n") + "\n")
            }
        }
    }

    /** Newest first; [category] null = all. */
    fun read(c: Context, category: String? = null): List<Entry> = synchronized(lock) {
        runCatching {
            val f = file(c)
            if (!f.isFile) return@runCatching emptyList<Entry>()
            f.readLines().mapNotNull { line ->
                runCatching {
                    val o = JSONObject(line)
                    Entry(o.optLong("at"), o.optString("c"), o.optString("a"), o.optString("p"), o.optString("r"))
                }.getOrNull()
            }.asReversed().filter { category == null || it.category == category }
        }.getOrDefault(emptyList())
    }

    fun clear(c: Context) = synchronized(lock) { runCatching { file(c).delete() }; Unit }

    /** Plain text, grouped by category, for sharing or a quick read. */
    fun text(c: Context): String {
        val all = read(c)
        if (all.isEmpty()) return "El registro de reparadores está vacío."
        return all.groupBy { it.category }.entries.joinToString("\n\n") { (cat, list) ->
            "== $cat ==\n" + list.joinToString("\n") { "${it.time()} · ${it.action} · ${it.problem} · ${it.result}" }
        }
    }
}
