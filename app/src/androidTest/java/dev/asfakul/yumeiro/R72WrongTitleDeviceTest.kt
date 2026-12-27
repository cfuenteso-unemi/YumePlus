/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.newMovieLoadResponse
import com.lagradost.cloudstream3.utils.ExtractorLink
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.online.OnlineSession
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.sources.SourceHub
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicReference

/**
 * 22-Dec item 25 (owner: "a different movie plays from the cover I tapped"). The app's real open path
 * (OnlineSession.open, the one every cover tap uses) with a source that answers a moved address with another film, as
 * real sites do (the featured film, or the title that took the slug). That film must not start: the title page opens
 * so the person sees what the site gave. A cover whose answer is the tapped film still plays at once. Log tag
 * R72_WRONG.
 */
@RunWith(AndroidJUnit4::class)
class R72WrongTitleDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext

    /** "/moved" answers with the site's featured film; any other address answers with the tapped film. */
    private class MovedSite : MainAPI() {
        override var name = API
        override var mainUrl = "https://r72-wrong.invalid"
        override val supportedTypes = setOf(TvType.Movie)
        override suspend fun load(url: String): LoadResponse =
            newMovieLoadResponse(if (url.endsWith("/moved")) "Featured Blockbuster" else TAPPED, url, TvType.Movie, url)
        override suspend fun loadLinks(data: String, isCasting: Boolean, subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit) = false
    }

    @Before fun setUp() {
        dev.asfakul.yumeiro.online.OnlineRuntime.init(ctx)
        dev.asfakul.yumeiro.cache.DataCache.init(ctx)
        FirstRun.toTabs(rule)
        FirstRun.dismissPrompts(rule)
        SourceHub.publishVideo(BRIDGE, SourceHub.Ecosystem.CLOUDSTREAM, listOf(MovedSite()))
    }

    @After fun tearDown() {
        runCatching { rule.runOnUiThread { OnlineSession.end(); PlaybackSession.releaseNow() } }
        SourceHub.remove(BRIDGE)
    }

    private fun waitFor(what: String, ms: Long, cond: () -> Boolean) {
        val ok = runCatching { rule.waitUntil(ms) { runCatching { cond() }.getOrDefault(false) }; true }.getOrDefault(false)
        assertTrue("$what (after $ms ms) · playing=${OnlineSession.state.value?.detail?.name}", ok)
    }

    private fun tap(path: String): AtomicReference<OnlineItem?> {
        val shown = AtomicReference<OnlineItem?>(null)
        val item = OnlineItem(TAPPED, "https://r72-wrong.invalid$path", API, null, type = "Movie")
        rule.runOnUiThread { OnlineSession.open(ctx, item) { shown.set(it) } }
        return shown
    }

    @Test fun anotherFilmOpensThePageInsteadOfPlaying() {
        val shown = tap("/moved")
        waitFor("title page opened", 20_000) { shown.get() != null }
        assertEquals("the tapped cover's page", TAPPED, shown.get()?.name)
        rule.waitForIdle()
        assertTrue("the other film must not play: ${OnlineSession.state.value?.detail?.name}", OnlineSession.state.value == null)
        Log.i("R72_WRONG", "RESULT_MOVED PASS page=${shown.get()?.url}")
    }

    @Test fun theTappedFilmStillPlaysAtOnce() {
        val shown = tap("/right")
        waitFor("tapped film playing", 20_000) { OnlineSession.state.value?.detail?.name == TAPPED }
        assertTrue("no page for a direct film", shown.get() == null)
        Log.i("R72_WRONG", "RESULT_RIGHT PASS")
    }

    private companion object {
        const val API = "YuR72 MovedSite"
        const val TAPPED = "R72 Tapped Film"
        const val BRIDGE = "yu-r72-wrong"
    }
}
