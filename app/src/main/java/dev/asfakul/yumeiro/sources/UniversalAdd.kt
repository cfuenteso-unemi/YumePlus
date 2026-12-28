/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources

import dev.asfakul.yumeiro.l10n.tr
import dev.asfakul.yumeiro.R
import dev.asfakul.yumeiro.text.RegexCache

import android.content.Context
import android.net.Uri
import dev.asfakul.yumeiro.network.NetworkClient
import dev.asfakul.yumeiro.online.ExtensionManager
import dev.asfakul.yumeiro.online.normalizeRepoUrl
import dev.asfakul.yumeiro.sources.js.JsSources
import dev.asfakul.yumeiro.sources.servers.HomeServers
import dev.asfakul.yumeiro.sources.stremio.StremioAddons
import dev.asfakul.yumeiro.sources.tachiyomi.TachiyomiExtensions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipInputStream

// Precompiled once (never during composition, scrolling or per call): see docs/STABILITY-R15.md.
private val RX_UNIVERSALADD_1 = Regex("""^https?://github\.com/([^/]+)/([^/?#]+?)(?:\.git)?(?:/(?:tree|blob)/([^/]+)(/.*)?)?/?$""")

/**
 * "Add anything": one field (or one file) for every extension format Yumeiro runs. The user never
 * has to know which app an extension was made for; the link or file contents decide.
 *
 * | Paste or open                                                   | Detected as        | Engine                |
 * |-----------------------------------------------------------------|--------------------|-----------------------|
 * | `.cs3` file or link (zip with `manifest.json` + pluginClassName) | CloudStream plugin | ExtensionManager      |
 * | `repo.json` with `pluginLists`, `cloudstreamrepo://`, short code | CloudStream repo   | ExtensionManager      |
 * | `plugins.json` (array of `internalName` + `url`)                 | CloudStream list   | ExtensionManager      |
 * | `index.min.json` / v2 store, `aniyomi://` `tachiyomi://` `mihon://` | Aniyomi or Mihon repo (by package names) | TachiyomiExtensions |
 * | Extension `.apk` (manifest feature `tachiyomi.(anime)extension`) | Aniyomi or Mihon   | TachiyomiExtensions   |
 * | Stremio `manifest.json`, `stremio://`                            | Stremio add-on     | StremioAddons         |
 * | Mangayomi `index.json` (`sourceCodeUrl`), `mangayomi://`         | JavaScript repo    | JsSources             |
 * | Sora module manifest (`sourceName` + `scriptUrl`), `sora://`     | Sora module        | EcosystemRegistry     |
 * | Legado book sources (`bookSourceUrl`), `legado://` `yuedu://`    | Legado sources     | NovelSources          |
 * | LNReader `plugins.min.json`, `lnreader://`                       | LNReader list      | NovelSources          |
 * | `anymex://` (AnymeX shares Mangayomi / Aniyomi / Sora links)     | what the link is   | as above              |
 * | Jellyfin / Emby / Plex address                                   | Home server        | HomeServers (sign-in) |
 *
 * Detection is split into pure functions ([hint], [sniff], [candidates]) so it is unit tested
 * without a network.
 */
