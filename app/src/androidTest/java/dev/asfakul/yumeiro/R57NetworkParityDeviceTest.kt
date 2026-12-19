/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.network.NetworkParity
import dev.asfakul.yumeiro.network.NetworkParity.Cause
import dev.asfakul.yumeiro.online.OnlineRuntime
import dev.asfakul.yumeiro.online.web.BrowserCheck
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

/**
 * r57 network parity harness (owner directive 22:39). The same URLs go through a bare HTTP client with CloudStream's
 * agent (what a reference app's extension sends with no helpers) and through Yumeiro's extension stack (DNS fallback /
 * DoH, proxy, browser check, per-site pass). Each result is put in one [Cause] bucket and logged as
 * `YuParity <host> bare=<cause> yumeiro=<cause> <same|fixed|regressed|differs>`. Fixtures must land in their bucket;
 * real sites only fail the test when Yumeiro does worse than the bare client (a parity bug). All URLs run in parallel:
 * one slow or failing site never holds the others.
 */
@RunWith(AndroidJUnit4::class)
class R57NetworkParityDeviceTest {
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val agent = com.lagradost.cloudstream3.USER_AGENT

    private val bare = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).build()

    private val sites = listOf(
        "https://nxsha.space/", "https://animepahe.pw/", "https://emwbd.site/", "https://movibd.top/",
        "https://huh.xdmovies.wtf/", "https://v3-cinemeta.strem.io/manifest.json",
        "https://raw.githubusercontent.com/NivinCNC/CNCVerse-Cloud-Stream-Extension/builds/plugins.json",
        "https://jiotv.data.cdn.jio.com/apis/v3.0/getMobileChannelList/get/?os=android&devicetype=phone",
    )

    private fun probe(client: OkHttpClient, url: String): Pair<Cause, String> = runCatching {
        client.newCall(Request.Builder().url(url).header("User-Agent", agent).build()).execute().use { r ->
            NetworkParity.ofResponse(r.code, BrowserCheck.verdict(r)) to "http ${r.code}"
        }
    }.getOrElse { NetworkParity.ofError(it) to "${it.javaClass.simpleName}: ${it.message?.take(80)}" }

    private fun both(url: String, yumeiro: OkHttpClient): Triple<Cause, Cause, String> {
        val (b, bNote) = probe(bare, url)
        val (y, yNote) = probe(yumeiro, url)
        val host = url.substringAfter("://").substringBefore('/')
        Log.i(TAG, "$host bare=$b yumeiro=$y ${NetworkParity.compare(b, y)} [bare $bNote | yumeiro $yNote]")
        return Triple(b, y, host)
    }

    @Test fun fixturesLandInTheirCause() = runBlocking {
        OnlineRuntime.init(ctx)
        val yumeiro = OnlineRuntime.extensionClient(ctx)
        val server = MockWebServer()
        server.enqueue(MockResponse.Builder().code(451).body("Unavailable For Legal Reasons").build())
        server.enqueue(MockResponse.Builder().code(451).body("Unavailable For Legal Reasons").build())
        server.enqueue(MockResponse.Builder().code(200).body("ok").build())
        server.enqueue(MockResponse.Builder().code(200).body("ok").build())
        server.start()
        try {
            val geo = server.url("/geo").toString()
            val g = both(geo, yumeiro)
            assertEquals("451 = region lock", Cause.GEO_451 to Cause.GEO_451, g.first to g.second)
            assertEquals(Cause.OK, both(server.url("/ok").toString(), yumeiro).second)
            val dns = withTimeoutOrNull(60_000) { kotlinx.coroutines.withContext(Dispatchers.IO) { both("https://no-such-host.yumeiro-parity.invalid/", yumeiro) } }
            assertEquals("unknown name = DNS", Cause.DNS, dns?.second)
            val tls = withTimeoutOrNull(60_000) { kotlinx.coroutines.withContext(Dispatchers.IO) { both("https://expired.badssl.com/", yumeiro) } }
            Log.i(TAG, "tls fixture: $tls")
            // badssl may be unreachable from a runner; when it answers, an expired certificate must be a TLS failure.
            if (tls != null && tls.first == Cause.TLS) assertEquals("expired certificate = TLS", Cause.TLS, tls.second)
        } finally {
            server.close()
        }
    }

    @Test fun yumeiroNeverDoesWorseThanABareClient() = runBlocking {
        OnlineRuntime.init(ctx)
        val yumeiro = OnlineRuntime.extensionClient(ctx)
        val t0 = System.currentTimeMillis()
        val rows = sites.map { url ->
            async(Dispatchers.IO) { withTimeoutOrNull(PER_SITE_MS) { both(url, yumeiro) } ?: Triple(Cause.TIMEOUT, Cause.TIMEOUT, url) }
        }.awaitAll()
        val took = System.currentTimeMillis() - t0
        val summary = rows.groupingBy { it.second }.eachCount()
        Log.i(TAG, "PARITY_SUMMARY ${rows.size} sites in ${took}ms yumeiro=$summary")
        // A regression is re-checked once: the network of a CI runner changes between two calls.
        val regressed = rows.filter { NetworkParity.compare(it.first, it.second) == "regressed" }
            .map { row -> sites.first { it.contains(row.third) } }
            .filter { url -> both(url, yumeiro).let { NetworkParity.compare(it.first, it.second) == "regressed" } }
        assertTrue("Yumeiro failed where a bare client loaded: $regressed", regressed.isEmpty())
        assertTrue("sites run in parallel (one slow site never holds the rest): ${took}ms", took < PER_SITE_MS + 15_000)
    }

    private companion object {
        const val TAG = "YuParity"
        const val PER_SITE_MS = 90_000L
    }
}
