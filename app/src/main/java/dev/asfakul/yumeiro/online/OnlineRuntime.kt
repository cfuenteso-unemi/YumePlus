/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online

import com.lagradost.nicehttp.ignoreAllSSLErrors
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.R
import android.content.Context
import com.lagradost.api.setContext
import dev.asfakul.yumeiro.network.NetworkClient
import dev.asfakul.yumeiro.online.web.BrowserCheck

/** One-time wiring of the bundled CloudStream library into the app. */
object OnlineRuntime {
    /** Plugin API version this app implements (CloudStream's `apiVersion` in plugins.json). */
    const val API_VERSION = 1

    @Volatile private var initialized = false
    @Volatile private var extClient: okhttp3.OkHttpClient? = null

    /** r65 CRASH-1: total time for one extension HTTP request (connect, redirects, body). */
    const val EXT_CALL_TIMEOUT_S = 90L

    /** HTTP client for extension traffic: the app's client + browser-check handling. */
    fun extensionClient(context: Context): okhttp3.OkHttpClient = extClient ?: synchronized(this) {
        extClient ?: NetworkClient.get(context.applicationContext).newBuilder()
            // r65 CRASH-1: a whole extension request ends after EXT_CALL_TIMEOUT_S. The read timeout alone let a
            // site that trickles bytes hold a request (and its thread) for 542 s in a 2.7.2 crash trail. Playback
            // and downloads use NetworkClient directly, never this client. NiceHttp's per-call timeout still wins.
            .callTimeout(EXT_CALL_TIMEOUT_S, java.util.concurrent.TimeUnit.SECONDS)
            .addInterceptor(BrowserCheck.Interceptor)
            .addNetworkInterceptor(BrowserCheck.HopInterceptor) // VERIFY-2: the pass and its agent on redirect hops too
            .build().also { extClient = it }
    }

    @Volatile private var extClientNoSsl: okhttp3.OkHttpClient? = null

    /** Only for an extension that asks for it through CloudStream's `initClient(context, ignoreSSL = true)`. */
    fun extensionClientIgnoringSsl(context: Context): okhttp3.OkHttpClient = extClientNoSsl ?: synchronized(this) {
        extClientNoSsl ?: extensionClient(context).newBuilder().ignoreAllSSLErrors().build()
            .also { extClientNoSsl = it }
    }

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val app = context.applicationContext
            // CloudStream 4.9 takes the Context itself (4.8 took a WeakReference; passing one now stores null).
            runCatching { setContext(app) }
            runCatching { com.lagradost.cloudstream3.CloudStreamApp.init(app) }
            // Same id keys as CloudStream, so extensions' addMalId/addAniListId/addImdbId land in
            // separate entries (AniSkip, AniList/MAL sync and subtitle search read them).
            runCatching {
                com.lagradost.cloudstream3.LoadResponse.malIdPrefix = "mal"
                com.lagradost.cloudstream3.LoadResponse.kitsuIdPrefix = "kitsu"
                com.lagradost.cloudstream3.LoadResponse.aniListIdPrefix = "anilist"
                com.lagradost.cloudstream3.LoadResponse.simklIdPrefix = "simkl"
            }
            runCatching { with(com.lagradost.cloudstream3.ui.settings.Globals) { app.updateTv() } }
            runCatching { BrowserCheck.init(app) }
            runCatching { ProviderOverrides.init(app) }
            runCatching { SiteClones.init(app) }
            runCatching { OnlineSettings.init(app) }
            // Extensions use CloudStream's `app` HTTP helper: route it through our client so they get
            // the same DNS fallback / DNS-over-HTTPS, timeouts and cookie handling as the rest of the
            // app, plus automatic handling of "checking your browser" pages (BrowserCheck).
            runCatching {
                val client = extensionClient(app)
                val current = com.lagradost.cloudstream3.app
                com.lagradost.cloudstream3.app = if (current is SafeRequests) current.also { it.baseClient = client }
                    else SafeRequests(current, client)
            }.onFailure { runCatching { com.lagradost.cloudstream3.app.baseClient = extensionClient(app) } }
            initialized = true
        }
    }
}

