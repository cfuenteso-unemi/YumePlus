package dev.asfakul.yumeiro.ui.screens.online

import android.os.SystemClock
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.online.SourceTrace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
internal fun SourceTracePanel(trace: SourceTrace?, busy: Boolean, ink: Color) {
    if (trace == null) return
    var expanded by remember(trace) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        val title = if (busy) "Buscando fuentes…" else "Detalle de fuentes"
        Text(if (expanded) "$title  ▴" else "$title  ▾", color = ink, fontSize = 13.sp,
            modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(12.dp))
        if (expanded) SourceRows(trace, ink)
    }
}

@Composable
private fun SourceRows(trace: SourceTrace, ink: Color) {
    // Conflate provider bursts, and stop the clock as soon as all providers finish.
    val rows by produceState(emptyList<SourceTrace.Row>(), trace) {
        trace.changes.collect {
            value = withContext(Dispatchers.Default) { trace.snapshot() }
            delay(150)
        }
    }
    val running = rows.any { it.elapsed == null }
    val now by produceState(SystemClock.elapsedRealtime(), running) {
        while (running) {
            value = SystemClock.elapsedRealtime()
            delay(500)
        }
    }
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 192.dp)) {
        items(rows, contentType = { "provider" }, key = { it.name }) { row ->
            val links = if (row.count == 1) "1 enlace" else "${row.count} enlaces"
            val status = when {
                row.elapsed == null && row.count > 0 -> "Buscando... · $links"
                row.elapsed == null -> if (row.searching) "Buscando..." else "En cola"
                row.count > 0 -> links
                row.reason != null -> "Error · ${row.reason}"
                else -> "Sin fuentes"
            }
            val duration = row.elapsed ?: (now - row.since).coerceAtLeast(0)
            val time = if (duration < 1000) "$duration ms" else "${duration / 1000},${duration % 1000 / 100} s"
            Text("${row.caption}\n$status · $time",
                color = ink, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp))
        }
    }
}
