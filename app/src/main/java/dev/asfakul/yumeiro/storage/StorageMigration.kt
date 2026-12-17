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
    private const val MIGRATED_ROOT = "migrated_root"

    /**
     * Copies existing app-managed files into the selected root without deleting or overwriting data.
     * Returns false when any copy fails so the caller can report it and retry later.
     */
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

            val profile = Profiles.currentId(app)
            migrateProfileFolder(app, profile, "manga_offline")
            migrateProfileFolder(app, profile, "novel_offline")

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

    private fun migrateProfileFolder(context: Context, profile: String, name: String) {
        val source = Profiles.file(context, name)
        val target = StorageRoot.folderFile(context, "downloads/.profiles/$profile/$name")
            ?: error("No se puede crear el destino de $name.")
        copyMissing(source, target)
    }

    private fun copyMissing(source: File, target: File) {
        if (!source.exists() || source.canonicalFile == target.canonicalFile) return
        if (source.isDirectory) {
            check(target.isDirectory || target.mkdirs()) { "No se pudo crear ${target.absolutePath}." }
            val children = source.listFiles() ?: error("No se pudo leer ${source.absolutePath}.")
            children.forEach { child -> copyMissing(child, File(target, child.name)) }
        } else if (!target.exists()) {
            check(target.parentFile?.isDirectory == true || target.parentFile?.mkdirs() == true) {
                "No se pudo crear la carpeta de ${target.absolutePath}."
            }
            source.copyTo(target, overwrite = false)
        }
    }
}
