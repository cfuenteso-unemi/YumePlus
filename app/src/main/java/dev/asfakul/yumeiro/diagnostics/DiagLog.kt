/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.diagnostics

import android.content.Context
import android.util.Log
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * r48 item 30: one diagnostics log, by category, kept on the phone.
 *
 * Crash reports (CrashLog) say how the app died; this says what happened before: handled errors, network
 * failures, storage errors, error messages the user saw, slow main thread, app start / background / screens.
 * The last [KEEP] events live in memory and in `files/diag/events.jsonl` (written on one background thread;
 * a crash writes them synchronously); every crash report ends with the latest ones. Settings → Crash reports
 * shows the log by category to read, copy or share. Nothing leaves the phone by itself; text is scrubbed like
 * crash reports (no query strings, keys, tokens, e-mail addresses), hosts are kept, paths are cut.
 */
object DiagLog {
    enum class Cat(val label: String) {
        CRASH("Crash"), FREEZE("Freeze"), ERROR("Error"), NETWORK("Network"), STORAGE("Storage"),
        FEATURE("Feature"), UI("Shown error"), PERFORMANCE("Performance"), LIFECYCLE("App"),
    }

    data class Event(val at: Long, val cat: Cat, val where: String, val msg: String)

    const val KEEP = 400
    private const val TAG = "YuDiag"
    private const val THROTTLE_MS = 30_000L
    private val ring = ArrayDeque<Event>(KEEP)
    private val lastSeen = ConcurrentHashMap<String, Long>()
    private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "yu-diag").apply { priority = Thread.MIN_PRIORITY; isDaemon = true } }
    @Volatile private var file: File? = null
    private val pendingWrites = java.util.concurrent.atomic.AtomicInteger(0)

    /**
     * Application.onCreate, after CrashLog.install: reads what earlier runs left (background thread).
     *
     * r62: every "app: started" line was in the file twice. The read-merge task wrote the whole ring (old file +
     * the events of this run so far) back to the file, and then the queued appends of those same events ran and
     * wrote them a second time. Now the file is set and the ring is snapshotted under one lock: events logged
     * before that moment are written once by the merge ([merged]), events after it only by their own append.
     */
    fun install(context: Context) {
        val f = File(File(context.filesDir, "diag").apply { mkdirs() }, "events.jsonl")
        synchronized(ring) {
            // Once per file: a second install of the same file would merge the ring into it twice.
            if (file?.path == f.path) return
            val before = ring.toList()
            file = f
            // Queued under the lock, so it runs before the append of any event logged after the snapshot.
            io.execute { mergeOnDisk(f, before) }
        }
    }

    /** Tests only: Robolectric keeps the same files dir (and this object) across tests, so a test can install again. */
    @androidx.annotation.VisibleForTesting
    internal fun forgetInstall() = synchronized(ring) { file = null }

    private fun mergeOnDisk(f: File, before: List<Event>) {
        run {
            val old = runCatching { f.readLines().mapNotNull { decode(it) } }.getOrDefault(emptyList())
            synchronized(ring) {
                val now = ring.toList()
                ring.clear()
                (old + now).takeLast(KEEP).forEach { ring.addLast(it) }
            }
            runCatching { writeAll(f, merged(old, before)) }
        }
    }

    /** Pure: what the file holds after the merge: the old file, then the events logged before install. */
    internal fun merged(old: List<Event>, before: List<Event>): List<Event> = (old + before).takeLast(KEEP)

    /**
     * Records one event. [key] throttles repeats (the same key at most once per 30 s, e.g. one host failing on
     * every poster); null records every call.
     */
    fun log(cat: Cat, where: String, msg: String, key: String? = null, at: Long = System.currentTimeMillis()) {
        if (key != null) {
            val k = cat.name + "|" + key
            val prev = lastSeen[k]
            if (prev != null && at - prev < THROTTLE_MS) return
            lastSeen[k] = at
            if (lastSeen.size > 2_000) lastSeen.clear()
        }
        val e = Event(at, cat, clean(where, 80), clean(msg, 300))
        val f = synchronized(ring) {
            if (ring.size >= KEEP) ring.removeFirst()
            ring.addLast(e)
            file
        }
        if (cat == Cat.CRASH || cat == Cat.FREEZE || cat == Cat.ERROR) Log.w(TAG, "${e.cat.name} ${e.where}: ${e.msg}")
        f ?: return
        pendingWrites.incrementAndGet()
        io.execute { runCatching { f.appendText(encode(e) + "\n") }; if (pendingWrites.decrementAndGet() == 0 && f.length() > 512 * 1024) compact(f) }
    }

    fun error(where: String, error: Throwable, cat: Cat = Cat.ERROR) {
        log(cat, where, error.javaClass.simpleName + (error.message?.let { ": $it" } ?: ""), key = where + "|" + error.javaClass.name)
        // 22-Dec item 72 B: the error counts against its own feature's health only.
        FeatureContainment.noteError(where, error)
    }

    /** Newest last. */
    fun events(): List<Event> = synchronized(ring) { ring.toList() }

    fun clear(context: Context, waitForDisk: Boolean = false) {
        synchronized(ring) { ring.clear() }
        lastSeen.clear()
        val task = io.submit { runCatching { File(File(context.filesDir, "diag"), "events.jsonl").delete() } }
        if (waitForDisk) task.get()
    }

    /** For crash reports: the last [n] events as text (oldest first). */
    fun tail(n: Int = 60): String = format(events().takeLast(n))

    /** Pure: one line per event, `time  CATEGORY  where: message`. */
    fun format(list: List<Event>): String {
        val df = SimpleDateFormat("MM-dd HH:mm:ss", Locale.US)
        return list.joinToString("\n") { e -> df.format(Date(e.at)) + "  " + e.cat.name.padEnd(11) + " " + e.where + ": " + e.msg }
    }

    /** Q10 (r52): who/where a saved or shared diagnostics report comes from. No account, link or user data. */
    data class ReportMeta(
        val app: String, val build: String, val device: String, val android: String, val abi: String,
        val lowRam: Boolean, val at: Long, val zone: String,
    )

    /**
     * Q10 (r52): the diagnostics log as a report a developer can read without asking questions: a header (app,
     * device, Android, time, the filter, counts per category), then the events newest first. The lines are the same
     * scrubbed lines the dialog shows. Pure.
     */
    fun report(meta: ReportMeta, list: List<Event>, filter: Cat?): String = buildString {
        val df = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone(meta.zone) }
        appendLine("Yumeiro diagnostics report")
        appendLine("=".repeat(26))
        appendLine("App:      ${meta.app} (${meta.build})")
        appendLine("Device:   ${meta.device}")
        appendLine("Android:  ${meta.android} · ${meta.abi}${if (meta.lowRam) " · low-RAM device" else ""}")
        appendLine("Saved:    ${df.format(Date(meta.at))} ${meta.zone}")
        appendLine("Showing:  ${filter?.label ?: "All categories"} · ${list.size} event${if (list.size == 1) "" else "s"}")
        val counts = counts(list)
        if (counts.isNotEmpty()) appendLine("Counts:   " + Cat.entries.filter { (counts[it] ?: 0) > 0 }.joinToString(" · ") { "${it.label} ${counts[it]}" })
        appendLine()
        appendLine("Events (newest first)")
        appendLine("-".repeat(21))
        if (list.isEmpty()) appendLine("Nothing recorded.") else append(format(list))
        appendLine()
    }

    /** Pure: counts per category, for the Settings summary. */
    fun counts(list: List<Event>): Map<Cat, Int> = list.groupingBy { it.cat }.eachCount()

    /** 22-Dec item 75: the log by time window — last hour, day, week, or everything kept. */
    enum class Window(val ms: Long?) { HOUR(3_600_000L), DAY(86_400_000L), WEEK(604_800_000L), ALL(null) }

    /** 22-Dec item 75: category, time window and free-text search together (case-insensitive, place or message). */
    fun filter(list: List<Event>, cat: Cat?, window: Window, query: String, now: Long = System.currentTimeMillis()): List<Event> {
        val since = window.ms?.let { now - it }
        val q = query.trim()
        return list.filter { e ->
            (cat == null || e.cat == cat) && (since == null || e.at >= since) &&
                (q.isEmpty() || e.where.contains(q, ignoreCase = true) || e.msg.contains(q, ignoreCase = true))
        }
    }

    /** Pure: scrubbed (CrashLog rules), on one line, at most [max] characters. */
    internal fun clean(s: String, max: Int): String = CrashLog.scrub(s.replace('\n', ' ').replace('\r', ' ').trim()).take(max)

    /** Pure: the part of a URL worth keeping (scheme + host + the first path segment), never the query. */
    fun shortUrl(url: String): String {
        val noQuery = url.substringBefore('?').substringBefore('#')
        val scheme = noQuery.substringBefore("://", "")
        val rest = noQuery.substringAfter("://")
        val host = rest.substringBefore('/')
        val first = rest.substringAfter('/', "").substringBefore('/')
        return (if (scheme.isNotEmpty()) "$scheme://" else "") + host + if (first.isNotEmpty()) "/$first…" else ""
    }

    internal fun encode(e: Event): String = JSONObject().put("t", e.at).put("c", e.cat.name).put("w", e.where).put("m", e.msg).toString()

    internal fun decode(line: String): Event? = runCatching {
        val o = JSONObject(line)
        Event(o.getLong("t"), Cat.valueOf(o.getString("c")), o.optString("w"), o.optString("m"))
    }.getOrNull()

    /** Writes everything now (the crash handler: the process is about to end). */
    fun flushNow() {
        val f = file ?: return
        runCatching { f.writeText(events().joinToString("") { encode(it) + "\n" }) }
    }

    private fun compact(f: File) {
        runCatching { writeAll(f, events()) }
    }

    private fun writeAll(f: File, keep: List<Event>) {
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(keep.joinToString("") { encode(it) + "\n" })
        if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
    }
}
