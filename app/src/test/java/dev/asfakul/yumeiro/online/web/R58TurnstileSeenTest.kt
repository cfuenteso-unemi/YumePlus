/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.web

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** r58 item 33b: an off-screen page that runs Cloudflare's Turnstile widget is noted (hamyra.xyz's per-play check). */
class R58TurnstileSeenTest {
    @Test fun turnstileRequestsAreRecognised() {
        assertTrue(HeadlessCapture.isTurnstile("https://challenges.cloudflare.com/turnstile/v0/api.js"))
        assertTrue(HeadlessCapture.isTurnstile("https://challenges.cloudflare.com/cdn-cgi/challenge-platform/h/g/turnstile/f/av0/rch/x/auto/f"))
        assertFalse(HeadlessCapture.isTurnstile("https://hamyra.xyz/turnstile.js"))
        assertFalse(HeadlessCapture.isTurnstile("https://challenges.cloudflare.com/cdn-cgi/challenge-platform/h/b/orchestrate/jsch/v1"))
        assertFalse(HeadlessCapture.isTurnstile("not a url"))
        assertFalse(HeadlessCapture.askedForHumanCheck("never-seen.example"))
        assertFalse(HeadlessCapture.askedForHumanCheck(null))
    }
}
