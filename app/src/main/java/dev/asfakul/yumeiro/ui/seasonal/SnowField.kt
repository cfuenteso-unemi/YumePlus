/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.seasonal

import androidx.compose.ui.geometry.Offset
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

/** The three depths of the winter scene: far dust, mid flakes, near six-armed ice crystals (item 83 B / D). */
enum class FlakeLayer { FAR, MID, NEAR }

/** Item 83 D: one flake, position values 0..1 of the screen (pure, seeded, so every launch looks the same). */
class Flake(
    val x: Float,
    val y: Float,
    val speed: Float,
    val look: FlakeLook,
    val motion: FlakeMotion,
    val layer: FlakeLayer = FlakeLayer.MID,
) {
    val radius: Float get() = look.radius
    val alpha: Float get() = look.alpha
}

/** A flake's size (dp) and opacity. */
class FlakeLook(val radius: Float, val alpha: Float)

/** How a flake drifts: side-to-side [sway] (0..1 of the width), its [phase], and how fast a crystal turns ([spin]). */
class FlakeMotion(val sway: Float, val phase: Float, val spin: Float = 0f)

/** The garland wire: [swags] scallops hanging [sag] pixels below [top], over [width] pixels. */
data class GarlandLine(val width: Float, val top: Float, val sag: Float, val swags: Int)

/** Pure maths of the winter scene; everything here is unit-tested (R83SeasonalTest). */
object SnowField {
    private const val SEED = 2512L
    private const val NEAR_EVERY = 9
    private const val FAR_EVERY = 2
    const val GUST_SECONDS = 1.1f
    const val SPARK_SECONDS = 0.8f
    const val SPARKS = 12

    /** [count] flakes: one in [NEAR_EVERY] a near crystal, one in [FAR_EVERY] far dust, the rest mid flakes. */
    fun make(count: Int, seed: Long = SEED): List<Flake> {
        val r = java.util.Random(seed)
        return List(count.coerceIn(0, SeasonRules.FLAKES_PHONE)) { i ->
            val layer = when {
                i % NEAR_EVERY == NEAR_EVERY - 1 -> FlakeLayer.NEAR
                i % FAR_EVERY == 0 -> FlakeLayer.FAR
                else -> FlakeLayer.MID
            }
            val depth = when (layer) { FlakeLayer.FAR -> 0.55f; FlakeLayer.MID -> 1f; FlakeLayer.NEAR -> 1.45f }
            Flake(
                x = r.nextFloat(), y = r.nextFloat(), speed = (0.03f + r.nextFloat() * 0.04f) * depth,
                look = FlakeLook(radius = when (layer) {
                    FlakeLayer.FAR -> 0.9f + r.nextFloat() * 0.8f
                    FlakeLayer.MID -> 1.6f + r.nextFloat() * 1.6f
                    FlakeLayer.NEAR -> 5.5f + r.nextFloat() * 3.5f
                }, alpha = when (layer) { FlakeLayer.FAR -> 0.25f; FlakeLayer.MID -> 0.5f; FlakeLayer.NEAR -> 0.7f } + r.nextFloat() * 0.2f),
                motion = FlakeMotion(
                    sway = (0.006f + r.nextFloat() * 0.014f) * depth, phase = r.nextFloat() * TAU,
                    spin = if (layer == FlakeLayer.NEAR) (r.nextFloat() - 0.5f) * 1.2f else 0f,
                ),
                layer = layer,
            )
        }
    }

    /** Pure: where [f] is at [seconds], as 0..1 of the width / height (wraps from the bottom back to the top). */
    fun at(f: Flake, seconds: Float): Offset {
        val y = (f.y + f.speed * seconds) % 1.08f - 0.04f
        val x = f.x + sin(seconds * 0.6f + f.motion.phase) * f.motion.sway
        return Offset(x, y)
    }

    /**
     * Pure: how far a [touch] [age] seconds ago blows a [flake] (pixels): straight away
     * from the finger, strongest at the finger, nothing past [radius] or after [GUST_SECONDS].
     */
    fun gust(flake: Offset, touch: Offset, age: Float, radius: Float, push: Float): Offset {
        val dx = flake.x - touch.x
        val dy = flake.y - touch.y
        val d = sqrt(dx * dx + dy * dy)
        val live = age >= 0f && age < GUST_SECONDS && d < radius && d >= 0.5f
        if (!live) return Offset.Zero
        val near = 1f - d / radius
        val fade = 1f - age / GUST_SECONDS
        val k = near * near * fade * push / d
        return Offset(dx * k, dy * k)
    }

    /** Pure: spark [i] of a touch burst [age] seconds old: (distance 0..1 of the burst radius, alpha 0..1). */
    fun spark(i: Int, age: Float): Pair<Float, Float> {
        if (age < 0f || age >= SPARK_SECONDS) return 0f to 0f
        val t = age / SPARK_SECONDS
        val eased = 1f - (1f - t) * (1f - t)
        val wobble = 0.85f + 0.15f * ((i * 7) % 5) / 4f
        return eased * wobble to (1f - t)
    }

    /**
     * Pure: bulb [i] of [n] on the fairy-light garland [g] across the top edge.
     */
    fun bulb(i: Int, n: Int, g: GarlandLine): Offset = swag((i + 0.5f) / n.coerceAtLeast(1), g)

    /** Pure: the point [t] (0..1 across) of the garland wire. */
    fun swag(t: Float, g: GarlandLine): Offset = Offset(t * g.width, g.top + g.sag * abs(sin(PI.toFloat() * g.swags * t)))

    /** Pure: 0.35..1 brightness of bulb [i] at [seconds]; each bulb twinkles at its own pace. */
    fun twinkle(i: Int, seconds: Float): Float = 0.675f + 0.325f * sin(seconds * (1.3f + (i % 4) * 0.45f) + i * 1.7f)

    private const val TAU = 6.2831855f
}

/** Frame guard numbers (device test proof): frames drawn and how often the guard stepped the scene down. */
object SnowStats {
    @Volatile var frames: Long = 0
    @Volatile var slowSteps: Int = 0
    @Volatile var lastAvgFrameMs: Float = 0f
    @Volatile var gusts: Int = 0
    fun reset() { frames = 0; slowSteps = 0; lastAvgFrameMs = 0f; gusts = 0 }
}

/**
 * The last touch on Home (item 83 B, interactive snow). Written by [seasonalTouches] (which only watches, never consumes,
 * so every tap and scroll still reaches the page) and taken by the scene's frame loop, which starts a gust there.
 */
object SnowTouch {
    @Volatile var pending: Offset? = null
    @Volatile var sceneOrigin: Offset = Offset.Zero
    @Volatile var spark: Boolean = false
    fun hit(local: Offset) { pending = local }
    fun hitRoot(root: Offset) { spark = true; pending = root - sceneOrigin }
}
