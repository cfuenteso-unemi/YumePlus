/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.network

import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.util.Log
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config
import com.wireguard.config.Interface
import dev.asfakul.yumeiro.security.SecretBox
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.BufferedReader
import java.io.StringReader

/**
 * r58 item 33 (network parity): bring-your-own WireGuard. The user pastes or imports a WireGuard config (from their
 * own server or a VPN provider they chose); Yumeiro runs it with the WireGuard tunnel library (Apache-2.0, userspace
 * wireguard-go) through Android's VpnService, for Yumeiro's own traffic only: whatever IncludedApplications or
 * ExcludedApplications the file names, the tunnel is limited to this app, so other apps never change route.
 *
 * Yumeiro ships no servers and no keys. The config (it holds a private key) is sealed with [SecretBox] in its own
 * file, which backups exclude, and is never logged. Off is the default and changes nothing.
 */
object YuWireGuard {
    private const val TAG = "YuWireGuard"
    private const val PREFS = "mt_network"
    const val SECRET_PREFS = "mt_wireguard_secret"
    private const val KEY_ON = "wg_on"
    const val TUNNEL_NAME = "yumeiro"

    enum class Phase { OFF, CONNECTING, ON, FAILED }

    data class Status(val phase: Phase = Phase.OFF, val detail: String = "")

    /** What the screen shows about a saved config: never the keys. */
    data class Summary(val endpoint: String, val addresses: String, val peers: Int, val fullRoute: Boolean)

    private val _status = MutableStateFlow(Status())
    val status: StateFlow<Status> = _status.asStateFlow()

    @Volatile private var backend: GoBackend? = null

    private val tunnel = object : Tunnel {
        override fun getName() = TUNNEL_NAME
        override fun onStateChange(newState: Tunnel.State) {
            Log.i(TAG, "tunnel $newState")
            if (newState == Tunnel.State.DOWN && _status.value.phase == Phase.ON) _status.value = Status(Phase.OFF)
        }
    }

    fun savedText(context: Context): String? =
        context.getSharedPreferences(SECRET_PREFS, Context.MODE_PRIVATE).getString("conf", null)?.let { SecretBox.open(it) }

    fun isOn(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ON, false)

    /** Saves a config after checking it. Returns an error for the user, or null. Disk: call off the main thread. */
    fun save(context: Context, text: String): String? {
        val cfg = runCatching { WgConfig.parse(text, context.packageName) }
        val sealed = cfg.getOrNull()?.let { SecretBox.seal(it.toWgQuickString()) }
        val error = cfg.exceptionOrNull()?.message ?: if (sealed == null) "couldn't store it safely on this device" else null
        if (error != null) return error
        context.getSharedPreferences(SECRET_PREFS, Context.MODE_PRIVATE).edit().putString("conf", sealed).commit()
        return if (_status.value.phase == Phase.ON) connect(context) else null
    }

    /** Turns the tunnel off and forgets the config. */
    fun remove(context: Context) {
        disconnect(context)
        context.getSharedPreferences(SECRET_PREFS, Context.MODE_PRIVATE).edit().clear().commit()
    }

    /** The Android VPN consent screen to show first, or null when Yumeiro may already start a VPN. */
    fun consentIntent(context: Context): Intent? = VpnService.prepare(context)

