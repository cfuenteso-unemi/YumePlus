/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lagradost.cloudstream3.APIHolder
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.ExtensionReview
import dev.asfakul.yumeiro.online.LinkEvent
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.online.OnlineRuntime
import dev.asfakul.yumeiro.online.searchFirstPage
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r56 item 26 (a probe, not a gate): the extensions the r55 sweep (50061933977) saw open a title but give no link.
 * For each one the first home title is opened and its links asked for with the app's own budget (2 min), while every
 * request of the extension is written to logcat (tag YuTrace: method, host, path without query, answer, redirect
 * target host). The audit reads the trace to tell an engine fault (a request Yumeiro sends differently, a redirect or
 * cookie it loses) from a site one (a dead host, a challenge, a region). Argument `only`: internal names, comma-separated.
 */
@RunWith(AndroidJUnit4::class)
class R56ZeroLinksTraceDeviceTest {
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext

    private object Trace : Interceptor {
        @Volatile var tag = ""
        override fun intercept(chain: Interceptor.Chain): Response {
            val r = chain.request()
            val where = "${r.method} ${r.url.host}${r.url.encodedPath.take(60)}"
            val res = try { chain.proceed(r) } catch (e: java.io.IOException) {
                Log.i("YuTrace", "$tag $where ${e.javaClass.simpleName}: ${e.message.orEmpty().take(80)}"); throw e
            }
            val to = res.header("location")?.let { runCatching { r.url.resolve(it)?.host }.getOrNull() }
            val cf = if (res.header("cf-mitigated") != null) " cf-challenge" else ""
            Log.i("YuTrace", "$tag $where ${res.code}$cf${to?.let { " -> $it" }.orEmpty()} ${res.header("content-type").orEmpty().take(30)}")
            return res
        }
    }

    @Test fun zeroLinkExtensionsTraced() {
        val only = (InstrumentationRegistry.getArguments().getString("only") ?: DEFAULT).split(',').map { it.trim().lowercase() }.toSet()
        dev.asfakul.yumeiro.online.BackgroundLoad.testBackground = false
        dev.asfakul.yumeiro.online.BackgroundLoad.testSettled = true
        val screen = ActivityScenario.launch(MainActivity::class.java)
        ExtensionManager.start(ctx); runBlocking { ExtensionManager.ensureLoaded(ctx) }
        OnlineRuntime.init(ctx)
        com.lagradost.cloudstream3.app.baseClient = OnlineRuntime.extensionClient(ctx).newBuilder().addNetworkInterceptor(Trace).build()
        val index = OkHttpClient().newCall(Request.Builder().url("https://raw.githubusercontent.com/siamform/yumeiro/extensions/index.json").build())
            .execute().use { JSONObject(it.body.string()) }.getJSONArray("extensions")
        val picked = (0 until index.length()).map { index.getJSONObject(it) }
            .filter { it.optBoolean("primary", true) && it.optString("url").endsWith(".cs3") && it.optString("internalName").lowercase() in only }
            .sortedBy { it.optInt("rank", Int.MAX_VALUE) }.distinctBy { it.optString("internalName").lowercase() }
        var ran = 0
        for (e in picked) {
            val name = e.optString("internalName")
            Trace.tag = name
            val before = APIHolder.allProviders.map { it.name }.toSet()
            val inst = runCatching { runBlocking { ExtensionManager.installFromUrl(ctx, e.getString("url"), ExtensionReview.Mode.AUTO) } }.getOrNull()
            val api: MainAPI? = APIHolder.allProviders.firstOrNull { a -> a.name !in before || (inst != null && ExtensionManager.extensionOf(a)?.key == inst.key) }
            val out = StringBuilder("R56_TRACE $name")
            if (api != null) runBlocking {
                val first = withTimeoutOrNull(30_000) {
                    runCatching {
                        val pg = api.mainPage.firstOrNull()
                        (if (pg != null) api.getMainPage(1, MainPageRequest(pg.name, pg.data, pg.horizontalImages))?.items?.flatMap { it.list }?.firstOrNull() else null)
                            ?: api.searchFirstPage("love")?.firstOrNull()
                    }.getOrNull()
                }
                out.append(" title=${first?.name?.take(40)}")
                val d = first?.let { withTimeoutOrNull(60_000) { runCatching { OnlineRepository.load(api, it.url, force = true) }.getOrNull() } }
                val data = d?.playData ?: d?.episodes?.values?.firstOrNull()?.firstOrNull()?.data
                out.append(" load=${d != null} data=${data != null}")
                if (data != null) {
                    val t0 = System.currentTimeMillis()
                    val ev = mutableListOf<LinkEvent>()
                    val done = withTimeoutOrNull(135_000) { OnlineRepository.links(api, data).collect { ev += it }; true }
                    val firstLinkMs = ev.indexOfFirst { it is LinkEvent.Link }
                    out.append(" links=${ev.count { it is LinkEvent.Link }} skipped=${ev.filterIsInstance<LinkEvent.Skipped>().map { it.kind.name }.groupingBy { it }.eachCount()}")
                    out.append(" ms=${System.currentTimeMillis() - t0} finished=${done == true} firstLinkIdx=$firstLinkMs")
                    (ev.lastOrNull { it is LinkEvent.Done } as? LinkEvent.Done)?.error?.let { out.append(" error=${it.take(120)}") }
                }
            } else out.append(" no provider")
            Log.i("YuTrace", out.toString())
            ran++
            inst?.let { x -> runCatching { runBlocking { ExtensionManager.uninstall(ctx, x.key) } } }
        }
        screen.close()
        assertTrue("no extension ran", ran > 0)
    }

    private companion object {
        const val DEFAULT = "Cinefreak,SuperStream,Watch32,Tamilian,MovieNestBD,Rtally,UAFlixProvider,KinoTronProvider," +
            "VegaMoviesProvider,UaKinoCXProvider,3isk,StremioAddon,Hindmoviez,Animedubhindi"
    }
}
