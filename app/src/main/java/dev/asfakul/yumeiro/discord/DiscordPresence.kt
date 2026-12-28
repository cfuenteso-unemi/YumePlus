/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.discord

import android.content.Context
import dev.asfakul.yumeiro.data.model.PlaybackState
import dev.asfakul.yumeiro.diagnostics.Backoff
import dev.asfakul.yumeiro.diagnostics.Breakers
import dev.asfakul.yumeiro.diagnostics.CircuitBreaker
import dev.asfakul.yumeiro.network.NetworkClient
import dev.asfakul.yumeiro.online.OnlineSettings
import dev.asfakul.yumeiro.player.BackgroundPlaybackWatch
import dev.asfakul.yumeiro.security.Privacy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * r76 DRP (owner decision: Kizzy-style, no SDK, no application id): shows what this profile is watching, reading or
 * listening to on the person's own Discord account. Off until they turn it on, read the ToS notice and sign in. The
 * session token lives only in the encrypted secrets store of this profile ([OnlineSettings.setSecret]), is never
 * logged and never goes into a backup ([dev.asfakul.yumeiro.backup.SecretsBackup.neverBackedUp]). Updates are
 * debounced (500 ms) and sent at most once a second; failures go through the PRESENCE circuit breaker and never
 * crash anything. While media plays, the app's media service keeps the process (and so the socket) alive.
 */
@Suppress("TooManyFunctions") // one facade: settings, inputs, the send loop and the connection reactions
@OptIn(ExperimentalCoroutinesApi::class)
object DiscordPresence {
    enum class Status { OFF, SIGNED_OUT, IDLE, CONNECTING, CONNECTED, RECONNECTING, PAUSED, AUTH_FAILED }

    data class Ui(val status: Status = Status.OFF, val user: String? = null, val reason: DiscordGateway.Reason? = null)

    const val PREFS = "discord_presence"
    const val TOKEN = "discord_token"
    const val USER = "discord_user"
    private const val KEY = "discord"
    private const val DEBOUNCE_MS = 500L
    private const val MIN_GAP_MS = 1_000L
    private const val IDLE_CLOSE_MS = 60_000L
    private const val SEEK_JUMP_MS = 3_000L

    private val _ui = MutableStateFlow(Ui())
    val ui: StateFlow<Ui> = _ui.asStateFlow()
    private val _enabled = MutableStateFlow(false)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()
    private val _options = MutableStateFlow(PresenceRules.Options())
    val options: StateFlow<PresenceRules.Options> = _options.asStateFlow()

