/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.player

/**
 * r53 items 5 + 12 (owner: "Play Now, the countdown keeps running and skips an episode"; "after episode 9 it shows 11").
 *
 * Root cause: moving to the next online episode keeps the finished video on screen (still ENDED, same video id) while
 * the new episode's links resolve. The next-episode placeholder changes (10 → 11) and that restarted the countdown,
 * which then advanced a second time. A player open may advance **once**; the flag resets only when another video
 * is actually on screen (the caller keys it on the video id).
 *
 * Pure, unit tested in AutoNextGateTest.
 */
object AutoNextGate {
    /** Whether the up-next countdown may run now. */
    fun mayCount(ended: Boolean, hasNext: Boolean, cancelled: Boolean, autoNextOn: Boolean, advanced: Boolean): Boolean =
        ended && hasNext && !cancelled && autoNextOn && !advanced

    /**
     * One advance per open: returns true (and the caller marks the open as advanced) only the first time.
     * Every route that leaves the finished video for the next one (countdown end, Play now, Next button, remote
     * key) goes through here, so two of them racing can't move twice.
     */
    fun tryAdvance(advanced: Boolean): Boolean = !advanced
}
