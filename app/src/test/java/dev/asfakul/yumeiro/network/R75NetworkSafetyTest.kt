/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.network

import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Request
import okhttp3.Response
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * r75 crash audit: an async call (NiceHttp, Coil, extensions all use `enqueue`) whose interceptor throws anything but
 * an IOException used to be re-thrown by OkHttp on its dispatcher thread: an uncaught exception, the app closed.
 * With [CrashSafeCalls] first on the shared client the call fails with an IOException and nothing escapes.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class R75NetworkSafetyTest {
    private val server = MockWebServer()
    private val uncaught = CopyOnWriteArrayList<Throwable>()
    private var previous: Thread.UncaughtExceptionHandler? = null

    @Before fun setUp() {
        server.start()
        previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, e -> uncaught += e }
    }

    @After fun tearDown() {
        Thread.setDefaultUncaughtExceptionHandler(previous)
        server.close()
    }

    private fun enqueueWith(error: Throwable): Throwable? {
        server.enqueue(MockResponse.Builder().body("ok").build())
        val client = NetworkClient.get(null).newBuilder().addInterceptor { throw error }.build()
        val done = CountDownLatch(1)
        var failure: Throwable? = null
        client.newCall(Request.Builder().url(server.url("/x")).build()).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { failure = e; done.countDown() }
            override fun onResponse(call: Call, response: Response) { response.close(); done.countDown() }
        })
        assertTrue("the call finished", done.await(10, TimeUnit.SECONDS))
        Thread.sleep(300) // OkHttp re-throws right after the failure callback
        return failure
    }

    @Test fun runtimeErrorInAnInterceptorFailsTheCallNotTheApp() {
        val failure = enqueueWith(IllegalStateException("boom"))
        assertEquals("nothing escaped to the dispatcher thread: $uncaught", emptyList<Throwable>(), uncaught.toList())
        assertTrue("the caller sees the real error as the cause: $failure", failure?.cause is IllegalStateException)
    }

    @Test fun errorInAnInterceptorFailsTheCallNotTheApp() {
        enqueueWith(NoClassDefFoundError("com/example/Missing"))
        assertEquals("nothing escaped to the dispatcher thread: $uncaught", emptyList<Throwable>(), uncaught.toList())
    }

    @Test fun ioErrorsPassThroughUnchanged() {
        val io = java.net.SocketTimeoutException("slow")
        val failure = enqueueWith(io)
        assertTrue("same IOException reaches the caller: $failure", failure === io)
        assertEquals(emptyList<Throwable>(), uncaught.toList())
    }

    @Test fun cancellationOnTheCallersThreadStaysACancellation() {
        server.enqueue(MockResponse.Builder().body("ok").build())
        val c = java.util.concurrent.CancellationException("caller cancelled")
        val client = NetworkClient.get(null).newBuilder().addInterceptor { throw c }.build()
        val thrown = runCatching { client.newCall(Request.Builder().url(server.url("/x")).build()).execute().close() }.exceptionOrNull()
        assertTrue("a blocking call keeps the caller's cancellation: $thrown", thrown === c)
    }

    @Test fun cancellationInAnAsyncCallFailsTheCallNotTheApp() {
        enqueueWith(java.util.concurrent.CancellationException("inside an async call"))
        assertEquals("nothing escaped to the dispatcher thread: $uncaught", emptyList<Throwable>(), uncaught.toList())
    }

    @Test fun guardIsTheFirstInterceptor() {
        assertTrue("CrashSafeCalls must come first: ${NetworkClient.get(null).interceptors}",
            NetworkClient.get(null).interceptors.firstOrNull() === CrashSafeCalls)
    }
}
