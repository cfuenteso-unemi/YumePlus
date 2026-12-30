/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.subtitles.auto

import android.content.Context
import dev.asfakul.yumeiro.network.NetworkClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipInputStream
import kotlinx.coroutines.currentCoroutineContext

/**
 * #109 item 5: the on-device speech models (Vosk's small models, 30–100 MB each). They are not in the APK: the list
 * comes from Vosk's own model index, a model is downloaded once when its language is first used, checked against
 * the index's MD5 and unpacked under `filesDir/vosk/`. Downloaded models can be removed from the same dialog.
 */
object AutoModels {
    @Volatile internal var indexUrl = "https://alphacephei.com/vosk/models/model-list.json"
    private const val INDEX_FILE = "vosk-index.json"
    private const val INDEX_MAX_AGE_MS = 24L * 3_600_000L
    private const val BUFFER = 64 * 1024

    data class Model(val lang: String, val name: String, val url: String, val md5: String, val sizeText: String)

    /** Vosk's language codes that differ from the app's. */
    private val CODE = mapOf("cn" to "zh", "ua" to "uk", "vn" to "vi", "kz" to "kk", "en-us" to "en")

    /** Pure: the small, current models in Vosk's index, one per language (US English for "en"). */
    internal fun parseIndex(json: String): List<Model> {
        val arr = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
        val all = (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            if (o.optString("type") != "small" || o.optString("obsolete") == "true") return@mapNotNull null
            val url = o.optString("url").takeIf { it.startsWith("https://") } ?: return@mapNotNull null
            val raw = o.optString("lang")
            Model(CODE[raw] ?: raw, o.optString("name"), url, o.optString("md5"), o.optString("size_text"))
        }
        return all.groupBy { it.lang }.map { (_, list) -> list.maxBy { it.name } }.sortedBy { it.lang }
    }

    private fun root(c: Context) = File(c.applicationContext.filesDir, "vosk")

    /** The index (refreshed once a day; the saved copy is used when offline). Network; IO. */
    suspend fun available(c: Context): List<Model> = withContext(Dispatchers.IO) {
        val saved = File(root(c).apply { mkdirs() }, INDEX_FILE)
        val fresh = saved.exists() && System.currentTimeMillis() - saved.lastModified() < INDEX_MAX_AGE_MS
        if (!fresh) runCatching {
            NetworkClient.get().newCall(Request.Builder().url(indexUrl).build()).execute().use { r ->
                if (r.isSuccessful) r.body.string().takeIf { parseIndex(it).isNotEmpty() }?.let { saved.writeText(it) }
            }
        }
        parseIndex(runCatching { saved.readText() }.getOrDefault(""))
    }

    /** Where [m] is unpacked once downloaded (null when it isn't). */
    fun installed(c: Context, m: Model): File? = File(root(c), m.name).takeIf { File(it, ".ready").exists() }

    fun installedNames(c: Context): Set<String> = root(c).listFiles()?.filter { File(it, ".ready").exists() }?.map { it.name }?.toSet().orEmpty()

    fun remove(c: Context, name: String) { File(root(c), name).takeIf { it.parentFile == root(c) }?.deleteRecursively() }

    /** Downloads, checks and unpacks [m]; [progress] gets 0..100. Network; IO. */
    suspend fun download(c: Context, m: Model, progress: (Int) -> Unit): File = withContext(Dispatchers.IO) {
        installed(c, m)?.let { return@withContext it }
        val zip = File(root(c).apply { mkdirs() }, "${m.name}.zip.part")
        try {
            val md = MessageDigest.getInstance("MD5")
            NetworkClient.forTransfer().newCall(Request.Builder().url(m.url).build()).execute().use { r ->
                if (!r.isSuccessful) error("HTTP ${r.code}")
                val total = r.body.contentLength()
                r.body.byteStream().use { input ->
                    zip.outputStream().use { out ->
                        val buf = ByteArray(BUFFER)
                        var done = 0L
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n); md.update(buf, 0, n); done += n
                            if (total > 0) progress((done * 100 / total).toInt())
                        }
                    }
                }
            }
            val sum = md.digest().joinToString("") { "%02x".format(it) }
            check(m.md5.isBlank() || sum.equals(m.md5, true)) { "The speech model download was damaged. Try again." }
            unzip(zip, root(c), m.name)
            File(root(c), m.name).also { File(it, ".ready").writeText(m.url) }
        } finally {
            zip.delete()
        }
    }

    /** Unpacks [zip] under [into]/[name]; entries outside that folder are refused. */
    internal fun unzip(zip: File, into: File, name: String) {
        val dest = File(into, name).canonicalFile
        dest.deleteRecursively()
        ZipInputStream(zip.inputStream().buffered()).use { z ->
            generateSequence { z.nextEntry }.forEach { e -> unpackEntry(z, e, dest) }
        }
    }

    private fun unpackEntry(z: ZipInputStream, e: java.util.zip.ZipEntry, dest: File) {
        // Vosk's zips hold one top folder named like the model; it is dropped so files land in [dest].
        val rel = e.name.replace('\\', '/').substringAfter('/', "")
        if (rel.isEmpty()) return
        val f = File(dest, rel).canonicalFile
        require(f.path.startsWith(dest.path + File.separator)) { "bad entry ${e.name}" }
        if (e.isDirectory) {
            f.mkdirs()
        } else {
            f.parentFile?.mkdirs()
            f.outputStream().use { z.copyTo(it) }
        }
    }
}
