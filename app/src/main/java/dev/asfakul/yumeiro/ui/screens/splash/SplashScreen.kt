/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.splash

import androidx.compose.ui.res.stringResource
import dev.asfakul.yumeiro.R
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.asfakul.yumeiro.ui.theme.LocalMtPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * SPLASH-2 (owner list 31) + F4 + B17 (Beta): Yumeiro's opening, "the moon rises over a dreaming sky".
 *
 * - One clock (0..1 over [SplashTiming.ANIM_MS]) drives everything, and it is read only in draw and
 *   graphicsLayer blocks: no recomposition per frame, so the splash keeps 60 fps while Home composes below.
 * - A twilight wash rises from the bottom (r31c S: no stars or veils any more, see [SplashSky]), the mark
 *   rises a little while its glow breathes, and the wordmark, tagline and by-line rise in one after another.
 * - Android 7–11 (no system splash icon): the crescent is drawn in by a sweep of moonlight first.
 *   Android 12+: the system splash has just shown the whole mark at 288 dp on the page colour, so the
 *   in-app splash starts from that exact picture (no jump, no flash) and the triangle "presses play".
 * - B17 (r27): the logo's two parts move differently: the crescent turns on an orbit, the triangle presses and
 *   pushes along its play axis. The splash ends with its own leave (mark drifts forward and dissolves), so the
 *   logo is gone before Home takes over.
 * - B17: at least 1.5 s on screen ([SplashTiming.hold] + the exit), a tap skips it, and with Remove
 *   animations / reduced motion nothing moves: the still mark and wordmark show, then fade.
 * - B1/B17: it is the only place the big mark is drawn; after its exit it leaves the tree, and it plays once
 *   per process ([SplashGate]), so no logo is left behind or shown again.
 */
object SplashTiming {
    /**
     * The arrival. r31c S (item 10, minimal): a point of light traces the crescent and the moon fills in behind it,
     * the play button glides in and presses once (tools/splash/render_splash.py); the sky and the words share the clock.
     */
    const val ANIM_MS = 2000
    /**
     * B17: the leave, still inside the splash: the mark drifts toward the viewer and dissolves (crescent keeps
     * turning, triangle pushes on), words sink. The logo is gone before the splash hands over, so a slow first
     * frame of Home can never freeze a logo on screen (device run 46078131306: logo still there after it left).
     */
    const val LEAVE_MS = 400
    /** A tap skips to a shorter leave. */
    const val SKIP_LEAVE_MS = 200
    /** B17: time from the start of the motion until the splash hands over (≥ 1.5 s, owner rule). */
    const val HOLD_MS = 2400L
    const val HOLD_PRESS_MS = 2400L
    const val HOLD_REDUCED_MS = 1500L
    /** After the hand-over only the plain page colour is left; it fades into Home. */
    const val EXIT_MS = 180
    const val EXIT_REDUCED_MS = 200
    /**
     * B17: before the motion starts the splash waits (still, on its first frame, which matches the
     * system splash) until Home's first heavy composition is done and the main thread draws calmly:
     * [CALM_FRAMES] frames in a row each under [CALM_GAP_MS], or [SETTLE_MAX_MS] at most.
     * Otherwise start-up work froze the 1.5 s motion (2 frames drawn of 90 on an emulator).
     */
    const val CALM_FRAMES = 3
    const val CALM_GAP_MS = 25L
    const val SETTLE_MAX_MS = 1200L
    /** Pure → unit-tested: true once the last [CALM_FRAMES] frame gaps (ns) are all calm. */
    fun calm(gapsNs: List<Long>): Boolean =
        gapsNs.size >= CALM_FRAMES && gapsNs.takeLast(CALM_FRAMES).all { it < CALM_GAP_MS * 1_000_000L }
    /** Android 12+ starts from the system splash's full mark. */
    fun startsFromSystemMark(sdk: Int = android.os.Build.VERSION.SDK_INT): Boolean = sdk >= 31
    fun hold(reduced: Boolean, sdk: Int = android.os.Build.VERSION.SDK_INT): Long =
        if (reduced) HOLD_REDUCED_MS else if (startsFromSystemMark(sdk)) HOLD_PRESS_MS else HOLD_MS
    /** Total time on screen, exit included. */
    fun onScreen(reduced: Boolean, sdk: Int = android.os.Build.VERSION.SDK_INT): Long =
        hold(reduced, sdk) + if (reduced) EXIT_REDUCED_MS else EXIT_MS
}

