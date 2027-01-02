package dev.asfakul.yumeiro.online.meta

import android.content.Context
import dev.asfakul.yumeiro.cache.DataCache
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap

internal object MetadataPolicy {
    val intervals = listOf(3, 7, 14, 30, 0)
    fun days(context: Context) = EpisodeMetadataEnricher.preferences(context).getInt("days", 7)
        .takeIf { it in intervals } ?: 7
    fun fresh(age: Long?, days: Int, manual: Boolean) =
        !manual && (days == 0 || (age != null && age in 0 until days * 86400000L))

    private val locks = Array(64) { Mutex() }
    suspend fun <T> serialized(key: String, block: suspend () -> T): T =
        locks[key.hashCode() and 63].withLock { block() }

    private val blocked = ConcurrentHashMap<String, Long>()
    val trace = ThreadLocal<((String) -> Unit)?>()
    fun request(client: okhttp3.OkHttpClient, request: Request): String? {
        val host = request.url.host
        if ((blocked[host] ?: 0L) > System.currentTimeMillis()) {
            trace.get()?.invoke("$host · pausa HTTP")
            return null
        }
        val call = client.newCall(request)
        call.timeout().timeout(10, java.util.concurrent.TimeUnit.SECONDS)
        return try {
            call.execute().use { response ->
                if (response.isSuccessful) return response.body.string()
                if (response.code == 429 || response.code >= 500) {
                    val now = System.currentTimeMillis()
                    val retry = response.header("Retry-After")
                    val until = retry?.toLongOrNull()?.let { now + it.coerceIn(1, 604800) * 1000 }
                        ?: retry?.let { runCatching { java.time.ZonedDateTime.parse(it, java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() }.getOrNull() }
                        ?: now + 120000L
                    blocked[host] = maxOf(until, now + 1000)
                }
                trace.get()?.invoke("$host · HTTP ${response.code}")
                null
            }
        } catch (e: java.io.IOException) {
            trace.get()?.invoke("$host · " + if (e is java.io.InterruptedIOException) "TIMEOUT" else "EXCEPTION")
            null
        }
    }

    val namespaces = listOf("title_snapshot", "ratings", "episode_metadata", "manga_advisory", "manga_catalog",
        "reading_facts", "facts_v4", "facts_studios", "facts_id", "episode_rows", "metadata_success", "hero_choice", "age", "advisory")

    fun clear() {
        namespaces.forEach { DataCache.dropNamespace(it) }
        TitleFacts.clearRecentFacts()
        EpisodeMetadataEnricher.clear()
    }
}

internal data class MetadataEvent(val provider: String, val status: String, val ms: Long, val detail: String = "") {
    override fun toString() = "$provider · $status · $ms ms $detail".trim()
}

internal fun metadataSummary(events: List<MetadataEvent>, busy: Boolean): String {
    val latest = events.filterNot { it.provider == "Merge" || it.provider == "Caché" && it.status == "OK" }
        .associateBy { it.provider }.values
    if (busy && latest.isEmpty() && events.any { it.provider == "Caché" }) return "Usando caché"
    if (busy) return latest.toList().takeLast(3).joinToString(" · ") {
        it.provider + when (it.status) { "OK" -> " ✓"; "…" -> "…"; else -> " !" }
    }.ifEmpty { "Actualizando metadatos…" }
    val ok = latest.count { it.status == "OK" }
    return if (ok == latest.size) "" else "Metadatos parciales · $ok/${latest.size} fuentes"
}
