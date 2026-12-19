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
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.network.NetworkClient
import dev.asfakul.yumeiro.online.OnlineSettings
import dev.asfakul.yumeiro.tracking.RefractLists
import dev.asfakul.yumeiro.tracking.TitleTrack
import dev.asfakul.yumeiro.tracking.TrackerLists
import dev.asfakul.yumeiro.ui.screens.library.TrackedListsScreen
import dev.asfakul.yumeiro.ui.screens.tracking.TrackButton
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Collections

/**
 * r61 (owner message 16): Refract was only "Connected". On the device, with Refract's and Cinemeta's real host names
 * answered by a test client in place of the app's one network client (no real key is used):
 *  a. Library › Tracking has a Refract tab: Library (both pages, by status), Watchlist, and the member's custom Lists
 *     with each list's titles; a key without Lists read shows which scope to add.
 *  b. Stream details › Tracker has a Refract row: it finds the title on the member's library and shows "On your list";
 *     a status change goes out as PUT /v1/library/{id} with the key.
 * Before the fix there is no Refract tab or row (the test does not compile). Log tag YuR61Rf.
 */
@RunWith(AndroidJUnit4::class)
class R61RefractDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val rule = createComposeRule()
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private fun log(m: String) = Log.i("YuR61Rf", m)
    private val seen = Collections.synchronizedList(ArrayList<String>())
    private val field = NetworkClient::class.java.getDeclaredField("client").apply { isAccessible = true }
    private var original: Any? = null
    private val keys = listOf("refract_key", "refract_user", "trakt_token", "trakt_user", "simkl_token", "simkl_user",
        "anilist_token", "anilist_user", "mal_token", "mal_user", "kitsu_token", "kitsu_user")
    private val saved = HashMap<String, String?>()
    private val good = "rfk_yumeiro_test_good_0061"
    @Volatile private var listsAllowed = true

    private fun item(id: String, title: String, status: String?, eps: Int = 0, type: String = "show") =
        """{"type":"$type","ids":{"refract":"$id","tmdb":61${id.length}},"title":"$title","year":2022,""" +
            (status?.let { "\"status\":\"$it\"," } ?: "") + """"progress":{"watched_episodes":$eps},"revisit":null}"""

    private val fake = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
        val r = chain.request()
        val url = r.url
        val auth = r.header("Authorization")?.removePrefix("Bearer ") ?: "-"
        val body = r.body?.let { b -> Buffer().also { b.writeTo(it) }.readUtf8() }.orEmpty()
        seen += "${r.method} ${url.host}${url.encodedPath} $auth $body".trim()
        val path = url.encodedPath
        val (code, answer) = when {
            url.host == "v3-cinemeta.strem.io" && path.startsWith("/catalog/series/") ->
                200 to """{"metas":[{"id":"tt11280740","type":"series","name":"Severance","releaseInfo":"2022–"}]}"""
            url.host == "v3-cinemeta.strem.io" -> 200 to """{"metas":[]}"""
            url.host != "getrefract.app" -> 404 to ""
            auth != good -> 401 to """{"status":401,"code":"INVALID_TOKEN"}"""
            path == "/v1/library" && r.method == "GET" && url.queryParameter("cursor") == null -> 200 to
                """{"data":[${item("sh_sev", "Severance", "in_progress", 7)},${item("sh_dark", "Dark Waters R61", "completed", 26)}],"next_cursor":"c2","has_more":true}"""
            path == "/v1/library" && r.method == "GET" -> 200 to
                """{"data":[${item("mv_pap", "Paprika R61", "on_hold", type = "movie")}],"next_cursor":null,"has_more":false}"""
            path == "/v1/watchlist" -> 200 to """{"data":[${item("mv_dune", "Dune R61 Watch", null, type = "movie")}],"next_cursor":null,"has_more":false}"""
            path == "/v1/lists" && !listsAllowed -> 403 to """{"status":403,"code":"INSUFFICIENT_SCOPE"}"""
            path == "/v1/lists" -> 200 to """{"data":[{"id":"l_cozy","name":"Cozy R61","item_count":1,"is_smart":false},{"id":"l_smart","name":"Smart R61","item_count":9,"is_smart":true}],"next_cursor":null,"has_more":false}"""
            path == "/v1/lists/l_cozy/items" -> 200 to """{"data":[{"type":"show","ids":{"refract":"sh_cozy"},"title":"Cozy Show R61","position":1}],"next_cursor":null,"has_more":false}"""
            path == "/v1/search/imdb/tt11280740" -> 200 to """{"data":[{"type":"show","ids":{"refract":"sh_sev"},"title":"Severance"}]}"""
            path == "/v1/library/sh_sev" && r.method == "PUT" -> 200 to item("sh_sev", "Severance", "on_hold", 7)
            path == "/v1/library/sh_sev" -> 200 to item("sh_sev", "Severance", "on_hold", 7)
            path == "/v1/watchlist/sh_sev" -> 204 to ""
            else -> 404 to """{"code":"NOT_FOUND"}"""
        }
        Response.Builder().request(r).protocol(Protocol.HTTP_1_1).code(code).message("x")
            .body(answer.toResponseBody("application/json".toMediaType())).build()
    }).build()

    @Before fun setUp() {
        NetworkClient.get(ctx)
        original = field.get(NetworkClient)
        field.set(NetworkClient, fake)
        OnlineSettings.init(ctx)
        keys.forEach { saved[it] = OnlineSettings.secret(it); OnlineSettings.setSecret(ctx, it, null) }
        OnlineSettings.setSecret(ctx, "refract_key", good); OnlineSettings.setSecret(ctx, "refract_user", "Mika R61")
        TrackerLists.forget(); RefractLists.forget()
    }

    @After fun tearDown() {
        field.set(NetworkClient, original)
        keys.forEach { OnlineSettings.setSecret(ctx, it, saved[it]) }
        TrackerLists.forget(); RefractLists.forget()
    }

    private fun has(tag: String) = runCatching { rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun hasLabel(t: String) = runCatching { rule.onAllNodes(hasText(t, substring = true), true).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun wait(what: String, ms: Long = 15_000, ok: () -> Boolean) {
        val done = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
        if (!done) FirstRun.shot("r61_rf_fail_" + what.filter { it.isLetterOrDigit() }.take(30))
        assertTrue("$what (after ${ms}ms) · seen=$seen", done)
    }
    private fun click(tag: String) {
        wait("tag $tag") { has(tag) }
        rule.onAllNodesWithTag(tag, true).onFirst().also { runCatching { it.performScrollTo() } }.performClick(); rule.waitForIdle()
    }

    @Test fun a_libraryWatchlistAndListsShowInTheTrackingTab() {
        rule.setContent { MTPlayerTheme { TrackedListsScreen(onBack = {}, onOpenSettings = {}, onOpenTitle = {}) } }
        wait("Refract library view") { has("tracked_refract_library") && hasLabel("Severance") }
        assertTrue("Watching shows only in-progress titles", !hasLabel("Dark Waters R61"))
        click("tracked_status_completed"); wait("completed title") { hasLabel("Dark Waters R61") }
        click("tracked_status_paused"); wait("second page read (on hold)") { hasLabel("Paprika R61") }
        assertTrue("library read with the key, both pages · $seen", seen.count { it.startsWith("GET getrefract.app/v1/library $good") } >= 2)
        FirstRun.shot("r61_rf_library")
        click("tracked_refract_watchlist"); wait("watchlist title") { hasLabel("Dune R61 Watch") }
        assertTrue("status chips hidden on the watchlist", !has("tracked_status_completed"))
        FirstRun.shot("r61_rf_watchlist")
        click("tracked_refract_lists"); wait("custom list chip and its title") { has("tracked_refract_list_l_cozy") && hasLabel("Cozy Show R61") }
        assertTrue("smart lists are not offered (v1 does not serve them)", !has("tracked_refract_list_l_smart"))
        FirstRun.shot("r61_rf_lists")
        log("tab ok · $seen")
    }

    @Test fun b_aKeyWithoutListsReadSaysWhichScope() {
        listsAllowed = false
        rule.setContent { MTPlayerTheme { TrackedListsScreen(onBack = {}, onOpenSettings = {}, onOpenTitle = {}) } }
        click("tracked_refract_lists")
        wait("scope message") { has("tracked_error") && hasLabel("Lists read") }
        log("scope message shown")
    }

    @Test fun c_streamDetailsTrackerHasRefract() {
        rule.setContent { MTPlayerTheme { TrackButton("r61-rf-${System.currentTimeMillis()}", "Severance", manga = false, year = 2022) } }
        click("track_button")
        wait("Refract row on the list") { has("track_row_refract") && hasLabel("On your list") }
        FirstRun.shot("r61_rf_tracker_row")
        click("track_status_refract_paused")
        wait("save button") { has("track_save_refract") }
        click("track_save_refract")
        val until = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < until && seen.none { it.startsWith("PUT getrefract.app/v1/library/sh_sev") }) Thread.sleep(100)
        log("seen=$seen")
        assertTrue("status sent with the key · $seen", seen.any { it == "PUT getrefract.app/v1/library/sh_sev $good {\"status\":\"on_hold\"}" })
        assertTrue("on hold takes it off the watchlist · $seen", seen.any { it.startsWith("DELETE getrefract.app/v1/watchlist/sh_sev $good") })
        val hits = TitleTrack.search(fake, TrackerLists.Service.REFRACT, "Severance", manga = false)
        assertTrue("search by title finds the Refract title · $hits", hits.any { it.id == "sh_sev" && it.type == "show" })
    }
}
