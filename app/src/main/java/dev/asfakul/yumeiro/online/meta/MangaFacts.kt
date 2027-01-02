package dev.asfakul.yumeiro.online.meta

import dev.asfakul.yumeiro.cache.DataCache
import dev.asfakul.yumeiro.network.NetworkClient
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

internal object MangaFacts {
    private val locks = Array(32) { Mutex() }
    private val noise = Regex("""(?i)[\[(]\s*(raw|es|español|official|uncensored|full color|en|english|v\d+|season \d+)\s*[\])]|\s+(raw|uncensored|official|full color|(?:temporada|season|version|v)\s*\d+)\s*$""")
    private val edition = Regex("""(?i)(?:[\[(]\s*|\s+)(?:(?:audio|doblado en|sub(?:titulado)?)\s*)?(?:latino|espa[nñ]ol|castellano|es|eng?|raw|uncensored|sin censura|sub esp|dub|hd|online|animeflv|jkanime|crunchyroll|netflix|webtoons?|mangadex)\s*(?:[\])]|$)""")
    fun clean(title: String): String {
        var s = java.text.Normalizer.normalize(title, java.text.Normalizer.Form.NFKC)
            .replace(Regex("""[:~–—_-]+"""), " ")
        do {
            val old = s
            s = noise.replace(edition.replace(s, " "), " ").trim { it.isWhitespace() || it in "-–—:|,." }
        } while (s != old)
        return s.replace(Regex("""\s+"""), " ")
    }
    private fun norm(s: String) = TitleFacts.norm(clean(s))
    fun key(source: String, url: String, title: String) = "manga|$source|$url|" + norm(title)

    @Serializable
    data class Info(val type: String = "", val age: String? = null, val warnings: List<String> = emptyList(),
        val complete: Boolean = false, val audienceKey: String? = null) {
        fun merge(other: Info): Info {
            val pg = listOfNotNull(age, other.age).mapNotNull { AgeRating.from(it) }.maxByOrNull { it.ordinal }
            val kind = if (type == "Manga") other.type.ifBlank { type } else type.ifBlank { other.type }
            return Info(kind, pg?.label, (warnings + other.warnings).distinctBy { it.lowercase() }.take(8),
                complete || other.complete, pg?.name)
        }
    }

    fun stableKey(source: String, url: String, title: String) =
        if (url.isBlank()) key(source, url, title) else "manga-v2|$source|$url"

    private fun origin(code: String) = when (code.lowercase().substringBefore('-')) {
        "jp", "ja" -> "Manga"
        "kr", "ko" -> "Manhwa"
        "cn", "zh", "tw" -> "Manhua"
        else -> ""
    }
    private val warning = Regex("""(?i)\b(?:gore|sexual violence|violencia(?: sexual)?|violence|graphic violence|nudity|desnudez|blood|sangre|sexual abuse|self.harm|suicide|torture|rape|bullying|drug use|strong language|ecchi|smut|hentai|erotic[oa]?|explicit sex)\b""")
    fun local(genres: List<String>, description: String, source: String, title: String = ""): Info {
        val hints = description.take(16000).lineSequence().take(100).filter {
            it.contains(Regex("""(?i)^\s*(type|tipo|tags?|genres?|g[eé]neros?|formato|rating|clasificaci[oó]n|advertencias?)\s*:|manhwa|manhua|webtoon|light novel|adult content|contenido adulto|adultos?|adults only|ecchi|gore|r18|webnovel|c[oó]mic|er[oó]tic[oa]?|mature|nsfw|hentai|smut|erotica|18\+|\+18"""))
        }.take(8).toList()
        val tags = (genres + hints.map { it.substringAfter(':') }).flatMap { it.split(',', ';', '|') }.map { it.trim() }
        val titleTags = Regex("""[\[(]([^)\]]{1,45})[\])]""").findAll(title)
            .map { it.groupValues[1].trim() }.toList()
        val labelText = (tags + hints + titleTags + source).joinToString(", ")
        val words = java.text.Normalizer.normalize(labelText.lowercase(java.util.Locale.ROOT), java.text.Normalizer.Form.NFD)
            .replace(Regex("""\p{M}+"""), "")
        fun has(pattern: String) = Regex(pattern).containsMatchIn(words)
        val type = when {
            has("""\b(novel|novela|webnovel)\b""") -> "Novel"
            has("""\bmanhwa\b|만화""") -> "Manhwa"
            has("""\bmanhua\b""") -> "Manhua"
            has("""\bwebtoons?\b|웹툰""") -> "Webtoon"
            has("""\bc[oó]mics?\b""") -> "Comic"
            has("""\bmanga\b""") -> "Manga"
            else -> ""
        }
        val age = when {
            has("""\b(adults?(?!\s+cast)|adultos?|mature|hentai|smut|erotic[oa]?|nsfw|pornographic|sexual violence|violencia sexual|explicit sex|r18)\b|\+18\b|\b18\+""") -> "18+"
            has("""\b(gore|ecchi|nudity|desnudez)\b""") -> "16+"
            has("""\bsuggestive\b""") -> "14+"
            else -> null
        }
        val code = tags.firstOrNull { it.matches(Regex("""(?i)ALL|PG|PG-13|G|R|TV-\w+|\d{1,2}\+""")) }
        return Info(type, age, (tags.filter(warning::matches) + warning.findAll(words).map { it.value }).distinctBy { it.lowercase() }.take(8)).merge(Info(age = code))
    }

