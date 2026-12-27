/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.r72

import androidx.media3.common.PlaybackException
import dev.asfakul.yumeiro.online.OnlineLink
import dev.asfakul.yumeiro.online.OnlinePlayback
import dev.asfakul.yumeiro.player.ErrorFacts
import dev.asfakul.yumeiro.player.RecoveryRouter
import dev.asfakul.yumeiro.player.RecoveryRouter.Step
import dev.asfakul.yumeiro.stream.Resolution
import dev.asfakul.yumeiro.stream.StreamFormat
import dev.asfakul.yumeiro.stream.StreamResolver
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * r72 item 40 (shared IPTV path): an online source's link whose address doesn't name its format (Xtream-style
 * `/live/user/pass/1234`, `/play?id=`, a relay path) is opened as a plain file. When it is really an HLS playlist the
 * player fails with a parsing error, and the error router used to move straight to the second engine or to the next
 * source, never re-detecting the format (the generic Reprobe sits after both). Now a guessed format is re-detected
 * once first, through the resolver's probe (Content-Type and first bytes, with the link's own headers).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class R72FormatReprobeTest {
    private val codes = setOf(401, 403, 405, 407, 410, 428, 451)
    private val none: () -> String? = { null }
    private lateinit var server: MockWebServer

    @Before fun up() { server = MockWebServer(); server.start() }
    @After fun down() { server.close() }

    private fun input(code: Int, guessed: Boolean, engine: Boolean = true, online: Boolean = true) = RecoveryRouter.Input(
        ErrorFacts(code, null), gpuEffectFailed = false, networkStream = true, online = true, canRefresh = false,
        refreshAttempts = 0, onlineSource = online, quickRetries = 0, accessCodes = codes,
        engineCanSwitch = engine, formatCanReprobe = guessed,
    )

    private fun link(url: String, hls: Boolean = false) = OnlineLink(
        name = "ch", source = "IPTV", url = url, referer = null, quality = 0, isHls = hls, isDash = false, headers = emptyMap(),
    )

    @Test fun aGuessedFormatIsReDetectedBeforeTheEngineSwitchOrTheNextSource() {
        val unsupported = PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED
        assertEquals("online source", Step.ReprobeFormat, RecoveryRouter.route(input(unsupported, guessed = true), none))
        assertEquals("plain link", Step.ReprobeFormat, RecoveryRouter.route(input(unsupported, guessed = true, online = false), none))
        assertEquals("Media3-only engine", Step.ReprobeFormat, RecoveryRouter.route(input(unsupported, guessed = true, engine = false), none))
        // Once re-detected (or when the format was named by the source), the old order stands.
        assertEquals(Step.SwitchEngine, RecoveryRouter.route(input(unsupported, guessed = false), none))
        assertEquals(Step.NextSource(refused = false), RecoveryRouter.route(input(unsupported, guessed = false, engine = false), none))
        // Network and decoder errors are not format problems.
        assertEquals(Step.QuickRetry, RecoveryRouter.route(input(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, guessed = true), none))
        assertEquals(Step.SwitchEngine, RecoveryRouter.route(input(PlaybackException.ERROR_CODE_DECODING_FAILED, guessed = true), none))
    }

    @Test fun onlyAFormatThatWasGuessedFromTheAddressCountsAsGuessed() {
        val xtream = OnlinePlayback.request("ch", link("http://host:8080/live/u/p/1234"), emptyList())
        assertEquals(StreamFormat.PROGRESSIVE, xtream.format)
        assertTrue(RecoveryRouter.formatGuessed(xtream, xtream))
        val named = OnlinePlayback.request("ch", link("http://host/live/1234", hls = true), emptyList())
        assertFalse("the source said HLS", RecoveryRouter.formatGuessed(named, named))
        val file = OnlinePlayback.request("ch", link("http://host/movie.mp4"), emptyList())
        assertFalse("the address names an MP4", RecoveryRouter.formatGuessed(file, file))
        assertFalse("already re-detected", RecoveryRouter.formatGuessed(xtream.copy(format = StreamFormat.HLS), xtream))
    }

    @Test fun theReDetectionFindsTheHlsPlaylistBehindAnAddressWithoutExtension() {
        server.enqueue(
            MockResponse.Builder().code(200).addHeader("Content-Type", "application/vnd.apple.mpegurl")
                .body("#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:10\n#EXTINF:10,\nseg1.ts\n").build(),
        )
        val req = OnlinePlayback.request("ch", link(server.url("/live/u/p/1234").toString()), emptyList())
        val r = StreamResolver.resolveBlocking(req.copy(format = StreamFormat.AUTO), "test", OkHttpClient())
        assertTrue("$r", r is Resolution.Playable)
        assertEquals(StreamFormat.HLS, (r as Resolution.Playable).request.format)
    }
}
