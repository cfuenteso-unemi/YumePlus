/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvSeriesLoadResponse
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.ecosystem.EcosystemRegistry
import dev.asfakul.yumeiro.sources.novel.NovelBackends
import dev.asfakul.yumeiro.sources.novel.NovelSources
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.security.MessageDigest
import java.util.Collections

/**
 * #109 item 6 on a phone / TV emulator: a MiruTime repository (root `index.yaml` with a language index and a shared
 * library) served by a local test server is added through the real registry, its three plugins are installed, and
 * each one works where it belongs — the novel in Novels (catalog, search, details with chapters, chapter text built
 * with the shared library), the manga in the manga reader's sources (pages), the video in the video sources
 * (Home row, episodes, stream links with headers and subtitles). The plugins are written for this test from the
 * public plugin guide; nothing from MiruTime or any plugin repository is used. Log tag R65_MIRU, RESULT PASS.
 */
@RunWith(AndroidJUnit4::class)
class R65MiruTimeDeviceTest {
    // The fixtures are served on 127.0.0.1, which plugin requests otherwise refuse.
    init { dev.asfakul.yumeiro.network.PublicOnly.allowLoopbackForTests = true }

    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("R65_MIRU", s)
    private lateinit var server: MockWebServer
    private val asked: MutableList<String> = Collections.synchronizedList(ArrayList())
    private val base get() = "http://${server.hostName}:${server.port}"
    private val root get() = "$base/index.yaml"

