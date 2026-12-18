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
import kotlinx.coroutines.withTimeout
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Collections

/**
 * Q18 (r52): a probe, not a gate. It installs the most-used CloudStream extensions from the market index and walks
 * each one the way a user does (home, search, title, links). For every step it records the outcome and, from a
 * recorder on the extension client, what the network said: HTTP codes, browser-check pages, DNS/TLS/timeout
 * failures. The result is one JSON line per extension in files/stress/sweep-<shard>.jsonl, which the audit
 * (AUDIT_Q18_FIREWALL.md) groups into causes. Arguments: `from`, `count` (index slice, by market rank).
 * Nothing here asserts an extension works: sites are live and change. It asserts only that the sweep ran.
 */
@RunWith(AndroidJUnit4::class)
class ExtensionSweepDeviceTest {
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val args get() = InstrumentationRegistry.getArguments()

    /** Non-2xx answers, browser-check pages and failed requests seen by the extension client. */
    private object Rec : Interceptor {
        val events: MutableList<String> = Collections.synchronizedList(mutableListOf())
        override fun intercept(chain: Interceptor.Chain): Response {
            val req = chain.request()
            val host = req.url.host
            val res = try { chain.proceed(req) } catch (e: java.io.IOException) {
                events += "$host ${e.javaClass.simpleName}: ${e.message.orEmpty().take(90)}"
                throw e
            }
            val cf = res.header("cf-mitigated") != null || (res.code in setOf(403, 503) && res.header("server").orEmpty().contains("cloudflare", true))
            val ddg = res.header("server").orEmpty().contains("ddos-guard", true)
            if (res.code !in 200..399 || cf) {
                val tag = when { cf -> " cf-challenge"; ddg -> " ddos-guard"; res.code == 451 -> " legal-block"; else -> "" }
                events += "$host HTTP ${res.code}$tag"
            }
            return res
        }
    }

    private fun scrub(s: String?): String = s.orEmpty()
        .replace(Regex("""(https?://[^\s?"']+)\?[^\s"']*"""), "$1?…")
        .replace(Regex("""(?i)(token|key|secret|password|auth)=[^&\s"']+"""), "$1=…")
        .take(160)

    private fun root(t: Throwable): String {
        val chain = generateSequence(t) { it.cause }.take(6).toList()
        val r = chain.last()
        return "${chain.first().javaClass.simpleName}${if (r !== chain.first()) "<-${r.javaClass.simpleName}" else ""}: ${scrub(r.message ?: chain.first().message)}"
    }

    private fun <T> step(o: JSONObject, name: String, ms: Long, block: suspend () -> T): T? = runBlocking {
        val before = Rec.events.size
        val t0 = System.currentTimeMillis()
        val s = JSONObject()
        val v = try { withTimeout(ms) { block() }.also { s.put("ok", true) } } catch (t: Throwable) {
            s.put("ok", false).put("err", root(t)); null
        }
        s.put("ms", System.currentTimeMillis() - t0)
        val net = synchronized(Rec.events) { Rec.events.drop(before).distinct().take(8) }
        if (net.isNotEmpty()) s.put("net", JSONArray(net.map { scrub(it) }))
        o.put(name, s)
        v
    }

