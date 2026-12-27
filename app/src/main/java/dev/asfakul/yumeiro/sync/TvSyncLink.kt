/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sync

import android.content.Context
import android.util.Log
import com.lagradost.cloudstream3.utils.DataStore
import dev.asfakul.yumeiro.Edition
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.ExtensionReview
import dev.asfakul.yumeiro.online.ExtensionSources
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import kotlin.concurrent.thread

/**
 * r73 item 57: the two ends of [TvSync].
 *  - [Tv]: shows the pairing code and listens on the home network while Yumeiro runs on the TV.
 *  - [Phone]: keeps the paired TVs and sends them its extensions whenever they change.
 */
object TvSyncLink {
    private const val TAG = "TvSync"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Starts the side this device plays (off the main thread; nothing runs until a pairing exists). */
    fun start(context: Context) {
        val app = context.applicationContext
        scope.launch {
            runCatching { if (Edition.isTv) Tv.startIfPaired(app) else Phone.watch(app) }.onFailure { Log.w(TAG, "start", it) }
        }
    }

    /** The extension settings kept by the CloudStream data store (string values only, the way it stores them). */
    internal fun settingsOf(context: Context): Map<String, String> = runCatching {
        with(DataStore) { context.getSharedPrefs() }.all
            .filter { (k, v) -> v is String && v.length <= 64 * 1024 && k.length <= 300 }
            .mapValues { it.value as String }
    }.getOrDefault(emptyMap())

    /** The phone's extensions now. */
    internal fun capture(context: Context, seq: Long): TvSync.State {
        val s = ExtensionManager.state.value
        return TvSync.State(
            seq = seq,
            from = android.os.Build.MODEL?.take(40) ?: "Phone",
            repos = s.repos.map { it.url },
            exts = s.installed.map { TvSync.Ext(it.key, it.repoUrl, it.internalName, it.name, it.sourceUrl, it.enabled, it.manual) },
            settings = settingsOf(context),
        )
    }