/** B17: what every layer shows at clock [t] 0..1 (pure, so it is unit-tested without a screen). */
object SplashMotion {
    data class Frame(
        val mark: dev.asfakul.yumeiro.ui.components.YuMarkFrame,
        /** Upward drift of the mark, in dp. */
        val markRiseDp: Float,
        val wash: Float,
        val title: Float,
        val tagline: Float,
        val byline: Float,
        /** Star and wash strength left (1 = all; 0 = gone, the leave). */
        val sky: Float = 1f,
        /** Extra scale of the mark (the leave drifts it toward the viewer). */
        val markScale: Float = 1f,
    )

    private fun ease(t: Float) = dev.asfakul.yumeiro.ui.components.YuMarkGeometry.ease(t)
    private fun phase(t: Float, a: Float, b: Float) = dev.asfakul.yumeiro.ui.components.YuMarkGeometry.phase(t, a, b)
    private fun bell(t: Float) = dev.asfakul.yumeiro.ui.components.YuMarkGeometry.bell(t)

    const val RISE_DP = 8f
    val Still = Frame(dev.asfakul.yumeiro.ui.components.YuMarkFrame.Full, 0f, 0.6f, 1f, 1f, 1f)

    fun at(t: Float, fromSystem: Boolean): Frame {
        val base = if (fromSystem) dev.asfakul.yumeiro.ui.components.YuMarkFrame.press(phase(t, 0.08f, 0.5f))
        else dev.asfakul.yumeiro.ui.components.YuMarkFrame.drawIn(phase(t, 0f, 0.6f))
        // After the first bloom the glow keeps breathing once, softly, until the splash leaves.
        val breath = 0.45f * bell(phase(t, 0.45f, 1f))
        return Frame(
            mark = base.copy(glow = maxOf(base.glow, breath)),
            markRiseDp = RISE_DP * ease(t),
            wash = 0.6f * ease(phase(t, 0f, 0.7f)),
            // r31 K v2: the words come in once the play button has formed (the clip's act 3, from 0.74).
            title = ease(phase(t, 0.74f, 0.9f)),
            tagline = ease(phase(t, 0.8f, 0.95f)),
            byline = ease(phase(t, 0.84f, 1f)),
        )
    }

    /**
     * B17: the leave at [p] 0..1, applied on the settled frame: the crescent keeps turning on its orbit, the
     * triangle pushes forward, the mark grows toward the viewer and dissolves (fully gone by 70 %), words sink.
     */
    fun leave(settled: Frame, p: Float): Frame {
        if (p <= 0f) return settled
        val e = ease(p)
        val fade = 1f - ease(phase(p, 0f, 0.7f))
        return settled.copy(
            mark = settled.mark.copy(
                moonTurn = settled.mark.moonTurn + 26f * e,
                playDx = settled.mark.playDx + 14f * e,
                glow = settled.mark.glow * fade,
                alpha = fade,
            ),
            markScale = 1f + 0.32f * e,
            title = settled.title * fade, tagline = settled.tagline * fade, byline = settled.byline * fade,
            sky = fade,
        )
    }
}

/** r33 K: the name's letter cascade and its moonlight sweep on the arrival clock (pure, unit-tested). */
object SplashWords {
    const val FROM = 0.72f
    const val STEP = 0.026f
    const val EACH = 0.12f
    const val SHEEN_FROM = 0.9f
    const val SHEEN_TO = 1f
    fun letter(t: Float, index: Int, count: Int): Float {
        val a = FROM + STEP * index.coerceIn(0, maxOf(0, count - 1))
        return dev.asfakul.yumeiro.ui.components.YuMarkGeometry.ease(dev.asfakul.yumeiro.ui.components.YuMarkGeometry.phase(t, a, a + EACH))
    }
    fun sheen(t: Float): Float = dev.asfakul.yumeiro.ui.components.YuMarkGeometry.phase(t, SHEEN_FROM, SHEEN_TO)
}

/**
 * B1 (Beta): the in-app splash plays once per process. Reopening the app while it is still in
 * memory (back-exit then launcher, recents, a new activity) used to replay the whole splash about
 * two seconds after the system splash had already gone, so the logo appeared again after the splash.
 */
