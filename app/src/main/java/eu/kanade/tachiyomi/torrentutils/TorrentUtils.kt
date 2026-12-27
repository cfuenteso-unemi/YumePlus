@file:Suppress("unused")

package eu.kanade.tachiyomi.torrentutils

import android.app.Application
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.stream.TorrentSettings
import dev.asfakul.yumeiro.stream.torrent.TorrentInfoReader
import dev.asfakul.yumeiro.stream.torrent.TorrentStreams
import eu.kanade.tachiyomi.torrentutils.model.DeadTorrentException
import eu.kanade.tachiyomi.torrentutils.model.TorrentFile
import eu.kanade.tachiyomi.torrentutils.model.TorrentInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.IOException
import java.net.SocketTimeoutException

/**
 * Aniyomi's torrent helper for extensions (nyaatorrent, hentaitorrent and others build `magnet:?…&index=` links from
 * its answer). r75 bundle parity: it was a stub that always threw, and the blocking overload those extensions call
 * was missing (NoSuchMethodError). Same behaviour as Aniyomi, on Yumeiro's own parts:
 * - a .torrent link is read from the file itself, no engine needed;
 * - a magnet asks the built-in engine when the user turned it on (Settings › Torrent streaming), else TorrServer
 *   when an address is set (as Aniyomi does), else fails saying where to turn torrents on.
 */
object TorrentUtils {
    private const val MAX_TORRENT_FILE = 8 * 1024 * 1024

    suspend fun getTorrentInfo(
        url: String,
        title: String,
    ): TorrentInfo = withContext(Dispatchers.IO) {
        val app = Injekt.get<Application>()
        val http = dev.asfakul.yumeiro.network.NetworkClient.get(app)
        val link = url.trim()
        val info = if (link.startsWith("magnet", true)) magnet(app, link, title, http) else torrentFile(link, http)
        TorrentInfo(title, info.files.map { TorrentFile(it.path, it.id, it.size, info.hash, info.trackers) }, info.hash, info.size, info.trackers)
    }

    // Extensions built against forks where getTorrentInfo is not a suspend function call this JVM signature
    // (getTorrentInfo(String, String) with no Continuation); Kotlin callers keep seeing only the suspend one.
    @Deprecated("Binary compatibility with extensions that call getTorrentInfo without a coroutine", level = DeprecationLevel.HIDDEN)
    @JvmName("getTorrentInfo")
    fun blockingGetTorrentInfo(
        url: String,
        title: String,
    ): TorrentInfo = runBlocking { getTorrentInfo(url, title) }

    private fun torrentFile(link: String, http: OkHttpClient): TorrentInfoReader.Info {
        val bytes = http.newCall(Request.Builder().url(link).build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("The .torrent file didn't download (HTTP ${r.code}).")
            val read = r.body.byteStream().use { s -> s.readNBytesSafe(MAX_TORRENT_FILE + 1) }
            if (read.size > MAX_TORRENT_FILE) throw IOException(tr(R.string.that_torrent_file_is_too_large, "That .torrent file is too large."))
            read
        }
        return try { TorrentInfoReader.fromTorrentFile(bytes) } catch (e: IllegalArgumentException) {
            throw IOException(tr(R.string.that_isnt_a_valid_torrent_file, "That isn't a valid .torrent file."), e)
        }
    }

    private suspend fun magnet(app: Application, link: String, title: String, http: OkHttpClient): TorrentInfoReader.Info {
        val trackers = TorrentInfoReader.magnetTrackers(link)
        if (TorrentStreams.enabled(app)) {
            val meta = try { TorrentStreams.meta(app, link, http) } catch (e: TorrentStreams.NoMetadata) {
                throw DeadTorrentException().apply { initCause(e) }
            }
            return TorrentInfoReader.fromMeta(meta, trackers)
        }
        TorrentSettings.init(app)
        val server = TorrentSettings.server.value.trim().trimEnd('/')
        if (server.isBlank()) throw IOException(tr(R.string.yumeiro_streams_torrents_through_torrserver_add, "Yumeiro streams torrents through TorrServer. Add your TorrServer address in Settings › Video quality & playback › Torrent streaming, or open this link in a torrent app."))
        val base = if (server.startsWith("http", true)) server else "http://$server"
        val body = buildJsonObject {
            put("action", "add"); put("link", link); put("title", title); put("poster", ""); put("data", ""); put("save_to_db", false)
        }.toString().toRequestBody("application/json".toMediaType())
        // A TorrServer on this phone goes past the user's proxy and smart DNS, like the app's other loopback calls.
        val host = base.toHttpUrlOrNull()?.host.orEmpty()
        val client = if (host == "localhost" || host == "127.0.0.1" || host == "[::1]" || host == "::1") dev.asfakul.yumeiro.network.NetworkClient.loopback() else http
        val answer = try {
            client.newCall(Request.Builder().url("$base/torrents").post(body).build()).execute().use { r ->
                if (!r.isSuccessful) throw IOException(tr(R.string.torrserver_didnt_answer, "TorrServer didn't answer") + " (HTTP ${r.code})")
                r.body.string()
            }
        } catch (e: SocketTimeoutException) {
            throw DeadTorrentException().apply { initCause(e) }
        }
        val o = runCatching { Json.parseToJsonElement(answer) as JsonObject }.getOrNull() ?: throw IOException(tr(R.string.torrserver_didnt_answer, "TorrServer didn't answer"))
        return TorrentInfoReader.fromTorrServer(o, trackers)
    }

    private fun java.io.InputStream.readNBytesSafe(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        while (out.size() < limit) {
            val n = read(buf, 0, minOf(buf.size, limit - out.size()))
            if (n < 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }
}
