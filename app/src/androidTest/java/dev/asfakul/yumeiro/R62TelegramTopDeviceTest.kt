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
import dev.asfakul.yumeiro.ui.screens.sites.TelegramHomeColumn
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r62 new 12 (owner: "the Telegram page opens scrolled to the middle, at Continue watching"). The real
 * TelegramHomeColumn with the real item keys. Fail-before on 2f78e3b5: [a_reopenedPageStartsAtTheTop] (the page's
 * list state was kept from the first visit, so its top rule never ran and the banner that arrived > 3 s later sat
 * above the screen). Log tag YuR62Top. No Telegram account needed; ScrollMemory is NOT cleared between visits (that is
 * what a real second visit in the same app run looks like).
 */
@RunWith(AndroidJUnit4::class)
class R62TelegramTopDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createComposeRule()
    private fun log(s: String) = Log.i("YuR62Top", s)

    private var visible by mutableStateOf(true)
    private var connecting by mutableStateOf(false)
    private var late by mutableStateOf(false)

    private fun show() {
        rule.setContent {
            dev.asfakul.yumeiro.ui.theme.MTPlayerTheme {
                if (visible) TelegramHomeColumn {
                    if (connecting) item("connecting") { Box(Modifier.fillMaxWidth().height(120.dp)) { Text("Connecting") } }
                    else {
                        if (late) {
                            item("tg_featured") { Box(Modifier.fillMaxWidth().height(260.dp).testTag("r62_banner")) { Text("Banner") } }
                            item("tg_chats_head") { Text("Channels and groups with videos") }
                            item("tg_chats") { Box(Modifier.fillMaxWidth().height(300.dp)) { Text("Chats") } }
                        }
                        item("cw_head") { Text("Continue watching", Modifier.testTag("r62_cw")) }
                        item("cw_row") { Box(Modifier.fillMaxWidth().height(180.dp)) { Text("Row") } }
                        repeat(12) { i -> item("chat_row_$i") { Box(Modifier.fillMaxWidth().height(200.dp)) { Text("Row $i") } } }
                    }
                }
            }
        }
    }

    private fun top(tag: String): Float? = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().firstOrNull()?.boundsInRoot?.top }.getOrNull()
    private fun settle(ms: Long) { rule.waitForIdle(); Thread.sleep(ms); rule.waitForIdle() }

    private fun bannerAtTop(what: String) {
        val list = top("tg_home") ?: 0f
        val banner = top("r62_banner")
        log("$what: list=$list banner=$banner cw=${top("r62_cw")}")
        assertTrue("$what: the banner is at the top (banner=$banner, list=$list)", banner != null && banner >= list - 1f && banner <= list + 80f)
    }

    /** Second visit: Continue watching first, Telegram's banner 4 s later (slower than the old 3 s anchor watch). */
    @Test fun a_reopenedPageStartsAtTheTop() {
        late = true
        show()
        settle(600)
        bannerAtTop("first visit")
        rule.runOnUiThread { visible = false; late = false }
        settle(300)
        rule.runOnUiThread { visible = true }
        settle(4_000)
        rule.runOnUiThread { late = true }
        settle(800)
        FirstRun.shot("r62_tg_home_reopen_top")
        bannerAtTop("second visit")
        log("R62TOP_A PASS")
    }

    /** "Connecting to Telegram" alone, then Continue watching, then the banner above it. */
    @Test fun b_connectingThenSectionsStillOpensAtTheTop() {
        connecting = true
        show()
        settle(400)
        rule.runOnUiThread { connecting = false }
        settle(800)
        rule.runOnUiThread { late = true }
        settle(800)
        bannerAtTop("after connecting")
        log("R62TOP_B PASS")
    }

    /** A list the person scrolled is never pulled back. */
    @Test fun c_aScrolledListStaysWhereThePersonPutIt() {
        show()
        settle(400)
        rule.onNodeWithTag("tg_home").performTouchInput { swipeUp() }
        settle(400)
        rule.runOnUiThread { late = true }
        settle(800)
        val banner = top("r62_banner")
        log("scrolled: banner=$banner")
        assertFalse("a scrolled list isn't pulled back to the top (banner=$banner)", banner != null && banner >= (top("tg_home") ?: 0f) - 1f)
        log("R62TOP_C PASS")
    }
}
