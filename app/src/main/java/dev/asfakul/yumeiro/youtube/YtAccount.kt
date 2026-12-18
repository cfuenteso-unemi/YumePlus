/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.youtube

import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.R
import android.content.Context
import android.webkit.CookieManager
import dev.asfakul.yumeiro.online.OnlineSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.schabi.newpipe.extractor.exceptions.AgeRestrictedContentException
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.SignInConfirmNotBotException

/**
 * Optional YouTube sign-in. Off unless the user signs in, and even then used only when YouTube
 * refuses an anonymous request ("Sign in to confirm you're not a bot", age-restricted videos),
 * the same narrow use PipePipe makes of it. Browsing, search and recommendations stay anonymous.
 *
 * How it works: Google's own sign-in page runs in a WebView (we never see the password); once
 * youtube.com loads, its cookies are copied and sealed with the Android Keystore
 * ([OnlineSettings.setSecret], excluded from backups). Requests to youtube.com then carry the
 * cookies plus the `SAPISIDHASH` header YouTube's web client sends ([YtAuthHash]).
 */
object YtAccount {

    enum class Mode(val label: String, val detail: String) {
        WHEN_BLOCKED(tr(R.string.only_when_youtube_blocks_a_video, "Only when YouTube blocks a video"), tr(R.string.recommended_everything_stays_anonymous_until_you, "Recommended. Everything stays anonymous until YouTube refuses to play something")),
        ALWAYS("Always", "Every YouTube request uses your account. Fewer blocks, but YouTube sees all your viewing"),
    }

    data class State(val signedIn: Boolean = false, val since: Long = 0L, val mode: Mode = Mode.WHEN_BLOCKED)

    private const val PREFS = "yt_account"
    private const val SECRET = "yt_cookie"

    /**
     * R28-33: each profile has its own YouTube / Google account. Its sealed cookie is `yt_cookie` for the default
     * profile (the key from before profiles, so nothing moves on update) and `yt_cookie@p<id>` for the others; mode
     * and sign-in time live in the profile's own `yt_account` preferences. Switching profile restarts the app, so
     * [init] reads the open profile's account once per process.
     */
    fun secretKey(profileId: String): String = if (profileId == dev.asfakul.yumeiro.profiles.Profiles.DEFAULT) SECRET else "$SECRET@p$profileId"
    private fun prefs(context: Context) = context.getSharedPreferences(dev.asfakul.yumeiro.profiles.Profiles.prefsName(context, PREFS), Context.MODE_PRIVATE)
    private fun secretKey(context: Context) = secretKey(dev.asfakul.yumeiro.profiles.Profiles.currentId(context))

    /** R28-33: the profile [profileId] is gone or reset: its sealed YouTube cookie goes with it. */
    fun forgetProfile(context: Context, profileId: String) {
        OnlineSettings.init(context)
        OnlineSettings.setSecret(context, secretKey(profileId), null)
        if (loaded && dev.asfakul.yumeiro.profiles.Profiles.currentId(context) == profileId) { cookie = null; _state.value = State(); forgetIdentity() }
    }
    const val LOGIN_URL = "https://accounts.google.com/ServiceLogin?service=youtube&continue=https%3A%2F%2Fwww.youtube.com%2F"

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    @Volatile private var cookie: String? = null
    @Volatile private var loaded = false
    private val forced = ThreadLocal<Boolean>()

    fun init(context: Context) {
        if (loaded) return
        OnlineSettings.init(context)
        val p = prefs(context)
        cookie = OnlineSettings.secret(secretKey(context))?.takeIf { hasLoginCookies(it) }
        _state.value = State(
            signedIn = cookie != null,
            since = p.getLong("since", 0L),
            mode = Mode.entries.firstOrNull { it.name == p.getString("mode", null) } ?: Mode.WHEN_BLOCKED,
        )
        loaded = true
    }

    /** Saves a captured cookie string. Returns false (and saves nothing) when it isn't a real sign-in. */
    fun save(context: Context, rawCookie: String, now: Long = System.currentTimeMillis()): Boolean {
        init(context)
        val clean = sanitize(rawCookie)
        if (!hasLoginCookies(clean)) return false
        OnlineSettings.setSecret(context, secretKey(context), clean)
        cookie = clean
        prefs(context).edit().putLong("since", now).apply()
        _state.value = _state.value.copy(signedIn = true, since = now)
        YouTube.invalidateAll()
        dev.asfakul.yumeiro.youtube.music.YtMusicApi.invalidate()
        YtAccountLibrary.clear() // r54 item 19: never the previous account's playlists
        forgetIdentity()
        return true
    }

