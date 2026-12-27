/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.shorts

import dev.asfakul.yumeiro.diagnostics.Breakers
import dev.asfakul.yumeiro.diagnostics.CircuitBreaker
import dev.asfakul.yumeiro.stream.StreamRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/**
 * Item 84 D / r76 Q3b: the Shorts feed. Asks the active providers ([ShortsProviders.active]) for titles at the same
 * time (a few at once), then shows them one provider after another in the person's order (round-robin), so the first
 * provider leads and none floods the feed. Only through [ShortsSource]: no provider-specific code here.
 *
 * Item 84 E/J ("provider priority = the order set in the selector"): the first titles are shown once every provider
 * has answered or [orderWaitMs] has passed, whichever comes first. Without this the fastest provider took every slot
 * of the first window, so the order was ignored and, on low-RAM phones (one Short prepared ahead), the person's first
 * provider was not asked at all until they swiped past the faster one's titles. A provider slower than the wait
 * joins at the end as before (append-only: what is on screen never moves).
 *
 * A provider that is down, slow or broken is skipped ("Do NOT crash if a provider is down — skip it"): its error is
 * kept in [status], its breaker ([CircuitBreaker.Kind.SOURCE_FETCH], the one Source Status shows) counts the
 * failure, and an open breaker means it is not asked at all until the probe. A title that cannot play is skipped too.
 */
class ShortsFeed(
    private val scope: CoroutineScope,
    sources: List<ShortsSource>,
    private val breaker: CircuitBreaker = Breakers.sources,
    private val titlesTimeoutMs: Long = TITLES_MS,
    /** Providers do network and disk work: never on the screen's (main) thread. Tests pass their own. */
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val orderWaitMs: Long = ORDER_WAIT_MS,
) {
    enum class Health { LOADING, OK, EMPTY, FAILED, SKIPPED }
    data class Status(val id: String, val name: String, val health: Health, val error: String? = null)

    private val sources = sources.distinctBy { it.id }
    private val byId = this.sources.associateBy { it.id }
    private val queues = LinkedHashMap<String, ArrayDeque<ShortTitle>>().apply { this@ShortsFeed.sources.forEach { put(it.id, ArrayDeque()) } }
    private val seen = HashSet<String>()

    private val _items = MutableStateFlow<List<ShortTitle>>(emptyList())
    /** The feed, append-only (what is on screen never moves). */
    val items: StateFlow<List<ShortTitle>> = _items.asStateFlow()

    private val _status = MutableStateFlow(this.sources.associate { it.id to Status(it.id, it.name, Health.LOADING) })
    val status: StateFlow<Map<String, Status>> = _status.asStateFlow()

    /** True once every provider answered or was skipped. */
    val settled: Boolean get() = _status.value.values.none { it.health == Health.LOADING }

    private var job: Job? = null

    /** False until every provider answered or [orderWaitMs] passed: until then nothing is shown (see the class doc). */
    @Volatile private var ordered = false

    fun start() {
        if (job != null) return
        val gate = Semaphore(PARALLEL)
        job = scope.launch {
            launch { kotlinx.coroutines.delay(orderWaitMs); ordered = true; reveal(0) }
            sources.forEach { src ->
                launch {
                    if (!breaker.allow(src.id)) { note(src, Health.SKIPPED, "Paused after repeated failures"); return@launch }
                    val got = gate.withPermit {
                        try {
                            withTimeout(titlesTimeoutMs) { withContext(io) { src.titles(1) } }.also { breaker.success(src.id) }
                        } catch (_: kotlinx.coroutines.TimeoutCancellationException) {
                            breaker.failure(src.id); note(src, Health.FAILED, "Took too long"); null
                        } catch (c: CancellationException) {
                            throw c
                        } catch (@Suppress("TooGenericExceptionCaught") t: Throwable) {
                            breaker.failure(src.id)
                            note(src, Health.FAILED, dev.asfakul.yumeiro.online.OnlineErrors.friendly(t))
                            null
                        }
                    } ?: return@launch
                    synchronized(queues) { got.filter { seen.add(it.key) }.forEach { queues.getValue(src.id).addLast(it) } }
                    note(src, if (got.isEmpty()) Health.EMPTY else Health.OK, null)
                    reveal(0)
                }
            }
        }
    }

    fun stop() { job?.cancel(); job = null }

    /**
     * Shows more when the person is near the end: rounds (one title per provider, in order) until there are
     * [AHEAD] titles after [index]. Called as the pager settles and whenever a provider answers.
     */
    fun reveal(index: Int) {
        if (!ordered) { if (settled) ordered = true else return }
        val add = synchronized(queues) { take(queues, (index + AHEAD + 1) - _items.value.size) }
        if (add.isNotEmpty()) _items.update { it + add }
    }

    suspend fun episodes(title: ShortTitle): List<ShortEpisode> = call(title.source) { it.episodes(title) }

    suspend fun stream(episode: ShortEpisode, maxHeight: Int): StreamRequest = call(episode.title.source) { it.stream(episode, maxHeight) }

    private suspend fun <T> call(id: String, block: suspend (ShortsSource) -> T): T {
        val src = byId[id] ?: error("Shorts provider removed")
        return try { withContext(io) { block(src) }.also { breaker.success(id) } } catch (c: CancellationException) { throw c } catch (@Suppress("TooGenericExceptionCaught") t: Throwable) {
            breaker.failure(id); throw t
        }
    }

    private fun note(src: ShortsSource, h: Health, error: String?) = _status.update { it + (src.id to Status(src.id, src.name, h, error)) }

    companion object {
        const val TITLES_MS = 30_000L
        const val PARALLEL = 3
        /** Longest wait for the providers ahead in the person's order before the first Short is shown. */
        const val ORDER_WAIT_MS = 1_500L
        /** Titles kept ready after the one on screen. */
        const val AHEAD = 4

        /** Pure: up to [count] titles, one per non-empty queue per round, in queue order (removed from the queues). */
        fun take(queues: Map<String, ArrayDeque<ShortTitle>>, count: Int): List<ShortTitle> {
            val out = ArrayList<ShortTitle>()
            while (out.size < count) {
                var any = false
                for (q in queues.values) {
                    if (out.size >= count) break
                    q.removeFirstOrNull()?.let { out += it; any = true }
                }
                if (!any) break
            }
            return out
        }
    }
}
