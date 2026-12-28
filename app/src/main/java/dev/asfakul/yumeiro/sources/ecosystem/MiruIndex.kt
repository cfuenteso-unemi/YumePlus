/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.ecosystem

import dev.asfakul.yumeiro.sources.SourceHub
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private val LUA_GLOBAL = Regex("(?m)^\\s*(id|name|version|baseUrl|language|icon|content_type)\\s*=\\s*[\"']([^\"'\\n]*)[\"']")
private val LUA_FN = Regex("(?m)^\\s*function\\s+(getCatalogList|getChapterText|getVideoList|getPageList)\\s*\\(")
private val REQUIRE_LIB = Regex("require_lib\\s*\\(\\s*[\"']([a-z0-9_]+)[\"']")

/**
 * #109 item 6: the small YAML subset MiruTime repositories are written in (`index.yaml`): block mappings, block
 * lists of mappings, `[a, b]` flow lists, quoted and plain scalars, `#` comments. Anything else (anchors, multi-line
 * scalars, documents) is not part of that format and reads as nothing.
 */
object MiniYaml {
    private class Line(val indent: Int, val text: String)

    fun parse(text: String): JsonElement? = runCatching {
        val lines = text.replace("\r\n", "\n").split('\n').mapNotNull { raw ->
            val t = stripComment(raw).trimEnd()
            if (t.isBlank() || t.trim() == "---") null else Line(t.length - t.trimStart().length, t.trim())
        }
        if (lines.isEmpty()) return null
        val (v, end) = block(lines, 0, lines[0].indent)
        v.takeIf { end == lines.size }
    }.getOrNull()

    private fun stripComment(s: String): String {
        var q: Char? = null
        var cut = s.length
        for ((i, c) in s.withIndex()) {
            when {
                q != null -> if (c == q) q = null
                c == '"' || c == '\'' -> q = c
                c == '#' && (i == 0 || s[i - 1].isWhitespace()) -> { cut = i; break }
            }
        }
        return s.substring(0, cut)
    }

    private fun isItem(l: Line) = l.text.startsWith("- ") || l.text == "-"

    private fun block(ls: List<Line>, start: Int, indent: Int): Pair<JsonElement, Int> =
        if (isItem(ls[start])) list(ls, start, indent) else map(ls, start, indent)

    private fun list(ls: List<Line>, start: Int, indent: Int): Pair<JsonElement, Int> {
        val out = ArrayList<JsonElement>()
        var i = start
        while (i < ls.size && ls[i].indent == indent && isItem(ls[i])) {
            val rest = ls[i].text.removePrefix("-").trimStart()
            val inner = indent + (ls[i].text.length - rest.length)
            if (rest.isEmpty()) {
                if (i + 1 < ls.size && ls[i + 1].indent > indent) { val (v, e) = block(ls, i + 1, ls[i + 1].indent); out += v; i = e } else { out += JsonNull; i++ }
            } else if (keyOf(rest) != null) {
                // "- key: v" starts a mapping whose other keys sit at the column of "key".
                val sub = listOf(Line(inner, rest)) + ls.subList(i + 1, ls.size)
                val (v, used) = map(sub, 0, inner)
                out += v; i += used
            } else { out += scalar(rest); i++ }
        }
        return JsonArray(out) to i
    }

    private fun map(ls: List<Line>, start: Int, indent: Int): Pair<JsonElement, Int> {
        val out = LinkedHashMap<String, JsonElement>()
        var i = start
        while (i < ls.size && ls[i].indent == indent && !ls[i].text.startsWith("- ")) {
            val (k, rest) = keyOf(ls[i].text) ?: error("not a mapping")
            i++
            out[k] = when {
                rest.isNotEmpty() -> scalar(rest)
                i < ls.size && (ls[i].indent > indent || (ls[i].indent == indent && ls[i].text.startsWith("- "))) -> {
                    val (v, e) = block(ls, i, ls[i].indent); i = e; v
                }
                else -> JsonNull
            }
        }
        return JsonObject(out) to i
    }

    /** `key: value` → (key, value); a quoted key may hold `: `. Not a key line → null. */
    private fun keyOf(t: String): Pair<String, String>? {
        val q = t.firstOrNull()
        val split: Pair<String, String>? = if (q == '"' || q == '\'') {
            t.indexOf(q, 1).takeIf { it > 0 }?.let { end -> t.substring(1, end) to t.substring(end + 1) }
        } else {
            val c = t.indexOf(": ").takeIf { it > 0 } ?: if (t.endsWith(":")) t.length - 1 else -1
            if (c > 0) t.substring(0, c) to t.substring(c) else null
        }
        return split?.takeIf { it.second.startsWith(":") }?.let { (k, after) -> k.trim() to after.removePrefix(":").trim() }
    }

    private fun quoted(s: String, q: Char) = s.length >= 2 && s.first() == q && s.last() == q

    private fun scalar(s: String): JsonElement = when {
        s.startsWith("[") && s.endsWith("]") -> JsonArray(splitFlow(s.substring(1, s.length - 1)).map(::scalar))
        quoted(s, '"') -> JsonPrimitive(s.substring(1, s.length - 1).replace("\\\"", "\"").replace("\\\\", "\\"))
        quoted(s, '\'') -> JsonPrimitive(s.substring(1, s.length - 1).replace("''", "'"))
        s == "true" -> JsonPrimitive(true)
        s == "false" -> JsonPrimitive(false)
        s == "null" || s == "~" -> JsonNull
        else -> s.toLongOrNull()?.let(::JsonPrimitive) ?: JsonPrimitive(s)
    }

