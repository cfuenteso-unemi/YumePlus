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
import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.SearchResponseList
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.newSearchResponseList
import com.lagradost.cloudstream3.newTvSeriesSearchResponse
import dev.asfakul.yumeiro.diagnostics.CircuitBreaker
import dev.asfakul.yumeiro.diagnostics.YuError
import dev.asfakul.yumeiro.intel.Interest
import dev.asfakul.yumeiro.intel.Interest.Kind
import dev.asfakul.yumeiro.intel.Interest.Lean
import dev.asfakul.yumeiro.intel.Interest.State
import dev.asfakul.yumeiro.intel.MusicTaste
import dev.asfakul.yumeiro.intel.MusicTaste.Outcome
import dev.asfakul.yumeiro.online.OnlineDetail
import dev.asfakul.yumeiro.online.OnlineEpisode
import dev.asfakul.yumeiro.online.OnlineErrors
import dev.asfakul.yumeiro.online.OnlineKind
import dev.asfakul.yumeiro.online.OtherSources
import dev.asfakul.yumeiro.online.anticipation.Anticipator
import dev.asfakul.yumeiro.security.Privacy
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.youtube.YtHistory
import dev.asfakul.yumeiro.youtube.YtItem
import dev.asfakul.yumeiro.youtube.music.SpeedDial
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import java.net.UnknownHostException
import java.util.concurrent.atomic.AtomicInteger

/**
 * 22-Dec items 59, 61, 62, 64, 70, 71, 76 and 82 on a real Android runtime with the app's real stores on disk.
 * "Reload" = the in-memory copy is dropped and read back from the device's own files, as after a restart.
 * One line per item: "R76_BACKLOG <item> PASS".
 */
@RunWith(AndroidJUnit4::class)
class R76BacklogDeviceTest {
    private val ctx: Context = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private fun pass(item: Int, what: String) = Log.i("YuR76Backlog", "R76_BACKLOG $item PASS $what")

    /** Interest saves on its own writer thread: reload from disk until [ok] or 5 s (a restart reads the same file). */
    private fun reloaded(ok: (Interest.Snapshot) -> Boolean): Interest.Snapshot {
        val end = System.currentTimeMillis() + 5_000
        while (true) {
            Interest.resetForTest()
            val s = Interest.snapshot(ctx)
            if (ok(s) || System.currentTimeMillis() > end) return s
            Thread.sleep(100)
        }
    }

    @After fun clean() {
        runCatching { Privacy.setIncognito(ctx, false) }
        runCatching { Interest.clearAll(ctx, null); Interest.setAutoDetect(ctx, false) }
        runCatching { MusicTaste.clear(ctx) }
        runCatching { YtHistory.removeWhere(ctx) { it.id.startsWith("r76-") } }
    }

    @Test fun item59_moreAndLessLikeThisSteerAndSurviveARestart() {
        Interest.clearAll(ctx, null)
        Interest.setMark(ctx, Kind.ANIME, "c", "C", State.INTERESTED)
        Interest.setLike(ctx, Kind.ANIME, "x", "X", Lean.MORE, listOf("Fantasy"))
        Interest.setWeight(ctx, Kind.ANIME, "Horror", Lean.LESS)
        val s = reloaded { it.likes.isNotEmpty() }
        assertEquals(Lean.MORE, s.likes.values.single().lean)
        val tags = mapOf("a" to listOf("Horror"), "b" to listOf("fantasy"), "c" to emptyList(), "d" to emptyList())
        assertEquals(listOf("c", "b", "d", "a"), Interest.discovery(s, { Kind.ANIME }, { it }, listOf("a", "b", "c", "d"), { tags[it].orEmpty() }))
        Interest.setWeight(ctx, Kind.ANIME, "Horror", null)
        assertEquals("undo clears the lean", 0, Interest.snapshot(ctx).lean(Kind.ANIME, "Horror"))
        pass(59, "more/less order c,b,d,a after reload")
    }

