package dev.asfakul.yumeiro

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lagradost.cloudstream3.MainAPI
import dev.asfakul.yumeiro.online.OnlineErrors
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.online.ServerDownException
import dev.asfakul.yumeiro.online.ServerRetry
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 22-Dec item 24: through the app's real extension HTTP stack on the phone (CloudStream's `app` helper on Yumeiro's
 * OkHttp client: smart DNS, proxy, bypass and diagnostics interceptors), a busy server is asked once more and a
 * server still down after that says so in clear words. Log tag R71_RETRY, RESULT_RETRY PASS.
 */
@RunWith(AndroidJUnit4::class)
class R71ServerRetryDeviceTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val server = MockWebServer()

    @Before fun up() {
        dev.asfakul.yumeiro.online.OnlineRuntime.init(ctx)
        dev.asfakul.yumeiro.cache.DataCache.init(ctx)
        server.start(); ServerRetry.forgetForTest()
    }
    @After fun down() { server.close(); ServerRetry.forgetForTest() }

    @Test fun retryAndClearMessage(): Unit = runBlocking {
        val app = com.lagradost.cloudstream3.app
        server.enqueue(MockResponse.Builder().code(503).body("busy").build())
        server.enqueue(MockResponse.Builder().code(200).body("<html>ok</html>").build())
        val r = app.get(server.url("/home").toString())
        assertEquals(200, r.code); assertEquals(2, server.requestCount)
        Log.i("R71_RETRY", "BUSY PASS")

        server.enqueue(MockResponse.Builder().code(504).build()); server.enqueue(MockResponse.Builder().code(504).build())
        assertEquals(504, app.get(server.url("/title").toString()).code)
        val api = object : MainAPI() { override var name = "R71 retry"; override var mainUrl = server.url("/").toString().trimEnd('/') }
        val e = OnlineRepository.serverDown(api, IllegalStateException("parse"))
        assertTrue(e is ServerDownException)
        val text = OnlineErrors.friendly(e)
        Log.i("R71_RETRY", "DOWN PASS $text")
        assertTrue(text, "504" in text && "down or busy" in text)

        server.enqueue(MockResponse.Builder().code(503).build())
        assertEquals(503, app.post(server.url("/form").toString(), data = mapOf("a" to "b")).code)
        assertEquals(5, server.requestCount)
        Log.i("R71_RETRY", "RESULT_RETRY PASS")
    }
}
