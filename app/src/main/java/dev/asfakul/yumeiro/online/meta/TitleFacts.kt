/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.online.meta

import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.R
import android.content.Context
import dev.asfakul.yumeiro.BuildConfig
import dev.asfakul.yumeiro.network.NetworkClient
import dev.asfakul.yumeiro.online.OnlineDetail
import dev.asfakul.yumeiro.online.OnlineKind
import kotlinx.coroutines.asContextElement
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Locale

internal enum class AgeRating(val label: String, val audience: Int, val guidance: Int) {
    ALL("ALL", R.string.viewer_age_all_audience, R.string.viewer_age_all_guidance),
    PG("PG", R.string.viewer_age_pg_audience, R.string.viewer_age_pg_guidance),
    AGE_12("12+", R.string.viewer_age_12_audience, R.string.viewer_age_12_guidance),
    AGE_14("14+", R.string.viewer_age_14_audience, R.string.viewer_age_14_guidance),
    AGE_16("16+", R.string.viewer_age_16_audience, R.string.viewer_age_16_guidance),
    AGE_18("18+", R.string.viewer_age_18_audience, R.string.viewer_age_18_guidance);

    fun descriptionText(descriptors: List<String>, fallback: String): String =
        descriptors.map { it.trim() }.filter { it.isNotEmpty() && !it.equals("null", true) }
            .distinctBy { it.lowercase(Locale.ROOT) }.joinToString(", ").ifBlank { fallback }

    companion object {
        private val separator = Regex("[\\s_\\p{Pd}]+")
        private val description = Regex("\\s+-\\s+|\\s*[(:]")

        fun normalized(certificate: String?): String? =
            from(certificate)?.label

        private val numericAge = Regex("""(?i)(\d{1,2})\s*(?:\+|A|or older)?""")
        private val ageInText = Regex("""(?i)\b(?:teens?|ages?|aged|FSK|PEGI|BBFC|mayores de|edad|U/A|UA)\s*(\d{1,2})(?!\d)(?:\+|\s+or\s+older|\b)""")

        private val explicitAge = Regex("""(?i)(?<![\d.])(\d{1,2})\s*(?:\+|años\b|years? and over\b|or older\b)""")

        fun from(certificate: String?): AgeRating? {
            val raw = certificate?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            if (raw == "+18" || raw.contains("🔞")) return AGE_18
            val code = raw.split(description, limit = 2).first().uppercase(Locale.ROOT).replace(separator, "")
            when (code) {
                "ALL", "G", "TVG", "TVY", "U", "TP", "ATP", "AL", "AA", "L" -> return ALL
                "PG", "TVPG", "TVY7", "TVY7FV" -> return PG
                "PG13", "B" -> return AGE_12
                "U/A13+", "UA13+" -> return AGE_12
                "TV14", "B15" -> return AGE_14
                "R", "R17", "R+", "R17+" -> return AGE_16
                "NSFW", "HENTAI", "SMUT", "EROTICA", "SOLOADULTOS", "TVMA", "NC17", "R18", "R18+", "RX", "AO", "X", "R18A" -> return AGE_18
            }
            val age = (numericAge.matchEntire(raw) ?: ageInText.find(raw) ?: explicitAge.find(raw))?.groupValues?.get(1)?.toIntOrNull() ?: return null
            return when (age) {
                in 0..6 -> ALL
                in 7..11 -> PG
                in 12..13 -> AGE_12
                in 14..15 -> AGE_14
                in 16..17 -> AGE_16
                else -> AGE_18
            }
        }
    }
}

/**
 * META-1 (owner list 13): the facts a title page shows — release date, length, IMDb rating with its vote count,
 * certificate, country, language, director, writers, production companies, network, cast and trailers — and only
 * the ones that exist.
 *
 * Sources, all free and keyless (ADR-013 keeps keys such as TMDB's out of the APK):
 *  - the extension's own answer (CloudStream `actors`, `trailers`, `duration`), always first;
 *  - Cinemeta (`v3-cinemeta.strem.io/meta/<movie|series>/<imdb>.json`, Stremio's official catalog): director,
 *    writers, cast, country, release date, runtime, IMDb rating, YouTube trailers;
 *  - Simkl (`api.simkl.com/<movies|tv>/<imdb>?extended=full`, the build's public client id): IMDb vote count,
 *    certificate, language, network;
 *  - Wikidata (SPARQL by IMDb id, P345): production companies (P272), original language (P364), country (P495).
 * They need the title's IMDb id, which most movie and series extensions give. Each source is optional: one that
 * fails or has nothing just leaves its fields out. The merged remote part is cached for 7 days per IMDb id.
 */
object TitleFacts {
    @Serializable data class Person(val name: String, val role: String? = null, val image: String? = null)
    @Serializable data class Trailer(val name: String, val url: String)
    /**
     * R28-47 (owner: "add production house details if they exist"): a production company, animation studio or
     * TV network, with its logo when TMDB has one. Hikari's idea (a Production row of studio and network plates
     * above the cast) re-made here; sources: TMDB through Yumeiro Cloud, AniList studios, Wikidata, Simkl.
     */
    @Serializable data class Studio(val name: String, val logo: String? = null, val network: Boolean = false, val main: Boolean = true)
    /** F8 (Group O): a score exactly as a provider gives it (out of [max]) with its vote count when it has one. */
    @Serializable data class Rating(val source: String, val value: Double, val max: Int = 10, val votes: Long? = null)

    @Serializable data class Facts(
        val released: String? = null,
        val runtimeMin: Int? = null,
        val rating: Double? = null,
        val votes: Long? = null,
        val certification: String? = null,
        val countries: List<String> = emptyList(),
        val languages: List<String> = emptyList(),
        val directors: List<String> = emptyList(),
        val writers: List<String> = emptyList(),
        val companies: List<String> = emptyList(),
        val network: String? = null,
        val cast: List<Person> = emptyList(),
        val trailers: List<Trailer> = emptyList(),
        /** F8: other providers' own scores (Simkl's community score, MyAnimeList for anime); IMDb stays in [rating]. */
        val ratings: List<Rating> = emptyList(),
        /** R28-47: companies with logos (TMDB, AniList); [companies] keeps the plain names (Wikidata). */
        val studios: List<Studio> = emptyList(),
        /** R28-47: TMDB id Cinemeta gives (`moviedb_id`), so companies can be read for titles the extension gave none for. */
        val tmdbId: Int? = null,
        val logoUrl: String? = null,
        val descriptors: List<String> = emptyList(),
        val aniListId: Int? = null,
        val malId: Int? = null,
        val kitsuId: Int? = null,
        val imdbId: String? = null,
        val aliases: List<String> = emptyList(),
        val synopsis: String? = null,
        val title: String? = null,
    ) {
        /** [this] first, [other] for anything [this] lacks. */
        fun or(other: Facts) = Facts(
            released?.takeIf { (it.take(4).toIntOrNull() ?: 0) in 1800..2200 } ?: other.released, runtimeMin?.takeIf { it > 0 } ?: other.runtimeMin,
            rating?.takeIf { it > 0 && it <= 10 } ?: other.rating, votes ?: other.votes,
            certification?.takeIf { AgeRating.from(it) != null } ?: other.certification,
            countries.ifEmpty { other.countries }, languages.ifEmpty { other.languages },
            directors.ifEmpty { other.directors }, writers.ifEmpty { other.writers }, companies.ifEmpty { other.companies },
            network ?: other.network, cast.ifEmpty { other.cast }, (trailers + other.trailers).filter { it.url.isNotBlank() }.distinctBy { it.url },
            (ratings + other.ratings).filter { it.value > 0 && it.value <= it.max }.sortedBy { providerOrder(it.source) }.distinctBy { it.source }.map { score ->
                if (score.votes != null) score else score.copy(votes = other.ratings.firstOrNull { it.source == score.source }?.votes)
            },
            mergeStudios(studios, other.studios), tmdbId ?: other.tmdbId,
            logoUrl?.takeIf { it.isNotBlank() } ?: other.logoUrl,
            descriptors.filter { it.isNotBlank() }.ifEmpty { other.descriptors },
            aniListId ?: other.aniListId, malId ?: other.malId, kitsuId ?: other.kitsuId,
            imdbId?.takeIf(IMDB::matches) ?: other.imdbId,
            (aliases + other.aliases).filter(String::isNotBlank).distinct(),
            synopsis?.takeIf { it.isNotBlank() && it.length >= other.synopsis.orEmpty().length } ?: other.synopsis,
            title?.takeIf(String::isNotBlank) ?: other.title,
        )
        val isEmpty get() = this == Facts()
    }

