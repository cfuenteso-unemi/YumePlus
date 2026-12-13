/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * forkbycarl CF-403: a pass the site just refused is never taken as solved again.
 */
package dev.asfakul.yumeiro.online.web

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudflareRefusedPassTest {
    @Test
    fun nothingRefusedAcceptsAnyPass() {
        assertTrue(BrowserCheckPolicy.isFresh(mapOf("cf_clearance" to "old"), null))
        assertTrue(BrowserCheckPolicy.isFresh(emptyMap(), null))
    }

    @Test
    fun theRefusedPassIsNotFresh() {
        assertFalse(BrowserCheckPolicy.isFresh(mapOf("cf_clearance" to "old", "other" to "1"), "old"))
    }

    @Test
    fun aNewPassIsFresh() {
        assertTrue(BrowserCheckPolicy.isFresh(mapOf("cf_clearance" to "new"), "old"))
        assertTrue(BrowserCheckPolicy.isFresh(mapOf("__ddg1_" to "x"), "old"))
    }

    @Test
    fun clearanceValueIgnoresBlankAndOtherCookies() {
        assertEquals("abc", BrowserCheckPolicy.clearanceValue(mapOf("cf_clearance" to "abc", "a" to "b")))
        assertNull(BrowserCheckPolicy.clearanceValue(mapOf("cf_clearance" to " ")))
        assertNull(BrowserCheckPolicy.clearanceValue(mapOf("session" to "1")))
    }

    @Test
    fun cookieDomainsCoverHostAndParentsButNotTheTld() {
        assertEquals(
            listOf("www.submanhwa.com", ".www.submanhwa.com", "submanhwa.com", ".submanhwa.com"),
            BrowserCheckPolicy.cookieDomains("www.submanhwa.com"),
        )
        assertEquals(listOf("submanhwa.com", ".submanhwa.com"), BrowserCheckPolicy.cookieDomains("SubManhwa.com."))
        assertTrue(BrowserCheckPolicy.cookieDomains("localhost").isEmpty())
    }
}
