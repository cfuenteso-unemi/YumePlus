/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.ecosystem

import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r75 bundle parity (MiruTime host functions Yumeiro answered nil). pow_solve: MiruTime plugins (the bysekoze hoster for filemoon/byse) call the host's `pow_solve(challenge,
 * difficulty)`; Yumeiro answered nil, so those hosts never gave a stream. The nonces below are what MiruTime's own
 * solver returns for the same challenges (run side by side on the JVM, 300/300 digests equal), so a host that
 * checks the answer accepts Yumeiro's.
 */
class R75MiruParityTest {
    private fun lua(code: String): String {
        val g = MiruLua.sandbox(System.currentTimeMillis() + 20_000)
        MiruHost(null, OkHttpClient(), "r75pow", "https://example.org", { null }).install(g)
        return g.load(code, "=r75pow").call().tojstring()
    }

    @Test fun pluginGetsMiruTimesNonces() {
        assertEquals("0|11|75|889", lua("""return pow_solve("r75test0", 0) .. "|" .. pow_solve("r75test4", 4) .. "|" .. pow_solve("r75test8", 8) .. "|" .. pow_solve("r75test12", 12)"""))
    }

    @Test fun answerReallyHasTheZeroBits() {
        val n = MiruPow.solve("check", 10)!!
        assertTrue(MiruPow.zeroBits(MiruPow.digest("check:$n".toByteArray())) >= 10)
        assertEquals(64, MiruPow.zeroBits(IntArray(2)))
        assertEquals(0, MiruPow.zeroBits(intArrayOf(-1)))
    }

    @Test fun impossibleWorkEndsWithNilNotAHang() {
        val started = System.currentTimeMillis()
        assertEquals(null, MiruPow.solve("x", 60, budgetMs = 200))
        assertTrue(System.currentTimeMillis() - started < 5_000)
        assertEquals("nil", lua("""return tostring(pow_solve("x", 999))"""))
    }

    /** webview_fetch's click option: a selector, plain or in the jQuery form plugins write; nothing else. */
    @Test fun clickIsOnlyEverASelector() {
        assertEquals("input[type=checkbox]", MiruHost.clickSelector("input[type=checkbox]"))
        assertEquals(".captcha_l", MiruHost.clickSelector("$(\".captcha_l\").click()"))
        assertEquals("a.server-link:nth-of-type(2)", MiruHost.clickSelector(" $('a.server-link:nth-of-type(2)').click(); "))
        assertEquals(null, MiruHost.clickSelector("   "))
        assertEquals(null, MiruHost.clickSelector("a\nb"))
        assertEquals(null, MiruHost.clickSelector("x".repeat(301)))
    }

    /** SRC-2 holds for the hidden page as for every plugin request: public http(s) only. */
    @Test fun hiddenPageOnlyOpensPublicWebAddresses() {
        assertTrue(MiruHost.publicHost("https://1.1.1.1/embed"))
        listOf("http://127.0.0.1:8080/", "http://10.0.0.5/", "http://192.168.1.1/", "http://router/", "http://nas.local/",
            "http://[::1]/", "file:///sdcard/x.html", "javascript:alert(1)", "content://x/y", "intent://z").forEach {
            assertEquals(it, false, MiruHost.publicHost(it))
        }
    }

    /** Without a WebView (no Context: JVM, or a box without one) the plugin gets the nil it already handles. */
    @Test fun noWebViewMeansNil() {
        assertEquals("nil", lua("""return tostring(webview_fetch("https://1.1.1.1/", { click = "#c", expect = "x" }))"""))
    }
}
