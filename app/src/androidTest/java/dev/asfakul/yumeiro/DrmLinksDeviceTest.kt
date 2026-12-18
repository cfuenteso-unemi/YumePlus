/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
// The test plays the part of an extension, which may use CloudStream's prerelease DRM constants.
@file:OptIn(com.lagradost.cloudstream3.Prerelease::class, kotlin.uuid.ExperimentalUuidApi::class)

package dev.asfakul.yumeiro

import android.util.Log
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.newMovieLoadResponse
import com.lagradost.cloudstream3.utils.CLEARKEY_DRM_UUID
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.PLAYREADY_DRM_UUID
import com.lagradost.cloudstream3.utils.Qualities
import com.lagradost.cloudstream3.utils.newDrmExtractorLink
import com.lagradost.cloudstream3.utils.newExtractorLink
import dev.asfakul.yumeiro.online.OnlineRepository
import dev.asfakul.yumeiro.online.OnlineSession
import dev.asfakul.yumeiro.online.OtherSources
import dev.asfakul.yumeiro.player.PlaybackDiagnostics
import dev.asfakul.yumeiro.player.PlaybackSession
import dev.asfakul.yumeiro.sources.SourceHub
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

/**
 * Q1 (r52), owner report: "No playable sources were found. 39 protected sources were skipped." while the same
 * extensions play in CloudStream.
 *  1. A CloudStream extension's ClearKey DRM link (key supplied by the source, standard Common-PSSH DASH) plays to a
 *     first frame in the real player; before the fix it was dropped as "protected".
 *  2. A title whose links are a torrent, an `intent:` link and a PlayReady link fails with the real reasons named,
 *     never "protected sources skipped".
 * The clip is generated test video (FFmpeg test pattern, packaged with Shaka Packager under a made-up test key),
 * served from the device itself. No third-party content.
 */
@RunWith(AndroidJUnit4::class)
@OptIn(kotlin.uuid.ExperimentalUuidApi::class)
class DrmLinksDeviceTest {
    @get:Rule val hang = HangDumpRule()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private fun log(s: String) = Log.i("YuDrmLinks", s)

    private lateinit var files: Map<String, ByteArray>
    private lateinit var server: ServerSocket
    @Volatile private var running = true
    private var hubWasOn = true

    /** Serves the ClearKey title ("/ck") or the unplayable one ("/bad"). */
    private class DrmSite(base: String) : MainAPI() {
        override var name = "YuQ1 DrmSite"
        override var mainUrl = base
        override val supportedTypes = setOf(TvType.Movie)
        override suspend fun load(url: String): LoadResponse = newMovieLoadResponse("Q1 ${url.substringAfterLast('/')}", url, TvType.Movie, url)
        override suspend fun loadLinks(data: String, isCasting: Boolean, subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit): Boolean {
            if (data.endsWith("/ckp")) {
                // r53 item 7: two pairs packed into one link, as the JioTV Plus extension (Star Sports) sends them.
                callback(newDrmExtractorLink("DrmSite", "ClearKey packed 240p", "$mainUrl/ck/manifest.mpd", ExtractorLinkType.DASH, CLEARKEY_DRM_UUID) {
                    quality = Qualities.P240.value
                    kid = "p-YcNz4hkDPCEJH6YHvzuA"
                    key = "ABEiM0RVZneImaq7zN3u_w\",\"kid\":\"ABEiM0RVZneImaq7zN3u_w\"},{\"kty\":\"oct\",\"k\":\"dqbGXF6nYgRr10mi5jLMuw"
                    kty = "oct"
                })
            } else if (data.endsWith("/ck")) {
                callback(newDrmExtractorLink("DrmSite", "ClearKey 240p", "$mainUrl/ck/manifest.mpd", ExtractorLinkType.DASH, CLEARKEY_DRM_UUID) {
                    quality = Qualities.P240.value
                    // base64url, as CloudStream extensions pass them (the JSON Web Key form).
                    kid = "p-YcNz4hkDPCEJH6YHvzuA"
                    key = "dqbGXF6nYgRr10mi5jLMuw"
                    kty = "oct"
                })
            } else {
                callback(newExtractorLink("DrmSite", "Torrent", "magnet:?xt=urn:btih:0000000000000000000000000000000000000000", ExtractorLinkType.MAGNET))
                callback(newExtractorLink("DrmSite", "App link", "intent://play/123#Intent;scheme=x;end", ExtractorLinkType.VIDEO))
                callback(newDrmExtractorLink("DrmSite", "PlayReady", "$mainUrl/pr/manifest.mpd", ExtractorLinkType.DASH, PLAYREADY_DRM_UUID) {
                    licenseUrl = "$mainUrl/pr/license"
                })
            }
            return true
        }
    }

