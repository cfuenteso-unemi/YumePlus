/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.websites

import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import org.jsoup.Jsoup
import org.jsoup.nodes.Document

// Precompiled once: see docs/STABILITY-R15.md.
private val RX_VALID_TURNSTILE = Regex("""challenges\.cloudflare\.com/turnstile|class=["'][^"']*cf-turnstile""", RegexOption.IGNORE_CASE)
private val RX_VALID_LOGIN_TITLE = Regex("""\b(?:log ?in|sign ?in|member login|login required)\b""", RegexOption.IGNORE_CASE)
private val RX_VALID_PLAYER_SCRIPT = Regex(
    """jwplayer\s*\(|videojs\s*\(|new\s+Plyr|Clappr\.Player|new\s+Hls\s*\(|DPlayer\s*\(|artplayer|fluidPlayer\s*\(|["'](?:file|src|source|hls|m3u8)["']\s*:\s*["'][^"']+\.(?:m3u8|mp4|mpd)""",
    RegexOption.IGNORE_CASE,
)

/**
 * r62 item 2A: decides, before a website is added, whether it can be a source, with one clear verdict and its reason.
 *
 * Checks, in order (the first failing one is the reason):
 *  1. the home page answers (no hard browser wall, no sign-in wall in front of everything);
 *  2. the home page shows title cards (at least [SiteProbe.MIN_CARDS]), read plain or after its scripts ran;
 *  3. one title page opens;
 *  4. for a video site: that page (or its first episode page) holds a player: a frame, a video file, a host link a
 *     Yumeiro extractor knows, a DooPlay server list or a player script; a copy-protected (DRM) player is a fail.
 * Search not found and a per-play Cloudflare Turnstile check are warnings: the site is added, the note says why some
 * titles may not play. One engine for every site: nothing here knows a site by name.
 */
object SiteValidator {
    enum class Outcome { PASS, WARN, FAIL }

    enum class Check { REACHABLE, TITLES, SEARCH, TITLE_PAGE, PLAYER }

    data class Line(val check: Check, val outcome: Outcome, val detail: String)

    data class Verdict(val lines: List<Line>, val profile: SiteProbe.Profile?, val ms: Long = 0) {
        val ok: Boolean get() = profile != null && lines.none { it.outcome == Outcome.FAIL }
        /** The reason a failing site isn't added, or the warnings of an added one (blank when all passed). */
        val reason: String get() = (lines.firstOrNull { it.outcome == Outcome.FAIL }?.let { listOf(it) } ?: lines.filter { it.outcome == Outcome.WARN })
            .joinToString(" ") { it.detail }
        /** One line for logs and tests: `PASS` / `FAIL:<check>` plus each check's outcome. */
        val summary: String get() = (if (ok) "PASS" else "FAIL:" + (lines.firstOrNull { it.outcome == Outcome.FAIL }?.check ?: Check.REACHABLE)) +
            lines.joinToString(" ", " [", "]") { "${it.check}=${it.outcome}" }
    }

    /** What one title page says about playing (pure, from its HTML). */
    data class PlayerFacts(val players: Int, val dooplay: Boolean, val script: Boolean, val drm: Boolean, val turnstile: Boolean, val episodePage: String?) {
        val any: Boolean get() = players > 0 || dooplay || script
    }

    fun playerFacts(html: String, pageUrl: String): PlayerFacts {
        val doc = Jsoup.parse(html, pageUrl)
        val links = SiteLinks.from(doc, pageUrl)
        val strong = links.count { it.frame || SiteLinks.isMedia(it.url) || SiteText.host(it.url)?.let(SiteText::bare) != SiteText.host(pageUrl)?.let(SiteText::bare) }
        val episodes = SiteDetail.episodes(doc, pageUrl)
        val parts = if (episodes.isEmpty() && strong == 0) SitePages.numbered(doc, pageUrl) else emptyList()
        return PlayerFacts(
            players = strong + episodes.sumOf { it.links.size },
            dooplay = SiteDooPlay.options(doc).isNotEmpty(),
            script = RX_VALID_PLAYER_SCRIPT.containsMatchIn(html),
            drm = SiteTraits.drm(html),
            turnstile = RX_VALID_TURNSTILE.containsMatchIn(html),
            episodePage = parts.firstOrNull()?.url ?: SitePages.part(doc, pageUrl)?.takeIf { strong == 0 },
        )
    }

