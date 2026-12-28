/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.websites

import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.jsoup.Jsoup
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * r62 item 2A: the validator decides before a website is added, with one verdict and its reason. A small site on a
 * local server stands in for the real ones (WordPress cards, a title page with or without a player); nothing here
 * names a real site.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SiteValidatorTest {
    private lateinit var server: MockWebServer
    private val pages = HashMap<String, Pair<Int, String>>()

    @Before fun setUp() {
        SiteHttp.PageCache.clear()
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val (code, body) = pages[request.url.encodedPath] ?: (404 to "<html><title>Not found</title></html>")
                return MockResponse.Builder().code(code).addHeader("Content-Type", "text/html; charset=utf-8").body(body).build()
            }
        }
        server.start()
    }

    @After fun tearDown() { server.close(); SiteHttp.PageCache.clear() }

    private val base get() = server.url("/").toString()

    private fun card(slug: String, title: String) = """
        <div class="file-item"><a href="$base$slug/" title="$title" class="title movie-link">
        <img src="https://img.example.org/$slug.jpg" alt="$title"/></a>
        <p><a href="$base$slug/" class="title movie-link">$title</a></p></div>
    """

    private fun home() = """
        <html><head><meta name="generator" content="WordPress 7.2"/><meta property="og:site_name" content="Mock Movies"/></head><body>
        <form action="$base" method="get"><input type="search" name="s"/></form>
        ${card("dune-part-three-2026", "Dune Part Three (2026)")}${card("sigma-2026", "Sigma (2026) Bengali")}
        ${card("ramayana-2026", "Ramayana (2026) Hindi")}${card("avengers-doomsday-2026", "Avengers Doomsday (2026)")}
        ${card("thunder-2026", "Thunder Strikes (2026)")}
        </body></html>
    """

    private fun titlePage(player: String) = "<html><head><title>Dune</title></head><body><h1>Dune Part Three (2026)</h1>$player</body></html>"

    private fun serveSite(player: String) {
        pages["/"] = 200 to home()
        listOf("dune-part-three-2026", "sigma-2026", "ramayana-2026", "avengers-doomsday-2026", "thunder-2026")
            .forEach { pages["/$it/"] = 200 to titlePage(player) }
    }

    @Test fun a_videoSiteWithAPlayerFramePasses() {
        serveSite("""<iframe src="https://player.example-host.net/embed/abc123" allowfullscreen></iframe>""")
        val v = runBlocking { SiteValidator.check(base) }
        assertTrue(v.summary, v.ok)
        assertTrue(v.summary, v.summary.startsWith("PASS"))
        assertEquals(SiteValidator.Outcome.PASS, v.lines.first { it.check == SiteValidator.Check.PLAYER }.outcome)
        assertNotNull("a passing verdict carries the profile that is kept", v.profile)
    }

    @Test fun b_titlesWithoutAnyPlayerFailWithTheReason() {
        serveSite("<p>A great film. Coming soon.</p>")
        val v = runBlocking { SiteValidator.check(base) }
        assertFalse(v.summary, v.ok)
        assertTrue(v.summary, v.summary.startsWith("FAIL:PLAYER"))
        assertEquals(SiteValidator.noPlayer, v.reason)
    }

    @Test fun b2_oneTitleWithoutAPlayerDoesNotTurnTheSiteDown() {
        // A teaser / download-only post at the top of the home page (R62 device run 51985823281: a working site was
        // turned down because only its first title page was read). The next title page has the player.
        serveSite("""<iframe src="https://player.example-host.net/embed/abc123" allowfullscreen></iframe>""")
        pages["/dune-part-three-2026/"] = 200 to titlePage("<p>Teaser only. Coming soon.</p>")
        val v = runBlocking { SiteValidator.check(base) }
        assertTrue(v.summary, v.ok)
        assertEquals(SiteValidator.Outcome.PASS, v.lines.first { it.check == SiteValidator.Check.PLAYER }.outcome)
    }

    @Test fun c_aPageWithoutTitlesFailsAtTitles() {
        pages["/"] = 200 to "<html><head><title>Example Domain</title></head><body><h1>Example Domain</h1><p>For examples.</p><a href=\"https://iana.org/\">More</a></body></html>"
        val v = runBlocking { SiteValidator.check(base) }
        assertFalse(v.ok)
        assertTrue(v.summary, v.summary.startsWith("FAIL:TITLES"))
        assertEquals(SiteReader.reason(SiteProbe.Why.NO_TITLES), v.reason)
    }

    @Test fun d_aSignInWallSaysSo() {
        pages["/"] = 200 to """<html><head><title>Member Login</title></head><body><form action="/login" method="post">
            <input name="user"/><input type="password" name="pass"/><button>Sign in</button></form></body></html>"""
        val v = runBlocking { SiteValidator.check(base) }
        assertFalse(v.ok)
        assertEquals(SiteValidator.loginWallReason, v.reason)
    }

    @Test fun e_aServerErrorIsUnreachable() {
        pages["/"] = 500 to "oops"
        val v = runBlocking { SiteValidator.check(base) }
        assertFalse(v.ok)
        assertTrue(v.summary, v.summary.startsWith("FAIL:REACHABLE"))
        assertTrue(v.reason, v.reason.startsWith(SiteValidator.unreachable))
    }

    @Test fun f_copyProtectedPlayerFails() {
        serveSite("""<script>navigator.requestMediaKeySystemAccess("com.widevine.alpha", cfg); var licenseUrl = "https://lic.example/wv";</script>""")
        val v = runBlocking { SiteValidator.check(base) }
        assertFalse(v.summary, v.ok)
    }

    @Test fun g_playerFactsAreReadFromThePage() {
        val page = "https://site.example/movie/x/"
        val frame = SiteValidator.playerFacts("""<iframe src="https://host.example/e/1"></iframe>""", page)
        assertTrue(frame.any); assertTrue(frame.players >= 1)
        val script = SiteValidator.playerFacts("""<div id="p"></div><script>jwplayer("p").setup({"file":"https://cdn.example/v.m3u8"})</script>""", page)
        assertTrue("a player script counts", script.script)
        val doo = SiteValidator.playerFacts("""<ul><li class="dooplay_player_option" data-post="12" data-type="movie" data-nume="1"><span>Server 1</span></li></ul>""", page)
        assertTrue("a DooPlay server list counts", doo.dooplay && doo.any)
        val nothing = SiteValidator.playerFacts("""<a href="https://site.example/genre/action/">Action</a>""", page)
        assertFalse("links to the site's own pages are no player", nothing.any)
        val human = SiteValidator.playerFacts("""<div class="cf-turnstile" data-sitekey="x"></div>""", page)
        assertTrue(human.turnstile)
    }

    @Test fun h_playerLineOutcomes() {
        fun f(players: Int = 0, drm: Boolean = false, turnstile: Boolean = false) = SiteValidator.PlayerFacts(players, false, false, drm, turnstile, null)
        assertEquals(SiteValidator.Outcome.PASS, SiteValidator.playerLine(f(players = 2)).outcome)
        assertEquals(SiteValidator.Outcome.FAIL, SiteValidator.playerLine(f()).outcome)
        assertEquals(SiteValidator.Outcome.FAIL, SiteValidator.playerLine(null).outcome)
        assertEquals(SiteValidator.Outcome.FAIL, SiteValidator.playerLine(f(drm = true)).outcome)
        assertEquals(SiteValidator.Outcome.WARN, SiteValidator.playerLine(f(players = 1, drm = true)).outcome)
        // A per-play human check (Turnstile) is a warning: the site is added and says why some titles may not play.
        assertEquals(SiteValidator.Outcome.WARN, SiteValidator.playerLine(f(turnstile = true)).outcome)
        assertEquals(SiteValidator.humanCheck, SiteValidator.playerLine(f(players = 1, turnstile = true)).detail)
    }

    @Test fun i_loginWallNeedsAPasswordAndNoTitles() {
        val login = Jsoup.parse("""<title>Login</title><form><input type="password"/></form>""", "https://m.example/login")
        assertTrue(SiteValidator.loginWall(login, 0))
        assertFalse("a site with titles and a sign-in box in its menu is no wall", SiteValidator.loginWall(login, 12))
        val plain = Jsoup.parse("""<title>Movies</title><form><input type="search"/></form>""", "https://m.example/")
        assertFalse(SiteValidator.loginWall(plain, 0))
    }

    @Test fun j_verdictSummaryAndWarnings() {
        val p = SiteProbe.Profile(base = "https://m.example", name = "M", kind = SiteProbe.Kind.WORDPRESS)
        val warn = SiteValidator.Verdict(
            listOf(
                SiteValidator.Line(SiteValidator.Check.REACHABLE, SiteValidator.Outcome.PASS, ""),
                SiteValidator.Line(SiteValidator.Check.SEARCH, SiteValidator.Outcome.WARN, SiteValidator.noSearch),
            ),
            p,
        )
        assertTrue(warn.ok)
        assertEquals("PASS [REACHABLE=PASS SEARCH=WARN]", warn.summary)
        assertEquals("an added site's warnings are its notes", SiteValidator.noSearch, warn.reason)
        val failed = SiteValidator.Verdict(listOf(SiteValidator.homeLine(java.io.IOException("HTTP 503"))), null)
        assertFalse(failed.ok)
        assertTrue(failed.summary, failed.summary.startsWith("FAIL:REACHABLE"))
        assertTrue(failed.reason, failed.reason.contains("HTTP 503"))
    }

    @Test fun l_aPageIsReadOnceThenServedFromTheShortCache() {
        serveSite("""<iframe src="https://player.example-host.net/embed/abc123"></iframe>""")
        val url = server.url("/sigma-2026/").toString()
        val before = server.requestCount
        runBlocking { SiteHttp.page(url, null); SiteHttp.page(url, null) }
        assertEquals("the same page twice in a row is one request", before + 1, server.requestCount)
        SiteHttp.PageCache.clear()
        runBlocking { SiteHttp.page(url, null) }
        assertEquals("cleared (a fresh re-extract) reads the site again", before + 2, server.requestCount)
        assertNull("kept pages expire", SiteHttp.PageCache.get(url, System.currentTimeMillis() + SiteHttp.PageCache.TTL_MS + 1))
        pages["/gone/"] = 403 to "blocked"
        val gone = server.url("/gone/").toString()
        runBlocking { SiteHttp.page(gone, null) }
        assertNull("a refused page is never kept", SiteHttp.PageCache.get(gone))
    }

    @Test fun k_originKeepsASitesOwnPort() {
        assertEquals("http://127.0.0.1:8080", SiteText.origin("http://127.0.0.1:8080/movie/x/"))
        assertEquals("https://www.site.tld", SiteText.origin("https://www.site.tld/a/b"))
        assertEquals("https://www.site.tld", SiteText.origin("https://www.site.tld:443/a"))
    }
}
