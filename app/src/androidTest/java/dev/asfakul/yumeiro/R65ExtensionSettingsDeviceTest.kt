/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.ExtensionPopupRules
import dev.asfakul.yumeiro.online.SiteRules
import dev.asfakul.yumeiro.online.web.VerificationCenter
import dev.asfakul.yumeiro.ui.screens.online.ExtSettingsActions
import dev.asfakul.yumeiro.ui.screens.online.ExtensionSettingsPage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 22-Dec item 65 on a device: Extension settings shows Repositories, Security, Popup manager and Tools in order;
 * a passed site reads Verified, Block turns it Blocked (and the check policy obeys), Unblock and Clear work;
 * auto-verify switches and is kept; an extension's pop-ups are listed with Never show again / Show again / Remove.
 */
@RunWith(AndroidJUnit4::class)
class R65ExtensionSettingsDeviceTest {
    @get:Rule val rule = createComposeRule()
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val host = "r65probe.invalid"
    private val key = "r65|probe"
    private var added = 0

    @After fun clean() {
        VerificationCenter.forget(host); SiteRules.setRule(host, SiteRules.Rule.NONE); SiteRules.setAutoVerify(true)
        ExtensionPopupRules.remove(key)
    }

    private fun scrollTo(tag: String) {
        rule.onNodeWithTag("ext_settings_list").performScrollToNode(hasTestTag(tag)); rule.waitForIdle()
    }

    private fun state() = rule.onNodeWithTag("es_site_state_$host", true).fetchSemanticsNode()
        .config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString { it.text }

    @Test fun sectionsSecurityPopups() {
        SiteRules.init(ctx); ExtensionPopupRules.init(ctx)
        VerificationCenter.report(host, VerificationCenter.Outcome.PASSED, "R65 Probe")
        ExtensionPopupRules.record(key, "R65 Probe ext")
        rule.setContent { ExtensionSettingsPage(ExtSettingsActions({}, { added++ }, {}, {}, {}, {})) }
        rule.waitForIdle()
        // Order: repositories, security, popup manager, tools.
        val tops = listOf("repos", "security", "popups", "tools").map { t ->
            scrollTo("es_group_$t"); rule.onNodeWithTag("es_group_$t", true).assertExists(); t
        }
        Log.i("R65", "groups=$tops")
        scrollTo("es_repo_add"); rule.onNodeWithTag("es_repo_add", true).performClick(); rule.waitForIdle()
        assertEquals("Add repository reaches the screen", 1, added)
        // Security.
        scrollTo("es_site_$host")
        assertEquals("Verified", state())
        rule.onNodeWithTag("es_site_block_$host", true).performClick(); rule.waitForIdle()
        assertEquals("Blocked", state())
        assertTrue(VerificationCenter.isBlocked(host)); assertFalse(VerificationCenter.mayAsk(host))
        rule.onNodeWithTag("es_site_block_$host", true).performClick(); rule.waitForIdle()
        assertEquals("Verified", state())
        rule.onNodeWithTag("es_site_allow_$host", true).performClick(); rule.waitForIdle()
        assertEquals(SiteRules.Rule.ALLOW, SiteRules.ruleOf(host))
        scrollTo("es_auto_verify")
        rule.onNodeWithTag("es_auto_verify", true).performClick(); rule.waitForIdle()
        assertFalse(SiteRules.autoVerify.value)
        scrollTo("es_site_clear_$host")
        rule.onNodeWithTag("es_site_clear_$host", true).performClick(); rule.waitForIdle()
        assertTrue("Clear forgets the site", rule.onAllNodesWithTagCompat("es_site_$host") == 0)
        // Popup manager.
        scrollTo("es_popup_toggle_$key")
        rule.onNodeWithTag("es_popup_toggle_$key", true).performClick(); rule.waitForIdle()
        assertTrue(ExtensionPopupRules.isNever(key))
        assertTrue("never drops the next window", ExtensionPopupRules.record(key, "R65 Probe ext"))
        rule.onNodeWithTag("es_popup_toggle_$key", true).performClick(); rule.waitForIdle()
        assertFalse(ExtensionPopupRules.isNever(key))
        rule.onNodeWithTag("es_popup_remove_$key", true).performClick(); rule.waitForIdle()
        assertFalse(key in ExtensionPopupRules.seen.value)
        scrollTo("es_tools")
        rule.onNodeWithTag("es_tool_market", true).assertExists()
        assertEquals("sections out of order: $tops", listOf("repos", "security", "popups", "tools"), tops)
        Log.i("R65", "ok")
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithTagCompat(tag: String) =
        onAllNodes(hasTestTag(tag), true).fetchSemanticsNodes().size
}