object UniversalAdd {
    enum class Kind(val label: String) {
        CS_PLUGIN(tr(R.string.cloudstream_extension, "CloudStream extension")),
        CS_REPO(tr(R.string.cloudstream_repository, "CloudStream repository")),
        CS_LIST(tr(R.string.cloudstream_plugin_list, "CloudStream plugin list")),
        ANIYOMI_REPO(tr(R.string.aniyomi_repository, "Aniyomi repository")),
        MIHON_REPO(tr(R.string.mihon_repository, "Mihon repository")),
        TACHI_REPO(tr(R.string.aniyomi_or_mihon_repository, "Aniyomi or Mihon repository")),
        TACHI_APK(tr(R.string.aniyomi_or_mihon_extension, "Aniyomi or Mihon extension")),
        STREMIO(tr(R.string.stremio_add_on, "Stremio add-on")),
        JS_REPO(tr(R.string.javascript_mangayomi_repository, "JavaScript (Mangayomi) repository")),
        JELLYFIN(tr(R.string.jellyfin_server, "Jellyfin server")),
        EMBY(tr(R.string.emby_server, "Emby server")),
        PLEX(tr(R.string.plex_server, "Plex server")),
        // F-05 step 1 (ADR-032): recognised so they are not mistaken for CloudStream; running them comes later.
        SKYSTREAM_REPO(tr(R.string.skystream_repository, "SkyStream repository")),
        SKY_PLUGIN(tr(R.string.skystream_plugin_sky, "SkyStream plugin (.sky)")),
        NUVIO_REPO(tr(R.string.nuvio_scrapers_repository, "Nuvio scrapers repository")),
        VEGA_REPO(tr(R.string.vega_providers_repository, "Vega providers repository")),
        /** R28 item 19. */
        ZANGETSU_REPO(tr(R.string.ua_kind_zangetsu, "Zangetsu providers repository")),
        /** R28 item 19. */
        HIKARI_REPO(tr(R.string.ua_kind_hikari, "Hikari extensions repository")),
        /** R28 item 39: Sora (Sulfur) modules: video ones join Sources, manga ones the reader, novel ones Novels. */
        SORA_MODULE(tr(R.string.ua_kind_sora, "Sora module")),
        /** #109 item 6: a MiruTime index.yaml (or one plugin .lua): novel, manga and video Lua plugins. */
        MIRUTIME_REPO(tr(R.string.ua_kind_mirutime, "MiruTime plugins")),
        /** r72 item 44: a Seanime marketplace (raw JSON list) or one Seanime extension manifest. */
        SEANIME(tr(R.string.ua_kind_seanime, "Seanime extensions")),
        /** R28 item 39: Legado (阅读) book sources, read in Novels. */
        LEGADO_SOURCES(tr(R.string.ua_kind_legado, "Legado book sources")),
        /** R28 item 39: an LNReader plugin list, read in Novels. */
        LNREADER_REPO(tr(R.string.ua_kind_lnreader, "LNReader plugin list")),
        /** r54 item 33: any other website with titles on its front page becomes a source (sources/websites). */
        WEBSITE(tr(R.string.ua_kind_website, "Website")),
        ;

        /** F-05: formats Yumeiro recognises but can't run in this version (Nuvio runs once `scripts_nuvio` is on, ADR-057). */
        val notYet: Boolean get() = this == SKY_PLUGIN ||
            (this == SKYSTREAM_REPO && !dev.asfakul.yumeiro.FeatureFlags.isOn(dev.asfakul.yumeiro.FeatureFlags.Flag.SCRIPTS_SKYSTREAM)) ||
            (this == NUVIO_REPO && !dev.asfakul.yumeiro.FeatureFlags.isOn(dev.asfakul.yumeiro.FeatureFlags.Flag.SCRIPTS_NUVIO))
    }

    /** F-05: the message for a recognised format that this version can't run. */
    fun notYetMessage(kind: Kind): String =
        tr(R.string.ua_not_yet, "This is a %1\$s. Yumeiro recognises it, but can't run it in this version yet. Nothing was added.", kind.label)

    /** What happened. [needsSignIn] is set for home servers: the user still has to sign in. */
    /** [extensionKey]: the installed extension (item 84 F: the sheet then asks Videos / Shorts / Both). */
    data class Outcome(val kind: Kind, val message: String, val needsSignIn: HomeServers.Kind? = null, val url: String? = null, val extensionKey: String? = null)

    /** A link cleaned up, with the kind its scheme already tells (if any). */
    data class Hint(val url: String, val kind: Kind? = null, val shortCode: String? = null)

    private val SHORT_CODE = Regex("^[A-Za-z0-9!_-]{2,64}$")

    /** Reads the scheme / shape of what was pasted. Pure. */
    fun hint(raw: String): Hint {
        val s = raw.trim().trim('"', '\'', '<', '>')
        fun query(u: String, vararg keys: String): String? = keys.firstNotNullOfOrNull { k ->
            RegexCache.get("""[?&]$k=([^&]+)""").find(u)?.groupValues?.get(1)?.let { java.net.URLDecoder.decode(it, "UTF-8") }
        }
        val lower = s.lowercase()
        return when {
            lower.startsWith("cloudstreamrepo://") || lower.startsWith("https://cs.repo/") -> Hint(normalizeRepoUrl(s), Kind.CS_REPO)
            lower.startsWith("stremio://") -> Hint(StremioAddons.normalize(s), Kind.STREMIO)
            lower.startsWith("aniyomi://") -> Hint(withScheme(query(s, "url") ?: s.substringAfter("://")), Kind.ANIYOMI_REPO)
            lower.startsWith("tachiyomi://") || lower.startsWith("mihon://") -> Hint(withScheme(query(s, "url") ?: s.substringAfter("://")), Kind.TACHI_REPO)
            lower.startsWith("mangayomi://") -> Hint(withScheme(query(s, "url", "anime", "manga") ?: s.substringAfter("://")), Kind.JS_REPO)
            // R28 item 39: other apps' add links carry the real link in a parameter (or after the scheme).
            lower.startsWith("sora://") -> Hint(withScheme(query(s, "url", "module") ?: wrapped(s)), Kind.SORA_MODULE)
            lower.startsWith("legado://") || lower.startsWith("yuedu://") -> Hint(withScheme(query(s, "src", "url") ?: wrapped(s)), Kind.LEGADO_SOURCES)
            lower.startsWith("lnreader://") -> Hint(withScheme(query(s, "url") ?: wrapped(s)), Kind.LNREADER_REPO)
            lower.startsWith("anymex://") || lower.startsWith("dartotsu://") -> Hint(withScheme(query(s, "url", "anime", "manga", "novel", "repo") ?: wrapped(s)))
            !s.contains('.') && !s.contains('/') && SHORT_CODE.matches(s) -> Hint(s, Kind.CS_REPO, shortCode = s)
            else -> {
                val u = withScheme(s)
                val path = u.substringBefore('?').substringBefore('#').lowercase()
                val k = when {
                    path.endsWith(".cs3") -> Kind.CS_PLUGIN
                    path.endsWith(".apk") -> Kind.TACHI_APK
                    path.endsWith("/index.min.json") || path.endsWith("/index.pb") || path.endsWith("/index.pb.gz") -> Kind.TACHI_REPO
                    else -> null
                }
                Hint(u, k)
            }
        }
    }

