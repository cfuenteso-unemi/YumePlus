/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.OnlineSettings
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.manga.MangaChapter
import dev.asfakul.yumeiro.sources.manga.MangaDetails
import dev.asfakul.yumeiro.sources.manga.MangaImage
import dev.asfakul.yumeiro.sources.manga.MangaItem
import dev.asfakul.yumeiro.sources.manga.MangaLibrary
import dev.asfakul.yumeiro.sources.manga.MangaListPage
import dev.asfakul.yumeiro.sources.manga.MangaPageRef
import dev.asfakul.yumeiro.sources.manga.MangaProvider
import dev.asfakul.yumeiro.tracking.TitleTrack
import dev.asfakul.yumeiro.tracking.TrackerLists
import dev.asfakul.yumeiro.tracking.mal.MalTrack
import dev.asfakul.yumeiro.ui.screens.manga.MangaDetailScreen
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r53 item 18 (owner: tracker two-way sync). Yumeiro already sends progress to trackers; this checks the other way:
 * the title is at chapter 3 on the user's AniList list (a local server answering AniList's real GraphQL shape, test
 * token removed after), and opening the title page here marks chapters 1–3 read and leaves 4–5 alone, keeping a
 * chapter already read here. Log tag YuR53i18; R53I18_RESULT PASS.
 */
@RunWith(AndroidJUnit4::class)
class R53Item18DeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val rule = createComposeRule()
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val server = MockWebServer()
    private val keys = listOf("anilist_token", "anilist_user")
    private val saved = HashMap<String, String?>()
    private val pid = "yu_test_r53i18"
    private val url = "/yu18/1"
    private val title = "YuPull Dungeon Meshi Test"
    private val asked = java.util.Collections.synchronizedList(ArrayList<String>())

    private fun log(s: String) = Log.i("YuR53i18", s)
    private fun hasLabel(t: String) = runCatching { rule.onAllNodes(hasText(t, substring = true), true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)

    private val provider = object : MangaProvider {
        override val id = pid
        override val name = "YuPull source"
        override val lang = "en"
        override val ecosystem = "test"
        override val nsfw = false
        override val supportsLatest = false
        override val baseUrl: String? = null
        override suspend fun popular(page: Int) = MangaListPage(emptyList(), false)
        override suspend fun latest(page: Int) = MangaListPage(emptyList(), false)
        override suspend fun search(query: String, page: Int) = MangaListPage(emptyList(), false)
        override suspend fun details(url: String) = MangaDetails(id, url, title, null, author = "YuPull Author")
        override suspend fun chapters(url: String) = (5 downTo 1).map { MangaChapter("$url/$it", "Chapter $it", it.toFloat()) }
        override suspend fun pages(chapterUrl: String) = emptyList<MangaPageRef>()
        override suspend fun image(page: MangaPageRef) = MangaImage(ByteArray(0), null)
    }

    private val list = """{"data":{"MediaListCollection":{"lists":[{"entries":[{"status":"CURRENT","progress":3,"media":{"id":918,"episodes":null,
        "chapters":5,"seasonYear":2014,"title":{"userPreferred":"$title"},"coverImage":{"large":null}}}]}]}}}"""

    @Before fun setUp() {
        keys.forEach { saved[it] = OnlineSettings.secret(it) }
        OnlineSettings.setSecret(ctx, "anilist_token", "r53-i18-anilist")
        OnlineSettings.setSecret(ctx, "anilist_user", "yur53i18")
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val body = request.body?.utf8().orEmpty()
                if (request.url.encodedPath != "/anilist") return MockResponse.Builder().code(404).body("{}").build()
                val answer = if (body.contains("MediaListCollection")) { asked += "list"; list } else { asked += "other"; """{"data":{}}""" }
                return MockResponse.Builder().code(200).addHeader("Content-Type", "application/json").body(answer).build()
            }
        }
        server.start()
        TrackerLists.hosts = TrackerLists.Hosts(anilist = "http://${server.hostName}:${server.port}/anilist")
        TrackerLists.forget()
        SourceHub.publishManga("yu_test_r53i18_bridge", listOf(provider))
        ctx.getSharedPreferences("title_track_v1", 0).edit().clear().commit()
        TitleTrack.ensureLoaded(ctx)
        TitleTrack.link(ctx, MalTrack.mangaKey(pid, url), TrackerLists.Service.ANILIST, TitleTrack.Link("918", title))
        MangaLibrary.load(ctx)
        val item = MangaItem(pid, url, title, null)
        MangaLibrary.markRead(ctx, item, (1..5).map { "$url/$it" }, false)
        MangaLibrary.markRead(ctx, item, listOf("$url/2"), true)
    }

    @After fun tearDown() {
        keys.forEach { OnlineSettings.setSecret(ctx, it, saved[it]) }
        TrackerLists.hosts = TrackerLists.Hosts(); TrackerLists.forget()
        runCatching { SourceHub.remove("yu_test_r53i18_bridge") }
        TitleTrack.unlink(ctx, MalTrack.mangaKey(pid, url), TrackerLists.Service.ANILIST)
        ctx.getSharedPreferences("title_track_v1", 0).edit().clear().commit()
        MangaLibrary.markRead(ctx, MangaItem(pid, url, title, null), (1..5).map { "$url/$it" }, false)
        runCatching { server.close() }
    }

    @Test fun trackerProgressMarksChaptersReadHere() {
        rule.setContent { MTPlayerTheme { Box(Modifier.fillMaxSize()) { MangaDetailScreen(pid, url, title, onBack = {}, onRead = { _, _ -> }) } } }
        rule.waitUntil(30_000) { hasLabel("YuPull Author") }
        fun read() = MangaLibrary.get(pid, url)?.readChapters.orEmpty().toSet()
        val done = runCatching { rule.waitUntil(20_000) { read().containsAll(listOf("$url/1", "$url/3")) }; true }.getOrDefault(false)
        log("asked=$asked read=${read()}")
        if (!done) FirstRun.shot("r53_i18_fail")
        assertTrue("AniList progress 3 marks chapters 1–3 read here (asked=$asked, read=${read()})", done)
        rule.waitForIdle()
        assertEquals("only chapters 1–3, and the one read here stays", setOf("$url/1", "$url/2", "$url/3"), read())
        FirstRun.shot("r53_i18_after")
        log("R53I18_RESULT PASS")
    }
}
