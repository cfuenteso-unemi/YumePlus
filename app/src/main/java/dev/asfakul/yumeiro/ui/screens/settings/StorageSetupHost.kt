/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.settings

import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import dev.asfakul.yumeiro.BuildConfig
import dev.asfakul.yumeiro.cache.DataCache
import dev.asfakul.yumeiro.online.OnlineErrors
import dev.asfakul.yumeiro.sources.local.LocalSources
import dev.asfakul.yumeiro.storage.StorageMigration
import dev.asfakul.yumeiro.storage.StorageRoot
import dev.asfakul.yumeiro.ui.components.AppMessages
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun StorageSetupHost(blocked: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by StorageRoot.state.collectAsState()
    val request by StorageRoot.configurationRequested.collectAsState()
    var open by remember { mutableStateOf(false) }
    var needsPermission by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }

    suspend fun finishSetup() {
        if (working) return
        working = true
        try {
            val root = withContext(Dispatchers.IO) { StorageRoot.activate(context) }
            if (root != null) {
                val migrated = withContext(Dispatchers.IO) {
                    DataCache.usePersistentRoot(context)
                    LocalSources.start(context)
                    StorageMigration.migrate(context)
                }
                needsPermission = false
                open = false
                StorageRoot.dismissPrompt(context)
                if (migrated) {
                    AppMessages.success(context, "Tus archivos nuevos se guardarán en la carpeta elegida.")
                } else {
                    AppMessages.error(context, "La carpeta quedó configurada, pero no se pudieron copiar todos los archivos anteriores. Los originales se conservaron.")
                }
            } else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                withContext(Dispatchers.IO) { LocalSources.start(context) }
                needsPermission = false
                open = false
                StorageRoot.dismissPrompt(context)
                AppMessages.info(context, "Las fuentes locales usarán la carpeta elegida; las descargas seguirán en el almacenamiento de la app en Android 10 o anterior.")
            } else {
                needsPermission = true
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            AppMessages.error(context, OnlineErrors.friendly(error))
        } finally {
            working = false
        }
    }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) scope.launch {
            working = true
            val selected = try {
                Result.success(withContext(Dispatchers.IO) { StorageRoot.select(context, uri) })
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Result.failure(error)
            }
            working = false
            selected.onFailure { AppMessages.error(context, OnlineErrors.friendly(it)) }
            selected.onSuccess {
                try {
                    withContext(Dispatchers.IO) { LocalSources.start(context) }
                    needsPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !StorageRoot.hasAllFilesAccess()
                    if (!needsPermission) finishSetup()
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    AppMessages.error(context, OnlineErrors.friendly(error))
                }
            }
        }
    }

    val accessSettings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (StorageRoot.hasAllFilesAccess()) scope.launch { finishSetup() }
        else AppMessages.error(context, "Hace falta habilitar el acceso para guardar en la carpeta elegida.")
    }

    LaunchedEffect(Unit) {
        try {
            withContext(Dispatchers.IO) {
                StorageRoot.refresh(context)
                if (StorageRoot.activate(context) != null) {
                    DataCache.usePersistentRoot(context)
                    StorageMigration.migrate(context)
                    LocalSources.start(context)
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            AppMessages.error(context, OnlineErrors.friendly(error))
        }
    }
    LaunchedEffect(blocked, state.treeUri, request) {
        if (!blocked && (request || StorageRoot.shouldPrompt(context, BuildConfig.VERSION_NAME))) {
            open = true
            needsPermission = state.treeUri != null &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                !StorageRoot.hasAllFilesAccess()
        } else if (blocked) {
            open = false
        }
    }

    if (open) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Configura dónde guardar tus archivos") },
            text = {
                Text(
                    if (needsPermission) {
                        "Para usar la carpeta elegida como destino de descargas, permite el acceso a todos los archivos en Ajustes. Yumeiro creará autobackup, downloads, local, localanime, localnovel, logs y cache."
                    } else {
                        "Yumeiro ${BuildConfig.VERSION_NAME} guarda sus archivos locales y descargas en una carpeta persistente. Elige la carpeta raíz; se crearán autobackup, downloads, local, localanime, localnovel, logs y cache. Si actualizaste, tus archivos existentes no se borrarán."
                    },
                )
            },
            confirmButton = {
                Button(
                    enabled = !working,
                    onClick = {
                        if (needsPermission) {
                            runCatching { StorageRoot.customAccessSettingsIntent(context) }
                                .onSuccess { intent -> accessSettings.launch(intent) }
                                .onFailure { AppMessages.error(context, OnlineErrors.friendly(it)) }
                        } else {
                            folderPicker.launch(state.treeUri?.let { Uri.parse(it) })
                        }
                    },
                ) {
                    Text(if (working) "Preparando..." else if (needsPermission) "Conceder acceso" else if (state.treeUri == null) "Elegir carpeta" else "Cambiar carpeta")
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !working,
                    onClick = {
                        StorageRoot.dismissPrompt(context)
                        open = false
                    },
                ) { Text("Ahora no") }
            },
        )
    }
}
