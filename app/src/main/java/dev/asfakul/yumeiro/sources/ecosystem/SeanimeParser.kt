/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.ecosystem

import dev.asfakul.yumeiro.sources.SourceHub
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * r72 item 44: Seanime extensions. Read from Seanime's public extension docs (seanime.gitbook.io, "Write, test and
 * share") and the marketplaces people share; no Seanime code is used.
 *
 * A link can be one extension manifest (`{id, name, version, author, type, language, lang, payload | payloadURI,
 * manifestURI, userConfig, …}`), a marketplace (a JSON list of manifests, or `{extensions: [...]}`) or a list of
 * manifests. Marketplace entries often carry only `manifestURI` (no payload, sometimes no version); the adapter's
 * [SeanimeAdapter.resolve] reads the manifest at install.
 *
 * Files saved per extension: `manifest.json` (always, when the extension has a manifest link) and `payload.src` (when
 * the code is a separate file). Both are hashed like every other script plugin.
 */
object SeanimeParser : ManifestParser {
    override val format = "seanime"
    const val MANIFEST = "manifest.json"
    const val PAYLOAD = "payload.src"

    const val ONLINESTREAM = "onlinestream-provider"
    const val TORRENT = "anime-torrent-provider"
    const val MANGA = "manga-provider"
    const val CUSTOM = "custom-source"
    const val PLUGIN = "plugin"
    val TYPES = setOf(ONLINESTREAM, TORRENT, MANGA, CUSTOM, PLUGIN)

    private val ADULT = Regex("""(?i)(18\+|hentai|sukebei|porn|nsfw|\bxxx\b|\bjav\b)""")

    private fun isExtension(o: JsonObject) = with(RepoFormats) {
        o.s("id") != null && o.s("name") != null && o.s("type") in TYPES &&
            (o.s("manifestURI") != null || o.s("payloadURI") != null || o.s("payload") != null)
    }

    private fun list(root: JsonElement): List<JsonObject> = with(RepoFormats) {
        when {
            root is JsonObject && isExtension(root) -> listOf(root)
            root is JsonObject && root["extensions"] is JsonArray -> root["extensions"]!!.objects().filter(::isExtension)
            root is JsonArray -> root.objects().filter(::isExtension)
            else -> emptyList()
        }
    }

    override fun accepts(root: JsonElement): Boolean = list(root).isNotEmpty()

    /** True when [o]'s name or id says 18+ (Seanime marketplaces don't mark it). */
    fun adult(o: JsonObject): Boolean = with(RepoFormats) {
        ADULT.containsMatchIn(o.s("name").orEmpty()) || ADULT.containsMatchIn(o.s("id").orEmpty()) || o.b("isNsfw") == true || o.b("nsfw") == true
    }

    override fun parse(root: JsonElement, sourceUrl: String): ParsedRepo = with(RepoFormats) {
        val items = list(root).take(SkyStreamRepoParser.MAX_PLUGINS)
        val single = root is JsonObject && items.size == 1 && items[0] === root
        val plugins = items.map { m -> entryOf(m, sourceUrl, single) }.distinctBy { it.id }
        val name = (if (single) items[0].s("name") else (root as? JsonObject)?.s("name")) ?: "Seanime extensions"
        ParsedRepo(SourceHub.Ecosystem.SEANIME, format, name, plugins)
    }

    /** One manifest or marketplace entry as a plugin; [single] when [sourceUrl] is this manifest itself. */
    fun entryOf(m: JsonObject, sourceUrl: String, single: Boolean): PluginEntry = with(RepoFormats) {
        val manifest = m.s("manifestURI")?.let { resolve(sourceUrl, it) } ?: if (single) sourceUrl else null
        val payload = m.s("payloadURI")?.let { resolve(manifest ?: sourceUrl, it) }
        val files = LinkedHashMap<String, String>()
        manifest?.let { files[MANIFEST] = it }
        payload?.let { files[PAYLOAD] = it }
        val type = m.s("type")!!
        // The entry is kept without its code (an inline payload is read from the saved manifest), unless no file holds
        // the code: then the entry itself is the only copy.
        val meta = if (files.isEmpty()) JsonObject(m + (INLINE to JsonPrimitive(true))) else JsonObject(m.filterKeys { it != "payload" })
        PluginEntry(
            id = safeId(m.s("id")!!), name = m.s("name")!!, version = m.s("version") ?: "",
            files = files,
            types = listOf(type) + (if (adult(m)) listOf("nsfw") else emptyList()),
            lang = m.s("lang")?.take(40), icon = m.s("icon")?.let { resolve(manifest ?: sourceUrl, it) },
            meta = meta,
        )
    }

    /** Meta key: the code is inside the manifest itself and no file holds it (the manifest is kept whole in meta). */
    const val INLINE = "yumeiroInline"
}
