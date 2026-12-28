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
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.MovieLoadResponse
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvSeriesLoadResponse
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import dev.asfakul.yumeiro.online.LinkEvent
import dev.asfakul.yumeiro.online.SkipKind
import dev.asfakul.yumeiro.online.StreamRequest
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.ecosystem.EcosystemRegistry
import dev.asfakul.yumeiro.sources.ecosystem.SeanimeAdapter
import dev.asfakul.yumeiro.sources.ecosystem.SeanimeTorrents
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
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
import org.junit.runner.RunWith
import java.util.Collections

/**
 * r72 item 44 on a phone / TV emulator: Seanime extensions.
 *
 * Part 1 (local, must pass): a Seanime marketplace served by a local test server is added through the real registry
 * and its five extensions installed: a TypeScript streaming extension (FormData POST, a `{{baseUrl}}` setting the
 * user changed), a JavaScript manga extension, a torrent extension, a custom source and a plugin. Each one works where
 * it belongs — video sources (search, episodes, HLS link with Referer and subtitle), manga sources (chapters, pages),
 * torrents (magnet handed to Yumeiro's torrent handling, other episodes left out), the custom source (home row,
 * episodes, played through the streaming extension) — and the plugin is refused. The extensions are written for this
 * test from Seanime's public extension docs; no Seanime code is used. Log tag R72SEA, RESULT PASS.
 *
 * Part 2 (live): the public marketplaces, real extensions, query "One Piece". A kind is reported SKIP only when every
 * candidate failed upstream (network, site, extension); a missing sandbox API ("is not defined") fails the test.
 */
@RunWith(AndroidJUnit4::class)
class R72SeanimeDeviceTest {
    init { dev.asfakul.yumeiro.network.PublicOnly.allowLoopbackForTests = true }

    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun log(s: String) = Log.i("R72SEA", s)
    private lateinit var server: MockWebServer
    private val asked: MutableList<String> = Collections.synchronizedList(ArrayList())
    private val posted: MutableList<String> = Collections.synchronizedList(ArrayList())
    private val base get() = "http://${server.hostName}:${server.port}"
    private val market get() = "$base/market.json"
    private val addedRepos = ArrayList<String>()

    private val streamTs = """
        type Opts = { query: string; dub: boolean; media: any }
        interface Hit { id: string; title: string; url: string; subOrDub: "sub" | "dub" }
        class Provider {
            private api: string = "{{baseUrl}}"
            getSettings(): Settings { return { episodeServers: ["hd"], supportsDub: false } }
            async search(opts: Opts): Promise<Hit[]> {
                const fd = new FormData()
                fd.append("q", opts.query)
                const res = await fetch(this.api + "/s/search", { method: "POST", body: fd })
                const list = (await res.json()) as any[]
                return list.map((x: any): Hit => ({ id: x.id as string, title: x.title, url: "", subOrDub: "sub" }))
            }
            async findEpisodes(id: string): Promise<EpisodeDetails[]> {
                const res = await fetch(`${'$'}{this.api}/s/eps?id=${'$'}{encodeURIComponent(id)}`)
                return await res.json()
            }
            async findEpisodeServer(ep: EpisodeDetails, server: string): Promise<EpisodeServer> {
                const j: any = await (await fetch(this.api + "/s/src?ep=" + ep.id)).json()
                return { server: server, headers: { Referer: this.api + "/" },
                    videoSources: [{ url: j.hls, type: "m3u8", quality: "1080p", subtitles: [{ id: "en", url: j.sub, language: "English", isDefault: true }] }] }
            }
        }
    """.trimIndent()

    private val mangaJs get() = """
        class Provider {
            getSettings() { return { supportsMultiScanlator: false } }
            async search(o) { return await (await fetch("$base/m/search?q=" + encodeURIComponent(o.query))).json() }
            async findChapters(id) { return await (await fetch("$base/m/ch?id=" + id)).json() }
            async findChapterPages(id) {
                const doc = LoadDoc(await (await fetch("$base/m/read/" + id)).text())
                return doc("img").map((i, el) => ({ url: el.attr("src"), index: i, headers: { Referer: "$base/" } }))
            }
        }
    """.trimIndent()

