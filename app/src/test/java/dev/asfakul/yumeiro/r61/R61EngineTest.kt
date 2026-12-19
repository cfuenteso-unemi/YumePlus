/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r61

import com.lagradost.cloudstream3.MainAPI
import dev.asfakul.yumeiro.online.EmptyHome
import dev.asfakul.yumeiro.online.ExtensionSetup
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.online.web.VerificationCenter
import dev.asfakul.yumeiro.online.web.VerificationPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** r61 (owner message 15): CloudStream's own rules for slow homes, extension check windows and "needs setting up". */
class R61EngineTest {
    private class Api(private val declared: Long?) : MainAPI() {
        override var name = "R61 ${System.nanoTime()}"
        override val getMainPageTimeoutMs: Long? get() = declared
    }

    @Test fun homeRowsGetCloudStreamsTwoMinutesUnlessTheExtensionSaysOtherwise() {
        assertEquals(120_000L, OnlineRepository.homeRowLimit(Api(null)))
        assertEquals(200_000L, OnlineRepository.homeRowLimit(Api(200_000L)))
        assertEquals(5_000L, OnlineRepository.homeRowLimit(Api(10L)))
        assertEquals(480_000L, OnlineRepository.homeRowLimit(Api(9_000_000L)))
    }

    @Test fun onlyAUserPauseClosesAnExtensionsOwnCheck() {
        val now = 1_000_000L
        fun site(s: VerificationCenter.State) = VerificationCenter.Site("animepahe.pw", "AnimePahe", s, now, now + 60_000)
        assertFalse(VerificationPolicy.closesExtensionChecks(site(VerificationCenter.State.BLOCKED), now))
        assertFalse(VerificationPolicy.closesExtensionChecks(site(VerificationCenter.State.FAILED), now))
        assertTrue(VerificationPolicy.closesExtensionChecks(site(VerificationCenter.State.PAUSED), now))
    }

    @Test fun anEmptyHomeIsSetupOnlyWhenTheSiteItselfWorked() {
        assertTrue(ExtensionSetup.setupIsTheReason(null))
        assertTrue(ExtensionSetup.setupIsTheReason(EmptyHome.Kind.NOTHING_PARSED))
        for (k in listOf(EmptyHome.Kind.BROWSER_CHECK, EmptyHome.Kind.BLOCKED, EmptyHome.Kind.SITE_ERROR, EmptyHome.Kind.UNREACHABLE, EmptyHome.Kind.MOVED))
            assertFalse(k.name, ExtensionSetup.setupIsTheReason(k))
    }
}