    private fun JsonElement?.obj() = this as? JsonObject ?: JsonObject(emptyMap())
    private fun JsonElement?.rows() = (this as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
    private fun JsonElement?.strings(): List<String> = when (this) {
        is JsonPrimitive -> listOfNotNull(contentOrNull)
        is JsonObject -> values.flatMap { it.strings() }
        is JsonArray -> flatMap { it.strings() }
        else -> emptyList()
    }
    private fun JsonObject.text(k: String) = (get(k) as? JsonPrimitive)?.contentOrNull.orEmpty()

    fun match(body: String, names: List<String>): Pair<Info, List<String>>? {
        val root = Json.parseToJsonElement(body).obj()
        val rows = root["data"].rows() + root["results"].rows() + root["Page"].obj()["media"].rows()
        val expected = names.map(::norm).filter(String::isNotBlank).toSet()
        return rows.mapNotNull { row ->
            val a = (row["attributes"] ?: row["record"] ?: row).obj()
            val titles = listOf("title", "titles", "canonicalTitle", "altTitles", "synonyms", "abbreviatedTitles",
                "title_english", "title_japanese", "title_synonyms", "associated").flatMap { a[it].strings() }
            if (titles.none { norm(it) in expected }) return@mapNotNull null
            val tags = listOf("genres", "genre", "explicit_genres", "themes", "tags", "categories").flatMap { field ->
                val value = a[field]
                if (value.rows().isEmpty()) value.strings() else value.rows().map { tag ->
                    tag["attributes"].obj()["name"].obj().text("en").ifBlank {
                        tag.text("name").ifBlank { tag.text("genre").ifBlank { tag.text("category") } }
                    }
                }
            }
            val guide = a.text("ageRatingGuide")
            val rating = when (a.text("contentRating")) {
                "safe" -> "ALL"
                "suggestive" -> "14+"
                "erotica", "pornographic" -> "18+"
                else -> a.text("ageRating").ifBlank { guide }
            }
            val format = listOf("format", "type", "subtype", "mangaType").map { a.text(it) }
            val country = origin(a.text("countryOfOrigin").ifBlank { a.text("originalLanguage") })
            val explicit = a.text("isAdult") == "true" || a.text("nsfw") == "true"
            val info = local(format + tags, "", "").merge(Info(country, if (explicit) "18+" else rating,
                listOfNotNull(guide.takeIf { it.isNotBlank() && AgeRating.from(it) == null })))
            info to titles
        }.singleOrNull()
    }

    private suspend fun request(index: Int, name: String): String? {
        val q = java.net.URLEncoder.encode(name, "UTF-8")
        val hosts = TrackerRatings.hosts
        return when (index) {
            0 -> TrackerRatings.http(hosts.kitsu + "/manga?filter%5Btext%5D=$q", emptyMap())
            1 -> TrackerRatings.http("https://api.mangadex.org/manga?title=$q&contentRating[]=safe&contentRating[]=suggestive&contentRating[]=erotica&contentRating[]=pornographic", emptyMap())
            2 -> TitleFacts.aniList("query(\$q:String){Page(perPage:10){media(search:\$q,type:MANGA){title{native romaji english} synonyms format countryOfOrigin isAdult genres tags{name}}}}",
                org.json.JSONObject().put("q", name))?.toString()
            3 -> TrackerRatings.http(hosts.jikan + "/v4/manga?q=$q&limit=10", emptyMap())
            else -> {
                val body = buildJsonObject { put("search", name); put("perpage", 10) }
                val req = Request.Builder().url("https://api.mangaupdates.com/v1/series/search")
                    .post(body.toString().toRequestBody("application/json".toMediaType())).build()
                val bodyText = NetworkClient.get().newCall(req).execute().use { response ->
                    if (response.isSuccessful) response.body.string() else null
                } ?: return null
                // Search records can omit categories and genres. Only expand an exact, unique hit.
                val records = Json.parseToJsonElement(bodyText).obj()["results"].rows()
                val record = records.map { it["record"].obj() }.singleOrNull {
                    (it["title"].strings() + it["associated"].strings()).any { alias -> norm(alias) == norm(name) }
                } ?: return bodyText
                val id = record.text("series_id").toLongOrNull() ?: return bodyText
                val details = TrackerRatings.http("https://api.mangaupdates.com/v1/series/$id", emptyMap())
                    ?: return bodyText
                val expanded = JsonObject(record + Json.parseToJsonElement(details).obj())
                buildJsonObject { put("data", JsonArray(listOf(expanded))) }.toString()
            }
        }
    }

    private val alias = Regex("""(?im)^\s*(?:alternative titles?|alt(?:ernate)? titles?|other names?|also known as|alias|t[ií]tulos? alternativos?|sin[oó]nimos|synonyms?|aka|alt titles?|otros nombres|original title|t[ií]tulo original|romaji|english|inglés|nombre alternativo|別名|原題|다른 이름)\s*[:：]\s*(.+)$""")
    private val openingAliases = Regex("""^\s*[\[(]([^)\]\r\n]{2,150})[\])]""")
    private val genericSlug = setOf("manga", "anime", "title", "series", "comic", "details", "index")

    internal fun searchNames(title: String, description: String, url: String): List<String> {
        val names = mutableListOf(title)
        alias.findAll(description.take(6000)).take(5).forEach {
            names += it.groupValues[1].split(';', '|', '/', '、')
        }
        openingAliases.find(description)?.groupValues?.get(1)?.let { names += it.split(';', '|', '/', '、') }
        val segment = url.substringBefore('?').substringBefore('#').trimEnd('/').substringAfterLast('/')
        val slug = runCatching { java.net.URLDecoder.decode(segment, "UTF-8") }.getOrDefault(segment)
            .substringBeforeLast(".html").replace(Regex("""[-_]+"""), " ")
        if (slug.any(Char::isLetter) && slug.lowercase() !in genericSlug &&
            !slug.matches(Regex("""(?i)[a-f0-9]{16,}""")) && ('/' in url || ' ' in slug)) names += slug
        return names.asSequence().map(::clean).filter { it.length in 1..180 && norm(it).any(Char::isLetter) }
            .distinctBy(::norm).take(7).toList()
    }

    fun noticeRating(info: Info, pageVisible: Boolean, finished: Boolean): AgeRating? =
        if (pageVisible && !finished) AgeRating.from(info.age) else null

    /** A resolved rating received over navigation takes precedence over disk and network. */
    fun prefer(received: Info?, fallback: Info): Info {
        val rating = AgeRating.from(received?.age) ?: return fallback
        requireNotNull(received)
        return received.copy(age = rating.label, type = received.type.ifBlank { fallback.type },
            warnings = received.warnings.ifEmpty { fallback.warnings }, audienceKey = rating.name)
    }

    suspend fun resolve(
        key: String, title: String, description: String, language: String, local: Info,
        cacheOnly: Boolean = false,
        url: String = "",
        received: Info? = null,
        alternateLegacyKey: String? = null,
        force: Boolean = false,
        legacyKey: String? = null,
        fresh: Boolean = true,
        read: () -> String? = { DataCache.read("manga_advisory", key, Long.MAX_VALUE) ?: sequenceOf(legacyKey, alternateLegacyKey).filterNotNull().firstNotNullOfOrNull {
            DataCache.read("manga_advisory", it, Long.MAX_VALUE)
        } },
        save: (String) -> Unit = { DataCache.write("manga_advisory", key, it) },
        fetch: suspend (Int, String) -> String? = ::request,
        emit: (Info) -> Unit,
    ) = withContext(Dispatchers.IO) {
        locks[key.hashCode() and 31].withLock {
            val cached = read()?.let { runCatching { Json.decodeFromString(Info.serializer(), it) }.getOrNull() }
            var result = prefer(received, prefer(cached, local.merge(cached ?: Info())))
            if (received == null && cached != null && legacyKey != null && key != legacyKey && !fresh && cacheOnly) {
                // A reader must not renew the age of an expired snapshot.
                emit(result)
                return@withLock
            }
            fun publish(next: Info) {
                result = next
                if (next != cached && (next.age != null || next.type.isNotBlank() || next.warnings.isNotEmpty())) save(Json.encodeToString(Info.serializer(), next))
                emit(next)
            }
            publish(result)
            if (cacheOnly || (!force && fresh && AgeRating.from(cached?.age) != null && cached?.type?.isNotBlank() == true)) return@withLock
            val refresh = force || (!fresh && cached != null)
            result = result.copy(complete = false)
            val names = searchNames(title, description, url).toMutableList()
            for (index in 0..4) {
                if ((!refresh || index > 0 && result != cached?.copy(complete = false)) && result.age != null && result.type.isNotBlank() && result.warnings.isNotEmpty()) break
                for (name in names.distinctBy(::norm).filter { it.length in 1..180 }.take(12)) {
                    currentCoroutineContext().ensureActive()
                    val hit = runCatching { fetch(index, name)?.let { match(it, names.toList()) } }.getOrNull()
                    currentCoroutineContext().ensureActive()
                    if (hit != null) {
                        names.addAll(hit.second.map(::clean).filter(String::isNotBlank))
                        publish(prefer(received, result.merge(hit.first)))
                        break
                    }
                }
            }
            val kind = result.type.ifBlank { origin(language).ifBlank { "Manga" } }
            val final = result.copy(type = kind, complete = result.age != null)
            if (refresh && final == cached && final.age != null) save(Json.encodeToString(Info.serializer(), final))
            publish(final)
        }
    }
}
