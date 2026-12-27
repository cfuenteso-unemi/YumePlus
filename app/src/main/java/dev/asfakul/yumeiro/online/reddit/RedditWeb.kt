/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.reddit

/**
 * r31 §12 / r75 Q3: Reddit opens as the real website in Yumeiro's browser, and only there.
 *
 * Why no feed of Yumeiro's own: Reddit refuses unsigned requests to its listing JSON (HTTP 403), ended its RSS feeds
 * on 13 Nov 2026, closed new Data API apps on 31 Oct 2026 and ends public API access in March 2027; its Responsible
 * Builder Policy forbids passing as another app. The site works for everyone, signed in or not, and Yumeiro's browser
 * plays the page's videos in Yumeiro's player. This object only builds addresses. Pure, unit-tested.
 */
object RedditWeb {
    private val redditHost = Regex("""(?i)^(?:https?://)?(?:(?:www|old|new|m|np|sh)\.)?reddit\.com""")
    private val subName = Regex("^[A-Za-z0-9][A-Za-z0-9_]{1,20}$")
    private val hostOnly = Regex("""(?i)^(?:[a-z0-9-]+\.)*reddit\.com$""")
    const val SITE = "https://www.reddit.com"
    /** Tests point this at a local server. */
    @Volatile var base: String = SITE

    /** Subreddit names as typed: "r/Anime", "/r/anime/", "https://www.reddit.com/r/anime/hot" → "anime"; null when not a name. */
    fun nameOf(input: String): String? {
        var s = input.trim()
        redditHost.find(s)?.let { s = s.substring(it.range.last + 1) }
        s = s.trim('/').removePrefix("r/").removePrefix("R/").substringBefore('/').substringBefore('?')
        return s.takeIf { subName.matches(it) }
    }

    private fun root() = base.trimEnd('/')

    /** A subreddit's page (Reddit's own default order; the person changes it on the site). */
    fun subUrl(sub: String): String = root() + "/r/" + sub + "/"

    /** The person's home feed (Reddit's own picks when signed out). */
    fun homeUrl(): String = root() + "/"

    fun loginUrl(): String = root() + "/login/"

    /** True for reddit.com and its subdomains (the browser tab Reddit owns). */
    fun isReddit(url: String): Boolean {
        val host = runCatching { java.net.URI(url).host }.getOrNull() ?: return false
        val b = runCatching { java.net.URI(base).host }.getOrNull()
        return hostOnly.matches(host) || (b != null && host.equals(b, true))
    }
}
