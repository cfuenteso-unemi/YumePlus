package dev.asfakul.yumeiro.r65

import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.TrackSelectionParameters
import dev.asfakul.yumeiro.player.ErrorFacts
import dev.asfakul.yumeiro.player.RecoveryRouter
import dev.asfakul.yumeiro.player.RecoveryRouter.Step
import dev.asfakul.yumeiro.player.VideoPrefs.Engine
import dev.asfakul.yumeiro.player.mpv.MpvEngine
import dev.asfakul.yumeiro.player.mpv.MpvErrors
import dev.asfakul.yumeiro.player.mpv.MpvOptions
import dev.asfakul.yumeiro.player.mpv.MpvTracks
import dev.asfakul.yumeiro.stream.DrmScheme
import dev.asfakul.yumeiro.stream.StreamAudio
import dev.asfakul.yumeiro.stream.StreamRequest
import `is`.xyz.mpv.MPVNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** r65 agent-1-player: libmpv as the second engine (option mapping, tracks, errors and when recovery moves to it). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MpvEngineTest {
    private val codes = setOf(401, 403, 405, 407, 410, 428, 451)
    private val none: () -> String? = { null }

    private fun input(code: Int, status: Int? = null, network: Boolean = true, auto: Boolean = false, engine: Boolean = true) =
        RecoveryRouter.Input(
            ErrorFacts(code, status), gpuEffectFailed = false, networkStream = network, online = true, canRefresh = false,
            refreshAttempts = 0, onlineSource = true, quickRetries = 0, accessCodes = codes,
            autoDecoderCanSwitch = auto, engineCanSwitch = engine,
        )

    @Test fun decoderAndContainerFailuresMoveToMpvAfterTheSoftwareDecoder() {
        val dec = PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED
        assertEquals("software decoders first", Step.SwitchToSoftwareDecoder, RecoveryRouter.route(input(dec, auto = true), none))
        assertEquals("then mpv", Step.SwitchEngine, RecoveryRouter.route(input(dec), none))
        assertEquals("local file too", Step.SwitchEngine, RecoveryRouter.route(input(dec, network = false), none))
        for (c in listOf(PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED, PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED)) {
            assertEquals("container $c", Step.SwitchEngine, RecoveryRouter.route(input(c, network = false), none))
        }
    }

    @Test fun networkManifestAndRefusalsNeverMoveToMpv() {
        val notEngine = listOf(
            input(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED),
            input(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS, status = 403),
            input(PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED),
            input(PlaybackException.ERROR_CODE_DRM_LICENSE_ACQUISITION_FAILED),
        )
        notEngine.forEach { assertTrue("${it.facts}", RecoveryRouter.route(it, none) != Step.SwitchEngine) }
        val dec = PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED
        assertTrue("already on mpv / Media3 only", RecoveryRouter.route(input(dec, network = false, engine = false), none) == Step.LocalFailure)
    }

    @Test fun engineChoiceRespectsTheSettingAndProtectedVideo() {
        val plain = StreamRequest(url = "https://x.test/a.mkv")
        val drm = StreamRequest(url = "https://x.test/a.mpd", drmScheme = DrmScheme.WIDEVINE)
        assertTrue(MpvEngine.canSwitch(Engine.AUTO, onMpv = false, request = plain))
        assertTrue(MpvEngine.canSwitch(Engine.AUTO, onMpv = false, request = null))
        assertFalse("once only", MpvEngine.canSwitch(Engine.AUTO, onMpv = true, request = plain))
        assertFalse("Media3 only", MpvEngine.canSwitch(Engine.MEDIA3, onMpv = false, request = plain))
        assertFalse("DRM stays on Media3", MpvEngine.canSwitch(Engine.AUTO, onMpv = false, request = drm))
        assertTrue(MpvEngine.startOnMpv(Engine.MPV, plain))
        assertFalse(MpvEngine.startOnMpv(Engine.MPV, drm))
        assertFalse(MpvEngine.startOnMpv(Engine.AUTO, plain))
        // Owner 2026-12-23: Auto starts a container Media3 can't read on mpv at once; never a protected stream.
        assertTrue(MpvEngine.startOnMpv(Engine.AUTO, plain, media3CannotRead = { true }))
        assertFalse(MpvEngine.startOnMpv(Engine.AUTO, drm, media3CannotRead = { true }))
        assertFalse(MpvEngine.startOnMpv(Engine.MEDIA3, plain, media3CannotRead = { true }))
    }

    @Test fun loadOptionsCarryTheSourcesHeadersAudioAndStart() {
        val req = StreamRequest(
            url = "https://cdn.test/v.m3u8", userAgent = "UA/1", referer = "https://site.test/", cookie = "a=b",
            headers = mapOf("X-Key" to "k", "Bad" to "x\r\ny", "User-Agent" to "ignored"),
            audioTracks = listOf(StreamAudio(url = "https://cdn.test/a.m4a")),
        )
        val f = MpvOptions.loadOptions(req, "content://ignored", 61_500L, listOf("/s.srt", "/s.srt"))
        assertEquals("https://cdn.test/v.m3u8", f.url)
        assertEquals("61.500", f.strings["start"])
        assertEquals("UA/1", f.strings["user-agent"])
        val h = f.lists["http-header-fields"].orEmpty()
        assertTrue(h.contains("X-Key: k") && h.contains("Referer: https://site.test/") && h.contains("Cookie: a=b"))
        assertFalse("no header injection", h.any { it.startsWith("Bad") || it.startsWith("User-Agent") })
        assertEquals(listOf("https://cdn.test/a.m4a"), f.lists["audio-files"])
        assertEquals(listOf("/s.srt"), f.lists["sub-files"])
        val plain = MpvOptions.loadOptions(null, "/sdcard/v.mkv", 0L, emptyList())
        assertEquals("/sdcard/v.mkv", plain.url)
        assertEquals("none", plain.strings["start"])
        assertEquals(MpvOptions.DEFAULT_UA, plain.strings["user-agent"])
    }

    @Test fun trackListParsesAndSelectionMapsBack() {
        fun t(id: Long, type: String, lang: String?, sel: Boolean) = MPVNode.MapNode(
            buildMap {
                put("id", MPVNode.IntNode(id)); put("type", MPVNode.StringNode(type)); put("selected", MPVNode.BooleanNode(sel))
                lang?.let { put("lang", MPVNode.StringNode(it)) }
            },
        )
        val list = MpvTracks.parse(MPVNode.ArrayNode(arrayOf(t(1, "video", null, true), t(1, "audio", "jpn", true), t(2, "audio", "eng", false), MPVNode.MapNode(emptyMap()))))
        assertEquals(3, list.size)
        assertEquals("jpn", list[1].lang)
        assertTrue(list[1].selected)
        val p = TrackSelectionParameters.DEFAULT_WITHOUT_CONTEXT.buildUpon()
            .setPreferredAudioLanguages("en", "ja").setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
        val sel = MpvTracks.selection(p, list)
        assertEquals("en,ja", sel["alang"])
        assertEquals("no", sel["sid"])
        assertNull(sel["aid"])
        val eng = list[2]
        val pick = TrackSelectionParameters.DEFAULT_WITHOUT_CONTEXT.buildUpon()
            .addOverride(androidx.media3.common.TrackSelectionOverride(dev.asfakul.yumeiro.player.mpv.MpvPlayer.group(eng).mediaTrackGroup, 0)).build()
        assertEquals("2", MpvTracks.selection(pick, list)["aid"])
        val gone = TrackSelectionParameters.DEFAULT_WITHOUT_CONTEXT.buildUpon()
            .addOverride(androidx.media3.common.TrackSelectionOverride(androidx.media3.common.TrackGroup("mpv:audio:9", androidx.media3.common.Format.Builder().build()), 0)).build()
        assertNull("a track that is gone is not chosen", MpvTracks.selection(gone, list)["aid"])
    }

    @Test fun mpvEndReasonsAndErrorsMapToMedia3() {
        assertEquals("eof", MpvTracks.endReason(MPVNode.MapNode(mapOf("reason" to MPVNode.IntNode(0)))))
        assertEquals("error", MpvTracks.endReason(MPVNode.MapNode(mapOf("reason" to MPVNode.StringNode("error")))))
        assertEquals(-13, MpvTracks.endError(MPVNode.MapNode(mapOf("error" to MPVNode.IntNode(-13)))))
        assertEquals(PlaybackException.ERROR_CODE_IO_UNSPECIFIED, MpvErrors.code(-13))
        assertEquals(PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED, MpvErrors.code(-17))
        assertEquals(PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED, MpvErrors.code(-18))
        assertEquals(PlaybackException.ERROR_CODE_UNSPECIFIED, MpvErrors.code(-1))
        assertEquals(PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED, MpvErrors.toPlaybackException(-18).errorCode)
    }

    @Test fun containersMedia3CannotRead() {
        assertTrue(MpvEngine.media3CannotRead("file:///sdcard/Movies/clip.WMV", null))
        assertTrue(MpvEngine.media3CannotRead("https://h.example/v/a.rmvb?token=1#t=3", null))
        assertTrue(MpvEngine.media3CannotRead("content://media/external/video/media/12", "video/x-ms-asf"))
        assertTrue(MpvEngine.media3CannotRead("content://media/external/video/media/12", "video/x-ms-wmv; charset=x"))
        assertFalse(MpvEngine.media3CannotRead("file:///sdcard/Movies/clip.mp4", null))
        assertFalse(MpvEngine.media3CannotRead("https://h.example/master.m3u8", null))
        assertFalse(MpvEngine.media3CannotRead("content://media/external/video/media/12", "video/mp4"))
        assertFalse(MpvEngine.media3CannotRead("https://h.example/wmv/", null))
        assertFalse(MpvEngine.media3CannotRead(null, null))
    }
}
