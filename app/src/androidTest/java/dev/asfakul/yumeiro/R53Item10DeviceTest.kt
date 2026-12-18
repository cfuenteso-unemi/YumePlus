/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.network.NetworkClient
import dev.asfakul.yumeiro.online.OnlineDetail
import dev.asfakul.yumeiro.online.OnlineEpisode
import dev.asfakul.yumeiro.online.OnlineKind
import dev.asfakul.yumeiro.online.OnlineSettings
import dev.asfakul.yumeiro.online.anime.AnimeSync
import dev.asfakul.yumeiro.tracking.Refract
import dev.asfakul.yumeiro.ui.screens.settings.TrackingScreen
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Collections

/**
 * r53 item 10 (owner): "add Refract tracker" (https://getrefract.app/developers). On the device, with Refract's
 * real host names answered by a test client in place of the app's one network client (no real key is used):
 *  a. Settings → Tracking has a Refract card; Sign in takes a personal key, a key Refract refuses (401) shows the
 *     reason and is not saved, a good key is checked with GET /v1/me and the card then shows "Signed in as".
 *  b. Watching a series episode past the tracking point finds it by its TMDB id (GET /v1/search/tmdb/…) and marks
 *     it watched once (PUT /v1/history/episodes/{refract id}/{season}/{number}) with the key as a Bearer token.
 * Before the fix there is no Refract at all (the test does not compile). Log tag YuR53Rf.
 */
