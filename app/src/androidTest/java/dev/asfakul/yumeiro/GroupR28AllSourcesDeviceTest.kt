/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.OnlineSettings
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.ecosystem.EcosystemRegistry
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * R28 item 39: a source installed from Sources › Script sources (here a Zangetsu provider repository served
 * locally, installed through the same EcosystemRegistry.install the screen uses) is a Yumix source: it is in
 * the feed's source list and in Yumix › "Show videos from", under its ecosystem chip, and it can be picked.
 * Log tag YuR28All.
 */
@RunWith(AndroidJUnit4::class)
class GroupR28AllSourcesDeviceTest {
    // Fixtures are served from MockWebServer on 127.0.0.1, which plugin / script requests otherwise refuse.
    init { dev.asfakul.yumeiro.network.PublicOnly.allowLoopbackForTests = true }

    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()
    private val ctx: Context = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private lateinit var server: MockWebServer
    private lateinit var url: String
    private lateinit var nuvioUrl: String
    private lateinit var soraUrl: String
    private lateinit var legadoUrl: String
    private lateinit var base: String
    private fun log(m: String) = Log.i("YuR28All", m)
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()
    private fun wait(what: String, ms: Long = 30_000, ok: () -> Boolean) {
        val done = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
        if (!done) FirstRun.shot("gr28all_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · ${FirstRun.onScreen(rule)}", done)
    }

    private val fixture = """
        function getInfo() { return { id: __SOURCE_ID, name: 'Yu All Fixture' }; }
        function getHome(opts) { return Promise.resolve([{ title: 'Fresh', items: [{ id: 'a', title: 'All Sources Show', url: 'show-a', type: 'anime' }] }]); }
        function search(query, page, opts) { return page > 1 ? [] : [{ id: 'a', title: 'All Sources Show', url: 'show-a', type: 'anime' }]; }
        function getDetail(url, opts) { return { id: 'a', title: 'All Sources Show', url: url, type: 'anime', episodes: [{ id: 'e1', number: 1, title: 'One', url: 'zz://1' }] }; }
        function getVideoSources(u) { return [{ url: 'https://cdn.example/1.mp4', quality: '720p', container: 'mp4' }]; }
    """.trimIndent()

    // Sora modules (SoraDev's documented functions). The sandbox only reaches public hosts, so the answers are static.
    private val soraVideo = """
        export async function searchResults(keyword) { return JSON.stringify([{ title: 'Sora Fixture Show', image: 'https://img.example/s.jpg', href: 'https://sora.example/show' }]); }
        export async function extractDetails(url) { return JSON.stringify([{ description: 'A fixture', aliases: 'SFS', airdate: '2024' }]); }
        export async function extractEpisodes(url) { return JSON.stringify([{ href: 'https://sora.example/ep2', number: 2 }, { href: 'https://sora.example/ep1', number: 1 }]); }
        export async function extractStreamUrl(url) { return JSON.stringify({ streams: [{ title: 'HD', streamUrl: 'https://cdn.example/sora.m3u8', headers: { Referer: 'https://sora.example/' } }], subtitles: 'https://cdn.example/en.vtt' }); }
    """.trimIndent()
    private val soraManga = """
        async function searchResults(keyword, page) { return JSON.stringify([{ title: 'Sora Fixture Manga', image: 'https://img.example/m.jpg', id: 'm1' }]); }
        async function extractDetails(id) { return JSON.stringify({ description: 'Manga fixture', tags: ['Action'] }); }
        async function extractChapters(id) { return JSON.stringify({ en: [['1', [{ id: 'c1', title: 'Start', chapter: 1 }]], ['2', [{ id: 'c2', chapter: 2 }]]] }); }
        async function extractImages(id) { return JSON.stringify(['https://img.example/p1.jpg', 'https://img.example/p2.jpg']); }
    """.trimIndent()
    private val soraNovel = """
        async function searchResults(keyword) { return JSON.stringify([{ title: 'Sora Fixture Novel', image: 'https://img.example/n.jpg', href: 'https://novel.example/n1' }]); }
        async function extractDetails(url) { return JSON.stringify([{ description: 'Novel fixture', author: 'Ann' }]); }
        async function extractChapters(url) { return JSON.stringify([{ title: 'Chapter 1', href: 'https://novel.example/n1/1', number: 1 }]); }
        async function extractText(url) { return '<p>Sora novel text</p>'; }
    """.trimIndent()

