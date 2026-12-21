/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.storage

import android.content.Context
import android.os.Environment
import android.util.Log
import dev.asfakul.yumeiro.profiles.Profiles
import java.io.File

object StorageMigration {
    private const val TAG = "StorageMigration"
    private const val PREFS = "storage_root"
    private const val MIGRATED_ROOT = "migrated_root_v3"

    /**
     * Copies existing app-managed files into the selected root without deleting or overwriting data.
     * Returns false when any copy fails so the caller can report it and retry later.
     */
    @Synchronized
    fun migrate(context: Context): Boolean {
        val app = context.applicationContext
        val uri = StorageRoot.rootUri(app)?.toString() ?: return false
        if (app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(MIGRATED_ROOT, null) == uri) return true

        return try {
            val downloads = StorageRoot.folderFile(app, "downloads")
            AppLog.storage(app, "migración iniciada", "$uri ruta=$downloads")
            val oldDownloads = File(
                app.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: app.filesDir,
                "Downloads",
            )
            if (downloads != null) copyMissing(oldDownloads, downloads)

            for (profile in Profiles.all(app)) {
                recoverLegacyIndex(app, profile.id, "manga_offline")
                recoverLegacyIndex(app, profile.id, "novel_offline")
                check(publishReading(app, profile.id)) { "No se pudieron publicar todos los capítulos de ${profile.id}." }
                val logs = File(profileDirectory(app, profile.id), "update_logs")
                if (downloads != null && logs.isDirectory) {
                    val destination = StorageRoot.folderFile(app, "logs/${profile.id}")
                        ?: error("No se puede crear el destino de los registros.")
                    copyMissing(logs, destination)
                }
            }

            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(MIGRATED_ROOT, uri)
                .apply()
            AppLog.storage(app, "migración completada", uri)
            true
        } catch (error: Exception) {
            AppLog.storage(app, "error de migración", "$uri $error")
            Log.e(TAG, "Couldn't migrate existing files to the selected root", error)
            false
        }
    }

    @Synchronized
    internal fun copyPreviousDownloads(previousRoot: File, selectedRoot: File) {
        val source = File(previousRoot, "downloads").canonicalFile
        val target = File(selectedRoot, "downloads").canonicalFile
        if (source == target || !source.isDirectory) return
        require(!target.toPath().startsWith(source.toPath()) && !source.toPath().startsWith(target.toPath())) {
            "Elige una carpeta de descargas que no esté dentro de la anterior."
        }
        copyMissing(source, target)
    }

    internal fun publishReading(context: Context, profile: String): Boolean {
        val manga = dev.asfakul.yumeiro.sources.manga.MangaOffline.publishIndexed(context, profile)
        val novels = dev.asfakul.yumeiro.sources.novel.NovelOffline.publishIndexed(context, profile)
        return manga && novels
    }

    private fun recoverLegacyIndex(context: Context, profile: String, name: String) {
        val hidden = StorageRoot.folderFile(context, "downloads")?.let { File(it, ".profiles/$profile/$name") }
        if (hidden?.isDirectory == true) copyMissing(hidden, File(profileDirectory(context, profile), name))
    }

    private fun profileDirectory(context: Context, profile: String): File =
        if (profile == Profiles.DEFAULT) context.filesDir else File(Profiles.root(context), profile)

    private fun copyMissing(source: File, target: File) {
        if (!source.exists() || source.canonicalFile == target.canonicalFile) return
        if (source.isDirectory) {
            check(target.isDirectory || target.mkdirs()) { "No se pudo crear ${target.absolutePath}." }
            val children = source.listFiles() ?: error("No se pudo leer ${source.absolutePath}.")
            children.filterNot { it.name.endsWith(".part") || it.name.endsWith(".tmp") }
                .forEach { child -> copyMissing(child, File(target, child.name)) }
        } else if (!target.exists()) {
            check(target.parentFile?.isDirectory == true || target.parentFile?.mkdirs() == true) {
                "No se pudo crear la carpeta de ${target.absolutePath}."
            }
            val temporary = File.createTempFile("migration-", ".tmp", target.parentFile)
            try {
                source.copyTo(temporary, overwrite = true)
                if (!target.exists()) check(temporary.renameTo(target)) { "No se pudo copiar ${target.name}." }
            } finally {
                temporary.delete()
            }
        }
    }
}
