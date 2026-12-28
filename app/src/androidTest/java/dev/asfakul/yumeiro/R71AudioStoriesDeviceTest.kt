package dev.asfakul.yumeiro

import android.os.SystemClock
import android.util.Log
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.audiostory.AudioStoryCatalog
import dev.asfakul.yumeiro.audiostory.AudioStoryPrefs
import dev.asfakul.yumeiro.audiostory.AudioStoryRepository
import dev.asfakul.yumeiro.data.model.AudioTrack
import dev.asfakul.yumeiro.service.PlaybackService
import dev.asfakul.yumeiro.ui.navigation.NavPrefs
import dev.asfakul.yumeiro.ui.screens.audiostory.AudioStoriesScreen
import dev.asfakul.yumeiro.ui.space.SpaceSheet
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import dev.asfakul.yumeiro.ui.viewmodel.MainViewModel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 22-Dec item 19: Audio Stories on a real device and the real network. Yumeiro Space has the tool; LibriVox
 * stories load with the provider's real logo; a story opens its chapters and plays in Yumeiro's audio player;
 * the 18+ section stays locked until the age is confirmed; providers show their tags and turn off; the Bangla
 * filter keeps the Bangla providers. Log tag R71_STORIES, RESULT_STORIES PASS.
 */
@RunWith(AndroidJUnit4::class)
class R71AudioStoriesDeviceTest {
    @get:Rule val rule = createComposeRule()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx = inst.targetContext

    private fun log(s: String) = Log.i("R71_STORIES", s)
    private fun tagged(t: String) = rule.onAllNodesWithTag(t, true).fetchSemanticsNodes()
    private fun waitFor(what: String, ms: Long = 45_000, ok: () -> Boolean) {
        runCatching { rule.waitUntil(ms) { ok() } }.onFailure { throw AssertionError("timed out: $what", it) }
    }
    // Scroll only when the node sits in a scrolling list (a grid cell or a sheet row may not).
    private fun click(t: String) { runCatching { rule.onNodeWithTag(t, true).performScrollTo() }; rule.onNodeWithTag(t, true).performClick(); rule.waitForIdle() }

    @Before fun setUp() {
        dev.asfakul.yumeiro.online.OnlineRuntime.init(ctx)
        dev.asfakul.yumeiro.cache.DataCache.init(ctx)
        ctx.getSharedPreferences("audio_stories", 0).edit().clear().commit()
        ctx.getSharedPreferences("yumeiro_space", 0).edit().clear().commit()
        dev.asfakul.yumeiro.ui.space.SpacePrefs.forgetCache()
        AudioStoryPrefs.forget()
    }

    @After fun down() {
        ctx.getSharedPreferences("audio_stories", 0).edit().clear().commit()
        AudioStoryPrefs.forget()
    }

