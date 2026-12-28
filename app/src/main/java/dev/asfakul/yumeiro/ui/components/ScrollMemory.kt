/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.components

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.gestures.scrollBy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Remembers where a page was scrolled to, so coming back from a title, a stream or the player
 * lands on the same card instead of the top.
 *
 * `rememberLazyListState()` alone is not enough here: most pages load their rows again when they
 * come back, so the saved position is applied to an empty list and clamped to 0. This keeps the
 * position in memory for [TTL_MS] and applies it once the list has enough items.
 */
object ScrollMemory {
    const val TTL_MS = 30L * 60 * 1000
    private const val RESTORE_WAIT_MS = 8_000L
    private const val MAX = 64

    data class Spot(val index: Int, val offset: Int, val at: Long)

    private val spots = object : LinkedHashMap<String, Spot>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Spot>?) = size > MAX
    }

    @Synchronized fun get(key: String, now: Long = System.currentTimeMillis()): Spot? =
        spots[key]?.takeIf { now - it.at <= TTL_MS }

    @Synchronized fun put(key: String, index: Int, offset: Int, now: Long = System.currentTimeMillis()) {
        if (index <= 0 && offset <= 0) spots.remove(key) else spots[key] = Spot(index, offset, now)
    }

    @Synchronized fun clear() { spots.clear(); kept.clear(); seen.clear() }

    /**
     * r33b (owner, 4 Dec): a fresh start of the app (a new task: opened from the launcher after it was swiped away
     * from recents, or after Back left it) always starts every page at the very top. The process can outlive its
     * task, and the spots kept here used to bring Yumix back to where it was half an hour earlier.
     */
    fun onFreshStart() = clear()

    /**
     * r33b: a list that starts at the very top stays at the top while sections arrive above what it shows. Yumix
     * draws Continue watching (local data) before the hero and the card hand (network); LazyColumn follows the key
     * of its first visible item, so the inserted sections pushed the top out of view and the app opened on Continue
     * watching. Pure rule: [was] = (index, offset, key) at the top before, [nowIndex]/[nowKey] = the first visible
     * item now. True = the same item moved down because rows were inserted above it, so go back to the top.
     * A scroll by the person or by the app shows a different first item, which is left alone.
     */
    /** Pure rule (r52 Q9): index in the laid-out items of the first one whose end ([ends], px) is below the top edge. */
    fun firstOnScreen(ends: List<Int>): Int = ends.indexOfFirst { it > 0 }.let { if (it < 0) 0 else it }

    fun pushedFromTop(was: Triple<Int, Int, Any?>?, nowIndex: Int, nowKey: Any?): Boolean =
        was != null && was.first == 0 && was.second == 0 && was.third != null && nowIndex > 0 && nowKey == was.third

    /**
     * r33 item 29 (run 47277756711, api33-lowram): following the first card's key is not enough when that card and the
     * shelves around it shrink while the page is away (a Discover shelf that finished loading empty collapses); the
     * list then lands thousands of pixels further on. So the cards on screen when the page left are remembered
     * (string keys and offsets), and on the way back the first of them still on screen is put back where it was.
     */
    private val seen = HashMap<String, List<Pair<String, Int>>>()

    /** Pure rule: pixels to scroll so the first remembered card that is on screen again sits where it was; null when none is. */
    fun anchorShift(left: List<Pair<String, Int>>, now: List<Pair<String, Int>>): Int? {
        if (left.isEmpty() || now.isEmpty()) return null
        val at = now.toMap()
        for ((k, o) in left) { val n = at[k] ?: continue; return n - o }
        return null
    }

    /**
     * r52 STRESS-ANCHOR-1 (main v2.6.3 run 48990210398, api33-lowram, StabilityStressDeviceTest): with two
     * remembered cards whose sizes changed while the page was away, [anchorShift] picked whichever came first on
     * screen. Scrolling to fit card B brought card A back into view, the next layout anchored on A and scrolled
     * back, and so on: the main thread stayed in this loop for minutes (YuStall at Anchor emit, heap 146 → 435 MB,
     * Choreographer skipped 1,785 frames). The follower keeps the first card it lines up and gives up after
     * [MAX_ANCHOR_MOVES] moves, so a list that cannot settle is left where it is.
     */
    class AnchorFollow(private val left: List<Pair<String, Int>>) {
        private var key: String? = null
        private var moves = 0
        var done = false; private set

        /** Pixels to scroll for this layout, or null for none (no remembered card on screen, lined up, or given up). */
        fun next(now: List<Pair<String, Int>>): Int? {
            if (done) return null
            val k = key ?: left.firstOrNull { (c, _) -> now.any { it.first == c } }?.first
            key = k
            val want = left.firstOrNull { it.first == k }?.second
            val at = now.firstOrNull { it.first == k }?.second
            val shift = if (want == null || at == null) 0 else at - want
            if (shift != 0 && moves >= MAX_ANCHOR_MOVES) done = true
            val move = shift != 0 && !done
            if (move) moves++
            return shift.takeIf { move }
        }
    }
    const val MAX_ANCHOR_MOVES = 4

    /** A laid-out item: its key (any type: an item without a string key can still change size), offset and size (px). */
    data class Placed(val key: Any, val offset: Int, val size: Int)

    private fun placed(state: LazyListState): List<Placed> =
        state.layoutInfo.visibleItemsInfo.map { Placed(it.key, it.offset, it.size) }

    /**
     * Pure rule (r77): the list was scrolled between two layouts by someone other than the anchor. A scroll moves every
     * item still on screen by the same distance and changes no size; content that loads or collapses (what the anchor
     * is there for, r33 item 29) changes a size, or replaces every item (skeletons), and is not a scroll.
     */
    fun scrolledByOther(before: List<Placed>?, now: List<Placed>): Boolean {
        val was = before.orEmpty().associateBy { it.key }
        val both = now.mapNotNull { n -> was[n.key]?.let { it to n } }
        val moves = both.map { (b, n) -> n.offset - b.offset }.distinct()
        return both.isNotEmpty() && both.none { (b, n) -> b.size != n.size } && moves.size == 1 && moves[0] != 0
    }

    private fun onScreen(state: LazyListState): List<Pair<String, Int>> =
        state.layoutInfo.visibleItemsInfo.mapNotNull { i -> (i.key as? String)?.let { it to i.offset } }

    @Composable
    private fun Anchor(key: String, state: LazyListState, reused: Boolean) {
        DisposableEffect(key, state) {
            onDispose { synchronized(this@ScrollMemory) { seen[key] = onScreen(state) } }
        }
        if (!reused) return
        LaunchedEffect(key, state) {
            val left = synchronized(this@ScrollMemory) { seen[key] }.orEmpty()
            if (left.isEmpty()) return@LaunchedEffect
            // Watch the layouts of the first seconds back; stop as soon as the person drags the list.
            kotlinx.coroutines.coroutineScope {
                val watch = launch {
                    val follow = AnchorFollow(left)
                    var last: List<Placed>? = null
                    withTimeoutOrNull(ANCHOR_WATCH_MS) {
                        snapshotFlow { placed(state) }.collect { now ->
                            // r77: a scroll that isn't ours (a group chip, TalkBack or a test scrolling to an item, a TV
                            // D-pad bring-into-view) ends the watch, the way a drag does; following the old card then
                            // pulled the list back under the person's tap (PR #111 run 52039960719: Settings home
                            // returned to Providers after scrolling to the top, so the tap meant for Privacy opened
                            // Title pages).
                            if (scrolledByOther(last, now)) throw kotlinx.coroutines.CancellationException("moved by someone else")
                            val shift = follow.next(now.mapNotNull { p -> (p.key as? String)?.let { it to p.offset } })
                            if (shift != null) { state.scrollBy(shift.toFloat()); last = placed(state) }
                            else if (follow.done) throw kotlinx.coroutines.CancellationException("anchor gave up")
                            else last = now
                        }
                    }
                }
                val drag = launch { state.interactionSource.interactions.first { it is androidx.compose.foundation.interaction.DragInteraction.Start }; watch.cancel() }
                watch.join(); drag.cancel()
            }
        }
    }
    private const val ANCHOR_WATCH_MS = 3_000L

    /** Keeps a fresh list at the top while sections arrive above its first item ([pushedFromTop]), until the first drag. */
    @Composable
    private fun StayOnTop(key: String, state: LazyListState) {
        LaunchedEffect(key, state) {
            kotlinx.coroutines.coroutineScope {
                val watch = launch {
                    var was: Triple<Int, Int, Any?>? = null
                    // Index and key both come from the same layout pass: scrollToItem() moves firstVisibleItemIndex a
                    // frame before the layout, and mixing the two looked like "pushed down" on every programmatic jump.
                    snapshotFlow {
                        // r52 Q9: visibleItemsInfo can start with an item that already ended above the top (it sits in
                        // the spacing / content padding: run 49023897139 had tg_chats@-715+683 before cw_head@0), so
                        // the first item that still reaches the top edge is the one on screen.
                        val items = state.layoutInfo.visibleItemsInfo
                        val first = items.getOrNull(firstOnScreen(items.map { it.offset + it.size }))
                        val atTop = state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset == 0
                        Triple(first?.index ?: -1, if (atTop) 0 else 1, first?.key)
                    }
                        .collect { now ->
                            if (pushedFromTop(was, now.first, now.third)) {
                                runCatching { state.scrollToItem(0) }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
                                was = Triple(0, 0, state.layoutInfo.visibleItemsInfo.firstOrNull()?.key)
                            } else was = now.takeIf { it.first == 0 && it.second == 0 }
                        }
                }
                state.interactionSource.interactions.first { it is androidx.compose.foundation.interaction.DragInteraction.Start }
                watch.cancel()
            }
        }
    }

    /**
     * r33 item 29: the list states themselves, kept while their page is away (a title, a stream, the player).
     * A fresh state built from an index lands on the wrong card when a section above the spot arrives a moment
     * later (Continue, Coming up, YouTube rows load asynchronously): the index stays, the cards move. The same
     * state object keeps the key of its first visible card, so the list follows that card and the page comes
     * back exactly as it was, in the first frame. One page at a time uses a state; few are kept.
     */
    private class Kept(val state: Any, var at: Long, var users: Int)
    private const val MAX_KEPT = 8
    private val kept = object : LinkedHashMap<String, Kept>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Kept>?) = size > MAX_KEPT && eldest?.value?.users == 0
    }

    /** Pure rule: a kept state is reused when nobody holds it and it is recent. */
    fun reusable(users: Int, at: Long, now: Long): Boolean = users == 0 && now - at <= TTL_MS

    @Synchronized private fun <T : Any> take(key: String, type: Class<T>, now: Long = System.currentTimeMillis()): T? {
        val k = kept[key] ?: return null
        if (!reusable(k.users, k.at, now) || !type.isInstance(k.state)) return null
        return type.cast(k.state)
    }

    /**
     * r52 LEAK-SCROLL-1 (device-check 49004671702, LeakDetectionDeviceTest): a kept LazyListState keeps its last
     * layout (LazyListState.remeasurement -> LayoutNode -> modifiers -> lambdas holding MainActivity), so a state
     * kept across the activity being destroyed pinned the old activity (LeakCanary: ScrollMemory.kept ->
     * Kept.state -> LazyListState.remeasurement -> ... -> MainActivity, Leaking: YES). The states are dropped when
     * the activity goes; the positions ([spots], [seen]) stay, so a page still comes back to its card.
     */
    @Synchronized fun onHostDestroyed() { kept.clear() }

    @Synchronized internal fun keptCount(): Int = kept.size

    @androidx.annotation.VisibleForTesting
    @Synchronized internal fun hold(key: String, state: Any) {
        val k = kept[key]
        if (k != null && k.state === state) k.users++ else if (k == null || k.users == 0) kept[key] = Kept(state, System.currentTimeMillis(), 1)
    }

    @Synchronized private fun release(key: String, state: Any) {
        val k = kept[key] ?: return
        if (k.state === state) { k.users = (k.users - 1).coerceAtLeast(0); k.at = System.currentTimeMillis() }
    }

    @Composable
    private fun Keep(key: String, state: Any) {
        DisposableEffect(key, state) {
            hold(key, state)
            onDispose { release(key, state) }
        }
    }

    /** A [LazyListState] that comes back to where [key] was left. */
    @Composable
    fun list(key: String): LazyListState {
        val reuse = remember(key) { take(key, LazyListState::class.java) }
        val saved = remember(key) { if (reuse != null) null else get(key) }
        val state = remember(key) { reuse ?: LazyListState(saved?.index ?: 0, saved?.offset ?: 0) }
        Keep(key, state)
        Anchor(key, state, reuse != null)
        if (reuse == null && saved == null) StayOnTop(key, state)
        if (dev.asfakul.yumeiro.BuildConfig.DEBUG) Trace(key, state, reuse != null)
        Track(key, saved, { state.layoutInfo.totalItemsCount }, { state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset },
            { state.isScrollInProgress }, { i, o -> state.scrollToItem(i, o) })
        return state
    }

    /** Debug builds: where a kept list was left and where it comes back (device tests read it from logcat). */
    @Composable
    private fun Trace(key: String, state: LazyListState, reused: Boolean) {
        fun at(): String = "first=${state.firstVisibleItemIndex}/${state.firstVisibleItemScrollOffset} " +
            "total=${state.layoutInfo.totalItemsCount} items=" +
            state.layoutInfo.visibleItemsInfo.joinToString(" ") { "${it.index}:${it.key.toString().take(48)}@${it.offset}+${it.size}" }
        DisposableEffect(key, state) {
            if (reused) android.util.Log.d("YuScrollMem", "back $key ${at()}")
            onDispose { android.util.Log.d("YuScrollMem", "left $key ${at()}") }
        }
        if (reused) LaunchedEffect(key, state) {
            for (ms in listOf(100L, 400L, 1_000L, 2_500L)) { kotlinx.coroutines.delay(ms); android.util.Log.d("YuScrollMem", "back+$ms $key ${at()}") }
        }
    }

    /** A [LazyGridState] that comes back to where [key] was left. */
    @Composable
    fun grid(key: String): LazyGridState {
        val reuse = remember(key) { take(key, LazyGridState::class.java) }
        val saved = remember(key) { if (reuse != null) null else get(key) }
        val state = remember(key) { reuse ?: LazyGridState(saved?.index ?: 0, saved?.offset ?: 0) }
        Keep(key, state)
        Track(key, saved, { state.layoutInfo.totalItemsCount }, { state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset },
            { state.isScrollInProgress }, { i, o -> state.scrollToItem(i, o) })
        return state
    }

    /** A [androidx.compose.foundation.ScrollState] (plain scrolling pages) that comes back to where [key] was left. */
    @Composable
    fun scroll(key: String): androidx.compose.foundation.ScrollState {
        val saved = remember(key) { get(key) }
        val state = remember(key) { androidx.compose.foundation.ScrollState(0) }
        Track(key, saved, { if (state.maxValue == Int.MAX_VALUE) 0 else state.maxValue + 1 }, { state.value to 0 },
            { state.isScrollInProgress }, { i, _ -> state.scrollTo(i) })
        return state
    }

    @Composable
    private fun Track(
        key: String,
        saved: Spot?,
        count: () -> Int,
        position: () -> Pair<Int, Int>,
        scrolling: () -> Boolean,
        scrollTo: suspend (Int, Int) -> Unit,
    ) {
        val restored = remember(key) { booleanArrayOf(saved == null) }
        LaunchedEffect(key) {
            if (saved != null && !restored[0]) {
                // Wait until the rows are back (they load asynchronously), unless the user scrolls first.
                val touched = withTimeoutOrNull(RESTORE_WAIT_MS) {
                    snapshotFlow { if (scrolling()) 2 else if (count() > saved.index) 1 else 0 }.first { it > 0 }
                } ?: 2
                // R15: once the user has scrolled (or the rows never came back) the saved spot is
                // dropped for good. A late restore used to yank a live scroll back to the old spot
                // ("scrolling suddenly stops"), e.g. when the rows arrived between two flings.
                // Jump on the next frame, never inside the measure pass that delivered the rows:
                // a list inside a pager / nav host is subcomposed during measure, and an immediate
                // scrollToItem there threw "performMeasureAndLayout called during measure layout".
                if (touched == 1) repeat(2) { attempt ->
                    androidx.compose.runtime.withFrameNanos { }
                    if (scrolling() || count() <= saved.index || position().first == saved.index) return@repeat
                    val ok = runCatching { scrollTo(saved.index, saved.offset) }
                        .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
                        .isSuccess
                    if (ok || attempt == 1) return@repeat
                }
                restored[0] = true
            }
            snapshotFlow { position() }.collect { (i, o) -> if (restored[0]) put(key, i, o) }
        }
        DisposableEffect(key) {
            onDispose { if (restored[0]) position().let { (i, o) -> put(key, i, o) } }
        }
    }
}