    @Before fun setUp() {
        files = listOf("manifest.mpd", "v.mp4", "a.mp4").associateWith { f -> inst.context.assets.open("ck_clearkey/$f").use { it.readBytes() } }
        server = ServerSocket(0)
        thread(isDaemon = true, name = "q1-drm-server") {
            while (running) {
                val s = runCatching { server.accept() }.getOrNull() ?: break
                thread(isDaemon = true) { serve(s) }
            }
        }
        rule.runOnUiThread { PlaybackSession.releaseNow() }
        OtherSources.init(ctx); OtherSources.setMode(ctx, OtherSources.Mode.OFF)
        hubWasOn = dev.asfakul.yumeiro.sources.hub.YumeiroHub.enabled.value
        if (hubWasOn) dev.asfakul.yumeiro.sources.hub.YumeiroHub.setEnabled(ctx, false)
        FirstRun.toTabs(rule)
        FirstRun.dismissPrompts(rule)
        PlaybackDiagnostics.reset("")
    }

    @After fun tearDown() {
        running = false
        runCatching { rule.runOnUiThread { OnlineSession.end(); PlaybackSession.releaseNow() } }
        SourceHub.remove(BRIDGE)
        if (dev.asfakul.yumeiro.sources.hub.YumeiroHub.enabled.value != hubWasOn) dev.asfakul.yumeiro.sources.hub.YumeiroHub.setEnabled(ctx, hubWasOn)
        OtherSources.setMode(ctx, OtherSources.defaultMode(DeviceClass.lowEnd))
        runCatching { server.close() }
    }

