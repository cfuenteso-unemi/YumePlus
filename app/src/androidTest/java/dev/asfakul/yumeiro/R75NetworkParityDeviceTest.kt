/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lagradost.cloudstream3.network.buildDefaultClient
import dev.asfakul.yumeiro.network.NetworkClient
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import javax.net.ssl.SSLException

/**
 * r75 network parity (owner: "works on every other app, not on Yumeiro"). Real sites with broken certificates:
 *  - an extension that asks CloudStream for `ignoreSSL = true` reaches them, as in CloudStream;
 *  - the app's own clients and extensions that did not ask still refuse them.
 */
@RunWith(AndroidJUnit4::class)
class R75NetworkParityDeviceTest {
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val broken = listOf("https://expired.badssl.com/", "https://self-signed.badssl.com/", "https://wrong.host.badssl.com/")

    private fun code(client: OkHttpClient, url: String): Any = runCatching {
        client.newCall(Request.Builder().url(url).build()).execute().use { it.code }
    }.getOrElse { it }.also { Log.i("R75Net", "$url -> $it") }

    @Test fun extensionThatAsksForIgnoreSslReachesBrokenCertificates() {
        val lenient = buildDefaultClient(ctx, true)
        broken.forEach { url ->
            val r = code(lenient, url)
            assertTrue("$url answers with ignoreSSL (got $r)", r is Int && r in 200..499)
        }
    }

    @Test fun strictClientsStillRefuseBrokenCertificates() {
        listOf(NetworkClient.get(ctx), buildDefaultClient(ctx, false)).forEach { client ->
            broken.forEach { url ->
                val r = code(client, url)
                assertTrue("$url is refused by a strict client (got $r)", r is SSLException)
            }
        }
    }
}
