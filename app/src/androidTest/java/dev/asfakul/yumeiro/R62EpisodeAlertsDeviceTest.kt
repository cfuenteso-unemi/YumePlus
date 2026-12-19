/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.content.Context
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import dev.asfakul.yumeiro.notify.AutoDownloadRules
import dev.asfakul.yumeiro.notify.EpisodeAlerts
import dev.asfakul.yumeiro.notify.Inbox
import dev.asfakul.yumeiro.online.NewEpisodesWorker
import dev.asfakul.yumeiro.online.OnlineBookmarks
import dev.asfakul.yumeiro.online.OnlineDetail
import dev.asfakul.yumeiro.online.OnlineEpisode
import dev.asfakul.yumeiro.online.OnlineItem
import dev.asfakul.yumeiro.online.OnlineKind
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.TimeZone
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

/**
 * r62 item 11, the real NewEpisodesWorker run by WorkManager against a fake source (no extension, no network):
 *  a: the source gains episode 13: one inbox item (one notification) for it; re-runs post nothing more, also after the
 *     time zone changes (the stored time is the same UTC instant) and after the source briefly lists one fewer.
 *  b: auto-download: off → nothing queued; on but this title not picked → nothing; on + picked but no Wi-Fi with
 *     Wi-Fi only → held; on Wi-Fi → queued once (the held one too), never again on re-runs.
 * Log tag R62ALERT: RESULT_<x> PASS.
 */
@RunWith(AndroidJUnit4::class)
class R62EpisodeAlertsDeviceTest {
    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val api = "R62Fake"
    private val url = "https://fake.test/show/r62"
    private val key = "$api|$url"
    @Volatile private var count = 12
    private val queued = CopyOnWriteArrayList<String>()
    private var zone: TimeZone = TimeZone.getDefault()

    private fun detail(n: Int) = OnlineDetail(
        api = api, url = url, name = "R62 Alert Show", kind = OnlineKind.ANIME, type = "Anime", posterUrl = null, backgroundUrl = null,
        posterHeaders = emptyMap(), plot = null, year = 2026, tags = emptyList(), durationMin = 24, score = null, contentRating = null,
        playData = null,
        episodes = mapOf("Sub" to (1..n).map { OnlineEpisode("ep-$it", "Episode $it", 1, it, null, null, 24) }),
        seasonNames = emptyMap(), recommendations = emptyList(),
    )

    private fun inboxForTitle() = Inbox.items.value.filter { it.kind == Inbox.Kind.EPISODE && it.id.startsWith("ep-$key-") }

    private fun runWorker() {
        val wm = WorkManager.getInstance(ctx)
        val req = OneTimeWorkRequestBuilder<NewEpisodesWorker>().build()
        wm.enqueue(req).result.get(10, TimeUnit.SECONDS)
        val end = System.currentTimeMillis() + 60_000
        while (System.currentTimeMillis() < end) {
            val s = wm.getWorkInfoById(req.id).get(5, TimeUnit.SECONDS)?.state
            if (s == WorkInfo.State.SUCCEEDED) return
            if (s == WorkInfo.State.FAILED || s == WorkInfo.State.CANCELLED) error("worker $s")
            Thread.sleep(100)
        }
        error("worker did not finish")
    }

    @Before fun setUp() {
        zone = TimeZone.getDefault()
        EpisodeAlerts.resetForTests(ctx)
        AutoDownloadRules.init(ctx)
        AutoDownloadRules.setEnabled(ctx, false); AutoDownloadRules.setTitle(ctx, key, false); AutoDownloadRules.setWifiOnly(ctx, true)
        AutoDownloadRules.setMinFreeMb(ctx, 128)
        OnlineBookmarks.ensureLoaded(ctx)
        OnlineBookmarks.remove(ctx, api, url)
        OnlineBookmarks.save(ctx, OnlineItem("R62 Alert Show", url, api, null, type = "Anime"), OnlineBookmarks.Status.WATCHING, episodes = 12)
        OnlineBookmarks.setNotify(ctx, api, url, true)
        Inbox.ensureLoaded(ctx)
        inboxForTitle().forEach { Inbox.remove(ctx, it.id) }
        NewEpisodesWorker.detailForTest = { b -> if (b.key == key) detail(count) else null }
        NewEpisodesWorker.enqueueForTest = { _, _, picks -> picks.forEach { queued += "s${it.second.season}e${it.second.episode}" }; picks.size }
        NewEpisodesWorker.unmeteredForTest = true
    }

    @After fun tearDown() {
        TimeZone.setDefault(zone)
        NewEpisodesWorker.detailForTest = null; NewEpisodesWorker.enqueueForTest = null; NewEpisodesWorker.unmeteredForTest = null
        inboxForTitle().forEach { Inbox.remove(ctx, it.id) }
        OnlineBookmarks.remove(ctx, api, url)
        AutoDownloadRules.setEnabled(ctx, false); AutoDownloadRules.setTitle(ctx, key, false)
        EpisodeAlerts.resetForTests(ctx)
    }

    @Test fun a_oneAlertPerNewEpisode() {
        count = 12; runWorker()
        assertEquals("first check (12, as saved) announces nothing", 0, inboxForTitle().size)
        count = 13; runWorker()
        val first = inboxForTitle()
        assertEquals("one alert for episode 13: $first", 1, first.size)
        val at = first.single().at
        assertTrue("stored at now (UTC ms)", Math.abs(System.currentTimeMillis() - at) < 120_000)
        runWorker(); runWorker()
        assertEquals("re-runs post nothing", 1, inboxForTitle().size)
        TimeZone.setDefault(TimeZone.getTimeZone(if (zone.rawOffset == 6 * 3_600_000) "America/Los_Angeles" else "Asia/Dhaka"))
        runWorker()
        assertEquals("time-zone change posts nothing", 1, inboxForTitle().size)
        assertEquals("the stored instant is unchanged", at, inboxForTitle().single().at)
        count = 12; runWorker(); count = 13; runWorker()
        assertEquals("a source briefly listing one fewer does not re-announce", 1, inboxForTitle().size)
        count = 14; runWorker()
        assertEquals("episode 14 is one more alert", 2, inboxForTitle().size)
        assertTrue(queued.isEmpty())
        Log.i(TAG, "RESULT_a PASS")
    }

    @Test fun b_autoDownloadOnlyWhenOnAndPicked() {
        count = 12; runWorker()
        count = 13; runWorker()
        assertTrue("auto-download off: nothing queued $queued", queued.isEmpty())
        AutoDownloadRules.setEnabled(ctx, true)
        count = 14; runWorker()
        assertTrue("title not picked: nothing queued $queued", queued.isEmpty())
        AutoDownloadRules.setTitle(ctx, key, true)
        NewEpisodesWorker.unmeteredForTest = false
        count = 15; runWorker()
        assertTrue("Wi-Fi only on mobile data: held $queued", queued.isEmpty())
        NewEpisodesWorker.unmeteredForTest = true
        runWorker()
        assertEquals("on Wi-Fi the held episode is queued", listOf("s1e15"), queued.toList())
        count = 16; runWorker(); runWorker()
        assertEquals("the next one once, never again", listOf("s1e15", "s1e16"), queued.toList())
        assertEquals("alerts still one per episode", 4, inboxForTitle().size)
        Log.i(TAG, "RESULT_b PASS")
    }

    private companion object { const val TAG = "R62ALERT" }
}
