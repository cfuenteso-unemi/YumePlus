/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.stream

import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.R
import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import dev.asfakul.yumeiro.network.NetworkClient
import dev.asfakul.yumeiro.network.NetworkSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.net.URI

/** Outcome of inspecting a link before (or while) playing it. */
sealed interface Resolution {
    /** Ready for the player. [detected] describes what was found (shown to the user). */
    data class Playable(val request: StreamRequest, val detected: Sniff?) : Resolution

    /** The link is a channel list (M3U / M3U8 / PLS). */
    data class Playlist(val name: String?, val channels: List<StreamRequest>, val source: StreamRequest) : Resolution

    /**
     * A web page whose player builds the stream at runtime: open it in the link finder.
     * [auto]: a known file host whose player the finder starts by itself (TeraBox, DiskWala).
     */
    data class NeedsBrowser(
        val pageUrl: String,
        val reason: String,
        val base: StreamRequest,
        val auto: Boolean = false,
        /** Card title; null = "This is a web page". ADCHAIN-3e: a short link says it is one. */
        val title: String? = null,
    ) : Resolution

    /** Only the platform's own app may play it (YouTube, DRM subscription services). */
    data class Handoff(val url: String, val platform: String, val reason: String) : Resolution

    /** Can't be played; [message] says why and what the user can do. */
    data class Failed(val title: String, val message: String, val suggestDns: Boolean = false) : Resolution
}

/**
 * Turns any link into something playable: direct media, HLS/DASH/Smooth manifests, IPTV playlists,
 * redirecting / token links and web pages that publish their player source. Every request uses the
 * stream's own headers, cookies and the configured DNS, exactly like playback will.
 *
 * Authentication, DRM and regional licensing are respected: nothing here bypasses them. When a page
 * only hands its stream to signed-in or licensed players, the result explains that instead.
 */
@OptIn(UnstableApi::class)
object StreamResolver {
    private const val MAX_PAGE_CANDIDATES = 6
    internal val CHECK_PAGE_REASON: String get() = tr(R.string.this_site_checks_visitors_before_it, "This site checks visitors before it shows the page. Open it in the page browser: ") +
        "if the site asks you to tick a box, do it there (Yumeiro doesn't answer these checks for you). A short link then " +
        "walks on to its real link by itself, and a video on the page is picked up."
    private const val MAX_IFRAME_DEPTH = 1

    fun defaultUserAgent(context: Context): String = Util.getUserAgent(context, "Yumeiro")

    /** True when the URL alone tells us the format, so playback can start without probing. */
    fun isConfident(request: StreamRequest): Boolean {
        if (request.format != StreamFormat.AUTO) return true
        val hint = StreamSniffer.fromUrl(request.url) ?: return false
        return hint.kind != MediaKind.IPTV_PLAYLIST
    }

