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
 * r60 (owner: "CNC Verse is not working in Yumeiro but works in Zangetsu"): the real CNC Verse file (Netflix, Prime
 * Video and Hotstar mirrors) runs home → search → title → links → first bytes through Yumeiro's own pipeline, and
 * the same calls straight on the extension, so the first step that differs is in the log. Needs network.
 */
@RunWith(AndroidJUnit4::class)
class R60CncVerseDeviceTest {
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val http = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).build()
    private fun log(s: String) = Log.i("MTDeviceTest", "R60 $s")

    @Test fun cncVerseRunsEndToEnd() {
        // A user installs it from the Extensions screen, so the app's screen is up (CNC Verse casts its context to it).
        val sc = ActivityScenario.launch(MainActivity::class.java)
        try { runBlocking { run() } } finally { sc.close() }
    }

    private suspend fun run() {
        ExtensionManager.start(ctx); ExtensionManager.ensureLoaded(ctx)
        val before = APIHolder.allProviders.toList().toSet()
        val inst = runCatching { ExtensionManager.installFromUrl(ctx, URL, dev.asfakul.yumeiro.online.ExtensionReview.Mode.AUTO) }
        inst.exceptionOrNull()?.let { Log.e("MTDeviceTest", "R60 install failed", it) }
        val apis = (APIHolder.allProviders.toList() - before).ifEmpty { APIHolder.allProviders.filter { it.javaClass.name.startsWith("com.horis.cncverse") } }
        log("installed=${inst.isSuccess} providers=${apis.map { it.name + "@" + it.mainUrl }}")
        var playable = 0
        var rawHomes = 0; var appHomes = 0
        val emptyHomes = mutableListOf<String>()
        val notes = mutableListOf<String>()
        for (api in apis) {
            val raw = runCatching {
                withTimeoutOrNull(60_000) { api.mainPage.firstOrNull()?.let { api.getMainPage(1, MainPageRequest(it.name, it.data, false)) } }
            }
            log("${api.name}: raw home → ${raw.getOrNull()?.items?.map { it.name + ":" + it.list.size }?.take(4)} err=${raw.exceptionOrNull()}")
            raw.exceptionOrNull()?.let { Log.e("MTDeviceTest", "R60 ${api.name} raw home", it) }
            log("${api.name}: mainPage=${api.mainPage.map { it.name + "|" + it.data }.take(6)} hasMainPage=${api.hasMainPage}")
            raw.getOrNull()?.items?.firstOrNull()?.list?.take(2)?.forEach { r ->
                val m = runCatching { with(OnlineRepository) { r.toItem(api.name, feed = true) } }
                log("${api.name}: item '${r.name}' ${r.javaClass.simpleName} type=${r.type} url=${r.url.take(80)} → ${m.getOrNull()} err=${m.exceptionOrNull()}")
            }
            val secs = runCatching { withTimeoutOrNull(90_000) { OnlineRepository.sections(api, api.mainPage.take(2)) } }
            log("${api.name}: sections=${secs.getOrNull()?.map { it.title + ":" + it.items.size }} err=${secs.exceptionOrNull()}")
            val rows = runCatching { withTimeoutOrNull(90_000) { OnlineRepository.home(api, force = true) } }
            log("${api.name}: app home rows=${rows.getOrNull()?.size} err=${rows.exceptionOrNull()}")
            if (raw.getOrNull()?.items?.any { it.list.isNotEmpty() } == true) { rawHomes++; if (rows.getOrNull().orEmpty().isNotEmpty()) appHomes++ else emptyHomes += api.name }
            val rawSearch = runCatching { withTimeoutOrNull(60_000) { api.search(QUERY) } }
            log("${api.name}: raw search → ${rawSearch.getOrNull()?.size} err=${rawSearch.exceptionOrNull()}")
            rawSearch.exceptionOrNull()?.let { Log.e("MTDeviceTest", "R60 ${api.name} raw search", it) }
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
            step.exceptionOrNull()?.let { Log.e("MTDeviceTest", "R60 ${api.name} pipeline", it); notes += "${api.name}: $it" }
        }
        log("RESULT ${if (emptyHomes.isEmpty() && appHomes > 0) "PASS" else "FAIL"} homes app=$appHomes raw=$rawHomes empty=$emptyHomes playable=$playable notes=$notes")
        assertTrue("CNC Verse did not install: ${inst.exceptionOrNull()}", inst.isSuccess)
        // The site answers its home to the extension; Yumeiro must show those rows (links depend on the site's region).
        assertTrue("home rows the extension returned were dropped: $emptyHomes", emptyHomes.isEmpty() && appHomes > 0)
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
        const val URL = "https://raw.githubusercontent.com/NivinCNC/CNCVerse-Cloud-Stream-Extension/builds/CNC%20Verse.cs3"
        const val QUERY = "Stranger Things"
    }
}
