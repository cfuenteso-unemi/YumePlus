/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r76

import android.view.KeyEvent
import dev.asfakul.yumeiro.backup.SecretsBackup
import dev.asfakul.yumeiro.diagnostics.CircuitBreaker
import dev.asfakul.yumeiro.online.OnlineLink
import dev.asfakul.yumeiro.shorts.MainApiShortsSource
import dev.asfakul.yumeiro.shorts.RestShortsProviders
import dev.asfakul.yumeiro.shorts.RestShortsSource
import dev.asfakul.yumeiro.shorts.ShortEpisode
import dev.asfakul.yumeiro.shorts.ShortTitle
import dev.asfakul.yumeiro.shorts.ShortsFeed
import dev.asfakul.yumeiro.shorts.ShortsProviders
import dev.asfakul.yumeiro.shorts.ShortsProviders.Placement
import dev.asfakul.yumeiro.shorts.ShortsSettings
import dev.asfakul.yumeiro.shorts.ShortsSource
import dev.asfakul.yumeiro.stream.StreamFormat
import dev.asfakul.yumeiro.stream.StreamRequest
import dev.asfakul.yumeiro.ui.screens.shorts.ShortsKeys
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Item 84 / r76 Q3b: the Shorts providers system (store, feed, REST shape, settings, keys). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@OptIn(ExperimentalCoroutinesApi::class)
class R84ShortsProvidersTest {
    private fun t(src: String, id: String) = ShortTitle(src, id, "T $id")

    // region store (A, E, F)

    @Test fun a_placementKeepsShortsApartFromVideos() {
        var s = ShortsProviders.State()
        s = ShortsProviders.placed(s, "DramaBox", Placement.SHORTS)
        s = ShortsProviders.placed(s, "Anime X", Placement.BOTH)
        assertEquals(listOf("DramaBox", "Anime X"), s.members)
        assertTrue(ShortsProviders.isShortsOnly("DramaBox", s))
        assertFalse("Both stays in video lists", ShortsProviders.isShortsOnly("Anime X", s))
        val videos = ShortsProviders.videosOnly(listOf("DramaBox", "Anime X", "Movies Y"), s) { it }
        assertEquals("a Shorts-only provider never shows in video lists", listOf("Anime X", "Movies Y"), videos)
        s = ShortsProviders.placed(s, "DramaBox", Placement.VIDEOS)
        assertFalse("DramaBox" in s.members)
        assertEquals(listOf("DramaBox", "Anime X", "Movies Y"), ShortsProviders.videosOnly(listOf("DramaBox", "Anime X", "Movies Y"), s) { it })
    }

    @Test fun b_activeHonoursOrderOffAndPick() {
        var s = ShortsProviders.State(members = listOf("A", "B", "C"))
        s = ShortsProviders.reordered(s, listOf("C", "A"))
        assertEquals(listOf("C", "A", "B"), s.members)
        s = ShortsProviders.enabled(s, "A", false)
        assertEquals(listOf("C", "B"), ShortsProviders.active(s, setOf("A", "B", "C")))
        assertEquals("not installed = not asked", listOf("C"), ShortsProviders.active(s, setOf("C")))
        s = s.copy(pick = "B")
        assertEquals("the person's pick is honoured", listOf("B"), ShortsProviders.active(s, setOf("A", "B", "C")))
        assertEquals("a pick that is gone falls back to all", listOf("C"), ShortsProviders.active(s, setOf("C")))
        s = ShortsProviders.enabled(s, "B", false)
        assertNull("switching the picked one off clears the pick", s.pick)
    }

    @Test fun c_stateRoundTripsAndDropsJunk() {
        val s = ShortsProviders.State(listOf("A", "rest:https://x.example#reelshort"), setOf("A"), setOf("rest:https://x.example#reelshort"), "A")
        val back = ShortsProviders.decode(ShortsProviders.encode(s))
        assertEquals(s.copy(version = 0), back)
        assertEquals(ShortsProviders.State(), ShortsProviders.decode("{not json"))
        assertEquals(setOf<String>(), ShortsProviders.decode("""{"members":["A"],"only":["Z"]}""").only)
    }

    // endregion

    // region feed (B, D: common interface, skip failures)

