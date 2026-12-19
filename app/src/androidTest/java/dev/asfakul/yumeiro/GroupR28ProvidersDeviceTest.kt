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
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.MovieLoadResponse
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvSeriesLoadResponse
import com.lagradost.cloudstream3.utils.ExtractorLink
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.ecosystem.EcosystemRegistry
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * R28 item 19 on a real device and the real QuickJS: a Zangetsu provider repository (`index.json`,
 * one `.js` per source) is added, a source is installed and it runs as a normal Yumeiro source.
 *  a. A local repository (served here) with a fixture source written for this test (no Zangetsu code):
 *     Home rows, paged search, details with sub and dub episode lists merged, streams (HLS + MP4,
 *     torrent dropped), headers, subtitles and the runtime helpers; an 18+ source is not offered.
 *  b. The real public repository (github.com/Spyou/zangetsu-providers): install its anime sources
 *     and find Solo Leveling, open it and get playable links for episode 1.
 * Before the fix Yumeiro did not recognise the repository at all (addRepo failed).
 */
@RunWith(AndroidJUnit4::class)
class GroupR28ProvidersDeviceTest {
    // Fixtures are served from MockWebServer on 127.0.0.1, which plugin / script requests otherwise refuse.
    init { dev.asfakul.yumeiro.network.PublicOnly.allowLoopbackForTests = true }

    private val ctx: Context = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private lateinit var server: MockWebServer
    private lateinit var url: String
    private val added = ArrayList<String>()
    private fun log(m: String) = Log.i("YuR28Prov", m)

    private val fixture = """
        var BASE = 'https://fixture.example';
        function getInfo() { return { id: __SOURCE_ID, name: 'Fixture' }; }
        function getHome(opts) {
          return Promise.resolve([
            { title: 'Trending', items: [{ id: 'a', title: htmlText('<b>Solo</b> &amp; Co'), cover: absUrl('/img/a.jpg', BASE + '/x/'), url: 'show-a', type: 'anime' }] },
            { title: 'Empty', items: [] },
            { title: 'Movies', items: [{ id: 'm', title: 'Film', url: 'film-m', type: 'movie' }] }
          ]);
        }
        function search(query, page, opts) {
          if (page > 2) return [];
          return [{ id: 's' + page, title: query + ' p' + page, url: 'show-a', type: 'anime', cover: null }];
        }
        function getDetail(url, opts) {
          if (url === 'film-m') return { id: 'm', title: 'Film', url: url, type: 'movie', year: 2021,
            episodes: [{ id: 'm1', number: 1, title: 'Film', url: 'zz://film/1' }] };
          var bytes = base64ToBytes('aGk=');
          return new Promise(function (ok) { setTimeout(function () { ok({
            id: 'a', title: 'Show A', url: url, type: 'anime', year: 2024, genres: ['Action', 'Fantasy'],
            description: '<p>Plot ' + bytes.length + '</p>',
            episodes: [
              { id: 'sub:1', number: 1, title: 'One', url: 'zz://sub/1' }, { id: 'sub:2', number: 2, title: 'Two', url: 'zz://sub/2' },
              { id: 'dub:1', number: 1, title: 'One', url: 'zz://dub/1' }
            ] }); }, 1); });
        }
        function getVideoSources(u) {
          if (u === 'zz://dub/1') return Promise.reject(new Error('dub server down'));
          var tag = u.split('/').pop();
          return [
            { url: 'https://cdn.example/' + tag + '/master.m3u8', quality: '1080p', container: 'hls', kind: 'sub',
              headers: { Referer: 'https://player.example/' }, subtitles: [{ url: 'https://cdn.example/en.vtt', lang: 'en', label: 'English' }] },
            { url: 'https://cdn.example/' + tag + '.mp4', quality: '720p', container: 'mp4', label: unpackJs('Mirror') },
            { url: 'magnet:?xt=urn:btih:abc', quality: '1080p' }
          ];
        }
    """.trimIndent()

