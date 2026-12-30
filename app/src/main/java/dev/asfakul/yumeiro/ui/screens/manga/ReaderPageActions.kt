package dev.asfakul.yumeiro.ui.screens.manga

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import dev.asfakul.yumeiro.library.TitleArt
import dev.asfakul.yumeiro.sources.manga.*
import dev.asfakul.yumeiro.storage.StorageRoot
import dev.asfakul.yumeiro.ui.components.AppMessages
import java.io.File
import kotlinx.coroutines.*

private enum class PageAction(val label: String) {
    SAVE("Guardar"), SHARE("Compartir"), COPY("Copiar al portapapeles"), COVER("Poner como portada")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReaderPageActions(
    provider: MangaProvider, page: MangaPageRef, source: String, url: String,
    image: PageBitmap, settings: MangaTranslate.Settings?, dismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    val saved = MangaLibrary.get(source, url)?.saved == true
    var crop by remember { mutableStateOf(false) }
    if (crop && settings != null) {
        CropDialog(image, settings, dismiss)
        return
    }
    ModalBottomSheet(onDismissRequest = dismiss) {
        if (settings != null) TextButton(onClick = { crop = true }, enabled = !busy) {
            Text("Recortar y repetir OCR")
        }
        Text("Página " + (page.index + 1))
        PageAction.values().forEach { action ->
            if (action != PageAction.COVER || saved || provider.ecosystem.equals("local", ignoreCase = true)) {
                TextButton(modifier = Modifier.fillMaxWidth(), enabled = !busy, onClick = {
                    busy = true
                    scope.launch {
                        try {
                            handlePage(context, provider, page, action, TitleArt.mangaKey(source, url))
                            if (action != PageAction.SHARE) AppMessages.success(context, "Listo")
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            AppMessages.error(context, "No se pudo completar la acción. " + e.javaClass.simpleName)
                        } finally {
                            dismiss()
                        }
                    }
                }) { Text(action.label) }
            }
        }
    }
}

private suspend fun handlePage(
    context: Context, provider: MangaProvider, page: MangaPageRef, action: PageAction, artKey: String,
) = withContext(Dispatchers.IO) {
    val key = MangaChapterPreload.key(provider.id, page)
    val bytes = if (provider.ecosystem == "offline") provider.image(page).bytes
        else MangaPageBytes.of(context).get(key) { provider.image(page).bytes }
    val info = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, info)
    val mime = requireNotNull(info.outMimeType?.takeIf { it.startsWith("image/") })
    val ext = requireNotNull(MimeTypeMap.getSingleton().getExtensionFromMimeType(mime))
    val name = "YumePlus-" + (page.index + 1) + "-" + System.currentTimeMillis() + "." + ext
    if (action == PageAction.SAVE) {
        savePage(context, name, mime, bytes)
        return@withContext
    }
    val dir = File(context.cacheDir, "reader-pages").apply { mkdirs() }
    dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(9)?.forEach { it.delete() }
    val file = File(dir, name).apply { writeBytes(bytes) }
    if (action == PageAction.COVER) {
        try { check(TitleArt.set(context, artKey, false, Uri.fromFile(file))) }
        finally { file.delete() }
        return@withContext
    }
    val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
    withContext(Dispatchers.Main) {
        val clip = ClipData.newUri(context.contentResolver, name, uri)
        if (action == PageAction.COPY) {
            requireNotNull(context.getSystemService(ClipboardManager::class.java)).setPrimaryClip(clip)
        } else {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = mime
                clipData = clip
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(send, "Compartir página"))
        }
    }
}

private fun savePage(context: Context, name: String, mime: String, bytes: ByteArray) {
    if (Build.VERSION.SDK_INT < 29) {
        val tree = requireNotNull(StorageRoot.rootUri(context))
        StorageRoot.writeDownloadDocument(context, tree, "downloads/pages", name, mime) { it.write(bytes) }
        return
    }
    val resolver = context.contentResolver
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, name)
        put(MediaStore.Images.Media.MIME_TYPE, mime)
        put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/YumePlus")
        put(MediaStore.Images.Media.IS_PENDING, 1)
    }
    val uri = requireNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values))
    try {
        requireNotNull(resolver.openOutputStream(uri)).use { it.write(bytes) }
        values.clear()
        values.put(MediaStore.Images.Media.IS_PENDING, 0)
        check(resolver.update(uri, values, null, null) > 0)
    } catch (e: Exception) {
        resolver.delete(uri, null, null)
        throw e
    }
}

@Composable
private fun CropDialog(page: PageBitmap, settings: MangaTranslate.Settings, dismiss: () -> Unit) {
    val context = LocalContext.current
    var index by remember { mutableIntStateOf(0) }
    val bitmap = page.strips[index]
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    var area by remember(bitmap) { mutableStateOf<android.graphics.Rect?>(null) }
    var result by remember(bitmap) { mutableStateOf("") }
    LaunchedEffect(bitmap, area) {
        val bounds = area ?: return@LaunchedEffect
        result = "Reconociendo…"
        result = try {
            MangaTranslate.recognizeCrop(context, bitmap, bounds, settings).ifBlank { "Sin texto reconocido" }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            "Error de OCR · " + e.javaClass.simpleName
        }
    }
    AlertDialog(onDismissRequest = dismiss, title = { Text("Arrastra para seleccionar texto") },
        confirmButton = { TextButton(onClick = dismiss) { Text("Cerrar") } },
        text = {
            Column {
                if (page.strips.size > 1) Row {
                    TextButton(onClick = { index-- }, enabled = index > 0) { Text("Anterior") }
                    TextButton(onClick = { index++ }, enabled = index < page.strips.lastIndex) { Text("Siguiente") }
                }
                var selection by remember(bitmap) { mutableStateOf(Rect.Zero) }
                Canvas(Modifier.fillMaxWidth().heightIn(max = 340.dp)
                    .aspectRatio(bitmap.width.toFloat() / bitmap.height).pointerInput(bitmap) {
                        var start = Offset.Zero
                        detectDragGestures(
                            onDragStart = { start = it; area = null; selection = Rect.Zero; result = "" },
                            onDragEnd = {
                                val sx = bitmap.width.toFloat() / size.width
                                val sy = bitmap.height.toFloat() / size.height
                                val r = selection
                                area = android.graphics.Rect((r.left * sx).toInt(), (r.top * sy).toInt(),
                                    (r.right * sx).toInt(), (r.bottom * sy).toInt()).takeIf { it.width() >= 4 && it.height() >= 4 }
                            },
                        ) { change, _ ->
                            val end = change.position
                            selection = Rect(
                                minOf(start.x, end.x).coerceIn(0f, size.width.toFloat()),
                                minOf(start.y, end.y).coerceIn(0f, size.height.toFloat()),
                                maxOf(start.x, end.x).coerceIn(0f, size.width.toFloat()),
                                maxOf(start.y, end.y).coerceIn(0f, size.height.toFloat()),
                            )
                        }
                    }) {
                    drawImage(image, dstSize = androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt()))
                    drawRect(Color.Cyan.copy(alpha = 0.32f), selection.topLeft, selection.size)
                }
                SelectionContainer { Text(result, maxLines = 6) }
            }
        })
}
