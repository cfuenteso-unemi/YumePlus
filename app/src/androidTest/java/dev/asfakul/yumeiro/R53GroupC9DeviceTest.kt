/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.SearchResponseList
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.newEpisode
import com.lagradost.cloudstream3.newSearchResponseList
import com.lagradost.cloudstream3.newTvSeriesLoadResponse
import com.lagradost.cloudstream3.newTvSeriesSearchResponse
import dev.asfakul.yumeiro.online.OnlineDetail
import dev.asfakul.yumeiro.online.OnlineEpisode
import dev.asfakul.yumeiro.online.OnlineKind
import dev.asfakul.yumeiro.online.OtherSources
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r53 item 9 (a wrong series behind the right title and poster): another installed source is searched for the title
 * by name. Its search results carry no year (common), so every same-named title passed and the first was followed:
 * for "Signal" (Korea, 2016) that was the 2018 Japanese remake, which then played behind the 2016 poster.
 * The source here lists the remake first and the original second; their pages give the years. Pass: only the 2016
 * series is matched. Real MainAPI code path (search → load → episodes). Log tag YuR53C9, R53C9_CASE / R53C9_RESULT.
 */
@RunWith(AndroidJUnit4::class)
class R53GroupC9DeviceTest {
    private class Other : MainAPI() {
        override var name = "R53Other"
        override var mainUrl = "https://r53-other.invalid"
        override val supportedTypes = setOf(TvType.TvSeries)
        override suspend fun search(query: String, page: Int): SearchResponseList = newSearchResponseList(
            listOf(
                newTvSeriesSearchResponse("Signal", "$mainUrl/signal-jp", TvType.TvSeries),
                newTvSeriesSearchResponse("Signal", "$mainUrl/signal-kr", TvType.TvSeries),
            ), false,
        )
        override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse? = null
        override suspend fun load(url: String): LoadResponse {
            val kr = url.endsWith("-kr")
            return newTvSeriesLoadResponse("Signal", url, TvType.TvSeries, (1..12).map { n -> newEpisode("$url/e$n") { season = 1; episode = n } }) {
                year = if (kr) 2016 else 2018
            }
        }
    }

    @Test fun aSameNamedRemakeIsNotMatched() {
        val ep = OnlineEpisode("own/e12", "Episode 12", 1, 12, null, null, null)
        val detail = OnlineDetail(
            api = "Own", url = "https://own.invalid/signal", name = "Signal", kind = OnlineKind.SERIES, type = "TvSeries", posterUrl = null,
            backgroundUrl = null, posterHeaders = emptyMap(), plot = null, year = 2016, tags = emptyList(), durationMin = null, score = null,
            contentRating = null, playData = null, episodes = mapOf("" to listOf(ep)), seasonNames = emptyMap(), recommendations = emptyList(),
        )
        val hits = runBlocking { withTimeout(60_000) { OtherSources.sweep(detail, "", ep, listOf(Other())).toList() } }
        val matched = hits.filterIsInstance<OtherSources.Hit.Matched>().map { it.url }
        Log.i(TAG, "R53C9_CASE matched=$matched")
        assertEquals("only the 2016 original is matched", listOf("https://r53-other.invalid/signal-kr"), matched)
        Log.i(TAG, "R53C9_RESULT PASS")
    }

    private companion object { const val TAG = "YuR53C9" }
}
