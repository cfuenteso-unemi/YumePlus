/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 22-Dec item 67: every source's recent attempts (searches the app makes and the checks on the Source status page),
 * kept on this device, so the page can say Healthy / Degraded / Down with "12 of 15 fetches succeeded in 24 h", the
 * average response time and the last success and failure. Who is slow or failing already goes last in searches
 * ([ExtensionSpeed] order and quarantine) and is paused by its circuit breaker; this log only remembers and explains.
 */
object SourceStatusLog {
    enum class Health { HEALTHY, DEGRADED, DOWN, UNKNOWN }

    data class Attempt(val at: Long, val ok: Boolean, val ms: Long, val error: String? = null)

    data class Summary(
        val health: Health,
        val ok24: Int,
        val total24: Int,
        val avgMs: Long,
        val lastOk: Long?,
        val lastFail: Long?,
        val downSince: Long?,
    )

    data class Totals(val total: Int, val healthy: Int, val degraded: Int, val down: Int, val unknown: Int)

    const val MAX = 20
    const val DAY_MS = 24 * 3_600_000L
    private const val PREFS = "yu_source_status"

    // region store

    private val log = ConcurrentHashMap<String, List<Attempt>>()
    private val _notify = MutableStateFlow<Set<String>>(emptySet())
    val notify: StateFlow<Set<String>> = _notify.asStateFlow()
    private val _changes = MutableStateFlow(0)
    val changes: StateFlow<Int> = _changes.asStateFlow()
    @Volatile private var ctx: Context? = null
    private val dirty = AtomicBoolean(false)
    private val writer = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "source-status").apply { isDaemon = true } }

    @Synchronized
    fun init(context: Context) {
        if (ctx != null) return
        val c = context.applicationContext
        ctx = c
        runCatching {
            val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            _notify.value = p.getStringSet("notify", emptySet()).orEmpty().toSet()
            val o = JSONObject(p.getString("log", null) ?: return@runCatching)
            o.keys().forEach { k -> log[k] = SourceHealthRules.fromJson(o.optJSONArray(k) ?: JSONArray()) }
        }
        _changes.value++
    }

    fun attempts(name: String): List<Attempt> = log[name].orEmpty()

    fun summary(name: String, breakerOpen: Boolean, now: Long = System.currentTimeMillis()): Summary =
        SourceHealthRules.summarize(attempts(name), breakerOpen, now)

    fun record(name: String, ok: Boolean, ms: Long, error: String? = null, now: Long = System.currentTimeMillis()) {
        if (name.isBlank()) return
        log.compute(name) { _, old -> SourceHealthRules.appended(old.orEmpty(), Attempt(now, ok, ms.coerceIn(0, 120_000), error?.take(160))) }
        _changes.value++
        scheduleSave()
    }

    /** Reset status: forget [name]'s attempts (its breaker and speed record are reset by the caller). */
    fun reset(name: String) { log.remove(name); _changes.value++; scheduleSave() }

    fun setNotify(context: Context, name: String, on: Boolean) {
        init(context)
        _notify.value = if (on) _notify.value + name else _notify.value - name
        runCatching { context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putStringSet("notify", _notify.value).apply() }
    }

    /**
     * From the periodic background check: one notice per day for each notify-me source that has been down for over a
     * day (the inbox drops a second notice with the same id).
     */
    fun notifyDown(context: Context, now: Long = System.currentTimeMillis()) {
        init(context)
        _notify.value.forEach { name ->
            val s = summary(name, dev.asfakul.yumeiro.diagnostics.Breakers.sources.snapshot(name).state ==
                dev.asfakul.yumeiro.diagnostics.CircuitBreaker.State.OPEN, now)
            val id = SourceHealthRules.noticeId(name, s, now) ?: return@forEach
            dev.asfakul.yumeiro.notify.AppNotifier.post(context, dev.asfakul.yumeiro.notify.Inbox.Item(
                id, dev.asfakul.yumeiro.notify.Inbox.Kind.EXTENSION,
                dev.asfakul.yumeiro.l10n.tr(dev.asfakul.yumeiro.R.string.ss_down_title, "%1\$s is down", name),
                dev.asfakul.yumeiro.l10n.tr(dev.asfakul.yumeiro.R.string.ss_down_body, "It has not answered for over a day. Yumeiro uses your other sources meanwhile."),
                now, link = "extensions",
            ))
        }
    }

    private fun scheduleSave() {
        if (ctx == null || !dirty.compareAndSet(false, true)) return
        writer.schedule({ dirty.set(false); save() }, 2, TimeUnit.SECONDS)
    }

    private fun save() {
        val c = ctx ?: return
        runCatching {
            val o = JSONObject()
            log.forEach { (k, v) -> o.put(k, SourceHealthRules.toJson(v)) }
            c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("log", o.toString()).apply()
        }
    }

    internal fun resetForTests() { log.clear(); _notify.value = emptySet(); ctx = null }

    // endregion
}