/** B17 test probe: how often [SplashScreen] composed (it must not recompose per animation frame). */
object SplashProbe {
    @Volatile var compositions = 0
    /** System.nanoTime() when the splash started, asked to leave, and left the tree (0 = not yet). */
    @Volatile var shownAtNs = 0L
    @Volatile var finishedAtNs = 0L
    @Volatile var disposedAtNs = 0L
    /** When the motion started (after the main thread calmed down, see [SplashTiming.calm]). */
    @Volatile var motionAtNs = 0L
    /** When the leave started (the mark starts to dissolve). */
    @Volatile var leaveAtNs = 0L
    /** Frames the splash drew with a new motion value (arrival or leave): proof the motion ran, not a still. */
    @Volatile var movingFrames = 0
    /** r28 item 10: frames the opening clip delivered to its view (0 = the clip did not play). */
    @Volatile var videoFrames = 0
    @Volatile internal var lastDrawn = -1f
    /** r33 K: drawn frames with the moonlight halo up (> 0.3), with an echo ripple travelling, and with the halo blooming. */
    @Volatile var haloFrames = 0
    @Volatile var echoFrames = 0
    @Volatile var bloomFrames = 0
    /** r33 K: the arrival clock when the first echo frame was drawn (-1 = none). */
    @Volatile var echoAt = -1f
    /** Test failure text: where the opening is (ms since it showed, -1 = not yet). */
    fun dump(): String {
        fun ms(t: Long) = if (t == 0L || shownAtNs == 0L) -1L else (t - shownAtNs) / 1_000_000L
        return "shown=${shownAtNs != 0L} motion=${ms(motionAtNs)} leave=${ms(leaveAtNs)} finished=${ms(finishedAtNs)} " +
            "disposed=${ms(disposedAtNs)} moving=$movingFrames video=$videoFrames compositions=$compositions halo=$haloFrames echo=$echoFrames bloom=$bloomFrames"
    }
    fun reset() { shownAtNs = 0L; finishedAtNs = 0L; disposedAtNs = 0L; motionAtNs = 0L; leaveAtNs = 0L; movingFrames = 0; videoFrames = 0; lastDrawn = -1f; haloFrames = 0; echoFrames = 0; bloomFrames = 0; echoAt = -1f }
}

/**
 * R28 item 37: the opening above "Who's watching?" (several profiles or a locked one). It plays once per process
 * ([SplashGate]) before the gate, with the same leave as the opening over Home; [onFinished] composes the gate under
 * the fading page.
 */
@Composable
fun GateSplash(show: Boolean, onFinished: () -> Unit) {
    val still = dev.asfakul.yumeiro.ui.components.reducedMotion()
    androidx.compose.animation.AnimatedVisibility(
        visible = show,
        enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(0)),
        exit = if (still) androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(SplashTiming.EXIT_REDUCED_MS))
        else androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(SplashTiming.EXIT_MS, easing = androidx.compose.animation.core.FastOutLinearInEasing)),
        label = "gate_splash",
    ) {
        SplashScreen(onSplashFinished = { SplashGate.markPlayed(); onFinished() })
    }
}

object SplashGate {
    @Volatile private var played = false
    /** r73 item 53: and only while Settings › Look & feel › Opening animation is on ([StartupAnimation]). */
    fun shouldShow(wanted: Boolean): Boolean = wanted && !played && StartupAnimation.on.value
    fun markPlayed() { played = true }
    fun resetForTest() { played = false }
}

/**
 * r28 item 10: the opening is a short video now (res/raw/yumeiro_splash.mp4, rendered by tools/splash/render_splash.py
 * from the logo's own geometry), on one fixed night sky in every theme. r34 K (v3, "a dream's drop"): one drop of light
 * falls where the play button will be, its ripples paint the crescent, one ripple runs back in and the play button
 * condenses there, a sheen runs along the rim, and it rests on the exact still mark. Timing and hand-over unchanged.
 *
 * - The clip plays through the platform MediaPlayer into a TextureView: the decode is the phone's video hardware, off
 *   the main thread, and nothing new is loaded (no ExoPlayer at start-up). It has no sound track, so it never asks
 *   for audio focus or interrupts music.
 * - r31 K v2: the clip tells the story from the dark (its frame 0 is the empty sky, and the Android 12+ system splash
 *   shows only the sky colour, no icon), so nothing is drawn under it; the still mark is the fallback.
 * - The words are app text (translated) in fixed colours over the clip, fading in with it and out with its leave.
 * - Hand-over rules are unchanged (B17): at least 1.5 s, a tap skips through a short leave, the logo is gone before
 *   Home takes over, once per process. Reduced motion / Remove animations: no video, the still mark, then a fade.
 * - If the clip cannot play (no decoder, error, timeout), the still mark stays for the normal time and fades out.
 */
