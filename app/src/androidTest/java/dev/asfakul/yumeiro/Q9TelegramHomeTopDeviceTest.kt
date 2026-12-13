/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.asfakul.yumeiro.ui.components.ScrollMemory
import dev.asfakul.yumeiro.ui.screens.sites.TelegramHomeColumn
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Q9 (r52, owner: "Telegram Home doesn't open at the top (banner); it lands at the Continue section"). Signed in, Continue
 * watching comes from the phone (at once) and the banner and the chat deck come from Telegram (later), and they sit
 * above it. The Home list must still open on the banner. A list the person already scrolled is left where it is.
 * The real TelegramHomeColumn with the same item keys and order; no Telegram account is needed. Log tag YuQ9.
 */
@RunWith(AndroidJUnit4::class)
class Q9TelegramHomeTopDeviceTest {
    @get:Rule val hang = HangDumpRule()
    // r52: a blank test activity. On MainActivity the app's own first frame (set after a short delay on low-RAM
    // phones) replaced this content, so the page under test never appeared (runs 49019293347 / 49019295855).
    @get:Rule val rule = createComposeRule()
    private fun log(s: String) = Log.i("YuQ9", s)
    private var late by mutableStateOf(false)

    @Before fun fresh() { ScrollMemory.clear() }

    private fun show() {
        run {
            rule.setContent {
                dev.asfakul.yumeiro.ui.theme.MTPlayerTheme {
                    TelegramHomeColumn {
                        if (late) {
                            item("tg_featured") { Box(Modifier.fillMaxWidth().height(220.dp).testTag("q9_banner")) { Text("Banner") } }
                            item("tg_chats_head") { Text("Channels and groups with videos") }
                            item("tg_chats") { Box(Modifier.fillMaxWidth().height(260.dp)) { Text("Chats") } }
                        }
                        item("cw_head") { Text("Continue watching", Modifier.testTag("q9_cw")) }
                        item("cw_row") { Box(Modifier.fillMaxWidth().height(180.dp)) { Text("Row") } }
                        repeat(10) { i -> item("new_$i") { Box(Modifier.fillMaxWidth().height(200.dp)) { Text("Newest $i") } } }
                    }
                }
            }
        }
        rule.waitUntil(10_000) { has("q9_cw") }
    }
    private fun has(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun top(tag: String): Float? = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().firstOrNull()?.boundsInRoot?.top }.getOrNull()

    @Test fun a_opensOnTheBannerWhenItArrivesAfterContinue() {
        show()
        Thread.sleep(800) // Continue watching drawn alone first, as on the phone
        rule.runOnUiThread { late = true }
        rule.waitForIdle()
        Thread.sleep(600)
        rule.waitForIdle()
        val listTop = top("tg_home") ?: 0f
        val banner = top("q9_banner")
        log("list top=$listTop banner top=$banner cw top=${top("q9_cw")}")
        FirstRun.shot("q9_tg_home_top")
        assertTrue("the banner is on screen at the top (banner=$banner, list=$listTop)", banner != null && banner >= listTop - 1f && banner <= listTop + 80f)
        log("Q9A_RESULT PASS")
    }

    @Test fun b_aListThePersonScrolledStaysPut() {
        show()
        rule.onNodeWithTag("tg_home").performTouchInput { swipeUp() }
        rule.waitForIdle()
        rule.runOnUiThread { late = true }
        rule.waitForIdle()
        Thread.sleep(600)
        rule.waitForIdle()
        val banner = top("q9_banner")
        log("after scroll: banner top=$banner")
        assertFalse("a scrolled list isn't pulled back to the top (banner=$banner)", banner != null && banner >= (top("tg_home") ?: 0f) - 1f)
        log("Q9B_RESULT PASS")
    }
}