    suspend fun resolve(context: Context, request: StreamRequest, thorough: Boolean = true): Resolution = withContext(Dispatchers.IO) {
        NetworkSettings.init(context.applicationContext)
        // YouTube / YouTube Music links play in-app through the login-free extractor
        // (dev.asfakul.yumeiro.youtube); the YouTube-app hand-off stays as the fallback.
        if (request.group != "YouTube" && PlatformRules.isYouTube(request.url)) {
            val id = dev.asfakul.yumeiro.youtube.YouTube.idFrom(request.url)
            val req = id?.let { runCatching { dev.asfakul.yumeiro.youtube.YouTubeStreams.videoRequest(context, it) }.getOrNull() }
            if (req != null) return@withContext Resolution.Playable(req, Sniff(MediaKind.VIDEO, "YouTube", "extractor"))
        }
        TorrentSettings.init(context.applicationContext)
        // B-31 (ADR-053): the built-in engine plays torrents itself; TorrServer (if set) is the fallback.
        val torrent = LinkHosts.classify(request.url) as? LinkHosts.Torrent
        // 22-Dec item 4: the profile's own Debrid account plays a cached magnet as a direct file first.
        var debridNote: String? = null
        if (torrent != null) debrid(context) { torrent(request, torrent.link, it) { n -> debridNote = n } }?.let { return@withContext it }
        if (torrent != null && dev.asfakul.yumeiro.stream.torrent.TorrentStreams.enabled(context)) {
            val opened = try {
                dev.asfakul.yumeiro.stream.torrent.TorrentStreams.open(context, torrent.link, request.title, NetworkClient.forTransfer(context))
            } catch (e: java.io.IOException) {
                if (TorrentSettings.server.value.isBlank()) return@withContext Resolution.Failed(tr(R.string.torrent_cant_play, "Torrent can't play"), listOfNotNull(debridNote, e.message ?: tr(R.string.the_torrent_didnt_start, "The torrent didn't start.")).joinToString("\n"))
                null
            }
            if (opened != null) return@withContext Resolution.Playable(
                request.copy(url = opened.url, title = request.title.ifBlank { opened.name }, format = StreamFormat.PROGRESSIVE, pageUrl = request.pageUrl ?: torrent.link),
                Sniff(MediaKind.VIDEO, "Torrent", "engine"),
            )
        }
        // TOR-3: the built-in engine is on this phone but its privacy notice isn't accepted yet, and there is no
        // TorrServer: say where to turn it on instead of only pointing at TorrServer.
        if (torrent != null && TorrentSettings.server.value.isBlank() && !TorrentSettings.engineAccepted.value &&
            dev.asfakul.yumeiro.stream.torrent.TorrentStreams.offered(context)
        ) return@withContext torrentEngineOff(torrent.link)
        dev.asfakul.yumeiro.online.telegram.TelegramPublic.enabled = dev.asfakul.yumeiro.FeatureFlags.on(context, dev.asfakul.yumeiro.FeatureFlags.Flag.TELEGRAM_PUBLIC)
        var r = resolveBlocking(request, defaultUserAgent(context), StreamInterceptors.clientFor(request.url, NetworkClient.get(context)), thorough)
        // ADCHAIN-3 (item 28): a shortener link the resolver could not open: try the plain-HTTP chain walk first.
        if (r is Resolution.NeedsBrowser || r is Resolution.Failed) AdChainBridge.after(context, request, r, thorough)?.let { r = it }
        // 22-Dec item 4: a file-host page (rapidgator, 1fichier …) unlocked by the profile's Debrid account.
        if (r is Resolution.NeedsBrowser || r is Resolution.Failed) debrid(context) { hoster(request, it) }?.let { r = it }
        // B16: a public post whose video Telegram keeps off its web preview ("Media is too big", most movie and trailer
        // channels) was a dead end when opened as a link (Network stream, shared link, history): "only in its own
        // app". The channel page already played these with the signed-in account; links now do the same.
        if (r is Resolution.Failed && r.message == dev.asfakul.yumeiro.online.telegram.TelegramPublic.Messages.APP_ONLY) {
            (dev.asfakul.yumeiro.online.telegram.TelegramPublic.parse(request.url) as? dev.asfakul.yumeiro.online.telegram.TelegramPublic.Post)
                ?.let { post -> r = telegramWithheld(context, request, post) }
        }
        // A page that embeds a YouTube player: play that video in-app too (hand-off stays the fallback).
        if (r is Resolution.Handoff && r.platform == "YouTube" && request.group != "YouTube") {
            val id = dev.asfakul.yumeiro.youtube.YouTube.idFrom(r.url)
            val req = id?.let { runCatching { dev.asfakul.yumeiro.youtube.YouTubeStreams.videoRequest(context, it) }.getOrNull() }
            if (req != null) return@withContext Resolution.Playable(req, Sniff(MediaKind.VIDEO, "YouTube", "extractor"))
        }
        r
    }

    /** 22-Dec item 4: runs [call] only when this profile has a Debrid account (else null, no network). */
    private suspend fun debrid(context: Context, call: suspend dev.asfakul.yumeiro.stream.debrid.DebridStreams.(OkHttpClient) -> Resolution?): Resolution? {
        dev.asfakul.yumeiro.online.OnlineSettings.init(context.applicationContext)
        val d = dev.asfakul.yumeiro.stream.debrid.DebridStreams
        return if (d.connected()) d.call(NetworkClient.get(context)) else null
    }

    /** TOR-3: the built-in torrent engine exists here but is off until the user reads its notice. Pure. */
    internal fun torrentEngineOff(link: String): Resolution = Resolution.Handoff(
        link, "a torrent app",
        TORRENT_ENGINE_OFF,
    )

    internal val TORRENT_ENGINE_OFF: String get() = tr(R.string.torrents_play_in_yumeiro_once_you, "Torrents play in Yumeiro once you turn on the built-in torrent engine in ") +
        tr(R.string.settings_video_quality_playback_torrent_streamin, "Settings › Video quality & playback › Torrent streaming (it explains first what sharing a torrent means). You can also add a TorrServer address there, ") +
        "or open this link in a torrent app."

