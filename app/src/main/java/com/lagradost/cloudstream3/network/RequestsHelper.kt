package com.lagradost.cloudstream3.network

import android.content.Context
import com.lagradost.cloudstream3.USER_AGENT
import com.lagradost.nicehttp.Requests
import dev.asfakul.yumeiro.online.OnlineRuntime
import okhttp3.Headers
import okhttp3.Headers.Companion.toHeaders
import okhttp3.OkHttpClient

/** CloudStream-compatible client setup: extensions get the app's network stack (DNS, browser checks). */
fun Requests.initClient(context: Context) {
    this.baseClient = buildDefaultClient(context)
}

fun Requests.initClient(context: Context, ignoreSSL: Boolean = false) {
    this.baseClient = buildDefaultClient(context, ignoreSSL)
}

fun buildDefaultClient(context: Context): OkHttpClient = buildDefaultClient(context, false)

/**
 * r75 network parity: CloudStream skips certificate checks only when the extension asks (`ignoreSSL = true`, for
 * mirrors with expired or self-signed certificates). This flag used to be dropped, so those mirrors failed here only.
 * The relaxed client goes to the [Requests] object the extension set up; the app's own clients stay strict.
 */
fun buildDefaultClient(context: Context, ignoreSSL: Boolean = false): OkHttpClient =
    if (ignoreSSL) OnlineRuntime.extensionClientIgnoringSsl(context) else OnlineRuntime.extensionClient(context)

private val DEFAULT_HEADERS = mapOf("user-agent" to USER_AGENT)

/** Set headers > set cookies > default headers. */
fun getHeaders(headers: Map<String, String>, cookie: Map<String, String>): Headers {
    val cookieMap = if (cookie.isNotEmpty()) mapOf("Cookie" to cookie.entries.joinToString(" ") { "${it.key}=${it.value};" }) else mapOf()
    return (DEFAULT_HEADERS + headers + cookieMap).toHeaders()
}
