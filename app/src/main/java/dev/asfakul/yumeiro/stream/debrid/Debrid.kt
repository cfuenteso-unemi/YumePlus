/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.stream.debrid

import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.l10n.tr
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.MultipartBody
import okhttp3.OkHttpClient

/**
 * 22-Dec item 4: the user's own Debrid account (Real-Debrid, AllDebrid, Premiumize, TorBox) turns a torrent or a
 * file-host link into a fast HTTPS file that plays at once. Only the user's own API key is used; it is sent only to
 * the service it belongs to (the key is never written to logs, history or a played URL that is shown).
 *
 * The four services, as their public API documents them:
 *  - Real-Debrid (api.real-debrid.com/rest/1.0): torrents/addMagnet → torrents/info → torrents/selectFiles → links → unrestrict/link.
 *  - AllDebrid (api.alldebrid.com v4): magnet/upload (ready = cached) → magnet/files (links) → link/unlock; v4.1/magnet/status to wait.
 *  - Premiumize (www.premiumize.me/api): transfer/directdl gives every file's link when it is cached.
 *  - TorBox (api.torbox.app/v1/api): torrents/createtorrent → torrents/mylist (files) → torrents/requestdl.
 */
object Debrid {
    enum class Service(val id: String, val label: String, val base: String, val keyPage: String, val hosters: Boolean) {
        REAL_DEBRID("rd", "Real-Debrid", "https://api.real-debrid.com/rest/1.0/", "https://real-debrid.com/apitoken", true),
        ALL_DEBRID("ad", "AllDebrid", "https://api.alldebrid.com/", "https://alldebrid.com/apikeys/", true),
        PREMIUMIZE("pm", "Premiumize", "https://www.premiumize.me/api/", "https://www.premiumize.me/account", true),
        TORBOX("tb", "TorBox", "https://api.torbox.app/v1/api/", "https://torbox.app/settings", false),
        ;

        companion object { fun of(id: String?): Service? = entries.firstOrNull { it.id == id } }
    }

    /** What a resolve gives. */
    sealed interface Result {
        data class Ready(val url: String, val name: String, val size: Long) : Result
        /** The service is fetching it (not cached yet); [progress] 0..100 when known. */
        data class Waiting(val progress: Int) : Result
        data class Failed(val message: String) : Result
    }

    /** An account check: who is signed in and until when premium runs (epoch seconds, 0 = unknown). */
    data class Account(val user: String, val premium: Boolean, val premiumUntil: Long)

    class DebridException(message: String) : java.io.IOException(message)

    /** For tests: every service talks to this address instead (a local MockWebServer). */
    @Volatile internal var baseOverride: String? = null

    /** The client one service needs: [key] is the user's API key. */
    class Client(val service: Service, private val key: String, http: OkHttpClient, waitMs: Long = WAIT_MS, pollMs: Long = POLL_MS) {
        private val api = DebridApi(service, key, http, waitMs, pollMs)

        suspend fun account(): Account = when (service) {
            Service.REAL_DEBRID -> api.get("user").let { Account(it.s("username"), it.s("type") == "premium", isoSeconds(it.s("expiration"))) }
            Service.ALL_DEBRID -> api.data(api.get("v4/user")).o("user").let { Account(it.s("username"), it.b("isPremium"), it.l("premiumUntil")) }
            Service.PREMIUMIZE -> api.ok(api.get("account/info")).let { Account(it.s("customer_id"), it.l("premium_until") > 0, it.l("premium_until")) }
            Service.TORBOX -> api.data(api.get("user/me")).let { Account(it.s("email"), it.l("plan") > 0, isoSeconds(it.s("premium_expires_at"))) }
        }

        /** A magnet link: the file [fileIndex] (Stremio fileIdx, BEP 53 `so=`), else the largest video. */
        suspend fun torrent(magnet: String, fileIndex: Int? = null): Result = settle {
            when (service) {
                Service.REAL_DEBRID -> realDebrid(magnet, fileIndex)
                Service.ALL_DEBRID -> allDebrid(magnet, fileIndex)
                Service.PREMIUMIZE -> premiumize(magnet, fileIndex)
                Service.TORBOX -> torBox(magnet, fileIndex)
            }
        }

