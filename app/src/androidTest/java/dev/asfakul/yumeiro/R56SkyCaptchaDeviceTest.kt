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
 * r56 item 30: SkyStream's `solveCaptcha(siteKey, pageUrl)`. CineFreak's player asks for a Cloudflare Turnstile token
 * before every video (links probe 50067505828: "The Cloudflare check did not pass: This source needs a captcha. Yumeiro
 * doesn't solve captchas for sources"). Fixture: a plugin asks with Cloudflare's public test key that always passes
 * (1x00000000000000000000AA, any address) and plays only with the token it gets back. Needs network
 * (challenges.cloudflare.com). Bad input is refused at once, without a WebView.
 */
@RunWith(AndroidJUnit4::class)
class R56SkyCaptchaDeviceTest {
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("YuR56Captcha", s)

    private fun js(key: String, page: String) = """
        function getHome(cb) { cb({ success: true, data: {} }); }
        function search(query, cb) { cb({ success: true, data: [] }); }
        function load(url, cb) { cb({ success: true, data: { title: "t", url: url, type: "movie" } }); }
        async function loadStreams(url, cb) {
          var t;
          try { t = await solveCaptcha("$key", "$page"); }
          catch (e) { cb({ success: false, errorCode: "CF", message: "The Cloudflare check did not pass: " + String(e && e.message || e) }); return; }
          cb({ success: true, data: [new StreamResult({ url: "https://site.example/v.m3u8?t=" + encodeURIComponent(t), source: "Token" })] });
        }
    """.trimIndent()

    private fun fixture(key: String, page: String): Pair<EcosystemRegistry.Installed, File> {
        val p = EcosystemRegistry.Installed("https://fixture.example/r56c.json", SourceHub.Ecosystem.SKYSTREAM, "com.fixture.r56c", "CaptchaFixture", "1", "en", emptyMap())
        val dir = File(ctx.cacheDir, "sky-r56-captcha").apply { deleteRecursively(); mkdirs() }
        ZipOutputStream(File(dir, SkyStreamRepoParser.SKY_FILE).outputStream()).use { z ->
            z.putNextEntry(ZipEntry("plugin.json")); z.write("""{"packageName":"com.fixture.r56c","name":"CaptchaFixture","domains":[{"url":"https://site.example"}]}""".toByteArray()); z.closeEntry()
            z.putNextEntry(ZipEntry("plugin.js")); z.write(js(key, page).toByteArray()); z.closeEntry()
        }
        return p to dir
    }

    private fun run(key: String, page: String): Triple<List<ExtractorLink>, String?, Long> = runBlocking {
        val (p, dir) = fixture(key, page)
        val links = ArrayList<ExtractorLink>()
        val t0 = System.currentTimeMillis()
        val r = runCatching { SkyStreamAdapter.build(ctx, p, dir, "CaptchaFixture").loadLinks("https://site.example/x", false, {}) { links += it } }
        Triple(links, r.exceptionOrNull()?.message, System.currentTimeMillis() - t0)
    }

    @Test fun aTurnstileCheckGivesThePluginItsToken() {
        val (links, err, ms) = run("1x00000000000000000000AA", "https://example.com/")
        log("R56_CAPTCHA pass ${ms}ms links=${links.map { it.url }} err=$err")
        // Chromium 53 (the Android 7 TV image) can't run Cloudflare's widget: the plugin must hear why, not wait.
        if (android.os.Build.VERSION.SDK_INT < 26 && links.isEmpty()) {
            assertTrue("an old WebView is named as the reason ($err)", err.orEmpty().contains("too old"))
            return
        }
        assertEquals("the plugin got Cloudflare's token and played ($err)", 1, links.size)
        assertTrue("it is the widget's token (${links[0].url})", links[0].url.contains("XXXX.DUMMY.TOKEN.XXXX"))
    }

    @Test fun aBadSiteKeyOrAPrivateAddressIsRefusedAtOnce() {
        val (l1, e1, ms1) = run("bad key!", "https://example.com/")
        log("R56_CAPTCHA badkey ${ms1}ms err=$e1")
        assertTrue("bad key refused at once ($e1, $ms1 ms)", l1.isEmpty() && e1.orEmpty().contains("valid site key") && ms1 < 10_000)
        val (l2, e2, ms2) = run("1x00000000000000000000AA", "http://127.0.0.1/")
        log("R56_CAPTCHA private ${ms2}ms err=$e2")
        assertTrue("private address refused at once ($e2, $ms2 ms)", l2.isEmpty() && e2.orEmpty().contains("did not pass") && ms2 < 10_000)
    }
}
