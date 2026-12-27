package dev.asfakul.yumeiro.r71

import com.lagradost.cloudstream3.MainAPI
import com.lagradost.nicehttp.Requests
import dev.asfakul.yumeiro.online.OnlineErrors
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.online.SafeRequests
import dev.asfakul.yumeiro.online.ServerDownException
import dev.asfakul.yumeiro.online.ServerRetry
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 22-Dec item 24: a busy server (502 / 503 / 504, a dropped connection) is asked once more, only for reads; a
 * server still down is said in clear words. A real HTTP server (MockWebServer) answers the extension's `app` helper.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class R71ServerRetryTest {
    private val server = MockWebServer()
    private val app = SafeRequests(Requests(), OkHttpClient())
    private fun url(p: String = "/page") = server.url(p).toString()
    private fun answer(code: Int, body: String = "x", retryAfter: String? = null) =
        server.enqueue(MockResponse.Builder().code(code).body(body).apply { if (retryAfter != null) addHeader("Retry-After", retryAfter) }.build())

    @Before fun up() { server.start(); ServerRetry.forgetForTest() }
    @After fun down() { server.close(); ServerRetry.forgetForTest() }

    @Test fun busyServerIsAskedAgain() = runBlocking {
        answer(503); answer(200, "<html>ok</html>") // no Retry-After: OkHttp itself only repeats a 503 with "Retry-After: 0"
        val r = app.get(url())
        assertEquals(200, r.code)
        assertEquals("<html>ok</html>", r.text)
        assertEquals(2, server.requestCount)
        assertNull(ServerRetry.downCode(server.hostName))
    }

    @Test fun refusalsAndMissingPagesAreNotRetried() = runBlocking {
        answer(404); answer(403)
        assertEquals(404, app.get(url()).code)
        assertEquals(403, app.get(url()).code)
        assertEquals(2, server.requestCount)
    }

    @Test fun writesAreNeverRepeated() = runBlocking {
        answer(503)
        assertEquals(503, app.post(url(), data = mapOf("a" to "b")).code)
        assertEquals(1, server.requestCount)
    }

    @Test fun stillDownIsSaidClearly() = runBlocking {
        answer(502); answer(502)
        assertEquals(502, app.get(url()).code)
        assertEquals(2, server.requestCount)
        assertEquals(502, ServerRetry.downCode(server.hostName))
        val api = object : MainAPI() { override var name = "R71 down"; override var mainUrl = "http://${server.hostName}:${server.port}" }
        val parse = IllegalStateException("Attempt to invoke virtual method on a null object reference")
        val e = OnlineRepository.serverDown(api, parse)
        assertTrue(e is ServerDownException)
        assertSame(parse, e.cause)
        val text = OnlineErrors.friendly(e)
        assertTrue(text, "down or busy" in text && "502" in text)
        // Up again: the next good answer clears it, and errors pass on as they were.
        answer(200)
        app.get(url())
        assertNull(ServerRetry.downCode(server.hostName))
        assertSame(parse, OnlineRepository.serverDown(api, parse))
    }

    @Test fun policy() {
        listOf(408, 500, 502, 503, 504, 520, 522, 524).forEach { assertTrue("$it", ServerRetry.isTransient(it)) }
        listOf(200, 301, 400, 401, 403, 404, 410, 429, 451).forEach { assertFalse("$it", ServerRetry.isTransient(it)) }
        assertTrue(ServerRetry.isTransient(java.net.SocketTimeoutException("timeout")))
        assertTrue(ServerRetry.isTransient(java.net.SocketException("Connection reset")))
        assertTrue(ServerRetry.isTransient(java.io.IOException("unexpected end of stream on http://x")))
        assertFalse(ServerRetry.isTransient(java.net.UnknownHostException("x")))
        assertFalse(ServerRetry.isTransient(java.net.SocketException("socket failed: EPERM (Operation not permitted)")))
        assertEquals(1_000L, ServerRetry.waitMs(1, "1"))
        assertEquals(600L, ServerRetry.waitMs(1, "120")) // a long Retry-After is not waited for
        assertTrue(ServerRetry.isReadMethod("GET") && !ServerRetry.isReadMethod("POST"))
    }
}
