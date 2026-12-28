/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r74

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.SearchResponseList
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.newSearchResponseList
import com.lagradost.cloudstream3.newTvSeriesSearchResponse
import dev.asfakul.yumeiro.online.OnlineDetail
import dev.asfakul.yumeiro.online.OnlineEpisode
import dev.asfakul.yumeiro.online.OnlineKind
import dev.asfakul.yumeiro.online.OtherSources
import dev.asfakul.yumeiro.online.anticipation.Anticipator
import dev.asfakul.yumeiro.sources.SourceHub
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger

/**
 * Item 82 (owner 62, P0): "Other extensions" Off was not respected. The title page warms the next episode up
 * (Anticipator.warmForDetail → LiveSources) before Settings or the player has loaded the saved choice, so it read
 * the default (At the same time) and searched every other extension. Here the process is "fresh" (choice saved as
 * Off, nothing loaded yet) and the other extension must never be asked.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class R74OtherSourcesOffTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()
    private val asked = AtomicInteger()

    private inner class Api(n: String) : MainAPI() {
        override var name = n
        override var mainUrl = "https://r74-${n.lowercase().replace(' ', '-')}.invalid"
        override val supportedTypes = setOf(TvType.TvSeries, TvType.Movie)
        override suspend fun search(query: String, page: Int): SearchResponseList {
            asked.incrementAndGet()
            return newSearchResponseList(listOf(newTvSeriesSearchResponse(query, "$mainUrl/x", TvType.TvSeries)), false)
        }
        override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse? = null
    }

    /** Like a cold start: the choice is on disk, nothing has read it yet. Reflection keeps this test valid on old code. */
    private fun freshProcess(saved: String) {
        ctx.getSharedPreferences("yu_other_sources", Context.MODE_PRIVATE).edit().putString("mode", saved).commit()
        val o = OtherSources::class.java
        o.getDeclaredField("loaded").apply { isAccessible = true }.setBoolean(OtherSources, false)
        @Suppress("UNCHECKED_CAST")
        (o.getDeclaredField("_mode").apply { isAccessible = true }.get(OtherSources) as MutableStateFlow<OtherSources.Mode>).value = OtherSources.Mode.PARALLEL
    }

    @Before fun setUp() { SourceHub.publishVideo(BRIDGE, SourceHub.Ecosystem.CLOUDSTREAM, listOf(Api("R74 Own"), Api("R74 Other"))) }
    @After fun tearDown() { SourceHub.remove(BRIDGE); freshProcess("PARALLEL") }

    @Test fun offIsRespectedByTheTitlePageWarmUpOnAFreshStart() {
        freshProcess("OFF")
        val detail = OnlineDetail(
            "R74 Own", "https://r74-own.invalid/s", "R74 Show", OnlineKind.SERIES, "TvSeries", null, null, emptyMap(), null, 2024,
            emptyList(), null, null, null, "s-1", emptyMap(), emptyMap(), emptyList(),
        )
        val ep = OnlineEpisode("https://r74-own.invalid/s/2", "Episode 2", 1, 2, null, null, null)
        val src = Class.forName("dev.asfakul.yumeiro.online.anticipation.LiveSources")
            .getDeclaredConstructor(Context::class.java).apply { isAccessible = true }.newInstance(ctx) as Anticipator.Sources
        val hits = runBlocking { withTimeoutOrNull(15_000) { src.others(Anticipator.Target("R74 Own", detail, "", ep), emptyList()).toList() } }
        assertEquals("the other extension was searched although Other extensions is Off", 0, asked.get())
        assertTrue("nothing came from another extension: $hits", hits != null && hits.isEmpty())
    }

    private companion object { const val BRIDGE = "yu-r74-other-off" }
}