    /** A home page that is only a sign-in form (a members-only site): a password box and no titles. */
    fun loginWall(doc: Document, cards: Int): Boolean =
        cards < SiteProbe.MIN_CARDS && doc.selectFirst("input[type=password]") != null &&
            (RX_VALID_LOGIN_TITLE.containsMatchIn(doc.title()) || doc.location().contains("login", true) || doc.select("form").size <= 2)

    /** The player line of a video site's verdict (pure). */
    fun playerLine(f: PlayerFacts?): Line = when {
        f == null -> Line(Check.PLAYER, Outcome.FAIL, noPlayer)
        f.drm && !f.any -> Line(Check.PLAYER, Outcome.FAIL, SiteReader.drmProtected())
        f.drm -> Line(Check.PLAYER, Outcome.WARN, SiteReader.drmProtected())
        !f.any && f.turnstile -> Line(Check.PLAYER, Outcome.WARN, humanCheck)
        !f.any -> Line(Check.PLAYER, Outcome.FAIL, noPlayer)
        f.turnstile -> Line(Check.PLAYER, Outcome.WARN, humanCheck)
        else -> Line(Check.PLAYER, Outcome.PASS, "players=${f.players} dooplay=${f.dooplay} script=${f.script}")
    }

    /** The verdict for an address as typed (`emwbd.site`, `https://site.tld/`), without adding it. */
    suspend fun validate(raw: String): Verdict = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val url = SiteText.withScheme(raw).let { if (SiteText.host(it) != null && it.count { c -> c == '/' } <= 2) "$it/" else it }
        check(url).also { android.util.Log.i("SiteValidator", "validate ${SiteText.host(url)}: ${it.summary} in ${it.ms} ms") }
    }

    /**
     * Reads [url] and checks it. Never adds anything; [WebsiteSources.add] keeps the profile of a passing verdict.
     * [fetch] reads one page of the site (tests pass their own).
     */
    suspend fun check(url: String, fetch: suspend (SiteProbe.Profile, String) -> String = SiteHttp::read): Verdict {
        val at = System.currentTimeMillis()
        val read = runCatching { SiteReader.read(url) }
        read.exceptionOrNull()?.let { if (it is kotlinx.coroutines.CancellationException) throw it }
        val profile = read.getOrNull()
        val lines = if (profile == null) listOf(homeLine(read.exceptionOrNull() ?: IllegalStateException("no profile"))) else siteLines(profile, fetch)
        return Verdict(lines, profile, System.currentTimeMillis() - at)
    }

    /** The lines of a site whose home page was read: search, one title page, its player. */
    private suspend fun siteLines(profile: SiteProbe.Profile, fetch: suspend (SiteProbe.Profile, String) -> String): List<Line> {
        val lines = ArrayList<Line>()
        lines += Line(Check.REACHABLE, Outcome.PASS, profile.base)
        lines += Line(Check.TITLES, Outcome.PASS, "${profile.kind} ${profile.media} groups=${profile.groups.size}")
        lines += if (profile.search != null) Line(Check.SEARCH, Outcome.PASS, profile.search) else Line(Check.SEARCH, Outcome.WARN, noSearch)
        val home = runCatching { fetch(profile, profile.base + "/") }.getOrNull()
        val cards = home?.let { SiteCards.parse(it, profile.base + "/", series = profile.media != SiteProbe.Media.VIDEO) }.orEmpty()
        val tries = cards.take(TITLE_TRIES).iterator()
        val first = runCatching { nextTitle(profile, tries, fetch) }.getOrNull()
        if (first == null) {
            lines += Line(Check.TITLE_PAGE, Outcome.FAIL, noTitlePage)
            return lines
        }
        lines += Line(Check.TITLE_PAGE, Outcome.PASS, first.first)
        if (profile.media == SiteProbe.Media.VIDEO) lines += playerLine(sitePlayer(profile, first, tries, fetch))
        return lines
    }

    /** The next title page of [tries] that opens: its address and HTML. */
    private suspend fun nextTitle(p: SiteProbe.Profile, tries: Iterator<SiteCards.Card>, fetch: suspend (SiteProbe.Profile, String) -> String): Pair<String, String>? {
        while (tries.hasNext()) {
            val c = tries.next()
            val html = runCatching { fetch(p, c.url) }.getOrNull() ?: continue
            if (html.isNotBlank()) return c.url to html
        }
        return null
    }

    /**
     * The site's player facts: the first title page with a player decides. One post without a player (a teaser, a
     * news or download-only post at the top of the home page) no longer turns a working site down; the next title
     * pages (up to [TITLE_TRIES] in all) are read only when the earlier ones show none. DRM and human-check notes of
     * every page read are kept.
     */
    private suspend fun sitePlayer(
        p: SiteProbe.Profile,
        first: Pair<String, String>,
        tries: Iterator<SiteCards.Card>,
        fetch: suspend (SiteProbe.Profile, String) -> String,
    ): PlayerFacts {
        var facts = playerOf(p, first, fetch)
        while (!facts.any) {
            val next = runCatching { nextTitle(p, tries, fetch) }.getOrNull() ?: break
            val more = playerOf(p, next, fetch)
            facts = more.copy(drm = more.drm || facts.drm, turnstile = more.turnstile || facts.turnstile)
        }
        return facts
    }

    /** The title page's player facts; a page that only links its episode / part page is judged by that page. */
    private suspend fun playerOf(p: SiteProbe.Profile, page: Pair<String, String>, fetch: suspend (SiteProbe.Profile, String) -> String): PlayerFacts {
        val facts = playerFacts(page.second, page.first)
        val inner = facts.episodePage?.takeIf { !facts.any }
            ?.let { n -> runCatching { fetch(p, n) }.getOrNull()?.let { playerFacts(it, n) } } ?: return facts
        return inner.copy(drm = inner.drm || facts.drm, turnstile = inner.turnstile || facts.turnstile)
    }

    /** Why the home page gave no profile: the reader's own reason, or (network / HTTP errors) that it didn't answer. */
    fun homeLine(e: Throwable): Line {
        val msg = e.message.orEmpty()
        val titles = msg == SiteReader.reason(SiteProbe.Why.NO_TITLES) || msg == SiteReader.reason(SiteProbe.Why.SCRIPT_ONLY)
        val known = titles || SiteProbe.Why.entries.any { SiteReader.reason(it) == msg }
        val detail = when {
            known -> msg
            msg.startsWith("HTTP ") -> unreachable + " (" + msg + ")"
            else -> unreachable
        }
        return Line(if (titles) Check.TITLES else Check.REACHABLE, Outcome.FAIL, detail)
    }

    private const val TITLE_TRIES = 3

    val noPlayer: String get() = tr(R.string.ws_v_no_player, "Yumeiro found no video player on this website's title pages, so its titles can't play.")
    val humanCheck: String get() = tr(R.string.ws_v_human_check, "This website asks for a human check (Cloudflare Turnstile) before its player; some titles may only play after you pass it on the website.")
    val noSearch: String get() = tr(R.string.ws_v_no_search, "Search isn't available for this website; browse its rows instead.")
    val noTitlePage: String get() = tr(R.string.ws_v_no_title_page, "Yumeiro couldn't open any title page of this website.")
    val unreachable: String get() = tr(R.string.ws_v_unreachable, "This website didn't answer. Check the address and your connection.")
    val loginWallReason: String get() = tr(R.string.ws_v_login_wall, "This website shows only a sign-in page. Yumeiro can't add members-only websites.")
}
