/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.discord

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject

/**
 * r76 DRP (owner decision 26 Dec 2026: own gateway client, no SDK, no application id): the part of the Discord
 * Gateway that Rich Presence needs — HELLO, IDENTIFY, HEARTBEAT, RESUME and PRESENCE_UPDATE — on the app's existing
 * OkHttp WebSocket and org.json. Written for Yumeiro, nothing vendored.
 *
 * Every piece of state lives on one serial dispatcher; OkHttp callbacks only post into it, tagged with the socket
 * generation so a late callback from a dead socket is ignored. A dead socket is never reused: on any failure the
 * client sends a Close frame, stops the heartbeat, drops the socket and reports [State.CLOSED]; the caller decides
 * when to connect again (backoff and circuit breaker live in [DiscordPresence]). The session id and sequence are
 * kept so the next connect RESUMEs; they are dropped when Discord says the session can't be resumed.
 *
 * The token is only ever put in the IDENTIFY / RESUME frame sent to [url]; it is never logged or put in an error.
 */
// The gateway protocol is one small state machine; its steps stay separate so each one reads (and tests) on its own.
@Suppress("TooManyFunctions", "LongParameterList")
@OptIn(ExperimentalCoroutinesApi::class)
class DiscordGateway(
    private val http: OkHttpClient,
    private val token: () -> String?,
    private val onState: (State, Reason?) -> Unit,
    private val url: String = URL,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1)),
    private val clock: () -> Long = System::currentTimeMillis,
    private val helloTimeoutMs: Long = HELLO_TIMEOUT_MS,
) {
    enum class State { IDLE, CONNECTING, READY, CLOSED, AUTH_FAILED }

    /** Why the gateway closed; shown in Settings in plain words, never with the token. */
    enum class Reason { UNREACHABLE, NO_HELLO, MISSED_HEARTBEAT, SERVER_CLOSED, RECONNECT_ASKED, INVALID_SESSION, AUTH }

    @Volatile var state: State = State.IDLE
        private set
    @Volatile var user: String? = null
        private set

    private var socket: WebSocket? = null
    private var generation = 0
    private var seq: Int? = null
    private var sessionId: String? = null
    private var resumeUrl: String? = null
    private var heartbeat: Job? = null
    private var helloWait: Job? = null
    private var acked = true
    /** Last activity asked for (null = nothing asked yet; [CLEAR] = no activity). Re-sent after READY/RESUMED. */
    private var wanted: JSONObject? = null
    /** The person's own status from READY (online / idle / dnd / invisible): a presence update never changes it. */
    private var status = "online"
    private val sentAt = ArrayDeque<Long>()
    private var retryPresence: Job? = null

    /** Opens a socket unless one is open or opening. */
    fun connect() { scope.launch { if (state != State.CONNECTING && state != State.READY) open() } }

    /** Closes for good (sign-out / disable / profile switch): session forgotten, nothing reconnects. */
    fun close() { scope.launch { teardown(1000); forgetSession(); setState(State.IDLE, null) } }

    /** [activity] is one activity built by [PresenceRules]; null clears it. */
    fun presence(activity: JSONObject?) {
        scope.launch {
            wanted = activity ?: CLEAR
            if (state == State.READY) sendPresence()
        }
    }

    private fun open() {
        val t = token()
        if (t.isNullOrBlank()) { setState(State.AUTH_FAILED, Reason.AUTH); return }
        teardown(1000)
        val gen = ++generation
        acked = true
        setState(State.CONNECTING, null)
        val target = if (sessionId != null) resumeUrl ?: url else url
        val request = Request.Builder().url(withQuery(target)).build()
        socket = http.newWebSocket(request, object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) { scope.launch { if (gen == generation) onFrame(text) } }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { scope.launch { if (gen == generation) onServerClose(code) } }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { scope.launch { if (gen == generation) onServerClose(code) } }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                scope.launch { if (gen == generation) fail(Reason.UNREACHABLE) }
            }
        })
        helloWait = scope.launch { delay(helloTimeoutMs); if (gen == generation && heartbeat == null) fail(Reason.NO_HELLO) }
    }

    private fun onFrame(text: String) {
        val o = runCatching { JSONObject(text) }.getOrNull() ?: return
        if (!o.isNull("s")) seq = o.optInt("s")
        when (o.optInt("op", -1)) {
            OP_HELLO -> hello(o.optJSONObject("d")?.optLong("heartbeat_interval") ?: 0L)
            OP_HEARTBEAT_ACK -> acked = true
            OP_HEARTBEAT -> send(beat())
            OP_RECONNECT -> fail(Reason.RECONNECT_ASKED)
            OP_INVALID_SESSION -> {
                if (!o.optBoolean("d")) forgetSession()
                fail(Reason.INVALID_SESSION)
            }
            OP_DISPATCH -> dispatch(o.optString("t"), o.optJSONObject("d"))
        }
    }

    private fun hello(intervalMs: Long) {
        helloWait?.cancel(); helloWait = null
        if (intervalMs <= 0) { fail(Reason.NO_HELLO); return }
        val gen = generation
        heartbeat = scope.launch {
            while (isActive && gen == generation) {
                delay(intervalMs)
                if (!acked) { fail(Reason.MISSED_HEARTBEAT); return@launch }
                acked = false
                send(beat())
            }
        }
        val t = token() ?: run { fail(Reason.AUTH); return }
        val sid = sessionId
        val s = seq
        send(if (sid != null && s != null) resume(t, sid, s) else identify(t))
    }

    private fun dispatch(type: String, d: JSONObject?) {
        when (type) {
            "READY" -> {
                sessionId = d?.optString("session_id")?.takeIf { it.isNotBlank() }
                resumeUrl = d?.optString("resume_gateway_url")?.takeIf { it.startsWith("wss://") }
                status = PresenceRules.ownStatus(d)
                user = d?.optJSONObject("user")?.let { u -> u.optString("global_name").takeIf { it.isNotBlank() && it != "null" } ?: u.optString("username") }
                ready()
            }
            "RESUMED" -> ready()
        }
    }

    private fun ready() {
        setState(State.READY, null)
        if (wanted != null) sendPresence()
    }

    private fun onServerClose(code: Int) {
        when (code) {
            AUTH_FAILED -> { forgetSession(); teardown(1000); setState(State.AUTH_FAILED, Reason.AUTH) }
            in NO_RESUME -> { forgetSession(); fail(Reason.SERVER_CLOSED) }
            else -> fail(Reason.SERVER_CLOSED)
        }
    }

    /** Never reuse a dead gateway: Close frame, heartbeat stopped, socket dropped, CLOSED reported. */
    private fun fail(reason: Reason) {
        if (state == State.AUTH_FAILED) return
        teardown(4000) // 4000 keeps the session resumable on Discord's side
        setState(State.CLOSED, reason)
    }

    private fun teardown(code: Int) {
        generation++
        heartbeat?.cancel(); heartbeat = null
        helloWait?.cancel(); helloWait = null
        retryPresence?.cancel(); retryPresence = null
        socket?.let { s -> runCatching { if (!s.close(code, null)) s.cancel() } }
        socket = null
    }

    private fun forgetSession() { sessionId = null; resumeUrl = null; seq = null }

    @Suppress("ReturnCount")
    private fun sendPresence() {
        val d = wanted ?: return
        // Discord allows 120 gateway events a minute; heartbeats need room too, so presence stops at [PRESENCE_BUDGET].
        val now = clock()
        while (sentAt.isNotEmpty() && now - sentAt.first() >= 60_000) sentAt.removeFirst()
        if (sentAt.size >= PRESENCE_BUDGET) {
            val wait = 60_000 - (now - sentAt.first()) + 50
            if (retryPresence?.isActive != true) retryPresence = scope.launch { delay(wait); if (state == State.READY) sendPresence() }
            return
        }
        // At most one presence a second on the wire (owner spec). The first send after READY/RESUMED is not gated by
        // DiscordPresence's own gap, so the gap is enforced here, at the socket; the newest wanted activity is sent.
        val sinceLast = if (sentAt.isEmpty()) MIN_GAP_MS else now - sentAt.last()
        if (sinceLast < MIN_GAP_MS) {
            if (retryPresence?.isActive != true) retryPresence = scope.launch { delay(MIN_GAP_MS - sinceLast + GAP_MARGIN_MS); if (state == State.READY) sendPresence() }
            return
        }
        sentAt.addLast(now)
        send(JSONObject().put("op", OP_PRESENCE).put("d", PresenceRules.presence(d.takeUnless { it === CLEAR }, status)))
    }

    private fun send(o: JSONObject) { runCatching { socket?.send(o.toString()) } }

    private fun beat() = JSONObject().put("op", OP_HEARTBEAT).put("d", seq ?: JSONObject.NULL)

    private fun identify(t: String) = JSONObject().put("op", OP_IDENTIFY).put(
        "d",
        JSONObject().put("token", t).put("compress", false).put("large_threshold", 50)
            .put("properties", JSONObject().put("os", "Android").put("browser", "Discord Android").put("device", "Yumeiro")),
    )

    private fun resume(t: String, sid: String, s: Int) =
        JSONObject().put("op", OP_RESUME).put("d", JSONObject().put("token", t).put("session_id", sid).put("seq", s))

    private fun setState(s: State, reason: Reason?) {
        state = s
        runCatching { onState(s, reason) }
    }

    companion object {
        const val URL = "wss://gateway.discord.gg"
        const val HELLO_TIMEOUT_MS = 5_000L
        const val PRESENCE_BUDGET = 100
        const val MIN_GAP_MS = 1_000L
        /** Millisecond clocks round; a small margin keeps every gap on the wire at or over [MIN_GAP_MS]. */
        const val GAP_MARGIN_MS = 25L
        const val OP_DISPATCH = 0
        const val OP_HEARTBEAT = 1
        const val OP_IDENTIFY = 2
        const val OP_PRESENCE = 3
        const val OP_RESUME = 6
        const val OP_RECONNECT = 7
        const val OP_INVALID_SESSION = 9
        const val OP_HELLO = 10
        const val OP_HEARTBEAT_ACK = 11
        const val AUTH_FAILED = 4004
        /** Close codes after which the session can't be resumed (bad sequence, session timed out, sharding, version, intents). */
        val NO_RESUME = setOf(4007, 4009, 4010, 4011, 4012, 4013, 4014)
        private val CLEAR = JSONObject()

        /** Pure: the gateway address with the version and encoding Discord expects. */
        fun withQuery(base: String): String = base.substringBefore('?').trimEnd('/') + "/?v=10&encoding=json"
    }
}
