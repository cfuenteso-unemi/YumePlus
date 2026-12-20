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
    private const val MIGRATED_ROOT = "migrated_root_v2"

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
                ?: error("No se puede acceder a la carpeta de descargas elegida.")
            val oldDownloads = File(
                app.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: app.filesDir,
                "Downloads",
            )
            copyMissing(oldDownloads, downloads)

            for (profile in Profiles.all(app)) {
                migrateProfileFolder(app, profile.id, "manga", "manga_offline")
                migrateProfileFolder(app, profile.id, "novels", "novel_offline")
                val logs = File(profileDirectory(app, profile.id), "update_logs")
                if (logs.isDirectory) {
                    val destination = StorageRoot.folderFile(app, "logs/${profile.id}")
                        ?: error("No se puede crear el destino de los registros.")
                    copyMissing(logs, destination)
                }
            }

            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(MIGRATED_ROOT, uri)
                .apply()
            true
        } catch (error: Exception) {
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

    private fun migrateProfileFolder(context: Context, profile: String, media: String, name: String) {
        val privateFiles = File(profileDirectory(context, profile), name)
        val hiddenFiles = StorageRoot.folderFile(context, "downloads/.profiles/$profile")?.let { File(it, name) }
        if (!privateFiles.exists() && hiddenFiles?.exists() != true) return
        val target = StorageRoot.offlineFolder(context, media, profile)
            ?: error("No se puede crear el destino de $name.")
        hiddenFiles?.let { copyMissing(it, target) }
        copyMissing(privateFiles, target)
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
