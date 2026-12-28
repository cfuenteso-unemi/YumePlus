/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.os.SystemClock
import android.util.Log
import androidx.activity.compose.setContent
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lagradost.cloudstream3.LiveStreamLoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.TvSeriesLoadResponse
import com.lagradost.cloudstream3.utils.ExtractorLink
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.OnlineKind
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.online.OnlineSession
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.sources.servers.HomeServers
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.util.concurrent.TimeUnit

/**
 * r72 item 47 (StreamLah #?): Jellyfin libraries, Collections and Playlists as Home rows, and Jellyfin Live TV with
 * its guide. Runs against a REAL Jellyfin 12.4 server that scripts/ci/jellyfin-fixture.sh starts on the runner
 * (official image, pinned by digest): two movie files, a home-video clip, the collection "Yumeiro Saga", the video
 * playlist "Yumeiro Night", an M3U tuner with "Yumeiro One" / "Yumeiro Two" and an XMLTV guide. The emulator
 * reaches it at 10.0.2.2:8096.
 *  a) sign in, then Home has a row per video library, Collections, Playlists and Live TV, each with the server's items;
 *  b) the playlist opens as a list in its own order and its first video plays to the first frame;
 *  c) a Live TV channel opens as live, says what is on now (from the guide), plays to the first frame, and the watch
 *     page under the player shows "Now: … (until …)".
 * Only APIs that existed before the item are used, so the same test shows the failure on the old code (Jellyfin 12
 * answers HTTP 401 to the legacy headers it sent). Tag MTDeviceTest, lines "R72JF_<x> …", results R72JF_RESULT_<x> PASS.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class R72JellyfinDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val rule = createAndroidComposeRule<MainActivity>()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("MTDeviceTest", s)
    private val base = "http://10.0.2.2:8096"
    private val http = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()

    @Before fun setUp() {
        // r73: grant before the app asks. Android's first-launch notification prompt rose over the watch page in
        // case c (run 51537494790: GrantPermissionsActivity on top, the guide had loaded and played under it).
        // Run 51542694378: the startup ask also holds the media permissions, so POST_NOTIFICATIONS alone left the
        // dialog up; grant everything the app asks for at startup (FirstRun.grant, as the other device tests do).
        FirstRun.grant()
        val up = runCatching { http.newCall(Request.Builder().url("$base/System/Info/Public").build()).execute().use { it.isSuccessful } }.getOrDefault(false)
        log("R72JF server reachable=$up")
        assumeTrue("no Jellyfin fixture on this runner (scripts/ci/jellyfin-fixture.sh)", up)
        PlaybackDiagnostics.reset("")
        rule.waitForIdle()
        dev.asfakul.yumeiro.online.OnboardingGate.release()
        ExtensionManager.start(ctx)
        HomeServers.start(ctx)
    }

    @After fun tearDown() {
        rule.runOnUiThread { runCatching { OnlineSession.end() } }
        HomeServers.servers.value.filter { it.url == base }.forEach { runCatching { HomeServers.remove(ctx, it.id) } }
    }

    private fun wait(what: String, ms: Long = 30_000, ok: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + ms
        while (SystemClock.elapsedRealtime() < end) { if (runCatching(ok).getOrDefault(false)) return; SystemClock.sleep(200) }
        assertTrue("timed out: $what · ${runCatching { FirstRun.onScreen(rule) }.getOrDefault("")}", runCatching(ok).getOrDefault(false))
    }

    /** Signs in to the fixture server and returns its published source. */
    private fun server(): MainAPI {
        HomeServers.servers.value.filter { it.url == base }.forEach { HomeServers.remove(ctx, it.id) }
        val saved = runBlocking { HomeServers.add(ctx, HomeServers.Kind.JELLYFIN, "CI Jellyfin", base, "yumeiro", "yumeiro-ci") }
        log("R72JF sign-in ok=${saved.isSuccess} ${saved.exceptionOrNull()?.message.orEmpty()}")
        assertTrue("sign-in failed: ${saved.exceptionOrNull()?.message}", saved.isSuccess)
        var api: MainAPI? = null
        wait("the server's source is published") { api = ExtensionManager.providers().firstOrNull { it.name == saved.getOrThrow().name && it.mainUrl == base }; api != null }
        return api!!
    }

    private fun row(api: MainAPI, data: String): List<String> {
        val page = api.mainPage.first { it.data == data }
        return runBlocking { api.getMainPage(1, MainPageRequest(page.name, page.data, page.horizontalImages)) }!!.items.flatMap { it.list }.map { it.name }
    }

    private fun waitFirstFrame(): Boolean {
        val deadline = SystemClock.elapsedRealtime() + 90_000
        while (SystemClock.elapsedRealtime() < deadline) {
            if (PlaybackDiagnostics.state.value.firstFrame) return true
            if (OnlineSession.state.value?.phase == OnlineSession.Phase.FAILED) return false
            rule.waitForIdle(); SystemClock.sleep(100)
        }
        return PlaybackDiagnostics.state.value.firstFrame
    }

    private fun linksOf(api: MainAPI, data: String): List<ExtractorLink> {
        val out = ArrayList<ExtractorLink>()
        runBlocking { api.loadLinks(data, false, {}, { out += it }) }
        return out
    }

    private fun fetchHead(url: String): Pair<Int, String> = http.newCall(Request.Builder().url(url).header("Range", "bytes=0-4095").build()).execute().use { r ->
        r.code to (r.body.bytes().take(12).toByteArray().toString(Charsets.ISO_8859_1))
    }

    @Test fun a_homeRowsFromTheServer() {
        val api = server()
        val data = api.mainPage.map { it.data }
        log("R72JF_A rows=${api.mainPage.map { it.name + "|" + it.data }}")
        val libraries = row(api, "views")
        log("R72JF_A libraries=$libraries")
        assertTrue("Libraries row lists Movies and Clips: $libraries", libraries.containsAll(listOf("Movies", "Clips")))
        val rowsNow = api.mainPage
        val movies = rowsNow.firstOrNull { it.name == "Movies" && it.data.startsWith("view:") }
        val clips = rowsNow.firstOrNull { it.name == "Clips" && it.data.startsWith("view:") }
        assertTrue("a Home row per library: $data", movies != null && clips != null)
        val m = row(api, movies!!.data); val c = row(api, clips!!.data)
        log("R72JF_A movies=$m clips=$c")
        assertTrue("Movies row: $m", listOf("Yumeiro Alpha", "Yumeiro Beta").all { t -> m.any { it.startsWith(t) } })
        assertTrue("Clips row: $c", c.contains("Yumeiro Clip One"))
        assertTrue("Collections and Playlists rows: ${api.mainPage.map { it.data }}", api.mainPage.any { it.data == "collections" } && api.mainPage.any { it.data == "playlists" })
        val col = row(api, "collections"); val pl = row(api, "playlists")
        log("R72JF_A collections=$col playlists=$pl")
        assertTrue("Collections row: $col", col.contains("Yumeiro Saga"))
        assertTrue("Playlists row: $pl", pl.contains("Yumeiro Night"))
        assertTrue("Live TV row: ${api.mainPage.map { it.data }}", api.mainPage.any { it.data == "livetv" })
        val live = row(api, "livetv")
        log("R72JF_A live=$live")
        assertTrue("Live TV row lists the channels: $live", live.containsAll(listOf("Yumeiro One", "Yumeiro Two")))
        // The collection opens with its two movies.
        val saga = runBlocking { api.getMainPage(1, MainPageRequest("c", "collections", false)) }!!.items.flatMap { it.list }.first { it.name == "Yumeiro Saga" }
        val sagaDetail = runBlocking { OnlineRepository.load(api, saga.url, force = true) }
        log("R72JF_A saga recs=${sagaDetail.recommendations.map { it.name }}")
        assertTrue("the collection holds both movies", listOf("Yumeiro Alpha", "Yumeiro Beta").all { t -> sagaDetail.recommendations.any { it.name.startsWith(t) } })
        FirstRun.shot("r72_jf_a_rows")
        log("R72JF_RESULT_A PASS")
    }

    @Test fun b_playlistPlaysInOrder() {
        val api = server()
        val item = runBlocking { api.getMainPage(1, MainPageRequest("p", "playlists", false)) }!!.items.flatMap { it.list }.first { it.name == "Yumeiro Night" }
        val load = runBlocking { api.load(item.url) }
        val eps = (load as? TvSeriesLoadResponse)?.episodes.orEmpty()
        log("R72JF_B playlist type=${load?.javaClass?.simpleName} eps=${eps.map { it.name }}")
        assertTrue("the playlist opens as its videos in order: ${eps.map { it.name }}", eps.size == 2 && eps[0].name.orEmpty().startsWith("Yumeiro Alpha") && eps[1].name.orEmpty().startsWith("Yumeiro Clip One"))
        val links = linksOf(api, eps.first().data)
        log("R72JF_B links=${links.map { it.name + " " + it.url.substringBefore("?") + " key=" + it.url.contains("ApiKey=") }}")
        links.forEach { l ->
            val (code, head) = fetchHead(l.url)
            log("R72JF_B fetch ${l.name} HTTP$code ${head.filter { it.isLetterOrDigit() || it == '#' }}")
            assertTrue("${l.name} answers (HTTP $code)", code == 200 || code == 206)
        }
        val detail = runBlocking { OnlineRepository.load(api, item.url, force = true) }
        rule.runOnUiThread { OnlineSession.play(ctx, detail, version = "", episodeIndex = 0, resumeMs = 0L) }
        val played = waitFirstFrame()
        log("R72JF_B firstFrame=$played phase=${OnlineSession.state.value?.phase} msg=${OnlineSession.state.value?.message}")
        // TV api34 (run 51585560081) stayed RESOLVING with two links and no player: say what the session and the screen held.
        assertTrue("the playlist's first video reaches its first frame · state=${OnlineSession.state.value?.let { st -> "phase=${st.phase} links=${st.links.size} linksDone=${st.linksDone} fallback=${st.fallback} msg=${st.message}" }} · playback=${dev.asfakul.yumeiro.player.PlaybackDiagnostics.state.value} · ${FirstRun.onScreen(rule)}", played)
        FirstRun.shot("r72_jf_b_playlist_playing")
        log("R72JF_RESULT_B PASS")
    }

    @Test fun c_liveTvWithTheGuide() {
        val api = server()
        val ch = runBlocking { api.getMainPage(1, MainPageRequest("l", "livetv", false)) }!!.items.flatMap { it.list }.first { it.name == "Yumeiro One" }
        val load = runBlocking { api.load(ch.url) }
        log("R72JF_C channel type=${load?.javaClass?.simpleName} plot=${load?.plot}")
        assertTrue("the channel opens as live", load is LiveStreamLoadResponse)
        assertTrue("the channel says what is on now: ${load?.plot}", load?.plot.orEmpty().contains("Now: Yumeiro One Hour"))
        val links = linksOf(api, (load as LiveStreamLoadResponse).dataUrl)
        log("R72JF_C links=${links.map { it.name + " " + it.url.substringBefore("?") }}")
        assertTrue("live links", links.isNotEmpty())
        val (code, head) = fetchHead(links.first().url)
        log("R72JF_C fetch HTTP$code ${head.filter { it.isLetterOrDigit() }}")
        assertTrue("the live stream answers (HTTP $code)", code == 200 || code == 206)
        val detail = runBlocking { OnlineRepository.load(api, ch.url, force = true) }
        assertTrue("kind LIVE", detail.kind == OnlineKind.LIVE)
        rule.runOnUiThread { OnlineSession.play(ctx, detail, version = "", episodeIndex = 0, resumeMs = 0L) }
        val played = waitFirstFrame()
        log("R72JF_C firstFrame=$played phase=${OnlineSession.state.value?.phase} msg=${OnlineSession.state.value?.message}")
        assertTrue("the channel reaches its first frame", played)
        // The watch page under the player (as the app shows it) says what is on now.
        val src = ExtensionManager.provider(detail.api)
        val guideNow = (src as? dev.asfakul.yumeiro.online.LiveGuideSource)?.let { g -> runBlocking { g.liveGuide(detail.url) } }
        log("R72JF_C detail api=${detail.api} url=${detail.url} source=${src?.javaClass?.simpleName} guide=${guideNow?.map { it.title }}")
        assertTrue("the channel's source gives its guide", !guideNow.isNullOrEmpty())
        rule.runOnUiThread {
            rule.activity.setContent {
                dev.asfakul.yumeiro.ui.theme.MTPlayerTheme { dev.asfakul.yumeiro.ui.screens.online.OnlineWatchPanel(player = null, onOpenItem = {}) }
            }
        }
        var guide = ""
        wait("the watch page shows the guide line", 30_000) {
            rule.waitForIdle()
            val nodes = rule.onAllNodesWithTag("online_watch_guide", true).fetchSemanticsNodes()
            guide = nodes.firstOrNull()?.config?.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.Text) { emptyList() }?.joinToString { it.text }.orEmpty()
            guide.contains("Now: Yumeiro One Hour")
        }
        log("R72JF_C guide=\"$guide\"")
        FirstRun.shot("r72_jf_c_live_guide")
        log("R72JF_RESULT_C PASS")
    }
}
