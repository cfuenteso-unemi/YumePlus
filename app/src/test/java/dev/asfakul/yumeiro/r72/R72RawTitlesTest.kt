/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r72

import dev.asfakul.yumeiro.online.meta.RawTitles
import dev.asfakul.yumeiro.online.meta.TitlePagePrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/** r72 item 43 A (StreamLah #45): "Show raw title names as given" keeps the source's own full name on title pages. */
class R72RawTitlesTest {
    private val raw = "Tantara (2026) Season 1 (P.1 & P.2) NetFlix : Dual-Audio (Hindi-Korean)"

    @Test fun offByDefault() = assertFalse(TitlePagePrefs.State().rawTitles)

    @Test fun onKeepsTheSourcesName() = assertEquals(raw, RawTitles.shown(true, raw, "Tantara"))

    @Test fun offShowsTheLoadedName() = assertEquals("Tantara", RawTitles.shown(false, raw, "Tantara"))

    @Test fun unknownRawNameFallsBack() {
        assertEquals("Tantara", RawTitles.shown(true, null, "Tantara"))
        assertEquals("Tantara", RawTitles.shown(true, "  \n ", "Tantara"))
    }

    @Test fun nameIsOneLine() {
        assertEquals("Tantara (2026) Season 1", RawTitles.tidy(" Tantara (2026)\n  Season 1 "))
        assertNull(RawTitles.tidy(""))
    }
}