object SplashLook {
    /**
     * r31 K: Yumeiro's night sky, full screen on phones and TV, the same in every theme. [Sky] is the flat base (and the
     * Android 12+ system splash colour), so the first frame continues the system splash; the dusk rises
     * over it. The clip carries only the mark on black and is lighten-blended onto the sky, so its square never shows.
     * v2 (owner, 2 Dec 2026): darker, on Tsuki Night's own background (Color.kt Dark.background 0E0E11); the veils
     * are only a hint of colour.
     */
    val Sky = Color(0xFF0E0E11)
    val Indigo = Color(0xFF12111A)
    val Plum = Color(0xFF18131A)
    val Kana = Color(0xFFF0B455)
    val Title = Color(0xFFF4F1EA)
    val Tagline = Color(0xFFB9B4AA)
    val Byline = Color(0xFF8A857C)
    /** The clip's square and the mark inside it (the 288 dp system splash icon). */
    const val VIEW_DP = 360
    const val MARK_DP = 288
    /**
     * r31c S (item 10, minimal): the low amber glow on the horizon is the only light on the dusk; v2's two drifting
     * aurora veils and its 18 stars are gone, so nothing moves but the logo.
     */
    const val KANA_A = 0.07f
    /** Halfway through the arrival a playing clip has delivered at least this many frames, or the still mark takes over. */
    const val MIN_CLIP_FRAMES_HALFWAY = 20
    const val LAG_FADE_MS = 300
    /** Pure, unit-tested: the clip is too far behind halfway through the arrival. */
    fun clipLagging(framesHalfway: Int): Boolean = framesHalfway < MIN_CLIP_FRAMES_HALFWAY
    /** The clip lasts ANIM_MS + LEAVE_MS; a clip that has not finished this long after it started is given up. */
    const val VIDEO_SLACK_MS = 1200L
}