/** Human-readable messages for network / extension failures. */
object OnlineErrors {
    /** G10 ER-21: text for a socket or DNS call that Android or a firewall app blocked. */
    val NETWORK_BLOCKED: String get() =
        tr(R.string.android_or_a_firewall_app_is, "Android or a firewall app is blocking Yumeiro's internet. Allow Wi-Fi and mobile data for Yumeiro in Settings › Apps")

    /** OkHttp's message for a link without http(s) — a site/extension data problem, not an outdated extension. */
    fun isBadLink(e: Throwable): Boolean {
        val m = e.message.orEmpty()
        return e is IllegalArgumentException && (m.contains("Expected URL scheme") || m.contains("unexpected url") ||
            m.contains("Invalid URL host") || m.contains("no scheme was found"))
    }

    /** True when updating the extension is a sensible suggestion for this error. */
    fun extensionMayBeOutdated(e: Throwable): Boolean {
        val root = generateSequence(e) { it.cause }.last()
        return !isBadLink(root) && !isBadLink(e) && (root is NoSuchMethodError || root is NoClassDefFoundError ||
            root is ClassCastException || root is AbstractMethodError || root is NullPointerException ||
            root is IndexOutOfBoundsException || root is NoSuchElementException ||
            root.javaClass.name.contains("Json", true) || root.javaClass.name.contains("Selector", true))
    }

