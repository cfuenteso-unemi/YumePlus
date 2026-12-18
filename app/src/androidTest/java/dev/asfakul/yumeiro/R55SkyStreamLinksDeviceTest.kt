/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lagradost.cloudstream3.AnimeLoadResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.MovieLoadResponse
import com.lagradost.cloudstream3.TvSeriesLoadResponse
import dev.asfakul.yumeiro.sources.ecosystem.EcosystemRegistry
import dev.asfakul.yumeiro.sources.ecosystem.SkyStreamAdapter
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger

/**
 * r55 item 30 ("only 2–3 SkyStream sources work"): past the home page. For every plugin of the owner's repository
 * (TJ-Plugins) the first home title is opened and its links asked for, as a user would. Writes one line per plugin
 * (tag YuR55Sky) for the audit table. Live sites: the bar is "most plugins that show a home page also play".
 */
@RunWith(AndroidJUnit4::class)
class R55SkyStreamLinksDeviceTest {
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("YuR55Sky", s)

    private fun firstData(r: LoadResponse): String? = when (r) {
        is MovieLoadResponse -> r.dataUrl
        is TvSeriesLoadResponse -> r.episodes.firstOrNull()?.data
        is AnimeLoadResponse -> r.episodes.values.firstOrNull { it.isNotEmpty() }?.firstOrNull()?.data
        else -> null
    }

    @Test fun tjPluginsOpenATitleAndGiveLinks(): Unit = runBlocking {
        val repo = "https://raw.githubusercontent.com/Skywave22/TJ-Plugins/main/repo.json"
        EcosystemRegistry.addRepo(ctx, repo)
        val offered = EcosystemRegistry.available(ctx).filter { (r, _) -> r.url == repo }
        val installed = offered.mapNotNull { (r, e) -> EcosystemRegistry.install(ctx, r, e).getOrNull() }
        EcosystemRegistry.publish(ctx)
        var home = 0
        var played = 0
        try {
            for (p in installed) {
                for (api in runCatching { SkyStreamAdapter.buildAll(ctx, p, EcosystemRegistry.dirOf(ctx, p)) { it } }.getOrDefault(emptyList())) {
                    val t0 = System.currentTimeMillis()
                    var stage = "home"
                    val links = AtomicInteger(0)
                    val r = withTimeoutOrNull(90_000) {
                        runCatching {
                            val item = api.getMainPage(1, MainPageRequest("Home", "", false))?.items.orEmpty().flatMap { it.list }.firstOrNull()
                                ?: error("no home titles")
                            home++
                            stage = "load"
                            val data = firstData(api.load(item.url) ?: error("no details")) ?: error("no playable entry")
                            stage = "links"
                            api.loadLinks(data, false, {}) { links.incrementAndGet() }
                            if (links.get() == 0) error("no links")
                        }
                    }
                    val err = if (r == null) "timeout" else r.exceptionOrNull()?.message
                    if (links.get() > 0) played++
                    log("R55_SKY ${api.name} stage=$stage links=${links.get()} ${System.currentTimeMillis() - t0}ms err=${err?.take(160)}")
                }
            }
        } finally {
            installed.forEach { EcosystemRegistry.uninstall(ctx, it.key) }
            EcosystemRegistry.removeRepo(ctx, repo)
        }
        log("R55_SKY summary installed=${installed.size} home=$home played=$played")
        assertTrue("the repository installs (${installed.size})", installed.size >= 20)
        assertTrue("most plugins with a home page also give links ($played of $home)", played * 2 >= home)
    }
}
