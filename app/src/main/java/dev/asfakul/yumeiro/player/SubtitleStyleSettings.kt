/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.player

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import androidx.core.view.doOnLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import androidx.media3.ui.SubtitleView
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * How subtitles look (text size, colour, outline / box, bold, height above the bottom).
 *
 * The default follows Android's own caption settings (Settings → Accessibility → Captions), which is
 * exactly how the player looked before this existed. Picking any option switches to Yumeiro's style.
 * ASS / SSA files drawn by libass keep their own styling, except the font (22-Dec item 18): the chosen font applies
 * to every subtitle, loaded, embedded or downloaded, on both engines.
 */
data class SubtitleStyle(
    /** Use Android's caption settings (the previous behaviour). */
    val followSystem: Boolean = true,
    /** Text size multiplier: 0.4 – 2.0. */
    val size: Float = 1f,
    val color: TextColor = TextColor.WHITE,
    val edge: Edge = Edge.OUTLINE,
    val bold: Boolean = false,
    /** Extra height above the bottom edge, as a fraction of the picture (0 – 0.30). */
    val lift: Float = 0f,
    /** Keep colours / positions / sizes that come inside SRT / VTT / TTML files. */
    val keepFileStyling: Boolean = true,
    /** 22-Dec item 18: [SubtitleFonts] id: a built-in family or an added font file. */
    val font: String = SubtitleFonts.DEFAULT,
) {
    /** r60: bottom padding at rest: Media3's 8 % gap for the system style, the bottom edge for the user's own. */
    val restingPadding: Float
        @androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class]) get() = if (followSystem) SubtitleView.DEFAULT_BOTTOM_PADDING_FRACTION else SubtitleStyleSettings.BOTTOM_EDGE_PADDING

    enum class TextColor(val label: String, val argb: Int) {
        WHITE("White", Color.WHITE),
        YELLOW("Yellow", 0xFFFFE14D.toInt()),
        CYAN("Cyan", 0xFF7DE8FF.toInt()),
        GREEN("Green", 0xFF8CF29A.toInt()),
        PINK("Pink", 0xFFFFA8D6.toInt()),
    }
    enum class Edge(val label: String) { OUTLINE("Outline"), SHADOW("Shadow"), BOX("Box"), NONE("None") }

    companion object {
        // r72 item 49: down to 40 % (StreamLah #32 asked below 60 %).
        val SIZES = listOf(0.4f, 0.5f, 0.6f, 0.75f, 1f, 1.25f, 1.5f, 2f)
        const val MIN_SIZE = 0.4f
        const val MAX_LIFT = 0.30f
    }
}

@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class]) // G12 X10-4: Media3 unstable API, pinned version
object SubtitleStyleSettings {
    private const val PREFS = "mt_subtitle_style"
    private val _style = MutableStateFlow(SubtitleStyle())
    val style: StateFlow<SubtitleStyle> = _style.asStateFlow()
    @Volatile private var loaded = false

    fun init(context: Context) {
        if (loaded) return
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _style.value = sanitize(
            SubtitleStyle(
                followSystem = p.getBoolean("system", true),
                size = p.getFloat("size", 1f),
                color = SubtitleStyle.TextColor.entries.firstOrNull { it.name == p.getString("color", null) } ?: SubtitleStyle.TextColor.WHITE,
                edge = SubtitleStyle.Edge.entries.firstOrNull { it.name == p.getString("edge", null) } ?: SubtitleStyle.Edge.OUTLINE,
                bold = p.getBoolean("bold", false),
                lift = p.getFloat("lift", 0f),
                keepFileStyling = p.getBoolean("keep_file", true),
                font = p.getString("font", null) ?: SubtitleFonts.DEFAULT,
            )
        )
        loaded = true
    }

