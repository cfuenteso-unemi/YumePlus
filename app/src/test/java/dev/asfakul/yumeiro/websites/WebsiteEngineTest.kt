/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.websites

import dev.asfakul.yumeiro.sources.websites.SiteCards
import dev.asfakul.yumeiro.sources.websites.SiteDetail
import dev.asfakul.yumeiro.sources.websites.SiteLinks
import dev.asfakul.yumeiro.sources.websites.SitePages
import dev.asfakul.yumeiro.sources.websites.SiteProbe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r54 item 33: the website engine reads a site the way its pages are built. Fixtures are small
 * hand-written pages with the shapes found on a WordPress movie site (emwbd.site, Dec 2026):
 * lazy posters in data-src, an episode grid, a player frame, a download page with onclick hosts.
 */
class WebsiteEngineTest {
    private val base = "https://www.example-movies.site/"

    private fun card(slug: String, title: String) = """
        <div class="file-item"><a href="${base}$slug/" title="$title" class="title movie-link">
        <img src="${base}wp-content/themes/x/images/loader/load.svg" data-src="https://img.example.org/$slug.jpg" alt="$title" class="lazy"/></a>
        <p><a href="${base}$slug/" class="title movie-link">${title.take(12)}...</a></p></div>
    """

    private val home = """
        <html><head><meta name="generator" content="WordPress 7.2"/><meta property="og:site_name" content="Example Movies"/>
        <link rel="stylesheet" href="${base}wp-content/themes/x/style.css"/></head><body>
        <header><nav><a href="$base">Home</a><a href="${base}category/bollywood/">Bollywood</a><a href="${base}genre/action/">Action</a>
        <a href="${base}contact-us/">Contact</a><a href="https://t.me/examplechannel">Telegram</a></nav>
        <form action="$base" method="get"><input type="search" name="s"/></form></header>
        ${card("dune-part-three-2026", "Dune: Part Three (2026) English")}${card("sigma-2026", "Sigma (2026) Bengali")}
        ${card("dear-90s-2026-s01", "Dear 90s (2026) S01 Ep 1-18")}${card("avengers-doomsday-2026", "Avengers: Doomsday (2026)")}
        ${card("ramayana-2026", "Ramayana (2026) Hindi")}
        <a class="next page-numbers" href="${base}page/2/">Next</a></body></html>
    """

    @Test fun a_cardsFromAWordPressFrontPage() {
        val cards = SiteCards.parse(home, base)
        assertEquals(cards.map { it.title }.toString(), 5, cards.size)
        assertEquals("Dune: Part Three (2026) English", cards[0].title)
        assertEquals("the lazy poster, not the loader picture", "https://img.example.org/dune-part-three-2026.jpg", cards[0].poster)
        assertTrue("menu pages are not titles", cards.none { "contact" in it.url || "category" in it.url })
    }

    @Test fun b_probeMakesAProfile() {
        val r = SiteProbe.probe(home, base)
        assertTrue(r.toString(), r is SiteProbe.Result.Ok)
        val p = (r as SiteProbe.Result.Ok).profile
        assertEquals("https://www.example-movies.site", p.base)
        assertEquals("Example Movies", p.name)
        assertEquals(SiteProbe.Kind.WORDPRESS, p.kind)
        assertEquals("https://www.example-movies.site/?s=dune", SiteProbe.searchUrl(p, "dune"))
        assertEquals(listOf("Bollywood", "Action"), p.groups.map { it.name })
        assertEquals("https://www.example-movies.site/page/2/", SiteProbe.pageUrl(p, p.base + "/", 2))
        // The site answered without "www." while its menu links keep it (emwbd.site, run 50036340237).
        val bare = (SiteProbe.probe(home, "https://example-movies.site/") as SiteProbe.Result.Ok).profile
        assertEquals(listOf("Bollywood", "Action"), bare.groups.map { it.name })
    }

