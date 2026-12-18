/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r53

import android.content.pm.ActivityInfo
import dev.asfakul.yumeiro.ui.components.ReaderRotation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** r53 item 16: the readers' rotation choice, its pure parts. */
class R53Item16Test {
    @Test fun portraitAndLandscapeHoldTheScreenFollowKeepsThePhones() {
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, ReaderRotation.request(ReaderRotation.LANDSCAPE, tv = false))
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT, ReaderRotation.request(ReaderRotation.PORTRAIT, tv = false))
        assertNull(ReaderRotation.request(ReaderRotation.FOLLOW, tv = false))
    }

    @Test fun aTvNeverRotates() {
        for (r in ReaderRotation.entries) assertNull(ReaderRotation.request(r, tv = true))
    }

    @Test fun savedKeysRoundTripAndUnknownFollowsThePhone() {
        for (r in ReaderRotation.entries) assertEquals(r, ReaderRotation.of(r.key))
        assertEquals(ReaderRotation.FOLLOW, ReaderRotation.of(null))
        assertEquals(ReaderRotation.FOLLOW, ReaderRotation.of("sideways"))
    }
}