    @Test fun item61_listeningHistoryShapesTheSeedsAndAPrivateSessionRecordsNothing() {
        MusicTaste.clear(ctx)
        repeat(3) { MusicTaste.record(ctx, "r76-s$it", "Aimer", Outcome.REPEATED) }
        MusicTaste.record(ctx, "r76-x", "LiSA", Outcome.SKIPPED_EARLY)
        val p = MusicTaste.profile(ctx)
        assertEquals(listOf("YOASOBI", "Aimer"), MusicTaste.seeds(p, listOf("LiSA", "Eve"), setOf("YOASOBI"), emptySet(), 2))
        assertTrue("an early skip never seeds", "LiSA" !in MusicTaste.seeds(p, listOf("LiSA"), emptySet(), emptySet(), 3))
        Privacy.setIncognito(ctx, true)
        MusicTaste.record(ctx, "r76-p", "Eve", Outcome.FINISHED)
        assertTrue("private session records nothing", "r76-p" !in MusicTaste.profile(ctx).songs)
        pass(61, "seeds [YOASOBI, Aimer]; incognito records nothing")
    }

    @Test fun item62_removeFromHistoryLeavesTheSpeedDialAndCanBeUndone() {
        val a = YtItem("r76-a", "https://music.youtube.com/watch?v=r76-a", "Song A", "Artist", music = true)
        val b = YtItem("r76-b", "https://music.youtube.com/watch?v=r76-b", "Song B", "Artist", music = true)
        YtHistory.add(ctx, a); YtHistory.add(ctx, b)
        fun hist() = YtHistory.load(ctx).filter { it.music }
        assertEquals(listOf("r76-b", "r76-a"), SpeedDial.tiles(emptyList(), hist(), emptyList()).map { it.id }.filter { it.startsWith("r76-") })
        val before = YtHistory.removeWhere(ctx) { it.id == "r76-b" && it.music }
        assertTrue("gone from history and so from the speed dial", SpeedDial.tiles(emptyList(), hist(), emptyList()).none { it.id == "r76-b" })
        YtHistory.restore(ctx, before)
        assertTrue("undo brings it back", hist().any { it.id == "r76-b" })
        Interest.setSong(ctx, "r76-a", "Song A", "Artist", 0L)
        assertTrue("Don't play again from history", Interest.snapshot(ctx).blockedSong("r76-a", "Artist", System.currentTimeMillis()))
        Privacy.setIncognito(ctx, true)
        YtHistory.add(ctx, YtItem("r76-c", "https://music.youtube.com/watch?v=r76-c", "Song C", "Artist", music = true))
        assertTrue("private session pauses history", hist().none { it.id == "r76-c" })
        pass(62, "remove + undo + don't play again + private session")
    }

    @Test fun item64_implicitSignalsLearnOnlyWhenOnAndNeverInPrivateOrLibrary() {
        Interest.clearAll(ctx, null)
        repeat(6) { Interest.impression(ctx, Kind.VIDEO, "o|z|1", "Z") }
        assertNull("off by default", Interest.snapshot(ctx).mark(Kind.VIDEO, "o|z|1"))
        Interest.setAutoDetect(ctx, true)
        repeat(4) { Interest.impression(ctx, Kind.VIDEO, "o|z|1", "Z") }
        Interest.impression(ctx, Kind.VIDEO, "o|z|1", "Z", tapped = true)
        repeat(4) { Interest.impression(ctx, Kind.VIDEO, "o|z|1", "Z") }
        assertNull("a tap resets the count", Interest.snapshot(ctx).mark(Kind.VIDEO, "o|z|1"))
        Interest.impression(ctx, Kind.VIDEO, "o|z|1", "Z")
        val m = reloaded { it.mark(Kind.VIDEO, "o|z|1") != null }.mark(Kind.VIDEO, "o|z|1")
        assertTrue("5th impression marks it, auto, after reload", m?.state == State.NOT_INTERESTED && m.auto)
        repeat(6) { Interest.impression(ctx, Kind.VIDEO, "o|lib|1", "L", protected = true) }
        assertNull(Interest.snapshot(ctx).mark(Kind.VIDEO, "o|lib|1"))
        Privacy.setIncognito(ctx, true)
        repeat(6) { Interest.impression(ctx, Kind.VIDEO, "o|p|1", "P") }
        assertNull(Interest.snapshot(ctx).mark(Kind.VIDEO, "o|p|1"))
        pass(64, "auto-mark after 5, tap resets, library/private never")
    }

    @Test fun item70_errorsAreTypedOnTheDevice() {
        assertEquals(YuError.Kind.NETWORK, YuError.kind(UnknownHostException("api.example.org")))
        assertEquals(YuError.Kind.AUTH, YuError.kind(IOException("HTTP 401")))
        assertEquals(YuError.Kind.PARSE, YuError.kind(org.json.JSONException("Unterminated object")))
        assertEquals(YuError.Kind.EXTENSION, YuError.kind(NullPointerException("ext"), isExtension = { true }))
        pass(70, "typed errors (network/auth/parse/extension)")
    }

