/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.websites

import dev.asfakul.yumeiro.sources.websites.SiteDooPlay
import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** r59 item 33b: DooPlay pages (markup as mlfbd.best served it on 18 Dec 2026). Live play: R57Item33bWebsitesDeviceTest. */
class SiteDooPlayTest {
    private val page = "https://mlfbd.best/index.php/movies/deadpool-2016/"
    private val html = """
        <script id="dt_main_ajax-js-extra">var dtAjax={"url":"\/wp-admin\/admin-ajax.php","player_api":"https:\/\/mlfbd.best\/wp-json\/dooplayer\/v2\/","play_ajaxmd":"1","play_method":"admin_ajax"};</script>
        <div id='playeroptions' class='options'><ul id='playeroptionsul' class='ajax_mode'>
        <li id='player-option-trailer' class='dooplay_player_option' data-post='276' data-type='movie' data-nume='trailer'><span class='title'>Watch trailer</span></li>
        <li id='player-option-1' class='dooplay_player_option' data-type='movie' data-post='276' data-nume='1'><span class='title'>Server 1</span></li>
        <li id='player-option-2' class='dooplay_player_option' data-type='tv' data-post='276' data-nume='2'></li>
        </ul></div>
    """.trimIndent()

    @Test fun optionsSkipTheTrailer() {
        val o = SiteDooPlay.options(Jsoup.parse(html, page))
        assertEquals(listOf("1", "2"), o.map { it.nume })
        assertEquals("Server 1", o[0].label)
        assertEquals("Server 2", o[1].label)
        assertEquals("tv", o[1].type)
    }

    @Test fun endpointsFromTheThemeScript() {
        val e = SiteDooPlay.endpoints(html, page)
        assertEquals("https://mlfbd.best/wp-admin/admin-ajax.php", e.ajax)
        assertEquals("https://mlfbd.best/wp-json/dooplayer/v2/", e.api)
        assertTrue("admin_ajax first", !e.restFirst)
        assertTrue(SiteDooPlay.endpoints(html.replace("admin_ajax", "wp_json"), page).restFirst)
    }

    @Test fun embedUrlOrIframe() {
        assertEquals("https://abyssplayer.com/hL4E8OPjo", SiteDooPlay.embed("""{"embed_url":"https:\/\/abyssplayer.com\/hL4E8OPjo","type":"iframe"}""", page))
        assertEquals("https://host.example/e/7", SiteDooPlay.embed("""{"embed_url":"<iframe src=\"https://host.example/e/7\" frameborder=0></iframe>","type":"iframe"}""", page))
        assertNull(SiteDooPlay.embed("""{"embed_url":"","type":false}""", page))
        assertNull(SiteDooPlay.embed("<html>One moment, please</html>", page))
        assertNull(SiteDooPlay.embed("""{"embed_url":"javascript:alert(1)"}""", page))
    }
}
