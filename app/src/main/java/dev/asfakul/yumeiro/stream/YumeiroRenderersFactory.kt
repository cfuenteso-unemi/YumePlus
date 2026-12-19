/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.stream

import android.content.Context
import android.os.Handler
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector

/**
 * Audio and video renderers for every video Yumeiro plays.
 *
 * Round 13, the "video plays with no sound" fix. Two causes were found:
 *  1. Phones that report Dolby / DTS passthrough (or a surround setting left on "Auto") made the
 *     platform renderer send the AC-3 / E-AC-3 / DTS *bitstream* to the phone's speaker instead
 *     of decoding it, which plays as silence. Phones now get a PCM-only audio sink, so surround
 *     audio is always decoded; TVs (and the "Dolby Atmos" audio tier) keep passthrough for
 *     receivers and soundbars.
 *  2. The FFmpeg renderer sat after the platform one, so a platform decoder that claimed a
 *     surround format and then produced nothing (common with E-AC-3 JOC on phones without a
 *     Dolby licence) always won. On phones FFmpeg now goes first, but only for the surround
 *     codecs it is better at; everything else stays on the platform decoders.
 *
 * Settings → Audio → Quality and audio → Video decoder: Auto (recommended: Hardware+ that switches to
 * software video decoders by itself when a video fails, see [DecoderAuto]), Hardware+ (above),
 * Hardware (platform decoders only) or Software (FFmpeg first for every format it knows,
 * and software video decoders preferred).
 */
@OptIn(UnstableApi::class)
class YumeiroRenderersFactory(context: Context) : DefaultRenderersFactory(context) {
    private val mode = dev.asfakul.yumeiro.player.VideoPrefs.decoder.value
    private val passthrough = dev.asfakul.yumeiro.Edition.isTv ||
        dev.asfakul.yumeiro.player.AudioQuality.current() == dev.asfakul.yumeiro.player.AudioQuality.Tier.ATMOS

    init {
        dev.asfakul.yumeiro.player.DynamicRangeCompressor.load(context) // H-1: the saved compressor setting
        setEnableDecoderFallback(true)
        val selector = when (mode) {
            dev.asfakul.yumeiro.player.VideoPrefs.Decoder.SOFTWARE -> SoftwareFirstSelector
            // Read each time a decoder is chosen, so a retry after a decode failure gets software decoders.
            dev.asfakul.yumeiro.player.VideoPrefs.Decoder.AUTO -> AutoSelector
            else -> MediaCodecSelector.DEFAULT
        }
        // G12: debug-only decoder fault injection (DecoderFaults); release builds never wrap.
        val faults = dev.asfakul.yumeiro.BuildConfig.DEBUG && DecoderFaults.mode != DecoderFaults.Mode.NONE
        if (faults) Log.w(TAG, "decoder fault injection: ${DecoderFaults.mode}")
        if (faults || selector !== MediaCodecSelector.DEFAULT) setMediaCodecSelector(if (faults) DecoderFaults.wrap(selector) else selector)
    }

    override fun createRenderers(
        eventHandler: Handler,
        videoRendererEventListener: androidx.media3.exoplayer.video.VideoRendererEventListener,
        audioRendererEventListener: AudioRendererEventListener,
        textRendererOutput: androidx.media3.exoplayer.text.TextOutput,
        metadataRendererOutput: androidx.media3.exoplayer.metadata.MetadataOutput,
    ): Array<Renderer> {
        val out = super.createRenderers(eventHandler, videoRendererEventListener, audioRendererEventListener, textRendererOutput, metadataRendererOutput)
        // r39 item 44: debug-only frozen-clock fault (DecoderFaults.Mode.FREEZE_*); release builds never wrap.
        if (!dev.asfakul.yumeiro.BuildConfig.DEBUG || !DecoderFaults.freezeMode) return out
        Log.w(TAG, "frozen-clock fault injection: ${DecoderFaults.mode}")
        return Array(out.size) { i -> if (out[i].trackType == androidx.media3.common.C.TRACK_TYPE_VIDEO) DecoderFaults.Freezer(out[i]) else out[i] }
    }

    override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink? {
        // H-1: the dynamic range compressor sits in every sink (it copies samples through when off).
        // Encoded passthrough (TV / Atmos) never reaches a PCM processor, so the receiver's own night
        // mode applies there; decoded PCM on a TV is still compressed.
        // r37 item 17: the silence meter reads the decoded audio first (it passes it on unchanged).
        // r54 item 8: the dub's mixer sits between them: the meter hears the video's own sound, and the compressor's
        // limiter keeps the spoken line and the lowered original from clipping.
        val drc = arrayOf<androidx.media3.common.audio.AudioProcessor>(
            dev.asfakul.yumeiro.player.SilenceWatch.Meter(), dev.asfakul.yumeiro.player.DubMixer.Processor(), dev.asfakul.yumeiro.player.DynamicRangeCompressor.Processor(),
        )
        if (passthrough) return androidx.media3.exoplayer.audio.DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
            .setAudioProcessors(drc)
            .build()
        @Suppress("DEPRECATION")
        return androidx.media3.exoplayer.audio.DefaultAudioSink.Builder()
            .setAudioCapabilities(androidx.media3.exoplayer.audio.AudioCapabilities.DEFAULT_AUDIO_CAPABILITIES)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
            .setAudioProcessors(drc)
            .build()
    }

