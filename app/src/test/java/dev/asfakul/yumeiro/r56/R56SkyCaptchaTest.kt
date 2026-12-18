/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r56

import dev.asfakul.yumeiro.online.web.CaptchaTokens
import dev.asfakul.yumeiro.online.web.CaptchaTokens.Fail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** r56 item 30: the pure parts of SkyStream's solveCaptcha ([CaptchaTokens]). */
class R56SkyCaptchaTest {
    @Test fun siteKeysAreCheckedBeforeAnyPageIsMade() {
        assertTrue(CaptchaTokens.validKey("1x00000000000000000000AA"))
        assertTrue(CaptchaTokens.validKey("0x4AAAAAAABkMYinukE8nzY_"))
        assertFalse(CaptchaTokens.validKey("bad key!"))
        assertFalse(CaptchaTokens.validKey("x'});alert(1);//"))
        assertFalse(CaptchaTokens.validKey(""))
    }

    @Test fun theWidgetRunsForTheSitesOrigin() {
        assertEquals("https://hub.vidzer.me/", CaptchaTokens.originOf("https://hub.vidzer.me/player/e.html?m=52&src=cf"))
        assertEquals("http://a.example:8080/", CaptchaTokens.originOf("http://a.example:8080/x"))
        assertNull(CaptchaTokens.originOf("javascript:alert(1)"))
        assertNull(CaptchaTokens.originOf("file:///sdcard/x.html"))
        assertNull(CaptchaTokens.originOf("not a url"))
    }

    @Test fun thePageCarriesOnlyTheKey() {
        val page = CaptchaTokens.pageFor("1x00000000000000000000AA")
        assertTrue(page.contains("sitekey:'1x00000000000000000000AA'"))
        assertTrue(page.contains("https://challenges.cloudflare.com/turnstile/v0/api.js"))
        assertFalse(CaptchaTokens.pageFor("a'b<c").contains("a'b"))
    }

    @Test fun pageStatesMapToATokenAFailureOrWaiting() {
        assertEquals("XXXX.DUMMY.TOKEN.XXXX", CaptchaTokens.read("\"ok:XXXX.DUMMY.TOKEN.XXXX\"")?.token)
        assertEquals(Fail.OUTDATED, CaptchaTokens.read("\"unsupported\"")?.fail)
        assertEquals(Fail.UNREACHABLE, CaptchaTokens.read("\"unreachable\"")?.fail)
        assertEquals(Fail.UNREACHABLE, CaptchaTokens.read("\"error:200500\"")?.fail)
        assertEquals(Fail.REFUSED, CaptchaTokens.read("\"error:110200\"")?.fail)
        // A failed challenge is retried by the widget; the wait goes on.
        assertNull(CaptchaTokens.read("\"error:600010\""))
        assertNull(CaptchaTokens.read("\"loading\""))
        assertNull(CaptchaTokens.read("\"waiting\""))
        assertNull(CaptchaTokens.read("null"))
        assertNull(CaptchaTokens.read("\"ok:\""))
    }

    @Test fun anOldChromiumIsNamed() {
        assertTrue(CaptchaTokens.oldWebView("Mozilla/5.0 (Linux; Android 7.0; wv) AppleWebKit/537.36 Version/4.0 Chrome/53.0.2785.135 Mobile Safari/537.36"))
        assertFalse(CaptchaTokens.oldWebView("Mozilla/5.0 (Linux; Android 14; wv) AppleWebKit/537.36 Version/4.0 Chrome/131.0.6778.39 Mobile Safari/537.36"))
        assertFalse(CaptchaTokens.oldWebView(""))
    }
}
