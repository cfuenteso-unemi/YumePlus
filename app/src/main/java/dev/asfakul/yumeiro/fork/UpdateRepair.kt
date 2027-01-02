/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove this notice.
 */
package dev.asfakul.yumeiro.fork

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import dev.asfakul.yumeiro.online.NewEpisodesWorker

/** Requeues only failed library entries, keeping this repair independent from the periodic update. */
object UpdateRepair {
    private const val PREFS = "fork_update_repair"

    fun run(context: Context, kind: String, ids: Set<String>) {
        if (ids.isEmpty() || kind !in setOf("manga", "anime", "novel")) return
        val app = context.applicationContext
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putStringSet("ids_$kind", ids.toSet())
            .apply()
        val constraints = Constraints.Builder().setRequiredNetworkType(androidx.work.NetworkType.CONNECTED).build()
        val data = workDataOf("manual" to true, "repair" to true)
        val request = when (kind) {
            "manga" -> OneTimeWorkRequestBuilder<MangaUpdateWorker>()
                .setConstraints(constraints).setInputData(data).build()
            "anime" -> OneTimeWorkRequestBuilder<NewEpisodesWorker>()
                .setConstraints(constraints).setInputData(data).build()
            "novel" -> OneTimeWorkRequestBuilder<NovelUpdateWorker>()
                .setConstraints(constraints).setInputData(data).build()
            else -> error("Unknown update repair kind")
        }
        UpdateFailures.clearIds(app, kind, ids)
        WorkManager.getInstance(app).enqueueUniqueWork("fork_update_repair_$kind", ExistingWorkPolicy.REPLACE, request)
    }

    fun ids(context: Context, kind: String): Set<String> =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet("ids_$kind", emptySet()).orEmpty().toSet()
}
