/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.player

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * 22-Dec item 10: how much of the playing video is already loaded, as a share of its length, for the light bar on
 * the seek bar. A downloaded file is all there; a stream shows what the player has really loaded (its buffered
 * position), which grows while it loads, also when paused.
 */
object SeekBuffer {
    private val _fraction = MutableStateFlow(0f)
    val fraction: StateFlow<Float> = _fraction

    /** Changes smaller than this are not sent (the bar would not move a pixel, but the seek bar would redraw). */
    private const val STEP = 0.002f

    fun fraction(bufferedMs: Long, durationMs: Long, local: Boolean): Float = when {
        durationMs <= 0L -> 0f
        local -> 1f
        else -> (bufferedMs.toFloat() / durationMs).coerceIn(0f, 1f)
    }

    fun set(value: Float) {
        val v = value.coerceIn(0f, 1f)
        if (v == 0f || v == 1f || kotlin.math.abs(v - _fraction.value) >= STEP) _fraction.value = v
    }

    fun clear() { _fraction.value = 0f }
}
