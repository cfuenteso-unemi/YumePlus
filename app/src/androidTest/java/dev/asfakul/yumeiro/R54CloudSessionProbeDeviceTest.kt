/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r54 sealed probe (run by hand, api36 only): signs the real test account (TG_TEST_PHONE, production DC) in once,
 * with the code relayed by the owner, and leaves the sealed session for the TG_TEST_SESSION secret
 * (scripts/r54-tg-session.sh). Telegram's test DC no longer gives accounts (probe run 50028549081).
 */
@RunWith(AndroidJUnit4::class)
class R54CloudSessionProbeDeviceTest {
    @Test fun signInOnceAndExport(): Unit = runBlocking {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
        assertEquals("ready", TgSessionKit.signInAndExport(ctx))
    }
}
