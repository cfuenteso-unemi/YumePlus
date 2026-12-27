package dev.asfakul.yumeiro.online.web

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** r73 item 50: which address "Open site in the app" opens for a source. */
class OpenSiteTest {
    @Test fun keepsAWebAddressAndEndsItWithASlash() {
        assertEquals("https://example.org/", OpenSite.urlOf("https://example.org"))
        assertEquals("https://example.org/", OpenSite.urlOf("https://example.org/"))
        assertEquals("http://example.org/watch/", OpenSite.urlOf(" http://example.org/watch "))
    }

    @Test fun aBareHostGetsHttps() = assertEquals("https://sub.example.co/", OpenSite.urlOf("sub.example.co"))

    @Test fun noRealWebAddressMeansNoButton() {
        listOf(null, "", "   ", "NONE", "content://x/y", "ftp://example.org", "https://", "local source", "magnet:?xt=1").forEach {
            assertNull("for '$it'", OpenSite.urlOf(it))
        }
    }
}
