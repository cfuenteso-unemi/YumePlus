/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r31

import androidx.test.core.app.ApplicationProvider
import dev.asfakul.yumeiro.online.reddit.RedditPrefs
import dev.asfakul.yumeiro.online.reddit.RedditWeb
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** r31 §12 / r75 Q3: the reddit.com addresses the Reddit page opens in the browser, and the quick links it keeps. */
@RunWith(RobolectricTestRunner::class)
class GroupR31RedditTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()

    @After fun tearDown() { RedditWeb.base = RedditWeb.SITE; RedditPrefs.reset(ctx) }

    @Test fun namesInAnyForm() {
        for (s in listOf("anime", "r/anime", "/r/anime/", "R/anime", " r/anime ", "https://www.reddit.com/r/anime/hot/", "old.reddit.com/r/anime?x=1", "https://m.reddit.com/r/anime"))
            assertEquals(s, "anime", RedditWeb.nameOf(s))
        assertEquals("AnimeClips", RedditWeb.nameOf("r/AnimeClips"))
        for (s in listOf("", "r/", "a", "not a name!", "r/_x", "https://example.com", "r/" + "a".repeat(22))) assertNull(s, RedditWeb.nameOf(s))
    }

    @Test fun addresses() {
        assertEquals("a quick link is the subreddit's own page", "https://www.reddit.com/r/anime/", RedditWeb.subUrl("anime"))
        assertEquals("https://www.reddit.com/r/AnimeClips/", RedditWeb.subUrl("AnimeClips"))
        assertEquals("Open Reddit is the home feed", "https://www.reddit.com/", RedditWeb.homeUrl())
        assertEquals("https://www.reddit.com/login/", RedditWeb.loginUrl())
        for (u in listOf(RedditWeb.subUrl("anime"), RedditWeb.homeUrl(), RedditWeb.loginUrl())) assertTrue(u, RedditWeb.isReddit(u))
        RedditWeb.base = "http://127.0.0.1:5000/"
        assertEquals("a test server replaces the site", "http://127.0.0.1:5000/r/x1/", RedditWeb.subUrl("x1"))
    }

    @Test fun noFeedNoApiLeft() {
        // r75 Q3: no Reddit client of Yumeiro's own: no feed, search, sort, token or rate-limit code.
        val dir = java.io.File("src/main/java/dev/asfakul/yumeiro")
        for (gone in listOf("online/reddit/RedditFeed.kt", "online/reddit/RedditBrowserFeed.kt", "ui/screens/sites/RedditHome.kt"))
            assertFalse(gone, java.io.File(dir, gone).exists())
        val code = java.io.File(dir, "online/reddit").walkTopDown().filter { it.isFile }.joinToString("\n") { it.readText() } +
            java.io.File(dir, "ui/screens/sites/RedditScreen.kt").readText()
        for (w in listOf(".rss", ".json", "oauth", "access_token", "installed_client", "X-Ratelimit", "searchUrl", "Sort.", "reddit_feed_error", "rd_load_error"))
            assertFalse("Reddit code still has $w", code.contains(w, ignoreCase = true))
    }

    @Test fun isReddit() {
        for (u in listOf("https://www.reddit.com/r/anime/", "https://old.reddit.com/", "https://reddit.com/login/")) assertTrue(u, RedditWeb.isReddit(u))
        for (u in listOf("https://notreddit.com/", "https://reddit.com.evil.io/", "https://example.com/?u=reddit.com", "not a url", "")) assertFalse(u, RedditWeb.isReddit(u))
        RedditWeb.base = "http://127.0.0.1:5000"
        assertTrue("the test server counts", RedditWeb.isReddit("http://127.0.0.1:5000/r/x/hot/"))
    }

    @Test fun prefsKeepQuickLinks() {
        RedditPrefs.reset(ctx)
        assertEquals(RedditPrefs.DEFAULT_SUBS, RedditPrefs.subs.value)
        assertEquals("a saved sub keeps its saved name", "movies", RedditPrefs.add(ctx, "r/Movies"))
        assertEquals("no duplicates", RedditPrefs.DEFAULT_SUBS.size, RedditPrefs.subs.value.size)
        assertNull(RedditPrefs.add(ctx, "bad name"))
        assertEquals("yumeirotest", RedditPrefs.add(ctx, "https://www.reddit.com/r/yumeirotest/"))
        RedditPrefs.remove(ctx, "ANIME")
        // Read back from storage, as on the next start.
        val subs = RedditPrefs.subs.value
        val f = RedditPrefs::class.java.getDeclaredField("loaded").apply { isAccessible = true }
        f.setBoolean(RedditPrefs, false); RedditPrefs.load(ctx)
        assertEquals(subs, RedditPrefs.subs.value)
        assertFalse(RedditPrefs.subs.value.any { it.equals("anime", true) })
        assertTrue(RedditPrefs.subs.value.contains("yumeirotest"))
    }
}
