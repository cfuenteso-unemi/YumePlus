package dev.asfakul.yumeiro

import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.meta.TitleFacts
import dev.asfakul.yumeiro.player.VideoPrefs
import dev.asfakul.yumeiro.stream.StreamRequest
import dev.asfakul.yumeiro.ui.screens.online.AgeBadge
import dev.asfakul.yumeiro.ui.screens.online.HeroTrailer
import dev.asfakul.yumeiro.ui.screens.online.HeroTrailers
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * 22-Dec item 11: a title page's trailer starts only after the real backdrop has shown for a second, plays muted and
 * fades in on its first frame; Wi-Fi only by default, never with the setting off. The age rating is its own badge.
 * The trailer stream is a bundled clip (a test stands in for the YouTube extractor; the player path is the real one).
 * Log tag R70_TRAILER, RESULT_TRAILER PASS.
 */
@RunWith(AndroidJUnit4::class)
class R70HeroTrailerDeviceTest {
    @get:Rule val rule = createComposeRule()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx = inst.targetContext
    private val trailer = TitleFacts.Trailer("Official Trailer", "https://www.youtube.com/watch?v=r70trailer1")
    private var asked = 0
    private lateinit var before: VideoPrefs.HeroTrailer

    private fun log(s: String) = Log.i("R70_TRAILER", s)
    private fun tagged(t: String) = rule.onAllNodesWithTag(t, true).fetchSemanticsNodes()
    private fun waitFor(what: String, ms: Long = 20_000, ok: () -> Boolean) {
        runCatching { rule.waitUntil(ms) { ok() } }.onFailure { throw AssertionError("timed out: $what", it) }
    }

    @Before fun setUp() {
        VideoPrefs.init(ctx)
        before = VideoPrefs.heroTrailer.value
        dev.asfakul.yumeiro.online.OnlineRuntime.init(ctx)
        dev.asfakul.yumeiro.cache.DataCache.init(ctx)
        val clip = File(ctx.cacheDir, "r70_trailer.mp4")
        inst.context.assets.open("yumeiro_test_clip.mp4").use { i -> clip.outputStream().use { i.copyTo(it) } }
        HeroTrailers.resolveForTest = { asked++; StreamRequest(url = android.net.Uri.fromFile(clip).toString(), title = it.name) }
    }

    @After fun down() {
        HeroTrailers.resolveForTest = null
        HeroTrailers.unmeteredForTest = null
        VideoPrefs.setHeroTrailer(ctx, before)
    }

    @Test fun trailerWaitsASecondThenFadesInMutedAndFollowsTheSetting() {
        VideoPrefs.setHeroTrailer(ctx, VideoPrefs.HeroTrailer.WIFI)
        HeroTrailers.unmeteredForTest = true
        var page by mutableStateOf(1)
        val start = SystemClock.elapsedRealtime()
        rule.setContent {
            MTPlayerTheme {
                if (page == 1) Box(Modifier.fillMaxWidth().height(260.dp)) { HeroTrailer(listOf(trailer), HeroTrailers.Ask("Test", null, null), Modifier.fillMaxWidth().height(260.dp)) }
                if (page == 2) Box(Modifier.fillMaxWidth().height(260.dp)) { HeroTrailer(listOf(trailer), HeroTrailers.Ask("Test", null, null), Modifier.fillMaxWidth().height(260.dp)) }
                if (page == 3) AgeBadge("PG-13")
            }
        }
        // The first second: the backdrop alone (no trailer layer, nothing asked).
        while (SystemClock.elapsedRealtime() - start < 700) { rule.waitForIdle(); java.util.concurrent.locks.LockSupport.parkNanos(50_000_000) }
        assertTrue("no trailer in the first second", tagged("hero_trailer").isEmpty())
        assertEquals("nothing asked in the first second", 0, asked)
        waitFor("the trailer plays") {
            tagged("hero_trailer").any { it.config.getOrNull(SemanticsProperties.StateDescription) == "playing" }
        }
        log("asked after ${HeroTrailers.lastStartAfterMs} ms")
        assertTrue("asked only after the 1 s hold: ${HeroTrailers.lastStartAfterMs}", HeroTrailers.lastStartAfterMs >= HeroTrailers.DELAY_MS)
        assertTrue("the sound toggle once it plays", tagged("hero_trailer_sound").isNotEmpty())

        // Mobile data with "On Wi-Fi": the backdrop stays still.
        page = 0; rule.waitForIdle()
        HeroTrailers.unmeteredForTest = false
        val askedBefore = asked
        page = 2; rule.waitForIdle()
        val t0 = SystemClock.elapsedRealtime()
        while (SystemClock.elapsedRealtime() - t0 < 2_500) { rule.waitForIdle(); java.util.concurrent.locks.LockSupport.parkNanos(100_000_000) }
        assertTrue("no trailer on mobile data", tagged("hero_trailer").isEmpty())
        assertEquals("not even asked on mobile data", askedBefore, asked)

        // Setting off: never.
        page = 0; rule.waitForIdle()
        HeroTrailers.unmeteredForTest = true
        VideoPrefs.setHeroTrailer(ctx, VideoPrefs.HeroTrailer.OFF)
        page = 2; rule.waitForIdle()
        val t1 = SystemClock.elapsedRealtime()
        while (SystemClock.elapsedRealtime() - t1 < 2_500) { rule.waitForIdle(); java.util.concurrent.locks.LockSupport.parkNanos(100_000_000) }
        assertTrue("no trailer with the setting off", tagged("hero_trailer").isEmpty())
        assertEquals("not asked with the setting off", askedBefore, asked)

        page = 3
        waitFor("the age badge") { tagged("online_detail_age").isNotEmpty() }
        val said = tagged("online_detail_age").first().config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull()
        assertEquals("Age rating PG-13", said)
        log("RESULT_TRAILER PASS")
    }
}
