/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r56

import dev.asfakul.yumeiro.sources.ecosystem.ScriptRuntime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r56 item 30: SkyStream gives a plugin call 90 s; Yumeiro stopped every call at 25 s, so stream lookups that try
 * mirrors (HiCine, RareAnimes, All-in-one; 50067505828) never answered. Title pages and stream lookups get 90 s now;
 * home and search keep 25 s. Requests get SkyStream's 15 s.
 */
class R56SkyBudgetTest {
    @Test fun streamLookupsAndTitlePagesGetSkyStreamsTime() {
        assertEquals(90_000L, ScriptRuntime.budgetOf("__invokeSky", "loadStreams"))
        assertEquals(90_000L, ScriptRuntime.budgetOf("__invokeSky", "load"))
    }

    @Test fun homeAndSearchKeepTheShortBudget() {
        assertEquals(ScriptRuntime.CALL_BUDGET_MS, ScriptRuntime.budgetOf("__invokeSky", "getHome"))
        assertEquals(ScriptRuntime.CALL_BUDGET_MS, ScriptRuntime.budgetOf("__invokeSky", "search"))
        assertEquals(25_000L, ScriptRuntime.CALL_BUDGET_MS)
        // Vega / Nuvio / Zangetsu / Sora calls are unchanged.
        assertEquals(ScriptRuntime.CALL_BUDGET_MS, ScriptRuntime.budgetOf("__invoke", "loadStreams"))
        assertEquals(ScriptRuntime.CALL_BUDGET_MS, ScriptRuntime.budgetOf("__invokePositional", "load"))
    }

    @Test fun oneRequestWaitsAsLongAsInSkyStream() {
        assertEquals(15_000L, ScriptRuntime.REQUEST_TIMEOUT_MS)
        assertTrue(ScriptRuntime.REQUEST_TIMEOUT_MS < ScriptRuntime.CALL_BUDGET_MS)
    }
}
