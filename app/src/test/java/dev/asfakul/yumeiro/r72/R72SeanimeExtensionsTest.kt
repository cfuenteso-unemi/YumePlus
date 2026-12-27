/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r72

import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.ecosystem.PluginEntry
import dev.asfakul.yumeiro.sources.ecosystem.RepoFormats
import dev.asfakul.yumeiro.sources.ecosystem.SeanimeAdapter
import dev.asfakul.yumeiro.sources.ecosystem.SeanimeAdapter.Kind
import dev.asfakul.yumeiro.sources.ecosystem.SeanimeParser
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.coroutines.flow.toList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * r72 item 44: Seanime extensions. Marketplace and manifest shapes are the ones the four public marketplaces serve
 * (checked 24 Dec 2026) and the field names of Seanime's published extension docs; answers are written here, no
 * Seanime code is copied.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class R72SeanimeExtensionsTest {
    private fun j(s: String) = Json.parseToJsonElement(s)

    // DaMarketplace style: every entry has manifestURI and payloadURI, plugins included.
    private val shido = """[
      {"id":"account-switcher","name":"Account Switcher","version":"1.0.0","type":"plugin","language":"typescript","lang":"multi",
       "manifestURI":"https://example.org/as/manifest.json","payloadURI":"https://example.org/as/main.ts"},
      {"id":"animeheaven","name":"AnimeHeaven","version":"1.2.0","type":"onlinestream-provider","language":"javascript","lang":"en",
       "manifestURI":"https://example.org/ah/manifest.json","payloadURI":"https://example.org/ah/provider.js","icon":"icon.png"},
      {"id":"nyaa-sukebei","name":"Nyaa Sukebei","version":"1","type":"anime-torrent-provider","language":"typescript",
       "manifestURI":"https://example.org/ns/manifest.json","payloadURI":"https://example.org/ns/p.ts"}
    ]"""

    // TropicalFrog / Rafou style: manifest link only, no version, no payload link.
    private val frog = """[
      {"id":"anikoto-online-streaming","name":"EN | Anikoto","manifestURI":"https://raw.example.org/frog/anikoto/manifest.json",
       "author":"TropicalFrog3","type":"onlinestream-provider","language":"typescript","lang":"en"},
      {"id":"mangabuddy","name":"MangaBuddy","manifestURI":"https://raw.example.org/pal/mangabuddy/manifest.json",
       "type":"manga-provider","language":"javascript","lang":"en"}
    ]"""

    // gcoderp style: version and both links, mostly torrent providers.
    private val gcoderp = """[
      {"id":"nuvio","name":"Nuvio","version":"1.1.0","type":"anime-torrent-provider","language":"typescript","lang":"it",
       "manifestURI":"https://raw.example.org/g/nuvio/manifest.json","payloadURI":"https://raw.example.org/g/nuvio/main.ts",
       "readme":"https://github.com/x/README.md","notes":"converted"}
    ]"""

    // A marketplace wrapped in an object, and a single pasted manifest with its code inline.
    private val wrapped = """{"name":"My list","extensions":[{"id":"tvmaze-cs","name":"TVmaze","version":"2","type":"custom-source",
       "manifestURI":"https://a.example/t/manifest.json"}]}"""
    private val single = """{"id":"inline-one","name":"Inline One","version":"0.3.0","type":"onlinestream-provider","language":"javascript",
       "payload":"class Provider { getSettings(){ return {episodeServers:['a'],supportsDub:false} } }","permissions":{}}"""

    @Test fun a_marketplacesOfEveryShapeParseAsSeanime() {
        for ((name, text) in listOf("shido" to shido, "frog" to frog, "gcoderp" to gcoderp, "wrapped" to wrapped)) {
            val repo = RepoFormats.parse(text, "https://raw.example.org/market/main.json") ?: return fail("$name not recognised")
            assertEquals(name, SourceHub.Ecosystem.SEANIME, repo.ecosystem)
            assertTrue(name, repo.plugins.isNotEmpty())
        }
        val s = RepoFormats.parse(shido, "https://example.org/m.json")!!
        assertEquals(listOf("account-switcher", "animeheaven", "nyaa-sukebei"), s.plugins.map { it.id })
        // Plugins stay listed (shown as not supported), never dropped silently.
        assertEquals("plugin", s.plugins[0].types.first())
        val ah = s.plugins[1]
        assertEquals("https://example.org/ah/manifest.json", ah.files[SeanimeParser.MANIFEST])
        assertEquals("https://example.org/ah/provider.js", ah.files[SeanimeParser.PAYLOAD])
        assertEquals("1.2.0", ah.version)
        assertEquals("https://example.org/ah/icon.png", ah.icon)
        assertEquals(listOf("anime-torrent-provider", "nsfw"), s.plugins[2].types)
        assertEquals("My list", RepoFormats.parse(wrapped, "https://a.example/m.json")!!.name)
        val f = RepoFormats.parse(frog, "https://raw.example.org/market/main.json")!!.plugins[0]
        assertEquals("", f.version)
        assertFalse(SeanimeParser.PAYLOAD in f.files)
    }

    @Test fun b_singleManifestLinkIsOneExtension() {
        val r = RepoFormats.parse(single, "https://x.example/inline/manifest.json")!!
        assertEquals(SourceHub.Ecosystem.SEANIME, r.ecosystem)
        assertEquals("Inline One", r.name)
        val p = r.plugins.single()
        assertEquals("https://x.example/inline/manifest.json", p.files[SeanimeParser.MANIFEST])
        // The code lives in the saved manifest; the kept entry carries no copy of it.
        assertNull(p.meta?.get("payload"))
    }

    @Test fun c_otherFormatsAreNotTakenForSeanime() {
        val stremio = """{"id":"org.x","name":"X","version":"1.0.0","resources":["stream"],"types":["movie"],"catalogs":[]}"""
        val sora = """{"sourceName":"S","iconUrl":"","author":{"name":"a"},"version":"1","language":"en","streamType":"HLS","quality":"1080p","baseUrl":"https://s","searchBaseUrl":"https://s","scriptUrl":"https://s/s.js","type":"anime"}"""
        assertFalse(SeanimeParser.accepts(j(stremio)))
        assertFalse(SeanimeParser.accepts(j(sora)))
        assertFalse(SeanimeParser.accepts(j("""[{"id":"a","name":"b","type":"theme","payloadURI":"x"}]""")))
    }

    private fun entry(type: String, files: Map<String, String>, version: String = "", language: String? = null) = PluginEntry(
        id = "e", name = "E", version = version, files = files, types = listOf(type),
        meta = JsonObject(buildMap { put("type", JsonPrimitive(type)); language?.let { put("language", JsonPrimitive(it)) } }),
    )

    @Test fun d_resolveRefusesPluginsAndOtherLanguagesAndFillsPayloadFromManifest() {
        val never: (String) -> String = { fail("must not download $it"); "" }
        try { SeanimeAdapter.resolve(entry("plugin", mapOf(SeanimeParser.MANIFEST to "https://m/x.json")), never); fail() } catch (e: IllegalArgumentException) {
            assertEquals(SeanimeAdapter.PLUGIN_REFUSED, e.message)
        }
        try { SeanimeAdapter.resolve(entry(SeanimeParser.ONLINESTREAM, mapOf(SeanimeParser.MANIFEST to "https://m/x.json"), language = "go"), never); fail() } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("go"))
        }
        val reads = mutableListOf<String>()
        val r = SeanimeAdapter.resolve(entry(SeanimeParser.MANGA, mapOf(SeanimeParser.MANIFEST to "https://raw.example/p/mb/manifest.json"))) {
            reads += it; """{"id":"mb","name":"MB","version":"0.4.1","type":"manga-provider","language":"javascript","payloadURI":"provider.js"}"""
        }
        assertEquals(listOf("https://raw.example/p/mb/manifest.json"), reads)
        assertEquals("0.4.1", r.version)
        assertEquals("https://raw.example/p/mb/provider.js", r.files[SeanimeParser.PAYLOAD])
        // A manifest that turns out to be a plugin is refused too.
        try {
            SeanimeAdapter.resolve(entry(SeanimeParser.ONLINESTREAM, mapOf(SeanimeParser.MANIFEST to "https://m/y.json"))) { """{"type":"plugin","payloadURI":"a.ts"}""" }
            fail()
        } catch (e: IllegalArgumentException) { assertEquals(SeanimeAdapter.PLUGIN_REFUSED, e.message) }
        // Complete entries are not downloaded again.
        val done = entry(SeanimeParser.TORRENT, mapOf(SeanimeParser.MANIFEST to "https://m/z.json", SeanimeParser.PAYLOAD to "https://m/z.ts"), version = "1")
        assertEquals(done, SeanimeAdapter.resolve(done, never))
        assertEquals(Kind.VIDEO, SeanimeAdapter.kindOf("onlinestream-provider"))
        assertEquals(Kind.TORRENT, SeanimeAdapter.kindOf("anime-torrent-provider"))
        assertEquals(Kind.CUSTOM, SeanimeAdapter.kindOf("custom-source"))
        assertEquals(Kind.PLUGIN, SeanimeAdapter.kindOf("something-new"))
    }

    @Test fun e_scriptIsMadePlainAndSettingsAreFilledIn() {
        val code = "import { x } from \"./util\";\nexport default class Provider {}\nexport const base = \"{{baseUrl}}\";"
        val plain = SeanimeAdapter.scriptOf(code)
        assertFalse(plain.contains("import "))
        assertFalse(plain.contains("export "))
        assertTrue(plain.contains("class Provider"))
        val cfg = j("""{"requiresConfig":false,"fields":[
          {"type":"select","name":"baseUrl","label":"Site","default":"https://anikototv.to","options":[{"value":"https://anikototv.to","label":"anikototv.to"},{"value":"https://anikoto.cz","label":"anikoto.cz"}]},
          {"type":"switch","name":"proxy","label":"Use proxy"},{"type":"text","name":"apiKey"}, {"label":"no name"}]}""")
        val fields = SeanimeAdapter.fieldsOf(cfg)
        assertEquals(listOf("baseUrl", "proxy", "apiKey"), fields.map { it.name })
        assertEquals("https://anikototv.to", fields[0].default)
        assertEquals(listOf("https://anikoto.cz" to "anikoto.cz"), fields[0].options.drop(1))
        assertEquals("false", fields[1].default)
        assertEquals("apiKey", fields[2].label)
        assertEquals("const base = \"https://anikoto.cz\";", SeanimeAdapter.fill("const base = \"{{baseUrl}}\";", mapOf("baseUrl" to "https://anikoto.cz")))
        assertNull(SeanimeAdapter.languageProblem("TypeScript"))
        assertNotNull(SeanimeAdapter.languageProblem("go"))
    }

    @Test fun f_streamingAnswersMapToTitlesEpisodesAndLinks() {
        val hits = SeanimeAdapter.hitsOf(j("""[{"id":"one-piece","title":"One Piece","subOrDub":"sub"},{"id":"op-dub","title":"One Piece (Dub)","subOrDub":"dub"},{"title":"no id"}]"""), dub = false)
        assertEquals(listOf("one-piece", "op-dub"), hits.map { it.id })
        assertEquals(listOf(false, true), hits.map { it.dub })
        assertEquals("one-piece", SeanimeAdapter.bestMatch(hits, listOf("ONE PIECE"))!!.id)
        assertEquals("op-dub", SeanimeAdapter.bestMatch(hits.reversed(), listOf("Naruto"))!!.id)
        val eps = SeanimeAdapter.episodesOf(j("""[{"id":"e2","number":2,"url":"u2"},{"id":"e1","number":1,"url":"u1","title":"I'm Luffy"},{"number":3}]"""))
        assertEquals(listOf(1, 2), eps.map { it.number })
        assertEquals("I'm Luffy", eps[0].title)
        val srv = SeanimeAdapter.serverOf(j("""{"server":"HD-1","headers":{"Referer":"https://site/"},"videoSources":[
          {"url":"https://cdn/x/master.m3u8","type":"m3u8","quality":"1080p","subtitles":[{"url":"https://cdn/en.vtt","language":"English"}]},
          {"url":"javascript:alert(1)","type":"mp4","quality":"720p"},{"url":"https://cdn/y.mp4","type":"mp4","quality":"720p"}]}"""), "asked")!!
        assertEquals("HD-1", srv.name)
        assertEquals(mapOf("Referer" to "https://site/"), srv.headers)
        assertEquals(2, srv.sources.size)
        assertEquals(listOf("English" to "https://cdn/en.vtt"), srv.sources[0].subtitles)
        assertEquals(com.lagradost.cloudstream3.utils.ExtractorLinkType.M3U8, SeanimeAdapter.linkType(srv.sources[0]))
        assertEquals(com.lagradost.cloudstream3.utils.ExtractorLinkType.VIDEO, SeanimeAdapter.linkType(srv.sources[1]))
        assertEquals("asked", SeanimeAdapter.serverOf(j("""{"videoSources":[]}"""), "asked")!!.name)
    }

    @Test fun g_torrentsKeepOnlyThisEpisodeOrBatches() {
        val t = SeanimeAdapter.torrentsOf(j("""[
          {"name":"[SubsPlease] One Piece - 1100 (1080p).mkv","magnetLink":"magnet:?xt=urn:btih:AAA","episodeNumber":1100,"seeders":50},
          {"name":"[SubsPlease] One Piece - 1101 (1080p).mkv","infoHash":"bbb","episodeNumber":1101},
          {"name":"One Piece batch","magnetLink":"http://not-a-magnet","isBatch":true,"episodeNumber":-1},
          {"magnetLink":"magnet:?xt=urn:btih:CCC"}]"""))
        assertEquals(3, t.size)
        assertEquals("magnet:?xt=urn:btih:AAA", t[0].magnet)
        assertNull(t[2].magnet)
        assertEquals("bbb", t[1].hash)
        assertEquals(listOf(true, false, true), t.map { SeanimeAdapter.fits(it, 1100) })
        assertTrue(t.all { SeanimeAdapter.fits(it, null) })
    }

    @Test fun h_mangaChaptersAndPages() {
        val ch = SeanimeAdapter.chaptersOf(j("""[{"id":"c1","chapter":"1","title":"Start"},{"id":"c12","chapter":"12,5"},{"id":"cx"},{"id":"c1","chapter":"1"}]"""))
        assertEquals(listOf("c12", "c1", "cx"), ch.map { it.url })
        assertEquals(12.5f, ch[0].number)
        assertEquals("Chapter 12,5", ch[0].name)
        assertEquals("cx", ch[2].name)
        val pages = SeanimeAdapter.pagesOf(j("""[{"url":"https://img/2.jpg","index":1,"headers":{"Referer":"https://m/"}},{"url":"https://img/1.jpg","index":0},{"url":"ftp://x","index":2},{"url":"data:image/png;base64,AA==","index":3}]"""))
        assertEquals(listOf("https://img/1.jpg", "https://img/2.jpg", "data:image/png;base64,AA=="), pages.map { it.url })
        assertEquals(mapOf("Referer" to "https://m/"), pages[1].headers)
    }

    @Test fun i_customSourceAndAniListRows() {
        val (list, more) = SeanimeAdapter.mediaListOf(j("""{"media":[{"id":7,"title":{"english":"Frieren","romaji":"Sousou no Frieren"},"synonyms":["Frieren"],
          "coverImage":{"large":"https://c/7.jpg"},"description":"<i>An elf</i> mage.","startDate":{"year":2023},"episodes":28,"genres":["Fantasy"],"format":"TV"},
          {"title":{"english":"no id"}}],"page":1,"totalPages":3}"""))
        assertTrue(more)
        val m = list.single()
        assertEquals("Frieren", m.title)
        assertEquals(listOf("Sousou no Frieren"), m.alt)
        assertEquals("An elf mage.", m.description)
        assertEquals(2023, m.year)
        val meta = SeanimeAdapter.metaEpisodesOf(j("""{"episodes":{"2":{"title":"Two"},"1":{"episodeNumber":1,"title":"One","image":"https://i/1.jpg"},"S1":{"title":"Special"}}}"""))
        assertEquals(listOf(1, 2), meta.map { it.number })
        val rows = SeanimeAdapter.aniRows("""{"data":{"Page":{"media":[{"id":21,"idMal":21,"title":{"romaji":"ONE PIECE","english":"One Piece"},"synonyms":["OP"],"seasonYear":1999,"episodes":null,"coverImage":{"large":"https://c/21.jpg"}}]}}}""")
        assertEquals(1, rows.size)
        assertEquals(listOf("One Piece", "OP"), rows[0].alt)
        assertTrue(SeanimeAdapter.aniRows("not json").isEmpty())
        val link = SeanimeAdapter.findLink(rows[0])
        assertTrue(link.startsWith(SeanimeAdapter.FIND))
        val (title, media) = SeanimeAdapter.mediaOfFind(link)!!
        assertEquals("ONE PIECE", title)
        assertEquals("21", (media["id"] as JsonPrimitive).content)
        assertNull(SeanimeAdapter.mediaOfFind(SeanimeAdapter.FIND + "{broken"))
    }

    @Test fun j_addAnythingRecognisesSeanimeLinks() {
        fun sniff(t: String) = dev.asfakul.yumeiro.sources.UniversalAdd.sniff("https://raw.example.org/m.json", t.toByteArray())
        for (t in listOf(shido, frog, gcoderp, wrapped, single)) assertEquals(dev.asfakul.yumeiro.sources.UniversalAdd.Kind.SEANIME, sniff(t))
        val stremio = """{"id":"org.x","name":"X","version":"1.0.0","resources":["stream"],"types":["movie"],"catalogs":[]}"""
        assertEquals(dev.asfakul.yumeiro.sources.UniversalAdd.Kind.STREMIO, sniff(stremio))
        assertTrue("Seanime" in dev.asfakul.yumeiro.ui.space.ADD_ANYTHING_FORMATS)
    }

    @Test fun k_titleOnlyAddOnsRunForTitlesWithoutIds() = kotlinx.coroutines.runBlocking {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val detail = dev.asfakul.yumeiro.online.OnlineDetail(
            "api", "u", "One Piece", dev.asfakul.yumeiro.online.OnlineKind.ANIME, "Anime", null, null, emptyMap(), null, 1999, emptyList(), null, null, null,
            "data", emptyMap(), emptyMap(), emptyList(), imdbId = null, tmdbId = null,
        )
        val ep = dev.asfakul.yumeiro.online.OnlineEpisode("d", null, null, 7, null, null, null)
        assertNull(dev.asfakul.yumeiro.online.StreamAddons.requestFor(detail, ep))
        val t = dev.asfakul.yumeiro.online.StreamAddons.requestFor(detail, ep, titleOnly = true)!!
        assertEquals("One Piece", t.title); assertEquals(7, t.episode); assertNull(t.tmdbId)
        assertFalse(dev.asfakul.yumeiro.sources.ecosystem.SeanimeTorrents.needsIds)
        val asked = java.util.Collections.synchronizedList(ArrayList<String>())
        fun addon(id: String, ids: Boolean) = object : dev.asfakul.yumeiro.online.StreamAddon {
            override val id = id
            override val label = id
            override val needsIds = ids
            override fun enabled(context: android.content.Context) = true
            override fun streams(context: android.content.Context, request: dev.asfakul.yumeiro.online.StreamRequest) =
                kotlinx.coroutines.flow.flow<dev.asfakul.yumeiro.online.LinkEvent> { asked += id; emit(dev.asfakul.yumeiro.online.LinkEvent.Skipped("Torrent · x", "magnet:?xt=urn:btih:A", dev.asfakul.yumeiro.online.SkipKind.TORRENT)) }
        }
        val before = dev.asfakul.yumeiro.online.StreamAddons.registered
        try {
            dev.asfakul.yumeiro.online.StreamAddons.registered = listOf(addon("byId", true), addon("byTitle", false))
            val events = dev.asfakul.yumeiro.online.StreamAddons.withAddons(ctx, detail, ep, kotlinx.coroutines.flow.flowOf(dev.asfakul.yumeiro.online.LinkEvent.Done(false))).toList()
            assertEquals(listOf("byTitle"), asked.toList())
            assertTrue(events.any { it is dev.asfakul.yumeiro.online.LinkEvent.Skipped && it.url == "magnet:?xt=urn:btih:A" })
        } finally { dev.asfakul.yumeiro.online.StreamAddons.registered = before }
    }
}
