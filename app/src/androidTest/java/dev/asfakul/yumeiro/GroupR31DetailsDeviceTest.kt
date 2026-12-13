/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lagradost.cloudstream3.Actor
import com.lagradost.cloudstream3.ActorData
import com.lagradost.cloudstream3.ActorRole
import com.lagradost.cloudstream3.DubStatus
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.LoadResponse.Companion.addAniListId
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.addEpisodes
import com.lagradost.cloudstream3.newAnimeLoadResponse
import com.lagradost.cloudstream3.newAnimeSearchResponse
import com.lagradost.cloudstream3.newEpisode
import com.lagradost.cloudstream3.utils.ExtractorLink
import dev.asfakul.yumeiro.online.OnlineBookmarks
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.sources.SourceHub
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * r31 §9 (group G) on a real title page. A CloudStream extension in the app's own engine answers an anime with two
 * seasons (24 and 8 episodes), Sub and Dub, a voice actor and recommendations; the AniList answers (studios,
 * relations) are local. Checks on screen:
 *  - Play, Download and Favourite are one row under the banner; My List is in the banner's top-right corner;
 *  - tabs Audio and Season, Details, Relations, Cast, Production in that order, Audio and Season picked;
 *  - 5 episodes, then "Show more (24)" adds 10 (15), then the rest; the Season and Audio dropdowns switch;
 *  - the Relations tab lists the sequel; Cast lists the voice actor; "More like this" is still on the page.
 * Log tag YuR31Details, lines `R31DET <check> PASS|FAIL`.
 */