    /** F-02 (ADR-042): plays the video Telegram's public web preview links for this post. */
    private fun resolveTelegram(request: StreamRequest, route: LinkHosts.TelegramPost, client: OkHttpClient): Resolution {
        val tg = dev.asfakul.yumeiro.online.telegram.TelegramPublic
        return when (val r = tg.fetchPost(client, route.channel, route.post)) {
            is dev.asfakul.yumeiro.online.telegram.TelegramPublic.Result.Failed -> Resolution.Failed(tr(R.string.telegram_post_cant_play, "Telegram post can't play"), r.message)
            is dev.asfakul.yumeiro.online.telegram.TelegramPublic.Result.Ok -> Resolution.Playable(
                request.copy(
                    url = r.value.videoUrl!!,
                    title = request.title.ifBlank { r.value.text.lineSequence().firstOrNull()?.take(80)?.ifBlank { null } ?: "@${route.channel} · ${route.post}" },
                    format = StreamFormat.PROGRESSIVE,
                    referer = "https://t.me/",
                    pageUrl = r.value.link,
                    logoUrl = request.logoUrl ?: r.value.thumbUrl,
                    group = TELEGRAM_GROUP,
                ),
                Sniff(MediaKind.VIDEO, "Telegram", "page"),
            )
        }
    }

    const val TELEGRAM_GROUP = "Telegram"

    /** B16: a withheld public post plays with the user's own Telegram account, or says exactly what is missing. */
    private suspend fun telegramWithheld(context: Context, request: StreamRequest, post: dev.asfakul.yumeiro.online.telegram.TelegramPublic.Post): Resolution {
        val acc = dev.asfakul.yumeiro.online.telegram.TelegramAccountPlay
        val title = request.title.ifBlank { "@${post.channel} · ${post.id}" }
        return when (val a = acc.request(context, post.channel, post.id, title, request.logoUrl)) {
            is dev.asfakul.yumeiro.online.telegram.TelegramAccountPlay.Result.Ok -> Resolution.Playable(a.request, Sniff(MediaKind.VIDEO, "Telegram", "account"))
            dev.asfakul.yumeiro.online.telegram.TelegramAccountPlay.Result.NeedsSignIn ->
                Resolution.Failed(TELEGRAM_SIGN_IN_TITLE, dev.asfakul.yumeiro.online.telegram.TelegramAccountPlay.Words.NEEDS_SIGN_IN + " " + dev.asfakul.yumeiro.online.telegram.TelegramAccountPlay.Words.WHERE_SIGN_IN)
            is dev.asfakul.yumeiro.online.telegram.TelegramAccountPlay.Result.Unavailable ->
                Resolution.Failed(tr(R.string.telegram_post_cant_play, "Telegram post can't play"), dev.asfakul.yumeiro.online.telegram.TelegramPublic.Messages.APP_ONLY + " " + a.reason)
            is dev.asfakul.yumeiro.online.telegram.TelegramAccountPlay.Result.Failed -> Resolution.Failed(tr(R.string.telegram_post_cant_play, "Telegram post can't play"), a.message)
        }
    }

    val TELEGRAM_SIGN_IN_TITLE: String get() = tr(R.string.sign_in_to_telegram_to_play, "Sign in to Telegram to play this")

    /**
     * DW-BOT-1: true when a Telegram account is signed in on this profile (set by MTApplication; no TDLib start).
     * DiskWala shares then open through a Telegram downloader bot's mini app in the page finder.
     */
    @Volatile var telegramSignedIn: () -> Boolean = { false }

    /**
     * B-30 / DW-BOT-1: a DiskWala share is checked first (name, size). With a Telegram account signed in, it opens
     * through the downloader bot's mini app inside Yumeiro (TgMiniApp; the page finder plays what it gives). Without
     * one it is handed to the DiskWala app, and the reason says how to play it here instead.
     */
    internal fun resolveDiskWala(route: LinkHosts.Browser, client: OkHttpClient, request: StreamRequest = StreamRequest(route.pageUrl)): Resolution {
        val id = DiskWalaApi.shareId(route.pageUrl) ?: return Resolution.Failed(tr(R.string.diskwala_link_cant_play, "DiskWala link can't play"), tr(R.string.this_diskwala_link_has_no_file, "This DiskWala link has no file in it. Copy the full share link."))
        val info = DiskWalaApi.info(client, id)
            ?: return Resolution.Failed(tr(R.string.diskwala_file_not_found, "DiskWala file not found"), tr(R.string.diskwala_doesnt_know_this_file_it, "DiskWala doesn't know this file; it may have been removed."))
        val file = "${info.name} (${DiskWalaApi.sizeLabel(info.bytes)})."
        if (telegramSignedIn()) {
            val bot = dev.asfakul.yumeiro.online.telegram.td.TgMiniApp.diskWalaLink(id)
            return Resolution.NeedsBrowser(
                "https://t.me/${bot.bot}?startapp=${bot.start}",
                "$file ${DiskWalaApi.VIA_BOT}",
                request.copy(title = request.title.ifBlank { info.name }, pageUrl = request.pageUrl ?: route.pageUrl),
                auto = true,
            )
        }
        return Resolution.Handoff(route.pageUrl, "the DiskWala app", "$file ${DiskWalaApi.APP_ONLY} ${DiskWalaApi.SIGN_IN_HINT}")
    }