    @Test fun audioStoriesBrowseGatePlay() {
        // 1. The tool is in Yumeiro Space and opens Audio Stories.
        var screen by androidx.compose.runtime.mutableStateOf("space")
        var opened: NavPrefs.Shortcut? = null
        var played: List<AudioTrack> = emptyList()
        rule.setContent {
            MTPlayerTheme {
                when (screen) {
                    "space" -> SpaceSheet(onDismiss = {}, onOpen = { opened = it; screen = "stories" })
                    else -> AudioStoriesScreen(onBack = {}, onPlay = { _, q -> played = q })
                }
            }
        }
        waitFor("space tile") { tagged("space_tile_audio_stories").isNotEmpty() }
        click("space_tile_audio_stories")
        waitFor("stories page") { tagged("audio_stories").isNotEmpty() }
        assertEquals(NavPrefs.Shortcut.AUDIO_STORIES, opened)
        log("SPACE PASS")

        // 2. LibriVox (the first provider) loads real stories, with the provider chips' real logos.
        waitFor("LibriVox stories", 60_000) { tagged("story_card_0").isNotEmpty() }
        assertTrue(tagged("story_logo_librivox").isNotEmpty())
        assertTrue(tagged("story_logo_${AudioStoryCatalog.ARCHIVE_BANGLA}").isNotEmpty())
        log("BROWSE PASS cards=${tagged("story_grid").firstOrNull()?.config?.getOrNull(SemanticsProperties.ContentDescription)}")

        // 3. A story opens its chapters; Play hands the whole queue to the player.
        click("story_card_0")
        waitFor("chapters") { tagged("story_play").isNotEmpty() || tagged("story_no_chapters").isNotEmpty() }
        assertTrue("first LibriVox story has no chapters", tagged("story_play").isNotEmpty())
        click("story_play")
        rule.waitForIdle()
        assertTrue("nothing was played", played.isNotEmpty())
        assertTrue(played.all { it.uri.startsWith("https://") })
        log("CHAPTERS PASS n=${played.size} first=${played.first().uri.take(90)}")

        // 4. 18+ is locked; the age check opens it and the adult provider appears.
        click("story_tab_adult")
        waitFor("gate") { tagged("story_age_gate").isNotEmpty() }
        assertTrue(tagged("story_grid").isEmpty() && tagged("story_card_0").isEmpty())
        click("story_age_gate_primary")
        waitFor("age dialog") { tagged("story_age_dialog").isNotEmpty() || tagged("story_age_confirm").isNotEmpty() }
        click("story_age_confirm")
        waitFor("adult stories", 60_000) { tagged("story_card_0").isNotEmpty() }
        assertTrue(AudioStoryPrefs.state.value.adultOpen)
        log("GATE PASS")

        // 5. Providers: tags shown, one turned off, then the Bangla filter.
        click("story_tab_general")
        click("story_providers")
        waitFor("providers sheet") { tagged("story_providers_sheet").isNotEmpty() }
        listOf("audience", "kind", "lang").forEach { k -> assertTrue("no $k tag", tagged("story_tag_${k}_librivox").isNotEmpty()) }
        click("story_toggle_${AudioStoryCatalog.ARCHIVE_OTR}")
        assertTrue(AudioStoryCatalog.ARCHIVE_OTR in AudioStoryPrefs.state.value.disabled)
        AudioStoryPrefs.setLanguage(ctx, "bn")
        screen = "space"; rule.waitForIdle(); screen = "stories"; rule.waitForIdle()
        waitFor("bn chips") { tagged("story_provider_${AudioStoryCatalog.AUDIOBOOK_BANGLA}").isNotEmpty() }
        assertTrue(tagged("story_provider_${AudioStoryCatalog.ARCHIVE_OTR}").isEmpty())
        log("PROVIDERS PASS")

        // 6. The Bangla providers answer for real.
        val bangla = runBlocking { AudioStoryRepository.page(AudioStoryCatalog.builtIn(AudioStoryCatalog.ARCHIVE_BANGLA)!!, "", 0, "bn") }
        val abb = runBlocking { AudioStoryRepository.page(AudioStoryCatalog.builtIn(AudioStoryCatalog.AUDIOBOOK_BANGLA)!!, "", 0, "bn") }
        log("BANGLA archive=${bangla.size} audiobookbangla=${abb.size}")
        assertTrue("Internet Archive Bangla stories empty", bangla.isNotEmpty())
        assertTrue("AudiobookBangla empty", abb.isNotEmpty())

        // 7. The chapter really plays in Yumeiro's audio player (network stream from archive.org).
        playInTheAppPlayer(played)
        log("RESULT_STORIES PASS")
    }

    private fun playInTheAppPlayer(queue: List<AudioTrack>) {
        val sc = ActivityScenario.launch(MainActivity::class.java)
        try {
            var vm: MainViewModel? = null
            sc.onActivity { vm = ViewModelProvider(it)[MainViewModel::class.java] }
            inst.runOnMainSync { vm!!.playTrack(queue.first(), queue) }
            val t0 = SystemClock.elapsedRealtime()
            var playing = false
            while (!playing && SystemClock.elapsedRealtime() - t0 < 60_000) {
                inst.runOnMainSync { playing = PlaybackService.sharedPlayer?.let { it.isPlaying && it.currentPosition > 0 } == true }
                if (!playing) java.util.concurrent.locks.LockSupport.parkNanos(200_000_000)
            }
            var uri = ""
            inst.runOnMainSync { uri = PlaybackService.sharedPlayer?.currentMediaItem?.localConfiguration?.uri?.toString().orEmpty(); PlaybackService.sharedPlayer?.stop() }
            log("PLAY playing=$playing uri=${uri.take(90)}")
            assertTrue("the story did not play in the audio player", playing)
            assertEquals(queue.first().uri, uri)
        } finally { sc.close() }
    }
}