@Composable
fun SplashScreen(
    onSplashFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val reduced = dev.asfakul.yumeiro.ui.components.reducedMotion() ||
        remember { dev.asfakul.yumeiro.ui.components.isReducedMotion(context) }
    // The words' clock (0..1 over ANIM_MS) and their leave; read only in graphicsLayer blocks.
    val clock = remember { Animatable(if (reduced) 1f else 0f) }
    val leaving = remember { Animatable(0f) }
    val opening = stringResource(R.string.splash_opening)
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val video = remember { SplashVideo() }
    // Draw-phase state: the still mark. r31 K v2: the story starts from the dark (the system splash shows no icon), so
    // with the clip nothing is drawn before its first frame; the still mark is only for Remove animations and for a
    // clip that cannot play.
    val stillMark = remember { androidx.compose.runtime.mutableFloatStateOf(if (reduced) 1f else 0f) }

    val finish = androidx.compose.runtime.rememberUpdatedState {
        if (SplashProbe.finishedAtNs == 0L) SplashProbe.finishedAtNs = System.nanoTime()
        onSplashFinished()
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { SplashProbe.disposedAtNs = System.nanoTime(); video.release() }
    }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        withFrameNanos { }
        SplashProbe.shownAtNs = System.nanoTime()
        if (reduced) {
            SplashProbe.motionAtNs = System.nanoTime()
            delay(SplashTiming.hold(true))
            finish.value(); return@LaunchedEffect
        }
        // B17: start once start-up work calms down (the clip would otherwise run while frames are not drawn).
        val gaps = ArrayList<Long>()
        var last = withFrameNanos { it }
        val until = last + SplashTiming.SETTLE_MAX_MS * 1_000_000L
        while (!SplashTiming.calm(gaps) && last < until) {
            val t = withFrameNanos { it }
            gaps += t - last; last = t
        }
        // The clip's surface exists from the first drawn frame (two frames plus the calm frames above), so there is
        // no extra wait here: without a surface the still mark carries the opening on its own and the hold stays
        // 1.7 s (an extra surface wait pushed the hand-over past it, CI 46194660911).
        val playing = video.start(context)
        SplashProbe.motionAtNs = System.nanoTime()
        if (!playing) stillMark.floatValue = 1f
        else {
            // The clip's first frame is the empty dark; a clip that fails here falls back to the still mark.
            kotlinx.coroutines.withTimeoutOrNull(800) { video.firstFrame.await() }
            if (video.failed) stillMark.floatValue = 1f
        }
        // r31 K v2: halfway through the story the clip must be on its way (about 60 frames by now on a real screen).
        // A starved decoder (CI software GPU: 2-5 frames, run 46828437946; slow low-RAM phones) would leave the dark
        // sky with no logo, so the clip gives way to the still mark, which forms the logo instead.
        clock.runOnFrames(SplashTiming.ANIM_MS / 2, to = 0.5f)
        val lagged = playing && !video.failed && SplashLook.clipLagging(video.frames)
        if (lagged) {
            android.util.Log.i("YuSplash", "clip lagging (${video.frames} frames halfway): still mark instead")
            // Hidden at once, not faded: a TextureView under alpha loses its "lighten" blend, so its dark frame
            // would show as a darker square over the sky while it faded (TV run 46830142903, shot 17).
            video.hide()
            scope.launch { stillMark.fadeTo(1f, SplashLook.LAG_FADE_MS) }
        }
        clock.runOnFrames(SplashTiming.ANIM_MS / 2)
        SplashProbe.leaveAtNs = System.nanoTime()
        if (video.failed) stillMark.floatValue = 1f
        leaving.runOnFrames(SplashTiming.LEAVE_MS)
        // The clip ends on an empty sky; wait for its last frame so the hand-over never cuts the leave short.
        if (playing && !video.failed && !lagged) kotlinx.coroutines.withTimeoutOrNull(SplashLook.VIDEO_SLACK_MS) { video.done.await() }
        // A slow decoder (low-RAM phones) can still be showing the mark here: the clip's surface fades out itself, so
        // the logo is gone before Home takes over (B17), whatever frame the clip reached.
        // Only a clip that is really playing needs it; without one the still mark has already dissolved with the leave.
        if (playing && !video.failed && !video.done.isCompleted) video.fadeOut(SplashTiming.SKIP_LEAVE_MS)
        video.hide()
        withFrameNanos { }
        finish.value()
    }
    androidx.compose.runtime.SideEffect { SplashProbe.compositions++ }
    fun words() = if (reduced) SplashMotion.Still else SplashMotion.leave(SplashMotion.at(clock.value, true), leaving.value)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(SplashLook.Sky)
            .drawBehind {
                val v = clock.value + leaving.value
                if (v != SplashProbe.lastDrawn) { if (SplashProbe.lastDrawn >= 0f) SplashProbe.movingFrames++; SplashProbe.lastDrawn = v }
                val sky = if (reduced) SplashSky.Still else SplashSky.at(clock.value, leaving.value)
                if (sky.halo > 0.3f) SplashProbe.haloFrames++
                if (sky.echo > 0f) { if (SplashProbe.echoFrames == 0) SplashProbe.echoAt = clock.value; SplashProbe.echoFrames++ }
                if (sky.bloom > 0f) SplashProbe.bloomFrames++
                drawSky(sky)
            }
            // A tap skips the rest, but still through a short leave, so the logo never stays behind.
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                if (reduced) finish.value()
                else scope.launch {
                    clock.snapTo(1f)
                    video.stop(); stillMark.floatValue = 1f
                    leaving.runOnFrames(SplashTiming.SKIP_LEAVE_MS)
                    withFrameNanos { }
                    finish.value()
                }
            }
            .semantics { contentDescription = opening }
            .testTag("splash_screen_root"),
        contentAlignment = Alignment.Center,
    ) {
        // The still mark: shown before the clip's first frame, with Remove animations, and if the clip fails. It
        // dissolves with the leave like the clip's mark does.
        dev.asfakul.yumeiro.ui.components.YuMark(
            Modifier
                .size(SplashLook.MARK_DP.dp)
                .graphicsLayer { alpha = stillMark.floatValue * (if (reduced) 1f else 1f - leaving.value) }
                .testTag("splash_logo_icon"),
            glowColor = SplashLook.Kana,
        ) { dev.asfakul.yumeiro.ui.components.YuMarkFrame.Full }
        if (!reduced) androidx.compose.ui.viewinterop.AndroidView(
            factory = { c -> video.view(c) },
            modifier = Modifier.size(SplashLook.VIEW_DP.dp).testTag("splash_video"),
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.offset(y = 112.dp).testTag("splash_wordmark"),
        ) {
            Text(
                stringResource(R.string.text_2), color = SplashLook.Kana, fontSize = 13.sp, letterSpacing = 4.sp, fontWeight = FontWeight.Medium,
                // r33 K: the kana opens out to its tracking as it rises (a breath, not a fade).
                modifier = Modifier.graphicsLayer { val v = words().title; alpha = v; translationY = (1f - v) * 14.dp.toPx(); scaleX = 1.3f - 0.3f * v },
            )
            // r33 K: the name arrives letter by letter (each rises and turns upright a beat after the one before), then
            // one sweep of moonlight runs across it. Draw phase only: the letters compose once.
            val name = stringResource(R.string.app_name)
            androidx.compose.foundation.layout.Row(
                Modifier.graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        val sw = if (reduced) 0f else SplashWords.sheen(clock.value)
                        if (sw > 0f && sw < 1f) {
                            val x = -size.width * 0.4f + size.width * 1.8f * sw
                            drawRect(
                                Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.75f), Color.Transparent),
                                    start = Offset(x - size.width * 0.25f, 0f), end = Offset(x + size.width * 0.25f, size.height)),
                                blendMode = androidx.compose.ui.graphics.BlendMode.SrcAtop,
                            )
                        }
                    }
                    .testTag("splash_name"),
            ) {
                name.forEachIndexed { i, ch ->
                    Text(
                        ch.toString(), color = SplashLook.Title, fontSize = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp,
                        modifier = Modifier.graphicsLayer {
                            val all = words().title
                            val v = if (reduced) all else SplashWords.letter(clock.value, i, name.length) * (if (leaving.value > 0f) all else 1f)
                            alpha = v; translationY = (1f - v) * 18.dp.toPx(); rotationZ = (1f - v) * -8f
                            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)
                        },
                    )
                }
            }
            Text(
                stringResource(R.string.music_video_streams), color = SplashLook.Tagline, fontSize = 13.sp,
                modifier = Modifier.padding(top = 2.dp).graphicsLayer { val v = words().tagline; alpha = v; translationY = (1f - v) * 10.dp.toPx() },
            )
        }
        Text(
            text = stringResource(R.string.by_asfakul_siam),
            color = SplashLook.Byline,
            fontSize = 11.sp,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 24.dp)
                .graphicsLayer { alpha = words().byline },
        )
        // 22-Dec item 83 B: in the winter season, a soft frost and light snow over the opening sky (none with
        // animations off, Battery saver, on a TV or with Snowfall off). The mark, words and timing are unchanged.
        if (!reduced) dev.asfakul.yumeiro.ui.seasonal.SeasonalSnow(paused = false)
    }
}