    /**
     * Asks youtube.com whether [cookie] is signed in: true / false, or null when we could not
     * tell (offline, consent page, layout change). Blocking; call off the main thread. The
     * request goes only to www.youtube.com and nothing from the reply is stored.
     */
    fun verify(context: Context, cookie: String): Boolean? = runCatching {
        val client = dev.asfakul.yumeiro.network.NetworkClient.get(context).newBuilder()
            .apply { interceptors().clear(); networkInterceptors().clear() }
            .callTimeout(20, java.util.concurrent.TimeUnit.SECONDS).build()
        val req = okhttp3.Request.Builder().url("https://www.youtube.com/account")
            .header("Cookie", sanitize(cookie))
            .header("User-Agent", NewPipeDownloader.USER_AGENT)
            .header("Accept-Language", "en-US,en;q=0.8")
            .build()
        client.newCall(req).execute().use { r ->
            // Signed out, /account redirects to the Google sign-in page.
            if (r.request.url.host.endsWith("accounts.google.com")) return@use false
            if (!r.isSuccessful) return@use null
            YtCookiePaste.pageLooksSignedIn(r.peekBody(2_000_000L).string())
        }
    }.getOrNull()

    fun setMode(context: Context, mode: Mode) {
        init(context)
        prefs(context).edit().putString("mode", mode.name).apply()
        _state.value = _state.value.copy(mode = mode)
        dev.asfakul.yumeiro.youtube.music.YtMusicApi.invalidate() // G13 M2-1: Home follows the new mode
    }

    /** Forgets the account: sealed cookie, the Google/YouTube cookies in the WebView store, cached streams. */
    fun signOut(context: Context) {
        init(context)
        OnlineSettings.setSecret(context, secretKey(context), null)
        cookie = null
        prefs(context).edit().remove("since").apply()
        _state.value = _state.value.copy(signedIn = false, since = 0L)
        runCatching { expireWebCookies(CookieManager.getInstance()) }
        YouTube.invalidateAll()
        dev.asfakul.yumeiro.youtube.music.YtMusicApi.invalidate()
        YtAccountLibrary.clear() // r54 item 19: never the previous account's playlists
        forgetIdentity()
    }

    /** Tests: forget what this process loaded (a profile switch restarts the app, which does the same). */
    @androidx.annotation.VisibleForTesting
    internal fun resetForTests() { loaded = false; cookie = null; _state.value = State(); forgetIdentity() }

    /**
     * r55 item 19: the channel the session acts as. A Google account can own brand channels; youtube.com then works as
     * the channel the user picked, and its own requests say so with `X-Goog-PageId` (the channel's page id, the
     * first half of the page's `DATASYNC_ID` "<page>||<user>", `DELEGATED_SESSION_ID` in its config). Without it
     * YouTube answers as the personal channel, whose liked videos and playlists are often empty. The id is read
     * from youtube.com's own page with the same cookie (never guessed, never from another session), once per
     * process and account, kept in memory only. Null = the personal channel or not known yet.
     */
    @Volatile var pageId: String? = null
        private set
    @Volatile private var identityAt = 0L
    @Volatile private var identityKnown = false

    private fun forgetIdentity() { pageId = null; identityKnown = false; identityAt = 0L }

    /**
     * Learns [pageId] for the saved account if not known yet ([fetchPage] reads a youtube.com page with the account).
     * A failed read (offline) is tried again after [IDENTITY_RETRY_MS]. Blocking; call off the main thread.
     */
    fun ensureIdentity(fetchPage: () -> String?, now: Long = System.currentTimeMillis()) {
        if (cookie == null || identityKnown || now - identityAt < IDENTITY_RETRY_MS) return
        identityAt = now
        val html = runCatching { fetchPage() }.getOrNull()
        // Only a page that is signed in tells which channel the session is; a sign-in page tells nothing.
        if (html != null && YtCookiePaste.pageLooksSignedIn(html) == true) {
            pageId = pageIdFrom(html)
            identityKnown = true
        }
    }