    /**
     * TB-PREVIEW-1 (owner list 19): checks a stream caught on a TeraBox page before it plays. TeraBox's own web player
     * gets the 30-second preview when nobody is signed in; that capture used to play as is. A preview is never played:
     * the original share (the page it came from) is resolved through [TeraBoxApi] instead, which gives the full file
     * to a signed-in user, or asks for a sign-in. Any other capture passes unchanged.
     */
    fun checkCapture(
        request: StreamRequest,
        client: OkHttpClient,
        sharePage: String? = null,
        fetch: (StreamRequest) -> String? = { req -> playlistText(client, req) },
    ): Resolution {
        if (!TeraBoxApi.isWebStream(request.url)) return Resolution.Playable(request, null)
        val body = runCatching { fetch(request) }.getOrNull()
        if (body != null && !TeraBoxApi.isPreviewCapture(body)) return Resolution.Playable(request, Sniff(MediaKind.HLS, "TeraBox", "page"))
        val share = TeraBoxApi.shareIn(sharePage, request.pageUrl)
            ?: return Resolution.NeedsBrowser(TERABOX_SIGN_IN, TeraBoxApi.SIGN_IN_REASON, request, auto = false)
        val shareRequest = request.copy(url = share, format = StreamFormat.AUTO, pageUrl = share)
        return resolveTeraBox(shareRequest, LinkHosts.Browser(share, "TeraBox", TeraBoxApi.SIGN_IN_REASON, auto = false), client)
    }

    private fun playlistText(client: OkHttpClient, request: StreamRequest): String? {
        val b = okhttp3.Request.Builder().url(request.url)
        request.userAgent?.let { b.header("User-Agent", it) }
        request.referer?.let { b.header("Referer", it) }
        request.cookie?.let { b.header("Cookie", it) }
        return client.newCall(b.build()).execute().use { r -> if (r.isSuccessful) r.body?.string() else null }
    }

    /** TeraBox's sign-in page; the cookie it leaves in the web view is what [TeraBoxApi] reuses. */
    const val TERABOX_SIGN_IN = "https://www.terabox.app/wap/outlogin/login"

    /**
     * B-29: TeraBox through its share API (original file, else full HLS). Never the 30-second
     * no-login preview: without a TeraBox sign-in the user is sent to sign in once instead.
     */
    internal fun resolveTeraBox(request: StreamRequest, route: LinkHosts.Browser, client: OkHttpClient): Resolution =
        when (val r = TeraBoxApi.resolve(client, route.pageUrl)) {
            is TeraBoxApi.Result.Ok -> Resolution.Playable(
                request.copy(
                    url = r.streamUrl,
                    // TB-LOGIN: a shared link's "title" is often just the share code; the file name is the real one.
                    title = TeraBoxApi.titleFor(request.title, route.pageUrl, r.fileName),
                    format = if (r.hls) StreamFormat.HLS else StreamFormat.PROGRESSIVE,
                    userAgent = r.userAgent,
                    referer = "https://www.terabox.app/",
                    cookie = r.cookie,
                    pageUrl = request.pageUrl ?: route.pageUrl,
                ),
                Sniff(MediaKind.VIDEO, "TeraBox", "api"),
            )
            TeraBoxApi.Result.NeedsSignIn -> Resolution.NeedsBrowser(TERABOX_SIGN_IN, TeraBoxApi.SIGN_IN_REASON, request, auto = false)
            is TeraBoxApi.Result.Failed -> Resolution.Failed(tr(R.string.terabox_link_cant_play, "TeraBox link can't play"), r.reason + ".")
            // OWN-10: the user does TeraBox's own check on the share page; nothing is captured automatically.
            TeraBoxApi.Result.NeedsVerify -> Resolution.NeedsBrowser(route.pageUrl, TeraBoxApi.VERIFY_REASON, request, auto = false)
        }