    @Test fun sweep() {
        val from = args.getString("from")?.toIntOrNull() ?: 0
        val count = args.getString("count")?.toIntOrNull() ?: 10
        val shard = args.getString("shard") ?: "0"
        // r53 Q18: the r52 sweep (49094612986) ran headless, so BackgroundLoad held back every plugin that builds a
        // WebView (82 of 160) until a first screen that never came. A user opens the app first: load them as it does.
        dev.asfakul.yumeiro.online.BackgroundLoad.testBackground = false
        dev.asfakul.yumeiro.online.BackgroundLoad.testSettled = true
        // r54: and with the app's screen open, as CloudStream loads plugins from its activity (CNC Verse's plugins cast
        // their load context to one). Search asks the paged search first, as the app does (searchFirstPage).
        val screen = ActivityScenario.launch(MainActivity::class.java)
        ExtensionManager.start(ctx); runBlocking { ExtensionManager.ensureLoaded(ctx) }
        OnlineRuntime.init(ctx)
        val plain = OnlineRuntime.extensionClient(ctx)
        com.lagradost.cloudstream3.app.baseClient = plain.newBuilder().addNetworkInterceptor(Rec).build()
        val http = OkHttpClient()
        val index = http.newCall(Request.Builder().url("https://raw.githubusercontent.com/siamform/yumeiro/extensions/index.json").build()).execute().use { JSONObject(it.body.string()) }
        val all = index.getJSONArray("extensions")
        val picked = (0 until all.length()).map { all.getJSONObject(it) }
            .filter { it.optBoolean("primary", true) && it.optString("url").endsWith(".cs3") && it.optInt("status", 1) == 1 }
            .filterNot { e -> (0 until (e.optJSONArray("tvTypes")?.length() ?: 0)).any { e.getJSONArray("tvTypes").getString(it) == "NSFW" } }
            .sortedBy { it.optInt("rank", Int.MAX_VALUE) }
            .distinctBy { it.optString("internalName").lowercase() }
            .drop(from).take(count)
        val out = File(ctx.getExternalFilesDir("stress"), "sweep-$shard.jsonl")
        runCatching {
            val country = http.newCall(Request.Builder().url("https://ipinfo.io/country").build()).execute().use { it.body.string().trim() }
            if (from == 0 || !out.exists()) out.appendText(JSONObject().put("runner_country", country).toString() + "\n")
        }
        var ran = 0
        for (e in picked) {
            val o = JSONObject().put("ext", e.optString("internalName")).put("repo", e.optString("repoName")).put("rank", e.optInt("rank"))
            val beforeApis = APIHolder.allProviders.map { it.name }.toSet()
            val inst = step(o, "install", 60_000) { ExtensionManager.installFromUrl(ctx, e.getString("url"), ExtensionReview.Mode.AUTO) }
            val apis: List<MainAPI> = APIHolder.allProviders.filter { a -> a.name !in beforeApis || (inst != null && ExtensionManager.extensionOf(a)?.key == inst.key) }.distinctBy { it.name }
            o.put("providers", apis.size)
            if (apis.isEmpty() && inst != null) ExtensionManager.state.value.runtime[inst.key]?.let { li ->
                o.put("load", JSONObject().put("loaded", li.loaded).put("waiting", li.waiting).put("error", scrub(li.error)))
            }
            apis.take(2).forEachIndexed { i, api ->
                val p = JSONObject().put("name", api.name).put("url", scrub(runCatching { api.mainUrl }.getOrNull()))
                val home = if (runCatching { api.hasMainPage }.getOrDefault(false) && api.mainPage.isNotEmpty()) step(p, "home", 30_000) {
                    val pg = api.mainPage.first()
                    api.getMainPage(1, MainPageRequest(pg.name, pg.data, pg.horizontalImages))?.items?.flatMap { it.list }.orEmpty()
                } else null
                home?.let { p.put("home_items", it.size) }
                val found = step(p, "search", 30_000) { api.searchFirstPage("love") }
                found?.let { p.put("search_items", it.size) }
                val first = home?.firstOrNull()?.url ?: found?.firstOrNull()?.url
                if (first != null) {
                    val d = step(p, "load", 30_000) { OnlineRepository.load(api, first, force = true) }
                    val data = d?.playData ?: d?.episodes?.values?.firstOrNull()?.firstOrNull()?.data
                    if (d != null) p.put("load_unsupported", d.unsupportedReason ?: "")
                    if (data != null) {
                        val ev = mutableListOf<LinkEvent>()
                        // r56: its own key; "links" (the count) used to overwrite the step, hiding its time, error and network.
                        step(p, "links_call", 60_000) { OnlineRepository.links(api, data).collect { ev += it } }
                        p.put("links", ev.count { it is LinkEvent.Link })
                        val skips = ev.filterIsInstance<LinkEvent.Skipped>()
                        if (skips.isNotEmpty()) p.put("skipped", JSONArray(skips.groupBy { it.kind.name }.map { (k, v) -> "$k ${v.size}: ${scrub(v.first().reason).take(80)}" }))
                        (ev.lastOrNull { it is LinkEvent.Done } as? LinkEvent.Done)?.takeIf { !it.ok }?.let { p.put("links_error", scrub(it.error)) }
                    }
                }
                o.put("p$i", p)
            }
            val line = o.toString()
            Log.i("YuSweep", line.take(3900))
            out.appendText(line + "\n")
            ran++
            inst?.let { x -> runCatching { runBlocking { ExtensionManager.uninstall(ctx, x.key) } } }
        }
        screen.close()
        assertTrue("index slice $from+$count was empty", picked.isNotEmpty())
        assertTrue("no extension ran", ran > 0)
    }
}