    private class Fake(override val id: String, private val titles: List<ShortTitle> = emptyList(), private val fail: Throwable? = null, private val gate: CompletableDeferred<Unit>? = null) : ShortsSource {
        override val name get() = id
        var calls = 0
        override suspend fun titles(page: Int): List<ShortTitle> { calls++; gate?.await(); fail?.let { throw it }; return titles }
        override suspend fun episodes(title: ShortTitle) = listOf(ShortEpisode(title, 0, "1"))
        override suspend fun stream(episode: ShortEpisode, maxHeight: Int) = StreamRequest(url = "https://v.example/${episode.title.id}.m3u8")
    }

    @Test fun d_feedRoundRobinsInOrderAndSkipsAProviderThatIsDown() = runTest {
        val breaker = CircuitBreaker(CircuitBreaker.Kind.SOURCE_FETCH)
        val a = Fake("A", listOf(t("A", "1"), t("A", "2"), t("A", "3")))
        val down = Fake("Down", fail = java.io.IOException("offline"))
        val b = Fake("B", listOf(t("B", "1")))
        val feed = ShortsFeed(this, listOf(a, down, b), breaker, io = here())
        feed.start(); advanceUntilIdle()
        // Item 84 E: every provider answered, so the window follows the person's order, one per provider per round.
        assertEquals(listOf("A|1", "B|1", "A|2", "A|3"), feed.items.value.map { it.key })
        assertEquals(ShortsFeed.Health.FAILED, feed.status.value.getValue("Down").health)
        assertTrue(feed.settled)
        feed.stop()
    }

    @Test fun e_openBreakerMeansTheProviderIsNotAsked() = runTest {
        val breaker = CircuitBreaker(CircuitBreaker.Kind.SOURCE_FETCH)
        repeat(3) { breaker.failure("Down") }
        val down = Fake("Down", listOf(t("Down", "1")))
        val feed = ShortsFeed(this, listOf(down, Fake("A", listOf(t("A", "1")))), breaker, io = here())
        feed.start(); advanceUntilIdle()
        assertEquals(0, down.calls)
        assertEquals(ShortsFeed.Health.SKIPPED, feed.status.value.getValue("Down").health)
        assertEquals(listOf("A|1"), feed.items.value.map { it.key })
    }

    @Test fun f_aSlowProviderJoinsLaterWithoutMovingWhatIsOnScreen() = runTest {
        val gate = CompletableDeferred<Unit>()
        val slow = Fake("Slow", listOf(t("Slow", "1")), gate = gate)
        val feed = ShortsFeed(this, listOf(slow, Fake("A", listOf(t("A", "1"), t("A", "2")))), CircuitBreaker(CircuitBreaker.Kind.SOURCE_FETCH), io = here())
        // runCurrent, not advanceUntilIdle: idling would jump virtual time past the 30 s titles timeout and drop Slow.
        feed.start(); runCurrent()
        // Slow is first in the order: nothing is shown until it answers or the order wait passes.
        assertTrue("shown before the order wait", feed.items.value.isEmpty())
        advanceTimeBy(ShortsFeed.ORDER_WAIT_MS + 1); runCurrent()
        val before = feed.items.value.map { it.key }
        assertEquals(listOf("A|1", "A|2"), before)
        gate.complete(Unit); runCurrent()
        assertEquals("append-only", before, feed.items.value.map { it.key }.take(2))
        assertTrue("Slow|1" in feed.items.value.map { it.key })
    }

    @Test fun f2_theFirstProviderLeadsEvenWhenAnotherAnswersFirst() = runTest {
        val gate = CompletableDeferred<Unit>()
        val a = Fake("A", listOf(t("A", "1"), t("A", "2")), gate = gate)
        val b = Fake("B", listOf(t("B", "1"), t("B", "2")))
        val feed = ShortsFeed(this, listOf(a, b), CircuitBreaker(CircuitBreaker.Kind.SOURCE_FETCH), io = here())
        feed.start(); runCurrent()
        assertTrue("B answered first but A leads", feed.items.value.isEmpty())
        gate.complete(Unit); runCurrent()
        assertEquals(listOf("A|1", "B|1", "A|2", "B|2"), feed.items.value.map { it.key })
        feed.stop()
    }

    @Test fun g_takeIsRoundRobin() {
        val q = linkedMapOf("A" to ArrayDeque(listOf(t("A", "1"), t("A", "2"))), "B" to ArrayDeque(listOf(t("B", "1"))))
        assertEquals(listOf("A|1", "B|1", "A|2"), ShortsFeed.take(q, 10).map { it.key })
        assertTrue(ShortsFeed.take(q, 10).isEmpty())
    }

