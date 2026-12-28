/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.network

import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.SocketTimeoutException
import javax.net.ssl.SSLException

/**
 * Some networks don't refuse a blocked site's name; they hand out an address that resets the
 * connection or breaks TLS (common with ISP filtering). When that happens to a host that was
 * resolved by the system DNS, mark it for the encrypted-DNS bypass and retry the request once.
 * GET/HEAD are retried after any blocking-shaped failure. r34 item 19: other methods (extensions' POST APIs) only when
 * the connection failed before anything was sent (connect refused, no route, TLS handshake or certificate refused,
 * connect timeout): a firewall that blocked a POST-only extension used to fail it for good. Nothing is sent twice.
 */
object AutoBypassInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        return try {
            chain.proceed(request)
        } catch (e: IOException) {
            val host = request.url.host
            val config = NetworkSettings.dns.value
            // NBUG-6: the automatic DNS fallback also reacts to a connection failure (its other trigger).
            val eligible = (config.auto || config.fallback && NetworkSettings.fallbackAllowed()) && !config.usesAlternative &&
                canRetry(request.method, e) &&
                SmartDns.lastSourceFor(host) == DnsSource.SYSTEM &&
                Connectivity.online.value &&
                !chain.call().isCanceled()
            if (!eligible || !SmartDns.markBlocked(host)) throw e
            android.util.Log.i("AutoBypass", "${e.javaClass.simpleName} on a system-resolved host: retrying over encrypted DNS")
            try { chain.proceed(request) } catch (retry: IOException) {
                if (retry !== e) { retry.addSuppressed(e) }
                throw retry
            }
        }
    }

    private val RETRYABLE = setOf("GET", "HEAD")

    /** r34 item 19 (pure): whether the request may be sent again over the bypass. */
    internal fun canRetry(method: String, e: IOException): Boolean =
        looksLikeBlocking(e) && (method in RETRYABLE || failedBeforeSending(e))

    /** The failure happened while connecting (TCP or TLS), so the request itself never left the device. */
    internal fun failedBeforeSending(e: IOException): Boolean {
        val chain = generateSequence<Throwable>(e) { it.cause }.take(6).toList()
        return chain.any { t ->
            t is ConnectException || t is NoRouteToHostException ||
                t is javax.net.ssl.SSLHandshakeException || t is javax.net.ssl.SSLPeerUnverifiedException ||
                (t is SocketTimeoutException && t.message.orEmpty().contains("connect", ignoreCase = true))
        }
    }

    /** Failure shapes typical of DNS / SNI filtering (not plain timeouts on slow servers). */
    internal fun looksLikeBlocking(e: IOException): Boolean {
        val chain = generateSequence<Throwable>(e) { it.cause }.take(6).toList()
        return chain.any { t ->
            t is ConnectException || t is NoRouteToHostException || t is SSLException ||
                (t is SocketException && t.message.orEmpty().let { m -> "reset" in m.lowercase() || "refused" in m.lowercase() }) ||
                (t is SocketTimeoutException && t.message.orEmpty().contains("connect", ignoreCase = true))
        }
    }
}
