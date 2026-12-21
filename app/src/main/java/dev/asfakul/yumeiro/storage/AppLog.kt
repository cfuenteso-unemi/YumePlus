package dev.asfakul.yumeiro.storage

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext

/** Private diagnostics, separate from repair history. One writer, two bounded segments per category. */
object AppLog {
    enum class Category(val label: String) {
        EXTENSIONS("Extensiones"), CACHE("Caché"), DOWNLOADS("Descargas y SAF"),
        LIBRARY("Biblioteca / Actualizaciones"), GENERAL("Otros / General")
    }

    private val worker = java.util.concurrent.Executors.newSingleThreadExecutor()
    private val dispatcher = worker.asCoroutineDispatcher()
    private val clock = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
    private val secrets = Regex("""(https?://)(?:[^/\s@]+@)?([^\s?#]+)(?:[?#]\S*)?""")
    private fun file(c: Context, category: Category) = File(c.filesDir, "diagnostics/${category.name}.log")

    fun extension(c: Context, step: String, detail: String) = add(c, Category.EXTENSIONS, step, detail)
    fun cache(c: Context, step: String, detail: String) = add(c, Category.CACHE, step, detail)
    fun storage(c: Context, step: String, detail: String) = add(c, Category.DOWNLOADS, step, detail)
    fun library(c: Context, step: String, detail: String) = add(c, Category.LIBRARY, step, detail)
    fun general(c: Context, step: String, detail: String) = add(c, Category.GENERAL, step, detail)

    private fun add(c: Context, category: Category, step: String, detail: String) {
        val app = c.applicationContext
        val at = System.currentTimeMillis()
        worker.execute {
            runCatching {
                val f = file(app, category)
                f.parentFile?.mkdirs()
                if (f.length() >= 128 * 1024) {
                    val old = File(f.path + ".old")
                    old.delete()
                    if (!f.renameTo(old)) return@execute
                }
                val clean = secrets.replace(detail) { it.groupValues[1] + it.groupValues[2] }
                    .replace('\n', ' ').replace('\r', ' ').take(900)
                f.appendText("${clock.format(Date(at))} · $step · $clean\n")
            }
        }
    }

    suspend fun read(c: Context, category: Category): List<String> = withContext(dispatcher) {
        val f = file(c, category)
        listOf(f, File(f.path + ".old")).filter { it.isFile }.flatMap { it.readLines().asReversed() }
    }

    suspend fun clear(c: Context, category: Category?) = withContext(dispatcher) {
        Category.entries.filter { category == null || it == category }.forEach {
            val f = file(c, it)
            for (part in listOf(f, File(f.path + ".old"))) {
                check(!part.exists() || part.delete()) { "No se pudo borrar $part" }
            }
        }
    }
}
