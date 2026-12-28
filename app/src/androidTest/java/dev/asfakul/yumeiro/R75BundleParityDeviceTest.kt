/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.sources.ecosystem.ScriptRuntime
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r75 bundle parity (owner MEGA RULE 3) on the real QuickJS engine: the WebCrypto `crypto` global that Nuvio's
 * host and the browser-based hosts give plugins (42 real Nuvio providers call crypto.subtle unguarded). Same
 * standard vectors as R75WebCryptoTest; the SkyStream prelude must still add its crypto.decryptAES.
 */
@RunWith(AndroidJUnit4::class)
class R75BundleParityDeviceTest {
    private val js = """
        function te(s) { return new TextEncoder().encode(s); }
        function hex(b) { return Array.from(new Uint8Array(b)).map(x => x.toString(16).padStart(2, "0")).join(""); }
        function unhex(h) { return new Uint8Array(h.match(/../g).map(x => parseInt(x, 16))); }
        exports.run = async function () {
          const s = crypto.subtle, out = {};
          out.sha256 = hex(await s.digest("SHA-256", te("abc")));
          const hk = await s.importKey("raw", te("key"), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
          out.hmac = hex(await s.sign("HMAC", hk, te("The quick brown fox jumps over the lazy dog")));
          const gk = await s.importKey("raw", new Uint8Array(16), "AES-GCM", false, ["encrypt", "decrypt"]);
          const ct = await s.encrypt({ name: "AES-GCM", iv: new Uint8Array(12) }, gk, new Uint8Array(16));
          out.gcm = hex(ct);
          out.gcmBack = hex(await s.decrypt({ name: "AES-GCM", iv: new Uint8Array(12) }, gk, ct));
          const ck = await s.importKey("raw", unhex("2b7e151628aed2a6abf7158809cf4f3c"), "AES-CTR", false, ["encrypt"]);
          out.ctr = hex(await s.encrypt({ name: "AES-CTR", counter: unhex("f0f1f2f3f4f5f6f7f8f9fafbfcfdfeff"), length: 64 }, ck, unhex("6bc1bee22e409f96e93d7e117393172a")));
          const pk = await s.importKey("raw", te("password"), "PBKDF2", false, ["deriveBits"]);
          out.pbkdf2 = hex(await s.deriveBits({ name: "PBKDF2", salt: te("salt"), iterations: 4096, hash: "SHA-1" }, pk, 160));
          const u = crypto.getRandomValues(new Uint8Array(16));
          out.random = u.length === 16 && u.some(x => x !== 0);
          out.uuid = /^[0-9a-f-]{36}$/.test(crypto.randomUUID());
          try { await s.sign("ECDSA", hk, te("x")); out.ecdsa = "signed"; } catch (e) { out.ecdsa = e.name; }
          out.skyDecrypt = typeof crypto.decryptAES;
          return out;
        };
    """.trimIndent()

    @Test fun webCryptoMatchesTheStandardOnQuickJs() = runBlocking<Unit> {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val out = ScriptRuntime.call(
            ctx, "r75_webcrypto", listOf(ScriptRuntime.Module("plugin", java.io.File(ctx.cacheDir, "r75wc.js"), code = js)),
            "plugin", "run", "{}", preludes = listOf("sky_runtime.js"),
        )
        Log.i("MTDeviceTest", "R75_WEBCRYPTO $out")
        assertEquals(Json.parseToJsonElement("""
            {"sha256":"ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
             "hmac":"f7bc83f430538424b13298e6aa6fb143ef4d59a14946175997479dbc2d1a3cd8",
             "gcm":"0388dace60b6a392f328c2b971b2fe78ab6e47d42cec13bdf53a67b21257bddf",
             "gcmBack":"00000000000000000000000000000000",
             "ctr":"874d6191b620e3261bef6864990db6ce",
             "pbkdf2":"4b007901b765489abead49d926f721d065a429c1",
             "random":true,"uuid":true,"ecdsa":"NotSupportedError","skyDecrypt":"function"}
        """), out)
        Log.i("MTDeviceTest", "R75_WEBCRYPTO_RESULT PASS")
    }