    fun friendly(e: Throwable, fallback: String = tr(R.string.something_went_wrong, "Something went wrong")): String {
        val chain = generateSequence(e) { it.cause }.take(8).toList()
        val root = chain.last()
        val http = chain.firstNotNullOfOrNull { error ->
            HTTP_STATUS.find(error.message.orEmpty())?.groupValues?.get(1)
        }
        val message = chain.mapNotNull { safeProviderMessage(it.message) }.firstOrNull().orEmpty()
        val m = http?.let { "HTTP $it" } ?: message
        return when {
            e is ExtensionManager.ExtensionException && chain.size == 1 && m.isNotBlank() && http == null -> m
            // forkbycarl CF-UI: a Cloudflare block says so (the screen offers the WebView).
            chain.any { it is dev.asfakul.yumeiro.online.web.CloudflareBlockedException } ->
                safeProviderMessage(chain.first { it is dev.asfakul.yumeiro.online.web.CloudflareBlockedException }.message)
                    ?: "La fuente requiere una comprobación de Cloudflare"
            chain.any { it is ServerDownException } -> m.ifBlank { "El servidor de la fuente no está disponible" }
            dev.asfakul.yumeiro.youtube.YtAccount.accountCanHelp(e) -> dev.asfakul.yumeiro.youtube.YtAccount.blockedHint()
            // Any link, not only the root: Android's UnknownHostException carries a GaiException as its
            // cause, so a root-only check showed the raw "Unable to resolve host" text (device run 43702633505).
            // G10 ER-14: a full disk outside downloads (backup, extension or playlist install) showed
            // the raw "write failed: ENOSPC (No space left on device)".
            chain.any { val t = it.message.orEmpty(); "ENOSPC" in t || "No space left" in t } ->
                tr(R.string.not_enough_storage_free_up_some, "Not enough storage. Free up some space, then try again")
            // G10 ER-21: EPERM/EACCES on a socket, connect or DNS lookup means Android (data saver,
            // "Allow network access" off, Private DNS) or a firewall app blocks the app's internet.
            // Chromium maps the same errnos to ERR_ACCESS_DENIED (net_errors_posix.cc); this must win
            // over the storage rule below, which said "couldn't use its storage" for a network block.
            chain.any { it is java.net.SocketException || it is java.net.UnknownHostException } &&
                chain.any { val t = it.message.orEmpty(); "EPERM" in t || "EACCES" in t || "Permission denied" in t } ->
                NETWORK_BLOCKED
            // G7 LT-2: a file the app can't write (folder not writable, read-only storage) showed the raw
            // "/data/user/0/…/playlists.json.tmp: open failed: EACCES (Permission denied)".
            // GROUP-14 LT-2b: Android 7 words it "<path> (Permission denied)" with no errno; any file error
            // that names an app path is a storage problem, and the path itself is never shown.
            chain.any { val t = it.message.orEmpty(); "EACCES" in t || "EROFS" in t || "EPERM" in t ||
                "Permission denied" in t || "Read-only file system" in t ||
                ((it is java.io.FileNotFoundException || "open failed:" in t) && ("/data/" in t || "/storage/" in t)) } ->
                tr(R.string.the_app_couldnt_use_its_storage, "The app couldn't use its storage on this device. Restart the app, then try again")
            // G7-L1: an IPTV extension whose site answered with a web page or an error text.
            chain.any { val t = it.message.orEmpty(); "#EXTM3U" in t && ("start" in t || "header" in t.lowercase()) } ->
                tr(R.string.the_site_sent_something_that_isnt, "The site sent something that isn't a playlist. It may be down or blocked; try again later")
            chain.any { it is java.net.UnknownHostException } ->
                if (!dev.asfakul.yumeiro.network.Connectivity.online.value) tr(R.string.no_internet_connection, "No internet connection")
                else tr(R.string.this_site_cant_be_reached_on, "This site can't be reached on your network. It may be blocked — try again, or turn a VPN on or off")
            chain.any { it is java.net.ConnectException || it is java.net.NoRouteToHostException ||
                (it is java.net.SocketException && it.message.orEmpty().contains("reset", true)) } ->
                tr(R.string.your_network_refused_the_connection_the, "Your network refused the connection. The site may be blocked here — try a VPN")
            chain.any { it is java.net.SocketTimeoutException || it is java.io.InterruptedIOException } ||
                e is kotlinx.coroutines.TimeoutCancellationException -> tr(R.string.the_server_took_too_long_to, "The server took too long to answer")
            chain.any { it is javax.net.ssl.SSLException } -> tr(R.string.secure_connection_failed, "Secure connection failed")
            chain.any { it.message.orEmpty().contains("HTTP error 429", true) || it.message.orEmpty().contains("HTTP 429", true) } ->
                tr(R.string.too_many_requests_wait_a_minute, "Too many requests, wait a minute and retry (HTTP 429)")
            m.startsWith("HTTP 404") || m.contains("HTTP 404") -> tr(R.string.not_found_404, "Not found (404)")
            // R17 G10 (ER-1): 4xx answers are not server errors; say what the server said.
            m.startsWith("HTTP") -> when (m.substringAfter("HTTP ").take(3).toIntOrNull()) {
                401 -> tr(R.string.access_denied_the_server_needs_authorization, "Access denied: the server needs authorization (HTTP 401)")
                403 -> tr(R.string.access_denied_by_the_server_http, "Access denied by the server (HTTP 403)")
                410 -> tr(R.string.removed_from_the_server_http_410, "Removed from the server (HTTP 410)")
                429 -> tr(R.string.too_many_requests_wait_a_minute, "Too many requests, wait a minute and retry (HTTP 429)")
                451 -> tr(R.string.not_available_in_your_country_http, "Not available in your country (HTTP 451)")
                else -> tr(R.string.server_error, "Server error (%1\$s)", m)
            }
            // r52 Q11: Jackson's "No content to map due to end-of-input" (DoFlix home rows) means the site's answer was
            // empty; say that instead of the parser's words.
            isEmptyAnswer(chain) -> tr(R.string.the_site_sent_an_empty_answer,
                "The site sent an empty answer. It may be down or blocking your network. Try again later, or try another source")
            chain.any { it is org.json.JSONException || it.javaClass.name.contains("Json", ignoreCase = true) } -> tr(R.string.the_server_sent_unreadable_data, "The server sent unreadable data")
            root is NotImplementedError -> tr(R.string.this_extension_doesnt_support_that, "This extension doesn't support that")
            isBadLink(root) || isBadLink(e) -> tr(R.string.the_site_sent_a_broken_link, "The site sent a broken link for this source — try another source")
            // Item 59: a raw Java crash text ("Attempt to invoke virtual method ... on a null object reference",
            // Android's XML DOM) is never shown; the extension couldn't read the page it got.
            chain.any { val t = it.message.orEmpty(); "Attempt to invoke" in t || "on a null object reference" in t ||
                "org.apache.harmony" in t } || root.javaClass.name.startsWith("org.w3c.dom") ->
                tr(R.string.extension_couldnt_read_page, "This extension couldn't read the site's page. Update the extension, or try another source")
            // 9 Dec 2026 owner bug: a class of the app that failed to load showed only its minified name ("s72").
            // A Java class name or an initializer failure is never a message for people.
            isInternalLoadFailure(chain) -> "No se pudo inicializar la extensión. Comprueba que su versión sea compatible."
            // 22-Dec item 76 A: no exception names, class paths or stack lines, ever; the plain fallback instead.
            chain.any { it.javaClass.name.contains("Selector", true) || it is org.xml.sax.SAXException } ->
                "La extensión no pudo interpretar la página de la fuente"
            looksTechnical(m) -> fallback
            m.isNotBlank() -> m.take(160)
            else -> fallback
        }
    }

