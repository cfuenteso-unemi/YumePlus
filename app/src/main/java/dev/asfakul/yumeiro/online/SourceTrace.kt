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
    )

    private val rows = linkedMapOf<String, Row>()
    private val revision = MutableStateFlow(0)
    val changes = revision.asStateFlow()

    @Synchronized fun snapshot(): List<Row> = rows.values.toList()

    @Synchronized fun queue(apis: List<MainAPI>) {
        for (api in apis) rows[api.name] = Row(api.name, family(api))
        revision.value++
    }

    @Synchronized fun start(name: String) {
        val old = rows[name] ?: return
        if (!old.searching) put(old.copy(searching = true))
    }

    @Synchronized fun link(name: String) {
        val old = rows[name] ?: return
        put(old.copy(count = old.count + 1))
    }

    @Synchronized fun finish(name: String, reason: String? = null) {
        val old = rows[name] ?: return
        if (old.elapsed == null) put(old.copy(elapsed = SystemClock.elapsedRealtime() - old.since,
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
