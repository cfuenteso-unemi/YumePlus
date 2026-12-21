/*
 * Yumeiro — Copyright (C) 2026 siamform
 * forkbycarl changes (2026-12-20): repair log screen, one tab per category.
 * Licensed under the GNU General Public License v3.0 or later.
 */
package dev.asfakul.yumeiro.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.asfakul.yumeiro.storage.RepairLog
import dev.asfakul.yumeiro.ui.components.FilterPill
import dev.asfakul.yumeiro.ui.components.TsukiDialog
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** forkbycarl REPAIR-LOG: what every repairer found and did, by category (Carpetas, Descargas, Portadas, Actualizaciones). */
@Composable
fun RepairLogDialog(onClose: () -> Unit) {
    val context = LocalContext.current
    val palette = LocalMtPalette.current
    var all by remember { mutableStateOf<List<RepairLog.Entry>?>(null) }
    var category by remember { mutableStateOf<String?>(null) }
    var reload by remember { mutableStateOf(0) }
    LaunchedEffect(reload) { all = withContext(Dispatchers.IO) { RepairLog.read(context) } }
    val entries = all.orEmpty()
    val shown = entries.filter { category == null || it.category == category }
    TsukiDialog(
        onDismissRequest = onClose,
        title = { Text("Registro de reparadores") },
        text = {
            Column {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterPill("Todos · ${entries.size}", category == null, { category = null })
                    RepairLog.categories.forEach { c ->
                        FilterPill("$c · ${entries.count { it.category == c }}", category == c, { category = c })
                    }
                }
                if (all != null && shown.isEmpty()) {
                    Text("Todavía no hay registros aquí. Pulsa «Reparar carpeta seleccionada» o «Reparar biblioteca y portadas».",
                        modifier = Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodySmall)
                } else LazyColumn(Modifier.heightIn(max = 380.dp).padding(top = 8.dp).testTag("fork_repair_log_list")) {
                    items(shown.size) { i ->
                        val e = shown[i]
                        Column(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                            Text("${e.time()} · ${e.category}", color = palette.textSecondary, style = MaterialTheme.typography.labelSmall)
                            Text(e.action, color = palette.textPrimary, style = MaterialTheme.typography.titleSmall)
                            Text("Problema: ${e.problem}", color = palette.textPrimary, style = MaterialTheme.typography.bodySmall)
                            Text("Resultado: ${e.result}", color = palette.textPrimary, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Cerrar") } },
        dismissButton = { TextButton(onClick = { RepairLog.clear(context); reload++ }) { Text("Borrar") } },
    )
}
