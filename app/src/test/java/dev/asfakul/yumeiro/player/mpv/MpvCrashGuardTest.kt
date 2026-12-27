/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.player.mpv

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Item 70: which left-behind mpv marker means "mpv crashed the app on this video". */
class MpvCrashGuardTest {
    @Test fun rule() {
        assertFalse("no marker", MpvCrashGuard.crashedLastTime(null, 100, null))
        assertFalse("our own marker (still playing)", MpvCrashGuard.crashedLastTime(100, 100, true))
        assertTrue("another process, Android 10 or lower (no exit record)", MpvCrashGuard.crashedLastTime(42, 100, null))
        assertTrue("another process that crashed", MpvCrashGuard.crashedLastTime(42, 100, true))
        assertFalse("another process the system ended normally", MpvCrashGuard.crashedLastTime(42, 100, false))
    }
}
