/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r77

import dev.asfakul.yumeiro.player.mpv.MpvSurfaceHandoff
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** r77 (api36 run 52005545507): a new mpv attaches only after the released one has let go of the surface. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class R77MpvSurfaceHandoffTest {
    @After fun tearDown() { while (MpvSurfaceHandoff.pendingNow > 0) MpvSurfaceHandoff.released() }

    @Test fun noReleasePendingMeansNoWait() {
        assertEquals(0, MpvSurfaceHandoff.pendingNow)
        assertTrue(MpvSurfaceHandoff.awaitFree(1_000) < 100)
    }

    @Test fun attachWaitsUntilTheOldPlayerHasClosed() {
        MpvSurfaceHandoff.releasing()
        val closed = AtomicBoolean(false)
        val attachedAfterClose = AtomicBoolean(false)
        val done = CountDownLatch(1)
        Thread {
            MpvSurfaceHandoff.awaitFree(5_000)
            attachedAfterClose.set(closed.get())
            done.countDown()
        }.start()
        Thread.sleep(200)
        assertEquals("still waiting while the old surface is held", 1L, done.count)
        closed.set(true)
        MpvSurfaceHandoff.released()
        assertTrue(done.await(2, TimeUnit.SECONDS))
        assertTrue(attachedAfterClose.get())
        assertEquals(0, MpvSurfaceHandoff.pendingNow)
    }

    @Test fun aReleaseThatNeverEndsOnlyDelaysTheAttachByTheBound() {
        MpvSurfaceHandoff.releasing()
        val t0 = System.nanoTime()
        MpvSurfaceHandoff.awaitFree(300)
        val ms = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0)
        assertTrue("waited $ms ms", ms in 250..2_000)
    }

    @Test fun releasedNeverGoesBelowZero() {
        MpvSurfaceHandoff.released(); MpvSurfaceHandoff.released()
        assertEquals(0, MpvSurfaceHandoff.pendingNow)
        MpvSurfaceHandoff.releasing(); MpvSurfaceHandoff.releasing()
        assertEquals(2, MpvSurfaceHandoff.pendingNow)
    }
}