@RunWith(AndroidJUnit4::class)
class R53Item10DeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val rule = createComposeRule()
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private fun log(m: String) = Log.i("YuR53Rf", m)
    private val seen = Collections.synchronizedList(ArrayList<String>())
    private val field = NetworkClient::class.java.getDeclaredField("client").apply { isAccessible = true }
    private var original: Any? = null
    private val keys = listOf("refract_key", "refract_user", "trakt_token", "trakt_user", "simkl_token", "simkl_user",
        "anilist_token", "anilist_user", "mal_token", "mal_user", "kitsu_token", "kitsu_user")
    private val saved = HashMap<String, String?>()
    private val good = "rfk_yumeiro_test_good_0001"
    private val bad = "rfk_yumeiro_test_revoked_02"
    private var v2Was = false

    private val fake = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
        val r = chain.request()
        val url = r.url
        val auth = r.header("Authorization")?.removePrefix("Bearer ") ?: "-"
        val q = url.encodedQuery?.let { "?$it" } ?: ""
        seen += "${r.method} ${url.host}${url.encodedPath}$q $auth"
        val (code, body) = when {
            url.host != "getrefract.app" -> 404 to ""
            auth != good -> 401 to """{"type":"https://getrefract.app/developers/errors/invalid-token","status":401,"code":"INVALID_TOKEN"}"""
            url.encodedPath == "/v1/me" -> 200 to """{"username":"mika_k","display_name":"Mika R53"}"""
            url.encodedPath == "/v1/search/tmdb/1399" && url.queryParameter("type") == "episode" ->
                200 to """{"data":[{"type":"episode","show":{"type":"show","ids":{"refract":"sh_r53","tmdb":1399}},"episode":{"season":1,"number":3}}]}"""
            url.encodedPath == "/v1/history/episodes/sh_r53/1/3" && r.method == "PUT" -> 200 to """{"data":{"watched":true}}"""
            else -> 404 to """{"code":"NOT_FOUND"}"""
        }
        Response.Builder().request(r).protocol(Protocol.HTTP_1_1).code(code).message("x")
            .body(body.toResponseBody("application/json".toMediaType())).build()
    }).build()

    @Before fun setUp() {
        NetworkClient.get(ctx)
        original = field.get(NetworkClient)
        field.set(NetworkClient, fake)
        OnlineSettings.init(ctx)
        keys.forEach { saved[it] = OnlineSettings.secret(it); OnlineSettings.setSecret(ctx, it, null) }
        v2Was = dev.asfakul.yumeiro.tracking.v2.TrackV2.enabled.value
        dev.asfakul.yumeiro.tracking.v2.TrackV2.setEnabled(ctx, false)
        assertFalse("incognito must be off for tracker updates", dev.asfakul.yumeiro.security.Privacy.incognito.value)
    }

    @After fun tearDown() {
        field.set(NetworkClient, original)
        keys.forEach { OnlineSettings.setSecret(ctx, it, saved[it]) }
        dev.asfakul.yumeiro.tracking.v2.TrackV2.setEnabled(ctx, v2Was)
    }

    private fun has(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun hasLabel(t: String) = runCatching { rule.onAllNodes(hasText(t, substring = true), true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun wait(what: String, ms: Long = 15_000, ok: () -> Boolean) {
        val done = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
        if (!done) FirstRun.shot("r53_rf_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · seen=$seen", done)
    }
    private fun click(tag: String) {
        wait("tag $tag") { has(tag) }
        rule.onAllNodesWithTag(tag, true).onFirst().also { runCatching { it.performScrollTo() } }.performClick(); rule.waitForIdle()
    }
    private fun type(text: String) {
        wait("key field") { has("refract_key_field") }
        rule.onAllNodesWithTag("refract_key_field", true).onFirst().performTextInput(text); rule.waitForIdle()
    }

    @Test fun a_signInWithAPersonalKey() {
        rule.setContent { MTPlayerTheme { TrackingScreen(onBack = {}) } }
        wait("Refract card") { has("tracker_refract") }
        click("tracker_refract_signin")
        // A refused key: the reason shows, nothing is saved.
        type(bad); click("refract_key_save")
        wait("refused key reason") { has("refract_key_error") }
        assertFalse("a refused key was saved", Refract.signedIn)
        log("refused key: reason shown, not saved")
        // Cancel, open again, the good key.
        rule.onAllNodes(hasText("Cancel"), true).onFirst().performClick(); rule.waitForIdle()
        click("tracker_refract_signin")
        type(good); click("refract_key_save")
        wait("card signed in") { has("tracker_refract_signout") && hasLabel("Mika R53") }
        assertTrue("key not saved", Refract.signedIn)
        assertEquals("Mika R53", Refract.user())
        assertTrue("/v1/me not asked with the key · $seen", seen.any { it == "GET getrefract.app/v1/me $good" })
        log("signed in as ${Refract.user()} · $seen")
        // Sign out removes the key.
        click("tracker_refract_signout")
        wait("signed out") { has("tracker_refract_signin") }
        assertFalse(Refract.signedIn)
    }

    @Test fun b_watchedEpisodeGoesToRefractOnce() {
        OnlineSettings.setSecret(ctx, "refract_key", good); OnlineSettings.setSecret(ctx, "refract_user", "Mika R53")
        val d = OnlineDetail(
            api = "yu-test-rf", url = "u-rf-${System.currentTimeMillis()}", name = "Yumeiro Test Series", kind = OnlineKind.SERIES, type = "TvSeries",
            posterUrl = null, backgroundUrl = null, posterHeaders = emptyMap(), plot = null, year = 2011, tags = emptyList(),
            durationMin = null, score = null, contentRating = null, playData = null, episodes = emptyMap(), seasonNames = emptyMap(),
            recommendations = emptyList(), tmdbId = 1399,
        )
        val ep = OnlineEpisode("d3", null, 1, 3, null, null, null)
        // Below the tracking point: nothing goes out.
        AnimeSync.onProgress(ctx, d, ep, 2, 10_000L, 100_000L)
        Thread.sleep(1_000)
        assertFalse("sent before the tracking point · $seen", seen.any { it.contains("getrefract.app") })
        // Past it, on several progress ticks: one search, one PUT.
        repeat(3) { AnimeSync.onProgress(ctx, d, ep, 2, 95_000L, 100_000L); Thread.sleep(300) }
        val until = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < until && seen.none { it.startsWith("PUT getrefract.app/v1/history/episodes/sh_r53/1/3") }) Thread.sleep(100)
        Thread.sleep(1_000)
        log("seen=$seen")
        val search = seen.filter { it.startsWith("GET getrefract.app/v1/search/tmdb/1399") }
        assertEquals("search by TMDB id · $seen", 1, search.size)
        assertTrue("search asks for season 1 episode 3 · $search", search[0].contains("type=episode") && search[0].contains("number=3") && search[0].contains("season=1"))
        assertEquals("episode marked watched once with the key · $seen", 1, seen.count { it == "PUT getrefract.app/v1/history/episodes/sh_r53/1/3 $good" })
    }
}