    /** `app://add-repo/https://host/x.json` or `app://host/x.json`: the link after the scheme (and an action word). */
    internal fun wrapped(s: String): String {
        val rest = s.substringAfter("://")
        val first = rest.substringBefore('/')
        return if (!first.contains('.') && rest.contains('/')) rest.substringAfter('/').let { java.net.URLDecoder.decode(it, "UTF-8") } else rest
    }

    private fun withScheme(u: String): String = u.trim().let { if (it.startsWith("http://") || it.startsWith("https://")) it else "https://$it" }

    /**
     * Where to look when the link itself isn't a known file: the link, then the files each format
     * keeps at a fixed place (GitHub repo pages map to their raw branches). Pure.
     */
    fun candidates(url: String): List<String> {
        val clean = url.trim().removeSuffix("/")
        val out = LinkedHashSet<String>()
        val gh = RX_UNIVERSALADD_1.find(clean)
        if (gh != null) {
            val (o, r, branch, path) = gh.destructured
            val p = path.trim('/')
            val raw = "https://raw.githubusercontent.com/$o/$r"
            if (p.contains('.')) { out += "$raw/${branch.ifBlank { "HEAD" }}/$p"; return out.toList() }
            val branches = if (branch.isNotBlank()) listOf(branch) else listOf("builds", "repo", "main", "master")
            val sub = if (p.isBlank()) "" else "$p/"
            // r72 item 41: each file on every branch before the next file, so a repository file anywhere wins over a bare
            // plugin list (Kekik keeps plugins.json on builds and repo.json on master).
            for (f in listOf("repo.json", "index.min.json", "plugins.json", "index.json", "manifest.json")) for (b in branches) out += "$raw/$b/$sub$f"
            // #109 item 6: MiruTime repositories keep an index.yaml on their default branch.
            out += "$raw/${branch.ifBlank { "HEAD" }}/${sub}index.yaml"
            return out.toList()
        }
        out += clean
        val path = clean.substringBefore('?').substringBefore('#')
        val lastSeg = path.substringAfterLast('/')
        if (!lastSeg.contains('.') || path.count { it == '/' } <= 2) {
            for (f in listOf("manifest.json", "repo.json", "index.min.json", "plugins.json", "index.json")) out += "$path/$f"
            out += "$path/System/Info/Public"
            out += "$path/identity"
        }
        return out.toList()
    }

