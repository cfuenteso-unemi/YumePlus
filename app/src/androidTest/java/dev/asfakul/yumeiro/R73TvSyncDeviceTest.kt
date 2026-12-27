/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.util.Log
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.ExtensionManager
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.net.HttpURLConnection
import java.net.URL

/**
 * r73 item 57 (StreamLah #6 item 2): a TV keeps the phone's extensions by QR pairing on the home network.
 *  a. Settings › Sync opens: on a TV it shows the QR and its code; on a phone the photo / picture / paste ways in.
 *  b. a phone's sealed message (the code's key) reaches the TV's listener on this device: the TV installs the
 *     extension it lacks (Internet Archive, a real download from its repository) and copies its setting;
 *  c. a wrong key is refused (401) and the same message sent again is refused (409);
 *  d. the phone removes it: the TV removes it too;
 *  e. phone only: pasting the code and Pair saves the TV and sends at once (row "Up to date").
 * The sync classes are reached by reflection, so this compiles on a build without them (fail-before).
 * Log tag R73SY: R73SY_RESULT <part> PASS.
 */
@RunWith(AndroidJUnit4::class)
class R73TvSyncDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("R73SY", s)
    private fun has(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun text(tag: String) = runCatching {
        rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().firstOrNull()?.config?.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }
    }.getOrNull()
    private val settingKey = "yu_r73_sync/probe"

    private fun obj(name: String): Any = Class.forName(name).getField("INSTANCE").get(null)
    private val sync get() = obj("dev.asfakul.yumeiro.sync.TvSync")
    private val tv get() = obj("dev.asfakul.yumeiro.sync.TvSyncLink\$Tv")
    private fun call(o: Any, name: String, vararg a: Any?): Any? = o.javaClass.methods.first { it.name == name && it.parameterTypes.size == a.size }.invoke(o, *a)

    private fun installed(): Boolean = ExtensionManager.state.value.installed.any { it.key == ExtensionManager.DEFAULT_KEY }

    /** The phone's message, sealed as the phone does it. */
    private fun message(key: ByteArray, seq: Long, withExt: Boolean): ByteArray {
        val extC = Class.forName("dev.asfakul.yumeiro.sync.TvSync\$Ext").constructors.first { it.parameterTypes.size == 7 }
        val stateC = Class.forName("dev.asfakul.yumeiro.sync.TvSync\$State").constructors.first { it.parameterTypes.size == 5 }
        val exts = if (withExt) listOf(extC.newInstance(ExtensionManager.DEFAULT_KEY, ExtensionManager.DEFAULT_REPO, ExtensionManager.DEFAULT_INTERNAL_NAME, "Internet Archive", "", true, false)) else emptyList()
        val state = stateC.newInstance(seq, "Test phone", listOf(ExtensionManager.DEFAULT_REPO), exts, mapOf(settingKey to "\"from phone $seq\""))
        val json = call(sync, "toJson", state) as String
        return call(sync, "seal", key, json.toByteArray()) as ByteArray
    }

    private fun post(port: Int, body: ByteArray): Int {
        val c = URL("http://127.0.0.1:$port/yumeiro-sync").openConnection() as HttpURLConnection
        c.connectTimeout = 5_000; c.readTimeout = 15_000; c.requestMethod = "POST"; c.doOutput = true
        c.setFixedLengthStreamingMode(body.size)
        c.outputStream.use { it.write(body) }
        return c.responseCode.also { c.disconnect() }
    }

    private fun setting(): String? = ctx.getSharedPreferences("rebuild_preference", Context.MODE_PRIVATE).getString(settingKey, null)

    @After fun tearDown() {
        runCatching { if (installed()) runBlocking { ExtensionManager.uninstall(ctx, ExtensionManager.DEFAULT_KEY) } }
        ctx.getSharedPreferences("rebuild_preference", Context.MODE_PRIVATE).edit().remove(settingKey).commit()
        ctx.getSharedPreferences("yu_phone_sync", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test fun tvKeepsThePhonesExtensions() {
        FirstRun.grant()
        FirstRun.toTabs(rule)
        runBlocking { ExtensionManager.ensureLoaded(ctx); if (installed()) ExtensionManager.uninstall(ctx, ExtensionManager.DEFAULT_KEY) }
        ctx.getSharedPreferences("rebuild_preference", Context.MODE_PRIVATE).edit().remove(settingKey).commit()

        // a. the page
        FirstRun.dismissPrompts(rule)
        FirstRun.openSettingsCategory(rule, "sync")
        assertTrue("Settings › Sync page · ${FirstRun.onScreen(rule)}", runCatching { rule.waitUntil(15_000) { has("settings_page_sync") }; true }.getOrDefault(false))
        if (Edition.isTv) {
            assertTrue("the TV shows the QR · ${FirstRun.onScreen(rule)}", runCatching { rule.waitUntil(15_000) { has("sync_tv_qr") }; true }.getOrDefault(false))
            val shown = text("sync_tv_code")
            log("tv code shown: ${shown?.take(30)}…")
            assertTrue("the code under the QR is a pairing code: $shown", call(sync, "parse", shown) != null)
            assertTrue("its status line", has("sync_tv_status"))
        } else {
            assertTrue("the phone offers a photo of the code · ${FirstRun.onScreen(rule)}", has("sync_scan_photo"))
            assertTrue("a picture", has("sync_scan_pick"))
            assertTrue("and pasting it", has("sync_code_field"))
        }
        FirstRun.shot("r73_sync_page")
        log("R73SY_RESULT a PASS")

        // b. a message from the phone
        val code = call(tv, "codeForTest", ctx) as String
        val parsed = call(sync, "parse", code)!!
        val port = parsed.javaClass.getMethod("getPort").invoke(parsed) as Int
        val key = parsed.javaClass.getMethod("getKey").invoke(parsed) as ByteArray
        val seq = System.currentTimeMillis()
        assertEquals("the TV takes the phone's message", 202, post(port, message(key, seq, true)))
        assertTrue("the TV installed Internet Archive", runCatching { rule.waitUntil(120_000) { installed() }; true }.getOrDefault(false))
        assertTrue("and copied the setting (${setting()})", runCatching { rule.waitUntil(10_000) { setting() == "\"from phone $seq\"" }; true }.getOrDefault(false))
        log("R73SY_RESULT b PASS")

        // c. refused
        assertEquals("a wrong key is refused", 401, post(port, message(ByteArray(32) { 9 }, seq + 5, true)))
        assertEquals("the same message again is refused", 409, post(port, message(key, seq, true)))
        log("R73SY_RESULT c PASS")

        // d. removed on the phone
        assertEquals(202, post(port, message(key, seq + 10, false)))
        assertTrue("the TV removed it too", runCatching { rule.waitUntil(30_000) { !installed() }; true }.getOrDefault(false))
        log("R73SY_RESULT d PASS")

        // e. pairing on a phone with the pasted code
        if (!Edition.isTv) {
            rule.onAllNodesWithTag("sync_code_field", true)[0].performTextInput(code)
            rule.waitForIdle()
            rule.onAllNodesWithTag("sync_pair_go", true)[0].performClick()
            assertTrue("a paired TV row · ${FirstRun.onScreen(rule)}", runCatching { rule.waitUntil(20_000) { has("sync_tv_row_0") }; true }.getOrDefault(false))
            assertTrue("sent at once: ${text("sync_tv_state_0")}", runCatching { rule.waitUntil(20_000) { text("sync_tv_state_0")?.contains("Up to date") == true }; true }.getOrDefault(false))
            FirstRun.shot("r73_sync_paired")
            rule.onAllNodesWithTag("sync_remove_0", true)[0].performClick()
            assertTrue("removed", runCatching { rule.waitUntil(5_000) { !has("sync_tv_row_0") }; true }.getOrDefault(false))
            log("R73SY_RESULT e PASS")
        }
        log("RESULT PASS")
    }
}
