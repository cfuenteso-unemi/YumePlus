/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.stream.debrid

import android.content.Context
import dev.asfakul.yumeiro.online.OnlineSettings
import dev.asfakul.yumeiro.stream.MediaKind
import dev.asfakul.yumeiro.stream.Resolution
import dev.asfakul.yumeiro.stream.Sniff
import dev.asfakul.yumeiro.stream.StreamFormat
import dev.asfakul.yumeiro.stream.StreamRequest
import okhttp3.OkHttpClient

/**
 * 22-Dec item 4: where the player meets the user's Debrid account. The service and its key are this profile's own
 * secrets (OnlineSettings `debrid_service` / `debrid_key`, sealed by the Keystore, per profile). When none is set,
 * nothing here runs and playback is exactly as before.
 */
object DebridStreams {
    private const val SERVICE = "debrid_service"
    private const val KEY = "debrid_key"

    fun service(): Debrid.Service? = Debrid.Service.of(OnlineSettings.secret(SERVICE))
    private fun key(): String? = OnlineSettings.secret(KEY)?.trim()?.ifBlank { null }

    /** True when this profile has a Debrid service and key. */
    fun connected(): Boolean = service() != null && key() != null

    fun save(context: Context, service: Debrid.Service?, key: String?) {
        OnlineSettings.setSecret(context, SERVICE, service?.id)
        OnlineSettings.setSecret(context, KEY, key?.trim()?.ifBlank { null }.takeIf { service != null })
    }

    fun client(http: OkHttpClient): Debrid.Client? {
        val s = service()
        val k = key()
        return if (s != null && k != null) Debrid.Client(s, k, http) else null
    }

    /**
     * A magnet through Debrid. Null = not connected or not a magnet (the built-in engine plays it as before);
     * a Debrid error or "still fetching" also gives null plus [onNote] so the built-in engine can still try.
     */
    suspend fun torrent(request: StreamRequest, link: String, http: OkHttpClient, onNote: (String) -> Unit = {}): Resolution? {
        val c = client(http)?.takeIf { link.startsWith("magnet:", ignoreCase = true) } ?: return null
        return played(request, c, onNote) { c.torrent(link, Debrid.fileIndexOf(link)) }
    }

    /** A file-host link (a page the resolver couldn't play) unlocked by Debrid, or null. */
    suspend fun hoster(request: StreamRequest, http: OkHttpClient): Resolution? {
        val c = client(http)?.takeIf { it.service.hosters && isHoster(request.url) } ?: return null
        return played(request, c) { c.hoster(request.url) }
    }

    private suspend fun played(request: StreamRequest, c: Debrid.Client, onNote: (String) -> Unit = {}, call: suspend () -> Debrid.Result?): Resolution? {
        val r = try { call() } catch (e: java.io.IOException) { onNote(e.message.orEmpty()); return null }
        return when (r) {
            is Debrid.Result.Ready -> Resolution.Playable(
                request.copy(url = r.url, title = request.title.ifBlank { r.name }, format = StreamFormat.PROGRESSIVE, pageUrl = request.pageUrl ?: request.url),
                Sniff(MediaKind.VIDEO, "Debrid", c.service.label),
            )
            is Debrid.Result.Waiting -> { onNote(Debrid.Words.waiting(c.service, r.progress)); null }
            is Debrid.Result.Failed -> { onNote(r.message); null }
            null -> null
        }
    }

    /** A known file host Debrid services unlock (only these are sent; other pages stay private). Pure. */
    internal fun isHoster(url: String): Boolean {
        val host = runCatching { java.net.URI(url).host?.lowercase() }.getOrNull()?.removePrefix("www.") ?: return false
        return HOSTERS.any { host == it || host.endsWith(".$it") }
    }

    private val HOSTERS = setOf(
        "rapidgator.net", "rg.to", "1fichier.com", "uptobox.com", "nitroflare.com", "turbobit.net", "ddownload.com",
        "katfile.com", "mega.nz", "mediafire.com", "filefactory.com", "uploaded.net", "hitfile.net", "clicknupload.org",
        "dropapk.to", "drop.download", "filerio.in", "usersdrive.com", "uptostream.com", "4shared.com", "send.cm", "gofile.io",
    )
}