    private fun legado(base: String) = """[{"bookSourceName":"Yu Legado Fixture","bookSourceUrl":"$base/legado","bookSourceGroup":"English","bookSourceType":0,
        "searchUrl":"/legado/search?q={{key}}","exploreUrl":"Hot::/legado/hot",
        "ruleSearch":{"bookList":"class.book","name":"tag.h3@text","author":"class.author@text","bookUrl":"tag.a@href","coverUrl":"tag.img@src"},
        "ruleExplore":{"bookList":"class.book","name":"tag.h3@text","bookUrl":"tag.a@href"},
        "ruleBookInfo":{"intro":"id.intro@text"},
        "ruleToc":{"chapterList":"id.list@tag.li","chapterName":"tag.a@text","chapterUrl":"tag.a@href"},
        "ruleContent":{"content":"id.content@html","replaceRegex":"##Ad line"}},
        {"bookSourceName":"Needs JS","bookSourceUrl":"$base/js","searchUrl":"/s","ruleSearch":{"bookList":"class.b"},"ruleContent":{"content":"<js>result</js>"}}]"""

    private val books = "<html><body><div class='book'><h3>Legado Fixture Book</h3><span class='author'>Ann</span><a href='/legado/book/1'>open</a><img src='/legado/c.jpg'></div></body></html>"
    private val book = "<html><body><p id='intro'>A book served by the test</p><ul id='list'><li><a href='/legado/ch/1'>First chapter</a></li><li><a href='/legado/ch/2'>Second chapter</a></li></ul></body></html>"
    private val chapter = "<html><body><div id='content'><p>Legado chapter text</p><p>Ad line</p></div></body></html>"

    private fun ok(body: String, type: String = "text/html; charset=utf-8") = MockResponse.Builder().code(200).setHeader("Content-Type", type).body(body).build()

