/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.ecosystem

import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.sources.SourceHub
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

/**
 * ADR-047: one parser per repository *format*, all producing the same [ParsedRepo]. A parser only
 * reads JSON; it never downloads, installs or runs anything. Which runtime runs the plugins is
 * the job of the ecosystem's [RuntimeAdapter], looked up by [ParsedRepo.ecosystem].
 *
 * Formats (read from the projects themselves, see ADR-047 for commits):
 * - CloudStream `repo.json`: `{name, manifestVersion, pluginLists}` and no `id`/`packageName`.
 *   Detected only; the existing CloudStream loader handles it, unchanged.
 * - Nuvio `manifest.json`: an object `{name, version, scrapers:[{id, filename, …}]}` (NuvioStreaming
 *   PluginModels) or a bare array of the scraper objects (tapframe/nuvio-providers HEAD).
 * - Vega `manifest.json`: a bare array of `{display_name, value, version, type, disabled}`; code is
 *   `dist/<value>/<file>.js` next to the manifest.
 * - SkyStream `repo.json` (`{name, id|packageName, pluginLists}`) and `mega_repo.json`
 *   (`{name, id, repos:[repo.json urls]}`); plugin lists are arrays of `{packageName, url: *.sky}`.
 */
data class PluginEntry(
    val id: String,
    val name: String,
    val version: String,
    /** File name → absolute URL of the code the adapter needs. */
    val files: Map<String, String>,
    val types: List<String> = emptyList(),
    val lang: String? = null,
    val icon: String? = null,
    val disabled: Boolean = false,
    /** R28 item 19: SHA-256 (hex) the repository publishes for the single code file; checked at install. */
    val sha256: String? = null,
    /** R28 item 39: the plugin's own manifest when the adapter needs more of it than the fields above (Sora). Saved with the plugin. */
    val meta: JsonObject? = null,
) {
    /** 18+ only: offered (and run) only while 18+ content is on for this profile. */
    val adult: Boolean get() = types.any { it.equals("nsfw", true) }
}

data class ParsedRepo(
    val ecosystem: SourceHub.Ecosystem,
    val format: String,
    val name: String,
    val plugins: List<PluginEntry>,
    /** More JSON files this repo points to (SkyStream plugin lists or child repos). */
    val children: List<String> = emptyList(),
)

interface ManifestParser {
    val format: String
    fun accepts(root: JsonElement): Boolean
    fun parse(root: JsonElement, sourceUrl: String): ParsedRepo
}

object RepoFormats {
    internal val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** Order matters only where shapes overlap: SkyStream before CloudStream (both use `pluginLists`). */
    val parsers: List<ManifestParser> = listOf(SeanimeParser, SkyStreamRepoParser, CloudStreamRepoParser, NuvioManifestParser, VegaManifestParser, ZangetsuManifestParser, HikariRepoParser, SoraModuleParser, MiruIndexParser)

    /** The parser for [text], or null when no format matches (not JSON, or another kind of file). */
    fun parse(text: String, sourceUrl: String): ParsedRepo? {
        val clean = text.trimStart('\uFEFF', ' ', '\n', '\r', '\t')
        // #109 item 6: MiruTime repositories are YAML (index.yaml), or a single plugin .lua.
        val root = runCatching { json.parseToJsonElement(clean) }.getOrNull()
            ?: return MiruIndexParser.single(clean, sourceUrl) ?: MiniYaml.parse(clean)?.takeIf { MiruIndexParser.accepts(it) }?.let { MiruIndexParser.parse(it, sourceUrl) }
        val p = parsers.firstOrNull { runCatching { it.accepts(root) }.getOrDefault(false) } ?: return null
        return p.parse(root, sourceUrl)
    }

    /** Folder of [url] with a trailing slash (`…/manifest.json` → `…/`), query and fragment dropped. */
    fun baseOf(url: String): String = url.substringBefore('#').substringBefore('?').substringBeforeLast('/') + "/"

    /** [ref] resolved against [base] (absolute links pass through; `./x` and `/x` are handled). */
    fun resolve(base: String, ref: String): String {
        val r = ref.trim()
        if (r.startsWith("http://") || r.startsWith("https://") || r.startsWith(EcosystemRegistry.LOCAL_SCHEME)) return r
        if (r.startsWith("//")) return base.substringBefore("//") + r
        if (r.startsWith("/")) {
            val scheme = base.substringBefore("://")
            val host = base.substringAfter("://").substringBefore('/')
            return "$scheme://$host$r"
        }
        return baseOf(base) + r.removePrefix("./")
    }

