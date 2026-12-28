/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.online.OnlineSettings
import dev.asfakul.yumeiro.stream.Resolution
import dev.asfakul.yumeiro.stream.StreamFormat
import dev.asfakul.yumeiro.stream.StreamRequest
import dev.asfakul.yumeiro.stream.StreamResolver
import dev.asfakul.yumeiro.stream.debrid.Debrid
import dev.asfakul.yumeiro.stream.debrid.DebridStreams
import dev.asfakul.yumeiro.ui.screens.settings.DebridSettingsCard
import dev.asfakul.yumeiro.ui.theme.MTPlayerTheme
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import androidx.compose.foundation.verticalScroll
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Collections

/**
 * 22-Dec item 4: a Debrid account plays torrents as a direct file. A local server speaks Real-Debrid's documented API
 * (addMagnet → info → selectFiles → unrestrict) and then serves a real MP4 as the "CDN" file:
 *  a. Settings › Torrent streaming › Debrid: pick Real-Debrid, type a key, Check → "Signed in as … (premium)"; the key
 *     is stored as this profile's secret and sent only as the Bearer header.
 *  b. a magnet link resolves through Debrid to the direct HTTP file (Sniff "Debrid"), and that file really plays.
 *  c. Off: nothing goes to the Debrid service and the magnet takes the old path.
 * Before the fix there is no Debrid at all (the test does not compile). Log tag YuR68Debrid; "R68_DEBRID PASS".
 */