/**
 * The opening clip: MediaPlayer into a non-opaque TextureView (transparent until the first frame, so the still mark
 * under it shows). Every call is on the main thread; [release] is safe to repeat.
 */
internal class SplashVideo {
    val firstFrame = kotlinx.coroutines.CompletableDeferred<Unit>()
    val done = kotlinx.coroutines.CompletableDeferred<Unit>()
    @Volatile var failed = false; private set
    /** Frames the clip has delivered to its view so far. */
    @Volatile var frames = 0; private set
    private var player: android.media.MediaPlayer? = null
    private var surface: android.view.Surface? = null
    private var texture: android.view.TextureView? = null
    private var wantStart = false
    private var released = false

    fun view(c: android.content.Context): android.view.View = android.view.TextureView(c).also { tv ->
        texture = tv
        tv.isOpaque = false
        // r31 K: the clip is the mark on black; "lighten" keeps the brighter of clip and sky, so black shows the sky and
        // the mark keeps its exact colours.
        tv.setLayerPaint(android.graphics.Paint().apply { xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.LIGHTEN) })
        tv.surfaceTextureListener = object : android.view.TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(st: android.graphics.SurfaceTexture, w: Int, h: Int) {
                surface = android.view.Surface(st)
            }
            override fun onSurfaceTextureSizeChanged(st: android.graphics.SurfaceTexture, w: Int, h: Int) {}
            override fun onSurfaceTextureDestroyed(st: android.graphics.SurfaceTexture): Boolean { release(); return true }
            override fun onSurfaceTextureUpdated(st: android.graphics.SurfaceTexture) {
                SplashProbe.videoFrames++; frames++
                if (!firstFrame.isCompleted) firstFrame.complete(Unit)
            }
        }
    }

    val hasSurface: Boolean get() = surface != null

    /** Starts the clip. False when it cannot play (no surface yet, no decoder, released): the still mark is used. */
    fun start(c: android.content.Context): Boolean {
        if (released || surface == null) { texture?.alpha = 0f; return false }
        wantStart = true
        open(c)
        return !failed
    }

    private fun open(c: android.content.Context) {
        if (player != null || released) return
        runCatching {
            val afd = c.resources.openRawResourceFd(R.raw.yumeiro_splash) ?: error("no clip")
            val mp = android.media.MediaPlayer()
            player = mp
            afd.use { mp.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
            mp.setSurface(surface)
            mp.setVolume(0f, 0f)
            mp.setOnPreparedListener { if (!released) it.start() }
            mp.setOnCompletionListener { done.complete(Unit) }
            mp.setOnErrorListener { _, what, extra ->
                android.util.Log.w("YuSplash", "clip error $what/$extra: still mark instead")
                fail(); true
            }
            mp.prepareAsync()
        }.onFailure { android.util.Log.w("YuSplash", "clip unavailable: ${it.javaClass.simpleName}"); fail() }
    }

    private fun fail() {
        failed = true
        texture?.alpha = 0f
        firstFrame.complete(Unit); done.complete(Unit)
    }

    fun stop() { runCatching { player?.pause() }; texture?.alpha = 0f; done.complete(Unit) }

    /** The clip's surface goes from its alpha to clear over [ms] of frame time (the clip keeps decoding). */
    suspend fun fadeOut(ms: Int) {
        val tv = texture ?: return
        val from = tv.alpha
        val start = withFrameNanos { it }
        while (true) {
            val t = withFrameNanos { it }
            val f = ((t - start) / 1_000_000.0 / ms).coerceIn(0.0, 1.0).toFloat()
            tv.alpha = from * (1f - f)
            if (f >= 1f) break
        }
    }

    /** Nothing of the clip stays on screen after this (its last frame included), until the view is gone. */
    fun hide() { texture?.alpha = 0f }

    fun release() {
        if (released) return
        released = true
        runCatching { player?.release() }
        player = null
        runCatching { surface?.release() }
        surface = null
        firstFrame.complete(Unit); done.complete(Unit)
    }
}

