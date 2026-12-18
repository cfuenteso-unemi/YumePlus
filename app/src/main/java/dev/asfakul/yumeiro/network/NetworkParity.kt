/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.network

import dev.asfakul.yumeiro.online.web.BrowserCheck
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.UnknownHostException
import java.security.cert.CertificateException
import javax.net.ssl.SSLException

/**
 * r57 network parity (owner directive 22:39): "works in CloudStream / Aniyomi / SkyStream, fails in Yumeiro" is a P0
 * class. Every failed load is put in one cause bucket, so a parity run says why a site failed (DNS, TLS, the site's
 * firewall, a browser check, a region lock…) instead of "no content". Pure → unit tested; the device harness
 * (R57NetworkParityDeviceTest) feeds it real requests.
 */
object NetworkParity {
    enum class Cause { OK, DNS, TLS, TIMEOUT, CONNECT, CHALLENGE, FIREWALL, RATE_LIMITED, GEO_451, HTTP_ERROR, OTHER }

    /** The cause for a call that threw [error] (walks the cause chain: OkHttp wraps the real failure). */
    fun ofError(error: Throwable): Cause {
        var t: Throwable? = error
        var depth = 0
        while (t != null && depth < MAX_DEPTH) {
            causeOf(t)?.let { return it }
            t = t.cause
            depth++
        }
        return Cause.OTHER
    }

    private fun causeOf(t: Throwable): Cause? = when (t) {
        is UnknownHostException -> Cause.DNS
        is SSLException, is CertificateException -> Cause.TLS
        is ConnectException, is NoRouteToHostException -> Cause.CONNECT
        is InterruptedIOException -> Cause.TIMEOUT
        is SocketException -> Cause.CONNECT
        else -> null
    }

    /** The cause for an answered call: HTTP [code] and the browser-check [verdict] of the same response. */
    fun ofResponse(code: Int, verdict: BrowserCheck.Verdict): Cause = when {
        verdict == BrowserCheck.Verdict.CHALLENGE -> Cause.CHALLENGE
        verdict == BrowserCheck.Verdict.BLOCKED -> Cause.FIREWALL
        verdict == BrowserCheck.Verdict.RATE_LIMITED || code == HTTP_TOO_MANY -> Cause.RATE_LIMITED
        code == HTTP_GEO -> Cause.GEO_451
        code in HTTP_OK -> Cause.OK
        else -> Cause.HTTP_ERROR
    }

    /**
     * What Yumeiro's stack changed compared with a bare HTTP client on the same URL: "fixed" when the bare client
     * failed and Yumeiro loaded it, "regressed" when Yumeiro failed where the bare client loaded (a parity bug).
     */
    fun compare(bare: Cause, yumeiro: Cause): String = when {
        bare == yumeiro -> "same"
        yumeiro == Cause.OK -> "fixed"
        bare == Cause.OK -> "regressed"
        else -> "differs"
    }

    private const val MAX_DEPTH = 8
    private const val HTTP_GEO = 451
    private const val HTTP_TOO_MANY = 429
    private val HTTP_OK = 200..399
}