    fun set(context: Context, value: SubtitleStyle) {
        val v = sanitize(value)
        _style.value = v
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("system", v.followSystem).putFloat("size", v.size).putString("color", v.color.name)
            .putString("edge", v.edge.name).putBoolean("bold", v.bold).putFloat("lift", v.lift)
            .putBoolean("keep_file", v.keepFileStyling).putString("font", v.font).apply()
    }

    /** Any change made in the style editor switches off "follow Android". */
    fun customise(context: Context, change: (SubtitleStyle) -> SubtitleStyle) =
        set(context, change(_style.value).copy(followSystem = false))

    fun reset(context: Context) = set(context, SubtitleStyle())

    /** Clamps values read from disk or the UI (corrupt prefs never break playback). */
    fun sanitize(s: SubtitleStyle): SubtitleStyle = s.copy(
        size = if (s.size.isFinite()) s.size.coerceIn(SubtitleStyle.MIN_SIZE, 2f) else 1f,
        lift = if (s.lift.isFinite()) s.lift.coerceIn(0f, SubtitleStyle.MAX_LIFT) else 0f,
    )

    fun captionStyle(s: SubtitleStyle, typeface: Typeface = if (s.bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT): CaptionStyleCompat {
        val bg = if (s.edge == SubtitleStyle.Edge.BOX) 0xB3000000.toInt() else Color.TRANSPARENT
        val edgeType = when (s.edge) {
            SubtitleStyle.Edge.OUTLINE -> CaptionStyleCompat.EDGE_TYPE_OUTLINE
            SubtitleStyle.Edge.SHADOW -> CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW
            SubtitleStyle.Edge.BOX, SubtitleStyle.Edge.NONE -> CaptionStyleCompat.EDGE_TYPE_NONE
        }
        return CaptionStyleCompat(s.color.argb, bg, Color.TRANSPARENT, edgeType, Color.BLACK, typeface)
    }

    /** Space kept between the captions and the top of the seek bar, as a fraction of the picture. */
    const val CONTROLS_GAP = 0.02f
    /** Captions never climb above the middle of the picture, even on a very short docked player. */
    const val MAX_BOTTOM_PADDING = 0.6f
    /**
     * r60 (owner: "Height from bottom 0 still shows above the bottom"): bottom padding of the captions at rest with the
     * user's own style, so height 0 is the bottom edge of the picture (just room for descenders). Before, Media3's 8 %
     * stayed under every height. The system style keeps Media3's gap; see [SubtitleStyle.restingPadding].
     */
    const val BOTTOM_EDGE_PADDING = 0.01f


    /**
     * Bottom padding of the captions (fraction of the subtitle view's height).
     *
     * [subtitleTopPx] / [subtitleHeightPx] place the subtitle view in window pixels; [obstructionTopPx]
     * is the window y of the top of the visible player controls (seek bar row), or null while they are
     * hidden. While the controls show, the captions are lifted just above them (YouTube does the same);
     * when they hide, the captions drop back to the user's height. Pure, so it is unit-tested.
     */
    fun bottomPaddingFraction(s: SubtitleStyle, subtitleTopPx: Int, subtitleHeightPx: Int, obstructionTopPx: Int?): Float {
        val base = s.restingPadding + if (s.followSystem) 0f else s.lift
        if (obstructionTopPx == null || subtitleHeightPx <= 0) return base
        val overlapPx = subtitleTopPx + subtitleHeightPx - obstructionTopPx
        if (overlapPx <= 0) return base
        val needed = overlapPx.toFloat() / subtitleHeightPx + CONTROLS_GAP
        return maxOf(base, needed).coerceAtMost(MAX_BOTTOM_PADDING)
    }

    /**
     * How far (px) the whole caption layer moves up while the controls show, so that no caption, wherever its cue
     * places it, is drawn over the seek bar or the action row: everything of the subtitle view below the controls'
     * top, plus the gap. Many streams' WebVTT cues carry their own line positions, which ignore the bottom padding,
     * so moving the layer is the only lift that holds for every cue. 0 while the controls are hidden. Pure.
     */
    fun controlsShiftPx(subtitleTopPx: Int, subtitleHeightPx: Int, obstructionTopPx: Int?): Int {
        if (obstructionTopPx == null || subtitleHeightPx <= 0) return 0
        val overlapPx = subtitleTopPx + subtitleHeightPx - obstructionTopPx
        if (overlapPx <= 0) return 0
        val gapPx = (subtitleHeightPx * CONTROLS_GAP).toInt()
        return minOf(overlapPx + gapPx, (subtitleHeightPx * MAX_BOTTOM_PADDING).toInt())
    }

    /**
     * r48 issue #94 ("The position of subtitle isn't work"): the user's height used to go into the bottom padding,
     * which cues carrying their own line position (most stream WebVTT, ASS/SSA) ignore, so the slider did nothing on
     * those streams. The height now moves the whole caption layer, like the controls lift: every cue follows it. While
     * the controls show, the layer sits at whichever is higher, the user's height or just above the controls. Pure.
     */
    fun layerShiftPx(s: SubtitleStyle, subtitleTopPx: Int, subtitleHeightPx: Int, obstructionTopPx: Int?): Int {
        if (subtitleHeightPx <= 0) return 0
        val user = if (s.followSystem) 0 else (subtitleHeightPx * s.lift.coerceIn(0f, SubtitleStyle.MAX_LIFT)).toInt()
        return maxOf(user, controlsShiftPx(subtitleTopPx, subtitleHeightPx, obstructionTopPx))
    }

    /**
     * Applies [s] to the player's subtitle view. Cheap; safe to call on every recomposition.
     * [obstructionTopPx]: window y of the top of the visible controls, null while they are hidden.
     */
    fun applyTo(view: PlayerView, s: SubtitleStyle, obstructionTopPx: Int? = null) {
        val sv = view.subtitleView ?: return
        // Not laid out yet (player just opened with the controls up): its size is 0 and the lift would be lost
        // until the controls change, leaving captions over the buttons. Apply once it has its real size.
        if ((obstructionTopPx != null || (!s.followSystem && s.lift > 0f)) && (!sv.isLaidOut || sv.height <= 0)) {
            sv.doOnLayout { if (it.height > 0) applyTo(view, s, obstructionTopPx) }
            return
        }
        val loc = IntArray(2).also { sv.getLocationInWindow(it) }
        // r48 #94: the user's height is a layer move (see layerShiftPx); r60: it starts from the bottom edge.
        val padding = s.restingPadding
        // loc[1] includes the current translation; measure from the layer's resting place.
        val shift = layerShiftPx(s, loc[1] - sv.translationY.toInt(), sv.height, obstructionTopPx)
        if (sv.getTag(dev.asfakul.yumeiro.R.id.subtitle_style_tag) != shift) {
            sv.setTag(dev.asfakul.yumeiro.R.id.subtitle_style_tag, shift)
            sv.animate().translationY(-shift.toFloat()).setDuration(160).start()
        }
        val key = s to padding
        if (view.getTag(dev.asfakul.yumeiro.R.id.subtitle_style_tag) == key) return
        view.setTag(dev.asfakul.yumeiro.R.id.subtitle_style_tag, key)
        if (s.followSystem) {
            sv.setUserDefaultStyle()
            sv.setUserDefaultTextSize()
            sv.setBottomPaddingFraction(padding)
            sv.setApplyEmbeddedStyles(true)
            sv.setApplyEmbeddedFontSizes(true)
            return
        }
        sv.setStyle(captionStyle(s, SubtitleFonts.typeface(view.context, s.font, s.bold)))
        sv.setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * s.size)
        sv.setBottomPaddingFraction(padding)
        sv.setApplyEmbeddedStyles(s.keepFileStyling)
        // Our size choice wins over sizes inside the file, so "Bigger" always means bigger.
        sv.setApplyEmbeddedFontSizes(false)
    }
}
