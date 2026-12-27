/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online

import java.util.concurrent.ConcurrentHashMap

/**
 * 22-Dec item 24: sites that "frequently face server issues". A busy or restarting server answers 502 / 503 / 504
 * (or Cloudflare's 520-524) or drops the connection for a moment; one more try a little later usually works. Every
 * page an extension reads (CloudStream's `app` helper, [SafeRequests]) gets that one quiet retry, only for reads
 * (GET / HEAD: asking twice changes nothing on the site), with a short wait (the server's Retry-After when it gives a
 * small one). A server that is still down is remembered for a minute so the error says so ([downMessage]) instead
 * of the generic "couldn't read the page". The same rule as Ktor's HttpRequestRetry and OkHttp's own connection
 * retry, applied at the HTTP answer. Pure apart from the small host memory.
 */
object ServerRetry {
    /** Tries per read: the first one and one retry. */
    const val TRIES = 2
    private const val BASE_WAIT_MS = 600L
    private const val MAX_WAIT_MS = 2_000L
    private const val DOWN_MEMORY_MS = 60_000L

    private val TRANSIENT = setOf(408, 425, 500, 502, 503, 504, 520, 521, 522, 523, 524, 529)

    fun isReadMethod(method: String): Boolean = method.equals("GET", true) || method.equals("HEAD", true)

    /** A code worth one more try: the server is busy or restarting, not refusing (403) or missing the page (404). */
    fun isTransient(code: Int): Boolean = code in TRANSIENT

    /** A network drop worth one more try (reset, timeout, closed early); not a DNS failure or a blocked network. */
    fun isTransient(e: Throwable): Boolean {
        val chain = generateSequence(e) { it.cause }.take(6).toList()
        return chain.none(::isFinal) && chain.any(::isDrop)
    }

    /** Wait before try [attempt] (1 = the retry). A small Retry-After (seconds) is honoured, a long one is not waited for. */
    fun waitMs(attempt: Int, retryAfter: String?): Long {
        val asked = retryAfter?.trim()?.toLongOrNull()?.times(1000)
        if (asked != null && asked in 0..MAX_WAIT_MS) return asked
        return (BASE_WAIT_MS * attempt).coerceAtMost(MAX_WAIT_MS)
    }

    private class Down(val code: Int, val at: Long)
    private val down = ConcurrentHashMap<String, Down>()

    /** [host] answered [code] even after the retry. */
    fun noteDown(host: String, code: Int, now: Long = System.currentTimeMillis()) {
        if (host.isBlank()) return
        if (down.size > 64) down.clear()
        down[host.lowercase().removePrefix("www.")] = Down(code, now)
    }

    /** [host] answered normally: it is up again. */
    fun noteUp(host: String) { if (down.isNotEmpty()) down.remove(host.lowercase().removePrefix("www.")) }

    /** The code [host] was down with in the last minute, or null. */
    fun downCode(host: String?, now: Long = System.currentTimeMillis()): Int? {
        val h = host?.lowercase()?.removePrefix("www.") ?: return null
        return down[h]?.takeIf { now - it.at < DOWN_MEMORY_MS }?.code
    }

    /** Host of [url] (\"\" when none). */
    fun hostOf(url: String?): String = runCatching { java.net.URI(url.orEmpty().trim()).host.orEmpty() }.getOrDefault("")

    /** Clear words for a site whose server is down, or null when it was not seen down. */
    fun downMessage(siteUrl: String?, now: Long = System.currentTimeMillis()): String? {
        val code = downCode(hostOf(siteUrl), now) ?: return null
        return dev.asfakul.yumeiro.l10n.tr(dev.asfakul.yumeiro.R.string.r71_server_down,
            "This site's server is down or busy (HTTP %1\$d). Yumeiro tried again. Try another source, or try later", code)
    }

    internal fun forgetForTest() = down.clear()
}

/** A failure asking again can't fix: no such host, a pinned certificate, Android blocking the app's network. */
private fun isFinal(t: Throwable): Boolean = t is java.net.UnknownHostException || t is javax.net.ssl.SSLPeerUnverifiedException ||
    t.message.orEmpty().let { "EPERM" in it || "EACCES" in it }

private fun isDrop(t: Throwable): Boolean {
    val m = t.message.orEmpty().lowercase()
    return when (t) {
        is java.net.SocketTimeoutException, is java.io.EOFException -> true
        is java.net.SocketException -> "reset" in m || "closed" in m || "abort" in m
        is java.io.IOException -> "unexpected end of stream" in m || "stream was reset" in m
        else -> false
    }
}

/** 22-Dec item 24: a title or home page that failed because the site's server is down; [message] says so. */
class ServerDownException(message: String, cause: Throwable?) : java.io.IOException(message, cause)
