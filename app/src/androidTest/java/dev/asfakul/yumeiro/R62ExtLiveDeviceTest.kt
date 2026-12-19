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
import com.lagradost.cloudstream3.AnimeLoadResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.MovieLoadResponse
import com.lagradost.cloudstream3.TvSeriesLoadResponse
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.sources.ecosystem.EcosystemRegistry
import dev.asfakul.yumeiro.sources.ecosystem.SkyStreamAdapter
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

/**
 * r62 items 29 + 30, with the real files (owner: XD MOVIE and most SkyStream sources fail in Yumeiro, work in
 * CloudStream / SkyStream on the same phone). Each source goes home → search → title → links as a user does, timed,
 * and one line per source says how far it got and why it stopped (tag YuR62Ext), for AUDIT_EXTENSIONS.md.
 * Live sites seen from CI's datacenter: a site that blocks that network is a named external reason, not a pass.
 */
@RunWith(AndroidJUnit4::class)
class R62ExtLiveDeviceTest {
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("YuR62Ext", s)
    private val plain = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).build()

    private fun firstData(r: LoadResponse): String? = when (r) {
        is MovieLoadResponse -> r.dataUrl
        is TvSeriesLoadResponse -> r.episodes.firstOrNull()?.data
        is AnimeLoadResponse -> r.episodes.values.firstOrNull { it.isNotEmpty() }?.firstOrNull()?.data
        else -> null
    }

    /** One source: how far it got. */
    private data class Run(val name: String, val rows: Int, val filled: Int, val search: Int, val loaded: Boolean, val links: Int, val stage: String, val err: String?)

    private suspend fun walk(api: MainAPI, queries: List<String>): Run {
        var stage = "home"
        var rows = 0; var filled = 0; var hits = 0; var loaded = false; var links = 0
        val t0 = System.currentTimeMillis()
        val r = withTimeoutOrNull(240_000) {
            runCatching {
                val home = withTimeoutOrNull(130_000) {
                    api.mainPage.flatMap { mp -> runCatching { api.getMainPage(1, MainPageRequest(mp.name, mp.data, false))?.items.orEmpty() }.getOrDefault(emptyList()) }
                } ?: error("home timed out")
                rows = home.size; filled = home.count { it.list.isNotEmpty() }
                log("R62_ROWS ${api.name} ${home.map { it.name + ":" + it.list.size }.take(24)}")
                stage = "search"
                for (q in queries) {
                    hits = runCatching { withTimeoutOrNull(60_000) { api.search(q, 1) }?.items?.size ?: -1 }.getOrElse { log("R62_SEARCH ${api.name} '$q' ${it.message?.take(160)}"); -2 }
                    if (hits > 0) break
                }
                val item = home.flatMap { it.list }.firstOrNull() ?: error("no home titles")
                stage = "load"
                val d = withTimeoutOrNull(90_000) { api.load(item.url) } ?: error("load gave nothing / timed out")
                loaded = true
                val data = firstData(d) ?: error("no playable entry")
                stage = "links"
                withTimeoutOrNull(90_000) { api.loadLinks(data, false, {}) { l -> links++; if (links <= 2) log("R62_LINK ${api.name} ${l.source} ${l.url.take(100)} → ${probe(l.url, l.headers, l.referer)}") } }
                if (links == 0) error("no links")
                stage = "done"
            }
        }
        val err = if (r == null) "timeout at $stage" else r.exceptionOrNull()?.let { (it.message ?: it.javaClass.simpleName).take(200) }
        val out = Run(api.name, rows, filled, hits, loaded, links, stage, err)
        log("R62_SRC ${api.name} stage=$stage rows=$filled/$rows search=$hits loaded=$loaded links=$links ${System.currentTimeMillis() - t0}ms err=$err")
        return out
    }

    private fun probe(url: String, headers: Map<String, String>, referer: String?): String = runCatching {
        val b = Request.Builder().url(url)
        headers.forEach { (k, v) -> runCatching { b.header(k, v) } }
        referer?.takeIf { it.isNotBlank() && headers.keys.none { it.equals("Referer", true) } }?.let { b.header("Referer", it) }
        plain.newCall(b.header("Range", "bytes=0-2047").build()).execute().use { r -> "HTTP ${r.code} ${r.header("content-type")}" }
    }.getOrElse { "error ${it.javaClass.simpleName}: ${it.message?.take(80)}" }

    /** What the same request gets through Yumeiro's extension client and a bare client (A/B for an engine cause). */
    private fun ab(url: String, headers: Map<String, String>) {
        fun code(c: OkHttpClient): String = runCatching {
            val b = Request.Builder().url(url)
            headers.forEach { (k, v) -> b.header(k, v) }
            c.newCall(b.build()).execute().use { r -> "HTTP ${r.code} cf=${r.header("cf-mitigated")} ${r.body?.string().orEmpty().take(80).replace('\n', ' ')}" }
        }.getOrElse { "error ${it.javaClass.simpleName}: ${it.message?.take(80)}" }
        log("R62_AB $url app=${code(com.lagradost.cloudstream3.app.baseClient)} bare=${code(plain)}")
    }

    @Test fun xdMoviesHomeSearchLoadLinks() {
        val sc = ActivityScenario.launch(MainActivity::class.java)
        try {
            runBlocking {
                ExtensionManager.start(ctx); ExtensionManager.ensureLoaded(ctx)
                val before = APIHolder.allProviders.toList().toSet()
                val inst = runCatching { ExtensionManager.installFromUrl(ctx, XD, dev.asfakul.yumeiro.online.ExtensionReview.Mode.AUTO) }
                inst.exceptionOrNull()?.let { Log.e("YuR62Ext", "XD install failed", it) }
                val apis = (APIHolder.allProviders.toList() - before).ifEmpty { APIHolder.allProviders.filter { it.name.contains("XD", true) } }
                log("XD installed=${inst.isSuccess} providers=${apis.map { it.name + "@" + it.mainUrl }}")
                val ua = dev.asfakul.yumeiro.online.web.BrowserCheck.userAgent()
                apis.firstOrNull()?.let { a ->
                    ab(a.mainUrl + "/", mapOf("User-Agent" to ua))
                    ab(a.mainUrl + "/php/search_api.php?query=Deadpool&fuzzy=true", mapOf("User-Agent" to ua, "x-requested-with" to "XMLHttpRequest",
                        "x-auth-token" to String(android.util.Base64.decode("NzI5N3Nra2loa2Fqd25zZ2FrbGFrc2h1d2Q=", 0))))
                }
                val runs = apis.map { walk(it, listOf("Deadpool", "Avengers")) }
                // App pipeline too: what the user sees on the extension's page.
                apis.forEach { a ->
                    val rows = runCatching { withTimeoutOrNull(150_000) { dev.asfakul.yumeiro.online.OnlineRepository.home(a, force = true) } }
                    log("R62_XD_APP ${a.name} rows=${rows.getOrNull()?.size} err=${rows.exceptionOrNull()?.message}")
                    val hits = runCatching { withTimeoutOrNull(60_000) { dev.asfakul.yumeiro.online.OnlineRepository.searchPage(a, "Deadpool", 1) } }
                    log("R62_XD_APP ${a.name} search=${hits.getOrNull()?.size} err=${hits.exceptionOrNull()?.message}")
                }
                assertTrue("XD Movies did not install: ${inst.exceptionOrNull()}", inst.isSuccess && apis.isNotEmpty())
                assertTrue("XD Movies home/search: $runs", runs.all { it.filled > 0 && it.search > 0 })
            }
        } finally { sc.close() }
    }

    @Test fun tjPluginsEverySource(): Unit = runBlocking {
        EcosystemRegistry.addRepo(ctx, TJ)
        val offered = EcosystemRegistry.available(ctx).filter { (r, _) -> r.url == TJ }
        val installed = offered.mapNotNull { (r, e) -> EcosystemRegistry.install(ctx, r, e).getOrNull() }
        EcosystemRegistry.publish(ctx)
        val runs = ArrayList<Run>()
        try {
            for (p in installed) {
                val apis = runCatching { SkyStreamAdapter.buildAll(ctx, p, EcosystemRegistry.dirOf(ctx, p)) { it } }
                    .onFailure { log("R62_SRC ${p.name} build failed ${it.message}") }.getOrDefault(emptyList())
                for (api in apis) runs += walk(api, listOf("Avengers", "Naruto"))
            }
        } finally {
            installed.forEach { EcosystemRegistry.uninstall(ctx, it.key) }
            EcosystemRegistry.removeRepo(ctx, TJ)
        }
        val home = runs.count { it.filled > 0 }
        log("R62_TJ summary installed=${installed.size} sources=${runs.size} home=$home search=${runs.count { it.search > 0 }} loaded=${runs.count { it.loaded }} played=${runs.count { it.links > 0 }}")
        assertTrue("the repository installs (${installed.size})", installed.size >= 20)
        assertTrue("most sources show a home page ($home of ${runs.size})", home * 4 >= runs.size * 3)
    }

    private companion object {
        const val XD = "https://raw.githubusercontent.com/phisher98/cloudstream-extensions-phisher/builds/XDMovies.cs3"
        const val TJ = "https://raw.githubusercontent.com/Skywave22/TJ-Plugins/main/repo.json"
    }
}