    internal fun JsonObject.s(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
    internal fun JsonObject.b(k: String): Boolean? = (this[k] as? JsonPrimitive)?.let { it.booleanOrNull ?: it.contentOrNull?.toBooleanStrictOrNull() }
    internal fun JsonObject.strings(k: String): List<String> = when (val v = this[k]) {
        is JsonArray -> v.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        is JsonPrimitive -> listOfNotNull(v.contentOrNull)
        else -> emptyList()
    }
    internal fun JsonElement.objects(): List<JsonObject> = (this as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }

    /** Ids become folder names: keep them plain so a hostile manifest can't escape the folder. */
    fun safeId(raw: String): String = buildString {
        for (c in raw.take(80)) append(if (c.isLetterOrDigit() || c == '-' || c == '_' || c == '.') c else '_')
    }.trim('.').ifBlank { "plugin" }
}

/** CloudStream repo.json. Recognised so it is routed to the existing, untouched loader. */
object CloudStreamRepoParser : ManifestParser {
    override val format = "cloudstream-repo"
    override fun accepts(root: JsonElement): Boolean =
        root is JsonObject && root["pluginLists"] is JsonArray && !root.containsKey("id") && !root.containsKey("packageName")

    override fun parse(root: JsonElement, sourceUrl: String): ParsedRepo = with(RepoFormats) {
        val o = root as JsonObject
        ParsedRepo(SourceHub.Ecosystem.CLOUDSTREAM, format, o.s("name") ?: tr(R.string.cloudstream_repository, "CloudStream repository"), emptyList(),
            o.strings("pluginLists").map { resolve(sourceUrl, it) })
    }
}

/** Nuvio: object form (app's PluginModels) or bare-array form (nuvio-providers). */
object NuvioManifestParser : ManifestParser {
    override val format = "nuvio-manifest"
    private fun isScraper(o: JsonObject) = o.containsKey("filename") && o.containsKey("id")
    override fun accepts(root: JsonElement): Boolean = when (root) {
        is JsonObject -> root["scrapers"] is JsonArray
        is JsonArray -> with(RepoFormats) { root.objects().let { l -> l.isNotEmpty() && l.any(::isScraper) } }
        else -> false
    }

    override fun parse(root: JsonElement, sourceUrl: String): ParsedRepo = with(RepoFormats) {
        val name = (root as? JsonObject)?.s("name") ?: tr(R.string.nuvio_scrapers, "Nuvio scrapers")
        val list = (root as? JsonObject)?.get("scrapers") ?: root
        val plugins = list.objects().filter(::isScraper).map { o ->
            val id = safeId(o.s("id")!!)
            PluginEntry(
                id = id, name = o.s("name") ?: id, version = o.s("version") ?: "0",
                files = mapOf("scraper.js" to resolve(sourceUrl, o.s("filename")!!)),
                types = o.strings("supportedTypes"), icon = o.s("logo"),
                disabled = o.b("enabled") == false,
            )
        }
        ParsedRepo(SourceHub.Ecosystem.NUVIO, format, name, plugins)
    }
}

/**
 * R28 item 19: a Zangetsu provider repository: `index.json` = `{name, description, sources:[{id, name, version, type,
 * lang, file, logo?, nsfw?}]}` with `file` relative to the manifest (format from the public zangetsu-providers README).
 */
object ZangetsuManifestParser : ManifestParser {
    override val format = "zangetsu-index"
    const val FILE = "source.js"
    private fun isSource(o: JsonObject) = o.containsKey("id") && o.containsKey("file")
    override fun accepts(root: JsonElement): Boolean = with(RepoFormats) {
        root is JsonObject && root["sources"] is JsonArray && !root.containsKey("scrapers") &&
            root["sources"]!!.objects().let { l -> l.isNotEmpty() && l.any(::isSource) }
    }

    override fun parse(root: JsonElement, sourceUrl: String): ParsedRepo = with(RepoFormats) {
        val o = root as JsonObject
        val plugins = o["sources"]!!.objects().filter(::isSource).map { s ->
            val id = safeId(s.s("id")!!)
            PluginEntry(
                id = id, name = s.s("name") ?: id, version = s.s("version") ?: "0",
                files = mapOf(FILE to resolve(sourceUrl, s.s("file")!!)),
                // 18+ sources wait for the profile's 18+ switch, like Mihon / Aniyomi NSFW extensions.
                types = listOfNotNull(s.s("type")) + (if (s.b("nsfw") == true) listOf("nsfw") else emptyList()),
                lang = s.s("lang"), icon = s.s("logo")?.let { resolve(sourceUrl, it) },
            )
        }
        ParsedRepo(SourceHub.Ecosystem.ZANGETSU, format, o.s("name") ?: "Zangetsu providers", plugins)
    }
}

/**
 * R28 item 19: a Hikari extension repository: `repo.json` = `{name, description, plugins:[{name, description,
 * url, version, fileHash: "sha256-<hex>", tvTypes}]}`. `.hiki` files run through [HikariAdapter]. `.cs3` entries
 * are CloudStream plugins: they are listed as not offered here, because Yumeiro already runs them from
 * their own CloudStream repositories; the two bundle files that pack many `.cs3` are skipped for the same reason.
 */
object HikariRepoParser : ManifestParser {
    override val format = "hikari-repo"
    const val FILE = "plugin.hiki"
    private fun urlOf(o: JsonObject) = with(RepoFormats) { o.s("url") }
    private fun isHiki(o: JsonObject) = urlOf(o)?.substringBefore('?')?.let { it.endsWith(".hiki", true) || it.endsWith(".cs3", true) } == true
    override fun accepts(root: JsonElement): Boolean = with(RepoFormats) {
        root is JsonObject && root["plugins"] is JsonArray && root["plugins"]!!.objects().let { l -> l.isNotEmpty() && l.any(::isHiki) }
    }

