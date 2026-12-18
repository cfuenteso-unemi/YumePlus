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
    @Volatile private var found = 0
    /** r56 item 33: a page on the way asked for copy protection (see [SiteTraits.drm]). */
    @Volatile private var drm = drmSeen

    /** r57: the start link each stream came from, so the site's own player is known to have given none. */
    private val gave = java.util.Collections.synchronizedSet(HashSet<String>())

    private class Hop(val link: SiteLinks.Link, val referer: String, val root: String = link.url)

    suspend fun run(links: List<SiteLinks.Link>, subs: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit): Boolean {
        val emit: (ExtractorLink) -> Unit = { found++; callback(it) }
        var level = links.take(MAX_START).map { Hop(it, page) }
        var depth = 0
        while (level.isNotEmpty() && found == 0) {
            val fresh = level.filter { seen.add(it.link.url) }.sortedByDescending { known(it.link.url) }
            fresh.forEach { h -> play(h, subs, emit) }
            level = if (found > 0 || depth >= MAX_HOPS) emptyList() else read(fresh.filter { !SiteLinks.isMedia(it.link.url) && !known(it.link.url) })
            depth++
        }
        captureOwn(links, emit)
        Log.i(TAG, "$source: ${links.size} links, ${seen.size} looked at, $found streams${if (drm) ", copy-protected player" else ""}")
        // r56 item 33: honest about copy protection: the reason, not "No playable sources".
        if (found == 0 && drm) throw dev.asfakul.yumeiro.online.ExtensionManager.ExtensionException(SiteReader.drmProtected())
        return found > 0
    }

    /**
     * The site's own player frame (its default server) that gave no stream is opened off-screen: also when another
     * server gave one (r57 kissasian: Server 1 is a script-only player, Servers 2/3 were dead mirrors).
     */
    private suspend fun captureOwn(links: List<SiteLinks.Link>, emit: (ExtractorLink) -> Unit) {
        val own = links.firstOrNull { it.frame && !SiteLinks.isMedia(it.url) }
        val ownUnused = own != null && own.url !in gave
        if (found == 0 || (ownUnused && found < ENOUGH)) capture(own?.url ?: page, emit)
    }

    /** A video file plays as is; a page of a host an extractor knows gives that extractor's streams. */
    private suspend fun play(h: Hop, subs: (SubtitleFile) -> Unit, emit: (ExtractorLink) -> Unit) {
        if (found >= ENOUGH) return
        when {
            SiteLinks.isMedia(h.link.url) -> { gave += h.root; emit(direct(h.link, h.referer)) }
            known(h.link.url) -> withTimeoutOrNull(EXTRACTOR_MS) { runCatching { loadExtractor(h.link.url, h.referer, subs) { gave += h.root; emit(it) } } }
        }
    }

    /** The next level: the player links of every page of this level, read together. */
    private suspend fun read(pages: List<Hop>): List<Hop> = coroutineScope {
        pages.take(MAX_READ).map { h ->
            async(Dispatchers.IO) {
                val html = withTimeoutOrNull(READ_MS) { runCatching { SiteHttp.fetch(h.link.url, h.referer) }.getOrNull() }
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
        private const val MAX_START = 8
        private const val MAX_NEXT = 8
        private const val MAX_HOPS = 2
        private const val MAX_READ = 10
        private const val READ_MS = 15_000L
        private const val ENOUGH = 6
        private const val EXTRACTOR_MS = 25_000L
    }
}
