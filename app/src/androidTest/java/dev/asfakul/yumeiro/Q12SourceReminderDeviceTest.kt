/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lagradost.cloudstream3.DubStatus
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.NextAiring
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.addEpisodes
import com.lagradost.cloudstream3.newAnimeLoadResponse
import com.lagradost.cloudstream3.newEpisode
import com.lagradost.cloudstream3.utils.ExtractorLink
import dev.asfakul.yumeiro.notify.Inbox
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.online.upcoming.ReleaseReminders
import dev.asfakul.yumeiro.online.upcoming.UpcomingFilter
import dev.asfakul.yumeiro.sources.SourceHub
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

/**
 * Q12 (r52, owner: "reminders for upcoming stream episodes, per provider or all providers"). An extension (local, no
 * network) lists its title's next episode in 3 hours. The title page offers a bell; tapping it keeps a reminder for
 * that episode, and the reminder run after the air time posts the "is out" notice. Before the fix only titles in
 * the Upcoming calendars had a bell, so a title from an extension showed the date and nothing to tap. Log tag YuQ12.
 */
@RunWith(AndroidJUnit4::class)
class Q12SourceReminderDeviceTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val tag = System.nanoTime().toString().takeLast(6)
    private val show = "Yu Q12 Show $tag"
    private val api = "YuQ12 $tag"
    private val base = "https://q12$tag.invalid"
    private val url = "$base/title/1"
    private val airAt = System.currentTimeMillis() / 1000 + 3 * 3_600
    private val key get() = "ANIME:" + UpcomingFilter.fold(show)
    private fun log(s: String) = Log.i("YuQ12", s)

    inner class Site : MainAPI() {
        override var name = api
        override var mainUrl = base
        override val supportedTypes = setOf(TvType.Anime)
        override suspend fun load(url: String): LoadResponse = newAnimeLoadResponse(show, url, TvType.Anime) {
            nextAiring = NextAiring(episode = 4, unixTime = airAt, season = 1)
            addEpisodes(DubStatus.Subbed, (1..3).map { n -> newEpisode("$mainUrl/e$n", { episode = n; season = 1 }, false) })
        }
        override suspend fun loadLinks(data: String, isCasting: Boolean, subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit) = false
    }

    private fun has(t: String) = rule.onAllNodesWithTag(t, true).fetchSemanticsNodes().isNotEmpty()

    @Test fun a_aTitleFromAnExtensionCanRemindItsNextEpisode() {
        FirstRun.toTabs(rule)
        SourceHub.publishVideo(BRIDGE, SourceHub.Ecosystem.CLOUDSTREAM, listOf(Site()))
        OnlineRepository.clearCaches()
        OnlineRepository.previews["$api|$url"] = OnlineItem(show, url, api, null, type = "Anime", year = 2026)
        rule.runOnUiThread { com.lagradost.cloudstream3.utils.AppContextUtils.loadResult(url, api, show) }
        rule.waitUntil(60_000) { has("online_detail_list") || has("online_detail_error") || has("online_detail_missing") }
        runCatching { rule.onNodeWithTag("online_detail_list").performScrollToNode(hasTestTag("online_detail_next_airing")) }
        rule.waitForIdle()
        val airing = has("online_detail_next_airing")
        val bell = runCatching { rule.waitUntil(10_000) { has("online_detail_remind") }; true }.getOrDefault(false)
        log("Q12 page next_airing=$airing bell=$bell")
        FirstRun.shot("q12_title_bell")
        assertTrue("the page shows the next episode", airing)
        assertTrue("the next episode has a bell", bell)
        FirstRun.tapVisible(rule, "online_detail_remind", 10_000)
        rule.waitUntil(10_000) { ReleaseReminders.all.value.any { it.key == key } }
        val r = ReleaseReminders.all.value.first { it.key == key }
        log("Q12 reminder ${r.key} day=${r.day} time=${r.time} label=${r.label}")
        assertTrue("the reminder is for S1 E4 (${r.label})", r.label == "S1 E4")
        // The reminder run after the air time posts the notice (the calendars may add nothing; no network needed).
        val sent = runBlocking { ReleaseReminders.run(ctx, Instant.ofEpochSecond(airAt + 60)) }
        Inbox.ensureLoaded(ctx)
        val notice = Inbox.items.value.firstOrNull { it.id.startsWith("rel-$key") }
        log("Q12 sent=$sent notice=${notice?.title}")
        assertTrue("the 'is out' notice was posted ($sent)", notice != null)
        log("Q12_RESULT PASS")
    }

    @After fun tearDown() {
        runCatching { ReleaseReminders.remove(ctx, key) }
        SourceHub.remove(BRIDGE)
    }

    private companion object { const val BRIDGE = "yu-q12" }
}
