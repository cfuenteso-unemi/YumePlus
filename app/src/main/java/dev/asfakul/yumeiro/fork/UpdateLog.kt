/*
 * Yumeiro — Copyright (C) 2026 siamform
 * forkbycarl changes (2026-12-13): a log of every library update.
 * Licensed under the GNU General Public License v3.0 or later.
 */
package dev.asfakul.yumeiro.fork

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * forkbycarl UPD-LOG: each update of manga, anime and novels writes what it did to a log in the app's files
 * (`files/update_logs/<manga|anime|novel>.log`): why it ran (manual, category, automatic), how many titles the library
 * has and how many the categories and «Omitir» options left, and for every title OK / ERROR / OMITIDO with the reason.
 * Novedades shows it ("Ver registro") and it can be shared. At most ~400 KB per kind (oldest lines dropped).
 */
object UpdateLog {
    const val MANGA = "manga"
    const val ANIME = "anime"
    const val NOVEL = "novel"
    private const val MAX_BYTES = 400_000L
    private val lock = Any()
    private val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

    fun file(c: Context, kind: String): File = dev.asfakul.yumeiro.profiles.Profiles.file(c.applicationContext, "update_logs/$kind.log")

    fun line(c: Context, kind: String, text: String) {
        synchronized(lock) {
            runCatching {
                val f = file(c, kind).also { it.parentFile?.mkdirs() }
                f.appendText("[" + time.format(Date()) + "] " + text.replace('\n', ' ') + "\n")
                if (f.length() > MAX_BYTES) {
                    val keep = f.readText().let { it.substring(it.length / 2) }.substringAfter('\n')
                    f.writeText(keep)
                }
            }
        }
    }

    fun read(c: Context, kind: String): String = synchronized(lock) { runCatching { file(c, kind).readText() }.getOrDefault("") }

    fun clear(c: Context, kind: String) { synchronized(lock) { file(c, kind).delete() } }

    /** Pure: the first line of a run. */
    internal fun startLine(trigger: String, library: Int, afterCategories: Int, afterSkip: Int): String =
        "=== INICIO ($trigger) · en biblioteca: $library · tras categorías excluidas: $afterCategories · a revisar tras «Omitir»: $afterSkip"

    /** Pure: the last line of a run. */
    internal fun endLine(seconds: Long, planned: Int, ok: Int, errors: Int, skipped: Int, fresh: Int): String =
        "=== FIN · ${seconds}s · previstos: $planned · revisados: $ok · errores: $errors · omitidos: $skipped · con novedades: $fresh"

    fun trigger(manual: Boolean, only: Boolean = false): String = when {
        only -> "manual, una categoría"
        manual -> "manual"
        else -> "automática"
    }
}
