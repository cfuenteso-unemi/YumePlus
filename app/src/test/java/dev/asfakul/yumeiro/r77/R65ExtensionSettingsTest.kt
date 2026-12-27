/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r77

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.online.ExtensionPopupRules
import dev.asfakul.yumeiro.online.PopupRuleCodec
import dev.asfakul.yumeiro.online.RepoOrderRules
import dev.asfakul.yumeiro.online.SiteRules
import dev.asfakul.yumeiro.online.web.VerificationCenter
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 22-Dec item 65: the Popup Manager memory, site block / allow rules, auto-verify and the repository order. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class R65ExtensionSettingsTest {
    private val c: Context = ApplicationProvider.getApplicationContext()

    @After fun clean() { ExtensionPopupRules.resetForTests(); SiteRules.resetForTests() }

    @Test fun popupRecordNeverShowAgainAndRemove() {
        ExtensionPopupRules.init(c)
        assertFalse(ExtensionPopupRules.record("a", "Alpha", 10))
        assertFalse(ExtensionPopupRules.record("a", "Alpha", 20))
        assertEquals(2, ExtensionPopupRules.seen.value["a"]?.count)
        assertEquals(20L, ExtensionPopupRules.seen.value["a"]?.last)
        ExtensionPopupRules.setNever("a", true)
        assertTrue("never must drop the next window", ExtensionPopupRules.record("a", "Alpha", 30))
        ExtensionPopupRules.record("b", "Beta", 40)
        ExtensionPopupRules.setAll(true)
        assertTrue(ExtensionPopupRules.isNever("b"))
        ExtensionPopupRules.setAll(false)
        assertFalse(ExtensionPopupRules.isNever("a"))
        ExtensionPopupRules.remove("a")
        assertFalse("a" in ExtensionPopupRules.seen.value)
    }

    @Test fun popupListSurvivesRestart() {
        ExtensionPopupRules.init(c)
        ExtensionPopupRules.record("k", "Kappa", 5); ExtensionPopupRules.setNever("k", true)
        ExtensionPopupRules.resetForTests(); ExtensionPopupRules.init(c)
        assertTrue(ExtensionPopupRules.isNever("k"))
        assertEquals("Kappa", ExtensionPopupRules.seen.value["k"]?.name)
    }

    @Test fun codecRoundTripAndBadInput() {
        val s = listOf(ExtensionPopupRules.Seen("x", "X", 3, 9, true))
        assertEquals(s.associateBy { it.key }, PopupRuleCodec.decode(PopupRuleCodec.encode(s)))
        assertTrue(PopupRuleCodec.decode("not json").isEmpty())
        assertTrue(PopupRuleCodec.decode(null).isEmpty())
    }

    @Test fun repoOrderKeepsSavedNewAtEndAndMoves() {
        assertEquals(listOf("b", "a", "c"), RepoOrderRules.ordered(listOf("a", "b", "c"), listOf("b", "gone")))
        assertEquals(listOf("b", "a", "c"), RepoOrderRules.moved(listOf("a", "b", "c"), "b", -1))
        assertEquals(listOf("a", "b", "c"), RepoOrderRules.moved(listOf("a", "b", "c"), "a", -1))
        assertEquals(listOf("a", "b", "c"), RepoOrderRules.moved(listOf("a", "b", "c"), "c", 1))
        SiteRules.init(c)
        SiteRules.move(listOf("a", "b", "c"), "c", -1)
        SiteRules.resetForTests(); SiteRules.init(c)
        assertEquals(listOf("a", "c", "b"), SiteRules.repoOrder.value)
    }

    @Test fun blockAndAllowOverrideTheCheckPolicy() {
        SiteRules.init(c)
        assertTrue(SiteRules.autoVerify.value)
        SiteRules.setRule("WWW.Example.com", SiteRules.Rule.BLOCK)
        assertEquals(SiteRules.Rule.BLOCK, SiteRules.ruleOf("example.com"))
        assertTrue(VerificationCenter.isBlocked("example.com"))
        assertFalse(VerificationCenter.mayAsk("example.com"))
        SiteRules.setRule("example.com", SiteRules.Rule.ALLOW)
        assertFalse(VerificationCenter.isBlocked("example.com"))
        assertTrue(VerificationCenter.mayAsk("example.com"))
        SiteRules.setAutoVerify(false)
        SiteRules.resetForTests(); SiteRules.init(c)
        assertFalse(SiteRules.autoVerify.value)
        assertEquals(SiteRules.Rule.ALLOW, SiteRules.ruleOf("example.com"))
    }
}
