/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.diagnostics

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 22-Dec item 71: one breaker per dependency (an extension, a source, a tracker, a website source, a player engine, a
 * download server), so one that keeps failing is skipped fast and never holds up the others.
 *
 * - CLOSED: calls go through. [Kind.threshold] failures in a row open it.
 * - OPEN: calls are refused at once for the cooldown ([Kind.cooldownMs], 30 s by default).
 * - HALF_OPEN: after the cooldown exactly one call (the probe) goes through. Success closes it; failure opens it again
 *   with twice the cooldown, up to [Kind.maxCooldownMs].
 *
 * Each key has its own state (no shared state that cascades). The same pattern as resilience4j / Polly; written here
 * because the app needs it in-process with no dependency. Pure apart from the clock, which tests pass in.
 */
class CircuitBreaker(private val kind: Kind, private val clock: () -> Long = System::currentTimeMillis) {
    enum class Kind(val threshold: Int, val cooldownMs: Long, val maxCooldownMs: Long, val label: String) {
        EXTENSION_LOAD(3, 30_000, 5 * 60_000, "Extension"),
        SOURCE_FETCH(3, 30_000, 5 * 60_000, "Source"),
        TRACKER(3, 30_000, 10 * 60_000, "Tracker"),
        WEBSITE(3, 30_000, 5 * 60_000, "Website source"),
        PLAYER_ENGINE(2, 60_000, 10 * 60_000, "Player engine"),
        DOWNLOAD(3, 30_000, 5 * 60_000, "Download server"),
        PRESENCE(3, 30_000, 5 * 60_000, "Discord"),
    }

    enum class State { CLOSED, OPEN, HALF_OPEN }

    /** What Source Status and Diagnostics show for one key. */
    data class Snapshot(
        val key: String,
        val state: State,
        val failsInARow: Int,
        /** ms until the probe is allowed; 0 when not open. */
        val retryInMs: Long,
        val ok: Int,
        val failed: Int,
    ) {
        /** Share of the last [WINDOW] outcomes that failed, 0..1 (0 with none). */
        val failureRate: Float get() = if (ok + failed == 0) 0f else failed.toFloat() / (ok + failed)
    }

    private class Entry(var state: State = State.CLOSED, var fails: Int = 0, var openedAt: Long = 0, var cooldown: Long = 0, var probing: Boolean = false) {
        /** Last outcomes, true = ok (bounded). */
        val outcomes = ArrayDeque<Boolean>()
    }

    private val entries = HashMap<String, Entry>()
    private val _changes = MutableStateFlow(0)
    /** Bumps on every state change, so screens can refresh. */
    val changes: StateFlow<Int> = _changes.asStateFlow()

    /** True when a call to [key] may go through now. In HALF_OPEN only the first caller (the probe) gets true. */
    @Synchronized fun allow(key: String): Boolean {
        val e = entries[key] ?: return true
        return when (e.state) {
            State.CLOSED -> true
            State.OPEN -> if (clock() - e.openedAt >= e.cooldown) { e.state = State.HALF_OPEN; e.probing = true; bump(); true } else false
            State.HALF_OPEN -> if (!e.probing) { e.probing = true; true } else false
        }
    }

    @Synchronized fun success(key: String) {
        val e = entries.getOrPut(key) { Entry() }
        val changed = e.state != State.CLOSED
        e.state = State.CLOSED; e.fails = 0; e.cooldown = 0; e.probing = false
        e.note(true)
        if (changed) bump()
    }

    @Synchronized fun failure(key: String) {
        if (entries.size > MAX_KEYS && key !in entries) entries.keys.firstOrNull { entries[it]?.state == State.CLOSED }?.let { entries.remove(it) }
        val e = entries.getOrPut(key) { Entry() }
        e.note(false)
        when (e.state) {
            State.CLOSED -> { e.fails++; if (e.fails >= kind.threshold) open(e, kind.cooldownMs) }
            State.HALF_OPEN -> { e.fails++; open(e, (e.cooldown * 2).coerceIn(kind.cooldownMs, kind.maxCooldownMs)) }
            State.OPEN -> e.fails++ // a call that started before it opened
        }
    }

    /** Back to CLOSED (Source Status "Check again", Settings > Diagnostics reset). */
    @Synchronized fun reset(key: String? = null) {
        if (key == null) entries.clear() else entries.remove(key)
        bump()
    }

    @Synchronized fun state(key: String): State {
        val e = entries[key] ?: return State.CLOSED
        return if (e.state == State.OPEN && clock() - e.openedAt >= e.cooldown) State.HALF_OPEN else e.state
    }

    @Synchronized fun snapshot(key: String): Snapshot {
        val e = entries[key] ?: return Snapshot(key, State.CLOSED, 0, 0, 0, 0)
        val left = if (e.state == State.OPEN) (e.openedAt + e.cooldown - clock()).coerceAtLeast(0) else 0
        return Snapshot(key, state(key), e.fails, left, e.outcomes.count { it }, e.outcomes.count { !it })
    }

    @Synchronized fun snapshots(): List<Snapshot> = entries.keys.map { snapshot(it) }

    private fun open(e: Entry, cooldown: Long) {
        e.state = State.OPEN; e.openedAt = clock(); e.cooldown = cooldown; e.probing = false
        bump()
    }

    private fun Entry.note(ok: Boolean) { outcomes.addLast(ok); while (outcomes.size > WINDOW) outcomes.removeFirst() }
    private fun bump() { _changes.value = _changes.value + 1 }

    companion object {
        const val WINDOW = 50
        private const val MAX_KEYS = 512
    }
}

/** 22-Dec item 71: the app's breakers, one per kind of dependency. */
object Breakers {
    private val all = CircuitBreaker.Kind.entries.associateWith { CircuitBreaker(it) }
    fun of(kind: CircuitBreaker.Kind): CircuitBreaker = all.getValue(kind)
    val sources: CircuitBreaker get() = of(CircuitBreaker.Kind.SOURCE_FETCH)
    /** Tests only: closes every breaker. Public because the app module's tests call it across the module line. */
    fun resetForTest() = all.values.forEach { it.reset() }
}

/**
 * 22-Dec item 71 D: waits between tries of one event: 1 s, 2 s, 4 s, 8 s… up to 30 s, at most [MAX_TRIES] tries.
 * A server's Retry-After (seconds or an HTTP date) is honoured when it asks for longer, still capped at 30 s.
 */
object Backoff {
    const val MAX_TRIES = 5
    const val MAX_MS = 30_000L

    /** Wait before retry number [retry] (1 = the first retry); null when no more tries are left. */
    fun delayMs(retry: Int, retryAfter: String? = null, now: Long = System.currentTimeMillis()): Long? {
        if (retry < 1 || retry >= MAX_TRIES) return null
        val base = (1_000L shl (retry - 1).coerceAtMost(5)).coerceAtMost(MAX_MS)
        val asked = retryAfterMs(retryAfter, now)
        return maxOf(base, asked ?: 0L).coerceAtMost(MAX_MS)
    }

    /** Retry-After in ms: delta-seconds or an HTTP date (RFC 9110); null when missing or unreadable. */
    fun retryAfterMs(value: String?, now: Long = System.currentTimeMillis()): Long? {
        val v = value?.trim().orEmpty()
        val seconds = v.toLongOrNull()
        val at = when {
            v.isEmpty() -> null
            seconds != null -> now + seconds * 1000
            else -> runCatching { java.time.ZonedDateTime.parse(v, java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() }.getOrNull()
        }
        return at?.let { (it - now).coerceAtLeast(0) }
    }
}
