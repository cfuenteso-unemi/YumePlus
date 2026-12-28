/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.net.Uri
import android.util.Log
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.media3.common.C
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkManager
import dev.asfakul.yumeiro.ui.screens.settings.SongCacheCard
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import dev.asfakul.yumeiro.youtube.YouTubeAudioDataSource
import dev.asfakul.yumeiro.youtube.music.SongCache
import dev.asfakul.yumeiro.youtube.music.SongCacheFill
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters

/**
 * 22-Dec item 17 on a real device: a half-played song is finished into the cache and then plays with no network;
 * songs go 15 days after their last play; "Cache played songs for offline" off stops background caching; clear
 * empties it. Log tag YuR65Cache; "R65_CACHE PASS <step>".
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class R65SongCacheDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val rule = createComposeRule()
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val day = 24L * 60 * 60 * 1000
    private fun log(s: String) = Log.i("YuR65Cache", s)
    private fun spec(id: String) = DataSpec(Uri.parse(YouTubeAudioDataSource.uriFor(id)))
    private fun body(seed: Int) = ByteArray(400_000) { ((it + seed) % 251).toByte() }

    private val offline = object : BaseDataSource(true) {
        override fun open(dataSpec: DataSpec): Long = throw java.io.IOException("offline")
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int = throw java.io.IOException("offline")
        override fun getUri(): Uri? = null
        override fun close() {}
    }

    private fun readAll(src: DataSource, id: String, limit: Int = Int.MAX_VALUE): Int {
        src.open(spec(id)); val buf = ByteArray(16_384); var total = 0
        try {
            while (total < limit) { val n = src.read(buf, 0, buf.size); if (n == C.RESULT_END_OF_INPUT) break; total += n }
        } finally { src.close() }
        return total
    }

    @After fun tidy() { SongCache.setEnabled(ctx, true); SongCache.setKeepDays(ctx, 15); SongCache.setMaxMb(ctx, 0); SongCache.clear(ctx) }

    @Test fun a_halfPlayedSongIsFinishedThenPlaysOffline() {
        val id = "r65cacheA"; val b = body(1)
        val read = readAll(SongCache.dataSource(ctx, ByteArrayDataSource(b)), id, limit = 60_000)
        assertTrue("left part-way ($read bytes)", read in 60_000 until b.size)
        assertFalse("not whole yet", SongCache.isComplete(ctx, id))
        SongCache.fill(ctx, id, ByteArrayDataSource(b))
        assertTrue("whole after the background fill", SongCache.isComplete(ctx, id))
        assertEquals(b.size.toLong(), SongCache.sizeOf(ctx, id))
        assertTrue(id in SongCache.cachedIds(ctx))
        assertEquals("second play reads the cache only", b.size, readAll(SongCache.dataSource(ctx, offline), id))
        SongCache.remove(ctx, id)
        assertFalse("removed from the cache", id in SongCache.cachedIds(ctx))
        log("R65_CACHE PASS fill read=$read size=${b.size}")
    }

    @Test fun b_songsGoFifteenDaysAfterTheLastPlay() {
        val now = System.currentTimeMillis()
        listOf("r65old", "r65recent", "r65untimed").forEachIndexed { i, id -> SongCache.fill(ctx, id, ByteArrayDataSource(body(i))) }
        SongCache.touch(ctx, "r65old", now - 16 * day)
        SongCache.touch(ctx, "r65recent", now - 2 * day)
        val removed = SongCache.prune(ctx, now)
        val left = SongCache.cachedIds(ctx)
        assertFalse("16 days without a play: gone", "r65old" in left)
        assertTrue("played 2 days ago: kept", "r65recent" in left)
        assertTrue("cached before the rule: kept", "r65untimed" in left)
        assertTrue("its 15 days start now", SongCache.lastPlayed(ctx, "r65untimed") >= now)
        // Playing again restarts the 15 days.
        SongCache.touch(ctx, "r65recent", now + 10 * day)
        SongCache.prune(ctx, now + 16 * day)
        assertTrue("replayed: its 15 days restarted", "r65recent" in SongCache.cachedIds(ctx))
        log("R65_CACHE PASS retention removed=$removed left=$left")
    }

    @Test fun c_settingsToggleAndClear() {
        SongCache.fill(ctx, "r65clear", ByteArrayDataSource(body(7)))
        rule.setContent { MTPlayerTheme { SongCacheCard() } }
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("setting_ym_song_cache", true).fetchSemanticsNodes().isNotEmpty() }
        assertTrue("default on", SongCache.isEnabled(ctx))
        rule.onAllNodesWithTag("setting_ym_song_cache", true).onFirst().performClick(); rule.waitForIdle()
        assertFalse("switched off", SongCache.isEnabled(ctx))
        SongCacheFill.later(ctx, "r65offsong", 600)
        val off = WorkManager.getInstance(ctx).getWorkInfosForUniqueWork("ym_cache_fill_r65offsong").get()
        assertTrue("off: no background caching queued", off.isEmpty())
        rule.onAllNodesWithTag("setting_ym_song_cache", true).onFirst().performClick(); rule.waitForIdle()
        assertTrue("back on", SongCache.isEnabled(ctx))
        SongCacheFill.later(ctx, "r65onsong", 600)
        val on = WorkManager.getInstance(ctx).getWorkInfosForUniqueWork("ym_cache_fill_r65onsong").get()
        assertEquals("on: the fill is queued", 1, on.size)
        WorkManager.getInstance(ctx).cancelUniqueWork("ym_cache_fill_r65onsong").result.get()
        rule.onAllNodesWithTag("setting_ym_song_cache_clear", true).onFirst().performClick(); rule.waitForIdle()
        rule.waitUntil(10_000) { "r65clear" !in SongCache.cachedIds(ctx) }
        FirstRun.shot("r65_cache_settings")
        log("R65_CACHE PASS settings")
    }

    /** Owner decision (full control): keep-days and size-limit choices, the list of cached songs, per-song remove. */
    @Test fun d_fullControlListRemoveKeepAndLimit() {
        val now = System.currentTimeMillis()
        listOf("r65keep", "r65stale", "r65drop").forEachIndexed { i, id -> SongCache.fill(ctx, id, ByteArrayDataSource(body(20 + i))) }
        SongCache.touch(ctx, "r65keep", now); SongCache.touch(ctx, "r65drop", now)
        SongCache.touch(ctx, "r65stale", now - 8 * day)
        rule.setContent { MTPlayerTheme { SongCacheCard() } }
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("setting_ym_cache_manage", true).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithTag("setting_ym_cache_manage", true).onFirst().performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("setting_ym_cache_item_r65drop", true).fetchSemanticsNodes().isNotEmpty() }
        assertEquals("all three listed", 3, listOf("r65keep", "r65stale", "r65drop").count {
            rule.onAllNodesWithTag("setting_ym_cache_item_$it", true).fetchSemanticsNodes().isNotEmpty()
        })
        FirstRun.shot("r65_cache_list")
        rule.onAllNodesWithTag("setting_ym_cache_del_r65drop", true).onFirst().performClick()
        rule.waitUntil(10_000) { "r65drop" !in SongCache.cachedIds(ctx) }
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("setting_ym_cache_item_r65drop", true).fetchSemanticsNodes().isEmpty() }
        assertTrue("others stay", SongCache.cachedIds(ctx).containsAll(listOf("r65keep", "r65stale")))
        // 7 days: the song last played 8 days ago goes at once.
        rule.onAllNodesWithTag("setting_ym_cache_keep_7", true).onFirst().performClick()
        rule.waitUntil(10_000) { "r65stale" !in SongCache.cachedIds(ctx) }
        assertEquals(7, SongCache.keepDays(ctx))
        assertTrue("played today: kept", "r65keep" in SongCache.cachedIds(ctx))
        rule.onAllNodesWithTag("setting_ym_cache_keep_0", true).onFirst().performClick()
        rule.waitUntil(10_000) { SongCache.keepDays(ctx) == 0 }
        SongCache.touch(ctx, "r65keep", now - 400 * day); SongCache.prune(ctx, now)
        assertTrue("until removed: kept after 400 days", "r65keep" in SongCache.cachedIds(ctx))
        rule.onAllNodesWithTag("setting_ym_cache_limit_500", true).onFirst().performClick()
        rule.waitUntil(10_000) { SongCache.maxMb(ctx) == 500 }
        assertTrue("under the limit: kept", "r65keep" in SongCache.cachedIds(ctx))
        FirstRun.shot("r65_cache_controls")
        log("R65_CACHE PASS control left=${SongCache.cachedIds(ctx)}")
    }
}