    /**
     * r44 N12 (owner: "10-bit Telegram videos don't play"): Android's decoders can't play 10-bit H.264 (Hi10P, common
     * in anime uploads) at all, and many phones have no 10-bit HEVC decoder. Like Hikari (FFmpeg video next to the
     * platform decoders) and TMPlayer (the other decoder takes over by itself), FFmpeg's video decoder now sits after
     * the platform one: a format the phone reports it can't decode goes to FFmpeg. Under Auto, once a video failed to
     * decode ([DecoderAuto]), the platform renderer steps aside for formats FFmpeg knows, so the retry uses FFmpeg.
     * Software puts FFmpeg first; Hardware keeps the phone's decoders only.
     */
    override fun buildVideoRenderers(
        context: Context, extensionRendererMode: Int, mediaCodecSelector: MediaCodecSelector, enableDecoderFallback: Boolean,
        eventHandler: Handler, eventListener: androidx.media3.exoplayer.video.VideoRendererEventListener,
        allowedVideoJoiningTimeMs: Long, out: ArrayList<Renderer>,
    ) {
        super.buildVideoRenderers(context, extensionRendererMode, mediaCodecSelector, enableDecoderFallback, eventHandler, eventListener, allowedVideoJoiningTimeMs, out)
        if (!ffmpegAvailable || mode == dev.asfakul.yumeiro.player.VideoPrefs.Decoder.HARDWARE) return
        runCatching {
            val ffmpeg = io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegVideoRenderer(
                allowedVideoJoiningTimeMs, eventHandler, eventListener, MAX_DROPPED_VIDEO_FRAME_COUNT_TO_NOTIFY,
            )
            if (mode == dev.asfakul.yumeiro.player.VideoPrefs.Decoder.SOFTWARE) { out.add(0, ffmpeg); return@runCatching }
            if (mode == dev.asfakul.yumeiro.player.VideoPrefs.Decoder.AUTO) {
                val i = out.indexOfFirst { it.trackType == androidx.media3.common.C.TRACK_TYPE_VIDEO }
                if (i >= 0) out[i] = StepAsideAfterFailure(out[i])
            }
            out += ffmpeg
        }.onFailure { Log.w(TAG, "FFmpeg video renderer unavailable", it) }
    }

    /** The platform video renderer, which hands a format FFmpeg knows to FFmpeg once Auto saw this video fail. */
    private class StepAsideAfterFailure(renderer: Renderer) : androidx.media3.exoplayer.ForwardingRenderer(renderer) {
        private val inner = renderer.capabilities
        private val caps = object : androidx.media3.exoplayer.RendererCapabilities by inner {
            override fun supportsFormat(format: androidx.media3.common.Format): Int =
                if (DecoderAuto.softwareFirst && ffmpegSupports(format.sampleMimeType)) {
                    DecoderAuto.used++
                    androidx.media3.exoplayer.RendererCapabilities.create(androidx.media3.common.C.FORMAT_UNSUPPORTED_SUBTYPE)
                } else inner.supportsFormat(format)
        }
        override fun getCapabilities(): androidx.media3.exoplayer.RendererCapabilities = caps
    }