    @Test fun c_notASite() {
        val cf = "<html><head><title>Just a moment...</title></head><body><div id=\"challenge-running\"></div><script src=\"/cdn-cgi/challenge-platform/h/b/orchestrate/jsch/v1\"></script></body></html>"
        assertEquals(SiteProbe.Result.NotASite(SiteProbe.Why.BROWSER_CHECK), SiteProbe.probe(cf, base))
        val blog = "<html><body><h1>My blog</h1><p>Hello</p><a href=\"${base}about/\">About</a></body></html>"
        assertEquals(SiteProbe.Result.NotASite(SiteProbe.Why.NO_TITLES), SiteProbe.probe(blog, base))
    }

    private val movie = """
        <html><head><meta property="og:title" content="Dune: Part Three (2026) English"/><meta property="og:image" content="https://img.example.org/dune.jpg"/></head><body>
        <a href="$base">Home</a><a href="https://t.me/examplechannel">Join Telegram</a>
        <iframe src="https://ecloud.example.net/stream?id=HFSoLs&embed=true" title="Watch Online Video"></iframe>
        <a href="https://ecloud.example.net/file?id=HFSoLs">Download [1080p • 2.77 GB]</a>
        <a href="https://ecloud.example.net/file?id=da6Kl5">Download [480p • 656 MB]</a>
        <a href="${base}how-to-download/">How to download</a></body></html>
    """

    @Test fun d_playerLinksOfAMovie() {
        val links = SiteLinks.of(movie, base + "dune/")
        assertEquals("the player frame first", "https://ecloud.example.net/stream?id=HFSoLs&embed=true", links.first().url)
        assertTrue(links.first().frame)
        assertTrue(links.any { it.url.endsWith("file?id=HFSoLs") && it.quality == 1080 })
        assertTrue("no telegram, no home page", links.none { "t.me" in it.url || it.url == base })
        val d = SiteDetail.parse(movie, base + "dune/")
        assertEquals("Dune: Part Three (2026) English", d.title)
        assertEquals(2026, d.year)
        assertTrue("a movie has no episodes", d.episodes.isEmpty())
    }

    @Test fun e_episodesOfASeries() {
        val boxes = (18 downTo 1).joinToString("") { n ->
            "<div class=\"episode-box\"><h3 class=\"episode-box-title\">Episode $n</h3><div class=\"episode-box-buttons\">" +
                "<a href=\"https://ecloud.example.net/file?id=ep$n\">Download [720p]</a><a href=\"https://ecloud.example.net/stream?id=ep$n\">Watch Online</a></div></div>"
        }
        val html = "<html><head><meta property=\"og:title\" content=\"Dear 90s (2026) S01\"/></head><body><div class=\"episode-grid\">$boxes</div></body></html>"
        val eps = SiteDetail.parse(html, base + "dear-90s/").episodes
        assertEquals((1..18).toList(), eps.map { it.number }.sorted())
        val e18 = eps.single { it.number == 18 }
        assertEquals(setOf("https://ecloud.example.net/file?id=ep18", "https://ecloud.example.net/stream?id=ep18"), e18.links.map { it.url }.toSet())
    }

    @Test fun f_hostsOfADownloadPage() {
        val html = """
            <html><body><script>var servers = {"abyss":"https:\/\/abyss.example.com\/UZOGhtr-M"};</script>
            <button onclick="window.open('https://smoothpre.com/file/9td03kjtk2lg','_blank')">Earnvids Stream</button>
            <button onclick="location.href='https://lulustream.com/0ex85fvnwgjs.html'">Luluvido Watch Online</button>
            <a href="https://vidara.so/v/de154aa39085">Vidara Watch Online</a>
            <a href="https://facebook.com/share?u=x">Share</a></body></html>
        """
        val urls = SiteLinks.of(html, "https://ecloud.example.net/download.php?id=x").map { it.url }
        for (u in listOf("https://lulustream.com/0ex85fvnwgjs.html", "https://vidara.so/v/de154aa39085", "https://abyss.example.com/UZOGhtr-M")) assertTrue("$u in $urls", u in urls)
        assertFalse("share buttons are not players", urls.any { "facebook" in it })
        assertTrue("a video file is media", SiteLinks.isMedia("https://cdn.example.org/a/b/master.m3u8?t=1"))
    }

