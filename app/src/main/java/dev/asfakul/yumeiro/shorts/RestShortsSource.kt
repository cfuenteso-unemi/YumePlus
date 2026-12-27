/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.shorts

import android.content.Context
import dev.asfakul.yumeiro.stream.StreamFormat
import dev.asfakul.yumeiro.stream.StreamRequest
import dev.asfakul.yumeiro.stream.StreamSubtitle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

/**
 * Item 84 C (REST short-drama APIs such as DramaAPI): a service at [base] that lists its providers at
 * `/api/status` and answers `/{provider}/api/v1/home|episodes|play`. One [RestShortsSource] per provider the person
 * picked. The key is the person's own ([RestShortsProviders.key], sealed with the Keystore, per profile); Yumeiro
 * ships none, never logs it and never puts it in a backup. Only the shape is shared, nothing is service-specific.
 */
class RestShortsSource(
    private val context: Context,
    val base: String,
    val slug: String,
    override val name: String,
) : ShortsSource {
    override val id: String get() = idOf(base, slug)

    override suspend fun titles(page: Int): List<ShortTitle> =
        parseTitles(id, get("/$slug/api/v1/home?lang=${lang()}&page=$page"))

    override suspend fun episodes(title: ShortTitle): List<ShortEpisode> =
        parseEpisodes(title, get("/$slug/api/v1/episodes/${enc(title.id)}"))

    override suspend fun stream(episode: ShortEpisode, maxHeight: Int): StreamRequest =
        parsePlay(episode.title, get("/$slug/api/v1/play/${enc(episode.title.id)}/${episode.data}"))

    private fun lang() = java.util.Locale.getDefault().language.ifBlank { "en" }

    private suspend fun get(path: String): JSONObject = withContext(Dispatchers.IO) {
        val key = RestShortsProviders.key(context, base) ?: error("Add your API key for $name")
        val req = Request.Builder().url(base.trimEnd('/') + path).header("X-API-Key", key).header("Accept", "application/json").build()
        dev.asfakul.yumeiro.network.NetworkClient.get(context).newCall(req).execute().use { r ->
            val body = r.body?.string().orEmpty()
            val o = runCatching { JSONObject(body) }.getOrNull()
            if (!r.isSuccessful || o == null || !o.optBoolean("status", true)) throw IllegalStateException(errorText(r.code, o))
            o
        }
    }

    companion object {
        fun idOf(base: String, slug: String) = "rest:${base.trimEnd('/')}#$slug"

        private fun enc(s: String) = java.net.URLEncoder.encode(s, "UTF-8").replace("+", "%20")

        /** Pure: a plain message for a failed call (the key itself is never in it). */
        fun errorText(code: Int, o: JSONObject?): String = when (val c = o?.optInt("code", code)?.takeIf { it != 0 } ?: code) {
            401, 403 -> "The API key was not accepted"
            429 -> "Daily limit reached"
            503 -> "This episode is locked"
            404 -> "Not found"
            else -> o?.optString("error")?.takeIf { it.isNotBlank() }?.take(120) ?: "Server error $c"
        }

        private fun arrayOf(o: JSONObject, vararg keys: String): JSONArray? = keys.firstNotNullOfOrNull { o.optJSONArray(it) }
            ?: o.optJSONObject("data")?.let { d -> keys.firstNotNullOfOrNull { d.optJSONArray(it) } }
            ?: o.optJSONArray("data")

        private fun JSONObject.str(vararg keys: String): String? = keys.firstNotNullOfOrNull { k -> optString(k).takeIf { it.isNotBlank() && it != "null" } }

        /** Pure: `/home` (and `/search`) results → titles. */
        fun parseTitles(source: String, o: JSONObject): List<ShortTitle> {
            val a = arrayOf(o, "results", "items", "list", "series") ?: return emptyList()
            return (0 until a.length()).mapNotNull { a.optJSONObject(it) }.mapNotNull { j ->
                val id = j.str("id", "dramaId", "seriesId") ?: return@mapNotNull null
                ShortTitle(source, id, j.str("title", "name") ?: id, j.str("thumbnail", "cover", "poster", "image"))
            }.distinctBy { it.id }
        }

        /** Pure: `/episodes` → playable episodes (locked ones left out), in number order. */
        fun parseEpisodes(title: ShortTitle, o: JSONObject): List<ShortEpisode> {
            val a = arrayOf(o, "episodes") ?: return emptyList()
            return (0 until a.length()).mapNotNull { i ->
                val j = a.optJSONObject(i)
                val n = j?.optInt("number", j.optInt("episode", 0))?.takeIf { it > 0 } ?: a.optInt(i, 0).takeIf { it > 0 } ?: return@mapNotNull null
                if (j?.optBoolean("locked", false) == true) null else n to j?.str("title")
            }.distinctBy { it.first }.sortedBy { it.first }.mapIndexed { idx, (n, t) -> ShortEpisode(title, idx, n.toString(), t) }
        }

        /** Pure: `/play` → a stream request with its subtitles. */
        fun parsePlay(title: ShortTitle, o: JSONObject): StreamRequest {
            val url = o.str("streamUrl", "url") ?: error("No stream")
            val fmt = when (o.optString("format").uppercase()) { "HLS" -> StreamFormat.HLS; "MP4" -> StreamFormat.PROGRESSIVE; else -> StreamFormat.AUTO }
            val subs = o.optJSONArray("subtitles")
            return StreamRequest(
                url = url, title = title.name, format = fmt, formatFromSource = fmt != StreamFormat.AUTO, logoUrl = title.poster,
                subtitles = (0 until (subs?.length() ?: 0)).mapNotNull { subs?.optJSONObject(it) }.mapNotNull { s ->
                    val u = s.str("url") ?: return@mapNotNull null
                    StreamSubtitle(url = u, label = s.str("label", "language") ?: "Subtitles", language = s.str("language"),
                        mimeType = if (u.substringBefore('?').endsWith(".srt")) androidx.media3.common.MimeTypes.APPLICATION_SUBRIP else androidx.media3.common.MimeTypes.TEXT_VTT)
                },
            )
        }

        /** Pure: `/api/status` → (slug, name) of the providers that are online. */
        fun parseProviders(o: JSONObject): List<Pair<String, String>> {
            val a = o.optJSONArray("providers") ?: return emptyList()
            return (0 until a.length()).mapNotNull { a.optJSONObject(it) }
                .filter { it.optString("status", "online").equals("online", true) }
                .mapNotNull { j -> j.str("slug")?.let { it to (j.str("name") ?: it) } }
        }
    }
}