@RunWith(AndroidJUnit4::class)
class GroupR31DetailsDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val perms = StartupPermissionsRule()
    @get:Rule(order = 2) val rule = createAndroidComposeRule<MainActivity>()

    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val tag = System.nanoTime().toString().takeLast(6)
    private val alId = 970_000 + tag.toInt() % 20_000
    private val show = "Yu Tabs Show $tag"
    private val api = "YuTabs $tag"
    private val base = "https://tabs$tag.invalid"
    private val url = "$base/title/1"
    private fun log(s: String) = Log.i("YuR31Details", s)
    private val results = mutableListOf<Pair<String, Boolean>>()
    private fun check(name: String, ok: Boolean, info: String = "") {
        results += name to ok; log("R31DET $name ${if (ok) "PASS" else "FAIL"} $info")
        if (!ok) FirstRun.shot("r31_det_fail_$name")
    }

    class Tabs(override var name: String, override var mainUrl: String, private val show: String, private val alId: Int) : MainAPI() {
        override val supportedTypes = setOf(TvType.Anime)
        override suspend fun load(url: String): LoadResponse = newAnimeLoadResponse(show, url, TvType.Anime) {
            plot = "Tabs test title."
            year = 2026
            tags = listOf("Action", "Drama")
            val eps = (1..24).map { n -> newEpisode("$mainUrl/s1e$n", { name = "S1 Ep $n"; episode = n; season = 1 }, false) } +
                (1..8).map { n -> newEpisode("$mainUrl/s2e$n", { name = "S2 Ep $n"; episode = n; season = 2 }, false) }
            addEpisodes(DubStatus.Subbed, eps)
            addEpisodes(DubStatus.Dubbed, eps.map { e -> newEpisode(e.data + "?dub", { name = e.name; episode = e.episode; season = e.season }, false) })
            actors = listOf(ActorData(Actor("Yu Hero $show"), ActorRole.Main, voiceActor = Actor("Yu Voice $show")))
            recommendations = (1..6).map { n -> newAnimeSearchResponse("Rec $n $show", "$mainUrl/rec/$n", TvType.Anime) }
            addAniListId(alId)
        }
        override suspend fun loadLinks(data: String, isCasting: Boolean, subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit) = false
    }

    @After fun tearDown() {
        SourceHub.remove(BRIDGE)
        runCatching { OnlineBookmarks.remove(ctx, api, url) }
    }

    private fun has(t: String) = rule.onAllNodesWithTag(t, true).fetchSemanticsNodes().isNotEmpty()
    private fun hasText(t: String, sub: Boolean = true) = rule.onAllNodesWithText(t, substring = sub, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun list(): SemanticsNodeInteraction = rule.onNodeWithTag("online_detail_list")
    private fun scrollTo(t: String) = runCatching { list().performScrollToNode(hasTestTag(t)); rule.waitForIdle(); true }.getOrDefault(false)
    private fun scrollToTile(n: Int) = runCatching { list().performScrollToNode(hasTestTag("online_episode") and androidx.compose.ui.test.hasText("$n")); rule.waitForIdle(); true }.getOrDefault(false)
    private fun bounds(t: String) = rule.onAllNodesWithTag(t, true).fetchSemanticsNodes().firstOrNull()?.let { n -> rule.runOnUiThread { n.boundsInRoot } }
    private fun selected(t: String) = rule.onAllNodesWithTag(t, true).fetchSemanticsNodes().firstOrNull()?.config?.getOrElse(SemanticsProperties.Selected) { false } == true
    private fun settle(ms: Long = 600) { rule.waitForIdle(); SystemClock.sleep(ms); rule.waitForIdle() }
    private fun waitOk(ms: Long = 15_000, ok: () -> Boolean) = runCatching { rule.waitUntil(ms) { runCatching(ok).getOrDefault(false) }; true }.getOrDefault(false)
    private fun tap(t: String) { FirstRun.tapVisible(rule, t); settle() }

    /** Local AniList answers (studios and relations), set when the hooks exist (fail-before: the relations one doesn't). */
    private fun hooks(): String {
        val studios = runCatching {
            val f = Class.forName("dev.asfakul.yumeiro.online.meta.TitleFacts").getDeclaredField("aniList").apply { isAccessible = true }
            val fn: suspend (String, JSONObject) -> JSONObject? = { _, _ ->
                JSONObject("""{"Media":{"studios":{"edges":[{"isMain":true,"node":{"name":"Yu Studio $tag","isAnimationStudio":true}}]}}}""")
            }
            f.set(null, fn); true
        }.getOrDefault(false)
        val rel = runCatching {
            val f = Class.forName("dev.asfakul.yumeiro.online.meta.TitleRelations").getDeclaredField("aniList").apply { isAccessible = true }
            val fn: suspend (String, JSONObject) -> JSONObject? = { _, _ ->
                JSONObject("""{"Media":{"relations":{"edges":[{"relationType":"SEQUEL","node":{"id":${alId + 1},"type":"ANIME","format":"TV","isAdult":false,
                    "title":{"english":"Yu Sequel $tag","romaji":"Yu Zoku"},"seasonYear":2027,"coverImage":{"large":null}}}]}}}""")
            }
            f.set(null, fn); true
        }.getOrDefault(false)
        return "studios=$studios relations=$rel"
    }

    @Test fun titlePageTabsActionsAndEpisodeWindow() {
        log("R31DET hooks ${hooks()}")
        FirstRun.toTabs(rule)
        SourceHub.publishVideo(BRIDGE, SourceHub.Ecosystem.CLOUDSTREAM, listOf(Tabs(api, base, show, alId)))
        OnlineRepository.clearCaches()
        OnlineRepository.previews["$api|$url"] = OnlineItem(show, url, api, null, type = "Anime", year = 2026)
        rule.runOnUiThread { com.lagradost.cloudstream3.utils.AppContextUtils.loadResult(url, api, show) }
        check("page_ready", waitOk(60_000) { has("online_detail_list") && has("online_detail_play") })
        settle(1_500)
        FirstRun.shot("r31_det_a_top")

        // Play / Download / Favourite in one row under the banner; My List in the banner's top-right corner.
        val play = bounds("online_detail_play"); val dl = bounds("online_detail_download"); val fav = bounds("online_detail_favorite")
        val row = play != null && dl != null && fav != null && kotlin.math.abs(play.center.y - dl.center.y) < 8f && kotlin.math.abs(play.center.y - fav.center.y) < 8f &&
            play.right <= dl.left + 1f && dl.right <= fav.left + 1f
        check("actions_one_row", row && has("online_detail_actions"), "play=$play dl=$dl fav=$fav")
        val width = rule.onAllNodes(isRoot(), true).fetchSemanticsNodes().maxOf { it.size.width }
        val my = bounds("online_detail_mylist"); val poster = bounds("online_detail_poster")
        check("mylist_top_right", my != null && poster != null && my.right > width * 0.75f && my.bottom < poster.top, "mylist=$my poster=$poster w=$width")
        tap("online_detail_mylist")
        check("mylist_added", waitOk { OnlineBookmarks.items.value.any { it.api == api && it.url == url && it.listed } })
        // Q4 (r52): adding asks for the title's categories; Save keeps the default (Planning).
        check("mylist_asks_category", waitOk(8_000) { has("lib_cat_pick_sheet") })
        tap("lib_cat_pick_save")
        check("mylist_category_closed", waitOk { !has("lib_cat_pick_sheet") })
        tap("online_detail_mylist")
        check("mylist_menu", waitOk { has("online_mylist_remove") && has("online_mylist_status") })
        FirstRun.shot("r31_det_b_mylist_menu")
        tap("online_mylist_remove")
        check("mylist_removed", waitOk { OnlineBookmarks.items.value.none { it.api == api && it.url == url && it.listed } })

        // Tabs in the owner's order, Audio and Season first and picked.
        scrollTo("online_detail_tabs")
        check("tabs_shown", waitOk(20_000) { has("online_detail_tabs") && has("online_tab_episodes") && has("online_tab_details") && has("online_tab_cast") })
        check("relations_tab", waitOk(20_000) { has("online_tab_relations") })
        val order = listOf("online_tab_episodes", "online_tab_details", "online_tab_relations", "online_tab_cast").map { bounds(it)?.left ?: -1f }
        check("tabs_order", order.all { it >= 0f } && order.zipWithNext().all { (a, b) -> a < b }, "lefts=$order")
        check("episodes_tab_picked", selected("online_tab_episodes"))

        // 5 episodes, then Show more (24) adds 10.
        check("first_five", scrollToTile(5) && !scrollToTile(6))
        check("show_more_label", scrollTo("online_episodes_more") && hasText("(24)"))
        FirstRun.shot("r31_det_c_five")
        tap("online_episodes_more")
        check("plus_ten", scrollToTile(15) && !scrollToTile(16))
        scrollTo("online_episodes_more"); tap("online_episodes_more")
        check("all_shown", scrollToTile(24) && !has("online_episodes_more"))

        // Season dropdown: Season 2 has 8 episodes (5 shown, Show more (8)).
        scrollTo("online_seasons"); tap("online_seasons")
        check("season_menu", waitOk { rule.onAllNodesWithTag("online_seasons_option", true).fetchSemanticsNodes().size == 2 })
        FirstRun.shot("r31_det_d_season_menu")
        rule.onAllNodesWithTag("online_seasons_option", true)[1].let { n -> if (dev.asfakul.yumeiro.Edition.isTv) n.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) else n.performClick() }
        settle()
        check("season_two", scrollTo("online_episodes_more") && hasText("(8)"))

        // Audio dropdown: Dub.
        scrollTo("online_audio"); tap("online_audio")
        check("audio_menu", waitOk { has("online_version_Dub") && has("online_version_Sub") })
        tap("online_version_Dub")
        check("audio_dub", waitOk { rule.onAllNodes(hasTestTag("online_audio") and androidx.compose.ui.test.hasAnyDescendant(hasText("Dub", substring = true)), true).fetchSemanticsNodes().isNotEmpty() })
        FirstRun.shot("r31_det_e_dub")
        check("dub_keeps_season", waitOk { rule.onAllNodes(hasTestTag("online_seasons") and androidx.compose.ui.test.hasAnyDescendant(hasText("Season 2", substring = true)), true).fetchSemanticsNodes().isNotEmpty() })

        // Relations and Cast tabs.
        scrollTo("online_detail_tabs"); tap("online_tab_relations")
        check("relations_list", waitOk { selected("online_tab_relations") && has("online_relation") && hasText("Yu Sequel $tag") })
        FirstRun.shot("r31_det_f_relations")
        scrollTo("online_detail_tabs"); tap("online_tab_cast")
        check("cast_voice", waitOk { scrollTo("online_detail_cast") && hasText("Yu Voice $show") })
        scrollTo("online_detail_tabs"); tap("online_tab_details")
        check("details_about", waitOk { scrollTo("online_detail_about") })

        // Kept: More like this.
        check("more_like_this", runCatching { list().performScrollToNode(hasText("Rec 1 $show", substring = true)); true }.getOrDefault(false))
        FirstRun.shot("r31_det_g_more")

        val failed = results.filter { !it.second }.map { it.first }
        log("R31DET_RESULT ${if (failed.isEmpty()) "PASS" else "FAIL $failed"}")
        assertTrue("r31 §9 checks failed: $failed", failed.isEmpty())
    }

    private companion object { const val BRIDGE = "yu-r31-details" }
}
