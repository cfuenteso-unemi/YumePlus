/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.wwe

import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.TvSeriesLoadResponse
import com.lagradost.cloudstream3.utils.ExtractorLink
import dev.asfakul.yumeiro.FeatureFlags
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.online.OnlineRow
import dev.asfakul.yumeiro.ui.screens.online.YumixFeed
import dev.asfakul.yumeiro.youtube.YouTube
import dev.asfakul.yumeiro.youtube.YtItem
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 22-Dec item 39: Yumeiro WWE, the built-in WWE page from WWE's own free YouTube channels. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class R72WweTest {
    private fun card(id: String, title: String, count: Long = 12) =
        YouTube.YtPlaylistCard("https://www.youtube.com/playlist?list=PLwwe$id", title, "https://i.ytimg.com/$id.jpg", count, "WWE Vault")
    private val vault = listOf(
        card("FULLMATCH01", "FULL MATCHES | WWE Vault"),
        card("WMANIA0001", "WrestleMania moments"),
        card("RAWCLASSIC1", "Monday Night Raw classics"),
        card("SMACK00001", "SmackDown 2003"),
        card("DOCS000001", "WWE Untold"),
        card("OTHER00001", "Superstar entrances"),
        card("SHORTS0001", "Vault #shorts"),
        card("PODCAST001", "WWE Vault podcast"),
        card("SINGLE0001", "One video", count = 1),
    )
    private val wcw = listOf(card("WCWNITRO01", "Nitro: the best of 1997"), card("STARRCADE1", "Starrcade"))
    private fun v(id: String, title: String, sec: Long, live: Boolean = false, vertical: Boolean = false) =
        YtItem(id = id, url = "https://www.youtube.com/watch?v=$id", title = title, channel = "WWE Vault", durationSec = sec, live = live, vertical = vertical)
    private val api = YumeiroWweProvider(
        playlists = { url -> when { WweRules.VAULT_ID in url -> vault; WweRules.WCW_ID in url -> wcw; else -> emptyList() } },
        episodes = { _ -> "FULL MATCHES" to listOf(v("aaaaaaaaaa1", "FULL MATCH: Rock vs. Austin", 22 * 60), v("aaaaaaaaaa2", "Clip", 40), v("aaaaaaaaaa3", "Short", 200, vertical = true), v("aaaaaaaaaa4", "Live now", 0, live = true)) },
    )

    @Before fun clear() = YumeiroWweProvider.resetForTests()

    @Test fun onByDefaultOnlyWweOwnChannels() {
        assertTrue(FeatureFlags.Flag.OFFICIAL_WWE.default)
        assertEquals(setOf(WweRules.WWE_ID, WweRules.VAULT_ID, WweRules.WCW_ID, WweRules.NXT_ID), YumeiroWweProvider.CHANNELS.map { it.id }.toSet())
        assertTrue(YumeiroWweProvider.CHANNELS.all { it.id.startsWith("UC") && it.id.length == 24 })
    }

    @Test fun everyPlaylistGoesOnItsShelf() {
        val v = WweRules.VAULT_ID
        assertEquals(WweShelf.FULL, WweRules.shelfOf("FULL MATCHES | WWE Vault", v))
        assertEquals(WweShelf.PLE, WweRules.shelfOf("WrestleMania moments", v))
        assertEquals(WweShelf.PLE, WweRules.shelfOf("Royal Rumble 2002", WweRules.WWE_ID))
        assertEquals(WweShelf.RAW, WweRules.shelfOf("Monday Night Raw classics", v))
        assertEquals(WweShelf.SMACKDOWN, WweRules.shelfOf("SmackDown 2003", v))
        assertEquals(WweShelf.NXT, WweRules.shelfOf("NXT Deadline", WweRules.WWE_ID))
        assertEquals("the NXT channel's own playlists are NXT", WweShelf.NXT, WweRules.shelfOf("Breakout stars", WweRules.NXT_ID))
        assertEquals(WweShelf.DOCS, WweRules.shelfOf("WWE Untold", v))
        assertEquals(WweShelf.WCW, WweRules.shelfOf("Nitro: 1997", WweRules.WCW_ID))
        assertEquals(WweShelf.VAULT, WweRules.shelfOf("Superstar entrances", v))
        assertNull("Shorts are not a title", WweRules.shelfOf("Vault #shorts", v))
        assertNull(WweRules.shelfOf("WWE Vault podcast", v))
        assertNull("the main channel's odds and ends stay out", WweRules.shelfOf("Superstar vlogs", WweRules.WWE_ID))
        assertNull("Raw Deal is not Raw only by luck", WweRules.shelfOf("WWE 2K gaming", WweRules.WWE_ID))
    }

    @Test fun homeHasAMegaArchiveRowThenOneShelfPerKind() = runBlocking<Unit> {
        assertEquals(listOf(YumeiroWweProvider.ALL) + WweShelf.entries.map { it.name }, api.mainPage.map { it.data })
        val mix = api.getMainPage(1, MainPageRequest("WWE Mega Archive", YumeiroWweProvider.ALL, false)).items.first().list
        // One per shelf in turn: FULL, PLE, RAW, SMACKDOWN, DOCS, WCW (Nitro), VAULT, then the rest.
        assertEquals(listOf("FULL MATCHES", "WrestleMania moments", "Monday Night Raw classics", "SmackDown 2003", "WWE Untold", "Nitro: the best of 1997", "Superstar entrances", "Starrcade"), mix.map { it.name })
        assertTrue("ids are ours", mix.all { it.url.startsWith("wwe:pl:PLwwe") })
        val raw = api.getMainPage(1, MainPageRequest("WWE · Raw", WweShelf.RAW.name, false)).items.first().list
        assertEquals(listOf("Monday Night Raw classics"), raw.map { it.name })
        assertEquals(listOf("Starrcade"), api.search("starrcade", 1).items.map { it.name })
    }

    @Test fun aTitlePlaysTheMatchesNotClipsShortsOrLive() = runBlocking<Unit> {
        val r = api.load("wwe:pl:PLwweFULLMATCH01") as TvSeriesLoadResponse
        assertEquals(listOf("wwe:v:aaaaaaaaaa1"), r.episodes.map { it.data })
        val links = mutableListOf<ExtractorLink>()
        assertTrue(api.loadLinks("wwe:v:aaaaaaaaaa1", false, {}) { links += it })
        assertEquals("https://www.youtube.com/watch?v=aaaaaaaaaa1", links.single().url)
        assertTrue(!api.loadLinks("https://evil.example/x", false, {}) { links += it })
        assertNull(WweRules.playlistOf("wwe:pl:../../etc"))
    }

    @Test fun wweHasItsOwnChipInYumix() {
        fun item(n: String) = OnlineItem(name = n, url = "wwe:pl:PL$n", api = "Yumeiro WWE", posterUrl = null)
        val rows = listOf("Yumeiro WWE" to listOf(OnlineRow("Yumeiro WWE", "WWE · Raw", (1..5).map { item("r$it") })))
        val cats = YumixFeed.categories(rows).toMap()
        assertEquals(5, cats[YumixFeed.Category.WWE]?.size)
    }
}
