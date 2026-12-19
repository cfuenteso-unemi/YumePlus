/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lagradost.cloudstream3.MainPageRequest
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.ecosystem.EcosystemRegistry
import dev.asfakul.yumeiro.sources.ecosystem.SkyStreamAdapter
import dev.asfakul.yumeiro.sources.ecosystem.SkyStreamRepoParser
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * r54 item 30 ("only 2–3 SkyStream sources work"; "ScreenScape (HI) didn't load: ScreenScape catalog (TMDB) returned
 * no content"). Root cause in Yumeiro's script runtime, not in the plugins:
 * 1. `setTimeout` ran its callback on the next promise job. Plugins race each request against their own timeout
 *    (`Promise.race(request, setTimeout(reject, 14000))`), so the timeout always won and every answer was dropped.
 * 2. Requests blocked one after another, so a plugin that asks many rows or servers at once ran out of the call's
 *    time, and the per-call request cap (30) refused aggregators outright.
 * The fixture tests are deterministic apart from one public echo host; the last test runs the real TJ-Plugins
 * repository (the one the owner uses) on the real QuickJS. Needs network.
 */
@RunWith(AndroidJUnit4::class)
class R54ScriptEventLoopDeviceTest {
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("YuR54Loop", s)

    private val small = "https://raw.githubusercontent.com/siamform/yumeiro/main/README.md"

    private val js = """
        function withTimeout(p, ms) {
          return new Promise(function (resolve, reject) {
            var t = setTimeout(function () { reject(new Error("timeout")); }, ms);
            p.then(function (v) { clearTimeout(t); resolve(v); }, function (e) { clearTimeout(t); reject(e); });
          });
        }
        async function getHome(cb) {
          // A request raced against a 14 s timeout, like ScreenScape's catalog rows.
          var rows = await Promise.all([1, 2, 3].map(function (i) {
            return withTimeout(http_get("$small"), 14000).then(function (r) { return r.status; }, function (e) { return String(e.message); });
          }));
          // Timers run in time order, after the promise jobs queued before them.
          var order = [];
          await new Promise(function (done) {
            setTimeout(function () { order.push("late"); done(); }, 60);
            setTimeout(function () { order.push("early"); }, 10);
            Promise.resolve().then(function () { order.push("job"); });
          });
          // Distinct urls: items with the same url are one item to the app.
          var item = function (t, k) { return new MultimediaItem({ title: t, url: manifest.baseUrl + "/" + t + "/" + k, type: "movie" }); };
          cb({ success: true, data: { "Rows": rows.map(function (s, k) { return item("status-" + s, k); }), "Order": order.map(item) } });
        }
        async function search(query, cb) {
          // Ten slow requests at once: one after another they need 30 s, more than a call may take.
          var t0 = Date.now();
          var all = await Promise.all([0, 1, 2, 3, 4, 5, 6, 7, 8, 9].map(function (i) {
            return http_get("https://httpbin.org/delay/3?i=" + i).then(function (r) { return r.status; });
          }));
          cb({ success: true, data: [new MultimediaItem({ title: all.join(",") + " in " + (Date.now() - t0) + " ms", url: manifest.baseUrl + "/s", type: "movie" })] });
        }
        function load(url, cb) {
          // 40 requests in one call (more than the old cap of 30).
          var n = 0;
          Promise.all(Array.from({ length: 40 }, function () { return http_get("$small").then(function (r) { if (r.status === 200) n++; }); }))
            .then(function () { cb({ success: true, data: { title: "ok " + n, url: url, type: "movie" } }); });
        }
        function loadStreams(url, cb) { cb({ success: true, data: [] }); }
    """.trimIndent()

    private fun fixture(): Pair<EcosystemRegistry.Installed, File> {
        val p = EcosystemRegistry.Installed("https://fixture.example/r54.json", SourceHub.Ecosystem.SKYSTREAM, "com.fixture.r54", "LoopFixture", "1", "en", emptyMap())
        val dir = File(ctx.cacheDir, "sky-r54-loop").apply { deleteRecursively(); mkdirs() }
        ZipOutputStream(File(dir, SkyStreamRepoParser.SKY_FILE).outputStream()).use { z ->
            z.putNextEntry(ZipEntry("plugin.json")); z.write("""{"packageName":"com.fixture.r54","name":"LoopFixture","domains":[{"url":"https://site.example"}]}""".toByteArray()); z.closeEntry()
            z.putNextEntry(ZipEntry("plugin.js")); z.write(js.toByteArray()); z.closeEntry()
        }
        return p to dir
    }

    @Test fun aRequestRacedAgainstATimerKeepsItsAnswer() = runBlocking {
        val (p, dir) = fixture()
        val home = SkyStreamAdapter.build(ctx, p, dir, "LoopFixture").getMainPage(1, MainPageRequest("Home", "", false))!!
        val rows = home.items.associate { r -> r.name to r.list.map { it.name } }
        log("R54_LOOP home $rows")
        assertEquals("each raced request keeps its answer", listOf("status-200", "status-200", "status-200"), rows["Rows"])
        assertEquals("promise job first, then timers by time", listOf("job", "early", "late"), rows["Order"])
    }

    @Test fun requestsInOneCallRunInParallel() = runBlocking {
        val (p, dir) = fixture()
        val r = runCatching { SkyStreamAdapter.build(ctx, p, dir, "LoopFixture").search("x", 1)?.items.orEmpty().single().name }
        log("R54_LOOP parallel ${r.getOrNull() ?: r.exceptionOrNull()?.message}")
        val text = r.getOrThrow()
        // Every request gets the site's answer (httpbin may rate-limit some with 429; 0 = not answered in the call).
        val codes = text.substringBefore(" in ").split(',')
        assertTrue("ten 3 s requests answer within the call: $text", codes.size == 10 && codes.all { it.length == 3 && it != "000" })
        assertTrue("most were served: $text", codes.count { it == "200" } >= 5)
        val ms = text.substringAfter(" in ").substringBefore(" ms").toLong()
        assertTrue("they ran side by side ($ms ms)", ms < 15_000)
    }

    @Test fun oneCallMayMakeMoreThanThirtyRequests() = runBlocking {
        val (p, dir) = fixture()
        val title = SkyStreamAdapter.build(ctx, p, dir, "LoopFixture").load("https://site.example/x")!!.name
        log("R54_LOOP many $title")
        assertEquals("ok 40", title)
    }

    /** The owner's repository: every plugin's home page. ScreenScape (TMDB catalog) must show rows. */
    @Test fun realTjPluginsShowTheirHomePages(): Unit = runBlocking {
        val repo = "https://raw.githubusercontent.com/Skywave22/TJ-Plugins/main/repo.json"
        val added = EcosystemRegistry.addRepo(ctx, repo)
        log("R54_TJ repo ${added.exceptionOrNull()?.message ?: "ok"}")
        val offered = EcosystemRegistry.available(ctx).filter { (r, _) -> r.url == repo }
        val installed = offered.mapNotNull { (r, e) -> EcosystemRegistry.install(ctx, r, e).onFailure { log("R54_TJ install ${e.id} FAILED ${it.message}") }.getOrNull() }
        EcosystemRegistry.publish(ctx)
        var sources = 0
        var withRows = 0
        val screenScape = ArrayList<Int>()
        try {
            for (p in installed) {
                for (api in runCatching { SkyStreamAdapter.buildAll(ctx, p, EcosystemRegistry.dirOf(ctx, p)) { it } }.getOrDefault(emptyList())) {
                    sources++
                    val t0 = System.currentTimeMillis()
                    val r = withTimeoutOrNull(60_000) { runCatching { api.getMainPage(1, MainPageRequest("Home", "", false)) } }
                    val rows = r?.getOrNull()?.items.orEmpty().filter { it.list.isNotEmpty() }
                    if (rows.isNotEmpty()) withRows++
                    if (p.id.contains("screenscape")) screenScape += rows.size
                    val err = if (r == null) "timeout" else r.exceptionOrNull()?.message
                    log("R54_TJ home ${api.name} ${System.currentTimeMillis() - t0}ms rows=${rows.size} err=${err?.take(160)}")
                }
            }
        } finally {
            installed.forEach { EcosystemRegistry.uninstall(ctx, it.key) }
            EcosystemRegistry.removeRepo(ctx, repo)
        }
        log("R54_TJ summary offered=${offered.size} installed=${installed.size} sources=$sources withRows=$withRows screenScape=$screenScape")
        assertTrue("the repository lists its plugins (${offered.size})", offered.size >= 20)
        assertTrue("ScreenScape shows its TMDB catalog rows: $screenScape", screenScape.isNotEmpty() && screenScape.all { it >= 5 })
        assertTrue("most TJ plugins show a home page ($withRows of $sources)", withRows * 3 >= sources * 2)
    }
}
