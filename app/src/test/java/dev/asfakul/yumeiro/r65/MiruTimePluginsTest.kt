/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r65

import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.UniversalAdd
import dev.asfakul.yumeiro.sources.ecosystem.MiniYaml
import dev.asfakul.yumeiro.sources.ecosystem.MiruCall
import dev.asfakul.yumeiro.sources.ecosystem.MiruHost
import dev.asfakul.yumeiro.sources.ecosystem.MiruIndexParser
import dev.asfakul.yumeiro.sources.ecosystem.MiruLua
import dev.asfakul.yumeiro.sources.ecosystem.MiruMap
import dev.asfakul.yumeiro.sources.ecosystem.MiruTimeAdapter
import dev.asfakul.yumeiro.sources.ecosystem.RepoFormats
import dev.asfakul.yumeiro.sources.ecosystem.SoraAdapter
import dev.asfakul.yumeiro.sources.ecosystem.book
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.luaj.vm2.LuaError
import org.luaj.vm2.LuaValue

/**
 * #109 item 6: MiruTime Lua plugins. The index and the plugin below are written for this test from the public
 * plugin guide (function names and answer shapes only); a local web server stands in for the site.
 */
class MiruTimePluginsTest {
    private lateinit var server: MockWebServer
    private val base get() = server.url("/").toString().trimEnd('/')

