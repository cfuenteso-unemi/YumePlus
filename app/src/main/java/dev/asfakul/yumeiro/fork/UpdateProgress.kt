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
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dev.asfakul.yumeiro.R
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.milliseconds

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
    private const val SUMMARY_NOTIFICATION_ID = 0x7151
    private const val ACTION_CANCEL = "dev.asfakul.yumeiro.fork.CANCEL_UPDATE"
    private const val MIN_GAP_MS = 400L
    private const val FINISH_DELAY_MS = 1_000L

    data class Snapshot(
        val total: Int,
        val completed: Int,
        val currentTitle: String,
        val categories: Set<String>,
    ) {
        val percent: Int get() = if (total <= 0) 0 else ((completed * 100) / total).coerceIn(0, 100)
    }

    private val _state = MutableStateFlow<Snapshot?>(null)
    val state: StateFlow<Snapshot?> = _state.asStateFlow()

    private val lock = Any()
    private var runs = 0
    private var sessionActive = false
    private var logFailure: ((String, String) -> Unit)? = null

    /** forkbycarl UPD-1: an update is running in this process right now (a new "update now" joins it instead of waiting). */
    val active: Boolean get() = synchronized(lock) { sessionActive }
    private var finishGeneration = 0
    private var total = 0
    private var done = 0
    private var current = ""
    private val categories = linkedMapOf<String, Int>()
    private var lastPostAt = 0L
    private var summaryOnSuccess = false
    private var summarySuppressed = false
    private val failures = UpdateErrorCounter()
    private var checkedOk = 0
    private var skipped = 0
    private var receiver: BroadcastReceiver? = null

    private fun publishState() {
        _state.value = if (sessionActive) Snapshot(total, done, current, categories.keys.toSet()) else null
    }

    /** True after the person tapped Cancelar, until every running update has ended. */
    @Volatile
    var cancelRequested = false
        private set

    /** One worker's part of the update. Call [checking] before each title, [done] after it, and [end] once at the end. */
    class Run internal constructor(private val app: Context, private val category: String?) {
        private val startedAt = android.os.SystemClock.elapsedRealtime()
        private val processed = java.util.concurrent.atomic.AtomicInteger()
        private var ended = false
        fun checking(title: String) = checking(app, title)
        fun done() {
            processed.incrementAndGet()
            advance(app)
        }
        /** forkbycarl UPD-LOG: the title really was asked to its source (it answered, with or without news). */
        fun ok() = synchronized(lock) { checkedOk++ }
        /** forkbycarl UPD-LOG: the title was not checked (its source isn't loaded); said in the summary, not hidden. */
        fun skip() = synchronized(lock) { skipped++ }
        suspend fun end(showSummary: Boolean = true) {
            if (ended) return
            ended = true
            val elapsed = android.os.SystemClock.elapsedRealtime() - startedAt
            dev.asfakul.yumeiro.storage.AppLog.library(app, "duración",
                "categoría=$category procesados=${processed.get()} duración=${elapsed}ms cancelado=$cancelRequested")
            end(app, category, showSummary && !cancelRequested)
        }
    }

    /** Keeps the worker alive: without a foreground service Android stops it after 10 minutes. */
    suspend fun goForeground(worker: androidx.work.CoroutineWorker) {
        val app = worker.applicationContext
        dev.asfakul.yumeiro.storage.AppLog.library(app, "worker", "${worker.javaClass.simpleName} id=${worker.id}")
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
        }.onFailure {
            dev.asfakul.yumeiro.storage.AppLog.library(app, "error de primer plano", "${worker.id} $it")
            Log.w(TAG, "foreground", it)
        }
    }

    /** Starts a worker's part: [count] titles will be checked. */
    fun start(c: Context, count: Int, manual: Boolean = false, initialTitle: String = "", category: String? = null): Run {
        val app = c.applicationContext
        dev.asfakul.yumeiro.storage.AppLog.library(app, "inicio", "categoría=$category títulos=$count manual=$manual")
        synchronized(lock) {
            if (!sessionActive) {
                cancelRequested = false
                total = 0
                done = 0
                current = ""
                categories.clear()
                summaryOnSuccess = false
                summarySuppressed = false
                failures.clear()
                checkedOk = 0
                skipped = 0
                sessionActive = true
                logFailure = { kind, id ->
                    dev.asfakul.yumeiro.storage.AppLog.library(app, "error de actualización", "tipo=$kind id=$id")
                }
            }
            // forkbycarl UPD-3: a Cancelar left from an earlier session must not cut a new manual update at its first title.
            if (manual && (runs == 0)) cancelRequested = false
            runs++
            finishGeneration++
            total += count
            category?.let { categories[it] = (categories[it] ?: 0) + 1 }
            summaryOnSuccess = summaryOnSuccess || manual
            if (initialTitle.isNotBlank()) current = initialTitle
            register(app)
            publishState()
            post(app, force = true)
        }
        return Run(app, category)
    }

    /** Counts each failed title once for this update session. */
    fun recordFailure(kind: String, id: String) = synchronized(lock) {
        if (sessionActive) {
            failures.add(kind, id)
            logFailure?.invoke(kind, id)
        }
    }

    private fun checking(app: Context, title: String) = synchronized(lock) {
        current = title
        publishState()
        post(app, force = false)
    }

    private fun advance(app: Context) = synchronized(lock) {
        done++
        publishState()
        post(app, force = false)
    }

    // Keep the worker alive briefly so parallel requests can join one session before reporting completion.
    private suspend fun end(app: Context, category: String?, showSummary: Boolean) {
        val generation = synchronized(lock) {
            if (!showSummary) summarySuppressed = true
            category?.let {
                val count = (categories[it] ?: 0) - 1
                if (count <= 0) categories.remove(it) else categories[it] = count
            }
            runs = (runs - 1).coerceAtLeast(0)
            publishState()
            if (runs == 0) ++finishGeneration else {
                post(app, force = true)
                null
            }
        } ?: return

        withContext(NonCancellable) {
            delay(FINISH_DELAY_MS.milliseconds)
            synchronized(lock) {
                if ((runs == 0) && (generation == finishGeneration) && sessionActive) {
                    val errorCount = failures.count()
                    dev.asfakul.yumeiro.storage.AppLog.library(app, "fin",
                        "total=$total procesados=$done correctos=$checkedOk omitidos=$skipped errores=$errorCount cancelado=$cancelRequested")
                    if ((!summarySuppressed) && (summaryOnSuccess || (errorCount > 0))) postSummary(app, errorCount)
                    runCatching { NotificationManagerCompat.from(app).cancel(NOTIFICATION_ID) }
                    cancelRequested = false
                    sessionActive = false
                    logFailure = null
                    summaryOnSuccess = false
                    summarySuppressed = false
                    total = 0
                    done = 0
                    current = ""
                    categories.clear()
                    failures.clear()
                    publishState()
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun postSummary(app: Context, errorCount: Int) {
        val message = completionMessage(errorCount, total, checkedOk, skipped)
        if (!allowed(app)) {
            mainHandler().post { Toast.makeText(app, message, Toast.LENGTH_LONG).show() }
            return
        }
        runCatching {
            ensureChannel(app)
            val builder = NotificationCompat.Builder(app, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_yumeiro)
                .setContentTitle("Actualización completada")
                .setContentText(message)
                .setAutoCancel(true)
                .setOngoing(false)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
            app.packageManager.getLaunchIntentForPackage(app.packageName)?.let {
                builder.setContentIntent(PendingIntent.getActivity(app, 1, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            }
            NotificationManagerCompat.from(app).notify(SUMMARY_NOTIFICATION_ID, builder.build())
        }.onFailure {
            Log.w(TAG, "summary notification", it)
            mainHandler().post { Toast.makeText(app, message, Toast.LENGTH_LONG).show() }
        }
    }

    internal fun completionMessage(errorCount: Int): String = when (errorCount) {
        0 -> "No se encontraron errores"
        1 -> "Se encontró 1 error"
        else -> "Se encontraron $errorCount errores"
    }

    /** forkbycarl UPD-1: says how many titles were checked, and when none were, why (exclusions / Skip options). */
    internal fun completionMessage(errorCount: Int, checked: Int): String =
        if (checked <= 0) "No había títulos que revisar: revisa las categorías excluidas y las opciones «Omitir» en Ajustes"
        else (if (checked == 1) "Se revisó 1 título · " else "Se revisaron $checked títulos · ") + completionMessage(errorCount).replaceFirstChar { it.lowercase() }

    /**
     * forkbycarl UPD-LOG: the summary counts only titles really asked to their source. "293 revisados, sin errores"
     * after one second came from titles whose source wasn't loaded: they were skipped in silence and counted.
     */
    internal fun completionMessage(errorCount: Int, planned: Int, ok: Int, skipped: Int): String {
        if (planned <= 0) return completionMessage(errorCount, 0)
        val parts = mutableListOf(if (ok == planned) "Se revisaron $ok títulos" else "Se revisaron $ok de $planned títulos")
        parts += completionMessage(errorCount).replaceFirstChar { it.lowercase() }
        if (skipped > 0) parts += "$skipped sin revisar (la fuente no cargó)"
        return parts.joinToString(" · ") + " · detalles en Novedades › Ver registro"
    }

    internal fun categoryTitle(categories: Set<String>): String {
        val labels = buildList {
            if ("manga" in categories) add("manga")
            if ("anime" in categories) add("anime")
            if ("novel" in categories) add("novelas")
        }
        return when (labels.size) {
            0 -> "Actualizando biblioteca…"
            1 -> "Actualizando categoría de ${labels.single()}"
            2 -> "Actualizando categorías: ${labels[0]} y ${labels[1]}"
            else -> "Actualizando categorías: ${labels[0]}, ${labels[1]} y ${labels[2]}"
        }
    }

    private fun mainHandler() = Handler(Looper.getMainLooper())

    private fun register(app: Context) {
        if (receiver != null) return
        val r = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                synchronized(lock) {
                    cancelRequested = true
                    current = "Cancelando…"
                    publishState()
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
        if ((Build.VERSION.SDK_INT >= 33) &&
            (ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)) return false
        if (!NotificationManagerCompat.from(app).areNotificationsEnabled()) return false
        val channel = app.getSystemService(NotificationManager::class.java)?.getNotificationChannel(CHANNEL)
        return channel?.importance != NotificationManager.IMPORTANCE_NONE
    }

    private fun ensureChannel(app: Context) {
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
        if ((!force) && ((now - lastPostAt) < MIN_GAP_MS)) return
        lastPostAt = now
        if (!allowed(app)) return
        runCatching {
            ensureChannel(app)
            val percent = if (total <= 0) 0 else ((done * 100) / total).coerceIn(0, 100)
            val categoryTitle = categoryTitle(categories.keys)
            val cancel = PendingIntent.getBroadcast(
                app, 0, Intent(ACTION_CANCEL).setPackage(app.packageName),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val b = NotificationCompat.Builder(app, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_yumeiro)
                .setContentTitle("$categoryTitle ($percent%)")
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

internal class UpdateErrorCounter {
    private val keys = mutableSetOf<Pair<String, String>>()

    fun add(kind: String, id: String) { keys.add(kind to id) }
    fun count(): Int = keys.size
    fun clear() = keys.clear()
}
