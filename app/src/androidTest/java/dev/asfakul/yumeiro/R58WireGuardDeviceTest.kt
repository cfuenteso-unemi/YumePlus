/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.network.NetworkClient
import dev.asfakul.yumeiro.network.YuWireGuard
import dev.asfakul.yumeiro.ui.screens.settings.WireGuardSettingsCard
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

/**
 * r58 item 33 (network parity): bring-your-own WireGuard, end to end against a real WireGuard server.
 *
 * scripts/device-check.sh starts a kernel WireGuard peer on the CI host (10.66.66.1, UDP 51820, keys made for this run
 * only) with a small web server that only answers through the tunnel, and pushes the client config and a one-time
 * nonce to /data/local/tmp. It also lets Yumeiro start a VPN (appops ACTIVATE_VPN), which is what the user's tap on
 * Android's VPN screen does. The test reads both through the shell, never logs the config, and removes it at the end.
 */
@RunWith(AndroidJUnit4::class)
class R58WireGuardDeviceTest {
    @get:Rule val compose = createComposeRule()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val url = "http://10.66.66.1:8866/nonce.txt"

    private fun shell(cmd: String): String {
        val pfd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(cmd)
        return ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.readBytes().decodeToString() }
    }

    private fun fetch(client: OkHttpClient): String? = runCatching {
        client.newCall(Request.Builder().url(url).build()).execute().use { r -> if (r.isSuccessful) r.body.string().trim() else "HTTP ${r.code}" }
    }.onFailure { Log.i("R58Wg", "fetch failed: ${it.javaClass.simpleName}: ${it.message}") }.getOrNull()

    private fun quick() = NetworkClient.get(ctx).newBuilder().connectTimeout(4, TimeUnit.SECONDS).readTimeout(4, TimeUnit.SECONDS).retryOnConnectionFailure(false).build()

    private fun waitFor(nonce: String, ms: Long): String? {
        val end = System.currentTimeMillis() + ms
        var last: String? = null
        while (System.currentTimeMillis() < end) {
            last = fetch(quick())
            if (last == nonce) return last
            Thread.sleep(1_000)
        }
        return last
    }

    @After fun cleanUp() {
        runCatching { YuWireGuard.remove(ctx) }
        shell("rm -f /data/local/tmp/yu_wg.conf /data/local/tmp/yu_wg_nonce")
    }

    @Test fun tunnelReachesAServerOnlyThroughWireGuard() {
        val conf = shell("cat /data/local/tmp/yu_wg.conf")
        val nonce = shell("cat /data/local/tmp/yu_wg_nonce").trim()
        assertTrue("CI pushed a WireGuard config (scripts/device-check.sh)", "[Interface]" in conf && "[Peer]" in conf)
        assertTrue("CI pushed a nonce", nonce.length >= 16)

        // Before: the server is not reachable without the tunnel (so a pass below can only come through WireGuard).
        assertNull("the test server must not answer directly", fetch(quick())?.takeIf { it == nonce })

        // Save (sealed) and connect, as the screen does after Android's VPN consent.
        assertNull("config accepted", YuWireGuard.save(ctx, conf))
        assertNull("Yumeiro may start a VPN (appops ACTIVATE_VPN)", YuWireGuard.consentIntent(ctx))
        assertNull("tunnel up", YuWireGuard.connect(ctx))
        assertEquals(YuWireGuard.Phase.ON, YuWireGuard.status.value.phase)
        assertEquals("Yumeiro's shared client reaches the server through the tunnel", nonce, waitFor(nonce, 25_000))
        assertNotNull("a handshake with the server", YuWireGuard.lastHandshakeAgoMs())
        Log.i("R58Wg", "through tunnel OK, handshake ${YuWireGuard.lastHandshakeAgoMs()} ms ago")

        // The screen shows the saved server (never a key) and the live state; its switch turns the tunnel off.
        compose.setContent { dev.asfakul.yumeiro.ui.theme.MTPlayerTheme { WireGuardSettingsCard() } }
        compose.waitUntil(10_000) { runCatching { compose.onNodeWithTag("wg_summary").assertIsDisplayed() }.isSuccess }
        compose.waitUntil(10_000) { runCatching { compose.onNodeWithTag("toggle_wireguard").assertIsDisplayed() }.isSuccess }
        Thread.sleep(2_500)
        FirstRun.shot("r58_wireguard_on")
        compose.onNodeWithTag("toggle_wireguard").performClick()
        compose.waitUntil(10_000) { YuWireGuard.status.value.phase == YuWireGuard.Phase.OFF }
        compose.waitForIdle()

        // After: off again, the server is out of reach again.
        Thread.sleep(1_500)
        assertNull("after turning it off the server is out of reach", fetch(quick())?.takeIf { it == nonce })
        assertTrue("the switch remembers off", !YuWireGuard.isOn(ctx))
    }
}
