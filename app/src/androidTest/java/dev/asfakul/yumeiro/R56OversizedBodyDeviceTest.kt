/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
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
 * r56 item 30: KatDrama (TJ-Plugins) ran "out of memory" on every device (links probe 50067505828, TV34 50074112131).
 * Its stream check probes all candidate files at once with `Range: bytes=0-2047`; file hosts that ignore the Range send
 * the whole video, and Yumeiro handed the script 5 MB of binary text per probe. SkyStream refuses such a body on its
 * declared length ("too large"), which the TJ check counts as a live file. Fixture: six parallel probes of an 8 MB
 * octet-stream that ignores Range (speed.cloudflare.com) must all come back as "too large", with the stream kept.
 */
@RunWith(AndroidJUnit4::class)
class R56OversizedBodyDeviceTest {
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val js = """
        async function probe(i) {
          var r = await http_get("https://speed.cloudflare.com/__down?bytes=8000000&i=" + i, { "Range": "bytes=0-2047" });
          var st = Number(r.status || r.statusCode || 0);
          if (st === 0 && /too ?large|exceed/i.test(String(r.error || ""))) return "ok";
          return "st=" + st + " len=" + String(r.body || "").length + " err=" + String(r.error || "");
        }
        function getHome(cb) { cb({ success: true, data: {} }); }
        function search(query, cb) { cb({ success: true, data: [] }); }
        function load(url, cb) { cb({ success: true, data: { title: "t", url: url, type: "movie" } }); }
        async function loadStreams(url, cb) {
          try {
            var v = await Promise.all([0, 1, 2, 3, 4, 5].map(probe));
            cb({ success: true, data: [new StreamResult({ url: "https://site.example/v.mp4", source: v.join("|") })] });
          } catch (e) { cb({ success: false, message: String((e && e.message) || e) }); }
        }
    """.trimIndent()

    @Test fun wholeVideoAnswersToARangeProbeAreRefusedNotLoaded() = runBlocking {
        val p = EcosystemRegistry.Installed("https://fixture.example/r56big.json", SourceHub.Ecosystem.SKYSTREAM, "com.fixture.r56big", "BigFixture", "1", "en", emptyMap())
        val dir = File(ctx.cacheDir, "sky-r56-big").apply { deleteRecursively(); mkdirs() }
        ZipOutputStream(File(dir, SkyStreamRepoParser.SKY_FILE).outputStream()).use { z ->
            z.putNextEntry(ZipEntry("plugin.json")); z.write("""{"packageName":"com.fixture.r56big","name":"BigFixture","domains":[{"url":"https://site.example"}]}""".toByteArray()); z.closeEntry()
            z.putNextEntry(ZipEntry("plugin.js")); z.write(js.toByteArray()); z.closeEntry()
        }
        val links = ArrayList<ExtractorLink>()
        val t0 = System.currentTimeMillis()
        val r = runCatching { SkyStreamAdapter.build(ctx, p, dir, "BigFixture").loadLinks("https://site.example/x", false, {}) { links += it } }
        Log.i("YuR56Big", "R56_BIG ${System.currentTimeMillis() - t0}ms links=${links.map { it.name }} err=${r.exceptionOrNull()?.message}")
        assertEquals("the stream survives the probes (${r.exceptionOrNull()?.message})", 1, links.size)
        assertTrue("every probe is refused as too large: ${links[0].name}", "ok|ok|ok|ok|ok|ok" in links[0].name)
    }
}
