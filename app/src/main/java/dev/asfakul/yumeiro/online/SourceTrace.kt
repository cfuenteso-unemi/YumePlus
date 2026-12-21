package dev.asfakul.yumeiro.online

import android.os.SystemClock
import com.lagradost.cloudstream3.MainAPI
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** One lookup. Keep provider churn out of OnlineSession.State and never retain signed URLs. */
class SourceTrace {
    data class Row(
        val name: String,
        val family: String,
        val since: Long = SystemClock.elapsedRealtime(),
        val searching: Boolean = false,
        val count: Int = 0,
        val elapsed: Long? = null,
        val reason: String? = null,
        val manual: Boolean = false,
    ) {
        val caption: String get() = SourceTrace.caption(name, family)
    }

    private val rows = linkedMapOf<String, Row>()
    private val revision = MutableStateFlow(0)
    val changes = revision.asStateFlow()

    @Synchronized fun row(name: String): Row? = rows[name]

    @Synchronized fun snapshot(): List<Row> = rows.values.toList()

    private var existingCounts: Map<String, Int> = emptyMap()

    @Synchronized fun seedCounts(counts: Map<String, Int>) {
        existingCounts = counts
    }

    @Synchronized fun queue(apis: List<MainAPI>) {
        for (api in apis) {
            rows.putIfAbsent(api.name, Row(api.name, family(api), count = existingCounts[api.name] ?: 0))
        }
        revision.value++
    }

    @Synchronized fun restart(api: MainAPI, count: Int) {
        put(Row(api.name, family(api), searching = true, count = count, manual = true))
    }

    @Synchronized fun start(name: String) {
        val old = rows[name] ?: return
        if (!old.searching) put(old.copy(searching = true))
    }

    @Synchronized fun link(name: String) {
        val old = rows[name] ?: return
        put(old.copy(count = old.count + 1))
    }

    @Synchronized fun finish(name: String, reason: String? = null, manual: Boolean = false) {
        val old = rows[name] ?: return
        if (old.elapsed == null && old.manual == manual) put(old.copy(searching = false, elapsed = SystemClock.elapsedRealtime() - old.since,
            reason = reason?.let(::shortReason)))
    }

    @Synchronized fun finishPending(names: Collection<String>) {
        names.forEach { finish(it, "Tiempo agotado") }
    }

    private fun put(row: Row) {
        rows[row.name] = row
        revision.value++
    }

    companion object {
        fun caption(name: String, family: String) = "$name · $family"
        fun family(api: MainAPI) = if (OtherSources.isAniyomi(api)) "Aniyomi" else "Streaming"

        internal fun shortReason(message: String): String = when {
            message.contains("timeout", true) || message.contains("tiempo", true) -> "Tiempo agotado"
            message.contains("403") -> "Acceso denegado"
            message.contains("429") -> "Demasiadas solicitudes"
            message.contains("404") -> "Contenido no disponible"
            message.contains("conexión", true) || message.contains("network", true) -> "Conexión fallida"
            else -> "Falló la consulta"
        }
    }
}
