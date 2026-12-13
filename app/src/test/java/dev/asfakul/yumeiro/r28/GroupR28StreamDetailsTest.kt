/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r28

import com.lagradost.cloudstream3.Actor
import com.lagradost.cloudstream3.ActorData
import com.lagradost.cloudstream3.ActorRole
import com.lagradost.cloudstream3.DubStatus
import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.LoadResponse.Companion.addAniListId
import com.lagradost.cloudstream3.LoadResponse.Companion.addMalId
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.NextAiring
import com.lagradost.cloudstream3.Score
import com.lagradost.cloudstream3.ShowStatus
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.addEpisodes
import com.lagradost.cloudstream3.newAnimeLoadResponse
import com.lagradost.cloudstream3.newAnimeSearchResponse
import com.lagradost.cloudstream3.newEpisode
import com.lagradost.cloudstream3.utils.ExtractorLink
import dev.asfakul.yumeiro.cache.OnlineCodec
import dev.asfakul.yumeiro.online.OnlineNextAiring
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.online.meta.DetailFacts
import dev.asfakul.yumeiro.online.meta.TitleFacts
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale
import java.util.TimeZone

/** R28 item 47: every field of a CloudStream answer is kept, cached and shown; production companies are read. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GroupR28StreamDetailsTest {
    private class Rich : MainAPI() {
        override var name = "R28 Rich"
        override var mainUrl = "https://rich.invalid"
        override val supportedTypes = setOf(TvType.Anime)
        override suspend fun load(url: String): LoadResponse = newAnimeLoadResponse("Rich Show", url, TvType.Anime) {
            engName = "Rich Show English"; japName = "リッチ"; synonyms = listOf("RS", "rich show")
            showStatus = ShowStatus.Ongoing
            nextAiring = NextAiring(episode = 4, unixTime = 1_900_000_000L, season = 1)
            logoUrl = "https://img.invalid/logo.png"
            tags = (1..60).map { "G$it" }
            addEpisodes(DubStatus.Subbed, (1..3).map { n -> newEpisode("$mainUrl/e$n", { episode = n; season = 1; date = 1_700_000_000_000L; score = Score.from10(8.5) }, false) })
            addEpisodes(DubStatus.Dubbed, (1..2).map { n -> newEpisode("$mainUrl/d$n", { episode = n; season = 1 }, false) })
            actors = (1..120).map { ActorData(Actor("Char $it"), ActorRole.Main, voiceActor = Actor("Voice $it", "https://img.invalid/v$it.jpg")) }
            recommendations = (1..100).map { newAnimeSearchResponse("Rec $it", "$mainUrl/r$it", TvType.Anime) }
            addMalId(5); addAniListId(6)
        }
        override suspend fun loadLinks(data: String, isCasting: Boolean, subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit) = false
        override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse? = null
    }

    private fun rich() = runBlocking { Rich().let { OnlineRepository.map(it, it.load("https://rich.invalid/t")) } }

    @Test fun everyFieldIsKept() {
        val d = rich()
        assertEquals("Ongoing", d.status)
        assertEquals(OnlineNextAiring(4, 1, 1_900_000_000L), d.nextAiring)
        assertEquals(listOf("Rich Show English", "リッチ", "RS"), d.altTitles)
        assertEquals("https://img.invalid/logo.png", d.logoUrl)
        assertTrue(d.syncIds.keys.map { it.lowercase() }.containsAll(listOf("mal", "anilist")))
        assertEquals(OnlineRepository.MAX_TAGS, d.tags.size)
        assertEquals(OnlineRepository.MAX_RECS, d.recommendations.size)
        assertEquals(OnlineRepository.MAX_CAST, d.cast.size)
        assertEquals("Voice 1", d.cast.first().voiceActor)
        assertEquals("Main", d.cast.first().role)
        val e = d.episodes.getValue("Sub").first()
        assertEquals(1_700_000_000_000L, e.date)
        assertEquals(8.5, e.score!!, 0.01)
    }

    @Test fun theCacheKeepsEveryFieldAndOldEntriesReload() {
        val d = rich()
        val back = OnlineCodec.detail(OnlineCodec.detail(d))!!
        assertEquals(d.status, back.status); assertEquals(d.nextAiring, back.nextAiring); assertEquals(d.altTitles, back.altTitles)
        assertEquals(d.logoUrl, back.logoUrl); assertEquals(d.syncIds, back.syncIds); assertEquals(d.cast, back.cast)
        assertEquals(d.episodes, back.episodes)
        val old = JSONObject(OnlineCodec.detail(d)).apply { remove("v") }.toString()
        assertNull("a detail saved before R28-47 loads again", OnlineCodec.detail(old))
    }

    /** forkbycarl CACHE-ALL: the kept page keeps the episodes of every version (Sub and Dub), in order. */
    @Test fun theCacheKeepsEveryVersionsEpisodes() {
        fun ep(n: Int, v: String) = dev.asfakul.yumeiro.online.OnlineEpisode("$v-$n", "Episodio $n", 1, n, null, null, null)
        val d = rich().copy(episodes = linkedMapOf("Sub" to (1..12).map { ep(it, "sub") }, "Dub" to (1..8).map { ep(it, "dub") }))
        val back = OnlineCodec.detail(OnlineCodec.detail(d))!!
        assertEquals(setOf("Sub", "Dub"), back.episodes.keys)
        assertEquals(d.episodes.getValue("Sub"), back.episodes.getValue("Sub"))
        assertEquals(d.episodes.getValue("Dub"), back.episodes.getValue("Dub"))
    }

    @Test fun aboutRowsShowTheSourcesOwnFacts() {
        val d = rich()
        val rows = DetailFacts.rows(d, nowMs = 1_899_000_000_000L).toMap()
        assertEquals("Ongoing", rows["Status"])
        assertTrue(rows["Next episode"]!!.startsWith("Episode S1E4"))
        assertTrue(rows["Next episode"]!!.endsWith("in 11 days"))
        assertEquals("Rich Show English · リッチ · RS", rows["Also known as"])
        assertEquals("Sub 3 · Dub 2", rows["Episodes"])
        assertEquals("Sub, Dub", rows["Audio"])
        // the CloudStream library's addMalId also files the id under Simkl, which looks titles up by MAL id
        assertEquals("MyAnimeList, AniList, Simkl", rows["Listed on"])
        assertEquals("R28 Rich", rows["Source"])
        assertNull("a past episode is not 'next'", DetailFacts.nextAiringText(OnlineNextAiring(1, null, 1_000L), 1_899_000_000_000L))
        val t = DetailFacts.nextAiringText(OnlineNextAiring(2, null, 1_700_000_000L), 1_700_000_000_000L - 3_600_000L * 5, Locale.UK, TimeZone.getTimeZone("UTC"))
        assertEquals("Episode E2 · Tue, 14 Nov, 22:13 · in 5 h", t)
        assertEquals("Coming soon", DetailFacts.statusLabel(d.copy(comingSoon = true)))
    }

    @Test fun productionCompaniesFromTmdbAniListAndWikidata() {
        val hub = TitleFacts.parseHubStudios("""{"companies":[{"name":"Toho Co., Ltd.","logo":"https://image.tmdb.org/t/p/w185/t.png"},{"name":"TV Tokyo","net":true},{"name":"Bad","logo":"http://x"}]}""")
        assertEquals(listOf("Toho Co., Ltd.", "TV Tokyo", "Bad"), hub.map { it.name })
        assertEquals("https://image.tmdb.org/t/p/w185/t.png", hub[0].logo); assertTrue(hub[1].network); assertNull("only https logos", hub[2].logo)
        val al = TitleFacts.parseAniListStudios("""{"Media":{"studios":{"edges":[{"isMain":false,"node":{"name":"Aniplex","isAnimationStudio":false}},{"isMain":true,"node":{"name":"Madhouse","isAnimationStudio":true}}]}}}""")
        assertEquals(listOf("Madhouse", "Aniplex"), al.map { it.name })
        val merged = TitleFacts.production(TitleFacts.Facts(studios = hub + al, companies = listOf("TOHO", "Kadokawa"), network = "TV Tokyo"))
        assertEquals("the same studio from two sources is one plate", listOf("Toho Co., Ltd.", "TV Tokyo", "Bad", "Madhouse", "Aniplex", "Kadokawa"), merged.map { it.name })
        assertEquals("toho", TitleFacts.studioKey("Toho Co., Ltd."))
        assertTrue(TitleFacts.production(TitleFacts.Facts()).isEmpty())
    }

    @Test fun companiesAreLoadedThroughTheHooks() = runBlocking {
        TitleFacts.hubGet = { p -> if (p == "/title?type=tv&id=77") """{"companies":[{"name":"MAPPA"}]}""" else null }
        TitleFacts.aniList = { _, v -> if (v.optInt("mal") == 31) JSONObject("""{"Media":{"studios":{"edges":[{"isMain":true,"node":{"name":"Wit Studio"}}]}}}""") else null }
        assertEquals(listOf("MAPPA"), TitleFacts.hubStudios(77, tv = true).map { it.name })
        assertEquals(listOf("Wit Studio"), TitleFacts.aniListStudios(null, 31).map { it.name })
        assertTrue(TitleFacts.hubStudios(78, tv = false).isEmpty())
    }
}