    /** Decides the kind from a downloaded body. Pure; [bytes] may be the first few KB only for binaries. */
    fun sniff(url: String, bytes: ByteArray): Kind? {
        if (bytes.size >= 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) return zipKind(bytes)
        val text = bytes.decodeToString().trimStart('\uFEFF', ' ', '\n', '\r', '\t')
        if (text.startsWith("<")) {
            return if (text.contains("<MediaContainer") && text.contains("machineIdentifier")) Kind.PLEX else null
        }
        // r72 item 44: Seanime marketplaces and manifests (id, name, a Seanime type and a manifest, payload or code).
        if ((text.startsWith("{") || text.startsWith("[")) &&
            runCatching { dev.asfakul.yumeiro.sources.ecosystem.SeanimeParser.accepts(kotlinx.serialization.json.Json.parseToJsonElement(text)) }.getOrDefault(false)
        ) return Kind.SEANIME
        if (text.startsWith("{")) {
            val o = runCatching { JSONObject(text) }.getOrNull() ?: return null
            return when {
                // R28 item 39: a Sora module manifest, a Sora module list, one Legado book source.
                o.has("sourceName") && o.has("scriptUrl") -> Kind.SORA_MODULE
                o.optJSONArray("modules")?.optJSONObject(0)?.let { it.has("sourceName") && it.has("scriptUrl") } == true -> Kind.SORA_MODULE
                o.has("bookSourceUrl") && (o.has("ruleSearch") || o.has("ruleContent")) -> Kind.LEGADO_SOURCES
                // F-05: SkyStream repositories also list "pluginLists" but carry a packageName (CloudStream ones never do), or "repos" + id.
                o.has("pluginLists") && o.has("packageName") -> Kind.SKYSTREAM_REPO
                o.optJSONArray("repos") != null && o.has("id") && !o.has("resources") -> Kind.SKYSTREAM_REPO
                o.has("pluginLists") -> Kind.CS_REPO
                o.optJSONArray("scrapers") != null -> Kind.NUVIO_REPO
                // R28 item 19: Zangetsu's index.json (sources with a .js file each).
                o.optJSONArray("sources")?.optJSONObject(0)?.let { it.has("file") && it.has("id") } == true -> Kind.ZANGETSU_REPO
                o.optJSONArray("plugins")?.optJSONObject(0)?.optString("url")?.substringBefore('?')?.let { it.endsWith(".hiki") || it.endsWith(".cs3") } == true -> Kind.HIKARI_REPO
                o.has("resources") && (o.has("catalogs") || o.has("types")) && o.has("id") -> Kind.STREMIO
                o.optJSONObject("meta")?.let { it.has("signingKeyFingerprint") || it.has("name") } == true || o.has("index_v2") -> Kind.TACHI_REPO
                o.has("ProductName") || (o.has("ServerName") && o.has("Version") && o.has("Id")) ->
                    if (o.optString("ProductName").contains("Emby", true)) Kind.EMBY else Kind.JELLYFIN
                else -> null
            }
        }
        if (text.startsWith("[")) {
            val a = runCatching { JSONArray(text) }.getOrNull() ?: return null
            val items = (0 until minOf(a.length(), 50)).mapNotNull { a.optJSONObject(it) }
            if (items.isEmpty()) return null
            return when {
                items.any { it.has("internalName") && it.has("url") } -> Kind.CS_LIST
                items.any { it.has("display_name") && it.has("value") && it.has("version") } -> Kind.VEGA_REPO
                items.any { it.has("pkg") && it.has("apk") } ->
                    if (items.any { it.optString("pkg").contains(".animeextension.") }) Kind.ANIYOMI_REPO else Kind.MIHON_REPO
                items.any { it.has("sourceCodeUrl") || (it.has("baseUrl") && (it.has("itemType") || it.has("isManga"))) } -> Kind.JS_REPO
                // R28 item 39: Sora module lists, Legado book source lists, LNReader plugin lists.
                items.any { it.has("sourceName") && it.has("scriptUrl") } -> Kind.SORA_MODULE
                items.any { it.has("bookSourceUrl") && (it.has("ruleSearch") || it.has("ruleContent")) } -> Kind.LEGADO_SOURCES
                items.any { it.has("id") && it.has("site") && it.has("lang") && it.optString("url").substringBefore('?').endsWith(".js") } -> Kind.LNREADER_REPO
                else -> null
            }
        }
        // #109 item 6: MiruTime repositories are YAML (sources: / languages:) or a single plugin .lua.
        if (dev.asfakul.yumeiro.sources.ecosystem.MiruIndexParser.looksLike(text)) return Kind.MIRUTIME_REPO
        // Protobuf store index (Mihon v2) has no text marker; trust the file name.
        val path = url.substringBefore('?').lowercase()
        if (path.endsWith("/index.pb") || path.endsWith("/index.pb.gz")) return Kind.TACHI_REPO
        return null
    }

    private const val MANIFEST_MAX = 1L shl 20

    private fun zipKind(bytes: ByteArray): Kind? = runCatching {
        ZipInputStream(bytes.inputStream()).use { z ->
            var apk = false
            var skyJson = false
            var skyJs = false
            while (true) {
                val e = z.nextEntry ?: break
                when (e.name) {
                    // AUD-ZIP: capped read; a zip bomb's manifest throws instead of filling the memory.
                    "manifest.json" -> if (z.readNBytesCompat(MANIFEST_MAX).decodeToString().contains("pluginClassName")) return Kind.CS_PLUGIN
                    "AndroidManifest.xml" -> apk = true
                    "plugin.json" -> skyJson = true
                    "plugin.js" -> skyJs = true
                }
            }
            when {
                apk -> Kind.TACHI_APK
                skyJson && skyJs -> Kind.SKY_PLUGIN
                else -> null
            }
        }
    }.getOrNull()