    @Before fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.url.encodedPath) {
                "/zan/index.json" -> MockResponse.Builder().code(200).setHeader("Content-Type", "application/json").body(
                    """{"name":"Fixture Repo","description":"test","sources":[
                        {"id":"yufixture","name":"Yu Fixture","version":"1.0.0","type":"anime","lang":"en","file":"providers/yufixture.js"},
                        {"id":"yuadult","name":"Yu Adult","version":"1.0.0","type":"movie","lang":"en","file":"providers/yuadult.js","nsfw":true}]}""").build()
                "/zan/providers/yufixture.js" -> MockResponse.Builder().code(200).body(fixture).build()
                else -> MockResponse.Builder().code(404).body("not here").build()
            }
        }
        server.start()
        url = "http://${server.hostName}:${server.port}/zan/index.json"
    }

    @After fun tearDown() {
        for (u in added + url) {
            runCatching { EcosystemRegistry.state.value.installed.filter { it.repoUrl == u }.forEach { EcosystemRegistry.uninstall(ctx, it.key) } }
            runCatching { EcosystemRegistry.removeRepo(ctx, u) }
        }
        runCatching { server.close() }
    }

    private fun installAll(repoUrl: String, filter: (String) -> Boolean = { true }): List<MainAPI> = runBlocking {
        val r = EcosystemRegistry.addRepo(ctx, repoUrl)
        assertTrue("repo added: ${r.exceptionOrNull()?.message}", r.isSuccess)
        added += repoUrl
        val offered = EcosystemRegistry.available(ctx).filter { it.first.url == repoUrl }
        log("offered ${offered.map { it.second.id + ":" + it.second.types }}")
        val names = offered.filter { filter(it.second.id) }.map { (repo, entry) -> EcosystemRegistry.install(ctx, repo, entry).getOrThrow().name }
        val apis = SourceHub.providers().filter { api -> names.any { api.name.startsWith(it) } }
        log("installed $names → ${apis.map { it.name + "/" + SourceHub.ecosystemOf(it).name }} problems=${EcosystemRegistry.problems.value}")
        apis
    }

    @Test fun a_localZangetsuRepoRunsAsANormalSource() = runBlocking {
        val apis = installAll(url)
        assertEquals("only the non-adult source is offered and installed", 1, apis.size)
        val api = apis.single()
        assertEquals("Zangetsu", SourceHub.ecosystemOf(api).name.lowercase().replaceFirstChar { it.uppercase() })

        val home = api.getMainPage(1, MainPageRequest("Home", "", false))!!
        log("home ${home.items.map { r -> r.name + "=" + r.list.map { it.name + "|" + it.url + "|" + it.posterUrl } }}")
        assertEquals("empty rows dropped", listOf("Trending", "Movies"), home.items.map { it.name })
        assertEquals("Solo & Co", home.items[0].list.single().name)
        assertEquals("https://fixture.example/img/a.jpg", home.items[0].list.single().posterUrl)

        val p1 = api.search("Solo Leveling", 1)!!
        val p3 = api.search("Solo Leveling", 3)!!
        log("search p1=${p1.items.map { it.name }} next=${p1.hasNext} p3=${p3.items.size} next=${p3.hasNext}")
        assertEquals(listOf("Solo Leveling p1"), p1.items.map { it.name })
        assertTrue("more pages offered while results come", p1.hasNext)
        assertFalse("paging stops when a page is empty", p3.hasNext)

        val show = api.load("show-a") as TvSeriesLoadResponse
        log("show ${show.name} year=${show.year} tags=${show.tags} plot=${show.plot} eps=${show.episodes.map { "${it.episode} ${it.name} ${it.data}" }}")
        assertEquals("Plot 2", show.plot)
        assertEquals(listOf("Action", "Fantasy"), show.tags)
        assertEquals("sub and dub lists become one episode each", listOf(1, 2), show.episodes.map { it.episode })

        val links = ArrayList<ExtractorLink>()
        val subs = ArrayList<SubtitleFile>()
        assertTrue(api.loadLinks(show.episodes.first().data, false, { subs += it }, { links += it }))
        log("links ${links.map { it.name + " " + it.url + " q=" + it.quality + " ref=" + it.referer + " type=" + it.type }} subs=${subs.map { it.lang + " " + it.url }}")
        assertEquals("torrent dropped; a failing dub server doesn't hide the sub links", 2, links.size)
        assertEquals("https://cdn.example/1/master.m3u8", links[0].url)
        assertEquals(1080, links[0].quality)
        assertEquals("https://player.example/", links[0].referer)
        assertTrue(links[0].isM3u8)
        assertTrue("label: ${links[1].name}", links[1].name.contains("Mirror"))
        assertEquals(listOf("English"), subs.map { it.lang })

        val film = api.load("film-m") as MovieLoadResponse
        assertEquals(2021, film.year)
        val fl = ArrayList<ExtractorLink>()
        api.loadLinks(film.dataUrl, false, {}, { fl += it })
        assertEquals("https://cdn.example/1/master.m3u8", fl.first().url)
    }

    @Test fun b_realZangetsuRepoFindsAndPlaysSoloLeveling() = runBlocking {
        val real = "https://raw.githubusercontent.com/Spyou/zangetsu-providers/main/index.json"
        val apis = installAll(real) { it in setOf("hianime", "anikoto", "animecube") }
        assertTrue("anime sources installed: ${apis.map { it.name }}", apis.isNotEmpty())
        var played: String? = null
        val report = ArrayList<String>()
        for (api in apis) {
            val r = runCatching {
                withTimeout(90_000) {
                    val hit = api.search("Solo Leveling", 1)!!.items.firstOrNull { it.name.equals("Solo Leveling", true) }
                        ?: error("no exact Solo Leveling hit")
                    val show = api.load(hit.url) as TvSeriesLoadResponse
                    val ep1 = show.episodes.firstOrNull { it.episode == 1 } ?: error("no episode 1 in ${show.episodes.size}")
                    val links = ArrayList<ExtractorLink>()
                    api.loadLinks(ep1.data, false, {}, { links += it })
                    "${api.name}: ${show.episodes.size} episodes, ${links.size} links, first ${links.firstOrNull()?.url?.substringBefore('?')?.take(80)}" to links
                }
            }
            report += r.fold({ it.first }, { "${api.name}: ${it.message}" })
            if (played == null && r.getOrNull()?.second?.isNotEmpty() == true) played = r.getOrNull()!!.first
        }
        log("REAL ${report.joinToString(" || ")}")
        assertNotNull("at least one real Zangetsu anime source finds Solo Leveling and returns playable links: $report", played)
    }

    /**
     * R28 item 22: a source shown on Home has a logo: its own icon, else its site's icon (never only a letter when
     * the source has a web address). Real Zangetsu sources, real logo downloads. Log GR28_LOGO_RESULT PASS.
     */
    @Test fun c_realSourcesHaveALogoThatLoads() = runBlocking {
        val real = "https://raw.githubusercontent.com/Spyou/zangetsu-providers/main/index.json"
        val apis = installAll(real) { it in setOf("hianime", "anikoto", "animecube") }
        assertTrue("sources installed", apis.isNotEmpty())
        val gen = dev.asfakul.yumeiro.online.ExtensionManager.state.value.generation
        val client = okhttp3.OkHttpClient.Builder().followRedirects(true).callTimeout(java.time.Duration.ofSeconds(20)).build()
        val report = apis.map { api ->
            val url = dev.asfakul.yumeiro.ui.screens.online.ExtensionLogos.urlFor(api.name, gen)
            val got = url?.let { u -> runCatching {
                client.newCall(okhttp3.Request.Builder().url(u).header("User-Agent", "Mozilla/5.0 (Linux; Android 14) Yumeiro").build()).execute().use { r ->
                    val bytes = r.body.bytes()
                    val bmp = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    "${r.code} ${r.header("Content-Type")} ${bytes.size}B decoded=${bmp != null || bytes.take(4) == listOf<Byte>(0, 0, 1, 0)}"
                }
            }.getOrElse { "error ${it.javaClass.simpleName}" } }
            Triple(api.name, url, got)
        }
        log("GR28_LOGO $report")
        assertTrue("a source without a logo address: $report", report.all { it.second != null })
        assertTrue("no logo loaded for any real source: $report", report.any { it.third?.contains("decoded=true") == true })
        log("GR28_LOGO_RESULT PASS")
        Unit
    }
}