    @Test fun item71_breakerOpensIsolatesProbesAndRecovers() {
        var now = 1_000_000L
        val b = CircuitBreaker(CircuitBreaker.Kind.SOURCE_FETCH) { now }
        repeat(3) { b.failure("A") }
        assertEquals(CircuitBreaker.State.OPEN, b.state("A"))
        assertFalse("open fails fast", b.allow("A"))
        assertTrue("others unaffected", b.allow("B"))
        now += 30_000
        assertTrue("one half-open probe", b.allow("A"))
        assertFalse(b.allow("A"))
        b.success("A")
        assertEquals(CircuitBreaker.State.CLOSED, b.state("A"))
        pass(71, "3 failures open, 30 s probe, success closes")
    }

    @Test fun item76_noTechnicalTextReachesTheScreen() {
        listOf("IllegalStateException: closed", "lateinit property api has not been initialized", "boom\n\tat dev.asfakul.yumeiro.X.run(X.kt:1)")
            .forEach { assertTrue(it, OnlineErrors.looksTechnical(it)) }
        listOf("Wrong password", "No internet connection").forEach { assertFalse(it, OnlineErrors.looksTechnical(it)) }
        assertEquals("Plain", OnlineErrors.friendly(IllegalStateException("kotlin.UninitializedPropertyAccessException: lateinit property x"), "Plain"))
        pass(76, "technical text replaced by a plain message")
    }

    private val asked = AtomicInteger()
    private inner class Api(n: String) : MainAPI() {
        override var name = n
        override var mainUrl = "https://r76-${n.lowercase().replace(' ', '-')}.invalid"
        override val supportedTypes = setOf(TvType.TvSeries, TvType.Movie)
        override suspend fun search(query: String, page: Int): SearchResponseList {
            asked.incrementAndGet()
            return newSearchResponseList(listOf(newTvSeriesSearchResponse(query, "$mainUrl/x", TvType.TvSeries)), false)
        }
        override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse? = null
    }

    private fun freshProcess(saved: String) {
        ctx.getSharedPreferences("yu_other_sources", Context.MODE_PRIVATE).edit().putString("mode", saved).commit()
        val o = OtherSources::class.java
        o.getDeclaredField("loaded").apply { isAccessible = true }.setBoolean(OtherSources, false)
        @Suppress("UNCHECKED_CAST")
        (o.getDeclaredField("_mode").apply { isAccessible = true }.get(OtherSources) as MutableStateFlow<OtherSources.Mode>).value = OtherSources.Mode.PARALLEL
    }

    @Test fun item82_otherExtensionsOffIsRespectedOnAColdStart() {
        val bridge = "yu-r76-other-off"
        val was = ctx.getSharedPreferences("yu_other_sources", Context.MODE_PRIVATE).getString("mode", null)
        SourceHub.publishVideo(bridge, SourceHub.Ecosystem.CLOUDSTREAM, listOf(Api("R76 Own"), Api("R76 Other")))
        try {
            freshProcess("OFF")
            val detail = OnlineDetail(
                "R76 Own", "https://r76-own.invalid/s", "R76 Show", OnlineKind.SERIES, "TvSeries", null, null, emptyMap(), null, 2024,
                emptyList(), null, null, null, "s-1", emptyMap(), emptyMap(), emptyList(),
            )
            val ep = OnlineEpisode("https://r76-own.invalid/s/2", "Episode 2", 1, 2, null, null, null)
            val src = Class.forName("dev.asfakul.yumeiro.online.anticipation.LiveSources")
                .getDeclaredConstructor(Context::class.java).apply { isAccessible = true }.newInstance(ctx) as Anticipator.Sources
            val hits = runBlocking { withTimeoutOrNull(15_000) { src.others(Anticipator.Target("R76 Own", detail, "", ep), emptyList()).toList() } }
            assertEquals("another extension was searched although Other extensions is Off", 0, asked.get())
            assertTrue("nothing came from another extension: $hits", hits != null && hits.isEmpty())
            assertFalse(OtherSources.preparedAllowed(OtherSources.modeNow(ctx), "R76 Other"))
            pass(82, "Off on a cold start: 0 searches, 0 hits, prepared link refused")
        } finally {
            SourceHub.remove(bridge)
            freshProcess(was ?: "PARALLEL")
        }
    }
}
