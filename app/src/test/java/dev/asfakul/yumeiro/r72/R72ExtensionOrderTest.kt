/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r72

import com.lagradost.cloudstream3.MainAPI
import dev.asfakul.yumeiro.online.ExtensionOrder
import dev.asfakul.yumeiro.sources.hub.YumeiroCatalog
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

/** 22-Dec item 38: the person's own extension order in "Show videos from" is kept and is the source priority. */
class R72ExtensionOrderTest {
    private class Api(n: String) : MainAPI() { override var name = n }

    @After fun tearDown() { ExtensionOrder.resetForTest(); YumeiroCatalog.Ranking.clear() }

    @Test fun orderedOnesComeFirstTheRestKeepTheirPlace() {
        val all = listOf("A", "B", "C", "D", "E")
        assertEquals(listOf("D", "B", "A", "C", "E"), ExtensionOrder.sorted(all, listOf("D", "B")) { it })
        assertEquals("no custom order = as installed", all, ExtensionOrder.sorted(all, emptyList()) { it })
        assertEquals("an uninstalled name in the order is ignored", listOf("C", "A", "B"), ExtensionOrder.sorted(listOf("A", "B", "C"), listOf("Gone", "C")) { it })
    }

    @Test fun movingARow() {
        val l = listOf("A", "B", "C", "D")
        assertEquals(listOf("B", "A", "C", "D"), ExtensionOrder.moved(l, 0, 1))
        assertEquals(listOf("D", "A", "B", "C"), ExtensionOrder.moved(l, 3, 0))
        assertEquals("top row cannot go higher", l, ExtensionOrder.moved(l, 0, -1))
        assertEquals("last row cannot go lower", l, ExtensionOrder.moved(l, 3, 4))
        assertEquals(l, ExtensionOrder.moved(l, 9, 0))
    }

    @Test fun aDragMovesOneRowPastHalfARow() {
        assertEquals(0, ExtensionOrder.dragStep(20f, 100f, 1, 4))
        assertEquals(1, ExtensionOrder.dragStep(60f, 100f, 1, 4))
        assertEquals(-1, ExtensionOrder.dragStep(-60f, 100f, 1, 4))
        assertEquals(0, ExtensionOrder.dragStep(-60f, 100f, 0, 4))
        assertEquals(0, ExtensionOrder.dragStep(60f, 100f, 3, 4))
    }

    @Test fun theOrderIsThePlayPriority() {
        val apis = listOf("A", "B", "C", "D").map { Api(it) }
        // Learned ranking alone: C answered most, so it went first.
        repeat(3) { YumeiroCatalog.Ranking.hit("C") }
        assertEquals(listOf("C", "A", "B", "D"), YumeiroCatalog.Ranking.order(apis, emptyList()).map { it.name })
        // The person's order leads; the rest follow by learned rank.
        assertEquals(listOf("D", "B", "C", "A"), YumeiroCatalog.Ranking.order(apis, listOf("D", "B")).map { it.name })
    }

    @Test fun theOrderSurvivesSaving() {
        val l = listOf("Zeta", "Alpha · Repo", "Mu")
        assertEquals(l, ExtensionOrder.decode(ExtensionOrder.encode(l)))
        assertEquals(emptyList<String>(), ExtensionOrder.decode(null))
    }
}
