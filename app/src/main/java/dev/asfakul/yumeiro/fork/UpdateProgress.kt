/*
 * Yumeiro — Copyright (C) 2026 siamform
 * forkbycarl changes (2026-12-12): one progress notification for the library update (manga, anime and novels).
 * Licensed under the GNU General Public License v3.0 or later.
 */
package dev.asfakul.yumeiro.fork

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dev.asfakul.yumeiro.R

/**
 * Like Chimahon / Mihon: while the library updates, one ongoing notification shows "Actualizando biblioteca… (33%)",
 * the title being checked and a Cancelar button. Manga, anime and novel updates share it, so running them together
 * (Settings → Actualizar biblioteca ahora) shows one bar, not three.
 *
 * Cancel does not touch WorkManager (that would end the periodic schedule): it sets [cancelRequested], and each
 * worker stops before its next title.
 */
object UpdateProgress {
    private const val TAG = "UpdateProgress"
    private const val CHANNEL = "fork_update_progress"
    private const val NOTIFICATION_ID = 0x7150
    private const val ACTION_CANCEL = "dev.asfakul.yumeiro.fork.CANCEL_UPDATE"
    private const val MIN_GAP_MS = 400L

    private val lock = Any()
    private var runs = 0
    private var total = 0
    private var done = 0
    private var current = ""
    private var lastPostAt = 0L
    private var receiver: BroadcastReceiver? = null

    /** True after the person tapped Cancelar, until every running update has ended. */
    @Volatile
    var cancelRequested = false
        private set

    /** One worker's part of the update. Call [checking] before each title, [done] after it, and [end] once at the end. */
    class Run internal constructor(private val app: Context) {
        private var ended = false
        fun checking(title: String) = UpdateProgress.checking(app, title)
        fun done() = UpdateProgress.advance()
        fun end() {
            if (ended) return
            ended = true
            UpdateProgress.end(app)
        }
    }

    /** Keeps the worker alive: without a foreground service Android stops it after 10 minutes. */
    suspend fun goForeground(worker: androidx.work.CoroutineWorker) {
        val app = worker.applicationContext
        runCatching {
            ensureChannel(app)
            val n = NotificationCompat.Builder(app, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_yumeiro)
                .setContentTitle("Actualizando biblioteca…")
                .setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
                .build()
            val info = if (Build.VERSION.SDK_INT >= 29) {
                androidx.work.ForegroundInfo(NOTIFICATION_ID, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                androidx.work.ForegroundInfo(NOTIFICATION_ID, n)
            }
            worker.setForeground(info)
        }.onFailure { Log.w(TAG, "foreground", it) }
    }

    /** Starts a worker's part: [count] titles will be checked. */
    fun start(c: Context, count: Int): Run {
        val app = c.applicationContext
        synchronized(lock) {
            if (runs == 0) { cancelRequested = false; total = 0; done = 0; current = "" }
            runs++
            total += count
            register(app)
            post(app, force = true)
        }
        return Run(app)
    }

    private fun checking(app: Context, title: String) = synchronized(lock) {
        current = title
        post(app, force = false)
    }

    private fun advance() = synchronized(lock) { done++ }

    private fun end(app: Context) = synchronized(lock) {
        runs = (runs - 1).coerceAtLeast(0)
        if (runs == 0) {
            runCatching { NotificationManagerCompat.from(app).cancel(NOTIFICATION_ID) }
            cancelRequested = false
            total = 0; done = 0; current = ""
        } else {
            post(app, force = true)
        }
    }

    private fun register(app: Context) {
        if (receiver != null) return
        val r = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                synchronized(lock) {
                    cancelRequested = true
                    current = "Cancelando…"
                    post(app, force = true)
                }
            }
        }
        runCatching {
            ContextCompat.registerReceiver(app, r, IntentFilter(ACTION_CANCEL), ContextCompat.RECEIVER_NOT_EXPORTED)
            receiver = r
        }.onFailure { Log.w(TAG, "register", it) }
    }

    private fun allowed(app: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
        return NotificationManagerCompat.from(app).areNotificationsEnabled()
    }

    private fun ensureChannel(app: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = app.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL) != null) return
        runCatching {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Actualización de biblioteca", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Progreso al buscar capítulos y episodios nuevos"
                    setShowBadge(false)
                },
            )
        }
    }

    /** Must run under [lock]. */
    @SuppressLint("MissingPermission")
    private fun post(app: Context, force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastPostAt < MIN_GAP_MS) return
        lastPostAt = now
        if (!allowed(app)) return
        runCatching {
            ensureChannel(app)
            val percent = if (total <= 0) 0 else (done * 100 / total).coerceIn(0, 100)
            val cancel = PendingIntent.getBroadcast(
                app, 0, Intent(ACTION_CANCEL).setPackage(app.packageName),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val b = NotificationCompat.Builder(app, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_yumeiro)
                .setContentTitle("Actualizando biblioteca… ($percent%)")
                .setContentText(current)
                .setProgress(100, percent, total <= 0)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .addAction(0, "Cancelar", cancel)
            app.packageManager.getLaunchIntentForPackage(app.packageName)?.let {
                b.setContentIntent(PendingIntent.getActivity(app, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            }
            NotificationManagerCompat.from(app).notify(NOTIFICATION_ID, b.build())
        }.onFailure { Log.w(TAG, "post", it) }
    }
}
