/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.motion

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/**
 * 22-Dec item 73 J: the dev-build Perf mode. A small corner readout over every screen: frames drawn in the last second
 * (FPS), the jank detector's share of slow frames ([FluidMotion.jank]) and memory (Java heap in use and the process
 * PSS). Debug builds only, off by default, not saved (a dev tool must never stay on by accident). Nothing runs while
 * it is off: the frame loop and the memory sampler live inside the composable that only exists when it is on.
 */
object PerfMode {
    private val _on = MutableStateFlow(false)
    val on: StateFlow<Boolean> = _on.asStateFlow()

    /** Release builds ignore it. */
    fun set(on: Boolean) { _on.value = on && dev.asfakul.yumeiro.BuildConfig.DEBUG }

    /** Pure: the overlay's text, so a unit test pins the format. */
    fun line(fps: Int, jankPercent: Float, heapMb: Long, pssMb: Long): String =
        "$fps fps · slow ${"%.1f".format(java.util.Locale.ROOT, jankPercent)}% · heap $heapMb MB · PSS $pssMb MB"
}

@Composable
fun PerfOverlay() {
    val on by PerfMode.on.collectAsState()
    if (!on) return
    var fps by remember { mutableIntStateOf(0) }
    var heap by remember { mutableStateOf(0L) }
    var pss by remember { mutableStateOf(0L) }
    val jank by FluidMotion.jank.collectAsState()
    LaunchedEffect(Unit) {
        var frames = 0; var start = 0L
        while (isActive) {
            withFrameNanos { t ->
                if (start == 0L) start = t
                frames++
                if (t - start >= 1_000_000_000L) { fps = frames; frames = 0; start = t }
            }
        }
    }
    LaunchedEffect(Unit) {
        while (isActive) {
            val (h, p) = withContext(Dispatchers.Default) {
                val r = Runtime.getRuntime()
                ((r.totalMemory() - r.freeMemory()) shr 20) to (android.os.Debug.getPss() shr 10)
            }
            heap = h; pss = p
            delay(2_000)
        }
    }
    Box(Modifier.fillMaxSize().statusBarsPadding(), contentAlignment = Alignment.TopEnd) {
        Text(
            PerfMode.line(fps, jank.percent, heap, pss),
            color = Color.White, fontSize = 11.sp,
            modifier = Modifier.padding(4.dp).background(Color(0xB3000000)).padding(horizontal = 6.dp, vertical = 2.dp).testTag("perf_overlay"),
        )
    }
}