    /** Minimal HTTP/1.1 file server with byte ranges ("bytes=a-b" and "bytes=a-"), as DASH SegmentBase needs. */
    private fun serve(s: Socket) = runCatching {
        s.use {
            val reader = s.getInputStream().bufferedReader()
            val lines = generateSequence { reader.readLine() }.takeWhile { it.isNotEmpty() }.toList()
            val first = lines.firstOrNull() ?: return@use
            val path = first.split(' ').getOrNull(1).orEmpty().substringBefore('?')
            val out = s.getOutputStream()
            val body = files[path.substringAfterLast('/')]?.takeIf { path.startsWith("/ck/") }
            if (body == null) {
                out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray()); out.flush(); return@use
            }
            val type = if (path.endsWith(".mpd")) "application/dash+xml" else "video/mp4"
            val spec = lines.firstOrNull { it.startsWith("Range:", true) }?.substringAfter("=")?.trim()
            val from = spec?.substringBefore('-')?.toLongOrNull()?.toInt()?.coerceIn(0, body.size) ?: 0
            val to = spec?.substringAfter('-', "")?.toLongOrNull()?.toInt()?.coerceIn(from, body.size - 1) ?: (body.size - 1)
            val len = to - from + 1
            val head = buildString {
                append(if (spec != null) "HTTP/1.1 206 Partial Content\r\n" else "HTTP/1.1 200 OK\r\n")
                append("Content-Type: $type\r\nAccept-Ranges: bytes\r\nContent-Length: $len\r\n")
                if (spec != null) append("Content-Range: bytes $from-$to/${body.size}\r\n")
                append("Connection: close\r\n\r\n")
            }
            out.write(head.toByteArray())
            if (!first.startsWith("HEAD")) out.write(body, from, len)
            out.flush()
        }
    }

    private fun wait(what: String, ms: Long, cond: () -> Boolean) {
        val end = android.os.SystemClock.uptimeMillis() + ms
        var ok = false
        while (android.os.SystemClock.uptimeMillis() < end) {
            if (runCatching { cond() }.getOrDefault(false)) { ok = true; break }
            runCatching { rule.waitForIdle() }
            Thread.sleep(500)
        }
        if (!ok) FirstRun.shot("q1_drm_${what.replace(' ', '_')}")
        assertTrue("$what (after $ms ms) · phase=${OnlineSession.state.value?.phase} msg=${OnlineSession.state.value?.message} skipped=${OnlineSession.state.value?.skipped} playback=${PlaybackDiagnostics.state.value}", ok)
    }

    /** The whole text of every error line on screen (the full card and the in-player one), not a 30-char preview. */
    private fun errorLine(): String = rule.onAllNodesWithTag("online_resolve_error", useUnmergedTree = true).fetchSemanticsNodes()
        .joinToString(" | ") { n -> n.config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text } ?: "" }

    private fun open(path: String) {
        val base = "http://127.0.0.1:${server.localPort}"
        val api = DrmSite(base)
        SourceHub.publishVideo(BRIDGE, SourceHub.Ecosystem.CLOUDSTREAM, listOf(api))
        OnlineRepository.clearCaches()
        val detail = runBlocking { OnlineRepository.load(api, "$base/title$path") }
        rule.runOnUiThread { OnlineSession.play(ctx, detail) }
    }

    // Assertions use only APIs that existed before the fix (phase, message, skipped, on-screen text), so the same
    // test runs on the old code for the fail-before run. Category details are covered by DrmLinksTest (JVM).
    @Test fun a_clearKeyLinkFromAnExtensionPlays() {
        open("/ck")
        wait("first frame or failure", 60_000) { PlaybackDiagnostics.state.value.firstFrame || OnlineSession.state.value?.phase == OnlineSession.Phase.FAILED }
        val st = OnlineSession.state.value
        log("Q1_CK phase=${st?.phase} msg=${st?.message} skipped=${st?.skipped} link=${st?.link?.name} playback=${PlaybackDiagnostics.state.value}")
        assertTrue("the ClearKey link is offered, not skipped: phase=${st?.phase} msg=${st?.message} skipped=${st?.skipped}", st?.phase != OnlineSession.Phase.FAILED && st?.link != null)
        assertTrue("the ClearKey stream plays to a first frame: ${PlaybackDiagnostics.state.value}", PlaybackDiagnostics.state.value.firstFrame)
        assertEquals("nothing skipped", 0, st?.skipped ?: -1)
        FirstRun.shot("q1_drm_clearkey_playing")
    }

    /** r53 item 7: Star Sports (JioTV Plus) links carry several ClearKey pairs packed into one link. */
    @Test fun c_packedClearKeyLinkPlays() {
        open("/ckp")
        wait("first frame or failure", 60_000) { PlaybackDiagnostics.state.value.firstFrame || OnlineSession.state.value?.phase == OnlineSession.Phase.FAILED }
        val st = OnlineSession.state.value
        log("R53_CKP phase=${st?.phase} msg=${st?.message} skipped=${st?.skipped} link=${st?.link?.name} playback=${PlaybackDiagnostics.state.value}")
        assertTrue("the packed ClearKey link is offered, not skipped: phase=${st?.phase} msg=${st?.message} skipped=${st?.skipped}", st?.phase != OnlineSession.Phase.FAILED && st?.link != null)
        assertTrue("the packed ClearKey stream plays to a first frame: ${PlaybackDiagnostics.state.value}", PlaybackDiagnostics.state.value.firstFrame)
        FirstRun.shot("r53_drm_packed_playing")
    }

    @Test fun b_unplayableLinksNameTheirRealReasons() {
        open("/bad")
        wait("failed", 60_000) { OnlineSession.state.value?.phase == OnlineSession.Phase.FAILED }
        assertEquals("three skipped", 3, OnlineSession.state.value?.skipped)
        var text = ""
        wait("error line", 15_000) { text = errorLine(); text.contains("skipped", ignoreCase = true) }
        log("Q1_BAD screen=$text")
        FirstRun.shot("q1_drm_reasons")
        assertFalse("never 'protected sources skipped': $text", text.contains("protected source", ignoreCase = true))
        assertTrue("names the torrent: $text", text.contains("torrent", ignoreCase = true))
        assertTrue("names the unsupported link: $text", text.contains("unsupported link", ignoreCase = true))
        assertTrue("names the DRM it can't open: $text", text.contains("DRM Android can", ignoreCase = true))
    }

    private companion object { const val BRIDGE = "yu-q1-drm" }
}