    // region install

    private const val MAX_BYTES = 64L * 1024 * 1024

    /** Detects what [raw] is and adds it with the right engine. */
    suspend fun add(context: Context, raw: String): Result<Outcome> = withContext(Dispatchers.IO) {
        runCatching {
            Bridges.start(context.applicationContext)
            var h = hint(raw)
            h.shortCode?.let { code -> h = hint(resolveShortCode(context, code)) }
            when (h.kind) {
                Kind.CS_REPO -> return@runCatching addAs(context, Kind.CS_REPO, h.url, null)
                Kind.STREMIO -> return@runCatching addAs(context, Kind.STREMIO, h.url, null)
                Kind.ANIYOMI_REPO, Kind.TACHI_REPO -> return@runCatching addAs(context, h.kind!!, h.url, null)
                Kind.JS_REPO -> return@runCatching addAs(context, Kind.JS_REPO, h.url, null)
                else -> Unit
            }
            var lastError: Throwable? = null
            for (url in if (h.kind != null) listOf(h.url) else candidates(h.url)) {
                val body = runCatching { download(context, url) }.onFailure { lastError = it }.getOrNull() ?: continue
                val kind = sniff(url, body) ?: h.kind?.takeIf { it == Kind.SORA_MODULE || it == Kind.LEGADO_SOURCES || it == Kind.LNREADER_REPO } ?: continue
                return@runCatching addAs(context, kind, url, body)
            }
            // r54 item 33: no extension format anywhere at the link: a website with titles becomes a source.
            if (h.kind == null) website(context, h.url)?.let { return@runCatching it }
            throw IllegalStateException(
                if (lastError != null && candidates(h.url).size == 1) tr(R.string.couldnt_open_that_link, "Couldn't open that link: ") + dev.asfakul.yumeiro.online.OnlineErrors.friendly(lastError!!, "it didn't answer")
                else tr(R.string.yumeiro_couldnt_find_an_extension_repository, "Yumeiro couldn't find an extension, repository, add-on or server at that link"),
            )
        }
    }

    /**
     * 22-Dec item 32: what a pasted link is, found before anything is added, so Yumeiro Space › Add anything can say
     * "CloudStream repository" (or Stremio add-on, Nuvio, website…) and add it with one tap. [body] is the file already
     * downloaded, so adding doesn't fetch it again. A link with no extension format is offered as a [Kind.WEBSITE].
     */
    class Detection(val kind: Kind, val url: String, internal val body: ByteArray?)

    suspend fun detect(context: Context, raw: String): Result<Detection> = withContext(Dispatchers.IO) {
        runCatching {
            var h = hint(raw)
            h.shortCode?.let { code -> h = hint(resolveShortCode(context, code)) }
            val known = h.kind
            if (known in DIRECT) return@runCatching Detection(known!!, h.url, null)
            var lastError: Throwable? = null
            var pageOpened = false
            for (url in if (known != null) listOf(h.url) else candidates(h.url)) {
                val body = runCatching { download(context, url) }.onFailure { lastError = it }.getOrNull() ?: continue
                if (url == h.url.trim().removeSuffix("/")) pageOpened = true
                val kind = sniff(url, body) ?: known?.takeIf { it in BY_SCHEME } ?: continue
                return@runCatching Detection(kind, url, body)
            }
            // The link opened but holds no extension format: a website (its titles are checked when it is added).
            if (known == null && pageOpened) return@runCatching Detection(Kind.WEBSITE, h.url, null)
            throw IllegalStateException(
                if (lastError != null) tr(R.string.couldnt_open_that_link, "Couldn't open that link: ") + dev.asfakul.yumeiro.online.OnlineErrors.friendly(lastError!!, "it didn't answer")
                else tr(R.string.yumeiro_couldnt_find_an_extension_repository, "Yumeiro couldn't find an extension, repository, add-on or server at that link"),
            )
        }
    }

    /** Adds what [detect] found, with the engine for its kind. */
    suspend fun addDetected(context: Context, d: Detection): Result<Outcome> = withContext(Dispatchers.IO) {
        runCatching {
            Bridges.start(context.applicationContext)
            if (d.kind.notYet) error(notYetMessage(d.kind))
            addAs(context, d.kind, d.url, d.body)
        }
    }

    private val DIRECT = setOf(Kind.CS_REPO, Kind.STREMIO, Kind.ANIYOMI_REPO, Kind.TACHI_REPO, Kind.JS_REPO)
    private val BY_SCHEME = setOf(Kind.SORA_MODULE, Kind.LEGADO_SOURCES, Kind.LNREADER_REPO)

