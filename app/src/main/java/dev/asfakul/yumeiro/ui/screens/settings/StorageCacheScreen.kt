package dev.asfakul.yumeiro.ui.screens.settings

import android.text.format.Formatter
import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import dev.asfakul.yumeiro.online.download.OnlineDownloads
import dev.asfakul.yumeiro.sources.manga.MangaOffline
import dev.asfakul.yumeiro.profiles.Profiles
import dev.asfakul.yumeiro.storage.StorageRoot
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
        SettingsActionRow("Otras cachés y diagnósticos", "Metadatos, búsquedas y archivos temporales", "storage_cache") { open = true }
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

private data class DiskPart(val title: String, val bytes: Long?, val color: Color, val clear: suspend () -> Unit)

private fun File.isPublishedComic(): Boolean = extension.equals("cbz", true) && runCatching {
    java.util.zip.ZipInputStream(inputStream().buffered()).use {
        val extra = it.nextEntry?.extra
        extra != null && extra.size == 20 && extra.take(4) == byteArrayOf(0x55, 0x59, 16, 0).toList()
    }
}.getOrDefault(false)

private suspend fun measureMedia(context: Context): List<DiskPart> = withContext(Dispatchers.IO) {
    val profile = Profiles.currentId(context)
    val pages = MangaOffline.list(context)
    val root = StorageRoot.folderFile(context, if (profile == Profiles.DEFAULT) "downloads/manga" else "downloads/manga/$profile")
    val comics = root?.takeIf { it.canRead() }?.listFiles()?.flatMap { source ->
        source.listFiles().orEmpty().flatMap { title ->
            title.listFiles().orEmpty().filter { file ->
                file.isFile && file.canonicalFile == file.absoluteFile && file.isPublishedComic()
            }
        }
    }
    OnlineDownloads.ensureLoaded(context)
    val videos = OnlineDownloads.items.value.filter {
        it.profile == profile && !it.hidden && !it.keep && it.cloud == null &&
            it.status == OnlineDownloads.Status.DONE && it.kind != OnlineDownloads.Kind.YT_AUDIO &&
            (it.kind != OnlineDownloads.Kind.LINK || it.fileName.substringAfterLast('.').lowercase() in
                setOf("mp4", "mkv", "avi", "mov", "webm", "m4v", "ts"))
    }
    val cache = CacheManager.sizes(context)
    listOf(
        DiskPart("Páginas internas", pages.sumOf { it.bytes }, Color(0xFF58CDB8)) {
            pages.forEach { page ->
                check(Profiles.currentId(context) == profile)
                if (MangaOffline.saved(context, page.providerId, page.chapterUrl) == page &&
                    MangaOffline.folderName(page.providerId, page.chapterUrl) !in MangaOffline.progress.value)
                    MangaOffline.delete(context, page.providerId, page.chapterUrl)
            }
        },
        DiskPart("Archivos .cbz", comics?.sumOf { it.length() } ?: if (StorageRoot.rootUri(context) == null) 0L else null, Color(0xFFE4AE63)) {
            comics.orEmpty().forEach { check(it.canonicalFile == it.absoluteFile && it.isPublishedComic() && it.delete()) }
        },
        DiskPart("Vídeos descargados", videos.sumOf { OnlineDownloads.fileOf(context, it).length().takeIf { n -> n > 0 } ?: it.bytes }, Color(0xFF889AF5)) {
            videos.forEach { if (OnlineDownloads.get(it.id) == it) OnlineDownloads.delete(context, it.id) }
        },
        DiskPart("Miniaturas e imágenes", cache[CacheManager.Category.IMAGES], Color(0xFFDC82B2)) {
            CacheManager.clear(context, setOf(CacheManager.Category.IMAGES))
        },
    )
}

@Composable
internal fun storageSummary(): String {
    val context = LocalContext.current
    val size by produceState<String?>(null, context) {
        value = try {
            val parts = measureMedia(context)
            Formatter.formatFileSize(context, parts.sumOf { it.bytes ?: 0L }) + " medidos · Limpieza selectiva"
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { "Cálculo no disponible" }
    }
    return size ?: "Calculando espacio usado…"
}

@Composable
internal fun MediaStorage() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var parts by remember { mutableStateOf(emptyList<DiskPart>()) }
    var target by remember { mutableStateOf<DiskPart?>(null) }
    var revision by remember { mutableStateOf(0) }
    var busy by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(revision) {
        busy = true
        try { parts = measureMedia(context) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { error = "No se pudo medir el almacenamiento" }
        finally { busy = false }
    }
    val total = parts.sumOf { it.bytes ?: 0L }
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.align(Alignment.CenterHorizontally).padding(16.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(156.dp)) {
                val stroke = Stroke(16.dp.toPx())
                drawCircle(Color.Gray.copy(alpha = 0.18f), style = stroke)
                var start = -90f
                if (total > 0L) parts.forEach {
                    val sweep = 360f * (it.bytes ?: 0L) / total
                    drawArc(it.color, start, sweep, false, style = stroke)
                    start += sweep
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Total medido")
                Text(if (busy) "Calculando…" else Formatter.formatFileSize(context, total))
            }
        }
        Text("Descargas del perfil y caché compartida. Se excluyen vídeos privados y protegidos.")
        parts.forEach { part ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(12.dp).background(part.color, RoundedCornerShape(6.dp)))
                Column(Modifier.weight(1f).padding(10.dp)) {
                    Text(part.title)
                    Text(part.bytes?.let {
                        val pct = if (total == 0L) 0.0 else 100.0 * it / total
                        val amount = if (it >= 1_000_000_000L) "%.2f GB".format(it / 1e9) else "%.2f MB".format(it / 1e6)
                        "$amount · %.1f%%".format(pct)
                    } ?: "No disponible")
                }
                TextButton(onClick = { target = part }, enabled = !busy && (part.bytes ?: 0L) > 0L) { Text("Limpiar") }
            }
        }
        error?.let { Text(it) }
        TextButton(onClick = { MangaOffline.invalidateIndex(); error = null; revision++ }, enabled = !busy) { Text("Actualizar cálculo") }
        StorageCacheAction()
    }
    target?.let { part ->
        AlertDialog(onDismissRequest = { target = null }, title = { Text("¿Eliminar ${part.title.lowercase()}?") },
            text = { Text("Se eliminarán los archivos medidos (${part.bytes} bytes). En vídeos también se borran las copias públicas vinculadas. Esta acción no se puede deshacer.") },
            dismissButton = { TextButton(onClick = { target = null }) { Text("Cancelar") } },
            confirmButton = { TextButton(onClick = {
                target = null
                busy = true
                error = null
                scope.launch {
                    try { withContext(Dispatchers.IO) { part.clear() } }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { error = "No se pudo completar la limpieza" }
                    finally { revision++ }
                }
            }) { Text("Eliminar") } })
    }
}
