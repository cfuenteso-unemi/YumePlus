/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.network

import android.content.Context
import okhttp3.Cookie
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * One shared OkHttp client for stream probing, playlist downloads and playback, so DNS settings,
 * connection pooling and session cookies are consistent everywhere. Redirects are followed,
 * including http ⇄ https (many IPTV hosts redirect across protocols).
 */
object NetworkClient {
    @Volatile private var client: OkHttpClient? = null
    @Volatile private var transferClient: OkHttpClient? = null

    /** Session cookies set by stream servers (token / CDN cookies). Kept in memory only. */
    val cookies = SessionCookies()

    const val CONNECT_TIMEOUT_S = 10L
    const val READ_TIMEOUT_S = 30L
    private const val CALL_TIMEOUT_S = 60L

    fun get(context: Context? = null): OkHttpClient {
        context?.let { NetworkSettings.init(it.applicationContext) }
        client?.let { return it }
        return synchronized(this) {
            client ?: OkHttpClient.Builder()
                // r75: first, so a non-I/O error thrown by any later interceptor fails the call, never the app.
                .addInterceptor(CrashSafeCalls)
                // r75: the person's own TMDB key on Yumeiro Cloud hub calls (none saved = unchanged).
                .addInterceptor(TmdbKey)
                // R15: one dispatcher for the whole app (images, extensions, YouTube, playback) with a
                // hard cap. OkHttp's default (64 in flight, a thread each) let a fast home-feed scroll
                // plus extension loads start dozens of "OkHttp …" threads on 2–3 GB phones.
                .dispatcher(okhttp3.Dispatcher().apply {
                    maxRequests = if (dev.asfakul.yumeiro.DeviceClass.lowEnd) 16 else 32
                    maxRequestsPerHost = if (dev.asfakul.yumeiro.DeviceClass.lowEnd) 4 else 6
                })
                .connectionPool(okhttp3.ConnectionPool(if (dev.asfakul.yumeiro.DeviceClass.lowEnd) 6 else 10, 2, TimeUnit.MINUTES))
                .dns(SmartDns)
                // NBUG-13 (ADR-045): the user's proxy; off = the system selector, exactly as before.
                .proxySelector(AppProxy)
                .proxyAuthenticator(AppProxy)
                .connectTimeout(CONNECT_TIMEOUT_S, TimeUnit.SECONDS)
                .readTimeout(READ_TIMEOUT_S, TimeUnit.SECONDS)
                .callTimeout(CALL_TIMEOUT_S, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .retryOnConnectionFailure(true)
                .addInterceptor(AutoBypassInterceptor)
                // r48 item 30: failed / refused / very slow requests go to the diagnostics log (host only).
                .addInterceptor(dev.asfakul.yumeiro.diagnostics.DiagNetwork)
                // r57 SEC4-1: cookies the app added for one site never follow a redirect to another (before the jar).
                .addNetworkInterceptor(CrossHostCookies)
                .addNetworkInterceptor(cookies)
                .build()
                .also { client = it }
        }
    }

    /** Playback and large transfers keep socket timeouts without a deadline for the full body. */
    fun forTransfer(context: Context? = null): OkHttpClient {
        val base = get(context)
        return transferClient ?: synchronized(this) {
            transferClient ?: base.newBuilder().callTimeout(0, TimeUnit.SECONDS).build().also { transferClient = it }
        }
    }

    @Volatile private var loop: OkHttpClient? = null

    /**
     * R35 item 6: the app's own loopback server (Telegram with an account, torrents). It never goes through the user's
     * proxy, smart DNS or the shared dispatcher (32 slots that poster loads fill), and it waits as long as the
     * Telegram source does for TDLib's first bytes: the shared client's 20 s read timeout cut a slow start short and
     * the player opened it again from nothing ("Still loading — reopening the video").
     */
    fun loopback(): OkHttpClient = loop ?: synchronized(this) {
        loop ?: OkHttpClient.Builder()
            .dispatcher(okhttp3.Dispatcher().apply { maxRequests = 32; maxRequestsPerHost = 16 })
            .proxy(java.net.Proxy.NO_PROXY)
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(LOOPBACK_READ_TIMEOUT_S, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
            .also { loop = it }
    }

    /** Longer than [dev.asfakul.yumeiro.online.telegram.td.TdFileSource]'s own wait, so the source decides, not the socket. */
    const val LOOPBACK_READ_TIMEOUT_S = 60L

    /** Client that reports redirects instead of following them (link analysis shows the chain). */
    fun noRedirects(context: Context? = null): OkHttpClient =
        get(context).newBuilder().followRedirects(false).followSslRedirects(false).build()
}

/**
 * Minimal in-memory cookie store applied as a network interceptor (so cookies set on any redirect
 * hop are kept). Unlike OkHttp's CookieJar it **merges** with a user-supplied `Cookie` header
 * instead of replacing it, so cookies from playlists / the Headers form are never lost.
 */
class SessionCookies : Interceptor {
    private val store = ConcurrentHashMap<String, Cookie>()

    fun clear() = store.clear()

    fun cookiesFor(url: HttpUrl): List<Cookie> {
        val now = System.currentTimeMillis()
        store.entries.removeAll { it.value.expiresAt < now }
        return store.values.filter { it.matches(url) }
    }

    fun save(url: HttpUrl, setCookieHeaders: List<String>) {
        if (setCookieHeaders.isEmpty()) return
        val headers = okhttp3.Headers.Builder().apply { setCookieHeaders.forEach { add("Set-Cookie", it) } }.build()
        Cookie.parseAll(url, headers).forEach { c -> store["${c.name}|${c.domain}|${c.path}"] = c }
        if (store.size > 300) store.keys.take(store.size - 300).forEach { store.remove(it) }
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        var request = chain.request()
        val jar = cookiesFor(request.url)
        if (jar.isNotEmpty()) {
            val existing = request.header("Cookie")?.takeIf { it.isNotBlank() }
            val existingNames = existing?.split(';')?.map { it.substringBefore('=').trim() }?.toSet().orEmpty()
            val extra = jar.filter { it.name !in existingNames }.joinToString("; ") { "${it.name}=${it.value}" }
            if (extra.isNotEmpty()) {
                request = request.newBuilder().header("Cookie", listOfNotNull(existing, extra).joinToString("; ")).build()
            }
        }
        val response = chain.proceed(request)
        save(request.url, response.headers("Set-Cookie"))
        return response
    }
}
