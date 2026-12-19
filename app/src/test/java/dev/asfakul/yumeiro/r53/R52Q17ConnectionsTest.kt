/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r53

import dev.asfakul.yumeiro.online.download.DownloadSettings
import dev.asfakul.yumeiro.online.download.SegmentTimer
import org.junit.Assert.assertEquals
import org.junit.Test

/** r52 Q17: the "Connections per download" setting and when a slow segment gets a second request. */
class R52Q17ConnectionsTest {
    @Test fun autoKeepsTheOldCountsAndAChoiceWins() {
        assertEquals(4, DownloadSettings.connectionsFor(lowEnd = false, chosen = 0))
        assertEquals(2, DownloadSettings.connectionsFor(lowEnd = true, chosen = 0))
        assertEquals(8, DownloadSettings.connectionsFor(lowEnd = true, chosen = 8))
        assertEquals(listOf(0, 2, 4, 6, 8), DownloadSettings.CONNECTION_CHOICES)
    }

    @Test fun aSegmentFourTimesSlowerThanAverageGetsASecondRequest() {
        val t = SegmentTimer()
        assertEquals("nothing finished yet: wait 8 s", 8_000L, t.hedgeAfterMs())
        repeat(4) { t.record(150) }
        assertEquals("fast segments: at least 3 s", 3_000L, t.hedgeAfterMs())
        repeat(4) { t.record(1_850) }
        assertEquals("4 × the 1 s average", 4_000L, t.hedgeAfterMs())
    }
}