    private const val IDENTITY_RETRY_MS = 5 * 60_000L
    private val delegatedRe = Regex("\"DELEGATED_SESSION_ID\":\"(\\d{6,32})\"")
    private val dataSyncRe = Regex("\"DATASYNC_ID\":\"([^\"]{1,80})\"")

    /** The brand channel's page id in a signed-in youtube.com page, or null for the personal channel. */
    internal fun pageIdFrom(html: String): String? {
        val delegated = delegatedRe.find(html)?.groupValues?.get(1)
        val ds = dataSyncRe.find(html)?.groupValues?.get(1).orEmpty()
        val page = ds.substringBefore("||")
        val user = ds.substringAfter("||", "")
        return delegated ?: page.takeIf { user.isNotEmpty() && it.length in 6..32 && it.all(Char::isDigit) }
    }

    /** Whether the current thread's YouTube requests should carry the account. */
    fun active(): Boolean = cookie != null && (_state.value.mode == Mode.ALWAYS || forced.get() == true)

    /**
     * Runs [block] anonymously; if YouTube refuses with a sign-in wall and an account is saved
     * (mode [Mode.WHEN_BLOCKED]), runs it once more with the account. NewPipe extraction is
     * synchronous, so a thread-local flag scopes the account to exactly this retry.
     */
    fun <T> retryWithAccount(block: () -> T): T = try {
        block()
    } catch (e: Exception) {
        if (cookie == null || _state.value.mode == Mode.ALWAYS || !accountCanHelp(e)) throw e
        forced.set(true)
        try { block() } finally { forced.remove() }
    }

    /** Extra headers for [url] when the account is [active], or an empty map. */
    fun headersFor(url: String, existingCookie: String? = null, nowSec: Long = System.currentTimeMillis() / 1000): Map<String, String> {
        if (!active()) return emptyMap()
        return accountHeaders(url, cookie ?: return emptyMap(), existingCookie, nowSec)
    }

    /**
     * r54 item 19: headers for the user's own library (liked videos and songs, their playlists). Those pages exist
     * only for the account, so they carry it whenever one is saved, whatever [Mode] says ([headersFor] is anonymous
     * in [Mode.WHEN_BLOCKED], and YouTube answered every library page with its "Sign in" placeholder).
     */
    fun libraryHeadersFor(url: String, nowSec: Long = System.currentTimeMillis() / 1000): Map<String, String> =
        cookie?.let { accountHeaders(url, it, null, nowSec) }.orEmpty()

    // region pure helpers (unit-tested)

    internal fun accountHeaders(url: String, cookie: String, existingCookie: String?, nowSec: Long): Map<String, String> {
        val host = url.toHttpUrlOrNull()?.host ?: return emptyMap()
        if (!appliesTo(host)) return emptyMap()
        val out = linkedMapOf("Cookie" to mergeCookies(existingCookie, cookie))
        sapisid(cookie)?.let { s ->
            val origin = if (host == "music.youtube.com") "https://music.youtube.com" else "https://www.youtube.com"
            out["Authorization"] = YtAuthHash.header(s, origin, nowSec)
            out["X-Origin"] = origin
            out["X-Goog-AuthUser"] = "0"
            pageId?.let { out["X-Goog-PageId"] = it } // r55 item 19: the brand channel the session acts as
        }
        return out
    }

    /** Only YouTube's own web hosts ever see the account, never googlevideo, ytimg or other sites. */
    internal fun appliesTo(host: String): Boolean {
        val h = host.lowercase()
        return h == "youtube.com" || h == "www.youtube.com" || h == "m.youtube.com" || h == "music.youtube.com"
    }

    internal fun cookieMap(cookie: String): Map<String, String> = cookie.split(';')
        .mapNotNull { part -> part.trim().takeIf { it.contains('=') }?.let { it.substringBefore('=').trim() to it.substringAfter('=').trim() } }
        .filter { it.first.isNotEmpty() }
        .toMap()

    /** A signed-in YouTube session has an API-SID cookie and a session-ID cookie. */
    internal fun hasLoginCookies(cookie: String): Boolean {
        val m = cookieMap(cookie)
        val apisid = listOf("SAPISID", "__Secure-3PAPISID").any { !m[it].isNullOrBlank() }
        val sid = listOf("SID", "__Secure-1PSID", "__Secure-3PSID").any { !m[it].isNullOrBlank() }
        return apisid && sid
    }

