/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lagradost.cloudstream3.DubStatus
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.addEpisodes
import com.lagradost.cloudstream3.newAnimeLoadResponse
import com.lagradost.cloudstream3.newEpisode
import com.lagradost.cloudstream3.utils.ExtractorLink
import dev.asfakul.yumeiro.online.OnlineRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger

/**
 * Q6 (r52, owner: "the series disappears when I switch source; the dub comes back about 2 hours later, then vanishes
 * again"). A site that once answers a series with no episodes (busy, or a version list came back blank) must not
 * leave the series looking empty: the next open, in this run or after a restart (memory copies gone, the phone's copy
 * read), asks the site again and shows Sub and Dub. Before the fix the empty answer was kept for 15 minutes in memory
 * and 6 hours on the phone. Local extension, no network. Log tag YuQ6.
 */
@RunWith(AndroidJUnit4::class)
class Q6HollowDetailsDeviceTest {
    private fun log(s: String) = Log.i("YuQ6", s)
    private val calls = AtomicInteger(0)

    /** First answer: the series with no episodes at all; every later one: two Sub and two Dub episodes. */
    private inner class FlakySite(n: String) : MainAPI() {
        override var name = n
        override var mainUrl = "https://yu-q6.invalid"
        override val supportedTypes = setOf(TvType.Anime)
        override suspend fun load(url: String): LoadResponse {
            val first = calls.incrementAndGet() == 1
            return newAnimeLoadResponse("Q6 Signal", url, TvType.Anime) {
                if (!first) {
                    addEpisodes(DubStatus.Subbed, (1..2).map { e -> newEpisode("$mainUrl/sub$e", { episode = e; season = 1 }, false) })
                    addEpisodes(DubStatus.Dubbed, (1..2).map { e -> newEpisode("$mainUrl/dub$e", { episode = e; season = 1 }, false) })
                }
            }
        }
        override suspend fun loadLinks(data: String, isCasting: Boolean, subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit) = false
    }

    @Before fun setUp() { OnlineRepository.clearCaches(); calls.set(0) }

    private fun check(api: MainAPI, url: String, between: () -> Unit) = runBlocking {
        val first = OnlineRepository.load(api, url)
        log("first: versions=${first.episodes.mapValues { it.value.size }} calls=${calls.get()}")
        assertTrue("the first answer is empty (the site's hiccup)", first.episodes.values.all { it.isEmpty() })
        between()
        val again = OnlineRepository.load(api, url)
        log("again: versions=${again.episodes.mapValues { it.value.size }} calls=${calls.get()}")
        assertEquals("the site is asked again", 2, calls.get())
        assertEquals("Sub and Dub are back", 2, again.episodes.count { it.value.size == 2 })
    }

    @Test fun a_reopenedRightAwayTheSeriesIsBack() {
        check(FlakySite("YuQ6 SiteA"), "https://yu-q6.invalid/a") {}
        log("Q6_RESULT a PASS")
    }

    @Test fun b_afterARestartThePhonesCopyIsNotEmpty() {
        // Memory copies go (as after a restart or an extension update); the phone's saved copy is what a reopen reads.
        check(FlakySite("YuQ6 SiteB"), "https://yu-q6.invalid/b") { OnlineRepository.refreshAfterExtensionChange() }
        log("Q6_RESULT b PASS")
    }
}