/** Runs this value from where it is to [to] over [ms] of frame time (vsync timestamps), one step per frame. */
private suspend fun Animatable<Float, *>.runOnFrames(ms: Int, to: Float = 1f) {
    val from = value
    val start = withFrameNanos { it }
    while (true) {
        val t = withFrameNanos { it }
        val f = ((t - start) / 1_000_000.0 / ms).coerceIn(0.0, 1.0).toFloat()
        snapTo(from + (to - from) * f)
        if (f >= 1f) break
    }
}

/** Moves this draw-phase value to [to] over [ms] of frame time. */
private suspend fun androidx.compose.runtime.MutableFloatState.fadeTo(to: Float, ms: Int) {
    val from = floatValue
    val start = withFrameNanos { it }
    while (true) {
        val t = withFrameNanos { it }
        val f = ((t - start) / 1_000_000.0 / ms).coerceIn(0.0, 1.0).toFloat()
        floatValue = from + (to - from) * f
        if (f >= 1f) break
    }
}

/**
 * r31 K: the full-screen sky at a moment of the opening (pure, unit-tested). [dusk] is the dusk gradient's strength.
 * At the very start only the flat base shows: the same picture as the system splash. r31c S: a still sky (no drift, no
 * stars), only the dusk rising once under the logo.
 */
