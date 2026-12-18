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
import com.lagradost.cloudstream3.utils.ExtractorLink
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.ecosystem.EcosystemRegistry
import dev.asfakul.yumeiro.sources.ecosystem.SkyStreamAdapter
import dev.asfakul.yumeiro.sources.ecosystem.SkyStreamRepoParser
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * r56 item 30 ("only some SkyStream sources play"): the r55 links probe (50067505828) saw HiCine, RareAnimes and
 * All-in-one stopped with "This source took too long" while their stream lookup was still working. SkyStream gives
 * a plugin call 90 s and the TJ-Plugins plan their lookups for 60 s; Yumeiro stopped every call at 25 s.
 * Fixture: a stream lookup that needs ~32 s (four sequential 8 s answers from a public delay host, as a plugin that
 * tries mirrors one after another) must give its stream; a home page that slow must still be stopped (home and
 * search keep the short budget, many sources answer them at once). Needs network.
 */
@RunWith(AndroidJUnit4::class)
class R56SkyBudgetDeviceTest {
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("YuR56Budget", s)

    private val js = """
        async function slow() {
          var codes = [];
          for (var i = 0; i < 4; i++) { var r = await http_get("https://httpbin.org/delay/8?i=" + i); codes.push(r.status); }
          return codes;
        }
        async function getHome(cb) {
          var codes = await slow();
          cb({ success: true, data: { "Slow": [new MultimediaItem({ title: "home " + codes.join(","), url: manifest.baseUrl + "/h", type: "movie" })] } });
        }
        function search(query, cb) { cb({ success: true, data: [] }); }
        function load(url, cb) { cb({ success: true, data: { title: "t", url: url, type: "movie" } }); }
        async function loadStreams(url, cb) {
          var t0 = Date.now();
          var codes = await slow();
          cb({ success: true, data: [new StreamResult({ url: "https://site.example/v.m3u8", source: "after " + (Date.now() - t0) + " ms " + codes.join(",") })] });
        }
    """.trimIndent()

    private fun fixture(): Pair<EcosystemRegistry.Installed, File> {
        val p = EcosystemRegistry.Installed("https://fixture.example/r56.json", SourceHub.Ecosystem.SKYSTREAM, "com.fixture.r56", "BudgetFixture", "1", "en", emptyMap())
        val dir = File(ctx.cacheDir, "sky-r56-budget").apply { deleteRecursively(); mkdirs() }
        ZipOutputStream(File(dir, SkyStreamRepoParser.SKY_FILE).outputStream()).use { z ->
            z.putNextEntry(ZipEntry("plugin.json")); z.write("""{"packageName":"com.fixture.r56","name":"BudgetFixture","domains":[{"url":"https://site.example"}]}""".toByteArray()); z.closeEntry()
            z.putNextEntry(ZipEntry("plugin.js")); z.write(js.toByteArray()); z.closeEntry()
        }
        return p to dir
    }

    @Test fun aStreamLookupLongerThan25SecondsGivesItsStream() = runBlocking {
        val (p, dir) = fixture()
        val links = ArrayList<ExtractorLink>()
        val t0 = System.currentTimeMillis()
        val r = runCatching { SkyStreamAdapter.build(ctx, p, dir, "BudgetFixture").loadLinks("https://site.example/x", false, {}) { links += it } }
        val ms = System.currentTimeMillis() - t0
        log("R56_BUDGET streams ${ms}ms links=${links.map { it.name }} err=${r.exceptionOrNull()?.message}")
        assertEquals("the slow lookup's stream arrives (${r.exceptionOrNull()?.message})", 1, links.size)
        assertTrue("it really ran past the old 25 s budget ($ms ms)", ms > 26_000)
    }

    @Test fun aHomePageThatSlowIsStillStopped() = runBlocking {
        val (p, dir) = fixture()
        val t0 = System.currentTimeMillis()
        val r = runCatching { SkyStreamAdapter.build(ctx, p, dir, "BudgetFixture").getMainPage(1, MainPageRequest("Home", "", false)) }
        val ms = System.currentTimeMillis() - t0
        log("R56_BUDGET home ${ms}ms ok=${r.isSuccess} err=${r.exceptionOrNull()?.message}")
        assertTrue("home stays on the short budget ($ms ms)", r.isFailure && ms < 30_000)
    }
}