    /** source ("video", "music", "reader") → (when it was set, what it is). The newest one shows. */
    private val sources = ConcurrentHashMap<String, Pair<Long, PresenceRules.Now>>()
    private val wake = MutableStateFlow(0L)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))
    @Volatile private var app: Context? = null
    private var gateway: DiscordGateway? = null
    private var lastSent: String? = null
    private var lastSentAt = 0L
    private var retries = 0
    private var retryJob: Job? = null
    private var idleJob: Job? = null
    private var musicKey: String? = null
    private var musicStart = 0L

    /** Device tests point this at a local server; the app always uses Discord's gateway. */
    @androidx.annotation.VisibleForTesting internal var gatewayUrl = DiscordGateway.URL

    private val breaker get() = Breakers.of(CircuitBreaker.Kind.PRESENCE)

    /** From Application.onCreate: reads its settings on a background thread (no main-thread disk read). */
    fun install(context: Context) {
        val c = context.applicationContext ?: context
        scope.launch(Dispatchers.IO) { runCatching { init(c) } }
    }

    fun init(context: Context) {
        if (app != null) return
        synchronized(this) {
            if (app != null) return
            val c = context.applicationContext ?: context
            OnlineSettings.init(c)
            load(c)
            app = c
        }
        scope.launch { wake.collectLatest { delay(DEBOUNCE_MS); evaluate() } }
        scope.launch { BackgroundPlaybackWatch.state.collect { music(it) } }
        scope.launch { Privacy.incognito.collect { poke() } }
    }

    private fun load(c: Context) {
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _enabled.value = p.getBoolean("enabled", false)
        _options.value = PresenceRules.Options(
            watching = p.getBoolean("watching", true),
            reading = p.getBoolean("reading", true),
            listening = p.getBoolean("listening", true),
            browsing = p.getBoolean("browsing", true),
            progress = p.getBoolean("progress", true),
            numbers = p.getBoolean("numbers", true),
        )
        _ui.value = baseUi()
    }

    fun signedIn(): Boolean = !OnlineSettings.secret(TOKEN).isNullOrBlank()

    /** The ToS notice is shown once per profile. */
    fun warned(context: Context): Boolean = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("warned", false)
    fun markWarned(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("warned", true).apply()

    fun setEnabled(context: Context, on: Boolean) {
        init(context)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("enabled", on).apply()
        _enabled.value = on
        if (!on) scope.launch { shut() }
        poke()
    }

    fun setOptions(context: Context, o: PresenceRules.Options) {
        init(context)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("watching", o.watching).putBoolean("reading", o.reading).putBoolean("listening", o.listening).putBoolean("browsing", o.browsing)
            .putBoolean("progress", o.progress).putBoolean("numbers", o.numbers).apply()
        _options.value = o
        poke()
    }

    /** Called by the sign-in page with a token that passed [TokenRules.looksValid]. */
    fun signIn(context: Context, token: String) {
        init(context)
        OnlineSettings.setSecret(context, TOKEN, token)
        breaker.reset()
        retries = 0
        setEnabled(context, true)
    }

    /** Signing out or turning the feature off for good forgets the session token. */
    fun signOut(context: Context) {
        init(context)
        scope.launch { shut() }
        OnlineSettings.setSecret(context, TOKEN, null)
        OnlineSettings.setSecret(context, USER, null)
        setEnabled(context, false)
    }

    /** The Settings "Reconnect" button. */
    fun reconnect() {
        breaker.reset()
        retries = 0
        scope.launch { retryJob?.cancel(); gateway?.connect() ?: evaluate() }
        poke()
    }

    // --- inputs ---

    fun watching(title: String, playing: Boolean, positionMs: Long, durationMs: Long, live: Boolean) {
        val now = System.currentTimeMillis()
        val start = if (live) null else now - positionMs.coerceAtLeast(0)
        val end = if (live || durationMs <= 0 || start == null) null else start + durationMs
        set("video", PresenceRules.Now(PresenceRules.Kind.WATCHING, title, playing = playing, startMs = start ?: now, endMs = end))
    }

    fun reading(title: String, chapter: String?) {
        set("reader", PresenceRules.Now(PresenceRules.Kind.READING, title, line = chapter, startMs = System.currentTimeMillis()))
    }

    /** The in-app browser (Websites, Reddit): only the site's name is ever shared. */
    fun browsing(url: String?) {
        val site = PresenceRules.siteName(url)
        if (site == null) clear("web") else set("web", PresenceRules.Now(PresenceRules.Kind.BROWSING, site, startMs = sources["web"]?.second?.takeIf { it.title == site }?.startMs ?: System.currentTimeMillis()))
    }

    /** YouTube Shorts: one clip after another, so only the clip's title (no timer). */
    fun shorts(title: String, playing: Boolean) =
        set("shorts", PresenceRules.Now(PresenceRules.Kind.WATCHING, title, playing = playing))

    fun clear(source: String) {
        if (sources.remove(source) != null) poke()
    }

    private fun set(source: String, now: PresenceRules.Now) {
        sources[source] = System.nanoTime() to now
        poke()
    }

    private fun music(s: PlaybackState) {
        val t = s.currentTrack
        if (t == null) { musicKey = null; clear("music"); return }
        val start = System.currentTimeMillis() - s.currentPositionMs.coerceAtLeast(0)
        val key = t.id + "|" + s.isPlaying
        if (key == musicKey && abs(start - musicStart) < SEEK_JUMP_MS) return
        musicKey = key
        musicStart = start
        val dur = if (s.durationMs > 0) s.durationMs else t.durationMs
        set("music", PresenceRules.Now(PresenceRules.Kind.LISTENING, t.title, line = t.artist.takeIf { it.isNotBlank() && it != "<unknown>" },
            playing = s.isPlaying, startMs = start, endMs = if (dur > 0) start + dur else null))
    }

    private fun poke() = wake.update { it + 1 }

    // --- the loop (one thread) ---

    @Suppress("ReturnCount", "CyclomaticComplexMethod")
    private suspend fun evaluate() {
        val c = app ?: return
        if (!_enabled.value || !signedIn()) { shut(); _ui.value = baseUi(); return }
        val pick = if (Privacy.incognito.value) null else sources.values.maxByOrNull { it.first }?.second
        val activity = PresenceRules.activity(pick, _options.value)
        if (activity == null) {
            if (gateway == null) { _ui.value = baseUi(); return }
            scheduleIdleClose()
        } else idleJob?.cancel()
        val text = activity?.toString()
        if (text == lastSent && gateway != null) return
        val wait = MIN_GAP_MS - (System.currentTimeMillis() - lastSentAt)
        if (wait > 0) delay(wait)
        val g = gateway ?: newGateway(c).also { gateway = it }
        g.presence(activity)
        lastSent = text
        lastSentAt = System.currentTimeMillis()
        if (g.state == DiscordGateway.State.IDLE || (g.state == DiscordGateway.State.CLOSED && retryJob?.isActive != true)) {
            if (breaker.allow(KEY)) g.connect() else _ui.value = _ui.value.copy(status = Status.PAUSED)
        }
    }

    private fun newGateway(c: Context): DiscordGateway {
        val http = NetworkClient.get(c).newBuilder().readTimeout(0, TimeUnit.MILLISECONDS).pingInterval(0, TimeUnit.MILLISECONDS).build()
        return DiscordGateway(http, token = { OnlineSettings.secret(TOKEN) }, onState = { s, r -> scope.launch { onState(s, r) } }, url = gatewayUrl)
    }

    private fun onState(s: DiscordGateway.State, reason: DiscordGateway.Reason?) {
        val g = gateway ?: return
        when (s) {
            DiscordGateway.State.CONNECTING -> _ui.value = Ui(if (retries > 0) Status.RECONNECTING else Status.CONNECTING, storedUser(), null)
            DiscordGateway.State.READY -> {
                breaker.success(KEY)
                retries = 0
                g.user?.let { app?.let { c -> OnlineSettings.setSecret(c, USER, it) } }
                _ui.value = Ui(Status.CONNECTED, g.user ?: storedUser(), null)
            }
            DiscordGateway.State.CLOSED -> {
                breaker.failure(KEY)
                retries++
                _ui.value = Ui(Status.RECONNECTING, storedUser(), reason)
                scheduleRetry(g)
            }
            DiscordGateway.State.AUTH_FAILED -> {
                // A rejected session can't come back: forget it and ask for a new sign-in.
                app?.let { OnlineSettings.setSecret(it, TOKEN, null) }
                shut()
                _ui.value = Ui(Status.AUTH_FAILED, storedUser(), reason)
            }
            DiscordGateway.State.IDLE -> Unit
        }
    }

    private fun scheduleRetry(g: DiscordGateway) {
        retryJob?.cancel()
        retryJob = scope.launch {
            delay(Backoff.delayMs(retries.coerceAtMost(Backoff.MAX_TRIES - 1)) ?: Backoff.MAX_MS)
            while (!breaker.allow(KEY)) {
                _ui.value = _ui.value.copy(status = Status.PAUSED)
                delay(MIN_GAP_MS * 5)
            }
            if (gateway === g && _enabled.value && signedIn()) g.connect()
        }
    }

    private fun scheduleIdleClose() {
        if (idleJob?.isActive == true) return
        idleJob = scope.launch { delay(IDLE_CLOSE_MS); shut(); _ui.value = baseUi() }
    }

    private fun shut() {
        retryJob?.cancel()
        idleJob?.cancel()
        gateway?.close()
        gateway = null
        lastSent = null
    }

    private fun storedUser(): String? = OnlineSettings.secret(USER)

    private fun baseUi(): Ui = when {
        !_enabled.value -> Ui(Status.OFF, storedUser().takeIf { signedIn() })
        !signedIn() -> Ui(if (_ui.value.status == Status.AUTH_FAILED) Status.AUTH_FAILED else Status.SIGNED_OUT)
        else -> Ui(Status.IDLE, storedUser())
    }
}