        /** A file-host link (rapidgator, 1fichier …) unlocked to a direct file; null when the service doesn't take hosters. */
        suspend fun hoster(link: String): Result? = when (service) {
            Service.REAL_DEBRID -> api.post("unrestrict/link", form("link" to link)).let { Result.Ready(it.s("download"), it.s("filename"), it.l("filesize")) }
            Service.ALL_DEBRID -> api.data(api.post("v4/link/unlock", form("link" to link))).let { Result.Ready(it.s("link"), it.s("filename"), it.l("filesize")) }
            Service.PREMIUMIZE -> settle { premiumize(link, null) }
            Service.TORBOX -> null
        }

        private suspend fun realDebrid(magnet: String, fileIndex: Int?): Result {
            val id = api.post("torrents/addMagnet", form("magnet" to magnet)).s("id")
            var info = api.get("torrents/info/$id")
            if (info.s("status") == "waiting_files_selection") {
                val files = info.a("files").map { it.jsonObject }.map { DebridFile(it.l("id").toInt() - 1, it.s("path").substringAfterLast('/'), it.l("bytes"), "") }
                val pick = pickOrStop(files, fileIndex)
                api.post("torrents/selectFiles/$id", form("files" to (pick.index + 1).toString()))
                info = api.get("torrents/info/$id")
            }
            info = api.waitFor({ api.get("torrents/info/$id") }, info) { it.s("status") == "downloaded" || it.s("status") in RD_DEAD }
            return when (info.s("status")) {
                "downloaded" -> info.a("links").firstOrNull()?.let { (it as? JsonPrimitive)?.contentOrNull }?.let { hoster(it) } ?: stop(Words.noVideo())
                in RD_DEAD -> Result.Failed(Words.serviceSays(service, info.s("status")))
                else -> Result.Waiting(info.l("progress").toInt())
            }
        }

        private suspend fun allDebrid(magnet: String, fileIndex: Int?): Result {
            val m = api.data(api.post("v4/magnet/upload", form("magnets[]" to magnet))).a("magnets").firstOrNull()?.jsonObject ?: stop(Words.noVideo())
            m.o("error").takeIf { it.isNotEmpty() }?.let { stop(it.s("message")) }
            val id = m.l("id")
            val st = if (m.b("ready")) null else api.waitFor({ adStatus(id) }, adStatus(id)) { it.l("statusCode") >= 4L }
            return when {
                st != null && st.l("statusCode") >= 5L -> Result.Failed(Words.serviceSays(service, st.s("status")))
                st != null && st.l("statusCode") != 4L -> Result.Waiting(percent(st.l("downloaded"), st.l("size")))
                else -> {
                    val tree = api.data(api.post("v4/magnet/files", form("id[]" to id.toString()))).a("magnets").firstOrNull()?.jsonObject?.get("files") as? JsonArray
                    hoster(pickOrStop(flatAd(tree), fileIndex).link) ?: stop(Words.noVideo())
                }
            }
        }

        private suspend fun adStatus(id: Long): JsonObject = api.data(api.post("v4.1/magnet/status", form("id" to id.toString()))).let { d ->
            (d["magnets"] as? JsonObject) ?: d.a("magnets").firstOrNull()?.jsonObject ?: JsonObject(emptyMap())
        }

        private fun premiumize(src: String, fileIndex: Int?): Result {
            val r = api.ok(api.post("transfer/directdl", form("src" to src)))
            val files = r.a("content").mapIndexed { i, e -> e.jsonObject.let { DebridFile(i, it.s("path").substringAfterLast('/'), it.l("size"), it.s("stream_link").ifBlank { it.s("link") }) } }
            // Premiumize lists the files in torrent order, so the add-on's index is the same file.
            val pick = pickOrStop(files, fileIndex)
            return Result.Ready(pick.link, pick.name, pick.size)
        }