    /** Starts the tunnel with the saved config. Blocking (up to a few seconds): call off the main thread. */
    @Synchronized
    fun connect(context: Context): String? {
        val app = context.applicationContext ?: context
        val text = savedText(app)
        val cfg = text?.let { runCatching { WgConfig.parse(it, app.packageName) } }
        val bad = cfg?.exceptionOrNull()
        val refused = when {
            text == null -> "no config saved"
            bad != null -> bad.message ?: "bad config"
            VpnService.prepare(app) != null -> "Android hasn't allowed Yumeiro to start a VPN"
            else -> null
        }
        if (refused != null) return fail(refused)
        _status.value = Status(Phase.CONNECTING)
        val up = runCatching {
            val b = backend ?: GoBackend(app).also { backend = it }
            b.setState(tunnel, Tunnel.State.UP, cfg?.getOrNull())
        }
        return up.exceptionOrNull()?.let { fail(WgConfig.reason(it)) } ?: run {
            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ON, true).apply()
            _status.value = Status(Phase.ON)
            Log.i(TAG, "up: ${cfg?.getOrNull()?.peers?.size} peer(s)")
            null
        }
    }

    @Synchronized
    fun disconnect(context: Context) {
        val app = context.applicationContext ?: context
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ON, false).apply()
        runCatching { backend?.setState(tunnel, Tunnel.State.DOWN, null) }
        _status.value = Status(Phase.OFF)
    }

    /** Milliseconds since the last handshake with the first peer, or null (none yet / tunnel down). */
    fun lastHandshakeAgoMs(): Long? {
        val stats = backend?.takeIf { _status.value.phase == Phase.ON }?.let { b -> runCatching { b.getStatistics(tunnel) }.getOrNull() }
        val at = stats?.peers()?.firstOrNull()?.let { stats.peer(it)?.latestHandshakeEpochMillis() } ?: 0L
        return if (at <= 0L) null else (System.currentTimeMillis() - at).coerceAtLeast(0L)
    }

    /** Application start (background thread): a tunnel the user left on comes back when Android still allows it. */
    fun restoreIfOn(context: Context) {
        val app = context.applicationContext ?: context
        if (!isOn(app) || savedText(app) == null) return
        if (VpnService.prepare(app) != null) { fail("turn it on again: Android asks for permission"); return }
        connect(app)
    }

    private fun fail(why: String): String { _status.value = Status(Phase.FAILED, why); Log.w(TAG, "failed: $why"); return why }
}

/** Pure parts (unit-tested): reading a config, limiting it to Yumeiro, what the screen may show, readable errors. */
object WgConfig {
    /** Parses a wg-quick config and limits it to [pkg]. Throws with a message the user can read. */
    fun parse(text: String, pkg: String): Config {
        val parsed = try {
            Config.parse(BufferedReader(StringReader(text)))
        } catch (e: com.wireguard.config.BadConfigException) {
            val where = "${e.section.name.lowercase().replaceFirstChar { it.uppercase() }} › ${e.location.name.lowercase().replace('_', ' ')}"
            throw IllegalArgumentException("$where: ${e.reason.name.lowercase().replace('_', ' ')}", e)
        } catch (e: java.io.IOException) {
            throw IllegalArgumentException(e.message ?: "not a WireGuard config", e)
        }
        require(parsed.peers.isNotEmpty()) { "the config has no [Peer]" }
        require(parsed.peers.all { it.endpoint.isPresent }) { "every [Peer] needs an Endpoint" }
        val i = parsed.`interface`
        val only = Interface.Builder()
            .setKeyPair(i.keyPair)
            .addAddresses(i.addresses)
            .addDnsServers(i.dnsServers)
            .addDnsSearchDomains(i.dnsSearchDomains)
            .includeApplication(pkg)
        i.listenPort.ifPresent { only.setListenPort(it) }
        i.mtu.ifPresent { only.setMtu(it) }
        return Config.Builder().setInterface(only.build()).addPeers(parsed.peers).build()
    }

    /** The saved config's summary for the screen, or null. Disk: call off the main thread. */
    fun savedSummary(context: Context): YuWireGuard.Summary? =
        YuWireGuard.savedText(context)?.let { t -> runCatching { summary(parse(t, context.packageName)) }.getOrNull() }

    fun summary(cfg: Config) = YuWireGuard.Summary(
        endpoint = cfg.peers.firstOrNull()?.endpoint?.orElse(null)?.toString().orEmpty(),
        addresses = cfg.`interface`.addresses.joinToString(", "),
        peers = cfg.peers.size,
        fullRoute = cfg.peers.any { p -> p.allowedIps.any { it.mask == 0 } },
    )

    fun reason(t: Throwable): String {
        val be = generateSequence(t) { it.cause }.filterIsInstance<com.wireguard.android.backend.BackendException>().firstOrNull()
        return when (be?.reason) {
            com.wireguard.android.backend.BackendException.Reason.VPN_NOT_AUTHORIZED -> "Android hasn't allowed Yumeiro to start a VPN"
            com.wireguard.android.backend.BackendException.Reason.DNS_RESOLUTION_FAILURE -> "the server's address couldn't be looked up"
            com.wireguard.android.backend.BackendException.Reason.UNABLE_TO_START_VPN -> "Android didn't start the VPN (another VPN may be always-on)"
            com.wireguard.android.backend.BackendException.Reason.TUN_CREATION_ERROR -> "Android refused the VPN (another VPN may be always-on)"
            null -> t.javaClass.simpleName
            else -> be.reason.name.lowercase().replace('_', ' ')
        }
    }
}
