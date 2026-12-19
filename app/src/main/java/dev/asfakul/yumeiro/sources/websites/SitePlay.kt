/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.websites

import android.util.Log
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.loadExtractor
import com.lagradost.cloudstream3.utils.newExtractorLink
import com.lagradost.cloudstream3.utils.extractorApis
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Item 33: plays a website title the way a viewer would, without the viewer.
 *
 * Each player link of the page, best first: a video file plays as is; a page of a host Yumeiro's
 * extractors know (LuluStream, VidHide, StreamWish, Filemoon …) gives its streams; any other page
 * is read and its own player links are followed (up to [MAX_HOPS] pages deep: "Download" →
 * countdown page → host). When nothing gives a stream, the site's own player frame is opened
 * off-screen ([dev.asfakul.yumeiro.online.web.HeadlessCapture]) and the video it starts is played.
 */
class SitePlay(private val source: String, private val page: String, drmSeen: Boolean = false) {
    private val seen = HashSet<String>()
    private val count = java.util.concurrent.atomic.AtomicInteger()
    private val found: Int get() = count.get()
    /** r56 item 33: a page on the way asked for copy protection (see [SiteTraits.drm]). */
    @Volatile private var drm = drmSeen

    private class Hop(val link: SiteLinks.Link, val referer: String, val root: String = link.url)

    suspend fun run(links: List<SiteLinks.Link>, subs: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit): Boolean = coroutineScope {
        val emit: (ExtractorLink) -> Unit = { count.incrementAndGet(); callback(it) }
        val t0 = System.currentTimeMillis()
        var level = links.take(MAX_START).map { Hop(it, page) }
        var depth = 0
        // r62 item 4: the site's own player is opened off-screen as soon as the first level gave nothing (it was
        // opened only after every deeper page was read); it is dropped as soon as another link gives a stream.
        var early: kotlinx.coroutines.Deferred<Unit>? = null
        while (level.isNotEmpty() && found == 0) {
            val fresh = level.filter { seen.add(it.link.url) }.sortedByDescending { known(it.link.url) }
            // r62 item 4: the extractors of one level run together (they ran one after another, each up to
            // EXTRACTOR_MS) while the next level's pages are read; the first stream is handed on at once.
            val next = if (depth >= MAX_HOPS) null else async { read(fresh.filter { !SiteLinks.isMedia(it.link.url) && !known(it.link.url) }) }
            fresh.map { h -> async { play(h, subs, emit) } }.awaitAll()
            level = if (found > 0) { next?.cancel(); emptyList() } else next?.await().orEmpty()
            if (depth == 0 && found == 0 && level.isNotEmpty()) early = startCapture(links, emit)
            depth++
        }
        if (found > 0) early?.cancel() else early?.await()
        if (early == null) captureOwn(links, emit)
        finish(links.size, t0)
    }

    /** Logs the run; when nothing was found, says why instead of "No playable sources". */
    private fun finish(links: Int, t0: Long): Boolean {
        Log.i(TAG, "$source: $links links, ${seen.size} looked at, $found streams in ${System.currentTimeMillis() - t0} ms${if (drm) ", copy-protected player" else ""}")
        // r56 item 33: honest about copy protection: the reason, not "No playable sources".
        if (found == 0 && drm) throw dev.asfakul.yumeiro.online.ExtensionManager.ExtensionException(SiteReader.drmProtected())
        // r62 item 3: the other reasons a site gave nothing are said too (human check, no player, refused hosts).
        if (found == 0) noStreamReason()?.let { throw dev.asfakul.yumeiro.online.ExtensionManager.ExtensionException(it) }
        return found > 0
    }

