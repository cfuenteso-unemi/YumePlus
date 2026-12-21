package dev.asfakul.yumeiro.storage

import android.content.Context
import android.net.Uri
import dev.asfakul.yumeiro.online.download.OnlineDownloads
import dev.asfakul.yumeiro.online.download.PhoneCopy

internal object DownloadFolderRepair {
    /** The log of every repairer, grouped by category (see [RepairLog]). */
    fun history(context: Context): String = RepairLog.text(context.applicationContext)

    @Synchronized
    fun run(context: Context): String {
        val app = context.applicationContext
        fun record(category: String, action: String, problem: String, result: String) =
            RepairLog.add(app, category, action, problem, result)
        return runCatching {
            // forkbycarl REPAIR-LOG: say which of Anime / Streaming / Manga / Novelas / Música were missing, not only "ok".
            val missing = StorageRoot.missingDownloadFolders(app)
            StorageRoot.repairDownloadFolders(app)
            if (missing.isEmpty()) record(RepairLog.FOLDERS, "Validar estructura", "Permisos y carpetas", "Correctos")
            else missing.forEach { record(RepairLog.FOLDERS, "Crear carpeta", it, "Creada") }
            val profile = dev.asfakul.yumeiro.profiles.Profiles.currentId(app)
            val readingPublished = StorageMigration.publishReading(app, profile)
            record(RepairLog.DOWNLOADS, "Publicar lectura", "Índices de manga y novelas",
                if (readingPublished) "Correctos" else "Quedaron capítulos pendientes")
            OnlineDownloads.ensureLoaded(app)
            val completed = OnlineDownloads.allItems().filter {
                it.status == OnlineDownloads.Status.DONE && !it.hidden &&
                    it.profile == profile
            }
            var restored = 0
            var unavailable = 0
            for (item in completed) {
                val publicUri = item.publicUri
                // forkbycarl SAF-FIX: a copy still in the phone's Movies / Music folder moves into the chosen folder.
                if (publicUri != null && Uri.parse(publicUri).authority == android.provider.MediaStore.AUTHORITY) {
                    val moved = PhoneCopy.ensure(app, item) != null
                    if (moved) restored++ else unavailable++
                    record(RepairLog.DOWNLOADS, "Mover de Movies/Yumeiro a la carpeta", item.title.ifBlank { item.id }, if (moved) "Movido" else "No se pudo mover (sigue en Movies/Yumeiro)")
                    continue
                }
                if (publicUri != null && runCatching {
                        app.contentResolver.openAssetFileDescriptor(Uri.parse(publicUri), "r")?.use { true } == true
                    }.getOrDefault(false)
                ) continue
                val file = OnlineDownloads.fileOf(app, item)
                if (!file.isFile) {
                    unavailable++
                    record(RepairLog.DOWNLOADS, "Validar descarga", item.title.ifBlank { item.id }, "Archivo no disponible")
                    continue
                }
                val repaired = PhoneCopy.ensure(app, item.copy(publicUri = null), file) != null
                if (repaired) restored++ else unavailable++
                record(RepairLog.DOWNLOADS, "Publicar en la carpeta", item.title.ifBlank { item.id }, if (repaired) "Recuperado" else "Conservado en local")
            }
            if (restored == 0 && unavailable == 0) record(RepairLog.DOWNLOADS, "Revisar índice", "${completed.size} descargas", "Sin problemas")
            "Reparación finalizada. $restored recuperadas · $unavailable sin recuperar."
        }.getOrElse { error ->
            val detail = error.localizedMessage ?: error.javaClass.simpleName
            record(RepairLog.FOLDERS, "Comprobar carpeta", detail, "Falló")
            detail
        }
    }
}
