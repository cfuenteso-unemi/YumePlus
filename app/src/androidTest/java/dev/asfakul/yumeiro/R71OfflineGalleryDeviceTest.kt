package dev.asfakul.yumeiro

import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.data.model.AudioTrack
import dev.asfakul.yumeiro.online.download.DownloadSettings
import dev.asfakul.yumeiro.online.download.OnlineDownloads
import dev.asfakul.yumeiro.service.PlaybackService
import dev.asfakul.yumeiro.ui.navigation.NavPrefs
import dev.asfakul.yumeiro.ui.screens.downloads.DownloadsScreen
import dev.asfakul.yumeiro.ui.screens.downloads.OfflineGalleryActions
import dev.asfakul.yumeiro.ui.space.SpaceSheet
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import dev.asfakul.yumeiro.ui.viewmodel.MainViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 22-Dec item 23: one Offline gallery for everything saved — movies, series, videos and songs, with a pill per kind —
 * that plays a downloaded song in Yumeiro's music player (not the video player) and opens the videos and music already
 * on the phone. It is a Yumeiro Space tool. A real WAV file is saved as a finished download and really plays.
 * Log tag R71_OFFLINE, RESULT_OFFLINE PASS.
 */
@RunWith(AndroidJUnit4::class)
class R71OfflineGalleryDeviceTest {
    @get:Rule val rule = createComposeRule()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx = inst.targetContext
    private fun log(s: String) = Log.i("R71_OFFLINE", s)
    private fun tagged(t: String) = rule.onAllNodesWithTag(t, true).fetchSemanticsNodes()
    private fun texts(t: String) = rule.onAllNodesWithText(t, substring = true, useUnmergedTree = true).fetchSemanticsNodes()
    private fun waitFor(what: String, ms: Long = 30_000, ok: () -> Boolean) {
        runCatching { rule.waitUntil(ms) { ok() } }.onFailure { throw AssertionError("timed out: $what", it) }
    }
    // Scroll only when the node sits in a scrolling list (a grid cell or a sheet row may not).
    private fun click(t: String) {
        // A row below the fold of the lazy page is not composed yet (TV landscape): scroll the list to it first.
        if (tagged(t).isEmpty()) runCatching { rule.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasTestTag(t)) }
        runCatching { rule.onNodeWithTag(t, true).performScrollTo() }; rule.onNodeWithTag(t, true).performClick(); rule.waitForIdle()
    }

    private val done = System.currentTimeMillis() - 60_000
    private val song = OnlineDownloads.Item(
        "r71-song", "R71 Offline Song", "YouTube", "", "R71 Artist", null, emptyMap(), "", false, emptyMap(), "R71 Song.wav",
        status = OnlineDownloads.Status.DONE, kind = OnlineDownloads.Kind.YT_AUDIO, folder = "R71 Songs", finishedAt = done,
    )
    private val movie = OnlineDownloads.Item(
        "r71-movie", "R71 Offline Movie", "R71Api", "u-r71", null, null, emptyMap(), "", false, emptyMap(), "R71 Movie.mp4",
        status = OnlineDownloads.Status.DONE, kind = OnlineDownloads.Kind.LINK, folder = "R71 Movies", finishedAt = done,
    )
    private var before: List<OnlineDownloads.Item> = emptyList()
    private var tipsBefore = true

    /** 3 s of a 440 Hz tone, 16-bit mono PCM at 16 kHz: a real song file the player decodes. */
    private fun wav(out: File) {
        val rate = 16_000; val n = rate * 3
        val b = ByteBuffer.allocate(44 + n * 2).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + n * 2).put("WAVE".toByteArray()).put("fmt ".toByteArray())
            .putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
            .put("data".toByteArray()).putInt(n * 2)
        for (i in 0 until n) b.putShort((Math.sin(2 * Math.PI * 440 * i / rate) * 8000).toInt().toShort())
        out.parentFile?.mkdirs(); out.writeBytes(b.array())
    }

    @Before fun setUp() {
        dev.asfakul.yumeiro.online.OnlineRuntime.init(ctx)
        dev.asfakul.yumeiro.cache.DataCache.init(ctx)
        DownloadSettings.init(ctx); OnlineDownloads.ensureLoaded(ctx)
        tipsBefore = DownloadSettings.showTips.value; DownloadSettings.setShowTips(ctx, false)
        before = OnlineDownloads.items.value
        val s = OnlineDownloads.fileOf(ctx, song); wav(s)
        val m = OnlineDownloads.fileOf(ctx, movie); m.parentFile?.mkdirs()
        inst.context.assets.open("r57_longgop720.mp4").use { i -> m.outputStream().use { i.copyTo(it) } }
        OnlineDownloads.setItemsForTest(ctx, listOf(song.copy(bytes = s.length(), total = s.length()), movie.copy(bytes = m.length(), total = m.length())))
        ctx.getSharedPreferences("yumeiro_space", 0).edit().clear().commit()
        dev.asfakul.yumeiro.ui.space.SpacePrefs.forgetCache()
    }

    @After fun down() {
        runCatching { OnlineDownloads.removeFiles(OnlineDownloads.fileOf(ctx, song)) }
        runCatching { OnlineDownloads.removeFiles(OnlineDownloads.fileOf(ctx, movie)) }
        OnlineDownloads.setItemsForTest(ctx, before)
        DownloadSettings.setShowTips(ctx, tipsBefore)
    }

    @Test fun offlineGallery() {
        var screen by androidx.compose.runtime.mutableStateOf("space")
        var opened: NavPrefs.Shortcut? = null
        var songs = 0; var videos = 0; var music = 0
        var played: AudioTrack? = null
        val gallery = OfflineGalleryActions(playSong = { played = it; songs++ }, deviceVideos = { videos++ }, deviceMusic = { music++ })
        rule.setContent {
            MTPlayerTheme {
                when (screen) {
                    "space" -> SpaceSheet(onDismiss = {}, onOpen = { opened = it; screen = "gallery" })
                    else -> DownloadsScreen(onBack = {}, onPlayVideo = {}, onBrowse = {}, gallery = gallery)
                }
            }
        }
        // 1. A Yumeiro Space tool opens it.
        waitFor("space tile") { tagged("space_tile_offline").isNotEmpty() }
        click("space_tile_offline")
        assertEquals(NavPrefs.Shortcut.OFFLINE, opened)
        waitFor("gallery") { tagged("downloads_screen").isNotEmpty() }
        assertTrue("no Offline gallery title", texts("Offline gallery").isNotEmpty())
        log("SPACE PASS")

        // 2. One pill per kind; Songs keeps the song only.
        waitFor("kind pills") { tagged("downloads_kinds").isNotEmpty() }
        assertTrue(tagged("downloads_kind_movie").isNotEmpty() && tagged("downloads_kind_song").isNotEmpty())
        assertTrue(tagged("downloads_kind_series").isEmpty() && tagged("downloads_kind_video").isEmpty())
        click("downloads_kind_song")
        waitFor("songs only") { texts("R71 Movies").isEmpty() && texts("R71 Songs").isNotEmpty() }
        log("KINDS PASS")

        // 3. The song plays in the music player, from its file.
        click("library_download_folder")
        waitFor("song row") { tagged("library_download").isNotEmpty() }
        // The play mark on the poster (the row's left end): the row's centre can fall on its Hide button on a small screen.
        runCatching { rule.onNodeWithTag("library_download", true).performScrollTo() }
        rule.onNodeWithTag("library_download", true).performTouchInput { this.click(androidx.compose.ui.geometry.Offset(40f, centerY)) }
        rule.waitForIdle()
        waitFor("song handed to the music player") { songs == 1 }
        val t = played!!
        assertEquals("download:r71-song", t.id)
        assertTrue("not the file: ${t.uri}", t.uri.startsWith("file://") && android.net.Uri.decode(t.uri).endsWith("/R71 Song.wav"))
        log("SONG PASS uri=${t.uri}")

        // 4. All again; the movie is there; the phone's own videos and music open from the same page.
        click("downloads_kind_all")
        waitFor("movie back") { texts("R71 Movies").isNotEmpty() }
        click("downloads_phone_videos"); click("downloads_phone_music")
        assertEquals(1, videos); assertEquals(1, music)
        log("PHONE PASS")

        // 5. It really plays in Yumeiro's audio player.
        playInTheAppPlayer(t)
        log("RESULT_OFFLINE PASS")
    }

    private fun playInTheAppPlayer(track: AudioTrack) {
        val sc = ActivityScenario.launch(MainActivity::class.java)
        try {
            var vm: MainViewModel? = null
            sc.onActivity { vm = ViewModelProvider(it)[MainViewModel::class.java] }
            inst.runOnMainSync { vm!!.playTrack(track, listOf(track)) }
            val t0 = SystemClock.elapsedRealtime()
            var playing = false
            while (!playing && SystemClock.elapsedRealtime() - t0 < 30_000) {
                inst.runOnMainSync { playing = PlaybackService.sharedPlayer?.let { it.isPlaying && it.currentPosition > 0 } == true }
                if (!playing) java.util.concurrent.locks.LockSupport.parkNanos(200_000_000)
            }
            var uri = ""
            inst.runOnMainSync { uri = PlaybackService.sharedPlayer?.currentMediaItem?.localConfiguration?.uri?.toString().orEmpty(); PlaybackService.sharedPlayer?.stop() }
            log("PLAY playing=$playing uri=$uri")
            assertTrue("the downloaded song did not play", playing)
            assertEquals(track.uri, uri)
        } finally { sc.close() }
    }
}
