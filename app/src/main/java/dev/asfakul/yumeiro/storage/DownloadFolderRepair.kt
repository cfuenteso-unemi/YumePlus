package dev.asfakul.yumeiro.storage

import android.content.Context
import android.net.Uri
import dev.asfakul.yumeiro.online.download.OnlineDownloads
import dev.asfakul.yumeiro.online.download.PhoneCopy
import java.io.File
import java.time.Instant

internal object DownloadFolderRepair {
    private fun logFile(context: Context) = File(context.filesDir, "download-folder-repair.log")

    @Synchronized
    fun history(context: Context): String = logFile(context).takeIf { it.isFile }?.readText().orEmpty()

    @Synchronized
    fun run(context: Context): String {
        val app = context.applicationContext
        val log = mutableListOf<String>()
        fun record(category: String, action: String, problem: String, result: String) {
            log += "${Instant.now()} · $category · $action · $problem · $result"
        }
        val result = runCatching {
            StorageRoot.repairDownloadFolders(app)
            record("SAF", "Validar estructura", "Permisos y carpetas", "Correctos")
            OnlineDownloads.ensureLoaded(app)
            val completed = OnlineDownloads.allItems().filter {
                it.status == OnlineDownloads.Status.DONE && !it.hidden &&
                    it.profile == dev.asfakul.yumeiro.profiles.Profiles.currentId(app)
            }
            var restored = 0
            var unavailable = 0
            for (item in completed) {
                val publicUri = item.publicUri
                if (publicUri != null && runCatching {
                        app.contentResolver.openAssetFileDescriptor(Uri.parse(publicUri), "r")?.use { true } == true
                    }.getOrDefault(false)
                ) continue
                val file = OnlineDownloads.fileOf(app, item)
                if (!file.isFile) {
                    unavailable++
                    record("Índice", "Validar descarga", item.id, "Archivo no disponible")
                    continue
                }
                val repaired = PhoneCopy.ensure(app, item.copy(publicUri = null), file) != null
                if (repaired) restored++ else unavailable++
                record("Descargas", "Publicar en SAF", item.id, if (repaired) "Recuperado" else "Conservado en local")
            }
            "Reparación finalizada. $restored recuperadas · $unavailable sin recuperar."
        }.getOrElse { error ->
            val detail = error.localizedMessage ?: error.javaClass.simpleName
            record("SAF", "Comprobar carpeta", detail, "Falló")
            detail
        }
        val file = logFile(app)
        val previous = history(app).lineSequence().filter(String::isNotBlank).toList()
        file.writeText((log.asReversed() + previous).take(150).joinToString("\n"))
        return result
    }
}