    @Before fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.url.encodedPath) {
                "/all/index.json" -> MockResponse.Builder().code(200).setHeader("Content-Type", "application/json").body(
                    """{"name":"All Sources Repo","description":"test","sources":[
                        {"id":"yuall","name":"Yu All Fixture","version":"1.0.0","type":"anime","lang":"en","file":"providers/yuall.js"}]}""").build()
                "/all/providers/yuall.js" -> MockResponse.Builder().code(200).body(fixture).build()
                "/nuvio/manifest.json" -> MockResponse.Builder().code(200).setHeader("Content-Type", "application/json").body(
                    """{"name":"Yu Nuvio Repo","version":"1.0.0","scrapers":[
                        {"id":"yunuvio","name":"Yu Nuvio Fixture","version":"1.0.0","filename":"yunuvio.js","supportedTypes":["movie","tv"],"enabled":true}]}""").build()
                "/nuvio/yunuvio.js" -> MockResponse.Builder().code(200).body(
                    "module.exports = { getStreams: async function (id, t) { return [{ name: 'Yu Nuvio', url: 'https://cdn.example/' + id + '.mp4' }]; } };").build()
                "/sora/modules.json" -> ok("""{"name":"Yu Sora Modules","modules":[
                    {"sourceName":"Yu Sora Video","iconUrl":"","version":"1.0.0","language":"English","baseUrl":"https://sora.example/","searchBaseUrl":"https://sora.example/s?q=%s","scriptUrl":"video.js","asyncJS":true,"type":"anime"},
                    {"sourceName":"Yu Sora Manga","version":"1.0.0","language":"English","baseUrl":"https://sora.example/","scriptUrl":"manga.js","asyncJS":true,"type":"manga"},
                    {"sourceName":"Yu Sora Novel","version":"1.0.0","language":"English","baseUrl":"https://novel.example/","scriptUrl":"novel.js","asyncJS":true,"type":"novel"}]}""", "application/json")
                "/sora/video.js" -> ok(soraVideo, "application/javascript")
                "/sora/manga.js" -> ok(soraManga, "application/javascript")
                "/sora/novel.js" -> ok(soraNovel, "application/javascript")
                "/legado/sources.json" -> ok(legado(base), "application/json")
                "/legado/search", "/legado/hot" -> ok(books)
                "/legado/book/1" -> ok(book)
                "/legado/ch/1", "/legado/ch/2" -> ok(chapter)
                else -> MockResponse.Builder().code(404).body("not here").build()
            }
        }
        server.start()
        url = "http://${server.hostName}:${server.port}/all/index.json"
        nuvioUrl = "http://${server.hostName}:${server.port}/nuvio/manifest.json"
        base = "http://${server.hostName}:${server.port}"
        soraUrl = "$base/sora/modules.json"
        legadoUrl = "$base/legado/sources.json"
        FirstRun.dismissPrompts(rule)
    }

    @After fun tearDown() {
        runCatching { runBlocking {
            dev.asfakul.yumeiro.sources.novel.NovelSources.state.value.installed.filter { it.url == legadoUrl }.forEach { dev.asfakul.yumeiro.sources.novel.NovelSources.uninstall(ctx, it.id) }
            dev.asfakul.yumeiro.sources.novel.NovelSources.removeRepo(ctx, legadoUrl)
        } }
        for (u in listOf(url, nuvioUrl, soraUrl)) {
            runCatching { EcosystemRegistry.state.value.installed.filter { it.repoUrl == u }.forEach { EcosystemRegistry.uninstall(ctx, it.key) } }
            runCatching { EcosystemRegistry.removeRepo(ctx, u) }
        }
        runCatching { server.close() }
    }

    @Test fun a_scriptSourceIsListedInShowVideosFrom() {
        val name = runBlocking {
            assertTrue("repo added", EcosystemRegistry.addRepo(ctx, url).isSuccess)
            val (repo, entry) = EcosystemRegistry.available(ctx).first { it.first.url == url }
            EcosystemRegistry.install(ctx, repo, entry).getOrThrow().name
        }
        val api = SourceHub.providers().firstOrNull { it.name.startsWith(name) }
        log("installed $name → ${api?.name} eco=${api?.let { SourceHub.ecosystemOf(it) }} problems=${EcosystemRegistry.problems.value}")
        assertTrue("the installed script source runs as a source", api != null)
        wait("the script source in the Yumix source list", 60_000) {
            ExtensionManager.feedProviders(OnlineSettings.adult.value, OnlineSettings.adultPrivate.value).any { it.name == api!!.name }
        }
        pickInSheet(api!!.name, "Zangetsu")
        log("GR28_ALL_RESULT_a PASS ${api.name}")
    }

    /** Opens Yumix › Show videos from, finds [name] (searching the sheet when the list is long), checks its source chip, picks it. */
    private fun pickInSheet(name: String, ecosystem: String) {
        FirstRun.toTabs(rule)
        FirstRun.tapVisible(rule, "nav_tab_yumix"); rule.waitForIdle()
        FirstRun.tapVisible(rule, "quick_card_hues"); rule.waitForIdle()
        wait("Yumix with its filter", 120_000) { has("online_filter") }
        FirstRun.tapVisible(rule, "online_filter")
        wait("the Show videos from sheet") { has("online_filter_sheet") }
        val row = "online_filter_$name"
        if (!has(row) && has("online_filter-search-open")) {
            rule.onAllNodesWithTag("online_filter-search-open", true)[0].performClick(); rule.waitForIdle()
            wait("the sheet's search field") { rule.onAllNodes(androidx.compose.ui.test.hasSetTextAction(), true).fetchSemanticsNodes().isNotEmpty() }
            rule.onAllNodes(androidx.compose.ui.test.hasSetTextAction(), true)[0].performTextInput(name.take(8)); rule.waitForIdle()
        }
        wait("$name in Show videos from") { has(row) }
        assertTrue("$name is filed under $ecosystem: ${SourceHub.providers().firstOrNull { it.name == name }?.let { SourceHub.ecosystemOf(it) }}",
            SourceHub.providers().firstOrNull { it.name == name }?.let { SourceHub.ecosystemOf(it).label } == ecosystem)
        FirstRun.shot("gr28all_sheet_" + name.filter { it.isLetterOrDigit() })
        rule.onAllNodesWithTag(row, true)[0].performClick(); rule.waitForIdle()
        wait("Yumix narrowed to $name") { dev.asfakul.yumeiro.ui.screens.online.YumixPick.selected.value == name }
    }

    /** R28 item 39: a Nuvio scraper (stream-only, no catalog of its own) installed from Script sources is its own entry too. */
    @Test fun b_streamOnlyScraperIsListedInShowVideosFrom() {
        val name = runBlocking {
            assertTrue("nuvio repo added", EcosystemRegistry.addRepo(ctx, nuvioUrl).isSuccess)
            val (repo, entry) = EcosystemRegistry.available(ctx).first { it.first.url == nuvioUrl }
            EcosystemRegistry.install(ctx, repo, entry).getOrThrow().name
        }
        wait("the scraper in the Yumix source list", 60_000) {
            ExtensionManager.feedProviders(OnlineSettings.adult.value, OnlineSettings.adultPrivate.value).any { it.name == name }
        }
        val api = SourceHub.providers().first { it.name == name }
        log("nuvio $name → home=${api.hasMainPage} rows=${api.mainPage.map { it.name }}")
        assertTrue("$name has a page to browse in Yumix", api.hasMainPage && api.mainPage.isNotEmpty())
        pickInSheet(name, "Nuvio")
        log("GR28_ALL_RESULT_b PASS $name")
    }

    private fun installSora(): List<EcosystemRegistry.Installed> = runBlocking {
        assertTrue("sora modules added", EcosystemRegistry.addRepo(ctx, soraUrl).isSuccess)
        val avail = EcosystemRegistry.available(ctx).filter { it.first.url == soraUrl }
        log("sora available ${avail.map { it.second.name }}")
        assertTrue("three Sora modules listed: ${avail.map { it.second.name }}", avail.size == 3)
        avail.map { (r, e) -> EcosystemRegistry.install(ctx, r, e).getOrThrow() }
    }

    /** R28 item 39: a Sora video module is a Yumix source (chip "Sora") that searches, opens and plays through the module. */
    @Test fun c_soraVideoModuleIsASourceAndPlays() {
        installSora()
        wait("the Sora video module in the Yumix source list", 60_000) {
            ExtensionManager.feedProviders(OnlineSettings.adult.value, OnlineSettings.adultPrivate.value).any { it.name.startsWith("Yu Sora Video") }
        }
        val api = SourceHub.providers().first { it.name.startsWith("Yu Sora Video") }
        assertTrue("manga / novel modules are not video sources", SourceHub.providers().none { it.name.startsWith("Yu Sora Manga") || it.name.startsWith("Yu Sora Novel") })
        val links = runBlocking {
            val hit = api.search("Sora Fixture").orEmpty()
            log("sora search ${hit.map { it.name + " " + it.url }}")
            assertTrue("the module's search answer is listed", hit.any { it.name == "Sora Fixture Show" })
            val load = api.load(hit.first { it.name == "Sora Fixture Show" }.url) as com.lagradost.cloudstream3.TvSeriesLoadResponse
            assertTrue("episodes in order: ${load.episodes.map { it.episode }}", load.episodes.map { it.episode } == listOf(1, 2))
            assertTrue("details read: ${load.plot}", load.plot?.contains("A fixture") == true)
            val out = mutableListOf<com.lagradost.cloudstream3.utils.ExtractorLink>(); val subs = mutableListOf<String>()
            api.loadLinks(load.episodes.first().data, false, { subs += it.url }, { out += it })
            log("sora links ${out.map { it.url + " " + it.headers }} subs=$subs")
            assertTrue("the subtitle is passed on", subs.contains("https://cdn.example/en.vtt"))
            out
        }
        assertTrue("the module's stream with its headers", links.any { it.url == "https://cdn.example/sora.m3u8" && it.headers["Referer"] == "https://sora.example/" })
        pickInSheet(api.name, "Sora")
        log("GR28_ALL_RESULT_c PASS ${api.name}")
    }

    /** R28 item 39: Sora manga modules join the Manga reader's sources; novel modules join Novels (managed in Sources). */
    @Test fun d_soraMangaAndNovelModulesJoinTheReaders() {
        installSora()
        wait("the Sora manga module among manga sources", 30_000) { SourceHub.mangaProviders().any { it.name == "Yu Sora Manga" } }
        val m = SourceHub.mangaProviders().first { it.name == "Yu Sora Manga" }
        runBlocking {
            val hit = m.search("x", 1).items
            assertTrue("manga search: ${hit.map { it.title }}", hit.any { it.title == "Sora Fixture Manga" })
            val ch = m.chapters(hit.first().url)
            assertTrue("chapters newest first: ${ch.map { it.name }}", ch.size == 2)
            assertTrue("pages", m.pages(ch.last().url).size == 2)
        }
        val ns = dev.asfakul.yumeiro.sources.novel.NovelSources
        wait("the Sora novel module among novel sources", 30_000) { ns.state.value.installed.any { it.name == "Yu Sora Novel" } }
        val p = ns.state.value.installed.first { it.name == "Yu Sora Novel" }
        assertTrue("owned by Sources: ${p.owner}", p.owner != null)
        runBlocking {
            val hit = ns.search(ctx, p.id, "x")
            assertTrue("novel search: ${hit.map { it.name }}", hit.any { it.name == "Sora Fixture Novel" })
            // The chapter list comes with the details, as the novel page reads it (chapterPage is only for paged lists).
            val ch = ns.details(ctx, p.id, hit.first().path).chapters
            assertTrue("novel chapters: ${ch.map { it.name }}", ch.map { it.name } == listOf("Chapter 1"))
            assertTrue("chapter text", ns.chapterHtml(ctx, p.id, ch.first().path).contains("Sora novel text"))
        }
        log("GR28_ALL_RESULT_d PASS")
    }

    /** R28 item 39: a Legado book source list is added in Novels: the runnable source installs, browses, searches and reads; a JavaScript one is left out. */
    @Test fun e_legadoBookSourceReads() {
        val ns = dev.asfakul.yumeiro.sources.novel.NovelSources
        runBlocking {
            assertTrue("legado list added", ns.addRepo(ctx, legadoUrl).isSuccess)
            val avail = ns.available(ctx).filter { it.url == legadoUrl }
            log("legado available ${avail.map { it.name + " " + it.format }}")
            assertTrue("only the runnable source is offered: ${avail.map { it.name }}", avail.map { it.name } == listOf("Yu Legado Fixture"))
            ns.install(ctx, avail.single()).getOrThrow()
            val id = avail.single().id
            val pop = ns.popular(ctx, id, 1)
            assertTrue("explore page: ${pop.map { it.name }}", pop.any { it.name == "Legado Fixture Book" })
            val hit = ns.search(ctx, id, "fixture")
            assertTrue("search: ${hit.map { it.name }}", hit.any { it.name == "Legado Fixture Book" })
            val d = ns.details(ctx, id, hit.first().path)
            log("legado details ${d.summary} chapters=${d.chapters.map { it.name }}")
            val ch = d.chapters.ifEmpty { ns.chapterPage(ctx, id, hit.first().path, 1) }
            assertTrue("chapters: ${ch.map { it.name }}", ch.map { it.name } == listOf("First chapter", "Second chapter"))
            val html = ns.chapterHtml(ctx, id, ch.first().path)
            assertTrue("chapter text without the ad line: $html", html.contains("Legado chapter text") && !html.contains("Ad line"))
        }
        log("GR28_ALL_RESULT_e PASS")
    }
}
