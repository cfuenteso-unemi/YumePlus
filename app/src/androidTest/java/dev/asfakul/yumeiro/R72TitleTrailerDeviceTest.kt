/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.pm.ActivityInfo
import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.SearchResponseList
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.newMovieLoadResponse
import com.lagradost.cloudstream3.newMovieSearchResponse
import com.lagradost.cloudstream3.newSearchResponseList
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.online.OnlineRuntime
import dev.asfakul.yumeiro.online.meta.TitleFacts
import dev.asfakul.yumeiro.online.meta.TitlePagePrefs
import dev.asfakul.yumeiro.player.VideoPrefs
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.stream.StreamRequest
import dev.asfakul.yumeiro.ui.screens.online.HeroTrailer
import dev.asfakul.yumeiro.ui.screens.online.HeroTrailers
import dev.asfakul.yumeiro.ui.screens.online.OnlineDetailScreen
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.Collections

/**
 * r72 item 43 (StreamLah #45) on a device, Yumeiro's real code paths:
 *  A) "Show raw title names as given": a source whose home/search name is the site's full one and whose title page
 *     gives the short TMDB-style name. Off: the page shows the short name; on: the full one.
 *  B) The trailer's full-screen button: a full-screen player (landscape on a phone), back to the muted hero.
 *  C) Dubbed / Original: preferred audio Hindi, title Korean: the Hindi trailer plays; the switch plays the original.
 *  D) No Hindi trailer of its own: a YouTube result that names the title and Hindi is used; a result in another
 *     language never is (the original plays instead).
 * The trailer clip is bundled (a test stands in for the YouTube extractor and search; the player is the real one).
 * Log tag YuR72TT, R72TT_RESULT <case> PASS/FAIL.
 */
@RunWith(AndroidJUnit4::class)
class R72TitleTrailerDeviceTest {
    @get:Rule val rule = createAndroidComposeRule<R72ComposeHostActivity>()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx = inst.targetContext
    private val asked: MutableList<String> = Collections.synchronizedList(ArrayList())
    private lateinit var beforeMode: VideoPrefs.HeroTrailer
    private lateinit var beforeLangs: List<String>
    private var beforeRaw = false

