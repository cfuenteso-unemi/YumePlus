package dev.asfakul.yumeiro.sources.tachiyomi

import android.content.Context
import android.os.SystemClock
import dev.asfakul.yumeiro.addons.AddonManager
import dev.asfakul.yumeiro.data.SafeJsonFile
import dev.asfakul.yumeiro.sources.tachiyomi.TachiyomiExtensions.Repo
import dev.asfakul.yumeiro.storage.AppLog
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable

/** Cache decoded v1/v2 data only. A failed refresh never replaces a usable index. */
internal object ExtensionIndexCache {
    @Serializable
    data class Snapshot(
        val lastCheckedAt: Long,
        val index: TachiyomiIndex.Parsed,
        val documents: Map<String, Document> = emptyMap(),
    )

    @Serializable
    data class Document(val digest: String, val etag: String? = null, val lastModified: String? = null)

    private data class Local(val snapshot: Snapshot?)

    private val memory = ConcurrentHashMap<String, Local>()
    private val files = ConcurrentHashMap<Triple<File, TachiyomiExtensions.Kind, String>, File>()
    private val locks = ConcurrentHashMap<String, Mutex>()
    private val failedAt = ConcurrentHashMap<String, Long>()

    private fun file(c: Context, repo: Repo): File =
        files.computeIfAbsent(Triple(c.filesDir, repo.kind, repo.url)) {
            val digest = MessageDigest.getInstance("SHA-256").digest(repo.url.toByteArray())
                .joinToString("") { "%02x".format(it) }
            File(c.filesDir, "tachiyomi/indices/${repo.kind}-$digest.json")
        }

    private fun checks(c: Context) = c.getSharedPreferences("extension_index_checked", Context.MODE_PRIVATE)

    private fun read(c: Context, f: File): Snapshot? = memory.computeIfAbsent(f.path) {
        val started = SystemClock.elapsedRealtime()
        val snapshot = SafeJsonFile.read(f) {
            TachiyomiRuntime.json.decodeFromString(Snapshot.serializer(), it)
        }.value?.let { it.copy(lastCheckedAt = maxOf(it.lastCheckedAt, checks(c).getLong(f.name, 0L))) }
        AppLog.extension(c, "índice local", "${f.name} ${snapshot?.lastCheckedAt ?: "miss"} ms=${SystemClock.elapsedRealtime() - started}")
        Local(snapshot)
    }.snapshot

    fun local(c: Context, repo: Repo) = read(c, file(c, repo))

    fun checkedAt(c: Context, repo: Repo): Long = memory[file(c, repo).path]?.snapshot?.lastCheckedAt ?: 0L

    suspend fun get(
        c: Context, repo: Repo, force: Boolean, fetch: suspend (Snapshot?) -> Snapshot,
    ): TachiyomiIndex.Parsed {
        val f = file(c, repo)
        val requested = System.currentTimeMillis()
        return locks.getOrPut(f.path) { Mutex() }.withLock {
            val old = read(c, f)
            val now = System.currentTimeMillis()
            if (old != null && (old.lastCheckedAt in requested..now ||
                    (!force && now - old.lastCheckedAt in 0 until AddonManager.CHECK_MS))) {
                AppLog.extension(c, "índice hit", "${repo.url} lastCheckedAt=${old.lastCheckedAt}")
                return@withLock old.index
            }
            val failure = failedAt[f.path] ?: c.getSharedPreferences("extension_index_retry", Context.MODE_PRIVATE)
                .getLong(f.name, 0L)
            if (!force && now - failure in 0 until AddonManager.CHECK_MS) {
                AppLog.extension(c, "esperando próximo intervalo", repo.url)
                return@withLock old?.index ?: error("Sin índice local para ${repo.url}")
            }
            AppLog.extension(c, "consulta", "${repo.url} force=$force lastCheckedAt=${old?.lastCheckedAt}")
            val started = SystemClock.elapsedRealtime()
            try {
                val downloaded = fetch(old)
                val index = downloaded.index
                val pin = repo.fingerprint ?: old?.index?.meta?.fingerprint
                val key = index.meta.fingerprint
                require(pin == null || key == null ||
                    TachiyomiIndex.cleanFingerprint(pin) == TachiyomiIndex.cleanFingerprint(key)) {
                    "Cambió el certificado del repositorio ${repo.url}"
                }
                val saved = downloaded.copy(
                    lastCheckedAt = System.currentTimeMillis(),
                    index = if (key == null && pin != null) index.copy(meta = index.meta.copy(fingerprint = pin)) else index,
                )
                val unchanged = old != null && saved.index === old.index && saved.documents == old.documents
                if (unchanged) checks(c).edit().putLong(f.name, saved.lastCheckedAt).apply()
                else {
                    f.parentFile?.mkdirs()
                    SafeJsonFile.write(f, TachiyomiRuntime.json.encodeToString(Snapshot.serializer(), saved))
                    checks(c).edit().remove(f.name).apply()
                }
                failedAt.remove(f.path)
                if (failure != 0L) c.getSharedPreferences("extension_index_retry", Context.MODE_PRIVATE)
                    .edit().remove(f.name).apply()
                memory[f.path] = Local(saved)
                AppLog.extension(c, if (unchanged) "índice sin cambios" else "índice guardado",
                    "${repo.url} entradas=${index.entries.size} ms=${SystemClock.elapsedRealtime() - started}")
                saved.index
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val at = System.currentTimeMillis()
                failedAt[f.path] = at
                c.getSharedPreferences("extension_index_retry", Context.MODE_PRIVATE).edit().putLong(f.name, at).apply()
                AppLog.extension(c, "error de índice", "${repo.url} local=${old != null} ms=${SystemClock.elapsedRealtime() - started} $e")
                if (force) throw e
                old?.index ?: throw e
            }
        }
    }
}