    // endregion

    // region adapters (C)

    @Test fun h_restShapesParse() {
        val src = RestShortsSource.idOf("https://dramaapi.live/", "reelshort")
        assertEquals("rest:https://dramaapi.live#reelshort", src)
        val home = JSONObject("""{"status":true,"results":[{"id":"rs-1","title":"One","thumbnail":"https://i/1.jpg"},{"id":"rs-1"},{"title":"no id"}]}""")
        val titles = RestShortsSource.parseTitles(src, home)
        assertEquals(listOf("rs-1"), titles.map { it.id })
        assertEquals("https://i/1.jpg", titles[0].poster)
        val eps = RestShortsSource.parseEpisodes(titles[0], JSONObject("""{"episodes":[{"number":2},{"number":1},{"number":3,"locked":true}]}"""))
        assertEquals("locked episodes are left out, in number order", listOf("1", "2"), eps.map { it.data })
        val play = RestShortsSource.parsePlay(titles[0], JSONObject("""{"streamUrl":"https://v/p.m3u8","format":"HLS","subtitles":[{"language":"en","label":"English","url":"https://s/en.vtt"}]}"""))
        assertEquals(StreamFormat.HLS, play.format)
        assertEquals(listOf("English"), play.subtitles.map { it.label })
        val providers = RestShortsSource.parseProviders(JSONObject("""{"providers":[{"name":"ReelShort","slug":"reelshort","status":"online"},{"name":"Gone","slug":"gone","status":"offline"}]}"""))
        assertEquals(listOf("reelshort" to "ReelShort"), providers)
    }

    @Test fun i_restErrorsNeverCarryTheKeyAndAddressesAreChecked() {
        assertEquals("The API key was not accepted", RestShortsSource.errorText(401, null))
        assertEquals("Daily limit reached", RestShortsSource.errorText(200, JSONObject("""{"status":false,"code":429}""")))
        assertEquals("This episode is locked", RestShortsSource.errorText(503, null))
        assertEquals("https://dramaapi.live", RestShortsProviders.cleanBase(" https://DramaAPI.live/some/path "))
        assertNull("plain http refused", RestShortsProviders.cleanBase("http://dramaapi.live"))
        assertNull("user info refused", RestShortsProviders.cleanBase("https://user:pw@dramaapi.live"))
        assertTrue(RestShortsProviders.decode("""[{"base":"https://a.example","slug":"../x","name":"bad"}]""").isEmpty())
        assertTrue("the key is never in a backup", SecretsBackup.neverBackedUp("secret:shorts_rest_key:1:https://a.example"))
    }

    @Test fun j_mainApiAdapterPicksAPlayableLink() {
        fun l(q: Int, url: String = "https://v/$q.m3u8") = OnlineLink("n$q", "s", url, null, q, true, false, emptyMap())
        val links = listOf(l(1080), l(720), l(2160), l(0, "magnet:?xt=urn:btih:abc"))
        assertEquals(1080, MainApiShortsSource.best(links, 1080)?.quality)
        assertEquals(720, MainApiShortsSource.best(links, 720)?.quality)
        assertEquals("nothing under the cap: the smallest", 720, MainApiShortsSource.best(listOf(l(1080), l(720)), 480)?.quality)
        assertNull(MainApiShortsSource.best(listOf(l(0, "magnet:?xt=urn:btih:abc")), 1080))
    }

    // endregion

    // region settings and remote (H, TV)

    @Test fun k_endOfEpisode() {
        val s = ShortsSettings.State()
        assertEquals(ShortsSettings.End.NEXT_TITLE, ShortsSettings.onEnd(s, continuing = false, hasNextEpisode = true, hasNextTitle = true))
        assertEquals(ShortsSettings.End.REPEAT, ShortsSettings.onEnd(s.copy(autoAdvance = false), false, true, true))
        assertEquals(ShortsSettings.End.NEXT_EPISODE, ShortsSettings.onEnd(s, continuing = true, hasNextEpisode = true, hasNextTitle = true))
        assertEquals(ShortsSettings.End.STOP, ShortsSettings.onEnd(s.copy(autoNextEpisode = false), true, true, true))
        assertEquals("last episode: next title", ShortsSettings.End.NEXT_TITLE, ShortsSettings.onEnd(s, true, false, true))
        assertEquals(1.25f, ShortsSettings.clampSpeed(1.3f))
    }

