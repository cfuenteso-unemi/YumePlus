/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r52

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.online.YumixDefaults
import dev.asfakul.yumeiro.online.YumixStart
import dev.asfakul.yumeiro.online.YumixStart.OpenMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Q2 (r52): "Yumix opens on" (Last used / All sources / Ask at start). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Q2YumixOpenModeTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()

    @Before fun clean() { YumixDefaults.resetForTest() }

    @Test fun onlyLastUsedUsesTheSavedPick() {
        assertEquals("A", YumixStart.startPick("A", OpenMode.LAST))
        assertNull(YumixStart.startPick("A", OpenMode.ALL))
        assertNull(YumixStart.startPick("A", OpenMode.ASK))
    }

    @Test fun askOncePerStartOnlyWhenThereIsAChoice() {
        assertFalse("not ready", YumixStart.shouldAsk(false, 3, OpenMode.ASK))
        assertFalse("one source: nothing to choose", YumixStart.shouldAsk(true, 1, OpenMode.ASK))
        assertFalse(YumixStart.shouldAsk(true, 3, OpenMode.LAST))
        assertTrue(YumixStart.shouldAsk(true, 3, OpenMode.ASK))
        assertFalse("once per start", YumixStart.shouldAsk(true, 3, OpenMode.ASK))
    }

    @Test fun modeIsSavedAndReadBack() {
        YumixDefaults.init(ctx)
        assertEquals(OpenMode.LAST, YumixStart.mode.value)
        YumixStart.set(ctx, OpenMode.ASK)
        YumixDefaults.resetForTest(); YumixDefaults.init(ctx)
        assertEquals(OpenMode.ASK, YumixStart.mode.value)
        assertEquals(OpenMode.LAST, OpenMode.of("unknown"))
    }
}
