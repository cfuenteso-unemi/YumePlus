package dev.asfakul.yumeiro.ui.screens.settings

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.Icon
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.cache.CacheManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun StorageCacheAction() {
    var open by remember { mutableStateOf(false) }
    val accent = dev.asfakul.yumeiro.ui.theme.LocalMtPalette.current.accent
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).background(accent.copy(alpha = 0.16f), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Storage, null, tint = accent)
        }
        Spacer(Modifier.width(12.dp))
        SettingsActionRow(stringResource(R.string.storage_cache_title), "Consulta el espacio y limpia categorías", "storage_cache") { open = true }
    }
    if (open) StorageCacheScreen { open = false }
}

@Composable
internal fun StorageCacheScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sizes by remember { mutableStateOf<Map<CacheManager.Category, Long?>?>(null) }
    var selected by remember { mutableStateOf(emptySet<CacheManager.Category>()) }
    var confirming by remember { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { sizes = CacheManager.sizes(context) }
    val estimate = selected.sumOf { sizes?.get(it) ?: 0L }
    val unknown = selected.any { sizes?.get(it) == null }
    val amount = Formatter.formatFileSize(context, estimate)
    AlertDialog(
        onDismissRequest = { if (!clearing) onClose() },
        title = { Text(stringResource(R.string.storage_cache_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                TextButton(onClick = { selected = CacheManager.safeCategories }, enabled = !clearing) {
                    Text(stringResource(R.string.storage_cache_safe))
                }
                CacheManager.Category.entries.forEach { category ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = category in selected, enabled = !clearing,
                            onCheckedChange = { selected = if (it) selected + category else selected - category },
                        )
                        Column {
                            Text(category.label)
                            Text(sizes?.get(category)?.let { Formatter.formatFileSize(context, it) }
                                ?: if (sizes == null) "Calculando…" else "No disponible")
                        }
                    }
                }
                Text(stringResource(R.string.storage_cache_protected))
                Text(stringResource(R.string.storage_cache_protected_body))
                feedback?.let { Text(it) }
            }
        },
        confirmButton = {
            TextButton(onClick = { confirming = true }, enabled = selected.isNotEmpty() && !clearing && sizes != null) {
                Text(if (clearing) "Limpiando…" else "Limpiar selección")
            }
        },
        dismissButton = { TextButton(onClick = onClose, enabled = !clearing) { Text(stringResource(R.string.storage_cache_close)) } },
    )
    if (confirming) AlertDialog(
        onDismissRequest = { confirming = false },
        title = { Text(stringResource(R.string.storage_cache_confirm)) },
        text = { Text(if (unknown) "$amount medidos. Algunas categorías no informan su tamaño." else "Espacio estimado a liberar · $amount") },
        confirmButton = {
            TextButton(onClick = {
                confirming = false
                clearing = true
                val categories = selected
                scope.launch {
                    try {
                        val freed = CacheManager.clear(context, categories)
                        feedback = "Espacio liberado medido · ${Formatter.formatFileSize(context, freed)}"
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        feedback = "No se pudo completar la limpieza"
                    } finally {
                        clearing = false
                    }
                    sizes = CacheManager.sizes(context)
                    selected = emptySet()
                }
            }) { Text(stringResource(R.string.storage_cache_clean)) }
        },
        dismissButton = { TextButton(onClick = { confirming = false }) { Text(stringResource(R.string.storage_cache_cancel)) } },
    )
}