object SplashSky {
    /**
     * r33 K: [halo] the moonlight behind the mark (0..1), [echo] the two dream ripples sent out when the play button
     * presses (0..1 travel, 0 = none), [bloom] the halo opening up as the mark leaves (0..1). All of it stays around the
     * mark (inside [ECHO_MAX_DP]), so the sky itself stays calm (r31c: no stars, no veils).
     */
    data class Frame(val dusk: Float, val halo: Float = 0f, val echo: Float = 0f, val bloom: Float = 0f)

    val Still = Frame(dusk = 1f, halo = 0.7f)
    const val HALO_DP = 240f
    const val ECHO_MIN_DP = 96f
    const val ECHO_MAX_DP = 184f
    /**
     * r34 K (clip v3, a dream's drop): the play button condenses at 0.66-0.82, so the sky's two ripples leave the mark
     * as it forms (they continue the clip's own ripples onto the full screen).
     */
    const val ECHO_FROM = 0.7f
    const val ECHO_TO = 0.98f

    private fun ease(t: Float) = dev.asfakul.yumeiro.ui.components.YuMarkGeometry.ease(t)
    private fun phase(t: Float, a: Float, b: Float) = dev.asfakul.yumeiro.ui.components.YuMarkGeometry.phase(t, a, b)

    fun at(t: Float, leave: Float): Frame {
        // The light holds while it blooms, then dissolves over the rest of the leave.
        val gone = 1f - ease(phase(leave, 0.45f, 1f))
        return Frame(
            dusk = ease(phase(t, 0f, 0.75f)),
            halo = (ease(phase(t, 0.18f, 0.62f)) * (0.82f + 0.18f * dev.asfakul.yumeiro.ui.components.YuMarkGeometry.bell(phase(t, 0.62f, 1f)))) * gone,
            echo = phase(t, ECHO_FROM, ECHO_TO).let { if (it <= 0f || it >= 1f) 0f else it },
            bloom = ease(phase(leave, 0f, 0.6f)) * gone,
        )
    }
}

/** r31 K: draws [f] full screen (draw phase only: no recomposition per frame). Works for portrait and landscape. */
internal fun DrawScope.drawSky(f: SplashSky.Frame) {
    if (f.dusk <= 0f) return
    val w = size.width; val h = size.height; val big = maxOf(w, h)
    drawRect(Brush.verticalGradient(0f to SplashLook.Sky, 0.55f to SplashLook.Indigo, 1f to SplashLook.Plum), alpha = f.dusk)
    // One low amber glow on the horizon (the mark's amber): the only light on the sky.
    val hz = Offset(w * 0.5f, h * 1.02f)
    drawCircle(Brush.radialGradient(listOf(SplashLook.Kana.copy(alpha = SplashLook.KANA_A), Color.Transparent), hz, big * 0.55f), big * 0.55f, hz, alpha = f.dusk)
    val c = Offset(w * 0.5f, h * 0.5f)
    // r33 K: moonlight behind the mark; it opens up (bloom) as the mark drifts toward the viewer and dissolves.
    if (f.halo > 0f) {
        val r = SplashSky.HALO_DP.dp.toPx() * (1f + 0.35f * f.bloom)
        drawCircle(Brush.radialGradient(0f to SplashLook.Kana.copy(alpha = 0.2f), 0.6f to SplashLook.Kana.copy(alpha = 0.08f), 1f to Color.Transparent, center = c, radius = r), r, c, alpha = f.halo)
    }
    // r33 K: two soft ripples leave the mark when the play button presses (a dream's echo), one after the other.
    if (f.echo > 0f) for (k in 0..1) {
        val p = ((f.echo - k * 0.22f) / 0.78f).coerceIn(0f, 1f)
        if (p <= 0f || p >= 1f) continue
        val e = 1f - (1f - p) * (1f - p)
        val r = (SplashSky.ECHO_MIN_DP + (SplashSky.ECHO_MAX_DP - SplashSky.ECHO_MIN_DP) * e).dp.toPx()
        val band = 14.dp.toPx()
        val a = 0.22f * (1f - p) * (if (k == 0) 1f else 0.7f)
        drawCircle(
            Brush.radialGradient(
                0f to Color.Transparent, ((r - band) / (r + band)).coerceIn(0f, 1f) to Color.Transparent,
                (r / (r + band)) to SplashLook.Kana.copy(alpha = a), 1f to Color.Transparent,
                center = c, radius = r + band,
            ),
            r + band, c,
        )
    }
}