    internal fun sapisid(cookie: String): String? = cookieMap(cookie).let { it["SAPISID"] ?: it["__Secure-3PAPISID"] }?.takeIf { it.isNotBlank() }

    /** Drops empty pairs and anything that could break a header (CR/LF). */
    internal fun sanitize(raw: String): String = raw.replace("\r", "").replace("\n", "")
        .split(';').map { it.trim() }.filter { it.contains('=') && it.substringBefore('=').isNotBlank() }
        .distinctBy { it.substringBefore('=') }.joinToString("; ")

    /** Keeps the extractor's own cookies (consent etc.) and adds account cookies it didn't set. */
    internal fun mergeCookies(existing: String?, account: String): String {
        if (existing.isNullOrBlank()) return account
        val have = cookieMap(existing).keys
        val extra = cookieMap(account).filterKeys { it !in have }.entries.joinToString("; ") { "${it.key}=${it.value}" }
        return if (extra.isEmpty()) existing else "$existing; $extra"
    }

    /**
     * r36 A1: YouTube writes the refusal in the phone's language and the extractor only knows the English
     * wording, so a translated sign-in wall arrives as `Got error LOGIN_REQUIRED: "…"`. Any LOGIN_REQUIRED
     * (a private video has its own exception) is a wall the account can get past.
     */
    internal fun accountCanHelp(t: Throwable): Boolean =
        generateSequence(t) { it.cause }.take(8).any {
            it is SignInConfirmNotBotException || it is AgeRestrictedContentException ||
                (it is ContentNotAvailableException && it !is org.schabi.newpipe.extractor.exceptions.PrivateContentException &&
                    it.message.orEmpty().contains("LOGIN_REQUIRED", ignoreCase = true))
        }

    /**
     * ANIME-3b: a sentence for a YouTube refusal of one video, or null when it isn't one. YouTube answers
     * UNPLAYABLE "This content isn't available." both for country limits and for networks it is limiting, so the
     * sentence names both instead of the raw "Got error UNPLAYABLE: …".
     */
    fun refusalMessage(t: Throwable): String? {
        val chain = generateSequence(t) { it.cause }.take(8).toList()
        return when {
            accountCanHelp(t) -> blockedHint()
            chain.any { it is ContentNotAvailableException } ->
                tr(R.string.youtube_says_this_video_isnt_available, "YouTube says this video isn't available here. It may be limited to some countries, or YouTube is limiting this network. Try again later or on another network")
            else -> null
        }
    }

    /** What to tell the user when YouTube put up a sign-in wall. */
    fun blockedHint(): String = when {
        cookie == null -> tr(R.string.youtube_wants_a_sign_in_for, "YouTube wants a sign-in for this video. Try another network, or sign in under Settings → YouTube account")
        else -> tr(R.string.youtube_still_refused_this_video_with, "YouTube still refused this video with your account. Try again later or on another network")
    }

    // endregion

    private val webCookieUrls = listOf(
        "https://www.youtube.com", "https://youtube.com", "https://m.youtube.com", "https://music.youtube.com",
        "https://accounts.google.com", "https://www.google.com", "https://google.com",
    )

    /** Captures the merged YouTube cookie string from the WebView store after sign-in. */
    fun captureFromWebView(cm: CookieManager = CookieManager.getInstance()): String? {
        val parts = listOf("https://www.youtube.com", "https://music.youtube.com")
            .mapNotNull { runCatching { cm.getCookie(it) }.getOrNull() }
        if (parts.isEmpty()) return null
        val merged = sanitize(parts.joinToString("; "))
        return merged.takeIf { hasLoginCookies(it) }
    }

    /** Expires only Google/YouTube cookies, leaving other sites' sessions (Cloudflare checks) alone. */
    private fun expireWebCookies(cm: CookieManager) {
        for (u in webCookieUrls) {
            val names = cookieMap(cm.getCookie(u).orEmpty()).keys
            val host = u.substringAfter("://")
            val domain = "." + host.removePrefix("www.").removePrefix("m.").removePrefix("music.").removePrefix("accounts.")
            for (n in names) {
                cm.setCookie(u, "$n=; Max-Age=0; Path=/")
                cm.setCookie(u, "$n=; Max-Age=0; Path=/; Domain=$domain")
            }
        }
        cm.flush()
    }
}
