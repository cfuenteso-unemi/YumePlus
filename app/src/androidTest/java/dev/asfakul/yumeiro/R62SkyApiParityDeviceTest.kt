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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.URLDecoder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * r62 item 30 ("only 2–3 SkyStream sources work"): the parts of SkyStream's plugin API that TJ-Plugins use and
 * Yumeiro did not give. A fixture plugin, run as each call runs in Yumeiro (a new engine per call):
 *  - getPreference / setPreference (130 uses in TJ-Plugins: working mirror, relay list, Net77's verified session and
 *    title cache, CineFreak's cookies). load() stores, loadStreams() (the next call) must read them back.
 *  - response.finalUrl after a redirect (TJ's network guard and SSRMovies read it), set-cookie as a list.
 *  - a POST body with no Content-Type goes as a form, an object body form-encoded, http_post(url, {headers, body}).
 * Needs network (httpbingo.org echoes the request). Log tag YuR62Sky.
 */
@RunWith(AndroidJUnit4::class)
class R62SkyApiParityDeviceTest {
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("YuR62Sky", s)

    private fun js(run: String) = """
        function getHome(cb) { cb({ success: true, data: {} }); }
        function search(query, cb) { cb({ success: true, data: [] }); }
        function load(url, cb) {
          setPreference("s_$run", "kept");
          setPreference("o_$run", { a: 1 });
          setPreference("n_$run", 42);
          cb({ success: true, data: new MultimediaItem({ title: "t", url: url, type: "movie" }) });
        }
        async function loadStreams(url, cb) {
          var out = {};
          out.hasPrefs = typeof getPreference === "function" && typeof setPreference === "function";
          if (out.hasPrefs) {
            out.s = await getPreference("s_$run");
            out.o = await getPreference("o_$run");
            out.n = await getPreference("n_$run");
            out.none = await getPreference("never_$run");
          }
          var B = "https://httpbingo.org";
          var r1 = await http_get(B + "/redirect-to?url=" + encodeURIComponent(B + "/get?landed=1"), {});
          out.finalUrl = String(r1.finalUrl || "");
          var r2 = await http_get(B + "/response-headers?Set-Cookie=a%3D1&Set-Cookie=b%3D2", {});
          var sc = r2.headers["set-cookie"] || r2.headers["Set-Cookie"];
          out.cookieList = Array.isArray(sc) ? sc.length : -1;
          function form(r) { try { var j = JSON.parse(r.body); return JSON.stringify(j.form || {}); } catch (e) { return "bad " + r.status; } }
          out.formString = form(await http_post(B + "/post", {}, "q=a+b"));
          out.formObject = form(await http_post(B + "/post", {}, { q: "a b" }));
          out.formWrapped = form(await http_post(B + "/post", { headers: {}, body: "q=a+b" }));
          cb({ success: true, data: [new StreamResult({ url: "https://site.example/v.m3u8?r=" + encodeURIComponent(JSON.stringify(out)), source: "R" })] });
        }
    """.trimIndent()

    private fun fixture(run: String): Pair<EcosystemRegistry.Installed, File> {
        val p = EcosystemRegistry.Installed("https://fixture.example/r62.json", SourceHub.Ecosystem.SKYSTREAM, "com.fixture.r62", "ApiFixture", "1", "en", emptyMap())
        val dir = File(ctx.cacheDir, "sky-r62-api").apply { deleteRecursively(); mkdirs() }
        ZipOutputStream(File(dir, SkyStreamRepoParser.SKY_FILE).outputStream()).use { z ->
            z.putNextEntry(ZipEntry("plugin.json")); z.write("""{"packageName":"com.fixture.r62","name":"ApiFixture","domains":[{"url":"https://site.example"}]}""".toByteArray()); z.closeEntry()
            z.putNextEntry(ZipEntry("plugin.js")); z.write(js(run).toByteArray()); z.closeEntry()
        }
        return p to dir
    }

    @Test fun skyStreamApiAsTjPluginsUseIt(): Unit = runBlocking {
        val run = System.currentTimeMillis().toString()
        val (p, dir) = fixture(run)
        val api = SkyStreamAdapter.build(ctx, p, dir, "ApiFixture")
        val loaded = runCatching { api.load("https://site.example/x") }
        val links = ArrayList<ExtractorLink>()
        val r = runCatching { api.loadLinks("https://site.example/x", false, {}) { links += it } }
        log("R62_SKY_API load=${loaded.exceptionOrNull()?.message} links=${links.size} err=${r.exceptionOrNull()?.message}")
        assertTrue("the fixture answered (${r.exceptionOrNull()?.message})", links.size == 1)
        val out = Json.parseToJsonElement(URLDecoder.decode(links[0].url.substringAfter("?r="), "UTF-8")).jsonObject
        log("R62_SKY_API $out")
        fun s(k: String) = (out[k] as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content
        assertEquals("getPreference/setPreference exist ($out)", "true", out["hasPrefs"]?.jsonPrimitive?.content)
        assertEquals("a string kept from the last call", "kept", s("s"))
        assertEquals("an object kept as JSON", """{"a":1}""", s("o"))
        assertEquals("a number kept as text", "42", s("n"))
        assertEquals("a key never set is null", "null", out["none"].toString())
        assertTrue("finalUrl is where the redirect ended (${s("finalUrl")})", s("finalUrl").orEmpty().contains("landed=1"))
        assertEquals("set-cookie is a list of 2", "2", out["cookieList"]?.jsonPrimitive?.content)
        val q = """{"q":["a b"]}"""
        assertEquals("a string body with no type goes as a form", q, s("formString"))
        assertEquals("an object body goes form-encoded", q, s("formObject"))
        assertEquals("http_post(url, {headers, body})", q, s("formWrapped"))
    }
}