    /**
     * @param thorough also probe URLs whose extension looks certain (`.m3u8` can be an IPTV list).
     * Player-side resolution uses `false` so confident links start instantly.
     */
    fun resolveBlocking(request: StreamRequest, userAgent: String, client: OkHttpClient, thorough: Boolean = true): Resolution {
        when (val route = LinkHosts.classify(request.url)) {
            is LinkHosts.Direct -> return resolveBlocking(
                request.copy(url = route.url, title = request.title.ifBlank { route.host }, pageUrl = request.pageUrl ?: request.url.trim()),
                userAgent, client, thorough = true,
            ).let { r ->
                if (r is Resolution.Failed) Resolution.Failed(r.title, r.message + " If this is a ${route.host} file, check that it's shared as \"Anyone with the link\".") else r
            }
            is LinkHosts.Browser -> {
                if (route.host == "TeraBox") return resolveTeraBox(request, route, client)
                if (route.host == "DiskWala") return resolveDiskWala(route, client, request)
                return Resolution.NeedsBrowser(route.pageUrl, route.reason, request, auto = route.auto)
            }
            is LinkHosts.Torrent -> {
                val server = TorrentSettings.server.value
                if (server.isBlank()) return Resolution.Handoff(
                    route.link, "a torrent app",
                    tr(R.string.yumeiro_streams_torrents_through_torrserver_add, "Yumeiro streams torrents through TorrServer. Add your TorrServer address in Settings › Video quality & playback › Torrent streaming, or open this link in a torrent app."),
                )
                return resolveBlocking(request.copy(url = LinkHosts.torrServerUrl(server, route.link, request.title, index = dev.asfakul.yumeiro.stream.torrent.TorrentPlan.torrServerIndex(route.link) ?: 1), format = StreamFormat.AUTO), userAgent, client, thorough = true)
                    .let { r -> if (r is Resolution.Failed) Resolution.Failed(tr(R.string.torrserver_didnt_answer, "TorrServer didn't answer"), "Check that TorrServer is running at $server. ${r.message}") else r }
            }
            is LinkHosts.TelegramPost -> return resolveTelegram(request, route, client)
            LinkHosts.TelegramPrivate -> return Resolution.Failed(tr(R.string.private_telegram_link, "Private Telegram link"), dev.asfakul.yumeiro.online.telegram.TelegramPublic.Messages.PRIVATE)
            null -> Unit
        }
        val url = request.url.trim()
        val scheme = url.substringBefore("://", "").lowercase()
        when (scheme) {
            "rtsp", "rtsps" -> return Resolution.Playable(request.copy(url = url, format = StreamFormat.RTSP), Sniff(MediaKind.VIDEO, "RTSP", "url"))
            "http", "https" -> Unit
            "rtmp", "rtmps", "udp", "rtp", "mms", "srt" -> return Resolution.Failed(
                tr(R.string.unsupported_protocol, "Unsupported protocol"),
                "${scheme.uppercase()} links aren't supported by the player. Use the HLS (.m3u8) or DASH (.mpd) address of the same stream if the provider offers one.",
            )
            else -> return Resolution.Failed(tr(R.string.invalid_link, "Invalid link"), "Enter an http(s):// or rtsp:// address.")
        }

        when (val rule = PlatformRules.ruleFor(url)) {
            is PlatformRules.Handoff -> return Resolution.Handoff(url, rule.platform, rule.reason)
            else -> Unit
        }
        if (request.format != StreamFormat.AUTO) return Resolution.Playable(request, null)
        if (!thorough && isConfident(request)) return Resolution.Playable(request, StreamSniffer.fromUrl(url))

        var req = request
        var probe = StreamProbe.probe(request, userAgent, client)
        // Refused (401/403/…): try the header variants a real browser / VLC / the host's own player
        // would send before giving up. Region locks (451) and expired tokens can't be fixed this way.
        // r34 item 30: also when the host hides the refusal behind another code (404, 400, 5xx…) or answers a media
        // link with a web page, the cases where only a hand-picked Browser / VLC / Media player profile played.
        val disguised = headerRetryWorth(probe.failure == null, probe.status, probe.sniff.kind, StreamSniffer.fromUrl(url)?.kind)
        if (disguised) {
            var unlocked: ProbeResult? = null
            val wanted = probe.status !in 200..299
            val attempt = dev.asfakul.yumeiro.online.AccessLadder.firstWorking(request, request.pageUrl) { v ->
                val p = StreamProbe.probe(v, userAgent, client)
                (p.failure == null && p.status in 200..299 && (wanted || p.sniff.kind != MediaKind.WEB_PAGE)).also { if (it) unlocked = p }
            }
            val ok = unlocked
            if (attempt != null && ok != null) {
                android.util.Log.i("StreamResolver", "HTTP ${probe.status} unlocked by ${attempt.step}")
                dev.asfakul.yumeiro.online.AccessLadder.learn(request.url, attempt.step)
                req = attempt.request
                probe = ok
            }
        }
        // ADCHAIN-2: a visitor check in front of a page (link shorteners behind Cloudflare) goes to the page browser,
        // where the user ticks it if the site asks; Yumeiro never answers it for them.
        if (!probe.ok && probe.checkPage) return Resolution.NeedsBrowser(url, CHECK_PAGE_REASON, request)
        failureFor(probe, req)?.let { return it }

        return when (probe.sniff.kind) {
            MediaKind.HLS, MediaKind.DASH, MediaKind.SMOOTH, MediaKind.VIDEO, MediaKind.AUDIO ->
                Resolution.Playable(req.copy(format = probe.sniff.format), probe.sniff)
            MediaKind.IPTV_PLAYLIST -> playlistFrom(probe, req, userAgent, client)
            MediaKind.WEB_PAGE -> resolvePage(probe, req, userAgent, client, depth = 0)
            // Unknown binary: let the player's extractors sniff it (they recognise many more containers).
            MediaKind.UNKNOWN -> if (probe.text != null && probe.text.isNotBlank() && !probe.text.trimStart().startsWith("#"))
                Resolution.Failed(tr(R.string.not_a_media_stream, "Not a media stream"), "The link returned text (${probe.contentType ?: "unknown type"}) that isn't a playlist or a media manifest. Check that it's the stream address, not a web page or an API response.")
            else Resolution.Playable(req.copy(format = StreamFormat.PROGRESSIVE), probe.sniff)
        }
    }

