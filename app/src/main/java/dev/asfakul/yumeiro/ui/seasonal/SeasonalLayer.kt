/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.seasonal

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.TextStyle
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.Close
import dev.asfakul.yumeiro.ui.components.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import java.time.LocalDate

private const val GUARD_WINDOW = 90
private const val SLOW_FRAME_NS = 34_000_000L
private const val TOUCH_EVERY_MS = 140L

/**
 * Item 83 B / D: the Yumeiro winter scene, one layer drawn in a single Canvas pass: a soft frost at the top, an aurora
 * veil drifting in three colours, a fairy-light garland in the status bar strip, three depths of snow with turning ice
 * crystals, and a gust plus a spark burst where the user touches. The clock is read only in the draw block, so a frame
 * is a redraw (no recomposition, no layout); no pointer input here, so taps and scrolls go straight through. It moves
 * only while the screen is RESUMED and [animate] is on; otherwise it is drawn once as a still picture. If the mean
 * frame over [GUARD_WINDOW] frames is slower than ~30 fps, [onSlow] steps it down (still after three steps).
 */
@Composable
private fun WinterScene(count: Int, animate: Boolean, lights: Boolean, onSlow: () -> Unit) {
    val flakes = remember(count) { SnowField.make(count) }
    var nanos by remember { mutableLongStateOf(0L) }
    val gusts = remember { arrayOfNulls<Gust>(2) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    if (animate) {
        LaunchedEffect(count, lifecycle) {
            SnowTouch.pending = null
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { frameLoop({ nanos }, { nanos = it }, gusts, onSlow) }
        }
    }
    Box(
        Modifier.fillMaxSize().onGloballyPositioned { SnowTouch.sceneOrigin = it.positionInRoot() }.testTag("seasonal_frost")
            .drawWithCache {
                val brushes = WinterPaint.auroraBrushes(size.width)
                val paths = List(3) { Path() }
                val wire = Path()
                val topPx = statusTop.toPx()
                val line = GarlandLine(size.width, topPx * 0.25f + 2.dp.toPx(), topPx * 0.5f + 7.dp.toPx(), if (size.width > 1600f) 4 else 3)
                val bulbs = (size.width / 30.dp.toPx()).toInt().coerceIn(10, 28)
                val frostH = 200.dp.toPx().coerceAtMost(size.height)
                val frost = Brush.verticalGradient(listOf(FrostTint, Color.Transparent), 0f, frostH)
                onDrawBehind {
                    val sec = nanos / 1_000_000_000f
                    drawRect(frost, size = Size(size.width, frostH))
                    WinterPaint.aurora(this, sec, brushes, paths)
                    if (lights) WinterPaint.garland(this, sec, bulbs, line, wire)
                    if (flakes.isNotEmpty()) WinterPaint.snow(this, sec, flakes, gusts[0])
                    WinterPaint.sparks(this, sec, gusts[1])
                }
            },
    ) {
        if (animate && flakes.isNotEmpty()) Box(Modifier.fillMaxSize().testTag("snowfall"))
    }
}

/**
 * The scene clock: one tick per frame, touches turned into gusts, and the frame guard. An infinite-animation frame, so
 * UI tests (which pause endless animations) still reach idle on Home in December; on a phone it is every frame.
 */
private suspend fun frameLoop(get: () -> Long, set: (Long) -> Unit, gusts: Array<Gust?>, onSlow: () -> Unit) {
    var start = -1L
    var last = -1L
    var sum = 0L
    var n = 0
    while (true) {
        withInfiniteAnimationFrameNanos { now ->
            if (start < 0) start = now - get()
            if (last > 0) { sum += now - last; n++ }
            last = now
            set(now - start)
            SnowStats.frames++
            SnowTouch.pending?.let { at ->
                SnowTouch.pending = null
                val g = Gust(at, get() / 1_000_000_000f)
                gusts[0] = g
                if (SnowTouch.spark) { gusts[1] = g; SnowTouch.spark = false }
                SnowStats.gusts++
            }
        }
        if (n >= GUARD_WINDOW) {
            val avg = sum / n
            SnowStats.lastAvgFrameMs = avg / 1_000_000f
            if (avg > SLOW_FRAME_NS) { SnowStats.slowSteps++; onSlow() }
            sum = 0; n = 0
        }
    }
}

/**
 * Item 83 B (interactive snow): watches touches on Home in the Initial pass and never consumes them, so every tap,
 * scroll and long-press still reaches the page; a finger down blows the snow away and throws sparks, a moving finger
 * keeps blowing it.
 */
fun seasonalTouches(): Modifier = Modifier.pointerInput(Unit) {
    awaitPointerEventScope {
        var lastMs = 0L
        while (true) {
            val e = awaitPointerEvent(PointerEventPass.Initial)
            val c = e.changes.firstOrNull() ?: continue
            val down = c.pressed && !c.previousPressed
            if (down || (c.pressed && c.uptimeMillis - lastMs > TOUCH_EVERY_MS)) {
                lastMs = c.uptimeMillis
                if (down) SnowTouch.spark = true
                SnowTouch.hit(c.position)
            }
        }
    }
}

/** Battery saver on or off, live (item 83 D). */
@Composable
fun rememberPowerSave(): Boolean {
    val context = LocalContext.current
    var on by remember { mutableStateOf(powerSave(context)) }
    DisposableEffect(context) {
        val r = object : BroadcastReceiver() { override fun onReceive(c: Context?, i: Intent?) { on = powerSave(context) } }
        val ok = runCatching { context.registerReceiver(r, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)) }.isSuccess
        onDispose { if (ok) runCatching { context.unregisterReceiver(r) } }
    }
    return on
}

