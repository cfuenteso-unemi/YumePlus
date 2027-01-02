/*
 * Copyright (C) 2026 Yumeiro contributors.
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 */
package dev.asfakul.yumeiro.online.meta

import dev.asfakul.yumeiro.network.NetworkClient
import dev.asfakul.yumeiro.online.OnlineKind
import dev.asfakul.yumeiro.online.meta.TitleFacts.Rating
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject

/**
 * 22-Dec item 5: the trackers' own scores on the title page, side by side with IMDb / Simkl: TMDB (the hub's title
 * answer), AniList, MyAnimeList (Jikan, keyless), Trakt (with Yumeiro's client id) and the person's own Refract
 * rating (Refract publishes no community score). Each source is optional: one that fails or has no id is left out,
 * nothing is invented. Off the main thread; never throws.
 */
@Suppress("TooManyFunctions") // One owner of the tracker scores: a fetch and a pure parser per tracker.
object TrackerRatings {
    /** The title's ids, as far as the source and the free lookups know them. */
    data class Ids(val imdb: String?, val tmdb: Int?, val tv: Boolean, val aniList: Int?, val mal: Int?, val anime: Boolean)

    /** Base URLs; a device test points them at a local server. */
    internal data class Hosts(val jikan: String = "https://api.jikan.moe", val trakt: String = "https://api.trakt.tv", val kitsu: String = "https://kitsu.io/api/edge")
    @Volatile internal var hosts = Hosts()

    /** GET [url] with [headers] → body of a 2xx answer, or null. Tests may replace it. */
    @Volatile internal var http: suspend (String, Map<String, String>) -> String? = { url, headers ->
        withContext(Dispatchers.IO) {
            runCatching {
                val b = Request.Builder().url(url).header("Accept", "application/json")
                headers.forEach { (k, v) -> b.header(k, v) }
                MetadataPolicy.request(NetworkClient.get(), b.build())
            }.getOrNull()
        }
    }

    private const val NS = "ratings"
    private const val CACHE_MS = 24L * 60 * 60 * 1000

    fun ids(d: dev.asfakul.yumeiro.online.OnlineDetail, imdb: String?, tmdb: Int?, tv: Boolean) =
        Ids(imdb, tmdb, tv, d.aniListId, d.malId, d.kind == OnlineKind.ANIME || d.aniListId != null || d.malId != null)

    /** Every score found for [ids], in a fixed order (TMDB, AniList, MyAnimeList, Trakt, Refract). [have]: sources already shown. */
    suspend fun load(ids: Ids, have: Set<String>, onRating: suspend (Rating) -> Unit = {}): List<Rating> = withContext(Dispatchers.IO) {
        coroutineScope {
            suspend fun report(rating: Rating?): Rating? {
                if (rating != null) onRating(rating)
                return rating
            }
            val tmdb = async { report(if ("TMDB" in have) null else safe { tmdb(ids) }) }
            val trakt = async { report(safe { trakt(ids) }) }
            val own = async { report(safe { refract(ids) }) }
            val al = async {
                (if (ids.anime && ("AniList" !in have || ids.mal == null)) safe { aniList(ids) } else null).also { report(it?.first) }
            }
            val alHit = if (ids.mal == null) al.await() else null
            val mal = async {
                val malId = ids.mal ?: alHit?.second
                report(if ("MyAnimeList" in have || malId == null) null else safe { jikan(malId) })
            }
            // 22-Dec item 29: Kitsu's community score too (keyless, found by the MAL id). Every score is loaded (kept a
            // day); Settings → Title pages & ratings only chooses which are shown, so turning one on shows it at once.
            val kitsu = async { report(if (KITSU in have) null else (ids.mal ?: alHit?.second)?.let { malId -> safe { kitsu(malId) } }) }
            listOfNotNull(tmdb.await(), al.await()?.first, mal.await(), kitsu.await(), trakt.await(), own.await())
        }
    }

    private inline fun <T> safe(f: () -> T?): T? = try { f() }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { null }

    /** A cached GET: the body is kept a day so the page does not ask every tracker each time it opens. */
    private suspend fun cached(key: String, fetch: suspend () -> String?): String? =
        TitleFacts.readFact(NS, key, CACHE_MS) ?: fetch()?.takeIf {
            runCatching { JSONObject(it).let { row -> row.length() > 0 && !row.has("error") && !row.has("errors") } }.getOrDefault(false)
        }?.also { dev.asfakul.yumeiro.cache.DataCache.write(NS, key, it) }