    private val json = Json { ignoreUnknownKeys = true }
    internal fun providerOrder(source: String) = when (source) {
        "IMDb" -> 0
        "TMDB" -> 1
        "AniList" -> 2
        "MyAnimeList", "MAL", "Jikan" -> 3
        "Kitsu" -> 4
        else -> 5
    }
    internal fun clearRecentFacts() {
        synchronized(recentFacts) { recentFacts.clear() }
        synchronized(missed) { missed.clear() }
    }
    private const val CACHE_NS = "facts_v4"
    private const val CACHE_MS = 7L * 24 * 60 * 60 * 1000
    private val UA = "Yumeiro/" + BuildConfig.VERSION_NAME + " (https://yumeiro.click; title facts)"

    /** Same studio from two sources ("Toho Co., Ltd." / "TOHO") is one plate; the first keeps its place, logos fill in. */
    fun mergeStudios(a: List<Studio>, b: List<Studio>): List<Studio> {
        val out = LinkedHashMap<String, Studio>()
        for (s in a + b) {
            val k = (if (s.network) "n|" else "c|") + (studioKey(s.name).takeIf { it.isNotEmpty() } ?: continue)
            val have = out[k]
            out[k] = if (have == null) s else have.copy(logo = have.logo ?: s.logo, main = have.main || s.main)
        }
        return out.values.toList()
    }

    /** Lower case, accents and company suffixes (Co., Ltd., Inc., Studio(s), Pictures …) removed. */
    internal fun studioKey(name: String): String {
        var n = norm(name)
        for (w in SUFFIXES) n = n.removeSuffix(" $w")
        return n.trim()
    }
    private val SUFFIXES = listOf("ltd", "co ltd", "inc", "llc", "corp", "corporation", "co", "company", "gmbh", "sa", "pvt ltd", "private limited", "limited", "plc")

    /**
     * Everything the Production row shows: [Facts.studios] first (they have logos), then Wikidata's names, then the
     * network. Main studios before others.
     */
    fun production(f: Facts): List<Studio> = mergeStudios(
        f.studios.sortedBy { if (it.main) 0 else 1 },
        f.companies.map { Studio(it) } + listOfNotNull(f.network?.let { Studio(it, network = true) }),
    ).take(24)

    /** What the extension itself gave. */
    private fun localHints(d: OnlineDetail) = MangaFacts.local(d.tags + listOfNotNull(d.contentRating), d.plot.orEmpty(), "", d.name)

    fun fromDetail(d: OnlineDetail) = fromDetail(d, localHints(d))

    private fun fromDetail(d: OnlineDetail, hints: MangaFacts.Info) = Facts(
        runtimeMin = d.durationMin,
        certification = AgeRating.normalized(d.contentRating) ?: hints.age,
        descriptors = d.playbackDescriptors.ifEmpty { hints.warnings },
        cast = d.cast.map { Person(it.name, listOfNotNull(it.role, it.voiceActor?.let { v -> tr(R.string.dt_voice, "Voice: %1\$s", v) }).joinToString(" · ").ifBlank { null }, it.image ?: it.voiceImage) },
        trailers = d.trailers.filter(String::isNotBlank).mapIndexed { i, u -> Trailer(if (d.trailers.size == 1) "Trailer" else "Trailer ${i + 1}", u) },
    )

    /** Extension facts plus, with an IMDb id, the free sources above; companies from TMDB / AniList. Never throws; off the main thread. */
    // The refresh flag follows only this load and its child tracker requests across IO threads.
    private val refreshing = ThreadLocal<Boolean>()
    private val cacheStatus = ThreadLocal<((String) -> Unit)?>()
    private val lifetime = ThreadLocal<Long>()

    internal fun readFact(namespace: String, key: String, age: Long): String? {
        val bypass = refreshing.get() == true
        val value = if (bypass) null else dev.asfakul.yumeiro.cache.DataCache.read(namespace, key, lifetime.get() ?: age)
        cacheStatus.get()?.invoke(when {
            bypass -> "invalidada"
            value == null -> "miss"
            value.isBlank() -> "hit negativo"
            else -> "hit válido"
        })
        return value
    }