    /** Zangetsu's helper set, through the real Zangetsu invoker (animecube decrypts its sources with these). */
    @Test fun zangetsuHelpersAnswerOnQuickJs() = runBlocking<Unit> {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val src = """
            function getHome() {
              return sha256Hex("tok").then(function (h) {
                return aesCtrDecrypt({ keyHex: h, counterHex: "000102030405060708090A0B00000002", dataB64: "+MxKMXP1+Vehmlw=" })
                  .then(function (t) { return { sha: h, plain: t, b64: bytesToB64([255, 0, 1]), extract: typeof extractVideo, id: __SOURCE_ID }; });
              });
            }
        """.trimIndent()
        val out = ScriptRuntime.call(
            ctx, "r75_zan", listOf(ScriptRuntime.Module("source", java.io.File(ctx.cacheDir, "r75zan.js"), raw = true, code = src)),
            "source", "getHome", "[]", invoker = "__invokeZan",
            globals = mapOf("__SOURCE_ID" to "\"animecube\"", "__settings" to "{}"), preludes = listOf("zangetsu_runtime.js"),
        )
        Log.i("MTDeviceTest", "R75_ZAN $out")
        assertEquals(Json.parseToJsonElement("""{"sha":"1a7674eb4ee78df7e1ac439a93c3fa8e3c945784d4dec9fd8e3011738b2f1d62","plain":"{\"a\":\"é1\"}","b64":"/wAB","extract":"function","id":"animecube"}"""), out)
        Log.i("MTDeviceTest", "R75_ZAN_RESULT PASS")
    }

    /** Mihon's app.cash.quickjs API throws QuickJsException for a script error; Keiyoushi's lunaranime catches it. */
    @Test fun cashQuickJsThrowsItsOwnException() {
        val e = runCatching { app.cash.quickjs.QuickJs.create().use { it.evaluate("throw new Error('r75 boom')") } }.exceptionOrNull()
        Log.i("MTDeviceTest", "R75_CASHQJS $e")
        assertEquals(app.cash.quickjs.QuickJsException::class.java, e?.javaClass)
        assertEquals(true, e?.message?.contains("r75 boom"))
        assertEquals(2, app.cash.quickjs.QuickJs.create().use { it.evaluate("1 + 1") })
        Log.i("MTDeviceTest", "R75_CASHQJS_RESULT PASS")
    }