    internal fun acceptsFormat(format: String, episodes: Int) =
        episodes <= 6 || format != "MOVIE"

    internal suspend fun animeIds(d: dev.asfakul.yumeiro.online.OnlineDetail): Pair<Int?, Int?> {
        val original = d.aniListId to d.malId
        if ((d.kind !in listOf(OnlineKind.ANIME, OnlineKind.MOVIE, OnlineKind.SERIES) && !d.type.contains("anime", true)) || d.aniListId != null) return original
        d.malId?.let { mal ->
            return safe {
                TitleFacts.aniList("query(\$mal:Int){Media(idMal:\$mal,type:ANIME){id}}", JSONObject().put("mal", mal))
                    ?.optJSONObject("Media")?.optInt("id")?.takeIf { it > 0 }
            } to mal
        }
        val names = (MangaFacts.searchNames(d.name, d.plot.orEmpty(), d.url) + d.altTitles).map(TitleFacts::cleanTitle).distinct()
        for (name in names) {
            val text = try {
                run {
                    val query = "query(\$q:String){Page(perPage:10){media(search:\$q,type:ANIME){id idMal format averageScore genres duration episodes trailer{id site} startDate{year} synonyms title{english romaji native}}}}"
                    TitleFacts.aniList(query, JSONObject().put("q", name))?.optJSONObject("Page")?.optJSONArray("media")?.toString()
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            } ?: continue
            val hit = runCatching {
                val rows = org.json.JSONArray(text)
                (0 until rows.length()).mapNotNull { rows.optJSONObject(it) }.filter { row ->
                    matchesAnime(names, animeNames(row), d.year, row.optJSONObject("startDate")?.optInt("year"),
                        row.optString("format"), d.episodes.values.maxOfOrNull { it.size } ?: 0, row.optInt("episodes"))
                }.let { hits ->
                    hits.singleOrNull() ?: hits.singleOrNull { it.optInt("episodes") == d.episodes.values.maxOfOrNull { list -> list.size } }
                }
            }.getOrNull() ?: continue
            val id = hit.optInt("id").takeIf { it > 0 } ?: continue
            dev.asfakul.yumeiro.cache.DataCache.write(NS, "al-title-aliases-v3|$id", hit.toString())
            return id to hit.optInt("idMal").takeIf { it > 0 }
        }
        return original
    }

    internal fun matchesAnime(names: List<String>, aliases: List<String>, year: Int?, start: Int?,
        format: String, count: Int, total: Int): Boolean =
        acceptsFormat(format, count) && (year == null || start == null || start == 0 || year == start) &&
            (total <= 0 || count <= total) &&
            aliases.any { candidate -> names.any { TitleFacts.matchesTitle(candidate, it) } }

    internal fun animeNames(row: JSONObject): List<String> {
        val titles = row.optJSONObject("title")
        val main = listOf("english", "romaji", "native").mapNotNull { titles?.optString(it) }
        val synonyms = row.optJSONArray("synonyms")?.let { List(it.length()) { index -> it.optString(index) } }.orEmpty()
        return (main + synonyms).filter { it.isNotBlank() && it != "null" }.distinct()
    }

    internal suspend fun animeTitles(id: Int?): List<String> = animeMetadata(id)?.let(::animeNames).orEmpty()

    internal suspend fun animeMetadata(id: Int?): JSONObject? {
        if (id == null) return null
        val row = try {
            cached("al-title-aliases-v3|$id") {
                TitleFacts.aniList(
                    "query(\$id:Int){Media(id:\$id,type:ANIME){idMal averageScore genres duration episodes startDate{year} title{english romaji native} synonyms trailer{id site}}}",
                    JSONObject().put("id", id),
                )?.optJSONObject("Media")?.toString()
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        } ?: return null
        return runCatching { JSONObject(row) }.getOrNull()
    }

    internal suspend fun animeEnglishTitle(id: Int?): String? = animeTitles(id).firstOrNull()

    internal suspend fun kitsuItem(mal: Int?): JSONObject? {
        if (mal == null) return null
        val body = cached("kitsu-detail-$mal") {
            http(hosts.kitsu + "/mappings?filter%5BexternalSite%5D=myanimelist/anime&filter%5BexternalId%5D=$mal&include=item&fields%5Banime%5D=ageRating,ageRatingGuide,youtubeVideoId,averageRating",
                mapOf("Accept" to "application/vnd.api+json"))
        } ?: return null
        return runCatching { JSONObject(body).optJSONArray("included")?.optJSONObject(0) }.getOrNull()
    }

    internal fun kitsuAge(item: JSONObject?): String? = item?.optJSONObject("attributes")?.let {
        AgeRating.normalized(it.optString("ageRating")) ?: AgeRating.normalized(it.optString("ageRatingGuide"))
    }

    internal suspend fun kitsuCertificate(mal: Int?) = kitsuAge(kitsuItem(mal))

    internal suspend fun tmdbData(path: String, language: String): String? {
        val key = dev.asfakul.yumeiro.online.OnlineSettings.tmdbKey.value
        if (!dev.asfakul.yumeiro.network.TmdbKey.valid(key)) return null
        val v3 = dev.asfakul.yumeiro.network.TmdbKey.isV3(key)
        val url = "https://api.themoviedb.org/3/$path?language=$language"
        return if (v3) http("$url&api_key=$key", emptyMap())
        else http(url, mapOf("Authorization" to "Bearer $key"))
    }

    private suspend fun video(id: Int?, tv: Boolean): String? {
        if (id == null) return null
        var teaser: String? = null
        for (lang in listOf("es-ES", "es-MX", "en-US")) {
            val body = tmdbData("${if (tv) "tv" else "movie"}/$id/videos", lang) ?: continue
            val rows = runCatching { JSONObject(body).getJSONArray("results") }.getOrNull() ?: continue
            for (i in 0 until rows.length()) {
                val row = rows.optJSONObject(i) ?: continue
                if (row.optString("site") != "YouTube") continue
                val key = row.optString("key").takeIf(videoId::matches) ?: continue
                when (row.optString("type")) {
                    "Trailer" -> return key
                    "Teaser" -> if (teaser == null) teaser = key
                }
            }
        }
        return teaser
    }

    private val videoId = Regex("[a-zA-Z0-9_-]{11}")

    internal suspend fun firstVideo(vararg sources: suspend () -> String?): String? {
        for (source in sources) source()?.takeIf(videoId::matches)?.let { return it }
        return null
    }

    internal suspend fun trailer(ids: Ids, anime: JSONObject?, kitsu: JSONObject?, mal: JSONObject?): TitleFacts.Trailer? =
        firstVideo(
            { anime?.optJSONObject("trailer")?.takeIf { it.optString("site").equals("youtube", true) }?.optString("id") },
            { kitsu?.optJSONObject("attributes")?.optString("youtubeVideoId") },
            { video(ids.tmdb, ids.tv) },
            { mal?.optJSONObject("trailer")?.optString("youtube_id") },
        )?.let { TitleFacts.Trailer("Trailer", "https://www.youtube.com/watch?v=$it") }

    internal suspend fun traktCertificate(ids: Ids): String? = runCatching {
        val imdb = ids.imdb ?: return null
        val client = dev.asfakul.yumeiro.tracking.Trakt.clientId().takeIf { it.isNotBlank() } ?: return null
        val path = "/"+ (if (ids.tv) "shows" else "movies") + "/$imdb?extended=full"
        val body = http(hosts.trakt + path, mapOf("trakt-api-version" to "2", "trakt-api-key" to client))
        body?.let { JSONObject(it).optString("certification") }?.let { AgeRating.normalized(it) }
    }.getOrNull()

    internal suspend fun malItem(mal: Int?): JSONObject? {
        if (mal == null) return null
        val body = cached("mal$mal") { http(hosts.jikan + "/v4/anime/$mal", emptyMap()) } ?: return null
        return runCatching { JSONObject(body).optJSONObject("data") }.getOrNull()
    }

    internal suspend fun malCertificate(mal: Int?) = AgeRating.normalized(malItem(mal)?.optString("rating"))

    internal suspend fun searchImdb(d: dev.asfakul.yumeiro.online.OnlineDetail): String? = runCatching {
        if (d.kind !in listOf(OnlineKind.MOVIE, OnlineKind.SERIES, OnlineKind.ANIME)) return null
        val client = dev.asfakul.yumeiro.tracking.Trakt.clientId().takeIf { it.isNotBlank() } ?: return null
        val name = TitleFacts.cleanTitle(d.name)
        val kind = if (d.kind == OnlineKind.MOVIE) "movie" else "show"
        val path = "/search/$kind?query=" + java.net.URLEncoder.encode(name, "UTF-8")
        val body = run {
            http(hosts.trakt + path, mapOf("trakt-api-version" to "2", "trakt-api-key" to client))
        } ?: return null
        val rows = org.json.JSONArray(body)
        val hits = (0 until rows.length()).mapNotNull { i ->
            val row = rows.optJSONObject(i)?.optJSONObject(kind) ?: return@mapNotNull null
            val imdb = row.optJSONObject("ids")?.optString("imdb")?.takeIf { it.matches(Regex("tt\\d+")) }
                ?: return@mapNotNull null
            TitleFacts.Hit(imdb, row.optString("title"), row.optInt("year"))
        }
        TitleFacts.pickImdb(hits, name, d.year)
    }.getOrNull()

    private suspend fun tmdb(ids: Ids): Rating? {
        val id = ids.tmdb ?: return null
        return TitleFacts.hubTitle(id, ids.tv)?.let(::parseHub)
    }

    private const val AL_SCORE = "query(\$id:Int,\$mal:Int){Media(id:\$id,idMal:\$mal,type:ANIME){averageScore idMal}}"

    /** AniList's score and the MAL id it knows (so MyAnimeList can be read when the source gave only an AniList id). */
    private suspend fun aniList(ids: Ids): Pair<Rating?, Int?>? {
        val key = ids.aniList?.let { "al$it" } ?: ids.mal?.let { "alm$it" } ?: return null
        return cached(key) {
            val v = JSONObject().apply { if (ids.aniList != null) put("id", ids.aniList) else put("mal", ids.mal) }
            TitleFacts.aniList(AL_SCORE, v)?.toString()
        }?.let(::parseAniList)
    }

    private suspend fun jikan(malId: Int): Rating? =
        cached("mal$malId") { http("${hosts.jikan}/v4/anime/$malId", emptyMap()) }?.let(::parseJikan)

    const val KITSU = "Kitsu"

    private suspend fun kitsu(malId: Int): Rating? = cached("kitsu$malId") {
        http("${hosts.kitsu}/mappings?filter%5BexternalSite%5D=myanimelist/anime&filter%5BexternalId%5D=$malId&include=item&fields%5Banime%5D=averageRating",
            mapOf("Accept" to "application/vnd.api+json"))
    }?.let(::parseKitsu)

    private suspend fun trakt(ids: Ids): Rating? {
        val client = runCatching { dev.asfakul.yumeiro.tracking.Trakt.clientId() }.getOrNull().orEmpty()
        val imdb = ids.imdb?.takeIf { client.isNotBlank() } ?: return null
        val path = "${if (ids.tv) "shows" else "movies"}/$imdb/ratings"
        val body = cached("tr$path") { http("${hosts.trakt}/$path", mapOf("trakt-api-version" to "2", "trakt-api-key" to client)) }
        return body?.let(::parseTrakt)
    }

    /** The person's own Refract rating (signed in only), read from their ratings list (kept 10 minutes in memory). */
    private suspend fun refract(ids: Ids): Rating? {
        val key = dev.asfakul.yumeiro.tracking.Refract.key()?.takeIf { it.isNotBlank() && (ids.imdb != null || ids.tmdb != null) } ?: return null
        return refractPages(key, if (ids.tv) "show" else "movie").firstNotNullOfOrNull { parseRefract(it, ids) }
    }

    private data class Own(val at: Long, val key: String, val pages: List<String>)
    private val own = java.util.concurrent.ConcurrentHashMap<String, Own>()
    private const val OWN_MS = 10L * 60 * 1000
    private const val OWN_PAGES = 5

    private suspend fun refractPages(key: String, target: String): List<String> {
        own[target]?.takeIf { it.key == key && System.currentTimeMillis() - it.at < OWN_MS }?.let { return it.pages }
        val pages = ArrayList<String>()
        var cursor: String? = null
        val api = dev.asfakul.yumeiro.tracking.Refract.hosts.api
        do {
            val url = "$api/v1/ratings?target=$target&limit=200" + (cursor?.let { "&cursor=$it" } ?: "")
            val body = http(url, mapOf("Authorization" to "Bearer $key")) ?: break
            pages += body
            cursor = JSONObject(body).optString("next_cursor").takeIf { it.isNotBlank() && it != "null" && CURSOR.matches(it) }
        } while (cursor != null && pages.size < OWN_PAGES)
        own[target] = Own(System.currentTimeMillis(), key, pages)
        return pages
    }

    private val CURSOR = Regex("[A-Za-z0-9_-]{1,512}")

    /** For tests. */
    internal fun resetForTests() { own.clear(); hosts = Hosts() }

    // region pure parsers (unit tested)

    /** The hub's `/title` answer → TMDB's score (the hub sends it only with ten votes or more). */
    fun parseHub(text: String): Rating? = runCatching {
        val o = JSONObject(text)
        val v = o.optDouble("rating").takeIf { it > 0 && it <= 10 } ?: return null
        Rating("TMDB", v, 10, o.optLong("votes", o.optLong("vote_count")).takeIf { it > 0 })
    }.getOrNull()

    /** AniList `data` → (score out of 10 from averageScore %, its MAL id). */
    fun parseAniList(text: String): Pair<Rating?, Int?>? = runCatching {
        val m = JSONObject(text).optJSONObject("Media") ?: return null
        val avg = m.optInt("averageScore").takeIf { it in 1..100 }
        // AniList gives no vote count (popularity counts list members, not scores), so none is shown.
        val r = avg?.let { Rating("AniList", it / 10.0, 10) }
        r to m.optInt("idMal").takeIf { it > 0 }
    }.getOrNull()

    /** Jikan `/v4/anime/{id}` → MyAnimeList's score and how many scored it. */
    fun parseJikan(text: String): Rating? = runCatching {
        val d = JSONObject(text).optJSONObject("data") ?: return null
        val v = d.optDouble("score").takeIf { it > 0 && it <= 10 } ?: return null
        Rating("MyAnimeList", v, 10, d.optLong("scored_by").takeIf { it > 0 })
    }.getOrNull()

    /** Kitsu `mappings?include=item` (by MAL id) → its community score ("83.06" % → 8.3). No vote count is given. */
    fun parseKitsu(text: String): Rating? = runCatching {
        val inc = JSONObject(text).optJSONArray("included") ?: return null
        val anime = (0 until inc.length()).map { inc.getJSONObject(it) }.firstOrNull { it.optString("type") == "anime" } ?: return null
        val pct = anime.optJSONObject("attributes")?.optString("averageRating")?.toDoubleOrNull()?.takeIf { it > 0 && it <= 100 } ?: return null
        Rating(KITSU, Math.round(pct / 10.0 * 10) / 10.0, 10)
    }.getOrNull()

    /** Trakt `/{movies|shows}/{id}/ratings` → its community score. */
    fun parseTrakt(text: String): Rating? = runCatching {
        val o = JSONObject(text)
        val v = o.optDouble("rating").takeIf { it > 0 && it <= 10 } ?: return null
        Rating("Trakt", Math.round(v * 10) / 10.0, 10, o.optLong("votes").takeIf { it > 0 })
    }.getOrNull()

    /** One page of Refract's `/v1/ratings` → the person's rating of the title [ids] names, by IMDb or TMDB id. */
    fun parseRefract(text: String, ids: Ids): Rating? = runCatching {
        val a = JSONObject(text).optJSONArray("data") ?: return null
        (0 until a.length()).asSequence().mapNotNull { a.optJSONObject(it) }.firstOrNull { r ->
            val w = r.optJSONObject("work")?.optJSONObject("ids") ?: return@firstOrNull false
            (ids.imdb != null && w.optString("imdb") == ids.imdb) || (ids.tmdb != null && w.optInt("tmdb", -1) == ids.tmdb)
        }?.optInt("value")?.takeIf { it in 1..10 }?.let { Rating(REFRACT_OWN, it.toDouble(), 10) }
    }.getOrNull()

    /** The chip name of the person's own Refract rating (not a community score). */
    const val REFRACT_OWN = "Refract (you)"

    // endregion
}