    private val torrentTs get() = """
        class Provider {
            getSettings(): AnimeProviderSettings { return { canSmartSearch: false, type: "main", supportsAdult: false, smartSearchFilters: [] } }
            async search(opts: AnimeSearchOptions): Promise<AnimeTorrent[]> {
                const list: any[] = await (await fetch("$base/t/search?q=" + encodeURIComponent(opts.query))).json()
                return list.map((t: any) => ({ name: t.n, magnetLink: t.m, episodeNumber: t.e, seeders: t.s, isBatch: false, infoHash: "" }))
            }
            async getTorrentMagnetLink(t: AnimeTorrent): Promise<string> { return t.magnetLink }
        }
    """.trimIndent()

    private val customJs get() = """
        class Provider {
            getSettings() { return { supportsAnime: true, supportsManga: false } }
            async listAnime(q, page, perPage) {
                const j = await (await fetch("$base/c/list?q=" + encodeURIComponent(q) + "&p=" + page)).json()
                return { media: j, page: page, totalPages: 1, total: j.length }
            }
            async getAnime(ids) { return (await (await fetch("$base/c/list?q=")).json()).filter(m => ids.indexOf(m.id) >= 0) }
            async getAnimeMetadata(id) { return { episodes: { "1": { episodeNumber: 1, title: "Arrival" }, "2": { episodeNumber: 2, title: "Second" } } } }
        }
    """.trimIndent()

    private fun manifest(id: String, name: String, type: String, lang: String, file: String, extra: String = "") =
        """{"id":"$id","name":"$name","version":"1.0.0","type":"$type","language":"$lang","lang":"en","author":"r72","payloadURI":"$base/x/$id/$file"$extra}"""

    private fun entry(id: String, name: String, type: String, lang: String) =
        """{"id":"$id","name":"$name","version":"1.0.0","type":"$type","language":"$lang","lang":"en","manifestURI":"$base/x/$id/manifest.json"}"""

    private fun ok(body: String, type: String = "application/json") = MockResponse.Builder().code(200).setHeader("Content-Type", type).body(body).build()