    override fun buildAudioRenderers(
        context: Context, extensionRendererMode: Int, mediaCodecSelector: MediaCodecSelector, enableDecoderFallback: Boolean,
        audioSink: AudioSink, eventHandler: Handler, eventListener: AudioRendererEventListener, out: ArrayList<Renderer>,
    ) {
        super.buildAudioRenderers(context, extensionRendererMode, mediaCodecSelector, enableDecoderFallback, audioSink, eventHandler, eventListener, out)
        if (!ffmpegAvailable || mode == dev.asfakul.yumeiro.player.VideoPrefs.Decoder.HARDWARE) return
        runCatching {
            val ffmpeg = io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegAudioRenderer(eventHandler, eventListener, audioSink)
            when {
                mode == dev.asfakul.yumeiro.player.VideoPrefs.Decoder.SOFTWARE -> out.add(0, ffmpeg)
                // Phones: FFmpeg first for surround codecs only, then the platform renderer, then
                // FFmpeg again as the fallback for anything else the phone can't decode.
                !passthrough -> {
                    out.add(0, OnlyFormats(ffmpeg, SURROUND))
                    out += io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegAudioRenderer(eventHandler, eventListener, audioSink)
                }
                // FINAL-30 (run 44662563096, tv-api24): an HLS stream's audio renditions (AAC, AC-3,
                // E-AC-3) form one track group, which goes to the platform renderer because it plays AAC.
                // Picking AC-3 on a TV without an AC-3 decoder or passthrough then failed with
                // DECODER_INIT_FAILED although FFmpeg can decode it. TVs keep passthrough: FFmpeg goes
                // first only for the surround formats the platform renderer can't handle on this TV.
                else -> {
                    val platform = out.firstOrNull { it.trackType == androidx.media3.common.C.TRACK_TYPE_AUDIO }?.capabilities
                    if (platform != null) out.add(0, OnlyFormats(ffmpeg, SURROUND, unlessHandledBy = platform))
                    out += io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegAudioRenderer(eventHandler, eventListener, audioSink)
                }
            }
        }.onFailure { Log.w(TAG, "FFmpeg audio renderer unavailable", it) }
    }

    /**
     * A renderer that only offers to play [mimes]; for everything else it steps aside. With
     * [unlessHandledBy] it also steps aside for formats that renderer (the platform one) handles.
     */
    private class OnlyFormats(
        renderer: Renderer, private val mimes: Set<String>,
        private val unlessHandledBy: androidx.media3.exoplayer.RendererCapabilities? = null,
    ) : androidx.media3.exoplayer.ForwardingRenderer(renderer) {
        private val inner = renderer.capabilities
        private val caps = object : androidx.media3.exoplayer.RendererCapabilities by inner {
            override fun supportsFormat(format: androidx.media3.common.Format): Int =
                if (format.sampleMimeType in mimes && !handledElsewhere(format)) inner.supportsFormat(format)
                else androidx.media3.exoplayer.RendererCapabilities.create(androidx.media3.common.C.FORMAT_UNSUPPORTED_TYPE)
        }
        private fun handledElsewhere(format: androidx.media3.common.Format): Boolean = unlessHandledBy?.let {
            androidx.media3.exoplayer.RendererCapabilities.getFormatSupport(runCatching { it.supportsFormat(format) }.getOrDefault(0)) ==
                androidx.media3.common.C.FORMAT_HANDLED
        } ?: false
        override fun getCapabilities(): androidx.media3.exoplayer.RendererCapabilities = caps
    }

    /** Auto: the phone's own order until [DecoderAuto] switched this video to software decoders. */
    private object AutoSelector : MediaCodecSelector {
        override fun getDecoderInfos(mimeType: String, requiresSecureDecoder: Boolean, requiresTunnelingDecoder: Boolean) =
            if (DecoderAuto.softwareFirst && !requiresSecureDecoder) {
                DecoderAuto.used++
                SoftwareFirstSelector.getDecoderInfos(mimeType, requiresSecureDecoder, requiresTunnelingDecoder)
            } else MediaCodecSelector.DEFAULT.getDecoderInfos(mimeType, requiresSecureDecoder, requiresTunnelingDecoder)
    }

    /** Software video decoders before hardware ones (Settings → Video decoder → Software). */
    private object SoftwareFirstSelector : MediaCodecSelector {
        override fun getDecoderInfos(mimeType: String, requiresSecureDecoder: Boolean, requiresTunnelingDecoder: Boolean) =
            MediaCodecSelector.DEFAULT.getDecoderInfos(mimeType, requiresSecureDecoder, requiresTunnelingDecoder)
                .sortedBy { if (it.softwareOnly) 0 else 1 }
    }

    companion object {
        private const val TAG = "YumeiroRenderers"
        private val SURROUND = setOf(
            androidx.media3.common.MimeTypes.AUDIO_AC3, androidx.media3.common.MimeTypes.AUDIO_E_AC3,
            androidx.media3.common.MimeTypes.AUDIO_E_AC3_JOC, androidx.media3.common.MimeTypes.AUDIO_DTS,
            androidx.media3.common.MimeTypes.AUDIO_DTS_HD, androidx.media3.common.MimeTypes.AUDIO_DTS_EXPRESS,
            androidx.media3.common.MimeTypes.AUDIO_TRUEHD,
        )
        /** True when the FFmpeg libraries are packaged for this ABI and load. */
        val ffmpegAvailable: Boolean by lazy {
            runCatching { io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegLibrary.isAvailable() }.getOrDefault(false)
        }
        fun ffmpegSupports(mime: String?): Boolean = mime != null && ffmpegAvailable &&
            runCatching { io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegLibrary.supportsFormat(mime) }.getOrDefault(false)
    }
}
