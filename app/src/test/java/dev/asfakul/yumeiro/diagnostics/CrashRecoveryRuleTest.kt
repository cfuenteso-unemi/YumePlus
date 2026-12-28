/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.diagnostics

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Item 70: when a crash ends on the recovery screen (only a crash the user saw; never from the helper process). */
class CrashRecoveryRuleTest {
    @Test fun onScreen() {
        assertTrue(CrashRecovery.onScreen(started = 1, alive = 1, lastCreatedAgoMs = 60_000))
        // Crash while the first screen is built: created, not yet started.
        assertTrue(CrashRecovery.onScreen(started = 0, alive = 1, lastCreatedAgoMs = 300))
        // In the background for a while (Home pressed): no screen out of nowhere.
        assertFalse(CrashRecovery.onScreen(started = 0, alive = 1, lastCreatedAgoMs = 60_000))
        // No activity at all (a worker or service crash).
        assertFalse(CrashRecovery.onScreen(started = 0, alive = 0, lastCreatedAgoMs = -1))
    }

    @Test fun neverFromTheHelperProcess() {
        assertTrue(CrashRecovery.shouldShow(onScreen = true, recoveryProcess = false))
        assertFalse(CrashRecovery.shouldShow(onScreen = true, recoveryProcess = true))
        assertFalse(CrashRecovery.shouldShow(onScreen = false, recoveryProcess = false))
    }
}