    /** r56: a countdown page's own "/download.php" button is followed; a trailer is never the title's player. */
    @Test fun g_countdownButtonAndTrailer() {
        val countdown = """<html><body><a class="continue is-locked" href="/download.php?id=hEUBtl&amp;countdown_done=1"><span>Wait 5s</span></a>
            <a href="/about-us/">About</a><a href="/series/the-long-watch-2026/">The Long 2026</a></body></html>"""
        val urls = SiteLinks.of(countdown, "https://ecloud.example.net/file?id=hEUBtl").map { it.url }
        assertEquals(listOf("https://ecloud.example.net/download.php?id=hEUBtl&countdown_done=1"), urls)
        val series = """<html><body><a href="https://www.youtube.com/watch?v=RKhXw_LYbDA">Trailer</a>
            <a href="https://drama.example.org/show-episode-1/">Episode 1</a><a href="https://drama.example.org/show-episode-2/">Episode 2</a></body></html>"""
        val links = SiteLinks.of(series, "https://drama.example.org/series/show/")
        assertTrue("a trailer is not a player: $links", links.none { "youtube" in it.url })
        assertTrue("no frame on a series page", links.none { it.frame })
        val episode = """<html><body><iframe src="https://player.example.com/e/abc"></iframe><select class="mirror">
            <option value="">Select Server</option><option value="https://drama.example.org/show-episode-1/v/2/">Server 2</option>
            <option value="/show-episode-1/v/3/">Server 3</option></select></body></html>"""
        val servers = SiteLinks.of(episode, "https://drama.example.org/show-episode-1/").map { it.url }
        assertTrue("server picker: $servers", "https://drama.example.org/show-episode-1/v/2/" in servers && "https://drama.example.org/show-episode-1/v/3/" in servers)
    }

    /** r57 (TV24 run 50089710153): a movie under /series/ got 9 "episodes" from the sidebar; an embed page named .mp4 played as a file. */
    @Test fun h_oneTitleNeverBorrowsTheSidebar() {
        val movie = """<html><body><main><h1>Angkinin mo Ako (2026)</h1>
            <a href="https://drama.example.org/angkinin-mo-ako-2026/" title="Angkinin mo Ako (2026)">Angkinin mo Ako (2026)</a></main>
            <a href="https://drama.example.org/series/angkinin-mo-ako-2026/feed/">Feed</a>
            <aside><a href="https://drama.example.org/crash-season-2-episode-10/">Crash Season 2 Episode 10</a>
            <a href="https://drama.example.org/liao-zhai-episode-6/">Liao Zhai Episode 6</a>
            <a href="https://drama.example.org/nine-to-six-episode-7/">Nine to Six Episode 7</a></aside></body></html>"""
        val page = "https://drama.example.org/series/angkinin-mo-ako-2026/"
        val doc = org.jsoup.Jsoup.parse(movie, page)
        assertEquals(emptyList<SitePages.Numbered>(), SitePages.numbered(doc, page))
        assertEquals("https://drama.example.org/angkinin-mo-ako-2026/", SitePages.part(doc, page))
        val series = """<html><body><ul><li><a href="https://drama.example.org/cheer-up-episode-1/">Episode 1</a></li>
            <li><a href="https://drama.example.org/cheer-up-episode-2/">Episode 2</a></li></ul>
            <aside><a href="https://drama.example.org/liao-zhai-episode-6/">Liao Zhai Episode 6</a></aside></body></html>"""
        val sp = "https://drama.example.org/series/cheer-up/"
        val eps = SitePages.numbered(org.jsoup.Jsoup.parse(series, sp), sp).map { it.url }
        assertEquals(listOf("https://drama.example.org/cheer-up-episode-1/", "https://drama.example.org/cheer-up-episode-2/"), eps)
        assertEquals(null, SitePages.part(org.jsoup.Jsoup.parse(series, sp), sp))
        assertFalse(SiteLinks.isMedia("https://strcloud.in/e/dZ008XkVDdFgY1/A.LOVER.IN.THE.MORTAL.WORLD.E01.mp4"))
        assertTrue(SiteLinks.isMedia("https://cdn.example.net/videos/2026/show.e01.mp4?token=1"))
        assertTrue(SiteLinks.isMedia("https://s15.example.com/hls/ymStp8UIRSNk/master.m3u8"))
    }
}
