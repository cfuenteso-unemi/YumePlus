/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.ui.screens.video

import android.content.pm.ActivityInfo

/**
 * BUG-5 TV-5: which screen orientation the video player asks for, and when it is pinned full screen.
 *
 * Phones keep the old behaviour: the normal (watch-page) layout in portrait, full screen in
 * landscape (or immersive portrait for a vertical video). Tablets keep their orientation.
 *
 * TV layout (Yumeiro TV, or Layout = TV): the player never asks for an orientation and is always
 * full screen. Before, a TV went down the phone branch because "phone" meant smallestScreenWidthDp
 * < 600 and a 1080p TV is 540 dp: the player requested USER_PORTRAIT, the TV turned the whole
 * activity into a 608 × 1080 portrait box and showed the phone watch page (TvBug5ReproDeviceTest a,
 * tv-api34 run 43902905156). A TV screen cannot rotate, so any request is wrong there.
 * Pure; `PlayerOrientationRuleTest`.
 */
internal object PlayerOrientationRule {
    fun request(tv: Boolean, fullscreen: Boolean, verticalVideo: Boolean, tablet: Boolean): Int = when {
        tv -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        fullscreen -> if (verticalVideo) ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        tablet -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        else -> ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT
    }

    /** TV layout plays full screen whenever the player is not floating; there is no watch-page layout to go back to. */
    fun pinnedFullscreen(tv: Boolean, minimized: Boolean): Boolean = tv && !minimized

    /** Issue #91 (comment): how a player opens. TV: always full screen; phone: full screen when the setting is on. */
    fun startFullscreen(tv: Boolean, minimized: Boolean, setting: Boolean): Boolean = !minimized && (tv || setting)

    /**
     * r72 item 49, "Match the video": once the first picture size is known, a wide video goes full screen landscape;
     * an upright one stays in the normal layout (vertical mode takes it from there as before). Asked once per video.
     */
    fun matchVideo(mode: dev.asfakul.yumeiro.player.PlayerSettings.StartOrientation, tv: Boolean, minimized: Boolean, width: Int, height: Int): Boolean =
        mode == dev.asfakul.yumeiro.player.PlayerSettings.StartOrientation.VIDEO && !tv && !minimized && width > 0 && height > 0 && width > height

    /**
     * r34 item 2: auto-rotate. With Android's auto-rotate on, turning a phone sideways opens full screen and turning it
     * upright again leaves it (like the big video apps). The player pins its orientation, so the sensor angle is read
     * directly. [armed] is false right after a button press until the phone agrees with the new state once; otherwise
     * tapping Full screen while holding the phone upright would close it again at once.
     * Returns true = enter full screen, false = leave, null = nothing.
     */
    fun autoRotate(angle: Int, fullscreen: Boolean, armed: Boolean, verticalVideo: Boolean): Boolean? {
        val held = held(angle) ?: return null
        if (!armed) return null
        return when {
            held == Held.LANDSCAPE && !fullscreen -> true
            held == Held.PORTRAIT && fullscreen && !verticalVideo -> false
            else -> null
        }
    }

    /** The phone now agrees with [fullscreen] (sideways in full screen, upright outside it): auto-rotate may act again. */
    fun agrees(angle: Int, fullscreen: Boolean): Boolean = when (held(angle)) {
        Held.LANDSCAPE -> fullscreen
        Held.PORTRAIT -> !fullscreen
        null -> false
    }

    enum class Held { PORTRAIT, LANDSCAPE }

    /** Clear zones only (±25° around upright, ±25° around either side); in between nothing changes. */
    fun held(angle: Int): Held? {
        if (angle < 0) return null
        val a = angle % 360
        return when {
            a <= 25 || a >= 335 -> Held.PORTRAIT
            a in 65..115 || a in 245..295 -> Held.LANDSCAPE
            else -> null
        }
    }
}
