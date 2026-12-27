/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.ecosystem

import android.content.Context
import android.util.Log
import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageData
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.SearchResponseList
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.newAnimeSearchResponse
import com.lagradost.cloudstream3.newEpisode
import com.lagradost.cloudstream3.newHomePageResponse
import com.lagradost.cloudstream3.newMovieLoadResponse
import com.lagradost.cloudstream3.newSearchResponseList
import com.lagradost.cloudstream3.newTvSeriesLoadResponse
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.newExtractorLink
import dev.asfakul.yumeiro.FeatureFlags
import dev.asfakul.yumeiro.network.NetworkClient
import dev.asfakul.yumeiro.online.LinkEvent
import dev.asfakul.yumeiro.online.SkipKind
import dev.asfakul.yumeiro.online.StreamAddon
import dev.asfakul.yumeiro.online.StreamRequest
import dev.asfakul.yumeiro.sources.SourceHub
import dev.asfakul.yumeiro.sources.manga.MangaChapter
import dev.asfakul.yumeiro.sources.manga.MangaDetails
import dev.asfakul.yumeiro.sources.manga.MangaImage
import dev.asfakul.yumeiro.sources.manga.MangaItem
import dev.asfakul.yumeiro.sources.manga.MangaListPage
import dev.asfakul.yumeiro.sources.manga.MangaPageRef
import dev.asfakul.yumeiro.sources.manga.MangaProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File

/**
 * r72 item 44: Seanime extensions, read from Seanime's public extension docs (seanime.gitbook.io: content providers,
 * core APIs, type definitions); no Seanime code is used. Each extension is one `class Provider` in JavaScript or
 * TypeScript. TypeScript is turned into JavaScript once at install (seanime_ts.js, Sucrase, MIT); the Seanime APIs an
 * extension calls (fetch, LoadDoc, CryptoJS, $store, $habari, …) are Yumeiro's own, in seanime_runtime.js.
 *
 * What each type becomes in Yumeiro:
 * - onlinestream-provider: a video source (search, episodes, servers), in Home, search, Show videos from and the player.
 * - manga-provider: a manga source in the reader.
 * - custom-source: a catalog (its own anime and manga lists). Its episodes play through the Seanime streaming
 *   extensions installed, and its chapters come from the Seanime manga extensions installed, matched by title, as in
 *   Seanime.
 * - anime-torrent-provider: torrents for any opened title, listed with the other links and played or downloaded
 *   through TorrServer, the same way Torrentio's are ([SeanimeTorrents]).
 * - plugin: not installed (it changes Seanime's own desktop app); said so plainly.
 *
 * Same sandbox as every other script source: fresh QuickJS per call, memory and time caps, request budget, network guard.
 */
object SeanimeAdapter : ReaderAdapter {
    private const val TAG = "SeanimeAdapter"
    override val ecosystem = SourceHub.Ecosystem.SEANIME
    override val flag = FeatureFlags.Flag.SCRIPTS_SEANIME
    const val RUNTIME = "seanime_runtime.js"
    const val TS = "seanime_ts.js"
    const val JS = "provider.js"
    const val KIND = "seaKind"
    const val JS_SHA = "seaJsSha"
    const val CONFIG = "seaConfig"
    const val SETTINGS = "seaSettings"
    const val ERROR = "seaError"
    const val MAX_ITEMS = 80
    const val MAX_EPISODES = 5000
    const val MAX_TORRENTS = 40

    enum class Kind { VIDEO, TORRENT, MANGA, CUSTOM, PLUGIN }

    const val PLUGIN_REFUSED = "This is a Seanime plugin: it changes Seanime's own desktop screens. Yumeiro runs Seanime content extensions (streaming, manga, torrents, custom sources), not plugins."

    fun kindOf(type: String?): Kind = when (type) {
        SeanimeParser.ONLINESTREAM -> Kind.VIDEO
        SeanimeParser.TORRENT -> Kind.TORRENT
        SeanimeParser.MANGA -> Kind.MANGA
        SeanimeParser.CUSTOM -> Kind.CUSTOM
        else -> Kind.PLUGIN
    }

    override fun required(p: PluginEntry): Set<String> = p.files.keys

    // region install

