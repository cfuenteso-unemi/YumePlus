/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.seasonal

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.cos
import kotlin.math.sin

/** A touch the scene is answering: where (scene pixels) and when (scene seconds). */
class Gust(val at: Offset, val seconds: Float)

/**
 * Item 83 B: how the Yumeiro winter scene is painted, all in one Canvas pass with no per-frame allocation except the
 * reused [Path]s. Aurora veil (three soft colour ribbons drifting across the top), a fairy-light garland in the status
 * bar strip, three depths of snow with turning ice crystals, and a spark burst where the user touches.
 */
object WinterPaint {
    val Lights = listOf(
        Color(0xFFFF5A6E), Color(0xFFFFD166), Color(0xFF5EF0B0), Color(0xFF6EC8FF), Color(0xFFFF9BD2), Color(0xFFB78CFF),
    )
    private val AuroraA = listOf(Color(0x0000E5C3), Color(0xFF00E5C3), Color(0xFF6E8BFF), Color(0x006E8BFF))
    private val AuroraB = listOf(Color(0x00B78CFF), Color(0xFFB78CFF), Color(0xFFFF7EC8), Color(0x00FF7EC8))
    private val AuroraC = listOf(Color(0x005EF0B0), Color(0xFF5EF0B0), Color(0xFF00B8FF), Color(0x0000B8FF))
    private val Wire = Color(0xFF1F3B33)
    private const val AURORA_POINTS = 20
    private const val AURORA_ALPHA = 0.20f

    /** The three aurora brushes for a canvas [width] (made once per size by the caller's draw cache). */
    fun auroraBrushes(width: Float): List<Brush> = listOf(AuroraA, AuroraB, AuroraC).map { Brush.horizontalGradient(it, 0f, width) }

    /** Three ribbons, each a band between two drifting sine edges, fading out on both sides. */
    fun aurora(scope: DrawScope, seconds: Float, brushes: List<Brush>, paths: List<Path>) = with(scope) {
        val w = size.width
        val h = size.height
        brushes.forEachIndexed { b, brush ->
            val path = paths[b]
            path.reset()
            val base = h * (0.05f + 0.045f * b)
            val amp = h * (0.03f + 0.01f * b)
            val thick = h * (0.07f - 0.012f * b)
            val speed = 0.22f + 0.07f * b
            for (k in 0..AURORA_POINTS) {
                val fx = k / AURORA_POINTS.toFloat()
                val y = base + amp * sin(fx * 5.6f + seconds * speed + b * 1.9f)
                if (k == 0) path.moveTo(0f, y) else path.lineTo(fx * w, y)
            }
            for (k in AURORA_POINTS downTo 0) {
                val fx = k / AURORA_POINTS.toFloat()
                val y = base + amp * sin(fx * 5.6f + seconds * speed + b * 1.9f) + thick * (0.6f + 0.4f * sin(fx * 3.1f - seconds * speed * 1.3f + b))
                path.lineTo(fx * w, y)
            }
            path.close()
            drawPath(path, brush, alpha = AURORA_ALPHA - 0.03f * b)
        }
    }

    /** The garland: a thin wire through [n] bulbs, each glowing in its own colour and twinkling. */
    fun garland(scope: DrawScope, seconds: Float, n: Int, g: GarlandLine, wire: Path) = with(scope) {
        wire.reset()
        val steps = n * 3
        for (k in 0..steps) {
            val t = k / steps.toFloat()
            val p = SnowField.swag(t, g)
            if (k == 0) wire.moveTo(p.x, p.y) else wire.lineTo(p.x, p.y)
        }
        drawPath(wire, Wire.copy(alpha = 0.55f), style = Stroke(width = density))
        for (i in 0 until n) {
            val p = SnowField.bulb(i, n, g)
            val c = Lights[i % Lights.size]
            val glow = SnowField.twinkle(i, seconds)
            drawCircle(c.copy(alpha = 0.16f * glow), radius = 9f * density, center = p)
            drawCircle(c.copy(alpha = 0.32f * glow), radius = 5f * density, center = p)
            drawCircle(c.copy(alpha = 0.55f + 0.45f * glow), radius = 2.6f * density, center = p)
            drawCircle(Color.White.copy(alpha = 0.7f * glow), radius = 1f * density, center = p - Offset(0.7f * density, 0.7f * density))
        }
    }

    /** The snow, far to near, each flake pushed by the latest touch [gust]. */
    fun snow(scope: DrawScope, seconds: Float, flakes: List<Flake>, gust: Gust?) = with(scope) {
        val w = size.width
        val h = size.height
        val reach = 120f * density
        val push = 46f * density
        flakes.forEach { f ->
            val p = SnowField.at(f, seconds)
            var c = Offset(p.x * w, p.y * h)
            if (gust != null && f.layer != FlakeLayer.FAR) {
                c += SnowField.gust(c, gust.at, seconds - gust.seconds, reach, push)
            }
            if (f.layer == FlakeLayer.NEAR) crystal(this, c, f.radius * density, seconds * f.motion.spin + f.motion.phase, f.alpha)
            else drawCircle(Color.White.copy(alpha = f.alpha), radius = f.radius * density, center = c)
        }
    }

    /** A six-armed ice crystal with a pair of side branches on every arm. */
    fun crystal(scope: DrawScope, c: Offset, r: Float, angle: Float, alpha: Float) = with(scope) {
        val col = Color(0xFFEAF4FF).copy(alpha = alpha)
        val sw = 1.1f * density
        for (a in 0 until 6) {
            val th = angle + a * 1.0471976f
            val dx = cos(th)
            val dy = sin(th)
            val tip = Offset(c.x + dx * r, c.y + dy * r)
            drawLine(col, c, tip, sw, StrokeCap.Round)
            val m = Offset(c.x + dx * r * 0.58f, c.y + dy * r * 0.58f)
            val br = r * 0.32f
            drawLine(col, m, Offset(m.x + cos(th + 0.75f) * br, m.y + sin(th + 0.75f) * br), sw, StrokeCap.Round)
            drawLine(col, m, Offset(m.x + cos(th - 0.75f) * br, m.y + sin(th - 0.75f) * br), sw, StrokeCap.Round)
        }
        drawCircle(col, radius = sw * 1.2f, center = c)
    }

    /** A burst of coloured sparks flying out of a touch and fading. */
    fun sparks(scope: DrawScope, seconds: Float, gust: Gust?) = with(scope) {
        if (gust == null) return@with
        val age = seconds - gust.seconds
        if (age >= SnowField.SPARK_SECONDS) return@with
        val reach = 54f * density
        for (i in 0 until SnowField.SPARKS) {
            val (d, a) = SnowField.spark(i, age)
            if (a <= 0f) continue
            val th = i * (6.2831855f / SnowField.SPARKS) + 0.3f
            val p = Offset(gust.at.x + cos(th) * d * reach, gust.at.y + sin(th) * d * reach)
            val col = Lights[i % Lights.size]
            drawCircle(col.copy(alpha = 0.35f * a), radius = 4.5f * density * a + density, center = p)
            drawCircle(Color.White.copy(alpha = a), radius = 1.4f * density, center = p)
        }
    }
}