    /** The early off-screen capture of the site's own player (null when there is no own frame to open). */
    private fun kotlinx.coroutines.CoroutineScope.startCapture(links: List<SiteLinks.Link>, emit: (ExtractorLink) -> Unit): kotlinx.coroutines.Deferred<Unit>? {
        val own = links.firstOrNull { it.frame && !SiteLinks.isMedia(it.url) } ?: return null
        return async { runCatching { capture(own.url, emit) }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it } }
    }

    /** r62 item 3: why nothing played, in words (null = no specific reason known). */
    private fun noStreamReason(): String? {
        val human = dev.asfakul.yumeiro.online.web.HeadlessCapture.askedForHumanCheck(SiteText.host(page))
        val codes = refused.toSortedSet()
        return when {
            human -> SiteValidator.humanCheck
            codes.isNotEmpty() -> SiteReader.hostsRefused(codes.joinToString(", "))
            seen.isEmpty() -> SiteValidator.noPlayer
            else -> null
        }
    }

    /** r62 item 3: HTTP answers of the pages on the way that refused or failed (403, 404, 5xx). */
    private val refused = java.util.Collections.synchronizedSet(HashSet<Int>())

    /**
     * The site's own player frame (its default server) is opened off-screen only when no link gave a stream.
     * r62 (crash lane): it was also opened after other servers gave streams (r57 kissasian), so a hidden WebView
     * played the site's player (muted autoplay) next to ExoPlayer: a second decode and renderer memory during
     * playback (A35 died at PSS 1 GB). Dead mirrors are handled by the session's failover and fresh re-extract.
     */
    private suspend fun captureOwn(links: List<SiteLinks.Link>, emit: (ExtractorLink) -> Unit) {
        if (found > 0) return
        capture(links.firstOrNull { it.frame && !SiteLinks.isMedia(it.url) }?.url ?: page, emit)
    }

    /** A video file plays as is; a page of a host an extractor knows gives that extractor's streams. */
    private suspend fun play(h: Hop, subs: (SubtitleFile) -> Unit, emit: (ExtractorLink) -> Unit) {
        if (found >= ENOUGH) return
        when {
            SiteLinks.isMedia(h.link.url) -> emit(direct(h.link, h.referer))
            known(h.link.url) -> withTimeoutOrNull(EXTRACTOR_MS) { runCatching { loadExtractor(h.link.url, h.referer, subs) { emit(it) } } }
        }
    }

    /** The next level: the player links of every page of this level, read together. */
    private suspend fun read(pages: List<Hop>): List<Hop> = coroutineScope {
        pages.take(MAX_READ).map { h ->
            async(Dispatchers.IO) {
                val html = withTimeoutOrNull(READ_MS) {
                    runCatching { SiteHttp.fetch(h.link.url, h.referer) }
                        .onFailure { e -> e.message?.removePrefix("HTTP ")?.toIntOrNull()?.takeIf { it in REFUSALS || it >= 500 }?.let { refused += it } }.getOrNull()
                }
                if (html != null && SiteTraits.drm(html)) drm = true
                html?.let { SiteLinks.of(it, h.link.url).take(MAX_NEXT).map { n -> Hop(n.copy(label = n.label.ifBlank { h.link.label }), h.link.url, h.root) } }.orEmpty()
            }
        }.awaitAll().flatten()
    }

    /** True when one of Yumeiro's extractors handles [url] (the same test loadExtractor makes). */
    private fun known(url: String): Boolean {
        val bare = url.substringAfter("://").removePrefix("www.")
        return runCatching { extractorApis.toList().any { bare.startsWith(it.mainUrl.substringAfter("://").removePrefix("www.")) } }.getOrDefault(false)
    }

    private suspend fun direct(l: SiteLinks.Link, referer: String): ExtractorLink {
        val type = if (l.url.contains(".m3u8", true)) ExtractorLinkType.M3U8 else if (l.url.contains(".mpd", true)) ExtractorLinkType.DASH else ExtractorLinkType.VIDEO
        return newExtractorLink(source, l.label.ifBlank { source }, l.url, type) {
            this.referer = referer
            quality = l.quality ?: 0
            headers = mediaHeaders(l.url, referer, type != ExtractorLinkType.VIDEO)
        }
    }

    /** Last resort: the site's own player, in an off-screen page; its video request is played with its headers. */
    private suspend fun capture(frame: String, emit: (ExtractorLink) -> Unit) {
        val ctx = WebsiteSources.contextOrNull() ?: return
        val req = dev.asfakul.yumeiro.online.web.HeadlessCapture.capture(ctx, frame, source, referer = page)
        val checked = req == null && (
            dev.asfakul.yumeiro.online.web.HeadlessCapture.askedForHumanCheck(SiteText.host(frame)) ||
                dev.asfakul.yumeiro.online.web.HeadlessCapture.askedForHumanCheck(SiteText.host(page))
            )
        Log.i(TAG, "$source: off-screen player ${SiteText.host(frame)}: ${if (req != null) "stream" else if (checked) "no stream (the site asked for a human check: Cloudflare Turnstile)" else "no stream"}")
        if (req == null) return
        val type = if (req.url.contains(".m3u8", true)) ExtractorLinkType.M3U8 else ExtractorLinkType.VIDEO
        emit(newExtractorLink(source, "$source · " + (SiteText.host(frame) ?: "player"), req.url, type) {
            referer = req.referer ?: frame
            headers = req.headers + listOfNotNull(req.userAgent?.let { "User-Agent" to it }, req.cookie?.let { "Cookie" to it }, req.origin?.let { "Origin" to it })
        })
    }

    companion object {
        private const val TAG = "SitePlay"
        private val REFUSALS = setOf(401, 403, 429, 451)

        /**
         * r62 item 3: the headers the site's own page sends for its video, so the host's hotlink check passes on
         * the first try: the agent the site's pages were read with, and for a stream (HLS / DASH, which the
         * page's player fetches with a script) the page's Origin when the video lives on another host, as a
         * browser sends it. The Referer stays the page's (set on the link itself).
         */
        internal fun mediaHeaders(url: String, referer: String, stream: Boolean, agent: String = runCatching { dev.asfakul.yumeiro.online.web.BrowserCheck.userAgent() }.getOrDefault("")): Map<String, String> {
            val origin = originOf(referer)
            val cross = origin != null && originOf(url) != origin
            return buildMap {
                if (agent.isNotBlank()) put("User-Agent", agent)
                if (stream && cross && origin != null) put("Origin", origin)
            }
        }

        /** scheme://host[:port] of [url], as a browser's Origin header (null when it isn't a web address). */
        internal fun originOf(url: String): String? = runCatching {
            val u = java.net.URI(url.trim())
            val scheme = u.scheme?.lowercase()?.takeIf { it == "http" || it == "https" } ?: return null
            val host = u.host?.lowercase() ?: return null
            if (u.port == -1) "$scheme://$host" else "$scheme://$host:${u.port}"
        }.getOrNull()
        private const val MAX_START = 8
        private const val MAX_NEXT = 8
        private const val MAX_HOPS = 2
        private const val MAX_READ = 10
        private const val READ_MS = 15_000L
        private const val ENOUGH = 6
        private const val EXTRACTOR_MS = 25_000L
    }
}