    /**
     * Hikari repositories don't mark 18+ extensions. These are the ones in the public repository that serve
     * 18+ content (from their own descriptions and home rows), plus a name check for new ones.
     */
    val ADULT_IDS = setOf(
        "51cg", "91dju", "91kanpian", "91sanji", "91she", "91tanhua", "archivebate", "chaturbate", "czsav", "fanhaowu",
        "fkbae", "funlove", "haijiao", "hailuan", "haosetv", "hanime1", "hanimetv", "hstream", "iwara", "javopen", "krx18",
        "leakporner", "lexotic", "livecamrips", "missav", "mrds", "oppai", "pimpbunny", "porn4fans", "pornbimbo",
        "pornhoarder", "ppjav", "sehu", "showcamrips", "tubes", "watchhentai", "xfree", "2dhive",
    )
    private val ADULT_NAME = Regex("""(?i)(porn|hentai|\bjav\b|xxx|nsfw|18\+|\bsex|onlyfans|erotic|\bmilf|nude)""")
    val BUNDLES = setOf("cncverse", "phisher")

    fun adult(id: String, name: String): Boolean = id.lowercase() in ADULT_IDS || ADULT_NAME.containsMatchIn(name) || ADULT_NAME.containsMatchIn(id)

    override fun parse(root: JsonElement, sourceUrl: String): ParsedRepo = with(RepoFormats) {
        val o = root as JsonObject
        val plugins = o["plugins"]!!.objects().filter(::isHiki).map { p ->
            val url = resolve(sourceUrl, urlOf(p)!!)
            val file = url.substringBefore('?').substringAfterLast('/')
            val id = safeId(file.substringBeforeLast('.'))
            val name = p.s("name") ?: id
            val kinds = p.strings("tvTypes")
            PluginEntry(
                id = id, name = name, version = p.s("version") ?: "0",
                files = mapOf(FILE to url),
                types = kinds + (if (adult(id, name)) listOf("nsfw") else emptyList()),
                disabled = !file.endsWith(".hiki", true) || id.lowercase() in BUNDLES,
                sha256 = p.s("fileHash")?.removePrefix("sha256-")?.lowercase()?.takeIf { it.length == 64 && it.all { c -> c in "0123456789abcdef" } },
            )
        }
        ParsedRepo(SourceHub.Ecosystem.HIKARI, format, o.s("name") ?: "Hikari extensions", plugins)
    }
}

/** Vega: bare array of providers, code in `dist/<value>/`. */
object VegaManifestParser : ManifestParser {
    override val format = "vega-manifest"
    /** Files a Vega provider build has; `episodes` and `settings` are optional. */
    val FILES = listOf("catalog", "posts", "meta", "stream", "episodes")
    val REQUIRED = setOf("catalog", "posts", "meta", "stream")

    override fun accepts(root: JsonElement): Boolean = with(RepoFormats) {
        root is JsonArray && root.objects().let { l -> l.isNotEmpty() && l.any { it.containsKey("display_name") && it.containsKey("value") && it.containsKey("version") } }
    }

    override fun parse(root: JsonElement, sourceUrl: String): ParsedRepo = with(RepoFormats) {
        val base = baseOf(sourceUrl)
        val plugins = root.objects().filter { it.s("value") != null && it.s("display_name") != null }.map { o ->
            val value = safeId(o.s("value")!!)
            PluginEntry(
                id = value, name = o.s("display_name")!!, version = o.s("version") ?: "0",
                files = FILES.associate { f -> "$f.js" to "${base}dist/$value/$f.js" },
                types = listOfNotNull(o.s("type")), icon = o.s("icon"),
                disabled = o.b("disabled") == true,
            )
        }
        ParsedRepo(SourceHub.Ecosystem.VEGA, format, tr(R.string.vega_providers, "Vega providers"), plugins)
    }
}

/** SkyStream repo.json / mega_repo.json. Plugins are `.sky` zips listed in the plugin lists. */
object SkyStreamRepoParser : ManifestParser {
    override val format = "skystream-repo"
    override fun accepts(root: JsonElement): Boolean = root is JsonObject && root.containsKey("name") &&
        (root.containsKey("id") || root.containsKey("packageName")) && (root["pluginLists"] is JsonArray || root["repos"] is JsonArray)

