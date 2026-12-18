/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.websites

import dev.asfakul.yumeiro.sources.websites.SiteCards
import dev.asfakul.yumeiro.sources.websites.SitePages
import dev.asfakul.yumeiro.sources.websites.SitePaging
import dev.asfakul.yumeiro.sources.websites.SiteProbe
import dev.asfakul.yumeiro.sources.websites.SiteTraits
import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * r55 item 33: website sources beyond movie pages. Fixtures are small hand-written pages with the shapes found on
 * real sites in Dec 2026: a manga site (mangapill.com: chapter grid, lazy page pictures), a novel site
 * (novelfull.com: chapter list with ?page= pagination, chapter text block, /search?keyword=) and a drama site
 * (kissasian.cam: a series page that lists its episodes as plain links).
 */
class WebsiteMediaTest {
    private val manga = "https://manga.example.com"
    private val novel = "https://novel.example.com"
    private val drama = "https://drama.example.com"

    private fun mangaDetail(n: Int) = buildString {
        append("<html><head><title>Four Knights - Read Manga Online - MangaSite</title><meta property=\"og:site_name\" content=\"MangaSite\"/></head><body>")
        append("<nav><a href=\"/\">Home</a><a href=\"/chapters\">Recent Chapters</a><a href=\"/search\">Search</a></nav>")
        append("<h1>Four Knights of the Apocalypse</h1><p>Manga · Ongoing</p><div id=\"chapters\" class=\"grid\">")
        for (i in n downTo 1) append("<a class=\"border p-1\" href=\"/chapters/5343-10${i}000/four-knights-chapter-$i\" title=\" Four Knights Chapter $i\">Chapter $i</a>")
        append("</div><footer><a href=\"/privacy\">Privacy</a></footer></body></html>")
    }

    private val mangaChapter = buildString {
        append("<html><body><img src=\"/static/logo.png\" alt=\"logo\"/><h1>Chapter 264</h1><div class=\"pages\">")
        for (i in 1..20) append("<picture><img class=\"js-page\" data-src=\"https://cdn.example.org/m/10264000/$i.jpeg\" alt=\"Chapter 264 Page $i\" loading=\"lazy\"/></picture>")
        append("</div><a href=\"/chapters/5343-10265000/four-knights-chapter-265\">Next</a></body></html>")
    }

    private fun novelDetail(page: Int, last: Int) = buildString {
        append("<html><head><title>Read Martial Peak Novel Online Free - NovelSite</title><meta name=\"description\" content=\"Read web novel and light novel chapters free\"/></head><body>")
        append("<form class=\"navbar-form\" action=\"/search\" method=\"get\"><input type=\"search\" name=\"keyword\"/></form>")
        append("<h3 class=\"title\">Martial Peak</h3><div class=\"desc-text\"><p>The journey to the martial peak is a lonely one.</p></div>")
        append("<div id=\"list-chapter\"><ul class=\"list-chapter\">")
        for (i in (page - 1) * 50 + 1..page * 50) append("<li><a href=\"/martial-peak/chapter-$i-part-$i.html\" title=\"Chapter $i – Part $i\"><span class=\"chapter-text\">Chapter $i – Part $i</span></a></li>")
        append("</ul><ul class=\"pagination pagination-sm\"><li class=\"active\"><a href=\"/martial-peak.html\">1</a></li>")
        for (i in 2..7) append("<li><a href=\"/martial-peak.html?page=$i\">$i</a></li>")
        append("<li class=\"next\"><a href=\"/martial-peak.html?page=${page + 1}\">&gt;</a></li><li class=\"last\"><a href=\"/martial-peak.html?page=$last\">Last &raquo;</a></li></ul></div></body></html>")
    }

    private val novelChapter = """
        <html><body><div class="nav"><a href="/martial-peak.html">Martial Peak</a></div><h2>Chapter 1 – The servant who sweeps</h2>
        <div id="chapter-content" class="chapter-c"><p>Yang Kai swept the courtyard of the High Heaven Pavilion before dawn.</p>
        <p>He had done it for three years, and the elders had stopped seeing him.</p><p>That morning a black book fell from the sky.</p>
        <script>window.ads = 1;</script><div class="ads">Advertisement</div></div>
        <a id="next_chap" href="/martial-peak/chapter-2-part-2.html">Next Chapter</a><div class="comments"><p>Nice</p></div></body></html>
    """

    private val dramaSeries = buildString {
        append("<html><head><meta name=\"generator\" content=\"WordPress 6.8\"/><meta property=\"og:title\" content=\"Moon River (2026)\"/></head><body>")
        append("<nav><a href=\"/\">Home</a><a href=\"/category/korean-drama/\">Korean Drama</a></nav><h1>Moon River (2026)</h1><ul class=\"episodes\">")
        for (i in 6 downTo 1) append("<li><a href=\"$drama/moon-river-2026-episode-$i/\">Moon River (2026) Episode $i</a></li>")
        append("</ul><div class=\"related\"><a href=\"$drama/other-show-2025/\">Other Show (2025)</a></div></body></html>")
    }

