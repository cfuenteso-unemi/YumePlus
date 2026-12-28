/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext

/**
 * r70 item 7 (22-Dec list, "tab switches"): the tabs of a title page (Episodes · Overview · Cast · More like
 * this … on video, manga and novel pages) are rows of one LazyColumn, so they could not use [TabSwap]
 * (an AnimatedContent cannot span lazy items) and the new tab's rows cut in on the same frame as the tap.
 *
 * [tabItems] wraps the rows a tab adds: rows that first compose within [WINDOW_MS] of a tab change glide
 * in from the side of the tapped tab and fade, with exactly the motion of [PageMotion.sharedX] (the in-page
 * tabs elsewhere), so every tab in the app moves alike. Rows composed later (scrolling) just appear.
 * Draw phase only (one graphics layer while it runs); off with reduced motion and on low-RAM devices.
 */
object TabItemsMotion {
    const val WINDOW_MS = 400L
    const val SLIDE_DIV = 5

    /** Pure, unit-tested: does a row first composed at [now] play the entrance for a switch at [switchedAt]? */
    fun play(switchedAt: Long, now: Long, reduced: Boolean, lowRam: Boolean): Boolean =
        !reduced && !lowRam && switchedAt != Long.MIN_VALUE && now - switchedAt in 0..WINDOW_MS

    /** Pure, unit-tested: +1 = the new tab is to the right (rows come from the right), -1 = to the left. */
    fun direction(from: Int, to: Int): Int = if (to >= from) 1 else -1

    /** Rows that played the entrance in this process (device test hook). */
    @Volatile var played = 0
}

/** The last tab change of one page. [update] is called while composing, before the rows of the new tab. */
class TabSwitch {
    var index = Int.MIN_VALUE
        private set
    var at = Long.MIN_VALUE
        private set
    var dir = 1
        private set

    fun update(newIndex: Int, now: Long) {
        if (newIndex == index) return
        if (index != Int.MIN_VALUE) {
            dir = TabItemsMotion.direction(index, newIndex)
            at = now
            // The cards of the new tab must not run their own first-time rise on top of this.
            Entrance.quiet(TabItemsMotion.WINDOW_MS, now)
        }
        index = newIndex
    }
}

/** Remembers the tab changes of a page; [index] is the selected tab's position in the tab row. */
@Composable
fun rememberTabSwitch(index: Int): TabSwitch {
    val s = remember { TabSwitch() }
    s.update(index, android.os.SystemClock.uptimeMillis())
    return s
}

/** Adds [block]'s rows through a scope that gives each row the tab entrance. See [TabItemsMotion]. */
fun LazyListScope.tabItems(switch: TabSwitch, block: LazyListScope.() -> Unit) {
    TabItemScope(this, switch).block()
}

private class TabItemScope(private val base: LazyListScope, private val motion: TabSwitch) : LazyListScope {
    override fun item(key: Any?, contentType: Any?, content: @Composable LazyItemScope.() -> Unit) {
        val m = motion
        base.item(key, contentType) { val scope = this; TabItemIn(m) { scope.content() } }
    }

    override fun items(
        count: Int,
        key: ((index: Int) -> Any)?,
        contentType: (index: Int) -> Any?,
        itemContent: @Composable LazyItemScope.(index: Int) -> Unit,
    ) {
        val m = motion
        base.items(count, key, contentType) { i -> val scope = this; TabItemIn(m) { scope.itemContent(i) } }
    }

    override fun stickyHeader(key: Any?, contentType: Any?, content: @Composable LazyItemScope.(Int) -> Unit) {
        val m = motion
        base.stickyHeader(key, contentType) { i -> val scope = this; TabItemIn(m) { scope.content(i) } }
    }
}

/**
 * A Column, as a lazy row stacks several root children vertically itself, so a row that emits more than
 * one node keeps its layout.
 */
@Composable
private fun TabItemIn(switch: TabSwitch, content: @Composable ColumnScope.() -> Unit) {
    val reduced = reducedMotion()
    val context = LocalContext.current
    val play = remember { TabItemsMotion.play(switch.at, android.os.SystemClock.uptimeMillis(), reduced, Entrance.lowRam(context)) }
    if (!play) { Column(content = content); return }
    val dir = remember { switch.dir }
    val t = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        TabItemsMotion.played++
        t.animateTo(1f, tween(PageMotion.TAB_ENTER_MS, easing = YuMotion.Emphasized))
    }
    Column(
        Modifier.graphicsLayer {
            val v = t.value
            // The fade starts 60 ms in and runs 240 ms, as in PageMotion.sharedX.
            alpha = ((v * PageMotion.TAB_ENTER_MS - FADE_DELAY_MS) / (PageMotion.TAB_ENTER_MS - FADE_DELAY_MS)).coerceIn(0f, 1f)
            translationX = (1f - v) * dir * size.width / TabItemsMotion.SLIDE_DIV
        },
        content = content,
    )
}

private const val FADE_DELAY_MS = 60f
