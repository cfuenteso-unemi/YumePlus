package dev.asfakul.yumeiro.sources.tachiyomi

import android.content.Context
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
    data class Snapshot(val lastCheckedAt: Long, val index: TachiyomiIndex.Parsed)

    private val memory = ConcurrentHashMap<String, Snapshot>()
    private val locks = ConcurrentHashMap<String, Mutex>()
    private val failedAt = ConcurrentHashMap<String, Long>()

    private fun file(c: Context, repo: Repo): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(repo.url.toByteArray())
            .joinToString("") { "%02x".format(it) }
        return File(c.filesDir, "tachiyomi/indices/${repo.kind}-$digest.json")
    }

    private fun read(c: Context, repo: Repo): Snapshot? {
        val f = file(c, repo)
        memory[f.path]?.let { return it }
        val snapshot = SafeJsonFile.read(f) {
            TachiyomiRuntime.json.decodeFromString(Snapshot.serializer(), it)
        }.value
        AppLog.extension(c, "índice local", "${repo.url} ${snapshot?.lastCheckedAt ?: "miss"}")
        return snapshot?.let { memory.putIfAbsent(f.path, it) ?: it }
    }

    fun local(c: Context, repo: Repo) = read(c, repo)

    fun checkedAt(c: Context, repo: Repo): Long = memory[file(c, repo).path]?.lastCheckedAt ?: 0L

    suspend fun get(c: Context, repo: Repo, force: Boolean, fetch: suspend () -> TachiyomiIndex.Parsed): TachiyomiIndex.Parsed {
        val f = file(c, repo)
        val requested = System.currentTimeMillis()
        return locks.getOrPut(f.path) { Mutex() }.withLock {
            val old = read(c, repo)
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
            try {
                val index = fetch()
                val pin = repo.fingerprint ?: old?.index?.meta?.fingerprint
                val key = index.meta.fingerprint
                require(pin == null || key == null ||
                    TachiyomiIndex.cleanFingerprint(pin) == TachiyomiIndex.cleanFingerprint(key)) {
                    "Cambió el certificado del repositorio ${repo.url}"
                }
                val saved = Snapshot(System.currentTimeMillis(), index.copy(meta = index.meta.copy(fingerprint = key ?: pin)))
                f.parentFile?.mkdirs()
                SafeJsonFile.write(f, TachiyomiRuntime.json.encodeToString(Snapshot.serializer(), saved))
                failedAt.remove(f.path)
                if (failure != 0L) c.getSharedPreferences("extension_index_retry", Context.MODE_PRIVATE)
                    .edit().remove(f.name).apply()
                memory[f.path] = saved
                AppLog.extension(c, "índice guardado", "$f entradas=${index.entries.size}")
                saved.index
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val at = System.currentTimeMillis()
                failedAt[f.path] = at
                c.getSharedPreferences("extension_index_retry", Context.MODE_PRIVATE).edit().putLong(f.name, at).apply()
                AppLog.extension(c, "error de índice", "${repo.url} local=${old != null} $e")
                if (force) throw e
                old?.index ?: throw e
            }
        }
    }
}
