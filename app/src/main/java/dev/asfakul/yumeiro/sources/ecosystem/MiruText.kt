/*
 * Yumeiro — Copyright (C) 2026 siamform
 * Licensed under the GNU General Public License v3.0 or later. See LICENSE and TRADEMARKS.md.
 * Do not remove or alter this notice.
 */
package dev.asfakul.yumeiro.sources.ecosystem

import dev.asfakul.yumeiro.sources.ecosystem.MiruLua.fn
import org.luaj.vm2.LuaError
import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaValue
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.Charset
import java.text.Normalizer

private val SPACES = Regex("\\s+")
private val BACKREF = Regex("\\\\(\\d)")
private val UESC = Regex("\\\\u([0-9a-fA-F]{4})")

/** #109 item 6: MiruTime's text, regex, URL and JSON functions (behaviour from the public plugin guide). */
object MiruText {
    const val MAX_BODY = 5L * 1024 * 1024

    fun capped(r: okhttp3.Response): ByteArray {
        val src = r.body.source()
        src.request(MAX_BODY + 1)
        return src.buffer.readByteArray(minOf(src.buffer.size, MAX_BODY))
    }

    fun decode(b: ByteArray, wanted: String?, declared: Charset?): String {
        val cs = wanted?.let { runCatching { Charset.forName(it) }.getOrNull() } ?: declared ?: Charsets.UTF_8
        return String(b, cs)
    }

    fun install(t: LuaTable, baseUrl: String) {
        MiruHtml.install(t, baseUrl)
        strings(t)
        urls(t)
        json(t)
    }

    // region strings

    fun clean(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFKC).replace('\u00A0', ' ').replace(SPACES, " ").trim()

    private fun strings(t: LuaTable) {
        t.fn("string_clean") { a -> LuaValue.valueOf(clean(a.optjstring(1, ""))) }
        t.fn("string_trim") { a -> LuaValue.valueOf(a.optjstring(1, "").trim()) }
        t.fn("string_normalize") { a -> LuaValue.valueOf(Normalizer.normalize(a.optjstring(1, ""), Normalizer.Form.NFKC)) }
        t.fn("string_lower") { a -> LuaValue.valueOf(a.optjstring(1, "").lowercase()) }
        t.fn("string_split") { a ->
            val parts = a.optjstring(1, "").split(a.optjstring(2, ","))
            LuaTable().also { out -> parts.forEachIndexed { i, p -> out.set(i + 1, p) } }
        }
        t.fn("string_starts_with") { a -> LuaValue.valueOf(a.optjstring(1, "").startsWith(a.optjstring(2, ""))) }
        t.fn("string_ends_with") { a -> LuaValue.valueOf(a.optjstring(1, "").endsWith(a.optjstring(2, ""))) }
        t.fn("regex_replace") { a -> LuaValue.valueOf(regex(a.checkjstring(2)).replace(a.optjstring(1, ""), javaReplacement(a.optjstring(3, "")))) }
        t.fn("regex_match") { a ->
            val ms = regex(a.checkjstring(2)).findAll(a.optjstring(1, "")).toList()
            LuaTable().also { out ->
                ms.forEachIndexed { i, m -> out.set(i + 1, if (m.groupValues.size > 1) LuaTable().also { g -> m.groupValues.forEachIndexed { j, v -> g.set(j + 1, v) } } else LuaValue.valueOf(m.value)) }
            }
        }
        t.fn("unescape_unicode") { a -> LuaValue.valueOf(UESC.replace(a.optjstring(1, "")) { it.groupValues[1].toInt(16).toChar().toString() }) }
    }

    private fun regex(p: String) = runCatching { dev.asfakul.yumeiro.text.RegexCache.get(p) }.getOrElse { throw LuaError("Bad pattern: ${it.message}") }

    /** `$1` and `\1` both mean group 1 (Lua-style plugins use either). */
    private fun javaReplacement(r: String) = r.replace(BACKREF, "\\$$1")

    // endregion

    // region URL + JSON

    private fun urls(t: LuaTable) {
        t.fn("url_encode") { a -> LuaValue.valueOf(URLEncoder.encode(a.optjstring(1, ""), "UTF-8").replace("+", "%20")) }
        t.fn("url_encode_charset") { a -> LuaValue.valueOf(URLEncoder.encode(a.optjstring(1, ""), a.optjstring(2, "UTF-8")).replace("+", "%20")) }
        t.fn("url_decode") { a -> LuaValue.valueOf(runCatching { URLDecoder.decode(a.optjstring(1, ""), "UTF-8") }.getOrDefault(a.optjstring(1, ""))) }
        t.fn("url_resolve") { a -> LuaValue.valueOf(resolve(a.optjstring(1, ""), a.optjstring(2, ""))) }
    }

    fun resolve(base: String, href: String): String = runCatching { URI(base).resolve(href.trim().replace(" ", "%20")).toString() }.getOrDefault(href)

    private fun json(t: LuaTable) {
        val j = RepoFormats.json
        t.fn("json_parse") { a -> runCatching { MiruLua.fromJson(j.parseToJsonElement(a.optjstring(1, ""))) }.getOrDefault(LuaValue.NIL) }
        t.fn("json_stringify") { a -> runCatching { LuaValue.valueOf(MiruLua.toJson(a.arg1()).toString()) }.getOrDefault(LuaValue.NIL) }
        t.fn("json_encode") { a -> LuaValue.valueOf(MiruLua.toJson(a.arg1(), strict = true).toString()) }
    }

    // endregion
}
