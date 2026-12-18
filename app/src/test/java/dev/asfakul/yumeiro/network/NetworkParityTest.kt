/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.network

import dev.asfakul.yumeiro.network.NetworkParity.Cause
import dev.asfakul.yumeiro.online.web.BrowserCheck.Verdict
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException

class NetworkParityTest {
    @Test fun errorsMapToTheirCause() {
        assertEquals(Cause.DNS, NetworkParity.ofError(UnknownHostException("x.invalid")))
        assertEquals(Cause.TLS, NetworkParity.ofError(SSLHandshakeException("expired")))
        assertEquals(Cause.TIMEOUT, NetworkParity.ofError(SocketTimeoutException("t")))
        assertEquals(Cause.CONNECT, NetworkParity.ofError(ConnectException("refused")))
        assertEquals(Cause.OTHER, NetworkParity.ofError(IllegalStateException("x")))
    }

    @Test fun wrappedErrorsUseTheRealCause() {
        assertEquals(Cause.DNS, NetworkParity.ofError(IOException("wrap", UnknownHostException("h"))))
        assertEquals(Cause.TLS, NetworkParity.ofError(RuntimeException(IOException(SSLHandshakeException("c")))))
    }

    @Test fun responsesMapToTheirCause() {
        assertEquals(Cause.OK, NetworkParity.ofResponse(200, Verdict.NONE))
        assertEquals(Cause.OK, NetworkParity.ofResponse(302, Verdict.NONE))
        assertEquals(Cause.CHALLENGE, NetworkParity.ofResponse(403, Verdict.CHALLENGE))
        assertEquals(Cause.CHALLENGE, NetworkParity.ofResponse(200, Verdict.CHALLENGE))
        assertEquals(Cause.FIREWALL, NetworkParity.ofResponse(403, Verdict.BLOCKED))
        assertEquals(Cause.RATE_LIMITED, NetworkParity.ofResponse(429, Verdict.NONE))
        assertEquals(Cause.GEO_451, NetworkParity.ofResponse(451, Verdict.NONE))
        assertEquals(Cause.HTTP_ERROR, NetworkParity.ofResponse(404, Verdict.NONE))
    }

    @Test fun comparisonNamesFixesAndRegressions() {
        assertEquals("fixed", NetworkParity.compare(Cause.CHALLENGE, Cause.OK))
        assertEquals("regressed", NetworkParity.compare(Cause.OK, Cause.FIREWALL))
        assertEquals("same", NetworkParity.compare(Cause.DNS, Cause.DNS))
        assertEquals("differs", NetworkParity.compare(Cause.CHALLENGE, Cause.FIREWALL))
    }
}
