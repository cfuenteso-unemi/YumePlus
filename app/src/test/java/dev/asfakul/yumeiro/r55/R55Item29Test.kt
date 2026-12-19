/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r55

import dev.asfakul.yumeiro.online.ExtensionCheckWindows
import dev.asfakul.yumeiro.online.web.VerificationCenter
import dev.asfakul.yumeiro.online.web.VerificationPolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r55 item 29 (XD Movies): Yumeiro's own silent check failed on huh.xdmovies.wtf (a FAILED hold of 60 s), and the
 * extension's own "Quick security check" window that came next was closed at once as if the user had closed it
 * (sweep 50045626235). Only the user's pause and a firewall block close an extension's check now.
 */
class R55Item29Test {
    private val now = 1_000_000_000L
    private fun site(state: VerificationCenter.State, until: Long) =
        VerificationCenter.Site("huh.xdmovies.wtf", "XD Movies", state, now - 1_000, until)

    @Test fun aFailedSilentCheckDoesNotCloseTheExtensionsOwnCheck() {
        val failed = VerificationPolicy.next(null, "huh.xdmovies.wtf", "XD Movies", VerificationCenter.Outcome.FAILED, now)
        assertFalse("Yumeiro's own check may not ask again yet", VerificationPolicy.mayAsk(failed, now + 1))
        assertFalse("but the extension's own check is left to run", VerificationPolicy.closesExtensionChecks(failed, now + 1))
    }

    @Test fun aPauseOrABlockStillClosesIt() {
        assertTrue(VerificationPolicy.closesExtensionChecks(site(VerificationCenter.State.PAUSED, now + 60_000), now))
        assertFalse("r61: Yumeiro's own block verdict leaves the extension's check to run", VerificationPolicy.closesExtensionChecks(site(VerificationCenter.State.BLOCKED, now + 60_000), now))
        assertFalse(VerificationPolicy.closesExtensionChecks(site(VerificationCenter.State.PAUSED, now - 1), now))
        assertFalse(VerificationPolicy.closesExtensionChecks(null, now))
    }

    @Test fun aCheckThatNeedsATapWaitsBehindTheCardThenCloses() {
        assertTrue(
            ExtensionCheckWindows.step(ExtensionCheckWindows.Page.HUMAN, 0, mayAsk = true, quiet = true) == ExtensionCheckWindows.Step.HAND_OFF,
        )
        assertFalse(ExtensionCheckWindows.heldTooLong(ExtensionCheckWindows.HELD_CHECK_MS - 1))
        assertTrue(ExtensionCheckWindows.heldTooLong(ExtensionCheckWindows.HELD_CHECK_MS))
    }
}
