/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.player

import dev.asfakul.yumeiro.player.mpv.MpvOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 22-Dec item 20: libmpv gets the same cookies Media3 gets from the shared client. */
class MpvCookiesTest {
    @Test fun sessionCookiesAreAddedAndTheSourcesOwnWin() {
        val (h, ua) = MpvOptions.withCookies(mapOf("Referer" to "https://site/", "cookie" to "a=1"), mapOf("a" to "jar", "tok" to "x"), null)
        assertEquals("a=1; tok=x", h["Cookie"]); assertEquals("https://site/", h["Referer"]); assertNull(h["cookie"]); assertNull(ua)
    }

    @Test fun aPassComesWithItsAgent() {
        val (h, ua) = MpvOptions.withCookies(emptyMap(), emptyMap(), mapOf("cf_clearance" to "p") to "WebViewUA")
        assertEquals("cf_clearance=p", h["Cookie"]); assertEquals("WebViewUA", ua)
    }

    @Test fun theSourcesOwnPassIsLeftAlone() {
        val own = mapOf("Cookie" to "cf_clearance=mine")
        val (h, ua) = MpvOptions.withCookies(own, emptyMap(), mapOf("cf_clearance" to "app") to "WebViewUA")
        assertEquals(own, h); assertNull(ua)
    }

    @Test fun nothingToAddKeepsTheHeaders() {
        val (h, ua) = MpvOptions.withCookies(mapOf("Referer" to "r"), emptyMap(), null)
        assertEquals(mapOf("Referer" to "r"), h); assertNull(ua)
    }

    @Test fun loadOptionsSendsThemAsHeaderFields() {
        val f = MpvOptions.loadOptions(null, "https://cdn/v.m3u8", 0L, emptyList(), MpvOptions.Cookies(mapOf("s" to "1"), null))
        assertEquals(listOf("Cookie: s=1"), f.lists["http-header-fields"])
    }
}