    private fun log(s: String) = Log.i("YuR72TT", s)
    private fun tagged(t: String) = rule.onAllNodesWithTag(t, true).fetchSemanticsNodes()
    private fun text(t: String) = tagged(t).firstOrNull()?.config?.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }
    private fun waitFor(what: String, ms: Long = 20_000, ok: () -> Boolean) {
        runCatching { rule.waitUntil(ms) { ok() } }.onFailure { throw AssertionError("timed out: $what · asked=$asked", it) }
    }
    private fun playing() = tagged("hero_trailer").any { it.config.getOrNull(SemanticsProperties.StateDescription) == "playing" }

    private fun yt(name: String, id: String) = TitleFacts.Trailer(name, "https://www.youtube.com/watch?v=$id")
    private val original = yt("Official Trailer", "r72origin01")
    private val hindi = yt("Official Hindi Trailer", "r72hindi001")

    @Before fun setUp() {
        VideoPrefs.init(ctx)
        TitlePagePrefs.init(ctx)
        beforeMode = VideoPrefs.heroTrailer.value
        beforeLangs = VideoPrefs.audioLangs.value
        beforeRaw = TitlePagePrefs.state.value.rawTitles
        OnlineRuntime.init(ctx)
        dev.asfakul.yumeiro.cache.DataCache.init(ctx)
        val clip = File(ctx.cacheDir, "r72_trailer.mp4")
        inst.context.assets.open("yumeiro_test_clip.mp4").use { i -> clip.outputStream().use { i.copyTo(it) } }
        HeroTrailers.resolveForTest = { asked += it.name; StreamRequest(url = android.net.Uri.fromFile(clip).toString(), title = it.name) }
        HeroTrailers.unmeteredForTest = true
        VideoPrefs.setHeroTrailer(ctx, VideoPrefs.HeroTrailer.WIFI)
    }

    @After fun down() {
        HeroTrailers.resolveForTest = null
        HeroTrailers.searchForTest = null
        HeroTrailers.unmeteredForTest = null
        VideoPrefs.setHeroTrailer(ctx, beforeMode)
        VideoPrefs.setAudioLangs(ctx, beforeLangs)
        TitlePagePrefs.update(ctx) { it.copy(rawTitles = beforeRaw) }
        runCatching { SourceHub.remove(BRIDGE) }
    }

    /** A site whose lists carry its full release name and whose title page gives the short TMDB-style name. */
    private class RawSite : MainAPI() {
        override var name = "YuR72 Raw"
        override var mainUrl = "https://r72raw.invalid"
        override val supportedTypes = setOf(TvType.TvSeries)
        override suspend fun search(query: String, page: Int): SearchResponseList =
            newSearchResponseList(listOf(newMovieSearchResponse(RAW, "$mainUrl/tantara", TvType.TvSeries)), false)
        override suspend fun load(url: String): LoadResponse = newMovieLoadResponse(CLEAN, url, TvType.Movie, url)
    }

    @Test fun a_rawTitleNamesAsGiven() {
        val api = RawSite()
        SourceHub.publishVideo(BRIDGE, SourceHub.Ecosystem.CLOUDSTREAM, listOf(api))
        val item = OnlineItem(RAW, "${api.mainUrl}/tantara", api.name, null)
        OnlineRepository.previews[item.key] = item
        TitlePagePrefs.update(ctx) { it.copy(rawTitles = false) }
        var shown = 0
        rule.setContent { MTPlayerTheme { if (shown == 0) OnlineDetailScreen(item.api, item.url, onBack = {}, onOpenTitle = {}, onOpenExtensions = {}) } }
        waitFor("the title page loads (off)", 60_000) { text("online_detail_title") == CLEAN }
        val off = text("online_detail_title")
        TitlePagePrefs.update(ctx) { it.copy(rawTitles = true) }
        waitFor("the raw name with the switch on") { text("online_detail_title") == RAW }
        val on = text("online_detail_title")
        log("R72TT_CASE raw off='$off' on='$on'")
        assertEquals(CLEAN, off)
        assertEquals(RAW, on)
        log("R72TT_RESULT raw PASS")
    }

    @Test fun b_fullscreenTrailer() {
        VideoPrefs.setAudioLangs(ctx, emptyList())
        rule.setContent {
            MTPlayerTheme {
                Box(Modifier.fillMaxWidth().height(260.dp)) { HeroTrailer(listOf(original), HeroTrailers.Ask("Tantara", 2026, "ko"), Modifier.fillMaxWidth().height(260.dp)) }
            }
        }
        waitFor("the trailer plays") { playing() }
        val before = rule.activity.requestedOrientation
        assertTrue("a full-screen button next to the sound button", tagged("hero_trailer_fullscreen").isNotEmpty())
        rule.onAllNodesWithTag("hero_trailer_fullscreen", true)[0].performClick()
        waitFor("the full-screen trailer") { tagged("hero_trailer_full").isNotEmpty() }
        val turned = rule.activity.requestedOrientation
        if (!Edition.isTv) assertEquals("a phone turns to landscape", ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE, turned)
        rule.onAllNodesWithTag("hero_trailer_full_close", true)[0].performClick()
        waitFor("back to the title page") { tagged("hero_trailer_full").isEmpty() }
        waitFor("the orientation is given back") { rule.activity.requestedOrientation == before }
        waitFor("the hero trailer plays on") { playing() && tagged("hero_trailer_sound").isNotEmpty() }
        // The label is on the icon inside the button: read it from the merged node.
        val sound = rule.onAllNodesWithTag("hero_trailer_sound", false).fetchSemanticsNodes().first().config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull()
        log("R72TT_CASE fullscreen orientation $before→$turned→${rule.activity.requestedOrientation} sound='$sound'")
        assertEquals("muted again after full screen", "Turn the trailer sound on", sound)
        log("R72TT_RESULT fullscreen PASS")
    }

    @Test fun c_dubbedThenOriginal() {
        VideoPrefs.setAudioLangs(ctx, listOf("hi", "en"))
        VideoPrefs.setTrailerDub(ctx, true)
        rule.setContent {
            MTPlayerTheme {
                Box(Modifier.fillMaxWidth().height(260.dp)) { HeroTrailer(listOf(original, hindi), HeroTrailers.Ask("Tantara", 2026, "ko"), Modifier.fillMaxWidth().height(260.dp)) }
            }
        }
        waitFor("the Hindi trailer") { playing() && asked.lastOrNull() == hindi.name && text("hero_trailer_dub") == "Dubbed · Hindi" }
        rule.onAllNodesWithTag("hero_trailer_dub", true)[0].performClick()
        waitFor("the original trailer") { playing() && asked.lastOrNull() == original.name && text("hero_trailer_dub") == "Original" }
        log("R72TT_CASE dub asked=$asked")
        log("R72TT_RESULT dub PASS")
    }

    @Test fun d_dubbedFromSearchNeverAnotherLanguage() {
        VideoPrefs.setAudioLangs(ctx, listOf("hi"))
        VideoPrefs.setTrailerDub(ctx, true)
        val found = yt("Tantara | Official Hindi Trailer | Netflix India", "r72search01")
        val queries = Collections.synchronizedList(ArrayList<String>())
        HeroTrailers.searchForTest = { q -> queries += q; listOf(yt("Tantara Official Tamil Trailer", "r72tamil001"), found) }
        rule.setContent {
            MTPlayerTheme {
                Box(Modifier.fillMaxWidth().height(260.dp)) { HeroTrailer(listOf(original), HeroTrailers.Ask("Tantara", 2026, "ko"), Modifier.fillMaxWidth().height(260.dp)) }
            }
        }
        waitFor("the Hindi trailer from YouTube") { playing() && asked.lastOrNull() == found.name }
        log("R72TT_CASE search queries=$queries asked=$asked")
        assertTrue("searched for the Hindi trailer: $queries", queries.firstOrNull()?.contains("Hindi") == true)
        log("R72TT_RESULT search PASS")
    }

    @Test fun e_wrongLanguageIsNeverPlayedAsDub() {
        VideoPrefs.setAudioLangs(ctx, listOf("hi"))
        VideoPrefs.setTrailerDub(ctx, true)
        HeroTrailers.searchForTest = { listOf(yt("Lumora Official Tamil Trailer", "r72tamil002"), yt("Lumora Official Trailer", "r72plain002")) }
        rule.setContent {
            MTPlayerTheme {
                Box(Modifier.fillMaxWidth().height(260.dp)) { HeroTrailer(listOf(original), HeroTrailers.Ask("Lumora", 2026, "ko"), Modifier.fillMaxWidth().height(260.dp)) }
            }
        }
        waitFor("the original plays") { playing() && asked.lastOrNull() == original.name }
        log("R72TT_CASE nodub asked=$asked")
        assertTrue("no Tamil or unlabelled search result played as Hindi: $asked", asked.none { it.contains("Lumora") })
        log("R72TT_RESULT nodub PASS")
    }

    private companion object {
        const val BRIDGE = "yu_r72_raw"
        const val RAW = "Tantara (2026) Season 1 (P.1 & P.2) NetFlix : Dual-Audio (Hindi-Korean)"
        const val CLEAN = "Tantara"
    }
}