    @Test fun l_remoteKeys() {
        assertEquals(ShortsKeys.Action.NEXT, ShortsKeys.action(KeyEvent.KEYCODE_DPAD_DOWN, vertical = true, pageFocused = false))
        assertEquals(ShortsKeys.Action.PREVIOUS, ShortsKeys.action(KeyEvent.KEYCODE_DPAD_UP, true, true))
        assertEquals(ShortsKeys.Action.SHOW_CHROME, ShortsKeys.action(KeyEvent.KEYCODE_DPAD_RIGHT, true, true))
        assertEquals(ShortsKeys.Action.NEXT, ShortsKeys.action(KeyEvent.KEYCODE_DPAD_RIGHT, false, true))
        assertEquals(ShortsKeys.Action.TOGGLE, ShortsKeys.action(KeyEvent.KEYCODE_DPAD_CENTER, true, true))
        assertEquals("OK on a button presses the button", ShortsKeys.Action.NONE, ShortsKeys.action(KeyEvent.KEYCODE_DPAD_CENTER, true, false))
    }

    @Test fun m_speedPerContentType() {
        val v = dev.asfakul.yumeiro.player.VideoPrefs
        assertEquals("live is always 1x", 1f, v.startSpeed(1.5f, 2f, isAnime = true, isLive = true))
        assertEquals(2f, v.startSpeed(1.5f, 2f, isAnime = true, isLive = false))
        assertEquals("anime not set: same as Movies & Dramas", 1.5f, v.startSpeed(1.5f, 0f, isAnime = true, isLive = false))
        assertEquals(1.5f, v.startSpeed(1.5f, 2f, isAnime = false, isLive = false))
    }

    // endregion

    // region item 84 B/G/H: status words, search, auto-skip

    @Test fun n_statusFollowsTheSharedBreaker() {
        var now = 1_000L
        val b = CircuitBreaker(CircuitBreaker.Kind.SOURCE_FETCH) { now }
        assertEquals(ShortsProviders.Health.HEALTHY, ShortsProviders.health(b.snapshot("P")))
        b.failure("P")
        assertEquals(ShortsProviders.Health.DEGRADED, ShortsProviders.health(b.snapshot("P")))
        b.failure("P"); b.failure("P")
        assertEquals(ShortsProviders.Health.DOWN, ShortsProviders.health(b.snapshot("P")))
        now += 30_000; assertTrue(b.allow("P"))
        assertEquals(ShortsProviders.Health.DEGRADED, ShortsProviders.health(b.snapshot("P")))
        b.reset("P")
        assertEquals("Reset makes it healthy again", ShortsProviders.Health.HEALTHY, ShortsProviders.health(b.snapshot("P")))
    }

    @Test fun o_searchByNameOrRepository() {
        val label = mapOf("DramaBox" to "DramaBox ShortDrama", "ReelShort" to "ReelShort ShortDrama", "Other" to "Other CNC")
        val ids = listOf("DramaBox", "ReelShort", "Other")
        assertEquals(ids, ShortsProviders.matching(ids, "  ") { label.getValue(it) })
        assertEquals(listOf("DramaBox", "ReelShort"), ShortsProviders.matching(ids, "shortdrama") { label.getValue(it) })
        assertEquals(listOf("ReelShort"), ShortsProviders.matching(ids, "reel") { label.getValue(it) })
    }

    @Test fun p_autoSkipIsOnByDefaultAndSaved() {
        val c = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        ShortsSettings.resetForTest(); ShortsSettings.init(c)
        assertTrue(ShortsSettings.state.value.autoSkip)
        ShortsSettings.update(c) { it.copy(autoSkip = false) }
        ShortsSettings.resetForTest(); ShortsSettings.init(c)
        assertFalse(ShortsSettings.state.value.autoSkip)
        ShortsSettings.update(c) { it.copy(autoSkip = true) }
    }

    // endregion

    /** The test's own dispatcher, so virtual time and timeouts stay under the test's control. */
    private fun kotlinx.coroutines.test.TestScope.here() =
        coroutineContext[kotlin.coroutines.ContinuationInterceptor] as kotlinx.coroutines.CoroutineDispatcher
}