    /**
     * r34 item 30 (pure, unit tested): whether a probe answer is worth the header profiles. Refusals (401/403/…,
     * not 451), the codes hosts use to hide a hot-link block ([dev.asfakul.yumeiro.online.AccessLadder.HINT_CODES]),
     * and a web page served for a link that names a stream or video file.
     */
    internal fun headerRetryWorth(answered: Boolean, status: Int, got: MediaKind, linkNames: MediaKind?): Boolean {
        if (!answered || status == 451) return false
        if (status in dev.asfakul.yumeiro.online.AccessLadder.ACCESS_CODES || status in dev.asfakul.yumeiro.online.AccessLadder.HINT_CODES) return true
        return status in 200..299 && got == MediaKind.WEB_PAGE && linkNames in MEDIA_LINK_KINDS
    }

    private val MEDIA_LINK_KINDS = setOf(MediaKind.HLS, MediaKind.DASH, MediaKind.SMOOTH, MediaKind.VIDEO, MediaKind.AUDIO)

    private fun playlistFrom(probe: ProbeResult, request: StreamRequest, userAgent: String, client: OkHttpClient): Resolution {
        // Large lists (> 4 MB) are fetched completely before parsing.
        val text = if (probe.complete) probe.text else runCatching { fetchFull(probe.finalUrl, request, userAgent, client) }.getOrNull() ?: probe.text
        val channels = when {
            text == null -> emptyList()
            probe.sniff.container == "PLS" -> PlsParser.parse(text)
            else -> M3uParser.parse(text, request)
        }
        if (channels.isEmpty()) return Resolution.Failed(tr(R.string.empty_playlist, "Empty playlist"), tr(R.string.the_playlist_was_downloaded_but_contains, "The playlist was downloaded but contains no playable channels."))
        // A one-entry list is just a wrapper around a single stream: play it directly.
        if (channels.size == 1) {
            val only = channels.first()
            return Resolution.Playable(only.copy(title = only.title.ifBlank { request.title }), null)
        }
        val name = runCatching { URI(probe.finalUrl).path?.substringAfterLast('/')?.ifBlank { null } }.getOrNull() ?: PlatformRules.hostOf(probe.finalUrl)
        return Resolution.Playlist(name, channels, request)
    }

    private fun fetchFull(url: String, request: StreamRequest, userAgent: String, client: OkHttpClient): String {
        val b = okhttp3.Request.Builder().url(url).header("User-Agent", request.userAgent ?: userAgent)
        request.requestHeaders().forEach { (k, v) -> runCatching { b.header(k, v) } }
        client.newCall(b.build()).execute().use { r ->
            require(r.isSuccessful) { "HTTP ${r.code}" }
            val src = r.body.source()
            require(!src.request(30L * 1024 * 1024)) { "Playlist too large" }
            return src.buffer.readUtf8()
        }
    }