    private fun JsonObject.s(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

    /**
     * A marketplace entry that has only its manifest link gets its payload link and version from the manifest.
     * Plugins and extensions in languages Yumeiro doesn't run are refused here, before anything downloads.
     */
    override fun resolve(entry: PluginEntry, read: (String) -> String): PluginEntry {
        val type = entry.types.firstOrNull()
        require(kindOf(type) != Kind.PLUGIN) { PLUGIN_REFUSED }
        languageProblem(entry.meta?.s("language"))?.let { error(it) }
        val manifestUrl = entry.files[SeanimeParser.MANIFEST] ?: return entry
        if (SeanimeParser.PAYLOAD in entry.files && entry.version.isNotBlank()) return entry
        val m = RepoFormats.json.parseToJsonElement(read(manifestUrl)) as? JsonObject ?: error("This extension's manifest is not valid")
        require(kindOf(m.s("type") ?: type) != Kind.PLUGIN) { PLUGIN_REFUSED }
        languageProblem(m.s("language"))?.let { error(it) }
        val payload = m.s("payloadURI")?.let { RepoFormats.resolve(manifestUrl, it) }
        require(payload != null || m.s("payload") != null || SeanimeParser.PAYLOAD in entry.files) { "This extension's manifest has no code" }
        val files = if (payload != null && SeanimeParser.PAYLOAD !in entry.files) entry.files + (SeanimeParser.PAYLOAD to payload) else entry.files
        return entry.copy(version = entry.version.ifBlank { m.s("version") ?: "0" }, files = files)
    }

    /** Null when Yumeiro runs [language] (JavaScript, TypeScript, or not said). */
    fun languageProblem(language: String?): String? = when (language?.lowercase()?.trim()) {
        null, "", "javascript", "typescript", "js", "ts" -> null
        else -> "This extension is written in $language; Yumeiro runs Seanime extensions written in JavaScript or TypeScript"
    }

    /** Seanime extensions are often written as modules; the sandbox runs them as one plain script. */
    fun scriptOf(code: String): String = SoraAdapter.scriptOf(code).replace(importLine, "$1")
    private val CHAPTER_NUMBER = Regex("""\d+(\.\d+)?""")
    private val importLine = Regex("""(^|\n)\s*import\s+[^;\n]*?from\s*['"][^'"\n]+['"]\s*;?""")

    /** `{{name}}` in the code replaced by the user's value for that setting (else its default), as Seanime does. */
    fun fill(code: String, values: Map<String, String>): String {
        if ("{{" !in code) return code
        var out = code
        for ((k, v) in values) out = out.replace("{{$k}}", v)
        return out
    }

    data class Field(val name: String, val label: String, val type: String, val default: String, val options: List<Pair<String, String>>)

    /** The extension's `userConfig.fields` (text, switch, select). Pure, unit-tested. */
    fun fieldsOf(config: JsonElement?): List<Field> = ((config as? JsonObject)?.get("fields") as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.mapNotNull { f ->
        val name = f.s("name") ?: return@mapNotNull null
        val opts = (f["options"] as? JsonArray).orEmpty().mapNotNull { o ->
            when (o) {
                is JsonPrimitive -> o.contentOrNull?.let { it to it }
                is JsonObject -> (o.s("value") ?: o.s("label"))?.let { v -> v to (o.s("label") ?: v) }
                else -> null
            }
        }
        val default = (f["default"] as? JsonPrimitive)?.contentOrNull ?: if (f.s("type") == "switch") "false" else ""
        Field(name, f.s("label") ?: name, f.s("type") ?: "text", default, opts)
    }.distinctBy { it.name }

    fun prefsName(p: EcosystemRegistry.Installed) = "sea_prefs_" + p.storeName

    /** Every setting's current value: what the user chose, else the default. */
    fun valuesOf(context: Context, p: EcosystemRegistry.Installed): Map<String, String> {
        val fields = fieldsOf(p.extra[CONFIG])
        if (fields.isEmpty()) return emptyMap()
        val sp = context.getSharedPreferences(prefsName(p), Context.MODE_PRIVATE)
        return fields.associate { f ->
            f.name to (if (f.type == "switch") sp.all[f.name]?.toString() ?: f.default else sp.getString(f.name, null) ?: f.default)
        }
    }

    override suspend fun prepare(context: Context, plugin: EcosystemRegistry.Installed, dir: File): JsonObject {
        val meta = plugin.extra["meta"] as? JsonObject
        val kind = kindOf(plugin.extra["types"]?.let { (it as? JsonArray)?.firstOrNull() as? JsonPrimitive }?.contentOrNull ?: meta?.s("type"))
        val out = LinkedHashMap<String, JsonElement>()
        out[KIND] = JsonPrimitive(kind.name)
        try {
            require(kind != Kind.PLUGIN) { PLUGIN_REFUSED }
            val manifest = withContext(Dispatchers.IO) { File(dir, SeanimeParser.MANIFEST).takeIf { it.isFile }?.readText() }
                ?.let { runCatching { RepoFormats.json.parseToJsonElement(it) as? JsonObject }.getOrNull() }
            val payloadFile = File(dir, SeanimeParser.PAYLOAD)
            val src = withContext(Dispatchers.IO) { payloadFile.takeIf { it.isFile }?.readText() }
                ?: manifest?.s("payload") ?: meta?.s("payload") ?: error("This extension has no code")
            val language = manifest?.s("language") ?: meta?.s("language")
            languageProblem(language)?.let { error(it) }
            val payloadUrl = manifest?.s("payloadURI") ?: meta?.s("payloadURI")
            val ts = language?.lowercase()?.startsWith("t") == true || (language == null && payloadUrl?.substringBefore('?')?.endsWith(".ts") == true)
            val js = scriptOf(if (ts) strip(context, plugin, src) else src)
            withContext(Dispatchers.IO) { File(dir, JS).writeText(js) }
            out[JS_SHA] = JsonPrimitive(EcosystemRegistry.sha256(js))
            (manifest?.get("userConfig") ?: meta?.get("userConfig"))?.takeIf { it is JsonObject }?.let { out[CONFIG] = it }
            val withConfig = plugin.copy(extra = JsonObject(plugin.extra + out))
            runCatching { SeanimeModule(context, withConfig, File(dir, JS)).call("getSettings") }
                .onSuccess { if (it is JsonObject) out[SETTINGS] = it }
                .onFailure { Log.w(TAG, "${plugin.name} getSettings: ${it.message}") }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            out[ERROR] = JsonPrimitive((e.message ?: e.javaClass.simpleName).take(300))
        }
        return JsonObject(out)
    }

    /** TypeScript types removed in the sandbox (the extension's code is not run for this). */
    private suspend fun strip(context: Context, plugin: EcosystemRegistry.Installed, src: String): String {
        val r = ScriptRuntime.call(context, plugin.storeName, emptyList(), "", "__strip", JsonArray(listOf(JsonPrimitive(src))).toString(),
            invoker = "__invokeSea", preludes = listOf(RUNTIME, TS))
        return (r as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: error("Couldn't read this extension's TypeScript")
    }

    fun kind(p: EcosystemRegistry.Installed): Kind = (p.extra[KIND] as? JsonPrimitive)?.contentOrNull?.let { k -> Kind.entries.firstOrNull { it.name == k } } ?: Kind.PLUGIN
    fun settings(p: EcosystemRegistry.Installed): JsonObject = p.extra[SETTINGS] as? JsonObject ?: JsonObject(emptyMap())
    fun problem(p: EcosystemRegistry.Installed): String? = (p.extra[ERROR] as? JsonPrimitive)?.contentOrNull

    /** The compiled code, checked against the hash taken when it was made. */
    fun codeOf(dir: File, p: EcosystemRegistry.Installed): File {
        problem(p)?.let { error(it) }
        val f = File(dir, JS)
        require(f.isFile && f.length() > 0) { "This extension has no code" }
        val want = (p.extra[JS_SHA] as? JsonPrimitive)?.contentOrNull
        check(want == null || EcosystemRegistry.sha256(f.readBytes()) == want) { "code changed on disk" }
        return f
    }

    /** Custom sources say which lists they have; without an answer both are tried. */
    fun customHas(p: EcosystemRegistry.Installed, what: String): Boolean = (settings(p)[what] as? JsonPrimitive)?.booleanOrNull ?: true

    override fun build(context: Context, plugin: EcosystemRegistry.Installed, dir: File, displayName: String): MainAPI? {
        val app = context.applicationContext
        return when (kind(plugin)) {
            Kind.VIDEO -> SeanimeVideoProvider(app, plugin, codeOf(dir, plugin), displayName)
            Kind.CUSTOM -> if (customHas(plugin, "supportsAnime")) SeanimeCustomVideo(app, plugin, codeOf(dir, plugin), displayName) else { codeOf(dir, plugin); null }
            Kind.TORRENT, Kind.MANGA -> { codeOf(dir, plugin); null }
            Kind.PLUGIN -> error(PLUGIN_REFUSED)
        }
    }

    override fun publishReaders(context: Context, installed: List<EcosystemRegistry.Installed>, dirOf: (EcosystemRegistry.Installed) -> File) {
        val app = context.applicationContext
        val manga = installed.mapNotNull { p ->
            runCatching {
                when {
                    kind(p) == Kind.MANGA -> SeanimeManga(app, p, codeOf(dirOf(p), p))
                    kind(p) == Kind.CUSTOM && customHas(p, "supportsManga") -> SeanimeCustomManga(app, p, codeOf(dirOf(p), p))
                    else -> null
                }
            }.onFailure { Log.w(TAG, "${p.name}: ${it.message}") }.getOrNull()
        }
        SourceHub.publishManga(EcosystemRegistry.bridgeKey(ecosystem), manga)
    }

    /** Installed, runnable extensions of [kind] (flag on, code intact, 18+ only while allowed). */
    fun ready(context: Context, kind: Kind): List<Pair<EcosystemRegistry.Installed, File>> {
        if (!FeatureFlags.on(context, flag)) return emptyList()
        val adult = runCatching { dev.asfakul.yumeiro.online.OnlineSettings.adult.value }.getOrDefault(false)
        return EcosystemRegistry.state.value.installed.filter { it.ecosystem == ecosystem && kind(it) == kind && (adult || !EcosystemRegistry.isAdult(it)) }
            .mapNotNull { p -> runCatching { check(EcosystemRegistry.intact(context, p)); p to codeOf(EcosystemRegistry.dirOf(context, p), p) }.getOrNull() }
    }

    // endregion

    // region mapping (pure, unit-tested)

    /** The AniList-shaped media object Seanime gives a provider's search. */
    fun mediaOf(title: String, alt: List<String> = emptyList(), year: Int? = null, aniId: Int? = null, malId: Int? = null, episodes: Int? = null, adult: Boolean = false): JsonObject = buildJsonObject {
        put("id", aniId ?: 0)
        malId?.let { put("idMal", it) }
        put("englishTitle", alt.firstOrNull() ?: title)
        put("romajiTitle", title)
        put("synonyms", JsonArray(alt.drop(1).distinct().map(::JsonPrimitive)))
        put("isAdult", adult)
        episodes?.let { put("episodeCount", it) }
        year?.let { put("startDate", buildJsonObject { put("year", it) }) }
    }

    data class Hit(val id: String, val title: String, val dub: Boolean, val image: String? = null)

    fun hitsOf(e: JsonElement?, dub: Boolean): List<Hit> = (e as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.mapNotNull { o ->
        val id = o.s("id") ?: (o["id"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
        Hit(id, o.s("title") ?: id, dub || o.s("subOrDub") == "dub", o.s("image"))
    }.distinctBy { it.id to it.dub }.take(MAX_ITEMS)

    data class Ep(val raw: JsonObject, val number: Int, val title: String?)

    fun episodesOf(e: JsonElement?): List<Ep> = (e as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.mapIndexedNotNull { i, o ->
        if (o.s("id") == null && o.s("url") == null) return@mapIndexedNotNull null
        Ep(o, (o["number"] as? JsonPrimitive)?.doubleOrNull?.toInt() ?: (i + 1), o.s("title"))
    }.distinctBy { it.raw["id"].toString() + "|" + it.number }.sortedBy { it.number }.take(MAX_EPISODES)

    data class Source(val url: String, val type: String, val quality: String, val label: String?, val subtitles: List<Pair<String, String>>)
    data class Server(val name: String, val headers: Map<String, String>, val sources: List<Source>)

    fun serverOf(e: JsonElement?, asked: String): Server? {
        val o = e as? JsonObject ?: return null
        val headers = (o["headers"] as? JsonObject)?.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.contentOrNull?.let { k to it } }?.toMap().orEmpty()
        val sources = (o["videoSources"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.mapNotNull { v ->
            val url = v.s("url")?.trim()?.takeIf { it.startsWith("https://") || it.startsWith("http://") } ?: return@mapNotNull null
            val subs = (v["subtitles"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.mapNotNull { s ->
                s.s("url")?.takeIf { it.startsWith("http") }?.let { (s.s("language") ?: "Subtitle") to it }
            }
            Source(url, v.s("type") ?: "unknown", v.s("quality").orEmpty(), v.s("label"), subs)
        }
        return Server(o.s("server") ?: asked, headers, sources)
    }

    fun linkType(s: Source): ExtractorLinkType {
        val path = s.url.substringBefore('?').lowercase()
        return when {
            s.type == "m3u8" || path.endsWith(".m3u8") || "/m3u8" in path -> ExtractorLinkType.M3U8
            path.endsWith(".mpd") -> ExtractorLinkType.DASH
            else -> ExtractorLinkType.VIDEO
        }
    }

    data class Torrent(val name: String, val magnet: String?, val hash: String?, val episode: Int, val batch: Boolean, val seeders: Int, val raw: JsonObject)

    fun torrentsOf(e: JsonElement?): List<Torrent> = (e as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.mapNotNull { o ->
        val name = o.s("name") ?: return@mapNotNull null
        Torrent(name, o.s("magnetLink")?.takeIf { it.startsWith("magnet:", true) }, o.s("infoHash"),
            (o["episodeNumber"] as? JsonPrimitive)?.intOrNull ?: -1, (o["isBatch"] as? JsonPrimitive)?.booleanOrNull == true,
            (o["seeders"] as? JsonPrimitive)?.intOrNull ?: 0, o)
    }

    /** A torrent for [episode] (or any, for a film): its own number, a batch, or unknown. */
    fun fits(t: Torrent, episode: Int?): Boolean = episode == null || t.episode <= 0 || t.episode == episode || t.batch

    /** Seanime manga chapters (`chapter` is text such as "12.5"), newest first as the reader expects. */
    fun chaptersOf(e: JsonElement?): List<MangaChapter> = (e as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.mapIndexedNotNull { i, o ->
        val id = o.s("id") ?: return@mapIndexedNotNull null
        val n = o.s("chapter")?.replace(',', '.')?.let { CHAPTER_NUMBER.find(it)?.value }?.toFloatOrNull() ?: -1f
        MangaChapter(id, o.s("title") ?: (if (n >= 0) "Chapter ${o.s("chapter")}" else id), n, 0, o.s("scanlator"))
    }.distinctBy { it.url }.sortedByDescending { it.number }

    data class Page(val url: String, val headers: Map<String, String>)

    fun pagesOf(e: JsonElement?): List<Page> = (e as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        .sortedBy { (it["index"] as? JsonPrimitive)?.intOrNull ?: 0 }
        .mapNotNull { o ->
            val u = o.s("url")?.takeIf { it.startsWith("http") || it.startsWith("data:") } ?: return@mapNotNull null
            Page(u, (o["headers"] as? JsonObject)?.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.contentOrNull?.let { k to it } }?.toMap().orEmpty())
        }

    /** One AniList-shaped media row of a custom source. */
    data class Media(val id: Int, val title: String, val alt: List<String>, val cover: String?, val description: String?, val year: Int?, val episodes: Int?, val genres: List<String>, val format: String?)

    fun mediaListOf(e: JsonElement?): Pair<List<Media>, Boolean> {
        val o = e as? JsonObject ?: return emptyList<Media>() to false
        val list = (o["media"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.mapNotNull(::mediaRow)
        val page = (o["page"] as? JsonPrimitive)?.intOrNull ?: 1
        val pages = (o["totalPages"] as? JsonPrimitive)?.intOrNull ?: page
        return list to (pages > page)
    }

    fun mediaRow(m: JsonObject): Media? {
        val id = (m["id"] as? JsonPrimitive)?.intOrNull ?: return null
        val t = m["title"] as? JsonObject
        val names = listOfNotNull(t?.s("userPreferred"), t?.s("english"), t?.s("romaji"), t?.s("native")) +
            (m["synonyms"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        val title = names.firstOrNull() ?: return null
        val cover = (m["coverImage"] as? JsonObject)?.let { it.s("extraLarge") ?: it.s("large") ?: it.s("medium") }
        return Media(id, title, names.drop(1).distinct().filter { it != title }, cover, m.s("description")?.replace(ZangetsuAdapter.htmlTag, "")?.trim(),
            ((m["startDate"] as? JsonObject)?.get("year") as? JsonPrimitive)?.intOrNull, (m["episodes"] as? JsonPrimitive)?.intOrNull,
            (m["genres"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }, m.s("format"))
    }

    data class MetaEp(val number: Int, val title: String?, val image: String?, val overview: String?)

    /** `getAnimeMetadata` → its episodes (`episodes` is a map of `"1"`, `"2"`, … or `"S1"` for specials). */
    fun metaEpisodesOf(e: JsonElement?): List<MetaEp> = ((e as? JsonObject)?.get("episodes") as? JsonObject).orEmpty().mapNotNull { (k, v) ->
        val o = v as? JsonObject ?: return@mapNotNull null
        val n = (o["episodeNumber"] as? JsonPrimitive)?.intOrNull ?: k.toIntOrNull() ?: return@mapNotNull null
        if (n <= 0 || k.startsWith("S", true)) return@mapNotNull null
        MetaEp(n, o.s("title"), o.s("image"), o.s("overview") ?: o.s("summary"))
    }.distinctBy { it.number }.sortedBy { it.number }

    /** The result that is [title] (letters and digits compared), else one that starts like it, else the first. */
    fun bestMatch(hits: List<Hit>, titles: List<String>): Hit? {
        fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
        val want = titles.map(::norm).filter { it.isNotEmpty() }
        return hits.firstOrNull { norm(it.title) in want }
            ?: hits.firstOrNull { h -> want.any { w -> norm(h.title).startsWith(w) || w.startsWith(norm(h.title)) } }
            ?: hits.firstOrNull()
    }

    // endregion

    // region AniList lists (home rows for search-only streaming extensions; no key needed)

    data class Ani(val id: Int, val malId: Int?, val title: String, val alt: List<String>, val year: Int?, val episodes: Int?, val cover: String?)

    private const val ANI_QUERY = "query(\$page:Int,\$sort:[MediaSort]){Page(page:\$page,perPage:30){pageInfo{hasNextPage}" +
        "media(type:ANIME,isAdult:false,sort:\$sort){id idMal title{romaji english} synonyms seasonYear episodes coverImage{large}}}}"

    fun aniRows(body: String?): List<Ani> = runCatching {
        val root = RepoFormats.json.parseToJsonElement(body ?: return emptyList()) as JsonObject
        val list = (((root["data"] as? JsonObject)?.get("Page") as? JsonObject)?.get("media") as? JsonArray).orEmpty()
        list.mapNotNull { it as? JsonObject }.mapNotNull { m ->
            val id = (m["id"] as? JsonPrimitive)?.intOrNull ?: return@mapNotNull null
            val t = m["title"] as? JsonObject
            val romaji = t?.s("romaji") ?: t?.s("english") ?: return@mapNotNull null
            Ani(id, (m["idMal"] as? JsonPrimitive)?.intOrNull, romaji, listOfNotNull(t?.s("english")) +
                (m["synonyms"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.take(6),
                (m["seasonYear"] as? JsonPrimitive)?.intOrNull, (m["episodes"] as? JsonPrimitive)?.intOrNull, (m["coverImage"] as? JsonObject)?.s("large"))
        }
    }.getOrDefault(emptyList())

    private val aniCache = android.util.LruCache<String, Pair<Long, List<Ani>>>(8)

    suspend fun aniPage(context: Context, sort: String, page: Int): List<Ani> = withContext(Dispatchers.IO) {
        val key = "$sort:$page"
        aniCache.get(key)?.takeIf { System.currentTimeMillis() - it.first < 30 * 60_000L }?.let { return@withContext it.second }
        val body = buildJsonObject { put("query", ANI_QUERY); put("variables", buildJsonObject { put("page", page); put("sort", JsonArray(listOf(JsonPrimitive(sort)))) }) }.toString()
        val rows = runCatching {
            NetworkClient.get(context).newCall(Request.Builder().url("https://graphql.anilist.co").post(body.toRequestBody("application/json".toMediaType())).build()).execute().use { r ->
                if (!r.isSuccessful) emptyList() else aniRows(r.body.string())
            }
        }.getOrDefault(emptyList())
        if (rows.isNotEmpty()) aniCache.put(key, System.currentTimeMillis() to rows)
        rows
    }

    /** Link of a home-row title: what the extension's search should be given (an AniList media object). */
    const val FIND = "seanime-find:"

    fun findLink(a: Ani): String = FIND + buildJsonObject {
        put("t", a.title); put("a", JsonArray(a.alt.map(::JsonPrimitive))); a.year?.let { put("y", it) }; put("i", a.id); a.malId?.let { put("m", it) }; a.episodes?.let { put("e", it) }
    }.toString()

    fun mediaOfFind(link: String): Pair<String, JsonObject>? = runCatching {
        val o = RepoFormats.json.parseToJsonElement(link.removePrefix(FIND)) as JsonObject
        val t = o.s("t")!!
        t to mediaOf(t, (o["a"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }, (o["y"] as? JsonPrimitive)?.intOrNull,
            (o["i"] as? JsonPrimitive)?.intOrNull, (o["m"] as? JsonPrimitive)?.intOrNull, (o["e"] as? JsonPrimitive)?.intOrNull)
    }.getOrNull()

    // endregion
}

/** One call into an extension: a fresh sandbox, the user's settings filled in, `class Provider` made and asked. */
internal class SeanimeModule(private val context: Context, val plugin: EcosystemRegistry.Installed, private val file: File) {
    suspend fun call(fn: String, vararg args: JsonElement): JsonElement {
        val values = SeanimeAdapter.valuesOf(context, plugin)
        val js = withContext(Dispatchers.IO) { SeanimeAdapter.fill(file.readText(), values) }
        return ScriptRuntime.call(
            context, plugin.storeName, listOf(ScriptRuntime.Module("provider", file, raw = true, code = js)), "provider", fn,
            JsonArray(args.toList()).toString(), invoker = "__invokeSea",
            globals = mapOf("__SEA_PREFS" to JsonObject(values.mapValues { JsonPrimitive(it.value) }).toString()),
            preludes = listOf(SeanimeAdapter.RUNTIME),
        )
    }
}

/** Streaming the way Seanime does: search with a media object, then episodes, then each server's sources. */
internal object SeanimeStreams {
    data class EpRef(val episode: JsonObject, val servers: List<String>)

    fun servers(p: EcosystemRegistry.Installed): List<String> = (SeanimeAdapter.settings(p)["episodeServers"] as? JsonArray).orEmpty()
        .mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf { s -> s.isNotBlank() } }.distinct().ifEmpty { listOf("default") }

    fun supportsDub(p: EcosystemRegistry.Installed) = (SeanimeAdapter.settings(p)["supportsDub"] as? JsonPrimitive)?.booleanOrNull == true

    suspend fun search(module: SeanimeModule, query: String, media: JsonObject, dub: Boolean): List<SeanimeAdapter.Hit> {
        val year = ((media["startDate"] as? JsonObject)?.get("year") as? JsonPrimitive)?.intOrNull
        val opts = buildJsonObject { put("query", query); put("dub", dub); put("media", media); year?.let { put("year", it) } }
        return SeanimeAdapter.hitsOf(module.call("search", opts), dub)
    }

    /** Every server's sources for one episode, asked at once; a server that fails is left out. */
    suspend fun links(
        module: SeanimeModule, sourceName: String, episode: JsonObject, servers: List<String>,
        subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit,
    ): Boolean = coroutineScope {
        val found = servers.map { s -> async { runCatching { SeanimeAdapter.serverOf(module.call("findEpisodeServer", episode, JsonPrimitive(s)), s) }.getOrNull() } }.awaitAll().filterNotNull()
        var any = false
        val subsSeen = HashSet<String>()
        for (srv in found) {
            srv.sources.forEachIndexed { i, src ->
                any = true
                val label = listOfNotNull(srv.name.takeIf { it != "default" }, src.label ?: src.quality.takeIf { it.isNotBlank() }).joinToString(" · ").ifBlank { if (srv.sources.size > 1) "${i + 1}" else "" }
                callback(newExtractorLink(sourceName, listOf(sourceName, label).filter { it.isNotBlank() }.joinToString(" · "), src.url, SeanimeAdapter.linkType(src)) {
                    headers = srv.headers
                    referer = srv.headers["Referer"] ?: srv.headers["referer"] ?: ""
                    quality = VegaAdapter.qualityOf(null, src.quality)
                })
                src.subtitles.forEach { (lang, url) -> if (subsSeen.add(url)) subtitleCallback(SubtitleFile(lang, url)) }
            }
        }
        any
    }
}

internal class SeanimeVideoProvider(
    context: Context,
    private val plugin: EcosystemRegistry.Installed,
    file: File,
    displayName: String,
) : MainAPI(), EcosystemLogo {
    private val app = context.applicationContext
    private val module = SeanimeModule(app, plugin, file)
    private val servers = SeanimeStreams.servers(plugin)
    private val dubs = SeanimeStreams.supportsDub(plugin)
    override val logoUrl: String? get() = plugin.logoUrl()
    override var name = displayName
    override var lang = plugin.lang?.takeIf { it != "multi" } ?: "all"
    override var mainUrl = (plugin.extra["meta"] as? JsonObject)?.let { (it["website"] as? JsonPrimitive)?.contentOrNull }?.takeIf { it.startsWith("http") }
        ?: "https://${plugin.id}.seanime.invalid"
    // Seanime streaming extensions are search only; their home rows are AniList's trending and popular lists, and
    // opening one gives the extension AniList's media object for the title, as Seanime does.
    override val hasMainPage = true
    override val mainPage = listOf(MainPageData("Trending anime", "TRENDING_DESC"), MainPageData("Popular anime", "POPULARITY_DESC"))
    override val supportedTypes = if (EcosystemRegistry.isAdult(plugin)) setOf(TvType.NSFW) else setOf(TvType.Anime, TvType.AnimeMovie, TvType.OVA)

    init { sourcePlugin = "yumeiro-bridge:seanime:" + plugin.key }

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val rows = SeanimeAdapter.aniPage(app, request.data, page)
        val items = rows.map { a -> newAnimeSearchResponse(a.title, SeanimeAdapter.findLink(a), TvType.Anime, fix = false) { posterUrl = a.cover; year = a.year } }
        return newHomePageResponse(request.name, items, items.isNotEmpty() && page < 10)
    }

    private fun link(h: SeanimeAdapter.Hit) = (if (h.dub) "dub|" else "sub|") + h.id

    override suspend fun search(query: String, page: Int): SearchResponseList {
        if (page > 1) return newSearchResponseList(emptyList(), false)
        val media = SeanimeAdapter.mediaOf(query)
        val sub = SeanimeStreams.search(module, query, media, false)
        val dub = if (dubs) runCatching { SeanimeStreams.search(module, query, media, true) }.getOrDefault(emptyList()) else emptyList()
        val items = (sub + dub).distinctBy { link(it) }.map { h ->
            seen.put(link(h), h)
            newAnimeSearchResponse(if (h.dub && dubs) "${h.title} (Dub)" else h.title, link(h), TvType.Anime, fix = false) { posterUrl = h.image }
        }
        return newSearchResponseList(items, false)
    }

    override suspend fun search(query: String): List<SearchResponse> = search(query, 1).items

    override suspend fun load(url: String): LoadResponse {
        if (url.startsWith(SeanimeAdapter.FIND)) {
            val (title, media) = SeanimeAdapter.mediaOfFind(url) ?: error("This title link is damaged")
            val alt = listOf(title) + (media["englishTitle"] as? JsonPrimitive)?.contentOrNull.orEmpty().let { listOf(it) } +
                (media["synonyms"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            val hit = SeanimeAdapter.bestMatch(SeanimeStreams.search(module, title, media, false), alt) ?: error("$title isn't on $name")
            seen.put(link(hit), hit)
            return load(link(hit))
        }
        val id = url.substringAfter('|')
        val known = seen.get(url)
        val eps = SeanimeAdapter.episodesOf(module.call("findEpisodes", JsonPrimitive(id)))
        require(eps.isNotEmpty()) { "$name found no episodes for this title" }
        val title = known?.title ?: id
        if (eps.size == 1) return newMovieLoadResponse(title, url, TvType.AnimeMovie, eps[0].raw.toString()) { posterUrl = known?.image }
        val episodes = eps.map { e -> newEpisode(e.raw.toString(), { episode = e.number; name = e.title }, false) }
        return newTvSeriesLoadResponse(title, url, TvType.Anime, episodes) { posterUrl = known?.image }
    }

    override suspend fun loadLinks(data: String, isCasting: Boolean, subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit): Boolean {
        val ep = RepoFormats.json.parseToJsonElement(data) as? JsonObject ?: return false
        return SeanimeStreams.links(module, name, ep, servers, subtitleCallback, callback)
    }

    companion object {
        /** Titles and posters from search answers (episode answers carry neither), by link. */
        val seen = android.util.LruCache<String, SeanimeAdapter.Hit>(600)
    }
}

/**
 * A custom source's own anime catalog. Its episodes come from its metadata; each plays through the Seanime streaming
 * extensions installed (title searched with the media object, episode found by number), as in Seanime.
 */
internal class SeanimeCustomVideo(
    context: Context,
    private val plugin: EcosystemRegistry.Installed,
    file: File,
    displayName: String,
) : MainAPI(), EcosystemLogo {
    private val app = context.applicationContext
    private val module = SeanimeModule(app, plugin, file)
    override val logoUrl: String? get() = plugin.logoUrl()
    override var name = displayName
    override var lang = plugin.lang?.takeIf { it != "multi" } ?: "all"
    override var mainUrl = "https://${plugin.id}.seanime.invalid"
    override val hasMainPage = true
    override val mainPage = listOf(MainPageData(displayName, ""))
    override val supportedTypes = if (EcosystemRegistry.isAdult(plugin)) setOf(TvType.NSFW) else setOf(TvType.Anime, TvType.TvSeries, TvType.Movie)

    init { sourcePlugin = "yumeiro-bridge:seanime:" + plugin.key }

    private suspend fun list(query: String, page: Int): Pair<List<SeanimeAdapter.Media>, Boolean> =
        SeanimeAdapter.mediaListOf(module.call("listAnime", JsonPrimitive(query), JsonPrimitive(page), JsonPrimitive(30)))

    private fun item(m: SeanimeAdapter.Media): SearchResponse {
        rows.put(m.id, m)
        return newAnimeSearchResponse(m.title, "${plugin.id}:${m.id}", TvType.Anime, fix = false) { posterUrl = m.cover; year = m.year }
    }

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val (items, more) = list("", page)
        return newHomePageResponse(request.name, items.map(::item), more)
    }

    override suspend fun search(query: String, page: Int): SearchResponseList {
        val (items, more) = list(query, page)
        return newSearchResponseList(items.map(::item), more)
    }

    override suspend fun search(query: String): List<SearchResponse> = search(query, 1).items

    override suspend fun load(url: String): LoadResponse {
        val id = url.substringAfterLast(':').toIntOrNull() ?: error("This title link is damaged")
        val m = rows.get(id) ?: runCatching { (module.call("getAnime", JsonArray(listOf(JsonPrimitive(id)))) as? JsonArray)?.firstOrNull()?.let { it as? JsonObject }?.let(SeanimeAdapter::mediaRow) }.getOrNull()
            ?: error("$name doesn't have this title any more")
        val eps = runCatching { SeanimeAdapter.metaEpisodesOf(module.call("getAnimeMetadata", JsonPrimitive(id))) }.getOrDefault(emptyList())
            .ifEmpty { (1..(m.episodes ?: 1).coerceIn(1, SeanimeAdapter.MAX_EPISODES)).map { SeanimeAdapter.MetaEp(it, null, null, null) } }
        fun data(n: Int) = buildJsonObject { put("t", m.title); put("a", JsonArray(m.alt.map(::JsonPrimitive))); m.year?.let { put("y", it) }; put("n", n); put("c", eps.size) }.toString()
        if (eps.size == 1 && (m.format == "MOVIE" || m.episodes == 1)) {
            return newMovieLoadResponse(m.title, url, TvType.AnimeMovie, data(1)) { posterUrl = m.cover; plot = m.description; tags = m.genres; year = m.year }
        }
        val episodes = eps.map { e -> newEpisode(data(e.number), { episode = e.number; name = e.title; posterUrl = e.image; description = e.overview }, false) }
        return newTvSeriesLoadResponse(m.title, url, TvType.Anime, episodes) { posterUrl = m.cover; plot = m.description; tags = m.genres; year = m.year }
    }

    override suspend fun loadLinks(data: String, isCasting: Boolean, subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit): Boolean {
        val o = RepoFormats.json.parseToJsonElement(data) as? JsonObject ?: return false
        val title = (o["t"] as? JsonPrimitive)?.contentOrNull ?: return false
        val alt = (o["a"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        val n = (o["n"] as? JsonPrimitive)?.intOrNull ?: 1
        val media = SeanimeAdapter.mediaOf(title, alt, (o["y"] as? JsonPrimitive)?.intOrNull, episodes = (o["c"] as? JsonPrimitive)?.intOrNull)
        val providers = SeanimeAdapter.ready(app, SeanimeAdapter.Kind.VIDEO)
        require(providers.isNotEmpty()) { "Install a Seanime streaming extension to play titles from $name" }
        val any = java.util.concurrent.atomic.AtomicBoolean(false)
        coroutineScope {
            providers.map { (p, f) ->
                async {
                    runCatching {
                        val mod = SeanimeModule(app, p, f)
                        val hit = SeanimeAdapter.bestMatch(SeanimeStreams.search(mod, title, media, false), listOf(title) + alt) ?: return@runCatching
                        val ep = SeanimeAdapter.episodesOf(mod.call("findEpisodes", JsonPrimitive(hit.id))).firstOrNull { it.number == n } ?: return@runCatching
                        if (SeanimeStreams.links(mod, p.name, ep.raw, SeanimeStreams.servers(p), subtitleCallback, callback)) any.set(true)
                    }.onFailure { if (it is CancellationException && it !is kotlinx.coroutines.TimeoutCancellationException) throw it }
                }
            }.awaitAll()
        }
        return any.get()
    }

    private val rows = android.util.LruCache<Int, SeanimeAdapter.Media>(400)
}

internal class SeanimeManga(private val context: Context, private val plugin: EcosystemRegistry.Installed, file: File) : MangaProvider {
    private val module = SeanimeModule(context, plugin, file)
    override val id = "seanime:" + plugin.key
    override val name = plugin.name
    override val lang = plugin.lang?.takeIf { it != "multi" } ?: "all"
    override val ecosystem = SourceHub.Ecosystem.SEANIME.label
    override val nsfw = EcosystemRegistry.isAdult(plugin)
    override val supportsLatest = false
    override val baseUrl: String? = (plugin.extra["meta"] as? JsonObject)?.let { (it["website"] as? JsonPrimitive)?.contentOrNull }?.takeIf { it.startsWith("http") }

    private fun page(e: JsonElement): MangaListPage = MangaListPage(SeanimeAdapter.hitsOf(e, false).map { h ->
        seen.put(h.id, h)
        MangaItem(id, h.id, h.title, h.image)
    }, false)

    // Seanime manga extensions are search only; Popular asks for an empty search, which many answer with a front list.
    override suspend fun popular(page: Int) = if (page > 1) MangaListPage(emptyList(), false) else page(module.call("search", buildJsonObject { put("query", "") }))
    override suspend fun latest(page: Int) = popular(page)
    override suspend fun search(query: String, page: Int) = if (page > 1) MangaListPage(emptyList(), false) else page(module.call("search", buildJsonObject { put("query", query) }))

    override suspend fun details(url: String): MangaDetails {
        val h = seen.get(url)
        return MangaDetails(id, url, h?.title ?: url, h?.image, null, null, emptyList(), null)
    }

    override suspend fun chapters(url: String): List<MangaChapter> = SeanimeAdapter.chaptersOf(module.call("findChapters", JsonPrimitive(url)))

    override suspend fun pages(chapterUrl: String): List<MangaPageRef> = SeanimeAdapter.pagesOf(module.call("findChapterPages", JsonPrimitive(chapterUrl))).mapIndexed { i, p ->
        if (p.headers.isNotEmpty()) pageHeaders.put(p.url, p.headers)
        MangaPageRef(i, chapterUrl, p.url)
    }

    override suspend fun image(page: MangaPageRef): MangaImage = SeanimeImages.get(context, page.imageUrl ?: error("No image"), pageHeaders.get(page.imageUrl) ?: coverHeaders())

    override fun coverHeaders(): Map<String, String> = baseUrl?.let { mapOf("Referer" to it.trimEnd('/') + "/") }.orEmpty()

    override fun settingsKey(): String? = if (SeanimeAdapter.fieldsOf(plugin.extra[SeanimeAdapter.CONFIG]).isEmpty()) null else SeanimeAdapter.prefsName(plugin)
    override fun setupSettings(screen: androidx.preference.PreferenceScreen) = SeanimeSettings.fill(screen, plugin)

    companion object {
        val seen = android.util.LruCache<String, SeanimeAdapter.Hit>(600)
        val pageHeaders = android.util.LruCache<String, Map<String, String>>(400)
    }
}

/** A custom source's own manga catalog; chapters and pages come from the Seanime manga extensions installed, matched by title. */
internal class SeanimeCustomManga(private val context: Context, private val plugin: EcosystemRegistry.Installed, file: File) : MangaProvider {
    private val module = SeanimeModule(context, plugin, file)
    override val id = "seanime-cs:" + plugin.key
    override val name = plugin.name
    override val lang = plugin.lang?.takeIf { it != "multi" } ?: "all"
    override val ecosystem = SourceHub.Ecosystem.SEANIME.label
    override val nsfw = EcosystemRegistry.isAdult(plugin)
    override val supportsLatest = false
    override val baseUrl: String? = null

    private val rows = android.util.LruCache<String, SeanimeAdapter.Media>(400)

    private suspend fun list(query: String, page: Int): MangaListPage {
        val (items, more) = SeanimeAdapter.mediaListOf(module.call("listManga", JsonPrimitive(query), JsonPrimitive(page), JsonPrimitive(30)))
        return MangaListPage(items.map { m -> rows.put(m.id.toString(), m); MangaItem(id, m.id.toString(), m.title, m.cover) }, more)
    }

    override suspend fun popular(page: Int) = list("", page)
    override suspend fun latest(page: Int) = list("", page)
    override suspend fun search(query: String, page: Int) = list(query, page)

    override suspend fun details(url: String): MangaDetails {
        val m = rows.get(url)
        return MangaDetails(id, url, m?.title ?: url, m?.cover, null, m?.description, m?.genres.orEmpty(), null)
    }

    /** Chapter links carry the manga extension that has them: `<plugin key>\u0001<chapter id>`. */
    override suspend fun chapters(url: String): List<MangaChapter> {
        val m = rows.get(url) ?: error("Open this title from $name's list again")
        for ((p, f) in SeanimeAdapter.ready(context, SeanimeAdapter.Kind.MANGA)) {
            val mod = SeanimeModule(context, p, f)
            val got = runCatching {
                val hit = SeanimeAdapter.bestMatch(SeanimeAdapter.hitsOf(mod.call("search", buildJsonObject { put("query", m.title); m.year?.let { put("year", it) } }), false), listOf(m.title) + m.alt) ?: return@runCatching emptyList()
                SeanimeAdapter.chaptersOf(mod.call("findChapters", JsonPrimitive(hit.id)))
            }.onFailure { if (it is CancellationException && it !is kotlinx.coroutines.TimeoutCancellationException) throw it }.getOrDefault(emptyList())
            if (got.isNotEmpty()) return got.map { it.copy(url = p.key + SEP + it.url) }
        }
        error("No Seanime manga extension installed has ${m.title}")
    }

    override suspend fun pages(chapterUrl: String): List<MangaPageRef> {
        val key = chapterUrl.substringBefore(SEP)
        val (p, f) = SeanimeAdapter.ready(context, SeanimeAdapter.Kind.MANGA).firstOrNull { it.first.key == key } ?: error("The manga extension for this chapter isn't installed any more")
        return SeanimeAdapter.pagesOf(SeanimeModule(context, p, f).call("findChapterPages", JsonPrimitive(chapterUrl.substringAfter(SEP)))).mapIndexed { i, pg ->
            if (pg.headers.isNotEmpty()) SeanimeManga.pageHeaders.put(pg.url, pg.headers)
            MangaPageRef(i, chapterUrl, pg.url)
        }
    }

    override suspend fun image(page: MangaPageRef): MangaImage = SeanimeImages.get(context, page.imageUrl ?: error("No image"), SeanimeManga.pageHeaders.get(page.imageUrl).orEmpty())

    companion object { const val SEP = "\u0001" }
}

internal object SeanimeImages {
    suspend fun get(context: Context, url: String, headers: Map<String, String>): MangaImage = withContext(Dispatchers.IO) {
        if (url.startsWith("data:")) {
            val mime = url.substringAfter("data:").substringBefore(';').substringBefore(',')
            return@withContext MangaImage(android.util.Base64.decode(url.substringAfter(','), android.util.Base64.DEFAULT), mime.ifBlank { null })
        }
        val b = Request.Builder().url(url)
        headers.forEach { (k, v) -> runCatching { b.header(k, v) } }
        NetworkClient.get(context).newBuilder().addNetworkInterceptor(dev.asfakul.yumeiro.network.PublicOnly).build().newCall(b.build()).execute().use { r ->
            if (!r.isSuccessful) error("Image failed (HTTP ${r.code})")
            MangaImage(r.body.bytes(), r.body.contentType()?.toString())
        }
    }
}

/** The extension's own settings (userConfig) as a preference screen, in the same sheet the reader uses for source settings. */
internal object SeanimeSettings {
    fun fill(screen: androidx.preference.PreferenceScreen, plugin: EcosystemRegistry.Installed) {
        val c = screen.context
        for (f in SeanimeAdapter.fieldsOf(plugin.extra[SeanimeAdapter.CONFIG])) {
            val pref: androidx.preference.Preference = when (f.type) {
                "switch" -> androidx.preference.SwitchPreferenceCompat(c).apply { setDefaultValue(f.default.toBooleanStrictOrNull() ?: false) }
                "select" -> androidx.preference.ListPreference(c).apply {
                    entries = f.options.map { it.second }.toTypedArray(); entryValues = f.options.map { it.first }.toTypedArray()
                    setDefaultValue(f.default); summaryProvider = androidx.preference.ListPreference.SimpleSummaryProvider.getInstance()
                }
                else -> androidx.preference.EditTextPreference(c).apply {
                    setDefaultValue(f.default); summaryProvider = androidx.preference.EditTextPreference.SimpleSummaryProvider.getInstance()
                }
            }
            pref.key = f.name
            pref.title = f.label
            pref.isIconSpaceReserved = false
            screen.addPreference(pref)
        }
    }
}

/**
 * Seanime torrent extensions as a stream add-on: for an opened anime or film, each one is searched with the title
 * (smart search with the episode number when it has one) and its torrents join the link list as torrents, played or
 * downloaded through TorrServer like Torrentio's.
 */
object SeanimeTorrents : StreamAddon {
    private const val TAG = "SeanimeTorrents"
    override val id = "seanime-torrents"
    override val label = "Seanime torrents"
    override val needsIds = false

    override fun enabled(context: Context): Boolean = SeanimeAdapter.ready(context, SeanimeAdapter.Kind.TORRENT).isNotEmpty()

    override fun streams(context: Context, request: StreamRequest): Flow<LinkEvent> = channelFlow {
        val app = context.applicationContext
        val media = SeanimeAdapter.mediaOf(request.title, year = request.year)
        val ep = request.episode
        for ((p, f) in SeanimeAdapter.ready(app, SeanimeAdapter.Kind.TORRENT)) launch {
            try {
                val mod = SeanimeModule(app, p, f)
                val st = SeanimeAdapter.settings(p)
                val smart = (st["canSmartSearch"] as? JsonPrimitive)?.booleanOrNull == true
                val res = if (smart) mod.call("smartSearch", buildJsonObject {
                    put("media", media); put("query", request.title); put("batch", false); put("episodeNumber", ep ?: 0)
                    put("resolution", ""); put("anidbAID", 0); put("anidbEID", 0); put("bestReleases", false)
                }) else mod.call("search", buildJsonObject { put("media", media); put("query", if (ep != null) "${request.title} ${"%02d".format(ep)}" else request.title) })
                val list = SeanimeAdapter.torrentsOf(res).filter { SeanimeAdapter.fits(it, ep) }.sortedByDescending { it.seeders }.take(SeanimeAdapter.MAX_TORRENTS)
                var asked = 0
                for (t in list) {
                    val magnet = t.magnet ?: t.hash?.let { dev.asfakul.yumeiro.stream.LinkHosts.magnetFromHash(it, t.name) }
                        ?: if (asked++ < 8) runCatching { (mod.call("getTorrentMagnetLink", t.raw) as? JsonPrimitive)?.contentOrNull?.takeIf { it.startsWith("magnet:", true) } }.getOrNull() else null
                    if (magnet != null) send(LinkEvent.Skipped("Torrent · ${p.name}: ${t.name.take(120)}", magnet, SkipKind.TORRENT))
                }
            } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
                send(LinkEvent.Skipped("${p.name}: ${ScriptRuntime.STOPPED}", kind = SkipKind.TIMEOUT))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.w(TAG, "${p.name}: ${e.message}")
                send(LinkEvent.Skipped("${p.name}: ${(e.message ?: e.javaClass.simpleName).take(160)}"))
            }
        }
    }.flowOn(Dispatchers.IO)
}
