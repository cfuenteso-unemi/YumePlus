/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.discord

import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * r76 DRP: the gateway against a real local WebSocket server (no mocks of OkHttp): 5 s HELLO timeout, IDENTIFY →
 * READY → op 3 with the person's own status, a missed heartbeat kills the socket, RESUME on the next connect,
 * 4004 = signed out, and the token is never part of any state the app reports.
 */
@RunWith(RobolectricTestRunner::class)
class DiscordGatewayTest {
    private val server = MockWebServer()
    private val http = OkHttpClient.Builder().readTimeout(0, TimeUnit.MILLISECONDS).build()
    private val states = CopyOnWriteArrayList<Pair<DiscordGateway.State, DiscordGateway.Reason?>>()
    private val token = listOf("x".repeat(26), "y".repeat(6), "z".repeat(38)).joinToString(".") // made-up shape only, built at run time

    /** One server-side socket: what the app sent, and a handle to answer. */
    private class Peer : WebSocketListener() {
        val frames = LinkedBlockingQueue<JSONObject>()
        val closes = LinkedBlockingQueue<Int>()
        @Volatile var ws: WebSocket? = null
        val opened = java.util.concurrent.CountDownLatch(1)
        override fun onOpen(webSocket: WebSocket, response: Response) { ws = webSocket; opened.countDown() }
        override fun onMessage(webSocket: WebSocket, text: String) { frames.put(JSONObject(text)) }
        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { closes.put(code); webSocket.close(code, null) }
        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { closes.put(-1) }
        fun send(o: String) = ws!!.send(o)
        fun next(op: Int, ms: Long = 3_000): JSONObject {
            val end = System.currentTimeMillis() + ms
            while (System.currentTimeMillis() < end) {
                val f = frames.poll(end - System.currentTimeMillis(), TimeUnit.MILLISECONDS) ?: break
                if (f.optInt("op") == op) return f
            }
            throw AssertionError("no op $op")
        }
    }

    private fun peer(): Peer = Peer().also { server.enqueue(MockResponse.Builder().webSocketUpgrade(it).build()) }

    private fun gateway(helloMs: Long = 5_000) = DiscordGateway(
        http, token = { token }, onState = { s, r -> states.add(s to r) },
        url = server.url("/").toString().replace("http://", "ws://"), helloTimeoutMs = helloMs,
    )

    private fun waitFor(ms: Long = 3_000, ok: () -> Boolean) {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) { if (ok()) return; Thread.sleep(20) }
        throw AssertionError("timed out; states=$states")
    }

    private fun ready(p: Peer, interval: Long = 60_000, status: String = "dnd") {
        assertTrue(p.opened.await(3, TimeUnit.SECONDS))
        p.send("""{"op":10,"d":{"heartbeat_interval":$interval}}""")
        val id = p.next(2)
        assertEquals(token, id.getJSONObject("d").getString("token"))
        p.send("""{"op":0,"t":"READY","s":1,"d":{"session_id":"abc","resume_gateway_url":"ws://example.invalid","user":{"username":"neko","global_name":null},"sessions":[{"status":"$status"}]}}""")
    }

    @Before fun up() = server.start()
    @After fun down() = server.close()

    @Test fun noHelloClosesWithinTheTimeoutAndNeverHangs() {
        val p = peer()
        val g = gateway(helloMs = 400)
        val t0 = System.currentTimeMillis()
        g.connect()
        waitFor { states.any { it.first == DiscordGateway.State.CLOSED } }
        assertTrue(System.currentTimeMillis() - t0 < 2_000)
        assertEquals(DiscordGateway.Reason.NO_HELLO, states.last().second)
        assertNotNull("a Close frame was sent", p.closes.poll(3, TimeUnit.SECONDS))
    }

    @Test fun identifyReadyThenPresenceWithOwnStatus() {
        val p = peer()
        val g = gateway()
        g.presence(PresenceRules.activity(PresenceRules.Now(PresenceRules.Kind.WATCHING, "Frieren · E5"), PresenceRules.Options()))
        g.connect()
        ready(p)
        waitFor { g.state == DiscordGateway.State.READY }
        assertEquals("neko", g.user)
        val op3 = p.next(3).getJSONObject("d")
        assertEquals("dnd", op3.getString("status"))
        assertEquals("Watching — Frieren", op3.getJSONArray("activities").getJSONObject(0).getString("details"))
        g.presence(null)
        assertEquals(0, p.next(3).getJSONObject("d").getJSONArray("activities").length())
        assertFalse(states.toString().contains(token))
    }

    @Test fun neverMoreThanOnePresenceASecondOnTheWire() {
        val p = peer()
        val g = gateway()
        g.presence(PresenceRules.activity(PresenceRules.Now(PresenceRules.Kind.WATCHING, "Frieren · E5"), PresenceRules.Options()))
        g.connect()
        ready(p)
        p.next(3)
        val t0 = System.currentTimeMillis()
        g.presence(PresenceRules.activity(PresenceRules.Now(PresenceRules.Kind.WATCHING, "Frieren · E6"), PresenceRules.Options()))
        g.presence(PresenceRules.activity(PresenceRules.Now(PresenceRules.Kind.WATCHING, "Frieren · E7"), PresenceRules.Options()))
        val next = p.next(3).getJSONObject("d").getJSONArray("activities").getJSONObject(0)
        assertTrue("waited for the 1 s gap", System.currentTimeMillis() - t0 >= 900)
        assertEquals("only the newest is sent", "E7", next.getString("state"))
    }

    @Test fun missedHeartbeatKillsTheSocketAndTheNextConnectResumes() {
        val p = peer()
        val g = gateway()
        g.connect()
        ready(p, interval = 150)
        waitFor { g.state == DiscordGateway.State.READY }
        p.next(1) // a heartbeat arrives; it is never acknowledged
        waitFor { g.state == DiscordGateway.State.CLOSED }
        assertEquals(DiscordGateway.Reason.MISSED_HEARTBEAT, states.last().second)
        assertNotNull(p.closes.poll(3, TimeUnit.SECONDS))
        val p2 = peer() // READY gave a ws:// resume URL: only wss:// is trusted, so the base address is used
        g.connect()
        assertTrue(p2.opened.await(3, TimeUnit.SECONDS))
        p2.send("""{"op":10,"d":{"heartbeat_interval":60000}}""")
        val resume = p2.next(6).getJSONObject("d")
        assertEquals("abc", resume.getString("session_id"))
        assertEquals(1, resume.getInt("seq"))
        p2.send("""{"op":0,"t":"RESUMED","s":2,"d":{}}""")
        waitFor { g.state == DiscordGateway.State.READY }
    }

    @Test fun rejectedTokenIsAuthFailedNotARetryLoop() {
        val p = peer()
        val g = gateway()
        g.connect()
        assertTrue(p.opened.await(3, TimeUnit.SECONDS))
        p.send("""{"op":10,"d":{"heartbeat_interval":60000}}""")
        p.next(2)
        p.ws!!.close(4004, "Authentication failed.")
        waitFor { g.state == DiscordGateway.State.AUTH_FAILED }
        assertEquals(DiscordGateway.Reason.AUTH, states.last().second)
    }

    @Test fun gatewayAddressCarriesVersionAndEncoding() {
        assertEquals("wss://gateway.discord.gg/?v=10&encoding=json", DiscordGateway.withQuery("wss://gateway.discord.gg"))
        assertEquals("wss://x.discord.gg/?v=10&encoding=json", DiscordGateway.withQuery("wss://x.discord.gg/?v=9"))
    }
}