    /**
     * Aniyomi TorrentUtils (yuzono nyaatorrent / hentaitorrent): a .torrent link read through the JVM signature a
     * compiled extension links against, then the per-file magnet it builds, back to the right file for the player.
     */
    @Test fun aniyomiTorrentUtilsReadsATorrentFile() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        dev.asfakul.yumeiro.sources.tachiyomi.TachiyomiRuntime.init(ctx)
        fun b(vararg parts: Any): ByteArray = parts.fold(ByteArray(0)) { acc, p -> acc + (p as? ByteArray ?: p.toString().toByteArray()) }
        val torrent = b(
            "d8:announce18:udp://a.example:80",
            "4:infod5:filesld6:lengthi100e4:pathl7:E01.mkveed4:attr1:p6:lengthi5e4:pathl4:.pad1:5eed6:lengthi300e4:pathl3:Sub7:E02.mkveee",
            "4:name8:Show S0112:piece lengthi16384e6:pieces20:", ByteArray(20) { 1 }, "ee",
        )
        mockwebserver3.MockWebServer().use { server ->
            server.enqueue(mockwebserver3.MockResponse.Builder().body(okio.Buffer().write(torrent)).build())
            server.start()
            val utils = Class.forName("eu.kanade.tachiyomi.torrentutils.TorrentUtils")
            val call = utils.getMethod("getTorrentInfo", String::class.java, String::class.java)
            val info = call.invoke(utils.getField("INSTANCE").get(null), server.url("/show.torrent").toString(), "Show") as eu.kanade.tachiyomi.torrentutils.model.TorrentInfo
            Log.i("MTDeviceTest", "R75_TORRENT ${info.hash} ${info.files.map { it.indexFile to it.path }}")
            assertEquals("48b0bfbb51e1d10531159f467e12a57cef7e7390", info.hash)
            assertEquals(listOf(1 to "Show S01/E01.mkv", 3 to "Show S01/Sub/E02.mkv"), info.files.map { it.indexFile to it.path })
            val magnet = info.files[1].toMagnetURI()
            assertEquals("magnet:?xt=urn:btih:48b0bfbb51e1d10531159f467e12a57cef7e7390&tr=udp%3A%2F%2Fa.example%3A80&index=3", magnet)
            assertEquals(2, dev.asfakul.yumeiro.stream.torrent.TorrentPlan.selectOnly(magnet))
        }
        Log.i("MTDeviceTest", "R75_TORRENT_RESULT PASS")
    }

    /**
     * Mihon's image decoder (7 Keiyoushi extensions: toonkotsu, galleryepic, webtoonlib, ...). They look the class up by
     * name, then call Companion.open$default, decodeNext and Frame getWidth/getHeight/getImage; same calls here.
     */
    @Test fun mihonImageDecoderDecodesAnImage() {
        val bmp = android.graphics.Bitmap.createBitmap(5, 3, android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.RED) }
        val png = java.io.ByteArrayOutputStream().also { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        val cls = Class.forName("ca.mpreg.imagedecoder.ImageDecoder")
        val companionCls = Class.forName("ca.mpreg.imagedecoder.ImageDecoder\$Companion")
        val open = companionCls.getMethod("open\$default", companionCls, java.io.InputStream::class.java, Boolean::class.javaPrimitiveType, Int::class.javaPrimitiveType, Any::class.java)
        val decoder = open.invoke(null, cls.getField("Companion").get(null), java.io.ByteArrayInputStream(png), false, 2, null)
        val frame = cls.getMethod("decodeNext").invoke(decoder)!!
        val f = frame.javaClass
        val w = f.getMethod("getWidth").invoke(frame) as Int
        val h = f.getMethod("getHeight").invoke(frame) as Int
        val image = f.getMethod("getImage").invoke(frame) as java.nio.ByteBuffer
        Log.i("MTDeviceTest", "R75_IMGDEC ${w}x$h ${image.capacity()} hdr=${cls.getMethod("isHdr").invoke(decoder)}")
        assertEquals(5 to 3, w to h)
        assertEquals(true, image.capacity() >= 5 * 3 * 4)
        assertEquals(false, cls.getMethod("isHdr").invoke(decoder))
        Log.i("MTDeviceTest", "R75_IMGDEC_RESULT PASS")
    }

    /** Mihon's libarchive (Keiyoushi Jellyfin): open a real zip by file name and walk it with the same native calls. */
    @Test fun mihonLibarchiveReadsAnArchive() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val zip = java.io.File(ctx.cacheDir, "r75-test.zip")
        java.util.zip.ZipOutputStream(zip.outputStream()).use { z ->
            z.putNextEntry(java.util.zip.ZipEntry("001.png")); z.write(ByteArray(10) { it.toByte() }); z.closeEntry()
            z.putNextEntry(java.util.zip.ZipEntry("dir/002.jpg")); z.write(ByteArray(7)); z.closeEntry()
        }
        val a = me.zhanghai.android.libarchive.Archive.readNew()
        val names = ArrayList<String>()
        try {
            me.zhanghai.android.libarchive.Archive.setCharset(a, "UTF-8".toByteArray())
            me.zhanghai.android.libarchive.Archive.readSupportFilterAll(a)
            me.zhanghai.android.libarchive.Archive.readSupportFormatAll(a)
            me.zhanghai.android.libarchive.Archive.readOpenFileName(a, zip.absolutePath.toByteArray(), 10240)
            while (true) {
                val e = me.zhanghai.android.libarchive.Archive.readNextHeader(a)
                if (e == 0L) break
                names += me.zhanghai.android.libarchive.ArchiveEntry.pathnameUtf8(e) ?: me.zhanghai.android.libarchive.ArchiveEntry.pathname(e)?.let { String(it) }.orEmpty()
            }
        } finally {
            me.zhanghai.android.libarchive.Archive.readFree(a)
            zip.delete()
        }
        Log.i("MTDeviceTest", "R75_LIBARCHIVE $names")
        assertEquals(listOf("001.png", "dir/002.jpg"), names)
        Log.i("MTDeviceTest", "R75_LIBARCHIVE_RESULT PASS")
    }

    /**
     * CloudStream's Cronet (AnimeStream's StreamKeyFixer): CronetEngine.Builder(context).enableHttpCache().build(), then
     * a UrlRequest read to the end, exactly the calls the plugin makes. Works with or without Play services.
     */
    @Test fun cloudStreamCronetFetches() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        mockwebserver3.MockWebServer().use { server ->
            server.enqueue(mockwebserver3.MockResponse.Builder().body("r75-cronet-ok").build())
            server.start()
            val engine = org.chromium.net.CronetEngine.Builder(ctx).enableHttpCache(org.chromium.net.CronetEngine.Builder.HTTP_CACHE_IN_MEMORY, 100_000).build()
            val done = java.util.concurrent.CountDownLatch(1)
            val body = java.io.ByteArrayOutputStream()
            var failure: Throwable? = null
            val cb = object : org.chromium.net.UrlRequest.Callback() {
                override fun onRedirectReceived(r: org.chromium.net.UrlRequest, info: org.chromium.net.UrlResponseInfo, url: String) = r.followRedirect()
                override fun onResponseStarted(r: org.chromium.net.UrlRequest, info: org.chromium.net.UrlResponseInfo) = r.read(java.nio.ByteBuffer.allocateDirect(4096))
                override fun onReadCompleted(r: org.chromium.net.UrlRequest, info: org.chromium.net.UrlResponseInfo, buf: java.nio.ByteBuffer) {
                    buf.flip(); val b = ByteArray(buf.remaining()); buf.get(b); body.write(b); buf.clear(); r.read(buf)
                }
                override fun onSucceeded(r: org.chromium.net.UrlRequest, info: org.chromium.net.UrlResponseInfo) = done.countDown()
                override fun onFailed(r: org.chromium.net.UrlRequest, info: org.chromium.net.UrlResponseInfo?, e: org.chromium.net.CronetException) { failure = e; done.countDown() }
            }
            engine.newUrlRequestBuilder(server.url("/k").toString(), cb, java.util.concurrent.Executors.newSingleThreadExecutor())
                .addHeader("User-Agent", "r75").build().start()
            assertEquals(true, done.await(30, java.util.concurrent.TimeUnit.SECONDS))
            Log.i("MTDeviceTest", "R75_CRONET ${engine.versionString} ${body.toString(Charsets.UTF_8.name())} $failure")
            assertEquals(null, failure)
            assertEquals("r75-cronet-ok", body.toString(Charsets.UTF_8.name()))
            assertEquals("r75", server.takeRequest().headers["User-Agent"])
            engine.shutdown()
        }
        Log.i("MTDeviceTest", "R75_CRONET_RESULT PASS")
    }

    /**
     * r75 Fix 6 (LNReader): the modules LNReader 3 hands plugins. 37 of the 389 v3 plugins require
     * '@libs/pluginError' with a bundled fallback (`require(..) || copy`), which works in LNReader because an
     * unknown module is undefined there; Yumeiro threw "unknown module" at load. Also FilterTypes values,
     * 'urlencode' and '@libs/utils'. Then one real v3 plugin, unmodified, from LNReader's own repository.
     */
    @Test fun lnReaderV3ModulesLoadLikeLnReader() = runBlocking<Unit> {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val http = okhttp3.OkHttpClient()
        val code = """
            var pe = require("@libs/pluginError");
            var ft = require("@libs/filterInputs").FilterTypes;
            var ue = require("urlencode");
            var ut = require("@libs/utils");
            var gone = require("@libs/notInYumeiro") || { fallback: true };
            exports.default = { id: "r75ln", name: "R75", site: "https://example.org/",
              filters: { sort: { type: ft.Picker, value: "a", options: [] } },
              probe: function () {
                var e = pe.createPluginError(pe.PluginError.NotFound, { status: 404, url: "https://example.org/x" });
                var h = pe.httpError(429);
                return { notFound: e.code === pe.PluginError.NotFound && pe.isPluginError(e) && e.status === 404,
                  rate: h.code, challenge: pe.isChallengeHtml("<title>Just a moment...</title>"),
                  moved: pe.isChallengeHtml("", "https://a.example.org/", "https://other.net/"),
                  picker: ft.Picker, x: ft.ExcludableCheckboxGroup, enc: ue.encode("a b/ç"),
                  utf8: ut.bytesToUtf8(ut.utf8ToBytes("ŝ€𝄞")), fallback: gone.fallback === true };
              } };
        """.trimIndent()
        val engine = dev.asfakul.yumeiro.sources.novel.NovelEngine(
            ctx, dev.asfakul.yumeiro.sources.novel.NovelPlugin("r75ln", "R75", "https://example.org/", "en", "1", "", ""), code, http,
        )
        val out = try { engine.call("probe", emptyList()) } finally { engine.close() }
        Log.i("MTDeviceTest", "R75_LNREADER_MODULES $out")
        assertEquals(Json.parseToJsonElement("""
            {"notFound":true,"rate":"Too many requests (429). Please try again later.","challenge":true,"moved":true,
             "picker":"Picker","x":"XCheckbox","enc":"a%20b%2F%C3%A7","utf8":"ŝ€𝄞","fallback":true}
        """), out)
        // A real v3 plugin that requires '@libs/pluginError' (its toPath() needs no network).
        val url = "https://raw.githubusercontent.com/lnreader/lnreader-plugins/plugins/v3.0.0/.js/src/plugins/english/asianovel.js"
        val src = http.newCall(okhttp3.Request.Builder().url(url).build()).execute().use { it.body.string() }
        org.junit.Assert.assertTrue("the plugin requires @libs/pluginError", "@libs/pluginError" in src)
        val real = dev.asfakul.yumeiro.sources.novel.NovelEngine(
            ctx, dev.asfakul.yumeiro.sources.novel.NovelPlugin("asianovel", "Asianovel", "https://www.asianovel.net/", "en", "1", url, ""), src, http,
        )
        val path = try {
            real.call("toPath", listOf(kotlinx.serialization.json.JsonPrimitive("https://www.asianovel.net/story/r75/")))
        } finally { real.close() }
        Log.i("MTDeviceTest", "R75_LNREADER_REAL $path")
        assertEquals(kotlinx.serialization.json.JsonPrimitive("story/r75/"), path)
        Log.i("MTDeviceTest", "R75_LNREADER_RESULT PASS")
    }

    /**
     * r75 Fix 6 (Mangayomi): Mangayomi's host gives every JS source the Kotlin-style String helpers
     * (substringAfter/AfterLast/Before/BeforeLast/Between); Yumeiro's runtime had none, so a source calling them
     * failed with "not a function". Runs through the real Mangayomi engine (JsEngine + mangayomi_runtime.js).
     */
    @Test fun mangayomiStringHelpers() = runBlocking<Unit> {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val code = """
            class DefaultExtension extends MProvider {
              async getPopular(page) {
                var u = "https://example.org/watch/abc?ep=7&x=1";
                return [u.substringAfter("?"), u.substringAfterLast("/"), u.substringBefore("?"),
                  u.substringBeforeLast("/"), u.substringBetween("ep=", "&"), u.substringBetween("[", "]"),
                  "none".substringAfter("#"), "none".substringBefore("#")];
              }
            }
        """.trimIndent()
        val engine = dev.asfakul.yumeiro.sources.js.JsEngine(ctx, "r75mgy", "{\"name\":\"R75\",\"baseUrl\":\"https://example.org\"}", code)
        val out = try { engine.call("getPopular(1)") } finally { engine.close() }
        Log.i("MTDeviceTest", "R75_MANGAYOMI_STRINGS $out")
        assertEquals(Json.parseToJsonElement("""
            ["ep=7&x=1","abc?ep=7&x=1","https://example.org/watch/abc","https://example.org/watch","7","","none","none"]
        """), out)
        Log.i("MTDeviceTest", "R75_MANGAYOMI_RESULT PASS")
    }

    /**
     * r75 Fix 6 (MiruTime): `webview_fetch(url, {click, expect})` and `pow_solve`, which Yumeiro answered nil. The
     * page mimics voe's/dood's gate: the marker only exists after the checkbox is clicked (the jQuery form dood uses).
     * Then a filemoon/byse proof of work with MiruTime's own answer.
     */
    @Test fun miruTimeWebviewFetchAndPow() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        dev.asfakul.yumeiro.network.PublicOnly.allowLoopbackForTests = true
        try {
            mockwebserver3.MockWebServer().use { server ->
                val page = "<html><body><p>" + "gate ".repeat(60) + "</p><input type=checkbox id=c " +
                    "onclick=\"setTimeout(function(){var d=document.createElement('div');d.textContent='/pass_md5/r75';" +
                    "document.body.appendChild(d)},300)\"></body></html>"
                repeat(2) { server.enqueue(mockwebserver3.MockResponse.Builder().addHeader("Content-Type", "text/html").body(page).build()) }
                server.start()
                // The rule refuses the name "localhost" outright (AddressRules.isLocalName); the test loopback is 127.0.0.1.
                val url = "http://127.0.0.1:${server.port}/e/r75"
                val g = dev.asfakul.yumeiro.sources.ecosystem.MiruLua.sandbox(System.currentTimeMillis() + 60_000)
                dev.asfakul.yumeiro.sources.ecosystem.MiruHost(ctx, okhttp3.OkHttpClient(), "r75miru", url, { null }).install(g)
                val out = g.load("""
                    local h = webview_fetch("$url", { click = [[${'$'}("#c").click()]], expect = "/pass_md5/" })
                    return tostring(type(h) == "string" and h:match("/pass_md5/%w+")) .. "|" .. tostring(pow_solve("r75test12", 12))
                """.trimIndent(), "=r75miru").call().tojstring()
                Log.i("MTDeviceTest", "R75_MIRU $out")
                assertEquals("/pass_md5/r75|889", out)
            }
        } finally {
            dev.asfakul.yumeiro.network.PublicOnly.allowLoopbackForTests = false
        }
        Log.i("MTDeviceTest", "R75_MIRU_RESULT PASS")
    }

    /**
     * Hikari parity: the real "Anime" bundle (codegeasse1/hikari-extensions) loads its CloudStream plugins through a
     * bridge that reads com.hikari.app.HikariApp.mainActivity. Before r75 that class was missing in Yumeiro, so every
     * bridged provider failed with NoClassDefFoundError. Now each one must get past the bridge, and at least one live
     * provider must return a Home row.
     */
    @Test fun hikariCs3BridgeBundleLoads() = runBlocking<Unit> {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
        val repoUrl = "https://raw.githubusercontent.com/codegeasse1/hikari-extensions/builds/repo.json"
        val reg = dev.asfakul.yumeiro.sources.ecosystem.EcosystemRegistry
        val hub = dev.asfakul.yumeiro.sources.SourceHub
        val repo = reg.addRepo(ctx, repoUrl)
        try {
            org.junit.Assert.assertTrue("repo: ${repo.exceptionOrNull()?.message}", repo.isSuccess)
            val (r, entry) = reg.available(ctx).first { it.first.url == repoUrl && it.second.id.equals("anime", true) }
            // The bridge loads its own code (flagged dangerous): like a CloudStream install, the review sheet asks and
            // the person taps Install. This stands in for the tap; the request must name the finding.
            val review = dev.asfakul.yumeiro.online.ExtensionReview
            val asked = java.util.Collections.synchronizedList(ArrayList<String>())
            val wasAttached = review.hostAttached
            review.hostAttached = true
            val tap = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default).launch {
                review.pending.collect { q -> if (q != null) { asked += q.report.findings.joinToString { it.title }; review.answer(true) } }
            }
            val p = try { reg.install(ctx, r, entry).getOrThrow() } finally { tap.cancel(); review.hostAttached = wasAttached }
            Log.i("MTDeviceTest", "R75_HIKARI asked=$asked")
            org.junit.Assert.assertTrue("the review sheet asked about the bundle's own code: $asked", asked.any { "Loads hidden code" in it })
            val apis = hub.providers().filter { it.name.startsWith(p.name) && hub.ecosystemOf(it).name == "HIKARI" }
            org.junit.Assert.assertTrue("bundle providers: ${reg.problems.value}", apis.isNotEmpty())
            val report = apis.map { api ->
                val res = runCatching {
                    kotlinx.coroutines.withTimeout(90_000) {
                        val row = api.mainPage.first()
                        api.getMainPage(1, com.lagradost.cloudstream3.MainPageRequest(row.name, row.data, false))
                    }
                }
                val rows = res.getOrNull()?.items?.count { it.list.isNotEmpty() } ?: 0
                api.name to (res.exceptionOrNull()?.let { "${it.javaClass.simpleName} ${it.message}" } ?: "rows=$rows")
            }
            Log.i("MTDeviceTest", "R75_HIKARI $report")
            val text = report.joinToString(" || ")
            org.junit.Assert.assertFalse("bridge still breaks: $text", "HikariApp" in text || "NoClassDefFound" in text)
            org.junit.Assert.assertTrue("a bridged provider returned Home rows: $text", report.any { it.second.startsWith("rows=") && it.second != "rows=0" })
        } finally {
            runCatching { reg.state.value.installed.filter { it.repoUrl == repoUrl }.forEach { reg.uninstall(ctx, it.key) } }
            runCatching { reg.removeRepo(ctx, repoUrl) }
        }
        Log.i("MTDeviceTest", "R75_HIKARI_RESULT PASS")
    }
}