private fun powerSave(c: Context): Boolean =
    runCatching { (c.getSystemService(Context.POWER_SERVICE) as PowerManager).isPowerSaveMode }.getOrDefault(false)

/** Whether the winter theme is on today (Auto by date, or the user's On / Off). */
@Composable
fun rememberSeasonActive(): Boolean {
    val context = LocalContext.current
    remember(context) { SeasonalSettings.load(context); true }
    val mode by SeasonalSettings.mode.collectAsState()
    return SeasonRules.active(mode, platformToday())
}

/**
 * The snow for Home or the opening screen: the winter theme active, snow allowed here (not a TV, no Battery saver,
 * animations on, the user's Snowfall switch) and nothing covering the page ([paused]: a player or video is open).
 */
@Composable
fun SeasonalSnow(paused: Boolean, modifier: Modifier = Modifier, lights: Boolean = true) {
    val active = rememberSeasonActive()
    val snowOn by SeasonalSettings.snow.collectAsState()
    val env = SnowEnv(
        tv = dev.asfakul.yumeiro.Edition.isTv, lowEnd = dev.asfakul.yumeiro.DeviceClass.lowEnd, powerSave = rememberPowerSave(),
        reducedMotion = dev.asfakul.yumeiro.ui.components.reducedMotion(), snowOn = snowOn,
    )
    val context = LocalContext.current
    val slow by SeasonalSettings.slowSteps.collectAsState()
    if (!active) return
    val moving = !paused && snowOn && SeasonRules.animates(env, slow)
    Box(modifier) {
        WinterScene(count = if (paused) 0 else SeasonRules.flakes(env, slow), animate = moving, lights = lights, onSlow = {
            SeasonalSettings.noteSlow(context)
            android.util.Log.i("YuGate", "winter scene: slow frames (${SnowStats.lastAvgFrameMs} ms), step ${SeasonalSettings.slowSteps.value}")
        })
    }
}

private val FrostTint = Color(0xFFD8E8FF).copy(alpha = 0.10f)
private const val GREETING_SHOW_MS = 9_000L