    private val recentFacts = object : LinkedHashMap<Pair<String, String>, Facts>(96, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Pair<String, String>, Facts>?) = size > 96
    }

    // Provider and opaque title URL are the identity shared by the detail, cards and all episodes.
    private fun titleKey(d: OnlineDetail) = d.api + "|" + d.url
    private val writes = Array(32) { Mutex() }
    private val lookups = Array(32) { Mutex() }
    private val missed = object : LinkedHashMap<String, Long>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?) = size > 96
    }

    internal fun invalidateTitle(api: String, url: String, remove: (String, String) -> Unit) {
        val key = api to url
        val diskKey = "$api|$url"
        synchronized(recentFacts) { recentFacts.remove(key) }
        synchronized(missed) { missed.remove(diskKey) }
        synchronized(this) { cardAges.value = cardAges.value - key }
        for (ns in listOf("title_snapshot", "age", "advisory")) remove(ns, diskKey)
    }

    internal fun beginManualRefresh(key: String) {
        synchronized(missed) { missed.remove(key) }
    }

    internal fun mergeResponse(previous: Facts, response: Facts?): Facts =
        response?.or(previous) ?: previous

    internal fun rememberMiss(key: String) = synchronized(missed) { missed[key] = System.nanoTime() }
    internal fun recentMiss(key: String): Boolean = synchronized(missed) {
        missed[key]?.let { System.nanoTime() - it in 0L..60_000_000_000L } == true
    }

    private fun snapshot(d: OnlineDetail, maxAge: Long = CACHE_MS): Facts? =
        dev.asfakul.yumeiro.cache.DataCache.read("title_snapshot", titleKey(d), maxAge)
            ?.let { runCatching { json.decodeFromString(Facts.serializer(), it) }.getOrNull() }

    internal fun reusable(facts: Facts, extensionRating: String?) =
        (AgeRating.from(facts.certification) ?: AgeRating.from(extensionRating)) != null &&
            !facts.copy(certification = null, released = null, descriptors = emptyList()).isEmpty

    internal suspend fun freshSnapshot(d: OnlineDetail, days: Int = 7): Facts? = withContext(Dispatchers.IO) {
        val cache = dev.asfakul.yumeiro.cache.DataCache
        val eligible = snapshot(d, Long.MAX_VALUE)?.takeIf {
            MetadataPolicy.fresh(cache.ageOf("metadata_success", titleKey(d)), days, false)
        }
        eligible?.let { snapshot ->
            val merged = mergeDetail(d, snapshot)
            synchronized(recentFacts) { recentFacts[d.api to d.url] = merged }
            merged.certification?.let { age ->
                publishAge(d.api, d.url, age)
                if (age != snapshot.certification || merged.descriptors != snapshot.descriptors) {
                    val cache = dev.asfakul.yumeiro.cache.DataCache
                    cache.write("title_snapshot", titleKey(d), json.encodeToString(Facts.serializer(), merged))
                    cache.write("age", titleKey(d), age)
                    cache.write("advisory", titleKey(d), (listOf(age) + merged.descriptors).joinToString("\n"))
                }
            }
            merged
        }
    }

    private fun mergeDetail(d: OnlineDetail, cached: Facts, own: Facts = fromDetail(d)): Facts =
        own.or(cached).copy(certification = AgeRating.normalized(d.contentRating)
            ?: AgeRating.normalized(cached.certification) ?: own.certification)

    internal fun peek(d: OnlineDetail): Facts =
        mergeDetail(d, synchronized(recentFacts) { recentFacts[d.api to d.url] } ?: Facts())

    suspend fun load(
        context: Context, d: OnlineDetail, force: Boolean = false,
        onPartial: suspend (Facts) -> Unit = {},
    ): Facts = refresh(context, d, force, {}, onPartial)

    internal suspend fun refresh(
        context: Context, d: OnlineDetail, force: Boolean,
        event: (MetadataEvent) -> Unit, onPartial: suspend (Facts) -> Unit,
    ): Facts = MetadataPolicy.serialized(titleKey(d)) {
        val token = System.nanoTime()
        fun log(message: String) = dev.asfakul.yumeiro.storage.AppLog.extension(context, "metadata", "$token $message")
        fun report(e: MetadataEvent) {
            event(e)
            if (e.status != "…") log(e.toString())
        }
        log("${d.name} · ${d.api} · ${d.altTitles.take(3)} · " + if (force) "manual ↻" else "auto")
        val days = MetadataPolicy.days(context)
        if (!force) {
            val cached = freshSnapshot(d, days)
            if (cached != null || days == 0) {
                report(MetadataEvent("Caché", if (cached != null) "OK" else "VACÍO", 0, "intervalo $days"))
                return@serialized (cached ?: peek(d)).also { onPartial(it) }
            }
        }
        val observer: (String) -> Unit = { report(MetadataEvent(it.substringBefore(" ·"), it.substringAfter(" · "), 0)) }
        withContext(Dispatchers.IO + lifetime.asContextElement(days * 86400000L) + refreshing.asContextElement(force) + MetadataPolicy.trace.asContextElement(observer)) {
            val successful = java.util.concurrent.atomic.AtomicBoolean()
            suspend fun <T> source(name: String, block: suspend () -> T?): T? {
                val start = System.nanoTime()
                report(MetadataEvent(name, "…", 0))
                var cacheState = if (force) "invalidada" else "miss"
                val note: (String) -> Unit = { cacheState = it }
                var status = "VACÍO"
                return try {
                    val answer = kotlinx.coroutines.withTimeoutOrNull(15000L) {
                        withContext(cacheStatus.asContextElement(note)) { Result.success(block()) }
                    }
                    val value = answer?.getOrNull()
                    status = when {
                        answer == null -> "TIMEOUT"
                        value == null -> "VACÍO"
                        else -> "OK"
                    }
                    if (value != null && !name.startsWith("ID")) successful.set(true)
                    value
                } catch (cancel: kotlinx.coroutines.CancellationException) {
                    throw cancel
                } catch (failure: Exception) {
                    status = "EXCEPTION ${failure.javaClass.simpleName}"
                    null
                } finally {
                    report(MetadataEvent(name, status, (System.nanoTime() - start) / 1000000, cacheState))
                }
            }
            val own = fromDetail(d)
            val key = d.api to d.url
            val cache = dev.asfakul.yumeiro.cache.DataCache
            val diskKey = titleKey(d)
        if (force) beginManualRefresh(diskKey)
        val saved = snapshot(d, Long.MAX_VALUE)
        log("snapshot " + when { force -> "invalidada · respaldo=${saved != null}"; saved != null -> "hit válido"; else -> "miss" })
        if (saved != null) report(MetadataEvent("Caché", "OK", 0, "Se preservan datos previos"))
            val memory = synchronized(recentFacts) { recentFacts[key] } ?: Facts()
            var current = mergeDetail(d, memory.or(saved ?: Facts()), own).or(Facts(released = d.year?.toString()))
            var written = saved
            suspend fun publish(part: Facts) = writes[diskKey.hashCode() and 31].withLock {
            kotlinx.coroutines.currentCoroutineContext().let { if (it[kotlinx.coroutines.Job]?.isActive == false) throw kotlinx.coroutines.CancellationException() }
            val merged = mergeResponse(current, part).or(synchronized(recentFacts) { recentFacts[key] } ?: own)
                current = merged.copy(certification = AgeRating.normalized(merged.certification))
                val snapshotFacts = current.copy(ratings = current.ratings.filterNot { it.source == TrackerRatings.REFRACT_OWN })
                synchronized(recentFacts) { recentFacts[key] = snapshotFacts }
                if (!snapshotFacts.isEmpty && snapshotFacts != written) {
                    cache.write("title_snapshot", diskKey, json.encodeToString(Facts.serializer(), snapshotFacts))
                    snapshotFacts.certification?.let { age ->
                        if (age != written?.certification || snapshotFacts.descriptors != written?.descriptors) {
                            cache.write("advisory", diskKey, (listOf(age) + snapshotFacts.descriptors).joinToString("\n"))
                            cache.write("age", diskKey, age)
                        }
                    }
                    written = snapshotFacts
                }
                current.certification?.let { publishAge(d.api, d.url, it) }
                onPartial(current)
            }
        publish(current.copy(title = d.name, synopsis = d.plot, aliases = d.altTitles.toList()).or(current))
            val client = NetworkClient.get(context)
            coroutineScope {
            val anime = async {
                val ids = source("IDs anime") { TrackerRatings.animeIds(d).takeIf { it.first != null || it.second != null } }
                val al = ids?.first ?: saved?.aniListId ?: d.aniListId
                val metadata = source("AniList") { TrackerRatings.animeMetadata(al) }
                val mal = ids?.second ?: metadata?.optInt("idMal")?.takeIf { it > 0 } ?: saved?.malId ?: d.malId
                val score = metadata?.optInt("averageScore")?.takeIf { it in 1..100 }
                publish(Facts(aniListId = al, malId = mal, ratings = listOfNotNull(score?.let { Rating("AniList", it / 10.0) })))
                Triple(al, mal, metadata)
            }
            val kitsu = async {
                val malId = anime.await().second ?: return@async null
                source("Kitsu") { TrackerRatings.kitsuItem(malId) }?.also { item ->
                    val pct = item.optJSONObject("attributes")?.optDouble("averageRating")
                    val rating = pct?.takeIf { it > 0 && it <= 100 }?.let { Rating("Kitsu", Math.round(it) / 10.0) }
                    publish(Facts(kitsuId = item.optInt("id").takeIf { it > 0 }, ratings = listOfNotNull(rating)))
                }
            }
            val jikan = async {
                val malId = anime.await().second ?: return@async null
                source("MAL") { TrackerRatings.malItem(malId) }?.also { row ->
                    row.optDouble("score").takeIf { it > 0 && it <= 10 }?.let {
                        publish(Facts(ratings = listOf(Rating("MyAnimeList", it))))
                    }
                }
            }
                val ref = dev.asfakul.yumeiro.sources.hub.YumeiroCatalog.refOf(d.url)
                val tv = ref?.let { it.kind == "tv" } ?: (d.kind != OnlineKind.MOVIE)
                val fallback = async {
                    if (d.kind in listOf(OnlineKind.ANIME, OnlineKind.SERIES, OnlineKind.MOVIE))
                    d.tmdbId ?: ref?.id?.toString()?.toIntOrNull() ?: saved?.tmdbId ?: searchHub(d) else null
                }
            val resolved = async { saved?.imdbId ?: source("ID IMDb") { resolveImdb(client, d) } }
                val earlyCinemeta = async {
                    val imdb = resolved.await() ?: return@async
                val facts = source("IMDb") { cachedFacts(imdb) ?: cinemetaFacts(client, imdb, d.kind == OnlineKind.MOVIE) }
                    if (facts != null) publish(facts.copy(certification = null, imdbId = imdb))
                }
            val initialHubId = fallback.await()
            val initialHub = source("TMDB") { initialHubId?.let { hubTitle(it, tv) } }
                val early = initialHub?.let(::root)
                val hubFacts = Facts(
                tmdbId = initialHubId,
                    logoUrl = early?.s("logo")?.takeIf { it.startsWith("https://") },
                    runtimeMin = early?.s("runtime")?.toIntOrNull(),
                    released = early?.s("date"),
                    certification = early?.let(::tmdbCertificate),
                    ratings = listOfNotNull(initialHub?.let(TrackerRatings::parseHub)),
                )
                publish(own.or(hubFacts).copy(certification = d.contentRating ?: hubFacts.certification))
            val (al, mal, metadata) = anime.await()
                val names = MangaFacts.searchNames(d.name, d.plot.orEmpty(), d.url)
                val catalogAliases = metadata?.let(TrackerRatings::animeNames).orEmpty()
                val animeFacts = Facts(aniListId = al, malId = mal,
                    ratings = listOfNotNull(metadata?.optInt("averageScore")?.takeIf { it in 1..100 }?.let {
                        Rating("AniList", it / 10.0)
                    }),
                    runtimeMin = metadata?.optInt("duration")?.takeIf { it > 0 },
                    released = metadata?.optJSONObject("startDate")?.optInt("year")?.takeIf { it > 0 }?.toString())
                publish(own.or(animeFacts).copy(certification = null, tmdbId = initialHubId))
                val trackerFallback = async {
                    val item = kitsu.await()
                    val pct = item?.optJSONObject("attributes")?.optDouble("averageRating")
                    val score = pct?.takeIf { it > 0 && it <= 100 }?.let { Rating("Kitsu", Math.round(it) / 10.0) }
                    val genres = metadata?.optJSONArray("genres")?.let { rows ->
                        List(rows.length()) { rows.optString(it) }
                    }.orEmpty()
                    val local = MangaFacts.local(d.tags + genres, d.plot.orEmpty(), "").age
                    val certificate = AgeRating.normalized(d.contentRating) ?: AgeRating.normalized(hubFacts.certification)
                        ?: TrackerRatings.kitsuAge(item) ?: AgeRating.normalized(jikan.await()?.optString("rating")) ?: saved?.certification ?: local
                    val earlyTrailer = if (own.trailers.isEmpty()) TrackerRatings.trailer(
                        TrackerRatings.ids(d, null, null, tv), metadata, item, null
                    ) else null
                    val part = Facts(kitsuId = item?.optInt("id")?.takeIf { it > 0 }, trailers = listOfNotNull(earlyTrailer),
                        certification = certificate, ratings = listOfNotNull(score))
                    publish(part)
                    part
                }
            val aliases = (catalogAliases.map(::cleanTitle) + d.altTitles + saved?.aliases.orEmpty() + names.drop(1)).distinct()
                .filterNot { matchesTitle(it, cleanTitle(d.name)) }.take(5)
                val hubId = initialHubId ?: if (d.kind in listOf(OnlineKind.ANIME, OnlineKind.SERIES, OnlineKind.MOVIE))
                    source("TMDB") { aliases.firstNotNullOfOrNull { searchHub(d.copy(name = it)) } } else null
                val hub = initialHub ?: hubId?.let { hubTitle(it, tv) }
                val data = hub?.let(::root)
                val id = resolved.await() ?: data?.s("imdb")?.takeIf(IMDB::matches)
                ?: source("IMDb") {
                    aliases.firstNotNullOfOrNull { resolveImdb(client, d.copy(name = it)) }
                        ?: (listOf(d.name) + aliases).firstNotNullOfOrNull { TrackerRatings.searchImdb(d.copy(name = it)) }
                }
                val remote = async { remoteFacts(client, d, id) }
                val studios = async {
                    if (al != null || mal != null) runCatching { aniListStudios(al, mal) }.getOrNull().orEmpty()
                    else emptyList()
                }
                val primaryCertificate = async {
                    acceptedCertificate("Extensión", d.contentRating)
                        ?: acceptedCertificate("TMDB", data?.let(::tmdbCertificate))
                        ?: acceptedCertificate("Kitsu", TrackerRatings.kitsuAge(kitsu.await()))
                        ?: acceptedCertificate("Jikan", jikan.await()?.optString("rating"))
                }
                val earlyAge = async {
                    primaryCertificate.await()?.let { publish(Facts(certification = it)) }
                }
                val base = own.copy(certification = AgeRating.normalized(d.contentRating)).or(remote.await()).or(animeFacts).or(trackerFallback.await().copy(certification = null))
                publish(base.copy(certification = hubFacts.certification ?: d.contentRating).or(hubFacts).or(peek(d)))
                val tmdb = hubId ?: base.tmdbId
                val ids = TrackerRatings.ids(d, id, tmdb, tv).copy(aniList = al, mal = mal, anime = al != null || mal != null || d.kind == OnlineKind.ANIME)
                val more = async {
                    TrackerRatings.load(ids, peek(d).ratings.map { it.source }.toSet() + if (tmdb == null) setOf("TMDB") else emptySet<String>()) { rating ->
                        publish(Facts(ratings = listOf(rating)))
                    }
                }
                val tmdbBody = hub ?: tmdb?.let { hubTitle(it, tv) }
                val tmdbRating = tmdbBody?.let(TrackerRatings::parseHub)
            if (tmdbRating != null) publish(Facts(tmdbId = tmdb, ratings = listOf(tmdbRating)))
                val remoteHub = if (hub == null) tmdbBody?.let(::root) else null
                val resolvedCertificate = AgeRating.normalized(d.contentRating)
                    ?: acceptedCertificate("TMDB (ID externo)", remoteHub?.let(::tmdbCertificate))
                    ?: primaryCertificate.await()
                    ?: acceptedCertificate("Cinemeta", id?.let { cinemetaFacts(client, it, !tv)?.certification })
                    ?: acceptedCertificate("Trakt", TrackerRatings.traktCertificate(ids))
                    ?: acceptedCertificate("Simkl", base.certification)
                earlyAge.await()
                val certificate = DetailFacts.certificate(resolvedCertificate, peek(d).certification ?: own.certification)
                val descriptors = base.descriptors.ifEmpty { (data ?: remoteHub)?.let(::descriptors).orEmpty() }
                publish(Facts(certification = certificate, descriptors = descriptors))
                val extra = if (base.trailers.isEmpty()) TrackerRatings.trailer(ids, metadata, kitsu.await(), jikan.await()) else null
                val finalPart = base.copy(
                    trailers = base.trailers.ifEmpty { listOfNotNull(extra) },
                    tmdbId = tmdb,
                imdbId = id, aliases = aliases,
                    kitsuId = kitsu.await()?.optInt("id")?.takeIf { it > 0 },
                    released = base.released ?: (data ?: remoteHub)?.s("date"),
                    runtimeMin = base.runtimeMin ?: (data ?: remoteHub)?.s("runtime")?.toIntOrNull(),
                    logoUrl = (data ?: remoteHub)?.s("logo")?.takeIf { it.startsWith("https://") } ?: base.logoUrl,
                    certification = certificate ?: base.certification,
                    descriptors = descriptors,
                    studios = mergeStudios(hub?.let(::parseHubStudios).orEmpty() + studios.await(), base.studios),
                    ratings = (base.ratings + listOfNotNull(tmdbRating) + more.await()).distinctBy { it.source },
                )
                earlyCinemeta.await()
                publish(finalPart)
                val result = current
            if (successful.get()) cache.write("metadata_success", diskKey, "ok")
            report(MetadataEvent("Merge", "OK", (System.nanoTime() - token) / 1000000,
                "IMDb=$id TMDB=$tmdb AniList=$al MAL=$mal Kitsu=${result.kitsuId} · PG=${result.certification}"))
            log("merge IMDb=$id TMDB=$tmdb AniList=$al MAL=$mal Kitsu=${result.kitsuId} scores=${ratingChips(d.score, d.api, result)} edad=${result.certification} respaldo=${saved != null}")
                runCatching {
                    if (dev.asfakul.yumeiro.storage.StorageRoot.rootUri(context) == null) return@runCatching
                    // Keep private tracker scores, signed URLs and extension headers out of exported summaries.
                    val scores = ratingChips(d.score, d.api, result).filterNot { it.source == TrackerRatings.REFRACT_OWN }
            val summary = org.json.JSONObject().put("title", d.name).put("synopsis", result.synopsis)
                .put("aliases", org.json.JSONArray(result.aliases)).put("imdb", id).put("tmdb", tmdb)
                .put("anilist", al).put("mal", mal).put("kitsu", result.kitsuId)
                .put("released", result.released).put("runtime", result.runtimeMin)
                .put("logo", result.logoUrl?.takeUnless { '?' in it })
                .put("trailers", org.json.JSONArray(result.trailers.map { it.url }.filter { youTubeId(it) != null }))
                        .put("genres", org.json.JSONArray(d.tags)).put("age", AgeRating.normalized(result.certification))
                        .put("ratings", org.json.JSONArray().apply {
                            scores.forEach { score ->
                                put(org.json.JSONObject().put("source", score.source).put("value", score.value)
                                    .put("max", score.max).put("votes", score.votes))
                            }
                        })
                    val mirrored = dev.asfakul.yumeiro.storage.StorageRoot.mirrorTitle(context, "metadata", "video|" + d.api + "|" + d.url,
                        "application/json", summary.toString().toByteArray())
            report(MetadataEvent("SAF", if (mirrored) "OK" else "ERROR", 0, if (mirrored) "guardado" else "caché interna"))
                }.onFailure { android.util.Log.w("TitleFacts", "metadata", it) }
                result
            }
        }
    }

    internal suspend fun readingScore(title: String, novel: Boolean, force: Boolean, days: Int = 7): String? =
        withContext(Dispatchers.IO) {
            val name = if (novel) cleanTitle(title) else MangaFacts.clean(title)
            val key = "$novel|" + if (novel) norm(name) else MangaFacts.canonical(name)
            val cache = dev.asfakul.yumeiro.cache.DataCache
        if (!force) {
            cache.read("reading_facts", key, if (days == 0) Long.MAX_VALUE else days * 86400000L)?.let { return@withContext it }
            if (days == 0) return@withContext null
        }
            fun matches(candidate: String) = if (novel) matchesTitle(candidate, name) else MangaFacts.equivalent(candidate, name)
            val rows = runCatching {
                aniList(
                    "query(\$q:String){Page(perPage:10){media(search:\$q,type:MANGA){format averageScore synonyms title{english romaji native}}}}",
                    org.json.JSONObject().put("q", name),
                )?.optJSONObject("Page")?.optJSONArray("media")
            }.getOrNull() ?: return@withContext null
            val hit = List(rows.length()) { rows.optJSONObject(it) }.filterNotNull().singleOrNull { row ->
                val titles = row.optJSONObject("title") ?: return@singleOrNull false
                (row.optString("format") == "NOVEL") == novel &&
                    (listOf("english", "romaji", "native").any { matches(titles.optString(it)) } ||
                    row.optJSONArray("synonyms")?.let { synonyms ->
                        (0 until synonyms.length()).any { matches(synonyms.optString(it)) }
                    } == true)
            }
            hit?.optInt("averageScore")?.takeIf { it in 1..100 }?.let {
                ("AniList " + it / 10.0 + "/10").also { score -> cache.write("reading_facts", key, score) }
            }
        }

    private val cardAges = kotlinx.coroutines.flow.MutableStateFlow<Map<Pair<String, String>, String>>(emptyMap())

    @Synchronized
    internal fun publishAge(api: String, url: String, age: String) {
        val key = api to url
        val current = cardAges.value
        if (current[key] == age) return
        cardAges.value = (if (current.size >= 512 && key !in current) current - current.keys.first() else current) + (key to age)
    }

    internal fun observeAge(api: String, url: String) = kotlinx.coroutines.flow.flow {
        val cached = withContext(Dispatchers.IO) { readFact("age", api + "|" + url, CACHE_MS) }
        cardAges.map { it[api to url] ?: cached }.distinctUntilChanged().collect { emit(it) }
    }

    internal data class Advisory(val rating: AgeRating?, val descriptors: List<String> = emptyList())

    internal fun memoryAdvisory(detail: OnlineDetail): Advisory {
        val cached = synchronized(recentFacts) { recentFacts[detail.api to detail.url] }
        return Advisory(AgeRating.from(AgeRating.normalized(detail.contentRating))
            ?: AgeRating.from(cached?.certification) ?: AgeRating.from(cardAges.value[detail.api to detail.url]),
            detail.playbackDescriptors.ifEmpty { cached?.descriptors.orEmpty() })
    }

    internal suspend fun loadAdvisory(context: Context, detail: OnlineDetail): Advisory = withContext(Dispatchers.IO) {
        val key = titleKey(detail)
        val memory = memoryAdvisory(detail)
        if (memory.rating != null && memory.descriptors.isNotEmpty() &&
            synchronized(recentFacts) { recentFacts[detail.api to detail.url]?.certification != null }
        ) return@withContext memory
        val disk = snapshot(detail, Long.MAX_VALUE)
        val parts = readFact("advisory", key, CACHE_MS)?.lines().orEmpty()
        val age = memory.rating ?: AgeRating.from(disk?.certification) ?: AgeRating.from(parts.firstOrNull())
            ?: AgeRating.from(readFact("age", key, CACHE_MS))
        val warnings = memory.descriptors.ifEmpty { disk?.descriptors.orEmpty() }.ifEmpty { parts.drop(1).filter(String::isNotBlank) }
        if (age != null) {
            val rating = AgeRating.normalized(age.label) ?: age.label
            synchronized(recentFacts) {
                val id = detail.api to detail.url
                recentFacts[id] = Facts(certification = rating, descriptors = warnings)
                    .or(recentFacts[id] ?: disk ?: Facts())
            }
            if (AgeRating.from(parts.firstOrNull()) != age || parts.drop(1) != warnings) {
                dev.asfakul.yumeiro.cache.DataCache.write("age", key, rating)
                dev.asfakul.yumeiro.cache.DataCache.write("advisory", key, (listOf(rating) + warnings).joinToString("\n"))
            }
            publishAge(detail.api, detail.url, rating)
            return@withContext Advisory(AgeRating.from(rating), warnings)
        }
        lookups[key.hashCode() and 31].withLock {
            memoryAdvisory(detail).takeIf { it.rating != null } ?: run {
                // Two consumers (episode sheet and overlay) may request the same missing PG.
                if (recentMiss(key)) {
                    return@withLock Advisory(null, warnings)
                }
                val facts = load(context, detail)
                val resolved = AgeRating.from(facts.certification)
                if (resolved == null) rememberMiss(key)
                Advisory(resolved, facts.descriptors.ifEmpty { warnings })
            }
        }
    }

    internal suspend fun loadAgeRating(context: Context, detail: OnlineDetail): AgeRating? =
        loadAdvisory(context, detail).rating

    private fun resolveImdb(client: OkHttpClient, detail: OnlineDetail): String? {
        detail.imdbId?.takeIf { IMDB.matches(it) }?.let { return it }
        if (detail.kind != OnlineKind.MOVIE && detail.kind != OnlineKind.SERIES && detail.kind != OnlineKind.ANIME) return null
        return runCatching { findImdb(client, cleanTitle(detail.name), detail.year, detail.kind == OnlineKind.MOVIE) }.getOrNull()
    }

    private fun cachedFacts(imdb: String): Facts? =
        readFact(CACHE_NS, imdb, CACHE_MS)
            ?.let { runCatching { json.decodeFromString(Facts.serializer(), it) }.getOrNull() }
            ?.takeIf { reusable(it, null) }

    private suspend fun remoteFacts(client: OkHttpClient, detail: OnlineDetail, imdb: String?): Facts {
        if (imdb == null) return Facts()
        val remote = cachedFacts(imdb) ?: fetch(client, imdb, detail.kind == OnlineKind.MOVIE).also { facts ->
            if (!facts.isEmpty) {
                val cache = dev.asfakul.yumeiro.cache.DataCache
                val previous = cache.read(CACHE_NS, imdb, Long.MAX_VALUE)?.let {
                    runCatching { json.decodeFromString(Facts.serializer(), it) }.getOrNull()
                }
                cache.write(CACHE_NS, imdb, json.encodeToString(Facts.serializer(), facts.or(previous ?: Facts())))
            }
        }
        return remote
    }

    // region R28-47 companies

    private const val STUDIO_NS = "facts_studios"

    /** Yumeiro Cloud hub GET of a path such as `/title?type=tv&id=1`, or null. Tests replace it. */
    @Volatile internal var hubGet: suspend (String) -> String? = { path ->
        val host = BuildConfig.CLOUD_HOST
        if (host.isBlank()) null
        else dev.asfakul.yumeiro.sources.classics.YumeiroClassicsProvider.httpGet("https://$host/v1/hub$path", timeoutSec = 8)
    }

    /** AniList GraphQL (query, variables) → `data`, or null. Tests replace it. */
    @Volatile internal var aniList: suspend (String, org.json.JSONObject) -> org.json.JSONObject? = { q, v ->
        withContext(Dispatchers.IO) { dev.asfakul.yumeiro.online.anime.AniList.graphqlOrThrow(NetworkClient.get(), q, v, null) }
    }

    /** TMDB production companies and networks (with logos) from the hub's title answer, cached 7 days. */
    internal suspend fun hubStudios(tmdb: Int, tv: Boolean): List<Studio> = hubTitle(tmdb, tv)?.let(::parseHubStudios).orEmpty()

    /**
     * The hub's `/title` answer (companies, TMDB score), cached 7 days; one request serves the companies and
     * 22-Dec item 5's TMDB rating chip ([TrackerRatings]).
     */
    internal suspend fun hubTitle(tmdb: Int, tv: Boolean): String? {
        val key = "tm-age-v2-${if (tv) "t" else "m"}$tmdb"
        return readFact(STUDIO_NS, key, CACHE_MS)?.takeIf { body -> root(body)?.let(::tmdbCertificate)?.let { AgeRating.from(it) } != null }
            ?: hubGet("/title?type=${if (tv) "tv" else "movie"}&id=$tmdb")?.also { body ->
                if (root(body)?.let { "companies" in it || "rating" in it } == true) dev.asfakul.yumeiro.cache.DataCache.write(STUDIO_NS, key, body)
            }
    }

    /** `{"companies":[{"name":"A24","logo":"https://…","net":true}]}` → studios (pure). */
    fun parseHubStudios(text: String): List<Studio> {
        val a = root(text)?.get("companies") as? JsonArray ?: return emptyList()
        return a.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val n = o.s("name") ?: return@mapNotNull null
            Studio(n, o.s("logo")?.takeIf { it.startsWith("https://") }, network = o.s("net") == "true")
        }.let { mergeStudios(it, emptyList()) }.take(24)
    }

    private const val AL_STUDIOS = "query(\$id:Int,\$mal:Int){Media(id:\$id,idMal:\$mal,type:ANIME){studios{edges{isMain node{name isAnimationStudio}}}}}"

    /** AniList studios of an anime: animation studios marked main first, then producers (cached 7 days). */
    internal suspend fun aniListStudios(aniListId: Int?, malId: Int?): List<Studio> {
        val key = aniListId?.let { "al$it" } ?: malId?.let { "mal$it" } ?: return emptyList()
        val text = readFact(STUDIO_NS, key, CACHE_MS) ?: run {
            val v = org.json.JSONObject().apply { if (aniListId != null) put("id", aniListId) else put("mal", malId) }
            aniList(AL_STUDIOS, v)?.toString()?.also { if (parseAniListStudios(it).isNotEmpty()) dev.asfakul.yumeiro.cache.DataCache.write(STUDIO_NS, key, it) }
        } ?: return emptyList()
        return parseAniListStudios(text)
    }

    /** AniList `data` → studios (pure). */
    fun parseAniListStudios(text: String): List<Studio> {
        val edges = ((((root(text)?.get("Media") as? JsonObject)?.get("studios") as? JsonObject)?.get("edges")) as? JsonArray) ?: return emptyList()
        return edges.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val node = o["node"] as? JsonObject ?: return@mapNotNull null
            val n = node.s("name") ?: return@mapNotNull null
            Studio(n, null, network = false, main = o.s("isMain") == "true" || node.s("isAnimationStudio") == "true")
        }.sortedBy { if (it.main) 0 else 1 }.let { mergeStudios(it, emptyList()) }.take(16)
    }

    // endregion

    private fun simklFacts(client: OkHttpClient, imdb: String, movie: Boolean): Facts? {
        val id = runCatching { dev.asfakul.yumeiro.tracking.Simkl.clientId() }.getOrNull().orEmpty()
        return if (id.isBlank()) null else get(
            client, "https://api.simkl.com/${if (movie) "movies" else "tv"}/$imdb".toHttpUrl().newBuilder()
                .addQueryParameter("extended", "full").addQueryParameter("client_id", id)
                .addQueryParameter("app-name", "yumeiro").addQueryParameter("app-version", BuildConfig.VERSION_NAME).build().toString(),
        )?.let(::parseSimkl)
    }

    private fun acceptedCertificate(provider: String, raw: String?): String? {
        val normalized = AgeRating.normalized(raw)
        android.util.Log.i("YuFacts", "$provider " + (normalized ?: "sin clasificación"))
        return normalized
    }

    private fun cinemetaFacts(client: OkHttpClient, imdb: String, movie: Boolean): Facts? {
        val key = "cinemeta|$imdb"
        readFact(CACHE_NS, key, CACHE_MS)?.let(::parseCinemeta)?.takeIf { reusable(it, null) }?.let { return it }
        val kind = if (movie) "movie" else "series"
        val body = get(client, "https://v3-cinemeta.strem.io/meta/$kind/$imdb.json") ?: return null
        return parseCinemeta(body)?.also { dev.asfakul.yumeiro.cache.DataCache.write(CACHE_NS, key, body) }
    }

    internal suspend fun fetch(client: OkHttpClient, imdb: String, movie: Boolean): Facts = coroutineScope {
        val cine = async { cinemetaFacts(client, imdb, movie) }
        val simkl = async { simklFacts(client, imdb, movie) }
        val wiki = async {
            get(client, "https://query.wikidata.org/sparql".toHttpUrl().newBuilder().addQueryParameter("query", wikidataQuery(imdb))
                .addQueryParameter("format", "json").build().toString())?.let(::parseWikidata)
        }
        // Cinemeta first (it carries the most), then Simkl for votes / certificate / language, Wikidata for companies.
        val c = cine.await() ?: Facts()
        val s = simkl.await() ?: Facts()
        val w = wiki.await() ?: Facts()
        // Simkl's IMDb rating comes with its vote count; use the pair together when Simkl has it.
        val rated = if (s.rating != null) c.copy(rating = s.rating, votes = s.votes ?: c.votes) else c
        rated.or(s).or(w)
    }

    private const val ID_NS = "facts_id"

    /** H-11: the IMDb id for [title] ([year]) from Cinemeta search; cached 7 days (also "none", as an empty id). */
    internal fun findImdb(client: OkHttpClient, title: String, year: Int?, movie: Boolean): String? {
        val key = "v2|${if (movie) "m" else "s"}|${norm(title)}|${year ?: 0}"
        readFact(ID_NS, key, CACHE_MS)?.takeIf(IMDB::matches)?.let { return it }
        val body = get(client, "https://v3-cinemeta.strem.io/catalog/${if (movie) "movie" else "series"}/top/search=${java.net.URLEncoder.encode(title.take(80), "UTF-8").replace("+", "%20")}.json")
            ?: return null // offline or failed: not cached, asked again next time
        val id = pickImdb(parseSearch(body), title, year)
        if (id != null) dev.asfakul.yumeiro.cache.DataCache.write(ID_NS, key, id)
        android.util.Log.i("YuFacts", "imdb lookup '${title.take(40)}' ${year ?: "?"} -> ${id ?: "none"}")
        return id
    }

    internal data class Hit(val id: String, val name: String, val year: Int?)

    internal fun parseSearch(body: String): List<Hit> = runCatching {
        val metas = (json.parseToJsonElement(body) as? kotlinx.serialization.json.JsonObject)?.get("metas") as? kotlinx.serialization.json.JsonArray ?: return emptyList()
        metas.mapNotNull { el ->
            val o = el as? kotlinx.serialization.json.JsonObject ?: return@mapNotNull null
            fun s(k: String) = (o[k] as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content
            val id = (s("imdb_id") ?: s("id"))?.takeIf { IMDB.matches(it) } ?: return@mapNotNull null
            Hit(id, s("name") ?: return@mapNotNull null, (s("releaseInfo") ?: s("year"))?.take(4)?.toIntOrNull())
        }
    }.getOrDefault(emptyList())

    /**
     * Pure: the hit with the same title (case, accents and punctuation ignored). With a [year], the hit's year must
     * be within one of it; without one, the title must match exactly one hit. Otherwise null (a wrong page is worse
     * than none).
     */
    internal fun pickImdb(hits: List<Hit>, title: String, year: Int?): String? {
        if (norm(title).isBlank()) return null
        val same = hits.filter { matchesTitle(it.name, title) }
        if (year != null) {
            val exact = same.filter { it.year == year }
            if (exact.isNotEmpty()) return exact.singleOrNull()?.id
            return same.singleOrNull { it.year != null && kotlin.math.abs(it.year - year) <= 1 }?.id
        }
        return same.singleOrNull()?.id
    }

    private val sourceLabels = Regex(
        """(?i)(?<![\p{L}\d])(?:[\[(]\s*)?(?:latino|castellano|sub(?:titulado|s)?(?:\s+español)?|dub(?:lado)?|multi[- ]?audio|full\s*hd|hd|fhd|4k|(?:720|1080|2160)p|(?:temporada|season)\s*\d+|\d+(?:st|nd|rd|th|ª)?\s*(?:season|temporada))(?![\p{L}\d])(?:\s*[\])])?"""
    )

    private val seasonSuffix = Regex("""(?i)(?:temporada|season|parte|part)\s*\d+\s*$""")
    private val editionLabel = Regex("""(?i)(?:\s|[\[(])(?:OVA|ONA|special)(?:[\])])?\s*$""")

    internal fun cleanTitle(title: String): String = seasonSuffix.replace(
        editionLabel.replace(sourceLabels.replace(MangaFacts.clean(title), " ").trim(), ""), ""
    )
        .replace(Regex("""\s+"""), " ").trim(' ', '-', '|', ':').ifBlank { title }

    internal fun matchesTitle(a: String, b: String): Boolean =
        norm(a).replace(" ", "").let { it.isNotBlank() && it == norm(b).replace(" ", "") }

    private suspend fun searchHub(d: OnlineDetail): Int? = runCatching {
        val name = cleanTitle(d.name)
        val kind = if (d.kind == OnlineKind.MOVIE) "movie" else "tv"
        val key = "hub|$kind|$name|" + d.year
        readFact(ID_NS, key, CACHE_MS)?.toIntOrNull()?.let { return it }
        val body = hubGet("/search?q=" + java.net.URLEncoder.encode(name, "UTF-8") + "&page=1") ?: return null
        val matches = (root(body)?.get("items") as? JsonArray).orEmpty().mapNotNull { item ->
            val hit = item as? JsonObject ?: return@mapNotNull null
            if (hit.s("type") != kind || !matchesTitle(hit.s("title").orEmpty(), name)) return@mapNotNull null
            if (d.year != null && hit.s("year")?.toIntOrNull() != d.year) return@mapNotNull null
            hit.s("id")?.substringAfter(':')?.toIntOrNull()
        }
        matches.distinct().singleOrNull()?.also { dev.asfakul.yumeiro.cache.DataCache.write(ID_NS, key, it.toString()) }
    }.getOrNull()

    internal fun norm(s: String): String {
        val n = java.text.Normalizer.normalize(s.lowercase(java.util.Locale.ROOT), java.text.Normalizer.Form.NFD)
        val b = StringBuilder(n.length)
        var space = false
        for (c in n) {
            when {
                Character.getType(c) == Character.NON_SPACING_MARK.toInt() -> {}
                c.isLetterOrDigit() -> { b.append(c); space = false }
                c == '&' -> { if (!space && b.isNotEmpty()) b.append(' '); b.append("and "); space = true }
                else -> if (!space && b.isNotEmpty()) { b.append(' '); space = true }
            }
        }
        return b.toString().trim()
    }

    private fun get(client: OkHttpClient, url: String): String? = runCatching {
        MetadataPolicy.request(client, Request.Builder().url(url).header("User-Agent", UA)
            .header("Accept", "application/json, application/sparql-results+json").build())
    }.getOrNull()

    private val IMDB = Regex("tt\\d{5,10}")

    internal fun wikidataQuery(imdb: String) = """
        SELECT (GROUP_CONCAT(DISTINCT ?coL; separator="|") AS ?companies) (GROUP_CONCAT(DISTINCT ?langL; separator="|") AS ?langs)
               (GROUP_CONCAT(DISTINCT ?ctL; separator="|") AS ?countries) WHERE {
          ?item wdt:P345 "$imdb".
          OPTIONAL { ?item wdt:P272 ?co. ?co rdfs:label ?coL FILTER(lang(?coL) = "en") }
          OPTIONAL { ?item wdt:P364 ?lang. ?lang rdfs:label ?langL FILTER(lang(?langL) = "en") }
          OPTIONAL { ?item wdt:P495 ?ct. ?ct rdfs:label ?ctL FILTER(lang(?ctL) = "en") }
        } GROUP BY ?item LIMIT 1
    """.trimIndent()

    // region parsing (pure; MetaFactsTest feeds real answers)

    private fun JsonObject.s(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() && it != "null" }
    private fun JsonObject.list(k: String): List<String> = when (val v = this[k]) {
        is JsonArray -> v.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotEmpty) }
        is JsonPrimitive -> v.contentOrNull?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
        else -> emptyList()
    }
    private fun root(text: String): JsonObject? = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull()

    internal fun tmdbCertificate(data: JsonObject): String? {
        data.s("certification")?.takeIf { AgeRating.from(it) != null }?.let { return it }
        for (field in listOf("content_ratings", "release_dates")) {
            val rows = (data[field] as? JsonObject)?.get("results") as? JsonArray ?: continue
            val regions = listOf("US", "ES", "MX", "GB")
            val ordered = rows.filterIsInstance<JsonObject>().sortedBy { row ->
                regions.indexOf(row.s("iso_3166_1").orEmpty()).takeIf { it >= 0 } ?: regions.size
            }
            for (row in ordered) {
                row.s("rating")?.takeIf { AgeRating.from(it) != null }?.let { return it }
                (row["release_dates"] as? JsonArray)?.filterIsInstance<JsonObject>()
                    ?.mapNotNull { it.s("certification") }?.firstOrNull { AgeRating.from(it) != null }?.let { return it }
            }
        }
        return null
    }

    private fun descriptors(data: JsonObject): List<String> =
        (data.list("contentDescriptors") + data.list("contentWarnings") + data.list("content_descriptors") + data.list("content_warnings"))
            .flatMap { it.split(',', ';', '\n') }.map { it.trim() }.filter { it.isNotEmpty() && it.length <= 80 }
            .distinctBy { it.lowercase(Locale.ROOT) }.take(8)

    fun parseCinemeta(text: String): Facts? {
        val m = (root(text)?.get("meta") as? JsonObject) ?: return null
        val trailers = (m["trailerStreams"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.s("ytId") }
            .ifEmpty { (m["trailers"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.s("source") } }
            .distinct().take(6)
        return Facts(
            released = m.s("released")?.take(10)?.takeIf { DATE.matches(it) },
            runtimeMin = m.s("runtime")?.let(::minutes),
            rating = m.s("imdbRating")?.toDoubleOrNull()?.takeIf { it > 0 },
            votes = (m.s("imdbVotes") ?: m.s("votes"))?.replace(",", "")?.toLongOrNull()?.takeIf { it > 0 },
            descriptors = descriptors(m),
            certification = m.s("certification") ?: m.s("mpaaRating") ?: m.s("rated"),
            logoUrl = m.s("logo")?.takeIf { it.startsWith("https://") },
            countries = m.list("country"),
            directors = m.list("director"),
            writers = m.list("writer"),
            cast = m.list("cast").take(60).map { Person(it) },
            trailers = trailers.mapIndexed { i, id -> Trailer(if (trailers.size == 1) "Trailer" else "Trailer ${i + 1}", "https://www.youtube.com/watch?v=$id") },
            tmdbId = m.s("moviedb_id")?.toIntOrNull()?.takeIf { it > 0 },
        )
    }

    fun parseSimkl(text: String): Facts? {
        val o = root(text) ?: return null
        if (o.s("title") == null) return null
        val imdb = ((o["ratings"] as? JsonObject)?.get("imdb") as? JsonObject)
        val trailers = (o["trailers"] as? JsonArray).orEmpty().mapNotNull { t -> (t as? JsonObject)?.let { it.s("youtube")?.let { id -> Trailer(it.s("name") ?: "Trailer", "https://www.youtube.com/watch?v=$id") } } }.take(6)
        return Facts(
            released = (o.s("released") ?: o.s("first_aired"))?.take(10)?.takeIf { DATE.matches(it) },
            runtimeMin = o.s("runtime")?.let(::minutes),
            rating = imdb?.s("rating")?.toDoubleOrNull()?.takeIf { it > 0 },
            votes = imdb?.s("votes")?.toLongOrNull()?.takeIf { it > 0 },
            certification = o.s("certification"),
            descriptors = descriptors(o),
            countries = o.list("country").map(::countryName),
            languages = (o.s("original_language") ?: o.s("language"))?.let { listOf(languageName(it)) }.orEmpty(),
            directors = o.list("director"),
            network = o.s("network"),
            trailers = trailers,
            ratings = otherRatings(o["ratings"] as? JsonObject),
        )
    }

    /** F8: Simkl's `ratings` object minus IMDb (kept in [Facts.rating]); only real, positive scores. */
    private fun otherRatings(r: JsonObject?): List<Rating> = r.orEmpty().mapNotNull { (key, v) ->
        if (key == "imdb") return@mapNotNull null
        val o = v as? JsonObject ?: return@mapNotNull null
        val value = o.s("rating")?.toDoubleOrNull()?.takeIf { it > 0 && it <= 10 } ?: return@mapNotNull null
        val name = when (key) { "simkl" -> "Simkl"; "mal" -> "MyAnimeList"; else -> return@mapNotNull null }
        Rating(name, value, 10, o.s("votes")?.toLongOrNull()?.takeIf { it > 0 })
    }

    /**
     * F8: every real score for the title page, each with who gives it: the source's own (TMDB for a Yumeiro catalog
     * title, else the extension by name), IMDb, then the others. Nothing invented, nothing rounded to look better.
     */
    fun ratingChips(ownScore: Double?, ownSource: String, facts: Facts): List<Rating> {
        val out = ArrayList<Rating>()
        ownScore?.takeIf { it in 0.0..10.0 }?.let { out += Rating(ownSource, it) }
        facts.rating?.takeIf { it in 0.0..10.0 }?.let { out += Rating("IMDb", it, 10, facts.votes) }
        out += facts.ratings
        return out.distinctBy { it.source }.map { rating ->
            val votes = out.firstOrNull { it.source == rating.source && it.votes != null }?.votes
            if (rating.votes == null && votes != null) rating.copy(votes = votes) else rating
        }
    }

    fun parseWikidata(text: String): Facts? {
        val b = ((root(text)?.get("results") as? JsonObject)?.get("bindings") as? JsonArray)?.firstOrNull() as? JsonObject ?: return null
        fun field(k: String) = ((b[k] as? JsonObject)?.s("value")).orEmpty().split('|').map { it.trim() }.filter { it.isNotEmpty() && !QID.matches(it) }
        return Facts(companies = field("companies").take(6), languages = field("langs"), countries = field("countries"))
    }

    private val DATE = Regex("\\d{4}-\\d{2}-\\d{2}")
    private val QID = Regex("Q\\d+")
    private val HOURS = Regex("(\\d+)\\s*h")
    private val MINS = Regex("(\\d+)\\s*m")

    /** "142 min", "2h 22m", "47" -> minutes. */
    internal fun minutes(s: String): Int? {
        val t = s.lowercase()
        val h = HOURS.find(t)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val m = MINS.find(t)?.groupValues?.get(1)?.toIntOrNull() ?: if (h == 0) t.trim().toIntOrNull() ?: 0 else 0
        return (h * 60 + m).takeIf { it in 1..1500 }
    }

    /** "US" -> "United States"; anything that isn't a 2-letter code stays as it is. */
    internal fun countryName(code: String): String =
        if (code.length == 2) Locale("", code.uppercase()).getDisplayCountry(Locale.ENGLISH).ifBlank { code } else code
    internal fun languageName(code: String): String =
        if (code.length in 2..3) Locale(code.lowercase()).getDisplayLanguage(Locale.ENGLISH).ifBlank { code } else code

    // endregion

    // region display (pure)

    /** "2.7M votes", "442K votes", "980 votes". */
    fun voteCountText(n: Long): String = when {
        n >= 1_000_000 -> String.format(Locale.US, "%.1fM", n / 1e6).replace(".0M", "M")
        n >= 10_000 -> "${n / 1000}K"
        n >= 1_000 -> String.format(Locale.US, "%.1fK", n / 1e3).replace(".0K", "K")
        else -> n.toString()
    }

    fun votesText(n: Long): String = voteCountText(n) + if (n == 1L) " vote" else " votes"

    /** "1994-10-14" -> "14 October 1994" (English month names, like the rest of the app). */
    fun dateText(iso: String): String = runCatching {
        java.time.LocalDate.parse(iso).format(java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH))
    }.getOrDefault(iso)

    /** The labelled rows of the About block, in order, without the ones that are missing. */
    fun rows(f: Facts, kind: OnlineKind): List<Pair<String, String>> = buildList {
        f.released?.let { add((if (kind == OnlineKind.MOVIE) tr(R.string.release_date, "Release date") else tr(R.string.first_aired, "First aired")) to dateText(it)) }
        f.certification?.let { add("Certificate" to it) }
        if (f.countries.isNotEmpty()) add((if (f.countries.size == 1) "Country" else "Countries") to f.countries.joinToString(", "))
        if (f.languages.isNotEmpty()) add((if (f.languages.size == 1) "Language" else "Languages") to f.languages.joinToString(", "))
        if (f.directors.isNotEmpty()) add((if (f.directors.size == 1) "Director" else "Directors") to f.directors.joinToString(", "))
        if (f.writers.isNotEmpty()) add((if (f.writers.size == 1) "Writer" else "Writers") to f.writers.joinToString(", "))
        f.network?.let { add("Network" to it) }
        if (f.companies.isNotEmpty()) add((if (f.companies.size == 1) tr(R.string.production_company, "Production company") else tr(R.string.production_companies, "Production companies")) to f.companies.joinToString(", "))
    }

    /** YouTube id of a trailer address, for its thumbnail; null for other hosts. */
    fun youTubeId(url: String): String? = YT.find(url)?.groupValues?.get(1)
    private val YT = Regex("(?:youtube\\.com/(?:watch\\?(?:.*&)?v=|embed/|shorts/)|youtu\\.be/)([A-Za-z0-9_-]{11})")

    // endregion
}
