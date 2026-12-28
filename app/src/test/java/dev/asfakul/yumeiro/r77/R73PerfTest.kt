/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r77

import dev.asfakul.yumeiro.network.NetworkClient
import dev.asfakul.yumeiro.ui.motion.PerfMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 22-Dec item 73 G (network timeouts 10 s connect / 30 s read) and J (dev-build Perf mode readout). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class R73PerfTest {
    @Test fun sharedClientTimesOutAt10sConnectAnd30sRead() {
        val c = NetworkClient.get()
        assertEquals("connect timeout", 10_000, c.connectTimeoutMillis)
        assertEquals("read timeout", 30_000, c.readTimeoutMillis)
    }

    @Test fun perfModeLineAndDebugOnlySwitch() {
        assertEquals("58 fps · slow 2.5% · heap 41 MB · PSS 180 MB", PerfMode.line(58, 2.5f, 41, 180))
        PerfMode.set(true)
        assertEquals("on only in debug builds", dev.asfakul.yumeiro.BuildConfig.DEBUG, PerfMode.on.value)
        PerfMode.set(false)
        assertTrue(!PerfMode.on.value)
    }
}