/** Item 83 C: the seasonal greeting on Home, at most once a day; it never blocks a tap and closes by itself. */
@Composable
fun SeasonalGreetingHost(bottomInset: Dp, paused: Boolean) {
    val context = LocalContext.current
    val active = rememberSeasonActive()
    val messageOn by SeasonalSettings.message.collectAsState()
    val today = platformToday()
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(active, messageOn, paused) {
        if (paused) { visible = false; return@LaunchedEffect }
        if (!SeasonRules.showGreeting(messageOn, active, SeasonalSettings.lastGreetingDay(context), today.toEpochDay())) return@LaunchedEffect
        SeasonalSettings.markGreeted(context, today.toEpochDay())
        visible = true
        kotlinx.coroutines.delay(GREETING_SHOW_MS)
        visible = false
    }
    if (!visible || paused) return
    // A plain Box (no pointer input), so everything around the card stays tappable.
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(true, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.padding(bottom = bottomInset + 14.dp)) {
            SeasonalGreetingCard(SeasonRules.greeting(today), onClose = { visible = false })
        }
    }
}

fun greetingText(g: SeasonGreeting): String = when (g) {
    SeasonGreeting.CHRISTMAS -> tr(R.string.greet_christmas, "Merry Christmas from YumePlus")
    SeasonGreeting.NEW_YEAR -> tr(R.string.greet_new_year, "Happy New Year from YumePlus")
    SeasonGreeting.HOLIDAYS -> tr(R.string.greet_holidays, "Happy Holidays from YumePlus")
}

@Composable
fun SeasonalGreetingCard(g: SeasonGreeting, onClose: () -> Unit) {
    val p = dev.asfakul.yumeiro.ui.theme.LocalMtPalette.current
    val still = dev.asfakul.yumeiro.ui.components.reducedMotion()
    val spin = rememberInfiniteTransition(label = "greet")
    val turn = spin.animateFloat(0f, 360f, infiniteRepeatable(tween(9_000, easing = LinearEasing)), label = "turn")
    val flow = spin.animateFloat(0f, 1f, infiniteRepeatable(tween(3_600, easing = LinearEasing), RepeatMode.Reverse), label = "flow")
    var center by remember { mutableStateOf(Offset.Unspecified) }
    LaunchedEffect(center.isSpecified) { if (center.isSpecified) { kotlinx.coroutines.delay(350); SnowTouch.hitRoot(center) } }
    val shape = dev.asfakul.yumeiro.ui.theme.yuRound(18)
    Row(
        Modifier.widthIn(max = 420.dp).padding(horizontal = 16.dp)
            .onGloballyPositioned { val r = it.boundsInRoot(); center = r.center }
            .clip(shape)
            .background(dev.asfakul.yumeiro.ui.theme.LiquidGlass.fill(p, dev.asfakul.yumeiro.ui.theme.LiquidGlass.Level.CHROME))
            .drawWithCache {
                val stroke = 1.6.dp.toPx()
                val r = CornerRadius(18.dp.toPx())
                onDrawWithContent {
                    drawContent()
                    val shift = if (still) 0f else flow.value * size.width
                    val brush = Brush.linearGradient(WinterPaint.Lights, Offset(shift - size.width, 0f), Offset(shift + size.width, size.height), TileMode.Mirror)
                    drawRoundRect(brush, Offset(stroke / 2, stroke / 2), Size(size.width - stroke, size.height - stroke), r, style = Stroke(stroke))
                }
            }
            .clickable { if (center.isSpecified) SnowTouch.hitRoot(center) }
            .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp).testTag("seasonal_greeting"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.AcUnit, null, tint = Color(0xFF9CC7FF),
            modifier = Modifier.size(20.dp).graphicsLayer { rotationZ = if (still) 0f else turn.value })
        Text(greetingText(g), fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
            style = TextStyle(brush = Brush.linearGradient(listOf(p.textPrimary, Color(0xFF9CC7FF), Color(0xFFFF9BD2)))),
            modifier = Modifier.padding(horizontal = 10.dp).weight(1f, fill = false))
        IconButton(onClick = onClose, modifier = Modifier.testTag("seasonal_greeting_close")) {
            Icon(Icons.Filled.Close, tr(R.string.seasonal_close, "Close"), tint = p.textSecondary, modifier = Modifier.size(18.dp))
        }
    }
}