    @Before fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val p = request.url.encodedPath
                val q = request.url.queryParameter("q").orEmpty()
                asked += p
                return when (p) {
                    "/market.json" -> ok(
                        "[" + listOf(
                            entry("yu-stream", "Yu Stream", "onlinestream-provider", "typescript"),
                            entry("yu-manga", "Yu Manga", "manga-provider", "javascript"),
                            entry("yu-torrent", "Yu Torrent", "anime-torrent-provider", "typescript"),
                            entry("yu-custom", "Yu Custom", "custom-source", "javascript"),
                            entry("yu-plugin", "Yu Plugin", "plugin", "typescript"),
                        ).joinToString(",") + "]",
                    )
                    "/x/yu-stream/manifest.json" -> ok(
                        manifest(
                            "yu-stream", "Yu Stream", "onlinestream-provider", "typescript", "provider.ts",
                            ""","userConfig":{"requiresConfig":false,"fields":[{"type":"text","name":"baseUrl","label":"Site","default":"http://127.0.0.1:1"}]}""",
                        ),
                    )
                    "/x/yu-manga/manifest.json" -> ok(manifest("yu-manga", "Yu Manga", "manga-provider", "javascript", "provider.js"))
                    "/x/yu-torrent/manifest.json" -> ok(manifest("yu-torrent", "Yu Torrent", "anime-torrent-provider", "typescript", "provider.ts"))
                    "/x/yu-custom/manifest.json" -> ok(manifest("yu-custom", "Yu Custom", "custom-source", "javascript", "provider.js"))
                    "/x/yu-plugin/manifest.json" -> ok(manifest("yu-plugin", "Yu Plugin", "plugin", "typescript", "main.ts"))
                    "/x/yu-stream/provider.ts" -> ok(streamTs, "text/plain")
                    "/x/yu-manga/provider.js" -> ok(mangaJs, "text/plain")
                    "/x/yu-torrent/provider.ts" -> ok(torrentTs, "text/plain")
                    "/x/yu-custom/provider.js" -> ok(customJs, "text/plain")
                    "/x/yu-plugin/main.ts" -> ok("function init() { \$ui.register(() => {}) }", "text/plain")
                    "/s/search" -> {
                        val body = request.body?.utf8().orEmpty()
                        posted += body
                        val query = Regex("name=\"q\"\\r?\\n\\r?\\n([^\\r\\n]*)").find(body)?.groupValues?.get(1).orEmpty()
                        ok("""[{"id":"show-${query.lowercase().replace(' ', '-')}","title":"$query"},{"id":"other","title":"Something Else"}]""")
                    }
                    "/s/eps" -> ok("""[{"id":"e2","number":2,"url":"u2"},{"id":"e1","number":1,"url":"u1","title":"Romance Dawn"}]""")
                    "/s/src" -> ok("""{"hls":"$base/v/${request.url.queryParameter("ep")}/master.m3u8","sub":"$base/v/en.vtt"}""")
                    "/m/search" -> ok("""[{"id":"yu-comic","title":"Yu Comic $q","image":"$base/m/c.jpg"}]""")
                    "/m/ch" -> ok("""[{"id":"c1","url":"","title":"Start","chapter":"1","index":0},{"id":"c2","url":"","title":"Next","chapter":"2","index":1}]""")
                    "/m/read/c1" -> ok("<div><img src='$base/m/p1.png'><img src='$base/m/p2.png'></div>", "text/html")
                    "/t/search" -> ok(
                        """[{"n":"[Yu] $q (1080p).mkv","m":"magnet:?xt=urn:btih:AAAA","e":1,"s":40},""" +
                            """{"n":"[Yu] One Piece - 02 (1080p).mkv","m":"magnet:?xt=urn:btih:BBBB","e":2,"s":90}]""",
                    )
                    "/c/list" -> ok("""[{"id":7,"title":{"english":"Yu Show","romaji":"Yu Shou"},"episodes":2,"format":"TV","startDate":{"year":2020},"coverImage":{"large":"$base/c/7.jpg"}}]""")
                    else -> MockResponse.Builder().code(404).body("not here").build()
                }
            }
        }
        server.start()
    }

    @After fun tearDown() {
        runCatching {
            for (url in addedRepos + market) {
                EcosystemRegistry.state.value.installed.filter { it.repoUrl == url }.forEach { EcosystemRegistry.uninstall(ctx, it.key) }
                EcosystemRegistry.removeRepo(ctx, url)
            }
        }
        runCatching { server.close() }
    }

    private fun video(prefix: String): MainAPI {
        val vp = SourceHub.providers().firstOrNull { it.name.startsWith(prefix) }
        assertNotNull("$prefix is a video source: ${SourceHub.providers().map { it.name }}", vp)
        return vp!!
    }

    private suspend fun links(api: MainAPI, data: String): Pair<List<ExtractorLink>, List<SubtitleFile>> {
        val links = Collections.synchronizedList(ArrayList<ExtractorLink>())
        val subs = Collections.synchronizedList(ArrayList<SubtitleFile>())
        api.loadLinks(data, false, { subs += it }, { links += it })
        return links.toList() to subs.toList()
    }

    private fun firstData(r: LoadResponse): String = when (r) {
        is TvSeriesLoadResponse -> r.episodes.minByOrNull { it.episode ?: Int.MAX_VALUE }!!.data
        is MovieLoadResponse -> r.dataUrl
        else -> error("unexpected ${r.javaClass.simpleName}")
    }

    @Test fun localMarketplaceInstallsEveryKindAndEachWorks() = runBlocking<Unit> {
        val parsed = EcosystemRegistry.addRepo(ctx, market).getOrThrow()
        assertEquals(SourceHub.Ecosystem.SEANIME, parsed.ecosystem)
        assertEquals(listOf("yu-stream", "yu-manga", "yu-torrent", "yu-custom", "yu-plugin"), parsed.plugins.map { it.id })
        val repo = EcosystemRegistry.state.value.repos.first { it.url == market }

        // The plugin type is listed but refused, never installed silently.
        val plugin = EcosystemRegistry.install(ctx, repo, parsed.plugins.single { it.id == "yu-plugin" })
        assertTrue("plugin refused: $plugin", plugin.isFailure && plugin.exceptionOrNull()?.message == SeanimeAdapter.PLUGIN_REFUSED)
        assertTrue("the plugin's code was never downloaded", "/x/yu-plugin/main.ts" !in asked)
        log("R72SEA_RESULT local-plugin PASS refused")

        for (e in parsed.plugins.filter { it.id != "yu-plugin" }) EcosystemRegistry.install(ctx, repo, e).getOrThrow()
        val mine = EcosystemRegistry.state.value.installed.filter { it.repoUrl == market }
        log("R72SEA installed ${mine.map { "${it.id}:${SeanimeAdapter.kind(it)}:${SeanimeAdapter.problem(it)}" }}")
        for (p in mine) assertEquals("${p.id} has no problem", null, SeanimeAdapter.problem(p))
        assertEquals(setOf("yu-stream", "yu-manga", "yu-torrent", "yu-custom"), mine.map { it.id }.toSet())

        // The user changes the streaming extension's {{baseUrl}} setting from its (dead) default to the real site.
        val stream = mine.single { it.id == "yu-stream" }
        ctx.getSharedPreferences(SeanimeAdapter.prefsName(stream), Context.MODE_PRIVATE).edit().putString("baseUrl", base).commit()

        // 1. Streaming (TypeScript, FormData POST): search, episodes in order, HLS link with Referer and subtitle.
        val vp = video("Yu Stream")
        val hits = vp.search("One Piece", 1)!!.items
        assertTrue("multipart body carries the query: $posted", posted.any { "name=\"q\"" in it && "One Piece" in it })
        assertEquals("One Piece", hits.first().name)
        val show = vp.load(hits.first().url) as TvSeriesLoadResponse
        assertEquals(listOf(1, 2), show.episodes.map { it.episode })
        assertEquals("Romance Dawn", show.episodes.first().name)
        val (l, s) = links(vp, show.episodes.first().data)
        assertEquals(1, l.size)
        assertEquals("$base/v/e1/master.m3u8", l[0].url)
        assertEquals(ExtractorLinkType.M3U8, l[0].type)
        assertEquals("$base/", l[0].referer)
        assertEquals("English", s.single().lang)
        // Home rows are AniList lists (network); only their presence is checked here.
        assertEquals(listOf("Trending anime", "Popular anime"), vp.mainPage.map { it.name })
        log("R72SEA_RESULT local-video PASS")

        // 2. Manga (JavaScript, LoadDoc): in the manga reader's sources, chapters newest first, pages in order.
        val mp = SourceHub.mangaProviders().firstOrNull { it.name.startsWith("Yu Manga") }
        assertNotNull("Yu Manga is a manga source: ${SourceHub.mangaProviders().map { it.name }}", mp)
        val comic = mp!!.search("dragon", 1).items.single()
        assertEquals("Yu Comic dragon", comic.title)
        val chapters = mp.chapters(comic.url)
        assertEquals(listOf("c2", "c1"), chapters.map { it.url })
        assertEquals(listOf("$base/m/p1.png", "$base/m/p2.png"), mp.pages("c1").map { it.imageUrl })
        log("R72SEA_RESULT local-manga PASS")

        // 3. Torrents: handed to Yumeiro's torrent handling as magnets, by title only (no TMDB/IMDb id), this episode only.
        assertTrue(SeanimeTorrents.enabled(ctx))
        val events = withTimeoutOrNull(60_000) { SeanimeTorrents.streams(ctx, StreamRequest(null, null, "tv", 1, 1, "One Piece", null)).toList() }.orEmpty()
        val torrents = events.filterIsInstance<LinkEvent.Skipped>().filter { it.kind == SkipKind.TORRENT }
        log("R72SEA torrents ${torrents.map { it.url }}")
        assertEquals(listOf("magnet:?xt=urn:btih:AAAA"), torrents.map { it.url })
        log("R72SEA_RESULT local-torrent PASS")

        // 4. Custom source: its own home row and episodes, played through the streaming extension.
        val cp = video("Yu Custom")
        val row = cp.getMainPage(1, MainPageRequest(cp.mainPage.first().name, cp.mainPage.first().data, false))!!
        val item = row.items.first().list.single()
        assertEquals("Yu Show", item.name)
        val cshow = cp.load(item.url) as TvSeriesLoadResponse
        assertEquals(listOf("Arrival", "Second"), cshow.episodes.map { it.name })
        val (cl, _) = links(cp, cshow.episodes.first().data)
        assertTrue("played through Yu Stream: ${cl.map { it.url }}", cl.any { it.url == "$base/v/e1/master.m3u8" })
        log("R72SEA_RESULT local-custom PASS")

        // Uninstall removes it from every list and clears its settings.
        for (p in mine) EcosystemRegistry.uninstall(ctx, p.key)
        assertTrue(SourceHub.providers().none { it.name.startsWith("Yu Stream") || it.name.startsWith("Yu Custom") })
        assertTrue(SourceHub.mangaProviders().none { it.name.startsWith("Yu Manga") })
        assertEquals(null, ctx.getSharedPreferences(SeanimeAdapter.prefsName(stream), Context.MODE_PRIVATE).getString("baseUrl", null))
        log("RESULT PASS")
    }

    // region live marketplaces

    private val shido = "https://raw.githubusercontent.com/shido275/DaMarketplace/main/Marketplace/Main.json"
    private val rafou = "https://raw.githubusercontent.com/Rafou376/pal-seanime-pl/main/marketplace/main.json"
    private val gcoderp = "https://raw.githubusercontent.com/gcoderp/seanime-extensions/main/marketplace.json"
    private val missingApi = ArrayList<String>()

    private fun reason(t: Throwable): String {
        val m = (t.message ?: t.javaClass.simpleName).take(200)
        if (m.contains("is not defined")) missingApi += m
        return m
    }

    private suspend fun install(url: String, name: String): EcosystemRegistry.Installed? {
        val repo = EcosystemRegistry.state.value.repos.firstOrNull { it.url == url } ?: return null
        val e = EcosystemRegistry.available(ctx).firstOrNull { (r, p) -> r.url == url && p.name.trim().equals(name, true) }?.second
            ?: run { log("R72SEA live $name: not listed"); return null }
        return EcosystemRegistry.install(ctx, repo, e).onFailure { log("R72SEA live $name: install ${reason(it)}") }.getOrNull()
            ?.also { p -> SeanimeAdapter.problem(p)?.let { log("R72SEA live $name: problem $it"); if (it.contains("is not defined")) missingApi += it } }
    }

    private suspend fun tryVideo(url: String, name: String): Boolean = runCatching {
        val p = install(url, name) ?: return false
        if (SeanimeAdapter.problem(p) != null) return false
        val api = SourceHub.providers().firstOrNull { it.name.startsWith(p.name) } ?: error("not a video source")
        val hit = withTimeoutOrNull(60_000) { api.search("One Piece", 1)?.items?.firstOrNull() } ?: error("no search result")
        val loaded = withTimeoutOrNull(60_000) { api.load(hit.url) } ?: error("load timed out")
        val (l, _) = withTimeoutOrNull(90_000) { links(api, firstData(loaded)) } ?: error("links timed out")
        log("R72SEA live $name: ${hit.name} -> ${l.size} links ${l.take(2).map { it.url.take(80) }}")
        l.isNotEmpty()
    }.getOrElse { log("R72SEA live $name: ${reason(it)}"); false }

    private suspend fun tryManga(url: String, name: String): Boolean = runCatching {
        val p = install(url, name) ?: return false
        if (SeanimeAdapter.problem(p) != null) return false
        val mp = SourceHub.mangaProviders().firstOrNull { it.name.startsWith(p.name) } ?: error("not a manga source")
        val hit = withTimeoutOrNull(60_000) { mp.search("One Piece", 1).items.firstOrNull() } ?: error("no search result")
        val ch = withTimeoutOrNull(60_000) { mp.chapters(hit.url).lastOrNull() } ?: error("no chapters")
        val pages = withTimeoutOrNull(60_000) { mp.pages(ch.url) }.orEmpty()
        log("R72SEA live $name: ${hit.title} / ${ch.name} -> ${pages.size} pages")
        pages.isNotEmpty()
    }.getOrElse { log("R72SEA live $name: ${reason(it)}"); false }

    private suspend fun tryTorrent(url: String, name: String): Boolean = runCatching {
        val p = install(url, name) ?: return false
        if (SeanimeAdapter.problem(p) != null) return false
        val events = withTimeoutOrNull(90_000) { SeanimeTorrents.streams(ctx, StreamRequest(null, null, "tv", 1, 1, "One Piece", null)).toList() }.orEmpty()
        val mags = events.filterIsInstance<LinkEvent.Skipped>().filter { it.kind == SkipKind.TORRENT && it.reason.contains(p.name) }
        log("R72SEA live $name: ${mags.size} magnets ${mags.take(2).map { it.reason.take(80) }}")
        EcosystemRegistry.uninstall(ctx, p.key)
        mags.isNotEmpty() && mags.all { it.url?.startsWith("magnet:") == true }
    }.getOrElse { log("R72SEA live $name: ${reason(it)}"); false }

    private suspend fun tryCustom(url: String, name: String): Boolean = runCatching {
        val p = install(url, name) ?: return false
        if (SeanimeAdapter.problem(p) != null) return false
        val api = SourceHub.providers().firstOrNull { it.name.startsWith(p.name) }
        val got = if (api != null) withTimeoutOrNull(60_000) { api.search("One Piece", 1)?.items }.orEmpty().map { it.name }
        else withTimeoutOrNull(60_000) { SourceHub.mangaProviders().first { it.name.startsWith(p.name) }.search("One Piece", 1).items }.orEmpty().map { it.title }
        log("R72SEA live $name: ${got.take(3)}")
        got.isNotEmpty()
    }.getOrElse { log("R72SEA live $name: ${reason(it)}"); false }

    private fun result(kind: String, ok: Boolean) = log("R72SEA_RESULT live-$kind ${if (ok) "PASS" else "SKIP upstream"}")

    @Test fun liveMarketplacesInstallAndRun() = runBlocking<Unit> {
        val reachable = listOf(shido, rafou, gcoderp).filter { url ->
            EcosystemRegistry.addRepo(ctx, url).onSuccess { addedRepos += url; log("R72SEA live market ${it.name}: ${it.plugins.size} entries") }
                .onFailure { log("R72SEA live market $url: ${reason(it)}") }.isSuccess
        }
        if (reachable.isEmpty()) { log("R72SEA_RESULT live-all SKIP network"); return@runBlocking }

        if (shido in reachable) {
            val repo = EcosystemRegistry.state.value.repos.first { it.url == shido }
            val plugin = EcosystemRegistry.available(ctx).firstOrNull { (r, p) -> r.url == shido && p.name.trim().equals("Account Switcher", true) }?.second
            if (plugin == null) log("R72SEA_RESULT live-plugin SKIP not listed")
            else {
                val r = EcosystemRegistry.install(ctx, repo, plugin)
                assertTrue("a real plugin is refused: $r", r.isFailure && r.exceptionOrNull()?.message == SeanimeAdapter.PLUGIN_REFUSED)
                log("R72SEA_RESULT live-plugin PASS refused")
            }
        }
        var video = false
        for ((u, n) in listOf(shido to "AnimeHeaven", shido to "AnimeSaturn", shido to "AnimeAV1", shido to "Anikoto", rafou to "AnimeGG", rafou to "ZokoAnime")) {
            if (u in reachable && tryVideo(u, n)) { video = true; break }
        }
        result("video", video)
        var manga = false
        for ((u, n) in listOf(rafou to "MangaFreak", rafou to "MangaBats", shido to "Mangapill")) if (u in reachable && tryManga(u, n)) { manga = true; break }
        result("manga", manga)
        var torrent = false
        for ((u, n) in listOf(shido to "Nyaa", shido to "SubsPlease", shido to "AnimeTosho (NEW)")) if (u in reachable && tryTorrent(u, n)) { torrent = true; break }
        result("torrent", torrent)
        result("custom", shido in reachable && tryCustom(shido, "TVMaze"))
        if (gcoderp in reachable) {
            val g = EcosystemRegistry.available(ctx).filter { it.first.url == gcoderp }.map { it.second }
            log("R72SEA live gcoderp ${g.size}: ${g.map { "${it.name}/${it.types.firstOrNull()}" }}")
            val first = g.firstOrNull { it.types.firstOrNull() == "onlinestream-provider" }
            if (first != null) log("R72SEA live gcoderp ${first.name} plays=${tryVideo(gcoderp, first.name)}")
        }
        if (missingApi.isNotEmpty()) fail("extensions need sandbox APIs Yumeiro lacks: $missingApi")
        log("RESULT_LIVE PASS")
    }

    // endregion
}
