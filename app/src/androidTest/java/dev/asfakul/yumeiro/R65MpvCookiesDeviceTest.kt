/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.asfakul.yumeiro.network.NetworkClient
import dev.asfakul.yumeiro.online.OnlineLink
import dev.asfakul.yumeiro.online.OnlinePlayback
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.player.VideoPrefs
import dev.asfakul.yumeiro.player.mpv.MpvPlayer
import dev.asfakul.yumeiro.ui.viewmodel.MainViewModel
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.Request
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger

/**
 * 22-Dec item 20: a host that sets a session cookie while the extension reads its page and then refuses (403) every
 * video request without that cookie and the site's Referer, like many extension hosts. Media3 always had the cookie
 * (shared client); libmpv fetches with its own HTTP stack and sent none, so a video on mpv got 403 where Media3 played.
 * Both engines must play it with no refused request. Log tag YuR65MpvCk; "R65_MPV_COOKIE PASS".
 */
@RunWith(AndroidJUnit4::class)
class R65MpvCookiesDeviceTest {
    @get:Rule(order = 0) val hang = HangDumpRule()
    @get:Rule(order = 1) val rule = createAndroidComposeRule<MainActivity>()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private lateinit var server: MockWebServer
    private val refused = AtomicInteger()
    private val served = AtomicInteger()
    private lateinit var clip: ByteArray
    @Volatile private var wantAgent: String? = null
    private fun log(s: String) = Log.i("YuR65MpvCk", s)

    @Before fun setUp() {
        clip = inst.context.assets.open("yumeiro_test_clip.mp4").use { it.readBytes() }
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.url.encodedPath == "/watch") {
                    return MockResponse.Builder().addHeader("Set-Cookie", "sess=$SESSION; Path=/").body("<html>page</html>").build()
                }
                val cookie = request.headers["Cookie"].orEmpty()
                val agentOk = wantAgent == null || request.headers["User-Agent"] == wantAgent
                if (!cookie.contains("sess=$SESSION") || request.headers["Referer"] != REFERER || !agentOk) {
                    refused.incrementAndGet()
                    log("refused ${request.url.encodedPath} ua=${request.headers["User-Agent"]} cookie=${cookie.isNotEmpty()} referer=${request.headers["Referer"]}")
                    return MockResponse.Builder().code(403).build()
                }
                served.incrementAndGet()
                val range = request.headers["Range"]?.removePrefix("bytes=")?.split('-')
                val from = range?.getOrNull(0)?.toLongOrNull() ?: 0L
                val to = range?.getOrNull(1)?.toLongOrNull()?.coerceAtMost(clip.size - 1L) ?: (clip.size - 1L)
                val b = MockResponse.Builder().addHeader("Content-Type", "video/mp4").addHeader("Accept-Ranges", "bytes")
                if (range != null) b.code(206).addHeader("Content-Range", "bytes $from-$to/${clip.size}")
                return b.body(Buffer().write(clip, from.toInt(), (to - from + 1).toInt())).build()
            }
        }
        // The device's own network address: the app sends loopback addresses through its cookie-free local client
        // (its own proxies), so a 127.0.0.1 server would never see the shared session cookie (run 51264845173).
        val lan = java.net.NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }.firstOrNull { it is java.net.Inet4Address && !it.isLoopbackAddress }
        if (lan != null) server.start(lan, 0) else server.start()
        log("server ${server.url("/")}")
        PlaybackDiagnostics.reset("")
    }

    @After fun tearDown() {
        rule.runOnUiThread { ViewModelProvider(rule.activity)[MainViewModel::class.java].closeVideoPlayer() }
        VideoPrefs.setEngine(ctx, VideoPrefs.Engine.AUTO)
        dev.asfakul.yumeiro.player.VideoAgent.set(ctx, dev.asfakul.yumeiro.player.VideoAgent.Mode.AUTO, "")
        NetworkClient.cookies.clear()
        server.close()
    }

    private fun onMpv(): Boolean { var r = false; inst.runOnMainSync { r = PlaybackSession.enginePlayerForTest is MpvPlayer }; return r }
    private fun position(): Long { var r = 0L; inst.runOnMainSync { r = PlaybackSession.enginePlayerForTest?.currentPosition ?: 0L }; return r }

    private fun play(engine: VideoPrefs.Engine, path: String): String {
        VideoPrefs.setEngine(ctx, engine)
        refused.set(0); served.set(0)
        // What the extension does while it reads the site: the shared client keeps the session cookie.
        NetworkClient.get(ctx).newCall(Request.Builder().url(server.url("/watch")).build()).execute().use { it.body.string() }
        val link = OnlineLink(name = "Cookie test", source = "Test", url = server.url(path).toString(), referer = REFERER,
            quality = 720, isHls = false, isDash = false, headers = emptyMap())
        rule.runOnUiThread { OnlinePlayback.play(ctx, "Cookie test", link, emptyList()) }
        val wantMpv = engine == VideoPrefs.Engine.MPV
        runCatching { rule.waitUntil(60_000) { PlaybackDiagnostics.state.value.firstFrame && position() >= 1_500 && onMpv() == wantMpv } }
        FirstRun.shot("r65_cookie_${engine.name.lowercase()}_${path.trim('/').substringBefore('.')}")
        val s = PlaybackDiagnostics.state.value
        val line = "$engine frame=${s.firstFrame} mpv=${onMpv()} pos=${position()} served=${served.get()} refused=${refused.get()} err=${s.error}"
        log(line)
        rule.runOnUiThread { ViewModelProvider(rule.activity)[MainViewModel::class.java].closeVideoPlayer() }
        rule.waitForIdle()
        val ok = s.firstFrame && onMpvWas(line, wantMpv) && refused.get() == 0 && served.get() > 0
        return if (ok) "" else line
    }

    private fun onMpvWas(line: String, want: Boolean) = line.contains("mpv=$want")

    @Test fun bothEnginesSendTheSessionCookie() {
        FirstRun.toTabs(rule)
        val fails = listOf(play(VideoPrefs.Engine.MEDIA3, "/m3.mp4"), play(VideoPrefs.Engine.MPV, "/mpv.mp4")).filter { it.isNotEmpty() }
        assertTrue(fails.toString(), fails.isEmpty())
        log("R65_MPV_COOKIE PASS")
    }

    /** Settings → Video user agent (Custom) reaches every request of both engines; the host refuses any other agent. */
    @Test fun customVideoAgentReachesBothEngines() {
        FirstRun.toTabs(rule)
        dev.asfakul.yumeiro.player.VideoAgent.set(ctx, dev.asfakul.yumeiro.player.VideoAgent.Mode.CUSTOM, AGENT)
        wantAgent = AGENT
        val fails = listOf(play(VideoPrefs.Engine.MEDIA3, "/ua-m3.mp4"), play(VideoPrefs.Engine.MPV, "/ua-mpv.mp4")).filter { it.isNotEmpty() }
        wantAgent = null
        log("R65_VIDEO_AGENT ${if (fails.isEmpty()) "PASS" else "FAIL $fails"}")
        assertTrue(fails.toString(), fails.isEmpty())
    }

    companion object {
        const val SESSION = "yu20abc"
        const val REFERER = "https://site.example/"
        const val AGENT = "YumeiroTest/20 (custom)"
    }
}