    private val lib = "local M = {}\nfunction M.para(t) return \"<p>\" .. t .. \"</p>\" end\nreturn M\n"
    private fun sha(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    private val novel get() = """
        id = "yunovel"
        name = "Yu Novel Hall"
        baseUrl = "$base"
        local fmt = require_lib("fmt")
        function getCatalogList(index)
            local items = {}
            for _, a in ipairs(html_select(http_get(baseUrl .. "/n/list?p=" .. index).body, "a.b")) do
                table.insert(items, { title = a.text, url = a.href })
            end
            return { items = items, hasNext = false }
        end
        function getCatalogSearch(index, query) return { items = { { title = "Hit " .. query, url = baseUrl .. "/n/b/1" } }, hasNext = false } end
        function getBookTitle(u) return html_select_first(http_get(u).body, "h1").text end
        function getBookDescription(u) return "Two chapters." end
        function getChapterList(u)
            local out = {}
            for _, a in ipairs(html_select(http_get(u).body, "li a")) do table.insert(out, { title = a.text, url = a.href }) end
            return out
        end
        function getChapterText(html, url)
            local el = html_select_first(html_remove(html, "script", ".ad"), ".text")
            return fmt.para(html_text(el.html))
        end
    """.trimIndent()

    private val manga get() = """
        id = "yumanga"
        name = "Yu Manga Shelf"
        baseUrl = "$base"
        content_type = "manga"
        function getCatalogList(index) return { items = { { title = "Yu Comic", url = baseUrl .. "/m/b/1", cover = baseUrl .. "/m/c.png" } }, hasNext = false } end
        function getCatalogSearch(index, query) return getCatalogList(index) end
        function getBookTitle(u) return "Yu Comic" end
        function getChapterList(u) return { { title = "Chapter 1", url = baseUrl .. "/m/ch/1" } } end
        function getPageList(html, url)
            local out = {}
            for _, i in ipairs(html_select(html, "img")) do table.insert(out, { url = i.src }) end
            return out
        end
    """.trimIndent()

    private val video get() = """
        id = "yuvideo"
        name = "Yu Video Hall"
        baseUrl = "$base"
        content_type = "video"
        function getCatalogList(index) return { items = { { title = "Yu Show", url = baseUrl .. "/v/show" } }, hasNext = false } end
        function getCatalogSearch(index, query) return getCatalogList(index) end
        function getBookTitle(u) return "Yu Show" end
        function getChapterList(u) return { { title = "Episode 1", url = baseUrl .. "/v/ep/1", volume = "Season 1" }, { title = "Episode 2", url = baseUrl .. "/v/ep/2", volume = "Season 1" } } end
        function getVideoList(u)
            local d = json_parse(http_get(u).body)
            return { { url = d.hls, quality = "720p", mime = "hls", headers = { Referer = baseUrl .. "/" }, subtitles = { { url = d.sub, label = "English", lang = "en" } } },
                     { url = "https://embed.example/x", mime = "embed" } }
        end
    """.trimIndent()

    private fun ok(body: String, type: String = "text/html; charset=utf-8") = MockResponse.Builder().code(200).setHeader("Content-Type", type).body(body).build()

    @Before fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val p = request.url.encodedPath
                asked += p
                return when (p) {
                    "/index.yaml" -> ok(
                        "languages:\n  en:\n    name: \"English\"\n    url: \"en/index.yaml\"\n" +
                            "libraries:\n  - id: \"fmt\"\n    url: \"libs/fmt.lua\"\n    sha256: \"${sha(lib)}\"\n",
                        "text/yaml",
                    )
                    "/en/index.yaml" -> ok(
                        "language: \"en\"\nname: \"English\"\nsources:\n" +
                            "  - id: \"yunovel\"\n    name: \"Yu Novel Hall\"\n    version: \"1.0.0\"\n    url: \"yunovel.lua\"\n    language: \"en\"\n    requires: [\"fmt\"]\n" +
                            "  - id: \"yumanga\"\n    name: \"Yu Manga Shelf\"\n    version: \"1.0.0\"\n    url: \"yumanga.lua\"\n    language: \"en\"\n    content_type: \"manga\"\n" +
                            "  - id: \"yuvideo\"\n    name: \"Yu Video Hall\"\n    version: \"1.0.0\"\n    url: \"yuvideo.lua\"\n    language: \"en\"\n    content_type: \"video\"\n",
                        "text/yaml",
                    )
                    "/en/yunovel.lua" -> ok(novel, "text/plain")
                    "/en/yumanga.lua" -> ok(manga, "text/plain")
                    "/en/yuvideo.lua" -> ok(video, "text/plain")
                    "/libs/fmt.lua" -> ok(lib, "text/plain")
                    "/n/list" -> ok("<a class=b href='$base/n/b/1'>Book One</a><a class=b href='$base/n/b/2'>Book Two</a>")
                    "/n/b/1" -> ok("<h1>Book One</h1><ul><li><a href='$base/n/ch/1'>Chapter 1</a></li><li><a href='$base/n/ch/2'>Chapter 2</a></li></ul>")
                    "/n/ch/1" -> ok("<div class=text><p>First line.</p><div class=ad>BUY</div><script>evil()</script></div>")
                    "/m/ch/1" -> ok("<div><img src='$base/m/p1.png'><img src='$base/m/p2.png'></div>")
                    "/v/ep/1" -> ok("{\"hls\":\"$base/v/one/master.m3u8\",\"sub\":\"$base/v/one/en.vtt\"}", "application/json")
                    else -> MockResponse.Builder().code(404).body("not here").build()
                }
            }
        }
        server.start()
    }

    @After fun tearDown() {
        runCatching {
            EcosystemRegistry.state.value.installed.filter { it.repoUrl == root }.forEach { EcosystemRegistry.uninstall(ctx, it.key) }
            EcosystemRegistry.removeRepo(ctx, root)
        }
        runCatching { server.close() }
    }

    @Test fun repositoryInstallsNovelMangaAndVideoPlugins() = runBlocking<Unit> {
        // 1. The root index is recognised, its language index read and the library list kept with each plugin.
        val parsed = EcosystemRegistry.addRepo(ctx, root).getOrThrow()
        assertEquals(SourceHub.Ecosystem.MIRUTIME, parsed.ecosystem)
        assertEquals(listOf("yunovel", "yumanga", "yuvideo"), parsed.plugins.map { it.id })
        val repo = EcosystemRegistry.state.value.repos.first { it.url == root }
        for (e in parsed.plugins) EcosystemRegistry.install(ctx, repo, e).getOrThrow()
        log("R_installed ${EcosystemRegistry.state.value.installed.filter { it.repoUrl == root }.map { it.id }}")
        assertTrue("the shared library was downloaded with the novel plugin", "/libs/fmt.lua" in asked)

        // 2. Novel: in Novels, as a MiruTime source.
        val np = NovelSources.state.value.installed.firstOrNull { it.name == "Yu Novel Hall" }
        assertNotNull("the novel plugin is listed in Novels: ${NovelSources.state.value.installed.map { it.name }}", np)
        assertEquals(NovelBackends.MIRUTIME, np!!.format)
        val nb = NovelSources.backend(ctx, np)!!
        assertEquals(listOf("Book One", "Book Two"), nb.popular(1, false).map { it.name })
        assertEquals("Hit dragon", nb.search("dragon", 1).single().name)
        val d = nb.details("$base/n/b/1")
        assertEquals("Book One", d.name)
        assertEquals(2, d.chapters.size)
        val html = nb.chapterHtml(d.chapters.first().path)
        assertTrue("chapter text through the shared library, ads and scripts gone: $html", "<p>First line.</p>" in html && "BUY" !in html && "evil" !in html)
        log("R_novel PASS")

        // 3. Manga: in the manga reader's sources, pages in order.
        val mp = SourceHub.mangaProviders().firstOrNull { it.name == "Yu Manga Shelf" }
        assertNotNull("the manga plugin is a manga source: ${SourceHub.mangaProviders().map { it.name }}", mp)
        val item = mp!!.popular(1).items.single()
        val ch = mp.chapters(item.url).single()
        assertEquals(listOf("$base/m/p1.png", "$base/m/p2.png"), mp.pages(ch.url).map { it.imageUrl })
        log("R_manga PASS")

        // 4. Video: a video source with a Home row, two episodes and an HLS link with its Referer and subtitle.
        val vp = SourceHub.providers().firstOrNull { it.name.startsWith("Yu Video Hall") }
        assertNotNull("the video plugin is a video source: ${SourceHub.providers().map { it.name }}", vp)
        val row = vp!!.getMainPage(1, MainPageRequest(vp.mainPage.first().name, vp.mainPage.first().data, false))
        assertEquals("Yu Show", row!!.items.first().list.single().name)
        val show = vp.load("$base/v/show") as TvSeriesLoadResponse
        assertEquals(2, show.episodes.size)
        val links = ArrayList<ExtractorLink>()
        val subs = ArrayList<SubtitleFile>()
        assertTrue(vp.loadLinks(show.episodes.first().data, false, { subs += it }, { links += it }))
        assertEquals("the embed page is left out", 1, links.size)
        assertEquals("$base/v/one/master.m3u8", links[0].url)
        assertEquals(ExtractorLinkType.M3U8, links[0].type)
        assertEquals("$base/", links[0].referer)
        assertEquals("English", subs.single().lang)
        log("R_video PASS")
        log("RESULT PASS")
    }

    /** #109 item 6: "install .lua files directly from the device's storage" — the file is kept and installed at once. */
    @Test fun luaFileFromStorageInstallsAndWorks() = runBlocking<Unit> {
        val code = manga.replace("yumanga", "yufile").replace("Yu Manga Shelf", "Yu File Comics")
        val f = java.io.File(ctx.cacheDir, "Yu File Comics.lua").apply { writeText(code) }
        val outcome = dev.asfakul.yumeiro.sources.UniversalAdd.addFile(ctx, android.net.Uri.fromFile(f), f.name).getOrThrow()
        log("R_file ${outcome.message}")
        assertEquals(dev.asfakul.yumeiro.sources.UniversalAdd.Kind.MIRUTIME_REPO, outcome.kind)
        val local = EcosystemRegistry.state.value.repos.single { it.url.startsWith(EcosystemRegistry.LOCAL_SCHEME) && "Yu_File_Comics" in it.url }
        try {
            val mp = SourceHub.mangaProviders().firstOrNull { it.name == "Yu File Comics" }
            assertNotNull("the picked file is a manga source: ${SourceHub.mangaProviders().map { it.name }}", mp)
            val ch = mp!!.chapters(mp.popular(1).items.single().url).single()
            assertEquals(listOf("$base/m/p1.png", "$base/m/p2.png"), mp.pages(ch.url).map { it.imageUrl })
            log("RESULT_FILE PASS")
        } finally {
            EcosystemRegistry.state.value.installed.filter { it.repoUrl == local.url }.forEach { EcosystemRegistry.uninstall(ctx, it.key) }
            EcosystemRegistry.removeRepo(ctx, local.url)
        }
    }
}
