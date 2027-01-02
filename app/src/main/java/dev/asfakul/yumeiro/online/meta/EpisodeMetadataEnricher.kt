package dev.asfakul.yumeiro.online.meta

import android.content.Context
import dev.asfakul.yumeiro.cache.DataCache
import dev.asfakul.yumeiro.online.OnlineDetail
import dev.asfakul.yumeiro.online.OnlineEpisode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal object EpisodeMetadataEnricher {
    private const val TTL = 14L * 86400000
    private const val NS = "episode_metadata"
    const val ENABLED = "enrich_episodes"
    fun preferences(context: Context) = context.getSharedPreferences("title_metadata", Context.MODE_PRIVATE)

    private val generic = Regex("""(?i)^\s*((?:T\d+x\d+|S\d+E\d+)\s*[-–—:]\s*)?(?:ep(?:isodio|isode)?|cap(?:[íi]tulo)?)\.?\s*#?\d+\s*$""")
    private val numbered = Regex("""(?i)^\s*(?:T(\d+)x|S(\d+)E)(\d+)\b""")
    private val special = Regex("""(?i)\b(?:ova|oad|special|especial|extra)\b""")

    data class Fields(val title: String?, val description: String?, val image: String?, val date: Long?)

    fun merge(e: OnlineEpisode, fields: Fields, repeated: Set<String>): OnlineEpisode {
        val prefix = generic.matchEntire(e.name.orEmpty())?.groupValues?.get(1)
        val title = fields.title?.trim()?.takeUnless { it.isBlank() || generic.matches(it) }
        return e.copy(
            name = if (title != null && (prefix != null || e.name.isNullOrBlank())) prefix.orEmpty() + title else e.name,
            description = e.description?.takeIf(String::isNotBlank) ?: fields.description ?: e.description,
            posterUrl = if (e.posterUrl.isNullOrBlank() || e.posterUrl in repeated) fields.image ?: e.posterUrl else e.posterUrl,
            date = e.date?.takeIf { it > 0 } ?: fields.date ?: e.date,
        )
    }

    internal fun number(e: OnlineEpisode): Pair<Int?, Int>? {
        val match = numbered.find(e.name.orEmpty())
        val season = match?.let { (it.groupValues[1] + it.groupValues[2]).toIntOrNull() }
        val n = match?.groupValues?.get(3)?.toIntOrNull() ?: e.episode ?: return null
        if (season != null && e.season != null && season != e.season) return null
        if (n <= 0 || (e.season ?: season ?: 1) <= 0 || special.containsMatchIn(e.name.orEmpty())) return null
        return (season ?: e.season) to n
    }

    private fun JSONObject.str(key: String) = optString(key).trim().takeUnless { it.isBlank() || it == "null" }
    private fun fields(row: JSONObject): Fields {
        val titles = row.optJSONObject("titles") ?: row.optJSONObject("title")
        val title = listOf("es_ES", "es_MX", "es", "en", "en_us", "en_jp", "ja_jp").firstNotNullOfOrNull { titles?.str(it) }
        val date = row.str("air_date") ?: row.str("airdate") ?: row.str("airDate")
        val image = row.str("still_path")?.let { "https://image.tmdb.org/t/p/w500$it" }
            ?: row.optJSONObject("thumbnail")?.str("original") ?: row.str("image")
        return Fields(row.str("name") ?: title ?: row.str("canonicalTitle"),
            row.str("overview") ?: row.str("synopsis") ?: row.str("description") ?: row.str("summary"),
            image?.takeIf { it.startsWith("https://") },
            date?.let { runCatching { java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT)
                .apply { isLenient = false }.parse(it.take(10))?.time }.getOrNull() })
    }

    suspend fun enrich(d: OnlineDetail, episodes: List<OnlineEpisode>, facts: TitleFacts.Facts, force: Boolean,
        update: suspend (Map<OnlineEpisode, OnlineEpisode>) -> Unit) = withContext(Dispatchers.IO) {
        val repeated = episodes.mapNotNull { it.posterUrl }.groupingBy { it }.eachCount()
            .filterValues { it > 1 }.keys + listOfNotNull(d.posterUrl, d.backgroundUrl)
        val keys = episodes.mapNotNull { e -> number(e)?.let { it to e } }.groupBy({ it.first }, { it.second })
            .mapNotNull { (key, values) -> values.singleOrNull()?.let { key to it } }.toMap()
        val result = mutableMapOf<OnlineEpisode, OnlineEpisode>()
        fun missing(e: OnlineEpisode) = e.name.isNullOrBlank() || generic.matches(e.name.orEmpty()) ||
            e.description.isNullOrBlank() || e.posterUrl.isNullOrBlank() || e.posterUrl in repeated || (e.date ?: 0) <= 0
        fun pending() = keys.values.any { missing(result[it] ?: it) }
        fun add(season: Int?, n: Int, row: JSONObject) {
            val original = keys[season to n] ?: return
            val current = result[original] ?: original
            val merged = merge(current, fields(row), repeated)
            if (merged != current) result[original] = merged
        }
        suspend fun body(key: String, fetch: suspend () -> String?): JSONObject? {
            currentCoroutineContext().ensureActive()
            if (force) DataCache.remove(NS, key)
            val cached = DataCache.read(NS, key, TTL)
            val raw = cached ?: fetch() ?: return null
            val json = runCatching { JSONObject(raw) }.getOrNull() ?: return null
            if (cached == null && (json.has("episodes") || json.has("data"))) DataCache.write(NS, key, raw)
            return json
        }
        if (!pending()) return@withContext
        (facts.tmdbId ?: d.tmdbId)?.let { id ->
            for (season in keys.keys.map { it.first ?: 1 }.distinct()) {
                for (lang in listOf("es-ES", "es-MX", "en-US")) {
                    if (keys.none { (k, e) -> (k.first ?: 1) == season && missing(result[e] ?: e) }) break
                    val rows = body("tm-$id-$season-$lang") {
                        TrackerRatings.tmdbData("tv/$id/season/$season", lang)
                    }?.optJSONArray("episodes") ?: continue
                    for (i in 0 until rows.length()) {
                        val row = rows.optJSONObject(i) ?: continue
                        if (row.optInt("season_number", season) != season) continue
                        add(season, row.optInt("episode_number"), row)
                        if (season == 1) add(null, row.optInt("episode_number"), row)
                    }
                    update(result.toMap())
                }
            }
        }
        facts.kitsuId?.let { id ->
            var offset = 0
            val limit = keys.keys.filter { (it.first ?: 1) == 1 }.maxOfOrNull { it.second } ?: 0
            while (pending() && offset < limit.coerceAtMost(5000)) {
                val page = body("ki-$id-$offset") {
                    TrackerRatings.http(TrackerRatings.hosts.kitsu + "/anime/$id/episodes?page%5Blimit%5D=20&page%5Boffset%5D=$offset",
                        mapOf("Accept" to "application/vnd.api+json"))
                } ?: break
                val rows = page.optJSONArray("data") ?: break
                for (i in 0 until rows.length()) {
                    val row = rows.optJSONObject(i)?.optJSONObject("attributes") ?: continue
                    add(1, row.optInt("number"), row)
                    add(null, row.optInt("number"), row)
                }
                update(result.toMap())
                if (rows.length() == 0 || page.optJSONObject("links")?.str("next") == null) break
                offset += rows.length()
            }
        }
        val ids = listOfNotNull((facts.aniListId ?: d.aniListId)?.let { "anilist_id=$it" },
            (facts.malId ?: d.malId)?.let { "mal_id=$it" })
        for (id in ids) {
            if (!pending()) break
            val rows = body("az-$id") { TrackerRatings.http("https://api.ani.zip/mappings?$id", emptyMap()) }
                ?.optJSONObject("episodes") ?: continue
            for (key in rows.keys()) {
                val absolute = key.toIntOrNull() ?: continue
                val row = rows.optJSONObject(key) ?: continue
                val season = row.optInt("seasonNumber", 1)
                if (season <= 0) continue
                add(null, absolute, row)
                add(season, row.optInt("episodeNumber", absolute), row)
            }
            update(result.toMap())
        }
    }
}
