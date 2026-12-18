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

    fun file(c: Context, kind: String): File {
        val profiles = dev.asfakul.yumeiro.profiles.Profiles
        val profile = profiles.currentId(c)
        val custom = dev.asfakul.yumeiro.storage.StorageRoot.folderFile(c, "logs/$profile")
            ?.takeIf { it.isDirectory && it.canWrite() }
        return custom?.let { File(it, "$kind.log") } ?: profiles.file(c.applicationContext, "update_logs/$kind.log")
    }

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

    /** Why Android stopped a worker (WorkInfo.STOP_REASON_*), in words. */
    fun stopReason(code: Int): String = when (code) {
        1 -> "cancelada o reemplazada por otra actualización"
        2 -> "Android la apartó (más prioridad para otra tarea)"
        3 -> "el sistema la detuvo (tiempo agotado)"
        4 -> "la app pasó a segundo plano sin permiso"
        5 -> "falta de batería"; 6 -> "no estaba cargando"; 7 -> "se perdió la conexión"; 8 -> "dispositivo inactivo"
        9 -> "poco almacenamiento"; 10 -> "límite de uso de Android"; 11 -> "restricción de segundo plano de Android"
        12 -> "Android pidió detenerla"; 13 -> "permiso de la app"; 14 -> "ahorro de batería"
        15 -> "restricción del sistema"; 16 -> "Android la detuvo"
        else -> "motivo $code"
    }

    fun trigger(manual: Boolean, only: Boolean = false): String = when {
        only -> "manual, una categoría"
        manual -> "manual"
        else -> "automática"
    }
}