/** 22-Dec item 67: the pure rules behind [SourceStatusLog] (unit-tested in R67SourceStatusTest). */
object SourceHealthRules {
    private const val DOWN_RUN = 3
    private const val MIN_RATE = 0.6f

    /**
     * Pure. Down: the breaker is open or the last [DOWN_RUN] attempts all failed. Degraded: the last attempt failed, or
     * under 60% of the last 24 h's attempts succeeded (3 or more), so one good Retry now clears a passing failure. Healthy otherwise; Unknown with no attempts.
     */
    fun summarize(list: List<SourceStatusLog.Attempt>, breakerOpen: Boolean, now: Long): SourceStatusLog.Summary {
        val day = list.filter { now - it.at in 0 until SourceStatusLog.DAY_MS }
        val ok24 = day.count { it.ok }
        val avg = list.filter { it.ok }.map { it.ms }.takeIf { it.isNotEmpty() }?.average()?.toLong() ?: 0L
        val failRun = list.takeLastWhile { !it.ok }
        val down = breakerOpen || (failRun.size >= DOWN_RUN)
        val degraded = list.lastOrNull()?.ok == false || (day.size >= DOWN_RUN && ok24 < day.size * MIN_RATE)
        val health = when {
            list.isEmpty() && !breakerOpen -> SourceStatusLog.Health.UNKNOWN
            down -> SourceStatusLog.Health.DOWN
            degraded -> SourceStatusLog.Health.DEGRADED
            else -> SourceStatusLog.Health.HEALTHY
        }
        return SourceStatusLog.Summary(
            health, ok24, day.size, avg, list.lastOrNull { it.ok }?.at, list.lastOrNull { !it.ok }?.at,
            downSince = if (health == SourceStatusLog.Health.DOWN) failRun.firstOrNull()?.at else null,
        )
    }

    /** Pure: the header counts ("47 sources: 44 healthy, 2 degraded, 1 down"). */
    fun totals(all: Collection<SourceStatusLog.Summary>): SourceStatusLog.Totals = SourceStatusLog.Totals(
        all.size, all.count { it.health == SourceStatusLog.Health.HEALTHY }, all.count { it.health == SourceStatusLog.Health.DEGRADED },
        all.count { it.health == SourceStatusLog.Health.DOWN }, all.count { it.health == SourceStatusLog.Health.UNKNOWN },
    )

    /** Pure: [list] plus [a], oldest dropped past [MAX]. */
    fun appended(list: List<SourceStatusLog.Attempt>, a: SourceStatusLog.Attempt): List<SourceStatusLog.Attempt> = (list + a).takeLast(SourceStatusLog.MAX)

    /** Pure: a notify-me source down for over a day gets one notice per day (its id carries the day). */
    fun noticeId(name: String, s: SourceStatusLog.Summary, now: Long): String? {
        val since = s.downSince ?: return null
        return if (s.health == SourceStatusLog.Health.DOWN && now - since >= SourceStatusLog.DAY_MS) "srcdown-$name-${now / SourceStatusLog.DAY_MS}" else null
    }

    /** The saved form of a source's attempts. */
    fun toJson(list: List<SourceStatusLog.Attempt>) = JSONArray().apply {
        list.forEach { put(JSONObject().put("t", it.at).put("ok", it.ok).put("ms", it.ms).apply { it.error?.let { e -> put("e", e) } }) }
    }

    fun fromJson(a: JSONArray): List<SourceStatusLog.Attempt> = (0 until a.length()).mapNotNull { i ->
        a.optJSONObject(i)?.let { SourceStatusLog.Attempt(it.optLong("t"), it.optBoolean("ok"), it.optLong("ms"), it.optString("e").ifBlank { null }) }
    }.takeLast(SourceStatusLog.MAX)
}