        private suspend fun torBox(magnet: String, fileIndex: Int?): Result {
            val id = api.data(api.post("torrents/createtorrent", MultipartBody.Builder().setType(MultipartBody.FORM).addFormDataPart("magnet", magnet).build())).l("torrent_id")
            val list = suspend { api.data(api.get("torrents/mylist?id=$id&bypass_cache=true")) }
            val t = api.waitFor(list, list()) { it.b("download_present") }
            if (!t.b("download_present")) return Result.Waiting(((t["progress"] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull() ?: 0.0).times(100).toInt())
            val files = t.a("files").map { it.jsonObject }.map { DebridFile(it.l("id").toInt(), it.s("short_name").ifBlank { it.s("name").substringAfterLast('/') }, it.l("size"), "") }
            val pick = pickOrStop(files, fileIndex)
            val link = (api.get("torrents/requestdl?token=${enc(key)}&torrent_id=$id&file_id=${pick.index}", auth = false).also { api.data(it) }["data"] as? JsonPrimitive)?.contentOrNull
            return if (link.isNullOrBlank()) Result.Failed(Words.noVideo()) else Result.Ready(link, pick.name, pick.size)
        }
    }

    /** Ends a service flow early with a plain [Result.Failed] (no file, the service's own error). */
    private class Stop(val result: Result) : RuntimeException()
    private fun stop(message: String): Nothing = throw Stop(Result.Failed(message))
    private fun pickOrStop(files: List<DebridFile>, fileIndex: Int?): DebridFile = pick(files, fileIndex) ?: stop(Words.noVideo())
    private inline fun settle(block: () -> Result): Result = try { block() } catch (s: Stop) { s.result }

    /** One file of a torrent: its index as the add-on counts (0-based, torrent order), name, size, link (if known). */
    internal data class DebridFile(val index: Int, val name: String, val size: Long, val link: String)

    /** The file to play: the add-on's [fileIndex] when it is in the list, else the largest video. Pure. */
    internal fun pick(files: List<DebridFile>, fileIndex: Int?): DebridFile? =
        files.firstOrNull { fileIndex != null && it.index == fileIndex }
            ?: files.filter { isVideo(it.name) }.maxByOrNull { it.size }

    internal fun isVideo(name: String): Boolean = name.substringAfterLast('.', "").lowercase() in VIDEO_EXT

    private val VIDEO_EXT = setOf("mkv", "mp4", "m4v", "avi", "mov", "webm", "ts", "m2ts", "wmv", "flv", "mpg", "mpeg")
    private val RD_DEAD = setOf("magnet_error", "error", "virus", "dead")
    internal const val WAIT_MS = 20_000L
    internal const val POLL_MS = 2_000L

    /** AllDebrid's nested `files` tree (`n` name, `s` size, `l` link, `e` entries) as a flat list in tree order. Pure. */
    internal fun flatAd(files: JsonArray?): List<DebridFile> {
        val out = ArrayList<DebridFile>()
        fun walk(a: JsonArray?) {
            a.orEmpty().mapNotNull { it as? JsonObject }.forEach { f ->
                if (f["e"] is JsonArray) walk(f["e"] as JsonArray) else out += DebridFile(out.size, f.s("n"), f.l("s"), f.s("l"))
            }
        }
        walk(files)
        return out
    }

    /** The BEP 53 `so=` file index of a magnet (what Yumeiro writes for a Stremio fileIdx), or null. Pure. */
    fun fileIndexOf(magnet: String): Int? = magnet.substringAfter('?', "").split('&')
        .firstOrNull { it.startsWith("so=") }?.removePrefix("so=")?.substringBefore(',')?.substringBefore('-')?.toIntOrNull()

    /** What Debrid says to the user. */
    object Words {
        fun noVideo() = tr(R.string.debrid_no_video, "There is no video file in this torrent.")
        fun serviceSays(s: Service, what: String) = tr(R.string.debrid_says, "%1\$s: %2\$s", s.label, what.ifBlank { tr(R.string.debrid_failed, "it didn't work") })
        fun httpError(s: Service, code: Int, what: String) = when (code) {
            401, 403 -> tr(R.string.debrid_bad_key, "%1\$s didn't accept the API key. Check it in Settings › Torrent streaming › Debrid.", s.label)
            429 -> tr(R.string.debrid_busy, "%1\$s is busy (too many requests). Try again in a minute.", s.label)
            else -> serviceSays(s, what.ifBlank { "HTTP $code" })
        }
        fun waiting(s: Service, p: Int) = tr(R.string.debrid_waiting, "%1\$s doesn't have this one ready yet and is fetching it (%2\$d%%). Play it again in a few minutes.", s.label, p)
    }
}
