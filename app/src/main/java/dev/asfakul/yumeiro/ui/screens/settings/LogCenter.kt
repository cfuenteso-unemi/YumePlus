package dev.asfakul.yumeiro.ui.screens.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.asfakul.yumeiro.storage.AppLog
import dev.asfakul.yumeiro.ui.components.FilterPill
import dev.asfakul.yumeiro.ui.components.TsukiDialog
import dev.asfakul.yumeiro.ui.components.dockPadding
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun LogCenter() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = LocalMtPalette.current
    var category by rememberSaveable { mutableStateOf(AppLog.Category.EXTENSIONS) }
    var revision by remember { mutableStateOf(0) }
    var entries by remember(category) { mutableStateOf<List<String>?>(null) }
    var message by remember(category) { mutableStateOf("") }
    var clearAll by remember { mutableStateOf<Boolean?>(null) }
    var exporting by remember { mutableStateOf("") }
    fun report(error: Throwable) {
        if (error is kotlinx.coroutines.CancellationException) throw error
        message = error.message ?: error.javaClass.simpleName
        AppLog.general(context, "error de registro", error.toString())
    }
    LaunchedEffect(category, revision) {
        runCatching { AppLog.read(context, category) }
            .onSuccess { entries = it }.onFailure(::report)
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        val content = exporting
        exporting = ""
        if (uri != null && content.isNotEmpty()) scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).bufferedWriter().use { it.write(content) }
                }
            }.onSuccess { message = "Registro exportado" }.onFailure(::report)
        }
    }
    val lines = entries.orEmpty()
    fun visible() = lines.joinToString("\n", prefix = "YumePlus · ${category.label}\n")
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppLog.Category.entries.forEach { tab ->
                FilterPill(tab.label, category == tab, { category = tab })
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            TextButton(onClick = { message = ""; revision++ }) { Text("Refrescar") }
            TextButton(enabled = lines.isNotEmpty(), onClick = {
                runCatching {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText(category.label, visible()))
                }.onSuccess { message = "Registro copiado" }.onFailure(::report)
            }) { Text("Copiar") }
            TextButton(enabled = lines.isNotEmpty(), onClick = {
                exporting = visible()
                runCatching { export.launch("YumePlus-${category.name}.txt") }.onFailure(::report)
            }) { Text("Exportar") }
            TextButton(enabled = lines.isNotEmpty(), onClick = { clearAll = false }) { Text("Limpiar categoría") }
            TextButton(onClick = { clearAll = true }) { Text("Limpiar todo") }
        }
        Text("${category.label} · ${lines.size}", color = palette.textPrimary, style = MaterialTheme.typography.titleSmall)
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        if (message.isNotEmpty()) Text(message, color = palette.textSecondary)
        if (entries != null && lines.isEmpty()) Text("Sin registros", color = palette.textSecondary)
        androidx.compose.runtime.key(category, revision) {
            LazyColumn(contentPadding = dockPadding(PaddingValues(bottom = 110.dp))) {
                items(lines.size, key = { "${category.name}:$revision:$it" }, contentType = { "event" }) { index ->
                    Text(lines[index], modifier = Modifier.padding(vertical = 6.dp),
                        color = palette.textPrimary, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
    clearAll?.let { all ->
        TsukiDialog(
            onDismissRequest = { clearAll = null },
            title = { Text(if (all) "¿Limpiar todos los logs?" else "¿Limpiar ${category.label}?") },
            text = { Text("Se borrarán los registros locales seleccionados.") },
            confirmButton = {
                TextButton(onClick = {
                    clearAll = null
                    val target = category.takeUnless { all }
                    scope.launch {
                        runCatching { AppLog.clear(context, target) }
                            .onSuccess { message = ""; revision++ }.onFailure(::report)
                    }
                }) { Text("Limpiar") }
            },
            dismissButton = { TextButton(onClick = { clearAll = null }) { Text("Cancelar") } },
        )
    }
}
