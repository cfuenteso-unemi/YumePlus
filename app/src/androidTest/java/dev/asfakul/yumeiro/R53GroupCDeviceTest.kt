/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.asfakul.yumeiro.online.LinkEvent
import dev.asfakul.yumeiro.online.OnlineDetail
import dev.asfakul.yumeiro.online.OnlineEpisode
import dev.asfakul.yumeiro.online.OnlineKind
import dev.asfakul.yumeiro.online.OnlineLink
import dev.asfakul.yumeiro.online.OtherSources
import dev.asfakul.yumeiro.online.anticipation.Anticipator
import dev.asfakul.yumeiro.online.anticipation.PrepData
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r53 item 1 on a device (real time, real dispatchers): the next episode is prepared while one plays. The own
 * extension lists its original-audio server at once and its Hindi dub server only after the preparation window.
 * Before: the original server alone was prepared and the episode started with the list marked complete (Hindi
 * never offered). Pass: such a partial list is not prepared (the episode then gathers every server when it starts).
 * Log tag YuR53C, R53C_CASE / R53C_RESULT. Takes ~45 s (the real window).
 */
@RunWith(AndroidJUnit4::class)
class R53GroupCDeviceTest {
    private val ep = OnlineEpisode("e12", "Episode 12", 1, 12, null, null, null)
    private val detail = OnlineDetail(
        api = "Own", url = "https://own/signal", name = "Signal", kind = OnlineKind.SERIES, type = "TvSeries", posterUrl = null, backgroundUrl = null,
        posterHeaders = emptyMap(), plot = null, year = 2016, tags = emptyList(), durationMin = null, score = null, contentRating = null,
        playData = null, episodes = mapOf("" to listOf(ep)), seasonNames = emptyMap(), recommendations = emptyList(),
    )

    private fun link(url: String, name: String) = OnlineLink(name, name, url, null, 1080, false, false, emptyMap())

    @Test fun partialServerListIsNotPrepared() {
        var othersAsked = 0
        val src = object : Anticipator.Sources {
            override fun own(t: Anticipator.Target): Flow<LinkEvent> = flow {
                emit(LinkEvent.Link(link("https://cdn.example/original.m3u8", "Original")))
                awaitCancellation() // the Hindi server comes later than the window
            }
            override fun others(t: Anticipator.Target, memo: List<PrepData.Match>): Flow<OtherSources.Hit> {
                othersAsked++
                return flowOf(OtherSources.Hit.Event("Other", LinkEvent.Link(link("https://other.example/o.m3u8", "Other"))))
            }
            override fun black(t: Anticipator.Target): Flow<OtherSources.Hit> = emptyFlow()
            override suspend fun alive(link: OnlineLink) = true
        }
        val t0 = System.currentTimeMillis()
        val r = runBlocking { Anticipator.prepare(Anticipator.Target("Own", detail, "", ep, preferName = null), src, emptyList(), { _, _ -> }) }
        val ready = r as? Anticipator.Outcome.Ready
        Log.i(TAG, "R53C_CASE outcome=${r::class.simpleName} links=${ready?.prepared?.links?.map { it.name }} via=${ready?.prepared?.via} othersAsked=$othersAsked ms=${System.currentTimeMillis() - t0}")
        assertTrue("a list the extension did not finish must not be prepared: $r", r is Anticipator.Outcome.Failed)
        assertTrue("a slow own extension must not be swapped for another source", othersAsked == 0)
        Log.i(TAG, "R53C_RESULT PASS")
    }

    private companion object { const val TAG = "YuR53C" }
}