@RunWith(AndroidJUnit4::class)
class R68DebridDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val rule = createComposeRule()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx = inst.targetContext.applicationContext
    private val clip: ByteArray by lazy { inst.context.assets.open("clarity_mid_clip.mp4").use { it.readBytes() } }
    private val server = MockWebServer()
    private val seen = Collections.synchronizedList(mutableListOf<String>())
    private val key = "rd_test_key_r68"
    private val magnet = "magnet:?xt=urn:btih:0123456789abcdef0123456789abcdef01234567&dn=R68&so=0"
    @Volatile private var selected = false
    private fun log(s: String) = Log.i("YuR68Debrid", s)
    private fun has(tag: String) = rule.onAllNodesWithTag(tag, true).fetchSemanticsNodes().isNotEmpty()

    init { dev.asfakul.yumeiro.network.PublicOnly.allowLoopbackForTests = true }

    private fun json(s: String, code: Int = 200) = MockResponse.Builder().code(code).addHeader("Content-Type", "application/json").body(s).build()

    private fun answer(r: RecordedRequest): MockResponse {
        val p = r.url.encodedPath
        seen += "${r.method} $p auth=${r.headers["Authorization"].orEmpty()}"
        if (p == "/cdn/R68.mp4") return media(r)
        if (r.headers["Authorization"] != "Bearer $key") return json("""{"error":"bad_token","error_code":8}""", 401)
        val cdn = server.url("/cdn/R68.mp4").toString()
        return when (p) {
            "/user" -> json("""{"username":"r68user","type":"premium","expiration":"2027-06-01T00:00:00.000Z"}""")
            "/torrents/addMagnet" -> json("""{"id":"R68T","uri":"x"}""")
            "/torrents/info/R68T" -> if (!selected) json("""{"id":"R68T","status":"waiting_files_selection","files":[{"id":1,"path":"/R68/R68.mp4","bytes":${clip.size}},{"id":2,"path":"/R68/info.txt","bytes":10}]}""")
            else json("""{"id":"R68T","status":"downloaded","progress":100,"links":["https://real-debrid.com/d/R68"]}""")
            "/torrents/selectFiles/R68T" -> { selected = r.body?.utf8() == "files=1"; MockResponse.Builder().code(204).build() }
            "/unrestrict/link" -> json("""{"download":"$cdn","filename":"R68.mp4","filesize":${clip.size}}""")
            else -> json("{}", 404)
        }
    }

    private fun media(r: RecordedRequest): MockResponse {
        val m = r.headers["Range"]?.let { Regex("bytes=(\\d+)-(\\d*)").find(it) }
        val a = m?.groupValues?.get(1)?.toInt() ?: 0
        val b = m?.groupValues?.get(2)?.ifEmpty { null }?.toInt()?.coerceAtMost(clip.size - 1) ?: (clip.size - 1)
        val out = MockResponse.Builder().addHeader("Content-Type", "video/mp4").addHeader("Accept-Ranges", "bytes")
        if (m != null) out.code(206).addHeader("Content-Range", "bytes $a-$b/${clip.size}")
        return out.body(Buffer().write(clip.copyOfRange(a, b + 1))).build()
    }

    @Before fun up() {
        server.dispatcher = object : Dispatcher() { override fun dispatch(request: RecordedRequest) = answer(request) }
        server.start()
        Debrid.baseOverride = server.url("/").toString()
        OnlineSettings.init(ctx)
        DebridStreams.save(ctx, null, null)
    }

    @After fun down() {
        DebridStreams.save(ctx, null, null)
        Debrid.baseOverride = null
        server.close()
    }

    @Test fun a_settingsCardChecksAndSavesTheKey() {
        rule.setContent {
            MTPlayerTheme {
                // In Settings the card sits in a scrolling list; a small phone needs the scroll to reach "Check".
                androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) { DebridSettingsCard() }
            }
        }
        rule.onNodeWithTag("debrid_rd", true).performClick()
        rule.waitUntil(10_000) { has("debrid_key_field") }
        rule.onNodeWithTag("debrid_key_field", true).performTextInput(key)
        rule.onNodeWithTag("debrid_check", true).performScrollTo().performClick()
        rule.waitUntil(30_000) { runCatching { rule.onNodeWithTag("debrid_status", true).fetchSemanticsNode().config.toString().contains("r68user") }.getOrDefault(false) }
        val shown = rule.onNodeWithTag("debrid_status", true).fetchSemanticsNode().config.toString()
        log("status=$shown seen=$seen")
        assertTrue(shown, shown.contains("premium"))
        assertEquals(Debrid.Service.REAL_DEBRID, DebridStreams.service())
        assertEquals(key, OnlineSettings.secret("debrid_key"))
        assertTrue("key only as Bearer: $seen", seen.any { it == "GET /user auth=Bearer $key" })
        FirstRun.shot("r68_debrid_settings")
        log("R68_DEBRID PASS settings")
    }

    @Test fun b_magnetPlaysAsTheDebridFile() {
        DebridStreams.save(ctx, Debrid.Service.REAL_DEBRID, key)
        val r = runBlocking { StreamResolver.resolve(ctx, StreamRequest(url = magnet, title = "R68 magnet")) }
        log("resolution=$r seen=$seen")
        assertTrue("$r", r is Resolution.Playable)
        val p = r as Resolution.Playable
        assertEquals("Debrid", p.detected?.container)
        assertEquals("Real-Debrid", p.detected?.source)
        assertEquals(server.url("/cdn/R68.mp4").toString(), p.request.url)
        assertEquals(StreamFormat.PROGRESSIVE, p.request.format)
        assertTrue("the add-on's file (so=0) was chosen", selected)
        assertFalse("the key is never in the played URL", p.request.url.contains(key))
        var player: ExoPlayer? = null
        inst.runOnMainSync { player = ExoPlayer.Builder(ctx).build().apply { setMediaItem(MediaItem.fromUri(p.request.url)); prepare(); play() } }
        try {
            rule.waitUntil(60_000) { var ok = false; inst.runOnMainSync { ok = player!!.isPlaying && player!!.currentPosition > 300 }; ok }
            var state = 0
            inst.runOnMainSync { state = player!!.playbackState }
            log("played state=$state")
            assertEquals(Player.STATE_READY, state)
        } finally {
            inst.runOnMainSync { player?.release() }
        }
        log("R68_DEBRID PASS play")
    }

    @Test fun c_offSendsNothingToDebrid() {
        DebridStreams.save(ctx, null, null)
        seen.clear()
        runBlocking { runCatching { StreamResolver.resolve(ctx, StreamRequest(url = magnet, title = "R68 off")) } }
        log("off seen=$seen")
        assertTrue("Debrid was called while off: $seen", seen.isEmpty())
        log("R68_DEBRID PASS off")
    }
}