    /**
     * r54 item 33: [url] added as a website source, or null when it isn't one (the caller then says no
     * extension was found, as before). A site behind a browser check says so instead.
     */
    private suspend fun website(context: Context, url: String): Outcome? {
        val r = dev.asfakul.yumeiro.sources.websites.WebsiteSources.add(context, url)
        val browserCheck = dev.asfakul.yumeiro.sources.websites.SiteReader.reason(dev.asfakul.yumeiro.sources.websites.SiteProbe.Why.BROWSER_CHECK)
        if (r.exceptionOrNull()?.message == browserCheck) error(browserCheck)
        // r62 item 2A: a site with titles that the validator turned down (no player, DRM, no title page) says why.
        (r.exceptionOrNull() as? dev.asfakul.yumeiro.sources.websites.WebsiteSources.SiteRefused)?.takeIf { it.verdict.profile != null }?.let { error(it.verdict.reason) }
        return r.getOrNull()?.let { Outcome(Kind.WEBSITE, tr(R.string.ua_website_added, "%1\$s added as a source. Its titles are in Browse and Search", it.name)) }
    }

    /**
     * OWN-4 (owner list, 2.1.0): the "Add repository" dialogs in Extensions and the Extension market only knew
     * CloudStream repositories, so a Vega, SkyStream, Nuvio, Stremio, Aniyomi/Mihon or single-extension link
     * failed there with "not a repository" although Sources → Add anything accepts it. The dialogs now try the
     * CloudStream repository first (same result as before for those) and, if that fails, the same detection as
     * Add anything. Returns the CloudStream repo, or the other outcome; the error is the detection's when both fail.
     */
    internal suspend fun <R : Any> repoOrAnything(cloudStream: suspend () -> R, anything: suspend () -> Result<Outcome>): Result<Pair<R?, Outcome?>> {
        val cs = runCatching { cloudStream() }
        cs.getOrNull()?.let { return Result.success(it to null) }
        if (cs.exceptionOrNull() is kotlinx.coroutines.CancellationException) return Result.failure(cs.exceptionOrNull()!!)
        return anything().map { null to it }
    }

    /** OWN-4: what the "Add repository" dialogs (Extensions, Extension market) run. */
    suspend fun addFromRepoDialog(context: Context, text: String): Result<Pair<dev.asfakul.yumeiro.online.ExtensionRepo?, Outcome?>> =
        repoOrAnything({ ExtensionManager.addRepository(context, text) }, { add(context, text) })

    /** A picked or shared file: `.cs3`, an extension `.apk`, or a saved index / manifest. */
    suspend fun addFile(context: Context, uri: Uri, displayName: String?): Result<Outcome> = withContext(Dispatchers.IO) {
        runCatching {
            Bridges.start(context.applicationContext)
            val head = context.contentResolver.openInputStream(uri)?.use { it.readNBytesCompat(MAX_BYTES) } ?: error(tr(R.string.ua_could_not_open_file, "Could not open the file"))
            when (sniff(displayName.orEmpty(), head)) {
                Kind.CS_PLUGIN -> {
                    val ext = ExtensionManager.installFromFile(context, uri, displayName)
                    Outcome(Kind.CS_PLUGIN, tr(R.string.ua_installed, "%1\$s installed", ext.name), extensionKey = ext.key)
                }
                Kind.TACHI_APK -> Outcome(Kind.TACHI_APK, installApk(context, head))
                Kind.SKY_PLUGIN -> error(notYetMessage(Kind.SKY_PLUGIN))
                Kind.MIRUTIME_REPO -> Outcome(Kind.MIRUTIME_REPO, installLua(context, uri, displayName))
                else -> error(tr(R.string.ua_unknown_file, "This file isn't an extension Yumeiro knows (.cs3, Aniyomi or Mihon .apk, MiruTime .lua)"))
            }
        }
    }