    private fun resolvePage(probe: ProbeResult, request: StreamRequest, userAgent: String, client: OkHttpClient, depth: Int): Resolution {
        val pageUrl = probe.finalUrl
        val html = probe.text.orEmpty()
        val page = WebPageExtractor.analyze(html, pageUrl)
        val origin = runCatching { URI(pageUrl).let { "${it.scheme}://${it.authority}" } }.getOrNull()
        val sessionRule = PlatformRules.ruleFor(pageUrl) as? PlatformRules.WebSession

        page.refreshUrl?.takeIf { depth == 0 && it != pageUrl }?.let { next ->
            val p = StreamProbe.probe(request.copy(url = next, referer = request.referer ?: pageUrl), userAgent, client)
            if (p.ok && p.sniff.kind == MediaKind.WEB_PAGE) return resolvePage(p, request, userAgent, client, depth + 1)
            if (p.ok && p.sniff.isPlayableMedia) return Resolution.Playable(request.copy(url = next, format = p.sniff.format, pageUrl = pageUrl), p.sniff)
        }

        // MediaFire file pages carry their download button address in the HTML.
        if (LinkHosts.isMediaFire(pageUrl)) LinkHosts.mediaFireDownload(html)?.let { dl ->
            val candidate = request.copy(url = dl, title = request.title.ifBlank { page.title.orEmpty() }, referer = request.referer ?: pageUrl, pageUrl = request.pageUrl ?: pageUrl)
            val p = StreamProbe.probe(candidate, userAgent, client)
            if (p.ok && (p.sniff.isPlayableMedia || (p.sniff.kind == MediaKind.UNKNOWN && p.text == null))) {
                return Resolution.Playable(candidate.copy(format = if (p.sniff.isPlayableMedia) p.sniff.format else StreamFormat.PROGRESSIVE), p.sniff)
            }
        }

        var tried = 0
        for (c in page.candidates) {
            if (tried >= MAX_PAGE_CANDIDATES) break
            if (PlatformRules.isYouTube(c.url)) {
                return Resolution.Handoff(c.url, "YouTube", "This page plays a YouTube video that couldn't be loaded here. Try again, or open it in the YouTube app.")
            }
            if (c.origin == "iframe") {
                if (depth >= MAX_IFRAME_DEPTH) continue
                tried++
                val p = StreamProbe.probe(request.copy(url = c.url, referer = pageUrl, origin = null), userAgent, client)
                if (p.ok && p.sniff.kind == MediaKind.WEB_PAGE) {
                    val inner = resolvePage(p, request.copy(referer = pageUrl), userAgent, client, depth + 1)
                    if (inner is Resolution.Playable || inner is Resolution.Handoff) return inner
                }
                continue
            }
            tried++
            // The site's player sends its page as Referer/Origin; many CDNs check them.
            val candidate = request.copy(
                url = c.url,
                title = request.title.ifBlank { page.title.orEmpty() },
                referer = request.referer ?: pageUrl,
                origin = request.origin ?: origin,
                pageUrl = request.pageUrl ?: pageUrl,
            )
            val p = StreamProbe.probe(candidate, userAgent, client)
            if (p.ok && p.sniff.isPlayableMedia) return Resolution.Playable(candidate.copy(format = p.sniff.format), p.sniff)
            if (p.ok && p.sniff.kind == MediaKind.UNKNOWN && p.text == null && !notMediaAnswer(p)) return Resolution.Playable(candidate.copy(format = StreamFormat.PROGRESSIVE), p.sniff)
        }

        val reason = buildString {
            when {
                sessionRule != null -> append(sessionRule.note)
                page.hasLoginForm -> append(tr(R.string.this_page_asks_you_to_sign, "This page asks you to sign in before it shows its player. Open it in the page browser, sign in, and start playback there; the authorised stream will be picked up."))
                else -> append(tr(R.string.this_link_is_a_web_page, "This link is a web page, not a media file, and its HTML doesn't publish a stream address — the site's player loads it at runtime. Open it in the page browser and start playback; the stream the page plays is picked up with the headers it needs."))
            }
            if (page.mentionsDrm && sessionRule == null) append(tr(R.string.the_page_uses_drm_encrypted_media, "\n\nThe page uses DRM (encrypted media). DRM streams play only when the site's licence server accepts this device."))
        }
        return Resolution.NeedsBrowser(pageUrl, reason, request.copy(title = request.title.ifBlank { page.title.orEmpty() }))
    }

    /**
     * SD-2: an unknown binary answer that is plainly a picture or a font (by Content-Type) is not a video. Without this
     * a page's `favicon.ico` was handed to the player ("Unsupported stream format", field probe 45251110253). A
     * disguised playlist served as image/jpeg is still found: it is sniffed as HLS by its content, not UNKNOWN.
     */
    internal fun notMediaAnswer(p: ProbeResult): Boolean {
        val ct = p.contentType?.substringBefore(';')?.trim()?.lowercase().orEmpty()
        return ct.startsWith("image/") || ct.startsWith("font/") || ct == "application/font-woff" || ct == "text/css"
    }

