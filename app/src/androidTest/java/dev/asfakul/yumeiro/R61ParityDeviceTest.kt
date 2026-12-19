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
import com.lagradost.cloudstream3.MainPageRequest
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.LinkEvent
import dev.asfakul.yumeiro.online.OnlineRepository
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

/**
 * r61 (owner: AnimePahe "needs setting up", PixarM "took too long", DoFlix "empty answer"; all three work in
 * CloudStream and Zangetsu on the same network): each real file runs home → search → title → links through
 * Yumeiro's own pipeline and the same calls straight on the extension, timed, so the first step that differs is in
 * the log. Needs network. Log tag MTDeviceTest "R61".
 */
@RunWith(AndroidJUnit4::class)
class R61ParityDeviceTest {
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val http = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).build()
    private fun log(s: String) = Log.i("MTDeviceTest", "R61 $s")

    @Test fun a_animePahe() = case(ANIMEPAHE, "AnimePahe")
    @Test fun b_cncVerseMobile() = case(CNC_MOBILE, "Pixar")
    @Test fun c_doFlix() = case(DOFLIX, "DoFlix")

    private fun case(url: String, only: String) {
        // A user installs it from the Extensions screen, so the app's screen is up (CNC plugins cast their context to it).
        val sc = ActivityScenario.launch(MainActivity::class.java)
        try { runBlocking { run(url, only) } } finally { sc.close() }
    }

    private suspend fun run(URL: String, only: String) {
        ExtensionManager.start(ctx); ExtensionManager.ensureLoaded(ctx)
        val before = APIHolder.allProviders.toList().toSet()
        val inst = runCatching { ExtensionManager.installFromUrl(ctx, URL, dev.asfakul.yumeiro.online.ExtensionReview.Mode.AUTO) }
        inst.exceptionOrNull()?.let { Log.e("MTDeviceTest", "R61 install failed", it) }
        val apis = (APIHolder.allProviders.toList() - before).ifEmpty { APIHolder.allProviders.filter { it.name.contains(only, true) } }
            .filter { it.name.contains(only, true) }.ifEmpty { (APIHolder.allProviders.toList() - before) }
        log("installed=${inst.isSuccess} providers=${apis.map { it.name + "@" + it.mainUrl }}")
        var playable = 0
        var rawHomes = 0; var appHomes = 0
        val emptyHomes = mutableListOf<String>()
        val notes = mutableListOf<String>()
        val misread = mutableListOf<String>()
        for (api in apis) {
            val t1 = System.currentTimeMillis()
            val rows = runCatching { withTimeoutOrNull(180_000) { OnlineRepository.home(api, force = true) } }
            log("${api.name}: app home ${System.currentTimeMillis() - t1}ms rows=${rows.getOrNull()?.size} err=${rows.exceptionOrNull()}")
            rows.exceptionOrNull()?.let { Log.e("MTDeviceTest", "R61 ${api.name} app home", it) }
            log("${api.name}: home row limit ${OnlineRepository.homeRowLimit(api)}ms")
            val t0 = System.currentTimeMillis()
            val raw = runCatching {
                withTimeoutOrNull(180_000) { api.mainPage.firstOrNull()?.let { api.getMainPage(1, MainPageRequest(it.name, it.data, false)) } }
            }
            log("${api.name}: raw home ${System.currentTimeMillis() - t0}ms settings=${dev.asfakul.yumeiro.online.ExtensionSetup.hasSettings(api)} → ${raw.getOrNull()?.items?.map { it.name + ":" + it.list.size }?.take(4)} err=${raw.exceptionOrNull()}")
            raw.exceptionOrNull()?.let { Log.e("MTDeviceTest", "R61 ${api.name} raw home", it) }
            log("${api.name}: mainPage=${api.mainPage.map { it.name + "|" + it.data }.take(6)} hasMainPage=${api.hasMainPage}")
            raw.getOrNull()?.items?.firstOrNull()?.list?.take(2)?.forEach { r ->
                val m = runCatching { with(OnlineRepository) { r.toItem(api.name, feed = true) } }
                log("${api.name}: item '${r.name}' ${r.javaClass.simpleName} type=${r.type} url=${r.url.take(80)} → ${m.getOrNull()} err=${m.exceptionOrNull()}")
            }
            val secs = runCatching { withTimeoutOrNull(90_000) { OnlineRepository.sections(api, api.mainPage.take(2)) } }
            log("${api.name}: sections=${secs.getOrNull()?.map { it.title + ":" + it.items.size }} err=${secs.exceptionOrNull()}")
            log("${api.name}: needsSetup=${dev.asfakul.yumeiro.online.ExtensionSetup.needsSetup(api, rows.exceptionOrNull())} mainUrl=${api.mainUrl} rowsDeclared=${api.mainPage.size} timeoutMs=${runCatching { api.getMainPageTimeoutMs }.getOrNull()} sequential=${api.sequentialMainPage}")
            if (raw.getOrNull()?.items?.any { it.list.isNotEmpty() } == true) { rawHomes++; if (rows.getOrNull().orEmpty().isNotEmpty()) appHomes++ else emptyHomes += api.name }
            if (rows.getOrNull().isNullOrEmpty() && rows.exceptionOrNull() == null) {
                // r61: what the extension's own page shows for an empty home: "needs setting up" only when the site answered.
                val d = dev.asfakul.yumeiro.online.EmptyHome.probe(api, dev.asfakul.yumeiro.network.NetworkClient.get())
                val setup = dev.asfakul.yumeiro.online.ExtensionSetup.needsSetup(api, null) && dev.asfakul.yumeiro.online.ExtensionSetup.setupIsTheReason(d.kind)
                log("${api.name}: empty home shows ${if (setup) "needs setting up" else d.message} (${d.kind})")
                if (setup && d.kind != dev.asfakul.yumeiro.online.EmptyHome.Kind.NOTHING_PARSED) notes += "${api.name}: setup shown for ${d.kind}"
                if (setup && raw.getOrNull()?.items?.any { it.list.isNotEmpty() } != true && d.kind == dev.asfakul.yumeiro.online.EmptyHome.Kind.NOTHING_PARSED) log("${api.name}: site answered but nothing parsed")
                misread += listOfNotNull(api.name.takeIf { setup && d.kind != dev.asfakul.yumeiro.online.EmptyHome.Kind.NOTHING_PARSED })
            }
            val rawSearch = runCatching { withTimeoutOrNull(60_000) { api.search(QUERY) } }
            log("${api.name}: raw search → ${rawSearch.getOrNull()?.size} err=${rawSearch.exceptionOrNull()}")
            rawSearch.exceptionOrNull()?.let { Log.e("MTDeviceTest", "R61 ${api.name} raw search", it) }
            val step = runCatching {
                val hits = withTimeoutOrNull(60_000) { OnlineRepository.searchPage(api, QUERY, 1) }.orEmpty()
                log("${api.name}: app search → ${hits.size}")
                val hit = hits.firstOrNull() ?: return@runCatching
                val d = withTimeoutOrNull(60_000) { OnlineRepository.load(api, hit.url) } ?: run { log("${api.name}: load timed out"); return@runCatching }
                val eps = d.episodes.values.flatten()
                log("${api.name}: first episodes ${eps.take(3).map { "S${it.season}E${it.episode} ${it.data.take(80)}" }}")
                val data = d.playData ?: eps.firstOrNull { it.episode != null }?.data ?: eps.firstOrNull()?.data
                if (data != null) {
                    val rawLinks = mutableListOf<String>()
                    val rl = runCatching { withTimeoutOrNull(60_000) { api.loadLinks(data, false, {}, { rawLinks += it.url.take(100) }) } }
                    log("${api.name}: raw loadLinks → ${rl.getOrNull()} links=$rawLinks err=${rl.exceptionOrNull()}")
                }
                log("${api.name}: '${d.name}' episodes=${d.episodes.values.sumOf { it.size }} data=${data?.take(120)}")
                if (data == null) return@runCatching
                val events = withTimeoutOrNull(120_000) { OnlineRepository.links(api, data).takeWhile { it !is LinkEvent.Done }.toList() }.orEmpty()
                val links = events.filterIsInstance<LinkEvent.Link>().map { it.link }
                log("${api.name}: ${links.size} links skipped=${events.filterIsInstance<LinkEvent.Skipped>().map { it.reason }.distinct().take(4)}")
                for (l in links.take(3)) {
                    log("${api.name}: link ${l.source} ${l.quality} hls=${l.isHls} url=${l.url.take(100)} headers=${l.headers.keys} referer=${l.referer}")
                    val p = probe(l.url, l.headers, l.referer)
                    log("${api.name}: probe → $p")
                    if (p.startsWith("HTTP 2") && p.endsWith("media")) playable++ else notes += "${api.name}: $p"
                }
            }
            step.exceptionOrNull()?.let { Log.e("MTDeviceTest", "R61 ${api.name} pipeline", it); notes += "${api.name}: $it" }
        }
        log("RESULT ${if (emptyHomes.isEmpty() && misread.isEmpty()) "PASS" else "FAIL"} homes app=$appHomes raw=$rawHomes empty=$emptyHomes playable=$playable notes=$notes")
        assertTrue("$only did not install: ${inst.exceptionOrNull()}", inst.isSuccess)
        // The site answers its home to the extension; Yumeiro must show those rows (links depend on the site's region).
        assertTrue("home rows the extension returned were dropped: $emptyHomes", emptyHomes.isEmpty())
        // r61: a site that blocks this network (CI's datacenter) is not "needs setting up".
        assertTrue("an unreachable site was shown as needing setup: $misread", misread.isEmpty())
        for (api in apis) assertTrue("${api.name}: home rows get CloudStream's budget", OnlineRepository.homeRowLimit(api) >= 60_000L)
    }

    private fun probe(url: String, headers: Map<String, String>, referer: String?): String = runCatching {
        val b = Request.Builder().url(url)
        headers.forEach { (k, v) -> runCatching { b.header(k, v) } }
        referer?.takeIf { it.isNotBlank() && headers.keys.none { it.equals("Referer", true) } }?.let { b.header("Referer", it) }
        http.newCall(b.build()).execute().use { r ->
            val text = r.body?.string()?.take(400).orEmpty()
            "HTTP ${r.code} ${text.take(120).replace('\n', ' ')}${if (text.startsWith("#EXTM3U")) " media" else ""}"
        }
    }.getOrElse { "error ${it.javaClass.simpleName}: ${it.message?.take(80)}" }

    private companion object {
        const val ANIMEPAHE = "https://raw.githubusercontent.com/phisher98/cloudstream-extensions-phisher/builds/AnimePahe.cs3"
        const val CNC_MOBILE = "https://raw.githubusercontent.com/NivinCNC/CNCVerse-Cloud-Stream-Extension/builds/CNC%20Verse%20Mobile.cs3"
        const val DOFLIX = "https://raw.githubusercontent.com/NivinCNC/CNCVerse-Cloud-Stream-Extension/builds/DoFlixProvider.cs3"
        const val QUERY = "Naruto"
    }
}