    /** #109 item 6: a MiruTime plugin `.lua` from storage is kept as a one-file repository and installed right away. */
    private suspend fun installLua(context: Context, uri: Uri, displayName: String?): String {
        val reg = dev.asfakul.yumeiro.sources.ecosystem.EcosystemRegistry
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readNBytesCompat(MAX_BYTES) } ?: error(tr(R.string.ua_could_not_open_file, "Could not open the file"))
        require(dev.asfakul.yumeiro.sources.ecosystem.MiruIndexParser.single(String(bytes, Charsets.UTF_8), "x.lua") != null) {
            tr(R.string.ua_unknown_file, "This file isn't an extension Yumeiro knows (.cs3, Aniyomi or Mihon .apk, MiruTime .lua)")
        }
        val url = reg.saveLocal(context, displayName ?: "plugin.lua", bytes)
        val parsed = reg.addRepo(context, url).getOrThrow()
        val repo = reg.state.value.repos.first { it.url == url }
        val done = reg.install(context, repo, parsed.plugins.single()).getOrThrow()
        return tr(R.string.ua_installed, "%1\$s installed", done.name)
    }

    private suspend fun addAs(context: Context, kind: Kind, url: String, body: ByteArray?): Outcome = when (kind) {
        Kind.CS_PLUGIN -> ExtensionManager.installFromUrl(context, url).let { Outcome(kind, tr(R.string.ua_installed, "%1\$s installed", it.name), extensionKey = it.key) }
        Kind.CS_REPO, Kind.CS_LIST -> ExtensionManager.addRepository(context, url).let { Outcome(kind, tr(R.string.ua_cs_repo_added, "%1\$s added. Its extensions are in the market", it.name)) }
        Kind.ANIYOMI_REPO, Kind.MIHON_REPO, Kind.TACHI_REPO -> {
            val k = when (kind) {
                Kind.ANIYOMI_REPO -> TachiyomiExtensions.Kind.ANIME
                Kind.MIHON_REPO -> TachiyomiExtensions.Kind.MANGA
                else -> tachiKind(context, url)
            }
            // r73 item 48: a Tsundoku (NovelSourcery) repository goes to Novels → Novel sources.
            // A repository sniffed as Mihon (its index.min.json) can still hold only novel extensions: same route.
            val tried = if (k == TachiyomiExtensions.Kind.NOVEL) null else TachiyomiExtensions.addRepo(context, url, k)
            if (tried == null || tried.exceptionOrNull()?.message == TachiyomiExtensions.NOVEL_REPO_HERE) {
                return dev.asfakul.yumeiro.sources.novel.NovelSources.addRepo(context, url).getOrThrow()
                    .let { Outcome(Kind.LNREADER_REPO, tr(R.string.ua_novel_repo_added, "%1\$s added (%2\$s). Install them in Novels → Novel sources", TachiyomiExtensions.Kind.NOVEL.label, it.toString())) }
            }
            val n = tried.getOrThrow()
            Outcome(if (k == TachiyomiExtensions.Kind.ANIME) Kind.ANIYOMI_REPO else Kind.MIHON_REPO, tr(R.string.ua_tachi_repo_added, "%1\$s repository added (%2\$s extensions)", k.label, n.toString()))
        }
        Kind.TACHI_APK -> Outcome(kind, installApk(context, body ?: download(context, url)))
        Kind.STREMIO -> StremioAddons.add(context, url).getOrThrow().let { Outcome(kind, tr(R.string.ua_added, "%1\$s added", it.name)) }
        Kind.JS_REPO -> JsSources.addRepo(context, url).getOrThrow().let { Outcome(kind, tr(R.string.javascript_repository_added_sources, "JavaScript repository added (%1\$s sources)", it)) }
        // ADR-047: Vega runs through the shared ecosystem registry; Nuvio too (ADR-057) when its flag is on;
        // SkyStream repositories too (ADR-058) when `scripts_skystream` is on; a lone .sky file is recognised only.
        Kind.VEGA_REPO -> dev.asfakul.yumeiro.sources.ecosystem.EcosystemRegistry.addRepo(context, url).getOrThrow()
            .let { Outcome(kind, tr(R.string.ua_script_repo_added, "%1\$s added (%2\$s). Install them in Sources → Script sources", it.name, it.plugins.size.toString())) }
        Kind.NUVIO_REPO -> if (kind.notYet) error(notYetMessage(kind)) else dev.asfakul.yumeiro.sources.ecosystem.EcosystemRegistry.addRepo(context, url).getOrThrow()
            .let { Outcome(kind, tr(R.string.ua_nuvio_repo_added, "%1\$s added (%2\$s). Install them in Sources → Script sources; their streams join a title's sources", it.name, it.plugins.size.toString())) }
        Kind.SKYSTREAM_REPO -> if (kind.notYet) error(notYetMessage(kind)) else dev.asfakul.yumeiro.sources.ecosystem.EcosystemRegistry.addRepo(context, url).getOrThrow()
            .let { Outcome(kind, tr(R.string.ua_script_repo_added, "%1\$s added (%2\$s). Install them in Sources → Script sources", it.name, it.plugins.size.toString())) }
        Kind.ZANGETSU_REPO, Kind.SORA_MODULE, Kind.MIRUTIME_REPO, Kind.SEANIME -> dev.asfakul.yumeiro.sources.ecosystem.EcosystemRegistry.addRepo(context, url).getOrThrow()
            .let { Outcome(kind, tr(R.string.ua_script_repo_added, "%1\$s added (%2\$s). Install them in Sources → Script sources", it.name, it.plugins.size.toString())) }
        Kind.LEGADO_SOURCES, Kind.LNREADER_REPO -> dev.asfakul.yumeiro.sources.novel.NovelSources.addRepo(context, url).getOrThrow()
            .let { Outcome(kind, tr(R.string.ua_novel_repo_added, "%1\$s added (%2\$s). Install them in Novels → Novel sources", kind.label, it.toString())) }
        Kind.HIKARI_REPO -> dev.asfakul.yumeiro.sources.ecosystem.EcosystemRegistry.addRepo(context, url).getOrThrow()
            .let { Outcome(kind, tr(R.string.ua_script_repo_added, "%1\$s added (%2\$s). Install them in Sources → Script sources", it.name, it.plugins.count { p -> !p.disabled }.toString())) }
        Kind.SKY_PLUGIN -> error(notYetMessage(kind))
        Kind.WEBSITE -> website(context, url) ?: error(dev.asfakul.yumeiro.sources.websites.SiteReader.reason(dev.asfakul.yumeiro.sources.websites.SiteProbe.Why.NO_TITLES))
        Kind.JELLYFIN, Kind.EMBY, Kind.PLEX -> {
            val base = url.substringBefore("/System/Info/Public").substringBefore("/identity").removeSuffix("/manifest.json")
            val sk = when (kind) { Kind.EMBY -> HomeServers.Kind.EMBY; Kind.PLEX -> HomeServers.Kind.PLEX; else -> HomeServers.Kind.JELLYFIN }
            Outcome(kind, "${sk.label} server found. Sign in to add it", needsSignIn = sk, url = base)
        }
    }

    /** Aniyomi and Mihon share the index format; package names tell them apart. */
    private suspend fun tachiKind(context: Context, url: String): TachiyomiExtensions.Kind {
        val base = TachiyomiExtensions.normalizeRepo(url)
        val idx = TachiyomiExtensions.fetchRepoIndex(context, TachiyomiExtensions.Repo(base, TachiyomiExtensions.Kind.MANGA))
        return when {
            idx.entries.any { it.pkg.contains(".animeextension.") } -> TachiyomiExtensions.Kind.ANIME
            idx.entries.isNotEmpty() && idx.entries.all { dev.asfakul.yumeiro.sources.tachiyomi.TsundokuNovels.isNovelPackage(it.pkg) } -> TachiyomiExtensions.Kind.NOVEL
            else -> TachiyomiExtensions.Kind.MANGA
        }
    }

    private suspend fun installApk(context: Context, bytes: ByteArray): String {
        val tmp = File(context.cacheDir, "universal-${System.nanoTime()}.apk")
        try {
            tmp.writeBytes(bytes)
            val k = TachiyomiExtensions.apkKind(context, tmp) ?: error(tr(R.string.ua_apk_not_extension, "This APK isn't an Aniyomi or Mihon extension"))
            TachiyomiExtensions.installFile(context, tmp, k, mode = TachiyomiExtensions.installMode(context))
            // r73 item 48: a novel extension is read in Novels (trusted there when no repository vouches for it).
            if (k == TachiyomiExtensions.Kind.NOVEL) return "${k.label} novel extension installed. It is in Novels → Novel sources"
            return "${k.label} extension installed"
        } finally { tmp.delete() }
    }

    /** CloudStream short codes, resolved the way CloudStream does (cutt.ly, or py.md for `!code`). */
    private fun resolveShortCode(context: Context, code: String): String {
        val host = if (code.startsWith("!")) "https://py.md/" + code.removePrefix("!") else "https://cutt.ly/$code"
        val http = NetworkClient.get(context).newBuilder().followRedirects(false).followSslRedirects(false).build()
        val loc = http.newCall(Request.Builder().url(host).build()).execute().use { it.header("Location") }
        require(!loc.isNullOrBlank() && !loc.contains("/404") && loc.removeSuffix("/") != host.substringBeforeLast('/')) { tr(R.string.ua_short_code_no_repo, "That short code doesn't point to a repository") }
        return loc
    }

    private fun download(context: Context, url: String): ByteArray =
        NetworkClient.get(context).newCall(Request.Builder().url(url).header("Accept", "application/json, */*").build()).execute().use { r ->
            if (!r.isSuccessful) throw java.io.IOException("HTTP ${r.code}")
            r.body.byteStream().readNBytesCompat(MAX_BYTES)
        }

    private fun java.io.InputStream.readNBytesCompat(max: Long): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = read(buf); if (n < 0) break
            total += n
            if (total > max) throw java.io.IOException("File too large")
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    // endregion
}
