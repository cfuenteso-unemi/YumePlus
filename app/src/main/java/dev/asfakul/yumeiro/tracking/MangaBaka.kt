/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.tracking

import android.content.Context
import android.net.Uri
import dev.asfakul.yumeiro.BuildConfig
import dev.asfakul.yumeiro.online.OnlineSettings
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * r75 Q1 (owner, 25 Dec 23:02): MangaBaka (mangabaka.org), the open manga and light-novel database and tracker, as the
 * manga + novel tracker. This object is the account: sign-in, tokens, the profile. The list and the writes are in
 * [MangaBakaApi]. API contract: https://mangabaka.org/api.json and https://mangabaka.org/developers (format only).
 *
 * Two ways in, as Mihon, Neko, Saikou and Kototoro offer:
 *  - OAuth 2.0 code flow with PKCE (S256 only), a public client (no secret), scopes [SCOPES]. Needs Yumeiro's client
 *    id (BuildConfig.MANGABAKA_CLIENT_ID, from the MANGABAKA_CLIENT_ID Actions secret; a person may set their own).
 *    The verifier is stored encrypted before the browser opens, so it survives the app being killed meanwhile
 *    (Neko's lesson). The page opens in the browser, which passes MangaBaka's own browser check.
 *  - A personal access token (`mb-…`), checked with `GET /v1/my/profile` before it is saved and sent as `x-api-key`.
 *
 * Tokens live only in [OnlineSettings] secrets (Keystore-sealed, the open profile's own, in encrypted backups) and are
 * never logged. Refresh: ahead of expiry and once after a 401, one at a time ([refreshLock]); a refused refresh
 * (`invalid_grant`, 400/401) signs out, a network or server error keeps the session. A token refused right after a
 * refresh, or a refused personal token, signs out unless a newer credential was saved meanwhile.
 */
@Suppress("TooManyFunctions") // One owner of the MangaBaka sign-in: OAuth with PKCE, the personal token, refresh and profile.
object MangaBaka {
    const val REDIRECT = "yumeiro://mangabaka-login"
    const val HOST = "mangabaka-login"
    const val SCOPES = "openid profile library.read library.write offline_access"

    private const val TOKEN = "mangabaka_token"
    private const val REFRESH = "mangabaka_refresh"
    private const val EXPIRES = "mangabaka_expires"
    private const val USER = "mangabaka_user"
    private const val AVATAR = "mangabaka_avatar"
    private const val SESSION = "mangabaka_session"
    private const val VERIFIER = "mangabaka_verifier"
    private const val STEPS = "mangabaka_steps"
    private const val CLIENT = "mangabaka_client"
    private const val REFRESH_AHEAD_MS = 5 * 60_000L

    /** Base URLs; a device test points them at a local server. */
    internal data class Hosts(val api: String = "https://api.mangabaka.org", val auth: String = "https://mangabaka.org/auth/oauth2")
    @Volatile internal var hosts = Hosts()
    /** Where a personal access token is made (MangaBaka: Developer settings → Personal access tokens → New token). */
    const val TOKEN_PAGE = "https://mangabaka.org/my/settings/developer"
    const val GUIDE_PAGE = "https://mangabaka.org/developers/guides/authenticate-with-a-token"

    fun clientId(): String = OnlineSettings.secret(CLIENT).orEmpty().ifBlank { BuildConfig.MANGABAKA_CLIENT_ID }
    fun oauthReady(): Boolean = clientId().isNotBlank()
    fun token(): String? = OnlineSettings.secret(TOKEN)?.takeIf { it.isNotBlank() }
    fun user(): String? = OnlineSettings.secret(USER)
    fun avatar(): String? = OnlineSettings.secret(AVATAR)
    val signedIn: Boolean get() = token() != null
    private fun isPat(): Boolean = OnlineSettings.secret(SESSION) == "pat"

    /** The score steps set on the person's MangaBaka account (1, 5, 10, 20 or 25), read at sign-in. */
    fun steps(): Int = stepsOf(OnlineSettings.secret(STEPS)?.toIntOrNull())

    sealed interface KeyCheck {
        data class Valid(val name: String) : KeyCheck
        data object Rejected : KeyCheck
        data class Unreachable(val reason: String) : KeyCheck
    }

    class RateLimited(val retryAfterSec: Long) : java.io.IOException("MangaBaka is busy (HTTP 429). Try again later")

    // ---- pure (unit tested) ----

    /** A pasted personal access token. */
    fun looksLikePat(s: String): Boolean = s.trim().let { it.startsWith("mb-") && it.length in 12..512 && it.none { c -> c.isWhitespace() } }

    internal fun stepsOf(v: Int?): Int = if (v in setOf(1, 5, 10, 20, 25)) v!! else 1

    /** PKCE verifier: 64 characters of base64url (RFC 7636: 43–128 unreserved characters). */
    internal fun newVerifier(random: SecureRandom = SecureRandom()): String = b64(ByteArray(48).also { random.nextBytes(it) })

    /** PKCE S256 challenge of [verifier]. */
    internal fun challenge(verifier: String): String = b64(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))

    private fun b64(b: ByteArray): String = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(b)

    /** Seconds from a Retry-After header (seconds form; dates and junk = 30 s), capped at 10 minutes. */
    internal fun retryAfter(header: String?): Long = header?.trim()?.toLongOrNull()?.coerceIn(1L, 600L) ?: 30L

    internal data class Profile(val name: String, val picture: String?, val steps: Int)

    internal fun parseProfile(body: String): Profile? = runCatching {
        val d = JSONObject(body).optJSONObject("data") ?: return null
        val name = listOf("preferred_username", "nickname").firstNotNullOfOrNull { d.optString(it).takeIf { s -> s.isNotBlank() && s != "null" } } ?: "MangaBaka"
        Profile(name, d.optString("picture").takeIf { it.startsWith("https://") }, stepsOf(d.optInt("rating_steps", 1)))
    }.getOrNull()

    // ---- sign-in ----

    /** The authorize page, or null without a client id. Saves the verifier first (encrypted). */
    fun loginUrl(context: Context): String? {
        val id = clientId().takeIf { it.isNotBlank() } ?: return null
        val verifier = newVerifier()
        OnlineSettings.setSecret(context, VERIFIER, verifier)
        dev.asfakul.yumeiro.online.anime.OAuthGuard.begin(context, "mangabaka")
        return "${hosts.auth}/authorize?response_type=code&client_id=${Uri.encode(id)}&redirect_uri=${Uri.encode(REDIRECT)}" +
            "&scope=${Uri.encode(SCOPES)}&code_challenge=${challenge(verifier)}&code_challenge_method=S256"
    }

    /** `yumeiro://mangabaka-login?code=…`: trades the code for tokens (blocking). False when not ours. */
    @Suppress("ReturnCount") // One early stop per check of the redirect: ours, started here, a code, the saved verifier.
    fun handleRedirect(context: Context, uri: Uri, client: OkHttpClient): Boolean {
        if (uri.scheme != "yumeiro" || uri.host != HOST) return false
        if (!dev.asfakul.yumeiro.online.anime.OAuthGuard.consume(context, "mangabaka")) return true // not started here
        val code = uri.getQueryParameter("code")?.takeIf { it.length in 8..4096 } ?: return true
        val verifier = OnlineSettings.secret(VERIFIER) ?: return true
        OnlineSettings.setSecret(context, VERIFIER, null) // one use
        val body = FormBody.Builder().add("grant_type", "authorization_code").add("client_id", clientId()).add("code", code)
            .add("code_verifier", verifier).add("redirect_uri", REDIRECT).build()
        val (status, text) = MangaBakaHttp.call(client, Request.Builder().url("${hosts.auth}/token").post(body).build())
        val o = if (status == 200) runCatching { JSONObject(text) }.getOrNull()?.takeIf { it.optString("access_token").isNotBlank() } else null
        if (o == null) return true
        saveTokens(context, o)
        OnlineSettings.setSecret(context, SESSION, "oauth")
        refreshProfile(context, client)
        return true
    }

    /** Checks a personal access token with MangaBaka and saves it (blocking). */
    fun linkPat(context: Context, client: OkHttpClient, raw: String): KeyCheck {
        val key = raw.trim()
        val (code, body) = if (looksLikePat(key)) MangaBakaHttp.call(client, Request.Builder().url("${hosts.api}/v1/my/profile").header("x-api-key", key).get().build()) else 401 to ""
        val p = if (code == 200) parseProfile(body) else null
        if (p != null) {
            listOf(REFRESH, EXPIRES).forEach { OnlineSettings.setSecret(context, it, null) }
            OnlineSettings.setSecret(context, TOKEN, key); OnlineSettings.setSecret(context, SESSION, "pat")
            saveProfile(context, p)
        }
        return when {
            p != null -> KeyCheck.Valid(p.name)
            code == 401 || code == 403 -> KeyCheck.Rejected
            code == -1 -> KeyCheck.Unreachable("Couldn't reach MangaBaka. Check the connection and try again.")
            else -> KeyCheck.Unreachable("MangaBaka answered $code. Try again in a moment.")
        }
    }

    /** Name, picture and score steps (blocking). */
    fun refreshProfile(context: Context, client: OkHttpClient) {
        val t = validToken(context, client) ?: return
        val (code, body) = MangaBakaHttp.call(client, authed(Request.Builder().url("${hosts.api}/v1/my/profile"), t).get().build())
        if (code == 200) parseProfile(body)?.let { saveProfile(context, it) }
    }

    private fun saveProfile(context: Context, p: Profile) {
        OnlineSettings.setSecret(context, USER, p.name); OnlineSettings.setSecret(context, AVATAR, p.picture)
        OnlineSettings.setSecret(context, STEPS, p.steps.toString())
    }

    /** Signs out here; an OAuth token is also revoked at MangaBaka (best effort, blocking: call off the main thread). */
    fun signOut(context: Context, client: OkHttpClient? = null) {
        val t = token(); val revoke = !isPat() && oauthReady()
        listOf(TOKEN, REFRESH, EXPIRES, USER, AVATAR, SESSION, VERIFIER, STEPS).forEach { OnlineSettings.setSecret(context, it, null) }
        if (client != null && t != null && revoke) runCatching {
            MangaBakaHttp.call(client, Request.Builder().url("${hosts.auth}/revoke")
                .post(FormBody.Builder().add("token", t).add("client_id", clientId()).build()).build())
        }
    }

    /** Signs out only when [stale] is still the saved credential (a newer sign-in wins). */
    internal fun dropIfStill(context: Context, stale: String) { if (token() == stale) signOut(context) }

    // ---- tokens ----

    private fun saveTokens(context: Context, o: JSONObject) {
        OnlineSettings.setSecret(context, TOKEN, o.getString("access_token"))
        // A rotated refresh token replaces the old one; keep the old one only when none came back.
        o.optString("refresh_token").takeIf { it.isNotBlank() }?.let { OnlineSettings.setSecret(context, REFRESH, it) }
        val seconds = o.optLong("expires_in", 0L).takeIf { it > 0 } ?: 3600L
        OnlineSettings.setSecret(context, EXPIRES, (System.currentTimeMillis() + seconds * 1000).toString())
    }

    internal fun needsRefresh(expiresAtMs: Long?, nowMs: Long): Boolean = expiresAtMs != null && expiresAtMs - nowMs < REFRESH_AHEAD_MS

    private val refreshLock = Any()

    /** The credential to send, refreshed when due or when [force]d after a 401. Null = signed out. */
    fun validToken(context: Context, client: OkHttpClient, force: Boolean = false): String? = synchronized(refreshLock) {
        val current = token() ?: return null
        if (isPat()) return current
        if (!force && !needsRefresh(OnlineSettings.secret(EXPIRES)?.toLongOrNull(), System.currentTimeMillis())) return current
        val refresh = OnlineSettings.secret(REFRESH)?.takeIf { it.isNotBlank() } ?: return current
        val id = clientId().takeIf { it.isNotBlank() } ?: return current
        val body = FormBody.Builder().add("grant_type", "refresh_token").add("client_id", id).add("refresh_token", refresh).build()
        val (status, text) = MangaBakaHttp.call(client, Request.Builder().url("${hosts.auth}/token").post(body).build())
        when (status) {
            200 -> {
                val o = runCatching { JSONObject(text) }.getOrNull()?.takeIf { it.optString("access_token").isNotBlank() } ?: return current
                saveTokens(context, o); token()
            }
            // Only a refused refresh token ends the session (invalid_grant); any other 400 keeps it.
            400, 401 -> if (status == 401 || text.contains("invalid_grant")) { dropIfStill(context, current); token() } else current
            else -> current // network or server trouble: keep the session
        }
    }

    /** [b] with the credential header for [cred] (personal token or bearer). */
    internal fun authed(b: Request.Builder, cred: String): Request.Builder =
        if (cred.startsWith("mb-")) b.header("x-api-key", cred) else b.header("Authorization", "Bearer $cred")
}
