/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.diagnostics

import androidx.media3.common.PlaybackException
import dev.asfakul.yumeiro.diagnostics.YuError.Kind
import dev.asfakul.yumeiro.diagnostics.YuError.Severity
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.FileNotFoundException
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException

/**
 * Item 70 B: real exception types (and wrapped ones) get the right kind and severity.
 * Robolectric: PlaybackException's constructor reads android.os.SystemClock (CI 51683982833 failed on the plain JVM).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class YuErrorTest {
    private fun k(t: Throwable) = YuError.kind(t)

    @Test fun network() {
        assertEquals(Kind.NETWORK, k(UnknownHostException("api.example.org")))
        assertEquals(Kind.NETWORK, k(SocketTimeoutException("timeout")))
        assertEquals(Kind.NETWORK, k(SSLHandshakeException("bad cert")))
        assertEquals(Kind.NETWORK, k(IOException("unexpected end of stream on https://x.org/")))
        assertEquals(Kind.NETWORK, k(RuntimeException("load failed", UnknownHostException("x"))))
    }

    @Test fun parse() {
        assertEquals(Kind.PARSE, k(org.json.JSONException("Unterminated object")))
        assertEquals(Kind.PARSE, k(NumberFormatException("For input string: \"abc\"")))
        assertEquals(Kind.PARSE, k(IllegalStateException("page", org.json.JSONException("x"))))
    }

    @Test fun auth() {
        assertEquals(Kind.AUTH, k(IOException("HTTP 401")))
        assertEquals(Kind.AUTH, k(IllegalStateException("Trakt said: invalid_grant")))
        assertEquals(Kind.AUTH, k(RuntimeException("status=403 from tracker")))
        assertEquals(Kind.NETWORK, k(IOException("HTTP 503"))) // a server error is not an auth problem
    }

    @Test fun storage() {
        assertEquals(Kind.STORAGE, k(FileNotFoundException("/data/x (No such file or directory)")))
        assertEquals(Kind.STORAGE, k(IOException("write failed: ENOSPC (No space left on device)")))
        assertEquals(Kind.STORAGE, k(RuntimeException("save", IOException("Read-only file system"))))
    }

    @Test fun player() {
        assertEquals(Kind.PLAYER, k(PlaybackException("decoder", null, PlaybackException.ERROR_CODE_DECODING_FAILED)))
        // A player error caused by the network is still the player's to handle (it tries the next source).
        assertEquals(Kind.PLAYER, k(PlaybackException("io", UnknownHostException("cdn"), PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)))
    }

    @Test fun extensionAndUnknown() {
        assertEquals(Kind.EXTENSION, YuError.kind(NullPointerException("ext"), isExtension = { true }))
        assertEquals(Kind.UNKNOWN, k(NullPointerException("x")))
        assertEquals(Kind.UNKNOWN, k(IllegalArgumentException("bad")))
    }

    @Test fun severity() {
        assertEquals(Severity.FATAL, YuError.of(OutOfMemoryError(), uncaught = false).severity)
        assertEquals(Severity.FATAL, YuError.of(RuntimeException("x", OutOfMemoryError()), uncaught = false).severity)
        assertEquals(Severity.FATAL, YuError.of(NullPointerException(), uncaught = true).severity)
        assertEquals(Severity.INFO, YuError.of(java.util.concurrent.CancellationException("left the screen"), uncaught = false).severity)
        assertEquals(Severity.WARNING, YuError.of(UnknownHostException("x"), uncaught = false).severity)
        assertEquals(Severity.ERROR, YuError.of(IllegalStateException("x"), uncaught = false).severity)
        assertEquals("Network (warning)", YuError.of(UnknownHostException("x"), uncaught = false).toString())
    }

    @Test fun selfCausedChainEnds() {
        val a = RuntimeException("a")
        val b = RuntimeException("b", a)
        a.initCause(b) // a cycle must not loop forever
        assertEquals(Kind.UNKNOWN, k(b))
    }
}