    /** 22-Dec item 76 A: text written for developers (an exception type, a stack line, a Kotlin/Java message). */
    private val HTTP_STATUS = Regex("""(?i)\bHTTP(?:/\d(?:\.\d)?)?(?:\s+error)?\s+([1-5]\d{2})\b""")
    private val sensitiveMessage = Regex("""(?i)(https?://|authorization|cookie|bearer|token|password|passwd|api[_-]?key|secret|session[_-]?id|/data/|/storage/)""")

    private fun safeProviderMessage(value: String?): String? =
        value?.lineSequence()?.firstOrNull()?.trim()?.takeIf { it.isNotBlank() && !sensitiveMessage.containsMatchIn(it) }

    private val EXCEPTION_NAME = Regex("""\b[A-Za-z]+(Exception|Error)\b""")
    private val CODE_PATH = Regex("""\b(java|javax|kotlin|kotlinx|android|androidx|okhttp3|com\.lagradost|dev\.asfakul)\.[a-z]""")

    internal fun looksTechnical(m: String): Boolean {
        if (m.isBlank()) return false
        return EXCEPTION_NAME.containsMatchIn(m) || CODE_PATH.containsMatchIn(m) || "\tat " in m || "\n\tat" in m || "lateinit property" in m || "must not be null" in m || "Expected BEGIN_" in m ||
            "Unexpected JSON token" in m || ("Index " in m && " out of bounds" in m)
    }

    /** r52 Q11: a JSON parser that was given nothing to read (an empty HTTP body), whichever library the extension used. */
    internal fun isEmptyAnswer(chain: List<Throwable>): Boolean = chain.any { t ->
        val m = t.message.orEmpty()
        (t.javaClass.name.startsWith("com.fasterxml.jackson") && "No content to map due to end-of-input" in m) ||
            (t is org.json.JSONException && "End of input at character 0" in m)
    }

    /** True for an app class that failed to start (its static setup threw), or a load error whose text is only a class name. */
    internal fun isInternalLoadFailure(chain: List<Throwable>): Boolean = chain.any { t ->
        t is ExceptionInInitializerError ||
            (t is NoClassDefFoundError && t.message.orEmpty().let { it.isBlank() || isMinifiedName(it) ||
                it.startsWith("Could not initialize class") })
    }

    /** "s72" or "Ls72;": a minified class name, nothing a person could act on (an extension's real class names keep their text). */
    private fun isMinifiedName(m: String): Boolean {
        val n = m.removePrefix("L").removeSuffix(";")
        return n.length in 1..6 && n.all { it.isLetterOrDigit() || it == '$' }
    }
}
