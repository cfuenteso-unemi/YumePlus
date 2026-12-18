/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.player

/**
 * r53 item 11 (owner: "the video plays on but the seek bar and time stay at 00:03").
 *
 * The progress ticker pauses while the person drags the seek bar (isUserSeeking). The controls auto-hide after a few
 * seconds of playback, and they did so during a drag: the slider left the screen, its onValueChangeFinished never
 * fired and isUserSeeking stayed true, so the bar and the clock froze for the rest of the video.
 * Pure, unit tested in SeekBarSyncTest.
 */
object SeekBarSync {
    /** Auto-hide only when nobody is dragging the bar. */
    fun mayAutoHide(controlsVisible: Boolean, playing: Boolean, dialogOpen: Boolean, locked: Boolean, userSeeking: Boolean): Boolean =
        controlsVisible && playing && !dialogOpen && !locked && !userSeeking

    /** The bar is gone while a drag was still marked: the drag is over and the ticker must run again. */
    fun dragLost(userSeeking: Boolean, controlsVisible: Boolean, locked: Boolean): Boolean =
        userSeeking && (!controlsVisible || locked)
}
