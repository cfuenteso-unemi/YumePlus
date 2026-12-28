/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.util.Log
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.backup.SecretsBackup
import dev.asfakul.yumeiro.diagnostics.Breakers
import dev.asfakul.yumeiro.discord.DiscordPresence
import dev.asfakul.yumeiro.online.OnlineSettings
import dev.asfakul.yumeiro.ui.screens.settings.DISCORD_TOS_TEXT
import dev.asfakul.yumeiro.ui.screens.settings.TrackingScreen
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * r76 DRP on a real Android runtime. A local WebSocket server plays Discord's gateway, so the whole path runs:
 * player input → debounce → gateway → op 3; pause clears; a dropped connection comes back with RESUME; the token
 * never reaches a backup or the log; the ToS notice shows the owner's exact text once per profile.
 * Log tag YuR76Drp; "R76_DRP PASS" per test.
 */
@RunWith(AndroidJUnit4::class)
class R76DiscordDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val rule = createComposeRule()
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val server = MockWebServer()
    private fun log(s: String) = Log.i("YuR76Drp", s)
    private val token = listOf("q".repeat(26), "w".repeat(6), "e".repeat(38)).joinToString(".") // made-up shape only

    private class Peer : WebSocketListener() {
        val frames = LinkedBlockingQueue<JSONObject>()
        val stamps = LinkedBlockingQueue<Long>()
        val opened = CountDownLatch(1)
        @Volatile var ws: WebSocket? = null
        /** While true, heartbeats get an ACK; false = the network silently drops (no FIN, no Close). */
        @Volatile var ackBeats = true
        override fun onOpen(webSocket: WebSocket, response: Response) { ws = webSocket; opened.countDown() }
        override fun onMessage(webSocket: WebSocket, text: String) {
            val o = JSONObject(text)
            if (o.optInt("op") == 3) stamps.put(System.currentTimeMillis())
            if (o.optInt("op") == 1 && ackBeats) webSocket.send("""{"op":11}""")
            frames.put(o)
        }
        val closed = CountDownLatch(1)
        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { closed.countDown(); webSocket.close(code, null) }
        fun next(op: Int, ms: Long = 10_000): JSONObject {
            val end = System.currentTimeMillis() + ms
            while (System.currentTimeMillis() < end) {
                val f = frames.poll(end - System.currentTimeMillis(), TimeUnit.MILLISECONDS) ?: break
                if (f.optInt("op") == op) return f
            }
            throw AssertionError("no op $op within $ms ms")
        }
    }

    private fun peer() = Peer().also { server.enqueue(MockResponse.Builder().webSocketUpgrade(it).build()) }

    private fun hello(p: Peer, intervalMs: Long = 45_000) {
        assertTrue("socket opened", p.opened.await(10, TimeUnit.SECONDS))
        p.ws!!.send("""{"op":10,"d":{"heartbeat_interval":$intervalMs}}""")
    }

    private fun reset() {
        DiscordPresence.init(context)
        DiscordPresence.signOut(context)
        context.getSharedPreferences(DiscordPresence.PREFS, Context.MODE_PRIVATE).edit().clear().commit()
        Breakers.resetForTest()
    }

    @After fun down() {
        runCatching { DiscordPresence.signOut(context) }
        runCatching { server.close() }
    }

    @Test fun presenceFollowsPlaybackAndResumesAfterADrop() {
        server.start()
        reset()
        DiscordPresence.gatewayUrl = server.url("/").toString().replace("http://", "ws://")
        val p1 = peer()
        DiscordPresence.signIn(context, token)
        DiscordPresence.watching("Frieren · S1 · E5", playing = true, positionMs = 60_000, durationMs = 1_440_000, live = false)
        hello(p1, intervalMs = 1_500)
        val id = p1.next(2).getJSONObject("d")
        assertEquals(token, id.getString("token"))
        p1.ws!!.send("""{"op":0,"t":"READY","s":1,"d":{"session_id":"dev-session","user":{"username":"neko"},"sessions":[{"status":"idle"}]}}""")
        val shown = p1.next(3).getJSONObject("d")
        val act = shown.getJSONArray("activities").getJSONObject(0)
        log("shown=$act status=${shown.getString("status")}")
        assertEquals("Watching — Frieren", act.getString("details"))
        assertEquals("S1 · E5", act.getString("state"))
        assertEquals("idle", shown.getString("status"))
        val end = System.currentTimeMillis() + 5_000
        while (DiscordPresence.ui.value.status != DiscordPresence.Status.CONNECTED && System.currentTimeMillis() < end) Thread.sleep(50)
        assertEquals(DiscordPresence.Status.CONNECTED, DiscordPresence.ui.value.status)

        // Changes: a new title shows; a pause clears; never more than one send a second.
        DiscordPresence.reading("One Piece", "Chapter 1100")
        assertEquals("Reading — One Piece", p1.next(3).getJSONObject("d").getJSONArray("activities").getJSONObject(0).getString("details"))
        DiscordPresence.clear("reader")
        DiscordPresence.watching("Frieren · S1 · E5", playing = false, positionMs = 61_000, durationMs = 1_440_000, live = false)
        assertEquals(0, p1.next(3).getJSONObject("d").getJSONArray("activities").length())
        val stamps = p1.stamps.toList()
        val gaps = stamps.zipWithNext { a, b -> b - a }
        log("op3 gaps=$gaps")
        assertTrue("≥ 1 s between sends: $gaps", gaps.all { it >= 1_000 })

        // A silent network drop (heartbeats stop being answered, nothing closes the socket) is noticed, the dead
        // socket is closed and never reused, and a new one RESUMEs on its own, no app restart, no 20 s hang.
        val p2 = peer()
        DiscordPresence.watching("Frieren · S1 · E6", playing = true, positionMs = 0, durationMs = 1_440_000, live = false)
        p1.next(3)
        val t0 = System.currentTimeMillis()
        p1.ackBeats = false
        hello(p2)
        val resume = p2.next(6).getJSONObject("d")
        log("resumed after ${System.currentTimeMillis() - t0} ms: session=${resume.getString("session_id")}")
        assertEquals("dev-session", resume.getString("session_id"))
        assertTrue("came back within 20 s", System.currentTimeMillis() - t0 < 20_000)
        assertTrue("the dead socket got a Close frame", p1.closed.await(5, TimeUnit.SECONDS))
        p2.ws!!.send("""{"op":0,"t":"RESUMED","s":3,"d":{}}""")
        assertEquals("Watching — Frieren", p2.next(3).getJSONObject("d").getJSONArray("activities").getJSONObject(0).getString("details"))
        DiscordPresence.clear("video")
        log("R76_DRP PASS presence")
    }

    @Test fun tokenNeverInBackupOrLog() {
        reset()
        OnlineSettings.init(context)
        OnlineSettings.setSecret(context, DiscordPresence.TOKEN, token)
        val backup = SecretsBackup.collect(context).toString()
        assertFalse("token in backup", backup.contains(token))
        assertFalse("discord name in backup", backup.contains("discord_token"))
        val logcat = Runtime.getRuntime().exec(arrayOf("logcat", "-d")).inputStream.bufferedReader().use { it.readText() }
        assertFalse("token in logcat", logcat.contains(token))
        DiscordPresence.signOut(context)
        assertTrue("sign-out forgets the token", OnlineSettings.secret(DiscordPresence.TOKEN).isNullOrBlank())
        log("R76_DRP PASS secrets")
    }

    @Test fun noticeShowsOnceWithTheOwnersText() {
        reset()
        rule.setContent { MTPlayerTheme { TrackingScreen(onBack = {}) } }
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("tracker_anilist", true).fetchSemanticsNodes().isNotEmpty() }
        runCatching { rule.onAllNodes(androidx.compose.ui.test.hasScrollAction(), true).onFirst().performScrollToNode(hasTestTag("discord_presence_toggle")) }
        rule.waitForIdle()
        assertTrue("Discord card", rule.onAllNodesWithTag("tracker_discord", true).fetchSemanticsNodes().isNotEmpty())
        assertTrue("ToS note", rule.onAllNodesWithTag("discord_tos_note", true).fetchSemanticsNodes().isNotEmpty())
        rule.onNodeWithTag("discord_presence_toggle", true).performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("discord_tos_text", true).fetchSemanticsNodes().isNotEmpty() }
        val shownText = rule.onNodeWithTag("discord_tos_text", true).fetchSemanticsNode().config
            .getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.joinToString("") { it.text }
        assertEquals(DISCORD_TOS_TEXT, shownText)
        FirstRun.shot("r76_drp_tos_notice")
        rule.onNodeWithTag("discord_tos_cancel", true).performClick()
        rule.waitForIdle()
        assertFalse("Cancel keeps it off", DiscordPresence.enabled.value)
        assertFalse("Cancel doesn't count as read", DiscordPresence.warned(context))
        rule.onNodeWithTag("discord_presence_toggle", true).performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("discord_tos_accept", true).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("discord_tos_accept", true).performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("discord_login_page", true).fetchSemanticsNodes().isNotEmpty() }
        assertTrue("read once per profile", DiscordPresence.warned(context))
        FirstRun.shot("r76_drp_login_page")
        log("R76_DRP PASS notice")
    }
}
