/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.player.mpv

import android.os.SystemClock
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * r77 (api36 run 52005545507): a window surface takes one EGL producer at a time. A released [MpvPlayer] lets go of
 * the player's surface on its own native thread (stop, vo=null, detach: 0.9-1.4 s on emulators). A new MpvPlayer
 * that attached to the same TextureView inside that time got "already connected" / EGL_BAD_ALLOC, mpv fell back to
 * vo=null and the video played with sound and no picture. That was hidden while a WMV under another name took 8 s
 * to reach mpv; the 16-byte check made the switch take 76 ms. A release now counts as pending until its surface is
 * detached, and a new player waits for that (on its own native thread, never the main thread) before it attaches.
 * The wait is bounded ([WAIT_MS]): a release that never finishes (item 70) leaves the attach as it was before.
 */
internal object MpvSurfaceHandoff {
    const val WAIT_MS = 3_000L

    private val lock = ReentrantLock()
    private val free = lock.newCondition()
    private var pending = 0

    /** A player starts letting go of its surface (call before its native release is queued). */
    fun releasing() = lock.withLock { pending++ }

    /** That player's surface is detached (always called, also when the release failed). */
    fun released() = lock.withLock {
        pending = maxOf(0, pending - 1)
        free.signalAll()
    }

    /** Waits until no release holds a surface, at most [timeoutMs]; returns the milliseconds waited. */
    fun awaitFree(timeoutMs: Long = WAIT_MS): Long {
        val t0 = SystemClock.uptimeMillis()
        lock.withLock {
            var left = TimeUnit.MILLISECONDS.toNanos(timeoutMs)
            while (pending > 0 && left > 0) left = free.awaitNanos(left)
        }
        return SystemClock.uptimeMillis() - t0
    }

    /** Releases still holding a surface (tests and diagnostics). */
    val pendingNow: Int get() = lock.withLock { pending }
}