    @Test fun a_mangaChaptersAndPages() {
        val doc = Jsoup.parse(mangaDetail(266), "$manga/manga/5343/four-knights")
        val chapters = SitePages.numbered(doc, doc.location())
        assertEquals(266, chapters.size)
        assertEquals(266f, chapters.first().number)
        assertTrue("menu links are not chapters", chapters.none { it.url.endsWith("/chapters") })
        val pages = SitePages.images(Jsoup.parse(mangaChapter, "$manga/chapters/5343-10264000/four-knights-chapter-264"))
        assertEquals(20, pages.size)
        assertEquals("lazy pictures, in reading order, not the logo", "https://cdn.example.org/m/10264000/1.jpeg", pages.first())
    }

    @Test fun b_novelChaptersPaginationAndText() {
        val doc = Jsoup.parse(novelDetail(1, 123), "$novel/martial-peak.html")
        val chapters = SitePages.numbered(doc, doc.location())
        assertEquals(50, chapters.size)
        assertEquals(1f, chapters.first().number)
        val (last, link) = SitePaging.lastPage(doc, doc.location())
        assertEquals(123, last)
        assertEquals("$novel/martial-peak.html?page=7", link?.let { SitePaging.pageOf(it, 7) })
        assertEquals("$novel/martial-peak.html?page=2", SitePaging.next(doc, doc.location(), 1))
        val text = SitePages.text(Jsoup.parse(novelChapter, "$novel/martial-peak/chapter-1-part-1.html"))
        assertNotNull(text)
        assertTrue(text!!, text.contains("Yang Kai swept") && text.contains("black book"))
        assertFalse("no scripts, ads or comments in the story", text.contains("window.ads") || text.contains("Advertisement") || text.contains("Nice"))
    }

    @Test fun c_seriesEpisodesFromPlainLinks() {
        val doc = Jsoup.parse(dramaSeries, "$drama/moon-river-2026/")
        val eps = SitePages.numbered(doc, doc.location())
        assertEquals(listOf(6f, 5f, 4f, 3f, 2f, 1f), eps.map { it.number })
        assertTrue(eps.none { "other-show" in it.url })
    }

    @Test fun d_seriesCardsPointAtTheSeriesNotAChapter() {
        val home = buildString {
            append("<html><body><div class=\"grid\">")
            for (t in listOf("Blue Lock", "Kagurabachi", "Sakamoto Days", "Dandadan")) {
                val slug = t.lowercase().replace(' ', '-')
                append("<div class=\"item\"><a href=\"/manga/1/$slug\"><img data-src=\"https://cdn.example.org/$slug.jpg\" alt=\"$t\"/></a>")
                append("<a href=\"/manga/1/$slug\">$t</a><a href=\"/chapters/1-10300000/$slug-chapter-300\">Chapter 300</a></div>")
            }
            append("</div></body></html>")
        }
        val cards = SiteCards.parse(home, "$manga/", series = true)
        assertEquals(cards.map { it.url }.toString(), 4, cards.size)
        assertTrue(cards.map { it.url }.toString(), cards.all { "/manga/" in it.url })
    }

    @Test fun e_whatKindOfSite() {
        assertEquals(SiteProbe.Media.MANGA, SiteTraits.mediaOf(Jsoup.parse(mangaDetail(3))))
        assertEquals(SiteProbe.Media.NOVEL, SiteTraits.mediaOf(Jsoup.parse(novelDetail(1, 2))))
        val movies = "<html><head><title>Watch Movies and TV Series Online</title><meta property=\"og:site_name\" content=\"Movie Hub\"/></head><body></body></html>"
        assertEquals(SiteProbe.Media.VIDEO, SiteTraits.mediaOf(Jsoup.parse(movies)))
    }

    @Test fun f_searchCandidatesAndScriptOnlyPages() {
        val c = SiteProbe.searchCandidates(novelDetail(1, 2), "$novel/")
        assertEquals("the site's own search form comes first", "$novel/search?keyword=%s", c.first())
        val spa = "<html><head><script src=\"/assets/app.4f2a.js\"></script></head><body><div id=\"root\"></div><noscript>You need to enable JavaScript to run this app.</noscript></body></html>"
        assertTrue(SiteTraits.scriptOnly(spa))
        assertFalse(SiteTraits.scriptOnly(mangaDetail(3)))
        assertNull(SitePages.numberIn("Privacy"))
        assertEquals(12.5f, SitePages.numberIn("Chapter 12.5"))
    }

    @Test fun g_copyProtectedPlayerIsNamed() {
        val widevine = "<html><body><div id=\"player\"></div><script>player.setup({file:'/v/1.mpd',drm:{'com.widevine.alpha':{url:'https://lic.example.com/wv'}}})</script></body></html>"
        val licence = "<script>var cfg = { \"licenseUrl\": \"https://lic.example.com\" };</script>"
        val plain = "<html><body><iframe src=\"https://player.example.com/e/abc\"></iframe><video src=\"/v/1.mp4\"></video><p>Watch now, no DRM talk here: playUrl = '/v/1.m3u8'</p></body></html>"
        assertTrue(SiteTraits.drm(widevine))
        assertTrue(SiteTraits.drm(licence))
        assertFalse("an ordinary player page isn't copy-protected", SiteTraits.drm(plain))
        assertFalse(SiteTraits.drm(mangaDetail(3)))
    }
}