    /** Maps network / HTTP problems to actionable messages. */
    internal fun failureFor(p: ProbeResult, request: StreamRequest): Resolution.Failed? {
        val host = PlatformRules.hostOf(p.requestedUrl) ?: "the server"
        p.failure?.let { f ->
            val dns = NetworkSettings.dns.value
            // G10 ER-26: with no network at all, DNS, timeout and connect errors all mean "offline". The
            // DNS text and its "turn on an alternative DNS" button sent people to a setting that can't help.
            if (!dev.asfakul.yumeiro.network.Connectivity.online.value &&
                (f == NetworkFailure.DNS || f == NetworkFailure.TIMEOUT || f == NetworkFailure.CONNECTION)
            ) return Resolution.Failed(
                tr(R.string.no_internet_connection, "No internet connection"),
                tr(R.string.this_device_is_offline_turn_on, "This device is offline. Turn on Wi-Fi or mobile data, then try again."),
                suggestDns = false,
            )
            return when (f) {
                NetworkFailure.DNS -> Resolution.Failed(
                    tr(R.string.cant_find_the_server, "Can't find the server"),
                    if (dns.usesAlternative) "$host couldn't be resolved by the system DNS or ${dns.provider.label}. Check the address and your connection."
                    else tr(R.string.couldnt_be_resolved_by_the_system, "%1\$s couldn't be resolved by the system DNS. Check the address, or turn on an alternative DNS (Cloudflare 1.1.1.1, Quad9 or Google) in Settings → Network, which is used only when the system DNS fails.", host),
                    suggestDns = !dns.usesAlternative,
                )
                NetworkFailure.TIMEOUT -> Resolution.Failed(tr(R.string.connection_timed_out, "Connection timed out"), tr(R.string.didnt_answer_in_time_the_server, "%1\$s didn't answer in time. The server may be overloaded or blocked on this network; try again later or on another network.", host))
                NetworkFailure.CONNECTION -> Resolution.Failed(tr(R.string.cant_connect, "Can't connect"), tr(R.string.the_connection_to_was_refused_or, "The connection to %1\$s was refused or unreachable. The stream may be offline, or the port may be blocked on this network.", host))
                NetworkFailure.TLS -> Resolution.Failed(tr(R.string.secure_connection_failed, "Secure connection failed"), "The HTTPS certificate of $host couldn't be verified (${p.failureMessage}). Yumeiro only trusts valid system certificates.")
                NetworkFailure.OTHER -> Resolution.Failed(tr(R.string.network_error, "Network error"), p.failureMessage ?: tr(R.string.the_link_couldnt_be_opened, "The link couldn't be opened."))
            }
        }
        return when (p.status) {
            in 200..299 -> null
            401 -> Resolution.Failed(tr(R.string.sign_in_required_http_401, "Sign-in required (HTTP 401)"), "$host requires authorization${p.wwwAuthenticate?.let { " (${it.substringBefore(' ')})" }.orEmpty()}. Add the Cookie or Authorization header the provider gave you under Headers & DRM.")
            403 -> Resolution.Failed(tr(R.string.access_denied_http_403, "Access denied (HTTP 403)"), forbiddenAdvice(request))
            404, 410 -> Resolution.Failed("Stream not found (HTTP ${p.status})", tr(R.string.the_stream_is_offline_or_the, "The stream is offline or the link has expired. Get a fresh link from the provider or refresh the playlist."))
            429 -> Resolution.Failed(tr(R.string.too_many_requests_http_429, "Too many requests (HTTP 429)"), "$host is rate-limiting requests${p.retryAfterSeconds?.let { "; it asks to wait ${it}s" }.orEmpty()}. Try again later.")
            451 -> Resolution.Failed(tr(R.string.unavailable_here_http_451, "Unavailable here (HTTP 451)"), tr(R.string.the_provider_blocks_this_content_in, "The provider blocks this content in your region for legal or licensing reasons. Yumeiro doesn't bypass regional restrictions."))
            in 500..599 -> Resolution.Failed("Server error (HTTP ${p.status})", tr(R.string.had_an_internal_problem_try_again, "%1\$s had an internal problem. Try again in a moment.", host))
            else -> Resolution.Failed("HTTP ${p.status}", "$host answered with HTTP ${p.status}.")
        }
    }

    fun forbiddenAdvice(request: StreamRequest): String = buildString {
        append(tr(R.string.the_server_refused_this_link_even, "The server refused this link even after Yumeiro automatically retried it like a browser, like the host's own web player, as VLC and as a media player. What usually helps:\n"))
        append(tr(R.string.the_link_contains_a_token_that, "• The link contains a token that has expired — get a fresh link or refresh the playlist.\n"))
        if (request.referer == null && request.origin == null) append(tr(R.string.the_host_only_accepts_its_own, "• The host only accepts its own web player — add its Referer / Origin under Headers & DRM.\n"))
        if (request.userAgent == null) append(tr(R.string.the_host_blocks_unknown_players_pick, "• The host blocks unknown players — pick a browser User-Agent.\n"))
        if (request.cookie == null) append(tr(R.string.a_session_cookie_is_required_add, "• A session cookie is required — add the Cookie header.\n"))
        append(tr(R.string.the_stream_is_limited_to_some, "• The stream is limited to some countries. Yumeiro doesn't bypass geo-blocking or access controls."))
    }
}
