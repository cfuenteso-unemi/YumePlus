/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.manga

import android.content.Context
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * r36 A4 (issue #74-6): reader page bytes kept on disk, so a page that was loaded once is never downloaded
 * again when you scroll back or reopen the chapter, also after the in-memory bitmap cache dropped it.
 * One file per page (name = SHA-256 of the key), capped at [maxBytes], least recently used out first.
 * A failed download is not stored. Written to a temp file first, so a half-written page is never read.
 */
class MangaPageBytes(private val dir: File, private val maxBytes: Long) {
    private val trimLock = Mutex()
    /**
     * r48 (#91): one download per page. A page asked for while it is already downloading (read ahead, then shown)
     * waits for that download; the download runs on its own, so a reader that stops waiting does not cancel it for
     * the others (and the page is on disk when it is needed).
     */
    private val inFlight = ConcurrentHashMap<String, Deferred<ByteArray>>()
    private val downloads = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    suspend fun get(key: String, fetch: suspend () -> ByteArray): ByteArray {
        val job = inFlight.computeIfAbsent(key) { k ->
            downloads.async { try { load(k, fetch) } finally { inFlight.remove(k) } }
        }
        return job.await()
    }

    private suspend fun load(key: String, fetch: suspend () -> ByteArray): ByteArray {
        val file = File(dir, name(key))
        if (file.isFile && file.length() > 0) {
            runCatching { file.readBytes() }.getOrNull()?.let { bytes ->
                file.setLastModified(System.currentTimeMillis())
                return bytes
            }
        }
        val bytes = fetch()
        if (bytes.isNotEmpty() && bytes.size <= maxBytes) runCatching {
            dir.mkdirs()
            val tmp = File(dir, file.name + ".tmp")
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
            file.setLastModified(System.currentTimeMillis())
            trimLock.withLock { trim() }
        }
        return bytes
    }

    private fun trim() {
        val files = dir.listFiles { f -> f.isFile && !f.name.endsWith(".tmp") } ?: return
        var total = files.sumOf { it.length() }
        if (total <= maxBytes) return
        for (f in files.sortedBy { it.lastModified() }) {
            if (total <= maxBytes) break
            val len = f.length()
            if (f.delete()) total -= len
        }
    }

    private fun name(key: String): String =
        MessageDigest.getInstance("SHA-256").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }

    companion object {
        /** 200 MB on disk (the system may clear the cache folder when space runs low). */
        const val MAX_BYTES = 200L * 1024 * 1024
        @Volatile private var shared: MangaPageBytes? = null
        fun of(context: Context): MangaPageBytes {
            val dir = dev.asfakul.yumeiro.storage.StorageRoot.cacheFile(context, "manga_pages")
            return shared?.takeIf { it.dir == dir } ?: synchronized(this) {
                shared?.takeIf { it.dir == dir } ?: MangaPageBytes(dir, MAX_BYTES).also { shared = it }
            }
        }
    }
}