    @Before fun up() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.url.encodedPath) {
                "/list" -> ok("<div class=c><a href='/b/1'>Book One</a><img src='/c1.jpg'></div><div class=c><a href='/b/2'>Book Two</a></div>")
                "/b/1" -> ok("<h1>Book One</h1><p class=d>A story.</p><span class=g>Action</span><span class=g>Drama</span><ul><li><a href='/ch/1'>Chapter 1</a></li><li><a href='/ch/2'>Chapter 2</a></li></ul>")
                "/ch/1" -> ok("<div class=text><p>Hello</p><p>World</p><script>x()</script></div>")
                "/ep/1" -> ok("{\"stream\":\"https://cdn.example/v/master\",\"sub\":\"https://cdn.example/en.vtt\"}")
                "/ua" -> ok(request.headers["User-Agent"].orEmpty() + "|" + request.headers["Referer"].orEmpty())
                else -> MockResponse.Builder().code(404).build()
            }
        }
        server.start()
    }

    @After fun down() = server.close()

    private fun ok(body: String) = MockResponse.Builder().code(200).body(body).build()

    private val plugin get() = """
        id = "testsrc"
        name = "Test Source"
        version = "1.0.0"
        baseUrl = "$base"
        language = "en"
        content_type = "novel"
        referer = "$base/"
        local function abs(h) return url_resolve(baseUrl .. "/", h) end
        function getCatalogList(index)
            local r = http_get(baseUrl .. "/list?page=" .. (index + 1))
            if not r.success then return { items = {}, hasNext = false } end
            local items = {}
            for _, c in ipairs(html_select(r.body, ".c")) do
                local a = html_select_first(c.html, "a")
                table.insert(items, { title = string_clean(a.text), url = abs(a.href), cover = html_attr(c.html, "img", "src") ~= "" and abs(html_attr(c.html, "img", "src")) or nil })
            end
            return { items = items, hasNext = index < 1 }
        end
        function getCatalogSearch(index, query) return { items = { { title = "Found " .. query, url = baseUrl .. "/b/1" } }, hasNext = false } end
        function getBookTitle(u) local e = html_select_first(http_get(u).body, "h1"); return e and e.text end
        function getBookDescription(u) local e = html_select_first(http_get(u).body, ".d"); return e and e.text end
        function getBookGenres(u) local out = {}; for _, g in ipairs(html_select(http_get(u).body, ".g")) do table.insert(out, g.text) end; return out end
        function getChapterList(u)
            local out = {}
            for _, a in ipairs(html_select(http_get(u).body, "li a")) do table.insert(out, { title = a.text, url = abs(a.href), volume = "Season 1" }) end
            return out
        end
        function getChapterText(html, url)
            local cleaned = html_remove(html, "script")
            local el = html_select_first(cleaned, ".text")
            return html_text(el.html)
        end
        function getVideoList(u)
            local d = json_parse(http_get(u).body)
            return { { url = d.stream, quality = "1080p", mime = "hls", headers = { Referer = u }, subtitles = { { url = d.sub, label = "English", lang = "en" } } },
                     { url = "https://x.example/embed", mime = "embed" } }
        end
    """.trimIndent()

    private fun call(code: String = plugin, budget: Long = 10_000, libs: (String) -> String? = { null }): MiruCall {
        val g = MiruLua.sandbox(System.currentTimeMillis() + budget)
        val host = MiruHost(null, OkHttpClient(), "testsrc", base, libs)
        host.install(g)
        g.load(code, "=testsrc").call()
        return MiruCall(g, host)
    }

    @Test fun a_sandboxHasNoFilesProcessesOrJava() {
        val c = call()
        for (name in listOf("io", "luajava", "require", "dofile", "loadfile", "package", "debug")) assertTrue("$name must be gone", c.g.get(name).isnil())
        assertTrue("os.execute must be gone", c.g.get("os").get("execute").isnil())
        assertTrue("os.getenv must be gone", c.g.get("os").get("getenv").isnil())
        assertTrue("os.time stays", c.g.get("os").get("time").isfunction())
    }

    @Test fun b_runawayPluginIsStopped() {
        val started = System.currentTimeMillis()
        try {
            call("function spin() while true do end end", budget = 300).call("spin")
            fail("an endless loop must be stopped")
        } catch (e: LuaError) {
            assertTrue(e.message!!, "too long" in e.message!!)
        }
        assertTrue("stopped near its budget", System.currentTimeMillis() - started < 5_000)
    }

    @Test fun c_catalogSearchAndDetails() {
        val c = call()
        val (items, next) = MiruMap.catalog(c.call("getCatalogList", LuaValue.valueOf(0)))
        assertEquals(listOf("Book One", "Book Two"), items.map { it.title })
        assertEquals("$base/b/1", items[0].url)
        assertEquals("$base/c1.jpg", items[0].cover)
        assertTrue(next)
        assertEquals("Found cats", MiruMap.catalog(c.call("getCatalogSearch", LuaValue.valueOf(0), LuaValue.valueOf("cats"))).first.single().title)
        val b = c.book("$base/b/1", allPages = true)
        assertEquals("Book One", b.title)
        assertEquals("A story.", b.description)
        assertEquals(listOf("Action", "Drama"), b.genres)
        assertEquals(listOf("$base/ch/1", "$base/ch/2"), b.chapters.map { it.url })
        assertEquals(1, MiruMap.season(b.chapters[0].volume))
    }

    @Test fun d_chapterTextKeepsParagraphsAndDropsScripts() {
        val c = call()
        val text = c.text("getChapterText", LuaValue.valueOf(c.page("$base/ch/1")), LuaValue.valueOf("$base/ch/1"))
        assertEquals("Hello\n\nWorld", text) // guide: <p> = paragraph + blank line
    }

    @Test fun e_videoVariantsHeadersSubtitles() {
        val v = MiruMap.videos(call().call("getVideoList", LuaValue.valueOf("$base/ep/1")))
        assertEquals("the embed page is left out", 1, v.size)
        assertEquals("https://cdn.example/v/master", v[0].url)
        assertEquals("hls", MiruMap.streamKind(v[0].mime, v[0].url))
        assertEquals("$base/ep/1", v[0].headers["Referer"])
        assertEquals("English", v[0].subs.single().label)
    }

    @Test fun f_defaultHeadersAndHelpers() {
        val c = call("function ua() return http_get('$base/ua').body end\n" +
            "function enc() return base64_encode('hi') .. '|' .. md5('a') .. '|' .. sha256('') .. '|' .. url_encode('a b') end\n" +
            "function js() return json_stringify({a = 1, b = {1, 2}}) end\n" +
            "function rx() return regex_replace('a1b22', '\\\\d+', '#') end")
        val (ua, ref) = c.text("ua")!!.split('|')
        assertTrue(ua, ua.startsWith("Mozilla/5.0"))
        assertEquals("$base/", ref)
        assertEquals("aGk=|0cc175b9c0f1b6a831c399e269772661|e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855|a%20b", c.text("enc"))
        assertEquals("{\"a\":1,\"b\":[1,2]}", c.text("js"))
        assertEquals("a#b#", c.text("rx"))
    }

    @Test fun g_sharedLibrariesLoadOnceAndBadIdsAreRefused() {
        val libs = mapOf("greet" to "local M = {}\nfunction M.hi(n) return 'hi ' .. n end\nreturn M")
        val c = call("function go() return require_lib('greet').hi('x') end\nfunction bad() return require_lib('../etc') end", libs = { libs[it] })
        assertEquals("hi x", c.text("go"))
        try { c.call("bad"); fail("a path id must be refused") } catch (e: LuaError) { assertTrue(e.message!!, "invalid id" in e.message!!) }
    }

    @Test fun h_indexYamlRootAndLanguage() {
        val root = """
            languages:
              en:
                name: "English"
                url: "https://repo.example/en/index.yaml"
            libraries:
              - id: "greet"
                url: "https://repo.example/libs/greet.lua"
                sha256: "ABCDEF"
        """.trimIndent()
        val lang = """
            language: "en"
            name: "English"   # comment
            sources:
              - id: "testsrc"
                name: "Test Source"
                version: "1.2.0"
                url: "https://repo.example/en/testsrc.lua"
                icon: "https://repo.example/icons/t.png"
                language: "en"
                content_type: "manga"
                requires: ["greet", "fetch"]
              - id: "novel1"
                name: "Novel One"
                url: "novel1.lua"
        """.trimIndent()
        val r = RepoFormats.parse(root, "https://repo.example/index.yaml")!!
        assertEquals(SourceHub.Ecosystem.MIRUTIME, r.ecosystem)
        assertEquals(listOf("https://repo.example/en/index.yaml"), r.children)
        val libs = MiruIndexParser.libraries(MiniYaml.parse(root)!!, "https://repo.example/index.yaml")
        assertEquals("abcdef", (libs["greet"] as JsonObject)["sha256"]!!.jsonPrimitive.content)
        val l = RepoFormats.parse(lang, "https://repo.example/en/index.yaml")!!
        assertEquals(listOf("testsrc", "novel1"), l.plugins.map { it.id })
        assertEquals("https://repo.example/en/novel1.lua", l.plugins[1].files[MiruIndexParser.FILE])
        assertEquals(listOf("manga"), l.plugins[0].types)
        assertEquals(listOf("novel"), l.plugins[1].types)
        assertEquals(2, (l.plugins[0].meta!!["requires"] as JsonArray).size)
        assertEquals(SoraAdapter.Kind.MANGA, MiruTimeAdapter.kindOf("manga"))
        assertEquals(SoraAdapter.Kind.NOVEL, MiruTimeAdapter.kindOf(null))
    }

    @Test fun i_singleLuaLinkAndUniversalAdd() {
        val one = RepoFormats.parse(plugin, "https://repo.example/en/testsrc.lua")
        assertNotNull(one)
        assertEquals("testsrc", one!!.plugins.single().id)
        // A .lua picked from storage keeps its local link as the file to read (it used to be joined onto itself).
        val local = dev.asfakul.yumeiro.sources.ecosystem.EcosystemRegistry.LOCAL_SCHEME + "Yu_File.lua"
        assertEquals(local, MiruIndexParser.single(plugin, local)!!.plugins.single().files[MiruIndexParser.FILE])
        assertEquals(setOf("x", "y"), MiruIndexParser.requiredLibs("require_lib(\"x\") require_lib('y') require_lib(z)"))
        assertEquals(UniversalAdd.Kind.MIRUTIME_REPO, UniversalAdd.sniff("https://repo.example/index.yaml", "languages:\n  en:\n    url: \"x\"".toByteArray()))
        assertEquals(UniversalAdd.Kind.MIRUTIME_REPO, UniversalAdd.sniff("https://repo.example/a.lua", plugin.toByteArray()))
    }

    @Test fun j_mangaPagesFromListOrLegacyHtml() {
        val c = call("function a() return { 'https://img.example/1.jpg', { url = '/2.jpg' } } end\nfunction b() return \"<p><img src='/3.jpg'><img data-src='https://img.example/4.jpg'></p>\" end")
        assertEquals(listOf("https://img.example/1.jpg", "https://site.example/2.jpg"), MiruMap.images(c.call("a"), "https://site.example/ch/1"))
        assertEquals(listOf("https://site.example/3.jpg", "https://img.example/4.jpg"), MiruMap.images(c.call("b"), "https://site.example/ch/1"))
    }
}
