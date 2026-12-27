/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.OnlineSettings
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.manga.MangaChapter
import dev.asfakul.yumeiro.sources.manga.MangaDetails
import dev.asfakul.yumeiro.sources.manga.MangaImage
import dev.asfakul.yumeiro.sources.manga.MangaListPage
import dev.asfakul.yumeiro.sources.manga.MangaPageRef
import dev.asfakul.yumeiro.sources.manga.MangaProvider
import dev.asfakul.yumeiro.tracking.MangaBaka
import dev.asfakul.yumeiro.tracking.TrackerLists
import dev.asfakul.yumeiro.ui.screens.manga.MangaDetailScreen
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Collections

/**
 * r75 Q1 (owner 25 Dec 23:02): MangaBaka is a manga / novel tracker in the title page's tracking sheet. Signed out,
 * its row offers Sign in; signed in with a personal access token, the row finds the title in the library, shows
 * chapter and score, and Save sends one PATCH with the token as `x-api-key` (never a Bearer header) carrying the new
 * chapter and volume. MangaBaka is a local MockWebServer answering its documented JSON shapes; the token is a test
 * value removed after. Log tag YuR75Mb; R75MB_RESULT_<x> PASS.
 */
@RunWith(AndroidJUnit4::class)
class R75MangaBakaDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val rule = createComposeRule()
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val server = MockWebServer()
    private val asked: MutableList<String> = Collections.synchronizedList(ArrayList())
    private val keys = listOf("mangabaka_token", "mangabaka_session", "mangabaka_user", "mangabaka_steps", "anilist_token", "kitsu_token")
    private val saved = HashMap<String, String?>()
    private val pid = "yu_test_r75mb"
    private val title = "YuMb Dungeon Meshi"
    private val pat = "mb-r75-device-test-token"

    private fun log(s: String) = Log.i("YuR75Mb", s)
    private fun has(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun textOf(tag: String) = runCatching {
        rule.onAllNodesWithTag(tag, true).onFirst().fetchSemanticsNode().config[SemanticsProperties.Text].joinToString { it.text }
    }.getOrDefault("")
    private fun hasLabel(t: String) = runCatching { rule.onAllNodes(hasText(t, substring = true), true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun settle(ms: Long = 500) { rule.waitForIdle(); SystemClock.sleep(ms); rule.waitForIdle() }
    private fun wait(what: String, ms: Long = 20_000, ok: () -> Boolean) {
        val done = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
        if (!done) FirstRun.shot("r75_mb_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · asked=$asked", done)
    }
    private fun click(tag: String) {
        wait("tag $tag") { has(tag) }
        rule.onAllNodesWithTag(tag, true).onFirst().also { runCatching { it.performScrollTo() } }.performClick(); settle()
    }

    private val provider = object : MangaProvider {
        override val id = pid
        override val name = "YuMb source"
        override val lang = "en"
        override val ecosystem = "test"
        override val nsfw = false
        override val supportsLatest = false
        override val baseUrl: String? = null
        override suspend fun popular(page: Int) = MangaListPage(emptyList(), false)
        override suspend fun latest(page: Int) = MangaListPage(emptyList(), false)
        override suspend fun search(query: String, page: Int) = MangaListPage(emptyList(), false)
        override suspend fun details(url: String) = MangaDetails(id, url, title, null, author = "YuMb Author")
        override suspend fun chapters(url: String) = (1..3).map { MangaChapter("$url/$it", "YuMb Chapter $it", it.toFloat()) }
        override suspend fun pages(chapterUrl: String) = emptyList<MangaPageRef>()
        override suspend fun image(page: MangaPageRef) = MangaImage(ByteArray(0), null)
    }

    private val series = """{"id":4242,"title":"$title","type":"manga","total_chapters":"12","merged_with":null,"published":{"start_date":"2014-02-15"}}"""
    private val entry = """{"state":"reading","progress_chapter":3,"progress_volume":0,"rating":40,"start_date":"2025-01-02","finish_date":null}"""

    @Before fun setUp() {
        keys.forEach { saved[it] = OnlineSettings.secret(it); OnlineSettings.setSecret(ctx, it, null) }
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                val key = request.headers["x-api-key"] == pat && request.headers["Authorization"] == null
                val answer = when {
                    request.method == "PATCH" && path == "/v1/my/library/4242" -> {
                        val b = JSONObject(request.body?.utf8().orEmpty())
                        asked += "patch:${b.optString("state")}:${b.optInt("progress_chapter")}:${b.optInt("progress_volume", -1)}:$key"
                        """{"data":$entry}"""
                    }
                    path == "/v1/my/library/4242" -> { asked += "entry:$key"; """{"data":$entry}""" }
                    path == "/v2/my/library" -> { asked += "library:$key"; """{"data":[{"entry":$entry,"series":$series}],"pagination":{"next":null}}""" }
                    path == "/v2/series/search" -> { asked += "search"; """{"data":[$series]}""" }
                    else -> { asked += "other:$path"; return MockResponse.Builder().code(404).body("{}").build() }
                }
                return MockResponse.Builder().code(200).addHeader("Content-Type", "application/json").body(answer).build()
            }
        }
        server.start()
        MangaBaka.hosts = MangaBaka.Hosts(api = "http://${server.hostName}:${server.port}", auth = "http://${server.hostName}:${server.port}/auth")
        TrackerLists.forget()
        SourceHub.publishManga("yu_test_r75mb_bridge", listOf(provider))
        ctx.getSharedPreferences("title_track_v1", 0).edit().clear().commit()
    }

    @After fun tearDown() {
        keys.forEach { OnlineSettings.setSecret(ctx, it, saved[it]) }
        MangaBaka.hosts = MangaBaka.Hosts(); TrackerLists.forget()
        runCatching { SourceHub.remove("yu_test_r75mb_bridge") }
        ctx.getSharedPreferences("title_track_v1", 0).edit().clear().commit()
        runCatching { server.close() }
    }

    private fun openSheet() {
        rule.setContent { MTPlayerTheme { Box(Modifier.fillMaxSize()) { MangaDetailScreen(pid, "/yumb/1", title, onBack = {}, onRead = { _, _ -> }) } } }
        wait("manga page loaded", 30_000) { hasLabel("YuMb Author") }
        settle(800)
        click("track_button")
        wait("the tracking sheet") { has("track_sheet") }
    }

    @Test fun a_signedOutMangaShowsMangaBakaWithSignIn() {
        openSheet()
        wait("row mangabaka") { has("track_row_mangabaka") }
        assertTrue("signed out, MangaBaka offers Sign in", has("track_signin_mangabaka"))
        assertFalse("no library read while signed out", asked.any { it.startsWith("library") || it.startsWith("entry") })
        FirstRun.shot("r75_mb_a_signed_out")
        log("R75MB_RESULT_A PASS")
    }

    @Test fun b_tokenSignInReadsTheEntryAndSavesOnePatch() {
        OnlineSettings.setSecret(ctx, "mangabaka_token", pat)
        OnlineSettings.setSecret(ctx, "mangabaka_session", "pat")
        OnlineSettings.setSecret(ctx, "mangabaka_user", "yur75mb")
        OnlineSettings.setSecret(ctx, "mangabaka_steps", "5")
        openSheet()
        wait("MangaBaka finds the title in the library", 30_000) { asked.contains("library:true") && has("track_progress_mangabaka") }
        assertEquals("3 / 12", textOf("track_progress_mangabaka"))
        wait("the entry's score is shown") { textOf("mb_score_value") == "40 / 100" }
        FirstRun.shot("r75_mb_b_entry")
        click("track_plus_mangabaka")
        wait("chapter 4") { textOf("track_progress_mangabaka") == "4 / 12" }
        click("mb_vol_plus")
        wait("volume 1") { textOf("mb_volume") == "1" }
        // Completed must not fill the chapter to MangaBaka's total (totals are not dependable there).
        click("track_status_mangabaka_completed"); settle(300)
        assertEquals("4 / 12", textOf("track_progress_mangabaka"))
        click("track_status_mangabaka_current")
        click("track_save_mangabaka")
        wait("one PATCH with chapter 4, volume 1 and the token as x-api-key") { asked.contains("patch:reading:4:1:true") }
        assertEquals("exactly one write", 1, asked.count { it.startsWith("patch") })
        assertTrue("never a Bearer header with a personal access token", asked.filter { it.startsWith("library") || it.startsWith("entry") || it.startsWith("patch") }.all { it.endsWith(":true") })
        FirstRun.shot("r75_mb_b_saved")
        log("asked=$asked")
        log("R75MB_RESULT_B PASS")
    }
}
