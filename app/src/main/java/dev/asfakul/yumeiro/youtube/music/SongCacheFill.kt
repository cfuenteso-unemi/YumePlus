/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.youtube.music

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext

/**
 * 22-Dec item 17: a YouTube Music song that was left before it was fully loaded (next song, pause, app closed) is
 * finished into [SongCache] in the background, so its next play is offline. Skips downloads, whole songs, the song
 * that is playing right now, and everything when "Cache played songs for offline" is off.
 */
class SongCacheFill(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val id = inputData.getString(KEY_ID)?.takeIf { it.isNotBlank() }
        if (id == null || nothingToDo(id)) return Result.success()
        return try {
            runInterruptible(Dispatchers.IO) {
                SongCache.fill(ctx, id, dev.asfakul.yumeiro.youtube.YouTubeAudioDataSource.Factory(ctx).direct())
            }
            Log.i(TAG, "filled $id complete=${SongCache.isComplete(ctx, id)}")
            Result.success()
        } catch (e: java.io.IOException) {
            Log.w(TAG, "fill $id failed: ${e.javaClass.simpleName}")
            if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure()
        }
    }

    /** Caching off, a downloaded song, a whole song already, or the song that is playing now (it loads itself). */
    private suspend fun nothingToDo(id: String): Boolean {
        val ctx = applicationContext
        return !SongCache.isEnabled(ctx) ||
            dev.asfakul.yumeiro.online.download.OnlineDownloads.savedSongUri(ctx, id) != null ||
            runInterruptible(Dispatchers.IO) { SongCache.isComplete(ctx, id) } ||
            withContext(Dispatchers.Main) { playingNow(id) }
    }

    private fun playingNow(id: String): Boolean {
        val p = dev.asfakul.yumeiro.service.PlaybackService.sharedPlayer ?: return false
        return p.isPlaying && dev.asfakul.yumeiro.youtube.YouTubeAudioDataSource.videoIdOf(p.currentMediaItem?.localConfiguration?.uri) == id
    }

    companion object {
        private const val TAG = "YuSongCache"
        private const val KEY_ID = "id"
        private const val MAX_ATTEMPTS = 3
        internal const val DELAY_S = 20L

        /** Finish song [videoId] later (replaces an earlier request for the same song). No-op when caching is off. */
        fun later(context: Context, videoId: String?, delaySeconds: Long = DELAY_S) {
            if (videoId.isNullOrBlank() || !SongCache.isEnabled(context)) return
            val req = OneTimeWorkRequestBuilder<SongCacheFill>()
                .setInputData(workDataOf(KEY_ID to videoId))
                .setInitialDelay(delaySeconds, TimeUnit.SECONDS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .addTag(TAG)
                .build()
            runCatching { WorkManager.getInstance(context.applicationContext).enqueueUniqueWork("ym_cache_fill_$videoId", ExistingWorkPolicy.REPLACE, req) }
        }
    }
}
