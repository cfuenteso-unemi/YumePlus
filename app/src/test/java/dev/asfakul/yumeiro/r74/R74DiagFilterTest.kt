/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r74

import dev.asfakul.yumeiro.diagnostics.DiagLog
import dev.asfakul.yumeiro.diagnostics.DiagLog.Cat
import dev.asfakul.yumeiro.diagnostics.DiagLog.Window
import org.junit.Assert.assertEquals
import org.junit.Test

/** 22-Dec item 75: the diagnostics log filters by time window, category and search. */
class R74DiagFilterTest {
    private val now = 10_000_000_000L
    private val events = listOf(
        DiagLog.Event(now - 60_000L, Cat.NETWORK, "online.search", "timeout on api.example.org"),
        DiagLog.Event(now - 5 * 3_600_000L, Cat.ERROR, "player", "decoder failed"),
        DiagLog.Event(now - 3 * 86_400_000L, Cat.STORAGE, "downloads", "disk full"),
        DiagLog.Event(now - 30 * 86_400_000L, Cat.CRASH, "app", "old crash"),
    )

    @Test fun windows() {
        assertEquals(1, DiagLog.filter(events, null, Window.HOUR, "", now).size)
        assertEquals(2, DiagLog.filter(events, null, Window.DAY, "", now).size)
        assertEquals(3, DiagLog.filter(events, null, Window.WEEK, "", now).size)
        assertEquals(4, DiagLog.filter(events, null, Window.ALL, "", now).size)
    }

    @Test fun searchAndCategory() {
        assertEquals("player", DiagLog.filter(events, null, Window.ALL, "DECODER", now).single().where)
        assertEquals("downloads", DiagLog.filter(events, null, Window.ALL, "download", now).single().where)
        assertEquals(0, DiagLog.filter(events, Cat.CRASH, Window.WEEK, "", now).size)
        assertEquals(1, DiagLog.filter(events, Cat.CRASH, Window.ALL, "  ", now).size)
    }
}