    override fun parse(root: JsonElement, sourceUrl: String): ParsedRepo = with(RepoFormats) {
        val o = root as JsonObject
        val children = (o.strings("pluginLists") + o.strings("repos")).map { resolve(sourceUrl, it) }
        ParsedRepo(SourceHub.Ecosystem.SKYSTREAM, format, o.s("name") ?: tr(R.string.skystream_repository, "SkyStream repository"), emptyList(), children)
    }

    /**
     * A SkyStream plugin list (array of `{packageName, name, version, url, baseUrl, languages,
     * categories}`, as in akashdh11/skystream-plugins dist/plugins.json). F-05-S: `version` may be a
     * number; the first language is the plugin's language; categories are its types.
     */
    fun parsePluginList(root: JsonElement, sourceUrl: String): List<PluginEntry> = with(RepoFormats) {
        root.objects().filter { it.s("packageName") != null && it.s("url") != null }.take(MAX_PLUGINS).map { p ->
            val id = safeId(p.s("packageName")!!)
            PluginEntry(id, p.s("name") ?: id, p.s("version") ?: "0", mapOf(SKY_FILE to resolve(sourceUrl, p.s("url")!!)),
                (p.strings("tvTypes") + p.strings("categories")).distinct(), p.s("lang") ?: p.strings("languages").firstOrNull(),
                p.s("iconUrl") ?: p.s("icon"), disabled = p.b("disabled") == true)
        }
    }

    /** True for a SkyStream plugin list: a JSON array whose entries have packageName and a .sky url. */
    fun isPluginList(root: JsonElement): Boolean = with(RepoFormats) {
        val list = root.objects()
        list.isNotEmpty() && list.all { it.s("packageName") != null && it.s("url") != null } && list.any { it.s("url")!!.substringBefore('?').endsWith(".sky") }
    }

    const val SKY_FILE = "plugin.sky"
    /** F-05-S: at most this many plugin lists / child repos are read for one repository. */
    const val MAX_CHILDREN = 16
    const val MAX_PLUGINS = 300
}

/**
 * R28 item 39: Sora (Sulfur) modules. A module is one JSON manifest (`{sourceName, author, iconUrl, version, language,
 * baseUrl, searchBaseUrl, scriptUrl, asyncJS?, streamAsyncJS?, softsub?, type?}`, format from soradocs.readthedocs.io)
 * and the script it points to. A link can be one manifest, a list of manifests, or `{modules:[...]}`. Whether a module
 * is video, manga or novel is decided from its script after download (SoraAdapter.kindOf), as Sora itself does.
 */
object SoraModuleParser : ManifestParser {
    override val format = "sora-module"
    const val FILE = "module.js"
    private fun isModule(o: JsonObject) = with(RepoFormats) { o.s("sourceName") != null && o.s("scriptUrl") != null }
    private fun list(root: JsonElement): List<JsonObject> = with(RepoFormats) {
        when {
            root is JsonObject && isModule(root) -> listOf(root)
            root is JsonObject && root["modules"] is JsonArray -> root["modules"]!!.objects().filter(::isModule)
            root is JsonArray -> root.objects().filter(::isModule)
            else -> emptyList()
        }
    }
    override fun accepts(root: JsonElement): Boolean = list(root).isNotEmpty()

    override fun parse(root: JsonElement, sourceUrl: String): ParsedRepo = with(RepoFormats) {
        val mods = list(root).take(SkyStreamRepoParser.MAX_PLUGINS)
        val plugins = mods.map { m ->
            val name = m.s("sourceName")!!
            val lang = m.s("language")
            val id = safeId(name.lowercase() + (lang?.let { "_" + it.lowercase() } ?: ""))
            val kind = m.s("type") ?: m.s("category")
            PluginEntry(
                id = id, name = name, version = m.s("version") ?: "0",
                files = mapOf(FILE to resolve(sourceUrl, m.s("scriptUrl")!!)),
                types = listOfNotNull(kind) + (if (m.b("nsfw") == true || m.b("adult") == true) listOf("nsfw") else emptyList()),
                lang = lang?.take(40), icon = m.s("iconUrl")?.let { resolve(sourceUrl, it) },
                meta = m,
            )
        }.distinctBy { it.id }
        val name = (root as? JsonObject)?.let { it.s("name") ?: if (mods.size == 1) it.s("sourceName") else null } ?: "Sora modules"
        ParsedRepo(SourceHub.Ecosystem.SORA, format, name, plugins)
    }
}
