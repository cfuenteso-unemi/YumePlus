/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.player

/**
 * R15 (ADR-006 step 3b): the order in which a playback error is handled, as one pure function.
 * Before, this was ~100 lines of early returns inside the player composable. The player now asks
 * [route] what to do and only performs the step it gets back.
 *
 * The order (first match wins):
 * 1. GPU effect refused by this video → play without it.
 * 1b. H-3: a decoder error (4xxx) under the Auto decoder → switch this video to software decoders once and retry
 *     at the same position. Comes before every source-level step, so local files, online sources and plain links
 *     all get it (before, only plain links reached it, inside [PlaybackRecovery.decide]).
 * 1c. r65: still a decoder error once software decoders were tried, or a container Media3 can't read (3001 / 3003),
 *     with the Auto engine on Media3 → hand the video to the second engine, libmpv, at the same position (once; see
 *     [dev.asfakul.yumeiro.player.mpv.MpvEngine]). Network, access and manifest errors never switch engines.
 * 2. Local file → next item in the queue, else a plain explanation.
 * 3. Network error while offline → wait for the connection (no attempts are burned).
 * 4. Refused / network error on a refreshable source (YouTube) → fetch a fresh link (2 times max).
 * 5. Refused (401/403/…): try the next header variant of the access ladder.
 *    Online sources then move to the next source; other links fall through to the generic ladder.
 * 6. Online source: one quick retry for a network blip, then the next source.
 * 6b. r34 item 30: a plain link answered with a code that often hides a hot-link block (404, 400, 5xx…, see
 *     [Input.hintCodes]) or with a body the player can't parse (an HTML block page instead of the stream) tries
 *     the header profiles too, the same ones the Browser / VLC / Media player buttons pick by hand.
 * 7. Anything else → the bounded generic recovery ([PlaybackRecovery.decide]).
 *
 * [A] is the access-ladder attempt type (kept generic so this stays free of network classes).
 */
object RecoveryRouter {
    sealed interface Step<out A> {
        data object DropGpuEffect : Step<Nothing>
        /** H-3: Auto decoder: retry this video on software decoders (once). */
        data object SwitchToSoftwareDecoder : Step<Nothing>
        /** r65: play this video on the other engine (libmpv) from the same position. */
        data object SwitchEngine : Step<Nothing>
        /** r72 item 40: re-detect a format that was only guessed from the address (once). */
        data object ReprobeFormat : Step<Nothing>
        data object LocalFailure : Step<Nothing>
        data object WaitForNetwork : Step<Nothing>
        data object RefreshLink : Step<Nothing>
        data class HeaderVariant<A>(val attempt: A) : Step<A>
        /** Hand over to the next source; [refused] = the host refused access (error card wording). */
        data class NextSource(val refused: Boolean) : Step<Nothing>
        data object QuickRetry : Step<Nothing>
        data object Generic : Step<Nothing>
    }

    // The router's input is a plain set of facts about one error, each named at the call site; grouping them
    // into sub-objects would only hide what the router decides on.
    @Suppress("LongParameterList")
    class Input(
        val facts: ErrorFacts,
        val gpuEffectFailed: Boolean,
        val networkStream: Boolean,
        val online: Boolean,
        val canRefresh: Boolean,
        val refreshAttempts: Int,
        /** True for extension sources that can fail over to another source. */
        val onlineSource: Boolean,
        val quickRetries: Int,
        val accessCodes: Set<Int>,
        /** H-3: Auto is the chosen decoder and this video has not been switched to software decoders yet. */
        val autoDecoderCanSwitch: Boolean = false,
        /** r34 item 30: HTTP answers that may be a disguised refusal (AccessLadder.HINT_CODES). */
        val hintCodes: Set<Int> = emptySet(),
        /** r65: the Auto engine is on, Media3 is playing and the video has no DRM (MpvEngine.canSwitch). */
        val engineCanSwitch: Boolean = false,
        /** r72 item 40: the format was guessed from the address and not re-detected yet ([formatGuessed]). */
        val formatCanReprobe: Boolean = false,
    )

    /** Address endings that name a file container: such a link really is a plain file. */
    private val FILE_ENDINGS = setOf(
        "mp4", "m4v", "mkv", "webm", "mov", "avi", "flv", "wmv", "ts", "m2ts", "mts", "3gp", "ogv", "mpg", "mpeg",
        "mp3", "m4a", "aac", "ac3", "eac3", "flac", "ogg", "opus", "wav", "mka",
    )

    /**
     * r72 item 40: true when [current] plays as a plain file only because neither the source nor the address named a
     * format (IPTV `/live/user/pass/1234`, `/play?id=`): the source left it to us ([original] is AUTO or the format
     * came from the source's link type) and the address has no file ending. A format already re-detected is not.
     */
    fun formatGuessed(current: dev.asfakul.yumeiro.stream.StreamRequest, original: dev.asfakul.yumeiro.stream.StreamRequest): Boolean {
        val plain = current.format == dev.asfakul.yumeiro.stream.StreamFormat.PROGRESSIVE
        val leftToUs = original.format == dev.asfakul.yumeiro.stream.StreamFormat.AUTO || original.formatFromSource
        val last = current.url.substringBefore('?').substringBefore('#').substringAfterLast('/')
        val ending = last.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT)
        return plain && leftToUs && ending !in FILE_ENDINGS
    }

    /** r65: container errors mpv reads where Media3 can't (odd MKV / AVI / TS); manifest errors are not among them. */
    val ENGINE_PARSING_CODES = setOf(
        androidx.media3.common.PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        androidx.media3.common.PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
    )

    const val MAX_REFRESHES = 2
    const val MAX_QUICK_RETRIES = 1

    fun <A> route(i: Input, nextHeaderVariant: () -> A?): Step<A> {
        val f = i.facts
        if (i.gpuEffectFailed) return Step.DropGpuEffect
        if (f.isDecoder && i.autoDecoderCanSwitch) return Step.SwitchToSoftwareDecoder
        // r72 item 40: a parsing error on a format we only guessed: learn what the link really is before trying
        // the other engine or giving up on the source.
        if (f.isParsing && i.formatCanReprobe && i.networkStream) return Step.ReprobeFormat
        if ((f.isDecoder || f.errorCode in ENGINE_PARSING_CODES) && i.engineCanSwitch) return Step.SwitchEngine
        if (!i.networkStream) return Step.LocalFailure
        val refused = f.httpStatus in i.accessCodes
        if (f.isNetwork && !i.online) return Step.WaitForNetwork
        if ((refused || f.isNetwork) && i.canRefresh && i.refreshAttempts < MAX_REFRESHES) return Step.RefreshLink
        if (refused && (i.onlineSource || f.httpStatus != 451)) {
            nextHeaderVariant()?.let { return Step.HeaderVariant(it) }
            if (i.onlineSource) return Step.NextSource(refused = true)
        }
        if (i.onlineSource) {
            if (f.isNetwork && i.quickRetries < MAX_QUICK_RETRIES) return Step.QuickRetry
            return Step.NextSource(refused = false)
        }
        if (f.httpStatus in i.hintCodes || f.isParsing) nextHeaderVariant()?.let { return Step.HeaderVariant(it) }
        return Step.Generic
    }
}
