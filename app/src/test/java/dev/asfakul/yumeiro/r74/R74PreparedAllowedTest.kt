/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r74

import dev.asfakul.yumeiro.online.OtherSources
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Item 82: a next episode prepared from another extension is not played, offered or announced while Off. */
class R74PreparedAllowedTest {
    @Test fun aPreparedAlternativeIsNotPlayedWhileOff() {
        assertTrue(OtherSources.preparedAllowed(OtherSources.Mode.OFF, null))
        assertFalse(OtherSources.preparedAllowed(OtherSources.Mode.OFF, "R74 Other"))
        assertTrue(OtherSources.preparedAllowed(OtherSources.Mode.WHEN_NEEDED, "R74 Other"))
        assertTrue(OtherSources.preparedAllowed(OtherSources.Mode.PARALLEL, "R74 Other"))
    }
}