    private fun splitFlow(s: String): List<String> {
        val parts = ArrayList<String>()
        val cur = StringBuilder()
        var q: Char? = null
        for (c in s) {
            when {
                q != null -> { cur.append(c); if (c == q) q = null }
                c == '"' || c == '\'' -> { q = c; cur.append(c) }
                c == ',' -> { parts += cur.toString().trim(); cur.clear() }
                else -> cur.append(c)
            }
        }
        if (cur.isNotBlank()) parts += cur.toString().trim()
        return parts.filter { it.isNotEmpty() }
    }
}

/**
 * #109 item 6: MiruTime repositories. A language index lists `sources` (one `.lua` each, `content_type` manga /
 * video / novel by default, `requires` = shared libraries); the root index lists `languages` (child indexes) and
 * `libraries` (id, url, sha256). A single plugin `.lua` reads as a one-plugin repository.
 */
object MiruIndexParser : ManifestParser {
    override val format = "mirutime-index"
    const val FILE = "plugin.lua"
    const val LIBS = "libs"
    const val MAX_LIBS = 200

    private fun sources(root: JsonElement) = with(RepoFormats) {
        ((root as? JsonObject)?.get("sources") ?: JsonArray(emptyList())).objects().filter { o -> o.s("id") != null && o.s("url")?.substringBefore('?')?.endsWith(".lua") == true }
    }

    private fun languages(root: JsonElement) = with(RepoFormats) {
        ((root as? JsonObject)?.get("languages") as? JsonObject).orEmpty().values.mapNotNull { (it as? JsonObject)?.s("url") }
    }

    override fun accepts(root: JsonElement): Boolean = sources(root).isNotEmpty() || languages(root).isNotEmpty()

    /** `libraries:` of a root index → id → `{url, sha256}` (resolved against [sourceUrl]). */
    fun libraries(root: JsonElement, sourceUrl: String): JsonObject = with(RepoFormats) {
        val list = ((root as? JsonObject)?.get("libraries") ?: JsonArray(emptyList())).objects().take(MAX_LIBS)
        JsonObject(list.mapNotNull { o ->
            val id = o.s("id")?.takeIf { MiruHost.LIB_ID.matches(it) } ?: return@mapNotNull null
            val url = o.s("url") ?: return@mapNotNull null
            id to JsonObject(listOfNotNull("url" to JsonPrimitive(resolve(sourceUrl, url)), o.s("sha256")?.let { "sha256" to JsonPrimitive(it.lowercase()) }).toMap())
        }.toMap())
    }

    override fun parse(root: JsonElement, sourceUrl: String): ParsedRepo = with(RepoFormats) {
        val o = root as JsonObject
        val libs = libraries(root, sourceUrl)
        val plugins = sources(root).take(SkyStreamRepoParser.MAX_PLUGINS).map { s -> entry(s, sourceUrl, libs) }.distinctBy { it.id }
        val name = o.s("name")?.let { "MiruTime · $it" } ?: "MiruTime sources"
        ParsedRepo(SourceHub.Ecosystem.MIRUTIME, format, name, plugins, languages(root).map { resolve(sourceUrl, it) })
    }

    fun entry(s: JsonObject, sourceUrl: String, libs: JsonObject): PluginEntry = with(RepoFormats) {
        val kind = s.s("content_type")?.lowercase() ?: "novel"
        val meta = LinkedHashMap<String, JsonElement>(s)
        if (libs.isNotEmpty()) meta[LIBS] = libs
        PluginEntry(
            id = safeId(s.s("id")!!), name = s.s("name") ?: s.s("id")!!, version = s.s("version") ?: "0",
            files = mapOf(FILE to resolve(sourceUrl, s.s("url")!!)),
            types = listOf(kind) + (if (s.b("nsfw") == true || s.b("adult") == true) listOf("nsfw") else emptyList()),
            lang = s.s("language")?.take(40), icon = s.s("icon")?.let { resolve(sourceUrl, it) }, sha256 = s.s("sha256")?.lowercase(),
            meta = JsonObject(meta),
        )
    }

    /** A plugin file itself (MiruTime users share single `.lua` links): its globals give the entry. */
    fun single(code: String, sourceUrl: String): ParsedRepo? {
        val g = LUA_GLOBAL.findAll(code).associate { it.groupValues[1] to it.groupValues[2] }
        val id = g["id"] ?: sourceUrl.substringBefore('?').substringAfterLast('/').removeSuffix(".lua").takeIf { it.isNotBlank() }
        if (LUA_FN.find(code) == null || id == null) return null
        val s = JsonObject(g.mapValues { JsonPrimitive(it.value) } + ("id" to JsonPrimitive(id)) + ("url" to JsonPrimitive(sourceUrl)))
        val e = entry(s, sourceUrl, JsonObject(emptyMap()))
        return ParsedRepo(SourceHub.Ecosystem.MIRUTIME, format, "MiruTime · ${e.name}", listOf(e))
    }

    /** Library ids [code] loads with a literal `require_lib("id")`. */
    fun requiredLibs(code: String): Set<String> = REQUIRE_LIB.findAll(code).map { it.groupValues[1] }.toSet()

    /** Whether [code] reads like a MiruTime index or plugin (Universal add sniffing). */
    fun looksLike(code: String): Boolean = LUA_FN.find(code) != null ||
        ("sources:" in code && ".lua" in code) || code.trimStart().startsWith("languages:")
}
