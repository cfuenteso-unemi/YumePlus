/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.newMovieLoadResponse
import com.lagradost.cloudstream3.utils.ExtractorLink
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.online.OnlineSession
import dev.asfakul.yumeiro.sources.SourceHub
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger

/**
 * 22-Dec item 15: a film opened from Library shows its title page first and does not start looking for sources;
 * Play on that page does. Other ways in (Home, search) keep starting a film at once. A CloudStream film in the app's
 * own engine counts its loadLinks calls. Log tag YuR65LibPage; "R65_LIBPAGE PASS".
 */
@RunWith(AndroidJUnit4::class)
class R65LibraryOpensPageDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()

    private val tag = System.nanoTime().toString().takeLast(6)
    private val api = "YuFilm $tag"
    private val base = "https://film$tag.invalid"
    private fun log(s: String) = Log.i("YuR65LibPage", s)

    class Film(override var name: String, override var mainUrl: String) : MainAPI() {
        val links = AtomicInteger()
        override val supportedTypes = setOf(TvType.Movie)
        override suspend fun load(url: String): LoadResponse = newMovieLoadResponse("Library film", url, TvType.Movie, "$url/play")
        override suspend fun loadLinks(data: String, isCasting: Boolean, subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit): Boolean {
            links.incrementAndGet(); return false
        }
    }

    @After fun tearDown() { rule.runOnUiThread { OnlineSession.cancelOpening(); OnlineSession.end() }; SourceHub.remove(BRIDGE) }

    @Test fun libraryFilmOpensItsPageFirst() {
        FirstRun.toTabs(rule)
        val film = Film(api, base)
        SourceHub.publishVideo(BRIDGE, SourceHub.Ecosystem.CLOUDSTREAM, listOf(film))

        // Library: the page, and no source search.
        var shown: OnlineItem? = null
        val item = OnlineItem("Library film", "$base/film/1", api, null, type = "Movie", year = 2026)
        rule.runOnUiThread { OnlineSession.open(rule.activity, item, pageFirst = true) { shown = it } }
        rule.waitUntil(10_000) { shown != null }
        Thread.sleep(8_000)
        val libLinks = film.links.get()
        val libPlaying = OnlineSession.state.value != null
        log("library: page=${shown?.url} loadLinks=$libLinks session=$libPlaying")
        assertEquals("the title page did not open", item.url, shown?.url)
        assertEquals("Library started looking for sources", 0, libLinks)
        assertTrue("Library started the film", !libPlaying)

        // Elsewhere (unchanged): a film starts at once.
        var shownElsewhere = false
        val other = OnlineItem("Library film", "$base/film/2", api, null, type = "Movie", year = 2026)
        rule.runOnUiThread { OnlineSession.open(rule.activity, other) { shownElsewhere = true } }
        runCatching { rule.waitUntil(20_000) { film.links.get() > 0 || shownElsewhere } }
        log("elsewhere: loadLinks=${film.links.get()} page=$shownElsewhere")
        assertTrue("a film from Home no longer starts at once", film.links.get() > 0 || OnlineSession.state.value != null)
        log("R65_LIBPAGE PASS")
    }

    private companion object { const val BRIDGE = "yu-r65-libpage" }
}