    /**
     * The TV's address on the home network (Wi-Fi or Ethernet), or null when it has none. The active network's own
     * addresses first (ConnectivityManager; the Android TV emulator, run 51585560081, listed none through
     * NetworkInterface), then every interface. A private (site-local) IPv4 wins; any other non-loopback IPv4 next.
     */
    fun localAddress(context: Context? = null): String? {
        val fromNetwork = context?.let { c ->
            runCatching {
                val cm = c.getSystemService(android.net.ConnectivityManager::class.java)
                cm?.getLinkProperties(cm.activeNetwork)?.linkAddresses.orEmpty().map { it.address }
            }.getOrNull()
        }.orEmpty()
        val fromInterfaces = runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback && !it.isVirtual }
                .flatMap { it.inetAddresses.toList() }
        }.getOrNull().orEmpty()
        return pickAddress(fromNetwork + fromInterfaces)
    }

    /** Pure: the address a phone on the same network can reach. */
    internal fun pickAddress(all: List<java.net.InetAddress>): String? {
        val v4 = all.filterIsInstance<Inet4Address>().filter { !it.isLoopbackAddress && !it.isLinkLocalAddress && !it.isAnyLocalAddress }
        return (v4.firstOrNull { it.isSiteLocalAddress } ?: v4.firstOrNull())?.hostAddress
    }

    // region TV

    object Tv {
        private const val PREFS = "yu_tv_sync"
        private var server: ServerSocket? = null
        private val applying = Mutex()

        data class Status(val listening: Boolean = false, val port: Int = 0, val lastFrom: String? = null, val lastAt: Long = 0,
            val lastInstalled: Int = 0, val lastRemoved: Int = 0, val lastFailed: List<String> = emptyList(), val working: Boolean = false)
        private val _status = MutableStateFlow(Status())
        val status: StateFlow<Status> = _status.asStateFlow()

        private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        /** The pairing key (made once; [newKey] makes a new one and the phones must pair again). */
        fun key(c: Context): ByteArray {
            val p = prefs(c)
            p.getString("key", null)?.let { TvSync.unb64(it) }?.takeIf { it.size == 32 }?.let { return it }
            val k = TvSync.newKey()
            p.edit().putString("key", TvSync.b64(k)).putLong("seq", 0L).apply()
            return k
        }

        fun newKey(c: Context) { prefs(c).edit().remove("key").putLong("seq", 0L).apply(); key(c) }

        fun startIfPaired(c: Context) { if (prefs(c).contains("key")) listen(c) }

        /** The code the QR shows, or null without a home network. Starts listening. */
        fun code(c: Context): String? {
            val k = key(c)
            val port = listen(c)
            val host = localAddress(c)
            if (host == null || port <= 0) { android.util.Log.w("TvSyncLink", "no code: address=$host port=$port"); return null }
            return TvSync.format(TvSync.Code(host, port, k, android.os.Build.MODEL?.take(40) ?: "TV"))
        }

        /** For tests on one device: the same code for this device's own loopback address. */
        fun codeForTest(c: Context): String = TvSync.format(TvSync.Code("127.0.0.1", listen(c), key(c), "Test TV"))

        @Synchronized fun listen(c: Context): Int {
            server?.takeIf { !it.isClosed }?.let { return it.localPort }
            val s = runCatching { ServerSocket(TvSync.DEFAULT_PORT) }.recoverCatching { ServerSocket(0) }.getOrNull() ?: return 0
            server = s
            _status.value = _status.value.copy(listening = true, port = s.localPort)
            thread(isDaemon = true, name = "yumeiro-tv-sync") {
                while (!s.isClosed) {
                    val sock = runCatching { s.accept() }.getOrNull() ?: break
                    thread(isDaemon = true, name = "yumeiro-tv-sync-c") { runCatching { serve(c.applicationContext, sock) }.onFailure { Log.w(TAG, "serve", it) } }
                }
                _status.value = _status.value.copy(listening = false)
            }
            return s.localPort
        }

        private fun serve(c: Context, sock: Socket) { sock.use { serveIn(c, sock) } }

        private fun serveIn(c: Context, sock: Socket) {
            sock.soTimeout = 15_000
            val input = sock.getInputStream()
            val head = ByteArrayOutputStream()
            var last = 0
            while (true) { // headers end with \r\n\r\n
                val b = input.read(); if (b < 0) return
                head.write(b)
                if (head.size() > 8 * 1024) return reply(sock, 431, "{}")
                last = (last shl 8) or b
                if (last == 0x0d0a0d0a) break
            }
            val lines = head.toString(Charsets.ISO_8859_1.name()).split("\r\n")
            if (!lines.first().startsWith("POST /yumeiro-sync ")) return reply(sock, 404, "{}")
            val len = lines.firstOrNull { it.startsWith("Content-Length:", true) }?.substringAfter(':')?.trim()?.toIntOrNull() ?: return reply(sock, 411, "{}")
            if (len <= 0 || len > TvSync.MAX_BODY) return reply(sock, 413, "{}")
            val body = ByteArray(len)
            var got = 0
            while (got < len) { val n = input.read(body, got, len - got); if (n < 0) return; got += n }
            val plain = TvSync.open(key(c), body) ?: return reply(sock, 401, """{"error":"not paired"}""")
            val state = TvSync.fromJson(String(plain, Charsets.UTF_8)) ?: return reply(sock, 400, "{}")
            val p = prefs(c)
            synchronized(this) {
                if (state.seq <= p.getLong("seq", 0L)) return reply(sock, 409, """{"error":"old message"}""")
                p.edit().putLong("seq", state.seq).apply()
            }
            reply(sock, 202, """{"ok":true}""")
            scope.launch { applyState(c, state) }
        }

        private fun reply(sock: Socket, code: Int, json: String) {
            val b = json.toByteArray()
            sock.getOutputStream().apply {
                write("HTTP/1.1 $code X\r\nContent-Type: application/json\r\nContent-Length: ${b.size}\r\nConnection: close\r\n\r\n".toByteArray()); write(b); flush()
            }
        }

        private fun fromPhone(c: Context): Set<String> = prefs(c).getStringSet("from_phone", emptySet()).orEmpty().toSet()
        /** Phone key → the key it got here when it was installed from its file link (no repository). */
        private fun aliases(c: Context): Map<String, String> = runCatching {
            val o = JSONObject(prefs(c).getString("aliases", "{}")!!); o.keys().asSequence().associateWith { o.getString(it) }
        }.getOrDefault(emptyMap())

        /** Applies the phone's extensions here. */
        suspend fun applyState(c: Context, state: TvSync.State): Unit = applying.withLock {
            _status.value = _status.value.copy(working = true)
            try {
                ExtensionManager.ensureLoaded(c)
                val alias = aliases(c).toMutableMap()
                fun installedMap(): Map<String, Boolean> {
                    val now = ExtensionManager.state.value.installed.associate { it.key to it.enabled }
                    return now + alias.mapNotNull { (phone, tv) -> now[tv]?.let { phone to it } }
                }
                val repos = ExtensionManager.state.value.repos.map { it.url }
                val plan = TvSync.plan(state, installedMap(), repos, fromPhone(c), settingsOf(c))
                Log.i(TAG, "plan repos=${plan.addRepos.size} install=${plan.install.size} remove=${plan.remove.size} toggle=${plan.setEnabled.size} settings=${plan.settings.size}")
                val failed = mutableListOf<String>()
                plan.addRepos.forEach { r -> runCatching { ExtensionManager.addRepository(c, r) }.onFailure { failed += r } }
                var installed = 0
                val newKeys = mutableListOf<String>()
                if (plan.install.isNotEmpty()) {
                    val available = runCatching { ExtensionSources.all(c, true).items }.getOrDefault(emptyList()).associateBy { it.key }
                    for (e in plan.install) {
                        val ok = runCatching {
                            val remote = available[e.key]
                            if (remote != null) ExtensionManager.install(c, remote, ExtensionReview.Mode.IF_RISKY)
                            else if (e.sourceUrl.startsWith("https://") || e.sourceUrl.startsWith("http://")) {
                                val got = ExtensionManager.installFromUrl(c, e.sourceUrl, ExtensionReview.Mode.IF_RISKY)
                                if (got.key != e.key) alias[e.key] = got.key
                                got
                            } else error("no link")
                        }.onFailure { Log.w(TAG, "install ${e.name}", it) }.isSuccess
                        if (ok) { installed++; newKeys += e.key } else failed += e.name
                        if (ok && !e.enabled) runCatching { ExtensionManager.setEnabled(c, alias[e.key] ?: e.key, false) }
                    }
                }
                var removed = 0
                val gone = mutableSetOf<String>()
                for (k in plan.remove) if (runCatching { ExtensionManager.uninstall(c, alias[k] ?: k) }.isSuccess) { removed++; gone += k; alias.remove(k) }
                plan.setEnabled.forEach { (k, on) -> runCatching { ExtensionManager.setEnabled(c, alias[k] ?: k, on) } }
                if (plan.settings.isNotEmpty()) runCatching {
                    with(DataStore) { c.getSharedPrefs() }.edit().apply { plan.settings.forEach { (k, v) -> putString(k, v) } }.apply()
                }
                // What the phone gave this TV (and still has): only these are removed when the phone removes them.
                // (Extensions the TV had already are never counted: removing them on the phone leaves them here.)
                val mine = installedMap()
                val given = (fromPhone(c) - gone + newKeys).filter { it in mine }.toSet()
                prefs(c).edit().putStringSet("from_phone", given).putString("aliases", JSONObject(alias as Map<*, *>).toString())
                    .putString("last_from", state.from).putLong("last_at", System.currentTimeMillis()).apply()
                _status.value = _status.value.copy(lastFrom = state.from, lastAt = System.currentTimeMillis(), lastInstalled = installed, lastRemoved = removed, lastFailed = failed, working = false)
                Unit
            } finally {
                _status.value = _status.value.copy(working = false)
            }
        }

        fun lastFrom(c: Context): Pair<String?, Long> = prefs(c).let { it.getString("last_from", null) to it.getLong("last_at", 0L) }
    }

    // endregion

    // region phone

    object Phone {
        private const val PREFS = "yu_phone_sync"
        data class Paired(val host: String, val port: Int, val key: String, val name: String, val lastOk: Long = 0, val lastError: String? = null)
        private val _tvs = MutableStateFlow<List<Paired>>(emptyList())
        val tvs: StateFlow<List<Paired>> = _tvs.asStateFlow()
        private var loaded = false
        private var watcher: Job? = null
        private val sending = Mutex()

        private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        @Synchronized fun load(c: Context) {
            if (loaded) return
            loaded = true
            _tvs.value = runCatching {
                val a = JSONArray(prefs(c).getString("tvs", "[]")!!)
                (0 until a.length()).map { i -> a.getJSONObject(i).let { o ->
                    Paired(o.getString("host"), o.getInt("port"), o.getString("key"), o.optString("name", "TV"), o.optLong("ok"), o.optString("err").ifBlank { null })
                } }
            }.getOrDefault(emptyList())
        }

        private fun save(c: Context, list: List<Paired>) {
            _tvs.value = list
            prefs(c).edit().putString("tvs", JSONArray(list.map {
                JSONObject().put("host", it.host).put("port", it.port).put("key", it.key).put("name", it.name).put("ok", it.lastOk).put("err", it.lastError ?: "")
            }).toString()).apply()
        }

        /** Pairs with the TV in [text] (the QR's code) and sends it the extensions at once. Null when it worked, else the problem. */
        suspend fun pair(c: Context, text: String): String? {
            load(c)
            val code = TvSync.parse(text) ?: return tr(R.string.sync_err_not_code, "That is not a Yumeiro TV code")
            val p = Paired(code.host, code.port, TvSync.b64(code.key), code.name)
            save(c, _tvs.value.filterNot { it.host == p.host && it.port == p.port } + p)
            watch(c)
            return send(c, p)
        }

        fun remove(c: Context, host: String, port: Int) { load(c); save(c, _tvs.value.filterNot { it.host == host && it.port == port }) }

        /** Sends the extensions to every paired TV now. */
        suspend fun sendAll(c: Context, onlyChanged: Boolean = false) { load(c); _tvs.value.forEach { send(c, it, onlyChanged) } }

        /** Null when the TV took it, else the problem. */
        suspend fun send(c: Context, tv: Paired, onlyChanged: Boolean = false): String? = sending.withLock {
            withContext(Dispatchers.IO) {
                val key = TvSync.unb64(tv.key) ?: return@withContext "bad key"
                ExtensionManager.ensureLoaded(c)
                // The automatic sends skip a TV that already has exactly this (extensions often write caches).
                val sameAs = TvSync.toJson(capture(c, 0)).hashCode().toString()
                val hashKey = "sent_${tv.host}_${tv.port}"
                if (onlyChanged && tv.lastError == null && prefs(c).getString(hashKey, null) == sameAs) return@withContext null
                // Grows every time (a later message always wins; a recorded one can't be sent again).
                val seq = maxOf(System.currentTimeMillis(), prefs(c).getLong("seq", 0L) + 1).also { prefs(c).edit().putLong("seq", it).apply() }
                val body = TvSync.seal(key, TvSync.toJson(capture(c, seq)).toByteArray(Charsets.UTF_8))
                val err = runCatching {
                    val conn = URL("http://${tv.host}:${tv.port}/yumeiro-sync").openConnection() as HttpURLConnection
                    conn.connectTimeout = 5_000; conn.readTimeout = 15_000
                    conn.requestMethod = "POST"; conn.doOutput = true
                    conn.setRequestProperty("Content-Type", "application/octet-stream")
                    conn.setFixedLengthStreamingMode(body.size)
                    conn.outputStream.use { it.write(body) }
                    val code = conn.responseCode
                    conn.disconnect()
                    when (code) {
                        202 -> null
                        401 -> tr(R.string.sync_err_new_code, "The TV has a new pairing code: pair again")
                        else -> tr(R.string.sync_err_answer, "The TV answered %1\$d", code)
                    }
                }.getOrElse { tr(R.string.sync_err_no_answer, "The TV did not answer (is Yumeiro open on it, on the same Wi-Fi?)") }
                if (err == null) prefs(c).edit().putString(hashKey, sameAs).apply()
                val now = _tvs.value.map { if (it.host == tv.host && it.port == tv.port) it.copy(lastOk = if (err == null) System.currentTimeMillis() else it.lastOk, lastError = err) else it }
                save(c, now)
                err
            }
        }

        /** Sends again a few seconds after the extensions or their settings change. */
        @OptIn(FlowPreview::class)
        @Synchronized fun watch(c: Context) {
            load(c)
            if (watcher?.isActive == true || _tvs.value.isEmpty()) return
            val changes = MutableStateFlow(0)
            val prefs = with(DataStore) { c.getSharedPrefs() }
            val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> changes.value++ }
            prefs.registerOnSharedPreferenceChangeListener(listener)
            keep = listener
            watcher = scope.launch {
                val exts = ExtensionManager.state.map { s -> s.installed.map { it.key + "=" + it.enabled }.sorted() to s.repos.map { it.url }.sorted() }
                    .distinctUntilChanged().drop(1).map { 1 }
                merge(exts, changes.drop(1).map { 2 }).debounce(3_000).collect {
                    if (_tvs.value.isNotEmpty()) runCatching { sendAll(c, onlyChanged = true) }
                }
            }
            // Once at start: the TV may have been off when something changed.
            scope.launch { delay(8_000); runCatching { sendAll(c, onlyChanged = true) } }
        }
        @Suppress("unused") private var keep: Any? = null
    }

    // endregion
}
